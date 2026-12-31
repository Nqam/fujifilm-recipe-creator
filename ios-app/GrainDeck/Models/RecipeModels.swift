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

    var shortName: String {
        switch self {
        case .provia: return "Provia"
        case .velvia: return "Velvia"
        case .astia: return "Astia"
        case .proNegHi: return "PRO Neg. Hi"
        case .proNegStd: return "PRO Neg. Std"
        case .monochrome: return "Monochrome"
        case .monochromeYe: return "Mono+Ye"
        case .monochromeR: return "Mono+R"
        case .monochromeG: return "Mono+G"
        case .sepia: return "Sepia"
        case .classicChrome: return "Classic Chrome"
        case .acros: return "Acros"
        case .acrosYe: return "Acros+Ye"
        case .acrosR: return "Acros+R"
        case .acrosG: return "Acros+G"
        case .eterna: return "Eterna"
        case .classicNeg: return "Classic Neg."
        case .eternaBleachBypass: return "Bleach Bypass"
        case .nostalgicNeg: return "Nostalgic Neg."
        case .realaAce: return "Reala Ace"
        }
    }

    func description(lang: AppLanguage) -> String {
        switch self {
        case .provia:
            return L10n.tr("Стандартная естественная цветопередача", "Standard natural color reproduction", lang: lang)
        case .velvia:
            return L10n.tr("Насыщенные цвета и высокий контраст для пейзажей", "Rich saturation and high contrast for landscapes", lang: lang)
        case .astia:
            return L10n.tr("Мягкий контраст и деликатные оттенки кожи", "Soft contrast with smooth skin tones", lang: lang)
        case .proNegHi:
            return L10n.tr("Портретный профиль с повышенным контрастом", "Portrait profile with crisp contrast", lang: lang)
        case .proNegStd:
            return L10n.tr("Мягкие нейтральные тона для студийного портрета", "Soft neutral tones for studio portraits", lang: lang)
        case .monochrome:
            return L10n.tr("Классический чёрно-белый режим", "Classic black-and-white monochrome", lang: lang)
        case .monochromeYe:
            return L10n.tr("Ч/Б с жёлтым фильтром", "Monochrome with yellow filter", lang: lang)
        case .monochromeR:
            return L10n.tr("Ч/Б с красным фильтром для драматичного неба", "Monochrome with red filter for dramatic skies", lang: lang)
        case .monochromeG:
            return L10n.tr("Ч/Б с зелёным фильтром для портретов и листвы", "Monochrome with green filter for portraits & foliage", lang: lang)
        case .sepia:
            return L10n.tr("Тёплая винтажная сепия", "Warm vintage sepia tone", lang: lang)
        case .classicChrome:
            return L10n.tr("Приглушённые цвета и глубокие тени в стиле документального кино", "Muted tones and deep shadows with documentary character", lang: lang)
        case .acros:
            return L10n.tr("Премиальная Ч/Б эмуляция с богатой текстурой зерна", "Fine-grain monochrome with rich micro-contrast", lang: lang)
        case .acrosYe:
            return L10n.tr("ACROS с жёлтым фильтром", "ACROS with yellow filter", lang: lang)
        case .acrosR:
            return L10n.tr("ACROS с красным фильтром для высокого контраста", "ACROS with red filter for bold contrast", lang: lang)
        case .acrosG:
            return L10n.tr("ACROS с зелёным фильтром для мягких тонов кожи", "ACROS with green filter for gentle skin tones", lang: lang)
        case .eterna:
            return L10n.tr("Кинематографичный профиль с мягким контрастом и широкими тенями", "Cinema profile with subdued saturation and wide shadows", lang: lang)
        case .classicNeg:
            return L10n.tr("Аналоговая плёнка с выразительным контрастом и цветовыми сдвигами", "Classic negative look with punchy contrast and color separation", lang: lang)
        case .eternaBleachBypass:
            return L10n.tr("Высокий контраст и низкая насыщенность с металлическим оттенком", "High-contrast silver-retention bleach bypass look", lang: lang)
        case .nostalgicNeg:
            return L10n.tr("Янтарные света и глубокие насыщенные тени в стиле 70-х", "Amber highlights and rich shadows inspired by 70s color", lang: lang)
        case .realaAce:
            return L10n.tr("Точная цветопередача с плотным тональным контрастом", "True-to-life color with crisp tonal depth", lang: lang)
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

    static func from(idOrName raw: String) -> FilmSimulation {
        let norm = raw.trimmingCharacters(in: .whitespacesAndNewlines)
            .uppercased()
            .replacingOccurrences(of: " ", with: "_")
            .replacingOccurrences(of: ".", with: "")
            .replacingOccurrences(of: "+", with: "_")
        return allCases.first(where: {
            $0.rawValue == norm ||
            $0.displayName.caseInsensitiveCompare(raw.trimmingCharacters(in: .whitespacesAndNewlines)) == .orderedSame ||
            $0.shortName.caseInsensitiveCompare(raw.trimmingCharacters(in: .whitespacesAndNewlines)) == .orderedSame
        }) ?? .classicChrome
    }
}

enum RecipeCategory: String, CaseIterable, Codable, Identifiable {
    case cityArchitecture = "city-architecture"
    case natureLandscape = "nature-landscape"
    case portrait = "portrait"
    case street = "street"
    case travel = "travel"
    case foodDrinks = "food-drinks"
    case sunsetsSunrises = "sunsets-sunrises"
    case night = "night"
    case interiors = "interiors"
    case transportTech = "transport-tech"
    case blackAndWhite = "black-and-white"
    case universal = "universal"

    var id: String { rawValue }

    func title(lang: AppLanguage) -> String {
        switch self {
        case .cityArchitecture: return L10n.tr("Город и архитектура", "City & Architecture", lang: lang)
        case .natureLandscape: return L10n.tr("Природа и пейзажи", "Nature & Landscapes", lang: lang)
        case .portrait: return L10n.tr("Портреты", "Portraits", lang: lang)
        case .street: return L10n.tr("Уличная фотография", "Street Photography", lang: lang)
        case .travel: return L10n.tr("Путешествия", "Travel", lang: lang)
        case .foodDrinks: return L10n.tr("Еда и напитки", "Food & Drinks", lang: lang)
        case .sunsetsSunrises: return L10n.tr("Закаты и рассветы", "Sunsets & Sunrises", lang: lang)
        case .night: return L10n.tr("Ночная фотография", "Night Photography", lang: lang)
        case .interiors: return L10n.tr("Интерьеры", "Interiors", lang: lang)
        case .transportTech: return L10n.tr("Транспорт и техника", "Transport & Tech", lang: lang)
        case .blackAndWhite: return L10n.tr("Монохромная", "Monochrome", lang: lang)
        case .universal: return L10n.tr("Универсальные", "Universal", lang: lang)
        }
    }

    var colorTempGroup: String {
        switch self {
        case .portrait, .travel, .foodDrinks, .sunsetsSunrises, .interiors: return "warm"
        case .night: return "cool"
        default: return "neutral"
        }
    }

    var styleGroup: String {
        switch self {
        case .cityArchitecture: return "urban"
        case .natureLandscape, .portrait, .foodDrinks, .interiors: return "natural"
        case .street, .night, .transportTech: return "cinematic"
        case .travel, .sunsetsSunrises: return "vibrant"
        case .blackAndWhite: return "monochrome"
        case .universal: return "vintage"
        }
    }

    var galleryFiles: [String] {
        let existing = (1...10).compactMap { idx -> String? in
            let name = String(format: "%@-%02d", rawValue, idx)
            if Bundle.main.url(forResource: name, withExtension: "jpg", subdirectory: "Previews") != nil
                || Bundle.main.url(forResource: name, withExtension: "jpg") != nil {
                return "\(name).jpg"
            }
            return nil
        }
        return existing.isEmpty ? ["\(rawValue)-01.jpg", "\(rawValue)-02.jpg"] : existing
    }

    var defaultPreviewFile: String {
        "\(rawValue)-01.jpg"
    }

    /// Matches Android's buildCategoryMatchedPreviewAssets: 3 from recipe's category + 2 from other categories.
    /// Guarantees index 0 matches `recipe.previewAsset` so the list thumbnail and first detail slide are identical.
    static func buildCategoryMatchedPreviewAssets(for recipe: FilmRecipe) -> [String] {
        let primary = recipe.categoryEnum
        let primaryGallery = primary.galleryFiles
        let seed = abs(recipe.id.utf8.reduce(0) { ($0 &* 31) &+ Int($1) })

        var result: [String] = []
        if !recipe.previewAsset.isEmpty {
            result.append(recipe.previewAsset)
        }
        for i in 0..<primaryGallery.count {
            if result.count >= 3 { break }
            let item = primaryGallery[(i + seed) % primaryGallery.count]
            if !result.contains(item) { result.append(item) }
        }

        let others = allCases.filter { $0 != primary }
        if !others.isEmpty {
            let o1 = others[seed % others.count].galleryFiles
            let f1 = o1[seed % o1.count]
            if !result.contains(f1) { result.append(f1) }

            let o2 = others[(seed + 3) % others.count].galleryFiles
            let f2 = o2[(seed + 1) % o2.count]
            if !result.contains(f2) { result.append(f2) }
        }

        if result.count < 5 {
            for f in primaryGallery where !result.contains(f) {
                result.append(f)
                if result.count >= 5 { break }
            }
        }
        return result
    }

    static func from(id: String) -> RecipeCategory {
        let norm = id.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if let direct = allCases.first(where: { $0.rawValue == norm }) {
            return direct
        }
        switch norm {
        case "urban": return .cityArchitecture
        case "landscape", "natural": return .natureLandscape
        case "cool": return .night
        case "warm": return .sunsetsSunrises
        default: return .universal
        }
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

struct RecipeSettings: Codable, Equatable, Hashable {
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

    enum CodingKeys: String, CodingKey {
        case dynamicRange = "dynamic_range"
        case dRangePriority = "d_range_priority"
        case whiteBalance = "white_balance"
        case wbColorTemp = "wb_color_temp"
        case wbShiftR = "wb_shift_r"
        case wbShiftB = "wb_shift_b"
        case highlight
        case shadow
        case color
        case sharpness
        case highIsoNR = "high_iso_nr"
        case clarity
        case grainEffect = "grain_effect"
        case colorChromeEffect = "color_chrome_effect"
        case colorChromeFxBlue = "color_chrome_fx_blue"
        case monoWC = "mono_wc"
        case monoMG = "mono_mg"
    }

    init(
        dynamicRange: DynamicRange = .dr100,
        dRangePriority: DRangePriority = .off,
        whiteBalance: WhiteBalanceMode = .daylight,
        wbColorTemp: Int = 5500,
        wbShiftR: Int = 0,
        wbShiftB: Int = 0,
        highlight: Double = 0.0,
        shadow: Double = 0.0,
        color: Int = 0,
        sharpness: Int = 0,
        highIsoNR: Int = 0,
        clarity: Int = 0,
        grainEffect: GrainEffect = .off,
        colorChromeEffect: ColorChromeLevel = .off,
        colorChromeFxBlue: ColorChromeLevel = .off,
        monoWC: Int = 0,
        monoMG: Int = 0
    ) {
        self.dynamicRange = dynamicRange
        self.dRangePriority = dRangePriority
        self.whiteBalance = whiteBalance
        self.wbColorTemp = wbColorTemp
        self.wbShiftR = wbShiftR
        self.wbShiftB = wbShiftB
        self.highlight = highlight
        self.shadow = shadow
        self.color = color
        self.sharpness = sharpness
        self.highIsoNR = highIsoNR
        self.clarity = clarity
        self.grainEffect = grainEffect
        self.colorChromeEffect = colorChromeEffect
        self.colorChromeFxBlue = colorChromeFxBlue
        self.monoWC = monoWC
        self.monoMG = monoMG
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.dynamicRange = (try? c.decode(DynamicRange.self, forKey: .dynamicRange)) ?? .dr100
        self.dRangePriority = (try? c.decode(DRangePriority.self, forKey: .dRangePriority)) ?? .off
        self.whiteBalance = (try? c.decode(WhiteBalanceMode.self, forKey: .whiteBalance)) ?? .daylight
        self.wbColorTemp = (try? c.decode(Int.self, forKey: .wbColorTemp)) ?? 5500
        self.wbShiftR = (try? c.decode(Int.self, forKey: .wbShiftR)) ?? 0
        self.wbShiftB = (try? c.decode(Int.self, forKey: .wbShiftB)) ?? 0
        self.highlight = (try? c.decode(Double.self, forKey: .highlight)) ?? 0.0
        self.shadow = (try? c.decode(Double.self, forKey: .shadow)) ?? 0.0
        self.color = (try? c.decode(Int.self, forKey: .color)) ?? 0
        self.sharpness = (try? c.decode(Int.self, forKey: .sharpness)) ?? 0
        self.highIsoNR = (try? c.decode(Int.self, forKey: .highIsoNR)) ?? 0
        self.clarity = (try? c.decode(Int.self, forKey: .clarity)) ?? 0
        self.grainEffect = (try? c.decode(GrainEffect.self, forKey: .grainEffect)) ?? .off
        self.colorChromeEffect = (try? c.decode(ColorChromeLevel.self, forKey: .colorChromeEffect)) ?? .off
        self.colorChromeFxBlue = (try? c.decode(ColorChromeLevel.self, forKey: .colorChromeFxBlue)) ?? .off
        self.monoWC = (try? c.decode(Int.self, forKey: .monoWC)) ?? 0
        self.monoMG = (try? c.decode(Int.self, forKey: .monoMG)) ?? 0
    }

    static let `default` = RecipeSettings()

    func normalized(for simulation: FilmSimulation) -> RecipeSettings {
        var copy = self
        copy.wbColorTemp = max(2500, min(10000, ((wbColorTemp + 5) / 10) * 10))
        copy.wbShiftR = max(-9, min(9, wbShiftR))
        copy.wbShiftB = max(-9, min(9, wbShiftB))
        copy.highlight = max(-2.0, min(4.0, (highlight * 2.0).rounded() / 2.0))
        copy.shadow = max(-2.0, min(4.0, (shadow * 2.0).rounded() / 2.0))
        copy.color = simulation.isMonochrome ? 0 : max(-4, min(4, color))
        copy.sharpness = max(-4, min(4, sharpness))
        copy.highIsoNR = max(-4, min(4, highIsoNR))
        copy.clarity = max(-5, min(5, clarity))
        if simulation.supportsMonoToning {
            copy.monoWC = max(-18, min(18, monoWC))
            copy.monoMG = max(-18, min(18, monoMG))
        } else {
            copy.monoWC = 0
            copy.monoMG = 0
        }
        return copy
    }
}

struct FilmRecipe: Codable, Identifiable, Equatable, Hashable {
    let id: String
    var name: String
    var subtitle: String
    var description: String
    var cameraModels: [String]
    var category: String
    var tags: [String]
    var author: String
    var version: Int
    var simulation: FilmSimulation
    var settings: RecipeSettings
    var previewAsset: String
    var createdAt: String
    var updatedAt: String
    var isUserCreated: Bool
    var isFavorite: Bool

    var categoryEnum: RecipeCategory {
        RecipeCategory.from(id: category)
    }

    enum CodingKeys: String, CodingKey {
        case id
        case name
        case subtitle
        case description
        case cameraModels = "camera_models"
        case category
        case tags
        case author
        case version
        case simulation
        case settings
        case previewAsset = "preview"
        case createdAt = "created_at"
        case updatedAt = "updated_at"
        case isUserCreated = "is_user_created"
        case isFavorite = "is_favorite"
    }

    init(
        id: String,
        name: String,
        subtitle: String = "",
        description: String = "",
        cameraModels: [String] = ["Fujifilm X-M5"],
        category: String = "universal",
        tags: [String] = [],
        author: String = "GrainDeck",
        version: Int = 1,
        simulation: FilmSimulation,
        settings: RecipeSettings,
        previewAsset: String = "universal-01.jpg",
        createdAt: String = "2026-12-31",
        updatedAt: String = "2026-12-31",
        isUserCreated: Bool = false,
        isFavorite: Bool = false
    ) {
        self.id = id
        self.name = name
        self.subtitle = subtitle
        self.description = description
        self.cameraModels = cameraModels
        self.category = category
        self.tags = tags
        self.author = author
        self.version = version
        self.simulation = simulation
        self.settings = settings
        self.previewAsset = previewAsset
        self.createdAt = createdAt
        self.updatedAt = updatedAt
        self.isUserCreated = isUserCreated
        self.isFavorite = isFavorite
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.id = (try? c.decode(String.self, forKey: .id)) ?? UUID().uuidString
        self.name = (try? c.decode(String.self, forKey: .name)) ?? "Recipe"
        self.subtitle = (try? c.decode(String.self, forKey: .subtitle)) ?? ""
        self.description = (try? c.decode(String.self, forKey: .description)) ?? ""
        self.cameraModels = (try? c.decode([String].self, forKey: .cameraModels)) ?? ["Fujifilm X-M5"]
        let rawCat = (try? c.decode(String.self, forKey: .category)) ?? "universal"
        self.category = RecipeCategory.from(id: rawCat).rawValue
        self.tags = (try? c.decode([String].self, forKey: .tags)) ?? []
        self.author = (try? c.decode(String.self, forKey: .author)) ?? "GrainDeck"
        self.version = (try? c.decode(Int.self, forKey: .version)) ?? 1
        if let sim = try? c.decode(FilmSimulation.self, forKey: .simulation) {
            self.simulation = sim
        } else if let simStr = try? c.decode(String.self, forKey: .simulation) {
            self.simulation = FilmSimulation.from(idOrName: simStr)
        } else {
            self.simulation = .classicChrome
        }
        self.settings = (try? c.decode(RecipeSettings.self, forKey: .settings)) ?? .default
        let rawPreview = (try? c.decode(String.self, forKey: .previewAsset)) ?? "\(self.category)-01.jpg"
        self.previewAsset = URL(fileURLWithPath: rawPreview).lastPathComponent
        self.createdAt = (try? c.decode(String.self, forKey: .createdAt)) ?? "2026-12-31"
        self.updatedAt = (try? c.decode(String.self, forKey: .updatedAt)) ?? "2026-12-31"
        self.isUserCreated = (try? c.decode(Bool.self, forKey: .isUserCreated)) ?? false
        self.isFavorite = (try? c.decode(Bool.self, forKey: .isFavorite)) ?? false
    }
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
            category: simulation.isMonochrome ? RecipeCategory.blackAndWhite.rawValue : RecipeCategory.universal.rawValue,
            simulation: simulation,
            settings: settings,
            previewAsset: simulation.isMonochrome ? "black-and-white-01.jpg" : "universal-01.jpg",
            isUserCreated: true
        )
    }

    func asEditableRecipe(uniqueName: String, lang: AppLanguage = .ru) -> FilmRecipe {
        FilmRecipe(
            id: "user-\(UUID().uuidString.prefix(8).lowercased())",
            name: uniqueName,
            subtitle: "Camera Slot C\(slot)",
            description: L10n.fmt("Создано на основе слота C%d камеры.", "Created from camera slot C%d.", lang: lang, slot),
            category: simulation.isMonochrome ? RecipeCategory.blackAndWhite.rawValue : RecipeCategory.universal.rawValue,
            tags: ["camera-c\(slot)"],
            simulation: simulation,
            settings: settings.normalized(for: simulation),
            previewAsset: simulation.isMonochrome ? "black-and-white-01.jpg" : "universal-01.jpg",
            isUserCreated: true
        )
    }
}

struct SlotWriteReport: Equatable {
    let slot: Int
    let warnings: [String]
    let verifiedState: CameraSlotState?
}

struct RecipeVersionRecord: Codable, Identifiable, Equatable {
    let id: String
    let recipeId: String
    let version: Int
    let timestamp: Date
    let recipe: FilmRecipe
}

struct DeletedRecipeRecord: Codable, Identifiable, Equatable {
    var id: String { recipe.id }
    let recipe: FilmRecipe
    let deletedAt: Date
}

struct SlotBackupRecord: Codable, Identifiable, Equatable {
    let id: String
    let slot: Int
    let slotName: String
    let simulation: FilmSimulation
    let settings: RecipeSettings
    let savedAt: Date

    func asFilmRecipe() -> FilmRecipe {
        FilmRecipe(
            id: "restore-c\(slot)-\(id)",
            name: slotName.isEmpty ? "Backup C\(slot)" : slotName,
            description: "Restored from slot C\(slot) backup.",
            category: simulation.isMonochrome ? RecipeCategory.blackAndWhite.rawValue : RecipeCategory.universal.rawValue,
            simulation: simulation,
            settings: settings,
            isUserCreated: true
        )
    }
}

struct TransferHistoryRecord: Codable, Identifiable, Equatable {
    let id: String
    let slot: Int
    let recipeName: String
    let simulationName: String
    let warnings: [String]
    let timestamp: Date
}

struct PhotoLicenseEntry: Codable, Identifiable, Equatable {
    var id: String { filename }
    let filename: String
    let category: String
    let title: String
    let creator: String
    let license: String
    let licenseUrl: String
    let sourceUrl: String
}

enum SampleRecipes {
    /// Clean-room original sample presets (fallback if catalog.json is unavailable).
    static let builtIn: [FilmRecipe] = [
        FilmRecipe(
            id: "warm-daylight-400",
            name: "Warm Daylight 400",
            subtitle: "Everyday Golden Portrait & Travel",
            description: "Soft highlights, warm daylight balance, and gentle amber-teal separation suited for bright outdoor scenes.",
            category: RecipeCategory.portrait.rawValue,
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
            ),
            previewAsset: "portrait-01.jpg"
        ),
        FilmRecipe(
            id: "editorial-urban-chrome",
            name: "Editorial Urban Chrome",
            subtitle: "Muted Street & Architecture",
            description: "Restrained saturation with crisp shadow depth and rich blues for overcast cityscapes and documentary frames.",
            category: RecipeCategory.cityArchitecture.rawValue,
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
            ),
            previewAsset: "city-architecture-01.jpg"
        ),
        FilmRecipe(
            id: "street-contrast-mono",
            name: "Street Contrast Mono",
            subtitle: "High-Contrast Monochrome",
            description: "Punchy black-and-white look with red-filter sky separation and tactile fine grain.",
            category: RecipeCategory.blackAndWhite.rawValue,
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
            ),
            previewAsset: "black-and-white-01.jpg"
        )
    ]
}

