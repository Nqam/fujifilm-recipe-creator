import PhotosUI
import SwiftUI
import UIKit
import UniformTypeIdentifiers

enum LibrarySortOrder: String, CaseIterable, Identifiable {
    case name
    case popularity
    case newest

    var id: String { rawValue }

    func label(lang: AppLanguage) -> String {
        switch self {
        case .name: return L10n.tr("По алфавиту", "A–Z", lang: lang)
        case .popularity: return L10n.tr("Популярные", "Popular", lang: lang)
        case .newest: return L10n.tr("Новые", "Newest", lang: lang)
        }
    }
}

struct RecipeLibraryView: View {
    @ObservedObject var store: RecipeStore
    let onlyUserRecipes: Bool
    @Binding var customPhoto: UIImage?
    let onOpenInEditor: (FilmRecipe) -> Void
    let onTransferToCamera: (FilmRecipe) -> Void

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass

    @State private var searchQuery = ""
    @State private var selectedCategory: RecipeCategory?
    @State private var selectedSimulation: FilmSimulation?
    @State private var selectedColorTemp: String?
    @State private var selectedStyle: String?
    @State private var onlyFavorites = false
    @State private var sortOrder: LibrarySortOrder = .name
    @State private var showFilters = false
    @State private var showTrash = false

    @State private var isLoadingCustomPhoto = false
    @State private var showPhotoLibraryPicker = false
    @State private var showPhotoFileImporter = false
    @State private var photoToRecipeItem: PhotosPickerItem?
    @State private var showQrImport = false
    @State private var showJsonImport = false
    @State private var jsonImportText = ""
    @State private var jsonImportError: String?
    @State private var shareTarget: FilmRecipe?
    @State private var isSelectionMode = false
    @State private var selectedIds: Set<String> = []
    @State private var showBatchDeleteConfirm = false
    @State private var singleDeleteTarget: FilmRecipe?
    @State private var errorAlertMessage: String?

    private var lang: AppLanguage { store.language }

