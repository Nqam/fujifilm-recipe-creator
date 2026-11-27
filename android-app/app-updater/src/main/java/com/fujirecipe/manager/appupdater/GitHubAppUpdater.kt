package com.fujirecipe.manager.appupdater

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

@Serializable
data class GitHubReleaseAssetDto(
    @SerialName("name") val name: String = "",
    @SerialName("browser_download_url") val downloadUrl: String = "",
    @SerialName("size") val size: Long = 0
)

@Serializable
data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    @SerialName("name") val releaseTitle: String = "",
    @SerialName("body") val changelog: String = "",
    @SerialName("published_at") val publishedAt: String = "",
    @SerialName("assets") val assets: List<GitHubReleaseAssetDto> = emptyList()
)

@Serializable
data class RepoLatestReleaseManifest(
    @SerialName("version") val version: String = "1.0.0",
    @SerialName("title") val title: String = "",
    @SerialName("changelog") val changelog: String = "",
    @SerialName("apk_path") val apkPath: String = "releases/FujiRecipeManager-latest.apk",
    @SerialName("sha256") val sha256: String = "",
    @SerialName("published_at") val publishedAt: String = ""
)

data class AppUpdateInfo(
    val currentVersion: String,
    val latestVersion: String,
    val isUpdateAvailable: Boolean,
    val releaseTitle: String,
    val changelog: String,
    val apkDownloadUrl: String?,
    val expectedSha256: String?,
    val publishedAt: String
)

/**
 * Independent APK updater via GitHub Releases AND direct in-repo releases/ folder over HTTPS (Section 12 & Section 15).
 * - Checks GitHub Releases API first; if no GitHub Release exists yet, checks `releases/latest.json` stored directly in the repo.
 * - Compares installed version with latest published version.
 * - Verifies SHA-256 file integrity.
 * - Verifies APK digital signature against installed app's signing certificate (blocks mismatched signatures!).
 * - Hands verified APK to Android system package installer after user confirmation.
 */
