// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import app.yuno.MainActivity
import org.json.JSONObject
import java.lang.reflect.InvocationTargetException

/**
 * Owns Android's TUN interface and the lifetime of the embedded Xray runtime.
 * It also follows physical-network changes without routing Xray's own sockets
 * back into the VPN tunnel.
 */
class YunoVpnService : VpnService() {
    private var tun: ParcelFileDescriptor? = null
    private var engineStarted = false
    private var activeConfig: String? = null
    private var physicalInterfaceName: String? = null
    private var networkCallbackRegistered = false

    private val connectivity by lazy { getSystemService(ConnectivityManager::class.java) }
    private val serviceHandler = Handler(Looper.getMainLooper())

    // Serialize network callbacks with service lifecycle operations. Xray's
    // process-wide runtime must never be stopped and restarted concurrently.
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            serviceHandler.post { refreshUnderlyingNetwork() }
        }

        override fun onLost(network: Network) {
            serviceHandler.post { refreshUnderlyingNetwork() }
        }

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            serviceHandler.post { refreshUnderlyingNetwork() }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopVpn()
            ACTION_START -> {
                val config = intent.getStringExtra(EXTRA_CONFIG_JSON)
                val packages = intent.getStringArrayListExtra(EXTRA_ALLOWED_PACKAGES).orEmpty()
                if (config.isNullOrBlank()) {
                    publishState(STATE_ERROR, "Не передана конфигурация Xray.")
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                startForeground(NOTIFICATION_ID, notification("Подключение VPN…"))
                publishState(STATE_CONNECTING)
                try {
                    stopNetworkMonitoring()
                    stopEngine()
                    closeTunnel()
                    establishTunnel(packages)

                    val underlying = findUnderlyingNetwork()
                        ?: error("Не найдена активная физическая сеть Wi-Fi или мобильной связи.")
                    val initialConfig = withPhysicalInterface(config, underlying.second)
                    setUnderlyingNetworks(arrayOf(underlying.first))
                    activeConfig = initialConfig
                    physicalInterfaceName = underlying.second

                    // Mark as potentially started before calling into Go so a
                    // partially failed startup is also rolled back in catch.
                    engineStarted = true
                    XrayRuntime.start(initialConfig, requireNotNull(tun).fd)
                    startNetworkMonitoring()
                    updateNotification("Xray запущен · трафик не проверен")
                    publishState(STATE_CONNECTED)
                } catch (failure: Exception) {
                    stopNetworkMonitoring()
                    stopEngine()
                    closeTunnel()
                    activeConfig = null
                    physicalInterfaceName = null
                    setUnderlyingNetworks(null)
                    val reason = failure.message
                        ?.take(180)
                        ?.ifBlank { null }
                        ?: "Не удалось запустить VPN или Xray."
                    updateNotification("Ошибка подключения")
                    publishState(STATE_ERROR, reason)
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf(startId)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun establishTunnel(allowedPackages: List<String>) {
        closeTunnel()
        val builder = Builder()
            .setSession("YUNO VPN")
            .setMtu(1500)
            .addAddress("10.77.0.1", 30)
            .addAddress("fd77:77::1", 126)
            .addDnsServer("1.1.1.1")
            .addDnsServer("1.0.0.1")
            .addDnsServer("2606:4700:4700::1111")
            .addRoute("0.0.0.0", 0)
            .addRoute("::", 0)

        require(allowedPackages.isNotEmpty()) { "Не выбраны приложения для маршрутизации." }
        allowedPackages.distinct().forEach { packageName ->
            require(packageName != this.packageName) {
                "Android не позволяет включить само VPN-приложение в allow-list."
            }
            builder.addAllowedApplication(packageName)
        }
        tun = builder.establish() ?: error("Android не разрешил создать TUN-интерфейс.")
    }

    /**
     * Select a validated, non-VPN network. The app's default network may itself
     * be the VPN, so it must not be used as Xray's physical egress interface.
     */
    private fun findUnderlyingNetwork(): Pair<Network, String>? {
        val candidates = connectivity.allNetworks.mapNotNull { network ->
            val caps = connectivity.getNetworkCapabilities(network) ?: return@mapNotNull null
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
                !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            ) return@mapNotNull null
            val iface = connectivity.getLinkProperties(network)?.interfaceName
                ?.takeIf { it.isNotBlank() && !it.startsWith("tun", ignoreCase = true) }
                ?: return@mapNotNull null
            YunoNetworkCandidate(
                network = network,
                interfaceName = iface,
                validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            )
        }
        return YunoNetworkSelector.select(candidates, physicalInterfaceName)
            ?.let { it.network to it.interfaceName }
    }

    private fun startNetworkMonitoring() {
        if (networkCallbackRegistered) return
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        connectivity.registerNetworkCallback(request, networkCallback)
        networkCallbackRegistered = true
    }

    private fun stopNetworkMonitoring() {
        if (!networkCallbackRegistered) return
        runCatching { connectivity.unregisterNetworkCallback(networkCallback) }
        networkCallbackRegistered = false
    }

    /**
     * Rebind Xray when Wi-Fi/mobile connectivity changes. If no physical
     * network exists, stop the engine but retain TUN and wait for recovery.
     */
    private fun refreshUnderlyingNetwork() {
        if (tun == null || activeConfig == null) return
        val underlying = findUnderlyingNetwork()
        if (underlying == null) {
            setUnderlyingNetworks(null)
            stopEngine()
            publishState(STATE_RECONNECTING, "Ожидание физической сети…")
            updateNotification("Ожидание сети…")
            return
        }

        val (network, interfaceName) = underlying
        setUnderlyingNetworks(arrayOf(network))
        if (interfaceName == physicalInterfaceName && engineStarted) {
            if (readPersistedState() == STATE_RECONNECTING) {
                publishState(STATE_CONNECTED)
                updateNotification("Xray запущен · трафик не проверен")
            }
            return
        }

        try {
            publishState(STATE_RECONNECTING, "Переподключение через новую сеть…")
            updateNotification("Восстановление Xray…")
            val updatedConfig = withPhysicalInterface(requireNotNull(activeConfig), interfaceName)
            stopEngine()
            engineStarted = true
            XrayRuntime.start(updatedConfig, requireNotNull(tun).fd)
            activeConfig = updatedConfig
            physicalInterfaceName = interfaceName
            publishState(STATE_CONNECTED)
            updateNotification("Xray запущен · трафик не проверен")
        } catch (failure: Exception) {
            stopEngine()
            val reason = failure.message?.take(180)?.ifBlank { null }
                ?: "Не удалось восстановить VPN после смены сети."
            publishState(STATE_ERROR, reason)
            updateNotification("Ошибка переподключения")
        }
    }

    private fun withPhysicalInterface(config: String, interfaceName: String): String {
        require(interfaceName.isNotBlank() && !interfaceName.startsWith("tun", true)) {
            "Некорректный физический сетевой интерфейс."
        }
        val root = JSONObject(config)
        val inbounds = root.optJSONArray("inbounds")
            ?: error("В конфигурации Xray отсутствует TUN inbound.")
        val tunInbound = (0 until inbounds.length())
            .asSequence()
            .map { inbounds.getJSONObject(it) }
            .firstOrNull { it.optString("tag") == "yuno-tun" }
            ?: error("Не найден YUNO TUN inbound.")
        val settings = tunInbound.optJSONObject("settings")
            ?: JSONObject().also { tunInbound.put("settings", it) }
        settings.put("autoOutboundsInterface", interfaceName)
        return root.toString()
    }

    private fun readPersistedState(): String =
        getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
            .getString(KEY_STATE, STATE_DISCONNECTED) ?: STATE_DISCONNECTED

    private fun stopEngine() {
        if (engineStarted) {
            runCatching { XrayRuntime.stop() }
            engineStarted = false
        }
    }

    private fun stopVpn() {
        publishState(STATE_DISCONNECTING)
        stopNetworkMonitoring()
        stopEngine()
        closeTunnel()
        activeConfig = null
        physicalInterfaceName = null
        setUnderlyingNetworks(null)
        stopForeground(STOP_FOREGROUND_REMOVE)
        publishState(STATE_DISCONNECTED)
        stopSelf()
    }

    private fun closeTunnel() {
        runCatching { tun?.close() }
        tun = null
    }

    private fun publishState(state: String, error: String? = null) {
        getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_STATE, state)
            .putString(KEY_ERROR, error)
            .apply()
        sendBroadcast(
            Intent(ACTION_STATE)
                .setPackage(packageName)
                .putExtra(EXTRA_STATE, state)
                .putExtra(EXTRA_ERROR, error)
        )
    }

    override fun onRevoke() {
        stopVpn()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopNetworkMonitoring()
        stopEngine()
        closeTunnel()
        activeConfig = null
        physicalInterfaceName = null
        setUnderlyingNetworks(null)
        publishState(STATE_DISCONNECTED)
        super.onDestroy()
    }

    private fun notification(status: String): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "YUNO VPN", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, YunoVpnService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle("YUNO VPN")
            .setContentText(status)
            .setContentIntent(openApp)
            .setOngoing(true)
            .addAction(0, "Отключить", stop)
            .build()
    }

    private fun updateNotification(status: String) {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, notification(status))
    }

    private object XrayRuntime {
        private const val BINDING_CLASS = "go.xraybridge.Xraybridge"

        fun start(config: String, tunFd: Int) {
            invoke("start", config, tunFd)
        }

        fun stop() {
            invoke("stop")
        }

        private fun invoke(name: String, vararg args: Any) {
            val binding = Class.forName(BINDING_CLASS)
            val method = binding.methods.firstOrNull {
                it.name == name && it.parameterCount == args.size
            } ?: error("Xray Android binding method '$name' is missing.")
            try {
                method.invoke(null, *args)
            } catch (error: InvocationTargetException) {
                throw (error.targetException ?: error)
            }
        }
    }

    companion object {
        const val ACTION_START = "app.yuno.vpn.action.START"
        const val ACTION_STOP = "app.yuno.vpn.action.STOP"
        const val ACTION_STATE = "app.yuno.vpn.action.STATE"
        const val EXTRA_CONFIG_JSON = "app.yuno.vpn.extra.CONFIG_JSON"
        const val EXTRA_ALLOWED_PACKAGES = "app.yuno.vpn.extra.ALLOWED_PACKAGES"
        const val EXTRA_STATE = "app.yuno.vpn.extra.STATE"
        const val EXTRA_ERROR = "app.yuno.vpn.extra.ERROR"
        const val STATE_DISCONNECTED = "DISCONNECTED"
        const val STATE_CONNECTING = "CONNECTING"
        const val STATE_CONNECTED = "CONNECTED"
        const val STATE_RECONNECTING = "RECONNECTING"
        const val STATE_DISCONNECTING = "DISCONNECTING"
        const val STATE_ERROR = "ERROR"
        const val STATE_PREFS = "yuno_vpn_runtime"
        const val KEY_STATE = "state"
        const val KEY_ERROR = "error"
        private const val CHANNEL_ID = "yuno_vpn"
        private const val NOTIFICATION_ID = 7301
    }
}
