import CoreGraphics
import Foundation
import ImageCaptureCore
import UIKit

enum PtpSessionError: LocalizedError {
    case noCameraConnected
    case sessionNotOpen
    case ptpNotSupported
    case invalidResponse(String)
    case ptpFailure(code: UInt16, context: String)

    var errorDescription: String? {
        switch self {
        case .noCameraConnected:
            return "No USB-C camera detected. Connect Fujifilm X-M5 and tap Scan."
        case .sessionNotOpen:
            return "Camera session is not open."
        case .ptpNotSupported:
            return "Connected camera does not advertise PTP command support."
        case .invalidResponse(let detail):
            return "Invalid PTP response: \(detail)"
        case .ptpFailure(let code, let context):
            return String(format: "%@ failed with PTP 0x%04X", context, code)
        }
    }
}

@MainActor
final class ImageCapturePtpSession: NSObject, ObservableObject {
    @Published private(set) var isScanning = false
    @Published private(set) var isBusy = false
    @Published private(set) var discoveredCameraName: String?
    @Published private(set) var deviceModel: String?
    @Published private(set) var deviceFirmware: String?
    @Published private(set) var detectedProfile: CameraModelProfile = CameraCatalog.unknownGeneric
    @Published private(set) var supportedProperties: Set<UInt16> = []
    @Published private(set) var maxDetectedSlots: Int = 4
    @Published private(set) var capabilitiesSummary: [String] = []
    @Published private(set) var supportsPtpCommands = false
    @Published private(set) var isSessionOpen = false
    @Published private(set) var usbModeCode: UInt16?
    @Published private(set) var usbModeLabel: String = "Unknown"
    @Published private(set) var slots: [CameraSlotState] = []
    @Published private(set) var slotBackups: [Int: CameraSlotState] = [:]
    @Published private(set) var lastStatusMessage: String = "Ready to scan for USB-C camera."
    @Published private(set) var logs: [String] = []

    private var deviceBrowser: ICDeviceBrowser?
    private var activeCamera: ICCameraDevice?
    private var txId: UInt32 = 0
    private var openSessionContinuation: CheckedContinuation<Void, Error>?

    // MARK: - Lifecycle & Discovery

    func startScanning() {
        stopScanning()
        log("Starting ICDeviceBrowser scan...")
        let browser = ICDeviceBrowser()
        browser.delegate = self
        #if os(macOS)
        browser.browsedDeviceTypeMask = [.camera]
        #endif
        deviceBrowser = browser
        isScanning = true
        lastStatusMessage = "Scanning for USB-C camera..."
        browser.start()
    }

    func stopScanning() {
        deviceBrowser?.stop()
        deviceBrowser?.delegate = nil
        deviceBrowser = nil
        isScanning = false
    }

    func openSession() async {
        guard let camera = activeCamera else {
            lastStatusMessage = PtpSessionError.noCameraConnected.localizedDescription
            log("openSession aborted: no camera.")
            return
        }
        if isSessionOpen {
            log("Session already open.")
            return
        }

        isBusy = true
        defer { isBusy = false }

        do {
            log("Requesting ICDevice openSession on \(camera.name ?? "Camera")...")
            try await withCheckedThrowingContinuation { (cont: CheckedContinuation<Void, Error>) in
                self.openSessionContinuation = cont
                camera.requestOpenSession()
            }
            isSessionOpen = true
            lastStatusMessage = "Session open with \(camera.name ?? "Camera")."
            log("ICDevice session opened.")
        } catch {
            lastStatusMessage = "Failed to open session: \(error.localizedDescription)"
            log("openSession error: \(error.localizedDescription)")
        }
    }

    func closeSession() {
        guard let camera = activeCamera else { return }
        log("Requesting closeSession...")
        camera.requestCloseSession()
        isSessionOpen = false
        lastStatusMessage = "Session closed."
    }

    // MARK: - Safe Read-Only Probe (GetDeviceInfo + Slots C1-C4)