// MARK: - Input & Payload Sanitization

enum InputSanitizer {
    private static let allowedPreviewFiles: Set<String> = {
        var set = Set<String>()
        for cat in RecipeCategory.allCases {
            set.formUnion(cat.galleryFiles)
        }
        return set
    }()

    /// Strips ASCII control chars and Unicode BiDi override scalars, and caps length.
    static func sanitizeText(_ raw: String, maxLength: Int, allowNewlines: Bool = false) -> String {
        var scalars: [UnicodeScalar] = []
        scalars.reserveCapacity(min(raw.unicodeScalars.count, maxLength))
        for scalar in raw.unicodeScalars {
            let v = scalar.value
            // Block BiDi spoofing & invisible directional controls
            if (v >= 0x202A && v <= 0x202E) || (v >= 0x2066 && v <= 0x2069)
                || v == 0x200E || v == 0x200F || v == 0x061C {
                continue
            }
            // Control characters
            if v < 0x20 || (v >= 0x7F && v <= 0x9F) {
                if allowNewlines && (v == 0x0A || v == 0x0D) {
                    scalars.append(UnicodeScalar(0x0A)!)
                } else if v == 0x09 || v == 0x0A || v == 0x0D {
                    scalars.append(UnicodeScalar(0x20)!)
                }
                continue
            }
            scalars.append(scalar)
        }
        let cleaned = String(String.UnicodeScalarView(scalars))
        if cleaned.count > maxLength {
            return String(cleaned.prefix(maxLength))
        }
        return cleaned
    }

