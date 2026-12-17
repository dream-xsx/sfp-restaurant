package com.cheffoodie.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate

/**
 * 小游戏共用的一套 Q 版素材，全部代码绘制，不引用任何图片。
 *
 * 约定：所有坐标写在 100×100 的方格里，(50,50) 是中心，u 是缩放单位。
 * 画风：扁平色块 + 圆润轮廓 + 一处高光 + 圆点眼、腮红、弧嘴。
 * 表情用 [Face] 切换，同一个角色能演出「开心 / 被拍扁 / 生气 / 困」。
 */

enum class Face { CALM, HAPPY, HIT, ANGRY, SHY, SLEEP }

internal val ART_INK = Color(0xFF3A2A22)
private val ART_BLUSH = Color(0x59F2837F)
private val ART_WHITE = Color(0xFFFFFBF4)

/**
 * 统一入口：把 100×100 的坐标系铺到画布中央。
 * zoom > 1 会把角色放大（素材本身在网格里留了白边，小尺寸下需要撑满一点才好认）。
 */
@Composable
fun GameArt(modifier: Modifier = Modifier, zoom: Float = 1f, draw: DrawScope.(Float) -> Unit) {
    Canvas(modifier) {
        val u = size.minDimension / 100f * zoom
        val ox = (size.width - 100f * u) / 2f
        val oy = (size.height - 100f * u) / 2f
        translate(ox, oy) { draw(u) }
    }
}

// ————————————————————— 零件 —————————————————————

private fun DrawScope.dot(u: Float, x: Float, y: Float, r: Float, c: Color = ART_INK) =
    drawCircle(c, radius = r * u, center = Offset(x * u, y * u))

internal fun DrawScope.groundShadow(u: Float, cy: Float = 88f, w: Float = 44f) =
    drawOval(Color(0x15000000), Offset((50f - w / 2f) * u, (cy - 4f) * u), Size(w * u, 8.5f * u))

/** 两只眼睛，按表情换形态 */
internal fun DrawScope.faceEyes(
    u: Float,
    face: Face,
    cy: Float = 54f,
    gap: Float = 10f,
    r: Float = 3.5f,
    color: Color = ART_INK
) {
    val xs = listOf(50f - gap, 50f + gap)
    when (face) {
        Face.HIT -> xs.forEach { cx ->
            drawLine(color, Offset((cx - 3.2f) * u, (cy - 3.2f) * u), Offset((cx + 3.2f) * u, (cy + 3.2f) * u), 1.9f * u, StrokeCap.Round)
            drawLine(color, Offset((cx + 3.2f) * u, (cy - 3.2f) * u), Offset((cx - 3.2f) * u, (cy + 3.2f) * u), 1.9f * u, StrokeCap.Round)
        }
        Face.HAPPY -> xs.forEach { cx ->
            drawArc(
                color = color, startAngle = 200f, sweepAngle = 140f, useCenter = false,
                topLeft = Offset((cx - 3.6f) * u, (cy - 2.6f) * u), size = Size(7.2f * u, 7.2f * u),
                style = Stroke(2f * u, cap = StrokeCap.Round)
            )
        }
        Face.SLEEP -> xs.forEach { cx ->
            drawLine(color, Offset((cx - 3.4f) * u, cy * u), Offset((cx + 3.4f) * u, cy * u), 2f * u, StrokeCap.Round)
        }
        Face.ANGRY -> xs.forEach { cx ->
            dot(u, cx, cy, r, color)
            drawLine(color, Offset((cx - 4.2f) * u, (cy - 7.2f) * u), Offset((cx + 3.2f) * u, (cy - 4.4f) * u), 1.8f * u, StrokeCap.Round)
        }
        else -> xs.forEach { cx ->
            dot(u, cx, cy, r, color)
            dot(u, cx + 1.2f, cy - 1.4f, r * 0.38f, Color.White)
        }
    }
}

/** 腮红 */
internal fun DrawScope.blush(u: Float, cy: Float = 63f, gap: Float = 19f) {
    drawOval(ART_BLUSH, Offset((50f - gap - 4f) * u, cy * u), Size(8f * u, 5f * u))
    drawOval(ART_BLUSH, Offset((50f + gap - 4f) * u, cy * u), Size(8f * u, 5f * u))
}

