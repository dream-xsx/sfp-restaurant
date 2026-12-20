package com.cheffoodie.app.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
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
 * 合成大龙虾 V2.0：只有一关，开局 1 分钟，合成食材会加时（越高级加得越多）。
 * 9 级链条：1 蒜 → 2 葱 → 3 蛋 → 4 鸡腿 → 5 蟹 → 6 鲍鱼 → 7 海参 → 8 和牛 → 9 大龙虾
 */
private val POT_LABELS = listOf("蒜", "葱", "蛋", "鸡腿", "蟹", "鲍鱼", "海参", "和牛", "大龙虾")
private const val MAX_LEVEL = 9
private const val START_MS = 60_000
private const val MAX_MS = 120_000
private const val LOBSTER_BONUS = 200
private const val CHICKEN_LEVEL = 4

/** 稀有度：5 级起值得庆祝，9 级大龙虾要给一场烟花 */
private fun rareRank(level: Int): Int = when {
    level >= MAX_LEVEL -> 4
    level >= 8 -> 3
    level >= 6 -> 2
    level >= 5 -> 1
    else -> 0
}

private val RARE_WORDS = mapOf(
    5 to "螃蟹！", 6 to "鲍鱼", 7 to "海参", 8 to "和牛！", 9 to "大龙虾！"
)

/**
 * 一步的结果：新棋盘、得分、本步新合成的最高等级、合成次数、每个新合成格子的下标与等级、
 * 以及本步合出的「大龙虾」只数（大龙虾不留在盘面，移去右上角展示）
 */
private data class SlideResult(
    val board: IntArray,
    val gain: Int,
    val topMade: Int,
    val merges: Int,
    val merged: List<Pair<Int, Int>> = emptyList(),
    val lobsters: Int = 0
)

/** 一行挤完后的结果；mergedAt 记录这一行里哪些输出位置是新合出来的（位置 → 等级） */
private data class LineResult(
    val cells: List<Int>,
    val gain: Int,
    val bestMade: Int,
    val merges: Int,
    val mergedAt: List<Pair<Int, Int>> = emptyList(),
    val lobsters: Int = 0
)

private fun mergeLine(vals: List<Int>): LineResult {
    val nums = vals.filter { it > 0 }
    val out = ArrayList<Int>(4)
    val mergedAt = ArrayList<Pair<Int, Int>>()
    var gain = 0
    var bestMade = 0
    var merges = 0
    var lobsters = 0
    var i = 0
    while (i < nums.size) {
        if (i + 1 < nums.size && nums[i] == nums[i + 1] && nums[i] < MAX_LEVEL) {
            val nv = nums[i] + 1
            if (nv == MAX_LEVEL) {
                // 合出大龙虾：胜利！大龙虾从盘面移走（不占格），改到右上角展示，还能继续合；
                // 额外 +200 分，另外正常计 (1 shl 9) 的合成分
                gain += (1 shl nv) + LOBSTER_BONUS
                bestMade = max(bestMade, nv)
                merges += 1
                lobsters += 1
            } else {
                mergedAt.add(out.size to nv)
                out.add(nv)
                gain += (1 shl nv)
                bestMade = max(bestMade, nv)
                merges += 1
            }
            i += 2
        } else {
            out.add(nums[i])
            i += 1
        }
    }
    while (out.size < 4) out.add(0)
    return LineResult(out, gain, bestMade, merges, mergedAt, lobsters)
}

