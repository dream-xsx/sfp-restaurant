package com.cheffoodie.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.random.Random

/** 菜单池：每道菜一个正脸字和配色，牌越多抽得越往后 */
private data class MenuItem(val face: String, val name: String, val tint: Color)

private val MENU_POOL = listOf(
    MenuItem("肉", "红烧肉", Color(0xFFC0563C)),
    MenuItem("虾", "油焖虾", Color(0xFFDD7250)),
    MenuItem("蛋", "蒸蛋", Color(0xFFC99A3E)),
    MenuItem("菜", "炒青菜", Color(0xFF5F9C55)),
    MenuItem("面", "阳春面", Color(0xFFB08A52)),
    MenuItem("汤", "例汤", Color(0xFF8D7A63)),
    MenuItem("鱼", "清蒸鱼", Color(0xFF5B8FA8)),
    MenuItem("豆", "麻婆豆腐", Color(0xFFC0453A)),
    MenuItem("鸡", "口水鸡", Color(0xFFC98A3C)),
    MenuItem("瓜", "蒜泥黄瓜", Color(0xFF6FA85E)),
    MenuItem("饭", "蛋炒饭", Color(0xFFD0A03C)),
    MenuItem("辣", "辣子鸡", Color(0xFFB33E2E))
)

/** 菜名 → 位图素材 id。没对应的图就退回原来的汉字牌。 */
private val DISH_ART = mapOf(
    "红烧肉" to "dish_hongshaorou",
    "油焖虾" to "dish_youmenxia",
    "蒸蛋" to "dish_zhengdan",
    "炒青菜" to "dish_chaoqingcai",
    "阳春面" to "dish_yangchunmian",
    "例汤" to "dish_lishuitang",
    "清蒸鱼" to "dish_qingzhengyu",
    "麻婆豆腐" to "dish_mapodofu",
    "口水鸡" to "dish_koushuiji",
    "蒜泥黄瓜" to "dish_suannihuanggua",
    "蛋炒饭" to "dish_dancaofan",
    "辣子鸡" to "dish_laziji"
)

private val MenuItem.art: String get() = DISH_ART[name] ?: ""

/**
 * 第 N 关几对牌、给多长时间。
 *
 * 之前是三关一个样（牌数按档跳、时间按档减），前几关太温吞。
 * 现在**每关都在动**：每两关多一对牌，每关少 1.5 秒 ——
 * 玩家每次点「下一关」都能感到紧了一点，但一次只紧一点点。
 */
private fun memoryConfig(level: Int): Pair<Int, Int> {
    val lv = level.coerceAtLeast(1)
    val pairs = (3 + (lv - 1) / 2).coerceAtMost(9)
    val secs = (28 - (lv - 1) * 3 / 2).coerceAtLeast(18)
    return pairs to secs
}

/** 过关时剩余时间折算成分数：一秒 5 分，鼓励记牢了快收 */
private const val TIME_BONUS_PER_SEC = 5

