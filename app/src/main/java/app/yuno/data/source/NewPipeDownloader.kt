// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.data.source

import app.yuno.vpn.YunoHttpClient
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.Locale

/**
 * HTTP transport for NewPipe Extractor backed by YUNO's shared OkHttp client.
 * Routing, call cancellation and connection-pool invalidation are therefore
 * consistent with Coil image loading and Media3 playback.
 */
internal class YunoNewPipeDownloader : Downloader() {
    override fun execute(request: Request): Response {
        val method = request.httpMethod().uppercase(Locale.ROOT)
        val headers = request.headers().orEmpty()
        val contentType = headers.entries
            .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
            ?.value
            ?.lastOrNull()
            ?.toMediaTypeOrNull()
        val data = request.dataToSend()
        val requestBody = when {
            method == "GET" || method == "HEAD" -> null
            data != null -> data.toRequestBody(contentType)
            method in METHODS_REQUIRING_BODY -> ByteArray(0).toRequestBody(contentType)
            else -> null
        }

        val builder = okhttp3.Request.Builder()
            .url(request.url())
            .header("User-Agent", USER_AGENT)
            .method(method, requestBody)

        headers.forEach { (name, values) ->
            builder.removeHeader(name)
            values.forEach { value -> builder.addHeader(name, value) }
        }

        YunoHttpClient.client.newCall(builder.build()).execute().use { response ->
            val responseBody = response.body?.byteStream().useBoundedText(MAX_RESPONSE_BYTES)
            val responseHeaders = response.headers.toMultimap()
            return Response(
                response.code,
                response.message,
                responseHeaders,
                responseBody,
                response.request.url.toString()
            )
        }
    }

    private fun InputStream?.useBoundedText(maxBytes: Int): String {
        if (this == null) return ""
        return use { stream ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                total += count
                if (total > maxBytes) {
                    throw IOException("NewPipe response exceeds the $maxBytes byte safety limit.")
                }
                output.write(buffer, 0, count)
            }
            String(output.toByteArray(), Charsets.UTF_8)
        }
    }

    private companion object {
        const val MAX_RESPONSE_BYTES = 8 * 1024 * 1024
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        val METHODS_REQUIRING_BODY = setOf("POST", "PUT", "PATCH", "PROPPATCH", "REPORT")
    }
}
