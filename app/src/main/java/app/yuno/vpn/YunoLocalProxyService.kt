// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import app.yuno.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Runs Xray as a loopback-only SOCKS service for YUNO's own network clients.
 * Unlike YunoVpnService, this service does not create an Android TUN interface.
 */
class YunoLocalProxyService : Service() {
    private var engineStarted = false
    private var activeConfig: String? = null
    private var networkCallbackRegistered = false
    private var lastNetwork: Network? = null
    private var reconnectRetryAttempt = 0
    private var reconnectAttemptsExhausted = false
    private var activeProfileId: String? = null
    private var activeProfileName: String? = null
    private val fallbackProfiles = mutableListOf<YunoFallbackProfile>()
    private var consecutiveYouTubeFailures = 0
    private var routeFailoverInProgress = false
    private var healthCheckGeneration = 0
    private var healthCheckInFlight = false
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val connectionHistoryStore by lazy { YunoConnectionHistoryStore(this) }
    private val connectivity by lazy { getSystemService(ConnectivityManager::class.java) }
    private val handler = Handler(Looper.getMainLooper())
    private val reconnectRetry = object : Runnable {
        override fun run() {
            val config = activeConfig ?: return
            val network = connectivity.activeNetwork
            if (network != lastNetwork) {
                refreshDefaultNetwork()
                return
            }
            if (engineStarted) {
                updateDefaultNetworkReadiness()
                return
            }
            if (network == null) {
                updateDefaultNetworkReadiness()
                return
            }
            try {
                startLocalProxyEngine(config)
                updateDefaultNetworkReadiness()
            } catch (failure: Exception) {
                stopEngine(force = true)
                publishState(
                    YunoVpnService.STATE_RECONNECTING,
                    failure.message?.take(180)?.ifBlank { null }
                        ?: "Не удалось восстановить локальный прокси. Повторная попытка…"
                )
                updateNotification("Повторное подключение…")
                scheduleReconnectRetry()
            }
        }
    }

    private val xrayHealthCheck = object : Runnable {
        override fun run() {
            if (!engineStarted || activeConfig == null || routeFailoverInProgress) return
            if (!youtubeHealthCheckEnabled() || !isDefaultNetworkValidated(connectivity.activeNetwork)) {
                scheduleNextHealthCheck()
                return
            }
            if (healthCheckInFlight) {
                scheduleNextHealthCheck()
                return
            }
            if (!YunoXrayRuntime.isRunning()) {
                serviceScope.launch {
                    handleYouTubeRouteFailure("Ядро Xray неожиданно завершило работу.")
                }
                return
            }

            healthCheckInFlight = true
            val generation = healthCheckGeneration
            serviceScope.launch {
                val result = ProxyDiagnostics.checkHttpsThroughLocalSocks(
                    timeoutMs = YunoRouteHealthPolicy.PROBE_TIMEOUT_MS
                )
                if (generation != healthCheckGeneration) return@launch
                healthCheckInFlight = false
                if (!engineStarted || activeConfig == null) return@launch

                consecutiveYouTubeFailures = YunoRouteHealthPolicy.nextConsecutiveFailures(
                    consecutiveYouTubeFailures,
                    result.reachable == true
                )
                if (result.reachable == true) {
                    updateNotification("YouTube доступен · ${activeProfileName ?: "Xray"}")
                    scheduleNextHealthCheck()
                    return@launch
                }

                updateNotification(
                    "YouTube не ответил (${consecutiveYouTubeFailures}/${YunoRouteHealthPolicy.FAILURES_BEFORE_FAILOVER})"
                )
                if (YunoRouteHealthPolicy.shouldFailover(consecutiveYouTubeFailures)) {
                    handleYouTubeRouteFailure(result.message)
                } else {
                    scheduleNextHealthCheck()
                }
            }
        }
    }

    private fun youtubeHealthCheckEnabled(): Boolean =
        getSharedPreferences("yuno_connection_preferences", MODE_PRIVATE)
            .getBoolean("youtube_health_check", true)

    private fun youtubeHealthCheckIntervalMs(): Long {
        val seconds = getSharedPreferences("yuno_connection_preferences", MODE_PRIVATE)
            .getInt(
                "youtube_health_check_interval_seconds",
                YunoRouteHealthPolicy.DEFAULT_CHECK_INTERVAL_SECONDS
            )
        return YunoRouteHealthPolicy.checkIntervalMillis(seconds)
    }

