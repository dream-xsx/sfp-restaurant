package com.cheffoodie.app.ui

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
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
private const val K_STAR = 1
private const val K_SHIELD = 2
private const val K_SLOW = 3
private const val K_MAGNET = 4
private const val K_BOMB = 5
private const val K_CHILI = 6
private const val K_RUSH = 7

/** 每关要接多少单 */
private fun catchGoal(level: Int): Int {
    val t = tuneOf(level)
    return 14 + t.tier * 9
}

/** 起始命数：前面松一点，往上收 */
private fun catchLives(level: Int): Int = (5 - tuneOf(level).tier / 2).coerceAtLeast(3)

@Composable
fun CatchOrderScreen(
    game: ArcadeGame,
    best: Int,
    bestLevel: Int,
    onRunOver: (Int, Int) -> Boolean,
    onBack: () -> Unit
) {
    var phase by remember { mutableStateOf(GamePhase.INTRO) }
    var level by remember { mutableIntStateOf(1) }
    var score by remember { mutableIntStateOf(0) }
    var caught by remember { mutableIntStateOf(0) }
    var rushCaught by remember { mutableIntStateOf(0) }
    var lives by remember { mutableIntStateOf(catchLives(1)) }
    var combo by remember { mutableIntStateOf(0) }
    var maxCombo by remember { mutableIntStateOf(0) }
    var items by remember { mutableStateOf(listOf<Drop>()) }
    var basketX by remember { mutableFloatStateOf(0.5f) }
    var runId by remember { mutableIntStateOf(0) }
    var isNew by remember { mutableStateOf(false) }
    var clearGain by remember { mutableStateOf("") }
    var slowMs by remember { mutableIntStateOf(0) }
    var magnetMs by remember { mutableIntStateOf(0) }
    var flash by remember { mutableIntStateOf(0) }

    fun startRun() {
        level = 1; score = 0; caught = 0; rushCaught = 0; lives = catchLives(1); combo = 0; maxCombo = 0
        items = emptyList(); basketX = 0.5f; slowMs = 0; magnetMs = 0
        isNew = false
        runId += 1
        phase = GamePhase.PLAY
    }

    fun nextLevel(lv: Int) {
        level = lv; caught = 0; rushCaught = 0; combo = 0; lives = catchLives(lv)
        items = emptyList(); slowMs = 0; magnetMs = 0
        runId += 1
        phase = GamePhase.PLAY
    }

    fun finish() {
        if (phase == GamePhase.OVER) return
        phase = GamePhase.OVER
        items = emptyList()
        isNew = onRunOver(score, level)
    }

    LaunchedEffect(runId) {
        if (phase != GamePhase.PLAY) return@LaunchedEffect
        var last = 0L
        var acc = 0.4f
        while (phase == GamePhase.PLAY) {
            withFrameNanos { now ->
                if (last == 0L) last = now
                val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                last = now
                val dtMs = (dt * 1000f).toInt()
                if (slowMs > 0) slowMs = (slowMs - dtMs).coerceAtLeast(0)
                if (magnetMs > 0) magnetMs = (magnetMs - dtMs).coerceAtLeast(0)

                val t = tuneOf(level)
                val slow = if (slowMs > 0) 0.55f else 1f
                acc -= dt
                if (acc <= 0f) {
                    acc = (0.86f / (t.speed * t.density)).coerceIn(0.22f, 0.95f)
                    val kind = rollKind(level, t.tier, t.breath)
                    val speed = (0.26f + t.tier * 0.032f + caught * 0.003f).coerceAtMost(0.70f)
                    items = items + Drop(
                        x = Random.nextFloat().coerceIn(0.1f, 0.9f),
                        y = 0f,
                        // 急单掉得快，但接住给双倍分，值得冒险挪一下锅
                        vy = if (kind == K_RUSH) (speed * 1.22f).coerceAtMost(0.88f) else speed,
                        kind = kind,
                        dish = Random.nextInt(4)
                    )
                }

                val half = if (magnetMs > 0) 0.23f else 0.155f
                val kept = ArrayList<Drop>(items.size)
                var addCatch = 0
                var addRush = 0
                var addStar = 0
                var lifeDelta = 0
                var breakCombo = false
                items.forEach { d ->
                    val ny = d.y + d.vy * slow * dt
                    if (ny >= 0.80f && d.y < 0.80f) {
                        val got = abs(d.x - basketX) <= half
                        if (!got) {
                            // 没接住：订单、急单和炸弹会掉命，道具漏了不罚
                            if (d.kind == K_DISH || d.kind == K_RUSH) { lifeDelta -= 1; breakCombo = true }
                        } else {
                            when (d.kind) {
                                K_DISH -> { addCatch += 1; breakCombo = false }
                                K_RUSH -> { addCatch += 1; addRush += 1; breakCombo = false }
                                K_STAR -> addStar += 8
                                K_SHIELD -> lifeDelta += 1
                                K_SLOW -> slowMs = 6000
                                K_MAGNET -> magnetMs = 8000
                                K_BOMB -> { lifeDelta -= 1; breakCombo = true }
                                K_CHILI -> breakCombo = true
                            }
                        }
                    } else if (ny < 1.05f) {
                        kept.add(d.copy(y = ny))
                    }
                }
                items = kept
                if (addCatch > 0) {
                    caught += addCatch
                    combo += addCatch
                    if (combo > maxCombo) maxCombo = combo
                    // 连击每 4 单多给一分；急单每单再翻一倍
                    score += addCatch + addCatch * (combo / 4) + addRush * 2
                }
                if (addRush > 0) rushCaught += addRush
                if (addStar > 0) score += addStar
                if (breakCombo) combo = 0
                if (lifeDelta != 0) {
                    lives = (lives + lifeDelta).coerceIn(0, catchLives(level) + 1)
                    if (lifeDelta < 0) flash += 1
                }
                if (lives <= 0) finish() else if (caught >= catchGoal(level)) {
                    clearGain = "接到 $caught 单"
                    phase = GamePhase.CLEAR
                }
            }
        }
    }

    GameScaffold(
        game = game,
        best = best,
        onBack = onBack,
        level = level,
        hud = {
            GameChip("第 $level 关", "$caught/${catchGoal(level)}", accent = game.accent)
            GameChip("分数", "$score")
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                repeat(catchLives(level)) { i ->
                    Box(
                        Modifier
                            .padding(end = 3.dp)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (i < lives) Tokens.Red else Tokens.Line)
                    )
                }
                if (lives > catchLives(level)) Text(" +${lives - catchLives(level)}", fontSize = 9.sp, color = Tokens.Red, fontWeight = FontWeight.Bold)
            }
        },
        overlay = when (phase) {
            GamePhase.CLEAR -> {
                {
                    LevelClearCard(level = level, gained = clearGain, accent = game.accent) {
                        nextLevel(level + 1)
                    }
                }
            }
            GamePhase.OVER -> {
                {
                    RunOverCard(
                        game = game,
                        title = "收摊了",
                        score = score,
                        level = level,
                        bestScore = best,
                        bestLevel = bestLevel,
                        isNew = isNew,
                        note = "最长连击 $maxCombo，这关接到 $caught 单" +
                            (if (rushCaught > 0) "（急单 $rushCaught）" else "") + "。",
                        onRetry = { startRun() },
                        onExit = onBack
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
                    .border(1.dp, Color(0xFFE5CEB2), RoundedCornerShape(Tokens.RCard))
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
                    val s = if (d.kind == K_DISH || d.kind == K_RUSH) 54.dp else 46.dp
                    Box(
                        Modifier
                            .offset(x = w * d.x - s / 2, y = h * d.y.coerceAtMost(0.98f))
                            .size(s)
                    ) {
                        when (d.kind) {
                            K_DISH -> Sprite(dishSpriteId(d.dish), Modifier.fillMaxSize())
                            // 急单：金色光圈裹一层，一眼认出值双倍
                            K_RUSH -> Sprite(
                                dishSpriteId(d.dish),
                                Modifier.fillMaxSize(),
                                glow = Color(0x66F5C542)
                            )
                            K_STAR, K_SHIELD, K_SLOW, K_MAGNET -> GameArt(Modifier.fillMaxSize(), zoom = 1.3f) { u ->
                                if (d.kind == K_STAR) starArt(u, Color(0xFFF5C542))
                                else boostArt(u, d.kind - 1)
                            }
                            K_BOMB -> GameArt(Modifier.fillMaxSize(), zoom = 1.3f) { u -> bombArt(u) }
                            else -> Sprite("chili", Modifier.fillMaxSize())
                        }
                    }
                }
                // 台面：给锅一个落点，别让它悬在空白里
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(96.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0x00E8CFAE), Color(0x55D9B98F))
                            )
                        )
                )
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(1.dp)
                        .offset(y = (-96).dp)
                        .background(Color(0x33C79B6C))
                )
                // 锅
                val potW = if (magnetMs > 0) 0.46f else 0.31f
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .offset(x = w * (basketX - 0.5f), y = (-22).dp)
                        .size(width = w * potW, height = w * potW * 0.94f),
                    contentAlignment = Alignment.Center
                ) {
                    Sprite(
                        "wok",
                        Modifier.fillMaxSize(),
                        // 最后一条命时闪烁提醒
                        alpha = if (flash % 2 == 0 && lives <= 1) 0.5f else 1f
                    )
                }
                // 道具生效的提示
                Row(
                    Modifier.align(Alignment.TopStart).padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (slowMs > 0) EffectPill("慢 ${(slowMs + 999) / 1000}", Color(0xFF7E5EA8))
                    if (magnetMs > 0) EffectPill("大锅 ${(magnetMs + 999) / 1000}", Color(0xFFE05C4A))
                }
            }
        }
        if (phase == GamePhase.INTRO) {
            LevelBanner(
                level = 1,
                goal = "接住 ${catchGoal(1)} 单",
                accent = game.accent,
                startLabel = "开工",
                onStart = { startRun() }
            )
        }
    }
}

