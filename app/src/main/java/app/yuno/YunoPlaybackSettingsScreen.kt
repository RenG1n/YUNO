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
internal fun YunoModSettingsScreen(
    autoPlayNext: Boolean,
    onAutoPlayNextChange: (Boolean) -> Unit,
    stopWhenAppLeaves: Boolean,
    onStopWhenAppLeavesChange: (Boolean) -> Unit,
    keepPlayingWithScreenOff: Boolean,
    onKeepPlayingWithScreenOffChange: (Boolean) -> Unit,
    liquidGlassEnabled: Boolean,
    onLiquidGlassChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Настройки мода", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("Воспроизведение", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        SettingSwitchRow(
            title = "Автовоспроизведение следующего видео",
            description = "После завершения текущего ролика автоматически запускать следующий подходящий ролик в очереди.",
            checked = autoPlayNext,
            onCheckedChange = onAutoPlayNextChange
        )
        SettingSwitchRow(
            title = "Останавливать при выходе",
            description = "Сразу ставить видео на паузу при переходе на главный экран или в другое приложение.",
            checked = stopWhenAppLeaves,
            onCheckedChange = onStopWhenAppLeavesChange
        )
        SettingSwitchRow(
            title = "Воспроизведение при выключенном экране",
            description = "Разрешить продолжать видео после блокировки телефона. Работает независимо от остановки при выходе.",
            checked = keepPlayingWithScreenOff,
            onCheckedChange = onKeepPlayingWithScreenOffChange
        )
        Spacer(Modifier.height(2.dp))
        Text("Внешний вид", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        SettingSwitchRow(
            title = "Liquid Glass",
            description = "Полупрозрачные стеклянные панели, мягкие блики, светящиеся грани и многослойный оптический эффект. Отключите, чтобы вернуть обычную тёмную тему.",
            checked = liquidGlassEnabled,
            onCheckedChange = onLiquidGlassChange
        )
        Text(
            "При выключении или перезагрузке телефона воспроизведение прекращается. Liquid Glass пока использует визуальную имитацию преломления: настоящий захват и искажение фона ещё предстоит реализовать отдельно.",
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
