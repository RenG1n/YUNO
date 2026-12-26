// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Настройки", style = MaterialTheme.typography.headlineSmall)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = YunoVisual.Surface
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("Liquid Glass", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Прозрачные стеклянные панели и блики интерфейса.",
                        style = MaterialTheme.typography.bodySmall,
                        color = YunoVisual.Muted
                    )
                }
                Switch(checked = liquidGlassEnabled, onCheckedChange = onLiquidGlassChanged)
            }
        }
        PlaybackSwitch("Мини-плеер при выходе из просмотра", miniEnabled, onMiniChanged)
        PlaybackSwitch("Следующее видео автоматически", autoNext, onAutoNextChanged)
        PlaybackSwitch("Продолжать при сворачивании и блокировке экрана", background, onBackgroundChanged)
    }
}

@Composable
private fun PlaybackSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().yunoGlass(RoundedCornerShape(18.dp)).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
