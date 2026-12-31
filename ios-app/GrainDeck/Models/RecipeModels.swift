import Foundation

enum FilmSimulation: String, CaseIterable, Codable, Identifiable {
    case provia = "PROVIA"
    case velvia = "VELVIA"
    case astia = "ASTIA"
    case proNegHi = "PRO_NEG_HI"
    case proNegStd = "PRO_NEG_STD"
    case monochrome = "MONOCHROME"
    case monochromeYe = "MONOCHROME_YE"
    case monochromeR = "MONOCHROME_R"
    case monochromeG = "MONOCHROME_G"
    case sepia = "SEPIA"
    case classicChrome = "CLASSIC_CHROME"
    case acros = "ACROS"
    case acrosYe = "ACROS_YE"
    case acrosR = "ACROS_R"
    case acrosG = "ACROS_G"
    case eterna = "ETERNA"
    case classicNeg = "CLASSIC_NEG"
    case eternaBleachBypass = "ETERNA_BLEACH_BYPASS"
    case nostalgicNeg = "NOSTALGIC_NEG"
    case realaAce = "REALA_ACE"

    var id: String { rawValue }

    var ptpCode: UInt16 {
        switch self {
        case .provia: return 1
        case .velvia: return 2
        case .astia: return 3
        case .proNegHi: return 4
        case .proNegStd: return 5
        case .monochrome: return 6
        case .monochromeYe: return 7
        case .monochromeR: return 8
        case .monochromeG: return 9
        case .sepia: return 10
        case .classicChrome: return 11
        case .acros: return 12
        case .acrosYe: return 13
        case .acrosR: return 14
        case .acrosG: return 15
        case .eterna: return 16
        case .classicNeg: return 17
        case .eternaBleachBypass: return 18
        case .nostalgicNeg: return 19
        case .realaAce: return 20
        }
    }

    var displayName: String {
        switch self {
        case .provia: return "PROVIA / Standard"
        case .velvia: return "Velvia / Vivid"
        case .astia: return "ASTIA / Soft"
        case .proNegHi: return "PRO Neg. Hi"
        case .proNegStd: return "PRO Neg. Std"
        case .monochrome: return "MONOCHROME"
        case .monochromeYe: return "MONOCHROME + Ye"
        case .monochromeR: return "MONOCHROME + R"
        case .monochromeG: return "MONOCHROME + G"
        case .sepia: return "SEPIA"
        case .classicChrome: return "CLASSIC CHROME"
        case .acros: return "ACROS"
        case .acrosYe: return "ACROS + Ye"
        case .acrosR: return "ACROS + R"
        case .acrosG: return "ACROS + G"
        case .eterna: return "ETERNA / Cinema"
        case .classicNeg: return "CLASSIC Neg."
        case .eternaBleachBypass: return "ETERNA BLEACH BYPASS"
        case .nostalgicNeg: return "NOSTALGIC Neg."
        case .realaAce: return "REALA ACE"
        }
    }

    var isMonochrome: Bool {
        switch self {
        case .monochrome, .monochromeYe, .monochromeR, .monochromeG, .sepia,
             .acros, .acrosYe, .acrosR, .acrosG:
            return true
        default:
            return false
        }
    }

    var supportsMonoToning: Bool {
        isMonochrome && self != .sepia
    }

    static func from(ptpCode: UInt16) -> FilmSimulation {
        allCases.first(where: { $0.ptpCode == ptpCode }) ?? .classicChrome
    }
}

enum DynamicRange: String, CaseIterable, Codable, Identifiable {
    case auto = "AUTO"
    case dr100 = "DR100"
    case dr200 = "DR200"
    case dr400 = "DR400"

    var id: String { rawValue }

    var ptpWire: UInt16 {
        switch self {
        case .auto: return 0xFFFF
        case .dr100: return 100
        case .dr200: return 200
        case .dr400: return 400
        }
    }

    var label: String {
        switch self {
        case .auto: return "Auto"
        case .dr100: return "DR100"
        case .dr200: return "DR200"
        case .dr400: return "DR400"
        }
    }

    static func from(ptpWire: UInt16) -> DynamicRange {
        allCases.first(where: { $0.ptpWire == ptpWire }) ?? .dr100
    }
}

enum DRangePriority: String, CaseIterable, Codable, Identifiable {
    case off = "OFF"
    case auto = "AUTO"
    case weak = "WEAK"
    case strong = "STRONG"

    var id: String { rawValue }

