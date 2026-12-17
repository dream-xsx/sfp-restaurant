package com.cheffoodie.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cheffoodie.app.data.Sound
import kotlin.math.abs
import kotlin.random.Random

/** 掉下来的东西：x 是横向位置（0~1），y 是竖向进度（0~1） */
private data class Drop(
    val x: Float,
    val y: Float,
    val vy: Float,
    val kind: Int,
    val dish: Int = 0
)

private const val K_DISH = 0
private const val K_BIG = 1
private const val K_RUSH = 2
private const val K_STAR = 3
private const val K_SHIELD = 4
private const val K_SLOW = 5
private const val K_MAGNET = 6
private const val K_BOMB = 7
private const val K_CHILI = 8
private const val K_POTATO = 9          // 隐藏菜品：黄焖土豆

/** 单关无尽：命数固定，靠时间把难度堆上去，不靠减命 */
private const val CATCH_LIVES = 5

/** 撑到 90 秒难度摸顶，之后稳住 —— 无尽局也不能真让人看不到头 */
private const val HEAT_MS = 90_000f

/** 暴走模式：每吃一颗五角星叠一层，最高五层；每层刷新这段时间 */
private const val RAGE_MS = 7_000
private const val RAGE_MAX = 5

/**
 * 每样东西值多少分：道具各有各的价，隐藏菜黄焖土豆直接 100。
 * 模样也各不相同（光圈、角标数字、闪耀），扫一眼就知道值不值得挪锅。
 */
private fun dropScore(kind: Int): Int = when (kind) {
    K_DISH -> 10
    K_STAR -> 15
    K_BIG -> 20
    K_RUSH -> 30
    K_SHIELD -> 12
    K_SLOW -> 8
    K_MAGNET -> 8
    K_POTATO -> 100
    else -> 0
}

/** 分值档位的配色：角标和光圈共用 */
private fun tierColor(kind: Int): Color = when (kind) {
    K_STAR -> Color(0xFFC79A16)
    K_BIG -> Color(0xFFE07A2E)
    K_RUSH -> Color(0xFFC13F1B)
    K_POTATO -> Color(0xFFB8860B)
    K_SHIELD, K_SLOW, K_MAGNET -> Color(0xFF4E86A8)
    else -> Tokens.InkSoft
}

/** 是哪类拾取反馈：给动画和音效分色 */
private fun kindTone(kind: Int): Int = when (kind) {
    K_POTATO -> 4
    K_STAR -> 3
    K_SHIELD, K_SLOW, K_MAGNET -> 2
    K_BOMB, K_CHILI -> 1
    else -> 0
}

/** 接到的那一刻，在锅上方炸一下 */
private data class Spark(val x: Float, val tone: Int, val token: Int)

