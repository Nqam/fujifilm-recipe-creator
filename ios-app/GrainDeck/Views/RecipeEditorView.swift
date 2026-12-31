import PhotosUI
import SwiftUI
import UIKit

private struct EditorSnapshot: Equatable {
    let simulation: FilmSimulation
    let settings: RecipeSettings
}

private struct EditorFullSnapshot: Equatable {
    let name: String
    let descriptionText: String
    let author: String
    let category: RecipeCategory
    let tagsText: String
    let simulation: FilmSimulation
    let settings: RecipeSettings
}

struct RecipeEditorView: View {
    @ObservedObject var store: RecipeStore
    @Binding var editingRecipe: FilmRecipe?
    @Binding var customPhoto: UIImage?
    let onTransferToCamera: (FilmRecipe) -> Void

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.scenePhase) private var scenePhase

    @State private var recipeId: String = "user-\(UUID().uuidString.prefix(8).lowercased())"
    @State private var name: String = "My Recipe"
    @State private var descriptionText: String = ""
    @State private var author: String = "GrainDeck"
    @State private var category: RecipeCategory = .universal
    @State private var tagsText: String = ""
    @State private var previewAsset: String = "universal-01.jpg"

    @State private var simulation: FilmSimulation = .classicChrome
    @State private var settings: RecipeSettings = .default
    @State private var baseline: EditorSnapshot = EditorSnapshot(simulation: .classicChrome, settings: .default)
    @State private var savedBaseline: EditorFullSnapshot = EditorFullSnapshot(
        name: "My Recipe",
        descriptionText: "",
        author: "GrainDeck",
        category: .universal,
        tagsText: "",
        simulation: .classicChrome,
        settings: .default
    )
    @State private var undoStack: [EditorSnapshot] = []

    @State private var expandFilmAndDr = false
    @State private var expandWb = false
    @State private var expandTone = false
    @State private var expandTexture = false
    @State private var expandMeta = false

    @State private var showBasePicker = false
    @State private var showDiffAlert = false
    @State private var showVersions = false
    @State private var savedBanner = false
    @State private var hasInitializedNewRecipe = false
    @State private var isUnsavedImportedRecipe = false
    @State private var showDuplicateNameAlert = false
    @State private var duplicateNameAlertMessage = ""
    @State private var showBundledSaveChoice = false
    @State private var photoMatchItem: PhotosPickerItem?
    @State private var photoMatchNote: String?
    @State private var editorErrorMessage: String?
    @State private var previewHeightFraction: CGFloat = 0.46
    @State private var dragStartFraction: CGFloat? = nil

    private var lang: AppLanguage { store.language }

    private var currentFullSnapshot: EditorFullSnapshot {
        EditorFullSnapshot(
            name: name,
            descriptionText: descriptionText,
            author: author,
            category: category,
            tagsText: tagsText,
            simulation: simulation,
            settings: settings.normalized(for: simulation)
        )
    }

    private var hasUnsavedChanges: Bool {
        isUnsavedImportedRecipe || currentFullSnapshot != savedBaseline
    }

    var body: some View {
        NavigationStack {
            GeometryReader { geo in
                let isWideLayout = geo.size.width >= 680
                let clampedFraction = min(max(previewHeightFraction, 0.30), 0.70)
                let previewHeight = isWideLayout
                    ? max(220, geo.size.height - 220)
                    : max(120, geo.size.height * clampedFraction - 118)

                if isWideLayout {
                    HStack(alignment: .top, spacing: 14) {
                        VStack(spacing: 8) {
                            topEditorBar
                            InteractiveRecipePreviewPanel(
                                simulation: $simulation,
                                settings: $settings,
                                defaultPreviewAsset: previewAsset,
                                lang: lang,
                                customPhoto: $customPhoto,
                                allRecipesForCompare: store.allRecipes,
                                maxPreviewHeight: previewHeight,
                                initialSplitMode: ProcessInfo.processInfo.arguments.contains("--onboarding-capture-editor"),
                                onBeforeEdit: { pushUndo() }
                            )
                            actionBar
                            Spacer(minLength: 0)
                        }
                        .frame(width: geo.size.width * 0.50)
                        .padding(.leading, 12)
                        .padding(.top, 4)

                        editorParametersScrollView
                    }
                } else {
                    VStack(spacing: 6) {
                        topEditorBar
                            .padding(.horizontal, 12)
                            .padding(.top, 4)

                        InteractiveRecipePreviewPanel(
                            simulation: $simulation,
                            settings: $settings,
                            defaultPreviewAsset: previewAsset,
                            lang: lang,
                            customPhoto: $customPhoto,
                            allRecipesForCompare: store.allRecipes,
                            maxPreviewHeight: previewHeight,
                            initialSplitMode: ProcessInfo.processInfo.arguments.contains("--onboarding-capture-editor"),
                            onBeforeEdit: { pushUndo() }
                        )
                        .padding(.horizontal, 12)

                        previewResizeHandle(containerHeight: geo.size.height)

                        actionBar

                        editorParametersScrollView
                    }
                }
            }
            .background(GrainDeckColors.pageBackground(colorScheme))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar(.hidden, for: .navigationBar)
            .onAppear {
                #if DEBUG
                if ProcessInfo.processInfo.arguments.contains("--onboarding-capture-editor") {
                    simulation = .acros
                    settings = RecipeSettings(
                        dynamicRange: .dr200,
                        highlight: 1.0,
                        shadow: 1.5,
                        sharpness: 1,
                        highIsoNR: -2,
                        clarity: 2,
                        grainEffect: .weakSmall
                    )
                    expandTone = true
                    previewHeightFraction = 0.45
                    hasInitializedNewRecipe = true
                    return
                }
                #endif
                if let editingRecipe {
                    loadRecipe(editingRecipe)
                    self.editingRecipe = nil
                    hasInitializedNewRecipe = true
                } else if !hasInitializedNewRecipe {
                    if let draft = store.loadEditorDraft() {
                        restoreDraft(draft)
                    } else {
                        startNewRecipe()
                    }
                    hasInitializedNewRecipe = true
                }
            }
            .onChange(of: editingRecipe) { newValue in
                if let newValue {
                    loadRecipe(newValue)
                    editingRecipe = nil
                    hasInitializedNewRecipe = true
                }
            }
            .onChange(of: currentFullSnapshot) { _ in
                guard hasInitializedNewRecipe,
                      !ProcessInfo.processInfo.arguments.contains("--onboarding-capture-editor") else { return }
                store.saveEditorDraft(makeDraftState())
            }
            .onChange(of: scenePhase) { newPhase in
                guard hasInitializedNewRecipe,
                      !ProcessInfo.processInfo.arguments.contains("--onboarding-capture-editor") else { return }
                if newPhase == .inactive || newPhase == .background {
                    store.saveEditorDraft(makeDraftState())
                }
            }
            .onChange(of: photoMatchItem) { newItem in
                guard let newItem else { return }
                photoMatchItem = nil
                Task {
                    guard let data = try? await newItem.loadTransferable(type: Data.self) else {
                        await MainActor.run {
                            editorErrorMessage = L10n.tr(
                                "Не удалось загрузить фото для анализа.",
                                "Could not load photo for analysis.",
                                lang: lang
                            )
                        }
                        return
                    }
                    let currentLang = lang
                    let res: PhotoAnalysisResult? = await withCheckedContinuation { continuation in
                        DispatchQueue.global(qos: .userInitiated).async {
                            let img = PreviewImageLoader.shared.downsampleImage(data: data, maxDimension: 1000)
                                ?? UIImage(data: data).map { PreviewImageLoader.shared.downscale($0, maxDimension: 1000) }
                            let analyzed = img.flatMap { PhotoToRecipeAnalyzer.analyze(image: $0, lang: currentLang) }
                            continuation.resume(returning: analyzed)
                        }
                    }
                    await MainActor.run {
                        if let res {
                            pushUndo()
                            loadRecipe(res.recipe)
                            photoMatchNote = res.reason
                        } else {
                            editorErrorMessage = L10n.tr(
                                "Не удалось проанализировать изображение. Попробуйте другое фото.",
                                "Could not analyze image. Please try another photo.",
                                lang: lang
                            )
                        }
                    }
                }
            }
            .alert(
                L10n.tr("Ошибка", "Error", lang: lang),
                isPresented: Binding(
                    get: { editorErrorMessage != nil },
                    set: { if !$0 { editorErrorMessage = nil } }
                )
            ) {
                Button("OK", role: .cancel) { editorErrorMessage = nil }
            } message: {
                Text(editorErrorMessage ?? "")
            }
            .sheet(isPresented: $showBasePicker) {
                SearchableRecipePickerSheet(
                    title: L10n.tr("Выбрать базовый рецепт", "Pick Base Recipe", lang: lang),
                    recipes: store.allRecipes,
                    lang: lang,
                    onSelect: { rec in
                        loadRecipe(rec)
                        showBasePicker = false
                    },
                    onCancel: { showBasePicker = false }
                )
            }
            .sheet(isPresented: $showVersions) {
                NavigationStack {
                    let versions = store.versions(for: recipeId)
                    let current = buildCurrentRecipe()
                    List {
                        if versions.isEmpty {
                            Text(L10n.tr("История версий пуста.", "No saved versions yet.", lang: lang))
                                .foregroundStyle(.secondary)
                        } else {
                            ForEach(Array(versions.enumerated()), id: \.element.id) { idx, v in
                                let prevRecipe = idx + 1 < versions.count ? versions[idx + 1].recipe : nil
                                let changes = prevRecipe.map { parameterDiffs(from: $0, to: v.recipe) } ?? []
                                let vsCurrent = parameterDiffs(from: current, to: v.recipe)
                                VStack(alignment: .leading, spacing: 6) {
                                    HStack {
                                        Text("v\(v.version) · \(v.recipe.name)")
                                            .font(.subheadline.bold())
                                        Spacer()
                                        Text(v.timestamp.formatted(date: .abbreviated, time: .shortened))
                                            .font(.caption2)
                                            .foregroundStyle(.secondary)
                                    }

                                    if !changes.isEmpty {
                                        Text(L10n.tr("Изменения в этой версии:", "Changes in this version:", lang: lang))
                                            .font(.caption2.weight(.semibold))
                                            .foregroundStyle(GrainDeckColors.accent(colorScheme))
                                        ForEach(Array(changes.enumerated()), id: \.offset) { _, diff in
                                            HStack(spacing: 4) {
                                                Text(diff.label)
                                                    .font(.caption2.weight(.medium))
                                                    .foregroundStyle(.secondary)
                                                Spacer()
                                                Text(diff.oldVal)
                                                    .font(.caption2.monospaced())
                                                    .foregroundStyle(.secondary)
                                                Text("→")
                                                    .font(.caption2)
                                                    .foregroundStyle(GrainDeckColors.accent(colorScheme))
                                                Text(diff.newVal)
                                                    .font(.caption2.monospaced().bold())
                                            }
                                        }
                                    } else if prevRecipe == nil {
                                        Text(L10n.tr("Начальная сохранённая версия", "Initial saved version", lang: lang))
                                            .font(.caption2)
                                            .foregroundStyle(.secondary)
                                    } else {
                                        Text(L10n.tr("Без изменений параметров относительно предыдущей версии", "No parameter changes vs previous version", lang: lang))
                                            .font(.caption2)
                                            .foregroundStyle(.secondary)
                                    }

                                    if !vsCurrent.isEmpty {
                                        Text("\(L10n.tr("Отличий от текущего:", "Diff vs current:", lang: lang)) \(vsCurrent.count)")
                                            .font(.caption2)
                                            .foregroundStyle(.secondary)
                                    }

                                    Button {
                                        loadRecipe(v.recipe)
                                        showVersions = false
                                    } label: {
                                        Label(L10n.fmt("Восстановить v%d", "Restore v%d", lang: lang, v.version), systemImage: "arrow.uturn.backward")
                                            .font(.caption.weight(.semibold))
                                            .frame(maxWidth: .infinity)
                                    }
                                    .buttonStyle(.bordered)
                                    .padding(.top, 2)
                                }
                                .padding(.vertical, 4)
                            }
                        }
                    }
                    .navigationTitle(L10n.tr("История версий", "Version History", lang: lang))
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button(L10n.tr("Закрыть", "Close", lang: lang)) { showVersions = false }
                        }
                    }
                }
            }
            .alert(L10n.tr("Отличия от исходного", "Changes vs Original", lang: lang), isPresented: $showDiffAlert) {
                Button("OK", role: .cancel) {}
            } message: {
                Text(diffSummary())
            }
            .alert(L10n.tr("Ошибка сохранения", "Save Error", lang: lang), isPresented: $showDuplicateNameAlert) {
                Button("OK", role: .cancel) {}
            } message: {
                Text(duplicateNameAlertMessage)
            }
            .alert(L10n.tr("Изменение базового рецепта", "Editing Default Recipe", lang: lang), isPresented: $showBundledSaveChoice) {
                Button(L10n.tr("Изменить базовый рецепт", "Overwrite Default Recipe", lang: lang)) {
                    let saved = store.saveUserRecipe(buildCurrentRecipe())
                    loadRecipe(saved)
                    savedBanner = true
                }
                Button(L10n.tr("Создать копию", "Create Copy", lang: lang)) {
                    let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
                    let baseName = trimmed.isEmpty ? "My Recipe" : trimmed
                    let copyName = store.uniqueRecipeName(base: "\(baseName) \(L10n.tr("(изм.)", "(Edited)", lang: lang))")
                    var copy = buildCurrentRecipe()
                    copy = FilmRecipe(
                        id: "user-\(UUID().uuidString.prefix(8).lowercased())",
                        name: copyName,
                        subtitle: copy.subtitle,
                        description: copy.description,
                        cameraModels: copy.cameraModels,
                        category: copy.category,
                        tags: copy.tags,
                        author: copy.author,
                        version: 1,
                        simulation: copy.simulation,
                        settings: copy.settings,
                        previewAsset: copy.previewAsset,
                        createdAt: copy.createdAt,
                        updatedAt: copy.updatedAt,
                        isUserCreated: true,
                        isFavorite: false
                    )
                    let saved = store.saveUserRecipe(copy)
                    loadRecipe(saved)
                    savedBanner = true
                }
                Button(L10n.tr("Отмена", "Cancel", lang: lang), role: .cancel) {}
            } message: {
                Text(L10n.tr(
                    "Вы меняете базовый рецепт из каталога. Вы можете перезаписать его (в любой момент его можно восстановить в Настройках) или сохранить отдельной копией с пометкой об изменении.",
                    "You are editing a default catalog recipe. You can overwrite it (you can always restore it in Settings) or save it as a separate edited copy.",
                    lang: lang
                ))
            }
        }
    }

    private var editorParametersScrollView: some View {
        ScrollView {
            LazyVStack(spacing: 8) {
                if let photoMatchNote {
                    Text(photoMatchNote)
                        .font(.caption)
                        .padding(10)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(GrainDeckColors.secondaryBadgeBg(colorScheme))
                        .foregroundStyle(GrainDeckColors.secondaryBadgeFg(colorScheme))
                        .clipShape(RoundedRectangle(cornerRadius: 10))
                }

                editorSectionCard(
                    title: L10n.tr("1. Плёнка и динамический диапазон", "1. Film Simulation & DR", lang: lang),
                    subtitle: "\(simulation.shortName) · \(settings.dynamicRange.label)",
                    isExpanded: $expandFilmAndDr
                ) {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 6) {
                            ForEach(FilmSimulation.allCases) { sim in
                                FilterChipButton(title: sim.shortName, selected: simulation == sim) {
                                    pushUndo()
                                    simulation = sim
                                    settings = settings.normalized(for: sim)
                                }
                            }
                        }
                    }
                    Text(simulation.description(lang: lang))
                        .font(.caption)
                        .foregroundStyle(.secondary)

                    labeledSegmentedPicker(
                        title: "Dynamic Range",
                        selection: Binding(
                            get: { settings.dynamicRange },
                            set: {
                                if settings.dynamicRange != $0 {
                                    pushUndo()
                                    settings.dynamicRange = $0
                                }
                            }
                        ),
                        defaultValue: RecipeSettings.default.dynamicRange
                    ) {
                        ForEach(DynamicRange.allCases) { dr in Text(dr.label).tag(dr) }
                    }

                    labeledSegmentedPicker(
                        title: "D-Range Priority",
                        selection: Binding(
                            get: { settings.dRangePriority },
                            set: {
                                if settings.dRangePriority != $0 {
                                    pushUndo()
                                    settings.dRangePriority = $0
                                }
                            }
                        ),
                        defaultValue: RecipeSettings.default.dRangePriority
                    ) {
                        ForEach(DRangePriority.allCases) { p in Text(p.label).tag(p) }
                    }

                    if settings.dRangePriority != .off {
                        Text(L10n.tr(
                            "D-Range Priority автоматически сбалансирует света и тени (ручные Highlight/Shadow ослаблены).",
                            "D-Range Priority automatically balances highlights & shadows (manual Highlight/Shadow attenuated).",
                            lang: lang
                        ))
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                    }
                }

                editorSectionCard(
                    title: L10n.tr("2. Баланс белого и сдвиг", "2. White Balance & Shift", lang: lang),
                    subtitle: "\(settings.whiteBalance.label) · R\(settings.wbShiftR) B\(settings.wbShiftB)",
                    isExpanded: $expandWb
                ) {
                    HStack {
                        Text(L10n.tr("Режим баланса белого", "White Balance Mode", lang: lang))
                            .font(.caption.weight(.medium))
                        Spacer()
                        resetControlButton(isDefault: settings.whiteBalance == RecipeSettings.default.whiteBalance) {
                            pushUndo()
                            settings.whiteBalance = RecipeSettings.default.whiteBalance
                        }
                    }
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 6) {
                            ForEach(WhiteBalanceMode.allCases) { wb in
                                FilterChipButton(title: wb.label, selected: settings.whiteBalance == wb) {
                                    pushUndo()
                                    settings.whiteBalance = wb
                                }
                            }
                        }
                    }

                    if settings.whiteBalance == .colorTemp {
                        intStepperSlider(
                            title: L10n.tr("Кельвины (K)", "Color Temp (K)", lang: lang),
                            value: $settings.wbColorTemp,
                            range: 2500...10000,
                            step: 100,
                            defaultValue: RecipeSettings.default.wbColorTemp
                        )
                    }
                    intStepperSlider(title: "WB Shift R", value: $settings.wbShiftR, range: -9...9, step: 1, defaultValue: RecipeSettings.default.wbShiftR)
                    intStepperSlider(title: "WB Shift B", value: $settings.wbShiftB, range: -9...9, step: 1, defaultValue: RecipeSettings.default.wbShiftB)
                }

                editorSectionCard(
                    title: L10n.tr("3. Тон, цвет и детализация", "3. Tone, Color & Detail", lang: lang),
                    subtitle: String(format: "H %+.1f · S %+.1f · Sharp %+d", settings.highlight, settings.shadow, settings.sharpness),
                    isExpanded: $expandTone
                ) {
                    doubleStepperSlider(title: "Highlight", value: $settings.highlight, range: -2.0...4.0, step: 0.5, defaultValue: RecipeSettings.default.highlight)
                    doubleStepperSlider(title: "Shadow", value: $settings.shadow, range: -2.0...4.0, step: 0.5, defaultValue: RecipeSettings.default.shadow)

                    if simulation.isMonochrome {
                        if simulation.supportsMonoToning {
                            intStepperSlider(title: "Mono Warm/Cool", value: $settings.monoWC, range: -18...18, step: 1, defaultValue: RecipeSettings.default.monoWC)
                            intStepperSlider(title: "Mono Magenta/Green", value: $settings.monoMG, range: -18...18, step: 1, defaultValue: RecipeSettings.default.monoMG)
                        }
                    } else {
                        intStepperSlider(title: "Color", value: $settings.color, range: -4...4, step: 1, defaultValue: RecipeSettings.default.color)
                    }
                    intStepperSlider(title: "Sharpness", value: $settings.sharpness, range: -4...4, step: 1, defaultValue: RecipeSettings.default.sharpness)
                    intStepperSlider(title: "High ISO NR", value: $settings.highIsoNR, range: -4...4, step: 1, defaultValue: RecipeSettings.default.highIsoNR)
                    intStepperSlider(title: "Clarity", value: $settings.clarity, range: -5...5, step: 1, defaultValue: RecipeSettings.default.clarity)
                }

                editorSectionCard(
                    title: L10n.tr("4. Зерно и Color Chrome", "4. Grain & Color Chrome", lang: lang),
                    subtitle: "\(settings.grainEffect.label) · CC \(settings.colorChromeEffect.label)",
                    isExpanded: $expandTexture
                ) {
                    HStack {
                        Text("Grain Effect")
                            .font(.caption.weight(.medium))
                        Spacer()
                        resetControlButton(isDefault: settings.grainEffect == RecipeSettings.default.grainEffect) {
                            pushUndo()
                            settings.grainEffect = RecipeSettings.default.grainEffect
                        }
                    }
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 6) {
                            ForEach(GrainEffect.allCases) { g in
                                FilterChipButton(title: g.label, selected: settings.grainEffect == g) {
                                    pushUndo()
                                    settings.grainEffect = g
                                }
                            }
                        }
                    }
                    if simulation.isMonochrome {
                        Text(L10n.tr(
                            "Color Chrome недоступен для монохромных симуляций.",
                            "Color Chrome is unavailable for monochrome simulations.",
                            lang: lang
                        ))
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                    } else {
                        labeledSegmentedPicker(
                            title: "Color Chrome Effect",
                            selection: Binding(
                                get: { settings.colorChromeEffect },
                                set: {
                                    if settings.colorChromeEffect != $0 {
                                        pushUndo()
                                        settings.colorChromeEffect = $0
                                    }
                                }
                            ),
                            defaultValue: RecipeSettings.default.colorChromeEffect
                        ) {
                            ForEach(ColorChromeLevel.allCases) { c in Text(c.label).tag(c) }
                        }
                        labeledSegmentedPicker(
                            title: "Color Chrome FX Blue",
                            selection: Binding(
                                get: { settings.colorChromeFxBlue },
                                set: {
                                    if settings.colorChromeFxBlue != $0 {
                                        pushUndo()
                                        settings.colorChromeFxBlue = $0
                                    }
                                }
                            ),
                            defaultValue: RecipeSettings.default.colorChromeFxBlue
                        ) {
                            ForEach(ColorChromeLevel.allCases) { c in Text(c.label).tag(c) }
                        }
                    }
                }

                editorSectionCard(
                    title: L10n.tr("5. Название и метаданные", "5. Name & Metadata", lang: lang),
                    subtitle: name,
                    isExpanded: $expandMeta
                ) {
                    TextField(L10n.tr("Название рецепта", "Recipe Name", lang: lang), text: $name)
                        .textFieldStyle(.roundedBorder)
                        .onChange(of: name) { val in
                            let clean = InputSanitizer.sanitizeText(val, maxLength: 64)
                            if clean != val { name = clean }
                        }
                    TextField(L10n.tr("Описание", "Description", lang: lang), text: $descriptionText)
                        .textFieldStyle(.roundedBorder)
                        .onChange(of: descriptionText) { val in
                            let clean = InputSanitizer.sanitizeText(val, maxLength: 300, allowNewlines: true)
                            if clean != val { descriptionText = clean }
                        }
                    Picker(L10n.tr("Категория", "Category", lang: lang), selection: $category) {
                        ForEach(RecipeCategory.allCases) { c in Text(c.title(lang: lang)).tag(c) }
                    }
                    TextField(L10n.tr("Теги (через запятую)", "Tags (comma-separated)", lang: lang), text: $tagsText)
                        .textFieldStyle(.roundedBorder)
                        .onChange(of: tagsText) { val in
                            let clean = InputSanitizer.sanitizeText(val, maxLength: 200)
                            if clean != val { tagsText = clean }
                        }
                    TextField(L10n.tr("Автор", "Author", lang: lang), text: $author)
                        .textFieldStyle(.roundedBorder)
                        .onChange(of: author) { val in
                            let clean = InputSanitizer.sanitizeText(val, maxLength: 48)
                            if clean != val { author = clean }
                        }
                }

                bottomSaveAndTransferSection
            }
            .padding(.horizontal, 12)
            .padding(.bottom, 16)
        }
    }

    private var topEditorBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 6) {
                Button {
                    editingRecipe = nil
                    startNewRecipe()
                } label: {
                    Label(L10n.tr("Новый", "New", lang: lang), systemImage: "doc.badge.plus")
                        .font(.caption2.weight(.semibold))
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                }
                .buttonStyle(.bordered)

                Button {
                    guard let prev = undoStack.popLast() else { return }
                    simulation = prev.simulation
                    settings = prev.settings
                } label: {
                    Label(L10n.tr("Отмена", "Undo", lang: lang), systemImage: "arrow.uturn.backward")
                        .font(.caption2.weight(.semibold))
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                }
                .buttonStyle(.bordered)
                .disabled(undoStack.isEmpty)

                Button {
                    pushUndo()
                    simulation = baseline.simulation
                    settings = baseline.settings
                } label: {
                    Label(L10n.tr("Сброс", "Reset", lang: lang), systemImage: "arrow.counterclockwise")
                        .font(.caption2.weight(.semibold))
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                }
                .buttonStyle(.bordered)

                Button { showVersions = true } label: {
                    Label(L10n.tr("Версии", "Versions", lang: lang), systemImage: "clock.arrow.circlepath")
                        .font(.caption2.weight(.semibold))
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                }
                .buttonStyle(.bordered)
            }
        }
    }

    private var actionBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 6) {
                PhotosPicker(selection: $photoMatchItem, matching: .images) {
                    Label(L10n.tr("По фото", "Photo", lang: lang), systemImage: "wand.and.stars")
                        .font(.caption2.weight(.semibold))
                }
                .buttonStyle(.bordered)

                Button { showDiffAlert = true } label: {
                    Label(L10n.tr("Правки", "Diff", lang: lang), systemImage: "arrow.left.arrow.right")
                        .font(.caption2.weight(.semibold))
                }
                .buttonStyle(.bordered)

                Button { showBasePicker = true } label: {
                    Label(L10n.tr("База", "Base", lang: lang), systemImage: "film.stack")
                        .font(.caption2.weight(.semibold))
                }
                .buttonStyle(.bordered)
            }
            .padding(.horizontal, 12)
        }
    }

    private func previewResizeHandle(containerHeight: CGFloat) -> some View {
        ZStack {
            Capsule()
                .fill(GrainDeckColors.accent(colorScheme).opacity(0.9))
                .frame(width: 44, height: 5)
        }
        .frame(maxWidth: .infinity)
        .frame(height: 26)
        .contentShape(Rectangle())
        .highPriorityGesture(
            DragGesture(minimumDistance: 0, coordinateSpace: .global)
                .onChanged { value in
                    if dragStartFraction == nil {
                        dragStartFraction = previewHeightFraction
                    }
                    let base = dragStartFraction ?? previewHeightFraction
                    let delta = value.translation.height / max(containerHeight, 1)
                    previewHeightFraction = min(max(base + delta, 0.30), 0.70)
                }
                .onEnded { _ in
                    dragStartFraction = nil
                }
        )
    }

    private var bottomSaveAndTransferSection: some View {
        let dirty = hasUnsavedChanges
        return VStack(spacing: 10) {
            Button {
                let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
                if trimmed.isEmpty {
                    duplicateNameAlertMessage = L10n.tr(
                        "Введите название рецепта в разделе «5. Название и метаданные».",
                        "Please enter a recipe name in section '5. Name & Metadata'.",
                        lang: lang
                    )
                    expandMeta = true
                    showDuplicateNameAlert = true
                    return
                }
                guard store.isNameUnique(trimmed, excludingId: recipeId) else {
                    duplicateNameAlertMessage = L10n.fmt(
                        "Рецепт с названием «%@» уже существует. Требуется сменить название рецепта в разделе «5. Название и метаданные».",
                        "A recipe named '%@' already exists. Please change the recipe name in section '5. Name & Metadata'.",
                        lang: lang,
                        trimmed
                    )
                    expandMeta = true
                    showDuplicateNameAlert = true
                    return
                }
                if store.isBundledRecipe(id: recipeId) {
                    showBundledSaveChoice = true
                    return
                }
                let saved = store.saveUserRecipe(buildCurrentRecipe())
                loadRecipe(saved)
                savedBanner = true
            } label: {
                HStack(spacing: 8) {
                    Image(systemName: dirty ? "square.and.arrow.down.fill" : (savedBanner ? "checkmark.circle.fill" : "square.and.arrow.down"))
                    Text(
                        dirty
                            ? L10n.tr("Сохранить изменения", "Save Changes", lang: lang)
                            : (savedBanner
                                ? L10n.tr("Сохранено ✓", "Saved ✓", lang: lang)
                                : L10n.tr("Нет изменений", "No Changes", lang: lang))
                    )
                }
                .font(.subheadline.weight(.bold))
                .frame(maxWidth: .infinity)
                .padding(.vertical, 12)
                .background(
                    dirty
                        ? GrainDeckColors.accent(colorScheme)
                        : GrainDeckColors.pillSurface(colorScheme)
                )
                .foregroundStyle(
                    dirty
                        ? Color(hex: 0x100C08)
                        : Color.secondary.opacity(0.55)
                )
                .clipShape(RoundedRectangle(cornerRadius: 12))
                .overlay(
                    RoundedRectangle(cornerRadius: 12)
                        .stroke(
                            dirty ? Color.clear : GrainDeckColors.cardBorder(colorScheme),
                            lineWidth: 1
                        )
                )
            }
            .buttonStyle(.plain)
            .disabled(!dirty)

            Button {
                onTransferToCamera(buildCurrentRecipe())
            } label: {
                Label(L10n.tr("Записать в камеру (C1–C7)", "Write to Camera (C1–C7)", lang: lang), systemImage: "arrow.up.doc.fill")
                    .font(.subheadline.weight(.bold))
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
            }
            .buttonStyle(.borderedProminent)
        }
        .padding(.top, 6)
    }

    private func editorSectionCard<Content: View>(
        title: String,
        subtitle: String,
        isExpanded: Binding<Bool>,
        @ViewBuilder content: () -> Content
    ) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Button {
                withAnimation(.easeInOut(duration: 0.15)) { isExpanded.wrappedValue.toggle() }
            } label: {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(title).font(.subheadline.bold()).foregroundStyle(.primary)
                        Text(subtitle).font(.caption).foregroundStyle(.secondary)
                    }
                    Spacer()
                    Image(systemName: isExpanded.wrappedValue ? "chevron.up" : "chevron.down")
                        .font(.caption).foregroundStyle(.secondary)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)

            if isExpanded.wrappedValue {
                Divider()
                content()
            }
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(GrainDeckColors.cardSurface(colorScheme))
        .clipShape(RoundedRectangle(cornerRadius: 12))
        .overlay(RoundedRectangle(cornerRadius: 12).stroke(GrainDeckColors.cardBorder(colorScheme), lineWidth: 1))
        .contentShape(Rectangle())
        .onTapGesture {
            if !isExpanded.wrappedValue {
                withAnimation(.easeInOut(duration: 0.15)) { isExpanded.wrappedValue = true }
            }
        }
    }

    private func resetControlButton(isDefault: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: "arrow.counterclockwise")
                .font(.caption.weight(.semibold))
                .foregroundStyle(isDefault ? Color.secondary.opacity(0.3) : GrainDeckColors.accent(colorScheme))
        }
        .buttonStyle(.borderless)
        .disabled(isDefault)
        .accessibilityLabel(L10n.tr("Сбросить", "Reset", lang: lang))
    }

    private func labeledSegmentedPicker<T: Hashable, Content: View>(
        title: String,
        selection: Binding<T>,
        defaultValue: T,
        @ViewBuilder content: () -> Content
    ) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text(title).font(.caption.weight(.medium))
                Spacer()
                resetControlButton(isDefault: selection.wrappedValue == defaultValue) {
                    selection.wrappedValue = defaultValue
                }
            }
            Picker(title, selection: selection) {
                content()
            }
            .pickerStyle(.segmented)
        }
    }

    private func intStepperSlider(title: String, value: Binding<Int>, range: ClosedRange<Int>, step: Int, defaultValue: Int) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(spacing: 6) {
                Text(title).font(.caption.weight(.medium))
                Spacer()
                resetControlButton(isDefault: value.wrappedValue == defaultValue) {
                    pushUndo()
                    value.wrappedValue = defaultValue
                }
                Button {
                    pushUndo()
                    value.wrappedValue = max(range.lowerBound, value.wrappedValue - step)
                } label: { Image(systemName: "minus.circle") }
                .buttonStyle(.borderless)
                Text("\(value.wrappedValue >= 0 && range.lowerBound < 0 ? "+" : "")\(value.wrappedValue)")
                    .font(.caption.monospacedDigit().bold())
                    .frame(minWidth: 42)
                Button {
                    pushUndo()
                    value.wrappedValue = min(range.upperBound, value.wrappedValue + step)
                } label: { Image(systemName: "plus.circle") }
                .buttonStyle(.borderless)
            }
            Slider(
                value: Binding(
                    get: { Double(value.wrappedValue) },
                    set: { value.wrappedValue = Int(($0 / Double(step)).rounded()) * step }
                ),
                in: Double(range.lowerBound)...Double(range.upperBound),
                step: Double(step),
                onEditingChanged: { editing in
                    if editing { pushUndo() }
                }
            )
        }
    }

    private func doubleStepperSlider(title: String, value: Binding<Double>, range: ClosedRange<Double>, step: Double, defaultValue: Double) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(spacing: 6) {
                Text(title).font(.caption.weight(.medium))
                Spacer()
                resetControlButton(isDefault: abs(value.wrappedValue - defaultValue) < 0.01) {
                    pushUndo()
                    value.wrappedValue = defaultValue
                }
                Button {
                    pushUndo()
                    value.wrappedValue = max(range.lowerBound, value.wrappedValue - step)
                } label: { Image(systemName: "minus.circle") }
                .buttonStyle(.borderless)
                Text(String(format: "%+.1f", value.wrappedValue))
                    .font(.caption.monospacedDigit().bold())
                    .frame(minWidth: 42)
                Button {
                    pushUndo()
                    value.wrappedValue = min(range.upperBound, value.wrappedValue + step)
                } label: { Image(systemName: "plus.circle") }
                .buttonStyle(.borderless)
            }
            Slider(
                value: value,
                in: range,
                step: step,
                onEditingChanged: { editing in
                    if editing { pushUndo() }
                }
            )
        }
    }

    private func pushUndo() {
        let snap = EditorSnapshot(simulation: simulation, settings: settings)
        if undoStack.last != snap {
            undoStack.append(snap)
            if undoStack.count > 40 { undoStack.removeFirst() }
        }
        savedBanner = false
    }

    private func startNewRecipe() {
        recipeId = "user-\(UUID().uuidString.prefix(8).lowercased())"
        name = store.uniqueRecipeName(base: "My Recipe")
        descriptionText = ""
        author = "GrainDeck"
        category = .universal
        tagsText = ""
        previewAsset = "universal-01.jpg"
        simulation = .classicChrome
        settings = .default
        baseline = EditorSnapshot(simulation: simulation, settings: settings)
        savedBaseline = EditorFullSnapshot(
            name: name,
            descriptionText: descriptionText,
            author: author,
            category: category,
            tagsText: tagsText,
            simulation: simulation,
            settings: settings
        )
        undoStack.removeAll()
        isUnsavedImportedRecipe = false
        savedBanner = false
    }

    private func loadRecipe(_ rec: FilmRecipe) {
        recipeId = rec.id
        name = rec.name
        descriptionText = rec.description
        author = rec.author
        category = rec.categoryEnum
        tagsText = rec.tags.joined(separator: ", ")
        previewAsset = rec.previewAsset
        simulation = rec.simulation
        settings = rec.settings.normalized(for: rec.simulation)
        baseline = EditorSnapshot(simulation: simulation, settings: settings)
        savedBaseline = EditorFullSnapshot(
            name: name,
            descriptionText: descriptionText,
            author: author,
            category: category,
            tagsText: tagsText,
            simulation: simulation,
            settings: settings
        )
        undoStack.removeAll()
        isUnsavedImportedRecipe = !store.allRecipes.contains(where: { $0.id == rec.id }) && !store.isBundledRecipe(id: rec.id)
        savedBanner = false
    }

    private func makeDraftState() -> EditorDraftState {
        EditorDraftState(
            recipeId: recipeId,
            name: name,
            descriptionText: descriptionText,
            author: author,
            categoryRaw: category.rawValue,
            tagsText: tagsText,
            previewAsset: previewAsset,
            simulation: simulation,
            settings: settings,
            baselineSimulation: baseline.simulation,
            baselineSettings: baseline.settings,
            savedName: savedBaseline.name,
            savedDescription: savedBaseline.descriptionText,
            savedAuthor: savedBaseline.author,
            savedCategoryRaw: savedBaseline.category.rawValue,
            savedTagsText: savedBaseline.tagsText,
            savedSimulation: savedBaseline.simulation,
            savedSettings: savedBaseline.settings
        )
    }

    private func restoreDraft(_ draft: EditorDraftState) {
        recipeId = draft.recipeId
        name = draft.name
        descriptionText = draft.descriptionText
        author = draft.author
        category = RecipeCategory.from(id: draft.categoryRaw)
        tagsText = draft.tagsText
        previewAsset = draft.previewAsset
        simulation = draft.simulation
        settings = draft.settings.normalized(for: draft.simulation)
        baseline = EditorSnapshot(simulation: draft.baselineSimulation, settings: draft.baselineSettings)
        savedBaseline = EditorFullSnapshot(
            name: draft.savedName,
            descriptionText: draft.savedDescription,
            author: draft.savedAuthor,
            category: RecipeCategory.from(id: draft.savedCategoryRaw),
            tagsText: draft.savedTagsText,
            simulation: draft.savedSimulation,
            settings: draft.savedSettings
        )
        undoStack.removeAll()
        savedBanner = false
    }

    private func parameterDiffs(from old: FilmRecipe, to new: FilmRecipe) -> [(label: String, oldVal: String, newVal: String)] {
        var diffs: [(String, String, String)] = []
        if old.name != new.name { diffs.append((L10n.tr("Название", "Name", lang: lang), old.name, new.name)) }
        if old.category != new.category { diffs.append((L10n.tr("Категория", "Category", lang: lang), old.categoryEnum.title(lang: lang), new.categoryEnum.title(lang: lang))) }
        if old.simulation != new.simulation { diffs.append((L10n.tr("Плёнка", "Film Sim", lang: lang), old.simulation.shortName, new.simulation.shortName)) }
        let o = old.settings
        let n = new.settings
        if o.dynamicRange != n.dynamicRange { diffs.append(("DR", o.dynamicRange.label, n.dynamicRange.label)) }
        if o.dRangePriority != n.dRangePriority { diffs.append(("DR Priority", o.dRangePriority.label, n.dRangePriority.label)) }
        if o.whiteBalance != n.whiteBalance { diffs.append(("WB", o.whiteBalance.label, n.whiteBalance.label)) }
        if o.wbColorTemp != n.wbColorTemp { diffs.append(("Kelvin", "\(o.wbColorTemp)K", "\(n.wbColorTemp)K")) }
        if o.wbShiftR != n.wbShiftR { diffs.append(("WB R", "\(o.wbShiftR)", "\(n.wbShiftR)")) }
        if o.wbShiftB != n.wbShiftB { diffs.append(("WB B", "\(o.wbShiftB)", "\(n.wbShiftB)")) }
        if o.highlight != n.highlight { diffs.append(("Highlight", String(format: "%+.1f", o.highlight), String(format: "%+.1f", n.highlight))) }
        if o.shadow != n.shadow { diffs.append(("Shadow", String(format: "%+.1f", o.shadow), String(format: "%+.1f", n.shadow))) }
        if o.color != n.color { diffs.append(("Color", "\(o.color)", "\(n.color)")) }
        if o.monoWC != n.monoWC { diffs.append(("Mono WC", "\(o.monoWC)", "\(n.monoWC)")) }
        if o.monoMG != n.monoMG { diffs.append(("Mono MG", "\(o.monoMG)", "\(n.monoMG)")) }
        if o.sharpness != n.sharpness { diffs.append(("Sharpness", "\(o.sharpness)", "\(n.sharpness)")) }
        if o.highIsoNR != n.highIsoNR { diffs.append(("High ISO NR", "\(o.highIsoNR)", "\(n.highIsoNR)")) }
        if o.clarity != n.clarity { diffs.append(("Clarity", "\(o.clarity)", "\(n.clarity)")) }
        if o.grainEffect != n.grainEffect { diffs.append(("Grain", o.grainEffect.label, n.grainEffect.label)) }
        if o.colorChromeEffect != n.colorChromeEffect { diffs.append(("Color Chrome", o.colorChromeEffect.label, n.colorChromeEffect.label)) }
        if o.colorChromeFxBlue != n.colorChromeFxBlue { diffs.append(("CC FX Blue", o.colorChromeFxBlue.label, n.colorChromeFxBlue.label)) }
        return diffs
    }

    private func buildCurrentRecipe() -> FilmRecipe {
        let tags = tagsText.split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        return FilmRecipe(
            id: recipeId,
            name: trimmed.isEmpty ? store.uniqueRecipeName(base: "My Recipe", excludingId: recipeId) : trimmed,
            description: descriptionText,
            cameraModels: ["Fujifilm X-M5"],
            category: category.rawValue,
            tags: tags,
            author: author.isEmpty ? "GrainDeck" : author,
            version: 1,
            simulation: simulation,
            settings: settings.normalized(for: simulation),
            previewAsset: previewAsset.isEmpty ? category.defaultPreviewFile : previewAsset,
            isUserCreated: true
        )
    }

    private func diffSummary() -> String {
        var lines: [String] = []
        if name != savedBaseline.name { lines.append("Name: \(name)") }
        if category != savedBaseline.category { lines.append("Category: \(category.title(lang: lang))") }
        if simulation != baseline.simulation {
            lines.append("Film Sim: \(baseline.simulation.shortName) -> \(simulation.shortName)")
        }
        if settings.dynamicRange != baseline.settings.dynamicRange {
            lines.append("DR: \(baseline.settings.dynamicRange.label) -> \(settings.dynamicRange.label)")
        }
        if settings.dRangePriority != baseline.settings.dRangePriority {
            lines.append("DR Priority: \(baseline.settings.dRangePriority.label) -> \(settings.dRangePriority.label)")
        }
        if settings.whiteBalance != baseline.settings.whiteBalance {
            lines.append("WB: \(baseline.settings.whiteBalance.label) -> \(settings.whiteBalance.label)")
        }
        if settings.wbColorTemp != baseline.settings.wbColorTemp {
            lines.append("WB Temp: \(settings.wbColorTemp)K")
        }
        if settings.wbShiftR != baseline.settings.wbShiftR || settings.wbShiftB != baseline.settings.wbShiftB {
            lines.append("WB Shift: R\(settings.wbShiftR) B\(settings.wbShiftB)")
        }
        if settings.highlight != baseline.settings.highlight { lines.append("Highlight: \(settings.highlight)") }
        if settings.shadow != baseline.settings.shadow { lines.append("Shadow: \(settings.shadow)") }
        if settings.color != baseline.settings.color { lines.append("Color: \(settings.color)") }
        if settings.monoWC != baseline.settings.monoWC { lines.append("Mono WC: \(settings.monoWC)") }
        if settings.monoMG != baseline.settings.monoMG { lines.append("Mono MG: \(settings.monoMG)") }
        if settings.sharpness != baseline.settings.sharpness { lines.append("Sharpness: \(settings.sharpness)") }
        if settings.highIsoNR != baseline.settings.highIsoNR { lines.append("High ISO NR: \(settings.highIsoNR)") }
        if settings.clarity != baseline.settings.clarity { lines.append("Clarity: \(settings.clarity)") }
        if settings.grainEffect != baseline.settings.grainEffect { lines.append("Grain: \(settings.grainEffect.label)") }
        if settings.colorChromeEffect != baseline.settings.colorChromeEffect { lines.append("Color Chrome: \(settings.colorChromeEffect.label)") }
        if settings.colorChromeFxBlue != baseline.settings.colorChromeFxBlue { lines.append("CC FX Blue: \(settings.colorChromeFxBlue.label)") }
        return lines.isEmpty
            ? L10n.tr("Изменений относительно исходного рецепта нет.", "No changes compared to original.", lang: lang)
            : lines.joined(separator: "\n")
    }
}
