package com.velvetaudio.player.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import com.hierynomus.smbj.share.File as SmbShareFile
import com.velvetaudio.player.data.remote.sources.SmbClient
import com.velvetaudio.player.data.remote.sources.SmbConfig
import com.velvetaudio.player.data.remote.sources.SmbSessionPool
import java.io.IOException

@OptIn(UnstableApi::class)
class SmbDataSource(
    private val smbClient: SmbClient = SmbClient()
) : BaseDataSource(/* isNetwork = */ true) {

    private var file: SmbShareFile? = null
    private var position = 0L
    private var endPosition = 0L
    private var openedUri: Uri? = null

    override fun open(dataSpec: DataSpec): Long {
        val uri = dataSpec.uri
        require(uri.scheme == SmbConfig.SCHEME) { "Unsupported scheme for SmbDataSource: ${uri.scheme}" }
        val relPath = SmbConfig.relativePath(uri.toString(), SmbSessionPool.share)
            ?: throw IOException("Not a configured SMB share track: $uri")
        try {
            val handle = smbClient.openFile(relPath)
            val length = handle.fileInformation.standardInformation.endOfFile
            position = dataSpec.position.coerceAtLeast(0L)
            endPosition = if (dataSpec.length != -1L) {
                (position + dataSpec.length).coerceAtMost(length)
            } else {
                length
            }.coerceAtLeast(position)
            file = handle
            openedUri = uri
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException("Could not open SMB file: ${e.message}", e)
        }
        transferStarted(dataSpec)
        return endPosition - position
    }

    override fun read(buffer: ByteArray, offset: Int, readLength: Int): Int {
        if (readLength == 0) return 0
        val handle = file ?: return -1
        if (position >= endPosition) return -1
        val capped = minOf(readLength.toLong(), endPosition - position).toInt()
        val read = try {
            handle.read(buffer, position, offset, capped)
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException("SMB read error: ${e.message}", e)
        }
        if (read <= 0) return -1
        position += read
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = openedUri

    override fun close() {
        openedUri = null
        runCatching { file?.close() }
        file = null
        transferEnded()
    }

    class RoutingFactory(
        private val downstream: DataSource.Factory,
        private val smbClient: SmbClient = SmbClient()
    ) : DataSource.Factory {

        override fun createDataSource(): DataSource =
            RoutingDataSource(downstream.createDataSource(), smbClient)

        private class RoutingDataSource(
            private val inner: DataSource,
            private val smbClient: SmbClient
        ) : DataSource {
            private val smb = SmbDataSource(smbClient)
            private var active: DataSource = inner

            override fun addTransferListener(transferListener: TransferListener) {
                inner.addTransferListener(transferListener)
                smb.addTransferListener(transferListener)
            }

            override fun open(dataSpec: DataSpec): Long {
                active = if (dataSpec.uri.scheme == SmbConfig.SCHEME) smb else inner
                return active.open(dataSpec)
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                active.read(buffer, offset, length)

            override fun getUri(): Uri? = active.uri

            override fun close() = active.close()
        }
    }
}