    private fun scheduleNextHealthCheck() {
        if (
            engineStarted && activeConfig != null &&
            !routeFailoverInProgress && youtubeHealthCheckEnabled()
        ) {
            handler.removeCallbacks(xrayHealthCheck)
            handler.postDelayed(xrayHealthCheck, youtubeHealthCheckIntervalMs())
        }
    }

    private fun refreshHealthCheckSchedule(startId: Int) {
        if (activeConfig == null) {
            stopSelf(startId)
            return
        }
        // Keep the service alive while Xray is temporarily stopped during a
        // physical-network recovery. Scheduling is a no-op until the engine
        // is running again; startXrayHealthCheck() will resume it afterwards.
        stopXrayHealthCheck()
        scheduleNextHealthCheck()
    }

    private suspend fun handleYouTubeRouteFailure(reason: String) {
        if (routeFailoverInProgress || activeConfig == null) return
        routeFailoverInProgress = true
        stopXrayHealthCheck()
        val previousName = activeProfileName ?: "Текущий сервер"
        connectionHistoryStore.record(previousName, false, "Проверка YouTube не прошла: $reason")
        publishState(
            YunoVpnService.STATE_RECONNECTING,
            "YouTube не отвечает через $previousName. Ищу резервный сервер…"
        )

        try {
            if (!automaticReconnectEnabled() || fallbackProfiles.isEmpty()) {
                stopEngine(force = true)
                activeConfig = null
                stopNetworkMonitoring()
                val message = if (!automaticReconnectEnabled()) {
                    "Проверка YouTube не прошла. Автовосстановление выключено; переподключись вручную."
                } else {
                    "YouTube не отвечает, а резервных профилей больше нет. Выбери другой сервер вручную."
                }
                publishState(YunoVpnService.STATE_ERROR, message)
                updateNotification("Нет проверенного маршрута к YouTube")
                return
            }

            while (fallbackProfiles.isNotEmpty() && automaticReconnectEnabled()) {
                val candidate = fallbackProfiles.removeAt(0)
                stopXrayHealthCheck()
                stopEngine(force = true)
                activeConfig = candidate.configJson
                activeProfileId = candidate.profileId
                activeProfileName = candidate.profileName
                publishState(
                    YunoVpnService.STATE_RECONNECTING,
                    "Проверяю резервный сервер: ${candidate.profileName}…"
                )
                updateNotification("Переключение на ${candidate.profileName}…")

                try {
                    startLocalProxyEngine(candidate.configJson)
                    val result = ProxyDiagnostics.checkHttpsThroughLocalSocks(
                        timeoutMs = YunoRouteHealthPolicy.PROBE_TIMEOUT_MS
                    )
                    if (result.reachable == true) {
                        consecutiveYouTubeFailures = 0
                        reconnectRetryAttempt = 0
                        reconnectAttemptsExhausted = false
                        connectionHistoryStore.record(
                            candidate.profileName,
                            true,
                            result.message,
                            result.latencyMs
                        )
                        publishState(YunoVpnService.STATE_CONNECTED)
                        updateNotification("YouTube доступен · ${candidate.profileName}")
                        return
                    }
                    connectionHistoryStore.record(
                        candidate.profileName,
                        false,
                        result.message,
                        result.latencyMs
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    connectionHistoryStore.record(
                        candidate.profileName,
                        false,
                        failure.message?.take(180) ?: "Не удалось запустить резервный профиль."
                    )
                }
            }

            stopXrayHealthCheck()
            stopEngine(force = true)
            activeConfig = null
            val message = "Не удалось восстановить доступ к YouTube: все резервные профили не прошли проверку."
            publishState(YunoVpnService.STATE_ERROR, message)
            updateNotification("Не найден рабочий сервер YouTube")
        } finally {
            routeFailoverInProgress = false
            if (engineStarted && activeConfig != null) {
                if (connectivity.activeNetwork != lastNetwork) {
                    handler.post { refreshDefaultNetwork() }
                } else {
                    scheduleNextHealthCheck()
                }
            }
        }
    }

    private fun automaticReconnectEnabled(): Boolean =
        getSharedPreferences("yuno_connection_preferences", MODE_PRIVATE)
            .getBoolean("auto_reconnect", true)

    private fun scheduleReconnectRetry() {
        handler.removeCallbacks(reconnectRetry)
        if (!automaticReconnectEnabled() || reconnectAttemptsExhausted) return

        val configuredAttempts = getSharedPreferences("yuno_connection_preferences", MODE_PRIVATE)
            .getInt("max_reconnect_attempts", YunoReconnectPolicy.DEFAULT_MAX_ATTEMPTS)
        val maximumAttempts = YunoReconnectPolicy.maxAttempts(configuredAttempts)
        if (!YunoReconnectPolicy.canRetry(reconnectRetryAttempt, maximumAttempts)) {
            reconnectAttemptsExhausted = true
            stopEngine(force = true)
            val reason = "Не удалось восстановить соединение после $maximumAttempts попыток. Нажми «Подключить», чтобы попробовать снова."
            publishState(YunoVpnService.STATE_ERROR, reason)
            updateNotification("Не удалось восстановить соединение")
            return
        }

        val delay = YunoReconnectPolicy.retryDelayMillis(reconnectRetryAttempt)
        reconnectRetryAttempt += 1
        handler.postDelayed(reconnectRetry, delay)
    }

    private fun startXrayHealthCheck() {
        stopXrayHealthCheck()
        consecutiveYouTubeFailures = 0
        scheduleNextHealthCheck()
    }

    private fun stopXrayHealthCheck() {
        healthCheckGeneration += 1
        healthCheckInFlight = false
        handler.removeCallbacks(xrayHealthCheck)
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            handler.post { refreshDefaultNetwork() }
        }

        override fun onLost(network: Network) {
            handler.post { refreshDefaultNetwork() }
        }

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            handler.post { refreshDefaultNetwork() }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startProxy(
                intent.getStringExtra(EXTRA_CONFIG_JSON),
                intent.getIntExtra(EXTRA_LOCAL_PROXY_PORT, XrayConfigBuilder.LOCAL_PROXY_PORT),
                intent.getStringExtra(EXTRA_PROFILE_ID),
                intent.getStringExtra(EXTRA_PROFILE_NAME),
                intent.getStringExtra(EXTRA_FALLBACK_CONFIGS),
                startId
            )
            ACTION_STOP -> stopProxy()
            ACTION_REFRESH_HEALTH_CHECK -> refreshHealthCheckSchedule(startId)
            else -> stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun startProxy(
        config: String?,
        port: Int,
        profileId: String?,
        profileName: String?,
        fallbackJson: String?,
        startId: Int
    ) {
        try {
            // ACTION_START originates from startForegroundService(); promote
            // immediately, before validating extras or doing any Xray work.
            startAsForeground(notification("Подготовка локального прокси…"))

            if (engineStarted) {
                updateNotification("Локальный маршрут уже активен · трафик не проверен")
                return
            }
            reconnectAttemptsExhausted = false
            activeProfileId = profileId
            activeProfileName = profileName
            fallbackProfiles.clear()
            fallbackProfiles.addAll(
                YunoFallbackProfileCodec.decode(fallbackJson).filterNot { it.profileId == profileId }
            )
            consecutiveYouTubeFailures = 0
            check(!config.isNullOrBlank()) {
                "Не передана конфигурация локального прокси."
            }
            require(port in 1..65535) { "Некорректный локальный SOCKS-порт." }

            handler.removeCallbacks(reconnectRetry)
            reconnectRetryAttempt = 0
            publishState(YunoVpnService.STATE_CONNECTING)
            check(YunoProxyRouting.installProcessProxySelector()) {
                "Не удалось включить маршрутизацию HTTP-запросов внутри YUNO."
            }

            // Activate the fail-closed selector first: requests during startup
            // fail against localhost until Xray opens the SOCKS port; they never
            // escape through the device's direct Internet connection.
            YunoProxyRouting.activateLocalProxy(port, notifyClients = false)
            activeConfig = config
            YunoXrayRuntime.startLocalProxy(config)
            engineStarted = true
            // Restart Media3 only after the SOCKS listener is actually ready.
            YunoProxyRouting.refreshActiveRoute()
            startXrayHealthCheck()
            lastNetwork = connectivity.activeNetwork
            startNetworkMonitoring()
            updateDefaultNetworkReadiness()
        } catch (failure: Exception) {
            stopXrayHealthCheck()
            stopNetworkMonitoring()
            activeConfig = null
            lastNetwork = null
            // If the selector was activated before Xray failed, leave it pointed
            // at loopback. Only an explicit user disconnect restores direct routing.
            // startLocalProxy() may fail after partially starting native Xray,
            // before engineStarted can be set. Always attempt native cleanup.
            stopEngine(force = true)
            val reason = failure.message?.take(180)?.ifBlank { null }
                ?: "Не удалось запустить локальный прокси YUNO."
            publishState(YunoVpnService.STATE_ERROR, reason)
            stopForeground(true)
            stopSelf(startId)
        }
    }

    private fun stopProxy() {
        handler.removeCallbacks(reconnectRetry)
        reconnectRetryAttempt = 0
        reconnectAttemptsExhausted = false
        stopXrayHealthCheck()
        stopNetworkMonitoring()
        activeConfig = null
        activeProfileId = null
        activeProfileName = null
        fallbackProfiles.clear()
        consecutiveYouTubeFailures = 0
        lastNetwork = null

        if (!engineStarted) {
            // Clear stale CONNECTED/CONNECTING state after process recreation too.
            val currentState = getSharedPreferences(
                YunoVpnService.STATE_PREFS,
                MODE_PRIVATE
            ).getString(YunoVpnService.KEY_STATE, YunoVpnService.STATE_DISCONNECTED)
            YunoProxyRouting.deactivateLocalProxy()
            val savedProfileId = getSharedPreferences(YunoVpnService.STATE_PREFS, MODE_PRIVATE)
                .getString(KEY_ACTIVE_PROFILE_ID, null)
            if (currentState != YunoVpnService.STATE_DISCONNECTED || savedProfileId != null) {
                publishState(YunoVpnService.STATE_DISCONNECTED)
            }
            stopForeground(true)
            stopSelf()
            return
        }

        publishState(YunoVpnService.STATE_DISCONNECTING)
        YunoProxyRouting.deactivateLocalProxy()
        stopEngine()
        stopForeground(true)
        publishState(YunoVpnService.STATE_DISCONNECTED)
        stopSelf()
    }

    private fun startNetworkMonitoring() {
        if (networkCallbackRegistered) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            connectivity.registerDefaultNetworkCallback(networkCallback)
        } else {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivity.registerNetworkCallback(request, networkCallback)
        }
        networkCallbackRegistered = true
    }

