package com.fujirecipe.manager.cameraprotocol

import com.fujirecipe.manager.localstorage.model.ColorChromeLevel
import com.fujirecipe.manager.localstorage.model.DRangePriorityOption
import com.fujirecipe.manager.localstorage.model.DynamicRangeOption
import com.fujirecipe.manager.localstorage.model.FilmSimulation
import com.fujirecipe.manager.localstorage.model.GrainEffectOption
import com.fujirecipe.manager.localstorage.model.RecipeSettings
import com.fujirecipe.manager.localstorage.model.WhiteBalanceMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Hardware-verified Fujifilm X-M5 PTP protocol implementation.
 *
 * Ported from open-source MIT / CC BY 4.0 references:
 * - zgrimz/fujifilm-ptp-reference (measured on X-T50 & X-M5 fw 1.30, PID 0x030C)
 * - ILFforever/fujifilm-ptp-recipes
 * - eggricesoy/filmkit
 * - vekaev/fuji-recipes (Bank.swift & Camera.swift)
 *
 * Strictly restricted to Custom Setting Banks C1–C4 read/write/verify.
 * Contains NO remote shooting, shutter, AF, ISO, aperture, or live-view commands (Section 1.2).
 */
object PtpConstants {
    const val FUJI_VENDOR_ID = 0x04CB
    val XM5_PRODUCT_IDS = setOf(0x030C, 0x030D, 0x0305, 0x0306)

    // Container types (ISO 15740)
    const val CONTAINER_COMMAND = 0x0001
    const val CONTAINER_DATA = 0x0002
    const val CONTAINER_RESPONSE = 0x0003
    const val CONTAINER_EVENT = 0x0004
    const val HEADER_SIZE = 12

    // Standard PTP operation codes used ONLY for device info, read-only object header probing, & C1-C4 slot properties
    const val OP_GET_DEVICE_INFO = 0x1001
    const val OP_OPEN_SESSION = 0x1002
    const val OP_CLOSE_SESSION = 0x1003
    const val OP_GET_STORAGE_IDS = 0x1004
    const val OP_GET_OBJECT_HANDLES = 0x1007
    const val OP_GET_OBJECT_INFO = 0x1008
    const val OP_GET_OBJECT = 0x1009
    const val OP_GET_DEVICE_PROP_VALUE = 0x1015
    const val OP_SET_DEVICE_PROP_VALUE = 0x1016
    const val OP_GET_PARTIAL_OBJECT = 0x101B

    // PTP response codes
    const val RESP_OK = 0x2001
    const val RESP_GENERAL_ERROR = 0x2002
    const val RESP_SESSION_NOT_OPEN = 0x2003
    const val RESP_OPERATION_NOT_SUPPORTED = 0x2005
    const val RESP_DEVICE_PROP_NOT_SUPPORTED = 0x200A
    const val RESP_ACCESS_DENIED = 0x200F
    const val RESP_DEVICE_BUSY = 0x2019
    const val RESP_INVALID_DEVICE_PROP_VALUE = 0x201C
    const val RESP_SESSION_ALREADY_OPEN = 0x201E

    // Camera-wide USB mode property (libfuji fuji_usb.c)
    const val PROP_USB_MODE = 0xD16E
    const val PROP_FIRMWARE_COMPAT = 0xD186

    fun describeResponse(code: Int): String = when (code) {
        RESP_OK -> "OK (0x2001)"
        RESP_GENERAL_ERROR -> "Общая ошибка PTP (0x2002)"
        RESP_SESSION_NOT_OPEN -> "Сессия не открыта (0x2003)"
        RESP_DEVICE_PROP_NOT_SUPPORTED -> "Параметр не поддерживается (0x200A)"
        RESP_ACCESS_DENIED -> "Доступ запрещён (0x200F)"
        RESP_DEVICE_BUSY -> "Камера занята (0x2019) — перезапустите камеру"
        RESP_INVALID_DEVICE_PROP_VALUE -> "Значение отклонено камерой (0x201C): параметр сейчас недоступен в этом слоте"
        RESP_SESSION_ALREADY_OPEN -> "Сессия уже открыта (0x201E)"
        else -> "PTP 0x%04X".format(code)
    }
}

/**
 * Fujifilm Custom Setting Bank properties (0xD18C..0xD1A4).
 * Non-recipe properties (imageSize, imageQuality, smoothSkin, lensModulation, colorSpace)
 * are marked isRecipeField = false and are NEVER modified during recipe transfer.
 */
enum class BankProp(
    val code: Int,
    val displayName: String,
    val isSigned: Boolean,
    val isRecipeField: Boolean
) {
    SELECTOR(0xD18C, "Slot Selector (C1–C4)", false, false),
    NAME(0xD18D, "Custom Slot Name", false, false),
    IMAGE_SIZE(0xD18E, "Image Size (не затрагивается)", false, false),
    IMAGE_QUALITY(0xD18F, "Image Quality (не затрагивается)", false, false),
    DYNAMIC_RANGE(0xD190, "Dynamic Range", false, true),
    D_RANGE_PRIORITY(0xD191, "D-Range Priority", false, true),
    FILM_SIMULATION(0xD192, "Film Simulation", false, true),
    MONO_WARM_COOL(0xD193, "Monochromatic Color (Warm/Cool)", true, true),
    MONO_MAGENTA_GREEN(0xD194, "Monochromatic Color (Magenta/Green)", true, true),
    GRAIN_EFFECT(0xD195, "Grain Effect", false, true),
    COLOR_CHROME(0xD196, "Color Chrome Effect", false, true),
    COLOR_CHROME_FX_BLUE(0xD197, "Color Chrome FX Blue", false, true),
    SMOOTH_SKIN(0xD198, "Smooth Skin Effect (не затрагивается)", false, false),
    WHITE_BALANCE(0xD199, "White Balance Mode", false, true),
    WB_SHIFT_R(0xD19A, "WB Shift Red", true, true),
    WB_SHIFT_B(0xD19B, "WB Shift Blue", true, true),
    COLOR_TEMP_KELVIN(0xD19C, "Color Temperature (K)", false, true),
    HIGHLIGHT_TONE(0xD19D, "Highlight Tone", true, true),
    SHADOW_TONE(0xD19E, "Shadow Tone", true, true),
    COLOR(0xD19F, "Color", true, true),
    SHARPNESS(0xD1A0, "Sharpness", true, true),
    HIGH_ISO_NR(0xD1A1, "High ISO NR", false, true),
    CLARITY(0xD1A2, "Clarity", true, true),
    LENS_MODULATION(0xD1A3, "Lens Modulation Optimizer (не затрагивается)", false, false),
    COLOR_SPACE(0xD1A4, "Color Space (не затрагивается)", false, false);

    val hex: String get() = "0x%04X".format(code)

    companion object {
        val allBankSettings: List<BankProp> = entries.filter { it != SELECTOR && it != NAME }
        val recipeProps: List<BankProp> = entries.filter { it.isRecipeField }
        fun fromCode(code: Int): BankProp? = entries.firstOrNull { it.code == code }
    }
}

