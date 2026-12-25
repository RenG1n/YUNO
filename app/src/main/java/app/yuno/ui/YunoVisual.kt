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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/** App-wide switch for the optional glass visual mode. */
val LocalYunoLiquidGlassEnabled = staticCompositionLocalOf { false }

/** Original YUNO palette and layered Liquid Glass treatments. */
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
        listOf(Color(0xC52D303B), Color(0x9B22232D), Color(0xB52A2430))
    )
    val glassEdgeBrush = Brush.linearGradient(
        listOf(Color(0xA6FFFFFF), Color(0x22FFFFFF), Color(0x55FF7896), Color(0x18FFFFFF))
    )
    val glassLightBrush = Brush.radialGradient(
        colors = listOf(Color(0x38FFFFFF), Color(0x0CFFFFFF), Color.Transparent)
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
                // Layered specular highlights imitate curved glass reflections.
                drawRoundRect(
                    brush = YunoVisual.glassLightBrush,
                    size = size,
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(22.dp.toPx())
                )
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0x20FFFFFF), Color.Transparent, Color(0x12FF7896))
                    ),
                    size = size
                )
                // A fine inner rim gives the panel a curved, lens-like glass edge
                // without blurring or sampling the content underneath it.
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0x70FFFFFF),
                            Color(0x12FFFFFF),
                            Color(0x08FF7896),
                            Color(0x42FFFFFF)
                        )
                    ),
                    topLeft = androidx.compose.ui.geometry.Offset(0.7.dp.toPx(), 0.7.dp.toPx()),
                    size = androidx.compose.ui.geometry.Size(
                        (size.width - 1.4.dp.toPx()).coerceAtLeast(0f),
                        (size.height - 1.4.dp.toPx()).coerceAtLeast(0f)
                    ),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(21.dp.toPx()),
                    style = Stroke(width = 0.7.dp.toPx())
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x26FFFFFF), Color.Transparent),
                        center = androidx.compose.ui.geometry.Offset(size.width * 0.12f, size.height * 0.08f),
                        radius = size.minDimension * 0.42f
                    ),
                    radius = size.minDimension * 0.42f,
                    center = androidx.compose.ui.geometry.Offset(size.width * 0.12f, size.height * 0.08f)
                )
                // Narrow curved-looking reflection streak; deliberately subtle
                // so text and thumbnails remain readable beneath the glass.
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0x35FFFFFF),
                            Color(0x12FFFFFF),
                            Color.Transparent
                        ),
                        start = androidx.compose.ui.geometry.Offset(size.width * 0.08f, size.height * 0.045f),
                        end = androidx.compose.ui.geometry.Offset(size.width * 0.82f, size.height * 0.045f)
                    ),
                    start = androidx.compose.ui.geometry.Offset(size.width * 0.08f, size.height * 0.045f),
                    end = androidx.compose.ui.geometry.Offset(size.width * 0.82f, size.height * 0.045f),
                    strokeWidth = 1.1.dp.toPx()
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