    private fun stopNetworkMonitoring() {
        if (!networkCallbackRegistered) return
        runCatching { connectivity.unregisterNetworkCallback(networkCallback) }
        networkCallbackRegistered = false
    }

    /**
     * Xray outbound sockets belong to Android's current default network.
     * Restart Xray on Wi-Fi/mobile handover while keeping the local SOCKS
     * selector active, so requests cannot escape through a direct connection.
     */
    private fun refreshDefaultNetwork() {
        if (routeFailoverInProgress) return
        val config = activeConfig ?: return
        if (reconnectAttemptsExhausted) return
        val current = connectivity.activeNetwork
        val networkChanged = current != lastNetwork
        lastNetwork = current

        if (!automaticReconnectEnabled() && (networkChanged || !engineStarted)) {
            handler.removeCallbacks(reconnectRetry)
            stopEngine()
            publishState(
                YunoVpnService.STATE_ERROR,
                "Автовосстановление выключено. Для продолжения подключись вручную."
            )
            updateNotification("Ожидает ручного переподключения")
            return
        }

        if (current == null) {
            stopEngine()
            updateDefaultNetworkReadiness()
            return
        }

        try {
            if (networkChanged || !engineStarted) {
                publishState(YunoVpnService.STATE_RECONNECTING, "Переподключение после смены сети…")
                updateNotification("Перезапуск Xray после смены сети…")
                stopEngine()
                startLocalProxyEngine(config)
            }
            // Capabilities can change without the Network object changing
            // (for example, when a captive portal becomes validated).
            updateDefaultNetworkReadiness()
        } catch (failure: Exception) {
            // A failed native restart can leave partially initialized runtime state.
            stopEngine(force = true)
            val reason = failure.message?.take(180)?.ifBlank { null }
                ?: "Не удалось восстановить локальный прокси после смены сети."
            publishState(YunoVpnService.STATE_RECONNECTING, "$reason Повторная попытка…")
            updateNotification("Повторное подключение…")
            scheduleReconnectRetry()
        }
    }