@Composable
fun MenuMemoryScreen(
    game: ArcadeGame,
    best: Int,
    bestLevel: Int,
    assist: AssistBridge,
    onRunOver: (Int, Int) -> Boolean,
    onBack: () -> Unit
) {
    var phase by remember { mutableStateOf(GamePhase.INTRO) }
    var level by remember { mutableIntStateOf(1) }
    var deck by remember { mutableStateOf(listOf<Int>()) }
    var flipped by remember { mutableStateOf(listOf<Int>()) }
    var matched by remember { mutableStateOf(setOf<Int>()) }
    var moves by remember { mutableIntStateOf(0) }
    var misses by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var levelScore by remember { mutableIntStateOf(0) }
    var chain by remember { mutableIntStateOf(0) }
    var leftMs by remember { mutableIntStateOf(60_000) }
    var runId by remember { mutableIntStateOf(0) }
    var isNew by remember { mutableStateOf(false) }
    var clearGain by remember { mutableStateOf("") }
    // 这一局已经用掉搭子的助力了：每局只能复活一次
    var assistUsed by remember { mutableStateOf(false) }

    val cfg = memoryConfig(level)
    val pairs = cfg.first

    fun deal(lv: Int) {
        val (p, _) = memoryConfig(lv)
        val picked = MENU_POOL.shuffled(Random(System.nanoTime())).take(p)
        deck = (picked + picked).mapIndexed { _, item -> MENU_POOL.indexOf(item) }.shuffled(Random(System.nanoTime()))
        flipped = emptyList()
        matched = emptySet()
        moves = 0
        misses = 0
        levelScore = 0
        chain = 0
        leftMs = memoryConfig(lv).second * 1000
        runId += 1
        phase = GamePhase.PLAY
    }

    fun startRun() {
        level = 1
        score = 0
        isNew = false
        assistUsed = false
        // 上一局没人应下来的求助别带进新的一局
        if (assist.state == "ok") assist.consume()
        deal(1)
    }

    fun finish() {
        if (phase == GamePhase.OVER) return
        phase = GamePhase.OVER
        isNew = onRunOver(score, level)
    }

    /** 搭子点头了：这一关的牌原样留着，补一段时间接着记 */
    fun revive() {
        leftMs = (memoryConfig(level).second * 600).coerceAtLeast(12_000)
        phase = GamePhase.PLAY
        runId += 1
    }

    // 对方同意助力 → 原地复活（每局一次）
    LaunchedEffect(assist.state, phase) {
        if (phase != GamePhase.OVER || assistUsed || assist.state != "ok") return@LaunchedEffect
        assistUsed = true
        assist.consume()
        revive()
    }

    // 计时
    LaunchedEffect(runId) {
        while (phase == GamePhase.PLAY && leftMs > 0) {
            delay(100)
            leftMs = (leftMs - 100).coerceAtLeast(0)
        }
        if (phase == GamePhase.PLAY && leftMs <= 0) finish()
    }

    // 翻满两张就判一次；时间到之后不能再给已经翻开的牌加分
    LaunchedEffect(flipped, deck, phase) {
        if (phase != GamePhase.PLAY) return@LaunchedEffect
        if (flipped.size == 2) {
            delay(120)
            moves += 1
            val a = flipped[0]
            val b = flipped[1]
            if (deck.getOrNull(a) == deck.getOrNull(b)) {
                matched = matched + a + b
                chain += 1
                val add = 8 + chain * 2
                score += add
                levelScore += add
                flipped = emptyList()
                if (matched.size == deck.size) {
                    // 零失误额外奖 20 分：鼓励「记一遍就全对」而不是靠反复试
                    val perfect = misses == 0
                    if (perfect) {
                        score += 20
                        levelScore += 20
                    }
                    // 剩下的时间折成分数：记牢了就快点收，别磨到最后一秒
                    val leftSec = (leftMs + 999) / 1000
                    val timeBonus = leftSec * TIME_BONUS_PER_SEC
                    score += timeBonus
                    levelScore += timeBonus
                    clearGain = "本关 ${levelScore} 分" +
                        (if (perfect) " · 一次过 +20" else "") +
                        " · 剩 ${leftSec}s +$timeBonus"
                    phase = GamePhase.CLEAR
                }
            } else {
                delay(700)
                if (phase != GamePhase.PLAY) return@LaunchedEffect
                misses += 1
                chain = 0
                flipped = emptyList()
            }
        }
    }

    fun tapCard(i: Int) {
        if (phase != GamePhase.PLAY) return
        if (i in matched || i in flipped || flipped.size >= 2) return
        flipped = flipped + i
    }

    GameScaffold(
        game = game,
        best = best,
        onBack = onBack,
        level = level,
        hud = {
            GameChip("第 $level 关", "${matched.size / 2}/$pairs", accent = game.accent)
            GameChip("分数", "$score")
            GameChip("时间", "${(leftMs + 999) / 1000}s", alert = leftMs <= 10_000)
            if (chain >= 2) GameChip("连对", "x$chain", accent = Tokens.Gold)
        },
        overlay = when (phase) {
            GamePhase.CLEAR -> {
                {
                    LevelClearCard(level = level, gained = clearGain, accent = game.accent) {
                        level += 1
                        deal(level)
                    }
                }
            }
            GamePhase.OVER -> {
                {
                    RunOverCard(
                        game = game,
                        title = if (leftMs <= 0) "时间到了" else "记不住了",
                        score = score,
                        level = level,
                        bestScore = best,
                        bestLevel = bestLevel,
                        isNew = isNew,
                        note = "第 $level 关 $moves 步收走 ${matched.size / 2} 对。",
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
            Column(Modifier.weight(1f)) {
                TimeBar(leftMs = leftMs, totalMs = memoryConfig(level).second * 1000, accent = game.accent)
                Spacer(Modifier.height(8.dp))
                MemoryBoard(
                    deck = deck,
                    flipped = flipped,
                    matched = matched,
                    accent = game.accent,
                    modifier = Modifier.weight(1f)
                ) { tapCard(it) }
            }
        }
        if (phase == GamePhase.INTRO) {
            LevelBanner(
                level = 1,
                goal = "${memoryConfig(1).first} 对牌 · ${memoryConfig(1).second} 秒",
                accent = game.accent,
                startLabel = "上菜",
                onStart = { startRun() }
            )
        }
    }
}

@Composable
private fun TimeBar(leftMs: Int, totalMs: Int, accent: Color) {
    val frac = (leftMs.toFloat() / totalMs.coerceAtLeast(1)).coerceIn(0f, 1f)
    val urgent = leftMs <= 10_000
    Box(
        Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(Tokens.SurfaceDeep)
    ) {
        Box(
            Modifier
                .fillMaxWidth(frac)
                .fillMaxHeight()
                .clip(RoundedCornerShape(3.dp))
                .background(if (urgent) Tokens.Red else accent)
        )
    }
}

@Composable
private fun MemoryBoard(
    deck: List<Int>,
    flipped: List<Int>,
    matched: Set<Int>,
    accent: Color,
    modifier: Modifier = Modifier,
    onTap: (Int) -> Unit
) {
    if (deck.isEmpty()) return
    val cols = if (deck.size <= 6) 3 else 4
    val rows = (deck.size + cols - 1) / cols
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxWidth(0.96f).aspectRatio(cols.toFloat() / rows * 0.92f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (r in 0 until rows) {
                Row(
                    Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (c in 0 until cols) {
                        val i = r * cols + c
                        if (i < deck.size) {
                            val item = MENU_POOL[deck[i] % MENU_POOL.size]
                            MemoryCard(
                                item = item,
                                open = i in flipped || i in matched,
                                done = i in matched,
                                accent = accent,
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            ) { onTap(i) }
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MemoryCard(
    item: MenuItem,
    open: Boolean,
    done: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onTap: () -> Unit
) {
    val flip by animateFloatAsState(if (open) 180f else 0f, tween(230), label = "flip")
    val lift by animateFloatAsState(if (done) 1f else 0.97f, tween(180), label = "lift")
    Box(
        modifier
            .scale(lift)
            .clip(RoundedCornerShape(14.dp))
            .background(
                when {
                    done -> Tokens.GreenSoft
                    open -> Color.White
                    else -> Color(0xFFD9BE9E)
                }
            )
            .border(
                1.2.dp,
                when {
                    done -> Tokens.Green.copy(alpha = 0.42f)
                    open -> accent.copy(alpha = 0.34f)
                    else -> Color(0xFFD3B997)
                },
                RoundedCornerShape(14.dp)
            )
            .clickable { onTap() },
        contentAlignment = Alignment.Center
    ) {
        if (flip <= 90f) {
            // 背面：压暗的菜牌，中间一个淡淡的「菜」
            Box(
                Modifier.fillMaxSize().padding(7.dp).clip(RoundedCornerShape(9.dp))
                    .background(Color(0x1FFFFFFF))
                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(9.dp))
            )
            Text("菜", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Tokens.InkFaint.copy(alpha = 0.62f))
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (hasSprite(item.art)) {
                    Sprite(item.art, Modifier.fillMaxWidth(0.98f).height(50.dp))
                } else {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (done) Tokens.Green.copy(alpha = 0.16f) else item.tint.copy(alpha = 0.16f))
                            .padding(horizontal = 9.dp, vertical = 3.dp)
                    ) {
                        Text(
                            item.face,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (done) Tokens.Green else item.tint
                        )
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    item.name,
                    fontSize = 8.5.sp,
                    color = if (done) Tokens.Green else Tokens.InkSoft,
                    maxLines = 1
                )
            }
        }
    }
}