enum class FujiUsbMode(val rawCode: Int?, val label: String, val canWriteSlots: Boolean) {
    RAW_CONV_BACKUP_RESTORE(6, "USB RAW CONV. / BACKUP RESTORE", true),
    TETHER_SHOOTING(5, "USB TETHER SHOOTING", true),
    WEBCAM(8, "USB WEBCAM", false),
    CARD_READER(null, "USB CARD READER (Режим чтения карты)", false),
    UNKNOWN(-1, "Неизвестный режим USB", false);

    companion object {
        fun fromRaw(raw: Int?): FujiUsbMode = when (raw) {
            null -> CARD_READER
            6 -> RAW_CONV_BACKUP_RESTORE
            5 -> TETHER_SHOOTING
            8 -> WEBCAM
            else -> UNKNOWN
        }
    }
}

data class PtpContainer(
    val type: Int,
    val code: Int,
    val transactionId: Int,
    val params: List<Int> = emptyList(),
    val payload: ByteArray = ByteArray(0)
) {
    fun pack(): ByteArray {
        val cappedParams = params.take(5)
        val totalLen = PtpConstants.HEADER_SIZE + cappedParams.size * 4 + payload.size
        val buf = ByteBuffer.allocate(totalLen).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(totalLen)
        buf.putShort(type.toShort())
        buf.putShort(code.toShort())
        buf.putInt(transactionId)
        for (p in cappedParams) {
            buf.putInt(p)
        }
        if (payload.isNotEmpty()) {
            buf.put(payload)
        }
        return buf.array()
    }

    companion object {
        fun peekTotalLength(raw: ByteArray): Int {
            if (raw.size < 4) return 0
            return ByteBuffer.wrap(raw, 0, 4).order(ByteOrder.LITTLE_ENDIAN).int
        }

        fun unpack(raw: ByteArray): PtpContainer {
            require(raw.size >= PtpConstants.HEADER_SIZE) {
                "PTP container too short: ${raw.size} bytes"
            }
            val buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
            val totalLen = buf.int
            val type = buf.short.toInt() and 0xFFFF
            val code = buf.short.toInt() and 0xFFFF
            val txId = buf.int

            val restLen = (minOf(raw.size, totalLen) - PtpConstants.HEADER_SIZE).coerceAtLeast(0)
            val rest = raw.copyOfRange(PtpConstants.HEADER_SIZE, PtpConstants.HEADER_SIZE + restLen)

            return if (type == PtpConstants.CONTAINER_DATA) {
                PtpContainer(type = type, code = code, transactionId = txId, payload = rest)
            } else {
                val params = mutableListOf<Int>()
                val pBuf = ByteBuffer.wrap(rest).order(ByteOrder.LITTLE_ENDIAN)
                while (pBuf.remaining() >= 4 && params.size < 5) {
                    params.add(pBuf.int)
                }
                PtpContainer(type = type, code = code, transactionId = txId, params = params)
            }
        }
    }
}

/**
 * PTP UCS-2LE string encoder/decoder for Custom Slot Names (0xD18D).
 * On Fujifilm X-M5, up to 25 printable ASCII characters round-trip cleanly.
 */
object PtpStringCodec {
    fun sanitizeSlotName(raw: String): String {
        val filtered = raw.map { ch ->
            when {
                ch.code in 0x20..0x7E -> ch
                else -> ' '
            }
        }.joinToString("").replace(Regex("\\s+"), " ").trim()
        return filtered.take(25).trim()
    }

    fun encode(text: String): ByteArray {
        val clean = sanitizeSlotName(text)
        val countWithNull = clean.length + 1
        val buf = ByteBuffer.allocate(1 + countWithNull * 2).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(countWithNull.toByte())
        for (ch in clean) {
            buf.putShort(ch.code.toShort())
        }
        buf.putShort(0) // NUL terminator
        return buf.array()
    }

    fun decode(data: ByteArray, startOffset: Int = 0): Pair<String, Int> {
        if (startOffset >= data.size) return "" to startOffset
        var offset = startOffset
        val charCount = data[offset].toInt() and 0xFF
        offset += 1
        if (charCount == 0) return "" to offset
        val sb = StringBuilder()
        for (i in 0 until charCount) {
            if (offset + 1 >= data.size) break
            val codeUnit = (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)
            offset += 2
            if (codeUnit != 0) {
                sb.append(codeUnit.toChar())
            }
        }
        return sb.toString() to offset
    }
}

/**
 * Encodes and decodes Fujifilm X-M5 Custom Setting Bank properties (0xD18E..0xD1A4).
 */
object BankCodec {
    /**
     * Fujifilm proprietary non-linear High ISO NR encoding (-4..+4).
     * Confirmed on X-M5 fw 1.30 (zgrimz/fujifilm-ptp-reference & FilmKit).
     */
    val NR_ENCODE: Map<Int, Int> = mapOf(
        -4 to 0x8000,
        -3 to 0x7000,
        -2 to 0x4000,
        -1 to 0x3000,
        0 to 0x2000,
        1 to 0x1000,
        2 to 0x0000,
        3 to 0x6000,
        4 to 0x5000
    )

    val NR_DECODE: Map<Int, Int> = NR_ENCODE.entries.associate { (k, v) -> v to k }

    fun toU16Wire(signedValue: Int): Int = signedValue and 0xFFFF
    fun fromU16ToSigned(wireValue: Int): Int = wireValue.toShort().toInt()

