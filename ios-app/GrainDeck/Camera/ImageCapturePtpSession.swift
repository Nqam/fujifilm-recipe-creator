import CoreGraphics
import Foundation
import ImageCaptureCore
import UIKit

enum PtpSessionError: LocalizedError {
    case noCameraConnected
    case sessionNotOpen
    case sessionTimeout
    case commandTimeout(String)
    case ptpNotSupported
    case securityBlocked(String)
    case invalidResponse(String)
    case ptpFailure(code: UInt16, context: String)

    var errorDescription: String? {
        switch self {
        case .noCameraConnected:
            return "No USB camera detected. Connect a compatible Fujifilm camera via USB cable and tap Scan."
        case .sessionNotOpen:
            return "Camera session is not open."
        case .sessionTimeout:
            return "Timed out waiting for the camera to open a USB session. Check that the camera is awake and in USB RAW CONV./BACKUP RESTORE mode."
        case .commandTimeout(let context):
            return "USB command '\(context)' timed out. Reconnect the USB cable and verify camera connection mode."
        case .ptpNotSupported:
            return "Connected camera does not advertise PTP command support."
        case .securityBlocked(let detail):
            return "Security policy blocked PTP operation: \(detail)"
        case .invalidResponse(let detail):
            return "Invalid PTP response: \(detail)"
        case .ptpFailure(let code, let context):
            return "\(context) failed with \(PtpSessionError.describePtpCode(code))"
        }
    }

    static func describePtpCode(_ code: UInt16) -> String {
        switch code {
        case PtpWireCodec.respGeneralError:
            return String(format: "PTP 0x%04X (General Error — verify USB RAW CONV./BACKUP RESTORE mode and Film Sim dial = C)", code)
        case PtpWireCodec.respOperationNotSupported:
            return String(format: "PTP 0x%04X (Operation Not Supported — check camera USB Connection Mode)", code)
        case PtpWireCodec.respDevicePropNotSupported:
            return String(format: "PTP 0x%04X (Property Not Supported by this camera model)", code)
        case PtpWireCodec.respDeviceBusy:
            return String(format: "PTP 0x%04X (Camera Busy — wait a moment and retry)", code)
        case PtpWireCodec.respInvalidDevicePropValue:
            return String(format: "PTP 0x%04X (Invalid Parameter Value for this camera)", code)
        default:
            return String(format: "PTP 0x%04X", code)
        }
    }
}

private final class OnceFlag: @unchecked Sendable {
    private let lock = NSLock()
    private var done = false

    func tryClaim() -> Bool {
        lock.lock()
        defer { lock.unlock() }
        if done { return false }
        done = true
        return true
    }
}

@MainActor
final class ImageCapturePtpSession: NSObject, ObservableObject {
    @Published private(set) var isScanning = false
    @Published private(set) var isBusy = false
    @Published private(set) var isCheckingCamera = false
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
    @Published private(set) var isPhysicalCameraConnected: Bool = false
    @Published private(set) var slots: [CameraSlotState] = []
    @Published private(set) var slotBackups: [Int: CameraSlotState] = [:]
    @Published private(set) var lastStatusMessage: String = "Ready to scan for USB camera."
    @Published private(set) var lastErrorMessage: String?
    @Published private(set) var cameraCheckNotice: String?
    @Published private(set) var logs: [String] = []
    @Published var isSimulatedDemoMode: Bool = false {
        didSet {
            if oldValue != isSimulatedDemoMode {
                handleSimulatedModeToggle()
            }
        }
    }
    @Published var demoCameraModelKey: String = "X-M5" {
        didSet {
            if oldValue != demoCameraModelKey && isSimulatedDemoMode {
                handleSimulatedModeToggle()
            }
        }
    }

    var onSlotBackupCaptured: ((CameraSlotState) -> Void)?
    var onTransferRecorded: ((Int, String, FilmSimulation, [String]) -> Void)?