    private var filteredRecipes: [FilmRecipe] {
        let base = store.allRecipes.filter { r in
            if onlyUserRecipes && !r.isUserCreated { return false }
            if onlyFavorites && !r.isFavorite { return false }
            if let cat = selectedCategory, r.categoryEnum != cat { return false }
            if let sim = selectedSimulation, r.simulation != sim { return false }
            if let temp = selectedColorTemp, r.categoryEnum.colorTempGroup != temp { return false }
            if let style = selectedStyle, r.categoryEnum.styleGroup != style { return false }
            if !searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                let q = searchQuery.lowercased()
                let hit = r.name.lowercased().contains(q)
                    || r.description.lowercased().contains(q)
                    || r.simulation.displayName.lowercased().contains(q)
                    || r.tags.contains { $0.lowercased().contains(q) }
                if !hit { return false }
            }
            return true
        }
        switch sortOrder {
        case .name:
            return base.sorted { $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending }
        case .popularity:
            return base.sorted {
                let f0 = $0.isFavorite ? 1 : 0
                let f1 = $1.isFavorite ? 1 : 0
                if f0 != f1 { return f0 > f1 }
                return $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending
            }
        case .newest:
            return base.sorted {
                if $0.updatedAt != $1.updatedAt { return $0.updatedAt > $1.updatedAt }
                return $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending
            }
        }
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                pinnedHeader
                if showTrash && onlyUserRecipes {
                    trashListView
                } else {
                    recipeListView
                }
            }
            .background(GrainDeckColors.pageBackground(colorScheme))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar(.hidden, for: .navigationBar)
            .sheet(isPresented: $showQrImport) {
                QrImportSheetView(lang: lang) { imported in
                    var rec = imported
                    rec.name = store.uniqueRecipeName(base: rec.name)
                    _ = store.saveUserRecipe(rec)
                }
            }
            .sheet(item: $shareTarget) { target in
                RecipeShareSheetView(recipe: target, jsonText: store.exportRecipeJSON(target), lang: lang)
            }
            .sheet(isPresented: $showPhotoLibraryPicker) {
                PhotoLibraryImagePicker(
                    onLoadingChanged: { loading in
                        isLoadingCustomPhoto = loading
                    },
                    onImagePicked: { img in
                        customPhoto = img
                    },
                    onError: { errMsg in
                        errorAlertMessage = errMsg
                    }
                )
            }
            .fileImporter(
                isPresented: $showPhotoFileImporter,
                allowedContentTypes: [.image],
                allowsMultipleSelection: false
            ) { result in
                switch result {
                case .failure(let err):
                    errorAlertMessage = err.localizedDescription
                case .success(let urls):
                    guard let url = urls.first else { return }
                    isLoadingCustomPhoto = true
                    DispatchQueue.global(qos: .userInitiated).async {
                        let didStart = url.startAccessingSecurityScopedResource()
                        defer {
                            if didStart { url.stopAccessingSecurityScopedResource() }
                        }
                        var scaled = PreviewImageLoader.shared.downsampleImage(url: url, maxDimension: 1200)
                        if scaled == nil {
                            let fileSize = (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
                            if fileSize > 0 && fileSize <= 150 * 1024 * 1024,
                               let data = try? Data(contentsOf: url),
                               let raw = UIImage(data: data) {
                                scaled = PreviewImageLoader.shared.downscale(raw, maxDimension: 1200)
                            }
                        }
                        DispatchQueue.main.async {
                            isLoadingCustomPhoto = false
                            if let scaled {
                                customPhoto = scaled
                            } else {
                                errorAlertMessage = L10n.tr(
                                    "Не удалось загрузить изображение. Выберите файл JPEG, PNG или HEIC.",
                                    "Could not load image. Please select a JPEG, PNG, or HEIC file.",
                                    lang: lang
                                )
                            }
                        }
                    }
                }
            }
            .alert(
                L10n.fmt("Удалить выбранные рецепты (%d)?", "Delete Selected Recipes (%d)?", lang: lang, selectedIds.count),
                isPresented: $showBatchDeleteConfirm
            ) {
                Button(L10n.tr("Удалить", "Delete", lang: lang), role: .destructive) {
                    store.deleteRecipes(ids: selectedIds)
                    selectedIds.removeAll()
                    isSelectionMode = false
                }
                Button(L10n.tr("Отмена", "Cancel", lang: lang), role: .cancel) {}
            } message: {
                Text(L10n.tr(
                    "Пользовательские рецепты будут перемещены в корзину, а базовые рецепты можно восстановить в Настройках.",
                    "Custom recipes will be moved to Trash, and default recipes can be restored anytime in Settings.",
                    lang: lang
                ))
            }
            .alert(
                L10n.tr("Удалить рецепт?", "Delete Recipe?", lang: lang),
                isPresented: Binding(
                    get: { singleDeleteTarget != nil },
                    set: { if !$0 { singleDeleteTarget = nil } }
                )
            ) {
                Button(L10n.tr("Удалить", "Delete", lang: lang), role: .destructive) {
                    if let target = singleDeleteTarget {
                        store.deleteRecipe(target)
                    }
                    singleDeleteTarget = nil
                }
                Button(L10n.tr("Отмена", "Cancel", lang: lang), role: .cancel) {
                    singleDeleteTarget = nil
                }
            } message: {
                if let target = singleDeleteTarget {
                    Text(
                        target.isUserCreated
                            ? L10n.fmt("Переместить «%@» в корзину?", "Move '%@' to Trash?", lang: lang, target.name)
                            : L10n.fmt("Удалить базовый рецепт «%@»? Его можно восстановить в Настройках.", "Delete default recipe '%@'? You can restore it in Settings.", lang: lang, target.name)
                    )
                }
            }
            .alert(L10n.tr("Импорт JSON", "Import JSON", lang: lang), isPresented: $showJsonImport) {
                TextField("JSON", text: $jsonImportText)
                    .onChange(of: jsonImportText) { val in
                        let clean = InputSanitizer.sanitizeText(val, maxLength: 32_768, allowNewlines: true)
                        if clean != val { jsonImportText = clean }
                    }
                Button(L10n.tr("Импортировать", "Import", lang: lang)) {
                    if store.importRecipeJSON(jsonImportText) != nil {
                        jsonImportText = ""
                        jsonImportError = nil
                    } else {
                        let msg = L10n.tr("Некорректный JSON рецепта. Проверьте формат данных.", "Invalid recipe JSON. Please check the format.", lang: lang)
                        jsonImportError = msg
                        errorAlertMessage = msg
                    }
                }
                Button(L10n.tr("Отмена", "Cancel", lang: lang), role: .cancel) {}
            } message: {
                Text(jsonImportError ?? L10n.tr("Вставьте JSON рецепта.", "Paste recipe JSON.", lang: lang))
            }
            .onChange(of: photoToRecipeItem) { newItem in
                guard let newItem else { return }
                photoToRecipeItem = nil
                Task {
                    guard let data = try? await newItem.loadTransferable(type: Data.self) else {
                        await MainActor.run {
                            errorAlertMessage = L10n.tr(
                                "Не удалось загрузить фото для анализа.",
                                "Could not load photo for analysis.",
                                lang: lang
                            )
                        }
                        return
                    }
                    let recipe: FilmRecipe? = await withCheckedContinuation { continuation in
                        DispatchQueue.global(qos: .userInitiated).async {
                            let img = PreviewImageLoader.shared.downsampleImage(data: data, maxDimension: 1000)
                                ?? UIImage(data: data).map { PreviewImageLoader.shared.downscale($0, maxDimension: 1000) }
                            let analyzed = img.flatMap { PhotoToRecipeAnalyzer.analyze(image: $0)?.recipe }
                            continuation.resume(returning: analyzed)
                        }
                    }
                    await MainActor.run {
                        if let recipe {
                            onOpenInEditor(recipe)
                        } else {
                            errorAlertMessage = L10n.tr(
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
                    get: { errorAlertMessage != nil },
                    set: { if !$0 { errorAlertMessage = nil } }
                )
            ) {
                Button("OK", role: .cancel) { errorAlertMessage = nil }
            } message: {
                Text(errorAlertMessage ?? "")
            }
        }
    }

    private var pinnedHeader: some View {
        let btnSize: CGFloat = onlyUserRecipes ? 33 : 36
        let iconSize: CGFloat = onlyUserRecipes ? 17 : 18

        return VStack(spacing: 6) {
            HStack(spacing: 8) {
                HStack(spacing: 6) {
                    Image(systemName: "magnifyingglass")
                        .font(.system(size: 13.5))
                        .foregroundStyle(.secondary)

                    TextField(
                        L10n.tr("Поиск...", "Search...", lang: lang),
                        text: $searchQuery
                    )
                    .font(.system(size: 13.5))
                    .textInputAutocapitalization(.never)
                    .disableAutocorrection(true)
                    .onChange(of: searchQuery) { val in
                        let clean = InputSanitizer.sanitizeSearchQuery(val)
                        if clean != val { searchQuery = clean }
                    }

                    if !searchQuery.isEmpty {
                        Button { searchQuery = "" } label: {
                            Image(systemName: "xmark.circle.fill")
                                .font(.system(size: 14))
                                .foregroundStyle(.secondary)
                        }
                    }
                }
                .padding(.horizontal, 9)
                .frame(height: 36)
                .frame(minWidth: 100, maxWidth: .infinity)
                .background(GrainDeckColors.cardSurface(colorScheme))
                .clipShape(RoundedRectangle(cornerRadius: 10))
                .overlay(
                    RoundedRectangle(cornerRadius: 10)
                        .stroke(GrainDeckColors.cardBorder(colorScheme), lineWidth: 1)
                )

                HStack(spacing: onlyUserRecipes ? 4 : 6) {
                    if onlyUserRecipes {
                        PhotosPicker(selection: $photoToRecipeItem, matching: .images) {
                            Image(systemName: "wand.and.stars")
                                .font(.system(size: iconSize, weight: .medium))
                                .foregroundStyle(GrainDeckColors.accent(colorScheme))
                                .frame(width: btnSize, height: 36)
                                .background(GrainDeckColors.cardSurface(colorScheme))
                                .clipShape(RoundedRectangle(cornerRadius: 10))
                                .overlay(RoundedRectangle(cornerRadius: 10).stroke(GrainDeckColors.cardBorder(colorScheme), lineWidth: 1))
                                .contentShape(Rectangle())
                        }
                        Button { showQrImport = true } label: {
                            Image(systemName: "qrcode.viewfinder")
                                .font(.system(size: iconSize, weight: .medium))
                                .foregroundStyle(GrainDeckColors.accent(colorScheme))
                                .frame(width: btnSize, height: 36)
                                .background(GrainDeckColors.cardSurface(colorScheme))
                                .clipShape(RoundedRectangle(cornerRadius: 10))
                                .overlay(RoundedRectangle(cornerRadius: 10).stroke(GrainDeckColors.cardBorder(colorScheme), lineWidth: 1))
                                .contentShape(Rectangle())
                        }
                        Button { showJsonImport = true } label: {
                            Image(systemName: "square.and.arrow.down")
                                .font(.system(size: iconSize, weight: .medium))
                                .foregroundStyle(GrainDeckColors.accent(colorScheme))
                                .frame(width: btnSize, height: 36)
                                .background(GrainDeckColors.cardSurface(colorScheme))
                                .clipShape(RoundedRectangle(cornerRadius: 10))
                                .overlay(RoundedRectangle(cornerRadius: 10).stroke(GrainDeckColors.cardBorder(colorScheme), lineWidth: 1))
                                .contentShape(Rectangle())
                        }
                    }

                    Menu {
                        Button {
                            showPhotoLibraryPicker = true
                        } label: {
                            Label(L10n.tr("Выбрать из фотоальбома", "Choose from Photos", lang: lang), systemImage: "photo.on.rectangle")
                        }
                        Button {
                            showPhotoFileImporter = true
                        } label: {
                            Label(L10n.tr("Выбрать из файлов", "Choose from Files", lang: lang), systemImage: "folder")
                        }
                        if customPhoto != nil {
                            Divider()
                            Button(role: .destructive) { customPhoto = nil } label: {
                                Label(L10n.tr("Сбросить фото", "Reset Photo", lang: lang), systemImage: "xmark")
                            }
                        }
                    } label: {
                        Group {
                            if isLoadingCustomPhoto {
                                ProgressView()
                                    .controlSize(.small)
                            } else {
                                Image(systemName: "photo.on.rectangle")
                                    .font(.system(size: iconSize, weight: .medium))
                                    .foregroundStyle(customPhoto != nil ? GrainDeckColors.accent(colorScheme) : .secondary)
                            }
                        }
                        .frame(width: btnSize, height: 36)
                        .background(GrainDeckColors.cardSurface(colorScheme))
                        .clipShape(RoundedRectangle(cornerRadius: 10))
                        .overlay(RoundedRectangle(cornerRadius: 10).stroke(GrainDeckColors.cardBorder(colorScheme), lineWidth: 1))
                        .contentShape(Rectangle())
                    }

                    Button {
                        withAnimation(.easeInOut(duration: 0.15)) {
                            isSelectionMode.toggle()
                            if !isSelectionMode { selectedIds.removeAll() }
                        }
                    } label: {
                        Image(systemName: isSelectionMode ? "checkmark.circle.fill" : "checklist")
                            .font(.system(size: iconSize, weight: .medium))
                            .foregroundStyle(isSelectionMode ? GrainDeckColors.accent(colorScheme) : .secondary)
                            .frame(width: btnSize, height: 36)
                            .background(GrainDeckColors.cardSurface(colorScheme))
                            .clipShape(RoundedRectangle(cornerRadius: 10))
                            .overlay(RoundedRectangle(cornerRadius: 10).stroke(GrainDeckColors.cardBorder(colorScheme), lineWidth: 1))
                            .contentShape(Rectangle())
                    }

                    Button {
                        withAnimation(.easeInOut(duration: 0.15)) { showFilters.toggle() }
                    } label: {
                        Image(systemName: "line.3.horizontal.decrease")
                            .font(.system(size: iconSize, weight: .medium))
                            .foregroundStyle(
                                (showFilters || selectedSimulation != nil || selectedColorTemp != nil || selectedStyle != nil)
                                    ? GrainDeckColors.accent(colorScheme)
                                    : .secondary
                            )
                            .frame(width: btnSize, height: 36)
                            .background(GrainDeckColors.cardSurface(colorScheme))
                            .clipShape(RoundedRectangle(cornerRadius: 10))
                            .overlay(RoundedRectangle(cornerRadius: 10).stroke(GrainDeckColors.cardBorder(colorScheme), lineWidth: 1))
                            .contentShape(Rectangle())
                    }
                }
            }

            // Compact horizontal category chip strip
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 6) {
                    FilterChipButton(
                        title: L10n.tr("Все", "All", lang: lang),
                        selected: !showTrash && selectedCategory == nil && !onlyFavorites
                    ) {
                        showTrash = false
                        selectedCategory = nil
                        onlyFavorites = false
                    }

                    if onlyUserRecipes {
                        FilterChipButton(
                            title: L10n.fmt("Корзина (%d)", "Trash (%d)", lang: lang, store.deletedRecipes.count),
                            selected: showTrash
                        ) {
                            showTrash.toggle()
                        }
                    }

                    FilterChipButton(
                        title: "★ \(L10n.tr("Избранное", "Favorites", lang: lang))",
                        selected: !showTrash && onlyFavorites
                    ) {
                        showTrash = false
                        onlyFavorites.toggle()
                    }

                    ForEach(RecipeCategory.allCases) { cat in
                        FilterChipButton(
                            title: cat.title(lang: lang),
                            selected: !showTrash && selectedCategory == cat
                        ) {
                            showTrash = false
                            selectedCategory = (selectedCategory == cat) ? nil : cat
                        }
                    }
                }
            }

            if showFilters {
                filterPanel
            }

            if isSelectionMode && !(showTrash && onlyUserRecipes) {
                HStack(spacing: 8) {
                    Text("\(L10n.tr("Выбрано:", "Selected:", lang: lang)) \(selectedIds.count)")
                        .font(.caption.weight(.semibold))
                    Spacer()
                    let visibleIds = Set(filteredRecipes.map(\.id))
                    let allSelected = !visibleIds.isEmpty && visibleIds.isSubset(of: selectedIds)
                    Button(allSelected ? L10n.tr("Снять все", "Deselect", lang: lang) : L10n.tr("Все", "All", lang: lang)) {
                        if allSelected {
                            selectedIds.subtract(visibleIds)
                        } else {
                            selectedIds.formUnion(visibleIds)
                        }
                    }
                    .font(.caption.weight(.medium))

                    Button(role: .destructive) {
                        showBatchDeleteConfirm = true
                    } label: {
                        Text(L10n.fmt("Удалить (%d)", "Delete (%d)", lang: lang, selectedIds.count))
                            .font(.caption.weight(.bold))
                    }
                    .disabled(selectedIds.isEmpty)

                    Button(L10n.tr("Готово", "Done", lang: lang)) {
                        isSelectionMode = false
                        selectedIds.removeAll()
                    }
                    .font(.caption.weight(.semibold))
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .background(GrainDeckColors.cardSurface(colorScheme))
                .clipShape(RoundedRectangle(cornerRadius: 10))
                .overlay(RoundedRectangle(cornerRadius: 10).stroke(GrainDeckColors.accent(colorScheme).opacity(0.6), lineWidth: 1))
            }
        }
        .padding(.horizontal, 14)
        .padding(.top, 8)
        .padding(.bottom, 6)
    }

    private var filterPanel: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 6) {
                ForEach(LibrarySortOrder.allCases) { ord in
                    FilterChipButton(title: ord.label(lang: lang), selected: sortOrder == ord) {
                        sortOrder = ord
                    }
                }
                Spacer()
                FilterChipButton(
                    title: L10n.tr("До/После", "Split", lang: lang),
                    selected: store.splitPreviewInLibrary
                ) {
                    store.splitPreviewInLibrary.toggle()
                }
            }

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 6) {
                    FilterChipButton(title: L10n.tr("Все плёнки", "All Sims", lang: lang), selected: selectedSimulation == nil) {
                        selectedSimulation = nil
                    }
                    ForEach(FilmSimulation.allCases) { sim in
                        FilterChipButton(title: sim.shortName, selected: selectedSimulation == sim) {
                            selectedSimulation = (selectedSimulation == sim) ? nil : sim
                        }
                    }
                }
            }

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 6) {
                    ForEach([
                        ("warm", L10n.tr("Тёплые", "Warm", lang: lang)),
                        ("cool", L10n.tr("Холодные", "Cool", lang: lang)),
                        ("neutral", L10n.tr("Нейтральные", "Neutral", lang: lang))
                    ], id: \.0) { key, title in
                        FilterChipButton(title: title, selected: selectedColorTemp == key) {
                            selectedColorTemp = (selectedColorTemp == key) ? nil : key
                        }
                    }
                    ForEach([
                        ("cinematic", L10n.tr("Кино", "Cinema", lang: lang)),
                        ("vintage", L10n.tr("Винтаж", "Vintage", lang: lang)),
                        ("natural", L10n.tr("Естеств.", "Natural", lang: lang)),
                        ("monochrome", L10n.tr("Ч/Б", "B&W", lang: lang))
                    ], id: \.0) { key, title in
                        FilterChipButton(title: title, selected: selectedStyle == key) {
                            selectedStyle = (selectedStyle == key) ? nil : key
                        }
                    }
                }
            }
        }
        .padding(10)
        .background(GrainDeckColors.cardSurface(colorScheme))
        .clipShape(RoundedRectangle(cornerRadius: 12))
        .overlay(
            RoundedRectangle(cornerRadius: 12)
                .stroke(GrainDeckColors.cardBorder(colorScheme), lineWidth: 1)
        )
    }

    private var recipeListView: some View {
        let columns = horizontalSizeClass == .regular
            ? [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)]
            : [GridItem(.flexible())]
        return ScrollView {
            LazyVGrid(columns: columns, spacing: 10) {
                if filteredRecipes.isEmpty {
                    emptyStateView
                } else {
                    ForEach(filteredRecipes) { recipe in
                        if isSelectionMode {
                            Button {
                                if selectedIds.contains(recipe.id) {
                                    selectedIds.remove(recipe.id)
                                } else {
                                    selectedIds.insert(recipe.id)
                                }
                            } label: {
                                CompactRecipeCard(
                                    recipe: recipe,
                                    customPhoto: customPhoto,
                                    splitBeforeAfter: store.splitPreviewInLibrary,
                                    thumbSize: store.previewCardSize.size,
                                    lang: lang,
                                    isSelectionMode: true,
                                    isSelected: selectedIds.contains(recipe.id),
                                    onToggleFavorite: { store.toggleFavorite(recipe) },
                                    onEdit: { onOpenInEditor(recipe) },
                                    onTransfer: { onTransferToCamera(recipe) },
                                    onDuplicate: { _ = store.duplicateRecipe(recipe) },
                                    onShare: { shareTarget = recipe },
                                    onDelete: { singleDeleteTarget = recipe }
                                )
                            }
                            .buttonStyle(.plain)
                        } else {
                            NavigationLink {
                                RecipeDetailView(
                                    recipe: recipe,
                                    store: store,
                                    customPhoto: $customPhoto,
                                    onOpenInEditor: onOpenInEditor,
                                    onTransferToCamera: onTransferToCamera
                                )
                            } label: {
                                CompactRecipeCard(
                                    recipe: recipe,
                                    customPhoto: customPhoto,
                                    splitBeforeAfter: store.splitPreviewInLibrary,
                                    thumbSize: store.previewCardSize.size,
                                    lang: lang,
                                    onToggleFavorite: { store.toggleFavorite(recipe) },
                                    onEdit: { onOpenInEditor(recipe) },
                                    onTransfer: { onTransferToCamera(recipe) },
                                    onDuplicate: { _ = store.duplicateRecipe(recipe) },
                                    onShare: { shareTarget = recipe },
                                    onDelete: { singleDeleteTarget = recipe }
                                )
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
            .padding(.horizontal, 14)
            .padding(.bottom, 12)
        }
    }

    private var emptyStateView: some View {
        VStack(spacing: 8) {
            Text(onlyUserRecipes
                 ? L10n.tr("Нет сохранённых рецептов", "No saved recipes", lang: lang)
                 : L10n.tr("Рецепты не найдены", "No recipes found", lang: lang))
                .font(.headline)
            Text(onlyUserRecipes
                 ? L10n.tr("Создайте рецепт в Конструкторе или импортируйте через QR/JSON.", "Create one in Constructor or import via QR/JSON.", lang: lang)
                 : L10n.tr("Измените поиск или фильтры.", "Try adjusting search or filters.", lang: lang))
                .font(.caption)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity)
        .padding(24)
        .background(GrainDeckColors.cardSurface(colorScheme))
        .clipShape(RoundedRectangle(cornerRadius: 14))
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(GrainDeckColors.cardBorder(colorScheme), lineWidth: 1))
    }

    private var trashListView: some View {
        ScrollView {
            LazyVStack(spacing: 10) {
                if store.deletedRecipes.isEmpty {
                    Text(L10n.tr("Корзина пуста", "Trash is empty", lang: lang))
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .frame(maxWidth: .infinity)
                        .padding(24)
                        .background(GrainDeckColors.cardSurface(colorScheme))
                        .clipShape(RoundedRectangle(cornerRadius: 14))
                } else {
                    ForEach(store.deletedRecipes.sorted { $0.recipe.name.localizedCaseInsensitiveCompare($1.recipe.name) == .orderedAscending }) { rec in
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(rec.recipe.name).font(.subheadline.bold())
                                Text(rec.recipe.simulation.displayName).font(.caption).foregroundStyle(.secondary)
                            }
                            Spacer()
                            Button(L10n.tr("Вернуть", "Restore", lang: lang)) {
                                store.restoreDeletedRecipe(rec)
                            }
                            .buttonStyle(.bordered)
                            .font(.caption)
                            Button(role: .destructive) {
                                store.permanentlyDeleteRecipe(rec)
                            } label: {
                                Image(systemName: "trash")
                            }
                            .buttonStyle(.borderless)
                        }
                        .padding(12)
                        .background(GrainDeckColors.cardSurface(colorScheme))
                        .clipShape(RoundedRectangle(cornerRadius: 14))
                        .overlay(RoundedRectangle(cornerRadius: 14).stroke(GrainDeckColors.cardBorder(colorScheme), lineWidth: 1))
                    }
                }
            }
            .padding(.horizontal, 14)
            .padding(.bottom, 12)
        }
    }
}

