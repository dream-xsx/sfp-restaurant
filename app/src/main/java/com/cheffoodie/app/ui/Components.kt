package com.cheffoodie.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun SoftCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(Tokens.RCard),
    color: Color = Tokens.Surface,
    borderColor: Color? = null,
    elevation: Dp = 10.dp,
    padding: Dp = 16.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier
            .then(
                if (elevation > 0.dp) Modifier.shadow(
                    elevation, shape, ambientColor = Tokens.Shadow, spotColor = Tokens.Shadow
                ) else Modifier
            )
            .clip(shape)
            .background(color)
            .then(if (borderColor != null) Modifier.border(1.dp, borderColor, shape) else Modifier)
            .then(if (onClick != null) Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ) else Modifier)
            .padding(padding),
        content = content
    )
}

@Composable
fun PrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tone: Color = Tokens.Tomato,
    leading: (@Composable () -> Unit)? = null,
    height: Dp = 54.dp,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && enabled) 0.97f else 1f, tween(110), label = "press")
    val bg = if (enabled) tone else Tokens.SurfaceDeep
    val fg = if (enabled) Color.White else Tokens.InkFaint

    Box(
        modifier
            .scale(scale)
            .height(height)
            .clip(RoundedCornerShape(Tokens.RBtn))
            .background(
                if (enabled) Brush.verticalGradient(
                    listOf(tone.lighten(0.06f), tone)
                ) else Brush.verticalGradient(listOf(bg, bg))
            )
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (leading != null) {
                leading()
                Spacer(Modifier.width(8.dp))
            }
            Text(text, color = fg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp)
        }
    }
}

@Composable
fun SecondaryButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tone: Color = Tokens.Tomato,
    height: Dp = 52.dp,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, tween(110), label = "press2")
    Box(
        modifier
            .scale(scale)
            .height(height)
            .clip(RoundedCornerShape(Tokens.RBtn))
            .background(Color.White)
            .border(BorderStroke(1.4.dp, if (enabled) tone.copy(alpha = 0.35f) else Tokens.Line), RoundedCornerShape(Tokens.RBtn))
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = if (enabled) tone else Tokens.InkFaint, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun PillChip(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    tone: Color = Tokens.Tomato,
    onClick: () -> Unit
) {
    Box(
        modifier
            .clip(RoundedCornerShape(Tokens.RChip))
            .background(if (selected) tone else Color.White)
            .border(
                BorderStroke(1.dp, if (selected) tone else Tokens.Line),
                RoundedCornerShape(Tokens.RChip)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        Text(
            text,
            color = if (selected) Color.White else Tokens.InkSoft,
            fontSize = 13.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}

@Composable
fun Tag(text: String, color: Color, bg: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, style = MaterialTheme.typography.headlineSmall, color = Tokens.Ink, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
fun AppTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    right: (@Composable () -> Unit)? = null,
    subtitle: String? = null
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) { GlyphIcon(Glyph.Back, Tokens.Ink, size = 22.dp) }
        }
        Column(Modifier.weight(1f).padding(start = if (onBack != null) 4.dp else 4.dp)) {
            Text(title, style = MaterialTheme.typography.headlineMedium, color = Tokens.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Tokens.InkFaint)
        }
        right?.invoke()
    }
}

@Composable
fun EmptyState(
    title: String,
    desc: String,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit = { GlyphIcon(Glyph.Pot, Tokens.InkFaint, size = 44.dp, stroke = 1.4.dp) },
    action: (@Composable () -> Unit)? = null
) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 46.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(96.dp).clip(CircleShape).background(Tokens.SurfaceWarm),
            contentAlignment = Alignment.Center
        ) { icon() }
        Spacer(Modifier.height(18.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = Tokens.Ink)
        Spacer(Modifier.height(6.dp))
        Text(
            desc,
            style = MaterialTheme.typography.bodySmall,
            color = Tokens.InkFaint,
            textAlign = TextAlign.Center
        )
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            action()
        }
    }
}

