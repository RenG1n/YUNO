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

/**
 * Owns Android's TUN interface and the lifetime of the embedded Xray runtime.
 * It also follows physical-network changes without routing Xray's own sockets
 * back into the VPN tunnel.
 */
class YunoVpnService : VpnService() {
    private var tun: ParcelFileDescriptor? = null
    private var engineStarted = false
    private var activeConfig: String? = null
    private var networkCallbackRegistered = false
    private var underlyingNetwork: Network? = null

    private val connectivity by lazy { getSystemService(ConnectivityManager::class.java) }
    private val serviceHandler = Handler(Looper.getMainLooper())
    private val xrayHealthCheck = object : Runnable {
        override fun run() {
            if (!engineStarted || activeConfig == null) return
            val running = runCatching { YunoXrayRuntime.isRunning() }.getOrDefault(false)
            if (!running) {
                // The native core can exit independently of the Android service.
                // Do not leave a live TUN and a misleading CONNECTED notification.
                stopNetworkMonitoring()
                stopEngine()
                closeTunnel()
                activeConfig = null
                setUnderlyingNetworks(null)
                updateNotification("Xray остановился")
                publishState(STATE_ERROR, "Ядро Xray неожиданно завершило работу. Подключитесь снова.")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return
            }
            serviceHandler.postDelayed(this, XRAY_HEALTH_CHECK_INTERVAL_MS)
        }
    }

    private fun startXrayHealthCheck() {
        serviceHandler.removeCallbacks(xrayHealthCheck)
        serviceHandler.postDelayed(xrayHealthCheck, XRAY_HEALTH_CHECK_INTERVAL_MS)
    }

    private fun stopXrayHealthCheck() {
        serviceHandler.removeCallbacks(xrayHealthCheck)
    }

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
                    // Capture Android's current default physical network before
                    // establish() creates the VPN network and changes activeNetwork.
                    val preferredPhysicalNetwork = connectivity.activeNetwork
                    val initialUnderlying = findUnderlyingNetwork(preferredPhysicalNetwork)
                    establishTunnel(packages)

                    val underlying = initialUnderlying ?: findUnderlyingNetwork()
                        ?: error("Не найдена активная физическая сеть Wi-Fi или мобильной связи.")
                    underlyingNetwork = underlying
                    setUnderlyingNetworks(arrayOf(underlying))
                    activeConfig = config

                    // Mark as potentially started before calling into Go so a
                    // partially failed startup is also rolled back in catch.
                    engineStarted = true
                    YunoXrayRuntime.startTun(config, requireNotNull(tun).fd)
                    startNetworkMonitoring()
                    startXrayHealthCheck()
                    if (isUnderlyingNetworkValidated(underlying)) {
                        updateNotification("Xray запущен · трафик не проверен")
                        publishState(STATE_CONNECTED)
                    } else {
                        updateNotification("Ожидание проверки физической сети…")
                        publishState(
                            STATE_RECONNECTING,
                            "Сеть обнаружена, Android ещё не подтвердил доступ в интернет."
                        )
                    }
                } catch (failure: Exception) {
                    stopXrayHealthCheck()
                    stopNetworkMonitoring()
                    stopEngine()
                    closeTunnel()
                    activeConfig = null
                    underlyingNetwork = null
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

        YunoDnsServers.all.forEach { address -> builder.addDnsServer(address) }
        builder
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
     * Select a physical Android network for VpnService.setUnderlyingNetworks.
     * Xray does not need its interface name: its sockets are excluded from
     * the per-app VPN allow-list and follow Android's underlay routing.
     */
    private fun findUnderlyingNetwork(preferredNetwork: Network? = underlyingNetwork): Network? {
        val candidates = connectivity.allNetworks.mapNotNull { network ->
            val caps = connectivity.getNetworkCapabilities(network) ?: return@mapNotNull null
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
                !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            ) return@mapNotNull null
            network to caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }
        return YunoNetworkSelector.selectNetwork(candidates, preferredNetwork)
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
     * Keep Android's underlay association current. Xray is not bound to a
     * named interface, so a Wi-Fi/mobile handover does not require restarting
     * the native core or discovering interfaces through net.Interfaces().
     */
    private fun refreshUnderlyingNetwork() {
        if (tun == null || activeConfig == null) return
        val underlying = findUnderlyingNetwork()
        if (underlying == null) {
            underlyingNetwork = null
            // An empty array means no underlay; null would silently select the system default network.
            setUnderlyingNetworks(yunoUnderlyingNetworkList(underlying).toTypedArray())
            publishState(STATE_RECONNECTING, "Ожидание физической сети…")
            updateNotification("Ожидание сети…")
            return
        }
        underlyingNetwork = underlying
        setUnderlyingNetworks(arrayOf(underlying))
        if (!isUnderlyingNetworkValidated(underlying)) {
            publishState(
                STATE_RECONNECTING,
                "Физическая сеть доступна, ожидается подтверждение доступа в интернет."
            )
            updateNotification("Ожидание проверки сети…")
            return
        }
        if (engineStarted) {
            publishState(STATE_CONNECTED)
            updateNotification("Xray запущен · трафик не проверен")
        }
    }

    private fun isUnderlyingNetworkValidated(network: Network): Boolean {
        val capabilities = connectivity.getNetworkCapabilities(network)
        val networkAvailable = capabilities != null &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        val validated =
            capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        return yunoUnderlayReadiness(networkAvailable, validated) == YunoUnderlayReadiness.READY
    }

    private fun stopEngine() {
        if (engineStarted) {
            runCatching { YunoXrayRuntime.stop() }
            engineStarted = false
        }
    }

    private fun stopVpn() {
        publishState(STATE_DISCONNECTING)
        stopXrayHealthCheck()
        stopNetworkMonitoring()
        stopEngine()
        closeTunnel()
        activeConfig = null
        underlyingNetwork = null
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
        stopXrayHealthCheck()
        stopNetworkMonitoring()
        stopEngine()
        closeTunnel()
        activeConfig = null
        underlyingNetwork = null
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

    companion object {
        private const val XRAY_HEALTH_CHECK_INTERVAL_MS = 2_500L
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