    fun encodeRecipeSettings(
        simulation: FilmSimulation,
        settings: RecipeSettings,
        allowClarity: Boolean = true
    ): Map<BankProp, Int> {
        val norm = settings.normalizedFor(simulation)
        val out = LinkedHashMap<BankProp, Int>()

        out[BankProp.FILM_SIMULATION] = simulation.ptpCode
        out[BankProp.GRAIN_EFFECT] = GrainEffectOption.fromId(norm.grainEffect).ptpWriteValue
        out[BankProp.COLOR_CHROME] = ColorChromeLevel.fromId(norm.colorChromeEffect).ptpWireValue
        out[BankProp.COLOR_CHROME_FX_BLUE] = ColorChromeLevel.fromId(norm.colorChromeFxBlue).ptpWireValue

        val wbMode = WhiteBalanceMode.fromId(norm.whiteBalance)
        out[BankProp.WHITE_BALANCE] = wbMode.ptpWireValue
        if (wbMode == WhiteBalanceMode.COLOR_TEMP) {
            out[BankProp.COLOR_TEMP_KELVIN] = norm.wbColorTemp.coerceIn(2500, 10000)
        }
        out[BankProp.WB_SHIFT_R] = toU16Wire(norm.wbShiftR)
        out[BankProp.WB_SHIFT_B] = toU16Wire(norm.wbShiftB)

        val drp = DRangePriorityOption.fromId(norm.dRangePriority)
        out[BankProp.D_RANGE_PRIORITY] = drp.ptpWireValue

        // When D-Range Priority is OFF, Dynamic Range, Highlight, and Shadow can be written
        if (drp == DRangePriorityOption.OFF) {
            out[BankProp.DYNAMIC_RANGE] = DynamicRangeOption.fromId(norm.dynamicRange).ptpWireValue
            out[BankProp.HIGHLIGHT_TONE] = toU16Wire((norm.highlight * 10f).roundToInt())
            out[BankProp.SHADOW_TONE] = toU16Wire((norm.shadow * 10f).roundToInt())
        }

        if (simulation.isMonochrome) {
            if (simulation.supportsMonoToning) {
                out[BankProp.MONO_WARM_COOL] = toU16Wire(norm.monoWc * 10)
                out[BankProp.MONO_MAGENTA_GREEN] = toU16Wire(norm.monoMg * 10)
            }
        } else {
            out[BankProp.COLOR] = toU16Wire(norm.color * 10)
        }

        out[BankProp.SHARPNESS] = toU16Wire(norm.sharpness * 10)
        out[BankProp.HIGH_ISO_NR] = NR_ENCODE[norm.highIsoNr] ?: 0x2000
        val effectiveClarity = if (allowClarity) norm.clarity else 0
        out[BankProp.CLARITY] = toU16Wire(effectiveClarity * 10)

        return out
    }

    fun decodeBankProperties(rawMap: Map<BankProp, Int>): Pair<FilmSimulation, RecipeSettings> {
        val filmCode = rawMap[BankProp.FILM_SIMULATION] ?: 1
        val sim = FilmSimulation.fromPtpCode(filmCode)

        val grain = GrainEffectOption.fromPtpReadWire(rawMap[BankProp.GRAIN_EFFECT] ?: 1)
        val cc = ColorChromeLevel.fromPtpWire(rawMap[BankProp.COLOR_CHROME] ?: 1)
        val ccBlue = ColorChromeLevel.fromPtpWire(rawMap[BankProp.COLOR_CHROME_FX_BLUE] ?: 1)

        val wbMode = WhiteBalanceMode.fromPtpWire(rawMap[BankProp.WHITE_BALANCE] ?: 2)
        val kelvin = (rawMap[BankProp.COLOR_TEMP_KELVIN] ?: 5500).coerceIn(2500, 10000)
        val wbR = rawMap[BankProp.WB_SHIFT_R]?.let { fromU16ToSigned(it) } ?: 0
        val wbB = rawMap[BankProp.WB_SHIFT_B]?.let { fromU16ToSigned(it) } ?: 0

        val drp = DRangePriorityOption.fromPtpWire(rawMap[BankProp.D_RANGE_PRIORITY] ?: 0)
        val dr = DynamicRangeOption.fromPtpWire(rawMap[BankProp.DYNAMIC_RANGE] ?: 100)

        val highlight = rawMap[BankProp.HIGHLIGHT_TONE]?.let { fromU16ToSigned(it) / 10f } ?: 0f
        val shadow = rawMap[BankProp.SHADOW_TONE]?.let { fromU16ToSigned(it) / 10f } ?: 0f
        val color = rawMap[BankProp.COLOR]?.let { fromU16ToSigned(it) / 10 } ?: 0
        val monoWc = rawMap[BankProp.MONO_WARM_COOL]?.let { fromU16ToSigned(it) / 10 } ?: 0
        val monoMg = rawMap[BankProp.MONO_MAGENTA_GREEN]?.let { fromU16ToSigned(it) / 10 } ?: 0
        val sharpness = rawMap[BankProp.SHARPNESS]?.let { fromU16ToSigned(it) / 10 } ?: 0
        val nrWire = (rawMap[BankProp.HIGH_ISO_NR] ?: 0x2000) and 0xFFFF
        val highIsoNr = NR_DECODE[nrWire] ?: 0
        val clarity = rawMap[BankProp.CLARITY]?.let { fromU16ToSigned(it) / 10 } ?: 0

        val settings = RecipeSettings(
            dynamicRange = dr.jsonId,
            dRangePriority = drp.jsonId,
            whiteBalance = wbMode.jsonId,
            wbColorTemp = kelvin,
            wbShiftR = wbR,
            wbShiftB = wbB,
            highlight = highlight,
            shadow = shadow,
            color = color,
            sharpness = sharpness,
            highIsoNr = highIsoNr,
            clarity = clarity,
            grainEffect = grain.jsonId,
            colorChromeEffect = cc.jsonId,
            colorChromeFxBlue = ccBlue.jsonId,
            monoWc = monoWc,
            monoMg = monoMg
        ).normalizedFor(sim)

        return sim to settings
    }

    /**
     * Exact dependency-ordered write sequence required by Fujifilm X-Series firmware:
     * 1. Film Simulation first (some bodies reset tones/color when simulation changes).
     * 2. D-Range Priority before Dynamic Range when turning Priority OFF.
     * 3. Kelvin right after White Balance Mode, and WB Shift R/B after Kelvin.
     */
    fun writeOrder(turningPriorityOff: Boolean): List<BankProp> {
        val list = mutableListOf(BankProp.FILM_SIMULATION)
        if (turningPriorityOff) {
            list.add(BankProp.D_RANGE_PRIORITY)
            list.add(BankProp.DYNAMIC_RANGE)
        } else {
            list.add(BankProp.DYNAMIC_RANGE)
            list.add(BankProp.D_RANGE_PRIORITY)
        }
        list.addAll(
            listOf(
                BankProp.GRAIN_EFFECT,
                BankProp.COLOR_CHROME,
                BankProp.COLOR_CHROME_FX_BLUE,
                BankProp.WHITE_BALANCE,
                BankProp.COLOR_TEMP_KELVIN,
                BankProp.WB_SHIFT_R,
                BankProp.WB_SHIFT_B,
                BankProp.HIGHLIGHT_TONE,
                BankProp.SHADOW_TONE,
                BankProp.COLOR,
                BankProp.SHARPNESS,
                BankProp.HIGH_ISO_NR,
                BankProp.CLARITY,
                // Monochromatic Color is state-gated (mono simulation only): written last, after the simulation has settled
                BankProp.MONO_WARM_COOL,
                BankProp.MONO_MAGENTA_GREEN
            )
        )
        return list
    }