/** 嘴 */
internal fun DrawScope.faceMouth(u: Float, face: Face, cy: Float = 66f) {
    val tl = Offset(44.5f * u, (cy - 4.6f) * u)
    val s = Size(11f * u, 10f * u)
    when (face) {
        Face.HAPPY -> drawArc(ART_INK, 12f, 156f, true, tl, s)
        Face.HIT -> drawArc(ART_INK, 200f, 140f, false, tl, s, style = Stroke(2f * u, cap = StrokeCap.Round))
        Face.ANGRY -> drawLine(ART_INK, Offset(45f * u, (cy + 1f) * u), Offset(55f * u, (cy + 1f) * u), 2.1f * u, StrokeCap.Round)
        Face.SHY -> drawArc(ART_INK, 30f, 120f, false, tl, s, style = Stroke(1.9f * u, cap = StrokeCap.Round))
        else -> drawArc(ART_INK, 22f, 136f, false, tl, s, style = Stroke(2f * u, cap = StrokeCap.Round))
    }
}

// ————————————————————— 主角：蒜头 —————————————————————

/** 蒜头小人。它是拍蒜关的主角，也是叠锅的第一级 */
fun DrawScope.garlicArt(u: Float, face: Face = Face.CALM) {
    groundShadow(u, 88f, 40f)
    val body = Path().apply {
        moveTo(50f * u, 16f * u)
        cubicTo(65f * u, 22f * u, 76f * u, 42f * u, 74f * u, 60f * u)
        cubicTo(72f * u, 80f * u, 63f * u, 88f * u, 50f * u, 88f * u)
        cubicTo(37f * u, 88f * u, 28f * u, 80f * u, 26f * u, 60f * u)
        cubicTo(24f * u, 42f * u, 35f * u, 22f * u, 50f * u, 16f * u)
        close()
    }
    drawPath(body, ART_WHITE)
    // 两瓣分界
    val v1 = Path().apply { moveTo(48.5f * u, 19f * u); cubicTo(44f * u, 42f * u, 42.5f * u, 66f * u, 46f * u, 86f * u) }
    val v2 = Path().apply { moveTo(51.5f * u, 19f * u); cubicTo(56f * u, 42f * u, 57.5f * u, 66f * u, 54f * u, 86f * u) }
    drawPath(v1, Color(0xFFF0DFCA), style = Stroke(1.3f * u))
    drawPath(v2, Color(0xFFF0DFCA), style = Stroke(1.3f * u))
    drawPath(body, Color(0xFFE3CDB1), style = Stroke(1.5f * u))
    // 顶部绿芽
    drawPath(
        Path().apply { moveTo(50f * u, 17f * u); quadraticBezierTo(54.5f * u, 9f * u, 47f * u, 5f * u) },
        Color(0xFF7FB25E), style = Stroke(2.4f * u, cap = StrokeCap.Round)
    )
    blush(u, 62f, 19f)
    faceEyes(u, face, cy = 53f, gap = 10f, r = 3.6f)
    faceMouth(u, face, 64f)
    if (face == Face.HIT) {
        // 被拍扁时头顶的三道冲击线
        listOf(38f, 50f, 62f).forEach { x ->
            drawLine(ART_INK, Offset(x * u, 10f * u), Offset(x * u, 3f * u), 1.6f * u, StrokeCap.Round)
        }
    }
}

// ————————————————————— 主角：辣椒 —————————————————————

/** 红辣椒。拍蒜关里点它就扣分，接单关里也用它当惩罚道具 */
fun DrawScope.chiliArt(u: Float, face: Face = Face.ANGRY) {
    groundShadow(u, 86f, 38f)
    val body = Path().apply {
        moveTo(36f * u, 28f * u)
        cubicTo(58f * u, 22f * u, 80f * u, 44f * u, 73f * u, 66f * u)
        cubicTo(68f * u, 82f * u, 48f * u, 86f * u, 39f * u, 73f * u)
        cubicTo(27f * u, 58f * u, 24f * u, 39f * u, 36f * u, 28f * u)
        close()
    }
    drawPath(body, Color(0xFFE2442E))
    // 高光
    drawPath(
        Path().apply { moveTo(43f * u, 34f * u); cubicTo(56f * u, 33f * u, 67f * u, 46f * u, 64f * u, 59f * u) },
        Color(0x3DFFFFFF), style = Stroke(3.2f * u, cap = StrokeCap.Round)
    )
    drawPath(body, Color(0xFFB52F1D), style = Stroke(1.5f * u))
    // 绿蒂与小叶
    drawPath(
        Path().apply { moveTo(38f * u, 28f * u); quadraticBezierTo(44f * u, 14f * u, 58f * u, 16f * u) },
        Color(0xFF6CA84C), style = Stroke(3.2f * u, cap = StrokeCap.Round)
    )
    drawOval(Color(0xFF6CA84C), Offset(52f * u, 12.5f * u), Size(12f * u, 6.5f * u))
    blush(u, 56f, 16f)
    faceEyes(u, face, cy = 50f, gap = 8.6f, r = 3.1f)
    faceMouth(u, face, 61f)
}