private struct CompactRecipeCard: View {
    let recipe: FilmRecipe
    let customPhoto: UIImage?
    let splitBeforeAfter: Bool
    let thumbSize: CGSize
    let lang: AppLanguage
    var isSelectionMode: Bool = false
    var isSelected: Bool = false
    let onToggleFavorite: () -> Void
    let onEdit: () -> Void
    let onTransfer: () -> Void
    let onDuplicate: () -> Void
    let onShare: () -> Void
    let onDelete: (() -> Void)?

    @Environment(\.colorScheme) private var colorScheme
    @State private var styledThumb: UIImage?

    var body: some View {
        HStack(alignment: .center, spacing: 12) {
            if isSelectionMode {
                Image(systemName: isSelected ? "checkmark.circle.fill" : "circle")
                    .font(.title3)
                    .foregroundStyle(isSelected ? GrainDeckColors.accent(colorScheme) : .secondary)
            }

            ZStack(alignment: .bottomTrailing) {
                Group {
                    if let styledThumb {
                        Image(uiImage: styledThumb)
                            .resizable()
                            .aspectRatio(contentMode: .fill)
                    } else {
                        Rectangle()
                            .fill(GrainDeckColors.pillSurface(colorScheme))
                    }
                }
                .frame(width: thumbSize.width, height: thumbSize.height)
                .clipShape(RoundedRectangle(cornerRadius: 10))
                .overlay {
                    if splitBeforeAfter {
                        Rectangle()
                            .fill(Color.white.opacity(0.75))
                            .frame(width: 1)
                    }
                }

                if recipe.isUserCreated {
                    Text("★")
                        .font(.system(size: 9, weight: .heavy))
                        .foregroundStyle(Color(hex: 0x100C08))
                        .padding(.horizontal, 5)
                        .padding(.vertical, 2)
                        .background(GrainDeckColors.accent(colorScheme))
                        .clipShape(RoundedRectangle(cornerRadius: 6))
                }
            }

            VStack(alignment: .leading, spacing: 5) {
                HStack(alignment: .top, spacing: 6) {
                    Text(recipe.name)
                        .font(.system(size: 13.5, weight: .bold))
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                        .fixedSize(horizontal: false, vertical: true)
                    Spacer(minLength: 2)
                    Text(recipe.simulation.shortName)
                        .font(.system(size: 10, weight: .bold))
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                        .foregroundStyle(GrainDeckColors.secondaryBadgeFg(colorScheme))
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background(GrainDeckColors.secondaryBadgeBg(colorScheme))
                        .clipShape(RoundedRectangle(cornerRadius: 6))

                    Button(action: onToggleFavorite) {
                        Image(systemName: recipe.isFavorite ? "heart.fill" : "heart")
                            .font(.system(size: 14))
                            .foregroundStyle(recipe.isFavorite ? .red : .secondary)
                    }
                    .buttonStyle(.plain)
                }

                Text("\(recipe.categoryEnum.title(lang: lang)) · \(recipe.description)")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .lineLimit(2)

                if !isSelectionMode {
                    HStack(spacing: 6) {
                        Menu {
                            Button(action: onTransfer) {
                                Label(L10n.tr("В камеру (C1–C7)", "Transfer to Camera (C1–C7)", lang: lang), systemImage: "arrow.up.doc")
                            }
                            Button(action: onEdit) {
                                Label(L10n.tr("Открыть в конструкторе", "Open in Constructor", lang: lang), systemImage: "slider.horizontal.3")
                            }
                            Button(action: onDuplicate) {
                                Label(L10n.tr("Дублировать", "Duplicate", lang: lang), systemImage: "plus.square.on.square")
                            }
                            Button(action: onShare) {
                                Label(L10n.tr("Поделиться (QR / JSON)", "Share (QR / JSON)", lang: lang), systemImage: "square.and.arrow.up")
                            }
                            if let onDelete {
                                Divider()
                                Button(role: .destructive, action: onDelete) {
                                    Label(L10n.tr("Удалить", "Delete", lang: lang), systemImage: "trash")
                                }
                            }
                        } label: {
                            HStack(spacing: 5) {
                                Image(systemName: "ellipsis.circle.fill")
                                Text(L10n.tr("Действия", "Actions", lang: lang))
                                Image(systemName: "chevron.down")
                                    .font(.system(size: 9, weight: .bold))
                            }
                            .font(.system(size: 11.5, weight: .semibold))
                            .foregroundStyle(Color(hex: 0x100C08))
                            .padding(.horizontal, 11)
                            .padding(.vertical, 6)
                            .background(GrainDeckColors.accent(colorScheme))
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                        }
                        Spacer()
                    }
                    .padding(.top, 2)
                }
            }
        }
        .padding(10)
        .background(GrainDeckColors.cardSurface(colorScheme))
        .clipShape(RoundedRectangle(cornerRadius: 14))
        .overlay(
            RoundedRectangle(cornerRadius: 14)
                .stroke(
                    isSelected ? GrainDeckColors.accent(colorScheme) : GrainDeckColors.cardBorder(colorScheme),
                    lineWidth: isSelected ? 2 : 1
                )
        )
        .task(id: "\(recipe.id)_\(recipe.simulation.rawValue)_\(recipe.settings.hashValue)_\(splitBeforeAfter)_\(customPhoto.map { ObjectIdentifier($0).hashValue } ?? 0)") {
            let customId = customPhoto.map { ObjectIdentifier($0).hashValue } ?? 0
            let thumbAsset = RecipeCategory.buildCategoryMatchedPreviewAssets(for: recipe).first ?? recipe.previewAsset
            let prefix = customPhoto != nil ? "custom_\(customId)" : thumbAsset
            let rendered = await PreviewImageLoader.shared.renderStyledThumbnailAsync(
                source: customPhoto,
                bundledAsset: customPhoto == nil ? thumbAsset : nil,
                simulation: recipe.simulation,
                settings: recipe.settings,
                cacheKeyPrefix: prefix,
                splitBeforeAfter: splitBeforeAfter
            )
            guard !Task.isCancelled, let rendered else { return }
            styledThumb = rendered
        }
    }
}