    var ptpWire: UInt16 {
        switch self {
        case .off: return 0
        case .auto: return 0x8000
        case .weak: return 1
        case .strong: return 2
        }
    }

    var label: String {
        switch self {
        case .off: return "Off"
        case .auto: return "Auto"
        case .weak: return "Weak"
        case .strong: return "Strong"
        }
    }

    static func from(ptpWire: UInt16) -> DRangePriority {
        allCases.first(where: { $0.ptpWire == ptpWire }) ?? .off
    }
}

enum WhiteBalanceMode: String, CaseIterable, Codable, Identifiable {
    case auto = "AUTO"
    case autoWhitePriority = "AUTO_WHITE_PRIORITY"
    case autoAmbiencePriority = "AUTO_AMBIENCE_PRIORITY"
    case daylight = "DAYLIGHT"
    case shade = "SHADE"
    case fluorescent1 = "FLUORESCENT_1"
    case fluorescent2 = "FLUORESCENT_2"
    case fluorescent3 = "FLUORESCENT_3"
    case incandescent = "INCANDESCENT"
    case underwater = "UNDERWATER"
    case colorTemp = "COLOR_TEMP"
    case custom1 = "CUSTOM_1"
    case custom2 = "CUSTOM_2"
    case custom3 = "CUSTOM_3"

    var id: String { rawValue }

    var ptpWire: UInt16 {
        switch self {
        case .auto: return 0x0002
        case .autoWhitePriority: return 0x8020
        case .autoAmbiencePriority: return 0x8021
        case .daylight: return 0x0004
        case .shade: return 0x8006
        case .fluorescent1: return 0x8001
        case .fluorescent2: return 0x8002
        case .fluorescent3: return 0x8003
        case .incandescent: return 0x0006
        case .underwater: return 0x0008
        case .colorTemp: return 0x8007
        case .custom1: return 0x8008
        case .custom2: return 0x8009
        case .custom3: return 0x800A
        }
    }

    var label: String {
        switch self {
        case .auto: return "Auto"
        case .autoWhitePriority: return "Auto (White Priority)"
        case .autoAmbiencePriority: return "Auto (Ambience)"
        case .daylight: return "Daylight"
        case .shade: return "Shade"
        case .fluorescent1: return "Fluorescent 1"
        case .fluorescent2: return "Fluorescent 2"
        case .fluorescent3: return "Fluorescent 3"
        case .incandescent: return "Incandescent"
        case .underwater: return "Underwater"
        case .colorTemp: return "Color Temp (K)"
        case .custom1: return "Custom 1"
        case .custom2: return "Custom 2"
        case .custom3: return "Custom 3"
        }
    }

    static func from(ptpWire: UInt16) -> WhiteBalanceMode {
        allCases.first(where: { $0.ptpWire == ptpWire }) ?? .auto
    }
}

enum GrainEffect: String, CaseIterable, Codable, Identifiable {
    case off = "OFF"
    case weakSmall = "WEAK_SMALL"
    case strongSmall = "STRONG_SMALL"
    case weakLarge = "WEAK_LARGE"
    case strongLarge = "STRONG_LARGE"

    var id: String { rawValue }

    var ptpWrite: UInt16 {
        switch self {
        case .off: return 1
        case .weakSmall: return 2
        case .strongSmall: return 3
        case .weakLarge: return 4
        case .strongLarge: return 5
        }
    }

    var label: String {
        switch self {
        case .off: return "Off"
        case .weakSmall: return "Weak / Small"
        case .strongSmall: return "Strong / Small"
        case .weakLarge: return "Weak / Large"
        case .strongLarge: return "Strong / Large"
        }
    }

    /// X-M5 firmware 1.30 returns 1, 6, or 7 when Grain Effect is Off.
    static func from(ptpRead: UInt16) -> GrainEffect {
        switch ptpRead {
        case 2: return .weakSmall
        case 3: return .strongSmall
        case 4: return .weakLarge
        case 5: return .strongLarge
        default: return .off
        }
    }
}

enum ColorChromeLevel: String, CaseIterable, Codable, Identifiable {
    case off = "OFF"
    case weak = "WEAK"
    case strong = "STRONG"

    var id: String { rawValue }

    var ptpWire: UInt16 {
        switch self {
        case .off: return 1
        case .weak: return 2
        case .strong: return 3
        }
    }

    var label: String {
        switch self {
        case .off: return "Off"
        case .weak: return "Weak"
        case .strong: return "Strong"
        }
    }