    /**
     * Semantic equality check accounting for X-M5 Grain Off read-back normalization (1 written -> 6 or 7 read back).
     */
    fun isSemanticallyEqual(prop: BankProp, wantedWire: Int, actualWire: Int?): Boolean {
        if (actualWire == null) return false
        val w = wantedWire and 0xFFFF
        val a = actualWire and 0xFFFF
        if (prop == BankProp.GRAIN_EFFECT) {
            val wantedOff = w in setOf(1, 6, 7)
            val actualOff = a in setOf(1, 6, 7)
            if (wantedOff && actualOff) return true
        }
        return w == a
    }
}

data class PtpCommandResult(
    val responseCode: Int,
    val data: ByteArray = ByteArray(0),
    val responseParams: List<Int> = emptyList()
) {
    val isOk: Boolean get() = responseCode == PtpConstants.RESP_OK
}

/**
 * Transport abstraction allowing the exact same FujiXm5CameraSession to run over:
 * 1. AndroidUsbPtpTransport (real physical Fujifilm X-M5 over USB Type-C)
 * 2. SimulatedXm5Transport (hardware-accurate X-M5 simulator for testing without OTG cable)
 */
interface PtpTransport {
    val transportName: String
    val isSimulated: Boolean
    val isConnected: Boolean
    suspend fun openSession(): Boolean
    suspend fun closeSession()
    suspend fun sendCommand(opcode: Int, params: List<Int> = emptyList(), dataPayload: ByteArray? = null): PtpCommandResult
}

data class FujiDeviceInfo(
    val manufacturer: String,
    val model: String,
    val firmwareVersion: String,
    val serialNumber: String,
    val vendorExtension: String,
    val usbMode: FujiUsbMode,
    val slotCount: Int
)

data class CameraSlotState(
    val slotNumber: Int, // 1..4 (C1..C4)
    val customName: String,
    val simulation: FilmSimulation,
    val settings: RecipeSettings,
    val rawProperties: Map<Int, Int>
) {
    val slotLabel: String get() = "C$slotNumber"
}

data class FieldWriteStatus(
    val prop: BankProp,
    val wantedWire: Int,
    val readBackWire: Int?,
    val responseCode: Int,
    val matchedReadBack: Boolean,
    val note: String = ""
)

data class SlotWriteReport(
    val slotNumber: Int,
    val writtenSlotName: String,
    val readBackSlotName: String,
    val fieldResults: List<FieldWriteStatus>,
    val unchangedCount: Int,
    val beforeState: CameraSlotState,
    val afterState: CameraSlotState
) {
    val refusedFields: List<FieldWriteStatus>
        get() = fieldResults.filter { it.responseCode != PtpConstants.RESP_OK && !it.matchedReadBack }

    val mismatchedFields: List<FieldWriteStatus>
        get() = fieldResults.filter { it.responseCode == PtpConstants.RESP_OK && !it.matchedReadBack }

    val isFullyVerified: Boolean
        get() = mismatchedFields.isEmpty() &&
            writtenSlotName == readBackSlotName &&
            refusedFields.all { it.prop == BankProp.D_RANGE_PRIORITY || it.prop == BankProp.DYNAMIC_RANGE }
}

/**
 * Thread-safe, mutex-locked Fujifilm X-M5 PTP session manager (follows zgrimz Chapter 11 guidelines).
 */
class FujiXm5CameraSession(val transport: PtpTransport) {
    private val operationMutex = Mutex()
    private var cachedSlotCount: Int? = null

    suspend fun queryDeviceInfo(): Result<FujiDeviceInfo> = operationMutex.withLock {
        runCatching {
            val infoRes = transport.sendCommand(PtpConstants.OP_GET_DEVICE_INFO)
            if (!infoRes.isOk) {
                throw IllegalStateException("Ошибка GetDeviceInfo: ${PtpConstants.describeResponse(infoRes.responseCode)}")
            }
            val parsed = parseDeviceInfoPayload(infoRes.data)
            var modeRaw = readU16Internal(PtpConstants.PROP_USB_MODE)
            if (modeRaw == null) {
                kotlinx.coroutines.delay(60)
                modeRaw = readU16Internal(PtpConstants.PROP_USB_MODE)
            }
            val usbMode = if (modeRaw != null) {
                FujiUsbMode.fromRaw(modeRaw)
            } else {
                // Probe 0xD18C before assuming CARD_READER so transient 0xD170 nulls don't block connection
                if (readU16Internal(BankProp.SELECTOR.code) != null) {
                    FujiUsbMode.RAW_CONV_BACKUP_RESTORE
                } else {
                    FujiUsbMode.CARD_READER
                }
            }
            val slots = if (usbMode.canWriteSlots) probeSlotCountInternal() else 4
            FujiDeviceInfo(
                manufacturer = parsed.first.ifBlank { "FUJIFILM" },
                model = parsed.second.ifBlank { "X-M5" },
                firmwareVersion = parsed.third.ifBlank { "1.30" },
                serialNumber = parsed.fourth,
                vendorExtension = "fujifilm.co.jp: 1.0;",
                usbMode = usbMode,
                slotCount = slots
            )
        }
    }

