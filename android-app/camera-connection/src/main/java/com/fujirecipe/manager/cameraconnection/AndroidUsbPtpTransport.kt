package com.fujirecipe.manager.cameraconnection

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import com.fujirecipe.manager.cameraprotocol.CameraSlotState
import com.fujirecipe.manager.cameraprotocol.FujiDeviceInfo
import com.fujirecipe.manager.cameraprotocol.FujiUsbMode
import com.fujirecipe.manager.cameraprotocol.FujiXm5CameraSession
import com.fujirecipe.manager.cameraprotocol.PtpCommandResult
import com.fujirecipe.manager.cameraprotocol.PtpConstants
import com.fujirecipe.manager.cameraprotocol.PtpContainer
import com.fujirecipe.manager.cameraprotocol.PtpTransport
import com.fujirecipe.manager.cameraprotocol.SimulatedXm5Transport
import com.fujirecipe.manager.cameraprotocol.SlotWriteReport
import com.fujirecipe.manager.localstorage.model.FilmSimulation
import com.fujirecipe.manager.localstorage.model.Recipe
import com.fujirecipe.manager.localstorage.model.RecipeSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicInteger

/**
 * Low-level Android USB Host PTP transport over bulk endpoints for Samsung Galaxy S26 Ultra -> Fujifilm X-M5.
 */