@Composable
fun Stepper(
    qty: Int,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    tone: Color = Tokens.Tomato,
    compact: Boolean = false
) {
    val d = if (compact) 30.dp else 34.dp
    Row(verticalAlignment = Alignment.CenterVertically) {
        StepBtn(Glyph.Minus, onMinus, tone, d, enabled = qty > 0)
        Text(
            qty.toString(),
            modifier = Modifier.width(if (compact) 26.dp else 32.dp),
            textAlign = TextAlign.Center,
            fontSize = if (compact) 14.sp else 15.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = Tokens.Ink
        )
        StepBtn(Glyph.Plus, onPlus, tone, d)
    }
}

@Composable
private fun StepBtn(glyph: Glyph, onClick: () -> Unit, tone: Color, d: Dp, enabled: Boolean = true) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.9f else 1f, tween(90), label = "step")
    // 外层 44dp 保证最小触控区，内层保持视觉尺寸
    Box(
        Modifier
            .size(44.dp)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size(d)
                .scale(scale)
                .clip(CircleShape)
                .background(if (enabled) tone.copy(alpha = 0.10f) else Tokens.SurfaceWarm),
            contentAlignment = Alignment.Center
        ) {
            GlyphIcon(glyph, if (enabled) tone else Tokens.InkFaint, size = d * 0.5f, stroke = 2.dp)
        }
    }
}

/** 顶部事件横幅：下单成功 / 收到订单 / 接单 / 拒单 */
data class Banner(val id: Long, val title: String, val desc: String, val tone: Color, val glyph: Glyph)

@Composable
fun BannerHost(banner: Banner?, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = banner != null,
        enter = slideInVertically(tween(260)) { -it } + fadeIn(tween(200)),
        exit = slideOutVertically(tween(220)) { -it } + fadeOut(tween(160)),
        modifier = modifier
    ) {
        if (banner != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp)
                    .shadow(16.dp, RoundedCornerShape(18.dp), ambientColor = Tokens.Shadow, spotColor = Tokens.Shadow)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.White)
                    .border(1.dp, banner.tone.copy(alpha = 0.22f), RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(38.dp).clip(CircleShape).background(banner.tone.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) { GlyphIcon(banner.glyph, banner.tone, size = 20.dp) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(banner.title, style = MaterialTheme.typography.titleSmall, color = Tokens.Ink)
                    Text(banner.desc, style = MaterialTheme.typography.bodySmall, color = Tokens.InkSoft)
                }
            }
        }
    }
}

fun Color.lighten(f: Float): Color = Color(
    red = (red + (1f - red) * f).coerceIn(0f, 1f),
    green = (green + (1f - green) * f).coerceIn(0f, 1f),
    blue = (blue + (1f - blue) * f).coerceIn(0f, 1f),
    alpha = alpha
)

fun Color.darken(f: Float): Color = Color(
    red = (red * (1f - f)).coerceIn(0f, 1f),
    green = (green * (1f - f)).coerceIn(0f, 1f),
    blue = (blue * (1f - f)).coerceIn(0f, 1f),
    alpha = alpha
)

@Composable
fun Money(amount: Double, color: Color = Tokens.Tomato, size: Int = 18, weight: FontWeight = FontWeight.Bold) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text("¥", color = color, fontSize = (size * 0.68f).sp, fontWeight = weight, modifier = Modifier.padding(bottom = 1.dp))
        Text(fmtMoney(amount), color = color, fontSize = size.sp, fontWeight = weight, letterSpacing = (-0.2).sp)
    }
}

fun fmtMoney(v: Double): String =
    if (v == v.toLong().toDouble()) v.toLong().toString() else String.format("%.2f", v)

@Composable
fun SurfaceCardTint(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .clip(RoundedCornerShape(Tokens.RCard))
            .background(
                Brush.verticalGradient(listOf(Color(0xFFFFF3E8), Color(0xFFFFEDDD)))
            )
            .padding(16.dp),
        content = content
    )
}