// ————————————————————— 主角：锅 —————————————————————

/** 接单关的锅，也是叠锅的最终形态（gold=true 时是锅王） */
fun DrawScope.potArt(u: Float, face: Face = Face.HAPPY, gold: Boolean = false) {
    val base = if (gold) Color(0xFFD9A02C) else Color(0xFF5C4740)
    val rim = if (gold) Color(0xFFF3CE6A) else Color(0xFF7C6353)
    // 两侧把手
    drawRoundRect(rim, Offset(9f * u, 41f * u), Size(13f * u, 8.5f * u), CornerRadius(4f * u))
    drawRoundRect(rim, Offset(78f * u, 41f * u), Size(13f * u, 8.5f * u), CornerRadius(4f * u))
    // 锅身
    val body = Path().apply {
        moveTo(22f * u, 38f * u)
        lineTo(78f * u, 38f * u)
        lineTo(70f * u, 78f * u)
        quadraticBezierTo(50f * u, 88f * u, 30f * u, 78f * u)
        close()
    }
    drawPath(body, base)
    // 上沿
    drawOval(rim, Offset(19f * u, 27f * u), Size(62f * u, 19f * u))
    drawOval(Color(0x2E000000), Offset(25f * u, 32f * u), Size(50f * u, 11f * u))
    // 侧面高光
    drawRoundRect(Color(0x1FFFFFFF), Offset(29f * u, 46f * u), Size(8f * u, 24f * u), CornerRadius(4f * u))
    groundShadow(u, 90f, 46f)
    blush(u, 70f, 17f)
    faceEyes(u, face, cy = 60f, gap = 9.5f, r = 3.4f, color = ART_WHITE)
    faceMouth(u, face, 71f)
    if (gold) {
        // 锅王皇冠
        val crown = Path().apply {
            moveTo(35f * u, 22f * u)
            lineTo(39f * u, 8f * u)
            lineTo(46f * u, 16f * u)
            lineTo(50f * u, 4f * u)
            lineTo(54f * u, 16f * u)
            lineTo(61f * u, 8f * u)
            lineTo(65f * u, 22f * u)
            close()
        }
        drawPath(crown, Color(0xFFF7D34F))
        drawPath(crown, Color(0xFFC99A20), style = Stroke(1.4f * u))
    }
}

// ————————————————————— 叠锅的 11 级食材 —————————————————————

private fun DrawScope.eggArt(u: Float, face: Face) {
    groundShadow(u, 88f, 36f)
    val egg = Path().apply {
        moveTo(50f * u, 18f * u)
        cubicTo(66f * u, 18f * u, 76f * u, 44f * u, 75f * u, 62f * u)
        cubicTo(74f * u, 80f * u, 64f * u, 88f * u, 50f * u, 88f * u)
        cubicTo(36f * u, 88f * u, 26f * u, 80f * u, 25f * u, 62f * u)
        cubicTo(24f * u, 44f * u, 34f * u, 18f * u, 50f * u, 18f * u)
        close()
    }
    drawPath(egg, ART_WHITE)
    drawPath(egg, Color(0xFFE3CDB1), style = Stroke(1.5f * u))
    drawOval(Color(0xFFFBC24D), Offset(36f * u, 56f * u), Size(28f * u, 26f * u))
    drawOval(Color(0xFFF2A93B), Offset(36f * u, 56f * u), Size(28f * u, 26f * u), style = Stroke(1.2f * u))
    blush(u, 64f, 17f)
    faceEyes(u, face, cy = 56f, gap = 8.5f, r = 3.2f)
    faceMouth(u, face, 67f)
}

private fun DrawScope.scallionArt(u: Float, face: Face) {
    groundShadow(u, 88f, 34f)
    // 绿叶
    listOf(-1f, 0f, 1f).forEach { k ->
        drawPath(
            Path().apply {
                moveTo((50f + k * 4f) * u, 46f * u)
                cubicTo((50f + k * 14f) * u, 30f * u, (50f + k * 18f) * u, 18f * u, (50f + k * 21f) * u, 10f * u)
            },
            Color(0xFF77B356), style = Stroke((7f - kotlin.math.abs(k) * 1.6f) * u, cap = StrokeCap.Round)
        )
    }
    // 白根
    val bulb = Path().apply {
        moveTo(50f * u, 40f * u)
        cubicTo(64f * u, 46f * u, 66f * u, 78f * u, 50f * u, 88f * u)
        cubicTo(34f * u, 78f * u, 36f * u, 46f * u, 50f * u, 40f * u)
        close()
    }
    drawPath(bulb, ART_WHITE)
    drawPath(bulb, Color(0xFFE3CDB1), style = Stroke(1.5f * u))
    drawLine(Color(0xFFE8D8C4), Offset(50f * u, 46f * u), Offset(50f * u, 86f * u), 1.2f * u)
    blush(u, 68f, 15f)
    faceEyes(u, face, cy = 60f, gap = 8.4f, r = 3.1f)
    faceMouth(u, face, 72f)
}

