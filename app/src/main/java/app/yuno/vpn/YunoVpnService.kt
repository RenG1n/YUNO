// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import app.yuno.MainActivity
import java.lang.reflect.InvocationTargetException

/**
 * Owns Android's TUN interface and the lifetime of the embedded Xray runtime.
 * Runtime state is persisted separately from the UI so the screen never treats
 * a start request as proof that the tunnel is connected.
 */
class YunoVpnService : VpnService() {
    private var tun: ParcelFileDescriptor? = null
    private var engineStarted = false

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
                    // A second start request replaces the previous runtime cleanly.
                    stopEngine()
                    establishTunnel(packages)
                    XrayRuntime.start(config, requireNotNull(tun).fd)
                    engineStarted = true
                    updateNotification("VPN подключён")
                    publishState(STATE_CONNECTED)
                } catch (failure: Exception) {
                    stopEngine()
                    closeTunnel()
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

        // Android excludes the VPN-owning application from its own VPN by design.
        require(allowedPackages.isNotEmpty()) { "Не выбраны приложения для маршрутизации." }
        allowedPackages.distinct().forEach { packageName ->
            require(packageName != this.packageName) {
                "Android не позволяет включить само VPN-приложение в allow-list."
            }
            builder.addAllowedApplication(packageName)
        }
        tun = builder.establish() ?: error("Android не разрешил создать TUN-интерфейс.")
    }

    private fun stopEngine() {
        if (engineStarted) {
            runCatching { XrayRuntime.stop() }
            engineStarted = false
        }
    }

    private fun stopVpn() {
        publishState(STATE_DISCONNECTING)
        stopEngine()
        closeTunnel()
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
        stopEngine()
        closeTunnel()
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
        const val STATE_DISCONNECTING = "DISCONNECTING"
        const val STATE_ERROR = "ERROR"
        const val STATE_PREFS = "yuno_vpn_runtime"
        const val KEY_STATE = "state"
        const val KEY_ERROR = "error"
        private const val CHANNEL_ID = "yuno_vpn"
        private const val NOTIFICATION_ID = 7301
    }
}