    static func sanitizeSearchQuery(_ raw: String) -> String {
        sanitizeText(raw, maxLength: 80, allowNewlines: false)
    }

    static func sanitizeSlotName(_ raw: String, maxLength: Int) -> String {
        let limit = max(1, min(maxLength, 31))
        let ascii = String(raw.unicodeScalars.filter { $0.value >= 0x20 && $0.value <= 0x7E }.map(Character.init))
        return String(ascii.prefix(limit))
    }

    static func sanitizeTags(_ tags: [String]) -> [String] {
        var result: [String] = []
        var seen = Set<String>()
        for tag in tags {
            let clean = sanitizeText(tag, maxLength: 30, allowNewlines: false)
                .trimmingCharacters(in: .whitespacesAndNewlines)
            guard !clean.isEmpty else { continue }
            let key = clean.lowercased()
            if seen.insert(key).inserted {
                result.append(clean)
                if result.count >= 15 { break }
            }
        }
        return result
    }

    /// Blocks path traversal (`../`) and ensures preview asset is a bundled recipe preview filename.
    static func sanitizePreviewAsset(_ raw: String, fallbackCategory: RecipeCategory) -> String {
        let filename = URL(fileURLWithPath: raw).lastPathComponent
        if allowedPreviewFiles.contains(filename) {
            return filename
        }
        return fallbackCategory.defaultPreviewFile
    }

    /// Validates untrusted text payloads (QR / JSON import) for size and NUL bytes.
    static func validateUntrustedPayload(_ raw: String, maxBytes: Int = 32_768) -> String? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty,
              !trimmed.unicodeScalars.contains(where: { $0.value == 0 }),
              trimmed.utf8.count <= maxBytes else {
            return nil
        }
        return trimmed
    }
}
