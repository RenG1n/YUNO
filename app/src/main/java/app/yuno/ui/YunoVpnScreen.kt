// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Checkbox
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import android.app.Activity
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.VpnService
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.yuno.vpn.ConfigImportResult
import app.yuno.vpn.HappConfigParser
import app.yuno.vpn.ProxyConfig
import app.yuno.vpn.ProxyConfigStore
import app.yuno.vpn.ProxyDiagnostics
import app.yuno.vpn.isUdpTransportProtocol
import app.yuno.vpn.VpnRoutingMode
import app.yuno.vpn.VpnRoutingStore
import app.yuno.vpn.XrayConfigBuilder
import app.yuno.vpn.YunoVpnService
import app.yuno.vpn.YunoLocalProxyService
import app.yuno.vpn.YunoNeighboringServerSelector
import app.yuno.vpn.YunoReconnectPolicy
import app.yuno.vpn.YunoRouteHealthPolicy
import app.yuno.vpn.YunoServerCountry
import app.yuno.vpn.YunoXrayRuntime
import app.yuno.vpn.YunoFallbackProfile
import app.yuno.vpn.YunoFallbackProfileCodec
import app.yuno.vpn.YunoConnectionAttempt
import app.yuno.vpn.YunoConnectionHistoryStore
import androidx.core.content.ContextCompat
import app.yuno.vpn.HappSubscriptionImporter
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

private data class VpnAppChoice(val packageName: String, val label: String)