/** dir: 0 左 1 右 2 上 3 下 */
private fun slide(board: IntArray, dir: Int): SlideResult {
    val nb = IntArray(16)
    var gain = 0
    var topMade = 0
    var merges = 0
    var lobsters = 0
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
        lobsters += r.lobsters
        for (j in 0..3) nb[idxOf(i, j)] = r.cells[j]
        r.mergedAt.forEach { (pos, level) -> merged.add(idxOf(i, pos) to level) }
    }
    return SlideResult(nb, gain, topMade, merges, merged, lobsters)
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
    onToggleSound: () -> Unit,
    itemCounts: Map<String, Int>,
    onConsumeItem: (String) -> Boolean,
    prevScoreIn: Int,
    onRunOver: (Int, Int) -> Boolean,
    /** 有通关记录：开局页才露出「无尽模式」开关（默认隐藏、默认关闭） */
    cleared: Boolean = false,
    onCleared: () -> Unit = {},
    onBack: () -> Unit
) {
    var board by remember { mutableStateOf(IntArray(16)) }
    var endless by remember { mutableStateOf(false) }
    // 右上角展示的「大龙虾」奖杯数（合出的大龙虾不留在盘面，留在这里）
    var trophies by remember { mutableIntStateOf(0) }
    var victoryToken by remember { mutableIntStateOf(0) }
    var showVictory by remember { mutableStateOf(false) }
    // 本局分数加成道具（10% / 20% / 50%，同一局只备一个）
    var runBonusPct by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var phase by remember { mutableStateOf(GamePhase.INTRO) }
    var isNew by remember { mutableStateOf(false) }
    var burstLevel by remember { mutableIntStateOf(0) }
    var burstBonus by remember { mutableIntStateOf(0) }
    var burstToken by remember { mutableIntStateOf(0) }
    var chainPop by remember { mutableIntStateOf(0) }
    var submitted by remember { mutableStateOf(false) }
    var assistUsed by remember { mutableStateOf(false) }
    var mergeFx by remember { mutableStateOf<List<MergeFx>>(emptyList()) }
    var fxToken by remember { mutableIntStateOf(0) }
    var showChain by remember { mutableStateOf(false) }
    // 单关计时：1 分钟起手，合成加时
    var leftMs by remember { mutableIntStateOf(START_MS) }
    var runTotalMs by remember { mutableIntStateOf(START_MS) }
    // 开局前道具：点一下备好，开始本局时结算生效
    var armedPre by remember { mutableStateOf(setOf<String>()) }
    var runId by remember { mutableIntStateOf(0) }
    var fireToken by remember { mutableIntStateOf(0) }
    var timePop by remember { mutableIntStateOf(0) }
    var timePopText by remember { mutableStateOf("") }
    // 撤销：每次开局 1 次（双拼铲道具可局内 +2）
    var undoLeft by remember { mutableIntStateOf(1) }
    var undoBoard by remember { mutableStateOf<IntArray?>(null) }
    var undoScore by remember { mutableIntStateOf(0) }
    var undoTime by remember { mutableIntStateOf(0) }
    // 选点消除：选中道具后点棋盘上任意一块把它铲走（清盘小铲 / 如意漏勺共用）
    var eraseItem by remember { mutableStateOf<String?>(null) }
    // 棋盘顶部的短暂提示（打乱全场素材 / 搭子帮忙用了哪张牌）
    var boardNote by remember { mutableStateOf("") }
    var boardNoteToken by remember { mutableIntStateOf(0) }
    // 本局的结算提示要用开局前的上一局分数
    val prevScore = remember { prevScoreIn }
    var comment by remember { mutableStateOf("") }
    var hints by remember { mutableStateOf(listOf<String>()) }
    var endTitle by remember { mutableStateOf(bossRunTitle()) }
    var mergeCount by remember { mutableIntStateOf(0) }
    // 是否因为「盘子卡住」结束（决定终局能不能用消除 / 打乱道具救场）
    var endedStuck by remember { mutableStateOf(false) }
    // 中途点返回：先弹确认，防误触
    var confirmExit by remember { mutableStateOf(false) }

    val haptic = LocalHapticFeedback.current

    fun boardSetup() {
        val b = IntArray(16)
        spawn(b); spawn(b)
        board = b
    }

    /** 棋盘顶部弹一句提示，1.6 秒后自动消失 */
    fun note(text: String) {
        boardNote = text
        boardNoteToken += 1
    }

    /** 把盘面上所有食材随机重摆到 16 个格子里：数量与等级不变，不加减分 */
    fun shuffleBoard() {
        val items = board.filter { it > 0 }.shuffled()
        if (items.isEmpty()) return
        val b = IntArray(16)
        (0 until 16).shuffled().take(items.size).forEachIndexed { k, cell -> b[cell] = items[k] }
        board = b
    }

    /** 本局最终得分 = 原始分 + 分数加成道具 */
    fun finalOf(raw: Int): Int = withScoreBonus(raw, runBonusPct)

    fun armPre(item: ArcadeItem) {
        if (item.id in armedPre) return
        if ((itemCounts[item.id] ?: 0) <= 0) return
        // 分数加成道具同一局只能备一个（10% / 20% / 50% 不叠加）
        if (!canArmScoreBonus(armedPre, item)) return
        // 先只在本页标记「备好」，真正开打（startRun）才扣道具：中途退出不亏
        armedPre = armedPre + item.id
    }

    fun startRun() {
        val armed = armedPre.filter { onConsumeItem(it) }.toSet()
        armedPre = emptySet()
        score = 0
        isNew = false; submitted = false
        burstLevel = 0; burstBonus = 0; chainPop = 0
        mergeFx = emptyList()
        assistUsed = false
        endedStuck = false
        // 小金钟：开局多 15 秒
        runTotalMs = START_MS + if ("mg_clock" in armed) 15_000 else 0
        leftMs = runTotalMs
        undoLeft = 1
        undoBoard = null
        eraseItem = null
        boardNote = ""
        mergeCount = 0
        trophies = 0
        showVictory = false
        runBonusPct = scoreBonusPct(armed)
        timePopText = ""
        if (assist.state == "ok" || assist.state == "wait") assist.consume()
        boardSetup()
        // 锦鲤砧板：开局白送一块 4 级鸡腿
        if ("mg_lucky" in armed) {
            val b = board.copyOf()
            val free = b.indices.filter { b[it] == 0 }
            if (free.isNotEmpty()) b[free.random()] = CHICKEN_LEVEL
            board = b
        }
        runId += 1
        fireToken += 1
        Sound.play(Sound.Cue.IGNITE, force = soundOn)
        phase = GamePhase.PLAY
    }

    fun finish(stuckBoard: Boolean = false) {
        if (phase == GamePhase.OVER) return
        phase = GamePhase.OVER
        eraseItem = null
        Sound.stopAmbient()
        Sound.play(Sound.Cue.COVER, force = soundOn)
        endedStuck = stuckBoard
        val total = finalOf(score)
        // 先不提交：本局可能还会用消除 / 打乱道具或搭子的如意漏勺救场；真正收摊 / 下一局 / 退出时再由 settle() 提交一次
        isNew = total > best
        comment = randomBossComment()
        endTitle = if (stuckBoard) "老板：盘子满了，先给你换个锅？" else bossRunTitle()
        val top = topLevel(board)
        val list = ArrayList<String>()
        diffHint(total, prevScore)?.let { list.add(it) }
        // 只有一关，不描述关卡进度；以分数评价，并把合出的大龙虾数量计入最高合成产品
        val bestMake = if (trophies > 0) "大龙虾 ×$trophies" else "「${POT_LABELS[(top - 1).coerceIn(0, MAX_LEVEL - 1)]}」"
        list.add("本局 $total 分，最高合成：$bestMake")
        if (trophies > 0) {
            list.add("每只大龙虾 +$LOBSTER_BONUS 分，已移到右上角展示")
            if (!endless) list.add("通关后解锁「无尽模式」：开局页打开就不限时，只到盘子卡死才收摊")
        }
        if (mergeCount > 0) list.add("这一局一共合了 $mergeCount 次，越合越顺手")
        hints = list
    }

    /** 真正收摊：按最终得分（含加成）结算进榜一次；没用上的搭子请求顺带清掉 */
    fun settle() {
        if (submitted) return
        submitted = true
        if (score > 0) onRunOver(finalOf(score), 1)
        if (assist.state == "wait" || assist.state == "ok") {
            assistUsed = true
            assist.consume()
        }
    }

    /** 中途退出：按当前分数结算进榜 */
    fun exit() {
        Sound.stopAmbient()
        settle()
        onBack()
    }

    /** 游戏中途点返回 / 系统返回：先确认再退出 */
    fun requestExit() {
        if (phase == GamePhase.PLAY) confirmExit = true else exit()
    }

    /** 终局救场后回到游戏：清掉上一手的特效与提示 */
    fun resumeAfterRescue(pickTool: String? = null) {
        eraseItem = pickTool
        burstLevel = 0
        burstBonus = 0
        mergeFx = emptyList()
        chainPop = 0
        timePopText = ""
        Sound.startAmbient(force = soundOn)
        phase = GamePhase.PLAY
    }

    /** 盘子卡住时才需要救场：背包里的消除 / 打乱道具能腾格子 */
    fun canSelfRescue(): Boolean = endedStuck && listOf("mg_sweep", "mg_ruyi", "mg_shuffle").any { (itemCounts[it] ?: 0) > 0 }

    /** 用背包里的清盘小铲 / 如意漏勺：回到游戏并进入手动选点模式（真正点中才扣道具） */
    fun usePickRescue(tool: String) {
        if (phase != GamePhase.OVER || !endedStuck) return
        if ((itemCounts[tool] ?: 0) <= 0) return
        assistUsed = true
        if (assist.state == "wait" || assist.state == "ok") assist.consume()
        resumeAfterRescue(tool)
        note(if (tool == "mg_sweep") "清盘小铲：点一块食材铲走" else "如意漏勺：点一块食材捞走")
    }

    /** 用背包里的打乱全场素材：重摆盘面，若还是无解则顺手腾走一块最低级食材 */
    fun useShuffleRescue() {
        if (phase != GamePhase.OVER || !endedStuck) return
        if ((itemCounts["mg_shuffle"] ?: 0) <= 0) return
        if (!onConsumeItem("mg_shuffle")) return
        assistUsed = true
        if (assist.state == "wait" || assist.state == "ok") assist.consume()
        shuffleBoard()
        if (stuck(board)) {
            val b = board.copyOf()
            val minLv = b.filter { it > 0 }.minOrNull()
            if (minLv != null) b[b.indexOf(minLv)] = 0
            board = b
        }
        resumeAfterRescue(null)
        note("打乱全场素材！")
        Sound.play(Sound.Cue.ITEM, force = soundOn)
    }

    /** 搭子答应送来的如意漏勺：本局马上捞走一块食材（优先最低级），时间不够再补 15 秒；不能留到下一局 */
    fun useAssistGift() {
        if (phase != GamePhase.OVER || assistUsed) return
        assistUsed = true
        if (assist.state == "ok") assist.consume()
        val b = board.copyOf()
        val minLv = b.filter { it > 0 }.minOrNull()
        if (minLv != null) b[b.indexOf(minLv)] = 0
        board = b
        if (leftMs <= 0) leftMs = 15_000
        Sound.play(Sound.Cue.ITEM, force = soundOn)
        resumeAfterRescue(null)
        note("搭子的如意漏勺捞走了一块！")
    }

    fun declineAssistGift() {
        assistUsed = true
        if (assist.state == "ok") assist.consume()
    }

    LaunchedEffect(phase, runId) {
        if (phase == GamePhase.PLAY) Sound.startAmbient(force = soundOn) else Sound.stopAmbient()
    }
    DisposableEffect(Unit) {
        Sound.setScene(Sound.Scene.MERGE)
        onDispose {
            Sound.setScene(Sound.Scene.HOME)
            Sound.stopAmbient()
        }
    }
    LowTimeTicker(leftMs = leftMs, soundOn = soundOn, thresholdMs = 8000)

    fun play(dir: Int) {
        if (phase != GamePhase.PLAY) return
        val r = slide(board, dir)
        val nb = r.board
        if (nb.contentEquals(board)) return
        // 撤销快照：这一手之前的盘面、分数、剩余时间
        undoBoard = board.copyOf()
        undoScore = score
        undoTime = leftMs
        spawn(nb)
        board = nb
        // 一步里合多次给连锁分，鼓励「一排全清」而不是慢慢凑
        val comboGain = if (r.merges >= 2) (r.merges - 1) * 4 else 0
        val gotLobster = r.lobsters > 0
        if (r.gain > 0 || comboGain > 0) {
            score += r.gain + comboGain
            if (r.merges >= 2) chainPop = r.merges
        }
        if (gotLobster) {
            // 胜利：大龙虾已从盘面移走，右上角奖杯 +N，记下通关记录（解锁无尽模式），接着合还能拿分
            trophies += r.lobsters
            victoryToken += 1
            onCleared()
        }
        if (r.merged.isNotEmpty()) {
            mergeCount += r.merged.size
            fxToken += 1
            mergeFx = r.merged.map { (cell, lv) -> MergeFx(cell, lv, fxToken) }
            Sound.play(Sound.Cue.POP, force = soundOn)
            // 合成即加时：每合出一个食材 +（等级-1）秒，越高级越多
            val addSec = r.merged.sumOf { it.second - 1 }
            if (addSec > 0) {
                leftMs = (leftMs + addSec * 1000).coerceAtMost(MAX_MS)
                timePopText = "+${addSec}s"
                timePop += 1
            }
        } else {
            // 普通移动：木勺轻碰锅沿「哆」
            Sound.play(Sound.Cue.WOOD, force = soundOn)
        }
        // 只有这一步真的新合出稀有食材才庆祝；合出大龙虾改放「胜利！」横幅，不再叠旧的「大龙虾！」烟花字
        if (r.topMade >= 5 && !gotLobster) {
            burstLevel = r.topMade
            burstBonus = 0
            burstToken += 1
            when {
                r.topMade >= 8 -> haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                r.topMade >= 7 -> haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
        if (gotLobster) {
            Sound.play(Sound.Cue.GOLD, force = soundOn)
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        if (stuck(nb)) {
            finish(stuckBoard = true)
        }
    }

    /** 局内道具：清盘小铲 / 如意漏勺（都是点选一块消除）/ 双拼铲（+2 撤销） */
    fun useItem(item: ArcadeItem) {
        if (phase != GamePhase.PLAY) return
        when (item.id) {
            "mg_sweep", "mg_ruyi" -> {
                // 消除类道具：点了先进「选点模式」，由玩家自己点棋盘上要消除的那一块
                if (eraseItem == item.id) {
                    eraseItem = null   // 再点一次取消
                    return
                }
                if ((itemCounts[item.id] ?: 0) <= 0) return
                eraseItem = item.id
                Sound.play(Sound.Cue.ITEM, force = soundOn)
            }
            "mg_ext" -> {
                if (!onConsumeItem(item.id)) return
                undoLeft += 2
                Sound.play(Sound.Cue.ITEM, force = soundOn)
            }
            "mg_shuffle" -> {
                if (board.none { it > 0 }) return
                if (!onConsumeItem(item.id)) return
                // 记一步撤销快照：打乱后反悔还能退回原盘面
                undoBoard = board.copyOf()
                undoScore = score
                undoTime = leftMs
                shuffleBoard()
                eraseItem = null
                mergeFx = emptyList()
                chainPop = 0
                note("打乱全场素材！")
                Sound.play(Sound.Cue.ITEM, force = soundOn)
            }
        }
    }

    /** 选点消除落点：把点中的那块食材铲走（真正消除时才扣道具） */
    fun eraseAt(idx: Int) {
        val tool = eraseItem ?: return
        if (phase != GamePhase.PLAY) return
        if (board.getOrNull(idx)?.let { it > 0 } != true) return
        if (!onConsumeItem(tool)) {
            eraseItem = null
            return
        }
        val b = board.copyOf()
        b[idx] = 0
        board = b
        eraseItem = null
        mergeFx = emptyList()
        chainPop = 0
        Sound.play(Sound.Cue.POP, force = soundOn)
    }

    fun undo() {
        if (phase != GamePhase.PLAY || undoLeft <= 0) return
        val ub = undoBoard ?: return
        board = ub
        score = undoScore
        leftMs = undoTime
        undoLeft -= 1
        undoBoard = null
        mergeFx = emptyList()
        burstLevel = 0
        chainPop = 0
        Sound.play(Sound.Cue.WOOD, force = soundOn)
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
    LaunchedEffect(victoryToken) {
        if (victoryToken > 0) {
            showVictory = true
            delay(1700)
            showVictory = false
        }
    }
    LaunchedEffect(timePop) {
        if (timePop > 0) {
            delay(750)
            timePopText = ""
        }
    }
    LaunchedEffect(boardNoteToken) {
        if (boardNoteToken > 0) {
            delay(1700)
            boardNote = ""
        }
    }

    // 倒计时主循环：到点就收摊
    LaunchedEffect(phase, runId) {
        if (phase != GamePhase.PLAY) return@LaunchedEffect
        var last = 0L
        while (phase == GamePhase.PLAY) {
            withFrameNanos { now ->
                if (last == 0L) last = now
                val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                last = now
                if (phase == GamePhase.PLAY && !endless) {
                    leftMs = (leftMs - (dt * 1000f).toInt()).coerceAtLeast(0)
                    if (leftMs <= 0) finish()
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        // 系统返回键 / 顶栏返回：游戏中先确认再退出，防止误触把一局丢了
        BackHandler { requestExit() }
        GameScaffold(
            game = game,
            best = best,
            onBack = { requestExit() },
            level = 0,
            soundOn = soundOn,
            onToggleSound = onToggleSound,
            hud = {
                GameChip("最高", POT_LABELS[(topLevel(board) - 1).coerceIn(0, MAX_LEVEL - 1)], accent = game.accent)
                // 撤销改为道具：每局送 1 个（双拼铲可再 +2），用完即止
                UndoItemChip(
                    count = undoLeft,
                    enabled = phase == GamePhase.PLAY && undoLeft > 0 && undoBoard != null,
                    accent = game.accent
                ) { undo() }
                HudToolButton(text = "进化链", enabled = true, accent = game.accent) { showChain = true }
                InGameItemChips(gameId = "merge", counts = itemCounts, onUse = { useItem(it) })
                Spacer(Modifier.weight(1f))
                PopScore(
                    score = score,
                    popToken = fxToken,
                    combo = if (chainPop >= 2) chainPop else 0,
                    accent = game.accent,
                    fontSize = 32
                )
            },
            fail = phase == GamePhase.OVER && !canSelfRescue() && (assistUsed || assist.state != "ok"),
            overlay = when {
                showChain -> {
                    { MergeChainSheet(game = game, currentTop = topLevel(board), onClose = { showChain = false }) }
                }
                phase == GamePhase.OVER -> {
                    {
                        RunOverCard(
                            game = game,
                            title = endTitle,
                            score = finalOf(score),
                            level = 1,
                            bestScore = best,
                            bestLevel = bestLevel,
                            isNew = isNew,
                            note = "最高合成：${
                                if (trophies > 0) "大龙虾 ×$trophies" else "「${POT_LABELS[(topLevel(board) - 1).coerceIn(0, MAX_LEVEL - 1)]}」"
                            }，合成 $mergeCount 次。",
                            comment = comment,
                            hints = hints,
                            bonusPct = runBonusPct,
                            bonus = finalOf(score) - score,
                            rescueOptions = if (canSelfRescue()) {
                                buildList {
                                    if ((itemCounts["mg_sweep"] ?: 0) > 0) add(
                                        RescueOption("用「清盘小铲」×${itemCounts["mg_sweep"]} 铲走一块") { usePickRescue("mg_sweep") }
                                    )
                                    if ((itemCounts["mg_ruyi"] ?: 0) > 0) add(
                                        RescueOption("用「如意漏勺」×${itemCounts["mg_ruyi"]} 捞走一块") { usePickRescue("mg_ruyi") }
                                    )
                                    if ((itemCounts["mg_shuffle"] ?: 0) > 0) add(
                                        RescueOption("用「打乱全场素材」×${itemCounts["mg_shuffle"]} 重摆盘面") { useShuffleRescue() }
                                    )
                                }
                            } else emptyList(),
                            assistOffer = if (!assistUsed && assist.state == "ok") {
                                AssistOffer(
                                    itemName = "如意漏勺",
                                    effect = "捞走一块食材，时间不够再补 15 秒",
                                    onUse = { useAssistGift() },
                                    onDecline = { declineAssistGift() }
                                )
                            } else null,
                            assist = if (assistUsed || assist.state == "ok") null else assist,
                            onRetry = {
                                settle()
                                Sound.play(Sound.Cue.NEXT, force = soundOn)
                                startRun()
                            },
                            onExit = { exit() }
                        )
                    }
                }
                else -> null
            }
        ) {
            if (phase == GamePhase.PLAY) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (endless) {
                        Text(
                            "♾️ 无尽模式 · 不限时，合到盘子卡住才收摊",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Black,
                            color = game.accent,
                            modifier = Modifier.weight(1f)
                        )
                        if (trophies > 0) TrophyPill(trophies)
                    } else {
                        NoodleTimerBar(leftMs = leftMs, totalMs = runTotalMs, accent = game.accent, modifier = Modifier.weight(1f))
                        Text(
                            "${(leftMs + 999) / 1000}s",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Black,
                            color = if (leftMs <= 8000) Tokens.Red else Tokens.Ink
                        )
                        if (timePopText.isNotEmpty()) {
                            Text(
                                timePopText,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Black,
                                color = Tokens.Green
                            )
                        }
                        // 合出的大龙虾：不留在盘面，摆在屏幕右上角（奖杯数 ×N）
                        if (trophies > 0) TrophyPill(trophies)
                    }
                }
            }
            if (phase == GamePhase.PLAY || phase == GamePhase.OVER) {
                Box(Modifier.weight(1f)) {
                    PotBoard(
                        board = board,
                        fx = mergeFx,
                        enabled = phase == GamePhase.PLAY,
                        pickMode = eraseItem != null,
                        modifier = Modifier.fillMaxSize(),
                        onDir = { play(it) },
                        onPick = { eraseAt(it) }
                    )
                    if (burstLevel > 0) MergeBurst(level = burstLevel, token = burstToken, accent = game.accent, bonus = burstBonus)
                    if (showVictory) {
                        VictoryRibbon(token = victoryToken, modifier = Modifier.align(Alignment.Center))
                    }
                    if (eraseItem != null && phase == GamePhase.PLAY) {
                        Text(
                            if (eraseItem == "mg_sweep") "🥄 清盘小铲：点一块食材铲走" else "🍲 如意漏勺：点一块食材捞走",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.White,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 8.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color(0xFFB8860B).copy(alpha = 0.92f))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    if (boardNote.isNotEmpty() && phase == GamePhase.PLAY) {
                        Text(
                            boardNote,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.White,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 8.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color(0xFFB3392E).copy(alpha = 0.92f))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            if (phase == GamePhase.INTRO) {
                LevelBanner(
                    level = 1,
                    goal = "凑条大龙虾！",
                    accent = game.accent,
                    title = "凑条大龙虾？",
                    startLabel = "开合！",
                    extra = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            PreItemPicker(
                                gameId = "merge",
                                counts = itemCounts,
                                armed = armedPre,
                                onArm = { armPre(it) }
                            )
                            EndlessToggle(
                                unlocked = cleared,
                                endless = endless,
                                onChange = { endless = it },
                                accent = game.accent
                            )
                        }
                    },
                    onStart = { startRun() }
                )
            }
        }
        FireSignal(token = if (phase == GamePhase.PLAY) fireToken else 0, modifier = Modifier.align(Alignment.TopCenter))
        if (phase == GamePhase.PLAY && leftMs <= 8000) {
            UrgentFlash(active = true, modifier = Modifier.fillMaxSize())
        }
        ExitConfirmDialog(
            visible = confirmExit,
            onKeep = { confirmExit = false },
            onLeave = { confirmExit = false; exit() }
        )
    }
}

/** 右上角的大龙虾奖杯：合出的每一只都搬到这里，×N 计数 */
@Composable
private fun TrophyPill(count: Int) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xFFFFF3D0))
            .border(1.2.dp, Color(0xFFE0B040), RoundedCornerShape(50))
            .padding(start = 4.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Sprite(mergeSpriteId(MAX_LEVEL), Modifier.size(26.dp))
        Spacer(Modifier.width(2.dp))
        Text(
            "×$count",
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Black,
            color = Color(0xFF9A2A0E)
        )
    }
}

/** 合出大龙虾的胜利横幅：金色艺术字 + 说明，停 1.7 秒后消散（盘面照常继续） */
@Composable
private fun VictoryRibbon(token: Int, modifier: Modifier = Modifier) {
    val p = remember { Animatable(0f) }
    LaunchedEffect(token) {
        p.snapTo(0f)
        p.animateTo(1f, tween(360))
    }
    val t = p.value
    val sc = 0.55f + 0.45f * t
    Column(
        modifier.graphicsLayer {
            scaleX = sc
            scaleY = sc
            rotationZ = -4f
            alpha = t.coerceIn(0f, 1f)
        },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                "胜利！",
                fontSize = 56.sp,
                fontStyle = FontStyle.Italic,
                fontWeight = FontWeight.Black,
                color = Color(0xFF7A2410),
                style = TextStyle(drawStyle = Stroke(width = 13f))
            )
            Text(
                "胜利！",
                fontSize = 56.sp,
                fontStyle = FontStyle.Italic,
                fontWeight = FontWeight.Black,
                color = Color(0xFFFFD84D),
                style = TextStyle(
                    shadow = Shadow(color = Color(0xFFD9351E), blurRadius = 8f, offset = Offset(3f, 5f))
                )
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "合出大龙虾！+$LOBSTER_BONUS 分 · 已搬到右上角，继续合",
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF9A2A0E).copy(alpha = 0.9f))
                .padding(horizontal = 11.dp, vertical = 4.dp)
        )
    }
}