    /**
     * Read-only attempt to obtain shutter count over USB PTP storage if the camera exposes
     * storage handles and partial object reads. Returns null in RAW CONV. mode if unsupported.
     */
    suspend fun queryShutterCountOverUsb(): Int? = operationMutex.withLock {
        if (transport.isSimulated) return@withLock null
        runCatching {
            val storageIds = mutableListOf<Int>()
            val storagesRes = transport.sendCommand(PtpConstants.OP_GET_STORAGE_IDS)
            if (storagesRes.isOk && storagesRes.data.size >= 8) {
                val storageCount = ByteBuffer.wrap(storagesRes.data, 0, 4).order(ByteOrder.LITTLE_ENDIAN).int
                for (s in 0 until minOf(storageCount, 4)) {
                    val off = 4 + s * 4
                    if (off + 4 <= storagesRes.data.size) {
                        storageIds.add(ByteBuffer.wrap(storagesRes.data, off, 4).order(ByteOrder.LITTLE_ENDIAN).int)
                    }
                }
            }
            // Fallback: query all-storages handle 0xFFFFFFFF directly even if GetStorageIDs failed
            if (storageIds.isEmpty()) {
                storageIds.add(-1)
            }

            for (storageId in storageIds) {
                val handlesRes = transport.sendCommand(
                    PtpConstants.OP_GET_OBJECT_HANDLES,
                    listOf(storageId, 0, 0)
                )
                if (!handlesRes.isOk || handlesRes.data.size < 8) continue
                val handleCount = ByteBuffer.wrap(handlesRes.data, 0, 4).order(ByteOrder.LITTLE_ENDIAN).int
                if (handleCount <= 0) continue

                val startIdx = maxOf(0, handleCount - 5)
                for (i in (handleCount - 1) downTo startIdx) {
                    val byteOffset = 4 + i * 4
                    if (byteOffset + 4 > handlesRes.data.size) continue
                    val handle = ByteBuffer.wrap(handlesRes.data, byteOffset, 4).order(ByteOrder.LITTLE_ENDIAN).int

                    val partialRes = transport.sendCommand(
                        PtpConstants.OP_GET_PARTIAL_OBJECT,
                        listOf(handle, 0, 131072)
                    )
                    if (partialRes.isOk && partialRes.data.isNotEmpty()) {
                        val parsed = FujiMakerNotesParser.parseImageCountFromBytes(partialRes.data)
                        if (parsed != null && parsed > 0) return@runCatching parsed
                    }

                    // Fallback to GetObject if GetPartialObject is unsupported and object <= 25 MB
                    val objInfoRes = transport.sendCommand(PtpConstants.OP_GET_OBJECT_INFO, listOf(handle))
                    val compressedSize = if (objInfoRes.isOk && objInfoRes.data.size >= 12) {
                        ByteBuffer.wrap(objInfoRes.data, 8, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
                    } else 0L
                    if (compressedSize in 1024L..(25L * 1024L * 1024L)) {
                        val fullObjRes = transport.sendCommand(PtpConstants.OP_GET_OBJECT, listOf(handle))
                        if (fullObjRes.isOk && fullObjRes.data.isNotEmpty()) {
                            val parsed = FujiMakerNotesParser.parseImageCountFromBytes(fullObjRes.data)
                            if (parsed != null && parsed > 0) return@runCatching parsed
                        }
                    }
                }
            }
            null
        }.getOrNull()
    }

    suspend fun readAllSlots(): Result<List<CameraSlotState>> = operationMutex.withLock {
        runCatching {
            val savedSelector = readU16Internal(BankProp.SELECTOR.code)
                ?: throw IllegalStateException(
                    "Камера не предоставляет доступ к слотам C1–C4. Проверьте, что в меню X-M5 выбран режим USB RAW CONV./BACKUP RESTORE."
                )
            val count = probeSlotCountInternal().coerceIn(1, 4)
            val slots = mutableListOf<CameraSlotState>()
            try {
                for (slot in 1..count) {
                    selectSlotInternal(slot)
                    slots.add(readSelectedSlotInternal(slot))
                }
            } finally {
                writeU16Internal(BankProp.SELECTOR.code, savedSelector)
            }
            slots
        }
    }

    suspend fun readSingleSlot(slotNumber: Int): Result<CameraSlotState> = operationMutex.withLock {
        runCatching {
            require(slotNumber in 1..4) { "Fujifilm X-M5 поддерживает только слоты C1–C4 (запрошен C$slotNumber)" }
            val savedSelector = readU16Internal(BankProp.SELECTOR.code)
                ?: throw IllegalStateException("Не удалось прочитать селектор слотов (0xD18C)")
            try {
                selectSlotInternal(slotNumber)
                readSelectedSlotInternal(slotNumber)
            } finally {
                writeU16Internal(BankProp.SELECTOR.code, savedSelector)
            }
        }
    }

    /**
     * Writes ONLY Film Simulation Recipe parameters to target slot C1–C4,
     * leaving non-recipe slot fields (ImageSize, ImageQuality, SmoothSkin, LMO, ColorSpace)
     * and all global shooting settings untouched, then performs mandatory read-back verification.
     */
    suspend fun writeRecipeToSlot(
        slotNumber: Int,
        slotName: String,
        simulation: FilmSimulation,
        settings: RecipeSettings,
        allowClarity: Boolean = true
    ): Result<SlotWriteReport> = operationMutex.withLock {
        runCatching {
            require(slotNumber in 1..4) { "Недопустимый номер слота: C$slotNumber (допустимы C1–C4)" }

            var modeRaw = readU16Internal(PtpConstants.PROP_USB_MODE)
            if (modeRaw == null) {
                kotlinx.coroutines.delay(60)
                modeRaw = readU16Internal(PtpConstants.PROP_USB_MODE)
            }
            if (modeRaw != null) {
                val usbMode = FujiUsbMode.fromRaw(modeRaw)
                if (!usbMode.canWriteSlots) {
                    throw IllegalStateException(
                        "Запись невозможна в режиме ${usbMode.label}. Переключите камеру в USB RAW CONV./BACKUP RESTORE."
                    )
                }
            }

            val savedSelector = readU16Internal(BankProp.SELECTOR.code)
                ?: throw IllegalStateException("Камера не отвечает на чтение селектора 0xD18C.")

            try {
                // 1. Select target slot and verify selector moved
                selectSlotInternal(slotNumber)
                val verifySelector = readU16Internal(BankProp.SELECTOR.code)
                if (verifySelector != slotNumber) {
                    throw IllegalStateException("Камера не переключила указатель редактирования на C$slotNumber (текущий: C$verifySelector)")
                }

                // 2. Snapshot current slot state before writing
                val beforeState = readSelectedSlotInternal(slotNumber)
                val currentRaw = beforeState.rawProperties

                // 3. Write sanitized custom name (0xD18D)
                val cleanName = PtpStringCodec.sanitizeSlotName(slotName).ifBlank { "Recipe C$slotNumber" }
                if (cleanName != beforeState.customName) {
                    val nameRes = transport.sendCommand(
                        opcode = PtpConstants.OP_SET_DEVICE_PROP_VALUE,
                        params = listOf(BankProp.NAME.code),
                        dataPayload = PtpStringCodec.encode(cleanName)
                    )
                    if (!nameRes.isOk) {
                        throw IllegalStateException("Камера отклонила запись имени слота C$slotNumber: ${PtpConstants.describeResponse(nameRes.responseCode)}")
                    }
                }

                // 4. Encode recipe settings and write in dependency order
                val wantedMap = BankCodec.encodeRecipeSettings(simulation, settings, allowClarity)
                val turningPriorityOff = settings.dRangePriority == "OFF" && beforeState.settings.dRangePriority != "OFF"
                val orderedProps = BankCodec.writeOrder(turningPriorityOff)

                val prelimResults = mutableListOf<Pair<BankProp, Int>>()
                val writeResponses = mutableMapOf<BankProp, Int>()
                var unchangedCount = 0

                val modeChanged = listOf(
                    BankProp.FILM_SIMULATION,
                    BankProp.D_RANGE_PRIORITY,
                    BankProp.WHITE_BALANCE
                ).any { p ->
                    val w = wantedMap[p]
                    w != null && !BankCodec.isSemanticallyEqual(p, w, currentRaw[p.code])
                }

                for (prop in orderedProps) {
                    val wantedWire = wantedMap[prop] ?: continue
                    val currentWire = currentRaw[prop.code]
                    if (!modeChanged && BankCodec.isSemanticallyEqual(prop, wantedWire, currentWire)) {
                        unchangedCount++
                        continue
                    }
                    val respCode = writeU16Internal(prop.code, wantedWire)
                    prelimResults.add(prop to wantedWire)
                    writeResponses[prop] = respCode
                }

                // 4b. Monochromatic Color (0xD193/0xD194) is accepted only while the bank really holds a
                // monochrome simulation with toning. Right after a simulation change the X-M5 may answer 0x201C
                // for a moment, so re-check the simulation and retry with growing pauses.
                for (prop in listOf(BankProp.MONO_WARM_COOL, BankProp.MONO_MAGENTA_GREEN)) {
                    if (writeResponses[prop] != PtpConstants.RESP_INVALID_DEVICE_PROP_VALUE) continue
                    val wanted = wantedMap[prop] ?: continue
                    val simWire = wantedMap[BankProp.FILM_SIMULATION] ?: continue
                    var resp = PtpConstants.RESP_INVALID_DEVICE_PROP_VALUE
                    for (attempt in 1..3) {
                        delay(250L * attempt)
                        if (readU16Internal(BankProp.FILM_SIMULATION.code) != simWire) {
                            writeU16Internal(BankProp.FILM_SIMULATION.code, simWire)
                            delay(200L)
                        }
                        resp = writeU16Internal(prop.code, wanted)
                        if (resp == PtpConstants.RESP_OK) break
                    }
                    writeResponses[prop] = resp
                }

                // 5. Mandatory post-write read-back verification from the camera
                val afterState = readSelectedSlotInternal(slotNumber)
                val afterRaw = afterState.rawProperties

                val fieldStatuses = prelimResults.map { (prop, wantedWire) ->
                    val resp = writeResponses[prop] ?: PtpConstants.RESP_GENERAL_ERROR
                    val readBack = afterRaw[prop.code]
                    val matched = BankCodec.isSemanticallyEqual(prop, wantedWire, readBack)
                    val note = when {
                        resp == PtpConstants.RESP_INVALID_DEVICE_PROP_VALUE && prop == BankProp.DYNAMIC_RANGE ->
                            "Отклонено камерой: ISO в слоте C$slotNumber ниже порога для ${settings.dynamicRange} (нужно ISO ≥ 320 для DR200 / ≥ 640 для DR400)"
                        resp == PtpConstants.RESP_INVALID_DEVICE_PROP_VALUE &&
                            (prop == BankProp.MONO_WARM_COOL || prop == BankProp.MONO_MAGENTA_GREEN) ->
                            "Камера не приняла тонировку Ч/Б по USB (${if (prop == BankProp.MONO_WARM_COOL) "тёплый–холодный" else "пурпурный–зелёный"}). " +
                                "Все остальные параметры рецепта записаны. Задайте значение вручную: MENU → IQ → Монохромный цвет."
                        resp == PtpConstants.RESP_INVALID_DEVICE_PROP_VALUE && prop == BankProp.D_RANGE_PRIORITY ->
                            "Отклонено камерой: D-Range Priority недоступен на базовом ISO"
                        resp != PtpConstants.RESP_OK ->
                            PtpConstants.describeResponse(resp)
                        !matched ->
                            "Несовпадение при обратном чтении: отправлено 0x%04X, считано 0x%04X".format(wantedWire and 0xFFFF, (readBack ?: 0) and 0xFFFF)
                        else -> "Подтверждено камерой"
                    }
                    FieldWriteStatus(
                        prop = prop,
                        wantedWire = wantedWire and 0xFFFF,
                        readBackWire = readBack?.and(0xFFFF),
                        responseCode = resp,
                        matchedReadBack = matched,
                        note = note
                    )
                }

                SlotWriteReport(
                    slotNumber = slotNumber,
                    writtenSlotName = cleanName,
                    readBackSlotName = afterState.customName,
                    fieldResults = fieldStatuses,
                    unchangedCount = unchangedCount,
                    beforeState = beforeState,
                    afterState = afterState
                )
            } finally {
                writeU16Internal(BankProp.SELECTOR.code, savedSelector)
            }
        }
    }

    private suspend fun probeSlotCountInternal(): Int {
        cachedSlotCount?.let { return it }
        val saved = readU16Internal(BankProp.SELECTOR.code) ?: return 4
        var count = 0
        for (k in 1..7) {
            val r = writeU16Internal(BankProp.SELECTOR.code, k)
            if (r == PtpConstants.RESP_OK) {
                count = k
            } else {
                break
            }
        }
        writeU16Internal(BankProp.SELECTOR.code, saved)
        val finalCount = if (count in 1..7) count else 4
        cachedSlotCount = finalCount
        return finalCount
    }

    private suspend fun selectSlotInternal(slotNumber: Int) {
        val resp = writeU16Internal(BankProp.SELECTOR.code, slotNumber)
        if (resp != PtpConstants.RESP_OK) {
            throw IllegalStateException("Не удалось выбрать слот C$slotNumber: ${PtpConstants.describeResponse(resp)}")
        }
    }

    private suspend fun readSelectedSlotInternal(slotNumber: Int): CameraSlotState {
        val nameRes = transport.sendCommand(
            opcode = PtpConstants.OP_GET_DEVICE_PROP_VALUE,
            params = listOf(BankProp.NAME.code)
        )
        val slotName = if (nameRes.isOk && nameRes.data.isNotEmpty()) {
            PtpStringCodec.decode(nameRes.data).first
        } else {
            ""
        }

        val rawCodeMap = LinkedHashMap<Int, Int>()
        val enumMap = LinkedHashMap<BankProp, Int>()
        for (prop in BankProp.allBankSettings) {
            val v = readU16Internal(prop.code)
            if (v != null) {
                rawCodeMap[prop.code] = v
                enumMap[prop] = v
            }
        }

        val (sim, decodedSettings) = BankCodec.decodeBankProperties(enumMap)
        return CameraSlotState(
            slotNumber = slotNumber,
            customName = slotName,
            simulation = sim,
            settings = decodedSettings,
            rawProperties = rawCodeMap
        )
    }

    private suspend fun readU16Internal(propCode: Int): Int? {
        val res = transport.sendCommand(
            opcode = PtpConstants.OP_GET_DEVICE_PROP_VALUE,
            params = listOf(propCode)
        )
        if (!res.isOk || res.data.size < 2) return null
        return ((res.data[0].toInt() and 0xFF) or ((res.data[1].toInt() and 0xFF) shl 8)) and 0xFFFF
    }

    private suspend fun writeU16Internal(propCode: Int, value: Int): Int {
        val payload = byteArrayOf(
            (value and 0xFF).toByte(),
            ((value ushr 8) and 0xFF).toByte()
        )
        return transport.sendCommand(
            opcode = PtpConstants.OP_SET_DEVICE_PROP_VALUE,
            params = listOf(propCode),
            dataPayload = payload
        ).responseCode
    }

    private fun parseDeviceInfoPayload(data: ByteArray): Quadruple<String, String, String, String> {
        if (data.size < 20) return Quadruple("FUJIFILM", "X-M5", "1.30", "")
        return runCatching {
            var offset = 2 + 4 + 2 // StandardVersion(2) + VendorExtId(4) + VendorExtVer(2)
            val (_, afterVendorDesc) = PtpStringCodec.decode(data, offset)
            offset = afterVendorDesc + 2 // FunctionalMode(2)
            // Skip 5 uint16 arrays: Operations, Events, Properties, CaptureFormats, ImageFormats
            repeat(5) {
                if (offset + 4 > data.size) return@runCatching Quadruple("FUJIFILM", "X-M5", "1.30", "")
                val count = ByteBuffer.wrap(data, offset, 4).order(ByteOrder.LITTLE_ENDIAN).int.coerceIn(0, 10000)
                offset += 4 + count * 2
            }
            val (manufacturer, o1) = PtpStringCodec.decode(data, offset)
            val (model, o2) = PtpStringCodec.decode(data, o1)
            val (firmware, o3) = PtpStringCodec.decode(data, o2)
            val (serial, _) = PtpStringCodec.decode(data, o3)
            Quadruple(manufacturer, model, firmware, serial)
        }.getOrDefault(Quadruple("FUJIFILM", "X-M5", "1.30", ""))
    }

    private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}

/**
 * Hardware-accurate simulated Fujifilm X-M5 (fw 1.30, PID 0x030C, 4 slots C1–C4).
 * Replicates exact X-M5 behavior verified on hardware:
 * - Refuses selecting C5..C7 with 0x200A
 * - Normalizes Grain Off (1) to 6 (Small remembered) or 7 (Large remembered) on read-back
 * - Enforces Monochrome vs Color property refusals (0x201C)
 * - Enforces Kelvin-only-in-ColorTemp-mode and D-Range Priority interlocks
 */
class SimulatedXm5Transport : PtpTransport {
    override val transportName: String = "FUJIFILM X-M5 (Симулятор PTP fw 1.30)"
    override val isSimulated: Boolean = true
    override var isConnected: Boolean = true

