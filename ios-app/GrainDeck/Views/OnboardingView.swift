import SwiftUI
import UIKit

struct OnboardingView: View {
    let lang: AppLanguage
    let onFinish: () -> Void

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @State private var page = 0

    var body: some View {
        NavigationStack {
            TabView(selection: $page) {
                largeVisualPage(
                    screenshotName: "onboarding-catalog",
                    fallbackIcon: "film.stack",
                    title: L10n.tr("Готовые рецепты плёнки", "Curated Film Recipes", lang: lang),
                    tips: [
                        ("photo.stack", L10n.tr("91 рецепт и карусель из 5 фото на GPU внутри каждой карточки", "91 recipes with a 5-photo Metal GPU preview carousel inside each card", lang: lang)),
                        ("square.split.2x1", L10n.tr("Сравнение До/После и примерка на ваших фотографиях", "Before/After split comparison and live preview on your own photos", lang: lang)),
                        ("qrcode", L10n.tr("Удобный обмен рецептами через QR-картинку или JSON", "Share any recipe via QR code image or JSON", lang: lang))
                    ]
                )
                .tag(0)

                dualScreenshotFeaturePage(
                    topScreenshotName: "onboarding-acros-preview",
                    bottomScreenshotName: "onboarding-sliders",
                    fallbackIcon: "slider.horizontal.3",
                    title: L10n.tr("Конструктор и настройка", "Constructor & Full Control", lang: lang),
                    tips: [
                        ("slider.horizontal.3", L10n.tr("Все параметры Fujifilm со сбросом на каждом ползунке", "Every Fujifilm parameter with a one-tap reset on each slider", lang: lang)),
                        ("checklist", L10n.tr("Редактируйте базовые рецепты или удаляйте ненужные списком", "Edit built-in recipes or batch-delete unwanted ones", lang: lang)),
                        ("arrow.counterclockwise.circle", L10n.tr("Восстановить все 91 базовый рецепт можно в Настройках", "Restore all 91 or selected default recipes anytime in Settings", lang: lang))
                    ]
                )
                .tag(1)

                largeVisualPage(
                    screenshotName: "onboarding-camera",
                    fallbackIcon: "cable.connector",
                    title: L10n.tr("Запись в камеру по USB", "Direct USB Camera Transfer", lang: lang),
                    tips: [
                        ("cable.connector", L10n.tr("Прямая запись в слоты C1–C7 по USB-кабелю (Lightning — через адаптер)", "Direct C1–C7 transfer via USB cable (Lightning uses Camera Adapter)", lang: lang)),
                        ("externaldrive.badge.timemachine", L10n.tr("Автоматический бэкап слотов и Демо-режим без камеры", "Automatic slot backup & rollback plus Demo Camera mode", lang: lang)),
                        ("camera.metering.matrix", L10n.tr("Проверка ограничений моделей камер и счётчик кадров", "Per-camera compatibility checks and shutter count reader", lang: lang))
                    ]
                )
                .tag(2)

                compatibilityAndLegalPage
                    .tag(3)
            }
            .tabViewStyle(.page)
            .indexViewStyle(.page(backgroundDisplayMode: .always))
            .background(GrainDeckColors.pageBackground(colorScheme))
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    if page < 3 {
                        Button(L10n.tr("Далее", "Next", lang: lang)) {
                            withAnimation { page += 1 }
                        }
                    } else {
                        Button(L10n.tr("Начать", "Get Started", lang: lang)) {
                            onFinish()
                        }
                        .fontWeight(.bold)
                    }
                }
                ToolbarItem(placement: .topBarLeading) {
                    Button(L10n.tr("Пропустить", "Skip", lang: lang)) {
                        onFinish()
                    }
                }
            }
        }
    }

    private func dualScreenshotFeaturePage(
        topScreenshotName: String,
        bottomScreenshotName: String,
        fallbackIcon: String,
        title: String,
        tips: [(icon: String, text: String)]
    ) -> some View {
        ScrollView {
            VStack(spacing: 12) {
                if let topImg = loadOnboardingScreenshot(named: topScreenshotName) {
                    Image(uiImage: topImg)
                        .resizable()
                        .scaledToFit()
                        .frame(maxWidth: .infinity)
                        .clipShape(RoundedRectangle(cornerRadius: 16))
                        .overlay(
                            RoundedRectangle(cornerRadius: 16)
                                .stroke(GrainDeckColors.cardBorder(colorScheme), lineWidth: 1)
                        )
                        .shadow(color: .black.opacity(0.22), radius: 8, y: 3)
                }

                if let bottomImg = loadOnboardingScreenshot(named: bottomScreenshotName) {
                    Image(uiImage: bottomImg)
                        .resizable()
                        .scaledToFit()
                        .frame(maxWidth: .infinity)
                        .clipShape(RoundedRectangle(cornerRadius: 16))
                        .overlay(
                            RoundedRectangle(cornerRadius: 16)
                                .stroke(GrainDeckColors.cardBorder(colorScheme), lineWidth: 1)
                        )
                        .shadow(color: .black.opacity(0.22), radius: 8, y: 3)
                } else {
                    Image(systemName: fallbackIcon)
                        .font(.system(size: 52))
                        .foregroundStyle(GrainDeckColors.accent(colorScheme))
                }

                Text(title)
                    .font(.title2.bold())
                    .multilineTextAlignment(.center)
                    .padding(.top, 2)

                VStack(alignment: .leading, spacing: 10) {
                    ForEach(Array(tips.enumerated()), id: \.offset) { _, tip in
                        HStack(alignment: .top, spacing: 10) {
                            Image(systemName: tip.icon)
                                .font(.subheadline)
                                .foregroundStyle(GrainDeckColors.accent(colorScheme))
                                .frame(width: 22)
                            Text(tip.text)
                                .font(.subheadline)
                                .foregroundStyle(.primary)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    }
                }
                .padding(14)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(GrainDeckColors.cardSurface(colorScheme))
                .clipShape(RoundedRectangle(cornerRadius: 14))
                .overlay(
                    RoundedRectangle(cornerRadius: 14)
                        .stroke(GrainDeckColors.cardBorder(colorScheme), lineWidth: 1)
                )
            }
            .padding(.horizontal, 16)
            .padding(.top, 6)
            .padding(.bottom, 40)
            .frame(maxWidth: horizontalSizeClass == .regular ? 580 : .infinity)
            .frame(maxWidth: .infinity)
        }
    }

    private func largeVisualPage(
        screenshotName: String,
        fallbackIcon: String,
        title: String,
        tips: [(icon: String, text: String)]
    ) -> some View {
        ScrollView {
            VStack(spacing: 14) {
                if let uiImage = loadOnboardingScreenshot(named: screenshotName) {
                    Image(uiImage: uiImage)
                        .resizable()
                        .scaledToFill()
                        .frame(maxWidth: .infinity)
                        .frame(height: 365, alignment: .top)
                        .clipped()
                        .overlay(alignment: .bottom) {
                            LinearGradient(
                                colors: [.clear, GrainDeckColors.pageBackground(colorScheme).opacity(0.95)],
                                startPoint: .center,
                                endPoint: .bottom
                            )
                            .frame(height: 64)
                        }
                        .clipShape(RoundedRectangle(cornerRadius: 22))
                        .overlay(
                            RoundedRectangle(cornerRadius: 22)
                                .stroke(GrainDeckColors.cardBorder(colorScheme), lineWidth: 1)
                        )
                        .shadow(color: .black.opacity(0.25), radius: 10, y: 4)
                } else {
                    Image(systemName: fallbackIcon)
                        .font(.system(size: 60))
                        .foregroundStyle(GrainDeckColors.accent(colorScheme))
                        .padding(.vertical, 32)
                }

                Text(title)
                    .font(.title2.bold())
                    .multilineTextAlignment(.center)

                VStack(alignment: .leading, spacing: 10) {
                    ForEach(Array(tips.enumerated()), id: \.offset) { _, tip in
                        HStack(alignment: .top, spacing: 10) {
                            Image(systemName: tip.icon)
                                .font(.subheadline)
                                .foregroundStyle(GrainDeckColors.accent(colorScheme))
                                .frame(width: 22)
                            Text(tip.text)
                                .font(.subheadline)
                                .foregroundStyle(.primary)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    }
                }
                .padding(14)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(GrainDeckColors.cardSurface(colorScheme))
                .clipShape(RoundedRectangle(cornerRadius: 14))
                .overlay(
                    RoundedRectangle(cornerRadius: 14)
                        .stroke(GrainDeckColors.cardBorder(colorScheme), lineWidth: 1)
                )
            }
            .padding(.horizontal, 16)
            .padding(.top, 6)
            .padding(.bottom, 40)
            .frame(maxWidth: horizontalSizeClass == .regular ? 580 : .infinity)
            .frame(maxWidth: .infinity)
        }
    }

    private var compatibilityAndLegalPage: some View {
        ScrollView {
            VStack(spacing: 16) {
                Image(systemName: "checkmark.shield")
                    .font(.system(size: 56))
                    .foregroundStyle(GrainDeckColors.accent(colorScheme))
                    .padding(.top, 24)

                Text(L10n.tr("Совместимость и правовая информация", "Compatibility & Legal Notice", lang: lang))
                    .font(.title3.bold())
                    .multilineTextAlignment(.center)

                VStack(alignment: .leading, spacing: 8) {
                    Label(L10n.tr("Поддерживаемые устройства", "Supported Devices", lang: lang), systemImage: "iphone")
                        .font(.subheadline.bold())
                        .foregroundStyle(GrainDeckColors.accent(colorScheme))
                    Divider()
                    Text(L10n.tr(
                        "• iOS 16.0+ / iPadOS 16.0+ (процессор 64-bit arm64 + Metal GPU; минимально — iPhone 8 / iPhone X).\n• iPhone 11–14 (Lightning): подключение камеры через официальный адаптер Apple Lightning to USB Camera Adapter.\n• iPhone 15+ и iPad с USB-C: прямое подключение USB-кабелем передачи данных.",
                        "• iOS 16.0+ / iPadOS 16.0+ (64-bit arm64 + Metal GPU; oldest supported iPhone: iPhone 8 / X).\n• iPhone 11–14 (Lightning): requires an Apple Lightning to USB Camera Adapter.\n• iPhone 15+ & USB-C iPad: direct USB data cable connection.",
                        lang: lang
                    ))
                    .font(.caption)
                    .foregroundStyle(.secondary)
                }
                .padding(14)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(GrainDeckColors.cardSurface(colorScheme))
                .clipShape(RoundedRectangle(cornerRadius: 14))
                .overlay(RoundedRectangle(cornerRadius: 14).stroke(GrainDeckColors.cardBorder(colorScheme), lineWidth: 1))

                VStack(alignment: .leading, spacing: 6) {
                    Text(L10n.tr("Независимая утилита", "Independent Utility", lang: lang))
                        .font(.subheadline.bold())
                    Text(L10n.trademarkDisclaimer(lang: lang))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                .padding(14)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(GrainDeckColors.cardSurface(colorScheme))
                .clipShape(RoundedRectangle(cornerRadius: 14))
                .overlay(RoundedRectangle(cornerRadius: 14).stroke(GrainDeckColors.cardBorder(colorScheme), lineWidth: 1))
            }
            .padding(.horizontal, 16)
            .padding(.bottom, 40)
            .frame(maxWidth: horizontalSizeClass == .regular ? 580 : .infinity)
            .frame(maxWidth: .infinity)
        }
    }

    private func loadOnboardingScreenshot(named name: String) -> UIImage? {
        if let url = Bundle.main.url(forResource: name, withExtension: "jpg", subdirectory: "Previews/onboarding"),
           let img = UIImage(contentsOfFile: url.path) {
            return img
        }
        if let url = Bundle.main.url(forResource: name, withExtension: "jpg"),
           let img = UIImage(contentsOfFile: url.path) {
            return img
        }
        return nil
    }
}