class GitHubAppUpdater(private val context: Context) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun checkLatestRelease(
        owner: String,
        repo: String,
        installedVersionName: String,
        branch: String = "main"
    ): Result<AppUpdateInfo> = withContext(Dispatchers.IO) {
        val releasesApiResult = runCatching {
            val apiUrl = "https://api.github.com/repos/${owner.trim()}/${repo.trim()}/releases/latest"
            val req = Request.Builder()
                .url(apiUrl)
                .header("Accept", "application/vnd.github+json")
                .build()

            val bodyText = httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("GitHub Releases HTTP ${resp.code}")
                }
                resp.body?.string() ?: throw IllegalStateException("Пустой ответ GitHub Releases")
            }

            val release = json.decodeFromString<GitHubReleaseDto>(bodyText)
            val cleanLatest = release.tagName.removePrefix("v").removePrefix("V").trim()
            val cleanCurrent = installedVersionName.removePrefix("v").removePrefix("V").trim()
            val hasNewer = compareSemanticVersions(cleanLatest, cleanCurrent) > 0

            val apkAsset = release.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
            val sha256FromNotes = Regex("(?i)sha256\\s*[:=]\\s*([a-f0-9]{64})")
                .find(release.changelog)?.groupValues?.getOrNull(1)

            val fallbackRepoApkUrl = "https://raw.githubusercontent.com/${owner.trim()}/${repo.trim()}/${branch.trim()}/releases/FujiRecipeManager-latest.apk"

            AppUpdateInfo(
                currentVersion = cleanCurrent,
                latestVersion = cleanLatest,
                isUpdateAvailable = hasNewer,
                releaseTitle = release.releaseTitle.ifBlank { "FujiRecipe Manager v$cleanLatest" },
                changelog = release.changelog.ifBlank { "Обновление приложения FujiRecipe Manager." },
                apkDownloadUrl = apkAsset?.downloadUrl ?: fallbackRepoApkUrl,
                expectedSha256 = sha256FromNotes,
                publishedAt = release.publishedAt
            )
        }

        if (releasesApiResult.isSuccess) {
            return@withContext releasesApiResult
        }

        // Fallback: check releases/latest.json stored directly in the GitHub repository
        runCatching {
            val rawBase = "https://raw.githubusercontent.com/${owner.trim()}/${repo.trim()}/${branch.trim()}"
            val manifestUrl = "$rawBase/releases/latest.json"
            val req = Request.Builder().url(manifestUrl).build()
            val bodyText = httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("GitHub репозиторий недоступен (HTTP ${resp.code})")
                }
                resp.body?.string() ?: throw IllegalStateException("Пустой манифест релиза")
            }.trimStart('\uFEFF').trim()
            val manifest = json.decodeFromString<RepoLatestReleaseManifest>(bodyText)
            val cleanLatest = manifest.version.removePrefix("v").removePrefix("V").trim()
            val cleanCurrent = installedVersionName.removePrefix("v").removePrefix("V").trim()
            val hasNewer = compareSemanticVersions(cleanLatest, cleanCurrent) > 0
            val apkUrl = "$rawBase/${manifest.apkPath.removePrefix("/")}"

            AppUpdateInfo(
                currentVersion = cleanCurrent,
                latestVersion = cleanLatest,
                isUpdateAvailable = hasNewer,
                releaseTitle = manifest.title.ifBlank { "FujiRecipe Manager v$cleanLatest" },
                changelog = manifest.changelog.ifBlank { "Актуальная сборка APK из репозитория GitHub." },
                apkDownloadUrl = apkUrl,
                expectedSha256 = manifest.sha256.ifBlank { null },
                publishedAt = manifest.publishedAt
            )
        }
    }

    suspend fun downloadAndVerifyApk(updateInfo: AppUpdateInfo): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = updateInfo.apkDownloadUrl
                    ?: throw IllegalArgumentException("В релизе отсутствует APK-файл")
                require(url.startsWith("https://")) { "Загрузка APK разрешена только по HTTPS" }

                val updatesDir = File(context.cacheDir, "apk_updates").apply { mkdirs() }
                val targetApk = File(updatesDir, "FujiRecipeManager-${updateInfo.latestVersion}.apk")

                val req = Request.Builder().url(url).build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Не удалось скачать APK (HTTP ${resp.code})")
                    }
                    val bytes = resp.body?.bytes() ?: throw IllegalStateException("Пустой файл APK")
                    if (bytes.size < 1024 || bytes[0] != 0x50.toByte() || bytes[1] != 0x4B.toByte()) {
                        throw IllegalStateException("Скачанный файл повреждён (не является корректным APK/ZIP)")
                    }
                    targetApk.writeBytes(bytes)
                }

                // 1. Check SHA-256 integrity if expected hash is provided
                val actualSha256 = computeFileSha256(targetApk)
                if (!updateInfo.expectedSha256.isNullOrBlank() &&
                    !actualSha256.equals(updateInfo.expectedSha256, ignoreCase = true)
                ) {
                    targetApk.delete()
                    throw SecurityException(
                        "Ошибка проверки контрольной суммы SHA-256! Ожидалось ${updateInfo.expectedSha256}, получено $actualSha256"
                    )
                }

                // 2. Verify digital signature matches installed application (Section 12 step 8 & Section 15)
                if (!verifyApkSignatureMatchesInstalled(targetApk)) {
                    targetApk.delete()
                    throw SecurityException(
                        "Цифровая подпись скачанного APK не совпадает с установленным приложением! Установка заблокирована в целях безопасности."
                    )
                }

                targetApk
            }
        }

    fun launchSystemApkInstaller(apkFile: File) {
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    @Suppress("DEPRECATION")
    private fun verifyApkSignatureMatchesInstalled(downloadedApk: File): Boolean {
        val pm = context.packageManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val installedInfo: PackageInfo = pm.getPackageInfo(
                context.packageName,
                PackageManager.GET_SIGNING_CERTIFICATES
            )
            val archiveInfo: PackageInfo = pm.getPackageArchiveInfo(
                downloadedApk.absolutePath,
                PackageManager.GET_SIGNING_CERTIFICATES
            ) ?: return false

            if (archiveInfo.packageName != context.packageName) return false

            val installedSigs = installedInfo.signingInfo?.apkContentsSigners
                ?.map { sha256Hex(it.toByteArray()) }?.toSet().orEmpty()
            val archiveSigs = archiveInfo.signingInfo?.apkContentsSigners
                ?.map { sha256Hex(it.toByteArray()) }?.toSet().orEmpty()

            installedSigs.isNotEmpty() && installedSigs == archiveSigs
        } else {
            val installedInfo = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
            val archiveInfo = pm.getPackageArchiveInfo(
                downloadedApk.absolutePath,
                PackageManager.GET_SIGNATURES
            ) ?: return false
            val installedSigs = installedInfo.signatures?.map { sha256Hex(it.toByteArray()) }?.toSet().orEmpty()
            val archiveSigs = archiveInfo.signatures?.map { sha256Hex(it.toByteArray()) }?.toSet().orEmpty()
            installedSigs.isNotEmpty() && installedSigs == archiveSigs
        }
    }

    private fun computeFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val r = input.read(buf)
                if (r <= 0) break
                digest.update(buf, 0, r)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun compareSemanticVersions(v1: String, v2: String): Int {
        val p1 = v1.split(".", "-").mapNotNull { it.toIntOrNull() }
        val p2 = v2.split(".", "-").mapNotNull { it.toIntOrNull() }
        val maxLen = maxOf(p1.size, p2.size)
        for (i in 0 until maxLen) {
            val a = p1.getOrElse(i) { 0 }
            val b = p2.getOrElse(i) { 0 }
            if (a != b) return a.compareTo(b)
        }
        return 0
    }
}