class AndroidUsbPtpTransport(
    private val usbManager: UsbManager,
    private val usbDevice: UsbDevice
) : PtpTransport {

    override val transportName: String
        get() = usbDevice.productName ?: "FUJIFILM X-M5 (USB Type-C)"
    override val isSimulated: Boolean = false

    private var connection: UsbDeviceConnection? = null
    private var claimedInterface: UsbInterface? = null
    private var endpointOut: UsbEndpoint? = null
    private var endpointIn: UsbEndpoint? = null
    private val transactionCounter = AtomicInteger(0)
    private var sessionOpened = false

    override val isConnected: Boolean
        get() = connection != null && endpointOut != null && endpointIn != null

    private fun ensureUsbOpen(): Boolean {
        if (isConnected) return true
        val conn = usbManager.openDevice(usbDevice) ?: return false

        // Find Still Image / PTP interface (Class 6, Subclass 1, Protocol 1) or fallback to interface 0 with bulk IN/OUT
        var targetInterface: UsbInterface? = null
        var epOut: UsbEndpoint? = null
        var epIn: UsbEndpoint? = null

        for (i in 0 until usbDevice.interfaceCount) {
            val intf = usbDevice.getInterface(i)
            var candidateOut: UsbEndpoint? = null
            var candidateIn: UsbEndpoint? = null
            for (e in 0 until intf.endpointCount) {
                val ep = intf.getEndpoint(e)
                if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                    if (ep.direction == UsbConstants.USB_DIR_OUT) candidateOut = ep
                    else if (ep.direction == UsbConstants.USB_DIR_IN) candidateIn = ep
                }
            }
            if (candidateOut != null && candidateIn != null) {
                targetInterface = intf
                epOut = candidateOut
                epIn = candidateIn
                if (intf.interfaceClass == UsbConstants.USB_CLASS_STILL_IMAGE) break
            }
        }

        val intf = targetInterface ?: run {
            conn.close()
            return false
        }
        if (!conn.claimInterface(intf, true)) {
            conn.close()
            return false
        }

        connection = conn
        claimedInterface = intf
        endpointOut = epOut
        endpointIn = epIn
        return true
    }

    override suspend fun openSession(): Boolean = withContext(Dispatchers.IO) {
        if (!ensureUsbOpen()) return@withContext false
        if (sessionOpened) return@withContext true

        val res = sendCommandInternal(PtpConstants.OP_OPEN_SESSION, listOf(1), null)
        if (res.isOk) {
            sessionOpened = true
            return@withContext true
        }
        // Recover from stale PTP session or transient USB pipe stall without requiring phone reboot
        if (res.responseCode == PtpConstants.RESP_SESSION_ALREADY_OPEN) {
            runCatching { sendCommandInternal(PtpConstants.OP_CLOSE_SESSION, emptyList(), null) }
            kotlinx.coroutines.delay(100)
        } else {
            kotlinx.coroutines.delay(150)
        }
        resetUsbConnectionInternal()
        kotlinx.coroutines.delay(120)
        if (!ensureUsbOpen()) return@withContext false
        val retry = sendCommandInternal(PtpConstants.OP_OPEN_SESSION, listOf(1), null)
        sessionOpened = retry.isOk
        sessionOpened
    }

    override suspend fun closeSession() = withContext(Dispatchers.IO) {
        if (sessionOpened && isConnected) {
            runCatching { sendCommandInternal(PtpConstants.OP_CLOSE_SESSION, emptyList(), null) }
        }
        sessionOpened = false
        releaseUsbInternal()
    }

    override suspend fun sendCommand(
        opcode: Int,
        params: List<Int>,
        dataPayload: ByteArray?
    ): PtpCommandResult = withContext(Dispatchers.IO) {
        if (!sessionOpened && opcode != PtpConstants.OP_OPEN_SESSION) {
            if (!openSession()) {
                return@withContext PtpCommandResult(PtpConstants.RESP_SESSION_NOT_OPEN)
            }
        }
        sendCommandInternal(opcode, params, dataPayload)
    }

    private fun sendCommandInternal(
        opcode: Int,
        params: List<Int>,
        dataPayload: ByteArray?
    ): PtpCommandResult {
        val txId = transactionCounter.incrementAndGet()
        val cmdContainer = PtpContainer(
            type = PtpConstants.CONTAINER_COMMAND,
            code = opcode,
            transactionId = txId,
            params = params
        )
        if (!writeBulkChunked(cmdContainer.pack())) {
            return PtpCommandResult(PtpConstants.RESP_GENERAL_ERROR)
        }

        if (dataPayload != null) {
            val dataContainer = PtpContainer(
                type = PtpConstants.CONTAINER_DATA,
                code = opcode,
                transactionId = txId,
                payload = dataPayload
            )
            if (!writeBulkChunked(dataContainer.pack())) {
                return PtpCommandResult(PtpConstants.RESP_GENERAL_ERROR)
            }
        }

        var incomingData = ByteArray(0)
        var responseContainer: PtpContainer? = null
        while (true) {
            val pkt = readContainerPacket() ?: return PtpCommandResult(PtpConstants.RESP_GENERAL_ERROR)
            when (pkt.type) {
                PtpConstants.CONTAINER_EVENT -> continue
                PtpConstants.CONTAINER_DATA -> incomingData = pkt.payload
                PtpConstants.CONTAINER_RESPONSE -> {
                    responseContainer = pkt
                    break
                }
                else -> return PtpCommandResult(PtpConstants.RESP_GENERAL_ERROR)
            }
        }
        val finalResp = responseContainer ?: return PtpCommandResult(PtpConstants.RESP_GENERAL_ERROR)

        return PtpCommandResult(
            responseCode = finalResp.code,
            data = incomingData,
            responseParams = finalResp.params
        )
    }

    private fun writeBulkChunked(bytes: ByteArray): Boolean {
        val conn = connection ?: return false
        val ep = endpointOut ?: return false
        val chunkSize = 64 * 1024
        var offset = 0
        while (offset < bytes.size) {
            val len = minOf(chunkSize, bytes.size - offset)
            val transferred = conn.bulkTransfer(ep, bytes, offset, len, 5000)
            if (transferred <= 0) return false
            offset += transferred
        }
        return true
    }

    private fun readContainerPacket(): PtpContainer? {
        val conn = connection ?: return null
        val ep = endpointIn ?: return null
        val buffer = ByteArray(64 * 1024)
        val firstRead = conn.bulkTransfer(ep, buffer, buffer.size, 5000)
        if (firstRead < PtpConstants.HEADER_SIZE) return null

        val out = ByteArrayOutputStream()
        out.write(buffer, 0, firstRead)
        val expectedLength = PtpContainer.peekTotalLength(out.toByteArray())

        while (out.size() < expectedLength && out.size() < 32 * 1024 * 1024) {
            val r = conn.bulkTransfer(ep, buffer, buffer.size, 5000)
            if (r <= 0) break
            out.write(buffer, 0, r)
        }
        if (out.size() < expectedLength) return null
        return runCatching { PtpContainer.unpack(out.toByteArray()) }.getOrNull()
    }

    private fun resetUsbConnectionInternal() {
        releaseUsbInternal()
        transactionCounter.set(0)
    }

    private fun releaseUsbInternal() {
        runCatching {
            claimedInterface?.let { connection?.releaseInterface(it) }
            connection?.close()
        }
        claimedInterface = null
        endpointOut = null
        endpointIn = null
        connection = null
    }
}