    func runSafeReadOnlyProbe() async {
        guard let camera = activeCamera else {
            lastStatusMessage = PtpSessionError.noCameraConnected.localizedDescription
            return
        }
        if !isSessionOpen {
            await openSession()
            guard isSessionOpen else { return }
        }

        isBusy = true
        defer { isBusy = false }

        do {
            let infoRes = try await sendPtpCommand(to: camera, opCode: PtpWireCodec.opGetDeviceInfo)
            if infoRes.code == PtpWireCodec.respOK,
               let info = PtpWireCodec.parseDeviceInfo(from: infoRes.data) {
                deviceModel = info.model.isEmpty ? discoveredCameraName : info.model
                deviceFirmware = info.deviceVersion.isEmpty ? nil : info.deviceVersion
                supportedProperties = info.devicePropertiesSupported
                detectedProfile = CameraCatalog.match(modelString: info.model, fallbackName: camera.name)

                let bankProps = info.devicePropertiesSupported
                    .filter { $0 >= 0xD18C && $0 <= 0xD1A5 }
                    .sorted()
                    .map { String(format: "0x%04X", $0) }
                log("GetDeviceInfo model=\(info.model) fw=\(info.deviceVersion) profile=\(detectedProfile.displayName) [\(detectedProfile.generation.rawValue)]")
                log("Advertised bank props (\(bankProps.count)): \(bankProps.joined(separator: ", "))")
            } else {
                detectedProfile = CameraCatalog.match(modelString: nil, fallbackName: camera.name)
                log(String(format: "GetDeviceInfo resp=0x%04X dataLen=%d (fallback profile: %@)", infoRes.code, infoRes.data.count, detectedProfile.displayName))
            }

            if let mode = try await getPropU16(camera: camera, prop: PtpWireCodec.propUsbMode) {
                usbModeCode = mode
                switch mode {
                case 6:
                    usbModeLabel = "USB RAW CONV./BACKUP RESTORE (0x0006)"
                case 5:
                    usbModeLabel = "USB TETHER SHOOTING (0x0005)"
                default:
                    usbModeLabel = String(format: "Mode 0x%04X", mode)
                }
                log("USB Mode (0xD16E) = \(usbModeLabel)")
            }

            let savedSelector = try await getPropU16(camera: camera, prop: PtpWireCodec.propSlotSelector)
            log("Saved slot selector (0xD18C) = \(savedSelector.map(String.init) ?? "nil")")

            var readSlots: [CameraSlotState] = []
            for slot in 1...7 {
                let selResp = try await setPropU16(camera: camera, prop: PtpWireCodec.propSlotSelector, value: UInt16(slot))
                if selResp == PtpWireCodec.respDevicePropNotSupported || selResp == PtpWireCodec.respInvalidDevicePropValue {
                    log(String(format: "Dynamic slot probe stopped at C%d (PTP 0x%04X).", slot, selResp))
                    break
                }
                guard selResp == PtpWireCodec.respOK else {
                    log(String(format: "Slot C%d selector returned 0x%04X", slot, selResp))
                    break
                }
                if let state = try await readSelectedSlot(camera: camera, slot: slot) {
                    readSlots.append(state)
                    slotBackups[slot] = state
                }
            }
            slots = readSlots
            maxDetectedSlots = max(readSlots.count, 1)

            if let savedSelector {
                _ = try? await setPropU16(camera: camera, prop: PtpWireCodec.propSlotSelector, value: savedSelector)
            }

            lastStatusMessage = "Read \(readSlots.count) custom slots (C1–C\(maxDetectedSlots)) on \(detectedProfile.displayName)."
        } catch {
            lastStatusMessage = "Probe failed: \(error.localizedDescription)"
            log("Probe error: \(error.localizedDescription)")
        }
    }

    // MARK: - Write Recipe & Restore Backup

