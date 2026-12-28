package com.example.domain

import android.app.UiModeManager
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

data class AppUpdateInfo(
    val tagName: String,
    val versionName: String,
    val versionCode: Int,
    val releaseTitle: String,
    val releaseNotes: String,
    val publishedAt: String,
    val apkDownloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val expectedSha256: String?,
    val htmlUrl: String,
)

data class AppUpdateUiState(
    val githubRepo: String = BuildConfig.GITHUB_REPO,
    val currentVersionName: String = BuildConfig.VERSION_NAME,
    val currentVersionCode: Int = BuildConfig.VERSION_CODE,
    val isChecking: Boolean = false,
    val availableUpdate: AppUpdateInfo? = null,
    val upToDateMessage: String? = null,
    val isDownloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val downloadedApkPath: String? = null,
    val needsInstallPermission: Boolean = false,
    val bannerDismissedForTag: String? = null,
    val errorMessage: String? = null,
    val lastCheckedAt: Long? = null,
) {
    val shouldShowBanner: Boolean
        get() = availableUpdate != null && bannerDismissedForTag != availableUpdate.tagName
}

class AppUpdateManager(
    private val context: Context,
    baseHttpClient: OkHttpClient,
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val httpClient: OkHttpClient =
        baseHttpClient.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

    fun getConfiguredRepo(): String {
        val saved = prefs.getString(KEY_GITHUB_REPO, null)
        return normalizeRepoSlug(saved ?: "") ?: normalizeRepoSlug(BuildConfig.GITHUB_REPO) ?: DEFAULT_REPO
    }

    fun setConfiguredRepo(rawInput: String): String? {
        val normalized = normalizeRepoSlug(rawInput) ?: return null
        prefs.edit().putString(KEY_GITHUB_REPO, normalized).apply()
        return normalized
    }

    fun cleanupStaleApks() {
        listOf(
            File(context.filesDir, UPDATES_DIR),
            File(context.cacheDir, UPDATES_DIR),
        ).forEach { dir ->
            runCatching {
                if (dir.exists()) {
                    dir.listFiles()?.forEach { file ->
                        if (file.name.endsWith(".part") || file.name.endsWith(".apk")) {
                            file.delete()
                        }
                    }
                }
            }
        }
    }

    fun canInstallPackages(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun createUnknownSourcesSettingsIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun validateInstallableApk(apkFile: File): String? {
        if (!apkFile.exists() || apkFile.length() < MIN_VALID_APK_BYTES) {
            return "Arquivo APK incompleto ou corrompido. Baixe novamente."
        }
        val archiveInfo: PackageInfo =
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.getPackageArchiveInfo(
                        apkFile.absolutePath,
                        PackageManager.PackageInfoFlags.of(0L),
                    )
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
                }
            }.getOrNull()
                ?: return "O pacote APK baixado não pôde ser analisado neste aparelho. Baixe novamente."

        val archivePackage = archiveInfo.packageName
        if (!archivePackage.isNullOrBlank() && archivePackage != context.packageName) {
            return "Conflito de pacote ($archivePackage). Desinstale a versão anterior do Minha TV antes de instalar."
        }
        val minRequiredSdk = archiveInfo.applicationInfo?.minSdkVersion ?: 0
        if (minRequiredSdk > 0 && minRequiredSdk > Build.VERSION.SDK_INT) {
            return "Este APK exige Android API $minRequiredSdk (este aparelho está na API ${Build.VERSION.SDK_INT})."
        }
        return null
    }

    fun createInstallApkIntent(apkFile: File): Intent {
        val contentUri =
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile,
            )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, APK_MIME_TYPE)
            clipData = ClipData.newRawUri("MinhaTV APK", contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }.also { intent ->
            grantReadPermissionToInstallers(intent, contentUri)
        }
    }

    @Suppress("DEPRECATION")
    fun createFallbackInstallApkIntent(apkFile: File): Intent {
        val contentUri =
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile,
            )
        return Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
            data = contentUri
            clipData = ClipData.newRawUri("MinhaTV APK", contentUri)
            putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
            putExtra(Intent.EXTRA_RETURN_RESULT, false)
            putExtra(Intent.EXTRA_INSTALLER_PACKAGE_NAME, context.packageName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }.also { intent ->
            grantReadPermissionToInstallers(intent, contentUri)
        }
    }

    private fun grantReadPermissionToInstallers(intent: Intent, contentUri: Uri) {
        runCatching {
            val resolvedActivities =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.queryIntentActivities(
                        intent,
                        PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
                    )
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
                }
            resolvedActivities.forEach { resolveInfo ->
                val targetPackage = resolveInfo.activityInfo?.packageName
                if (!targetPackage.isNullOrBlank()) {
                    runCatching {
                        context.grantUriPermission(
                            targetPackage,
                            contentUri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        )
                    }
                }
            }
        }
    }

    suspend fun checkForUpdates(
        repoOverride: String? = null,
        currentVersionName: String = BuildConfig.VERSION_NAME,
        currentVersionCode: Int = BuildConfig.VERSION_CODE,
    ): Result<AppUpdateInfo?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val repo = normalizeRepoSlug(repoOverride ?: getConfiguredRepo())
                    ?: error("Repositório GitHub inválido. Use o formato usuario/repositorio.")
                val apiUrl = "https://api.github.com/repos/$repo/releases?per_page=15"
                val request =
                    Request.Builder()
                        .url(apiUrl)
                        .header("Accept", "application/vnd.github+json")
                        .header("User-Agent", "MinhaTV-Android/$currentVersionName")
                        .get()
                        .build()

                httpClient.newCall(request).execute().use { response ->
                    when (response.code) {
                        404 -> error("Repositório \"$repo\" não encontrado ou sem releases públicas.")
                        403 -> error("Limite da API do GitHub atingido. Tente novamente em alguns minutos.")
                    }
                    if (!response.isSuccessful) {
                        error("Falha ao consultar atualizações (HTTP ${response.code}).")
                    }
                    val body = response.body?.string().orEmpty()
                    parseLatestAndroidRelease(
                        jsonText = body,
                        currentVersionName = currentVersionName,
                        currentVersionCode = currentVersionCode,
                        preferTvApk = isAndroidTvOrProjector(context),
                    )
                }
            }
        }

    suspend fun downloadUpdateApk(
        update: AppUpdateInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(isAllowedGitHubDownloadUrl(update.apkDownloadUrl)) {
                    "URL de download não autorizada."
                }
                val updatesDir = File(context.filesDir, UPDATES_DIR).apply { mkdirs() }
                val targetFile = File(updatesDir, FIXED_UPDATE_APK_NAME)
                val tempFile = File(updatesDir, "$FIXED_UPDATE_APK_NAME.part")
                if (tempFile.exists()) tempFile.delete()

                val request =
                    Request.Builder()
                        .url(update.apkDownloadUrl)
                        .header("Accept", "application/octet-stream")
                        .header("User-Agent", "MinhaTV-Android/${BuildConfig.VERSION_NAME}")
                        .get()
                        .build()

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("Erro ao baixar APK (HTTP ${response.code}).")
                    }
                    val finalUrl = response.request.url.toString()
                    require(isAllowedGitHubDownloadUrl(finalUrl)) {
                        "Redirecionamento para host não autorizado bloqueado."
                    }

                    val body = response.body ?: error("Resposta de download vazia.")
                    val totalBytes = body.contentLength().takeIf { it > 0L } ?: update.apkSizeBytes
                    val digest = MessageDigest.getInstance("SHA-256")
                    val firstTwoBytes = ByteArray(2)
                    var firstTwoRead = 0
                    var downloaded = 0L

                    body.byteStream().use { input ->
                        FileOutputStream(tempFile, false).use { output ->
                            val buffer = ByteArray(16 * 1024)
                            var lastEmitAt = 0L
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                if (firstTwoRead < 2) {
                                    val needed = minOf(2 - firstTwoRead, read)
                                    System.arraycopy(buffer, 0, firstTwoBytes, firstTwoRead, needed)
                                    firstTwoRead += needed
                                }
                                digest.update(buffer, 0, read)
                                output.write(buffer, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmitAt >= 120L || (totalBytes > 0 && downloaded >= totalBytes)) {
                                    lastEmitAt = now
                                    onProgress(downloaded, totalBytes)
                                }
                            }
                            output.flush()
                        }
                    }

                    // Validate APK ZIP header ("PK") and minimum size
                    if (firstTwoRead < 2 || firstTwoBytes[0] != 0x50.toByte() || firstTwoBytes[1] != 0x4B.toByte()) {
                        tempFile.delete()
                        error("O arquivo baixado não é um APK válido.")
                    }
                    if (downloaded < MIN_VALID_APK_BYTES) {
                        tempFile.delete()
                        error("Download incompleto do APK.")
                    }

                    val expectedSha = update.expectedSha256?.lowercase()?.trim()
                    if (!expectedSha.isNullOrBlank()) {
                        val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                        if (actualSha != expectedSha) {
                            tempFile.delete()
                            error("Verificação de integridade SHA-256 falhou. Tente baixar novamente.")
                        }
                    }

                    // Overwrite any previously downloaded APK cleanly
                    if (targetFile.exists()) {
                        targetFile.delete()
                    }
                    if (!tempFile.renameTo(targetFile)) {
                        tempFile.copyTo(targetFile, overwrite = true)
                        tempFile.delete()
                    }
                    onProgress(downloaded, maxOf(downloaded, totalBytes))
                    targetFile
                }
            }
        }

    companion object {
        private const val PREFS_NAME = "minhatv_updater_prefs"
        private const val KEY_GITHUB_REPO = "github_repo"
        private const val DEFAULT_REPO = "davicampos1008/-Minha-TV"
        private const val UPDATES_DIR = "updates"
        private const val FIXED_UPDATE_APK_NAME = "MinhaTV-update.apk"
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        private const val MIN_VALID_APK_BYTES = 100_000L

        private val REPO_SEGMENT_REGEX = Regex("^[A-Za-z0-9_.-]+$")
        private val VERSION_CODE_REGEX = Regex("versionCode\\s*[:=]\\s*(\\d+)", RegexOption.IGNORE_CASE)
        private val SHA256_REGEX = Regex("SHA-?256[^\\n\\r]{0,80}?\\b([0-9a-fA-F]{64})\\b", RegexOption.IGNORE_CASE)
        private val SEMVER_REGEX = Regex("(\\d+(?:\\.\\d+){1,3})")

        private val ALLOWED_GITHUB_HOSTS =
            setOf(
                "github.com",
                "api.github.com",
                "objects.githubusercontent.com",
                "release-assets.githubusercontent.com",
                "codeload.github.com",
            )

        fun normalizeRepoSlug(raw: String): String? {
            val trimmed = raw.trim().removeSuffix("/")
            if (trimmed.isEmpty()) return null
            val stripped =
                when {
                    trimmed.startsWith("https://github.com/", ignoreCase = true) ->
                        trimmed.removePrefix("https://github.com/").removeSuffix(".git")
                    trimmed.startsWith("http://github.com/", ignoreCase = true) ->
                        trimmed.removePrefix("http://github.com/").removeSuffix(".git")
                    else -> trimmed.removeSuffix(".git")
                }
            val parts = stripped.split("/")
            if (parts.size != 2) return null
            val (owner, repo) = parts
            if (owner == "." || owner == ".." || repo == "." || repo == ".." || owner.contains("..") || repo.contains("..")) {
                return null
            }
            if (!REPO_SEGMENT_REGEX.matches(owner) || !REPO_SEGMENT_REGEX.matches(repo)) {
                return null
            }
            return "$owner/$repo"
        }

        fun isAllowedGitHubDownloadUrl(rawUrl: String): Boolean {
            return runCatching {
                val uri = URI(rawUrl)
                val scheme = uri.scheme?.lowercase() ?: return false
                val host = uri.host?.lowercase() ?: return false
                scheme == "https" && host in ALLOWED_GITHUB_HOSTS
            }.getOrDefault(false)
        }

        fun isAndroidTvOrProjector(context: Context): Boolean {
            val uiMode = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
            if (uiMode?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) return true
            val pm = context.packageManager
            return pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
                pm.hasSystemFeature("android.hardware.type.television")
        }

        fun parseLatestAndroidRelease(
            jsonText: String,
            currentVersionName: String,
            currentVersionCode: Int,
            preferTvApk: Boolean = false,
        ): AppUpdateInfo? {
            if (jsonText.isBlank()) return null
            val releases = JSONArray(jsonText)
            var bestCandidate: AppUpdateInfo? = null

            for (i in 0 until releases.length()) {
                val rel = releases.optJSONObject(i) ?: continue
                if (rel.optBoolean("draft", false) || rel.optBoolean("prerelease", false)) continue

                val assets = rel.optJSONArray("assets") ?: continue
                val apkAsset = pickBestApkAsset(assets, preferTvApk = preferTvApk) ?: continue
                val downloadUrl = apkAsset.optString("browser_download_url", "").trim()
                if (!isAllowedGitHubDownloadUrl(downloadUrl)) continue

                val tagName = rel.optString("tag_name", "").trim()
                val title = rel.optString("name", tagName).ifBlank { tagName }
                val body = rel.optString("body", "").trim()
                val publishedAt = rel.optString("published_at", "").trim()
                val htmlUrl = rel.optString("html_url", "").trim()
                val versionName = extractVersionName(tagName, title)
                val versionCode = extractVersionCode(body, versionName)
                val apkFileName = apkAsset.optString("name", if (preferTvApk) TV_APK_ASSET_NAME else "MinhaTV-latest.apk")
                val expectedSha256 = extractExpectedSha256(body, apkFileName)

                val candidate =
                    AppUpdateInfo(
                        tagName = tagName,
                        versionName = versionName,
                        versionCode = versionCode,
                        releaseTitle = title,
                        releaseNotes = body,
                        publishedAt = publishedAt,
                        apkDownloadUrl = downloadUrl,
                        apkFileName = apkFileName,
                        apkSizeBytes = apkAsset.optLong("size", 0L),
                        expectedSha256 = expectedSha256,
                        htmlUrl = htmlUrl,
                    )

                if (bestCandidate == null || isVersionNewer(candidate.versionName, candidate.versionCode, bestCandidate.versionName, bestCandidate.versionCode)) {
                    bestCandidate = candidate
                }
            }

            val latest = bestCandidate ?: return null
            return if (isVersionNewer(latest.versionName, latest.versionCode, currentVersionName, currentVersionCode)) {
                latest
            } else {
                null
            }
        }

        const val TV_APK_ASSET_NAME = "MinhaTV-AndroidTV-Projetor.apk"

        private fun pickBestApkAsset(assets: JSONArray, preferTvApk: Boolean = false): JSONObject? {
            var tvAsset: JSONObject? = null
            var mobileLatestAsset: JSONObject? = null
            var fallbackApk: JSONObject? = null
            for (j in 0 until assets.length()) {
                val asset = assets.optJSONObject(j) ?: continue
                val name = asset.optString("name", "").trim()
                if (!name.endsWith(".apk", ignoreCase = true)) continue
                if (name.equals(TV_APK_ASSET_NAME, ignoreCase = true) ||
                    (name.contains("androidtv", ignoreCase = true) || name.contains("projetor", ignoreCase = true))
                ) {
                    if (tvAsset == null || name.equals(TV_APK_ASSET_NAME, ignoreCase = true)) {
                        tvAsset = asset
                    }
                }
                if (name.equals("MinhaTV-latest.apk", ignoreCase = true)) {
                    mobileLatestAsset = asset
                }
                if (fallbackApk == null) fallbackApk = asset
            }
            return if (preferTvApk) {
                tvAsset ?: mobileLatestAsset ?: fallbackApk
            } else {
                mobileLatestAsset ?: fallbackApk ?: tvAsset
            }
        }

        fun extractVersionName(tagName: String, releaseTitle: String): String {
            SEMVER_REGEX.find(tagName)?.groupValues?.getOrNull(1)?.let { return it }
            SEMVER_REGEX.find(releaseTitle)?.groupValues?.getOrNull(1)?.let { return it }
            return tagName.removePrefix("android-v").removePrefix("v").ifBlank { "1.0.0" }
        }

        fun extractVersionCode(releaseBody: String, versionName: String): Int {
            VERSION_CODE_REGEX.find(releaseBody)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
            val parts = versionName.split(".").mapNotNull { it.toIntOrNull() }
            return parts.lastOrNull() ?: 0
        }

        fun extractExpectedSha256(releaseBody: String, apkFileName: String): String? {
            if (releaseBody.isBlank()) return null
            if (apkFileName.isNotBlank()) {
                val specificLine =
                    releaseBody.lineSequence().firstOrNull { line ->
                        line.contains(apkFileName, ignoreCase = true) && SHA256_REGEX.containsMatchIn(line)
                    }
                if (specificLine != null) {
                    return SHA256_REGEX.find(specificLine)?.groupValues?.getOrNull(1)?.lowercase()
                }
            }
            return SHA256_REGEX.find(releaseBody)?.groupValues?.getOrNull(1)?.lowercase()
        }

        fun compareSemver(a: String, b: String): Int {
            val pa = a.split(".").mapNotNull { it.toIntOrNull() }
            val pb = b.split(".").mapNotNull { it.toIntOrNull() }
            val maxLen = maxOf(pa.size, pb.size)
            for (i in 0 until maxLen) {
                val va = pa.getOrElse(i) { 0 }
                val vb = pb.getOrElse(i) { 0 }
                if (va != vb) return va.compareTo(vb)
            }
            return 0
        }

        fun isVersionNewer(
            remoteVersionName: String,
            remoteVersionCode: Int,
            currentVersionName: String,
            currentVersionCode: Int,
        ): Boolean {
            if (remoteVersionCode > 0 && currentVersionCode > 0 && remoteVersionCode != currentVersionCode) {
                return remoteVersionCode > currentVersionCode
            }
            return compareSemver(remoteVersionName, currentVersionName) > 0
        }
    }
}
