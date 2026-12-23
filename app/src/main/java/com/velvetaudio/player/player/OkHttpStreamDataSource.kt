package com.velvetaudio.player.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import com.velvetaudio.player.util.AppLogger
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.SocketTimeoutException

/**
 * Media3 network DataSource backed by the same OkHttpClient (and IPv4-fallback DNS stack)
 * used by YouTubeStreamResolver.
 *
 * For googlevideo.com streams, YouTube CDN rejects un-ranged, open-ended (`bytes=0-`), and large
 * full-file requests with HTTP 403. This source transparently splits reads into bounded <= 512 KB
 * Range chunks (`bytes=start-end`) while exposing the exact entity length from `clen` /
 * `Content-Range` to ExoPlayer so seeking and full-track playback work seamlessly.
 */
@OptIn(UnstableApi::class)
class OkHttpStreamDataSource(
    private val clientProvider: () -> OkHttpClient,
    private val userAgent: String,
    private val defaultRequestProperties: Map<String, String> = emptyMap(),
    private val onTransientFailure: (() -> Unit)? = null,
    private val onForbiddenStatus: ((String) -> Unit)? = null
) : BaseDataSource(/* isNetwork = */ true) {

    private var dataSpec: DataSpec? = null
    private var response: Response? = null
    private var responseBody: ResponseBody? = null
    private var byteStream: InputStream? = null
    private var opened = false

    private var chunkedMode = false
    private var streamStartOffset = 0L
    private var requestedLength = C.LENGTH_UNSET.toLong()
    private var targetEndExclusive: Long? = null
    private var knownTotalLength = C.LENGTH_UNSET.toLong()

    private var bytesToRead = C.LENGTH_UNSET.toLong()
    private var totalBytesRead = 0L

    private var chunkExpectedBytes = C.LENGTH_UNSET.toLong()
    private var chunkBytesRead = 0L

    override fun open(dataSpec: DataSpec): Long {
        this.dataSpec = dataSpec
        totalBytesRead = 0L
        chunkBytesRead = 0L
        chunkExpectedBytes = C.LENGTH_UNSET.toLong()

        val uri = dataSpec.uri
        val host = uri.host.orEmpty()
        chunkedMode = host.contains("googlevideo.com", ignoreCase = true)
        streamStartOffset = dataSpec.position.coerceAtLeast(0L)
        requestedLength = dataSpec.length
        targetEndExclusive = if (requestedLength != C.LENGTH_UNSET.toLong()) {
            streamStartOffset + requestedLength
        } else {
            null
        }
        knownTotalLength = runCatching {
            uri.getQueryParameter("clen")?.toLongOrNull()?.takeIf { it > 0L }
        }.getOrNull() ?: C.LENGTH_UNSET.toLong()

        if (knownTotalLength >= 0L && streamStartOffset >= knownTotalLength) {
            bytesToRead = 0L
            opened = true
            transferStarted(dataSpec)
            return 0L
        }

        if (chunkedMode) {
            val openedChunk = openChunk(dataSpec, streamStartOffset, isInitialOpen = true)
            if (!openedChunk) {
                bytesToRead = 0L
                opened = true
                transferStarted(dataSpec)
                return 0L
            }
            bytesToRead = when {
                requestedLength != C.LENGTH_UNSET.toLong() -> requestedLength
                knownTotalLength >= 0L -> (knownTotalLength - streamStartOffset).coerceAtLeast(0L)
                else -> C.LENGTH_UNSET.toLong()
            }
        } else {
            openSingleRequest(dataSpec)
        }

        opened = true
        transferStarted(dataSpec)
        return bytesToRead
    }

    private fun openSingleRequest(spec: DataSpec) {
        val reqBuilder = buildBaseRequestBuilder(spec)
        if (streamStartOffset > 0L || requestedLength != C.LENGTH_UNSET.toLong()) {
            val rangeEnd = if (requestedLength != C.LENGTH_UNSET.toLong()) {
                (streamStartOffset + requestedLength - 1L).toString()
            } else {
                ""
            }
            reqBuilder.header("Range", "bytes=$streamStartOffset-$rangeEnd")
        }

        val res = executeRequest(reqBuilder.build(), spec, HttpDataSource.HttpDataSourceException.TYPE_OPEN)
        val body = res.body
        if (!res.isSuccessful || body == null) {
            throwInvalidResponseAndClose(res, spec, rangeDesc = "single:$streamStartOffset")
        }

        response = res
        responseBody = body
        byteStream = body.byteStream()
        parseContentRangeTotal(res.header("Content-Range"))?.let { knownTotalLength = it }

        val contentLength = body.contentLength()
        chunkExpectedBytes = contentLength
        chunkBytesRead = 0L
        bytesToRead = when {
            requestedLength != C.LENGTH_UNSET.toLong() -> requestedLength
            contentLength >= 0L -> contentLength
            else -> C.LENGTH_UNSET.toLong()
        }
    }

    private fun openChunk(spec: DataSpec, offset: Long, isInitialOpen: Boolean): Boolean {
        if (knownTotalLength >= 0L && offset >= knownTotalLength) {
            return false
        }
        if (targetEndExclusive != null && offset >= targetEndExclusive!!) {
            return false
        }

        var chunkEnd = offset + CHUNK_SIZE_BYTES - 1L
        targetEndExclusive?.let { cap -> chunkEnd = minOf(chunkEnd, cap - 1L) }
        if (knownTotalLength > 0L) {
            chunkEnd = minOf(chunkEnd, knownTotalLength - 1L)
        }
        if (chunkEnd < offset) {
            return false
        }

        val rangeHeader = "bytes=$offset-$chunkEnd"
        val req = buildBaseRequestBuilder(spec)
            .header("Range", rangeHeader)
            .build()

        val errType = if (isInitialOpen) {
            HttpDataSource.HttpDataSourceException.TYPE_OPEN
        } else {
            HttpDataSource.HttpDataSourceException.TYPE_READ
        }
        val res = executeRequest(req, spec, errType)
        if (res.code == 416 && !isInitialOpen && knownTotalLength == C.LENGTH_UNSET.toLong()) {
            res.close()
            return false
        }
        val body = res.body
        if (!res.isSuccessful || body == null) {
            throwInvalidResponseAndClose(res, spec, rangeDesc = rangeHeader)
        }

        parseContentRangeTotal(res.header("Content-Range"))?.let { total ->
            knownTotalLength = total
        }

        response = res
        responseBody = body
        byteStream = body.byteStream()
        chunkBytesRead = 0L
        val bodyLen = body.contentLength()
        chunkExpectedBytes = if (bodyLen >= 0L) {
            bodyLen
        } else {
            chunkEnd - offset + 1L
        }
        return true
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesToRead != C.LENGTH_UNSET.toLong() && totalBytesRead >= bytesToRead) {
            return C.RESULT_END_OF_INPUT
        }

        while (true) {
            val stream = byteStream
            if (stream != null) {
                val maxFromStream = if (bytesToRead != C.LENGTH_UNSET.toLong()) {
                    minOf(length.toLong(), bytesToRead - totalBytesRead).toInt()
                } else {
                    length
                }
                if (maxFromStream <= 0) return C.RESULT_END_OF_INPUT

                val read = try {
                    stream.read(buffer, offset, maxFromStream)
                } catch (e: IOException) {
                    if (!isCancellationException(e)) {
                        AppLogger.w(TAG, "Stream read error at pos=${streamStartOffset + totalBytesRead}", e)
                    }
                    throw HttpDataSource.HttpDataSourceException.createForIOException(
                        e,
                        dataSpec ?: DataSpec(Uri.EMPTY),
                        HttpDataSource.HttpDataSourceException.TYPE_READ
                    )
                }

                if (read > 0) {
                    chunkBytesRead += read
                    totalBytesRead += read
                    bytesTransferred(read)
                    return read
                }
            }

            // Reached end of current HTTP response body
            val spec = dataSpec ?: return C.RESULT_END_OF_INPUT
            if (chunkExpectedBytes >= 0L && chunkBytesRead < chunkExpectedBytes) {
                throw HttpDataSource.HttpDataSourceException(
                    EOFException("Unexpected EOF in chunk at $chunkBytesRead / $chunkExpectedBytes"),
                    spec,
                    PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
                    HttpDataSource.HttpDataSourceException.TYPE_READ
                )
            }

            closeChunkQuietly()

            if (!chunkedMode) {
                if (bytesToRead != C.LENGTH_UNSET.toLong() && totalBytesRead < bytesToRead) {
                    throw HttpDataSource.HttpDataSourceException(
                        EOFException("Unexpected EOF at $totalBytesRead / $bytesToRead"),
                        spec,
                        PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
                        HttpDataSource.HttpDataSourceException.TYPE_READ
                    )
                }
                return C.RESULT_END_OF_INPUT
            }

            val nextOffset = streamStartOffset + totalBytesRead
            if (bytesToRead != C.LENGTH_UNSET.toLong() && totalBytesRead >= bytesToRead) {
                return C.RESULT_END_OF_INPUT
            }
            if (knownTotalLength >= 0L && nextOffset >= knownTotalLength) {
                return C.RESULT_END_OF_INPUT
            }
            if (targetEndExclusive != null && nextOffset >= targetEndExclusive!!) {
                return C.RESULT_END_OF_INPUT
            }

            if (!openChunk(spec, nextOffset, isInitialOpen = false)) {
                return C.RESULT_END_OF_INPUT
            }
        }
    }

    private fun buildBaseRequestBuilder(spec: DataSpec): Request.Builder {
        val reqBuilder = Request.Builder()
            .url(spec.uri.toString())
            .header("User-Agent", userAgent)

        defaultRequestProperties.forEach { (k, v) ->
            if (!k.equals("User-Agent", ignoreCase = true) && !k.equals("Range", ignoreCase = true)) {
                reqBuilder.header(k, v)
            }
        }
        spec.httpRequestHeaders.forEach { (k, v) ->
            if (!k.equals("Range", ignoreCase = true)) {
                reqBuilder.header(k, v)
            }
        }
        return reqBuilder
    }

    private fun executeRequest(req: Request, spec: DataSpec, errType: Int): Response {
        var lastEx: IOException? = null
        repeat(2) { attempt ->
            if (Thread.currentThread().isInterrupted) {
                throw HttpDataSource.HttpDataSourceException.createForIOException(
                    InterruptedIOException("Transfer cancelled"),
                    spec,
                    errType
                )
            }
            try {
                return clientProvider().newCall(req).execute()
            } catch (e: IOException) {
                if (isCancellationException(e)) {
                    throw HttpDataSource.HttpDataSourceException.createForIOException(e, spec, errType)
                }
                lastEx = e
                if (attempt == 0) {
                    AppLogger.w(TAG, "Transient network error (${e.javaClass.simpleName}) executing ${req.url.host} pos=${spec.position}; failing over & retrying once: ${e.message}")
                    onTransientFailure?.invoke()
                }
            }
        }
        val finalEx = lastEx ?: IOException("Request failed")
        AppLogger.e(TAG, "HTTP call failed host=${req.url.host} pos=${spec.position}", finalEx)
        throw HttpDataSource.HttpDataSourceException.createForIOException(finalEx, spec, errType)
    }

    private fun isCancellationException(e: Throwable): Boolean {
        if (Thread.currentThread().isInterrupted) return true
        return e is InterruptedIOException && e !is SocketTimeoutException
    }

    private fun throwInvalidResponseAndClose(res: Response, spec: DataSpec, rangeDesc: String): Nothing {
        val headers = res.headers.toMultimap()
        val statusCode = res.code
        val statusMsg = res.message
        val host = spec.uri.host.orEmpty()
        val itag = runCatching { spec.uri.getQueryParameter("itag") }.getOrNull().orEmpty()
        val clientParam = runCatching { spec.uri.getQueryParameter("c") }.getOrNull().orEmpty()
        AppLogger.e(
            TAG,
            "HTTP $statusCode ($statusMsg) host=$host c=$clientParam itag=$itag range=$rangeDesc"
        )
        if (statusCode == 403 || statusCode == 410) {
            onForbiddenStatus?.invoke(spec.uri.toString())
        }
        runCatching { res.close() }
        closeChunkQuietly()
        throw HttpDataSource.InvalidResponseCodeException(
            statusCode,
            statusMsg,
            IOException("HTTP $statusCode"),
            headers,
            spec,
            ByteArray(0)
        )
    }

    private fun parseContentRangeTotal(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val slashIdx = header.lastIndexOf('/')
        if (slashIdx < 0 || slashIdx + 1 >= header.length) return null
        return header.substring(slashIdx + 1).trim().toLongOrNull()?.takeIf { it > 0L }
    }

    override fun getUri(): Uri? = response?.request?.url?.toString()?.let(Uri::parse) ?: dataSpec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> =
        response?.headers?.toMultimap() ?: emptyMap()

    override fun close() {
        dataSpec = null
        closeChunkQuietly()
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    private fun closeChunkQuietly() {
        runCatching { byteStream?.close() }
        runCatching { responseBody?.close() }
        runCatching { response?.close() }
        byteStream = null
        responseBody = null
        response = null
    }

    class Factory(
        private val clientProvider: () -> OkHttpClient,
        private val userAgent: String,
        private val defaultRequestProperties: Map<String, String> = emptyMap(),
        private val onTransientFailure: (() -> Unit)? = null,
        private val onForbiddenStatus: ((String) -> Unit)? = null
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            OkHttpStreamDataSource(
                clientProvider = clientProvider,
                userAgent = userAgent,
                defaultRequestProperties = defaultRequestProperties,
                onTransientFailure = onTransientFailure,
                onForbiddenStatus = onForbiddenStatus
            )
    }

    companion object {
        private const val TAG = "OkHttpStreamDataSource"
        const val CHUNK_SIZE_BYTES = 512L * 1024L
    }
}
