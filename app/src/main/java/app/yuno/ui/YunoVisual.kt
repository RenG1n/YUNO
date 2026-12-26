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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.skydoves.cloudy.Sky
import com.skydoves.cloudy.cloudy
import com.skydoves.cloudy.liquidGlass

val LocalYunoLiquidGlassEnabled = staticCompositionLocalOf { false }
val LocalYunoSky = staticCompositionLocalOf<Sky?> { null }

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
        listOf(Color(0x442D303B), Color(0x3022232D), Color(0x3D2A2430))
    )
    val glassEdgeBrush = Brush.linearGradient(
        listOf(Color(0xC8FFFFFF), Color(0x35FFFFFF), Color(0x70FF7896), Color(0x28FFFFFF))
    )
    val glassLightBrush = Brush.radialGradient(
        colors = listOf(Color(0x35FFFFFF), Color(0x12FFFFFF), Color.Transparent)
    )
    val accentBrush = Brush.linearGradient(
        listOf(Color(0xFFFF7896), Accent, AccentDeep)
    )
}

@Composable
fun Modifier.yunoGlass(shape: Shape = RoundedCornerShape(18.dp)): Modifier {
    val enabled = LocalYunoLiquidGlassEnabled.current
    val sky = LocalYunoSky.current
    var measuredSize by remember { mutableStateOf(IntSize.Zero) }
    val lensSize = Size(
        measuredSize.width.toFloat().coerceAtLeast(1f),
        measuredSize.height.toFloat().coerceAtLeast(1f)
    )
    val lensCenter = Offset(lensSize.width / 2f, lensSize.height / 2f)

    val base = clip(shape).onSizeChanged { measuredSize = it }
    return if (enabled) {
        base
            .then(
                if (sky != null) {
                    Modifier.cloudy(
                        sky = sky,
                        radius = 14,
                        tint = Color(0x221A1724),
                        shape = shape
                    )
                } else Modifier.background(YunoVisual.glassBrush)
            )
            .liquidGlass(
                lensCenter = lensCenter,
                lensSize = lensSize,
                cornerRadius = 28f,
                refraction = 0.14f,
                curve = 0.18f,
                dispersion = 0.025f,
                saturation = 1.04f,
                contrast = 1.02f,
                tint = Color(0x12DCC8FF),
                edge = 0.28f
            )
            .drawBehind {
                drawRoundRect(
                    brush = YunoVisual.glassLightBrush,
                    size = size,
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(
                        minOf(size.width, size.height) * 0.12f
                    )
                )
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0x28FFFFFF), Color.Transparent, Color(0x18FF7896))
                    ),
                    size = size
                )
            }
            .border(1.dp, YunoVisual.glassEdgeBrush, shape)
    } else {
        base.background(YunoVisual.Surface).border(1.dp, YunoVisual.Hairline, shape)
    }
}

@Composable
fun YunoPageSurface(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier.fillMaxSize().background(YunoVisual.pageBrush), content = content)
}
