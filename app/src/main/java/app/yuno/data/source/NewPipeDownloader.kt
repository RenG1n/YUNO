// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.data.source

import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import java.net.HttpURLConnection
import java.net.URL

/**
 * Small Android-compatible HTTP transport for NewPipe Extractor.
 * All extractor work is dispatched to Dispatchers.IO by YunoVideoSource.
 */
internal class YunoNewPipeDownloader : Downloader() {
    override fun execute(request: Request): Response {
        val connection = URL(request.url()).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 25_000
            connection.instanceFollowRedirects = true
            connection.requestMethod = request.httpMethod()
            connection.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            )
            request.headers().forEach { (name, values) ->
                values.forEach { value -> connection.addRequestProperty(name, value) }
            }

            val body = request.dataToSend()
            if (body != null) {
                connection.doOutput = true
                connection.outputStream.use { it.write(body) }
            }

            val status = connection.responseCode
            val responseStream = if (status >= 400) {
                connection.errorStream
            } else {
                connection.inputStream
            }
            val responseBody = responseStream?.bufferedReader(Charsets.UTF_8)?.use {
                it.readText()
            } ?: ""

            val headers = connection.headerFields
                .filterKeys { it != null }
                .mapKeys { it.key!! }
                .mapValues { entry -> entry.value.filterNotNull() }

            return Response(
                status,
                connection.responseMessage ?: "",
                headers,
                responseBody,
                connection.url.toString()
            )
        } finally {
            connection.disconnect()
        }
    }
}