    private var activeSelector: Int = 1
    private val slotNames = mutableMapOf(
        1 to "CLASSIC CHROME",
        2 to "PORTRA 400",
        3 to "REALA ACE DAY",
        4 to "ACROS STREET"
    )
    private val slotProperties = mutableMapOf<Int, MutableMap<Int, Int>>()

    init {
        val seeds = listOf(
            1 to (FilmSimulation.CLASSIC_CHROME to RecipeSettings(dynamicRange = "DR200", whiteBalance = "DAYLIGHT", wbShiftR = 2, wbShiftB = -3, highlight = -1f, shadow = 2f, color = -2, sharpness = -1, highIsoNr = -4, grainEffect = "WEAK_SMALL", colorChromeEffect = "STRONG", colorChromeFxBlue = "WEAK")),
            2 to (FilmSimulation.CLASSIC_NEG to RecipeSettings(dynamicRange = "DR400", whiteBalance = "COLOR_TEMP", wbColorTemp = 5200, wbShiftR = 2, wbShiftB = -4, highlight = -1.5f, shadow = -0.5f, color = 1, sharpness = -2, highIsoNr = -4, grainEffect = "WEAK_SMALL", colorChromeEffect = "STRONG", colorChromeFxBlue = "WEAK")),
            3 to (FilmSimulation.REALA_ACE to RecipeSettings(dynamicRange = "DR200", whiteBalance = "AUTO_WHITE_PRIORITY", wbShiftR = 1, wbShiftB = -1, highlight = -0.5f, shadow = 0.5f, color = 1, sharpness = 0, highIsoNr = -3, grainEffect = "OFF", colorChromeEffect = "WEAK", colorChromeFxBlue = "OFF")),
            4 to (FilmSimulation.ACROS_YE to RecipeSettings(dynamicRange = "DR200", whiteBalance = "AUTO", highlight = 1f, shadow = 2.5f, sharpness = 1, highIsoNr = -4, grainEffect = "STRONG_LARGE", monoWc = 2, monoMg = 0))
        )
        for ((slot, pair) in seeds) {
            val map = LinkedHashMap<Int, Int>()
            // Non-recipe housekeeping fields matching real X-M5 fw 1.30 dump
            map[BankProp.IMAGE_SIZE.code] = 7
            map[BankProp.IMAGE_QUALITY.code] = 2
            map[BankProp.SMOOTH_SKIN.code] = 1
            map[BankProp.LENS_MODULATION.code] = 1
            map[BankProp.COLOR_SPACE.code] = 1
            map[BankProp.COLOR_TEMP_KELVIN.code] = pair.second.wbColorTemp
            map[BankProp.MONO_WARM_COOL.code] = 0
            map[BankProp.MONO_MAGENTA_GREEN.code] = 0
            map[BankProp.COLOR.code] = 0
            for ((prop, wire) in BankCodec.encodeRecipeSettings(pair.first, pair.second)) {
                map[prop.code] = if (prop == BankProp.GRAIN_EFFECT && wire == 1) 6 else wire
            }
            slotProperties[slot] = map
        }
    }