struct RecipeDetailView: View {
    let recipe: FilmRecipe
    @ObservedObject var store: RecipeStore
    @Binding var customPhoto: UIImage?
    let onOpenInEditor: (FilmRecipe) -> Void
    let onTransferToCamera: (FilmRecipe) -> Void

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @Environment(\.dismiss) private var dismiss
    @State private var currentPage = 0
    @State private var showOriginalOnly = false
    @State private var showShareSheet = false
    @State private var showDeleteConfirm = false

    private var lang: AppLanguage { store.language }

    private var carouselAssets: [String] {
        RecipeCategory.buildCategoryMatchedPreviewAssets(for: recipe)
    }

    private var compatibilityReport: RecipeCompatibilityReport {
        RecipeCompatibilityAnalyzer.analyze(recipe, lang: lang)
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                // Swipeable 5-Photo Metal GPU Carousel (matching Android RecipeDetailScreen)
                VStack(spacing: 8) {
                    let splitActive = store.splitPreviewInLibrary && !showOriginalOnly
                    if let customPhoto {
                        ZStack {
                            FujiMetalPreviewView(
                                image: customPhoto,
                                simulation: recipe.simulation,
                                settings: recipe.settings,
                                bypass: showOriginalOnly,
                                splitMode: splitActive,
                                splitPos: 0.5
                            )
                            if splitActive {
                                Rectangle()
                                    .fill(GrainDeckColors.accent(colorScheme).opacity(0.9))
                                    .frame(width: 2)
                            }
                        }
                        .aspectRatio(3.0 / 2.0, contentMode: .fit)
                        .clipShape(RoundedRectangle(cornerRadius: 14))

                        Button {
                            showOriginalOnly.toggle()
                        } label: {
                            Text(showOriginalOnly
                                 ? L10n.tr("Показать с рецептом", "Show With Recipe", lang: lang)
                                 : L10n.tr("Показать оригинал", "Show Original", lang: lang))
                                .frame(maxWidth: .infinity)
                        }
                        .buttonStyle(.bordered)
                    } else {
                        TabView(selection: $currentPage) {
                            ForEach(Array(carouselAssets.enumerated()), id: \.offset) { idx, asset in
                                ZStack {
                                    if abs(idx - currentPage) <= 1 {
                                        FujiMetalPreviewView(
                                            image: PreviewImageLoader.shared.loadBundledImage(named: asset, maxDimension: 1200),
                                            simulation: recipe.simulation,
                                            settings: recipe.settings,
                                            bypass: showOriginalOnly,
                                            splitMode: splitActive,
                                            splitPos: 0.5
                                        )
                                    } else {
                                        Color.black
                                    }
                                    if splitActive {
                                        Rectangle()
                                            .fill(GrainDeckColors.accent(colorScheme).opacity(0.9))
                                            .frame(width: 2)
                                    }
                                }
                                .tag(idx)
                            }
                        }
                        .tabViewStyle(.page(indexDisplayMode: .never))
                        .aspectRatio(3.0 / 2.0, contentMode: .fit)
                        .clipShape(RoundedRectangle(cornerRadius: 14))

                        HStack(spacing: 6) {
                            Spacer()
                            ForEach(0..<carouselAssets.count, id: \.self) { idx in
                                Circle()
                                    .fill(currentPage == idx ? GrainDeckColors.accent(colorScheme) : GrainDeckColors.cardBorder(colorScheme))
                                    .frame(width: currentPage == idx ? 8 : 6, height: currentPage == idx ? 8 : 6)
                            }
                            Spacer()
                        }
                    }
                }

                // Header matching Android RecipeDetailScreen
                VStack(alignment: .leading, spacing: 6) {
                    Text(recipe.name)
                        .font(.title3.bold())

                    HStack(spacing: 8) {
                        Text(recipe.simulation.displayName)
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(GrainDeckColors.accent(colorScheme))
                            .padding(.horizontal, 8)
                            .padding(.vertical, 4)
                            .background(GrainDeckColors.accent(colorScheme).opacity(0.16))
                            .clipShape(RoundedRectangle(cornerRadius: 8))

                        let isUniversal = compatibilityReport.restrictions.isEmpty
                        Label(
                            "\(compatibilityReport.fullyCompatibleModels.count)/\(CameraCatalog.allProfiles.count) \(L10n.tr("моделей", "models", lang: lang))",
                            systemImage: isUniversal ? "checkmark.circle.fill" : "camera.metering.matrix"
                        )
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(isUniversal ? .green : .orange)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .background((isUniversal ? Color.green : Color.orange).opacity(0.14))
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                    }

                    if !recipe.description.isEmpty {
                        Text(recipe.description)
                            .font(.subheadline)
                    }

                    Text("\(L10n.tr("Категория", "Category", lang: lang)): \(recipe.categoryEnum.title(lang: lang)) · \(recipe.author) · \(recipe.updatedAt)")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }

                settingsSheet

                cameraCompatibilityCard

                VStack(spacing: 8) {
                    Button {
                        onTransferToCamera(recipe)
                    } label: {
                        Label(L10n.tr("Перенести на камеру (C1–C7)", "Transfer to Camera (C1–C7)", lang: lang), systemImage: "arrow.up.doc.fill")
                            .font(.subheadline.bold())
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 6)
                    }
                    .buttonStyle(.borderedProminent)

                    HStack(spacing: 8) {
                        Button {
                            onOpenInEditor(recipe)
                        } label: {
                            Label(L10n.tr("В конструктор", "Constructor", lang: lang), systemImage: "slider.horizontal.3")
                                .frame(maxWidth: .infinity)
                        }
                        .buttonStyle(.bordered)

                        Button { showShareSheet = true } label: {
                            Label(L10n.tr("Поделиться", "Share", lang: lang), systemImage: "square.and.arrow.up")
                                .frame(maxWidth: .infinity)
                        }
                        .buttonStyle(.bordered)
                    }
                    .font(.caption.weight(.medium))

                    Button(role: .destructive) {
                        showDeleteConfirm = true
                    } label: {
                        Label(L10n.tr("Удалить рецепт", "Delete Recipe", lang: lang), systemImage: "trash")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.red)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 9)
                            .background(Color.red.opacity(0.14))
                            .clipShape(RoundedRectangle(cornerRadius: 10))
                            .overlay(
                                RoundedRectangle(cornerRadius: 10)
                                    .stroke(Color.red.opacity(0.45), lineWidth: 1)
                            )
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(14)
            .frame(maxWidth: horizontalSizeClass == .regular ? 820 : .infinity)
            .frame(maxWidth: .infinity)
        }
        .background(GrainDeckColors.pageBackground(colorScheme))
        .navigationTitle(recipe.name)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                Button {
                    showOriginalOnly.toggle()
                } label: {
                    Image(systemName: showOriginalOnly ? "eye.slash" : "square.split.2x1")
                }
                Button {
                    store.toggleFavorite(recipe)
                } label: {
                    Image(systemName: store.favoriteIds.contains(recipe.id) ? "heart.fill" : "heart")
                        .foregroundStyle(store.favoriteIds.contains(recipe.id) ? .red : .primary)
                }
            }
        }
        .sheet(isPresented: $showShareSheet) {
            RecipeShareSheetView(recipe: recipe, jsonText: store.exportRecipeJSON(recipe), lang: lang)
        }
        .alert(L10n.tr("Удалить рецепт?", "Delete Recipe?", lang: lang), isPresented: $showDeleteConfirm) {
            Button(L10n.tr("Удалить", "Delete", lang: lang), role: .destructive) {
                store.deleteRecipe(recipe)
                dismiss()
            }
            Button(L10n.tr("Отмена", "Cancel", lang: lang), role: .cancel) {}
        } message: {
            Text(
                recipe.isUserCreated
                    ? L10n.fmt("Переместить рецепт «%@» в корзину?", "Move recipe '%@' to Trash?", lang: lang, recipe.name)
                    : L10n.fmt("Удалить базовый рецепт «%@»? Вы всегда сможете восстановить его в Настройках.", "Delete default recipe '%@'? You can restore it anytime in Settings.", lang: lang, recipe.name)
            )
        }
    }

    private var settingsSheet: some View {
        let s = recipe.settings
        return VStack(alignment: .leading, spacing: 6) {
            Text(L10n.tr("Параметры рецепта", "Recipe Parameters", lang: lang))
                .font(.subheadline.bold())
                .foregroundStyle(GrainDeckColors.accent(colorScheme))
            Divider()
            paramRow(L10n.tr("Симуляция плёнки", "Film Simulation", lang: lang), recipe.simulation.displayName)
            paramRow(L10n.tr("Динамический диапазон", "Dynamic Range", lang: lang), s.dynamicRange.label)
            paramRow(L10n.tr("Приоритет ДД", "D-Range Priority", lang: lang), s.dRangePriority.label)
            paramRow(L10n.tr("Баланс белого", "White Balance", lang: lang),
                     s.whiteBalance == .colorTemp ? "\(s.wbColorTemp) K" : s.whiteBalance.label)
            paramRow(L10n.tr("Сдвиг ББ", "WB Shift", lang: lang), "R \(s.wbShiftR >= 0 ? "+" : "")\(s.wbShiftR) / B \(s.wbShiftB >= 0 ? "+" : "")\(s.wbShiftB)")
            paramRow("Highlight", String(format: "%+.1f", s.highlight))
            paramRow("Shadow", String(format: "%+.1f", s.shadow))
            if recipe.simulation.isMonochrome {
                if recipe.simulation.supportsMonoToning {
                    paramRow("Mono WC / MG", "\(s.monoWC) / \(s.monoMG)")
                }
            } else {
                paramRow("Color", "\(s.color >= 0 ? "+" : "")\(s.color)")
            }
            paramRow("Sharpness", "\(s.sharpness >= 0 ? "+" : "")\(s.sharpness)")
            paramRow("High ISO NR", "\(s.highIsoNR >= 0 ? "+" : "")\(s.highIsoNR)")
            paramRow("Clarity", "\(s.clarity >= 0 ? "+" : "")\(s.clarity)")
            paramRow("Grain Effect", s.grainEffect.label)
            paramRow("Color Chrome", s.colorChromeEffect.label)
            paramRow("Color Chrome FX Blue", s.colorChromeFxBlue.label)
        }
        .padding(14)
        .background(GrainDeckColors.cardSurface(colorScheme))
        .clipShape(RoundedRectangle(cornerRadius: 14))
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(GrainDeckColors.cardBorder(colorScheme), lineWidth: 1))
    }

    private var cameraCompatibilityCard: some View {
        let report = compatibilityReport
        return VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 6) {
                Image(systemName: "camera.metering.matrix")
                    .foregroundStyle(GrainDeckColors.accent(colorScheme))
                Text(L10n.tr("Ограничения и совместимость камер", "Camera Compatibility & Restrictions", lang: lang))
                    .font(.subheadline.bold())
                    .foregroundStyle(GrainDeckColors.accent(colorScheme))
            }
            Divider()

            if report.restrictions.isEmpty {
                Label(
                    L10n.tr(
                        "Все параметры этого рецепта поддерживаются всеми моделями Fujifilm X / GFX в каталоге.",
                        "All parameters in this recipe are supported on every Fujifilm X / GFX camera in the catalog.",
                        lang: lang
                    ),
                    systemImage: "checkmark.seal.fill"
                )
                .font(.caption)
                .foregroundStyle(.green)
            } else {
                Text(L10n.tr("Ограничения по параметрам:", "Parameter Restrictions:", lang: lang))
                    .font(.caption.weight(.semibold))

                ForEach(report.restrictions) { r in
                    VStack(alignment: .leading, spacing: 3) {
                        HStack(spacing: 5) {
                            Image(systemName: "exclamationmark.triangle.fill")
                                .font(.caption2)
                                .foregroundStyle(.orange)
                            Text("\(r.parameterName): \(r.valueLabel)")
                                .font(.caption.weight(.bold))
                        }
                        Text(r.note)
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                        let prefix = r.isPartialLimitation
                            ? L10n.tr("С ограничениями на:", "Limited on:", lang: lang)
                            : L10n.tr("Не работает на:", "Not supported on:", lang: lang)
                        Text("\(prefix) \(r.unsupportedModels.joined(separator: ", "))")
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(r.isPartialLimitation ? .orange : .red.opacity(0.9))
                    }
                    .padding(8)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(GrainDeckColors.pillSurface(colorScheme))
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                }
            }
        }
        .padding(14)
        .background(GrainDeckColors.cardSurface(colorScheme))
        .clipShape(RoundedRectangle(cornerRadius: 14))
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(GrainDeckColors.cardBorder(colorScheme), lineWidth: 1))
    }

    private func paramRow(_ k: String, _ v: String) -> some View {
        HStack {
            Text(k).font(.caption).foregroundStyle(.secondary)
            Spacer()
            Text(v).font(.caption.monospaced().bold())
        }
        .padding(.vertical, 1)
    }
}

