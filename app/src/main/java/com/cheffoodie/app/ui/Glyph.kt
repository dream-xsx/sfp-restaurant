package com.cheffoodie.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 内联矢量图标：全部用 Canvas 画出，不依赖任何图标库，离线可用。
 * 统一 1.8dp 圆头线条，与暖食系的柔和感一致。
 */
enum class Glyph { Back, Close, Plus, Minus, Check, Bell, Cart, Pot, List, User, Camera, Pencil, Trash, Clock, Share, Fire, Chevron, Switch, Star, Lock, Smile, Quote, Hand, Search, Sparkle }

@Composable
fun GlyphIcon(
    glyph: Glyph,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    stroke: Dp = 1.8.dp,
    filled: Boolean = false
) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val s = w
        val sw = stroke.toPx()
        val cap = StrokeCap.Round
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(tint, Offset(x1 * s, y1 * s), Offset(x2 * s, y2 * s), sw, cap)
        fun strokePath(p: Path) = drawPath(p, tint, style = Stroke(sw, cap = cap))
        fun fillPath(p: Path) = drawPath(p, tint)

        when (glyph) {
            Glyph.Search -> {
                drawCircle(tint, s * 0.27f, Offset(0.43f * s, 0.43f * s), style = Stroke(sw, cap = cap))
                line(0.63f, 0.63f, 0.84f, 0.84f)
            }
            Glyph.Sparkle -> {
                val p = Path().apply {
                    moveTo(0.50f * s, 0.14f * s)
                    quadraticTo(0.54f * s, 0.44f * s, 0.84f * s, 0.48f * s)
                    quadraticTo(0.54f * s, 0.52f * s, 0.50f * s, 0.86f * s)
                    quadraticTo(0.46f * s, 0.52f * s, 0.16f * s, 0.48f * s)
                    quadraticTo(0.46f * s, 0.44f * s, 0.50f * s, 0.14f * s)
                    close()
                }
                if (filled) fillPath(p) else strokePath(p)
                drawCircle(tint, sw * 0.9f, Offset(0.82f * s, 0.20f * s))
                drawCircle(tint, sw * 0.7f, Offset(0.18f * s, 0.78f * s))
            }
            Glyph.Back -> {
                line(0.62f, 0.18f, 0.30f, 0.50f); line(0.30f, 0.50f, 0.62f, 0.82f)
            }
            Glyph.Chevron -> {
                line(0.40f, 0.20f, 0.64f, 0.50f); line(0.64f, 0.50f, 0.40f, 0.80f)
            }
            Glyph.Close -> {
                line(0.24f, 0.24f, 0.76f, 0.76f); line(0.76f, 0.24f, 0.24f, 0.76f)
            }
            Glyph.Plus -> {
                line(0.50f, 0.22f, 0.50f, 0.78f); line(0.22f, 0.50f, 0.78f, 0.50f)
            }
            Glyph.Minus -> line(0.22f, 0.50f, 0.78f, 0.50f)
            Glyph.Star -> {
                val p = Path()
                val cx = 0.5f * s
                val cy = 0.52f * s
                val outer = 0.44f * s
                val inner = 0.185f * s
                for (i in 0 until 10) {
                    val r = if (i % 2 == 0) outer else inner
                    val a = Math.toRadians((-90 + i * 36).toDouble())
                    val x = cx + (r * kotlin.math.cos(a)).toFloat()
                    val y = cy + (r * kotlin.math.sin(a)).toFloat()
                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                p.close()
                if (filled) fillPath(p) else strokePath(p)
            }
            Glyph.Check -> {
                line(0.22f, 0.53f, 0.42f, 0.73f); line(0.42f, 0.73f, 0.79f, 0.28f)
            }
            Glyph.Bell -> {
                val p = Path().apply {
                    moveTo(0.28f * s, 0.68f * s)
                    cubicTo(0.28f * s, 0.40f * s, 0.34f * s, 0.22f * s, 0.50f * s, 0.22f * s)
                    cubicTo(0.66f * s, 0.22f * s, 0.72f * s, 0.40f * s, 0.72f * s, 0.68f * s)
                    lineTo(0.78f * s, 0.74f * s)
                    lineTo(0.22f * s, 0.74f * s)
                    close()
                }
                strokePath(p)
                strokePath(Path().apply {
                    moveTo(0.43f * s, 0.82f * s); quadraticTo(0.50f * s, 0.90f * s, 0.57f * s, 0.82f * s)
                })
            }
            Glyph.Cart -> {
                strokePath(Path().apply {
                    moveTo(0.16f * s, 0.22f * s); lineTo(0.28f * s, 0.22f * s)
                    lineTo(0.38f * s, 0.62f * s); lineTo(0.74f * s, 0.62f * s)
                    lineTo(0.82f * s, 0.34f * s); lineTo(0.32f * s, 0.34f * s)
                })
                drawCircle(tint, sw * 1.15f, Offset(0.42f * s, 0.79f * s))
                drawCircle(tint, sw * 1.15f, Offset(0.72f * s, 0.79f * s))
            }
            Glyph.Pot -> {
                strokePath(Path().apply {
                    moveTo(0.18f * s, 0.44f * s); lineTo(0.82f * s, 0.44f * s)
                    lineTo(0.74f * s, 0.78f * s); lineTo(0.26f * s, 0.78f * s); close()
                })
                line(0.14f, 0.50f, 0.06f, 0.50f); line(0.86f, 0.50f, 0.94f, 0.50f)
                strokePath(Path().apply {
                    moveTo(0.38f * s, 0.32f * s)
                    cubicTo(0.44f * s, 0.24f * s, 0.32f * s, 0.20f * s, 0.40f * s, 0.14f * s)
                })
                strokePath(Path().apply {
                    moveTo(0.58f * s, 0.32f * s)
                    cubicTo(0.64f * s, 0.24f * s, 0.52f * s, 0.20f * s, 0.60f * s, 0.14f * s)
                })
            }
            Glyph.List -> {
                line(0.20f, 0.28f, 0.80f, 0.28f); line(0.20f, 0.50f, 0.80f, 0.50f); line(0.20f, 0.72f, 0.62f, 0.72f)
            }
            Glyph.User -> {
                drawCircle(tint, s * 0.17f, Offset(0.5f * s, 0.34f * s), style = Stroke(sw, cap = cap))
                strokePath(Path().apply {
                    moveTo(0.22f * s, 0.80f * s)
                    cubicTo(0.22f * s, 0.62f * s, 0.78f * s, 0.62f * s, 0.78f * s, 0.80f * s)
                })
            }
            Glyph.Smile -> {
                drawCircle(tint, s * 0.34f, Offset(0.5f * s, 0.5f * s), style = Stroke(sw, cap = cap))
                drawCircle(tint, sw * 0.95f, Offset(0.39f * s, 0.42f * s))
                drawCircle(tint, sw * 0.95f, Offset(0.61f * s, 0.42f * s))
                strokePath(Path().apply {
                    moveTo(0.36f * s, 0.62f * s)
                    quadraticTo(0.50f * s, 0.74f * s, 0.64f * s, 0.62f * s)
                })
            }
            Glyph.Quote -> {
                strokePath(Path().apply {
                    moveTo(0.30f * s, 0.68f * s)
                    lineTo(0.30f * s, 0.50f * s)
                    quadraticTo(0.30f * s, 0.36f * s, 0.44f * s, 0.36f * s)
                })
                strokePath(Path().apply {
                    moveTo(0.64f * s, 0.68f * s)
                    lineTo(0.64f * s, 0.50f * s)
                    quadraticTo(0.64f * s, 0.36f * s, 0.78f * s, 0.36f * s)
                })
                drawCircle(tint, sw * 0.9f, Offset(0.32f * s, 0.72f * s))
                drawCircle(tint, sw * 0.9f, Offset(0.66f * s, 0.72f * s))
            }
            Glyph.Hand -> {
                strokePath(Path().apply {
                    moveTo(0.36f * s, 0.72f * s)
                    lineTo(0.34f * s, 0.46f * s)
                    quadraticTo(0.34f * s, 0.40f * s, 0.39f * s, 0.40f * s)
                    quadraticTo(0.44f * s, 0.40f * s, 0.44f * s, 0.46f * s)
                    lineTo(0.44f * s, 0.34f * s)
                    quadraticTo(0.44f * s, 0.28f * s, 0.49f * s, 0.28f * s)
                    quadraticTo(0.54f * s, 0.28f * s, 0.54f * s, 0.34f * s)
                    lineTo(0.54f * s, 0.32f * s)
                    quadraticTo(0.54f * s, 0.26f * s, 0.59f * s, 0.26f * s)
                    quadraticTo(0.64f * s, 0.26f * s, 0.64f * s, 0.32f * s)
                    lineTo(0.64f * s, 0.40f * s)
                    quadraticTo(0.64f * s, 0.34f * s, 0.69f * s, 0.34f * s)
                    quadraticTo(0.74f * s, 0.34f * s, 0.74f * s, 0.40f * s)
                    lineTo(0.74f * s, 0.62f * s)
                    quadraticTo(0.74f * s, 0.80f * s, 0.55f * s, 0.80f * s)
                    lineTo(0.46f * s, 0.80f * s)
                    quadraticTo(0.36f * s, 0.80f * s, 0.36f * s, 0.72f * s)
                    close()
                })
            }
            Glyph.Camera -> {
                strokePath(Path().apply {
                    val r = Rect(0.14f * s, 0.30f * s, 0.86f * s, 0.82f * s)
                    addRoundRect(androidx.compose.ui.geometry.RoundRect(r, androidx.compose.ui.geometry.CornerRadius(s * 0.10f)))
                })
                line(0.36f, 0.30f, 0.42f, 0.20f); line(0.42f, 0.20f, 0.58f, 0.20f); line(0.58f, 0.20f, 0.64f, 0.30f)
                drawCircle(tint, s * 0.13f, Offset(0.5f * s, 0.55f * s), style = Stroke(sw * 0.9f, cap = cap))
            }
            Glyph.Pencil -> {
                strokePath(Path().apply {
                    moveTo(0.24f * s, 0.76f * s); lineTo(0.28f * s, 0.60f * s)
                    lineTo(0.66f * s, 0.22f * s); lineTo(0.78f * s, 0.34f * s)
                    lineTo(0.40f * s, 0.72f * s); close()
                })
                line(0.60f, 0.28f, 0.72f, 0.40f)
            }
            Glyph.Trash -> {
                strokePath(Path().apply {
                    moveTo(0.26f * s, 0.30f * s); lineTo(0.30f * s, 0.80f * s)
                    lineTo(0.70f * s, 0.80f * s); lineTo(0.74f * s, 0.30f * s)
                })
                line(0.18f, 0.26f, 0.82f, 0.26f); line(0.40f, 0.26f, 0.42f, 0.18f)
                line(0.42f, 0.18f, 0.58f, 0.18f); line(0.58f, 0.18f, 0.60f, 0.26f)
                line(0.44f, 0.42f, 0.45f, 0.70f); line(0.56f, 0.42f, 0.55f, 0.70f)
            }
            Glyph.Clock -> {
                drawCircle(tint, s * 0.32f, Offset(0.5f * s, 0.5f * s), style = Stroke(sw, cap = cap))
                line(0.50f, 0.32f, 0.50f, 0.52f); line(0.50f, 0.52f, 0.64f, 0.60f)
            }
            Glyph.Share -> {
                drawCircle(tint, s * 0.06f, Offset(0.74f * s, 0.24f * s))
                drawCircle(tint, s * 0.06f, Offset(0.74f * s, 0.76f * s))
                drawCircle(tint, s * 0.06f, Offset(0.26f * s, 0.50f * s))
                line(0.31f, 0.47f, 0.69f, 0.28f); line(0.31f, 0.53f, 0.69f, 0.72f)
            }
            Glyph.Fire -> {
                val p = Path().apply {
                    moveTo(0.50f * s, 0.14f * s)
                    cubicTo(0.66f * s, 0.34f * s, 0.78f * s, 0.44f * s, 0.76f * s, 0.60f * s)
                    cubicTo(0.74f * s, 0.78f * s, 0.62f * s, 0.86f * s, 0.50f * s, 0.86f * s)
                    cubicTo(0.38f * s, 0.86f * s, 0.26f * s, 0.78f * s, 0.24f * s, 0.60f * s)
                    cubicTo(0.22f * s, 0.44f * s, 0.36f * s, 0.36f * s, 0.50f * s, 0.14f * s)
                    close()
                }
                if (filled) fillPath(p) else strokePath(p)
            }
            Glyph.Lock -> {
                strokePath(Path().apply {
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            Rect(0.22f * s, 0.46f * s, 0.78f * s, 0.84f * s),
                            androidx.compose.ui.geometry.CornerRadius(s * 0.09f)
                        )
                    )
                })
                strokePath(Path().apply {
                    moveTo(0.35f * s, 0.46f * s)
                    lineTo(0.35f * s, 0.33f * s)
                    cubicTo(0.35f * s, 0.16f * s, 0.65f * s, 0.16f * s, 0.65f * s, 0.33f * s)
                    lineTo(0.65f * s, 0.46f * s)
                })
                if (filled) drawCircle(tint, s * 0.055f, Offset(0.50f * s, 0.64f * s))
            }
            Glyph.Switch -> {
                strokePath(Path().apply {
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            Rect(0.14f * s, 0.36f * s, 0.86f * s, 0.64f * s),
                            androidx.compose.ui.geometry.CornerRadius(s * 0.14f)
                        )
                    )
                })
                drawCircle(tint, s * 0.105f, Offset(0.72f * s, 0.50f * s))
            }
        }
    }
}

/** 小圆点状态指示 */
@Composable
fun Dot(color: Color, size: Dp = 7.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        drawCircle(color)
    }
}

/** 简单分隔线 */
@Composable
fun SoftDivider(modifier: Modifier = Modifier, color: Color = Tokens.Line) {
    Canvas(modifier.fillMaxWidth().height(1.dp)) {
        drawLine(color, Offset(0f, center.y), Offset(size.width, center.y), 1.dp.toPx())
    }
}
