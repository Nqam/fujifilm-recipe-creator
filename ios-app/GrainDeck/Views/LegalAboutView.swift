import SwiftUI
import UIKit

@MainActor
enum SupportEmailHelper {
    static let recipient = "am200641@rambler.ru"
    static let subject = "[GrainDeck iOS] App Support / Feedback"

    static func hardwareIdentifier() -> String {
        var systemInfo = utsname()
        uname(&systemInfo)
        return withUnsafePointer(to: &systemInfo.machine) {
            $0.withMemoryRebound(to: CChar.self, capacity: 1) { ptr in
                String(validatingUTF8: ptr) ?? UIDevice.current.model
            }
        }
    }

    static func diagnosticsSummary(store: RecipeStore?, session: ImageCapturePtpSession?) -> String {
        let ver = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "0.1.0"
        let build = Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? "1"
        let deviceName = UIDevice.current.model
        let hwModel = hardwareIdentifier()
        let osString = "\(UIDevice.current.systemName) \(UIDevice.current.systemVersion)"

        let langSetting = store?.language.rawValue ?? AppLanguage.system.rawValue
        let langResolved = (store?.language ?? .system).code
        let langString = "\(langSetting) (\(langResolved))"

        let cameraString: String = {
            if let session, session.isPhysicalCameraConnected {
                let rawModel = session.deviceModel?.trimmingCharacters(in: .whitespacesAndNewlines)
                let profileName = session.detectedProfile.displayName
                let model = (rawModel?.isEmpty == false ? rawModel : nil)
                    ?? (profileName != "Generic Fujifilm" ? profileName : session.discoveredCameraName)
                if let model, !model.isEmpty {
                    if let fw = session.deviceFirmware, !fw.isEmpty {
                        return "\(model) (FW \(fw)) [Connected]"
                    }
                    return "\(model) [Connected]"
                }
            }
            if let savedModel = store?.lastConnectedCameraModel, !savedModel.isEmpty {
                if let savedFW = store?.lastConnectedCameraFirmware, !savedFW.isEmpty {
                    return "\(savedModel) (FW \(savedFW))"
                }
                return savedModel
            }
            return "None connected yet"
        }()

        return """
        --- Device & App Diagnostics ---
        App: GrainDeck iOS \(ver) (Build \(build))
        Device: \(deviceName) (\(hwModel))
        OS: \(osString)
        App Language: \(langString)
        Last Connected Camera: \(cameraString)
        """
    }

    static func mailtoURL(store: RecipeStore?, session: ImageCapturePtpSession?) -> URL? {
        let body = """
        Hello! Please describe your question, feedback, or issue below:



        \(diagnosticsSummary(store: store, session: session))
        """

        var allowed = CharacterSet.urlQueryAllowed
        allowed.remove(charactersIn: "&+=?")
        guard let encodedSubject = subject.addingPercentEncoding(withAllowedCharacters: allowed),
              let encodedBody = body.addingPercentEncoding(withAllowedCharacters: allowed) else {
            return URL(string: "mailto:\(recipient)")
        }
        return URL(string: "mailto:\(recipient)?subject=\(encodedSubject)&body=\(encodedBody)")
    }
}

struct LegalAboutView: View {
    var lang: AppLanguage = .system
    var store: RecipeStore? = nil
    var session: ImageCapturePtpSession? = nil

    private var appVersionString: String {
        let ver = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "0.1.0"
        let build = Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? "1"
        return "\(ver) (\(build))"
    }

