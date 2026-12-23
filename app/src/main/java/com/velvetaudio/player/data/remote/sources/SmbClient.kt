package com.velvetaudio.player.data.remote.sources

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.File as SmbShareFile
import com.velvetaudio.player.domain.model.AudioQualityBadge
import com.velvetaudio.player.domain.model.Track
import com.velvetaudio.player.domain.model.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.EnumSet
import java.util.Locale
import java.util.concurrent.TimeUnit
import com.hierynomus.smbj.SmbConfig as SmbjClientConfig

object SmbConfig {
    const val SCHEME = "smb"
    const val DEFAULT_PORT = 445

    val audioExtensions = setOf(
        "mp3", "m4a", "flac", "ogg", "opus", "aac", "wav", "wma", "aif", "aiff", "webm"
    )

    fun splitHostPort(raw: String): Pair<String, Int> {
        val authority = raw.trim().removePrefix("smb://").removePrefix("\\\\")
            .substringBefore('/').substringBefore('\\')
        if (authority.startsWith("[")) {
            val host = authority.substringAfter('[').substringBefore(']').lowercase(Locale.ROOT)
            val port = authority.substringAfter("]:", "").toIntOrNull()
            return host to validPort(port)
        }
        val port = authority.substringAfterLast(':', "").takeIf { ':' in authority }?.toIntOrNull()
        val host = authority.substringBeforeLast(':').lowercase(Locale.ROOT).trim()
        return host to validPort(port)
    }

    private fun validPort(port: Int?): Int =
        if (port != null && port in 1..65535) port else DEFAULT_PORT

    fun isConfigured(host: String, share: String): Boolean =
        splitHostPort(host).first.isNotBlank() && share.trim().isNotBlank()

    fun isAudioFile(name: String): Boolean =
        name.substringAfterLast('.', "").lowercase(Locale.ROOT) in audioExtensions

    fun smbUri(host: String, share: String, relativePath: String): String {
        val (h, _) = splitHostPort(host)
        val cleanShare = share.trim().trim('/')
        val cleanPath = relativePath.trim().trim('/').replace('\\', '/')
        return "smb://$h/$cleanShare/$cleanPath"
    }

    fun relativePath(streamUrl: String, share: String): String? {
        val segments = streamUrl.removePrefix("smb://").split('/').filter { it.isNotBlank() }
        if (segments.size < 3) return null
        if (!segments[1].equals(share.trim().trim('/'), ignoreCase = true)) return null
        return segments.drop(2).joinToString("/").substringBefore('?').substringBefore('#')
            .takeIf { it.isNotBlank() }
    }

    fun buildTrack(host: String, share: String, relativePath: String): Track {
        val fileName = relativePath.substringAfterLast('/').substringAfterLast('\\')
        val stem = fileName.substringBeforeLast('.')
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val (artist, title) = if (" - " in stem) {
            stem.substringBefore(" - ").trim() to stem.substringAfter(" - ").trim()
        } else {
            "SMB Share" to stem
        }
        val parentFolder = relativePath.substringBeforeLast('/', "").substringAfterLast('/').ifBlank { share }
        val badge = when (ext) {
            "flac", "wav", "aif", "aiff" -> AudioQualityBadge.LOSSLESS
            "mp3" -> AudioQualityBadge.MP3
            "m4a", "aac" -> AudioQualityBadge.AAC
            else -> AudioQualityBadge.HIGH_OPUS
        }
        val streamUri = smbUri(host, share, relativePath)
        return Track(
            id = "smb:$streamUri",
            title = title.ifBlank { fileName },
            artist = artist.ifBlank { "SMB Share" },
            album = parentFolder,
            source = TrackSource.SMB,
            localUri = streamUri,
            qualityBadge = badge,
            hasVideo = false
        )
    }
}

object SmbSessionPool {
    @Volatile var host: String = ""
    @Volatile var port: Int = SmbConfig.DEFAULT_PORT
    @Volatile var share: String = ""
    @Volatile var basePath: String = ""
    @Volatile var username: String = ""
    @Volatile var password: String = ""

    private var client: SMBClient? = null
    private var connection: Connection? = null
    private var diskShare: DiskShare? = null

