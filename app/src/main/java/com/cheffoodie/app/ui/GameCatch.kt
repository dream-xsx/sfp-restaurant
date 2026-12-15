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
private const val K_BIG = 1
private const val K_RUSH = 2
private const val K_STAR = 3
private const val K_SHIELD = 4
private const val K_SLOW = 5
private const val K_MAGNET = 6
private const val K_BOMB = 7
private const val K_CHILI = 8

/** 单关无尽：命数固定，靠时间把难度堆上去，不靠减命 */
private const val CATCH_LIVES = 5

/** 撑到 90 秒难度摸顶，之后稳住 —— 无尽局也不能真让人看不到头 */
private const val HEAT_MS = 90_000f

/**
 * 每样东西值多少分：10 / 15 / 20 / 30 四档，工具不占分。
 * 分值不同，模样也各不相同（大小、光圈、角标数字），扫一眼就知道值不值得挪锅。
 */
private fun dropScore(kind: Int): Int = when (kind) {
    K_DISH -> 10
    K_STAR -> 15
    K_BIG -> 20
    K_RUSH -> 30
    else -> 0
}

/** 分值档位的配色：角标和光圈共用 */
private fun tierColor(kind: Int): Color = when (kind) {
    K_STAR -> Color(0xFFC79A16)
    K_BIG -> Color(0xFFE07A2E)
    K_RUSH -> Color(0xFFC13F1B)
    else -> Tokens.InkSoft
}

