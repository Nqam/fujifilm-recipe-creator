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

    var supportsAutoWbPriority: Bool {
        generation != .xProcessor3 && generation != .gfxClassic
    }

    var supportsMonoToning: Bool {
        generation != .xProcessor3 && generation != .gfxClassic
    }

    var maxSlotNameLength: Int {
        switch generation {
        case .xProcessor5, .gfxModern: return 25
        default: return 15
        }
    }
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

// MARK: - Recipe Camera Compatibility & Parameter Restrictions

struct RecipeParameterRestriction: Identifiable {
    let id: String
    let parameterName: String
    let valueLabel: String
    let isPartialLimitation: Bool
    let supportedModels: [String]
    let unsupportedModels: [String]
    let note: String
}

struct RecipeCompatibilityReport {
    let fullyCompatibleModels: [CameraModelProfile]
    let partiallyCompatibleModels: [CameraModelProfile]
    let restrictions: [RecipeParameterRestriction]
}

enum RecipeCompatibilityAnalyzer {
    static func analyze(_ recipe: FilmRecipe, lang: AppLanguage) -> RecipeCompatibilityReport {
        let profiles = CameraCatalog.allProfiles
        let s = recipe.settings
        var restrictions: [RecipeParameterRestriction] = []

        func check(
            id: String,
            name: String,
            value: String,
            isPartialLimitation: Bool = false,
            noteRu: String,
            noteEn: String,
            predicate: (CameraModelProfile) -> Bool
        ) {
            let ok = profiles.filter(predicate).map(\.modelKey)
            let bad = profiles.filter { !predicate($0) }.map(\.modelKey)
            guard !bad.isEmpty else { return }
            restrictions.append(
                RecipeParameterRestriction(
                    id: id,
                    parameterName: name,
                    valueLabel: value,
                    isPartialLimitation: isPartialLimitation,
                    supportedModels: ok,
                    unsupportedModels: bad,
                    note: L10n.tr(noteRu, noteEn, lang: lang)
                )
            )
        }

        check(
            id: "sim",
            name: L10n.tr("Симуляция плёнки", "Film Simulation", lang: lang),
            value: recipe.simulation.displayName,
            isPartialLimitation: false,
            noteRu: "Профиль «\(recipe.simulation.displayName)» не поддерживается на указанных ниже камерах (при записи будет заменён на ближайшую совместимую симуляцию).",
            noteEn: "Film simulation '\(recipe.simulation.displayName)' is not available on the cameras listed below (falls back to the closest supported simulation on write)."
        ) { $0.supportedSimulations.contains(recipe.simulation) }

        if s.clarity != 0 {
            check(
                id: "clarity",
                name: "Clarity",
                value: "\(s.clarity > 0 ? "+" : "")\(s.clarity)",
                isPartialLimitation: false,
                noteRu: "Параметр Clarity не поддерживается на указанных ниже камерах и будет пропущен при записи.",
                noteEn: "Clarity is not supported on the cameras listed below and will be skipped when writing."
            ) { $0.supportsClarity }
        }

        if !recipe.simulation.isMonochrome && s.colorChromeEffect != .off {
            check(
                id: "cc",
                name: "Color Chrome Effect",
                value: s.colorChromeEffect.label,
                isPartialLimitation: false,
                noteRu: "Color Chrome Effect не поддерживается на указанных ниже камерах и будет пропущен при записи.",
                noteEn: "Color Chrome Effect is not supported on the cameras listed below and will be skipped when writing."
            ) { $0.supportsColorChrome }
        }

        if !recipe.simulation.isMonochrome && s.colorChromeFxBlue != .off {
            check(
                id: "ccb",
                name: "Color Chrome FX Blue",
                value: s.colorChromeFxBlue.label,
                isPartialLimitation: false,
                noteRu: "Color Chrome FX Blue не поддерживается на указанных ниже камерах и будет пропущен при записи.",
                noteEn: "Color Chrome FX Blue is not supported on the cameras listed below and will be skipped when writing."
            ) { $0.supportsColorChromeFxBlue }
        }

        if s.grainEffect != .off {
            check(
                id: "grain_size",
                name: "Grain Effect (Size)",
                value: s.grainEffect.label,
                isPartialLimitation: true,
                noteRu: "На указанных ниже камерах выбор размера зерна (Small/Large) недоступен — применяется только сила зерна (Weak/Strong).",
                noteEn: "Grain size selection (Small/Large) is unavailable on the cameras listed below; only roughness (Weak/Strong) is applied."
            ) { $0.supportsGrainSize }
        }

        let hasHalfStep = abs(s.highlight.truncatingRemainder(dividingBy: 1.0)) > 0.01
            || abs(s.shadow.truncatingRemainder(dividingBy: 1.0)) > 0.01
        if hasHalfStep {
            check(
                id: "half_step",
                name: "Highlight / Shadow (±0.5)",
                value: String(format: "H %+.1f / S %+.1f", s.highlight, s.shadow),
                isPartialLimitation: true,
                noteRu: "На указанных ниже камерах шаг 0.5 для светов и теней не поддерживается — значения автоматически округляются до целых.",
                noteEn: "Half-step (0.5) Highlight/Shadow tuning is not supported on the cameras listed below; values are rounded to whole steps."
            ) { $0.supportsHalfStepTone }
        }

        if s.dRangePriority != .off {
            check(
                id: "dr_prio",
                name: "D-Range Priority",
                value: s.dRangePriority.label,
                isPartialLimitation: false,
                noteRu: "D-Range Priority не поддерживается на указанных ниже камерах и будет пропущен при записи.",
                noteEn: "D-Range Priority is not supported on the cameras listed below and will be skipped when writing."
            ) { $0.supportsDRangePriority }
        }

        if s.whiteBalance == .autoWhitePriority || s.whiteBalance == .autoAmbiencePriority {
            check(
                id: "wb_prio",
                name: L10n.tr("Приоритет авто ББ", "Auto WB Priority", lang: lang),
                value: s.whiteBalance.label,
                isPartialLimitation: true,
                noteRu: "На указанных ниже камерах приоритет авто-ББ (White/Ambience) не поддерживается — при записи используется обычный Auto.",
                noteEn: "Auto WB Priority (White/Ambience) is not supported on the cameras listed below; standard Auto WB is written instead."
            ) { $0.supportsAutoWbPriority }
        }

        if recipe.simulation.isMonochrome && recipe.simulation.supportsMonoToning && (s.monoWC != 0 || s.monoMG != 0) {
            check(
                id: "mono_tone",
                name: "Monochromatic Color (WC/MG)",
                value: "WC \(s.monoWC) / MG \(s.monoMG)",
                isPartialLimitation: false,
                noteRu: "Тонирование Ч/Б (WC/MG) не поддерживается на указанных ниже камерах и будет пропущено при записи.",
                noteEn: "Monochromatic Color (WC/MG) toning is not supported on the cameras listed below and will be skipped when writing."
            ) { $0.supportsMonoToning }
        }

        let fullyCompatible = profiles.filter { profile in
            restrictions.allSatisfy { $0.supportedModels.contains(profile.modelKey) }
        }
        let partiallyCompatible = profiles.filter { profile in
            !restrictions.allSatisfy { $0.supportedModels.contains(profile.modelKey) }
        }

        return RecipeCompatibilityReport(
            fullyCompatibleModels: fullyCompatible,
            partiallyCompatibleModels: partiallyCompatible,
            restrictions: restrictions
        )
    }

    static func warnings(for recipe: FilmRecipe, on profile: CameraModelProfile, lang: AppLanguage) -> [String] {
        let report = analyze(recipe, lang: lang)
        return report.restrictions
            .filter { !$0.supportedModels.contains(profile.modelKey) }
            .map { "\($0.parameterName) (\($0.valueLabel))" }
    }
}
