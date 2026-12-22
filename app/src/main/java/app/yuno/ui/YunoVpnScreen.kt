// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors
package app.yuno.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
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
import app.yuno.vpn.VpnRoutingMode
import app.yuno.vpn.VpnRoutingStore
import app.yuno.vpn.XrayConfigBuilder
import app.yuno.vpn.YunoVpnService
import app.yuno.vpn.YunoLocalProxyService
import app.yuno.vpn.YunoXrayRuntime
import app.yuno.vpn.YunoNetworkCandidate
import app.yuno.vpn.YunoNetworkSelector
import androidx.core.content.ContextCompat
import app.yuno.vpn.HappSubscriptionImporter
import kotlinx.coroutines.launch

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
    var vaultWarning by remember(store) { mutableStateOf(store.hasUnreadableStoredProfiles()) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf(false) }
    var selectedForDelete by remember { mutableStateOf<ProxyConfig?>(null) }
    var importing by remember { mutableStateOf(false) }
    var selectedConfigId by remember(store) { mutableStateOf<String?>(configs.firstOrNull()?.id) }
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
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: android.content.Context?, intent: Intent?) {
                if (intent?.action == YunoVpnService.ACTION_STATE) {
                    vpnState = intent.getStringExtra(YunoVpnService.EXTRA_STATE)
                        ?: YunoVpnService.STATE_DISCONNECTED
                    vpnError = intent.getStringExtra(YunoVpnService.EXTRA_ERROR)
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
        // Persisted CONNECTED can survive an OS process kill. Reconcile it
        // against the native core before presenting an active VPN state.
        if ((vpnState == YunoVpnService.STATE_CONNECTED ||
                vpnState == YunoVpnService.STATE_RECONNECTING) &&
            !YunoXrayRuntime.isRunning()
        ) {
            val staleMessage = "Процесс Xray не активен. Подключись повторно."
            statePreferences.edit()
                .putString(YunoVpnService.KEY_STATE, YunoVpnService.STATE_DISCONNECTED)
                .putString(YunoVpnService.KEY_ERROR, staleMessage)
                .apply()
            vpnState = YunoVpnService.STATE_DISCONNECTED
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

    fun connectSelected() {
        val config = configs.firstOrNull { it.id == selectedConfigId }
        if (config == null) {
            message = "Сначала выбери сохранённый сервер."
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
                val localConfig = XrayConfigBuilder.buildLocalProxy(config)
                val serviceIntent = Intent(context, YunoLocalProxyService::class.java).apply {
                    action = YunoLocalProxyService.ACTION_START
                    putExtra(YunoLocalProxyService.EXTRA_CONFIG_JSON, localConfig)
                    putExtra(
                        YunoLocalProxyService.EXTRA_LOCAL_PROXY_PORT,
                        XrayConfigBuilder.LOCAL_PROXY_PORT
                    )
                }
                ContextCompat.startForegroundService(context, serviceIntent)
                message = "Запрос на запуск локального маршрута YUNO отправлен."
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
            val connectivity = context.getSystemService(ConnectivityManager::class.java)
            val physicalCandidates = connectivity.allNetworks.mapNotNull { network ->
                val capabilities = connectivity.getNetworkCapabilities(network)
                    ?: return@mapNotNull null
                if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
                    !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                ) return@mapNotNull null
                val interfaceName = connectivity.getLinkProperties(network)?.interfaceName
                    ?.takeIf { it.isNotBlank() && !it.startsWith("tun", ignoreCase = true) }
                    ?: return@mapNotNull null
                YunoNetworkCandidate(
                    network = network,
                    interfaceName = interfaceName,
                    validated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                )
            }
            val physicalInterface = YunoNetworkSelector.select(
                candidates = physicalCandidates,
                currentInterfaceName = null
            )?.interfaceName
                ?: error("Не удалось определить физическую сеть Wi-Fi или мобильной связи.")
            pendingConfigJson = XrayConfigBuilder.build(config, physicalInterface)
            pendingPackages = packages
            val prepareIntent = VpnService.prepare(context)
            if (prepareIntent == null) {
                val serviceIntent = Intent(context, YunoVpnService::class.java).apply {
                    action = YunoVpnService.ACTION_START
                    putExtra(YunoVpnService.EXTRA_CONFIG_JSON, pendingConfigJson)
                    putStringArrayListExtra(YunoVpnService.EXTRA_ALLOWED_PACKAGES, ArrayList(packages))
                }
                ContextCompat.startForegroundService(context, serviceIntent)
                message = "Запрос на подключение отправлен. Ожидаю подтверждение от VPN-сервиса."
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
                Modifier.fillMaxWidth().yunoGlass(RoundedCornerShape(18.dp)).padding(14.dp),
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
                Modifier.fillMaxWidth().yunoGlass(RoundedCornerShape(16.dp)).padding(14.dp),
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
                                    diagnosticMessage = if (vpnActive) {
                                        "Проверяю HTTPS/TLS через Xray до YouTube…"
                                    } else {
                                        "Проверяю доступность TCP-порта…"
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
                                            "${result.message} Задержка: ${result.latencyMs} мс."
                                        } else result.message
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
                            if (diagnosticBusy) "Проверка…"
                            else if (vpnActive) "Проверить маршрут"
                            else "Проверить сервер"
                        )
                    }
                    Text(
                        when {
                            vpnActive && routingMode == VpnRoutingMode.YUNO_ONLY ->
                                "Проверяется TLS-соединение с проверкой сертификата до YouTube через локальный SOCKS5/Xray."
                            vpnActive ->
                                "Для режима выбранных приложений проверка маршрута здесь недоступна."
                            else ->
                                "Проверка TCP-порта сервера напрямую; она не подтверждает работу VPN."
                        },
                        color = YunoVisual.Muted,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = ::connectSelected, enabled = !vpnActive && !vpnBusy && configs.isNotEmpty()) {
                        Text(if (vpnBusy) "Подождите…" else "Подключить")
                    }
                    TextButton(onClick = ::disconnect, enabled = vpnActive || vpnState == YunoVpnService.STATE_ERROR) {
                        Text("Отключить")
                    }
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
                    Modifier.fillMaxWidth().yunoGlass(RoundedCornerShape(13.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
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
                    Modifier.fillMaxWidth().yunoGlass(RoundedCornerShape(15.dp)).padding(12.dp),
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
                    }
                    TextButton(onClick = { selectedConfigId = config.id }) { Text("Выбрать") }
                    IconButton(onClick = { selectedForDelete = config }) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Удалить", tint = YunoVisual.Muted)
                    }
                }
            }
        }
    }

    selectedForDelete?.let { config ->
        AlertDialog(
            onDismissRequest = { selectedForDelete = null },
            title = { Text("Удалить конфигурацию?") },
            text = { Text("«${config.name}» будет удалена из защищённого хранилища.") },
            confirmButton = {
                TextButton(onClick = {
                    store.remove(config.id)
                    if (selectedConfigId == config.id) selectedConfigId = null
                    configs = store.all()
                    selectedForDelete = null
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { selectedForDelete = null }) { Text("Отмена") } }
        )
    }
}
