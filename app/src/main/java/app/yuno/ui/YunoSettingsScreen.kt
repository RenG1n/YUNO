// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun YunoSettingsScreen(
    miniEnabled: Boolean, onMiniChanged: (Boolean) -> Unit,
    background: Boolean, onBackgroundChanged: (Boolean) -> Unit,
    autoNext: Boolean, onAutoNextChanged: (Boolean) -> Unit,
    liquidGlassEnabled: Boolean,
    onLiquidGlassChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Настройки", style = MaterialTheme.typography.headlineSmall)

        Text(
            "Внешний вид",
            style = MaterialTheme.typography.titleMedium,
            color = YunoVisual.Muted
        )
        SettingsSwitchCard(
            title = "Liquid Glass",
            description = "Полупрозрачные панели, размытие фона и стеклянные блики.",
            checked = liquidGlassEnabled,
            onCheckedChange = onLiquidGlassChanged
        )

        Text(
            "Воспроизведение",
            style = MaterialTheme.typography.titleMedium,
            color = YunoVisual.Muted
        )
        SettingsSwitchCard(
            title = "Мини-плеер",
            description = "Оставлять компактное видео при выходе из полноэкранного просмотра.",
            checked = miniEnabled,
            onCheckedChange = onMiniChanged
        )
        SettingsSwitchCard(
            title = "Следующее видео автоматически",
            description = "Запускать следующий ролик после завершения текущего.",
            checked = autoNext,
            onCheckedChange = onAutoNextChanged
        )
        SettingsSwitchCard(
            title = "Фоновое воспроизведение",
            description = "Продолжать воспроизведение при сворачивании приложения и блокировке экрана.",
            checked = background,
            onCheckedChange = onBackgroundChanged
        )
    }
}

@Composable
private fun SettingsSwitchCard(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Box(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .yunoGlass(RoundedCornerShape(18.dp), cornerRadius = 18.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = YunoVisual.Muted
                )
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}