    static func from(ptpWire: UInt16) -> ColorChromeLevel {
        allCases.first(where: { $0.ptpWire == ptpWire }) ?? .off
    }
}

struct RecipeSettings: Codable, Equatable {
    var dynamicRange: DynamicRange
    var dRangePriority: DRangePriority
    var whiteBalance: WhiteBalanceMode
    var wbColorTemp: Int
    var wbShiftR: Int
    var wbShiftB: Int
    var highlight: Double
    var shadow: Double
    var color: Int
    var sharpness: Int
    var highIsoNR: Int
    var clarity: Int
    var grainEffect: GrainEffect
    var colorChromeEffect: ColorChromeLevel
    var colorChromeFxBlue: ColorChromeLevel
    var monoWC: Int
    var monoMG: Int
}

struct FilmRecipe: Codable, Identifiable, Equatable {
    let id: String
    var name: String
    var subtitle: String
    var description: String
    var simulation: FilmSimulation
    var settings: RecipeSettings
}

struct CameraSlotState: Identifiable, Equatable {
    let slot: Int
    var name: String
    var simulation: FilmSimulation
    var settings: RecipeSettings

    var id: Int { slot }
    var slotLabel: String { "C\(slot)" }

    func asFilmRecipe() -> FilmRecipe {
        FilmRecipe(
            id: "backup-c\(slot)",
            name: name.isEmpty ? "Backup C\(slot)" : name,
            subtitle: "Camera Slot C\(slot) Backup",
            description: "Restored from previous camera state.",
            simulation: simulation,
            settings: settings
        )
    }
}

struct SlotWriteReport: Equatable {
    let slot: Int
    let warnings: [String]
    let verifiedState: CameraSlotState?
}

enum SampleRecipes {
    /// Clean-room original sample presets (zero third-party film trademarks).
    static let builtIn: [FilmRecipe] = [
        FilmRecipe(
            id: "warm-daylight-400",
            name: "Warm Daylight 400",
            subtitle: "Everyday Golden Portrait & Travel",
            description: "Soft highlights, warm daylight balance, and gentle amber-teal separation suited for bright outdoor scenes.",
            simulation: .classicNeg,
            settings: RecipeSettings(
                dynamicRange: .dr400,
                dRangePriority: .off,
                whiteBalance: .daylight,
                wbColorTemp: 5500,
                wbShiftR: 3,
                wbShiftB: -5,
                highlight: -1.5,
                shadow: -0.5,
                color: 2,
                sharpness: -1,
                highIsoNR: -4,
                clarity: -1,
                grainEffect: .weakSmall,
                colorChromeEffect: .strong,
                colorChromeFxBlue: .weak,
                monoWC: 0,
                monoMG: 0
            )
        ),
        FilmRecipe(
            id: "editorial-urban-chrome",
            name: "Editorial Urban Chrome",
            subtitle: "Muted Street & Architecture",
            description: "Restrained saturation with crisp shadow depth and rich blues for overcast cityscapes and documentary frames.",
            simulation: .classicChrome,
            settings: RecipeSettings(
                dynamicRange: .dr200,
                dRangePriority: .off,
                whiteBalance: .autoAmbiencePriority,
                wbColorTemp: 5500,
                wbShiftR: 2,
                wbShiftB: -3,
                highlight: -1.0,
                shadow: 1.5,
                color: -2,
                sharpness: 0,
                highIsoNR: -4,
                clarity: 1,
                grainEffect: .weakSmall,
                colorChromeEffect: .strong,
                colorChromeFxBlue: .strong,
                monoWC: 0,
                monoMG: 0
            )
        ),
        FilmRecipe(
            id: "street-contrast-mono",
            name: "Street Contrast Mono",
            subtitle: "High-Contrast Monochrome",
            description: "Punchy black-and-white look with red-filter sky separation and tactile fine grain.",
            simulation: .acrosR,
            settings: RecipeSettings(
                dynamicRange: .dr200,
                dRangePriority: .off,
                whiteBalance: .daylight,
                wbColorTemp: 5500,
                wbShiftR: 0,
                wbShiftB: 0,
                highlight: 1.0,
                shadow: 2.0,
                color: 0,
                sharpness: 1,
                highIsoNR: -4,
                clarity: 2,
                grainEffect: .strongSmall,
                colorChromeEffect: .off,
                colorChromeFxBlue: .off,
                monoWC: 1,
                monoMG: 0
            )
        )
    ]
}