@Composable
fun YunoVpnScreen(
    store: ProxyConfigStore,
    routingStore: VpnRoutingStore,
    initialImportText: String? = null,
    onInitialImportConsumed: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var routingMode by remember(routingStore) { mutableStateOf(routingStore.mode()) }
    val connectionPreferences = remember(context) {
        context.getSharedPreferences("yuno_connection_preferences", android.content.Context.MODE_PRIVATE)
    }
    val connectionHistoryStore = remember(context) { YunoConnectionHistoryStore(context) }
    var connectionHistory by remember(connectionHistoryStore) {
        mutableStateOf(connectionHistoryStore.all())
    }
    var originCountry by remember(connectionPreferences) {
        mutableStateOf(
            runCatching {
                YunoServerCountry.valueOf(
                    connectionPreferences.getString("origin_country", YunoServerCountry.GERMANY.name)
                        ?: YunoServerCountry.GERMANY.name
                )
            }.getOrDefault(YunoServerCountry.GERMANY)
        )
    }
    var autoSelectNeighbor by remember(connectionPreferences) {
        mutableStateOf(connectionPreferences.getBoolean("auto_select_neighbor", false))
    }
    var preferredNeighborCountry by remember(connectionPreferences) {
        mutableStateOf(
            connectionPreferences.getString("preferred_neighbor_country", null)
                ?.takeIf { it != "AUTO" }
                ?.let { runCatching { YunoServerCountry.valueOf(it) }.getOrNull() }
        )
    }
    var manualNeighborCountry by remember(connectionPreferences) {
        mutableStateOf(
            connectionPreferences.getString("manual_neighbor_country", null)
                ?.let { runCatching { YunoServerCountry.valueOf(it) }.getOrNull() }
        )
    }
    var manualNeighborMode by remember(connectionPreferences) {
        mutableStateOf(connectionPreferences.getBoolean("manual_neighbor_mode", false))
    }
    var maxReconnectAttempts by remember(connectionPreferences) {
        mutableStateOf(connectionPreferences.getInt("max_reconnect_attempts", YunoReconnectPolicy.DEFAULT_MAX_ATTEMPTS)
            .coerceIn(YunoReconnectPolicy.MIN_ATTEMPTS, YunoReconnectPolicy.MAX_ATTEMPTS))
    }
    var autoReconnect by remember(connectionPreferences) {
        mutableStateOf(connectionPreferences.getBoolean("auto_reconnect", true))
    }
    var youtubeHealthCheck by remember(connectionPreferences) {
        mutableStateOf(connectionPreferences.getBoolean("youtube_health_check", true))
    }
    var autoConnectOnLaunch by remember(connectionPreferences) {
        mutableStateOf(connectionPreferences.getBoolean("auto_connect_on_launch", false))
    }
    var youtubeHealthCheckIntervalSeconds by remember(connectionPreferences) {
        mutableStateOf(
            YunoRouteHealthPolicy.normalizeCheckIntervalSeconds(
                connectionPreferences.getInt(
                    "youtube_health_check_interval_seconds",
                    YunoRouteHealthPolicy.DEFAULT_CHECK_INTERVAL_SECONDS
                )
            )
        )
    }
    var showOriginCountryDialog by remember { mutableStateOf(false) }
    var showPreferredCountryDialog by remember { mutableStateOf(false) }
    var showManualCountryDialog by remember { mutableStateOf(false) }
    var selectedPackages by remember(routingStore) { mutableStateOf(routingStore.selectedPackages()) }
    val installedApps = remember(context) {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        context.packageManager.queryIntentActivities(launcherIntent, 0)
            .mapNotNull { resolve ->
                val info = resolve.activityInfo ?: return@mapNotNull null
                VpnAppChoice(info.packageName, info.loadLabel(context.packageManager).toString())
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }
    var sourceText by remember { mutableStateOf("") }
    var configs by remember(store) { mutableStateOf(store.all()) }
    var countryOverrides by remember(connectionPreferences) {
        mutableStateOf(
            connectionPreferences.all.mapNotNull { (key, value) ->
                if (!key.startsWith("server_country_override_")) return@mapNotNull null
                val country = (value as? String)?.let {
                    runCatching { YunoServerCountry.valueOf(it) }.getOrNull()
                } ?: return@mapNotNull null
                key.removePrefix("server_country_override_").takeIf { it.isNotBlank() }?.let { it to country }
            }.toMap()
        )
    }
    var selectedForCountry by remember { mutableStateOf<ProxyConfig?>(null) }
    var vaultWarning by remember(store) { mutableStateOf(store.hasUnreadableStoredProfiles()) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf(false) }
    var selectedForDelete by remember { mutableStateOf<ProxyConfig?>(null) }
    var importing by remember { mutableStateOf(false) }
    var selectedConfigId by remember(store) {
        val savedId = connectionPreferences.getString("selected_config_id", null)
        mutableStateOf(
            savedId?.takeIf { id -> configs.any { it.id == id } }
                ?: configs.firstOrNull()?.id
        )
    }
    androidx.compose.runtime.LaunchedEffect(selectedConfigId) {
        connectionPreferences.edit().apply {
            if (selectedConfigId.isNullOrBlank()) remove("selected_config_id")
            else putString("selected_config_id", selectedConfigId)
        }.apply()
    }
    var pendingConfigJson by remember { mutableStateOf<String?>(null) }
    var pendingPackages by remember { mutableStateOf<List<String>>(emptyList()) }
    var vpnState by remember(context) {
        mutableStateOf(
            context.getSharedPreferences(YunoVpnService.STATE_PREFS, android.content.Context.MODE_PRIVATE)
                .getString(YunoVpnService.KEY_STATE, YunoVpnService.STATE_DISCONNECTED)
                ?: YunoVpnService.STATE_DISCONNECTED
        )
    }
    var vpnError by remember { mutableStateOf<String?>(null) }
    var diagnosticMessage by remember { mutableStateOf<String?>(null) }
    var diagnosticReachable by remember { mutableStateOf<Boolean?>(null) }
    var diagnosticBusy by remember { mutableStateOf(false) }
    var autoConnectBusy by remember { mutableStateOf(false) }
    var autoConnectCancelRequested by remember { mutableStateOf(false) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: android.content.Context?, intent: Intent?) {
                if (intent?.action == YunoVpnService.ACTION_STATE) {
                    vpnState = intent.getStringExtra(YunoVpnService.EXTRA_STATE)
                        ?: YunoVpnService.STATE_DISCONNECTED
                    vpnError = intent.getStringExtra(YunoVpnService.EXTRA_ERROR)
                    intent.getStringExtra(YunoLocalProxyService.EXTRA_PROFILE_ID)
                        ?.let { selectedConfigId = it }
                    connectionHistory = connectionHistoryStore.all()
                }
            }
        }
        val filter = IntentFilter(YunoVpnService.ACTION_STATE)
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        vpnState = context.getSharedPreferences(
            YunoVpnService.STATE_PREFS, android.content.Context.MODE_PRIVATE
        ).getString(YunoVpnService.KEY_STATE, YunoVpnService.STATE_DISCONNECTED)
            ?: YunoVpnService.STATE_DISCONNECTED
        val statePreferences = context.getSharedPreferences(
            YunoVpnService.STATE_PREFS, android.content.Context.MODE_PRIVATE
        )
        vpnError = statePreferences.getString(YunoVpnService.KEY_ERROR, null)
        statePreferences.getString(YunoLocalProxyService.KEY_ACTIVE_PROFILE_ID, null)
            ?.let { selectedConfigId = it }
        // Persisted CONNECTED can survive an OS process kill. Reconcile it
        // against the native core before presenting an active VPN state.
        if (vpnState in setOf(
                YunoVpnService.STATE_CONNECTING,
                YunoVpnService.STATE_CONNECTED,
                YunoVpnService.STATE_RECONNECTING
            ) && !YunoXrayRuntime.isRunning()
        ) {
            val staleMessage = if (routingStore.mode() == VpnRoutingMode.YUNO_ONLY) {
                "Процесс Xray не активен после перезапуска. Прямой маршрут YUNO заблокирован до отключения или переподключения."
            } else {
                "Состояние Xray не подтверждено после перезапуска. Отключи VPN и подключись снова."
            }
            // Keep this as an error rather than DISCONNECTED so the UI exposes
            // the explicit Disconnect action and never suggests a healthy route.
            statePreferences.edit()
                .putString(YunoVpnService.KEY_STATE, YunoVpnService.STATE_ERROR)
                .putString(YunoVpnService.KEY_ERROR, staleMessage)
                .apply()
            vpnState = YunoVpnService.STATE_ERROR
            vpnError = staleMessage
        }
        onDispose { context.unregisterReceiver(receiver) }
    }
    val vpnBusy = vpnState == YunoVpnService.STATE_CONNECTING ||
        vpnState == YunoVpnService.STATE_RECONNECTING ||
        vpnState == YunoVpnService.STATE_DISCONNECTING
    val vpnActive = vpnState == YunoVpnService.STATE_CONNECTED ||
        vpnState == YunoVpnService.STATE_CONNECTING ||
        vpnState == YunoVpnService.STATE_RECONNECTING
    val scope = rememberCoroutineScope()
    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val json = pendingConfigJson
            if (!json.isNullOrBlank()) {
                val serviceIntent = Intent(context, YunoVpnService::class.java).apply {
                    action = YunoVpnService.ACTION_START
                    putExtra(YunoVpnService.EXTRA_CONFIG_JSON, json)
                    putStringArrayListExtra(
                        YunoVpnService.EXTRA_ALLOWED_PACKAGES,
                        ArrayList(pendingPackages)
                    )
                }
                ContextCompat.startForegroundService(context, serviceIntent)
                message = "Запрос на подключение отправлен. Ожидаю подтверждение от VPN-сервиса."
                error = false
            }
        } else {
            message = "Разрешение Android на VPN не получено."
            error = true
        }
        pendingConfigJson = null
    }

    fun recordConnectionAttempt(
        profileName: String,
        successful: Boolean,
        message: String,
        latencyMs: Long? = null
    ) {
        connectionHistory = connectionHistoryStore.record(
            profileName = profileName,
            successful = successful,
            message = message,
            latencyMs = latencyMs
        )
    }

    suspend fun waitForLocalProxyReady(timeoutMs: Long): String {
        val statePreferences = context.getSharedPreferences(
            YunoVpnService.STATE_PREFS, android.content.Context.MODE_PRIVATE
        )
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            val state = statePreferences.getString(
                YunoVpnService.KEY_STATE, YunoVpnService.STATE_DISCONNECTED
            ) ?: YunoVpnService.STATE_DISCONNECTED
            vpnState = state
            vpnError = statePreferences.getString(YunoVpnService.KEY_ERROR, null)
            if (state == YunoVpnService.STATE_CONNECTED ||
                state == YunoVpnService.STATE_ERROR ||
                state == YunoVpnService.STATE_DISCONNECTED
            ) return state
            delay(250L)
        }
        return "TIMEOUT"
    }

    suspend fun stopLocalProxyCandidate(): Boolean {
        runCatching {
            context.startService(
                Intent(context, YunoLocalProxyService::class.java)
                    .setAction(YunoLocalProxyService.ACTION_STOP)
            )
        }.onFailure { return false }
        val statePreferences = context.getSharedPreferences(
            YunoVpnService.STATE_PREFS, android.content.Context.MODE_PRIVATE
        )
        val deadline = SystemClock.elapsedRealtime() + 5_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            val state = statePreferences.getString(
                YunoVpnService.KEY_STATE, YunoVpnService.STATE_DISCONNECTED
            ) ?: YunoVpnService.STATE_DISCONNECTED
            if (state == YunoVpnService.STATE_DISCONNECTED && !YunoXrayRuntime.isRunning()) {
                vpnState = YunoVpnService.STATE_DISCONNECTED
                vpnError = null
                delay(250L)
                return true
            }
            delay(150L)
        }
        return false
    }

    suspend fun connectAutoNeighborValidated(candidates: List<ProxyConfig>) {
        autoConnectBusy = true
        autoConnectCancelRequested = false
        var lastFailure = "Не удалось запустить ни один профиль."
        try {
            val connectivity = context.getSystemService(ConnectivityManager::class.java)
            val activeNetwork = connectivity.activeNetwork
            val capabilities = activeNetwork?.let(connectivity::getNetworkCapabilities)
            val hasValidatedInternet =
                capabilities?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
                    capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_VPN) &&
                    capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            if (!hasValidatedInternet) {
                message = "Перед автоматическим подбором подключись к физической сети с доступом в интернет."
                error = true
                return
            }

            for ((index, candidate) in candidates.withIndex()) {
                if (autoConnectCancelRequested) {
                    message = "Автоматический подбор остановлен."
                    error = false
                    return
                }
                vpnState = YunoVpnService.STATE_CONNECTING
                message = "Проверяю сервер ${index + 1}/${candidates.size}: ${candidate.name}…"
                error = false
                var candidateFailure = "Профиль не прошёл проверку."
                var candidateLatency: Long? = null
                try {
                    val localConfig = XrayConfigBuilder.buildLocalProxy(candidate)
                    val serviceIntent = Intent(context, YunoLocalProxyService::class.java).apply {
                        action = YunoLocalProxyService.ACTION_START
                        putExtra(YunoLocalProxyService.EXTRA_CONFIG_JSON, localConfig)
                        putExtra(YunoLocalProxyService.EXTRA_PROFILE_ID, candidate.id)
                        putExtra(YunoLocalProxyService.EXTRA_PROFILE_NAME, candidate.name)
                        val fallbacks = candidates.drop(index + 1)
                            .take(YunoFallbackProfileCodec.MAX_PROFILES)
                            .mapNotNull { next ->
                                runCatching {
                                    YunoFallbackProfile(
                                        profileId = next.id,
                                        profileName = next.name,
                                        configJson = XrayConfigBuilder.buildLocalProxy(next)
                                    )
                                }.getOrNull()
                            }
                        putExtra(
                            YunoLocalProxyService.EXTRA_FALLBACK_CONFIGS,
                            YunoFallbackProfileCodec.encode(fallbacks)
                        )
                        putExtra(
                            YunoLocalProxyService.EXTRA_LOCAL_PROXY_PORT,
                            XrayConfigBuilder.LOCAL_PROXY_PORT
                        )
                    }
                    // Clear a previous ERROR/DISCONNECTED value before asking Android
                    // to start this candidate; otherwise the poller could read stale state.
                    context.getSharedPreferences(
                        YunoVpnService.STATE_PREFS, android.content.Context.MODE_PRIVATE
                    ).edit()
                        .putString(YunoVpnService.KEY_STATE, YunoVpnService.STATE_CONNECTING)
                        .remove(YunoVpnService.KEY_ERROR)
                        .apply()
                    vpnState = YunoVpnService.STATE_CONNECTING
                    vpnError = null
                    ContextCompat.startForegroundService(context, serviceIntent)
                    val state = waitForLocalProxyReady(timeoutMs = 20_000L)
                    if (state != YunoVpnService.STATE_CONNECTED) {
                        lastFailure = when (state) {
                            YunoVpnService.STATE_ERROR -> vpnError ?: "Xray не смог запустить профиль."
                            YunoVpnService.STATE_DISCONNECTED -> "Сервис отключился до проверки маршрута."
                            else -> "Не удалось подтвердить готовность сети за 20 секунд."
                        }
                        candidateFailure = lastFailure
                    } else {
                        val result = ProxyDiagnostics.checkHttpsThroughLocalSocks(timeoutMs = 7_000)
                        diagnosticReachable = result.reachable
                        diagnosticMessage = "${result.stage.title}: ${result.message}"
                        if (result.reachable == true) {
                            selectedConfigId = candidate.id
                            vpnState = YunoVpnService.STATE_CONNECTED
                            vpnError = null
                            message = "Выбран сервер: ${candidate.name}. YouTube ответил по HTTPS через Xray. Задержка проверки: ${result.latencyMs ?: "—"} мс. Воспроизведение видео этим тестом не проверяется."
                            error = false
                            recordConnectionAttempt(candidate.name, true, result.message, result.latencyMs)
                            return
                        }
                        lastFailure = result.message
                        candidateFailure = result.message
                    }
                } catch (failure: Exception) {
                    lastFailure = failure.message?.take(180)
                        ?: "Не удалось проверить сервер."
                    candidateFailure = lastFailure
                }

                recordConnectionAttempt(candidate.name, false, candidateFailure, candidateLatency)

                if (autoConnectCancelRequested) {
                    stopLocalProxyCandidate()
                    message = "Автоматический подбор остановлен пользователем."
                    error = false
                    vpnState = YunoVpnService.STATE_DISCONNECTED
                    return
                }

                message = "${candidate.name}: ${lastFailure} Перехожу к следующему профилю…"
                if (!stopLocalProxyCandidate()) {
                    lastFailure = "Не удалось корректно остановить предыдущий профиль. Автоматический подбор остановлен."
                    break
                }
            }

            message = "Рабочий сервер не найден среди ${candidates.size} кандидатов. Последняя ошибка: ${lastFailure}"
            error = true
            diagnosticReachable = false
            vpnState = context.getSharedPreferences(
                YunoVpnService.STATE_PREFS, android.content.Context.MODE_PRIVATE
            ).getString(YunoVpnService.KEY_STATE, YunoVpnService.STATE_DISCONNECTED)
                ?: YunoVpnService.STATE_DISCONNECTED
        } finally {
            autoConnectBusy = false
            autoConnectCancelRequested = false
        }
    }

    fun connectSelected() {
        if (vpnActive || vpnBusy || autoConnectBusy) {
            message = "Сначала отключи текущий маршрут или дождись завершения проверки."
            error = true
            return
        }
        val neighborCandidates = if (autoSelectNeighbor) {
            YunoNeighboringServerSelector.candidates(
                configs, originCountry, preferredNeighborCountry, countryOverrides
            )
        } else if (manualNeighborMode) {
            manualNeighborCountry?.let {
                YunoNeighboringServerSelector.candidatesInCountry(configs, originCountry, it, countryOverrides)
            }.orEmpty()
        } else {
            emptyList()
        }
        if (autoSelectNeighbor || manualNeighborMode) {
            if (neighborCandidates.isEmpty()) {
                message = when {
                    autoSelectNeighbor ->
                        "Не найдено профилей соседних стран для ${originCountry.displayName}."
                    manualNeighborCountry == null ->
                        "Сначала выбери соседнюю страну."
                    else ->
                        "Не найдено профилей в выбранной соседней стране. Импортируй серверы этого региона."
                }
                error = true
                return
            }
            if (routingMode == VpnRoutingMode.YUNO_ONLY) {
                scope.launch { connectAutoNeighborValidated(neighborCandidates) }
                return
            }
            // In selected-app TUN mode, use the best matching imported neighbor.
            // The multi-profile HTTPS probe/failover currently belongs to YUNO_ONLY mode.
        }
        val config = when {
            autoSelectNeighbor || manualNeighborMode -> neighborCandidates.firstOrNull()
            else -> configs.firstOrNull { it.id == selectedConfigId }
        }
        if (config == null) {
            message = when {
                autoSelectNeighbor ->
                    "Не найден сервер в соседних странах для ${originCountry.displayName}. Импортируй подходящий профиль или выбери сервер вручную."
                manualNeighborMode && manualNeighborCountry == null ->
                    "Сначала выбери соседнюю страну."
                manualNeighborMode ->
                    "Не найден сохранённый сервер в стране ${manualNeighborCountry?.displayName}. Импортируй подходящий профиль."
                else -> "Сначала выбери сохранённый сервер."
            }
            error = true
            return
        }
        if (vpnActive || vpnBusy) {
            message = "Сначала отключи текущий маршрут, затем выбери другой режим."
            error = true
            return
        }
        if (routingMode == VpnRoutingMode.YUNO_ONLY) {
            try {
                selectedConfigId = config.id
                val localConfig = XrayConfigBuilder.buildLocalProxy(config)
                val serviceIntent = Intent(context, YunoLocalProxyService::class.java).apply {
                    action = YunoLocalProxyService.ACTION_START
                    putExtra(YunoLocalProxyService.EXTRA_CONFIG_JSON, localConfig)
                    putExtra(YunoLocalProxyService.EXTRA_PROFILE_ID, config.id)
                    putExtra(YunoLocalProxyService.EXTRA_PROFILE_NAME, config.name)
                    putExtra(
                        YunoLocalProxyService.EXTRA_LOCAL_PROXY_PORT,
                        XrayConfigBuilder.LOCAL_PROXY_PORT
                    )
                }
                ContextCompat.startForegroundService(context, serviceIntent)
                message = if (autoSelectNeighbor) {
                    "Автовыбор: ${config.name} · ${originCountry.displayName}. Запрос на запуск маршрута YUNO отправлен."
                } else {
                    "Запрос на запуск локального маршрута YUNO отправлен."
                }
                error = false
            } catch (failure: Exception) {
                message = failure.message ?: "Не удалось подготовить локальный прокси."
                error = true
            }
            return
        }
        val packages = selectedPackages.filter { it != context.packageName }
        if (packages.isEmpty()) {
            message = "Выбери хотя бы одно стороннее приложение для VPN."
            error = true
            return
        }
        try {
            selectedConfigId = config.id
            pendingConfigJson = XrayConfigBuilder.build(config)
            pendingPackages = packages
            val prepareIntent = VpnService.prepare(context)
            if (prepareIntent == null) {
                val serviceIntent = Intent(context, YunoVpnService::class.java).apply {
                    action = YunoVpnService.ACTION_START
                    putExtra(YunoVpnService.EXTRA_CONFIG_JSON, pendingConfigJson)
                    putStringArrayListExtra(YunoVpnService.EXTRA_ALLOWED_PACKAGES, ArrayList(packages))
                }
                ContextCompat.startForegroundService(context, serviceIntent)
                message = when {
                    autoSelectNeighbor && routingMode == VpnRoutingMode.YUNO_ONLY ->
                        "Автовыбор: ${config.name} · ${originCountry.displayName}. Ожидаю подтверждение VPN-сервиса."
                    autoSelectNeighbor ->
                        "Выбран соседний сервер: ${config.name}. Автопроверка и перебор профилей пока доступны только в режиме «Только YUNO». Ожидаю подтверждение VPN-сервиса."
                    manualNeighborMode ->
                        "Выбран сервер соседней страны: ${config.name}. В режиме выбранных приложений автопроверка и перебор профилей недоступны; ожидаю подтверждение VPN-сервиса."
                    else ->
                        "Запрос на подключение отправлен. Ожидаю подтверждение от VPN-сервиса."
                }
                error = false
                pendingConfigJson = null
            } else {
                vpnPermissionLauncher.launch(prepareIntent)
            }
        } catch (failure: Exception) {
            message = failure.message ?: "Не удалось подготовить конфигурацию Xray."
            error = true
            pendingConfigJson = null
        }
    }

    fun disconnect() {
        if (autoConnectBusy) {
            autoConnectCancelRequested = true
            if (routingMode == VpnRoutingMode.YUNO_ONLY) {
                runCatching {
                    context.startService(
                        Intent(context, YunoLocalProxyService::class.java)
                            .setAction(YunoLocalProxyService.ACTION_STOP)
                    )
                }
            }
            message = "Останавливаю автоматический подбор…"
            error = false
            return
        }
        if (routingMode == VpnRoutingMode.YUNO_ONLY) {
            context.startService(
                Intent(context, YunoLocalProxyService::class.java)
                    .setAction(YunoLocalProxyService.ACTION_STOP)
            )
        } else {
            context.startService(
                Intent(context, YunoVpnService::class.java)
                    .setAction(YunoVpnService.ACTION_STOP)
            )
        }
        message = "Команда отключения отправлена."
        error = false
    }

    fun applyImport(result: ConfigImportResult) {
        when (result) {
            is ConfigImportResult.Success -> {
                val total = try {
                    store.saveImported(result.configs)
                } catch (failure: Exception) {
                    vaultWarning = store.hasUnreadableStoredProfiles()
                    message = failure.message ?: "Не удалось безопасно сохранить серверы. Старые данные не изменены."
                    error = true
                    return
                }
                configs = store.all()
                vaultWarning = store.hasUnreadableStoredProfiles()
                selectedConfigId = result.configs.firstOrNull()?.id ?: selectedConfigId
                sourceText = ""
                message = "Импортировано конфигураций: ${result.configs.size}. Всего сохранено: $total."
                error = false
            }
            is ConfigImportResult.Failure -> {
                message = result.message
                error = true
            }
        }
    }

    fun importValue(value: String) {
        val input = value.trim()
        if (input.startsWith("https://", ignoreCase = true)) {
            scope.launch {
                importing = true
                try {
                    applyImport(HappSubscriptionImporter.fetch(input))
                } finally {
                    importing = false
                }
            }
        } else {
            applyImport(HappConfigParser.parse(input))
        }
    }

    fun importText() = importValue(sourceText)

    androidx.compose.runtime.LaunchedEffect(initialImportText) {
        initialImportText?.takeIf { it.isNotBlank() }?.let { sharedText ->
            sourceText = sharedText
            importValue(sharedText)
            onInitialImportConsumed()
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (vaultWarning) {
            item {
                Text(
                    "Не удалось расшифровать сохранённые серверы: ключ Android Keystore недоступен. Старые данные сохранены; импорт не будет их перезаписывать.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Shield, contentDescription = null, tint = YunoVisual.Accent)
                Text(
                    "  YUNO VPN",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Импорт и управление прокси-конфигурациями.",
                color = YunoVisual.Muted
            )
        }
        item {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(YunoVisual.Surface).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Добавить конфигурацию", fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = sourceText,
                    onValueChange = { sourceText = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 7,
                    placeholder = { Text("Вставь ссылку Happ или текст подписки…") },
                    shape = RoundedCornerShape(13.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            sourceText = clipboard.getText()?.text.orEmpty()
                            if (sourceText.isBlank()) {
                                message = "Буфер обмена пуст."
                                error = true
                            }
                        },
                        enabled = true
                    ) {
                        Icon(Icons.Filled.ContentPaste, contentDescription = null)
                        Text(" Вставить")
                    }
                    Button(onClick = ::importText, enabled = sourceText.isNotBlank() && !importing) {
                        Text(if (importing) "Загрузка…" else "Импортировать")
                    }
                    if (importing) CircularProgressIndicator()
                }
                message?.let {
                    Text(
                        it,
                        color = if (error) MaterialTheme.colorScheme.error else YunoVisual.Accent,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
        item {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(YunoVisual.Surface).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text("Состояние VPN", fontWeight = FontWeight.SemiBold)
                val stateLabel = when (vpnState) {
                    YunoVpnService.STATE_CONNECTING -> "Подключение…"
                    YunoVpnService.STATE_CONNECTED -> "Xray запущен · трафик не проверен"
                    YunoVpnService.STATE_RECONNECTING -> "Восстановление соединения…"
                    YunoVpnService.STATE_DISCONNECTING -> "Отключение…"
                    YunoVpnService.STATE_ERROR -> "Ошибка подключения"
                    else -> "Отключено"
                }
                Text(
                    stateLabel,
                    color = if (vpnState == YunoVpnService.STATE_CONNECTED) YunoVisual.Accent
                        else if (vpnState == YunoVpnService.STATE_ERROR) MaterialTheme.colorScheme.error
                        else YunoVisual.Muted
                )
                vpnError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Text("Этот статус подтверждает запуск Xray, но не проверяет доступ в интернет через прокси. Проверка TCP-порта отдельно не подтверждает работу туннеля.", color = YunoVisual.Muted)
                diagnosticMessage?.let {
                    Text(
                        it,
                        color = when (diagnosticReachable) { true -> YunoVisual.Accent; false -> MaterialTheme.colorScheme.error; null -> YunoVisual.Muted },
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        enabled = !diagnosticBusy && selectedConfigId != null &&
                            (!vpnActive || routingMode == VpnRoutingMode.YUNO_ONLY),
                        onClick = {
                            val selected = configs.firstOrNull { it.id == selectedConfigId }
                            if (selected == null) {
                                diagnosticReachable = null
                                diagnosticMessage = "Сначала выбери сервер."
                            } else {
                                scope.launch {
                                    diagnosticBusy = true
                                    diagnosticMessage = when {
                                        vpnActive -> "Проверяю HTTPS и HTTP-ответ YouTube через Xray…"
                                        isUdpTransportProtocol(selected.protocol) ->
                                            "Профиль использует UDP; проверка TCP-порта пропускается…"
                                        else -> "Проверяю доступность TCP-порта…"
                                    }
                                    try {
                                        val result = if (vpnActive && routingMode == VpnRoutingMode.YUNO_ONLY) {
                                            ProxyDiagnostics.checkHttpsThroughLocalSocks()
                                        } else {
                                            ProxyDiagnostics.check(
                                                selected,
                                                context.getSystemService(ConnectivityManager::class.java)
                                            )
                                        }
                                        diagnosticReachable = result.reachable
                                        diagnosticMessage = if (result.reachable == true) {
                                            "${result.stage.title}: ${result.message} Задержка: ${result.latencyMs} мс."
                                        } else "${result.stage.title}: ${result.message}"
                                    } catch (_: Exception) {
                                        diagnosticReachable = null
                                        diagnosticMessage = "Ошибка проверки соединения. Попробуй ещё раз."
                                    } finally {
                                        diagnosticBusy = false
                                    }
                                }
                            }
                        }
                    ) {
                        Text(
                            when {
                                diagnosticBusy -> "Проверка…"
                                vpnActive -> "Проверить маршрут"
                                configs.firstOrNull { it.id == selectedConfigId }?.protocol
                                    ?.let(::isUdpTransportProtocol) == true -> "Как проверить UDP"
                                else -> "Проверить сервер"
                            }
                        )
                    }
                    Text(
                        when {
                            vpnActive && routingMode == VpnRoutingMode.YUNO_ONLY ->
                                "Проверяется TLS-сертификат и HTTP-ответ YouTube через локальный SOCKS5/Xray."
                            vpnActive ->
                                "Для режима выбранных приложений проверка маршрута здесь недоступна."
                            configs.firstOrNull { it.id == selectedConfigId }?.protocol
                                ?.let(::isUdpTransportProtocol) == true ->
                                "Этот профиль использует UDP; TCP-проверка порта не подходит. Подключи профиль и проверь HTTPS/TLS через Xray."
                            else ->
                                "Проверка TCP-порта сервера напрямую; она не подтверждает работу VPN."
                        },
                        color = YunoVisual.Muted,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = ::connectSelected,
                        enabled = !vpnActive && !vpnBusy && !autoConnectBusy && configs.isNotEmpty()
                    ) {
                        Text(
                            when {
                                autoConnectBusy -> "Проверяю серверы…"
                                vpnBusy -> "Подождите…"
                                autoSelectNeighbor -> "Найти рабочий сервер"
                                else -> "Подключить"
                            }
                        )
                    }
                    TextButton(
                        onClick = ::disconnect,
                        enabled = autoConnectBusy || vpnActive || vpnState == YunoVpnService.STATE_ERROR
                    ) {
                        Text(if (autoConnectBusy) "Остановить подбор" else "Отключить")
                    }
                }
            }
        }
        item {
            Column(
                Modifier.fillMaxWidth().yunoGlass(RoundedCornerShape(16.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("История подключений", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    TextButton(
                        onClick = {
                            connectionHistoryStore.clear()
                            connectionHistory = emptyList()
                        },
                        enabled = connectionHistory.isNotEmpty()
                    ) { Text("Очистить") }
                }
                if (connectionHistory.isEmpty()) {
                    Text(
                        "Попытки автоматического и ручного выбора страны появятся здесь.",
                        color = YunoVisual.Muted,
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    connectionHistory.take(8).forEach { attempt ->
                        Row(verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(attempt.profileName, fontWeight = FontWeight.Medium)
                                Text(
                                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                        .format(Date(attempt.timestampMs)) +
                                        (attempt.latencyMs?.let { " · ${it} мс" } ?: ""),
                                    color = YunoVisual.Muted,
                                    style = MaterialTheme.typography.labelSmall
                                )
                                Text(
                                    attempt.message,
                                    color = YunoVisual.Muted,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Text(
                                if (attempt.successful) "Успех" else "Ошибка",
                                color = if (attempt.successful) YunoVisual.Accent
                                    else MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    if (connectionHistory.size > 8) {
                        Text(
                            "Показаны последние 8 из ${connectionHistory.size} записей. Максимум сохраняется 30.",
                            color = YunoVisual.Muted,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }
        item {
            Column(
                Modifier.fillMaxWidth().yunoGlass(RoundedCornerShape(16.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Настройки подключения", fontWeight = FontWeight.SemiBold)
                Text(
                    "Выбери страну, откуда подключается пользователь. YUNO использует её только для определения соседних стран.",
                    color = YunoVisual.Muted,
                    style = MaterialTheme.typography.bodySmall
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Страна пользователя: ${originCountry.displayName}", modifier = Modifier.weight(1f))
                    TextButton(onClick = { showOriginCountryDialog = true }) { Text("Изменить") }
                }
                if (autoSelectNeighbor) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Приоритетная соседняя страна: ${preferredNeighborCountry?.displayName ?: "Автоматически"}",
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { showPreferredCountryDialog = true },
                            enabled = !vpnActive && !vpnBusy
                        ) { Text("Изменить") }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = !autoSelectNeighbor && !manualNeighborMode,
                        enabled = !vpnActive && !vpnBusy,
                        onClick = {
                            autoSelectNeighbor = false
                            manualNeighborMode = false
                            connectionPreferences.edit()
                                .putBoolean("auto_select_neighbor", false)
                                .putBoolean("manual_neighbor_mode", false)
                                .apply()
                        }
                    )
                    Column {
                        Text("Вручную · конкретный сервер")
                        Text(
                            "Использовать профиль, который выбран в списке серверов.",
                            color = YunoVisual.Muted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = manualNeighborMode,
                        enabled = !vpnActive && !vpnBusy,
                        onClick = {
                            autoSelectNeighbor = false
                            manualNeighborMode = true
                            connectionPreferences.edit()
                                .putBoolean("auto_select_neighbor", false)
                                .putBoolean("manual_neighbor_mode", true)
                                .apply()
                        }
                    )
                    Column(Modifier.weight(1f)) {
                        Text("Вручную · соседняя страна")
                        Text(
                            "Самостоятельно выбрать страну, а YUNO возьмёт профиль из неё.",
                            color = YunoVisual.Muted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    TextButton(
                        onClick = { showManualCountryDialog = true },
                        enabled = manualNeighborMode && !vpnActive && !vpnBusy
                    ) { Text(manualNeighborCountry?.displayName ?: "Выбрать") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = autoSelectNeighbor,
                        enabled = !vpnActive && !vpnBusy,
                        onClick = {
                            autoSelectNeighbor = true
                            manualNeighborMode = false
                            connectionPreferences.edit()
                                .putBoolean("auto_select_neighbor", true)
                                .putBoolean("manual_neighbor_mode", false)
                                .apply()
                        }
                    )
                    Column {
                        Text("Автоматический выбор соседней страны")
                        Text(
                            "При нажатии «Подключить» выбрать первый сохранённый профиль из соседних стран по приоритету. Это пока не проверка скорости и не автоматическое переподключение.",
                            color = YunoVisual.Muted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = youtubeHealthCheck,
                        onCheckedChange = { enabled ->
                            youtubeHealthCheck = enabled
                            connectionPreferences.edit().putBoolean("youtube_health_check", enabled).apply()
                            context.startService(
                                Intent(context, YunoLocalProxyService::class.java)
                                    .setAction(YunoLocalProxyService.ACTION_REFRESH_HEALTH_CHECK)
                            )
                        }
                    )
                    Column {
                        Text("Проверять доступность YouTube автоматически")
                        Text(
                            "После двух ошибок подряд YUNO попробует резервные профили. Доступно только для локального режима YUNO-only.",
                            color = YunoVisual.Muted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Text(
                    "Интервал проверки YouTube: $youtubeHealthCheckIntervalSeconds сек.",
                    color = YunoVisual.Muted,
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(
                    value = youtubeHealthCheckIntervalSeconds.toFloat(),
                    onValueChange = { value ->
                        val step = YunoRouteHealthPolicy.CHECK_INTERVAL_STEP_SECONDS
                        val interval = (
                            YunoRouteHealthPolicy.MIN_CHECK_INTERVAL_SECONDS +
                                ((value - YunoRouteHealthPolicy.MIN_CHECK_INTERVAL_SECONDS) / step)
                                    .roundToInt() * step
                            ).coerceIn(
                                YunoRouteHealthPolicy.MIN_CHECK_INTERVAL_SECONDS,
                                YunoRouteHealthPolicy.MAX_CHECK_INTERVAL_SECONDS
                            )
                        youtubeHealthCheckIntervalSeconds = interval
                        connectionPreferences.edit()
                            .putInt("youtube_health_check_interval_seconds", interval)
                            .apply()
                    },
                    onValueChangeFinished = {
                        context.startService(
                            Intent(context, YunoLocalProxyService::class.java)
                                .setAction(YunoLocalProxyService.ACTION_REFRESH_HEALTH_CHECK)
                        )
                    },
                    valueRange = YunoRouteHealthPolicy.MIN_CHECK_INTERVAL_SECONDS.toFloat()..YunoRouteHealthPolicy.MAX_CHECK_INTERVAL_SECONDS.toFloat(),
                    steps = (
                        (YunoRouteHealthPolicy.MAX_CHECK_INTERVAL_SECONDS -
                            YunoRouteHealthPolicy.MIN_CHECK_INTERVAL_SECONDS) /
                            YunoRouteHealthPolicy.CHECK_INTERVAL_STEP_SECONDS
                        ) - 1,
                    enabled = youtubeHealthCheck
                )
                Text(
                    "Можно выбрать от 15 до 120 секунд с шагом 15 секунд. Новое значение применяется сразу после изменения.",
                    color = YunoVisual.Muted,
                    style = MaterialTheme.typography.bodySmall
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = autoConnectOnLaunch,
                        onCheckedChange = { enabled ->
                            autoConnectOnLaunch = enabled
                            connectionPreferences.edit()
                                .putBoolean("auto_connect_on_launch", enabled)
                                .apply()
                        }
                    )
                    Column {
                        Text("Автоподключение при запуске YUNO")
                        Text(
                            "При открытии приложения запустить ранее выбранный сервер. Работает только в режиме «Только YUNO»; соседняя страна и VPN для выбранных приложений автоматически не запускаются.",
                            color = YunoVisual.Muted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = autoReconnect,
                        onCheckedChange = { enabled ->
                            autoReconnect = enabled
                            connectionPreferences.edit().putBoolean("auto_reconnect", enabled).apply()
                        }
                    )
                    Column {
                        Text("Автовосстановление соединения")
                        Text(
                            "Если сеть пропадёт или сменится, YUNO попробует восстановить Xray. Если выключить — потребуется ручное переподключение.",
                            color = YunoVisual.Muted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Text(
                    "Максимум повторных попыток: $maxReconnectAttempts",
                    color = YunoVisual.Muted,
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(
                    value = maxReconnectAttempts.toFloat(),
                    onValueChange = { value ->
                        val attempts = value.toInt().coerceIn(
                            YunoReconnectPolicy.MIN_ATTEMPTS,
                            YunoReconnectPolicy.MAX_ATTEMPTS
                        )
                        maxReconnectAttempts = attempts
                        connectionPreferences.edit().putInt("max_reconnect_attempts", attempts).apply()
                    },
                    valueRange = YunoReconnectPolicy.MIN_ATTEMPTS.toFloat()..YunoReconnectPolicy.MAX_ATTEMPTS.toFloat(),
                    steps = YunoReconnectPolicy.MAX_ATTEMPTS - YunoReconnectPolicy.MIN_ATTEMPTS - 1,
                    enabled = autoReconnect
                )
                val neighborCandidates = when {
                    autoSelectNeighbor ->
                        YunoNeighboringServerSelector.candidates(configs, originCountry, preferredNeighborCountry, countryOverrides)
                    manualNeighborMode && manualNeighborCountry != null ->
                        YunoNeighboringServerSelector.candidatesInCountry(configs, originCountry, manualNeighborCountry!!, countryOverrides)
                    else -> emptyList()
                }
                if (autoSelectNeighbor || manualNeighborMode) {
                    Text(
                        if (neighborCandidates.isEmpty()) {
                            "Профилей в выбранных соседних странах не найдено."
                        } else {
                            "Найдено профилей: ${neighborCandidates.size}. Первый кандидат: ${neighborCandidates.first().name}."
                        },
                        color = YunoVisual.Muted,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
        item {
            Column(
                Modifier.fillMaxWidth().yunoGlass(RoundedCornerShape(16.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Маршрутизация приложений", fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = routingMode == VpnRoutingMode.YUNO_ONLY,
                        enabled = !vpnActive && !vpnBusy && vpnState != YunoVpnService.STATE_ERROR,
                        onClick = {
                            routingMode = VpnRoutingMode.YUNO_ONLY
                            routingStore.setMode(VpnRoutingMode.YUNO_ONLY)
                        }
                    )
                    Column {
                        Text("Только YUNO")
                        Text(
                            "Прокси охватывает поиск, загрузку обложек и воспроизведение видео. Прочие низкоуровневые соединения YUNO не перехватываются; другие приложения не затрагиваются.",
                            color = YunoVisual.Muted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = routingMode == VpnRoutingMode.SELECTED_APPS,
                        enabled = !vpnActive && !vpnBusy && vpnState != YunoVpnService.STATE_ERROR,
                        onClick = {
                            routingMode = VpnRoutingMode.SELECTED_APPS
                            routingStore.setMode(VpnRoutingMode.SELECTED_APPS)
                        }
                    )
                    Column {
                        Text("Выбранные приложения")
                        Text("В VPN попадут только отмеченные приложения.", color = YunoVisual.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (routingMode == VpnRoutingMode.SELECTED_APPS) {
                    Text("Выбрано: " + selectedPackages.size, color = YunoVisual.Accent, style = MaterialTheme.typography.labelMedium)
                    Text(
                        if (selectedPackages.isEmpty()) "Отметь хотя бы одно приложение. Пустой список не означает все приложения."
                        else "Выбранные приложения сохраняются на устройстве.",
                        color = YunoVisual.Muted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
        if (routingMode == VpnRoutingMode.SELECTED_APPS) {
            items(installedApps, key = { "vpn-app:" + it.packageName }) { app ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(YunoVisual.Surface).padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = app.packageName in selectedPackages,
                        onCheckedChange = { checked ->
                            routingStore.setPackageSelected(app.packageName, checked)
                            selectedPackages = routingStore.selectedPackages()
                        }
                    )
                    Column(Modifier.weight(1f)) {
                        Text(app.label, fontWeight = FontWeight.Medium, maxLines = 1)
                        Text(app.packageName, color = YunoVisual.Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }
        }
        item {
            Text("Сохранённые серверы · ${configs.size}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        if (configs.isEmpty()) {
            item {
                Text("Здесь появятся импортированные конфигурации.", color = YunoVisual.Muted)
            }
        } else {
            items(configs, key = { it.id }) { config ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(YunoVisual.Surface).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(config.name, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(
                            if (selectedConfigId == config.id) "Выбран для подключения" else "Нажми «Выбрать»",
                            color = if (selectedConfigId == config.id) YunoVisual.Accent else YunoVisual.Muted,
                            style = MaterialTheme.typography.labelSmall
                        )
                        Text(
                            "${config.protocol.name} · ${config.server}:${config.port}",
                            color = YunoVisual.Muted,
                            style = MaterialTheme.typography.labelSmall
                        )
                        val detectedCountry = countryOverrides[config.id]
                            ?: YunoNeighboringServerSelector.countryOf(config)
                        TextButton(
                            onClick = { selectedForCountry = config },
                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp)
                        ) {
                            Text(
                                "Страна: ${detectedCountry?.displayName ?: "не определена"} · Изменить",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    TextButton(onClick = { selectedConfigId = config.id }) { Text("Выбрать") }
                    IconButton(onClick = { selectedForDelete = config }) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Удалить", tint = YunoVisual.Muted)
                    }
                }
            }
        }
    }

    if (selectedForCountry != null) {
        val config = selectedForCountry!!
        val detectedCountry = countryOverrides[config.id]
            ?: YunoNeighboringServerSelector.countryOf(config)
        AlertDialog(
            onDismissRequest = { selectedForCountry = null },
            title = { Text("Страна сервера") },
            text = {
                Column {
                    Text(
                        "Укажи страну вручную, если YUNO не смог определить её по названию или домену. Это влияет только на подбор соседних серверов.",
                        color = YunoVisual.Muted,
                        style = MaterialTheme.typography.bodySmall
                    )
                    LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                        item {
                            TextButton(
                                onClick = {
                                    countryOverrides = countryOverrides - config.id
                                    connectionPreferences.edit()
                                        .remove("server_country_override_${config.id}").apply()
                                    selectedForCountry = null
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Автоопределение${if (countryOverrides[config.id] == null) " · выбрано" else ""}") }
                        }
                        items(YunoServerCountry.entries.filter { it != YunoServerCountry.RUSSIA }, key = { it.name }) { country ->
                            TextButton(
                                onClick = {
                                    countryOverrides = countryOverrides + (config.id to country)
                                    connectionPreferences.edit()
                                        .putString("server_country_override_${config.id}", country.name).apply()
                                    selectedForCountry = null
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    "${country.displayName}${if (detectedCountry == country) " · выбрано" else ""}",
                                    color = if (countryOverrides[config.id] == country) YunoVisual.Accent
                                        else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedForCountry = null }) { Text("Закрыть") }
            }
        )
    }

    if (showOriginCountryDialog) {
        AlertDialog(
            onDismissRequest = { showOriginCountryDialog = false },
            title = { Text("Страна пользователя") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    items(YunoServerCountry.entries, key = { it.name }) { country ->
                        TextButton(
                            onClick = {
                                originCountry = country
                                val allowedNeighbors = YunoNeighboringServerSelector.availableNeighborCountries(country)
                                if (manualNeighborCountry?.let { it !in allowedNeighbors } == true) {
                                    manualNeighborCountry = null
                                    connectionPreferences.edit().remove("manual_neighbor_country").apply()
                                }
                                if (preferredNeighborCountry?.let { it !in allowedNeighbors } == true) {
                                    preferredNeighborCountry = null
                                    connectionPreferences.edit().putString("preferred_neighbor_country", "AUTO").apply()
                                }
                                connectionPreferences.edit().putString("origin_country", country.name).apply()
                                showOriginCountryDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                country.displayName,
                                color = if (originCountry == country) YunoVisual.Accent
                                    else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showOriginCountryDialog = false }) { Text("Закрыть") }
            }
        )
    }

    if (showManualCountryDialog) {
        val availableCountries = YunoNeighboringServerSelector.availableNeighborCountries(originCountry)
        AlertDialog(
            onDismissRequest = { showManualCountryDialog = false },
            title = { Text("Выбрать соседнюю страну") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    items(availableCountries, key = { it.name }) { country ->
                        TextButton(
                            onClick = {
                                manualNeighborCountry = country
                                connectionPreferences.edit().putString("manual_neighbor_country", country.name).apply()
                                showManualCountryDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                country.displayName,
                                color = if (manualNeighborCountry == country) YunoVisual.Accent
                                    else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showManualCountryDialog = false }) { Text("Закрыть") }
            }
        )
    }

    if (showPreferredCountryDialog) {
        val availableCountries = YunoNeighboringServerSelector.availableNeighborCountries(originCountry)
        AlertDialog(
            onDismissRequest = { showPreferredCountryDialog = false },
            title = { Text("Приоритетная соседняя страна") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    item {
                        TextButton(
                            onClick = {
                                preferredNeighborCountry = null
                                connectionPreferences.edit().putString("preferred_neighbor_country", "AUTO").apply()
                                showPreferredCountryDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Автоматически по приоритету YUNO") }
                    }
                    items(availableCountries, key = { it.name }) { country ->
                        TextButton(
                            onClick = {
                                preferredNeighborCountry = country
                                connectionPreferences.edit().putString("preferred_neighbor_country", country.name).apply()
                                showPreferredCountryDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                country.displayName,
                                color = if (preferredNeighborCountry == country) YunoVisual.Accent
                                    else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPreferredCountryDialog = false }) { Text("Закрыть") }
            }
        )
    }

    selectedForDelete?.let { config ->
        AlertDialog(
            onDismissRequest = { selectedForDelete = null },
            title = { Text("Удалить конфигурацию?") },
            text = { Text("«${config.name}» будет удалена из защищённого хранилища.") },
            confirmButton = {
                TextButton(onClick = {
                    store.remove(config.id)
                    connectionPreferences.edit().remove("server_country_override_${config.id}").apply()
                    countryOverrides = countryOverrides - config.id
                    if (selectedConfigId == config.id) selectedConfigId = null
                    configs = store.all()
                    selectedForDelete = null
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { selectedForDelete = null }) { Text("Отмена") } }
        )
    }
}
