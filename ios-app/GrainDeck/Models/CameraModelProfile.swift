import Foundation

enum CameraProcessorGeneration: String, CaseIterable {
    case xProcessor5 = "X-Processor 5 (X-Trans V)"
    case xProcessor4Late = "X-Processor 4 Late (X-Trans IV)"
    case xProcessor4Early = "X-Processor 4 Early (X-Trans IV)"
    case xProcessor3 = "X-Processor Pro (X-Trans III)"
    case gfxModern = "GFX Medium Format (Modern)"
    case gfxClassic = "GFX Medium Format (Classic)"
    case unknown = "Fujifilm X/GFX (Generic)"
}

struct CameraModelProfile: Identifiable, Equatable {
    let modelKey: String
    let displayName: String
    let generation: CameraProcessorGeneration
    let defaultMaxSlots: Int
    let supportsUsbPtpWrite: Bool
    let supportsClarity: Bool
    let supportsColorChrome: Bool
    let supportsColorChromeFxBlue: Bool
    let supportsGrainSize: Bool
    let supportsHalfStepTone: Bool
    let supportsDRangePriority: Bool
    let supportedSimulations: Set<FilmSimulation>
    let usbMenuHint: String

    var id: String { modelKey }
}

enum CameraCatalog {
    private static let allSimulations: Set<FilmSimulation> = Set(FilmSimulation.allCases)

    private static let xProc5MinusRealaSimulations: Set<FilmSimulation> = Set(
        FilmSimulation.allCases.filter { $0 != .realaAce }
    )

    private static let xProc4LateSimulations: Set<FilmSimulation> = Set(
        FilmSimulation.allCases.filter { $0 != .realaAce && $0 != .nostalgicNeg }
    )

    private static let xProc4EarlySimulations: Set<FilmSimulation> = [
        .provia, .velvia, .astia, .proNegHi, .proNegStd,
        .monochrome, .monochromeYe, .monochromeR, .monochromeG, .sepia,
        .classicChrome, .acros, .acrosYe, .acrosR, .acrosG, .eterna
    ]

    private static let xProc3Simulations: Set<FilmSimulation> = [
        .provia, .velvia, .astia, .proNegHi, .proNegStd,
        .monochrome, .monochromeYe, .monochromeR, .monochromeG, .sepia,
        .classicChrome, .acros, .acrosYe, .acrosR, .acrosG
    ]

    private static let modernHint = "MENU/OK → Network/USB Setting → CONNECTION MODE → USB RAW CONV./BACKUP RESTORE; USB POWER SUPPLY/COMM SETTING → AUTO"
    private static let classicHint = "MENU/OK → Set Up (Wrench) → Connection Setting → PC Connection Mode → USB RAW CONV./BACKUP RESTORE"