@Composable
fun CatchOrderScreen(
    game: ArcadeGame,
    best: Int,
    bestLevel: Int,
    assist: AssistBridge,
    soundOn: Boolean,
    onRunOver: (Int, Int) -> Boolean,
    onBack: () -> Unit
) {
    var phase by remember { mutableStateOf(GamePhase.INTRO) }
    var score by remember { mutableIntStateOf(0) }
    var caught by remember { mutableIntStateOf(0) }
    var bigCaught by remember { mutableIntStateOf(0) }
    var rushCaught by remember { mutableIntStateOf(0) }
    var potatoCaught by remember { mutableIntStateOf(0) }
    var lives by remember { mutableIntStateOf(CATCH_LIVES) }
    var combo by remember { mutableIntStateOf(0) }
    var maxCombo by remember { mutableIntStateOf(0) }
    var elapsedMs by remember { mutableIntStateOf(0) }
    var items by remember { mutableStateOf(listOf<Drop>()) }
    var basketX by remember { mutableFloatStateOf(0.5f) }
    var runId by remember { mutableIntStateOf(0) }
    var isNew by remember { mutableStateOf(false) }
    var submitted by remember { mutableStateOf(false) }
    var slowMs by remember { mutableIntStateOf(0) }
    var magnetMs by remember { mutableIntStateOf(0) }
    var flash by remember { mutableIntStateOf(0) }
    var popGain by remember { mutableIntStateOf(0) }
    var popToken by remember { mutableIntStateOf(0) }
    var spark by remember { mutableStateOf<Spark?>(null) }
    var assistUsed by remember { mutableStateOf(false) }
    // 暴走：层数 + 剩余时间
    var rageStack by remember { mutableIntStateOf(0) }
    var rageMs by remember { mutableIntStateOf(0) }
    // 黄焖土豆的闪耀相位（在组合作用域算好，绘制 lambda 里只读取数值）
    val potatoShine by rememberInfiniteTransition(label = "pt").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(280), RepeatMode.Reverse), label = "sp"
    )

    fun play(cue: Sound.Cue) = Sound.play(cue, force = soundOn)

    fun startRun() {
        score = 0; caught = 0; bigCaught = 0; rushCaught = 0; potatoCaught = 0
        lives = CATCH_LIVES; combo = 0; maxCombo = 0; elapsedMs = 0
        items = emptyList(); basketX = 0.5f; slowMs = 0; magnetMs = 0
        isNew = false; submitted = false; assistUsed = false; popGain = 0
        rageStack = 0; rageMs = 0; spark = null
        if (assist.state == "ok") assist.consume()
        runId += 1
        play(Sound.Cue.START)
        phase = GamePhase.PLAY
    }

    fun finish() {
        if (phase == GamePhase.OVER) return
        phase = GamePhase.OVER
        items = emptyList()
        rageMs = 0
        play(Sound.Cue.OVER)
        isNew = onRunOver(score, elapsedMs / 1000)
        submitted = true
    }

    /** 中途退出：按当前分数结算进榜，已经结算过就不重复 */
    fun exit() {
        if (!submitted && score > 0) onRunOver(score, elapsedMs / 1000)
        submitted = true
        onBack()
    }

    fun revive() {
        lives = CATCH_LIVES
        items = emptyList()
        phase = GamePhase.PLAY
        runId += 1
    }

    LaunchedEffect(assist.state, phase) {
        if (phase != GamePhase.OVER || assistUsed || assist.state != "ok") return@LaunchedEffect
        assistUsed = true
        assist.consume()
        revive()
    }

    LaunchedEffect(runId) {
        if (phase != GamePhase.PLAY) return@LaunchedEffect
        var last = 0L
        var acc = 0.45f
        while (phase == GamePhase.PLAY) {
            withFrameNanos { now ->
                if (last == 0L) last = now
                val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                last = now
                val dtMs = (dt * 1000f).toInt()
                elapsedMs += dtMs
                if (slowMs > 0) slowMs = (slowMs - dtMs).coerceAtLeast(0)
                if (magnetMs > 0) magnetMs = (magnetMs - dtMs).coerceAtLeast(0)
                if (rageMs > 0) {
                    rageMs = (rageMs - dtMs).coerceAtLeast(0)
                    if (rageMs == 0) rageStack = 0
                }

                val heat = (elapsedMs / HEAT_MS).coerceIn(0f, 1f)
                val slow = if (slowMs > 0) 0.55f else 1f
                // 暴走期间全场加速，层数越高越快
                val rush = if (rageMs > 0) 1f + rageStack * 0.13f else 1f

                acc -= dt
                if (acc <= 0f) {
                    acc = (0.82f - heat * 0.32f).coerceIn(0.40f, 0.90f)
                    val kind = rollKind(elapsedMs)
                    val base = 0.26f + heat * 0.30f
                    val speed = when (kind) {
                        K_POTATO -> 1.55f      // 黄焖土豆：全场最快
                        K_RUSH -> 1.28f
                        else -> 1f
                    }
                    items = items + Drop(
                        x = Random.nextFloat().coerceIn(0.1f, 0.9f),
                        y = 0f,
                        vy = (base * speed).coerceAtMost(0.95f),
                        kind = kind,
                        dish = Random.nextInt(4)
                    )
                }

                val half = if (magnetMs > 0) 0.23f else 0.155f
                val kept = ArrayList<Drop>(items.size)
                var plates = 0
                var bigs = 0
                var gainBase = 0
                var lifeDelta = 0
                var breakCombo = false
                var gotTone = -1
                items.forEach { d ->
                    val ny = d.y + d.vy * slow * rush * dt
                    if (ny >= 0.80f && d.y < 0.80f) {
                        val got = abs(d.x - basketX) <= half
                        if (!got) {
                            if (d.kind == K_DISH || d.kind == K_BIG || d.kind == K_RUSH || d.kind == K_POTATO) {
                                lifeDelta -= 1
                                breakCombo = true
                                gotTone = 1
                            }
                        } else {
                            when (d.kind) {
                                K_DISH, K_BIG, K_RUSH, K_POTATO -> {
                                    plates += 1
                                    if (d.kind == K_BIG) bigs += 1
                                    if (d.kind == K_RUSH) rushCaught += 1
                                    if (d.kind == K_POTATO) potatoCaught += 1
                                    gainBase += dropScore(d.kind)
                                }
                                K_STAR -> {
                                    gainBase += dropScore(d.kind)
                                    // 叠一层暴走，刷新时长
                                    rageStack = (rageStack + 1).coerceAtMost(RAGE_MAX)
                                    rageMs = RAGE_MS
                                }
                                K_SHIELD -> { lifeDelta += 1; gainBase += dropScore(d.kind) }
                                K_SLOW -> { slowMs = 6000; gainBase += dropScore(d.kind) }
                                K_MAGNET -> { magnetMs = 8000; gainBase += dropScore(d.kind) }
                                K_BOMB -> { lifeDelta -= 1; breakCombo = true }
                                K_CHILI -> breakCombo = true
                            }
                            if (gotTone < 0) gotTone = kindTone(d.kind)
                        }
                    } else if (ny < 1.05f) {
                        kept.add(d.copy(y = ny))
                    }
                }
                items = kept
                if (bigs > 0) bigCaught += bigs
                if (plates > 0) {
                    caught += plates
                    combo += plates
                    if (combo > maxCombo) maxCombo = combo
                }
                if (gainBase > 0) {
                    val comboMult = 1f + combo.coerceAtMost(20) / 20f
                    // 暴走时道具分数按层数翻倍：1 层 2 倍，5 层 6 倍
                    val rageMult = if (rageMs > 0) (1 + rageStack) else 1
                    val gain = (gainBase * comboMult * rageMult).toInt()
                    score += gain
                    popGain = gain
                    popToken += 1
                }
                if (gotTone >= 0) {
                    spark = Spark(basketX, gotTone, (spark?.token ?: 0) + 1)
                    // 每种拾取给一种音效
                    when (gotTone) {
                        1 -> play(Sound.Cue.MISS)
                        2 -> play(Sound.Cue.ITEM)
                        3 -> play(Sound.Cue.STAR)
                        4 -> play(Sound.Cue.POTATO)
                        else -> play(Sound.Cue.HIT)
                    }
                }
                if (breakCombo) combo = 0
                if (lifeDelta != 0) {
                    lives = (lives + lifeDelta).coerceIn(0, CATCH_LIVES)
                    if (lifeDelta < 0) flash += 1
                }
                if (lives <= 0) finish()
            }
        }
    }

    LaunchedEffect(popToken) {
        if (popToken > 0) {
            kotlinx.coroutines.delay(520)
            popGain = 0
        }
    }
    LaunchedEffect(spark) {
        if (spark != null) {
            kotlinx.coroutines.delay(460)
            spark = null
        }
    }

    GameScaffold(
        game = game,
        best = best,
        onBack = { exit() },
        hud = {
            GameChip("分数", "$score", accent = game.accent)
            GameChip("时间", fmtDur(elapsedMs / 1000))
            GameChip("接到", "$caught")
            if (potatoCaught > 0) GameChip("土豆", "$potatoCaught", accent = Color(0xFFB8860B))
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                repeat(CATCH_LIVES) { i ->
                    Box(
                        Modifier
                            .padding(end = 3.dp)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (i < lives) Tokens.Red else Tokens.Line)
                    )
                }
            }
            if (combo >= 3) {
                Text("x$combo", fontSize = 15.sp, fontWeight = FontWeight.Black, color = Tokens.Green)
            }
        },
        overlay = when (phase) {
            GamePhase.OVER -> {
                {
                    RunOverCard(
                        game = game,
                        title = "收摊咯",
                        score = score,
                        level = elapsedMs / 1000,
                        bestScore = best,
                        bestLevel = bestLevel,
                        isNew = isNew,
                        note = "哐哐吃了 $caught 单" +
                            (if (bigCaught > 0) "（大份 $bigCaught）" else "") +
                            (if (rushCaught > 0) "（加急 $rushCaught）" else "") +
                            (if (potatoCaught > 0) "（黄焖土豆 $potatoCaught）" else "") +
                            "，最长连击 $maxCombo。",
                        assist = if (assistUsed) null else assist,
                        onRetry = { startRun() },
                        onExit = { exit() }
                    )
                }
            }
            else -> null
        }
    ) {
        if (phase == GamePhase.PLAY || phase == GamePhase.CLEAR) {
            BoxWithConstraints(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(top = 2.dp)
                    .clip(RoundedCornerShape(Tokens.RCard))
                    .background(Brush.verticalGradient(listOf(Color(0xFFFDF1E2), Color(0xFFF6E3CB))))
                    .then(
                        if (rageMs > 0) {
                            // 暴走：整块屏幕边框闪烁
                            val t by rememberInfiniteTransition(label = "rage").animateFloat(
                                initialValue = 0.35f, targetValue = 1f,
                                animationSpec = infiniteRepeatable(tween(360, easing = LinearEasing), RepeatMode.Reverse),
                                label = "glow"
                            )
                            Modifier.border((3 * t).dp, Color(0xFFF5C542).copy(alpha = t), RoundedCornerShape(Tokens.RCard))
                        } else Modifier.border(1.dp, Color(0xFFE5CEB2), RoundedCornerShape(Tokens.RCard))
                    )
                    .then(
                        if (phase == GamePhase.PLAY) Modifier.pointerInput(phase) {
                            detectHorizontalDragGestures { change, amount ->
                                change.consume()
                                basketX = (basketX + amount / size.width).coerceIn(0.14f, 0.86f)
                            }
                        } else Modifier
                    )
            ) {
                val w: Dp = maxWidth
                val h: Dp = maxHeight
                // 掉落物
                items.forEach { d ->
                    val s = when (d.kind) {
                        K_BIG -> 64.dp
                        K_DISH, K_RUSH -> 54.dp
                        K_POTATO -> 62.dp
                        else -> 46.dp
                    }
                    Box(
                        Modifier
                            .offset(x = w * d.x - s / 2, y = h * d.y.coerceAtMost(0.98f))
                            .size(s)
                    ) {
                        when (d.kind) {
                            K_DISH -> Sprite(dishSpriteId(d.dish), Modifier.fillMaxSize())
                            K_BIG -> Sprite(dishSpriteId(d.dish), Modifier.fillMaxSize(), glow = Color(0x55F2994A))
                            K_RUSH -> Sprite(dishSpriteId(d.dish), Modifier.fillMaxSize(), glow = Color(0x88F5C542))
                            K_POTATO -> if (hasSprite("ct_potato")) {
                                // 黄焖土豆：奶油软萌素材 + 随相位呼吸的金色闪耀
                                Sprite(
                                    "ct_potato", Modifier.fillMaxSize(),
                                    glow = Color(0xFFF5C542).copy(alpha = 0.22f + 0.38f * potatoShine)
                                )
                            } else {
                                GameArt(Modifier.fillMaxSize(), zoom = 1.2f) { u ->
                                    potatoArt(u, sparkle = potatoShine)
                                }
                            }
                            K_SHIELD -> GameArt(Modifier.fillMaxSize(), zoom = 1.3f) { u -> boostArt(u, 1) }
                            K_SLOW -> GameArt(Modifier.fillMaxSize(), zoom = 1.3f) { u -> boostArt(u, 2) }
                            K_MAGNET -> GameArt(Modifier.fillMaxSize(), zoom = 1.3f) { u -> boostArt(u, 3) }
                            K_STAR -> if (hasSprite("ct_star")) {
                                Sprite("ct_star", Modifier.fillMaxSize(), glow = Color(0x66F5C542))
                            } else {
                                GameArt(Modifier.fillMaxSize(), zoom = 1.3f) { u -> starArt(u, Color(0xFFF5C542)) }
                            }
                            K_BOMB -> GameArt(Modifier.fillMaxSize(), zoom = 1.3f) { u -> bombArt(u) }
                            else -> if (hasSprite("ct_chili")) {
                                Sprite("ct_chili", Modifier.fillMaxSize())
                            } else {
                                Sprite("chili", Modifier.fillMaxSize())
                            }
                        }
                        val v = dropScore(d.kind)
                        if (v > 0) {
                            Text(
                                "$v",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black,
                                color = tierColor(d.kind),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .offset(x = 5.dp, y = 3.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White.copy(alpha = 0.94f))
                                    .border(1.dp, tierColor(d.kind).copy(alpha = 0.4f), RoundedCornerShape(50))
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                // 台面
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(96.dp)
                        .background(Brush.verticalGradient(listOf(Color(0x00E8CFAE), Color(0x55D9B98F))))
                )
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(1.dp)
                        .offset(y = (-96).dp)
                        .background(Color(0x33C79B6C))
                )
                // 接单的胖孩子（原来的锅）
                val catcherW = if (magnetMs > 0) 0.46f else 0.31f
                val catcherAlpha = if (flash % 2 == 0 && lives <= 1) 0.5f else 1f
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .offset(x = w * (basketX - 0.5f), y = (-22).dp)
                        .size(width = w * catcherW, height = w * catcherW * 0.94f),
                    contentAlignment = Alignment.Center
                ) {
                    val hasFatBoy = hasSprite("ct_fatboy")
                    if (hasFatBoy) {
                        Sprite("ct_fatboy", Modifier.fillMaxSize(), alpha = catcherAlpha)
                    } else {
                        GameArt(Modifier.fillMaxSize(), zoom = 1.35f) { u ->
                            fatBoyArt(u, Face.HAPPY, glow = rageMs > 0)
                        }
                    }
                }
                // 接到时的炸裂光圈
                spark?.let { sp ->
                    val p = remember(sp.token) { Animatable(0f) }
                    LaunchedEffect(sp.token) {
                        p.snapTo(0f)
                        p.animateTo(1f, tween(430, easing = LinearEasing))
                    }
                    val fade = (1f - p.value).coerceIn(0f, 1f)
                    val color = when (sp.tone) {
                        1 -> Tokens.Red
                        2 -> Color(0xFF4E86A8)
                        3 -> Color(0xFFF5C542)
                        4 -> Color(0xFFB8860B)
                        else -> Color(0xFF6FA85E)
                    }
                    GameArt(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .offset(x = w * (sp.x - 0.5f), y = (-90).dp)
                            .size(96.dp)
                    ) { u ->
                        drawCircle(color.copy(alpha = 0.4f * fade), radius = (14f + p.value * 34f) * u, center = Offset(50f * u, 50f * u))
                        drawCircle(color.copy(alpha = 0.7f * fade), radius = (8f + p.value * 18f) * u, center = Offset(50f * u, 50f * u), style = Stroke(2f * u))
                    }
                }
                // 分数飘字
                if (popGain > 0) {
                    Text(
                        "+$popGain",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Black,
                        color = if (rageMs > 0) Color(0xFFD98A0B) else Tokens.TomatoDeep,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .offset(x = w * (basketX - 0.5f), y = (-110).dp)
                    )
                }
                // 暴走艺术字
                if (rageMs > 0) {
                    Text(
                        "暴走模式 x$rageStack",
                        fontSize = (26 + rageStack * 2).sp,
                        fontStyle = FontStyle.Italic,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFFFFF6C8),
                        style = TextStyle(
                            shadow = Shadow(color = Color(0xFFC2410C), blurRadius = 12f, offset = androidx.compose.ui.geometry.Offset(2f, 3f)),
                            drawStyle = Stroke(width = 5f)
                        ),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 6.dp)
                            .graphicsLayer(rotationZ = -7f, scaleX = 1.05f, scaleY = 1.05f)
                    )
                }
                // 生效中的道具
                Row(
                    Modifier.align(Alignment.TopStart).padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (slowMs > 0) EffectPill("慢 ${(slowMs + 999) / 1000}", Color(0xFF7E5EA8))
                    if (magnetMs > 0) EffectPill("大胃口 ${(magnetMs + 999) / 1000}", Color(0xFFE05C4A))
                    if (rageMs > 0) EffectPill("暴走 ${(rageMs + 999) / 1000}s", Color(0xFFC2410C))
                }
            }
        }
        if (phase == GamePhase.INTRO) {
            LevelBanner(
                level = 1,
                goal = "5 条命管够 · 星星能让人上头",
                accent = game.accent,
                title = "哐哐开吃",
                hideTag = true,
                startLabel = "开吃！",
                onStart = { startRun() }
            )
        }
    }
}