    func writeRecipe(_ recipe: FilmRecipe, toSlot slot: Int) async -> SlotWriteReport? {
        guard let camera = activeCamera else {
            lastStatusMessage = PtpSessionError.noCameraConnected.localizedDescription
            return nil
        }
        if !isSessionOpen {
            await openSession()
            guard isSessionOpen else { return nil }
        }

        isBusy = true
        defer { isBusy = false }

        do {
            let savedSelector = try await getPropU16(camera: camera, prop: PtpWireCodec.propSlotSelector)

            if slotBackups[slot] == nil, let current = try await readSlot(camera: camera, slot: slot) {
                slotBackups[slot] = current
                log("Captured auto-backup for C\(slot) ('\(current.name)').")
            }

            let selResp = try await setPropU16(camera: camera, prop: PtpWireCodec.propSlotSelector, value: UInt16(slot))
            guard selResp == PtpWireCodec.respOK else {
                throw PtpSessionError.ptpFailure(code: selResp, context: "Select C\(slot)")
            }

            let writePlan = PtpWireCodec.buildWriteOperations(
                for: recipe,
                profile: detectedProfile,
                supportedProps: supportedProperties
            )
            var warnings: [String] = writePlan.skipped
            for (prop, val, label) in writePlan.ops {
                var resp = try await setPropU16(camera: camera, prop: prop, value: val)
                if resp == PtpWireCodec.respInvalidDevicePropValue &&
                    (prop == PtpWireCodec.propMonoWarmCool || prop == PtpWireCodec.propMonoMagentaGreen) {
                    for attempt in 1...3 {
                        try await Task.sleep(nanoseconds: UInt64(250 * attempt) * 1_000_000)
                        resp = try await setPropU16(camera: camera, prop: prop, value: val)
                        if resp == PtpWireCodec.respOK { break }
                    }
                }
                if resp == PtpWireCodec.respDevicePropNotSupported {
                    warnings.append("\(label) not supported on \(detectedProfile.modelKey)")
                } else if resp != PtpWireCodec.respOK {
                    warnings.append(String(format: "%@ (0x%04X)", label, resp))
                }
            }

            let namePayload = PtpWireCodec.encodePtpString(recipe.name, fallback: "Recipe C\(slot)")
            let nameRes = try await sendPtpCommand(
                to: camera,
                opCode: PtpWireCodec.opSetDevicePropValue,
                params: [PtpWireCodec.propSlotName],
                outData: namePayload
            )
            if nameRes.code != PtpWireCodec.respOK {
                warnings.append(String(format: "Slot Name (0x%04X)", nameRes.code))
            }

            let verified = try await readSlot(camera: camera, slot: slot)
            if let verified {
                if let idx = slots.firstIndex(where: { $0.slot == slot }) {
                    slots[idx] = verified
                } else {
                    slots.append(verified)
                    slots.sort { $0.slot < $1.slot }
                }
            }

            if let savedSelector {
                _ = try? await setPropU16(camera: camera, prop: PtpWireCodec.propSlotSelector, value: savedSelector)
            }

            lastStatusMessage = warnings.isEmpty
                ? "Wrote '\(recipe.name)' to C\(slot) and verified via read-back."
                : "Wrote C\(slot) with warnings: \(warnings.joined(separator: ", "))"
            return SlotWriteReport(slot: slot, warnings: warnings, verifiedState: verified)
        } catch {
            lastStatusMessage = "Write failed: \(error.localizedDescription)"
            log("Write error: \(error.localizedDescription)")
            return nil
        }
    }

    func restoreBackup(forSlot slot: Int) async {
        guard let backup = slotBackups[slot] else {
            lastStatusMessage = "No backup captured for C\(slot) yet."
            return
        }
        log("Restoring backup for C\(slot) ('\(backup.name)')...")
        _ = await writeRecipe(backup.asFilmRecipe(), toSlot: slot)
    }

    // MARK: - Diagnostic Log Export

    func exportDiagnosticLog() -> String {
        let os = UIDevice.current
        let bankProps = supportedProperties
            .filter { $0 >= 0xD18C && $0 <= 0xD1A5 }
            .sorted()
            .map { String(format: "0x%04X", $0) }
            .joined(separator: ", ")
        let header = [
            "GrainDeck Stage-1 PTP Diagnostic Log",
            "Device: \(os.model) (\(os.systemName) \(os.systemVersion))",
            "Camera: \(discoveredCameraName ?? "None") | Model: \(deviceModel ?? "Unknown") | FW: \(deviceFirmware ?? "Unknown")",
            "Profile: \(detectedProfile.displayName) (\(detectedProfile.generation.rawValue)) | Slots: C1–C\(maxDetectedSlots)",
            "Capabilities: \(capabilitiesSummary.joined(separator: ", "))",
            "Supports PTP Commands: \(supportsPtpCommands)",
            "USB Mode (0xD16E): \(usbModeLabel)",
            "Advertised Bank Props: \(bankProps.isEmpty ? "None" : bankProps)",
            "---"
        ]
        return (header + logs).joined(separator: "\n")
    }

    // MARK: - Low-Level PTP Transport via ImageCaptureCore

    private struct RawPtpResult {
        let code: UInt16
        let data: Data
    }

