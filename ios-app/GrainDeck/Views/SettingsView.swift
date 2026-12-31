import SwiftUI

struct SettingsView: View {
    @ObservedObject var store: RecipeStore
    @ObservedObject var session: ImageCapturePtpSession
    let onShowOnboarding: () -> Void

    @State private var cacheCleared = false

    private var lang: AppLanguage { store.language }

    var body: some View {
        NavigationStack {
            List {
                Section(L10n.tr("Оформление и язык", "Appearance & Language", lang: lang)) {
                    Picker(L10n.tr("Тема", "Theme", lang: lang), selection: $store.themeMode) {
                        ForEach(AppThemeMode.allCases) { mode in
                            Text(mode.title(lang: lang)).tag(mode)
                        }
                    }
                    .pickerStyle(.segmented)

                    Picker(L10n.tr("Язык", "Language", lang: lang), selection: $store.language) {
                        Text(AppLanguage.system.title(lang: lang)).tag(AppLanguage.system)
                        ForEach(AppLanguage.sortedConcreteCases(for: lang)) { l in
                            Text(l.title(lang: lang)).tag(l)
                        }
                    }

                    VStack(alignment: .leading, spacing: 6) {
                        Text(L10n.tr("Размер превью в списках", "List Preview Size", lang: lang))
                            .font(.subheadline)
                        Picker(L10n.tr("Размер превью", "Preview Size", lang: lang), selection: $store.previewCardSize) {
                            ForEach(PreviewCardSize.allCases) { sz in
                                Text(sz.title(lang: lang)).tag(sz)
                            }
                        }
                        .pickerStyle(.segmented)
                    }

                    VStack(alignment: .leading, spacing: 4) {
                        Toggle(L10n.tr("Блокировка поворота экрана", "Lock Screen Orientation", lang: lang), isOn: $store.isOrientationLocked)
                            .onChange(of: store.isOrientationLocked) { locked in
                                if locked {
                                    let mask = OrientationLockManager.currentInterfaceOrientationMask().rawValue
                                    store.lockedOrientationMaskRaw = mask
                                    OrientationLockManager.apply(locked: true, savedMaskRaw: mask)
                                } else {
                                    store.lockedOrientationMaskRaw = 0
                                    OrientationLockManager.apply(locked: false, savedMaskRaw: 0)
                                }
                            }
                        if store.isOrientationLocked {
                            Text("\(L10n.tr("Зафиксировано:", "Locked:", lang: lang)) \(OrientationLockManager.label(for: store.lockedOrientationMaskRaw, lang: lang))")
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                        }
                    }
                }

                Section(L10n.tr("Предпросмотр и камера", "Preview & Camera", lang: lang)) {
                    Toggle(L10n.tr("Разделение До/После в каталоге", "Before/After Split in Catalog", lang: lang), isOn: $store.splitPreviewInLibrary)
                    Toggle(L10n.tr("Превью-фото на карточках слотов", "Preview Thumbnails on Slot Cards", lang: lang), isOn: $store.detailedSlotsMode)
                    VStack(alignment: .leading, spacing: 4) {
                        Toggle(L10n.tr("Демо-камера (без USB кабеля)", "Demo Camera Mode (No USB Cable)", lang: lang), isOn: $store.useSimulatedCamera)
                            .disabled(session.isPhysicalCameraConnected)
                            .onChange(of: store.useSimulatedCamera) { newVal in
                                guard !session.isPhysicalCameraConnected else { return }
                                session.demoCameraModelKey = store.demoCameraModelKey
                                session.isSimulatedDemoMode = newVal
                            }
                        if session.isPhysicalCameraConnected {
                            Text(L10n.tr(
                                "Заблокировано, пока подключена реальная камера. Отключите камеру, чтобы переключить Демо-режим.",
                                "Locked while a real camera is connected. Disconnect the camera to toggle Demo mode.",
                                lang: lang
                            ))
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                        }
                    }

                    if store.useSimulatedCamera && !session.isPhysicalCameraConnected {
                        Picker(L10n.tr("Модель демо-камеры", "Demo Camera Model", lang: lang), selection: $store.demoCameraModelKey) {
                            ForEach(CameraCatalog.allProfiles) { profile in
                                Text("\(profile.displayName) (C1–C\(profile.defaultMaxSlots))")
                                    .tag(profile.modelKey)
                            }
                        }
                        .onChange(of: store.demoCameraModelKey) { newModel in
                            session.demoCameraModelKey = newModel
                        }
                    }

                    NavigationLink {
                        SupportedCamerasSettingsView(lang: lang)
                    } label: {
                        HStack {
                            Label(
                                L10n.tr("Совместимые камеры", "Supported Cameras", lang: lang),
                                systemImage: "camera.metering.matrix"
                            )
                            Spacer()
                            Text("\(CameraCatalog.allProfiles.count)")
                                .font(.caption.monospacedDigit())
                                .foregroundStyle(.secondary)
                        }
                    }

                    Button {
                        PreviewImageLoader.shared.clearCache()
                        FujiMetalEngine.shared?.clearTextureCache()
                        cacheCleared = true
                    } label: {
                        Label(
                            cacheCleared
                                ? L10n.tr("Кэш превью очищен", "Preview Cache Cleared", lang: lang)
                                : L10n.tr("Очистить кэш превью", "Clear Preview Cache", lang: lang),
                            systemImage: "trash.circle"
                        )
                    }
                }

                Section(L10n.tr("Каталог рецептов", "Recipe Catalog", lang: lang)) {
                    NavigationLink {
                        RestoreBundledRecipesView(store: store)
                    } label: {
                        HStack {
                            Label(
                                L10n.tr("Восстановить базовые рецепты", "Restore Default Recipes", lang: lang),
                                systemImage: "arrow.counterclockwise.circle"
                            )
                            Spacer()
                            if store.deletedOrModifiedBundledCount > 0 {
                                Text("\(store.deletedOrModifiedBundledCount)")
                                    .font(.caption.monospacedDigit().bold())
                                    .foregroundStyle(.white)
                                    .padding(.horizontal, 7)
                                    .padding(.vertical, 2)
                                    .background(Color.orange)
                                    .clipShape(Capsule())
                            } else {
                                Text("\(store.bundledRecipes.count)")
                                    .font(.caption.monospacedDigit())
                                    .foregroundStyle(.secondary)
                            }
                        }
                    }
                }

                Section(L10n.tr("Справка и лицензии", "Help & Licenses", lang: lang)) {
                    Button {
                        onShowOnboarding()
                    } label: {
                        Label(L10n.tr("Показать приветствие и настройку USB", "Show Welcome & USB Setup Guide", lang: lang), systemImage: "sparkles")
                    }

                    NavigationLink {
                        PhotoLicensesView(licenses: store.photoLicenses, lang: lang)
                    } label: {
                        Label(L10n.tr("Лицензии и источники превью", "Sample Photo Licenses", lang: lang), systemImage: "photo.stack")
                    }

                    NavigationLink {
                        PrivacyPolicyView(lang: lang, store: store, session: session)
                    } label: {
                        Label(L10n.tr("Политика конфиденциальности", "Privacy Policy", lang: lang), systemImage: "hand.raised")
                    }

                    NavigationLink {
                        LegalAboutView(lang: lang, store: store, session: session)
                    } label: {
                        Label(L10n.tr("О приложении и правовая информация", "About & Legal Disclaimer", lang: lang), systemImage: "info.circle")
                    }
                }

                Section(L10n.tr("Дисклеймер", "Disclaimer", lang: lang)) {
                    Text(L10n.trademarkDisclaimer(lang: lang))
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            }
            .navigationTitle(L10n.tr("Настройки", "Settings", lang: lang))
        }
    }
}

private struct PhotoLicensesView: View {
    let licenses: [PhotoLicenseEntry]
    let lang: AppLanguage