    fun updateCredentials(
        host: String,
        share: String,
        basePath: String,
        username: String,
        password: String
    ) {
        val (h, p) = SmbConfig.splitHostPort(host)
        this.host = h
        this.port = p
        this.share = share.trim().trim('/')
        this.basePath = basePath.trim().trim('/').replace('\\', '/')
        this.username = username.trim()
        this.password = password
        invalidate()
    }

    @Synchronized
    fun invalidate() {
        runCatching { diskShare?.close() }
        runCatching { connection?.close() }
        runCatching { client?.close() }
        diskShare = null
        connection = null
        client = null
    }

    fun <T> withShare(block: (DiskShare) -> T): T {
        return try {
            block(openShare())
        } catch (_: IOException) {
            invalidate()
            block(openShare())
        }
    }

    @Synchronized
    private fun openShare(): DiskShare {
        val live = diskShare
        if (live != null && connection?.isConnected == true) return live
        invalidate()
        val h = host
        val s = share
        require(h.isNotBlank() && s.isNotBlank()) { "SMB share is not configured" }
        val cfg = SmbjClientConfig.builder()
            .withTimeout(20, TimeUnit.SECONDS)
            .withReadTimeout(30, TimeUnit.SECONDS)
            .withWriteTimeout(30, TimeUnit.SECONDS)
            .withTransactTimeout(30, TimeUnit.SECONDS)
            .build()
        val newClient = SMBClient(cfg)
        try {
            val conn = newClient.connect(h, port)
            val auth = if (username.isBlank() && password.isBlank()) {
                AuthenticationContext.guest()
            } else {
                AuthenticationContext(username, password.toCharArray(), "")
            }
            val session: Session = conn.authenticate(auth)
            val shareObj = session.connectShare(s) as? DiskShare
                ?: throw IOException("\"$s\" is not an SMB file share")
            client = newClient
            connection = conn
            diskShare = shareObj
            return shareObj
        } catch (t: Throwable) {
            runCatching { newClient.close() }
            throw t
        }
    }
}

class SmbClient {

    suspend fun testConnection(
        host: String,
        share: String,
        basePath: String,
        username: String,
        password: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(SmbConfig.isConfigured(host, share)) { "Enter a server host and share name" }
            SmbSessionPool.updateCredentials(host, share, basePath, username, password)
            SmbSessionPool.withShare { ds ->
                ds.list(toWirePath(SmbSessionPool.basePath))
            }
            Unit
        }
    }

    suspend fun listLibrary(maxFiles: Int = 5_000): Result<List<Track>> = withContext(Dispatchers.IO) {
        runCatching {
            require(SmbConfig.isConfigured(SmbSessionPool.host, SmbSessionPool.share)) {
                "SMB share is not configured"
            }
            val tracks = ArrayList<Track>()
            SmbSessionPool.withShare { ds ->
                val queue = ArrayDeque<String>()
                val visited = HashSet<String>()
                queue.add(SmbSessionPool.basePath)

                while (queue.isNotEmpty() && tracks.size < maxFiles) {
                    val dir = queue.removeFirst()
                    if (!visited.add(dir.lowercase(Locale.ROOT))) continue
                    for (info in ds.list(toWirePath(dir))) {
                        val name = info.fileName
                        if (name == "." || name == "..") continue
                        val childPath = if (dir.isBlank()) name else "$dir/$name"
                        val isDir = (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
                        if (isDir) {
                            if (!visited.contains(childPath.lowercase(Locale.ROOT))) queue.add(childPath)
                        } else if (SmbConfig.isAudioFile(name)) {
                            tracks += SmbConfig.buildTrack(SmbSessionPool.host, SmbSessionPool.share, childPath)
                        }
                    }
                }
            }
            tracks
        }
    }

    fun openFile(relativePath: String): SmbShareFile =
        SmbSessionPool.withShare { ds ->
            ds.openFile(
                toWirePath(relativePath),
                EnumSet.of(AccessMask.GENERIC_READ),
                null,
                SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OPEN,
                null
            )
        }

    private fun toWirePath(displayPath: String): String =
        displayPath.replace('/', '\\').trim('\\').ifBlank { "" }
}