    private func readSlot(camera: ICCameraDevice, slot: Int) async throws -> CameraSlotState? {
        let selResp = try await setPropU16(camera: camera, prop: PtpWireCodec.propSlotSelector, value: UInt16(slot))
        guard selResp == PtpWireCodec.respOK else {
            log(String(format: "Slot C%d selector returned 0x%04X", slot, selResp))
            return nil
        }
        return try await readSelectedSlot(camera: camera, slot: slot)
    }

    private func readSelectedSlot(camera: ICCameraDevice, slot: Int) async throws -> CameraSlotState? {

        let nameData = try await getPropRaw(camera: camera, prop: PtpWireCodec.propSlotName)
        let name = PtpWireCodec.decodePtpString(nameData ?? Data())

        let simCode = try await getPropU16(camera: camera, prop: PtpWireCodec.propFilmSimulation) ?? 11
        let simulation = FilmSimulation.from(ptpCode: simCode)

        let drWire = try await getPropU16(camera: camera, prop: PtpWireCodec.propDynamicRange) ?? 100
        let drpWire = try await getPropU16(camera: camera, prop: PtpWireCodec.propDRangePriority) ?? 0
        let wbWire = try await getPropU16(camera: camera, prop: PtpWireCodec.propWhiteBalance) ?? 0x0002
        let kelvin = Int(try await getPropU16(camera: camera, prop: PtpWireCodec.propColorTempKelvin) ?? 5500)

        let wbShiftR = Int(PtpWireCodec.decodeInt16LE(try await getPropRaw(camera: camera, prop: PtpWireCodec.propWbShiftR) ?? Data()) ?? 0)
        let wbShiftB = Int(PtpWireCodec.decodeInt16LE(try await getPropRaw(camera: camera, prop: PtpWireCodec.propWbShiftB) ?? Data()) ?? 0)
        let highlight = PtpWireCodec.decodeDiv10(try await getPropRaw(camera: camera, prop: PtpWireCodec.propHighlightTone) ?? Data())
        let shadow = PtpWireCodec.decodeDiv10(try await getPropRaw(camera: camera, prop: PtpWireCodec.propShadowTone) ?? Data())
        let color = PtpWireCodec.decodeIntDiv10(try await getPropRaw(camera: camera, prop: PtpWireCodec.propColor) ?? Data())
        let sharpness = PtpWireCodec.decodeIntDiv10(try await getPropRaw(camera: camera, prop: PtpWireCodec.propSharpness) ?? Data())
        let nrWire = try await getPropU16(camera: camera, prop: PtpWireCodec.propHighIsoNR) ?? 0x2000
        let clarity = PtpWireCodec.decodeIntDiv10(try await getPropRaw(camera: camera, prop: PtpWireCodec.propClarity) ?? Data())
        let grainWire = try await getPropU16(camera: camera, prop: PtpWireCodec.propGrainEffect) ?? 1
        let ccWire = try await getPropU16(camera: camera, prop: PtpWireCodec.propColorChrome) ?? 1
        let ccbWire = try await getPropU16(camera: camera, prop: PtpWireCodec.propColorChromeFxBlue) ?? 1
        let monoWC = PtpWireCodec.decodeIntDiv10(try await getPropRaw(camera: camera, prop: PtpWireCodec.propMonoWarmCool) ?? Data())
        let monoMG = PtpWireCodec.decodeIntDiv10(try await getPropRaw(camera: camera, prop: PtpWireCodec.propMonoMagentaGreen) ?? Data())

        let settings = RecipeSettings(
            dynamicRange: DynamicRange.from(ptpWire: drWire),
            dRangePriority: DRangePriority.from(ptpWire: drpWire),
            whiteBalance: WhiteBalanceMode.from(ptpWire: wbWire),
            wbColorTemp: kelvin,
            wbShiftR: wbShiftR,
            wbShiftB: wbShiftB,
            highlight: highlight,
            shadow: shadow,
            color: color,
            sharpness: sharpness,
            highIsoNR: PtpWireCodec.nrDecodeMap[nrWire] ?? 0,
            clarity: clarity,
            grainEffect: GrainEffect.from(ptpRead: grainWire),
            colorChromeEffect: ColorChromeLevel.from(ptpWire: ccWire),
            colorChromeFxBlue: ColorChromeLevel.from(ptpWire: ccbWire),
            monoWC: monoWC,
            monoMG: monoMG
        )

        log("Read C\(slot): '\(name)' [\(simulation.displayName)]")
        return CameraSlotState(slot: slot, name: name, simulation: simulation, settings: settings)
    }