    var body: some View {
        List {
            Section {
                Text(L10n.tr(
                    "Все встроенные тестовые фотографии распространяются по свободным лицензиям CC0 1.0 Universal или коммерческой лицензии Shopify Burst.",
                    "All bundled sample photographs are licensed under CC0 1.0 Universal or the Shopify Burst commercial license.",
                    lang: lang
                ))
                .font(.footnote)
                .foregroundStyle(.secondary)
            }
            ForEach(licenses) { entry in
                VStack(alignment: .leading, spacing: 3) {
                    Text(entry.filename).font(.caption.monospaced().weight(.semibold))
                    Text(entry.title).font(.subheadline)
                    Text("\(entry.creator) · \(entry.license)")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                .padding(.vertical, 2)
            }
        }
        .navigationTitle(L10n.tr("Лицензии фото", "Photo Licenses", lang: lang))
    }
}

struct SupportedCamerasSettingsView: View {
    let lang: AppLanguage
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        List {
            ForEach(CameraProcessorGeneration.allCases, id: \.rawValue) { gen in
                let models = CameraCatalog.allProfiles.filter { $0.generation == gen }
                if !models.isEmpty {
                    Section(gen.rawValue) {
                        ForEach(models) { profile in
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(profile.displayName)
                                        .font(.subheadline.weight(.semibold))
                                    Text(capabilitySummary(for: profile))
                                        .font(.caption2)
                                        .foregroundStyle(.secondary)
                                }
                                Spacer()
                                Text("C1–C\(profile.defaultMaxSlots)")
                                    .font(.caption.monospacedDigit().bold())
                                    .foregroundStyle(GrainDeckColors.accent(colorScheme))
                            }
                            .padding(.vertical, 2)
                        }
                    }
                }
            }
        }
        .navigationTitle(L10n.tr("Совместимые камеры", "Supported Cameras", lang: lang))
        .navigationBarTitleDisplayMode(.inline)
    }

    private func capabilitySummary(for p: CameraModelProfile) -> String {
        var tags: [String] = []
        if p.supportsClarity { tags.append("Clarity") }
        if p.supportsColorChrome { tags.append("CC") }
        if p.supportsColorChromeFxBlue { tags.append("CC Blue") }
        if p.supportsHalfStepTone { tags.append("±0.5") }
        return tags.isEmpty ? L10n.tr("Базовые профили", "Core Profiles", lang: lang) : tags.joined(separator: " · ")
    }
}

