package com.fujirecipe.manager.githubsync

import com.fujirecipe.manager.localstorage.model.Recipe
import com.fujirecipe.manager.localstorage.model.RecipeIndexEntry
import com.fujirecipe.manager.localstorage.model.RecipeLibraryIndex
import com.fujirecipe.manager.localstorage.model.RecipeValidator
import com.fujirecipe.manager.localstorage.repository.RecipeRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

data class LibraryUpdateCheckResult(
    val remoteLibraryVersion: Int,
    val remoteUpdatedAt: String,
    val newOrUpdatedEntries: List<RecipeIndexEntry>,
    val totalRemoteCount: Int
)

data class LibrarySyncResult(
    val downloadedRecipesCount: Int,
    val downloadedPreviewsCount: Int,
    val libraryVersion: Int,
    val updatedAt: String
)

/**
 * Independent Recipe Library synchronization via GitHub Raw over HTTPS (Section 11.1).
 * - Requires NO write tokens in APK (read-only public access).
 * - Checks index.json, compares versions & checksums against local library.
 * - Downloads JSON recipes and preview images independently of APK updates.
 * - Never deletes or overwrites user-created recipes.
 */
class GitHubRecipeSyncManager(
    private val repository: RecipeRepository
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun rawBaseUrl(owner: String, repo: String, branch: String): String =
        "https://raw.githubusercontent.com/${owner.trim()}/${repo.trim()}/${branch.trim()}"

    suspend fun checkForLibraryUpdates(
        owner: String,
        repo: String,
        branch: String,
        currentLocalRecipes: List<Recipe>? = null
    ): Result<LibraryUpdateCheckResult> = withContext(Dispatchers.IO) {
        runCatching {
            val actualLocalRecipes = if (currentLocalRecipes.isNullOrEmpty()) {
                repository.getAllRecipesOnce()
            } else {
                currentLocalRecipes
            }
            val baseUrl = rawBaseUrl(owner, repo, branch)
            val indexUrl = "$baseUrl/recipes/index.json"
            val rawIndex = fetchStringHttps(indexUrl).trimStart('\uFEFF').trim()
            val remoteIndex = json.decodeFromString<RecipeLibraryIndex>(rawIndex)

            val localMap = actualLocalRecipes.associateBy { it.id }
            val diff = remoteIndex.recipes.filter { entry ->
                val local = localMap[entry.id]
                when {
                    local == null -> true
                    local.isUserCreated -> false
                    entry.version > local.version -> true
                    entry.checksum.isNotBlank() && entry.checksum != local.checksum -> true
                    else -> false
                }
            }

            LibraryUpdateCheckResult(
                remoteLibraryVersion = remoteIndex.libraryVersion,
                remoteUpdatedAt = remoteIndex.updatedAt,
                newOrUpdatedEntries = diff,
                totalRemoteCount = remoteIndex.recipes.size
            )
        }
    }

    suspend fun downloadAndApplyUpdates(
        owner: String,
        repo: String,
        branch: String,
        entriesToDownload: List<RecipeIndexEntry>,
        remoteLibraryVersion: Int,
        remoteUpdatedAt: String
    ): Result<LibrarySyncResult> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = rawBaseUrl(owner, repo, branch)
            val validRecipes = mutableListOf<Recipe>()
            var previewCount = 0
            val previewsDir = repository.getDownloadedPreviewsDir()

            for (entry in entriesToDownload) {
                val recipeUrl = "$baseUrl/${entry.path.removePrefix("/")}"
                val rawRecipeJson = runCatching { fetchStringHttps(recipeUrl) }.getOrNull() ?: continue
                val recipe = RecipeValidator.decodeAndMigrateJson(rawRecipeJson).getOrNull() ?: continue

                // Verify integrity & X-M5 compatibility (Section 10 & 11.1 step 8)
                val validation = RecipeValidator.validateForXm5(recipe)
                if (!validation.isValid) continue
                if (entry.checksum.isNotBlank() && recipe.checksum != entry.checksum && recipe.computeChecksum() != entry.checksum) {
                    continue
                }

                // Download preview image if available
                if (entry.preview.isNotBlank()) {
                    val previewUrl = "$baseUrl/${entry.preview.removePrefix("/")}"
                    val fileName = File(entry.preview).name
                    val targetFile = File(previewsDir, fileName)
                    val downloaded = runCatching {
                        val bytes = fetchBytesHttps(previewUrl)
                        if (bytes.size > 128) {
                            targetFile.writeBytes(bytes)
                            true
                        } else false
                    }.getOrDefault(false)
                    if (downloaded) previewCount++
                }

                validRecipes.add(recipe)
            }

            if (entriesToDownload.isNotEmpty() && validRecipes.isEmpty()) {
                throw IllegalStateException("Не удалось загрузить рецепты с GitHub")
            }
            val mergedCount = repository.mergeSyncedGitHubRecipes(validRecipes)
            LibrarySyncResult(
                downloadedRecipesCount = mergedCount,
                downloadedPreviewsCount = previewCount,
                libraryVersion = remoteLibraryVersion,
                updatedAt = remoteUpdatedAt
            )
        }
    }

    private fun fetchStringHttps(url: String): String {
        require(url.startsWith("https://")) { "Разрешены только защищённые соединения HTTPS" }
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("GitHub вернул HTTP ${response.code} для $url")
            }
            return response.body?.string() ?: throw IllegalStateException("Пустой ответ от сервера")
        }
    }

    private fun fetchBytesHttps(url: String): ByteArray {
        require(url.startsWith("https://")) { "Разрешены только защищённые соединения HTTPS" }
        val request = Request.Builder().url(url).build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code}")
            }
            return response.body?.bytes() ?: ByteArray(0)
        }
    }
}
