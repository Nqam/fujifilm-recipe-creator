package com.fujirecipe.manager.localstorage.repository

import android.content.Context
import com.fujirecipe.manager.localstorage.db.DeletedRecipeEntity
import com.fujirecipe.manager.localstorage.db.RecipeDao
import com.fujirecipe.manager.localstorage.db.RecipeEntity
import com.fujirecipe.manager.localstorage.db.RecipeVersionEntity
import com.fujirecipe.manager.localstorage.db.SlotBackupEntity
import com.fujirecipe.manager.localstorage.db.TransferHistoryEntity
import com.fujirecipe.manager.localstorage.model.Recipe
import com.fujirecipe.manager.localstorage.model.RecipeLibraryIndex
import com.fujirecipe.manager.localstorage.model.RecipeSettings
import com.fujirecipe.manager.localstorage.model.RecipeValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class RecipeRepository(
    private val context: Context,
    private val dao: RecipeDao
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    val allRecipesFlow: Flow<List<Recipe>> = dao.observeAllRecipes().map { list ->
        list.mapNotNull { it.toDomainOrNull() }
    }

    val userRecipesFlow: Flow<List<Recipe>> = dao.observeUserRecipes().map { list ->
        list.mapNotNull { it.toDomainOrNull() }
    }

    val slotBackupsFlow: Flow<List<SlotBackupEntity>> = dao.observeSlotBackups()
    val transferHistoryFlow: Flow<List<TransferHistoryEntity>> = dao.observeTransferHistory()
    val deletedRecipesFlow: Flow<List<Pair<Recipe, Long>>> = dao.observeDeletedRecipes().map { list ->
        list.mapNotNull { entry ->
            RecipeValidator.decodeAndMigrateJson(entry.recipeJson).getOrNull()?.let { recipe ->
                recipe to entry.deletedAtTimestamp
            }
        }
    }

    /**
     * Ensures built-in offline recipes from assets/recipes/index.json are seeded into Room on first launch.
     * Never overwrites or deletes user-created recipes or favorite flags!
     */
    private val seedMutex = Mutex()
    @Volatile
    private var seededOnce = false

    suspend fun ensureSeededFromAssets() = withContext(Dispatchers.IO) {
        seedMutex.withLock {
            if (seededOnce) return@withContext
            val existing = dao.getAllRecipesOnce().associateBy { it.id }
            try {
                val indexText = context.assets.open("recipes/index.json").bufferedReader().use { it.readText() }.trimStart('\uFEFF').trim()
                val index = json.decodeFromString<RecipeLibraryIndex>(indexText)
                val toInsert = mutableListOf<RecipeEntity>()
                for (entry in index.recipes) {
                    val prev = existing[entry.id]
                    if (prev != null && (prev.isUserCreated || prev.version >= entry.version)) {
                        continue
                    }
                    val assetPath = entry.path.removePrefix("/")
                    val recipeText = context.assets.open(assetPath).bufferedReader().use { it.readText() }
                    val parsed = RecipeValidator.decodeAndMigrateJson(recipeText).getOrNull() ?: continue
                    val merged = parsed.copy(
                        isFavorite = prev?.isFavorite ?: parsed.isFavorite,
                        isUserCreated = false
                    )
                    toInsert.add(merged.toEntity())
                }
                if (toInsert.isNotEmpty()) {
                    dao.upsertRecipes(toInsert)
                }
                seededOnce = true
            } catch (_: Exception) {
                // If assets aren't present, fallback to built-in default catalog
                if (existing.isEmpty()) {
                    dao.upsertRecipes(BuiltInRecipesCatalog.defaultRecipes().map { it.toEntity() })
                }
            }
        }
    }

    suspend fun getAllRecipesOnce(): List<Recipe> = withContext(Dispatchers.IO) {
        dao.getAllRecipesOnce().mapNotNull { it.toDomainOrNull() }
    }

    suspend fun getRecipeById(id: String): Recipe? = withContext(Dispatchers.IO) {
        dao.getRecipeById(id)?.toDomainOrNull()
    }

    suspend fun saveUserRecipe(recipe: Recipe, versionNote: String = "Сохранение рецепта"): Recipe =
        withContext(Dispatchers.IO) {
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val existing = dao.getRecipeById(recipe.id)
            val nextVersion = if (existing != null) existing.version + 1 else 1
            val sim = recipe.filmSimulationEnum
            val normalized = recipe.copy(
                version = nextVersion,
                simulation = sim.name,
                settings = recipe.settings.normalizedFor(sim),
                updatedAt = today,
                isUserCreated = true
            ).withUpdatedChecksum()

            dao.upsertRecipe(normalized.toEntity())
            dao.insertVersionSnapshot(
                RecipeVersionEntity(
                    recipeId = normalized.id,
                    versionNumber = nextVersion,
                    snapshotJson = RecipeValidator.encodeToJson(normalized),
                    savedAtTimestamp = System.currentTimeMillis(),
                    note = versionNote
                )
            )
            normalized
        }

    suspend fun duplicateRecipeAsUser(source: Recipe, newName: String? = null): Recipe =
        withContext(Dispatchers.IO) {
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val copyId = "user-${System.currentTimeMillis().toString(36)}"
            val copyRecipe = source.copy(
                id = copyId,
                name = newName ?: "${source.name} (Копия)",
                author = if (source.isUserCreated) source.author else "Пользователь X-M5",
                version = 1,
                createdAt = today,
                updatedAt = today,
                isUserCreated = true
            ).withUpdatedChecksum()
            saveUserRecipe(copyRecipe, "Дублирование из «${source.name}»")
        }

    suspend fun toggleFavorite(recipeId: String) = withContext(Dispatchers.IO) {
        val current = dao.getRecipeById(recipeId) ?: return@withContext
        dao.setFavorite(recipeId, !current.isFavorite)
    }

    suspend fun deleteUserRecipe(recipeId: String) = withContext(Dispatchers.IO) {
        val entity = dao.getRecipeById(recipeId)
        val domain = entity?.takeIf { it.isUserCreated }?.toDomainOrNull()
        if (domain != null) {
            dao.insertDeletedRecipe(
                DeletedRecipeEntity(
                    id = domain.id,
                    recipeJson = RecipeValidator.encodeToJson(domain),
                    deletedAtTimestamp = System.currentTimeMillis()
                )
            )
            dao.trimDeletedRecipesTo10()
        }
        dao.deleteUserRecipe(recipeId)
    }

    suspend fun restoreDeletedRecipe(recipeId: String): Result<Recipe> = withContext(Dispatchers.IO) {
        val entry = dao.getDeletedRecipeById(recipeId)
            ?: return@withContext Result.failure(IllegalStateException("Рецепт не найден в корзине"))
        RecipeValidator.decodeAndMigrateJson(entry.recipeJson).map { restored ->
            val maxVer = dao.getVersionHistory(restored.id).maxOfOrNull { it.versionNumber } ?: 0
            val saved = saveUserRecipe(
                restored.copy(version = maxOf(restored.version, maxVer), isUserCreated = true),
                "Восстановлен из корзины"
            )
            dao.removeDeletedRecipe(recipeId)
            saved
        }
    }

    suspend fun permanentlyDeleteFromTrash(recipeId: String) = withContext(Dispatchers.IO) {
        dao.removeDeletedRecipe(recipeId)
        dao.deleteVersionsForRecipe(recipeId)
    }

    suspend fun clearBackupsAndHistory() = withContext(Dispatchers.IO) {
        dao.clearAllSlotBackups()
        dao.clearAllTransferHistory()
    }

    suspend fun getVersionHistory(recipeId: String): List<RecipeVersionEntity> =
        withContext(Dispatchers.IO) {
            dao.getVersionHistory(recipeId)
        }

    suspend fun restoreVersion(versionEntity: RecipeVersionEntity): Result<Recipe> =
        withContext(Dispatchers.IO) {
            RecipeValidator.decodeAndMigrateJson(versionEntity.snapshotJson).map { restored ->
                saveUserRecipe(
                    restored.copy(isUserCreated = true),
                    "Восстановлена версия v${versionEntity.versionNumber}"
                )
            }
        }

    suspend fun importRecipeFromJson(rawJson: String): Result<Recipe> =
        withContext(Dispatchers.IO) {
            RecipeValidator.decodeAndMigrateJson(rawJson).map { parsed ->
                val validation = RecipeValidator.validateForXm5(parsed)
                if (!validation.isValid) {
                    throw IllegalArgumentException(validation.errors.joinToString("\n"))
                }
                val existing = dao.getRecipeById(parsed.id)
                val targetId = if (existing != null) {
                    "${parsed.id}-imp-${System.currentTimeMillis() % 10000}"
                } else {
                    parsed.id
                }
                saveUserRecipe(parsed.copy(id = targetId, isUserCreated = true), "Импорт из JSON")
            }
        }

    fun exportRecipeToJson(recipe: Recipe): String = RecipeValidator.encodeToJson(recipe)

    /**
     * Merges remote GitHub recipes into local DB without touching user-created recipes
     * and preserving favorite status on existing library recipes.
     */
    suspend fun mergeSyncedGitHubRecipes(remoteRecipes: List<Recipe>): Int =
        withContext(Dispatchers.IO) {
            val existingMap = dao.getAllRecipesOnce().associateBy { it.id }
            var updatedCount = 0
            val entitiesToSave = mutableListOf<RecipeEntity>()

            for (remote in remoteRecipes) {
                val local = existingMap[remote.id]
                // Never overwrite user's personal recipes!
                if (local != null && local.isUserCreated) continue
                val preservedFavorite = local?.isFavorite ?: false
                val validated = RecipeValidator.validateForXm5(remote)
                if (!validated.isValid) continue

                val entity = remote.copy(
                    isFavorite = preservedFavorite,
                    isUserCreated = false
                ).withUpdatedChecksum().toEntity()
                entitiesToSave.add(entity)
                updatedCount++
            }

            if (entitiesToSave.isNotEmpty()) {
                dao.upsertRecipes(entitiesToSave)
            }
            updatedCount
        }

    suspend fun recordSlotBackup(
        slotNumber: Int,
        cameraModel: String,
        cameraSerial: String,
        slotName: String,
        rawProperties: Map<Int, Int>,
        decodedSettings: RecipeSettings
    ): Long = withContext(Dispatchers.IO) {
        val rawMapStr = json.encodeToString(rawProperties.mapKeys { "0x%04X".format(it.key) })
        val settingsStr = json.encodeToString(decodedSettings)
        dao.deleteSlotBackupsForSlot(slotNumber)
        dao.insertSlotBackup(
            SlotBackupEntity(
                slotNumber = slotNumber,
                cameraModel = cameraModel,
                cameraSerial = cameraSerial,
                slotName = slotName,
                rawPropertiesJson = rawMapStr,
                decodedSettingsJson = settingsStr,
                createdAtTimestamp = System.currentTimeMillis()
            )
        )
    }

    suspend fun getLatestSlotBackup(slotNumber: Int): SlotBackupEntity? =
        withContext(Dispatchers.IO) {
            dao.getLatestSlotBackup(slotNumber)
        }

    suspend fun recordTransferHistory(
        slotNumber: Int,
        recipeId: String,
        recipeName: String,
        cameraModel: String,
        success: Boolean,
        verifiedReadBack: Boolean,
        detailsReport: String
    ) = withContext(Dispatchers.IO) {
        dao.insertTransferHistory(
            TransferHistoryEntity(
                slotNumber = slotNumber,
                recipeId = recipeId,
                recipeName = recipeName,
                cameraModel = cameraModel,
                success = success,
                verifiedReadBack = verifiedReadBack,
                detailsReport = detailsReport,
                timestamp = System.currentTimeMillis()
            )
        )
        dao.trimTransferHistoryTo10()
    }

    fun getDownloadedPreviewsDir(): File =
        File(context.filesDir, "synced_previews").apply { mkdirs() }

    private fun RecipeEntity.toDomainOrNull(): Recipe? = runCatching {
        val settings = json.decodeFromString<RecipeSettings>(settingsJson)
        Recipe(
            id = id,
            name = name,
            description = description,
            cameraModels = cameraModelsCsv.split("|").filter { it.isNotBlank() }.ifEmpty { listOf("Fujifilm X-M5") },
            category = category,
            tags = tagsCsv.split("|").filter { it.isNotBlank() },
            author = author,
            version = version,
            simulation = simulation,
            settings = settings,
            preview = previewPath,
            createdAt = createdAt,
            updatedAt = updatedAt,
            checksum = checksum,
            popularity = popularity,
            isFavorite = isFavorite,
            isUserCreated = isUserCreated
        )
    }.getOrNull()

    private fun Recipe.toEntity(): RecipeEntity = RecipeEntity(
        id = id,
        name = name,
        description = description,
        cameraModelsCsv = cameraModels.joinToString("|"),
        category = category,
        tagsCsv = tags.joinToString("|"),
        author = author,
        version = version,
        simulation = simulation,
        settingsJson = json.encodeToString(settings),
        previewPath = preview,
        createdAt = createdAt,
        updatedAt = updatedAt,
        checksum = checksum.ifBlank { computeChecksum() },
        popularity = popularity,
        isFavorite = isFavorite,
        isUserCreated = isUserCreated
    )
}
