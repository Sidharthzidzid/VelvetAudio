package com.velvetaudio.player.data.remote.backup

import android.accounts.Account
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.Scope
import com.velvetaudio.player.VelvetApplication
import com.velvetaudio.player.data.local.db.PlaylistEntity
import com.velvetaudio.player.data.local.db.SongEntity
import com.velvetaudio.player.data.local.prefs.DriveBackupFrequency
import com.velvetaudio.player.domain.model.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

sealed interface DriveAuthOutcome {
    data class Granted(val accessToken: String) : DriveAuthOutcome
    data class NeedsConsent(val pendingIntent: PendingIntent) : DriveAuthOutcome
}

data class DriveProfile(val email: String?, val name: String?)

data class DriveRemoteBackupFile(
    val id: String,
    val name: String,
    val modifiedTime: String,
    val sizeBytes: Long
)

class DriveBackupClient(private val httpClient: OkHttpClient) {

    private val json = Json { ignoreUnknownKeys = true }

    fun isPlayServicesAvailable(context: Context): Boolean =
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS

    suspend fun authorize(context: Context, accountEmail: String?): DriveAuthOutcome {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(SCOPE_APPDATA)))
            .apply { if (!accountEmail.isNullOrBlank()) setAccount(Account(accountEmail, "com.google")) }
            .build()
        val result = Identity.getAuthorizationClient(context).authorize(request).await()
        return result.toOutcome()
    }

    fun parseConsentIntent(context: Context, intentData: Intent?): DriveAuthOutcome {
        val result = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(intentData)
        return result.toOutcome()
    }

    suspend fun revokeGrant(context: Context, accountEmail: String?) = withContext(Dispatchers.IO) {
        runCatching {
            val token = (authorize(context, accountEmail) as? DriveAuthOutcome.Granted)?.accessToken ?: return@runCatching
            val req = Request.Builder()
                .url("https://oauth2.googleapis.com/revoke")
                .post(FormBody.Builder().add("token", token).build())
                .build()
            httpClient.newCall(req).execute().close()
            GoogleAuthUtil.clearToken(context, token)
        }
        Unit
    }

    suspend fun fetchProfile(token: String): DriveProfile = withContext(Dispatchers.IO) {
        val url = "$API_BASE/about".toHttpUrl().newBuilder()
            .addQueryParameter("fields", "user(emailAddress,displayName)")
            .build()
        val req = Request.Builder().url(url).header("Authorization", "Bearer $token").get().build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("Drive profile error ${resp.code}")
            val user = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject["user"]?.jsonObject
            DriveProfile(
                email = user?.get("emailAddress")?.jsonPrimitive?.contentOrNull,
                name = user?.get("displayName")?.jsonPrimitive?.contentOrNull
            )
        }
    }

    suspend fun uploadGzipBackup(token: String, jsonText: String): DriveRemoteBackupFile = withContext(Dispatchers.IO) {
        val existing = findLatestBackupFile(token)
        val compressed = gzip(jsonText.toByteArray(Charsets.UTF_8))

        val metadata = buildJsonObject {
            put("name", BACKUP_FILE_NAME)
            put("mimeType", MIME_GZIP)
            if (existing == null) put("parents", buildJsonArray { add(JsonPrimitive("appDataFolder")) })
        }.toString().toRequestBody("application/json; charset=UTF-8".toMediaType())

        val multipart = MultipartBody.Builder()
            .setType("multipart/related".toMediaType())
            .addPart(metadata)
            .addPart(compressed.toRequestBody(MIME_GZIP.toMediaType()))
            .build()

        val targetUrl = if (existing == null) "$UPLOAD_BASE/files" else "$UPLOAD_BASE/files/${existing.id}"
        val url = targetUrl.toHttpUrl().newBuilder()
            .addQueryParameter("uploadType", "multipart")
            .addQueryParameter("fields", "id,name,modifiedTime,size")
            .build()

        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .method(if (existing == null) "POST" else "PATCH", multipart)
            .build()

        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("Drive upload failed (${resp.code})")
            val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            obj.toRemoteFile() ?: error("Unexpected Drive response")
        }
    }

    suspend fun downloadLatestBackupJson(token: String): Pair<DriveRemoteBackupFile, String>? =
        withContext(Dispatchers.IO) {
            val remote = findLatestBackupFile(token) ?: return@withContext null
            val url = "$API_BASE/files/${remote.id}".toHttpUrl().newBuilder()
                .addQueryParameter("alt", "media")
                .build()
            val req = Request.Builder().url(url).header("Authorization", "Bearer $token").get().build()
            val text = httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Drive download failed (${resp.code})")
                val bytes = resp.body?.bytes() ?: return@withContext null
                runCatching { gunzip(bytes) }.getOrElse { bytes }.toString(Charsets.UTF_8)
            }
            remote to text
        }

    suspend fun findLatestBackupFile(token: String): DriveRemoteBackupFile? = withContext(Dispatchers.IO) {
        val url = "$API_BASE/files".toHttpUrl().newBuilder()
            .addQueryParameter("spaces", "appDataFolder")
            .addQueryParameter("q", "trashed = false")
            .addQueryParameter("fields", "files(id,name,modifiedTime,size)")
            .addQueryParameter("orderBy", "modifiedTime desc")
            .addQueryParameter("pageSize", "20")
            .build()
        val req = Request.Builder().url(url).header("Authorization", "Bearer $token").get().build()
        httpClient.newCall(req).execute().use { resp ->
            if (resp.code == 401) throw IOException("Google Drive authorization expired")
            if (!resp.isSuccessful) error("Drive listing failed (${resp.code})")
            val files = json.parseToJsonElement(resp.body?.string().orEmpty())
                .jsonObject["files"]?.jsonArray.orEmpty()
                .mapNotNull { it.jsonObject.toRemoteFile() }
            files.firstOrNull { it.name == BACKUP_FILE_NAME } ?: files.firstOrNull()
        }
    }

    fun schedulePeriodicSync(
        context: Context,
        frequency: DriveBackupFrequency,
        overCellular: Boolean
    ) {
        val wm = WorkManager.getInstance(context)
        if (frequency == DriveBackupFrequency.OFF) {
            wm.cancelUniqueWork(WORK_NAME)
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (overCellular) NetworkType.CONNECTED else NetworkType.UNMETERED)
            .setRequiresBatteryNotLow(true)
            .build()
        val req = PeriodicWorkRequestBuilder<DriveBackupWorker>(
            frequency.intervalHours.coerceAtLeast(24L),
            TimeUnit.HOURS
        )
            .setConstraints(constraints)
            .build()
        wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    private fun JsonObject.toRemoteFile(): DriveRemoteBackupFile? {
        val id = this["id"]?.jsonPrimitive?.contentOrNull ?: return null
        return DriveRemoteBackupFile(
            id = id,
            name = this["name"]?.jsonPrimitive?.contentOrNull ?: BACKUP_FILE_NAME,
            modifiedTime = this["modifiedTime"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            sizeBytes = this["size"]?.jsonPrimitive?.longOrNull ?: 0L
        )
    }

    private fun AuthorizationResult.toOutcome(): DriveAuthOutcome {
        val pi = pendingIntent
        if (hasResolution() && pi != null) return DriveAuthOutcome.NeedsConsent(pi)
        val tok = accessToken ?: error("Google did not issue a Drive token")
        return DriveAuthOutcome.Granted(tok)
    }

    companion object {
        private const val SCOPE_APPDATA = "https://www.googleapis.com/auth/drive.appdata"
        private const val API_BASE = "https://www.googleapis.com/drive/v3"
        private const val UPLOAD_BASE = "https://www.googleapis.com/upload/drive/v3"
        private const val MIME_GZIP = "application/gzip"
        const val BACKUP_FILE_NAME = "velvetaudio-backup.json.gz"
        private const val WORK_NAME = "velvet_drive_backup_sync"

        fun gzip(raw: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            GZIPOutputStream(out).use { it.write(raw) }
            return out.toByteArray()
        }

        fun gunzip(compressed: ByteArray): ByteArray {
            GZIPInputStream(ByteArrayInputStream(compressed)).use { gis ->
                return gis.readBytes()
            }
        }
    }
}

class DriveBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? VelvetApplication ?: return Result.success()
        val c = app.container
        val settings = c.settingsRepository.settingsFlow.first()
        val account = settings.driveBackupAccount ?: return Result.success()

        return runCatching {
            val outcome = c.driveBackupClient.authorize(applicationContext, account)
            val token = (outcome as? DriveAuthOutcome.Granted)?.accessToken ?: return Result.retry()
            val songs = c.dao.getAllSongsSnapshot()
            val playlists = c.dao.getAllPlaylistsSnapshot()
            val refs = c.dao.getAllPlaylistRefsSnapshot()
            val payload = BackupPayloadCodec.encode(songs, playlists, refs)
            c.driveBackupClient.uploadGzipBackup(token, payload)
            c.settingsRepository.updateLastDriveBackupTimestamp(System.currentTimeMillis())
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }
}

object BackupPayloadCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(
        songs: List<SongEntity>,
        playlists: List<PlaylistEntity>,
        refs: List<com.velvetaudio.player.data.local.db.PlaylistSongCrossRef>
    ): String = buildJsonObject {
        put("app", "VelvetAudio")
        put("version", 2)
        put("songs", buildJsonArray {
            songs.forEach { s ->
                add(buildJsonObject {
                    put("id", s.id)
                    put("title", s.title)
                    put("artist", s.artist)
                    s.album?.let { put("album", it) }
                    put("durationMs", s.durationMs)
                    s.artworkUrl?.let { put("artworkUrl", it) }
                    put("source", s.source)
                    put("isLiked", s.isLiked)
                    put("playCount", s.playCount)
                })
            }
        })
        put("playlists", buildJsonArray {
            playlists.forEach { p ->
                add(buildJsonObject {
                    put("oldId", p.id)
                    put("name", p.name)
                    put("description", p.description)
                    p.customCoverUri?.let { put("coverUri", it) }
                    p.ytBrowseId?.let { put("ytBrowseId", it) }
                })
            }
        })
        put("refs", buildJsonArray {
            refs.forEach { r ->
                add(buildJsonObject {
                    put("playlistId", r.playlistId)
                    put("songId", r.songId)
                })
            }
        })
    }.toString()

    suspend fun restoreIntoDao(
        rawJson: String,
        dao: com.velvetaudio.player.data.local.db.VelvetDao
    ): String {
        val root = json.parseToJsonElement(rawJson).jsonObject
        val songMap = HashMap<String, SongEntity>()
        root["songs"]?.jsonArray.orEmpty().forEach { elem ->
            val obj = elem.jsonObject
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@forEach
            val entity = SongEntity(
                id = id,
                title = obj["title"]?.jsonPrimitive?.contentOrNull ?: "Unknown",
                artist = obj["artist"]?.jsonPrimitive?.contentOrNull ?: "Unknown",
                album = obj["album"]?.jsonPrimitive?.contentOrNull,
                durationMs = obj["durationMs"]?.jsonPrimitive?.longOrNull ?: 0L,
                artworkUrl = obj["artworkUrl"]?.jsonPrimitive?.contentOrNull,
                source = obj["source"]?.jsonPrimitive?.contentOrNull ?: TrackSource.YOUTUBE.name,
                isLiked = obj["isLiked"]?.jsonPrimitive?.booleanOrNull ?: false,
                playCount = obj["playCount"]?.jsonPrimitive?.intOrNull ?: 0
            )
            songMap[id] = entity
            dao.upsertSong(entity)
        }

        val playlistIdMap = HashMap<Long, Long>()
        var playlistsImported = 0
        root["playlists"]?.jsonArray.orEmpty().forEach { elem ->
            val obj = elem.jsonObject
            val oldId = obj["oldId"]?.jsonPrimitive?.longOrNull ?: return@forEach
            val ytBrowse = obj["ytBrowseId"]?.jsonPrimitive?.contentOrNull
            val existing = ytBrowse?.let { dao.getPlaylistByYtBrowseId(it) }
            val newId = existing?.id ?: dao.insertPlaylist(
                PlaylistEntity(
                    name = obj["name"]?.jsonPrimitive?.contentOrNull ?: "Playlist",
                    description = obj["description"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    customCoverUri = obj["coverUri"]?.jsonPrimitive?.contentOrNull,
                    ytBrowseId = ytBrowse
                )
            )
            playlistIdMap[oldId] = newId
            playlistsImported += 1
        }

        root["refs"]?.jsonArray.orEmpty().forEach { elem ->
            val obj = elem.jsonObject
            val oldPl = obj["playlistId"]?.jsonPrimitive?.longOrNull ?: return@forEach
            val songId = obj["songId"]?.jsonPrimitive?.contentOrNull ?: return@forEach
            val targetPl = playlistIdMap[oldPl] ?: return@forEach
            val song = songMap[songId] ?: dao.getSongById(songId) ?: return@forEach
            dao.addTrackToPlaylist(targetPl, song)
        }
        return "${songMap.size} songs and $playlistsImported playlists restored"
    }
}