sealed class CameraConnectionState {
    data object Disconnected : CameraConnectionState()
    data class PermissionRequired(val usbDeviceName: String, val vendorId: Int, val productId: Int) : CameraConnectionState()
    data object Connecting : CameraConnectionState()
    data class WrongUsbMode(val deviceInfo: FujiDeviceInfo) : CameraConnectionState()
    data class ConnectedReady(
        val deviceInfo: FujiDeviceInfo,
        val slots: List<CameraSlotState>,
        val isSimulated: Boolean
    ) : CameraConnectionState()
    data class Error(val reason: String, val instruction: String) : CameraConnectionState()
}

/**
 * Coordinates Fujifilm X-M5 discovery, USB permissions, slot reading, and recipe writing.
 */
class CameraConnectionManager(
    private val context: Context,
    private val scope: CoroutineScope
) {
    companion object {
        const val ACTION_USB_PERMISSION = "com.fujirecipe.manager.USB_PERMISSION"
    }

    private val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
    private val _connectionState = MutableStateFlow<CameraConnectionState>(CameraConnectionState.Disconnected)
    val connectionState: StateFlow<CameraConnectionState> = _connectionState.asStateFlow()

    private var activeSession: FujiXm5CameraSession? = null
    private var allowSimulatedFallback: Boolean = false

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                ACTION_USB_PERMISSION -> {
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    if (granted) {
                        scanAndConnect()
                    } else {
                        val usbDevice = findAttachedFujifilmDevice()
                        if (usbDevice != null) {
                            _connectionState.value = CameraConnectionState.PermissionRequired(
                                usbDeviceName = usbDevice.productName ?: "Fujifilm X-M5",
                                vendorId = usbDevice.vendorId,
                                productId = usbDevice.productId
                            )
                        }
                    }
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    scanAndConnect()
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    val detached = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                    }
                    if (detached == null || detached.vendorId == PtpConstants.FUJI_VENDOR_ID) {
                        scanAndConnect()
                    }
                }
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(ACTION_USB_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(usbReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(usbReceiver, filter)
        }
    }

    fun setSimulatedFallback(enabled: Boolean) {
        if (allowSimulatedFallback != enabled) {
            allowSimulatedFallback = enabled
            scanAndConnect()
        }
    }

    fun close() {
        runCatching { context.unregisterReceiver(usbReceiver) }
        val session = activeSession
        activeSession = null
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { session?.transport?.closeSession() }
        }
    }

    fun findAttachedFujifilmDevice(): UsbDevice? {
        return usbManager.deviceList.values.firstOrNull { device ->
            device.vendorId == PtpConstants.FUJI_VENDOR_ID
        }
    }

    fun requestUsbPermissionForAttachedCamera() {
        val device = findAttachedFujifilmDevice() ?: run {
            scanAndConnect()
            return
        }
        if (usbManager.hasPermission(device)) {
            scanAndConnect()
            return
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pi = PendingIntent.getBroadcast(context, 0, Intent(ACTION_USB_PERMISSION).setPackage(context.packageName), flags)
        usbManager.requestPermission(device, pi)
    }

    private val connectMutex = Mutex()

    fun scanAndConnect() {
        scope.launch {
            connectMutex.withLock {
                runCatching { activeSession?.transport?.closeSession() }
                activeSession = null
                val usbDevice = findAttachedFujifilmDevice()
                if (usbDevice != null) {
                    if (!usbManager.hasPermission(usbDevice)) {
                        _connectionState.value = CameraConnectionState.PermissionRequired(
                            usbDeviceName = usbDevice.productName ?: "Fujifilm X-M5",
                            vendorId = usbDevice.vendorId,
                            productId = usbDevice.productId
                        )
                        return@withLock
                    }
                    connectWithTransport(AndroidUsbPtpTransport(usbManager, usbDevice))
                } else if (allowSimulatedFallback) {
                    connectWithTransport(SimulatedXm5Transport())
                } else {
                    _connectionState.value = CameraConnectionState.Disconnected
                }
            }
        }
    }

    private suspend fun connectWithTransport(transport: PtpTransport) {
        _connectionState.value = CameraConnectionState.Connecting
        if (!transport.openSession()) {
            _connectionState.value = CameraConnectionState.Error(
                reason = "Не удалось открыть USB PTP-сессию с камерой.",
                instruction = "Проверьте, что в меню Fujifilm X-M5: Network/USB Setting → CONNECTION MODE → USB RAW CONV./BACKUP RESTORE и USB POWER SUPPLY/COMM SETTING → AUTO."
            )
            return
        }

        val session = FujiXm5CameraSession(transport)
        activeSession = session

        val infoResult = session.queryDeviceInfo()
        val info = infoResult.getOrElse { err ->
            _connectionState.value = CameraConnectionState.Error(
                reason = err.message ?: "Ошибка чтения информации о камере.",
                instruction = "Переподключите кабель USB Type-C и перезапустите Fujifilm X-M5."
            )
            return
        }

        if (!info.usbMode.canWriteSlots) {
            _connectionState.value = CameraConnectionState.WrongUsbMode(info)
            return
        }

        val slotsResult = session.readAllSlots()
        val slots = slotsResult.getOrElse { err ->
            _connectionState.value = CameraConnectionState.Error(
                reason = err.message ?: "Не удалось прочитать слоты C1–C4.",
                instruction = "Убедитесь, что камера находится в режиме USB RAW CONV./BACKUP RESTORE."
            )
            return
        }

        _connectionState.value = CameraConnectionState.ConnectedReady(
            deviceInfo = info,
            slots = slots,
            isSimulated = transport.isSimulated
        )
    }

    suspend fun refreshSlots(): Result<List<CameraSlotState>> {
        val session = activeSession ?: return Result.failure(IllegalStateException("Камера не подключена"))
        val current = _connectionState.value as? CameraConnectionState.ConnectedReady
            ?: return Result.failure(IllegalStateException("Камера не готова к обмену данными"))

        return session.readAllSlots().onSuccess { updatedSlots ->
            val live = _connectionState.value
            if (live is CameraConnectionState.ConnectedReady) {
                _connectionState.value = live.copy(slots = updatedSlots)
            }
        }
    }

    suspend fun queryShutterCountOverUsb(): Int? {
        val session = activeSession ?: return null
        return session.queryShutterCountOverUsb()
    }

    suspend fun transferRecipeToSlot(
        slotNumber: Int,
        recipe: Recipe,
        customSlotName: String,
        allowClarity: Boolean
    ): Result<SlotWriteReport> {
        val session = activeSession ?: return Result.failure(IllegalStateException("Камера не подключена"))
        val current = _connectionState.value as? CameraConnectionState.ConnectedReady
            ?: return Result.failure(IllegalStateException("Камера не готова к переносу рецепта"))

        val result = session.writeRecipeToSlot(
            slotNumber = slotNumber,
            slotName = customSlotName.ifBlank { recipe.name },
            simulation = recipe.filmSimulationEnum,
            settings = recipe.settings,
            allowClarity = allowClarity
        )

        result.onSuccess {
            session.readAllSlots().onSuccess { updatedSlots ->
                val live = _connectionState.value
                if (live is CameraConnectionState.ConnectedReady) {
                    _connectionState.value = live.copy(slots = updatedSlots)
                }
            }
        }
        return result
    }

    suspend fun restoreSlotFromBackup(
        slotNumber: Int,
        slotName: String,
        simulation: FilmSimulation,
        settings: RecipeSettings
    ): Result<SlotWriteReport> {
        val session = activeSession ?: return Result.failure(IllegalStateException("Камера не подключена"))
        val current = _connectionState.value as? CameraConnectionState.ConnectedReady
            ?: return Result.failure(IllegalStateException("Камера не готова к восстановлению слота"))

        val result = session.writeRecipeToSlot(
            slotNumber = slotNumber,
            slotName = slotName,
            simulation = simulation,
            settings = settings,
            allowClarity = true
        )
        result.onSuccess {
            session.readAllSlots().onSuccess { updatedSlots ->
                val live = _connectionState.value
                if (live is CameraConnectionState.ConnectedReady) {
                    _connectionState.value = live.copy(slots = updatedSlots)
                }
            }
        }
        return result
    }
}