private fun DrawScope.porkArt(u: Float, face: Face) {
    groundShadow(u, 88f, 40f)
    drawRoundRect(Color(0xFFD9A273), Offset(24f * u, 34f * u), Size(52f * u, 48f * u), CornerRadius(9f * u))
    // 五花分层
    listOf(44f, 54f, 64f, 74f).forEachIndexed { i, y ->
        drawRoundRect(
            if (i % 2 == 0) Color(0xFFF5E4D2) else Color(0xFFB97C4D),
            Offset(25f * u, y * u), Size(50f * u, 8f * u), CornerRadius(0f)
        )
    }
    drawRoundRect(Color(0xFF9C6335), Offset(24f * u, 34f * u), Size(52f * u, 48f * u), CornerRadius(9f * u), style = Stroke(1.6f * u))
    blush(u, 62f, 17f)
    faceEyes(u, face, cy = 54f, gap = 9.5f, r = 3.3f)
    faceMouth(u, face, 66f)
}

private fun DrawScope.shrimpArt(u: Float, face: Face) {
    groundShadow(u, 88f, 42f)
    val body = Path().apply {
        moveTo(30f * u, 62f * u)
        cubicTo(28f * u, 34f * u, 56f * u, 22f * u, 72f * u, 38f * u)
        cubicTo(84f * u, 52f * u, 74f * u, 74f * u, 54f * u, 76f * u)
        cubicTo(42f * u, 77f * u, 33f * u, 72f * u, 30f * u, 62f * u)
        close()
    }
    drawPath(body, Color(0xFFF08A5D))
    drawPath(body, Color(0xFFC96236), style = Stroke(1.5f * u))
    // 节纹
    for (i in 1..3) {
        val t = i / 4f
        drawArc(
            Color(0x55C96236), 40f, 100f, false,
            Offset((34f + t * 26f) * u, (40f + t * 18f) * u), Size(20f * u, 20f * u),
            style = Stroke(1.2f * u)
        )
    }
    // 尾扇
    drawPath(
        Path().apply { moveTo(32f * u, 64f * u); lineTo(16f * u, 54f * u); lineTo(20f * u, 72f * u); close() },
        Color(0xFFF7A97F)
    )
    // 触须
    drawPath(Path().apply { moveTo(70f * u, 36f * u); quadraticBezierTo(80f * u, 24f * u, 88f * u, 28f * u) }, Color(0xFFC96236), style = Stroke(1.4f * u, cap = StrokeCap.Round))
    blush(u, 58f, 14f)
    faceEyes(u, face, cy = 52f, gap = 8f, r = 3f)
    faceMouth(u, face, 63f)
}

private fun DrawScope.crabArt(u: Float, face: Face) {
    groundShadow(u, 88f, 44f)
    // 腿
    listOf(-1f, 1f).forEach { s ->
        for (i in 0..1) {
            drawLine(
                Color(0xFFCC4A34),
                Offset((50f + s * (20f + i * 6f)) * u, (62f + i * 8f) * u),
                Offset((50f + s * (32f + i * 8f)) * u, (70f + i * 10f) * u),
                3f * u, StrokeCap.Round
            )
        }
    }
    // 钳子
    listOf(-1f, 1f).forEach { s ->
        drawOval(Color(0xFFE0543A), Offset((50f + s * 27f - 7f) * u, 40f * u), Size(15f * u, 12f * u))
        drawCircle(Color(0xFFE0543A), 5.4f * u, Offset((50f + s * 36f) * u, 38f * u))
    }
    // 身体
    drawOval(Color(0xFFE0543A), Offset(24f * u, 36f * u), Size(52f * u, 44f * u))
    drawOval(Color(0xFFB23A25), Offset(24f * u, 36f * u), Size(52f * u, 44f * u), style = Stroke(1.6f * u))
    drawOval(Color(0x33FFFFFF), Offset(32f * u, 42f * u), Size(18f * u, 10f * u))
    blush(u, 62f, 15f)
    faceEyes(u, face, cy = 54f, gap = 9f, r = 3.2f)
    faceMouth(u, face, 66f)
}