    private var deviceBrowser: ICDeviceBrowser?
    private var activeCamera: ICCameraDevice?
    private var txId: UInt32 = 0
    private var openSessionContinuation: CheckedContinuation<Void, Error>?
    private struct DiagnosticLogEntry: Codable {
        let timestamp: Date
        let line: String
    }
    private var logEntries: [DiagnosticLogEntry] = []
    private let logIOQueue = DispatchQueue(label: "com.graindeck.diaglog.io", qos: .utility)
    private lazy var logFileURL: URL = {
        let appSupport = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
        let dir = appSupport.appendingPathComponent("GrainDeck", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir.appendingPathComponent("diagnostic_logs.json")
    }()

    override init() {
        super.init()
        loadAndPruneLogs()
    }
    private var simulatedSlots: [Int: CameraSlotState] = [
        1: CameraSlotState(slot: 1, name: "Warm Daylight 400", simulation: .classicNeg, settings: SampleRecipes.builtIn[0].settings),
        2: CameraSlotState(slot: 2, name: "Editorial Urban", simulation: .classicChrome, settings: SampleRecipes.builtIn[1].settings),
        3: CameraSlotState(slot: 3, name: "Street Mono", simulation: .acrosR, settings: SampleRecipes.builtIn[2].settings),
        4: CameraSlotState(slot: 4, name: "Provia Standard", simulation: .provia, settings: .default),
        5: CameraSlotState(
            slot: 5,
            name: "Cinema Soft",
            simulation: .eterna,
            settings: RecipeSettings(highlight: -1.0, shadow: -1.0, color: -1)
        ),
        6: CameraSlotState(
            slot: 6,
            name: "Alpine Vivid",
            simulation: .velvia,
            settings: RecipeSettings(highlight: 1.0, shadow: 1.0, color: 2)
        ),
        7: CameraSlotState(
            slot: 7,
            name: "Soft Portrait",
            simulation: .astia,
            settings: RecipeSettings(wbShiftR: 1, highlight: -0.5, shadow: -0.5)
        )
    ]

    // MARK: - Lifecycle & Discovery

    func startScanning() {
        stopScanning()
        cameraCheckNotice = nil
        log("Starting ICDeviceBrowser scan...")
        let browser = ICDeviceBrowser()
        browser.delegate = self
        #if os(iOS) && !targetEnvironment(simulator)
        let ctrlStatus = browser.controlAuthorizationStatus.rawValue
        let contentsStatus = browser.contentsAuthorizationStatus.rawValue
        log("ICDeviceBrowser auth before start: control=\(ctrlStatus), contents=\(contentsStatus)")
        browser.requestControlAuthorization { [weak self] status in
            Task { @MainActor in
                self?.log("requestControlAuthorization -> \(status.rawValue)")
            }
        }
        browser.requestContentsAuthorization { [weak self] status in
            Task { @MainActor in
                self?.log("requestContentsAuthorization -> \(status.rawValue)")
            }
        }
        #elseif os(macOS)
        browser.browsedDeviceTypeMask = [.camera]
        #endif
        deviceBrowser = browser
        isScanning = true
        if !isSimulatedDemoMode {
            lastStatusMessage = "Scanning for USB camera..."
        }
        browser.start()
        if let existing = browser.devices, !existing.isEmpty {
            log("Browser already reports \(existing.count) device(s) on start.")
            if let cam = existing.compactMap({ $0 as? ICCameraDevice }).first {
                attachPhysicalCamera(cam)
            }
        }
    }

    func checkForPhysicalCamera(lang: AppLanguage) async {
        cameraCheckNotice = nil
        lastErrorMessage = nil
        if let camera = activeCamera {
            isPhysicalCameraConnected = true
            if isSimulatedDemoMode {
                isSimulatedDemoMode = false
                slots = []
            }
            refreshCapabilities(for: camera)
            await runSafeReadOnlyProbe()
            return
        }

        isCheckingCamera = true
        defer { isCheckingCamera = false }

        startScanning()
        for _ in 0..<10 {
            if isPhysicalCameraConnected {
                return
            }
            try? await Task.sleep(nanoseconds: 150_000_000)
        }

        if !isPhysicalCameraConnected {
            cameraCheckNotice = L10n.tr(
                "Реальная USB-камера не обнаружена. Проверьте кабель и режим USB RAW CONV./BACKUP RESTORE на камере.",
                "No physical USB camera detected. Check the cable and USB RAW CONV./BACKUP RESTORE mode on the camera.",
                lang: lang
            )
        }
    }

    private func attachPhysicalCamera(_ camera: ICCameraDevice) {
        guard activeCamera !== camera else { return }
        activeCamera = camera
        camera.delegate = self
        isPhysicalCameraConnected = true
        cameraCheckNotice = nil
        lastErrorMessage = nil
        if isSimulatedDemoMode {
            isSimulatedDemoMode = false
            slots = []
        }
        discoveredCameraName = camera.name ?? "USB Camera"
        refreshCapabilities(for: camera)
        lastStatusMessage = "Found \(discoveredCameraName ?? "Camera"). Reading slots..."
        log(String(format: "Camera added: '%@' transport=%@ vid=0x%04X pid=0x%04X hasOpenSession=%@", camera.name ?? "Unknown", camera.transportType ?? "nil", camera.usbVendorID, camera.usbProductID, camera.hasOpenSession ? "true" : "false"))
        Task { @MainActor in
            try? await Task.sleep(nanoseconds: 350_000_000)
            if self.activeCamera === camera && !self.isBusy {
                await self.runSafeReadOnlyProbe()
            }
        }
    }

    func stopScanning() {
        deviceBrowser?.stop()
        deviceBrowser?.delegate = nil
        deviceBrowser = nil
        isScanning = false
    }

    func openSession() async {
        lastErrorMessage = nil
        guard let camera = activeCamera else {
            let msg = PtpSessionError.noCameraConnected.localizedDescription
            lastStatusMessage = msg
            lastErrorMessage = msg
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
                let once = OnceFlag()
                self.openSessionContinuation = cont
                camera.requestOpenSession()
                Task { @MainActor in
                    try? await Task.sleep(nanoseconds: 12_000_000_000)
                    if once.tryClaim(), self.openSessionContinuation != nil {
                        self.openSessionContinuation = nil
                        cont.resume(throwing: PtpSessionError.sessionTimeout)
                    }
                }
            }
            isSessionOpen = true
            lastStatusMessage = "Session open with \(camera.name ?? "Camera")."
            log("ICDevice session opened.")
        } catch {
            let msg = "Failed to open session: \(error.localizedDescription)"
            lastStatusMessage = msg
            lastErrorMessage = msg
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

    private func handleSimulatedModeToggle() {
        guard activeCamera == nil else { return }
        if isSimulatedDemoMode {
            let profile = CameraCatalog.allProfiles.first(where: { $0.modelKey == demoCameraModelKey })
                ?? CameraCatalog.match(modelString: demoCameraModelKey, fallbackName: nil)
            discoveredCameraName = "Demo \(profile.displayName)"
            deviceModel = profile.modelKey
            deviceFirmware = "Demo"
            detectedProfile = profile
            maxDetectedSlots = profile.defaultMaxSlots
            supportsPtpCommands = true
            isSessionOpen = true
            usbModeCode = 6
            usbModeLabel = "USB RAW CONV./BACKUP RESTORE (Demo)"
            slots = (1...profile.defaultMaxSlots).compactMap { simulatedSlots[$0] }
            for s in slots where slotBackups[s.slot] == nil {
                slotBackups[s.slot] = s
            }
            lastStatusMessage = "Demo \(profile.displayName) ready (C1–C\(profile.defaultMaxSlots))."
            log("Simulated Demo \(profile.displayName) enabled (C1–C\(profile.defaultMaxSlots)).")
        } else {
            discoveredCameraName = nil
            deviceModel = nil
            deviceFirmware = nil
            detectedProfile = CameraCatalog.unknownGeneric
            supportsPtpCommands = false
            isSessionOpen = false
            usbModeCode = nil
            usbModeLabel = "Unknown"
            slots = []
            lastStatusMessage = "Ready to scan for USB camera."
            log("Simulated Demo \(detectedProfile.displayName) disabled.")
        }
    }

    // MARK: - Safe Read-Only Probe (GetDeviceInfo + Slots C1-C4)

    func runSafeReadOnlyProbe() async {
        lastErrorMessage = nil
        if activeCamera == nil && isSimulatedDemoMode {
            handleSimulatedModeToggle()
            return
        }
        guard !isBusy else { return }
        guard let camera = activeCamera else {
            let msg = PtpSessionError.noCameraConnected.localizedDescription
            lastStatusMessage = msg
            lastErrorMessage = msg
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
                let hexPreview = PtpWireCodec.hexString(infoRes.data, maxBytes: 24)
                log(String(format: "GetDeviceInfo resp=0x%04X dataLen=%d hex=[%@] (fallback profile: %@)", infoRes.code, infoRes.data.count, hexPreview, detectedProfile.displayName))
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
                    onSlotBackupCaptured?(state)
                }
            }
            slots = readSlots
            maxDetectedSlots = max(readSlots.count, 1)

            if let savedSelector {
                _ = try? await setPropU16(camera: camera, prop: PtpWireCodec.propSlotSelector, value: savedSelector)
            }

            if readSlots.isEmpty, let mode = usbModeCode, mode != 6 {
                let msg = "Camera connected in \(usbModeLabel). Switch camera USB mode to USB RAW CONV./BACKUP RESTORE to read/write slots C1–C7."
                lastStatusMessage = msg
                lastErrorMessage = msg
            } else if readSlots.isEmpty {
                let msg = "No custom slots (C1–C7) could be read from \(detectedProfile.displayName). Check USB Connection Mode = USB RAW CONV./BACKUP RESTORE."
                lastStatusMessage = msg
                lastErrorMessage = msg
            } else {
                lastStatusMessage = "Read \(readSlots.count) custom slots (C1–C\(maxDetectedSlots)) on \(detectedProfile.displayName)."
            }
        } catch {
            let msg = "Probe failed: \(error.localizedDescription)"
            lastStatusMessage = msg
            lastErrorMessage = msg
            log("Probe error: \(error.localizedDescription)")
        }
    }

