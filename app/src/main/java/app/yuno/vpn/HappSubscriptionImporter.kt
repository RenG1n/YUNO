// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * Fetches standard, openly-readable HTTPS subscription bodies.
 * Encrypted happ://crypto and happ://crypt subscriptions require Happ's
 * private subscription decryption flow and are not treated as plain URLs.
 */
object HappSubscriptionImporter {
    suspend fun fetch(urlText: String): ConfigImportResult = withContext(Dispatchers.IO) {
        val uri = runCatching { URI(urlText.trim()) }.getOrNull()
            ?: return@withContext ConfigImportResult.Failure("Некорректная ссылка подписки.")
        if (!uri.scheme.equals("https", ignoreCase = true) || uri.host.isNullOrBlank()) {
            return@withContext ConfigImportResult.Failure("Подписки можно загружать только по HTTPS.")
        }

        var connection: HttpURLConnection? = null
        try {
            connection = URL(urlText.trim()).openConnection() as? HttpURLConnection
                ?: return@withContext ConfigImportResult.Failure("Не удалось открыть ссылку подписки.")
            connection.connectTimeout = 12_000
            connection.readTimeout = 15_000
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", "YUNO-Android/0.1")
            connection.setRequestProperty("Accept", "text/plain, application/json, */*")
            connection.connect()

            val finalUrl = connection.url.toURI()
            if (!finalUrl.scheme.equals("https", ignoreCase = true)) {
                return@withContext ConfigImportResult.Failure("Перенаправление на небезопасный HTTP-адрес запрещено.")
            }
            if (connection.responseCode !in 200..299) {
                return@withContext ConfigImportResult.Failure("Сервер подписки ответил кодом ${connection.responseCode}.")
            }
            val declaredLength = connection.contentLengthLong
            if (declaredLength > MAX_BYTES) {
                return@withContext ConfigImportResult.Failure("Подписка слишком большая (лимит 2 МБ).")
            }
            val body = connection.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_BYTES) {
                        throw IllegalStateException("Подписка превышает лимит 2 МБ.")
                    }
                    output.write(buffer, 0, count)
                }
                output.toString(Charsets.UTF_8.name())
            }
            HappConfigParser.parse(body)
        } catch (exception: Exception) {
            ConfigImportResult.Failure(
                exception.message?.takeIf { it.isNotBlank() } ?: "Не удалось загрузить подписку."
            )
        } finally {
            connection?.disconnect()
        }
    }

    private const val MAX_BYTES = 2 * 1024 * 1024
}
