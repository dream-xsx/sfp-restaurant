package com.cheffoodie.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import com.cheffoodie.app.data.Sound
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * 层级 → 食材，顺序按「越合越大、越合越贵」排清楚，避免上下级看混：
 * 1 蒜 → 2 葱 → 3 蛋 → 4 肉 → 5 虾 → 6 蟹 → 7 鲍鱼 → 8 整鱼 → 9 海参 → 10 和牛 → 11 大龙虾
 */
private val POT_LABELS = listOf("蒜", "葱", "蛋", "肉", "虾", "蟹", "鲍鱼", "整鱼", "海参", "和牛", "大龙虾")
private const val MAX_LEVEL = 11

/** 稀有度：5 级起值得庆祝，11 级大龙虾要给一场烟花 */
private fun rareRank(level: Int): Int = when {
    level >= MAX_LEVEL -> 4
    level >= 9 -> 3
    level >= 7 -> 2
    level >= 5 -> 1
    else -> 0
}

private val RARE_WORDS = mapOf(
    5 to "虾来了", 6 to "螃蟹！", 7 to "鲍鱼", 8 to "整鱼上桌",
    9 to "海参", 10 to "和牛！", 11 to "大龙虾！"
)

/**
 * 每关的目标分。首关抬到 180，后面每档再多一截 —— 过关不再几十步就到。
 */
private fun mergeGoal(level: Int): Int = 180 + tuneOf(level).tier * 150

/** 一步的结果：新棋盘、得分、本步新合成的最高等级、合成次数、每个新合成格子的下标与等级 */
private data class SlideResult(
    val board: IntArray,
    val gain: Int,
    val topMade: Int,
    val merges: Int,
    val merged: List<Pair<Int, Int>> = emptyList()
)

/** 一行挤完后的结果；mergedAt 记录这一行里哪些输出位置是新合出来的（位置 → 等级） */
private data class LineResult(
    val cells: List<Int>,
    val gain: Int,
    val bestMade: Int,
    val merges: Int,
    val mergedAt: List<Pair<Int, Int>> = emptyList()
)

private fun mergeLine(vals: List<Int>): LineResult {
    val nums = vals.filter { it > 0 }
    val out = ArrayList<Int>(4)
    val mergedAt = ArrayList<Pair<Int, Int>>()
    var gain = 0
    var bestMade = 0
    var merges = 0
    var i = 0
    while (i < nums.size) {
        if (i + 1 < nums.size && nums[i] == nums[i + 1] && nums[i] < MAX_LEVEL) {
            val nv = nums[i] + 1
            mergedAt.add(out.size to nv)
            out.add(nv)
            gain += (1 shl nv)
            bestMade = max(bestMade, nv)
            merges += 1
            i += 2
        } else {
            out.add(nums[i])
            i += 1
        }
    }
    while (out.size < 4) out.add(0)
    return LineResult(out, gain, bestMade, merges, mergedAt)
}

/** dir: 0 左 1 右 2 上 3 下 */
private fun slide(board: IntArray, dir: Int): SlideResult {
    val nb = IntArray(16)
    var gain = 0
    var topMade = 0
    var merges = 0
    val merged = ArrayList<Pair<Int, Int>>()
    fun idxOf(line: Int, pos: Int): Int = when (dir) {
        0 -> line * 4 + pos
        1 -> line * 4 + (3 - pos)
        2 -> pos * 4 + line
        else -> (3 - pos) * 4 + line
    }
    for (i in 0..3) {
        val line = List(4) { j ->
            when (dir) {
                0 -> board[i * 4 + j]
                1 -> board[i * 4 + (3 - j)]
                2 -> board[j * 4 + i]
                else -> board[(3 - j) * 4 + i]
            }
        }
        val r = mergeLine(line)
        gain += r.gain
        topMade = max(topMade, r.bestMade)
        merges += r.merges
        for (j in 0..3) nb[idxOf(i, j)] = r.cells[j]
        r.mergedAt.forEach { (pos, level) -> merged.add(idxOf(i, pos) to level) }
    }
    return SlideResult(nb, gain, topMade, merges, merged)
}

private fun spawn(board: IntArray): Int {
    val empty = board.indices.filter { board[it] == 0 }
    if (empty.isEmpty()) return -1
    val idx = empty[Random.nextInt(empty.size)]
    board[idx] = if (Random.nextInt(100) < 84) 1 else 2
    return idx
}