    private fun startLocalProxyEngine(config: String) {
        handler.removeCallbacks(reconnectRetry)
        YunoXrayRuntime.startLocalProxy(config)
        engineStarted = true
        // Restart Media3 only after the SOCKS listener is actually ready.
        YunoProxyRouting.refreshActiveRoute()
        reconnectRetryAttempt = 0
        reconnectAttemptsExhausted = false
        startXrayHealthCheck()
    }

    private fun isDefaultNetworkValidated(network: Network?): Boolean {
        val capabilities = network?.let(connectivity::getNetworkCapabilities)
        val networkAvailable =
            capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val validated =
            capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        return yunoUnderlayReadiness(networkAvailable, validated) == YunoUnderlayReadiness.READY
    }

    private fun updateDefaultNetworkReadiness() {
        val network = connectivity.activeNetwork
        if (engineStarted && isDefaultNetworkValidated(network)) {
            handler.removeCallbacks(reconnectRetry)
            reconnectRetryAttempt = 0
            publishState(YunoVpnService.STATE_CONNECTED)
            updateNotification("Локальный маршрут активен · трафик не проверен")
            return
        }

        val waitingForNetwork = network == null
        publishState(
            YunoVpnService.STATE_RECONNECTING,
            if (waitingForNetwork) {
                "Ожидание физической сети…"
            } else {
                "Сеть обнаружена, Android ещё не подтвердил доступ в интернет."
            }
        )
        updateNotification(
            if (waitingForNetwork) "Ожидание сети…" else "Ожидание проверки сети…"
        )
        scheduleReconnectRetry()
    }

