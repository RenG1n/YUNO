// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import app.yuno.data.source.YunoNewPipeDownloader
import app.yuno.player.createYunoMediaDataSourceFactory
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.ServerSocket
import java.net.URI
import java.net.URL
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YunoProxyRoutingTest {
    @Test
    fun activeRouteUsesOnlyLoopbackSocksProxy() {
        YunoProxyRouting.activateLocalProxy(10808)
        try {
            val selected = YunoProxyRouting.proxySelector
                .select(URI("https://www.youtube.com/watch?v=test"))

            assertEquals(1, selected.size)
            val proxy = selected.single()
            assertEquals(Proxy.Type.SOCKS, proxy.type())
            val endpoint = proxy.address() as InetSocketAddress
            assertEquals("127.0.0.1", endpoint.hostString)
            assertEquals(10808, endpoint.port)
        } finally {
            YunoProxyRouting.deactivateLocalProxy()
        }
    }

    @Test
    fun activatingLocalProxyCanDeferPlaybackNotificationUntilXrayIsReady() {
        val notifications = java.util.concurrent.atomic.AtomicInteger()
        val listener: () -> Unit = { notifications.incrementAndGet() }
        YunoProxyRouting.addRouteListener(listener)
        try {
            YunoProxyRouting.activateLocalProxy(10808, notifyClients = false)
            assertTrue(YunoProxyRouting.isLocalProxyActive)
            assertEquals(0, notifications.get())

            YunoProxyRouting.refreshActiveRoute()
            assertEquals(1, notifications.get())
        } finally {
            YunoProxyRouting.removeRouteListener(listener)
            YunoProxyRouting.deactivateLocalProxy()
        }
    }

    @Test
    fun localProxyGuardRestoresForPersistedYunoOnlySessions() {
        assertTrue(shouldRestoreLocalProxyGuard(VpnRoutingMode.YUNO_ONLY, YunoVpnService.STATE_CONNECTING))
        assertTrue(shouldRestoreLocalProxyGuard(VpnRoutingMode.YUNO_ONLY, YunoVpnService.STATE_CONNECTED))
        assertTrue(shouldRestoreLocalProxyGuard(VpnRoutingMode.YUNO_ONLY, YunoVpnService.STATE_RECONNECTING))
        assertTrue(shouldRestoreLocalProxyGuard(VpnRoutingMode.YUNO_ONLY, YunoVpnService.STATE_ERROR))
        assertFalse(shouldRestoreLocalProxyGuard(VpnRoutingMode.YUNO_ONLY, YunoVpnService.STATE_DISCONNECTED))
        assertFalse(shouldRestoreLocalProxyGuard(VpnRoutingMode.SELECTED_APPS, YunoVpnService.STATE_CONNECTED))
    }

    @Test
    fun localProxyActiveFlagTracksExplicitRouteState() {
        YunoProxyRouting.deactivateLocalProxy()
        assertFalse(YunoProxyRouting.isLocalProxyActive)

        YunoProxyRouting.activateLocalProxy(10808)
        assertTrue(YunoProxyRouting.isLocalProxyActive)

        YunoProxyRouting.deactivateLocalProxy()
        assertFalse(YunoProxyRouting.isLocalProxyActive)
    }

    @Test
    fun invalidLocalProxyPortIsRejected() {
        val failure = runCatching {
            YunoProxyRouting.activateLocalProxy(65_536)
        }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
    }

    @Test
    fun refreshActiveRouteKeepsSocksProxyAndNotifiesClients() {
        val notifications = java.util.concurrent.atomic.AtomicInteger()
        val listener: () -> Unit = { notifications.incrementAndGet() }
        YunoProxyRouting.addRouteListener(listener)
        try {
            YunoProxyRouting.activateLocalProxy(10808)
            val afterActivation = notifications.get()
            YunoProxyRouting.refreshActiveRoute()

            assertEquals(afterActivation + 1, notifications.get())
            val selected = YunoProxyRouting.proxySelector
                .select(URI("https://www.youtube.com"))
            assertEquals(1, selected.size)
            val endpoint = selected.single().address() as InetSocketAddress
            assertEquals("127.0.0.1", endpoint.hostString)
            assertEquals(10808, endpoint.port)
        } finally {
            YunoProxyRouting.removeRouteListener(listener)
            YunoProxyRouting.deactivateLocalProxy()
        }
    }

    @Test
    fun activeRouteDoesNotOfferDirectFallback() {
        YunoProxyRouting.activateLocalProxy(10808)
        try {
            val selected = YunoProxyRouting.proxySelector
                .select(URI("https://www.youtube.com"))

            assertTrue(selected.none { it == Proxy.NO_PROXY })
            assertEquals(1, selected.size)
            assertEquals(Proxy.Type.SOCKS, selected.single().type())
        } finally {
            YunoProxyRouting.deactivateLocalProxy()
        }
    }

    @Test
    fun okHttpDoesNotReuseAnOldDirectConnectionAfterProxyActivation() {
        val directServer = KeepAliveHttpServer()
        FakeSocks5Server().use { socks ->
            val previousSelector = ProxySelector.getDefault()
            val client = YunoHttpClient.client.newBuilder()
                .dns(object : okhttp3.Dns {
                    override fun lookup(hostname: String): List<InetAddress> =
                        listOf(InetAddress.getByName("127.0.0.1"))
                })
                .build()
            val url = "http://cache.example:${directServer.port}/image.jpg"

            try {
                YunoProxyRouting.deactivateLocalProxy()
                client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    assertEquals(200, response.code)
                    assertEquals("ok", response.body?.string())
                }
                assertEquals(1, directServer.requestCount())

                YunoProxyRouting.activateLocalProxy(socks.port)
                client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    assertEquals(200, response.code)
                    assertEquals("ok", response.body?.string())
                }

                // The next request must reach the active SOCKS endpoint rather
                // than reuse an idle direct socket from the previous route.
                assertEquals("cache.example", socks.requestedHost())
                assertEquals(1, directServer.requestCount())
            } finally {
                YunoProxyRouting.deactivateLocalProxy()
                ProxySelector.setDefault(previousSelector)
                directServer.close()
            }
        }
    }

    @Test
    fun okHttpActuallyConnectsThroughTheLocalSocksProxy() {
        FakeSocks5Server().use { socks ->
            YunoProxyRouting.activateLocalProxy(socks.port)
            try {
                val client = OkHttpClient.Builder()
                    .proxySelector(YunoProxyRouting.proxySelector)
                    .connectTimeout(3, TimeUnit.SECONDS)
                    .readTimeout(3, TimeUnit.SECONDS)
                    .build()

                client.newCall(
                    Request.Builder()
                        .url("http://video.example:8080/manifest.m3u8")
                        .build()
                ).execute().use { response ->
                    assertEquals(200, response.code)
                    assertEquals("ok", response.body?.string())
                }

                assertEquals("video.example", socks.requestedHost())
            } finally {
                YunoProxyRouting.deactivateLocalProxy()
            }
        }
    }

    @Test
    fun newPipeDownloaderUsesTheSharedLocalSocksClient() {
        FakeSocks5Server().use { socks ->
            YunoProxyRouting.activateLocalProxy(socks.port)
            try {
                val request = org.schabi.newpipe.extractor.downloader.Request.newBuilder()
                    .get("http://extractor.example:8080/search")
                    .build()

                YunoNewPipeDownloader().execute(request)
                assertEquals("extractor.example", socks.requestedHost())
            } finally {
                YunoProxyRouting.deactivateLocalProxy()
            }
        }
    }

    @OptIn(UnstableApi::class)
    @Test
    fun media3DataSourceUsesTheSharedLocalSocksClient() {
        FakeSocks5Server().use { socks ->
            YunoProxyRouting.activateLocalProxy(socks.port)
            val dataSource = createYunoMediaDataSourceFactory("YUNO test").createDataSource()
            try {
                val length = dataSource.open(
                    DataSpec(Uri.parse("http://media.example:8080/stream.mp4"))
                )
                assertEquals(2L, length)

                val payload = ByteArray(2)
                assertEquals(2, dataSource.read(payload, 0, payload.size))
                assertEquals("ok", String(payload, Charsets.UTF_8))
                assertEquals("media.example", socks.requestedHost())
            } finally {
                dataSource.close()
                YunoProxyRouting.deactivateLocalProxy()
            }
        }
    }

    @Test
    fun urlConnectionFailsClosedWhenLocalSocksEndpointIsUnavailable() {
        val directTarget = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        directTarget.soTimeout = 750
        val unavailableProxy = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val unavailableProxyPort = unavailableProxy.localPort
        unavailableProxy.close()
        val previousSelector = ProxySelector.getDefault()

        try {
            assertTrue(YunoProxyRouting.installProcessProxySelector())
            YunoProxyRouting.activateLocalProxy(unavailableProxyPort)

            val result = runCatching {
                val connection = URL("http://127.0.0.1:${directTarget.localPort}/")
                    .openConnection() as HttpURLConnection
                connection.connectTimeout = 1_500
                connection.readTimeout = 1_500
                try {
                    connection.responseCode
                } finally {
                    connection.disconnect()
                }
            }

            assertTrue("The unavailable SOCKS endpoint must fail the request.", result.isFailure)
            val directConnection = runCatching { directTarget.accept() }.getOrNull()
            directConnection?.close()
            assertNull("The HTTP request must not bypass SOCKS and connect directly.", directConnection)
        } finally {
            YunoProxyRouting.deactivateLocalProxy()
            ProxySelector.setDefault(previousSelector)
            directTarget.close()
        }
    }

    @Test
    fun urlConnectionActuallyUsesTheInstalledProcessProxySelector() {
        FakeSocks5Server().use { socks ->
            val previousSelector = ProxySelector.getDefault()
            try {
                assertTrue(YunoProxyRouting.installProcessProxySelector())
                YunoProxyRouting.activateLocalProxy(socks.port)

                val connection = URL("http://extractor.example:8080/search")
                    .openConnection() as HttpURLConnection
                connection.connectTimeout = 3_000
                connection.readTimeout = 3_000
                try {
                    assertEquals(200, connection.responseCode)
                    assertEquals("ok", connection.inputStream.bufferedReader().use { it.readText() })
                } finally {
                    connection.disconnect()
                }

                assertEquals("extractor.example", socks.requestedHost())
            } finally {
                YunoProxyRouting.deactivateLocalProxy()
                ProxySelector.setDefault(previousSelector)
            }
        }
    }

    /** HTTP/1.1 server that keeps connections open to expose pool reuse. */
    private class KeepAliveHttpServer : Closeable {
        private val server = ServerSocket(
            0,
            4,
            InetAddress.getByName("127.0.0.1")
        )
        private val requests = java.util.concurrent.atomic.AtomicInteger()
        @Volatile private var activeSocket: java.net.Socket? = null
        private val worker = Thread(::serve, "yuno-test-keepalive-http").apply {
            isDaemon = true
            start()
        }

        val port: Int
            get() = server.localPort

        fun requestCount(): Int = requests.get()

        private fun serve() {
            try {
                while (!server.isClosed) {
                    server.accept().use { socket ->
                        activeSocket = socket
                        socket.soTimeout = 5_000
                        val input = socket.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                        val output = socket.getOutputStream()
                        while (true) {
                            val requestLine = input.readLine() ?: break
                            if (requestLine.isBlank()) continue
                            while (input.readLine()?.isNotEmpty() == true) {
                                // Consume request headers.
                            }
                            requests.incrementAndGet()
                            output.write(
                                (
                                    "HTTP/1.1 200 OK\r\n" +
                                        "Content-Length: 2\r\n" +
                                        "Connection: keep-alive\r\n\r\n" +
                                        "ok"
                                ).toByteArray(Charsets.ISO_8859_1)
                            )
                            output.flush()
                        }
                        activeSocket = null
                    }
                }
            } catch (_: Exception) {
                // close() ends the accept/read loops.
            }
        }

        override fun close() {
            runCatching { activeSocket?.close() }
            runCatching { server.close() }
            worker.join(1_000)
        }
    }

    /**
     * Minimal SOCKS5 endpoint used only by JVM tests. It records the remote
     * hostname requested by the client and returns a small HTTP 200 response.
     */
    private class FakeSocks5Server : Closeable {
        private val server = ServerSocket(
            0,
            1,
            InetAddress.getByName("127.0.0.1")
        )
        private val requestedHostFuture = CompletableFuture<String>()
        private val worker = Thread(::serve, "yuno-test-socks5").apply {
            isDaemon = true
            start()
        }

        val port: Int
            get() = server.localPort

        fun requestedHost(): String = requestedHostFuture.get(5, TimeUnit.SECONDS)

        private fun serve() {
            try {
                server.accept().use { socket ->
                    socket.soTimeout = 5_000
                    val input = DataInputStream(socket.getInputStream())
                    val output = DataOutputStream(socket.getOutputStream())

                    assertEquals(5, input.readUnsignedByte())
                    val methodCount = input.readUnsignedByte()
                    val methods = ByteArray(methodCount)
                    input.readFully(methods)
                    output.write(byteArrayOf(5, 0))
                    output.flush()

                    assertEquals(5, input.readUnsignedByte())
                    assertEquals(1, input.readUnsignedByte()) // CONNECT
                    input.readUnsignedByte() // reserved
                    val addressType = input.readUnsignedByte()
                    val destinationHost = when (addressType) {
                        1 -> InetAddress.getByAddress(readBytes(input, 4)).hostAddress
                        3 -> {
                            val length = input.readUnsignedByte()
                            String(readBytes(input, length), Charsets.UTF_8)
                        }
                        4 -> InetAddress.getByAddress(readBytes(input, 16)).hostAddress
                        else -> error("Unsupported SOCKS5 address type: $addressType")
                    }
                    input.readUnsignedShort() // destination port
                    requestedHostFuture.complete(destinationHost)

                    // SOCKS5 success; bind address 0.0.0.0:0.
                    output.write(byteArrayOf(5, 0, 0, 1, 0, 0, 0, 0, 0, 0))
                    output.flush()

                    var previous = 0
                    var current: Int
                    while (true) {
                        current = input.read()
                        if (current < 0) break
                        if (previous == 13 && current == 10) {
                            // Wait for the blank line separating headers from body.
                            val next = input.read()
                            if (next == 13) {
                                if (input.read() == 10) break
                            } else if (next < 0) {
                                break
                            } else {
                                previous = next
                                continue
                            }
                        }
                        previous = current
                    }

                    output.write(
                        (
                            "HTTP/1.1 200 OK\r\n" +
                                "Content-Length: 2\r\n" +
                                "Connection: close\r\n\r\n" +
                                "ok"
                        ).toByteArray(Charsets.UTF_8)
                    )
                    output.flush()
                }
            } catch (failure: Throwable) {
                requestedHostFuture.completeExceptionally(failure)
            } finally {
                runCatching { server.close() }
            }
        }

        private fun readBytes(input: DataInputStream, length: Int): ByteArray {
            val bytes = ByteArray(length)
            input.readFully(bytes)
            return bytes
        }

        override fun close() {
            runCatching { server.close() }
            worker.join(1_000)
        }
    }
}