struct FilterChipButton: View {
    let title: String
    let selected: Bool
    let action: () -> Void

    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        Button(action: action) {
            Text(title)
                .font(.caption.weight(.medium))
                .padding(.horizontal, 11)
                .padding(.vertical, 6)
                .background(selected ? GrainDeckColors.accent(colorScheme) : GrainDeckColors.cardSurface(colorScheme))
                .foregroundStyle(selected ? Color(hex: 0x100C08) : Color.primary)
                .clipShape(Capsule())
                .overlay(
                    Capsule().stroke(
                        selected ? GrainDeckColors.accent(colorScheme) : GrainDeckColors.cardBorder(colorScheme),
                        lineWidth: 1
                    )
                )
        }
        .buttonStyle(.plain)
    }
}

struct JsonExportSheetView: View {
    let recipe: FilmRecipe
    let jsonText: String
    let lang: AppLanguage
    @Environment(\.dismiss) private var dismiss
    @State private var copied = false

    var body: some View {
        NavigationStack {
            ScrollView {
                Text(jsonText)
                    .font(.system(.caption, design: .monospaced))
                    .textSelection(.enabled)
                    .padding()
            }
            .navigationTitle("JSON: \(recipe.name)")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button(L10n.tr("Закрыть", "Close", lang: lang)) { dismiss() }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button(copied ? L10n.tr("Скопировано", "Copied", lang: lang) : L10n.tr("Копировать", "Copy", lang: lang)) {
                        UIPasteboard.general.string = jsonText
                        copied = true
                    }
                }
            }
        }
    }
}

