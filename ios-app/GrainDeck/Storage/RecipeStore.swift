import Foundation
import SwiftUI

enum BundledRecipeStatus {
    case active
    case modified
    case deleted
}

struct EditorDraftState: Codable, Equatable {
    var recipeId: String
    var name: String
    var descriptionText: String
    var author: String
    var categoryRaw: String
    var tagsText: String
    var previewAsset: String
    var simulation: FilmSimulation
    var settings: RecipeSettings
    var baselineSimulation: FilmSimulation
    var baselineSettings: RecipeSettings
    var savedName: String
    var savedDescription: String
    var savedAuthor: String
    var savedCategoryRaw: String
    var savedTagsText: String
    var savedSimulation: FilmSimulation
    var savedSettings: RecipeSettings
}

@MainActor
final class RecipeStore: ObservableObject {
    @Published private(set) var bundledRecipes: [FilmRecipe] = []
    @Published private(set) var userRecipes: [FilmRecipe] = []
    @Published private(set) var allRecipes: [FilmRecipe] = []
    @Published private(set) var favoriteIds: Set<String> = []
    @Published private(set) var deletedBundledIds: Set<String> = []
    @Published private(set) var deletedRecipes: [DeletedRecipeRecord] = []
    @Published private(set) var recipeVersions: [RecipeVersionRecord] = []
    @Published private(set) var slotBackups: [SlotBackupRecord] = []
    @Published private(set) var transferHistory: [TransferHistoryRecord] = []
    @Published private(set) var photoLicenses: [PhotoLicenseEntry] = []

    // Preferences
    @Published var themeMode: AppThemeMode {
        didSet { UserDefaults.standard.set(themeMode.rawValue, forKey: Keys.themeMode) }
    }
    @Published var previewCardSize: PreviewCardSize {
        didSet { UserDefaults.standard.set(previewCardSize.rawValue, forKey: Keys.previewCardSize) }
    }
    @Published var language: AppLanguage {
        didSet { UserDefaults.standard.set(language.rawValue, forKey: Keys.language) }
    }
    @Published var splitPreviewInLibrary: Bool {
        didSet { UserDefaults.standard.set(splitPreviewInLibrary, forKey: Keys.splitPreviewInLibrary) }
    }
    @Published var detailedSlotsMode: Bool {
        didSet { UserDefaults.standard.set(detailedSlotsMode, forKey: Keys.detailedSlotsMode) }
    }
    @Published var useSimulatedCamera: Bool {
        didSet { UserDefaults.standard.set(useSimulatedCamera, forKey: Keys.useSimulatedCamera) }
    }
    @Published var demoCameraModelKey: String {
        didSet { UserDefaults.standard.set(demoCameraModelKey, forKey: Keys.demoCameraModelKey) }
    }
    @Published var shutterCount: Int? {
        didSet {
            if let shutterCount {
                UserDefaults.standard.set(shutterCount, forKey: Keys.shutterCount)
            } else {
                UserDefaults.standard.removeObject(forKey: Keys.shutterCount)
            }
        }
    }
    @Published var shutterCountUpdatedAt: Date? {
        didSet {
            if let shutterCountUpdatedAt {
                UserDefaults.standard.set(shutterCountUpdatedAt.timeIntervalSince1970, forKey: Keys.shutterCountUpdatedAt)
            } else {
                UserDefaults.standard.removeObject(forKey: Keys.shutterCountUpdatedAt)
            }
        }
    }
    @Published var hasSeenOnboarding: Bool {
        didSet { UserDefaults.standard.set(hasSeenOnboarding, forKey: Keys.hasSeenOnboarding) }
    }
    @Published var isOrientationLocked: Bool {
        didSet { UserDefaults.standard.set(isOrientationLocked, forKey: Keys.isOrientationLocked) }
    }
    @Published var lockedOrientationMaskRaw: UInt {
        didSet { UserDefaults.standard.set(Int(lockedOrientationMaskRaw), forKey: Keys.lockedOrientationMaskRaw) }
    }
    @Published private(set) var lastConnectedCameraModel: String?
    @Published private(set) var lastConnectedCameraFirmware: String?