    private func getPropRaw(camera: ICCameraDevice, prop: UInt32) async throws -> Data? {
        let res = try await sendPtpCommand(
            to: camera,
            opCode: PtpWireCodec.opGetDevicePropValue,
            params: [prop]
        )
        guard res.code == PtpWireCodec.respOK else { return nil }
        return res.data
    }

    private func getPropU16(camera: ICCameraDevice, prop: UInt32) async throws -> UInt16? {
        guard let raw = try await getPropRaw(camera: camera, prop: prop) else { return nil }
        return PtpWireCodec.decodeUInt16LE(raw, offset: 0)
    }

    private func setPropU16(camera: ICCameraDevice, prop: UInt32, value: UInt16) async throws -> UInt16 {
        let payload = PtpWireCodec.encodeUInt16LE(value)
        let res = try await sendPtpCommand(
            to: camera,
            opCode: PtpWireCodec.opSetDevicePropValue,
            params: [prop],
            outData: payload
        )
        return res.code
    }

    private func sendPtpCommand(
        to camera: ICCameraDevice,
        opCode: UInt16,
        params: [UInt32] = [],
        outData: Data? = nil
    ) async throws -> RawPtpResult {
        for attempt in 0..<2 {
            txId &+= 1
            if txId == 0 { txId = 1 }
            let cmd = PtpWireCodec.buildCommandContainer(opCode: opCode, transactionID: txId, params: params)

            let (arg1, arg2): (Data, Data) = try await withCheckedThrowingContinuation { cont in
                camera.requestSendPTPCommand(cmd, outData: outData) { d1, d2, error in
                    if let error {
                        cont.resume(throwing: error)
                        return
                    }
                    cont.resume(returning: (d1, d2))
                }
            }

            // Identify which Data buffer is the PTP Response Container (type == 0x0003 at bytes 4..<6).
            let responseContainer: Data
            let dataPayload: Data
            if arg2.count >= 8 && PtpWireCodec.decodeUInt16LE(arg2, offset: 4) == 0x0003 {
                responseContainer = arg2
                dataPayload = arg1
            } else if arg1.count >= 8 && PtpWireCodec.decodeUInt16LE(arg1, offset: 4) == 0x0003 {
                responseContainer = arg1
                dataPayload = arg2
            } else {
                responseContainer = arg2.isEmpty ? arg1 : arg2
                dataPayload = arg2.isEmpty ? Data() : arg1
            }

            guard let code = PtpWireCodec.parseResponseCode(from: responseContainer) else {
                throw PtpSessionError.invalidResponse(
                    "op=0x\(String(format: "%04X", opCode)) d1=[\(PtpWireCodec.hexString(arg1))] d2=[\(PtpWireCodec.hexString(arg2))]"
                )
            }

            if code == PtpWireCodec.respDeviceBusy && attempt == 0 {
                log(String(format: "PTP 0x%04X returned DeviceBusy (0x2019), retrying...", opCode))
                try await Task.sleep(nanoseconds: 150_000_000)
                continue
            }

            if code != PtpWireCodec.respOK {
                log(String(format: "PTP op=0x%04X params=%@ -> resp=0x%04X", opCode, params.map { String(format: "0x%X", $0) }.description, code))
            }
            return RawPtpResult(code: code, data: dataPayload)
        }

        throw PtpSessionError.ptpFailure(code: PtpWireCodec.respDeviceBusy, context: "PTP busy")
    }

    private func refreshCapabilities(for camera: ICCameraDevice) {
        let caps = camera.capabilities.map { "\($0)" }.sorted()
        capabilitiesSummary = caps
        supportsPtpCommands = caps.contains { $0.localizedCaseInsensitiveContains("CanAcceptPTPCommands") }
        log("Capabilities for \(camera.name ?? "Camera"): \(caps.joined(separator: ", "))")
    }

    private func log(_ message: String) {
        let ts = Self.timeFormatter.string(from: Date())
        logs.append("[\(ts)] \(message)")
        if logs.count > 400 {
            logs.removeFirst(logs.count - 400)
        }
    }

    private static let timeFormatter: DateFormatter = {
        let df = DateFormatter()
        df.dateFormat = "HH:mm:ss.SSS"
        return df
    }()
}

