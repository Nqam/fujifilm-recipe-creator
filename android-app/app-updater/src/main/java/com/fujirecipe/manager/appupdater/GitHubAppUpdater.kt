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
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .callTimeout(180, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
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
            val shaAsset = release.assets.firstOrNull { it.name.endsWith(".sha256", ignoreCase = true) }
            var expectedSha256 = Regex("(?i)sha256\\s*[:=]\\s*([a-f0-9]{64})")
                .find(release.changelog)?.groupValues?.getOrNull(1)
            if (expectedSha256 == null && shaAsset != null) {
                expectedSha256 = runCatching {
                    val shaReq = Request.Builder().url(shaAsset.downloadUrl).build()
                    httpClient.newCall(shaReq).execute().use { r ->
                        if (!r.isSuccessful) return@use null
                        val txt = r.body?.string().orEmpty()
                        Regex("(?i)\\b([a-f0-9]{64})\\b").find(txt)?.groupValues?.getOrNull(1)
                    }
                }.getOrNull()
            }

            val fallbackRepoApkUrl = "https://raw.githubusercontent.com/${owner.trim()}/${repo.trim()}/${branch.trim()}/releases/FujiRecipeManager-latest.apk"

            AppUpdateInfo(
                currentVersion = cleanCurrent,
                latestVersion = cleanLatest,
                isUpdateAvailable = hasNewer,
                releaseTitle = release.releaseTitle.ifBlank { "FujiRecipe Manager v$cleanLatest" },
                changelog = release.changelog.ifBlank { "Обновление приложения FujiRecipe Manager." },
                apkDownloadUrl = apkAsset?.downloadUrl ?: fallbackRepoApkUrl,
                expectedSha256 = expectedSha256,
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

    suspend fun downloadAndVerifyApk(
        updateInfo: AppUpdateInfo,
        onStatus: (String) -> Unit = {},
        onProgress: (Int) -> Unit = {}
    ): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = updateInfo.apkDownloadUrl
                    ?: throw IllegalArgumentException("В релизе отсутствует APK-файл")
                require(url.startsWith("https://")) { "Загрузка APK разрешена только по HTTPS" }

                val updatesDir = File(context.cacheDir, "apk_updates").apply { mkdirs() }
                val targetApk = File(updatesDir, "FujiRecipeManager-${updateInfo.latestVersion}.apk")
                val tempApk = File(updatesDir, "FujiRecipeManager-${updateInfo.latestVersion}.apk.part")
                if (tempApk.exists()) tempApk.delete()

                onStatus("Подключение к GitHub...")
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "FujiRecipeManager")
                    .build()

                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Не удалось скачать APK (HTTP ${resp.code})")
                    }
                    val body = resp.body ?: throw IllegalStateException("Пустой ответ сервера")
                    val totalBytes = body.contentLength()
                    var downloaded = 0L

                    body.byteStream().use { input ->
                        tempApk.outputStream().buffered(32 * 1024).use { output ->
                            val buffer = ByteArray(32 * 1024)
                            var lastPercent = -1
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                if (totalBytes > 0) {
                                    val pct = ((downloaded * 100) / totalBytes).toInt().coerceIn(0, 100)
                                    if (pct != lastPercent) {
                                        lastPercent = pct
                                        onProgress(pct)
                                        val mbDone = downloaded / (1024 * 1024)
                                        val mbTotal = totalBytes / (1024 * 1024)
                                        onStatus("Загрузка APK: $pct% ($mbDone / $mbTotal МБ)")
                                    }
                                } else {
                                    val mbDone = downloaded / (1024 * 1024)
                                    onStatus("Загрузка APK: $mbDone МБ...")
                                }
                            }
                            output.flush()
                        }
                    }
                }

                if (!tempApk.exists() || tempApk.length() < 1024) {
                    tempApk.delete()
                    throw IllegalStateException("Скачанный файл повреждён или пуст")
                }

                // Verify ZIP/APK magic header (PK)
                val header = ByteArray(2)
                tempApk.inputStream().use { it.read(header) }
                if (header[0] != 0x50.toByte() || header[1] != 0x4B.toByte()) {
                    tempApk.delete()
                    throw IllegalStateException("Скачанный файл не является корректным APK")
                }

                if (targetApk.exists()) targetApk.delete()
                if (!tempApk.renameTo(targetApk)) {
                    tempApk.copyTo(targetApk, overwrite = true)
                    tempApk.delete()
                }

                // 1. Check SHA-256 integrity
                onStatus("Проверка контрольной суммы SHA-256...")
                val actualSha256 = computeFileSha256(targetApk)
                if (!updateInfo.expectedSha256.isNullOrBlank() &&
                    !actualSha256.equals(updateInfo.expectedSha256, ignoreCase = true)
                ) {
                    targetApk.delete()
                    throw SecurityException(
                        "Ошибка SHA-256! Файл повреждён при загрузке."
                    )
                }

                // 2. Verify digital signature matches installed application
                onStatus("Проверка цифровой подписи APK...")
                if (!verifyApkSignatureMatchesInstalled(targetApk)) {
                    targetApk.delete()
                    throw SecurityException(
                        "Цифровая подпись APK не совпадает с установленным приложением."
                    )
                }

                targetApk
            }
        }

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallPermissionSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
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
        val base1 = v1.substringBefore("-").split(".").mapNotNull { it.toIntOrNull() }
        val base2 = v2.substringBefore("-").split(".").mapNotNull { it.toIntOrNull() }
        val maxLen = maxOf(base1.size, base2.size)
        for (i in 0 until maxLen) {
            val a = base1.getOrElse(i) { 0 }
            val b = base2.getOrElse(i) { 0 }
            if (a != b) return a.compareTo(b)
        }
        val pre1 = v1.contains("-")
        val pre2 = v2.contains("-")
        return when {
            !pre1 && pre2 -> 1
            pre1 && !pre2 -> -1
            else -> v1.compareTo(v2)
        }
    }
}