    private enum Keys {
        static let themeMode = "gd_theme_mode"
        static let previewCardSize = "gd_preview_card_size"
        static let language = "gd_language"
        static let splitPreviewInLibrary = "gd_split_preview_library"
        static let detailedSlotsMode = "gd_detailed_slots_mode"
        static let useSimulatedCamera = "gd_use_simulated_camera"
        static let demoCameraModelKey = "gd_demo_camera_model_key"
        static let shutterCount = "gd_shutter_count"
        static let shutterCountUpdatedAt = "gd_shutter_count_updated_at"
        static let hasSeenOnboarding = "gd_has_seen_onboarding"
        static let isOrientationLocked = "gd_orientation_locked"
        static let lockedOrientationMaskRaw = "gd_locked_orientation_mask"
        static let lastConnectedCameraModel = "gd_last_connected_camera_model"
        static let lastConnectedCameraFirmware = "gd_last_connected_camera_fw"
        static let favoriteIds = "gd_favorite_ids"
        static let deletedBundledIds = "gd_deleted_bundled_ids"
    }

    private let storageDir: URL
    private let draftIOQueue = DispatchQueue(label: "com.graindeck.draft.io", qos: .utility)
    private let encoder: JSONEncoder = {
        let e = JSONEncoder()
        e.outputFormatting = [.prettyPrinted, .sortedKeys]
        e.dateEncodingStrategy = .iso8601
        return e
    }()
    private let decoder: JSONDecoder = {
        let d = JSONDecoder()
        d.dateDecodingStrategy = .iso8601
        return d
    }()

    private func rebuildAllRecipes() {
        let overriddenIds = Set(userRecipes.map(\.id))
        let visibleBundled = bundledRecipes.filter {
            !deletedBundledIds.contains($0.id) && !overriddenIds.contains($0.id)
        }
        allRecipes = (userRecipes + visibleBundled)
            .map { recipe in
                var r = recipe
                r.isFavorite = favoriteIds.contains(r.id)
                return r
            }
            .sorted { $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending }
    }

    init() {
        let appSupport = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
        self.storageDir = appSupport.appendingPathComponent("GrainDeck", isDirectory: true)
        try? FileManager.default.createDirectory(at: storageDir, withIntermediateDirectories: true)

        let ud = UserDefaults.standard
        self.themeMode = AppThemeMode(rawValue: ud.string(forKey: Keys.themeMode) ?? "") ?? .dark
        self.previewCardSize = PreviewCardSize(rawValue: ud.string(forKey: Keys.previewCardSize) ?? "") ?? .large
        self.language = AppLanguage(rawValue: ud.string(forKey: Keys.language) ?? "") ?? .system
        self.splitPreviewInLibrary = ud.object(forKey: Keys.splitPreviewInLibrary) as? Bool ?? true
        self.detailedSlotsMode = ud.object(forKey: Keys.detailedSlotsMode) as? Bool ?? true
        self.useSimulatedCamera = ud.object(forKey: Keys.useSimulatedCamera) as? Bool ?? false
        self.demoCameraModelKey = ud.string(forKey: Keys.demoCameraModelKey) ?? "X-M5"
        let sc = ud.integer(forKey: Keys.shutterCount)
        self.shutterCount = sc > 0 ? sc : nil
        let ts = ud.double(forKey: Keys.shutterCountUpdatedAt)
        self.shutterCountUpdatedAt = ts > 0 ? Date(timeIntervalSince1970: ts) : nil
        self.hasSeenOnboarding = ud.bool(forKey: Keys.hasSeenOnboarding)
        self.isOrientationLocked = ud.bool(forKey: Keys.isOrientationLocked)
        let savedMask = ud.integer(forKey: Keys.lockedOrientationMaskRaw)
        self.lockedOrientationMaskRaw = savedMask > 0 ? UInt(savedMask) : 0
        self.lastConnectedCameraModel = ud.string(forKey: Keys.lastConnectedCameraModel)
        self.lastConnectedCameraFirmware = ud.string(forKey: Keys.lastConnectedCameraFirmware)
        self.favoriteIds = Set(ud.stringArray(forKey: Keys.favoriteIds) ?? [])
        self.deletedBundledIds = Set(ud.stringArray(forKey: Keys.deletedBundledIds) ?? [])

        loadBundledCatalog()
        loadPhotoLicenses()
        loadPersistedCollections()
        rebuildAllRecipes()
    }

    // MARK: - Bundled Resources

    private func loadBundledCatalog() {
        let url = Bundle.main.url(forResource: "catalog", withExtension: "json", subdirectory: "Recipes")
            ?? Bundle.main.url(forResource: "catalog", withExtension: "json")
        if let url,
           let data = try? Data(contentsOf: url),
           let decoded = try? decoder.decode([FilmRecipe].self, from: data),
           !decoded.isEmpty {
            self.bundledRecipes = decoded.sorted { $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending }
        } else {
            self.bundledRecipes = SampleRecipes.builtIn.sorted { $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending }
        }
    }