// MARK: - ICDeviceBrowserDelegate & ICCameraDeviceDelegate

extension ImageCapturePtpSession: ICDeviceBrowserDelegate, ICCameraDeviceDelegate {
    nonisolated func deviceBrowser(_ browser: ICDeviceBrowser, didAdd device: ICDevice, moreComing: Bool) {
        Task { @MainActor in
            guard let camera = device as? ICCameraDevice else {
                self.log("Ignored non-camera device: \(device.name ?? "Unknown")")
                return
            }
            self.activeCamera = camera
            camera.delegate = self
            self.discoveredCameraName = camera.name ?? "USB Camera"
            self.refreshCapabilities(for: camera)
            self.lastStatusMessage = "Found \(self.discoveredCameraName ?? "Camera"). Tap Open Session or Read Slots."
            self.log("Camera added: \(camera.name ?? "Unknown")")
        }
    }

    nonisolated func deviceBrowser(_ browser: ICDeviceBrowser, didRemove device: ICDevice, moreGoing: Bool) {
        Task { @MainActor in
            if device === self.activeCamera {
                self.activeCamera = nil
                self.discoveredCameraName = nil
                self.deviceModel = nil
                self.deviceFirmware = nil
                self.detectedProfile = CameraCatalog.unknownGeneric
                self.supportedProperties = []
                self.maxDetectedSlots = 4
                self.isSessionOpen = false
                self.supportsPtpCommands = false
                self.capabilitiesSummary = []
                self.usbModeCode = nil
                self.usbModeLabel = "Disconnected"
                self.lastStatusMessage = "Camera disconnected."
                self.log("Camera removed from browser.")
            }
        }
    }

    nonisolated func didRemove(_ device: ICDevice) {
        Task { @MainActor in
            if device === self.activeCamera {
                self.activeCamera = nil
                self.isSessionOpen = false
                self.log("ICDevice didRemove.")
            }
        }
    }

    nonisolated func device(_ device: ICDevice, didOpenSessionWithError error: Error?) {
        Task { @MainActor in
            if let error {
                self.openSessionContinuation?.resume(throwing: error)
            } else {
                self.openSessionContinuation?.resume(returning: ())
            }
            self.openSessionContinuation = nil
        }
    }

    nonisolated func device(_ device: ICDevice, didCloseSessionWithError error: Error?) {
        Task { @MainActor in
            self.isSessionOpen = false
            self.log("Session closed (error: \(error?.localizedDescription ?? "none")).")
        }
    }

    nonisolated func deviceDidBecomeReady(withCompleteContentCatalog device: ICCameraDevice) {
        Task { @MainActor in
            self.refreshCapabilities(for: device)
            self.log("Camera ready with complete content catalog.")
        }
    }

    nonisolated func cameraDevice(_ camera: ICCameraDevice, didAdd items: [ICCameraItem]) {}
    nonisolated func cameraDevice(_ camera: ICCameraDevice, didRemove items: [ICCameraItem]) {}
    nonisolated func cameraDevice(_ camera: ICCameraDevice, didRenameItems items: [ICCameraItem]) {}

    nonisolated func cameraDevice(
        _ camera: ICCameraDevice,
        didReceiveThumbnail thumbnail: CGImage?,
        for item: ICCameraItem,
        error: Error?
    ) {}

    nonisolated func cameraDevice(
        _ camera: ICCameraDevice,
        didReceiveMetadata metadata: [AnyHashable: Any]?,
        for item: ICCameraItem,
        error: Error?
    ) {}

    nonisolated func cameraDevice(_ camera: ICCameraDevice, didReceivePTPEvent eventData: Data) {
        Task { @MainActor in
            self.log("PTP Event (\(eventData.count)B): \(PtpWireCodec.hexString(eventData))")
        }
    }

    nonisolated func cameraDeviceDidChangeCapability(_ camera: ICCameraDevice) {
        Task { @MainActor in
            self.refreshCapabilities(for: camera)
        }
    }

    nonisolated func cameraDeviceDidEnableAccessRestriction(_ device: ICDevice) {
        Task { @MainActor in
            self.log("Access restriction enabled on \(device.name ?? "device").")
        }
    }

    nonisolated func cameraDeviceDidRemoveAccessRestriction(_ device: ICDevice) {
        Task { @MainActor in
            self.log("Access restriction removed on \(device.name ?? "device").")
        }
    }
}