private fun DrawScope.abaloneArt(u: Float, face: Face) {
    groundShadow(u, 88f, 44f)
    drawOval(Color(0xFFC98C5E), Offset(22f * u, 34f * u), Size(56f * u, 48f * u))
    drawOval(Color(0xFFE8C39B), Offset(26f * u, 38f * u), Size(48f * u, 40f * u))
    drawOval(Color(0xFFB87A4C), Offset(22f * u, 34f * u), Size(56f * u, 48f * u), style = Stroke(1.6f * u))
    // 一排呼吸孔
    listOf(36f, 44f, 52f, 60f).forEach { x ->
        dot(u, x, 40f, 2.2f, Color(0xFF8D5A36))
    }
    blush(u, 68f, 16f)
    faceEyes(u, face, cy = 60f, gap = 8.6f, r = 3.1f)
    faceMouth(u, face, 72f)
}

private fun DrawScope.finArt(u: Float, face: Face) {
    groundShadow(u, 88f, 44f)
    val fin = Path().apply {
        moveTo(24f * u, 72f * u)
        cubicTo(30f * u, 44f * u, 54f * u, 26f * u, 78f * u, 30f * u)
        cubicTo(70f * u, 50f * u, 56f * u, 68f * u, 36f * u, 76f * u)
        close()
    }
    drawPath(fin, Color(0xFFD9A05B))
    drawPath(fin, Color(0xFFAE7539), style = Stroke(1.6f * u))
    // 骨纹
    drawPath(Path().apply { moveTo(32f * u, 70f * u); quadraticBezierTo(52f * u, 52f * u, 74f * u, 34f * u) }, Color(0x66FFF0DC), style = Stroke(2.4f * u, cap = StrokeCap.Round))
    blush(u, 62f, 15f)
    faceEyes(u, face, cy = 54f, gap = 8.2f, r = 3f)
    faceMouth(u, face, 66f)
}

private fun DrawScope.seaCucumberArt(u: Float, face: Face) {
    groundShadow(u, 88f, 44f)
    val body = Path().apply {
        moveTo(26f * u, 74f * u)
        cubicTo(22f * u, 52f * u, 34f * u, 32f * u, 54f * u, 30f * u)
        cubicTo(74f * u, 28f * u, 80f * u, 48f * u, 72f * u, 64f * u)
        cubicTo(66f * u, 78f * u, 44f * u, 84f * u, 26f * u, 74f * u)
        close()
    }
    drawPath(body, Color(0xFF6B4A38))
    drawPath(body, Color(0xFF4A3227), style = Stroke(1.6f * u))
    // 刺
    listOf(34f to 44f, 44f to 34f, 58f to 32f, 68f to 46f, 62f to 60f, 46f to 70f).forEach { (x, y) ->
        drawLine(Color(0xFF8B6450), Offset(x * u, y * u), Offset((x + 2.5f) * u, (y - 7f) * u), 2f * u, StrokeCap.Round)
    }
    blush(u, 62f, 14f)
    faceEyes(u, face, cy = 54f, gap = 8f, r = 3f, color = Color(0xFFFFF3E6))
    faceMouth(u, face, 66f)
}

private fun DrawScope.tripeArt(u: Float, face: Face) {
    groundShadow(u, 88f, 44f)
    // 褶边
    val p = Path().apply {
        moveTo(24f * u, 60f * u)
        var x = 24f
        while (x < 76f) {
            quadraticBezierTo((x + 4f) * u, 46f * u, (x + 8f) * u, 60f * u)
            x += 8f
        }
        lineTo(76f * u, 74f * u)
        lineTo(24f * u, 74f * u)
        close()
    }
    drawPath(p, Color(0xFFF2DDC2))
    drawPath(p, Color(0xFFC9AC8B), style = Stroke(1.5f * u))
    listOf(32f, 44f, 56f, 68f).forEach { x ->
        drawLine(Color(0xFFD8C0A4), Offset(x * u, 62f * u), Offset(x * u, 74f * u), 1.4f * u)
    }
    blush(u, 66f, 14f)
    faceEyes(u, face, cy = 60f, gap = 8f, r = 2.9f)
    faceMouth(u, face, 70f)
}