    var body: some View {
        List {
            Section(L10n.tr("О приложении", "About GrainDeck", lang: lang)) {
                LabeledContent(L10n.tr("Приложение", "App", lang: lang), value: "GrainDeck — Film Recipes for Fujifilm X & GFX")
                LabeledContent(L10n.tr("Версия", "Version", lang: lang), value: appVersionString)
                LabeledContent(L10n.tr("Совместимость", "Compatibility", lang: lang), value: "iOS 16.0+ (iPhone 8+) · iPadOS 16.0+")
                LabeledContent(L10n.tr("Приватность", "Privacy", lang: lang), value: L10n.tr("100% офлайн · Без трекинга", "100% Offline · Zero Tracking", lang: lang))
                Text(L10n.tr(
                    "GrainDeck помогает создавать, предпросматривать и систематизировать пользовательские рецепты плёночной симуляции для камер Fujifilm X-Series и GFX, а также переносить настройки в совместимые камеры по USB-кабелю через Apple ImageCaptureCore (для iPhone с Lightning требуется Apple Lightning to USB Camera Adapter).",
                    "GrainDeck helps photographers create, preview, and organize custom film simulation recipes for Fujifilm X-Series and GFX cameras, and optionally transfer settings to compatible cameras over a USB cable using Apple's ImageCaptureCore framework (for Lightning iPhones, an Apple Lightning to USB Camera Adapter is required).",
                    lang: lang
                ))
                .font(.footnote)
                .foregroundStyle(.secondary)
            }

            Section(L10n.tr("Конфиденциальность и поддержка", "Privacy & Support", lang: lang)) {
                NavigationLink {
                    PrivacyPolicyView(lang: lang, store: store, session: session)
                } label: {
                    Label(L10n.tr("Политика конфиденциальности", "Privacy Policy", lang: lang), systemImage: "hand.raised")
                }

                if let mailUrl = SupportEmailHelper.mailtoURL(store: store, session: session) {
                    Link(destination: mailUrl) {
                        Label(SupportEmailHelper.recipient, systemImage: "envelope")
                    }
                }
            }

            Section(L10n.tr("Товарные знаки и дисклеймер", "Trademark & Affiliation Disclaimer", lang: lang)) {
                Text(L10n.trademarkDisclaimer(lang: lang))
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
        }
        .navigationTitle(L10n.tr("О приложении", "About & Legal", lang: lang))
        .navigationBarTitleDisplayMode(.inline)
    }
}

struct PrivacyPolicyView: View {
    var lang: AppLanguage = .system
    var store: RecipeStore? = nil
    var session: ImageCapturePtpSession? = nil

    private let policyURL = URL(string: "https://github.com/Nqam/fujifilm-recipe-creator/blob/feat/ios-mvp-ptp-poc/PRIVACY.md")

    var body: some View {
        List {
            Section(L10n.tr("Сбор данных и приватность", "Data Collection & Privacy", lang: lang)) {
                Text(L10n.tr(
                    "GrainDeck работает полностью локально на вашем устройстве. Приложение не собирает, не хранит на серверах, не продаёт и не передаёт третьим лицам никакие персональные данные, аналитику или телеметрию.",
                    "GrainDeck operates 100% locally on your device. The app does not collect, store on servers, sell, or share any personal data, analytics, or telemetry with third parties.",
                    lang: lang
                ))
                .font(.footnote)

                LabeledContent(L10n.tr("Отслеживание (Tracking)", "Tracking", lang: lang), value: L10n.tr("Отсутствует", "None", lang: lang))
                LabeledContent(L10n.tr("Сторонние SDK", "Third-Party SDKs", lang: lang), value: L10n.tr("Отсутствуют", "None", lang: lang))
                LabeledContent(L10n.tr("Хранение данных", "Data Storage", lang: lang), value: L10n.tr("Только локально на устройстве", "On-Device Only", lang: lang))
            }

            Section(L10n.tr("Использование разрешений", "Device Permissions", lang: lang)) {
                permissionRow(
                    title: L10n.tr("Камера", "Camera", lang: lang),
                    detail: L10n.tr("Только для сканирования QR-кодов рецептов. Видео не сохраняется и не передаётся.", "Used only to scan recipe QR codes. Frames are processed locally and never stored or transmitted.", lang: lang)
                )
                permissionRow(
                    title: L10n.tr("Фотоальбом", "Photo Library", lang: lang),
                    detail: L10n.tr("Только для предпросмотра рецептов на ваших фото, импорта QR-картинки и сохранения вашей QR-карточки.", "Used only to preview recipes on your photos, import a QR image, or save an exported QR card.", lang: lang)
                )
                permissionRow(
                    title: L10n.tr("USB-камера (ImageCaptureCore)", "USB Camera (ImageCaptureCore)", lang: lang),
                    detail: L10n.tr("Только для чтения и записи слотов рецептов C1–C7 при подключении камеры кабелем.", "Used only to read and write custom recipe slots C1–C7 when a camera is connected via USB cable.", lang: lang)
                )
            }

            Section(L10n.tr("Официальная страница и контакты", "Published Policy & Contact", lang: lang)) {
                if let policyURL {
                    Link(destination: policyURL) {
                        Label(L10n.tr("Открыть Privacy Policy онлайн", "Open Online Privacy Policy", lang: lang), systemImage: "safari")
                    }
                }
                if let mailUrl = SupportEmailHelper.mailtoURL(store: store, session: session) {
                    Link(destination: mailUrl) {
                        Label(L10n.tr("Связаться: am200641@rambler.ru", "Contact: am200641@rambler.ru", lang: lang), systemImage: "envelope")
                    }
                }
            }
        }
        .navigationTitle(L10n.tr("Конфиденциальность", "Privacy Policy", lang: lang))
        .navigationBarTitleDisplayMode(.inline)
    }

    private func permissionRow(title: String, detail: String) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(title).font(.subheadline.weight(.semibold))
            Text(detail).font(.caption).foregroundStyle(.secondary)
        }
        .padding(.vertical, 2)
    }
}