struct PhotoLibraryImagePicker: UIViewControllerRepresentable {
    var onLoadingChanged: ((Bool) -> Void)? = nil
    let onImagePicked: (UIImage) -> Void
    var onError: ((String) -> Void)? = nil
    @Environment(\.dismiss) private var dismiss

    func makeCoordinator() -> Coordinator {
        Coordinator(self)
    }

    func makeUIViewController(context: Context) -> PHPickerViewController {
        var config = PHPickerConfiguration(photoLibrary: .shared())
        config.filter = .images
        config.selectionLimit = 1
        let picker = PHPickerViewController(configuration: config)
        picker.delegate = context.coordinator
        return picker
    }

    func updateUIViewController(_ uiViewController: PHPickerViewController, context: Context) {}

    final class Coordinator: NSObject, PHPickerViewControllerDelegate {
        private let parent: PhotoLibraryImagePicker

        init(_ parent: PhotoLibraryImagePicker) {
            self.parent = parent
        }

        func picker(_ picker: PHPickerViewController, didFinishPicking results: [PHPickerResult]) {
            let onPicked = parent.onImagePicked
            let onLoadingChanged = parent.onLoadingChanged
            let onError = parent.onError
            parent.dismiss()

            guard let provider = results.first?.itemProvider else {
                return
            }

            DispatchQueue.main.async {
                onLoadingChanged?(true)
            }

            let finish: (UIImage?, String?) -> Void = { image, errMsg in
                DispatchQueue.main.async {
                    onLoadingChanged?(false)
                    if let image {
                        onPicked(image)
                    } else if let errMsg {
                        onError?(errMsg)
                    }
                }
            }

            let loadFallbackObject: () -> Void = {
                guard provider.canLoadObject(ofClass: UIImage.self) else {
                    finish(nil, "Не удалось прочитать выбранное изображение из фотоальбома.")
                    return
                }
                provider.loadObject(ofClass: UIImage.self) { object, error in
                    guard let raw = object as? UIImage else {
                        finish(nil, error?.localizedDescription ?? "Не удалось загрузить фото из фотоальбома.")
                        return
                    }
                    DispatchQueue.global(qos: .userInitiated).async {
                        let scaled = PreviewImageLoader.shared.downscale(raw, maxDimension: 1200)
                        finish(scaled, nil)
                    }
                }
            }

            if provider.hasItemConformingToTypeIdentifier(UTType.image.identifier) {
                provider.loadFileRepresentation(forTypeIdentifier: UTType.image.identifier) { url, _ in
                    if let url,
                       let scaled = PreviewImageLoader.shared.downsampleImage(url: url, maxDimension: 1200) {
                        finish(scaled, nil)
                        return
                    }
                    loadFallbackObject()
                }
            } else {
                loadFallbackObject()
            }
        }
    }
}