/** 叠锅的 11 级食材：1 蒜 → 11 锅王 */
fun DrawScope.mergeArt(u: Float, level: Int, face: Face = Face.CALM) {
    when (level.coerceIn(1, 11)) {
        1 -> garlicArt(u, face)
        2 -> scallionArt(u, face)
        3 -> eggArt(u, face)
        4 -> porkArt(u, face)
        5 -> shrimpArt(u, face)
        6 -> crabArt(u, face)
        7 -> abaloneArt(u, face)
        8 -> finArt(u, face)
        9 -> seaCucumberArt(u, face)
        10 -> tripeArt(u, face)
        else -> potArt(u, face, gold = true)
    }
}

// ————————————————————— 接单关的票与道具 —————————————————————

/** 掉下来的订单票。kind：0 菜 1 汤 2 饭 3 面 */
fun DrawScope.ticketArt(u: Float, kind: Int, face: Face = Face.CALM) {
    val accent = when (kind) {
        0 -> Color(0xFF69A65A)
        1 -> Color(0xFFC98B4B)
        2 -> Color(0xFFE0A82F)
        else -> Color(0xFFDD6A4C)
    }
    groundShadow(u, 92f, 34f)
    val card = Path().apply {
        moveTo(28f * u, 22f * u)
        lineTo(72f * u, 22f * u)
        lineTo(72f * u, 78f * u)
        lineTo(64f * u, 72f * u)
        lineTo(56f * u, 78f * u)
        lineTo(48f * u, 72f * u)
        lineTo(40f * u, 78f * u)
        lineTo(28f * u, 72f * u)
        close()
    }
    drawPath(card, ART_WHITE)
    drawPath(card, Color(0xFFDCC7AE), style = Stroke(1.5f * u))
    // 顶部色条
    drawRoundRect(accent, Offset(31f * u, 26f * u), Size(38f * u, 7f * u), CornerRadius(3.5f * u))
    // 中间的食材图形
    when (kind) {
        0 -> { // 一盘青菜
            drawCircle(Color(0xFFEDE3D4), 13f * u, Offset(50f * u, 48f * u))
            drawCircle(Color(0xFF7CB861), 8.5f * u, Offset(48f * u, 46f * u))
            drawCircle(Color(0xFF93C977), 6f * u, Offset(54f * u, 50f * u))
        }
        1 -> { // 汤碗
            drawArc(Color(0xFFE7B37C), 0f, 180f, true, Offset(34f * u, 38f * u), Size(32f * u, 30f * u))
            drawRoundRect(Color(0xFFB9803F), Offset(31f * u, 52f * u), Size(38f * u, 4f * u), CornerRadius(2f * u))
        }
        2 -> { // 一碗饭
            drawArc(Color(0xFFF4EADB), 0f, 180f, true, Offset(34f * u, 38f * u), Size(32f * u, 30f * u))
            drawArc(Color(0xFFEBD9C1), 0f, 180f, false, Offset(34f * u, 38f * u), Size(32f * u, 30f * u), style = Stroke(1.6f * u))
        }
        else -> { // 一碗面
            drawArc(Color(0xFFE9D3B3), 0f, 180f, true, Offset(34f * u, 38f * u), Size(32f * u, 30f * u))
            listOf(40f, 46f, 52f, 58f).forEach { x ->
                drawLine(Color(0xFFD9A66A), Offset(x * u, 40f * u), Offset((x + 3f) * u, 50f * u), 1.6f * u, StrokeCap.Round)
            }
        }
    }
    // 小脸放在票的下半部
    faceEyes(u, face, cy = 68f, gap = 7f, r = 2.6f)
}