struct RestoreBundledRecipesView: View {
    @ObservedObject var store: RecipeStore

    enum RestoreFilter: Int, CaseIterable {
        case all = 0
        case changedOnly = 1
    }

    @Environment(\.colorScheme) private var colorScheme
    @State private var searchQuery = ""
    @State private var filter: RestoreFilter = .all
    @State private var selectedIds: Set<String> = []
    @State private var showRestoreAllConfirm = false
    @State private var bannerMessage: String?

    private var lang: AppLanguage { store.language }

    private var displayedRecipes: [FilmRecipe] {
        store.bundledRecipes
            .filter { recipe in
                if filter == .changedOnly && store.bundledStatus(for: recipe) == .active {
                    return false
                }
                let trimmed = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines)
                if !trimmed.isEmpty {
                    let q = trimmed.lowercased()
                    return recipe.name.lowercased().contains(q)
                        || recipe.simulation.displayName.lowercased().contains(q)
                        || recipe.categoryEnum.title(lang: lang).lowercased().contains(q)
                }
                return true
            }
            .sorted { $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending }
    }

    var body: some View {
        List {
            Section {
                Button {
                    showRestoreAllConfirm = true
                } label: {
                    Label(
                        L10n.fmt(
                            "Восстановить все %d базовых рецептов",
                            "Restore All %d Default Recipes",
                            lang: lang,
                            store.bundledRecipes.count
                        ),
                        systemImage: "arrow.counterclockwise.circle.fill"
                    )
                    .font(.subheadline.weight(.bold))
                }
                .tint(GrainDeckColors.accent(colorScheme))

                if let bannerMessage {
                    Text(bannerMessage)
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(.green)
                }

                Picker("", selection: $filter) {
                    Text(L10n.fmt("Все (%d)", "All (%d)", lang: lang, store.bundledRecipes.count))
                        .tag(RestoreFilter.all)
                    Text(L10n.fmt("Удалённые/изменённые (%d)", "Deleted/Modified (%d)", lang: lang, store.deletedOrModifiedBundledCount))
                        .tag(RestoreFilter.changedOnly)
                }
                .pickerStyle(.segmented)
            }

            Section {
                if displayedRecipes.isEmpty {
                    Text(L10n.tr("Нет рецептов для отображения.", "No recipes to display.", lang: lang))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                } else {
                    ForEach(displayedRecipes) { recipe in
                        let isSelected = selectedIds.contains(recipe.id)
                        let status = store.bundledStatus(for: recipe)
                        Button {
                            if isSelected {
                                selectedIds.remove(recipe.id)
                            } else {
                                selectedIds.insert(recipe.id)
                            }
                        } label: {
                            HStack(spacing: 10) {
                                Image(systemName: isSelected ? "checkmark.circle.fill" : "circle")
                                    .font(.title3)
                                    .foregroundStyle(isSelected ? GrainDeckColors.accent(colorScheme) : .secondary)

                                RestoreRecipeThumb(recipe: recipe)

                                VStack(alignment: .leading, spacing: 3) {
                                    Text(recipe.name)
                                        .font(.system(size: 13.5, weight: .bold))
                                        .foregroundStyle(.primary)
                                        .lineLimit(2)
                                    Text("\(recipe.simulation.shortName) · \(recipe.categoryEnum.title(lang: lang))")
                                        .font(.caption2)
                                        .foregroundStyle(.secondary)
                                        .lineLimit(1)
                                    statusBadge(status)
                                }
                            }
                            .padding(.vertical, 2)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
        .searchable(
            text: $searchQuery,
            placement: .navigationBarDrawer(displayMode: .always),
            prompt: L10n.tr("Поиск базового рецепта", "Search default recipe", lang: lang)
        )
        .onChange(of: searchQuery) { val in
            let clean = InputSanitizer.sanitizeSearchQuery(val)
            if clean != val { searchQuery = clean }
        }
        .navigationTitle(L10n.tr("Восстановление", "Restore Defaults", lang: lang))
        .navigationBarTitleDisplayMode(.inline)
        .safeAreaInset(edge: .bottom) {
            if !selectedIds.isEmpty {
                VStack(spacing: 0) {
                    Divider()
                    Button {
                        let count = selectedIds.count
                        store.restoreBundledRecipes(ids: selectedIds)
                        selectedIds.removeAll()
                        bannerMessage = L10n.fmt(
                            "Восстановлено рецептов: %d",
                            "Restored %d recipe(s)",
                            lang: lang,
                            count
                        )
                    } label: {
                        Label(
                            L10n.fmt("Восстановить выбранные (%d)", "Restore Selected (%d)", lang: lang, selectedIds.count),
                            systemImage: "arrow.counterclockwise"
                        )
                        .font(.subheadline.weight(.bold))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 10)
                    }
                    .buttonStyle(.borderedProminent)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                }
                .background(.ultraThinMaterial)
            }
        }
        .alert(
            L10n.tr("Восстановить все базовые рецепты?", "Restore All Default Recipes?", lang: lang),
            isPresented: $showRestoreAllConfirm
        ) {
            Button(L10n.tr("Восстановить все", "Restore All", lang: lang), role: .destructive) {
                store.restoreAllBundledRecipes()
                selectedIds.removeAll()
                bannerMessage = L10n.fmt(
                    "Все %d базовых рецептов восстановлены.",
                    "All %d default recipes restored.",
                    lang: lang,
                    store.bundledRecipes.count
                )
            }
            Button(L10n.tr("Отмена", "Cancel", lang: lang), role: .cancel) {}
        } message: {
            Text(L10n.tr(
                "Удалённые и изменённые базовые рецепты вернутся к исходным параметрам. Ваши собственные созданные рецепты не будут затронуты.",
                "Deleted and modified default recipes will be reset to factory settings. Your own custom recipes will not be affected.",
                lang: lang
            ))
        }
    }

    @ViewBuilder
    private func statusBadge(_ status: BundledRecipeStatus) -> some View {
        switch status {
        case .active:
            Text(L10n.tr("Активен", "Active", lang: lang))
                .font(.system(size: 10, weight: .semibold))
                .foregroundStyle(.green)
        case .modified:
            Text(L10n.tr("Перезаписан", "Modified", lang: lang))
                .font(.system(size: 10, weight: .semibold))
                .foregroundStyle(.orange)
        case .deleted:
            Text(L10n.tr("Удалён", "Deleted", lang: lang))
                .font(.system(size: 10, weight: .semibold))
                .foregroundStyle(.red)
        }
    }
}

private struct RestoreRecipeThumb: View {
    let recipe: FilmRecipe
    @State private var image: UIImage?

    var body: some View {
        Group {
            if let image {
                Image(uiImage: image)
                    .resizable()
                    .aspectRatio(contentMode: .fill)
            } else {
                Rectangle().fill(Color.secondary.opacity(0.15))
            }
        }
        .frame(width: 72, height: 48)
        .clipShape(RoundedRectangle(cornerRadius: 8))
        .task(id: recipe.id) {
            let asset = RecipeCategory.buildCategoryMatchedPreviewAssets(for: recipe).first ?? recipe.previewAsset
            let rendered = await PreviewImageLoader.shared.renderStyledThumbnailAsync(
                source: nil,
                bundledAsset: asset,
                simulation: recipe.simulation,
                settings: recipe.settings,
                cacheKeyPrefix: asset,
                splitBeforeAfter: false
            )
            guard !Task.isCancelled, let rendered else { return }
            image = rendered
        }
    }
}