/** HUD 里的「撤销」道具格：和背包道具一样的图标格 + 数量角标，每局默认送 1 个 */
@Composable
private fun UndoItemChip(count: Int, enabled: Boolean, accent: Color, onClick: () -> Unit) {
    val item = arcadeItem("mg_ext")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = if (enabled) 1f else 0.55f))
                .border(1.2.dp, accent.copy(alpha = if (enabled) 0.5f else 0.2f), RoundedCornerShape(10.dp))
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            if (item != null && hasSprite(item.art)) {
                Sprite(item.art, Modifier.size(24.dp), alpha = if (enabled) 1f else 0.4f)
            } else {
                Text("↩", fontSize = 16.sp, color = if (enabled) accent else Tokens.InkFaint)
            }
            Text(
                "$count",
                fontSize = 8.sp,
                fontWeight = FontWeight.Black,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(1.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (enabled) Tokens.Tomato else Tokens.InkFaint)
                    .padding(horizontal = 3.5.dp, vertical = 0.dp)
            )
        }
        Text(
            "撤销",
            fontSize = 7.5.sp,
            color = Tokens.InkSoft,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** HUD 里的小工具按钮（撤销 / 进化链） */
@Composable
private fun HudToolButton(text: String, enabled: Boolean, accent: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(Tokens.RChip))
            .background(Color.White)
            .border(1.dp, accent.copy(alpha = if (enabled) 0.4f else 0.15f), RoundedCornerShape(Tokens.RChip))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 9.dp)
    ) {
        Text(
            text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (enabled) accent else Tokens.InkFaint
        )
    }
}