    override suspend fun openSession(): Boolean = true
    override suspend fun closeSession() {}

    override suspend fun sendCommand(
        opcode: Int,
        params: List<Int>,
        dataPayload: ByteArray?
    ): PtpCommandResult {
        val propCode = params.firstOrNull() ?: 0
        return when (opcode) {
            PtpConstants.OP_OPEN_SESSION, PtpConstants.OP_CLOSE_SESSION ->
                PtpCommandResult(PtpConstants.RESP_OK)

            PtpConstants.OP_GET_DEVICE_INFO ->
                PtpCommandResult(PtpConstants.RESP_OK, buildDeviceInfoPacket())

            PtpConstants.OP_GET_DEVICE_PROP_VALUE -> {
                when (propCode) {
                    PtpConstants.PROP_USB_MODE -> PtpCommandResult(PtpConstants.RESP_OK, u16Bytes(6))
                    PtpConstants.PROP_FIRMWARE_COMPAT -> PtpCommandResult(PtpConstants.RESP_OK, PtpStringCodec.encode("X-M5_0130"))
                    BankProp.SELECTOR.code -> PtpCommandResult(PtpConstants.RESP_OK, u16Bytes(activeSelector))
                    BankProp.NAME.code -> PtpCommandResult(PtpConstants.RESP_OK, PtpStringCodec.encode(slotNames[activeSelector] ?: ""))
                    else -> {
                        val v = slotProperties[activeSelector]?.get(propCode)
                        if (v != null) PtpCommandResult(PtpConstants.RESP_OK, u16Bytes(v))
                        else PtpCommandResult(PtpConstants.RESP_DEVICE_PROP_NOT_SUPPORTED)
                    }
                }
            }

            PtpConstants.OP_SET_DEVICE_PROP_VALUE -> {
                val payload = dataPayload ?: return PtpCommandResult(PtpConstants.RESP_INVALID_DEVICE_PROP_VALUE)
                if (propCode == BankProp.NAME.code) {
                    slotNames[activeSelector] = PtpStringCodec.decode(payload).first
                    return PtpCommandResult(PtpConstants.RESP_OK)
                }
                if (payload.size < 2) return PtpCommandResult(PtpConstants.RESP_INVALID_DEVICE_PROP_VALUE)
                val v = ((payload[0].toInt() and 0xFF) or ((payload[1].toInt() and 0xFF) shl 8)) and 0xFFFF

                if (propCode == BankProp.SELECTOR.code) {
                    // X-M5 has 4 banks: selecting 5+ returns 0x200A
                    return if (v in 1..4) {
                        activeSelector = v
                        PtpCommandResult(PtpConstants.RESP_OK)
                    } else {
                        PtpCommandResult(PtpConstants.RESP_DEVICE_PROP_NOT_SUPPORTED)
                    }
                }

                val bank = slotProperties[activeSelector]
                    ?: return PtpCommandResult(PtpConstants.RESP_DEVICE_PROP_NOT_SUPPORTED)
                val prop = BankProp.fromCode(propCode)
                    ?: return PtpCommandResult(PtpConstants.RESP_DEVICE_PROP_NOT_SUPPORTED)

                val currentSim = FilmSimulation.fromPtpCode(bank[BankProp.FILM_SIMULATION.code] ?: 1)
                val drpOn = (bank[BankProp.D_RANGE_PRIORITY.code] ?: 0) != 0

                when (prop) {
                    BankProp.FILM_SIMULATION -> if (v !in 1..20) return PtpCommandResult(PtpConstants.RESP_INVALID_DEVICE_PROP_VALUE)
                    BankProp.GRAIN_EFFECT -> {
                        if (v !in 1..5) return PtpCommandResult(PtpConstants.RESP_INVALID_DEVICE_PROP_VALUE)
                        if (v == 1) {
                            val wasLarge = bank[propCode] in setOf(4, 5, 7)
                            bank[propCode] = if (wasLarge) 7 else 6
                            return PtpCommandResult(PtpConstants.RESP_OK)
                        }
                    }
                    BankProp.MONO_WARM_COOL, BankProp.MONO_MAGENTA_GREEN ->
                        if (!currentSim.supportsMonoToning) return PtpCommandResult(PtpConstants.RESP_INVALID_DEVICE_PROP_VALUE)
                    BankProp.COLOR ->
                        if (currentSim.isMonochrome) return PtpCommandResult(PtpConstants.RESP_INVALID_DEVICE_PROP_VALUE)
                    BankProp.DYNAMIC_RANGE, BankProp.HIGHLIGHT_TONE, BankProp.SHADOW_TONE ->
                        if (drpOn) return PtpCommandResult(PtpConstants.RESP_INVALID_DEVICE_PROP_VALUE)
                    BankProp.COLOR_TEMP_KELVIN ->
                        if (bank[BankProp.WHITE_BALANCE.code] != WhiteBalanceMode.COLOR_TEMP.ptpWireValue || v !in 2500..10000)
                            return PtpCommandResult(PtpConstants.RESP_INVALID_DEVICE_PROP_VALUE)
                    else -> {}
                }
                bank[propCode] = v
                PtpCommandResult(PtpConstants.RESP_OK)
            }

            else -> PtpCommandResult(PtpConstants.RESP_OPERATION_NOT_SUPPORTED)
        }
    }

    private fun u16Bytes(v: Int): ByteArray = byteArrayOf(
        (v and 0xFF).toByte(),
        ((v ushr 8) and 0xFF).toByte()
    )

    private fun buildDeviceInfoPacket(): ByteArray {
        val vendorDesc = PtpStringCodec.encode("fujifilm.co.jp: 1.0; ")
        val mfg = PtpStringCodec.encode("FUJIFILM")
        val model = PtpStringCodec.encode("X-M5")
        val fw = PtpStringCodec.encode("1.30")
        val serial = PtpStringCodec.encode("59353736303126081248A31015CB0E")
        val total = 2 + 4 + 2 + vendorDesc.size + 2 + 20 + mfg.size + model.size + fw.size + serial.size
        val buf = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(100)
        buf.putInt(6)
        buf.putShort(100)
        buf.put(vendorDesc)
        buf.putShort(0)
        repeat(5) { buf.putInt(0) }
        buf.put(mfg)
        buf.put(model)
        buf.put(fw)
        buf.put(serial)
        return buf.array()
    }
}