struct SearchableRecipePickerSheet: View {
    let title: String
    let recipes: [FilmRecipe]
    let lang: AppLanguage
    let onSelect: (FilmRecipe) -> Void
    let onCancel: () -> Void

    @State private var query = ""

    private var sortedAndFilteredRecipes: [FilmRecipe] {
        let sorted = recipes.sorted {
            $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending
        }
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return sorted }
        let q = trimmed.lowercased()
        return sorted.filter { rec in
            rec.name.lowercased().contains(q)
                || rec.simulation.displayName.lowercased().contains(q)
                || rec.categoryEnum.title(lang: lang).lowercased().contains(q)
        }
    }

    var body: some View {
        NavigationStack {
            List(sortedAndFilteredRecipes) { rec in
                Button {
                    onSelect(rec)
                } label: {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(rec.name)
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(.primary)
                        Text("\(rec.simulation.displayName) · \(rec.categoryEnum.title(lang: lang)) · \(rec.settings.dynamicRange.label)")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }
            }
            .searchable(
                text: $query,
                placement: .navigationBarDrawer(displayMode: .always),
                prompt: L10n.tr("Поиск рецепта по названию", "Search recipe by name", lang: lang)
            )
            .onChange(of: query) { val in
                let clean = InputSanitizer.sanitizeSearchQuery(val)
                if clean != val { query = clean }
            }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L10n.tr("Отмена", "Cancel", lang: lang), action: onCancel)
                }
            }
        }
    }
}
