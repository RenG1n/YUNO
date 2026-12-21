// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 YUNO contributors

package app.yuno.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * YUNO's visual language: deep graphite surfaces, restrained rose highlights,
 * fine edge lighting and soft layered gradients. These are original Compose
 * treatments rather than copied artwork from the reference APK.
 */
object YunoVisual {
    val Background = Color(0xFF0D0D11)
    val Surface = Color(0xFF17171D)
    val SurfaceRaised = Color(0xFF202027)
    val SurfaceHighlight = Color(0xFF2B222A)
    val Accent = Color(0xFFFF557D)
    val AccentDeep = Color(0xFFB92F54)
    val Text = Color(0xFFF4F1F3)
    val Muted = Color(0xFF9B98A2)
    val Hairline = Color(0x1FFFFFFF)

    val pageBrush = Brush.verticalGradient(
        listOf(Color(0xFF111116), Background, Color(0xFF0A0A0D))
    )
    val glassBrush = Brush.linearGradient(
        listOf(Color(0xFF29252D), Color(0xFF1B1A21), Color(0xFF17171D))
    )
    val edgeBrush = Brush.linearGradient(
        listOf(Color(0x38FFFFFF), Color(0x0FFFFFFF), Color(0x08FF557D))
    )
    val accentBrush = Brush.linearGradient(
        listOf(Color(0xFFFF7896), Accent, AccentDeep)
    )
}

fun Modifier.yunoGlass(shape: Shape = RoundedCornerShape(18.dp)): Modifier =
    clip(shape)
        .background(YunoVisual.glassBrush)
        .border(1.dp, YunoVisual.edgeBrush, shape)

@Composable
fun YunoPageSurface(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier.fillMaxSize().background(YunoVisual.pageBrush), content = content)
}