    static let allProfiles: [CameraModelProfile] = [
        // MARK: - X-Processor 5 (7 slots)
        makeProfile("X-T5", "Fujifilm X-T5", .xProcessor5, 7, allSimulations, modernHint),
        makeProfile("X-T50", "Fujifilm X-T50", .xProcessor5, 7, allSimulations, modernHint),
        makeProfile("X-H2", "Fujifilm X-H2", .xProcessor5, 7, allSimulations, modernHint),
        makeProfile("X-H2S", "Fujifilm X-H2S", .xProcessor5, 7, allSimulations, modernHint),
        makeProfile("X100VI", "Fujifilm X100VI", .xProcessor5, 7, allSimulations, modernHint),
        makeProfile("X-E5", "Fujifilm X-E5", .xProcessor5, 7, allSimulations, modernHint),
        makeProfile("X-T30 III", "Fujifilm X-T30 III", .xProcessor5, 7, allSimulations, modernHint),

        // MARK: - X-Processor 5 (4 slots)
        makeProfile("X-M5", "Fujifilm X-M5", .xProcessor5, 4, allSimulations, modernHint),
        makeProfile("X-S20", "Fujifilm X-S20", .xProcessor5, 4, xProc5MinusRealaSimulations, modernHint),

        // MARK: - X-Processor 4 Late (7 slots)
        makeProfile("X-T4", "Fujifilm X-T4", .xProcessor4Late, 7, xProc4LateSimulations, modernHint),
        makeProfile("X100V", "Fujifilm X100V", .xProcessor4Late, 7, xProc4LateSimulations, modernHint),
        makeProfile("X-Pro3", "Fujifilm X-Pro3", .xProcessor4Late, 7, xProc4LateSimulations, modernHint),
        makeProfile("X-E4", "Fujifilm X-E4", .xProcessor4Late, 7, xProc4LateSimulations, modernHint),
        makeProfile("X-T30 II", "Fujifilm X-T30 II", .xProcessor4Late, 7, xProc4LateSimulations, modernHint),

        // MARK: - X-Processor 4 Late (4 slots)
        makeProfile("X-S10", "Fujifilm X-S10", .xProcessor4Late, 4, xProc4LateSimulations, modernHint),

        // MARK: - X-Processor 4 Early (7 slots, no Clarity / no FX Blue / no Grain Size)
        CameraModelProfile(
            modelKey: "X-T3",
            displayName: "Fujifilm X-T3",
            generation: .xProcessor4Early,
            defaultMaxSlots: 7,
            supportsUsbPtpWrite: true,
            supportsClarity: false,
            supportsColorChrome: true,
            supportsColorChromeFxBlue: false,
            supportsGrainSize: false,
            supportsHalfStepTone: true,
            supportsDRangePriority: true,
            supportedSimulations: xProc4EarlySimulations,
            usbMenuHint: classicHint
        ),
        CameraModelProfile(
            modelKey: "X-T30",
            displayName: "Fujifilm X-T30",
            generation: .xProcessor4Early,
            defaultMaxSlots: 7,
            supportsUsbPtpWrite: true,
            supportsClarity: false,
            supportsColorChrome: true,
            supportsColorChromeFxBlue: false,
            supportsGrainSize: false,
            supportsHalfStepTone: true,
            supportsDRangePriority: true,
            supportedSimulations: xProc4EarlySimulations,
            usbMenuHint: classicHint
        ),

        // MARK: - X-Processor Pro / X-Trans III (7 slots, whole-step tones)
        makeXTrans3("X-H1", "Fujifilm X-H1"),
        makeXTrans3("X-T2", "Fujifilm X-T2"),
        makeXTrans3("X-Pro2", "Fujifilm X-Pro2"),
        makeXTrans3("X-T20", "Fujifilm X-T20"),
        makeXTrans3("X-E3", "Fujifilm X-E3"),
        makeXTrans3("X100F", "Fujifilm X100F"),

        // MARK: - GFX Medium Format
        makeProfile("GFX100 II", "Fujifilm GFX100 II", .gfxModern, 6, allSimulations, modernHint),
        makeProfile("GFX100S II", "Fujifilm GFX100S II", .gfxModern, 6, allSimulations, modernHint),
        makeProfile("GFX100S", "Fujifilm GFX100S", .gfxModern, 6, xProc5MinusRealaSimulations, modernHint),
        makeProfile("GFX100R", "Fujifilm GFX100R", .gfxModern, 6, allSimulations, modernHint),
        makeProfile("GFX 50S II", "Fujifilm GFX 50S II", .gfxModern, 6, xProc4LateSimulations, modernHint),
        CameraModelProfile(
            modelKey: "GFX 50R",
            displayName: "Fujifilm GFX 50R",
            generation: .gfxClassic,
            defaultMaxSlots: 7,
            supportsUsbPtpWrite: true,
            supportsClarity: false,
            supportsColorChrome: true,
            supportsColorChromeFxBlue: false,
            supportsGrainSize: false,
            supportsHalfStepTone: false,
            supportsDRangePriority: true,
            supportedSimulations: xProc3Simulations,
            usbMenuHint: classicHint
        )
    ]

    static let unknownGeneric = CameraModelProfile(
        modelKey: "GENERIC",
        displayName: "Fujifilm X/GFX Camera",
        generation: .unknown,
        defaultMaxSlots: 7,
        supportsUsbPtpWrite: true,
        supportsClarity: true,
        supportsColorChrome: true,
        supportsColorChromeFxBlue: true,
        supportsGrainSize: true,
        supportsHalfStepTone: true,
        supportsDRangePriority: true,
        supportedSimulations: allSimulations,
        usbMenuHint: modernHint
    )

    /// Matches longest normalized model key first (e.g. "X-T30 II" before "X-T30" and "X-T3").
    static func match(modelString: String?, fallbackName: String?) -> CameraModelProfile {
        let candidates = [modelString, fallbackName].compactMap { $0 }
        let sorted = allProfiles.sorted { normalize($0.modelKey).count > normalize($1.modelKey).count }
        for raw in candidates {
            let norm = normalize(raw)
            if norm.isEmpty { continue }
            if let hit = sorted.first(where: { norm.contains(normalize($0.modelKey)) }) {
                return hit
            }
        }
        return unknownGeneric
    }

    private static func normalize(_ s: String) -> String {
        s.uppercased()
            .replacingOccurrences(of: "-", with: "")
            .replacingOccurrences(of: " ", with: "")
    }

    private static func makeProfile(
        _ key: String,
        _ name: String,
        _ gen: CameraProcessorGeneration,
        _ slots: Int,
        _ sims: Set<FilmSimulation>,
        _ hint: String
    ) -> CameraModelProfile {
        CameraModelProfile(
            modelKey: key,
            displayName: name,
            generation: gen,
            defaultMaxSlots: slots,
            supportsUsbPtpWrite: true,
            supportsClarity: true,
            supportsColorChrome: true,
            supportsColorChromeFxBlue: true,
            supportsGrainSize: true,
            supportsHalfStepTone: true,
            supportsDRangePriority: true,
            supportedSimulations: sims,
            usbMenuHint: hint
        )
    }

    private static func makeXTrans3(_ key: String, _ name: String) -> CameraModelProfile {
        CameraModelProfile(
            modelKey: key,
            displayName: name,
            generation: .xProcessor3,
            defaultMaxSlots: 7,
            supportsUsbPtpWrite: true,
            supportsClarity: false,
            supportsColorChrome: false,
            supportsColorChromeFxBlue: false,
            supportsGrainSize: false,
            supportsHalfStepTone: false,
            supportsDRangePriority: false,
            supportedSimulations: xProc3Simulations,
            usbMenuHint: classicHint
        )
    }
}
