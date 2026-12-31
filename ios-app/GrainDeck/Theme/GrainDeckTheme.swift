import SwiftUI

enum PreviewCardSize: String, CaseIterable, Codable, Identifiable {
    case compact = "COMPACT"
    case medium = "MEDIUM"
    case large = "LARGE"

    var id: String { rawValue }

    /// Compact = 96x64 (20% smaller than Android's 120x80), Medium = 114x76, Large = 132x88.
    var size: CGSize {
        switch self {
        case .compact: return CGSize(width: 96, height: 64)
        case .medium: return CGSize(width: 114, height: 76)
        case .large: return CGSize(width: 132, height: 88)
        }
    }

    func title(lang: AppLanguage) -> String {
        switch self {
        case .compact: return L10n.tr("Компактный", "Compact", lang: lang)
        case .medium: return L10n.tr("Средний", "Medium", lang: lang)
        case .large: return L10n.tr("Крупный", "Large", lang: lang)
        }
    }
}

enum AppThemeMode: String, CaseIterable, Codable, Identifiable {
    case dark = "DARK"
    case light = "LIGHT"
    case system = "SYSTEM"

    var id: String { rawValue }

    var colorScheme: ColorScheme? {
        switch self {
        case .dark: return .dark
        case .light: return .light
        case .system: return nil
        }
    }

    func title(lang: AppLanguage) -> String {
        switch self {
        case .dark: return L10n.tr("Тёмная", "Dark", lang: lang)
        case .light: return L10n.tr("Светлая", "Light", lang: lang)
        case .system: return L10n.tr("Системная", "System", lang: lang)
        }
    }
}

enum AppLanguage: String, CaseIterable, Codable, Identifiable {
    case system = "SYSTEM"
    case en = "EN"
    case es = "ES"
    case ja = "JA"
    case ru = "RU"
    case zhHans = "ZH_HANS"

    var id: String { rawValue }

    var resolved: AppLanguage {
        switch self {
        case .en, .es, .ja, .ru, .zhHans:
            return self
        case .system:
            let preferred = (Locale.preferredLanguages.first ?? "en").lowercased()
            if preferred.hasPrefix("ru") { return .ru }
            if preferred.hasPrefix("es") { return .es }
            if preferred.hasPrefix("ja") { return .ja }
            if preferred.hasPrefix("zh") { return .zhHans }
            return .en
        }
    }

    var code: String {
        switch resolved {
        case .en, .system: return "en"
        case .es: return "es"
        case .ja: return "ja"
        case .ru: return "ru"
        case .zhHans: return "zh-Hans"
        }
    }

    var isRussian: Bool {
        resolved == .ru
    }

    var locale: Locale {
        switch self {
        case .system: return Locale.autoupdatingCurrent
        case .en, .es, .ja, .ru, .zhHans: return Locale(identifier: code)
        }
    }

    func title(lang: AppLanguage) -> String {
        switch self {
        case .system: return L10n.tr("Системный", "System", lang: lang)
        case .en: return L10n.tr("Английский (English)", "English", lang: lang)
        case .es: return L10n.tr("Испанский (Español)", "Spanish (Español)", lang: lang)
        case .ja: return L10n.tr("Японский (日本語)", "Japanese (日本語)", lang: lang)
        case .ru: return L10n.tr("Русский", "Russian (Русский)", lang: lang)
        case .zhHans: return L10n.tr("Китайский (简体中文)", "Chinese (简体中文)", lang: lang)
        }
    }

    static func sortedConcreteCases(for currentLang: AppLanguage) -> [AppLanguage] {
        let concrete: [AppLanguage] = [.en, .es, .ja, .ru, .zhHans]
        return concrete.sorted { lhs, rhs in
            lhs.title(lang: currentLang).compare(
                rhs.title(lang: currentLang),
                options: [.caseInsensitive, .diacriticInsensitive],
                locale: currentLang.locale
            ) == .orderedAscending
        }
    }
}

enum L10n {
    private static let translations: [String: [String: String]] = {
        let url = Bundle.main.url(forResource: "l10n", withExtension: "json", subdirectory: "Recipes")
            ?? Bundle.main.url(forResource: "l10n", withExtension: "json")
        guard let url,
              let data = try? Data(contentsOf: url),
              let decoded = try? JSONDecoder().decode([String: [String: String]].self, from: data) else {
            return [:]
        }
        return decoded
    }()

    static func tr(_ ru: String, _ en: String, lang: AppLanguage) -> String {
        let target = lang.resolved
        switch target {
        case .ru:
            return ru
        case .en, .system:
            return en
        case .es, .ja, .zhHans:
            return translations[target.code]?[en] ?? en
        }
    }

    static func fmt(_ ru: String, _ en: String, lang: AppLanguage, _ args: CVarArg...) -> String {
        let template = tr(ru, en, lang: lang)
        return String(format: template, locale: lang.locale, arguments: args)
    }

