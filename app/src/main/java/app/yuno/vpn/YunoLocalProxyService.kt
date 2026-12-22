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
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import app.yuno.MainActivity

/**
 * Runs Xray as a loopback-only SOCKS service for YUNO's own network clients.
 * Unlike YunoVpnService, this service does not create an Android TUN interface.
 */
class YunoLocalProxyService : Service() {
    private var engineStarted = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startProxy(
                intent.getStringExtra(EXTRA_CONFIG_JSON),
                intent.getIntExtra(EXTRA_LOCAL_PROXY_PORT, XrayConfigBuilder.LOCAL_PROXY_PORT),
                startId
            )
            ACTION_STOP -> stopProxy()
            else -> stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun startProxy(config: String?, port: Int, startId: Int) {
        if (config.isNullOrBlank()) {
            publishState(YunoVpnService.STATE_ERROR, "Не передана конфигурация локального прокси.")
            stopSelf(startId)
            return
        }
        if (port !in 1..65535) {
            publishState(YunoVpnService.STATE_ERROR, "Некорректный локальный SOCKS-порт.")
            stopSelf(startId)
            return
        }

        if (engineStarted) {
            updateNotification("Локальный маршрут уже активен · трафик не проверен")
            return
        }

        try {
            startAsForeground(notification("Запуск локального прокси…"))
            publishState(YunoVpnService.STATE_CONNECTING)
            check(YunoProxyRouting.installProcessProxySelector()) {
                "Не удалось включить маршрутизацию HTTP-запросов внутри YUNO."
            }

            // Activate the fail-closed selector first: requests during startup
            // fail against localhost until Xray opens the SOCKS port; they never
            // escape through the device's direct Internet connection.
            YunoProxyRouting.activateLocalProxy(port)
            YunoXrayRuntime.startLocalProxy(config)
            engineStarted = true

            updateNotification("Локальный маршрут активен · трафик не проверен")
            publishState(YunoVpnService.STATE_CONNECTED)
        } catch (failure: Exception) {
            YunoProxyRouting.deactivateLocalProxy()
            if (engineStarted) runCatching { YunoXrayRuntime.stop() }
            engineStarted = false
            val reason = failure.message?.take(180)?.ifBlank { null }
                ?: "Не удалось запустить локальный прокси YUNO."
            publishState(YunoVpnService.STATE_ERROR, reason)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
        }
    }

    private fun stopProxy() {
        if (!engineStarted) {
            // Clear stale CONNECTED/CONNECTING state after process recreation too.
            val currentState = getSharedPreferences(
                YunoVpnService.STATE_PREFS,
                MODE_PRIVATE
            ).getString(YunoVpnService.KEY_STATE, YunoVpnService.STATE_DISCONNECTED)
            if (currentState != YunoVpnService.STATE_DISCONNECTED) {
                YunoProxyRouting.deactivateLocalProxy()
                publishState(YunoVpnService.STATE_DISCONNECTED)
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }

        publishState(YunoVpnService.STATE_DISCONNECTING)
        YunoProxyRouting.deactivateLocalProxy()
        runCatching { YunoXrayRuntime.stop() }
        engineStarted = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        publishState(YunoVpnService.STATE_DISCONNECTED)
        stopSelf()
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
            .apply()
        sendBroadcast(
            Intent(YunoVpnService.ACTION_STATE)
                .setPackage(packageName)
                .putExtra(YunoVpnService.EXTRA_STATE, state)
                .putExtra(YunoVpnService.EXTRA_ERROR, error)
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
        if (engineStarted) {
            YunoProxyRouting.deactivateLocalProxy()
            runCatching { YunoXrayRuntime.stop() }
            engineStarted = false
            publishState(YunoVpnService.STATE_DISCONNECTED)
        }
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "app.yuno.localproxy.action.START"
        const val ACTION_STOP = "app.yuno.localproxy.action.STOP"
        const val EXTRA_CONFIG_JSON = "app.yuno.localproxy.extra.CONFIG_JSON"
        const val EXTRA_LOCAL_PROXY_PORT = "app.yuno.localproxy.extra.PORT"
        private const val CHANNEL_ID = "yuno_local_proxy"
        private const val NOTIFICATION_ID = 7302
    }
}