@Composable
internal fun EffectPill(text: String, color: Color) {
    Text(
        text,
        fontSize = 9.5.sp,
        fontWeight = FontWeight.Bold,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(Tokens.RChip))
            .background(Color.White.copy(alpha = 0.86f))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    )
}

/**
 * 掉什么：五角星概率压低了，攒着叠暴走；黄焖土豆偶尔冒出来。
 * 头 12 秒不扔炸弹辣椒，先让人尝到甜头。
 */
private fun rollKind(elapsedMs: Int): Int {
    if (elapsedMs < 12_000) {
        val r = Random.nextFloat()
        return when {
            r < 0.05f -> K_STAR              // 从 0.12 压到 0.05
            r < 0.26f -> K_BIG
            r < 0.30f -> K_POTATO
            else -> K_DISH
        }
    }
    val heat = (elapsedMs / HEAT_MS).coerceIn(0f, 1f)
    val table = arrayOf(
        intArrayOf(K_DISH, (46f - heat * 26f).toInt()),
        intArrayOf(K_BIG, (10f + heat * 15f).toInt()),
        intArrayOf(K_RUSH, (4f + heat * 12f).toInt()),
        intArrayOf(K_STAR, 4),                          // 从 9 压到 4
        intArrayOf(K_POTATO, 3),                        // 隐藏菜，稀有
        intArrayOf(K_SHIELD, 5),
        intArrayOf(K_SLOW, 4),
        intArrayOf(K_MAGNET, 3),
        intArrayOf(K_BOMB, (6f + heat * 6f).toInt()),
        intArrayOf(K_CHILI, 7)
    )
    var total = 0
    table.forEach { total += it[1] }
    var r = Random.nextInt(total)
    for (row in table) {
        r -= row[1]
        if (r < 0) return row[0]
    }
    return K_DISH
}