/** 五星：只读展示或可点打分（点第 n 颗即 n 星） */
@Composable
fun StarRow(
    stars: Int,
    size: Dp = 20.dp,
    tone: Color = Tokens.Amber,
    emptyTone: Color = Color(0xFFE7D9CC),
    onPick: ((Int) -> Unit)? = null
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        (1..5).forEach { i ->
            Box(
                modifier = if (onPick != null) {
                    Modifier.size(44.dp).clickable { onPick(i) }
                } else Modifier.size(size),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.foundation.Canvas(Modifier.size(size)) {
                    val p = Path()
                    val cx = this.size.width / 2f
                    val cy = this.size.height / 2f
                    val outer = this.size.minDimension * 0.48f
                    val inner = outer * 0.42f
                    for (k in 0 until 10) {
                        val r = if (k % 2 == 0) outer else inner
                        val a = Math.toRadians((-90 + k * 36).toDouble())
                        val x = cx + (r * kotlin.math.cos(a)).toFloat()
                        val y = cy + (r * kotlin.math.sin(a)).toFloat()
                        if (k == 0) p.moveTo(x, y) else p.lineTo(x, y)
                    }
                    p.close()
                    drawPath(p, if (i <= stars) tone else emptyTone)
                }
            }
        }
    }
}

/** 暖色填充输入框：无下划线、大圆角、聚焦描边 */
@Composable
fun AppField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else 5,
    enabled: Boolean = true,
    keyboard: androidx.compose.ui.text.input.KeyboardType = androidx.compose.ui.text.input.KeyboardType.Text,
    textSize: Int = 16,
    interaction: androidx.compose.foundation.interaction.MutableInteractionSource? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val focus = interaction ?: remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by focus.collectIsFocusedAsState()
    androidx.compose.foundation.text.BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = singleLine,
        maxLines = maxLines,
        enabled = enabled,
        textStyle = androidx.compose.ui.text.TextStyle(
            color = Tokens.Ink,
            fontSize = textSize.sp,
            fontWeight = FontWeight.Medium
        ),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(Tokens.Tomato),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = keyboard),
        interactionSource = focus,
        modifier = modifier
            .clip(RoundedCornerShape(Tokens.RBtn))
            .background(if (enabled) Tokens.SurfaceWarm else Tokens.SurfaceWarm.copy(alpha = 0.5f))
            .border(
                BorderStroke(1.4.dp, if (focused) Tokens.Tomato.copy(alpha = 0.55f) else Color.Transparent),
                RoundedCornerShape(Tokens.RBtn)
            )
            .padding(horizontal = 16.dp, vertical = if (singleLine) 15.dp else 11.dp),
        decorationBox = { inner ->
            Row(verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top) {
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) {
                        Text(placeholder, color = Tokens.InkFaint, fontSize = textSize.sp)
                    }
                    inner()
                }
                trailing?.invoke()
            }
        }
    )
}

/**
 * 底部浮层。
 *
 * 这里不用 ModalBottomSheet：它跑在独立的弹窗窗口里，键盘一弹出会改变窗口高度，
 * 反过来触发 sheet 自己的收起逻辑——输入框刚点中，整个弹层就没了，刚填的东西全丢。
 * 改成画在本应用窗口内的浮层，键盘交给 WindowInsets 统一避让，输入过程中弹层稳如老狗。
 */
@Composable
fun BottomPanel(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    // 返回键 / 右滑先关浮层，而不是把整个页面退掉
    BackHandler(enabled = true) { onDismiss() }
    Box(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.34f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onDismiss() }
        )
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .shadow(
                    24.dp,
                    RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                    ambientColor = Tokens.Shadow,
                    spotColor = Tokens.Shadow
                )
                .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                .background(Color.White)
                .verticalScroll(rememberScrollState())
                .padding(top = 9.dp)
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(bottom = 9.dp)
                    .width(38.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Tokens.InkFaint.copy(alpha = 0.28f))
            )
            content()
        }
    }
}
