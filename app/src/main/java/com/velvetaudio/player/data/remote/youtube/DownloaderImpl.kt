package com.velvetaudio.player.data.remote.youtube

import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.IOException
import java.util.concurrent.TimeUnit

class DownloaderImpl private constructor(
    private val client: OkHttpClient
) : Downloader() {

    @Throws(IOException::class, ReCaptchaException::class)
    override fun execute(request: Request): Response {
        val url = request.url()
        // NewPipe calls /youtubei/v1/next unconditionally during extraction, which VelvetAudio handles separately.
        if (url.contains("/youtubei/v1/next")) {
            return Response(
                200,
                "OK",
                emptyMap(),
                """{"responseContext":{},"contents":{},"currentVideoEndpoint":{},"trackingParams":""}""",
                url
            )
        }

        val httpMethod = request.httpMethod()
        val headers = request.headers()
        val dataToSend = request.dataToSend()

        val requestBuilder = okhttp3.Request.Builder()
            .url(url)
            .header("User-Agent", DEFAULT_USER_AGENT)

        headers.forEach { (headerName, headerValues) ->
            requestBuilder.removeHeader(headerName)
            headerValues.forEach { value ->
                requestBuilder.addHeader(headerName, value)
            }
        }

        val body = dataToSend?.toRequestBody(null)
        when (httpMethod) {
            "GET", "HEAD" -> requestBuilder.method(httpMethod, null)
            else -> requestBuilder.method(httpMethod, body ?: ByteArray(0).toRequestBody(null))
        }

        client.newCall(requestBuilder.build()).execute().use { res ->
            if (res.code == 429) {
                throw ReCaptchaException("reCaptcha Challenge requested", url)
            }
            val responseBody = res.body?.string().orEmpty()
            return Response(
                res.code,
                res.message,
                res.headers.toMultimap(),
                responseBody,
                res.request.url.toString()
            )
        }
    }

    companion object {
        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:136.0) Gecko/20100101 Firefox/136.0"

        @Volatile
        private var instance: DownloaderImpl? = null

        fun getInstance(client: OkHttpClient = defaultOkHttpClient()): DownloaderImpl {
            return instance ?: synchronized(this) {
                instance ?: DownloaderImpl(client).also { instance = it }
            }
        }

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .connectionPool(okhttp3.ConnectionPool(12, 90, TimeUnit.SECONDS))
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .build()
    }
}
