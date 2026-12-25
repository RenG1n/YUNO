// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.yuno.ui.yunoGlass

@Composable
internal fun YunoPlaybackSettingsScreen(
    stopWhenAppLeaves: Boolean,
    onStopWhenAppLeavesChange: (Boolean) -> Unit,
    keepPlayingWithScreenOff: Boolean,
    onKeepPlayingWithScreenOffChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Настройки", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("Воспроизведение", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        SettingSwitchRow(
            title = "Останавливать при выходе",
            description = "Пауза при нажатии «Домой» или переходе в другое приложение.",
            checked = stopWhenAppLeaves,
            onCheckedChange = onStopWhenAppLeavesChange
        )
        SettingSwitchRow(
            title = "Воспроизведение при выключенном экране",
            description = "Продолжать воспроизведение после блокировки телефона. Эта настройка независима от остановки при выходе из приложения.",
            checked = keepPlayingWithScreenOff,
            onCheckedChange = onKeepPlayingWithScreenOffChange
        )
        Spacer(Modifier.height(2.dp))
        Text(
            "При выключении или перезагрузке телефона воспроизведение прекращается.",
            color = Color(0xFF9B98A2),
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().yunoGlass(RoundedCornerShape(18.dp)).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(description, color = Color(0xFF9B98A2), style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
