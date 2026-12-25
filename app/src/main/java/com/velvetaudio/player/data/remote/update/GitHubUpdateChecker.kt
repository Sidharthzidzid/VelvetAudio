package com.velvetaudio.player.data.remote.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.velvetaudio.player.BuildConfig
import com.velvetaudio.player.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

data class GitHubReleaseInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val changelog: String,
    val htmlUrl: String,
    val publishedAt: String?,
    val apkDownloadUrl: String?,
    val apkName: String?,
    val apkSizeBytes: Long?
)

sealed interface UpdateDownloadState {
    data object Idle : UpdateDownloadState
    data class Downloading(
        val downloadedBytes: Long,
        val totalBytes: Long,
        val progress: Float
    ) : UpdateDownloadState

    data class ReadyToInstall(val apkFile: File) : UpdateDownloadState
    data class NeedsInstallPermission(val apkFile: File, val settingsIntent: Intent) : UpdateDownloadState
    data class Error(val message: String) : UpdateDownloadState
}

sealed interface ApkInstallOutcome {
    data object LaunchedInstaller : ApkInstallOutcome
    data class NeedsPermission(val settingsIntent: Intent) : ApkInstallOutcome
    data class Failed(val message: String) : ApkInstallOutcome
}

class GitHubUpdateChecker(
    private val httpClient: OkHttpClient
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun checkForUpdate(
        currentVersion: String = BuildConfig.VERSION_NAME
    ): Result<GitHubReleaseInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val latest = fetchSingleRelease(LATEST_RELEASE_API)
                ?: fetchFirstFromList(RELEASES_LIST_API)
                ?: return@runCatching null

            if (isVersionNewer(currentVersion = currentVersion, remoteTagOrVersion = latest.tagName)) {
                AppLogger.i(
                    "GitHubUpdateChecker",
                    "New release found: remote=${latest.tagName} current=$currentVersion apk=${latest.apkName}"
                )
                latest
            } else {
                AppLogger.d(
                    "GitHubUpdateChecker",
                    "Up to date: remote=${latest.tagName} current=$currentVersion"
                )
                null
            }
        }
    }

    private fun fetchSingleRelease(url: String): GitHubReleaseInfo? {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "VelvetAudio-Android/${BuildConfig.VERSION_NAME}")
            .build()
        return httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val body = resp.body?.string().orEmpty()
            if (body.isBlank()) return@use null
            val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return@use null
            parseReleaseObject(obj)
        }
    }

    private fun fetchFirstFromList(url: String): GitHubReleaseInfo? {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "VelvetAudio-Android/${BuildConfig.VERSION_NAME}")
            .build()
        return httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val body = resp.body?.string().orEmpty()
            if (body.isBlank()) return@use null
            parseLatestReleaseFromJson(body)
        }
    }

    suspend fun downloadReleaseApk(
        context: Context,
        release: GitHubReleaseInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val downloadUrl = release.apkDownloadUrl
                ?.takeIf { it.isNotBlank() }
                ?: error("This GitHub release does not contain an APK file")

            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            // Prune previous downloaded update APKs to keep cache lean
            updatesDir.listFiles()?.forEach { old ->
                if (old.isFile) old.delete()
            }

            val rawName = release.apkName?.takeIf { it.isNotBlank() }
                ?: "VelvetAudio-${release.tagName}.apk"
            val safeName = rawName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val tempFile = File(updatesDir, "$safeName.part")
            val finalFile = File(updatesDir, safeName)

            val req = Request.Builder()
                .url(downloadUrl)
                .header("Accept", "application/octet-stream")
                .header("User-Agent", "VelvetAudio-Android/${BuildConfig.VERSION_NAME}")
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("Download failed (HTTP ${resp.code})")
                }
                val body = resp.body ?: error("Empty download response")
                val total = body.contentLength().takeIf { it > 0L } ?: (release.apkSizeBytes ?: -1L)

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var downloaded = 0L
                        var lastReportAt = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastReportAt >= 120L || (total > 0L && downloaded >= total)) {
                                lastReportAt = now
                                onProgress(downloaded, total)
                            }
                        }
                        output.flush()
                    }
                }
            }

            if (tempFile.length() < 100_000L) {
                tempFile.delete()
                error("Downloaded file appears incomplete")
            }
            if (finalFile.exists()) finalFile.delete()
            if (!tempFile.renameTo(finalFile)) {
                tempFile.copyTo(finalFile, overwrite = true)
                tempFile.delete()
            }
            AppLogger.i("GitHubUpdateChecker", "Downloaded APK ${finalFile.name} (${finalFile.length()} bytes)")
            finalFile
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File): ApkInstallOutcome {
        return runCatching {
            if (!apkFile.exists()) {
                return ApkInstallOutcome.Failed("Downloaded APK file not found")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                !context.packageManager.canRequestPackageInstalls()
            ) {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return ApkInstallOutcome.NeedsPermission(permIntent)
            }

            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(installIntent)
            ApkInstallOutcome.LaunchedInstaller
        }.getOrElse { err ->
            AppLogger.w("GitHubUpdateChecker", "Failed to start APK installer: ${err.message}")
            ApkInstallOutcome.Failed(err.localizedMessage ?: "Could not open package installer")
        }
    }

    companion object {
        const val GITHUB_OWNER = "Sidharthzidzid"
        const val GITHUB_REPO = "VelvetAudio"
        const val RELEASES_PAGE_URL = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases"
        private const val LATEST_RELEASE_API = "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
        private const val RELEASES_LIST_API = "https://api.github.com/$GITHUB_OWNER/$GITHUB_REPO/releases?per_page=5"
        private const val LATEST_API_FALLBACK = "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases?per_page=5"

        private val parserJson = Json { ignoreUnknownKeys = true }
        private val SEMVER_REGEX = Regex("""^[vV]?(\d+(?:\.\d+)*)(.*)$""")

        internal fun latestListApiUrl(): String = LATEST_API_FALLBACK

        fun parseLatestReleaseFromJson(rawJson: String): GitHubReleaseInfo? {
            val element = runCatching { parserJson.parseToJsonElement(rawJson) }.getOrNull() ?: return null
            return when (element) {
                is JsonObject -> parseReleaseObject(element)
                is JsonArray -> element.firstNotNullOfOrNull { item ->
                    (item as? JsonObject)?.let(::parseReleaseObject)
                }
                else -> null
            }
        }

        private fun parseReleaseObject(obj: JsonObject): GitHubReleaseInfo? {
            if (obj["draft"]?.jsonPrimitive?.booleanOrNull == true) return null
            val tag = obj["tag_name"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }
                ?: return null
            val title = obj["name"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }
                ?: tag
            val changelog = obj["body"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: RELEASES_PAGE_URL
            val publishedAt = obj["published_at"]?.jsonPrimitive?.contentOrNull
            val (apkUrl, apkName, apkSize) = pickBestApkAsset(obj["assets"] as? JsonArray)

            return GitHubReleaseInfo(
                tagName = tag,
                versionName = tag.removePrefix("v").removePrefix("V"),
                title = title,
                changelog = changelog,
                htmlUrl = htmlUrl,
                publishedAt = publishedAt,
                apkDownloadUrl = apkUrl,
                apkName = apkName,
                apkSizeBytes = apkSize
            )
        }

        private fun pickBestApkAsset(assets: JsonArray?): Triple<String?, String?, Long?> {
            if (assets == null || assets.isEmpty()) return Triple(null, null, null)
            val apks = assets.mapNotNull { el ->
                val assetObj = el as? JsonObject ?: return@mapNotNull null
                val name = assetObj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val url = assetObj["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                if (!name.endsWith(".apk", ignoreCase = true)) return@mapNotNull null
                Triple(url, name, assetObj["size"]?.jsonPrimitive?.longOrNull)
            }
            if (apks.isEmpty()) return Triple(null, null, null)
            return apks.firstOrNull { (_, name, _) ->
                !name.contains("unsigned", ignoreCase = true) && !name.contains("debug", ignoreCase = true)
            } ?: apks.firstOrNull { (_, name, _) ->
                !name.contains("unsigned", ignoreCase = true)
            } ?: apks.first()
        }

        /**
         * Returns true when [remoteTagOrVersion] represents a strictly newer version than [currentVersion].
         * Supports optional leading `v`/`V`, variable dot segments (`2.1` vs `2.0.0`), and pre-release suffixes.
         */
        fun isVersionNewer(currentVersion: String, remoteTagOrVersion: String): Boolean {
            val curParsed = parseVersionParts(currentVersion) ?: return false
            val remParsed = parseVersionParts(remoteTagOrVersion) ?: return false
            val (curNums, curSuffix) = curParsed
            val (remNums, remSuffix) = remParsed

            val maxLen = maxOf(curNums.size, remNums.size)
            for (i in 0 until maxLen) {
                val c = curNums.getOrElse(i) { 0 }
                val r = remNums.getOrElse(i) { 0 }
                if (r != c) return r > c
            }

            val cleanCurSuffix = curSuffix.trim().lowercase()
            val cleanRemSuffix = remSuffix.trim().lowercase()
            // Equal numeric versions: stable release (no suffix) is newer than a pre-release build
            if (cleanCurSuffix.isNotEmpty() && cleanRemSuffix.isEmpty()) return true
            return false
        }

        private fun parseVersionParts(raw: String): Pair<List<Int>, String>? {
            val match = SEMVER_REGEX.matchEntire(raw.trim()) ?: return null
            val numbers = match.groupValues[1].split('.').mapNotNull { it.toIntOrNull() }
            if (numbers.isEmpty()) return null
            return numbers to match.groupValues[2]
        }
    }
}