private fun stuck(board: IntArray): Boolean {
    if (board.any { it == 0 }) return false
    for (r in 0..3) for (c in 0..3) {
        val v = board[r * 4 + c]
        if (c < 3 && board[r * 4 + c + 1] == v) return false
        if (r < 3 && board[(r + 1) * 4 + c] == v) return false
    }
    return true
}

private fun topLevel(board: IntArray): Int = board.maxOrNull() ?: 1

/** 某一步里刚合成出来的格子：cell 下标 + 合成后的等级 + token（用于重放动画） */
private data class MergeFx(val cell: Int, val level: Int, val token: Int)

@Composable
fun MergePotScreen(
    game: ArcadeGame,
    best: Int,
    bestLevel: Int,
    assist: AssistBridge,
    soundOn: Boolean,
    onRunOver: (Int, Int) -> Boolean,
    onBack: () -> Unit
) {
    var board by remember { mutableStateOf(IntArray(16)) }
    var score by remember { mutableIntStateOf(0) }
    var levelScore by remember { mutableIntStateOf(0) }
    var level by remember { mutableIntStateOf(1) }
    var phase by remember { mutableStateOf(GamePhase.INTRO) }
    var isNew by remember { mutableStateOf(false) }
    var burstLevel by remember { mutableIntStateOf(0) }
    var burstToken by remember { mutableIntStateOf(0) }
    var clearGain by remember { mutableStateOf("") }
    var chainPop by remember { mutableIntStateOf(0) }
    var submitted by remember { mutableStateOf(false) }
    // 达标但刚好合出稀有食材：等奖励演完再过关，别让结算卡把它盖住
    var pendingClear by remember { mutableStateOf(false) }
    // 这一局已经用掉搭子的助力了：每局只能复活一次
    var assistUsed by remember { mutableStateOf(false) }
    // 本步刚合成的格子（用于逐格弹跳/光圈特效）与进化链图鉴
    var mergeFx by remember { mutableStateOf<List<MergeFx>>(emptyList()) }
    var fxToken by remember { mutableIntStateOf(0) }
    var showChain by remember { mutableStateOf(false) }

    val haptic = LocalHapticFeedback.current

    fun boardSetup() {
        val b = IntArray(16)
        spawn(b); spawn(b)
        board = b
    }

    fun startRun() {
        score = 0; levelScore = 0; level = 1
        isNew = false; submitted = false
        burstLevel = 0; chainPop = 0; pendingClear = false
        mergeFx = emptyList()
        assistUsed = false
        // 上一局没人应下来的求助别带进新的一局
        if (assist.state == "ok") assist.consume()
        boardSetup()
        Sound.play(Sound.Cue.START, force = soundOn)
        phase = GamePhase.PLAY
    }

    fun nextLevel(lv: Int) {
        level = lv
        levelScore = 0
        burstLevel = 0; chainPop = 0; pendingClear = false
        mergeFx = emptyList()
        boardSetup()
        phase = GamePhase.PLAY
    }

    fun finish() {
        pendingClear = false
        phase = GamePhase.OVER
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

    /** 搭子点头了：锅满了动不了，把里头最小的四样舀出来，盘面就又能转了 */
    fun revive() {
        val b = board.copyOf()
        b.indices.filter { b[it] > 0 }.sortedBy { b[it] }.take(4).forEach { b[it] = 0 }
        board = b
        burstLevel = 0
        mergeFx = emptyList()
        chainPop = 0
        pendingClear = false
        phase = GamePhase.PLAY
    }

    LaunchedEffect(assist.state, phase) {
        if (phase != GamePhase.OVER || assistUsed || assist.state != "ok") return@LaunchedEffect
        assistUsed = true
        assist.consume()
        revive()
    }

    fun play(dir: Int) {
        if (phase != GamePhase.PLAY) return
        val r = slide(board, dir)
        val nb = r.board
        if (nb.contentEquals(board)) return
        spawn(nb)
        board = nb
        // 一步里合多次给连锁分，鼓励「一排全清」而不是慢慢凑
        val comboGain = if (r.merges >= 2) (r.merges - 1) * 4 else 0
        if (r.gain > 0 || comboGain > 0) {
            score += r.gain + comboGain
            levelScore += r.gain + comboGain
            if (r.merges >= 2) chainPop = r.merges
        }
        // 每一次合成都给格子级特效 + 音效；5 级以上再额外放一轮稀有庆祝
        if (r.merged.isNotEmpty()) {
            fxToken += 1
            mergeFx = r.merged.map { (cell, lv) -> MergeFx(cell, lv, fxToken) }
            Sound.play(Sound.Cue.MERGE, force = soundOn)
        }
        // 只有这一步真的新合出稀有食材才庆祝；盘子里已有的不再反复放烟花
        if (r.topMade >= 5) {
            burstLevel = r.topMade
            burstToken += 1
            when {
                r.topMade >= MAX_LEVEL -> haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                r.topMade >= 7 -> haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
        if (stuck(nb)) {
            finish()
        } else if (levelScore >= mergeGoal(level)) {
            if (burstLevel > 0) {
                pendingClear = true
            } else {
                clearGain = "本关 ${levelScore} 分"
                Sound.play(Sound.Cue.CLEAR, force = soundOn)
                phase = GamePhase.CLEAR
            }
        }
    }

    LaunchedEffect(fxToken) {
        if (fxToken > 0) {
            delay(480)
            mergeFx = emptyList()
        }
    }

    LaunchedEffect(burstToken) {
        if (burstToken > 0) {
            delay(if (burstLevel >= MAX_LEVEL) 1600 else 1100)
            burstLevel = 0
        }
    }

    LaunchedEffect(chainPop) {
        if (chainPop > 0) {
            delay(1100)
            chainPop = 0
        }
    }

    // 奖励演完，再把过关卡端上来
    LaunchedEffect(burstLevel, pendingClear) {
        if (burstLevel == 0 && pendingClear) {
            delay(220)
            clearGain = "本关 ${levelScore} 分"
            pendingClear = false
            if (phase == GamePhase.PLAY) phase = GamePhase.CLEAR
        }
    }

    GameScaffold(
        game = game,
        best = best,
        onBack = { exit() },
        level = level,
        hud = {
            GameChip("第 $level 关", "$levelScore/${mergeGoal(level)}", accent = game.accent)
            GameChip("分数", "$score")
            GameChip("最高", POT_LABELS[(topLevel(board) - 1).coerceIn(0, MAX_LEVEL - 1)])
            Box(
                Modifier
                    .clip(RoundedCornerShape(Tokens.RChip))
                    .background(Color.White)
                    .border(1.dp, game.accent.copy(alpha = 0.4f), RoundedCornerShape(Tokens.RChip))
                    .clickable { showChain = true }
                    .padding(horizontal = 9.dp, vertical = 8.dp)
            ) {
                Text("进化链", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = game.accent)
            }
            Spacer(Modifier.weight(1f))
            if (chainPop >= 2 && burstLevel == 0) {
                Text("连锁 x$chainPop", fontSize = 12.sp, color = game.accent, fontWeight = FontWeight.Bold)
            }
        },
        overlay = when {
            showChain -> {
                { MergeChainSheet(game = game, currentTop = topLevel(board), onClose = { showChain = false }) }
            }
            phase == GamePhase.CLEAR -> {
                {
                    LevelClearCard(level = level, gained = clearGain, accent = game.accent) {
                        nextLevel(level + 1)
                    }
                }
            }
            phase == GamePhase.OVER -> {
                {
                    RunOverCard(
                        game = game,
                        title = "盘子满得放不下了",
                        score = score,
                        level = level,
                        bestScore = best,
                        bestLevel = bestLevel,
                        isNew = isNew,
                        note = "最高叠到「${POT_LABELS[(topLevel(board) - 1).coerceIn(0, MAX_LEVEL - 1)]}」。",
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
            Box(Modifier.weight(1f)) {
                PotBoard(board = board, fx = mergeFx, enabled = phase == GamePhase.PLAY, modifier = Modifier.fillMaxSize()) { play(it) }
                if (burstLevel > 0) MergeBurst(level = burstLevel, token = burstToken, accent = game.accent)
            }
        }
        if (phase == GamePhase.INTRO) {
            LevelBanner(
                level = 1,
                goal = "一样一样的凑，凑到 ${mergeGoal(1)} 分捞大龙虾",
                accent = game.accent,
                title = "凑条大龙虾？",
                startLabel = "开合！",
                onStart = { startRun() }
            )
        }
    }
}

@Composable
private fun PotBoard(
    board: IntArray,
    fx: List<MergeFx>,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onDir: (Int) -> Unit
) {
    var drag by remember { mutableStateOf(Offset.Zero) }
    Box(modifier.padding(top = 2.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(Tokens.RCard))
                .background(
                    Brush.verticalGradient(listOf(Color(0xFF6B5347), Color(0xFF4E3A31)))
                )
                .padding(9.dp)
                .then(
                    if (enabled) Modifier.pointerInput(enabled) {
                        detectDragGestures(
                            onDragStart = { drag = Offset.Zero },
                            onDrag = { _, d -> drag += d },
                            onDragEnd = {
                                if (max(abs(drag.x), abs(drag.y)) > 26f) {
                                    onDir(if (abs(drag.x) > abs(drag.y)) (if (drag.x > 0) 1 else 0) else (if (drag.y > 0) 3 else 2))
                                }
                            },
                            onDragCancel = { drag = Offset.Zero }
                        )
                    } else Modifier
                ),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            for (r in 0..3) {
                Row(
                    Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    for (c in 0..3) {
                        val idx = r * 4 + c
                        PotCell(
                            level = board[idx],
                            fx = fx.firstOrNull { it.cell == idx },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PotCell(level: Int, fx: MergeFx? = null, modifier: Modifier = Modifier) {
    val p = remember { Animatable(1f) }
    LaunchedEffect(fx?.token) {
        if (fx != null) {
            p.snapTo(0f)
            p.animateTo(1f, tween(480, easing = LinearEasing))
        }
    }
    val t = if (fx != null) p.value else 1f
    // 合成瞬间：先压一下再弹大，然后回落到位
    val pop = when {
        fx == null -> 1f
        t < 0.24f -> 0.72f + (t / 0.24f) * 0.46f
        t < 0.46f -> 1.18f - ((t - 0.24f) / 0.22f) * 0.18f
        else -> 1f
    }
    val fade = (1f - t).coerceIn(0f, 1f)
    val bg = when {
        level == 0 -> Color(0x33FFFFFF)
        level >= MAX_LEVEL -> Color(0xFFB3392E)
        level >= 9 -> Color(0xFF3E3230)
        else -> Color(0xFFFBF1E4)
    }
    Box(
        modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(13.dp))
            .background(bg)
            .then(if (level == 0) Modifier.border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(13.dp)) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (level > 0) {
            Sprite(
                id = mergeSpriteId(level),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(3.dp)
                    .graphicsLayer {
                        scaleX = pop
                        scaleY = pop
                        rotationZ = if (fx != null && t < 0.52f) sin(t / 0.52f * PI.toFloat()) * 7f else 0f
                    },
                // 深色底上的高级食材加一圈暖光，别糊成一团
                glow = if (level >= 9) Color(0x2EFFCE7A) else null
            )
        }
        // 每次合成：金色光圈扩散 + 四散星点
        if (fx != null && level > 0 && t < 1f) {
            GameArt(Modifier.matchParentSize()) { u ->
                drawCircle(
                    Color(0xFFFFD76A).copy(alpha = 0.85f * fade),
                    radius = (12f + t * 44f) * u,
                    center = Offset(50f * u, 50f * u),
                    style = Stroke(width = (2.2f + 2.8f * fade) * u)
                )
                drawCircle(
                    Color(0xFFFFF3C4).copy(alpha = 0.55f * fade),
                    radius = (6f + t * 26f) * u,
                    center = Offset(50f * u, 50f * u)
                )
                repeat(4) { k ->
                    val ang = Math.toRadians((k * 90 + 45).toDouble())
                    val rr = (12f + t * 36f) * u
                    drawCircle(
                        Color(0xFFFFF0B8).copy(alpha = fade),
                        radius = (3.4f * fade + 0.6f) * u,
                        center = Offset(
                            50f * u + rr * cos(ang).toFloat(),
                            50f * u + rr * sin(ang).toFloat()
                        )
                    )
                }
            }
        }
    }
}

/** 合成进化链图鉴：按级数标清上下级，最高级是大龙虾。 */
@Composable
private fun MergeChainSheet(game: ArcadeGame, currentTop: Int, onClose: () -> Unit) {
    val top = currentTop.coerceIn(1, MAX_LEVEL)
    Column(
        Modifier
            .fillMaxWidth(0.93f)
            .clip(RoundedCornerShape(22.dp))
            .background(Tokens.SurfaceWarm)
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("合成进化链", fontSize = 17.sp, fontWeight = FontWeight.Black, color = Tokens.Ink)
            Spacer(Modifier.weight(1f))
            Text("当前最高：${POT_LABELS[top - 1]}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = game.accent)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "两个一样的碰在一起就升一级，越合越大，一路合到「大龙虾」",
            fontSize = 11.5.sp, color = Tokens.InkSoft
        )
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            POT_LABELS.chunked(4).forEachIndexed { r, row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEachIndexed { c, name ->
                        val lv = r * 4 + c + 1
                        val now = lv == top
                        Row(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (now) game.accent.copy(alpha = 0.14f) else Color.White)
                                .border(
                                    if (now) 1.3.dp else 0.8.dp,
                                    if (now) game.accent else Tokens.Line,
                                    RoundedCornerShape(12.dp)
                                )
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(30.dp)) {
                                Sprite(mergeSpriteId(lv), Modifier.fillMaxSize())
                            }
                            Spacer(Modifier.width(3.dp))
                            Column {
                                Text("$lv 级", fontSize = 8.5.sp, color = Tokens.InkFaint)
                                Text(
                                    name,
                                    fontSize = 11.sp,
                                    fontWeight = if (lv == MAX_LEVEL) FontWeight.Black else FontWeight.Bold,
                                    color = if (lv == MAX_LEVEL) Color(0xFFB3392E) else Tokens.Ink,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(game.accent)
                .clickable { onClose() }
                .padding(vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("记住了，开合！", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
    }
}

/**
 * 稀有食材达成时的一场：光晕扩散 + 星星飞出 + 食材弹跳。
 * 4 级以下不放，大龙虾最热闹（双层粒子、更长的停留）。
 */
@Composable
private fun MergeBurst(level: Int, token: Int, accent: Color) {
    val rank = rareRank(level)
    val p = remember { Animatable(0f) }
    LaunchedEffect(token) {
        p.snapTo(0f)
        p.animateTo(1f, tween(if (rank >= 4) 1100 else 620, easing = LinearEasing))
    }
    val pop = remember { Animatable(0.5f) }
    LaunchedEffect(token) {
        pop.snapTo(0.5f)
        pop.animateTo(1.18f, tween(160))
        pop.animateTo(1f, tween(180))
    }
    val t = p.value
    val fade = (1f - t).coerceIn(0f, 1f)
    val stars = if (rank >= 4) 22 else 8 + rank * 3

    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val size = maxWidth
        // 扩散光晕
        GameArt(Modifier.fillMaxSize()) { u ->
            drawCircle(
                accent.copy(alpha = 0.16f * fade),
                radius = (18f + t * (if (rank >= 4) 70f else 46f)) * u,
                center = Offset(50f * u, 50f * u)
            )
            drawCircle(
                accent.copy(alpha = 0.10f * fade),
                radius = (10f + t * (if (rank >= 4) 46f else 28f)) * u,
                center = Offset(50f * u, 50f * u)
            )
        }
        // 飞出去的星星
        GameArt(Modifier.fillMaxSize()) { u ->
            repeat(stars) { i ->
                val ang = (i * 360f / stars) + if (rank >= 4) t * 60f else 0f
                val rad = (12f + t * (if (rank >= 4) 44f else 30f))
                val x = 50f + rad * cos(Math.toRadians(ang.toDouble())).toFloat()
                val y = 50f + rad * sin(Math.toRadians(ang.toDouble())).toFloat()
                val s = (0.16f * (1f - t * 0.55f))
                starArt(
                    u, (if (rank >= 4) Color(0xFFFFD34D) else Color(0xFFF7C948)).copy(alpha = fade),
                    r = 26f * s, cx = x, cy = y
                )
            }
        }
        // 食材本体弹一下
        Box(
            Modifier
                .scale(pop.value)
                .size(if (rank >= 4) size * 0.42f else size * 0.34f)
        ) {
            Sprite(mergeSpriteId(level), Modifier.fillMaxSize())
        }
        // 名号
        Text(
            RARE_WORDS[level] ?: "",
            fontSize = if (rank >= 4) 30.sp else 20.sp,
            fontWeight = FontWeight.Black,
            color = if (rank >= 4) Color(0xFFFFE9A3) else Color.White,
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = (if (rank >= 4) 62 else 50).dp)
                .scale(pop.value)
                .clip(RoundedCornerShape(50))
                .background(if (rank >= 4) Color(0xCC7A2410) else Color(0xB33A2A22))
                .padding(horizontal = 14.dp, vertical = 4.dp)
        )
        if (rank >= 4) {
            // 锅王再加一圈金色边框闪光
            Box(
                Modifier
                    .fillMaxSize()
                    .border((3 * fade).dp, Color(0xFFFFD34D).copy(alpha = 0.6f * fade), RoundedCornerShape(16.dp))
            )
        }
    }
}
