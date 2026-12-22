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
    suspend fun fetch(urlText: String): ConfigImportResult =
        withContext(Dispatchers.IO) { fetchBlocking(urlText) }

    private fun fetchBlocking(urlText: String): ConfigImportResult {
        var currentUri = runCatching { URI(urlText.trim()) }.getOrNull()
            ?: return ConfigImportResult.Failure("Некорректная ссылка подписки.")
        if (!isSafeHttpsUri(currentUri)) {
            return ConfigImportResult.Failure("Подписки можно загружать только по HTTPS.")
        }

        var connection: HttpURLConnection? = null
        try {
            var redirectCount = 0
            while (true) {
                val activeConnection = URL(currentUri.toASCIIString()).openConnection() as? HttpURLConnection
                    ?: return@withContext ConfigImportResult.Failure("Не удалось открыть ссылку подписки.")
                connection = activeConnection
                activeConnection.connectTimeout = 12_000
                activeConnection.readTimeout = 15_000
                // Never let HttpURLConnection follow a downgrade before we can inspect it.
                activeConnection.instanceFollowRedirects = false
                activeConnection.setRequestProperty("User-Agent", "YUNO-Android/0.1")
                activeConnection.setRequestProperty("Accept", "text/plain, application/json, */*")
                val responseCode = activeConnection.responseCode

                if (responseCode in REDIRECT_CODES) {
                    if (redirectCount >= MAX_REDIRECTS) {
                        return@withContext ConfigImportResult.Failure("Слишком много перенаправлений подписки.")
                    }
                    val target = resolveHttpsRedirectTarget(
                        currentUri.toASCIIString(),
                        activeConnection.getHeaderField("Location")
                    ) ?: return@withContext ConfigImportResult.Failure(
                        "Небезопасное или некорректное перенаправление подписки запрещено."
                    )
                    activeConnection.disconnect()
                    connection = null
                    currentUri = URI(target)
                    redirectCount++
                    continue
                }

                if (responseCode !in 200..299) {
                    return@withContext ConfigImportResult.Failure(
                        "Сервер подписки ответил кодом $responseCode."
                    )
                }
                val declaredLength = activeConnection.contentLengthLong
                if (declaredLength > MAX_BYTES) {
                    return@withContext ConfigImportResult.Failure("Подписка слишком большая (лимит 2 МБ).")
                }
                val body = activeConnection.inputStream.use { input ->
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
                return HappConfigParser.parse(body)
            }
            error("Цикл загрузки подписки завершился неожиданно.")
        } catch (exception: Exception) {
            ConfigImportResult.Failure(
                exception.message?.takeIf { it.isNotBlank() } ?: "Не удалось загрузить подписку."
            )
        } finally {
            connection?.disconnect()
        }
    }

    private const val MAX_BYTES = 2 * 1024 * 1024
    private const val MAX_REDIRECTS = 5
    private val REDIRECT_CODES = setOf(
        HttpURLConnection.HTTP_MOVED_PERM,
        HttpURLConnection.HTTP_MOVED_TEMP,
        HttpURLConnection.HTTP_SEE_OTHER,
        307,
        308
    )
}

/**
 * Resolves a redirect without performing a request. Only HTTPS targets with a
 * valid host and no embedded credentials are accepted, including relative URLs.
 */
internal fun resolveHttpsRedirectTarget(currentUrl: String, location: String?): String? {
    if (location.isNullOrBlank()) return null
    return runCatching {
        val current = URI(currentUrl)
        if (!isSafeHttpsUri(current)) return@runCatching null
        val target = current.resolve(location.trim()).normalize()
        if (!isSafeHttpsUri(target)) return@runCatching null
        target.toASCIIString()
    }.getOrNull()
}

private fun isSafeHttpsUri(uri: URI): Boolean =
    uri.scheme.equals("https", ignoreCase = true) &&
        !uri.host.isNullOrBlank() &&
        uri.rawUserInfo == null