    // MARK: - Write Recipe & Restore Backup

    func writeRecipe(_ recipe: FilmRecipe, customSlotName: String? = nil, toSlot slot: Int) async -> SlotWriteReport? {
        lastErrorMessage = nil
        let targetName = (customSlotName?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty == false)
            ? customSlotName!
            : recipe.name
        let maxAllowedSlot = max(maxDetectedSlots, detectedProfile.defaultMaxSlots)
        guard slot >= 1 && slot <= maxAllowedSlot else {
            let msg = "Slot C\(slot) is out of range for \(detectedProfile.displayName) (C1–C\(maxAllowedSlot))."
            lastStatusMessage = msg
            lastErrorMessage = msg
            log(msg)
            return nil
        }

        if activeCamera == nil && isSimulatedDemoMode {
            if slotBackups[slot] == nil, let existing = simulatedSlots[slot] {
                slotBackups[slot] = existing
                onSlotBackupCaptured?(existing)
            }
            let sanitized = String(targetName.prefix(detectedProfile.maxSlotNameLength))
            let writtenSim = PtpWireCodec.fallbackSimulation(for: recipe.simulation, on: detectedProfile)
            let updated = CameraSlotState(
                slot: slot,
                name: sanitized,
                simulation: writtenSim,
                settings: recipe.settings.normalized(for: writtenSim)
            )
            simulatedSlots[slot] = updated
            slots = (1...maxDetectedSlots).compactMap { simulatedSlots[$0] }
            let warnings = PtpWireCodec.buildWriteOperations(
                for: recipe,
                profile: detectedProfile,
                supportedProps: []
            ).skipped
            onTransferRecorded?(slot, sanitized, writtenSim, warnings)
            lastStatusMessage = warnings.isEmpty
                ? "Demo (\(detectedProfile.modelKey)): wrote '\(sanitized)' to C\(slot)."
                : "Demo (\(detectedProfile.modelKey)): wrote C\(slot) with warnings: \(warnings.joined(separator: ", "))"
            log("Demo write C\(slot) on \(detectedProfile.modelKey): '\(sanitized)' [\(writtenSim.displayName)]")
            return SlotWriteReport(slot: slot, warnings: warnings, verifiedState: updated)
        }

        guard let camera = activeCamera else {
            let msg = PtpSessionError.noCameraConnected.localizedDescription
            lastStatusMessage = msg
            lastErrorMessage = msg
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
                onSlotBackupCaptured?(current)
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

            let namePayload = PtpWireCodec.encodePtpString(
                targetName,
                fallback: "Recipe C\(slot)",
                maxLength: detectedProfile.maxSlotNameLength
            )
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
                let readbackDiffs = PtpWireCodec.isSemanticallyEqual(expected: recipe, actual: verified, profile: detectedProfile)
                for diff in readbackDiffs where !warnings.contains(where: { $0.localizedCaseInsensitiveContains(diff) }) {
                    warnings.append("Verify mismatch: \(diff)")
                }
            }

            if let savedSelector {
                _ = try? await setPropU16(camera: camera, prop: PtpWireCodec.propSlotSelector, value: savedSelector)
            }

            let writtenSim = verified?.simulation ?? PtpWireCodec.fallbackSimulation(for: recipe.simulation, on: detectedProfile)
            onTransferRecorded?(slot, targetName, writtenSim, warnings)
            lastStatusMessage = warnings.isEmpty
                ? "Wrote '\(targetName)' to C\(slot) and verified via read-back."
                : "Wrote C\(slot) with warnings: \(warnings.joined(separator: ", "))"
            return SlotWriteReport(slot: slot, warnings: warnings, verifiedState: verified)
        } catch {
            let msg = "Write failed: \(error.localizedDescription)"
            lastStatusMessage = msg
            lastErrorMessage = msg
            log("Write error: \(error.localizedDescription)")
            return nil
        }
    }

    @discardableResult
    func restoreBackup(forSlot slot: Int) async -> SlotWriteReport? {
        guard let backup = slotBackups[slot] else {
            let msg = "No backup captured for C\(slot) yet."
            lastStatusMessage = msg
            lastErrorMessage = msg
            return nil
        }
        log("Restoring backup for C\(slot) ('\(backup.name)')...")
        return await writeRecipe(backup.asFilmRecipe(), customSlotName: backup.name, toSlot: slot)
    }

    // MARK: - Shutter Count Read From Camera Memory

    func readShutterCountFromCamera(lang: AppLanguage) async -> (count: Int?, message: String) {
        if activeCamera == nil && isSimulatedDemoMode {
            let demoCount = 4280
            log("Demo shutter count read: \(demoCount)")
            return (
                demoCount,
                L10n.tr(
                    "Демо-режим: считано тестовое значение пробега затвора.",
                    "Demo mode: loaded simulated shutter count.",
                    lang: lang
                )
            )
        }
        guard let camera = activeCamera else {
            return (nil, L10n.tr("Камера не подключена.", "No camera connected.", lang: lang))
        }
        if !isSessionOpen {
            await openSession()
            guard isSessionOpen else {
                return (nil, L10n.tr("Не удалось открыть сессию с камерой.", "Could not open camera session.", lang: lang))
            }
        }

        isBusy = true
        defer { isBusy = false }

        let media = (camera.mediaFiles ?? [])
            .compactMap { $0 as? ICCameraFile }
            .filter { file in
                let name = (file.name ?? "").lowercased()
                return name.hasSuffix(".jpg") || name.hasSuffix(".jpeg") || name.hasSuffix(".raf")
            }
            .sorted {
                let d0 = $0.modificationDate ?? $0.creationDate ?? .distantPast
                let d1 = $1.modificationDate ?? $1.creationDate ?? .distantPast
                return d0 > d1
            }

        guard let latest = media.first else {
            log("readShutterCountFromCamera: camera exposed 0 media files in current USB mode (\(usbModeLabel)).")
            return (
                nil,
                L10n.tr(
                    "Камера в режиме USB RAW CONV./BACKUP RESTORE не открывает доступ к фото на SD-карте. Переключите её в USB CARD READER или выберите последнее оригинальное фото через «Из JPEG/RAF».",
                    "In USB RAW CONV./BACKUP RESTORE mode, the camera does not expose SD card photos to iOS. Switch to USB CARD READER or pick an original photo via 'JPEG/RAF'.",
                    lang: lang
                )
            )
        }

        let fileName = latest.name ?? "photo"
        log("Reading shutter count header from camera file '\(fileName)'...")
        guard let head = await readCameraFileBytes(latest, offset: 0, length: 262_144) else {
            return (
                nil,
                L10n.fmt(
                    "Не удалось прочитать EXIF-заголовок файла «%@» с камеры. Выберите фото вручную через «Из JPEG/RAF».",
                    "Could not read EXIF header of '%@' from camera. Pick the photo manually via 'JPEG/RAF'.",
                    lang: lang,
                    fileName
                )
            )
        }

        var parseData = head
        if head.count >= 92, String(data: head.subdata(in: 0..<16), encoding: .ascii) == "FUJIFILMCCD-RAW " {
            let jpegOffset = (Int64(head[0x54]) << 24)
                | (Int64(head[0x55]) << 16)
                | (Int64(head[0x56]) << 8)
                | Int64(head[0x57])
            if jpegOffset >= 16, jpegOffset <= 64 * 1024 * 1024,
               let rafJpeg = await readCameraFileBytes(latest, offset: off_t(jpegOffset), length: 262_144) {
                parseData = rafJpeg
            }
        }

        if let count = FujiMakerNotesParser.parseImageCount(fromData: parseData) {
            log("Shutter count parsed from camera file '\(fileName)': \(count)")
            return (
                count,
                L10n.fmt(
                    "Считано с камеры по файлу «%@».",
                    "Read from camera file '%@'.",
                    lang: lang,
                    fileName
                )
            )
        }

        return (
            nil,
            L10n.fmt(
                "В файле «%@» не найден тег ImageCount (0x1438). Выберите оригинальный JPEG/RAF через «Из JPEG/RAF».",
                "ImageCount tag (0x1438) not found in '%@'. Pick an original JPEG/RAF via 'JPEG/RAF'.",
                lang: lang,
                fileName
            )
        )
    }

    private func readCameraFileBytes(_ file: ICCameraFile, offset: off_t, length: off_t) async -> Data? {
        await withCheckedContinuation { cont in
            file.requestReadData(atOffset: offset, length: length) { data, error in
                if let error {
                    Task { @MainActor in
                        self.log("ICCameraFile read error: \(error.localizedDescription)")
                    }
                    cont.resume(returning: nil)
                    return
                }
                cont.resume(returning: data)
            }
        }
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
            "GrainDeck PTP Diagnostic Log",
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
        guard PtpWireCodec.allowedPtpOpcodes.contains(opCode) else {
            let msg = String(format: "Blocked unauthorized PTP opcode 0x%04X", opCode)
            log(msg)
            throw PtpSessionError.securityBlocked(msg)
        }
        if opCode == PtpWireCodec.opSetDevicePropValue {
            guard params.count == 1,
                  PtpWireCodec.allowedWritableProperties.contains(params[0]),
                  (outData?.count ?? 0) <= PtpWireCodec.maxPtpOutDataBytes else {
                let propHex = params.first.map { String(format: "0x%04X", $0) } ?? "none"
                let msg = "Blocked unauthorized SetDevicePropValue target \(propHex) (len=\(outData?.count ?? 0))"
                log(msg)
                throw PtpSessionError.securityBlocked(msg)
            }
        }

        for attempt in 0..<2 {
            txId &+= 1
            if txId == 0 { txId = 1 }
            let cmd = PtpWireCodec.buildCommandContainer(opCode: opCode, transactionID: txId, params: params)

            let (arg1, arg2): (Data, Data) = try await withCheckedThrowingContinuation { cont in
                let once = OnceFlag()
                camera.requestSendPTPCommand(cmd, outData: outData) { d1, d2, error in
                    guard once.tryClaim() else { return }
                    if let error {
                        cont.resume(throwing: error)
                        return
                    }
                    cont.resume(returning: (d1, d2))
                }
                Task { @MainActor in
                    try? await Task.sleep(nanoseconds: 10_000_000_000)
                    if once.tryClaim() {
                        cont.resume(throwing: PtpSessionError.commandTimeout(String(format: "0x%04X", opCode)))
                    }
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

    private func loadAndPruneLogs() {
        let cutoff = Date().addingTimeInterval(-86_400)
        if let data = try? Data(contentsOf: logFileURL),
           let decoded = try? JSONDecoder().decode([DiagnosticLogEntry].self, from: data) {
            let fresh = decoded.filter { $0.timestamp >= cutoff }
            logEntries = Array(fresh.suffix(400))
            logs = logEntries.map(\.line)
            if fresh.count != decoded.count {
                persistLogs()
            }
        }
    }

    private func persistLogs() {
        let snapshot = logEntries
        let url = logFileURL
        logIOQueue.async {
            guard let data = try? JSONEncoder().encode(snapshot) else { return }
            try? data.write(to: url, options: .atomic)
        }
    }

    private func log(_ message: String) {
        let now = Date()
        let cutoff = now.addingTimeInterval(-86_400)
        let ts = Self.timeFormatter.string(from: now)
        let line = "[\(ts)] \(message)"
        logEntries.removeAll { $0.timestamp < cutoff }
        logEntries.append(DiagnosticLogEntry(timestamp: now, line: line))
        if logEntries.count > 400 {
            logEntries.removeFirst(logEntries.count - 400)
        }
        logs = logEntries.map(\.line)
        #if DEBUG
        print("[GrainDeck] \(line)")
        fflush(stdout)
        #endif
        persistLogs()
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
            self.attachPhysicalCamera(camera)
        }
    }

    nonisolated func deviceBrowser(_ browser: ICDeviceBrowser, didRemove device: ICDevice, moreGoing: Bool) {
        Task { @MainActor in
            if device === self.activeCamera {
                if let cont = self.openSessionContinuation {
                    self.openSessionContinuation = nil
                    cont.resume(throwing: PtpSessionError.noCameraConnected)
                }
                self.activeCamera = nil
                self.isPhysicalCameraConnected = false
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
                self.slots = []
                self.lastStatusMessage = "Camera disconnected."
                self.log("Camera removed from browser.")
                if self.isSimulatedDemoMode {
                    self.handleSimulatedModeToggle()
                }
            }
        }
    }

    nonisolated func didRemove(_ device: ICDevice) {
        Task { @MainActor in
            if device === self.activeCamera {
                if let cont = self.openSessionContinuation {
                    self.openSessionContinuation = nil
                    cont.resume(throwing: PtpSessionError.noCameraConnected)
                }
                self.activeCamera = nil
                self.isPhysicalCameraConnected = false
                self.isSessionOpen = false
                self.log("ICDevice didRemove.")
            }
        }
    }

    nonisolated func device(_ device: ICDevice, didOpenSessionWithError error: Error?) {
        Task { @MainActor in
            if let cont = self.openSessionContinuation {
                self.openSessionContinuation = nil
                if let error {
                    cont.resume(throwing: error)
                } else {
                    cont.resume(returning: ())
                }
            }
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