/** 道具：0 星星 1 护盾 2 沙漏 3 磁铁 */
fun DrawScope.boostArt(u: Float, kind: Int) {
    groundShadow(u, 92f, 30f)
    when (kind) {
        0 -> starArt(u, Color(0xFFF5C542))
        1 -> {
            val p = Path().apply {
                moveTo(50f * u, 16f * u)
                lineTo(76f * u, 28f * u)
                lineTo(74f * u, 58f * u)
                cubicTo(72f * u, 76f * u, 60f * u, 86f * u, 50f * u, 90f * u)
                cubicTo(40f * u, 86f * u, 28f * u, 76f * u, 26f * u, 58f * u)
                lineTo(24f * u, 28f * u)
                close()
            }
            drawPath(p, Color(0xFF5FA8DE))
            drawPath(p, Color(0xFF3A7FB0), style = Stroke(1.6f * u))
            drawPath(Path().apply { moveTo(50f * u, 32f * u); lineTo(50f * u, 60f * u) }, Color(0x88FFFFFF), style = Stroke(3f * u, cap = StrokeCap.Round))
            drawPath(Path().apply { moveTo(38f * u, 46f * u); lineTo(62f * u, 46f * u) }, Color(0x88FFFFFF), style = Stroke(3f * u, cap = StrokeCap.Round))
        }
        2 -> {
            drawRoundRect(Color(0xFF9C7BC4), Offset(30f * u, 18f * u), Size(40f * u, 9f * u), CornerRadius(4.5f * u))
            drawRoundRect(Color(0xFF9C7BC4), Offset(30f * u, 73f * u), Size(40f * u, 9f * u), CornerRadius(4.5f * u))
            val p = Path().apply {
                moveTo(34f * u, 27f * u)
                lineTo(66f * u, 27f * u)
                lineTo(52f * u, 50f * u)
                lineTo(66f * u, 73f * u)
                lineTo(34f * u, 73f * u)
                lineTo(48f * u, 50f * u)
                close()
            }
            drawPath(p, Color(0xFFC9B3E4))
            drawPath(p, Color(0xFF7E5EA8), style = Stroke(1.5f * u))
            drawRoundRect(Color(0xFFF0D98A), Offset(44f * u, 46f * u), Size(12f * u, 8f * u), CornerRadius(4f * u))
        }
        else -> {
            val p = Path().apply {
                moveTo(34f * u, 24f * u)
                lineTo(34f * u, 54f * u)
                cubicTo(34f * u, 72f * u, 66f * u, 72f * u, 66f * u, 54f * u)
                lineTo(66f * u, 24f * u)
                lineTo(56f * u, 24f * u)
                lineTo(56f * u, 54f * u)
                cubicTo(56f * u, 62f * u, 44f * u, 62f * u, 44f * u, 54f * u)
                lineTo(44f * u, 24f * u)
                close()
            }
            drawPath(p, Color(0xFFE05C4A))
            drawPath(p, Color(0xFFB33F30), style = Stroke(1.5f * u))
            drawRoundRect(Color(0xFFF2E3D8), Offset(32f * u, 20f * u), Size(14f * u, 8f * u), CornerRadius(3f * u))
            drawRoundRect(Color(0xFFF2E3D8), Offset(54f * u, 20f * u), Size(14f * u, 8f * u), CornerRadius(3f * u))
        }
    }
}

/** 星星（粒子和奖励都用它） */
fun DrawScope.starArt(u: Float, color: Color, r: Float = 26f, cx: Float = 50f, cy: Float = 50f) {
    val p = Path()
    for (i in 0 until 10) {
        val ang = Math.toRadians((-90 + i * 36).toDouble())
        val rad = if (i % 2 == 0) r else r * 0.44f
        val x = cx + (rad * Math.cos(ang)).toFloat()
        val y = cy + (rad * Math.sin(ang)).toFloat()
        if (i == 0) p.moveTo(x * u, y * u) else p.lineTo(x * u, y * u)
    }
    p.close()
    drawPath(p, color)
    drawPath(p, color.copy(alpha = 0.55f), style = Stroke(1.4f * u))
}

/** 炸弹：接单关的惩罚道具 */
fun DrawScope.bombArt(u: Float) {
    groundShadow(u, 92f, 34f)
    drawCircle(Color(0xFF3C3540), 22f * u, Offset(50f * u, 60f * u))
    drawCircle(Color(0xFF565064), 22f * u, Offset(50f * u, 60f * u), style = Stroke(1.6f * u))
    drawCircle(Color(0x55FFFFFF), 6f * u, Offset(41f * u, 51f * u))
    // 引线
    drawPath(
        Path().apply { moveTo(62f * u, 42f * u); quadraticBezierTo(74f * u, 32f * u, 70f * u, 20f * u) },
        Color(0xFFB99A6E), style = Stroke(3f * u, cap = StrokeCap.Round)
    )
    drawCircle(Color(0xFFFFC93C), 5.5f * u, Offset(70f * u, 18f * u))
    drawCircle(Color(0xFFFF8A3C), 3f * u, Offset(70f * u, 18f * u))
    // 生气的脸
    faceEyes(u, Face.ANGRY, cy = 56f, gap = 8f, r = 2.8f, color = Color(0xFFF2E9E2))
    faceMouth(u, Face.ANGRY, 68f)
}

/**
 * 胖孩子：哐哐吃的接单主角（原来的锅改成它）。
 * 圆滚滚的身子 + 大围裙 + 张开的双手，Q 版三笔五官，小尺寸也认得出。
 * 位图素材到位前用它兜底。
 */