    private func loadPhotoLicenses() {
        let url = Bundle.main.url(forResource: "licenses", withExtension: "json", subdirectory: "Previews")
            ?? Bundle.main.url(forResource: "licenses", withExtension: "json")
        if let url,
           let data = try? Data(contentsOf: url),
           let decoded = try? decoder.decode([PhotoLicenseEntry].self, from: data) {
            self.photoLicenses = decoded
        }
    }

    // MARK: - Persistence Helpers

    func recordConnectedCamera(model: String, firmware: String?) {
        let trimmedModel = model.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedModel.isEmpty else { return }
        lastConnectedCameraModel = trimmedModel
        UserDefaults.standard.set(trimmedModel, forKey: Keys.lastConnectedCameraModel)

        let trimmedFW = firmware?.trimmingCharacters(in: .whitespacesAndNewlines)
        if let trimmedFW, !trimmedFW.isEmpty {
            lastConnectedCameraFirmware = trimmedFW
            UserDefaults.standard.set(trimmedFW, forKey: Keys.lastConnectedCameraFirmware)
        }
    }

    private func fileURL(_ name: String) -> URL {
        storageDir.appendingPathComponent(name)
    }

    private func loadPersistedCollections() {
        if let list: [FilmRecipe] = readJSON("user_recipes.json") {
            userRecipes = list.map { var r = $0; r.isUserCreated = true; return r }
        }
        if let list: [DeletedRecipeRecord] = readJSON("deleted_recipes.json") {
            deletedRecipes = list
        }
        if let list: [RecipeVersionRecord] = readJSON("recipe_versions.json") {
            recipeVersions = list
        }
        if let list: [SlotBackupRecord] = readJSON("slot_backups.json") {
            slotBackups = list
        }
        if let list: [TransferHistoryRecord] = readJSON("transfer_history.json") {
            transferHistory = Array(list.prefix(30))
        }
    }

    private func readJSON<T: Decodable>(_ filename: String) -> T? {
        let url = fileURL(filename)
        guard let data = try? Data(contentsOf: url) else { return nil }
        return try? decoder.decode(T.self, from: data)
    }

    private func writeJSON<T: Encodable>(_ value: T, to filename: String) {
        let url = fileURL(filename)
        guard let data = try? encoder.encode(value) else { return }
        try? data.write(to: url, options: .atomic)
    }

    // MARK: - Mutations

    func toggleFavorite(_ recipe: FilmRecipe) {
        if favoriteIds.contains(recipe.id) {
            favoriteIds.remove(recipe.id)
        } else {
            favoriteIds.insert(recipe.id)
        }
        UserDefaults.standard.set(Array(favoriteIds), forKey: Keys.favoriteIds)
        rebuildAllRecipes()
    }

