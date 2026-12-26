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
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** App-wide switch for the optional glass visual mode. */
val LocalYunoLiquidGlassEnabled = staticCompositionLocalOf { false }

/** Original YUNO palette and Glisse-inspired layered glass treatments. */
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

    // Keep the material genuinely translucent: the previous 0xC5/0x9B/0xB5
    // layers were so opaque that the navigation looked like a black card.
    val glassBrush = Brush.linearGradient(
        listOf(Color(0x552D303B), Color(0x3822232D), Color(0x4A2A2430))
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
    return if (enabled) {
        clip(shape)
            .background(YunoVisual.glassBrush)
            .drawBehind {
                // Specular highlights are intentionally subtle so the content
                // behind the material remains visible in dark mode.
                val radius = androidx.compose.ui.geometry.CornerRadius(
                    minOf(size.width, size.height) * 0.12f
                )
                drawRoundRect(
                    brush = YunoVisual.glassLightBrush,
                    size = size,
                    cornerRadius = radius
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
        clip(shape)
            .background(YunoVisual.Surface)
            .border(1.dp, YunoVisual.Hairline, shape)
    }
}

@Composable
fun YunoPageSurface(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier.fillMaxSize().background(YunoVisual.pageBrush), content = content)
}