fun DrawScope.fatBoyArt(u: Float, face: Face = Face.HAPPY, glow: Boolean = false) {
    groundShadow(u, 92f, 52f)
    if (glow) {
        drawCircle(Color(0x55FFD34D), radius = 46f * u, center = Offset(50f * u, 54f * u))
    }
    // 张开的双手
    drawLine(Color(0xFFF0C7A0), Offset(22f * u, 62f * u), Offset(8f * u, 48f * u), 8f * u, StrokeCap.Round)
    drawLine(Color(0xFFF0C7A0), Offset(78f * u, 62f * u), Offset(92f * u, 48f * u), 8f * u, StrokeCap.Round)
    drawCircle(Color(0xFFF0C7A0), 6f * u, Offset(7f * u, 47f * u))
    drawCircle(Color(0xFFF0C7A0), 6f * u, Offset(93f * u, 47f * u))
    // 圆滚滚的身子
    drawOval(Color(0xFFF6D6B4), Offset(20f * u, 22f * u), Size(60f * u, 64f * u))
    drawOval(Color(0xFFE0AE86), Offset(20f * u, 22f * u), Size(60f * u, 64f * u), style = Stroke(1.6f * u))
    // 红围裙
    drawRoundRect(
        Color(0xFFE5644C), Offset(29f * u, 56f * u), Size(42f * u, 28f * u),
        CornerRadius(10f * u)
    )
    drawLine(Color(0xFFB94836), Offset(35f * u, 58f * u), Offset(35f * u, 66f * u), 2.2f * u)
    drawLine(Color(0xFFB94836), Offset(65f * u, 58f * u), Offset(65f * u, 66f * u), 2.2f * u)
    // 一撮呆毛
    drawPath(
        Path().apply { moveTo(50f * u, 22f * u); quadraticBezierTo(54f * u, 12f * u, 47f * u, 9f * u) },
        ART_INK, style = Stroke(2.2f * u, cap = StrokeCap.Round)
    )
    blush(u, 44f, 15f)
    faceEyes(u, face, cy = 38f, gap = 9f, r = 3.4f)
    faceMouth(u, face, 48f)
}

/** 黄焖土豆：哐哐吃里的隐藏菜品，金灿灿一碗，+100 分 */
fun DrawScope.potatoArt(u: Float, sparkle: Float = 0f) {
    groundShadow(u, 90f, 40f)
    if (sparkle > 0f) {
        drawCircle(Color(0x66FFD34D), radius = (40f + sparkle * 10f) * u, center = Offset(50f * u, 52f * u))
    }
    // 碗
    drawArc(Color(0xFFF1E3CE), 0f, 180f, true, Offset(22f * u, 42f * u), Size(56f * u, 44f * u))
    drawArc(Color(0xFFC9A279), 0f, 180f, false, Offset(22f * u, 42f * u), Size(56f * u, 44f * u), style = Stroke(1.6f * u))
    drawRoundRect(Color(0xFFD9B58A), Offset(20f * u, 62f * u), Size(60f * u, 5f * u), CornerRadius(2.5f * u))
    // 金黄土豆块
    listOf(38f to 50f, 55f to 46f, 48f to 58f, 64f to 56f).forEach { (x, y) ->
        drawRoundRect(Color(0xFFF2B93B), Offset((x - 7f) * u, (y - 6f) * u), Size(14f * u, 12f * u), CornerRadius(5f * u))
        drawRoundRect(Color(0xFFC98A1E), Offset((x - 7f) * u, (y - 6f) * u), Size(14f * u, 12f * u), CornerRadius(5f * u), style = Stroke(1f * u))
    }
    // 葱花
    listOf(44f to 44f, 60f to 50f, 52f to 54f).forEach { (x, y) ->
        drawCircle(Color(0xFF6FA85E), 2f * u, Offset(x * u, y * u))
    }
    // 闪星光点
    if (sparkle > 0f) {
        listOf(26f to 24f, 74f to 30f, 50f to 16f).forEachIndexed { i, (x, y) ->
            starArt(u, Color(0xFFFFF3B0).copy(alpha = sparkle), r = (5f + i), cx = x, cy = y)
        }
    }
}

/** 小地图上的呼吸光晕，用在「可点」状态上 */
fun DrawScope.glowRing(u: Float, color: Color, r: Float, alpha: Float) {
    drawCircle(color.copy(alpha = alpha * 0.5f), radius = r * u, center = Offset(50f * u, 50f * u), style = Stroke(3f * u))
}

/** 把任意 100×100 素材按角度旋一下，做摇摆 / 抛飞 */
fun DrawScope.spinArt(u: Float, deg: Float, block: DrawScope.(Float) -> Unit) {
    rotate(degrees = deg, pivot = Offset(50f * u, 50f * u)) { block(u) }
}
