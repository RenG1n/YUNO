// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.yuno.vpn.ProxyConfigStore
import app.yuno.vpn.VpnRoutingStore

/**
 * VPN and server management are intentionally unavailable while the feature
 * is being completed. Keep the screen entry point so existing navigation and
 * deep-link routing remain source-compatible, but do not expose import or
 * server-selection controls until the feature is ready.
 */
@Composable
fun YunoVpnScreen(
    store: ProxyConfigStore,
    routingStore: VpnRoutingStore,
    initialImportText: String? = null,
    onInitialImportConsumed: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Filled.Lock,
            contentDescription = null,
            tint = Color(0xFFFF7896)
        )
        Spacer(Modifier.height(16.dp))
        Column(
            modifier = Modifier.yunoGlass().padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "VPN временно недоступен",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Мы пока отключили импорт ссылок, добавление профилей и выбор серверов. Сначала доведём до готовности интерфейс YUNO, настройки и Shorts.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFFB8B4BF),
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Раздел вернётся после завершения разработки VPN.",
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFFFF9BB0),
                textAlign = TextAlign.Center
            )
        }
    }
}