    func isNameUnique(_ name: String, excludingId: String? = nil) -> Bool {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return false }
        return !allRecipes.contains { r in
            r.id != excludingId && r.name.trimmingCharacters(in: .whitespacesAndNewlines)
                .caseInsensitiveCompare(trimmed) == .orderedSame
        }
    }

    func uniqueRecipeName(base: String = "My Recipe", excludingId: String? = nil) -> String {
        let cleanBase = base.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            ? "My Recipe"
            : base.trimmingCharacters(in: .whitespacesAndNewlines)
        if isNameUnique(cleanBase, excludingId: excludingId) {
            return cleanBase
        }
        var counter = 2
        while true {
            let candidate = "\(cleanBase) \(counter)"
            if isNameUnique(candidate, excludingId: excludingId) {
                return candidate
            }
            counter += 1
        }
    }

    @discardableResult
    func saveUserRecipe(_ recipe: FilmRecipe) -> FilmRecipe {
        var updated = recipe
        updated.isUserCreated = true
        updated.name = InputSanitizer.sanitizeText(updated.name, maxLength: 64)
            .trimmingCharacters(in: .whitespacesAndNewlines)
        if updated.name.isEmpty {
            updated.name = uniqueRecipeName(base: "My Recipe", excludingId: updated.id)
        }
        updated.subtitle = InputSanitizer.sanitizeText(updated.subtitle, maxLength: 80)
        updated.description = InputSanitizer.sanitizeText(updated.description, maxLength: 300, allowNewlines: true)
        updated.author = InputSanitizer.sanitizeText(updated.author, maxLength: 48)
        updated.tags = InputSanitizer.sanitizeTags(updated.tags)
        updated.previewAsset = InputSanitizer.sanitizePreviewAsset(updated.previewAsset, fallbackCategory: updated.categoryEnum)
        updated.updatedAt = Self.todayString()
        updated.settings = updated.settings.normalized(for: updated.simulation)

        if deletedBundledIds.contains(updated.id) {
            deletedBundledIds.remove(updated.id)
            UserDefaults.standard.set(Array(deletedBundledIds), forKey: Keys.deletedBundledIds)
        }

        if let idx = userRecipes.firstIndex(where: { $0.id == updated.id }) {
            let prev = userRecipes[idx]
            let verRecord = RecipeVersionRecord(
                id: UUID().uuidString,
                recipeId: prev.id,
                version: prev.version,
                timestamp: Date(),
                recipe: prev
            )
            recipeVersions.insert(verRecord, at: 0)
            if recipeVersions.count > 120 {
                recipeVersions = Array(recipeVersions.prefix(120))
            }
            writeJSON(recipeVersions, to: "recipe_versions.json")

            updated.version = prev.version + 1
            userRecipes[idx] = updated
        } else {
            userRecipes.insert(updated, at: 0)
        }
        writeJSON(userRecipes, to: "user_recipes.json")
        rebuildAllRecipes()
        return updated
    }

    func duplicateRecipe(_ recipe: FilmRecipe) -> FilmRecipe {
        let copy = FilmRecipe(
            id: "user-\(UUID().uuidString.prefix(8).lowercased())",
            name: uniqueRecipeName(base: "\(recipe.name) (Copy)"),
            subtitle: recipe.subtitle,
            description: recipe.description,
            cameraModels: recipe.cameraModels,
            category: recipe.category,
            tags: recipe.tags,
            author: recipe.author,
            version: 1,
            simulation: recipe.simulation,
            settings: recipe.settings,
            previewAsset: recipe.previewAsset,
            createdAt: Self.todayString(),
            updatedAt: Self.todayString(),
            isUserCreated: true,
            isFavorite: false
        )
        return saveUserRecipe(copy)
    }

    func deleteUserRecipe(_ recipe: FilmRecipe) {
        deleteRecipe(recipe)
    }

    func deleteRecipe(_ recipe: FilmRecipe) {
        deleteRecipes(ids: [recipe.id])
    }

    func deleteRecipes(ids: Set<String>) {
        guard !ids.isEmpty else { return }

        let removedUsers = userRecipes.filter { ids.contains($0.id) }
        if !removedUsers.isEmpty {
            userRecipes.removeAll { ids.contains($0.id) }
            for removed in removedUsers {
                deletedRecipes.insert(DeletedRecipeRecord(recipe: removed, deletedAt: Date()), at: 0)
            }
            writeJSON(userRecipes, to: "user_recipes.json")
            writeJSON(deletedRecipes, to: "deleted_recipes.json")
        }

        let bundledIdSet = Set(bundledRecipes.map(\.id))
        let newlyDeletedBundled = ids.intersection(bundledIdSet)
        if !newlyDeletedBundled.isEmpty {
            deletedBundledIds.formUnion(newlyDeletedBundled)
            UserDefaults.standard.set(Array(deletedBundledIds), forKey: Keys.deletedBundledIds)
        }

        if !favoriteIds.isDisjoint(with: ids) {
            favoriteIds.subtract(ids)
            UserDefaults.standard.set(Array(favoriteIds), forKey: Keys.favoriteIds)
        }
        rebuildAllRecipes()
    }

    func isBundledRecipe(id: String) -> Bool {
        bundledRecipes.contains(where: { $0.id == id })
    }

    func bundledStatus(for bundled: FilmRecipe) -> BundledRecipeStatus {
        if deletedBundledIds.contains(bundled.id) {
            return .deleted
        }
        if userRecipes.contains(where: { $0.id == bundled.id }) {
            return .modified
        }
        return .active
    }

    var deletedOrModifiedBundledCount: Int {
        bundledRecipes.filter { bundledStatus(for: $0) != .active }.count
    }

    func restoreAllBundledRecipes() {
        let bundledIdSet = Set(bundledRecipes.map(\.id))
        deletedBundledIds.removeAll()
        UserDefaults.standard.set(Array(deletedBundledIds), forKey: Keys.deletedBundledIds)

        userRecipes.removeAll { bundledIdSet.contains($0.id) }
        writeJSON(userRecipes, to: "user_recipes.json")

        deletedRecipes.removeAll { bundledIdSet.contains($0.recipe.id) }
        writeJSON(deletedRecipes, to: "deleted_recipes.json")
        rebuildAllRecipes()
    }

    func restoreBundledRecipes(ids: Set<String>) {
        guard !ids.isEmpty else { return }
        deletedBundledIds.subtract(ids)
        UserDefaults.standard.set(Array(deletedBundledIds), forKey: Keys.deletedBundledIds)

        userRecipes.removeAll { ids.contains($0.id) }
        writeJSON(userRecipes, to: "user_recipes.json")

        deletedRecipes.removeAll { ids.contains($0.recipe.id) }
        writeJSON(deletedRecipes, to: "deleted_recipes.json")
        rebuildAllRecipes()
    }

    func restoreDeletedRecipe(_ record: DeletedRecipeRecord) {
        deletedRecipes.removeAll { $0.id == record.id }
        var restored = record.recipe
        restored.isUserCreated = true
        userRecipes.insert(restored, at: 0)
        writeJSON(userRecipes, to: "user_recipes.json")
        writeJSON(deletedRecipes, to: "deleted_recipes.json")
        rebuildAllRecipes()
    }

    func permanentlyDeleteRecipe(_ record: DeletedRecipeRecord) {
        deletedRecipes.removeAll { $0.id == record.id }
        writeJSON(deletedRecipes, to: "deleted_recipes.json")
    }

    func versions(for recipeId: String) -> [RecipeVersionRecord] {
        recipeVersions.filter { $0.recipeId == recipeId }
    }

    func saveSlotBackup(_ state: CameraSlotState) {
        let record = SlotBackupRecord(
            id: UUID().uuidString,
            slot: state.slot,
            slotName: state.name,
            simulation: state.simulation,
            settings: state.settings,
            savedAt: Date()
        )
        slotBackups.removeAll { $0.slot == state.slot }
        slotBackups.insert(record, at: 0)
        slotBackups.sort { $0.slot < $1.slot }
        writeJSON(slotBackups, to: "slot_backups.json")
    }

    func recordTransfer(slot: Int, recipeName: String, simulation: FilmSimulation, warnings: [String]) {
        let rec = TransferHistoryRecord(
            id: UUID().uuidString,
            slot: slot,
            recipeName: recipeName,
            simulationName: simulation.displayName,
            warnings: warnings,
            timestamp: Date()
        )
        transferHistory.insert(rec, at: 0)
        if transferHistory.count > 30 {
            transferHistory = Array(transferHistory.prefix(30))
        }
        writeJSON(transferHistory, to: "transfer_history.json")
    }

    func loadEditorDraft() -> EditorDraftState? {
        readJSON("editor_draft.json")
    }

    func saveEditorDraft(_ draft: EditorDraftState) {
        let url = fileURL("editor_draft.json")
        guard let data = try? encoder.encode(draft) else { return }
        draftIOQueue.async {
            try? data.write(to: url, options: .atomic)
        }
    }

    func clearEditorDraft() {
        let url = fileURL("editor_draft.json")
        draftIOQueue.async {
            try? FileManager.default.removeItem(at: url)
        }
    }

    func exportRecipeJSON(_ recipe: FilmRecipe) -> String {
        guard let data = try? encoder.encode(recipe),
              let str = String(data: data, encoding: .utf8) else {
            return "{}"
        }
        return str
    }

    func importRecipeJSON(_ raw: String) -> FilmRecipe? {
        guard let valid = InputSanitizer.validateUntrustedPayload(raw, maxBytes: 32_768),
              let data = valid.data(using: .utf8),
              var decoded = try? decoder.decode(FilmRecipe.self, from: data) else {
            return nil
        }
        let cat = RecipeCategory.from(id: decoded.category)
        decoded = FilmRecipe(
            id: "import-\(UUID().uuidString.prefix(8).lowercased())",
            name: uniqueRecipeName(base: InputSanitizer.sanitizeText(decoded.name, maxLength: 64)),
            subtitle: InputSanitizer.sanitizeText(decoded.subtitle, maxLength: 80),
            description: InputSanitizer.sanitizeText(decoded.description, maxLength: 300, allowNewlines: true),
            cameraModels: decoded.cameraModels.prefix(12).map { InputSanitizer.sanitizeText($0, maxLength: 32) },
            category: cat.rawValue,
            tags: InputSanitizer.sanitizeTags(decoded.tags),
            author: InputSanitizer.sanitizeText(decoded.author, maxLength: 48),
            version: 1,
            simulation: decoded.simulation,
            settings: decoded.settings.normalized(for: decoded.simulation),
            previewAsset: InputSanitizer.sanitizePreviewAsset(decoded.previewAsset, fallbackCategory: cat),
            createdAt: Self.todayString(),
            updatedAt: Self.todayString(),
            isUserCreated: true,
            isFavorite: false
        )
        return saveUserRecipe(decoded)
    }

    private static func todayString() -> String {
        let df = DateFormatter()
        df.dateFormat = "yyyy-MM-dd"
        return df.string(from: Date())
    }
}