@Composable
private fun EffectPill(text: String, color: Color) {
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
 * 掉落什么：订单为主，道具按关卡解锁。
 * 炸弹从第 4 关才开始出现，喘气关把道具率提上去、炸弹率压下来。
 */
private fun rollKind(level: Int, tier: Int, breath: Boolean): Int {
    val r = Random.nextFloat()
    val boost = if (breath) 0.06f else 0f
    // 第 2 关起偶尔来一单加急的：落得快、分数翻倍，喘气关更常见
    if (level >= 2 && Random.nextFloat() < if (breath) 0.11f else 0.08f) return K_RUSH
    // 惩罚道具比奖励晚一步出现，先让玩家尝到甜头
    if (level >= 4) {
        val bomb = if (breath) 0.04f else 0.07f + (tier - 1) * 0.012f
        if (r < bomb) return K_BOMB
    }
    if (level >= 3 && r < 0.10f) return K_CHILI
    if (level >= 2) {
        var edge = 0.08f + boost
        if (r < edge) return K_STAR
        edge += 0.06f + boost * 0.5f
        if (r < edge) return K_SHIELD
        if (level >= 5) {
            edge += 0.04f
            if (r < edge) return K_SLOW
        }
        if (level >= 7) {
            edge += 0.035f
            if (r < edge) return K_MAGNET
        }
    }
    return K_DISH
}