    static func trademarkDisclaimer(lang: AppLanguage) -> String {
        switch lang.resolved {
        case .ru:
            return "GrainDeck — независимая сторонняя утилита и не связана с FUJIFILM Corporation, не одобрена и не спонсируется ею. FUJIFILM, X-Series, GFX, X-M5 и названия симуляций плёнки являются зарегистрированными товарными знаками FUJIFILM Corporation."
        case .es:
            return "GrainDeck es una utilidad independiente de terceros y no está afiliada, respaldada ni patrocinada por FUJIFILM Corporation. FUJIFILM, X-Series, GFX, X-M5 y los nombres de simulación de película son marcas registradas de FUJIFILM Corporation."
        case .ja:
            return "GrainDeck は独立したサードパーティ製ユーティリティであり、FUJIFILM Corporation との提携、推奨、または後援関係はありません。FUJIFILM、X-Series、GFX、X-M5、およびフィルムシミュレーション名は FUJIFILM Corporation の登録商標です。"
        case .zhHans:
            return "GrainDeck 是一款独立的第三方实用工具，与 FUJIFILM Corporation 无任何关联，亦未获得其认可或赞助。FUJIFILM、X-Series、GFX、X-M5 及胶片模拟名称均为 FUJIFILM Corporation 的注册商标。"
        case .en, .system:
            return "GrainDeck is an independent third-party utility and is not affiliated with, endorsed by, or sponsored by FUJIFILM Corporation. FUJIFILM, X-Series, GFX, X-M5, and film simulation names are registered trademarks of FUJIFILM Corporation."
        }
    }
}

enum GrainDeckColors {
    static let darkPrimary = Color(hex: 0xFF9124)
    static let darkSecondary = Color(hex: 0x8AB49B)
    static let darkBackground = Color(hex: 0x060708)
    static let darkSurface = Color(hex: 0x1A1D24)
    static let darkSurfaceVariant = Color(hex: 0x2A2F3A)
    static let darkOutline = Color(hex: 0x434A59)
    static let darkError = Color(hex: 0xFF6B6B)

    static let lightPrimary = Color(hex: 0xD96408)
    static let lightSecondary = Color(hex: 0x2B6348)
    static let lightBackground = Color(hex: 0xECEEF2)
    static let lightSurface = Color(hex: 0xFFFFFF)
    static let lightSurfaceVariant = Color(hex: 0xDDE1E8)
    static let lightOutline = Color(hex: 0xB8BFC9)
    static let lightError = Color(hex: 0xC62828)

    static func accent(_ scheme: ColorScheme) -> Color {
        scheme == .dark ? darkPrimary : lightPrimary
    }

    static func secondaryAccent(_ scheme: ColorScheme) -> Color {
        scheme == .dark ? darkSecondary : lightSecondary
    }

    static func cardSurface(_ scheme: ColorScheme) -> Color {
        scheme == .dark ? darkSurface : lightSurface
    }

    static func pillSurface(_ scheme: ColorScheme) -> Color {
        scheme == .dark ? darkSurfaceVariant : lightSurfaceVariant
    }

    static func pageBackground(_ scheme: ColorScheme) -> Color {
        scheme == .dark ? darkBackground : lightBackground
    }

    static func cardBorder(_ scheme: ColorScheme) -> Color {
        scheme == .dark ? Color(hex: 0x343A46) : Color(hex: 0xD0D5DE)
    }

    static func secondaryBadgeBg(_ scheme: ColorScheme) -> Color {
        scheme == .dark ? Color(hex: 0x23382C) : Color(hex: 0xC8EBD7)
    }

    static func secondaryBadgeFg(_ scheme: ColorScheme) -> Color {
        scheme == .dark ? Color(hex: 0xC4E8D2) : Color(hex: 0x062114)
    }
}

extension Color {
    init(hex: UInt32) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: 1.0)
    }
}

private struct FrostedBottomBarBackdropModifier: ViewModifier {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass

    func body(content: Content) -> some View {
        content
            .overlay(alignment: .bottom) {
                if horizontalSizeClass == .compact {
                    Rectangle()
                        .fill(.ultraThinMaterial)
                        .overlay(
                            GrainDeckColors.pageBackground(colorScheme).opacity(0.32)
                        )
                        .frame(height: 108)
                        .mask(
                            LinearGradient(
                                stops: [
                                    .init(color: .clear, location: 0.0),
                                    .init(color: .black.opacity(0.75), location: 0.26),
                                    .init(color: .black, location: 0.52),
                                    .init(color: .black, location: 1.0)
                                ],
                                startPoint: .top,
                                endPoint: .bottom
                            )
                        )
                        .ignoresSafeArea(edges: .bottom)
                        .allowsHitTesting(false)
                }
            }
    }
}

extension View {
    func frostedBottomBarBackdrop() -> some View {
        modifier(FrostedBottomBarBackdropModifier())
    }
}
