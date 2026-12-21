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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.yuno.vpn.ConfigImportResult
import app.yuno.vpn.HappConfigParser
import app.yuno.vpn.ProxyConfig
import app.yuno.vpn.ProxyConfigStore
import app.yuno.vpn.HappSubscriptionImporter
import kotlinx.coroutines.launch

@Composable
fun YunoVpnScreen(
    store: ProxyConfigStore,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    var sourceText by remember { mutableStateOf("") }
    var configs by remember(store) { mutableStateOf(store.all()) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf(false) }
    var selectedForDelete by remember { mutableStateOf<ProxyConfig?>(null) }
    var importing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun applyImport(result: ConfigImportResult) {
        when (result) {
            is ConfigImportResult.Success -> {
                val total = store.saveImported(result.configs)
                configs = store.all()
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

    fun importText() {
        val input = sourceText.trim()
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

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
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
                Text("VPN-ядро ещё не подключено. Конфигурации можно импортировать и хранить, но соединение пока недоступно.", color = YunoVisual.Muted)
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
                            "${config.protocol.name} · ${config.server}:${config.port}",
                            color = YunoVisual.Muted,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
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
                    configs = store.all()
                    selectedForDelete = null
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { selectedForDelete = null }) { Text("Отмена") } }
        )
    }
}
