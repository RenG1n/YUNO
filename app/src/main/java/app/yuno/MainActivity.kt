// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val YunoRed = Color(0xFFE53950)
private val YunoPink = Color(0xFFFF557D)
private val Ink = Color(0xFF111114)
private val SurfaceDark = Color(0xFF1B1B20)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { YunoApp() }
    }
}

@Composable
private fun YunoApp() {
    var selected by remember { mutableStateOf("Главная") }
    var query by remember { mutableStateOf("") }
    MaterialTheme(colorScheme = darkColorScheme(
        primary = YunoRed, secondary = YunoPink, background = Ink, surface = SurfaceDark
    )) {
        Scaffold(
            containerColor = Ink,
            bottomBar = {
                NavigationBar(containerColor = SurfaceDark) {
                    val destinations = listOf(
                        Triple("Главная", Icons.Filled.Home, "Главная"),
                        Triple("Shorts", Icons.Filled.PlayArrow, "Shorts"),
                        Triple("Подписки", Icons.Filled.Subscriptions, "Подписки"),
                        Triple("Вы", Icons.Filled.AccountCircle, "Вы")
                    )
                    destinations.forEach { (label, icon, key) ->
                        NavigationBarItem(
                            selected = selected == key,
                            onClick = { selected = key },
                            icon = { Icon(icon, contentDescription = label) },
                            label = { Text(label) }
                        )
                    }
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(34.dp).clip(RoundedCornerShape(11.dp))
                                .background(Brush.linearGradient(listOf(YunoPink, YunoRed))),
                            contentAlignment = Alignment.Center
                        ) { Icon(Icons.Filled.PlayArrow, null, tint = Color.White) }
                        Spacer(Modifier.width(10.dp))
                        Text("YUNO", fontSize = 23.sp, fontWeight = FontWeight.Black, letterSpacing = 1.5.sp)
                    }
                    IconButton(onClick = { selected = "Поиск" }) {
                        Icon(Icons.Filled.Search, "Поиск")
                    }
                }
                when (selected) {
                    "Поиск" -> {
                        OutlinedTextField(
                            value = query, onValueChange = { query = it },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            placeholder = { Text("Поиск видео") }, singleLine = true
                        )
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(if (query.isBlank()) "Найди видео или канал" else "Поиск подключим на следующем этапе", color = Color.LightGray)
                        }
                    }
                    "Подписки" -> EmptyState("Твои подписки появятся здесь")
                    "Вы" -> EmptyState("Профиль, история и настройки")
                    "Shorts" -> EmptyState("Лента Shorts")
                    else -> HomeFeed()
                }
            }
        }
    }
}

@Composable
private fun HomeFeed() {
    val chips = listOf("Все", "Музыка", "Игры", "Трансляции", "Подкасты")
    var active by remember { mutableStateOf("Все") }
    Column {
        androidx.compose.foundation.lazy.LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(chips) { chip ->
                FilterChip(selected = active == chip, onClick = { active = chip }, label = { Text(chip) })
            }
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            items(listOf("Рекомендации для тебя", "Продолжить просмотр", "Популярное сегодня")) { title ->
                Column(Modifier.fillMaxWidth().padding(top = 18.dp)) {
                    Text(title, Modifier.padding(horizontal = 16.dp), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Box(
                        Modifier.fillMaxWidth().padding(16.dp).height(190.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Brush.linearGradient(listOf(Color(0xFF38202A), Color(0xFF17171D)))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.PlayArrow, null, tint = YunoPink, modifier = Modifier.size(54.dp))
                        Text("YUNO", Modifier.align(Alignment.BottomStart).padding(14.dp), color = Color.White.copy(alpha = .7f), fontWeight = FontWeight.Bold)
                    }
                    Text("Подключение источника видео будет следующим этапом", Modifier.padding(horizontal = 16.dp), color = Color.Gray, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun EmptyState(message: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(message, color = Color.LightGray)
    }
}