    private fun stopEngine(force: Boolean = false) {
        if (!engineStarted && !force) return
        runCatching { YunoXrayRuntime.stop() }
        engineStarted = false
    }

    private fun startAsForeground(notification: Notification) {
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
    }

    private fun publishState(state: String, error: String? = null) {
        getSharedPreferences(YunoVpnService.STATE_PREFS, MODE_PRIVATE).edit()
            .putString(YunoVpnService.KEY_STATE, state)
            .putString(YunoVpnService.KEY_ERROR, error)
            .putString(KEY_ACTIVE_PROFILE_ID, activeProfileId)
            .putString(KEY_ACTIVE_PROFILE_NAME, activeProfileName)
            .apply()
        sendBroadcast(
            Intent(YunoVpnService.ACTION_STATE)
                .setPackage(packageName)
                .putExtra(YunoVpnService.EXTRA_STATE, state)
                .putExtra(YunoVpnService.EXTRA_ERROR, error)
                .putExtra(EXTRA_PROFILE_ID, activeProfileId)
                .putExtra(EXTRA_PROFILE_NAME, activeProfileName)
        )
    }

    private fun notification(status: String): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "YUNO local proxy", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 2, Intent(this, YunoLocalProxyService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle("YUNO · только приложение")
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

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        val preserveFailClosedRoute =
            activeConfig != null || engineStarted || YunoProxyRouting.isLocalProxyActive
        handler.removeCallbacks(reconnectRetry)
        stopXrayHealthCheck()
        stopNetworkMonitoring()
        activeConfig = null
        activeProfileId = null
        activeProfileName = null
        fallbackProfiles.clear()
        lastNetwork = null
        stopEngine(force = preserveFailClosedRoute)
        if (preserveFailClosedRoute) {
            // The service disappeared unexpectedly. Keep YUNO HTTP traffic
            // pointed at loopback and require an explicit disconnect to go direct.
            publishState(
                YunoVpnService.STATE_ERROR,
                "Локальный Xray остановлен. Прямой маршрут заблокирован до отключения или переподключения."
            )
        } else {
            YunoProxyRouting.deactivateLocalProxy()
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "app.yuno.localproxy.action.START"
        const val ACTION_STOP = "app.yuno.localproxy.action.STOP"
        const val ACTION_REFRESH_HEALTH_CHECK = "app.yuno.localproxy.action.REFRESH_HEALTH_CHECK"
        const val EXTRA_CONFIG_JSON = "app.yuno.localproxy.extra.CONFIG_JSON"
        const val EXTRA_LOCAL_PROXY_PORT = "app.yuno.localproxy.extra.PORT"
        const val EXTRA_PROFILE_ID = "app.yuno.localproxy.extra.PROFILE_ID"
        const val EXTRA_PROFILE_NAME = "app.yuno.localproxy.extra.PROFILE_NAME"
        const val EXTRA_FALLBACK_CONFIGS = "app.yuno.localproxy.extra.FALLBACK_CONFIGS"
        const val KEY_ACTIVE_PROFILE_ID = "active_profile_id"
        const val KEY_ACTIVE_PROFILE_NAME = "active_profile_name"
        private const val CHANNEL_ID = "yuno_local_proxy"
        private const val NOTIFICATION_ID = 7302
    }
}