@Composable
private fun PotBoard(
    board: IntArray,
    fx: List<MergeFx>,
    enabled: Boolean,
    pickMode: Boolean = false,
    modifier: Modifier = Modifier,
    onDir: (Int) -> Unit,
    onPick: (Int) -> Unit = {}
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
                    if (enabled && !pickMode) Modifier.pointerInput(enabled) {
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
                            pickable = pickMode && enabled,
                            modifier = Modifier.weight(1f)
                        ) { if (pickMode) onPick(idx) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PotCell(
    level: Int,
    fx: MergeFx? = null,
    pickable: Boolean = false,
    modifier: Modifier = Modifier,
    onPick: () -> Unit = {}
) {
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
        level >= 8 -> Color(0xFF3E3230)
        else -> Color(0xFFFBF1E4)
    }
    val hi = pickable && level > 0
    Box(
        modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(13.dp))
            .background(bg)
            .then(
                when {
                    hi -> Modifier.border(2.dp, Color(0xFFFFD75E), RoundedCornerShape(13.dp))
                    level == 0 -> Modifier.border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(13.dp))
                    else -> Modifier
                }
            )
            .then(if (hi) Modifier.clickable { onPick() } else Modifier),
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
                glow = if (level >= 8) Color(0x2EFFCE7A) else null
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
            "两个一样的碰一起就升一级，9 级是大龙虾",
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
        ArcadePrimary(
            text = "记住了，开合！",
            modifier = Modifier.fillMaxWidth(),
            tone = game.accent,
            onClick = onClose
        )
    }
}

/**
 * 稀有食材达成时的一场：光晕扩散 + 星星飞出 + 食材弹跳。
 * 5 级以下不放，大龙虾最热闹（双层粒子、更长的停留，外加 +200 分提示）。
 */
@Composable
private fun MergeBurst(level: Int, token: Int, accent: Color, bonus: Int = 0) {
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
        Box(
            Modifier
                .scale(pop.value)
                .size(if (rank >= 4) size * 0.42f else size * 0.34f)
        ) {
            Sprite(mergeSpriteId(level), Modifier.fillMaxSize())
        }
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
            Box(
                Modifier
                    .fillMaxSize()
                    .border((3 * fade).dp, Color(0xFFFFD34D).copy(alpha = 0.6f * fade), RoundedCornerShape(16.dp))
            )
            if (bonus > 0) {
                Text(
                    "额外 +$bonus 分！",
                    fontSize = 20.sp,
                    fontStyle = FontStyle.Italic,
                    fontWeight = FontWeight.Black,
                    color = Color(0xFFFFE066),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset(y = 104.dp)
                        .graphicsLayer { alpha = fade; scaleX = pop.value; scaleY = pop.value }
                )
            }
        }
    }
}