@Composable
fun CatchOrderScreen(
    game: ArcadeGame,
    best: Int,
    bestLevel: Int,
    assist: AssistBridge,
    onRunOver: (Int, Int) -> Boolean,
    onBack: () -> Unit
) {
    var phase by remember { mutableStateOf(GamePhase.INTRO) }
    var score by remember { mutableIntStateOf(0) }
    var caught by remember { mutableIntStateOf(0) }
    var bigCaught by remember { mutableIntStateOf(0) }
    var rushCaught by remember { mutableIntStateOf(0) }
    var lives by remember { mutableIntStateOf(CATCH_LIVES) }
    var combo by remember { mutableIntStateOf(0) }
    var maxCombo by remember { mutableIntStateOf(0) }
    var elapsedMs by remember { mutableIntStateOf(0) }
    var items by remember { mutableStateOf(listOf<Drop>()) }
    var basketX by remember { mutableFloatStateOf(0.5f) }
    var runId by remember { mutableIntStateOf(0) }
    var isNew by remember { mutableStateOf(false) }
    var slowMs by remember { mutableIntStateOf(0) }
    var magnetMs by remember { mutableIntStateOf(0) }
    var flash by remember { mutableIntStateOf(0) }
    // 刚接到的那一下加了多少分，飘一下就散
    var popGain by remember { mutableIntStateOf(0) }
    var popToken by remember { mutableIntStateOf(0) }
    var assistUsed by remember { mutableStateOf(false) }

    fun startRun() {
        score = 0; caught = 0; bigCaught = 0; rushCaught = 0; lives = CATCH_LIVES
        combo = 0; maxCombo = 0; elapsedMs = 0
        items = emptyList(); basketX = 0.5f; slowMs = 0; magnetMs = 0
        isNew = false; assistUsed = false; popGain = 0
        // 上一局没人应下来的求助别带进新的一局
        if (assist.state == "ok") assist.consume()
        runId += 1
        phase = GamePhase.PLAY
    }

    fun finish() {
        if (phase == GamePhase.OVER) return
        phase = GamePhase.OVER
        items = emptyList()
        // 单关局把「关卡」这一栏当坚持的秒数用，榜单上也显示成时长
        isNew = onRunOver(score, elapsedMs / 1000)
    }

    /** 搭子点头了：这条命补满，台面上清空，接着接单 */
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

                val heat = (elapsedMs / HEAT_MS).coerceIn(0f, 1f)
                val slow = if (slowMs > 0) 0.55f else 1f

                // 出单越来越密
                acc -= dt
                if (acc <= 0f) {
                    acc = (0.82f - heat * 0.32f).coerceIn(0.40f, 0.90f)
                    val kind = rollKind(elapsedMs)
                    val base = 0.26f + heat * 0.30f
                    items = items + Drop(
                        x = Random.nextFloat().coerceIn(0.1f, 0.9f),
                        y = 0f,
                        // 加急单落得比谁都快，所以它值 30
                        vy = (if (kind == K_RUSH) base * 1.28f else base).coerceAtMost(0.88f),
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
                items.forEach { d ->
                    val ny = d.y + d.vy * slow * dt
                    if (ny >= 0.80f && d.y < 0.80f) {
                        val got = abs(d.x - basketX) <= half
                        if (!got) {
                            // 订单掉地上掉命，道具掉了不罚
                            if (d.kind == K_DISH || d.kind == K_BIG || d.kind == K_RUSH) {
                                lifeDelta -= 1
                                breakCombo = true
                            }
                        } else {
                            when (d.kind) {
                                // 分值统一走 dropScore，别在这儿再写一遍数字
                                K_DISH, K_BIG, K_RUSH -> {
                                    plates += 1
                                    if (d.kind == K_BIG) bigs += 1
                                    if (d.kind == K_RUSH) rushCaught += 1
                                    gainBase += dropScore(d.kind)
                                }
                                K_STAR -> gainBase += dropScore(d.kind)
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
                if (bigs > 0) bigCaught += bigs
                if (plates > 0) {
                    caught += plates
                    combo += plates
                    if (combo > maxCombo) maxCombo = combo
                }
                if (gainBase > 0) {
                    // 连击最高把每一分翻成两分，接得越顺越值钱
                    val mult = 1f + combo.coerceAtMost(20) / 20f
                    val gain = (gainBase * mult).toInt()
                    score += gain
                    popGain = gain
                    popToken += 1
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

    // 加分浮字散掉
    LaunchedEffect(popToken) {
        if (popToken > 0) {
            kotlinx.coroutines.delay(520)
            popGain = 0
        }
    }

    GameScaffold(
        game = game,
        best = best,
        onBack = onBack,
        hud = {
            GameChip("分数", "$score", accent = game.accent)
            GameChip("时间", fmtDur(elapsedMs / 1000))
            GameChip("接到", "$caught")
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
                Text(
                    "x$combo",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Black,
                    color = Tokens.Green
                )
            }
        },
        overlay = when (phase) {
            GamePhase.OVER -> {
                {
                    RunOverCard(
                        game = game,
                        title = "收摊了",
                        score = score,
                        level = elapsedMs / 1000,
                        bestScore = best,
                        bestLevel = bestLevel,
                        isNew = isNew,
                        note = "接到 $caught 单" +
                            (if (bigCaught > 0) "（大份 $bigCaught）" else "") +
                            (if (rushCaught > 0) "（加急 $rushCaught）" else "") +
                            "，最长连击 $maxCombo。",
                        assist = if (assistUsed) null else assist,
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
                    val s = when (d.kind) {
                        K_BIG -> 64.dp
                        K_DISH, K_RUSH -> 54.dp
                        else -> 46.dp
                    }
                    Box(
                        Modifier
                            .offset(x = w * d.x - s / 2, y = h * d.y.coerceAtMost(0.98f))
                            .size(s)
                    ) {
                        when (d.kind) {
                            K_DISH -> Sprite(dishSpriteId(d.dish), Modifier.fillMaxSize())
                            // 大份：个头先大一圈，暖光圈兜住，20 分写在角上
                            K_BIG -> Sprite(
                                dishSpriteId(d.dish),
                                Modifier.fillMaxSize(),
                                glow = Color(0x55F2994A)
                            )
                            // 加急：金圈裹着，比大份还急眼
                            K_RUSH -> Sprite(
                                dishSpriteId(d.dish),
                                Modifier.fillMaxSize(),
                                glow = Color(0x88F5C542)
                            )
                            K_SHIELD -> GameArt(Modifier.fillMaxSize(), zoom = 1.3f) { u -> boostArt(u, 1) }
                            K_SLOW -> GameArt(Modifier.fillMaxSize(), zoom = 1.3f) { u -> boostArt(u, 2) }
                            K_MAGNET -> GameArt(Modifier.fillMaxSize(), zoom = 1.3f) { u -> boostArt(u, 3) }
                            K_STAR -> GameArt(Modifier.fillMaxSize(), zoom = 1.3f) { u ->
                                starArt(u, Color(0xFFF5C542))
                            }
                            K_BOMB -> GameArt(Modifier.fillMaxSize(), zoom = 1.3f) { u -> bombArt(u) }
                            else -> Sprite("chili", Modifier.fillMaxSize())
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
                                    .border(
                                        1.dp,
                                        tierColor(d.kind).copy(alpha = 0.4f),
                                        RoundedCornerShape(50)
                                    )
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            )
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
                // 刚接到的分数，在锅上方飘一下
                if (popGain > 0) {
                    Text(
                        "+$popGain",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Black,
                        color = Tokens.TomatoDeep,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .offset(x = w * (basketX - 0.5f), y = (-110).dp)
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
                goal = "$CATCH_LIVES 条命 · 越撑越难",
                accent = game.accent,
                title = "开摊",
                hideTag = true,
                startLabel = "开工",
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
 * 掉什么：按权重抽，越撑到后面低分的普通单越少、20 跟 30 分的越多。
 * 头 12 秒不扔炸弹辣椒，先让人尝到甜头。
 */
private fun rollKind(elapsedMs: Int): Int {
    if (elapsedMs < 12_000) {
        val r = Random.nextFloat()
        return when {
            r < 0.12f -> K_STAR
            r < 0.30f -> K_BIG
            else -> K_DISH
        }
    }
    val heat = (elapsedMs / HEAT_MS).coerceIn(0f, 1f)
    val table = arrayOf(
        intArrayOf(K_DISH, (44f - heat * 26f).toInt()),
        intArrayOf(K_BIG, (10f + heat * 15f).toInt()),
        intArrayOf(K_RUSH, (4f + heat * 12f).toInt()),
        intArrayOf(K_STAR, 9),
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
