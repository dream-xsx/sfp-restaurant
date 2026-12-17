package com.cheffoodie.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random
import com.cheffoodie.app.data.Sound

private const val H_GARLIC = 1
private const val H_GOLD = 2
private const val H_PEPPER = 3
private const val H_PEEK = 4

/** 洞里的东西：kind + token（token 变了就重放一次冒头动画） */
private data class Hole(val kind: Int, val token: Int)

enum class GamePhase { INTRO, PLAY, CLEAR, OVER }

/** 每关时长与目标：稍微放宽时长、抬高目标，过关不再一眨眼就到 */
private fun moleConfig(level: Int): Triple<Int, Int, Float> {
    val t = tuneOf(level)
    val ms = (38_000 * t.margin).toInt().coerceAtLeast(26_000)
    val goal = 30 + t.tier * 12
    val rate = (0.13f + t.tier * 0.028f).coerceAtMost(0.34f)
    return Triple(ms, goal, rate)
}

@Composable
fun TapGarlicScreen(
    game: ArcadeGame,
    best: Int,
    bestLevel: Int,
    assist: AssistBridge,
    soundOn: Boolean,
    onRunOver: (Int, Int) -> Boolean,
    onBack: () -> Unit
) {
    var phase by remember { mutableStateOf(GamePhase.INTRO) }
    var level by remember { mutableIntStateOf(1) }
    var score by remember { mutableIntStateOf(0) }
    var levelScore by remember { mutableIntStateOf(0) }
    var combo by remember { mutableIntStateOf(0) }
    var maxCombo by remember { mutableIntStateOf(0) }
    var garlicHit by remember { mutableIntStateOf(0) }
    var pepperHit by remember { mutableIntStateOf(0) }
    var goldHit by remember { mutableIntStateOf(0) }
    var leftMs by remember { mutableIntStateOf(30_000) }
    var feverMs by remember { mutableIntStateOf(0) }
    var holes by remember { mutableStateOf(List(9) { Hole(0, 0) }) }
    var stampAt by remember { mutableStateOf(List(9) { 0 }) }
    var stampText by remember { mutableStateOf(List(9) { "" }) }
    var runId by remember { mutableIntStateOf(0) }
    var isNew by remember { mutableStateOf(false) }
    var submitted by remember { mutableStateOf(false) }
    var clearGain by remember { mutableStateOf("") }
    // 这一局已经用掉搭子的助力了：每局只能复活一次
    var assistUsed by remember { mutableStateOf(false) }

    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val tune = tuneOf(level)
    val cfg = moleConfig(level)

    fun startRun() {
        level = 1; score = 0; levelScore = 0; combo = 0; maxCombo = 0
        garlicHit = 0; pepperHit = 0; goldHit = 0; feverMs = 0
        isNew = false; submitted = false
        leftMs = moleConfig(1).first
        holes = List(9) { Hole(0, 0) }
        stampAt = List(9) { 0 }
        stampText = List(9) { "" }
        assistUsed = false
        // 上一局没人应下来的求助别带进新的一局
        if (assist.state == "ok") assist.consume()
        runId += 1
        Sound.play(Sound.Cue.START, force = soundOn)
        phase = GamePhase.PLAY
    }

    fun startLevel(lv: Int) {
        level = lv
        levelScore = 0
        feverMs = 0
        leftMs = moleConfig(lv).first
        holes = List(9) { Hole(0, 0) }
        // 上一关没散掉的浮字别跟着进下一关
        stampAt = List(9) { 0 }
        stampText = List(9) { "" }
        runId += 1
        phase = GamePhase.PLAY
    }

    fun finish() {
        if (phase == GamePhase.OVER) return
        phase = GamePhase.OVER
        holes = List(9) { Hole(0, 0) }
        Sound.play(Sound.Cue.OVER, force = soundOn)
        isNew = onRunOver(score, level)
        submitted = true
    }

    /** 中途退出：按当前分数结算进榜 */
    fun exit() {
        if (!submitted && score > 0) onRunOver(score, level)
        submitted = true
        onBack()
    }

    /** 搭子点头了：时间补回来接着拍，洞里的东西清空不算漏 */
    fun revive() {
        leftMs = 15_000
        feverMs = 0
        holes = List(9) { Hole(0, 0) }
        stampAt = List(9) { 0 }
        stampText = List(9) { "" }
        phase = GamePhase.PLAY
    }

    LaunchedEffect(assist.state, phase) {
        if (phase != GamePhase.OVER || assistUsed || assist.state != "ok") return@LaunchedEffect
        assistUsed = true
        assist.consume()
        revive()
    }

    fun passLevel() {
        if (phase != GamePhase.PLAY) return
        phase = GamePhase.CLEAR
        clearGain = "本关 ${levelScore} 分"
        holes = List(9) { Hole(0, 0) }
        Sound.play(Sound.Cue.CLEAR, force = soundOn)
    }

    // 倒计时
    LaunchedEffect(phase, level, runId) {
        if (phase != GamePhase.PLAY) return@LaunchedEffect
        while (leftMs > 0 && phase == GamePhase.PLAY) {
            delay(100)
            leftMs = (leftMs - 100).coerceAtLeast(0)
            if (feverMs > 0) feverMs = (feverMs - 100).coerceAtLeast(0)
        }
        if (phase == GamePhase.PLAY && leftMs <= 0) {
            if (levelScore >= moleConfig(level).second) passLevel() else finish()
        }
    }

    // 冒头
    LaunchedEffect(phase, level, runId) {
        if (phase != GamePhase.PLAY) return@LaunchedEffect
        val t = tuneOf(level)
        while (phase == GamePhase.PLAY) {
            val stay = (830f / t.speed).toLong().coerceAtLeast(300L)
            val gap = (540f / (t.speed * t.density)).toLong().coerceAtLeast(180L)
            delay(gap)
            if (phase != GamePhase.PLAY) break

            val free = holes.indices.filter { holes[it].kind == 0 }
            if (free.isEmpty()) continue
            val count = if (t.tier >= 3 && Random.nextFloat() < 0.22f && free.size >= 2) 2 else 1
            val picks = free.shuffled().take(count)
            picks.forEach { i ->
                val pepperRate = moleConfig(level).third
                val peekRate = if (t.tier >= 1) (0.03f + (t.tier - 1) * 0.04f).coerceAtMost(0.18f) else 0f
                val roll = Random.nextFloat()
                val kind = when {
                    roll < pepperRate -> H_PEPPER
                    roll < pepperRate + peekRate -> H_PEEK
                    roll < pepperRate + peekRate + 0.05f -> H_GOLD
                    else -> H_GARLIC
                }
                val token = holes[i].token + 1
                holes = holes.toMutableList().also { it[i] = Hole(kind, token) }
                launch {
                    // 假动作只露一小下就缩回去，来不及点
                    delay(if (kind == H_PEEK) (stay * 0.45f).toLong() else stay)
                    if (holes[i].token == token) {
                        holes = holes.toMutableList().also { it[i] = Hole(0, token) }
                    }
                }
            }
        }
    }

    fun tap(i: Int) {
        if (phase != GamePhase.PLAY) return
        val h = holes[i]
        if (h.kind == 0) return
        holes = holes.toMutableList().also { it[i] = Hole(0, h.token) }
        val stampToken = stampAt[i] + 1
        when (h.kind) {
            H_GARLIC -> {
                garlicHit += 1
                combo += 1
                val base = 1 + if (combo % 5 == 0) 2 else 0
                val add = base * if (feverMs > 0) 2 else 1
                score += add
                levelScore += add
                stampText = stampText.toMutableList().also { it[i] = "+$add" }
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                Sound.play(Sound.Cue.HIT, force = soundOn)
            }
            H_GOLD -> {
                goldHit += 1
                combo += 1
                score += 6
                levelScore += 6
                stampText = stampText.toMutableList().also { it[i] = "+6" }
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                Sound.play(Sound.Cue.ITEM, force = soundOn)
            }
            H_PEPPER -> {
                pepperHit += 1
                combo = 0
                feverMs = 0
                score = (score - 3).coerceAtLeast(0)
                levelScore = (levelScore - 3).coerceAtLeast(0)
                stampText = stampText.toMutableList().also { it[i] = "-3" }
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                Sound.play(Sound.Cue.MISS, force = soundOn)
            }
            H_PEEK -> {
                // 假动作：缩回去的那一下才算数，点到了白点，断连击不扣分
                combo = 0
                stampText = stampText.toMutableList().also { it[i] = "空" }
            }
        }
        stampAt = stampAt.toMutableList().also { it[i] = stampToken }
        // 浮字自己散掉：不清理的话会一直贴在那儿
        scope.launch {
            delay(460)
            if (stampAt[i] == stampToken) {
                stampText = stampText.toMutableList().also { it[i] = "" }
            }
        }
        if (combo > maxCombo) maxCombo = combo
        // 每连中 6 下进一次狂拍，双倍分；被辣椒打断就立刻停
        if (h.kind != H_PEPPER && combo > 0 && combo % 6 == 0) feverMs = 6000
        if (levelScore >= moleConfig(level).second) passLevel()
    }

    GameScaffold(
        game = game,
        best = best,
        onBack = { exit() },
        level = if (phase == GamePhase.INTRO) 1 else level,
        hud = {
            GameChip("第 $level 关", "$levelScore/${cfg.second}", accent = game.accent)
            GameChip("分数", "$score")
            GameChip("剩余", "${(leftMs + 999) / 1000}s", alert = leftMs <= 8_000)
            Spacer(Modifier.weight(1f))
            if (feverMs > 0) GameChip("狂拍", "${(feverMs + 999) / 1000}s", accent = Tokens.Gold)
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
            GamePhase.CLEAR -> {
                {
                    LevelClearCard(level = level, gained = clearGain, accent = game.accent) {
                        startLevel(level + 1)
                    }
                }
            }
            GamePhase.OVER -> {
                {
                    RunOverCard(
                        game = game,
                        title = if (level <= 1) "蒜没拍够，手先酸了" else "拍到手抽筋",
                        score = score,
                        level = level,
                        bestScore = best,
                        bestLevel = bestLevel,
                        isNew = isNew,
                        note = "拍中 $garlicHit 颗蒜" +
                            (if (goldHit > 0) "、$goldHit 颗金蒜" else "") +
                            (if (pepperHit > 0) "，误碰 $pepperHit 次辣椒" else "") +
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
            MoleBoard(
                holes = holes,
                stampAt = stampAt,
                stampText = stampText,
                fever = feverMs > 0,
                accent = game.accent,
                modifier = Modifier.weight(1f)
            ) { tap(it) }
        }
        if (phase == GamePhase.INTRO) {
            LevelBanner(
                level = 1,
                goal = "金蒜别放过，辣椒是老板放的陷阱！${moleConfig(1).second} 分过关",
                accent = game.accent,
                title = "拍它！",
                startLabel = "抡起小手",
                onStart = { startRun() }
            )
        }
    }
}

@Composable
private fun MoleBoard(
    holes: List<Hole>,
    stampAt: List<Int>,
    stampText: List<String>,
    fever: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onTap: (Int) -> Unit
) {
    Box(modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(Tokens.RCard))
                .background(
                    Brush.verticalGradient(listOf(Color(0xFFF6E4CE), Color(0xFFEFD6B8)))
                )
                .border(1.dp, Color(0xFFE0C6A5), RoundedCornerShape(Tokens.RCard))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            for (r in 0..2) {
                Row(
                    Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    for (c in 0..2) {
                        val i = r * 3 + c
                        MoleHole(
                            hole = holes[i],
                            stamp = stampAt[i],
                            stampText = stampText[i],
                            fever = fever,
                            accent = accent,
                            modifier = Modifier.weight(1f)
                        ) { onTap(i) }
                    }
                }
            }
        }
    }
}

@Composable
private fun MoleHole(
    hole: Hole,
    stamp: Int,
    stampText: String,
    fever: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onTap: () -> Unit
) {
    val active = hole.kind != 0
    // 假动作只探出小半个身子，位置更靠下，眼睛是闭着的
    val peek = hole.kind == H_PEEK
    val rise by animateFloatAsState(if (active) 1f else 0f, tween(if (peek) 70 else 130), label = "rise")
    val sink = if (peek) 0.34f else 0f

    Box(
        modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFFE9D2B4).copy(alpha = 0.55f))
            .clickable { onTap() },
        contentAlignment = Alignment.Center
    ) {
        // 洞
        Box(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 9.dp, vertical = 12.dp)
                .clip(RoundedCornerShape(50))
                .background(
                    // 辣椒洞用红底，远处也能一眼看出"别拍"
                    if (hole.kind == H_PEPPER) {
                        Brush.verticalGradient(listOf(Color(0xFFE88B7A), Color(0xFFC05A4A)))
                    } else {
                        Brush.verticalGradient(listOf(Color(0xFFCBAE8C), Color(0xFFB69470)))
                    }
                )
        )
        // 冒出来的东西
        if (active) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(6.dp)
                    .offset(y = (28 * (1f - rise) + sink * 22).dp)
                    .scale(if (peek) 0.62f else rise)
            ) {
                when (hole.kind) {
                    H_GARLIC -> Sprite(
                        "garlic",
                        Modifier.fillMaxSize().padding(3.dp),
                        glow = if (fever) Color(0x4DFFD34D) else null
                    )
                    H_GOLD -> Sprite("garlic_gold", Modifier.fillMaxSize().padding(3.dp))
                    H_PEPPER -> Sprite("chili", Modifier.fillMaxSize().padding(3.dp))
                    else -> Sprite("garlic_peek", Modifier.fillMaxSize().padding(6.dp))
                }
            }
        }
        // 点中后的浮字
        AnimatedVisibility(
            visible = stamp > 0,
            enter = fadeIn(tween(60)) + scaleIn(tween(90), initialScale = 0.6f),
            exit = fadeOut(tween(320)),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Text(
                stampText,
                fontSize = 20.sp,
                fontWeight = FontWeight.Black,
                color = when {
                    stampText.startsWith("+") -> Tokens.Green
                    stampText.startsWith("-") -> Tokens.Red
                    else -> Tokens.InkFaint
                }
            )
        }
        if (hole.kind == H_PEPPER) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(Tokens.Red)
            )
        }
    }
}
