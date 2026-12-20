package com.cheffoodie.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cheffoodie.app.data.Sound
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * 小游戏 V2.0 的统一「饭馆外壳」：今日营业额、老板碎碎念、差一点提示、木牌/锅铲按钮、
 * 面条计时条、低时间/低生命闪烁，四个游戏共用。
 */

/** 今日进度目标（营业额点数）：四个阶段在 10% / 30% / 50% / 100% */
const val DAILY_TARGET = 1000
const val DAILY_NODES = 4

/** 四个阶段：10% 水电 · 30% 温饱 · 50% 盈利 · 100% 大赚特赚 */
val NODE_PCT = listOf(10, 30, 50, 100)
val NODE_NAMES = listOf("水电", "温饱", "盈利", "大赚特赚")

/** 其他三款游戏单局最多计入 80 点；记菜单按 13:1 折算、单局封顶 150 点（2000 分左右到顶） */
const val RUN_REVENUE_CAP = 80
const val MEMORY_REVENUE_CAP = 150
const val MEMORY_REVENUE_DIV = 13

/**
 * 一局得分换算成「今日进度」：四个游戏统一到「一局约 12~20 点、发挥再好也封顶 20」的量级，
 * 避免某个游戏一局顶别人好几局。
 * 前期（10% 需 100 点）约 5-8 局一节点，30% 累计约 15 局、50% 约 25 局、100% 约 50 局，越后越慢。
 */
fun arcadeRevenue(gameId: String, score: Int): Int {
    if (score <= 0) return 0
    val raw = when (gameId) {
        "catch" -> (score + 90) / 70       // 单局封顶 80
        "merge" -> (score + 12) / 16       // 单局封顶 80
        "mole" -> (score + 34) / 34        // 单局封顶 80
        "memory" -> score / MEMORY_REVENUE_DIV  // 记菜单 13:1，约 2000 分得 150 分进度（封顶 150）
        else -> score / 15
    }.coerceAtLeast(1)
    return raw.coerceAtMost(if (gameId == "memory") MEMORY_REVENUE_CAP else RUN_REVENUE_CAP)
}

fun nodesForRevenue(rev: Int): Int =
    NODE_PCT.count { p -> rev.toLong() * 100 >= p.toLong() * DAILY_TARGET }

fun nodeRevenue(node: Int): Int = DAILY_TARGET * NODE_PCT[(node - 1).coerceIn(0, DAILY_NODES - 1)] / 100

/** 哐哐吃：初始 3 条命，靠黄焖土豆加到上限 5 条；加命道具只能开在初始上 */
const val CATCH_START_LIVES = 3
const val CATCH_MAX_LIVES = 5

// ————————————————————— 消耗性道具（今日进度节点奖励） —————————————————————

val ARCADE_GAME_IDS = listOf("merge", "mole", "memory", "catch")

/** 通用道具：四个游戏的开局前都能备（分数加成）。背包与每日奖励里单独成组 */
const val ARCADE_ALL_GAMES = "all"

enum class ItemTiming { PRE, IN }

/**
 * 消耗性道具：用完即止。PRE = 开局前在开局说明页用；IN = 游戏中点 HUD 上的道具图标用。
 * power 是强度（1 弱 / 2 中 / 3 强）：越强一次发得越少（强 1 个、中 2 个、弱 3 个）。
 */
data class ArcadeItem(
    val id: String,
    val gameId: String,
    val name: String,
    val desc: String,
    val art: String,
    val timing: ItemTiming,
    val power: Int
)

val ARCADE_ITEMS: List<ArcadeItem> = listOf(
    // —— 合成大龙虾 ——
    ArcadeItem("mg_clock", "merge", "小金钟", "开局前用：本局开局多 15 秒", "it_mg_clock", ItemTiming.PRE, 2),
    ArcadeItem("mg_lucky", "merge", "锦鲤砧板", "开局前用：开局白送一只鸡腿（4 级），起手更快", "it_mg_lucky", ItemTiming.PRE, 3),
    ArcadeItem("mg_sweep", "merge", "清盘小铲", "局中用：点场上任意一块食材，把它铲走腾一格", "it_mg_sweep", ItemTiming.IN, 1),
    ArcadeItem("mg_ext", "merge", "双拼铲", "局中用：立刻多 2 次撤销", "it_mg_ext", ItemTiming.IN, 1),
    ArcadeItem("mg_ruyi", "merge", "如意漏勺", "局中用：点场上任意一块食材，直接捞走（消除一格）", "it_mg_ruyi", ItemTiming.IN, 3),
    ArcadeItem("mg_shuffle", "merge", "打乱全场素材", "局中用：把盘面上所有食材的位置全部打乱重摆", "it_mg_shuffle", ItemTiming.IN, 3),
    // —— 拍蒜 ——
    ArcadeItem("ga_bell", "mole", "铜铃", "开局前用：本局每关多 4 秒", "it_ga_bell", ItemTiming.PRE, 2),
    ArcadeItem("ga_lucky", "mole", "金蒜种子", "开局前用：本局必出一次「蒜你狠」金蒜", "it_ga_lucky", ItemTiming.PRE, 3),
    ArcadeItem("ga_sweep", "mole", "桃木拍", "局中用：拍扁场上所有辣椒，不扣分不断连击", "it_ga_sweep", ItemTiming.IN, 1),
    ArcadeItem("ga_tea", "mole", "冰镇酸梅汤", "局中用：暂停倒计时 4 秒", "it_ga_tea", ItemTiming.IN, 2),
    ArcadeItem("ga_incense", "mole", "长香", "开局前备好，或终局提示时直接用：时间到了再续 5 秒接着拍，只救一次", "it_ga_incense", ItemTiming.PRE, 3),
    // —— 记菜单 ——
    ArcadeItem("mm_glasses", "memory", "老花镜", "开局前用：每关开局先亮一遍牌面 1.5 秒", "it_mm_glasses", ItemTiming.PRE, 2),
    ArcadeItem("mm_tea", "memory", "温茶", "开局前用：本局每关客人耐心多 8 秒", "it_mm_tea", ItemTiming.PRE, 2),
    ArcadeItem("mm_note", "memory", "小抄", "局中用：自动翻对一组，白送一对", "it_mm_note", ItemTiming.IN, 2),
    ArcadeItem("mm_hush", "memory", "沙漏", "局中用：暂停客人耐心倒计时 5 秒", "it_mm_hush", ItemTiming.IN, 1),
    ArcadeItem("mm_refill", "memory", "续壶茶", "开局前备好，或终局提示时直接用：客人耐心用光时再等 5 秒，只救一次", "it_mm_refill", ItemTiming.PRE, 3),
    // —— 哐哐吃 ——
    ArcadeItem("ct_soup", "catch", "开胃汤", "开局前用：本局所有掉落慢 15%", "it_ct_soup", ItemTiming.PRE, 2),
    ArcadeItem("ct_heart", "catch", "加命煎蛋", "开局前用：本局初始多 1 条命（上限 5）", "it_ct_heart", ItemTiming.PRE, 3),
    ArcadeItem("ct_bowl", "catch", "超级大碗", "局中用：立刻变大 8 秒", "it_ct_bowl", ItemTiming.IN, 1),
    ArcadeItem("ct_magnet", "catch", "吸菜勺", "局中用：3 秒内自动接住所有掉落", "it_ct_magnet", ItemTiming.IN, 2),
    ArcadeItem("ct_revive", "catch", "回魂汤", "开局前备好，或终局提示时直接用：命用光时复活并加 1 条命，只救一次", "it_ct_revive", ItemTiming.PRE, 3),
    // —— 通用：分数加成（四个游戏开局前都能备；同一局只能备一个） ——
    ArcadeItem("sc_10", ARCADE_ALL_GAMES, "小加料", "开局前用：本局最终得分 +10%（结算时加上）", "it_sc_10", ItemTiming.PRE, 1),
    ArcadeItem("sc_20", ARCADE_ALL_GAMES, "大加料", "开局前用：本局最终得分 +20%（结算时加上）", "it_sc_20", ItemTiming.PRE, 2),
    ArcadeItem("sc_50", ARCADE_ALL_GAMES, "秘制高汤", "开局前用：本局最终得分 +50%（稀有，每天最多得 1 个）", "it_sc_50", ItemTiming.PRE, 3)
)

fun arcadeItem(id: String): ArcadeItem? = ARCADE_ITEMS.firstOrNull { it.id == id }

fun itemsOfGame(gameId: String): List<ArcadeItem> = ARCADE_ITEMS.filter { it.gameId == gameId }

/** 分数加成道具：id 以 sc_ 开头，结算最后按比例加分 */
fun isScoreBonus(item: ArcadeItem): Boolean = item.id.startsWith("sc_")

/** 已备道具里的分数加成百分比（只取一个，未备为 0） */
fun scoreBonusPct(armed: Set<String>): Int = armed.sumOf { id ->
    when (id) {
        "sc_10" -> 10
        "sc_20" -> 20
        "sc_50" -> 50
        else -> 0
    }
}

/** 同一局只能备一个分数加成道具（10% / 20% / 50% 不叠加） */
fun canArmScoreBonus(armed: Set<String>, item: ArcadeItem): Boolean =
    !isScoreBonus(item) || armed.none { it.startsWith("sc_") }

/** 本局最终得分 = 原始分 + 加成，向下取整 */
fun withScoreBonus(raw: Int, pct: Int): Int =
    if (pct <= 0) raw else raw + raw * pct / 100

fun rewardQty(power: Int): Int = when {
    power >= 3 -> 1
    power == 2 -> 2
    else -> 3
}

/** 高级道具（强度 3）：前几个进度阶段不会出现，只会按概率在 100% 节点出现 */
fun isAdvancedItem(item: ArcadeItem): Boolean = item.power >= 3

/** 100% 节点每个游戏开出高级道具的概率（当天固定：预告与实际发奖一致，跨天重掷） */
const val ARCADE_ADVANCED_CHANCE = 0.55f

/** 100% 节点开出「秘制高汤（+50%）」的概率（没开出则改为大加料×1） */
const val ARCADE_SC50_CHANCE = 0.40f

/** 同一天 + 同一 salt 的固定伪随机数 [0,1)：界面预告与实际发奖用同一个结果 */
private fun dayRoll(dayKey: String, salt: String): Float {
    var h = 1125899906842597L
    (dayKey + "|" + salt).forEach { c -> h = 31L * h + c.code }
    // SplitMix64 finalizer：把相邻日期打散，避免只差一两天结果雷同
    h = (h xor (h ushr 30)) * -4658895280553007687L
    h = (h xor (h ushr 27)) * -7723592293110705685L
    h = h xor (h ushr 31)
    val x = ((h ushr 40) and 0xFFFFFFL).toInt()
    return x / 16777216f
}

/**
 * 当天某一阶段（1..4）送给某游戏的道具（按天轮换，四阶段不重样）：
 * - 前三个阶段（10% / 30% / 50%）只在普通 / 中级道具（强度 1-2）里轮换，高级道具不会出现；
 * - 只有 100% 节点才按概率（ARCADE_ADVANCED_CHANCE）开出高级道具（强度 3），没开出则照常给普通 / 中级。
 * 概率结果按 (日期, 游戏) 固定，所以大厅「到点送」预告与实际发奖永远一致。
 */
fun dailyRewardItem(gameId: String, stage: Int, dayKey: String): ArcadeItem {
    val all = itemsOfGame(gameId)
    val basic = all.filter { !isAdvancedItem(it) }.ifEmpty { all }
    val adv = all.filter { isAdvancedItem(it) }
    val dayNum = dayKey.filter { it.isDigit() }.toLongOrNull() ?: 0L
    if (stage >= DAILY_NODES && adv.isNotEmpty() && dayRoll(dayKey, "adv-$gameId") < ARCADE_ADVANCED_CHANCE) {
        val idx = (((dayNum + gameId.hashCode().toLong()) % adv.size) + adv.size) % adv.size
        return adv[idx.toInt()]
    }
    val base = (dayNum * 31L + gameId.hashCode().toLong() * 7L)
    val idx = (((base + stage.toLong() - 1) % basic.size) + basic.size) % basic.size
    return basic[idx.toInt()]
}

/**
 * 某阶段发什么：[道具 to 数量]：四款游戏各一件 + 通用分数加成道具
 * （10% / 20% 常见；50% 秘制高汤只在 100% 节点按概率出，每天最多 1 个）
 */
fun stageRewards(stage: Int, dayKey: String): List<Pair<ArcadeItem, Int>> {
    val base = ARCADE_GAME_IDS.map { gid -> dailyRewardItem(gid, stage, dayKey) }
        .map { it to rewardQty(it.power) }
    val bonus = ArrayList<Pair<ArcadeItem, Int>>()
    fun add(id: String, n: Int) { arcadeItem(id)?.let { bonus.add(it to n) } }
    when (stage) {
        1 -> add("sc_10", 2)
        2 -> add("sc_20", 1)
        3 -> { add("sc_10", 1); add("sc_20", 1) }
        else -> if (dayRoll(dayKey, "sc50") < ARCADE_SC50_CHANCE) add("sc_50", 1) else add("sc_20", 1)
    }
    return base + bonus
}

fun stageRewardSummary(stage: Int, dayKey: String): String =
    stageRewards(stage, dayKey).joinToString(" · ") { "${it.first.name}×${it.second}" }

fun nodeLine(node: Int): String = when (node) {
    1 -> "老板：还行，水电费够了。"
    2 -> "老板：再加把劲，我想换口新锅。"
    3 -> "老板：隔壁桌都吃上了，你快点。"
    else -> "老板：今天提前收工，明天给你加鸡腿。"
}

fun bossCurrentLine(revenue: Int, nodes: Int): String = when {
    nodes >= DAILY_NODES -> "老板：今天提前收工，明天给你加鸡腿。"
    nodes >= 1 -> nodeLine(nodes)
    else -> if (revenue <= 0) "老板：今天还没开张呢，先来一局？" else "老板：这俩钱，连葱都买不起。"
}

/** 结算评语：用幽默消解失败 */
private val BOSS_COMMENTS = listOf(
    "火候可以，蒜味太冲",
    "下次少放点盐，我高血压",
    "盘子都舔干净了，跟没吃过饭似的",
    "速度可以，就是手有点抖",
    "隔壁桌都看饿了，再来一盘",
    "这手艺，明天还想来上班吗",
    "灶王爷看了都得摇摇头",
    "要不咱改行卖煎饼？"
)

fun randomBossComment(): String = BOSS_COMMENTS[Random.nextInt(BOSS_COMMENTS.size)]

/** 结算主标题：不写「游戏结束」，把「再来」包装成老板的要求 */
fun bossRunTitle(): String = "老板：这盘还差点意思，再来？"

/**
 * 「差一点」提示：真实从本局数据算出来的可达目标。
 * 得分与上一局比：差多少 / 刷新纪录。
 */
fun diffHint(score: Int, prev: Int): String? = when {
    prev <= 0 -> null
    score < prev -> "差 ${prev - score} 分就能超过你上一局"
    score == prev -> "和上一局打平，再来一把超过它"
    else -> "比上一局多 ${score - prev} 分，下一把再往上拱一拱"
}

/** 低时间 / 低生命时钟滴答：每秒响一次 */
@Composable
fun LowTimeTicker(leftMs: Int, soundOn: Boolean, thresholdMs: Int = 8000) {
    val sec = (leftMs + 999) / 1000
    LaunchedEffect(sec) {
        if (leftMs in 1..thresholdMs) Sound.play(Sound.Cue.TICK, force = soundOn)
    }
}

// ————————————————————— 小木牌 / 锅铲形按钮 —————————————————————

private val SpatulaShape = GenericShape { size, _ ->
    addPath(spatulaOutline(size.width, size.height))
}

/** 锅铲轮廓：铲面 + 短柄先各自成形再求并集，描边只走最外圈一条线（否则接缝处会多出一道弧线） */
private fun spatulaOutline(w: Float, h: Float): Path {
    val blade = Path().apply {
        addRoundRect(
            RoundRect(
                rect = Rect(w * 0.04f, 0f, w * 0.96f, h * 0.76f),
                cornerRadius = CornerRadius(h * 0.20f, h * 0.20f)
            )
        )
    }
    val handle = Path().apply {
        addRoundRect(
            RoundRect(
                rect = Rect(w * 0.39f, h * 0.46f, w * 0.61f, h),
                cornerRadius = CornerRadius(h * 0.12f, h * 0.12f)
            )
        )
    }
    return Path().apply { op(blade, handle, PathOperation.Union) }
}

/**
 * 小木牌按钮：两块木纹 + 两颗钉子，按下先挤压再弹回（Q 弹）。
 */
@Composable
fun WoodSignButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tone: Color = Tokens.Tomato,
    height: Dp = 56.dp,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // 按下压扁（scaleX 变宽、scaleY 变矮），松手用弹簧回弹
    val sx by animateFloatAsState(
        targetValue = if (pressed && enabled) 1.045f else 1f,
        animationSpec = spring(dampingRatio = 0.38f, stiffness = 1000f),
        label = "woodSx"
    )
    val sy by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.38f, stiffness = 1000f),
        label = "woodSy"
    )
    val woodTop = if (enabled) Color(0xFFD89A5B) else Color(0xFFCBBCAD)
    val woodBot = if (enabled) Color(0xFFB8763C) else Color(0xFFB3A698)
    val depth = if (enabled) (tone.darken(0.35f)) else Color(0xFF9C8E80)
    Box(
        modifier
            .graphicsLayer {
                scaleX = sx
                scaleY = sy
            }
            .height(height)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        // 木牌下的深色厚度（像小木牌有厚度）
        Box(
            Modifier
                .fillMaxWidth()
                .height(height)
                .padding(top = 4.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(depth.copy(alpha = 0.65f))
        )
        Column(
            Modifier
                .fillMaxWidth()
                .height(height)
                .clip(RoundedCornerShape(15.dp))
                .background(Brush.verticalGradient(listOf(woodTop, woodBot)))
                .border(2.dp, Color(0xFF8C5A2B).copy(alpha = if (enabled) 0.55f else 0.25f), RoundedCornerShape(15.dp))
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 木纹 + 钉子（两颗小圆钉由两边的圆点表示）
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Text("●", fontSize = 5.sp, color = Color(0xFF6E4A26).copy(alpha = 0.65f))
                Spacer(Modifier.width(8.dp))
                Text(
                    text,
                    color = if (enabled) Color(0xFFFFF8EC) else Color(0xFFF4EEE7),
                    fontSize = 16.5.sp,
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.6.sp,
                    style = TextStyle(shadow = Shadow(color = Color(0x66000000), blurRadius = 3f, offset = Offset(0f, 1.5f)))
                )
                Spacer(Modifier.width(8.dp))
                Text("●", fontSize = 5.sp, color = Color(0xFF6E4A26).copy(alpha = 0.65f))
            }
        }
    }
}

/**
 * 锅铲形按钮：白铲面 + 木色长柄，按下去也压扁回弹。
 */
@Composable
fun SpatulaButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tone: Color = Tokens.Tomato,
    height: Dp = 56.dp,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val sx by animateFloatAsState(
        targetValue = if (pressed && enabled) 1.035f else 1f,
        animationSpec = spring(dampingRatio = 0.38f, stiffness = 1000f),
        label = "spSx"
    )
    val sy by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.38f, stiffness = 1000f),
        label = "spSy"
    )
    Box(
        modifier
            .graphicsLayer { scaleX = sx; scaleY = sy }
            .height(height)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .height(height)
                .clip(SpatulaShape)
                .background(
                    if (enabled) Brush.verticalGradient(listOf(Color.White, Color(0xFFFFF3E6)))
                    else Brush.verticalGradient(listOf(Color(0xFFF1E7DC), Color(0xFFE9DED2)))
                )
                .border(1.6.dp, tones(tone, enabled), SpatulaShape)
                .padding(bottom = height * 0.28f),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text,
                color = if (enabled) tone else Tokens.InkFaint,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
        // 铲眼小洞
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = height * 0.10f)
                .size(6.dp)
                .clip(RoundedCornerShape(50))
                .background(tones(tone, enabled).copy(alpha = 0.55f))
        )
    }
}

private fun tones(tone: Color, enabled: Boolean) = if (enabled) tone.copy(alpha = 0.75f) else Tokens.Line

/** 统一主按钮：木牌 */
@Composable
fun ArcadePrimary(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, tone: Color = Tokens.Tomato, onClick: () -> Unit) {
    WoodSignButton(text = text, modifier = modifier, enabled = enabled, tone = tone, onClick = onClick)
}

/** 统一次按钮：锅铲 */
@Composable
fun ArcadeSecondary(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, tone: Color = Tokens.Tomato, onClick: () -> Unit) {
    SpatulaButton(text = text, modifier = modifier, enabled = enabled, tone = tone, onClick = onClick)
}

// ————————————————————— 面条计时条 —————————————————————

/**
 * 不再用直线进度条：一根正在被吃掉的「面条」，时间越少越短，末端一颗肉丸当进度头。
 * 最后 8 秒整根面会变红并呼吸闪烁。
 */
@Composable
fun NoodleTimerBar(
    leftMs: Int,
    totalMs: Int,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val frac = (leftMs.toFloat() / totalMs.coerceAtLeast(1)).coerceIn(0f, 1f)
    val urgent = leftMs in 1..8000
    val pulse by rememberInfiniteTransition(label = "noodle").animateFloat(
        initialValue = 0.45f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(320, easing = LinearEasing), RepeatMode.Reverse),
        label = "np"
    )
    val a = if (urgent) (0.55f + 0.45f * pulse) else 1f
    Canvas(modifier.fillMaxWidth().height(26.dp)) {
        val cy = size.height / 2f
        val w = size.width
        val stroke = 6.5.dp.toPx()
        // 碗沿轨道：一条浅色虚线，表示「原本有多长」
        val trackColor = Color(0xFFEAD6BF)
        drawLine(trackColor, Offset(0f, cy), Offset(w, cy), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
        val endX = w * frac
        if (endX > 2f) {
            // 波浪面条
            val path = Path()
            val amp = 3.6.dp.toPx()
            val wave = 15.dp.toPx()
            var x = 0f
            path.moveTo(0f, cy)
            while (x <= endX) {
                path.lineTo(x, cy + sin((x / wave) * 2f * PI.toFloat()) * amp)
                x += 2f
            }
            path.lineTo(endX, cy)
            val outer = if (urgent) Tokens.Red.copy(alpha = a) else Color(0xFFE3A63C)
            val inner = if (urgent) Color(0xFFFF8A7A).copy(alpha = a) else Color(0xFFFFE69A)
            drawPath(path, outer, style = Stroke(width = stroke + 3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(path, inner, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
            // 末端一颗肉丸（正在被吃掉的位置）
            val r = 7.dp.toPx()
            val ballColor = if (urgent) Tokens.Red.copy(alpha = a) else accent
            drawCircle(ballColor, r, Offset(endX.coerceAtMost(w - r), cy))
            drawCircle(Color.White.copy(alpha = 0.55f * a), r * 0.32f, Offset(endX.coerceAtMost(w - r) - r * 0.3f, cy - r * 0.3f))
        }
    }
}

// ————————————————————— 时间/生命告急闪烁 —————————————————————

/** 低时间 / 低生命：整屏边缘红色呼吸闪烁 */
@Composable
fun UrgentFlash(active: Boolean, modifier: Modifier = Modifier, color: Color = Tokens.Red) {
    if (!active) return
    val a by rememberInfiniteTransition(label = "urgent").animateFloat(
        initialValue = 0.12f, targetValue = 0.55f,
        animationSpec = infiniteRepeatable(tween(360), RepeatMode.Reverse),
        label = "ua"
    )
    Box(
        Modifier
            .then(modifier)
            .border(5.dp, color.copy(alpha = a))
    )
}

// ————————————————————— 开局「开火」信号 —————————————————————

/** 开局 1.2 秒的「开火！」闪字，配 IGNITE 音效 */
@Composable
fun FireSignal(token: Int, modifier: Modifier = Modifier) {
    val p = remember(token) { Animatable(1f) }
    LaunchedEffect(token) {
        if (token > 0) {
            p.snapTo(0f)
            p.animateTo(1f, tween(1300, easing = LinearEasing))
        }
    }
    if (token <= 0) return
    val t = p.value
    val fade = if (t < 0.72f) 1f else ((1f - t) / 0.28f).coerceIn(0f, 1f)
    val sc = 0.7f + 0.45f * (t / 0.22f).coerceAtMost(1f) - if (t > 0.22f) 0.12f * ((t - 0.22f) / 0.78f) else 0f
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Text(
            "开火！",
            fontSize = 30.sp,
            fontWeight = FontWeight.Black,
            fontStyle = FontStyle.Italic,
            color = Color(0xFFFFE066),
            style = TextStyle(
                shadow = Shadow(color = Color(0xFFD9351E), blurRadius = 12f, offset = Offset(2f, 3f))
            ),
            modifier = Modifier
                .padding(top = 14.dp)
                .graphicsLayer {
                    alpha = fade
                    scaleX = sc
                    scaleY = sc
                    rotationZ = -6f
                }
        )
    }
}

// ————————————————————— 圆体粗字分数 —————————————————————

/**
 * 统一分数：圆润粗字（SansSerif Black），得分时数字弹一下；
 * 连击（combo >= 2）时旁边有小火苗/小蒜瓣跳动。
 */
@Composable
fun PopScore(
    score: Int,
    popToken: Int,
    combo: Int = 0,
    accent: Color = Tokens.TomatoDeep,
    fontSize: Int = 34,
    modifier: Modifier = Modifier,
    label: String? = "分"
) {
    val pop = remember { Animatable(1f) }
    LaunchedEffect(popToken) {
        if (popToken > 0) {
            pop.snapTo(1f)
            pop.animateTo(1.22f, tween(80))
            pop.animateTo(1f, tween(160))
        }
    }
    val bounce by rememberInfiniteTransition(label = "combo").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(360, easing = LinearEasing), RepeatMode.Reverse),
        label = "cb"
    )
    Row(
        modifier.graphicsLayer {
            scaleX = pop.value
            scaleY = pop.value
        },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "$score",
            fontSize = fontSize.sp,
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Black,
            color = accent,
            lineHeight = (fontSize + 2).sp,
            style = TextStyle(
                shadow = Shadow(color = Color.White.copy(alpha = 0.9f), blurRadius = 4f, offset = Offset(0f, 2f))
            )
        )
        if (label != null) {
            Spacer(Modifier.width(3.dp))
            Text(label, fontSize = 11.sp, color = Tokens.InkFaint, modifier = Modifier.padding(top = (fontSize * 0.35f).dp))
        }
        if (combo >= 2) {
            Spacer(Modifier.width(4.dp))
            Text(
                if (combo >= 5) "🔥" else "🧄",
                fontSize = (fontSize * 0.42f).coerceIn(12f, 22f).sp,
                modifier = Modifier
                    .graphicsLayer {
                        translationY = -5.dp.toPx() * bounce
                        scaleX = 0.9f + 0.25f * bounce
                        scaleY = 0.9f + 0.25f * bounce
                    }
            )
            Text(
                "x$combo",
                fontSize = 13.sp,
                fontWeight = FontWeight.Black,
                color = Color(0xFFE4572E),
                modifier = Modifier.padding(start = 1.dp)
            )
        }
    }
}

// ————————————————————— 今日进度卡片（四阶段 + 消耗性道具奖励） —————————————————————

fun todayDateKey(): String =
    java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())

/**
 * 大厅顶部：四个游戏共用的「今日进度」。
 * 10% 水电 · 30% 温饱 · 50% 盈利 · 100% 大赚特赚；每到一个节点老板送消耗性道具（1-3 个，越强越少）。
 * 进度条刻度与文字分两层画：标签在条下方，不会再被 14dp 的条裁掉。
 * 默认折叠（只露标题 + 细条 + 百分比），点标题展开才看节点、老板碎碎念与下一节点奖励。
 */
@Composable
fun DailyRevenueCard(
    revenue: Int,
    nodes: Int,
    expanded: Boolean = false,
    onToggle: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val frac = (revenue.toFloat() / DAILY_TARGET).coerceIn(0f, 1f)
    val pct = ((revenue.toLong() * 100) / DAILY_TARGET).toInt().coerceIn(0, 100)
    val nextNode = (nodes + 1).coerceAtMost(DAILY_NODES)
    val nextNeed = (nodeRevenue(nextNode) - revenue).coerceAtLeast(0)
    val key = todayDateKey()
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Tokens.RCard))
            .background(Brush.verticalGradient(listOf(Color(0xFFFFF2DC), Color(0xFFFFE7C9))))
            .border(1.dp, Color(0xFFF0CFA2), RoundedCornerShape(Tokens.RCard))
            .padding(horizontal = 14.dp, vertical = if (expanded) 14.dp else 11.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .then(if (onToggle != null) Modifier.clickable { onToggle() } else Modifier)
                .padding(vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("今日进度", fontSize = 14.sp, fontWeight = FontWeight.Black, color = Tokens.Ink)
            Spacer(Modifier.width(8.dp))
            Text("$pct%", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Tokens.TomatoDeep)
            if (expanded) {
                Text("  $revenue / $DAILY_TARGET", fontSize = 11.sp, color = Tokens.InkFaint)
            }
            Spacer(Modifier.weight(1f))
            if (onToggle != null) {
                Text(
                    if (expanded) "收起 ▴" else "展开 ▾",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Tokens.InkSoft
                )
            }
        }
        if (!expanded) {
            // 折叠态：只留一条细进度 + 四个小刻度，一眼知道推到哪了
            Spacer(Modifier.height(7.dp))
            androidx.compose.foundation.layout.BoxWithConstraints(
                Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.7f))
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(frac)
                        .height(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Brush.horizontalGradient(listOf(Color(0xFFFFC24D), Color(0xFFFF8A3D), Tokens.Tomato)))
                )
                val w = maxWidth
                NODE_PCT.forEach { p ->
                    val reached = revenue.toLong() * 100 >= p.toLong() * DAILY_TARGET
                    Box(
                        Modifier
                            .offset(x = w * (p / 100f) - 0.5.dp)
                            .width(1.5.dp)
                            .height(8.dp)
                            .background(if (reached) Color.White.copy(alpha = 0.95f) else Color(0xFFD8BFA3))
                    )
                }
            }
            return@Column
        }
        Spacer(Modifier.height(8.dp))
        // 进度条 + 四个节点刻度
        androidx.compose.foundation.layout.BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(16.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.7f))
                .border(1.dp, Color(0xFFEBD3B7), RoundedCornerShape(50))
        ) {
            Box(
                Modifier
                    .fillMaxWidth(frac)
                    .height(16.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Brush.horizontalGradient(listOf(Color(0xFFFFC24D), Color(0xFFFF8A3D), Tokens.Tomato)))
            )
            val w = maxWidth
            NODE_PCT.forEach { p ->
                val reached = revenue.toLong() * 100 >= p.toLong() * DAILY_TARGET
                Box(
                    Modifier
                        .offset(x = w * (p / 100f) - 1.dp)
                        .width(2.dp)
                        .height(16.dp)
                        .background(if (reached) Color.White.copy(alpha = 0.95f) else Color(0xFFD8BFA3))
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        // 四个阶段图例：单独一行，不塞进进度条里
        Row(Modifier.fillMaxWidth()) {
            NODE_PCT.forEachIndexed { i, p ->
                val reached = i < nodes
                Column(
                    Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "${NODE_NAMES[i]} ${p}%",
                        fontSize = 9.5.sp,
                        fontWeight = if (reached) FontWeight.Black else FontWeight.SemiBold,
                        color = if (reached) Tokens.TomatoDeep else Tokens.InkFaint,
                        maxLines = 1
                    )
                    Text(
                        if (reached) "✓ 已发" else "待解锁",
                        fontSize = 8.sp,
                        color = if (reached) Color(0xFF3F8F4A) else Tokens.InkFaint.copy(alpha = 0.8f),
                        maxLines = 1
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            bossCurrentLine(revenue, nodes),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = Tokens.TomatoDeep,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = 0.65f))
                .padding(horizontal = 9.dp, vertical = 5.dp)
        )
        Spacer(Modifier.height(6.dp))
        if (nodes < DAILY_NODES) {
            val est = ((nextNeed + 14) / 15).coerceAtLeast(1)
            Text(
                "下一节点「${NODE_NAMES[nextNode - 1]}」${NODE_PCT[nextNode - 1]}%：还差 $nextNeed 点（约 $est 局）",
                fontSize = 10.5.sp,
                color = Tokens.InkSoft
            )
            Spacer(Modifier.height(3.dp))
            Text(
                "到点送：${stageRewardSummary(nextNode, key)}",
                fontSize = 10.sp,
                color = Tokens.InkFaint,
                lineHeight = 14.sp
            )
            Spacer(Modifier.height(3.dp))
            Text(
                if (nextNode < DAILY_NODES) "高级道具（强度 3）前几档不出，留到 100% 节点按概率开"
                else "100% 节点：高级道具与秘制高汤都是概率出现（今天的已定），没出就给普通/中级道具",
                fontSize = 9.5.sp,
                color = Tokens.InkFaint,
                lineHeight = 13.sp
            )
        } else {
            Text(
                "今日打烊啦！奖励都已发放，道具在游戏开局说明页 / 局内 HUD 使用",
                fontSize = 10.5.sp,
                color = Tokens.InkSoft
            )
        }
    }
}

// ————————————————————— 道具图标 / 道具条 —————————————————————

/** 道具图：有素材用素材，没就退个礼物盒 */
@Composable
fun ItemIcon(item: ArcadeItem, size: Dp = 26.dp, modifier: Modifier = Modifier) {
    if (hasSprite(item.art)) {
        Sprite(item.art, modifier.size(size))
    } else {
        Box(modifier.size(size), contentAlignment = Alignment.Center) {
            Text("🎁", fontSize = (size.value * 0.55f).sp)
        }
    }
}

/** 局内道具：横排小按钮，点一下立刻用掉一个（只列手里还有的局内道具） */
@Composable
fun InGameItemChips(
    gameId: String,
    counts: Map<String, Int>,
    onUse: (ArcadeItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val list = itemsOfGame(gameId).filter { it.timing == ItemTiming.IN && (counts[it.id] ?: 0) > 0 }
    if (list.isEmpty()) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        list.forEach { item ->
            val n = counts[item.id] ?: 0
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White)
                        .border(1.2.dp, Tokens.Tomato.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .clickable { onUse(item) },
                    contentAlignment = Alignment.Center
                ) {
                    ItemIcon(item, 24.dp)
                    Text(
                        "$n",
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Black,
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(1.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Tokens.Tomato)
                            .padding(horizontal = 3.5.dp, vertical = 0.dp)
                    )
                }
                Text(item.name, fontSize = 7.5.sp, color = Tokens.InkSoft, maxLines = 1, softWrap = false)
            }
        }
    }
}

/** 开局前道具：开局说明页里点一下备好（消耗一个，本局生效） */
@Composable
fun PreItemPicker(
    gameId: String,
    counts: Map<String, Int>,
    armed: Set<String>,
    onArm: (ArcadeItem) -> Unit,
    modifier: Modifier = Modifier
) {
    // 已备好的最后一件在背包里已经扣成 0 了，也要留在列表里让玩家看到「已备好」
    // 通用分数加成道具（gameId = all）四个游戏都能备
    val list = (itemsOfGame(gameId) + itemsOfGame(ARCADE_ALL_GAMES)).filter {
        it.timing == ItemTiming.PRE && ((counts[it.id] ?: 0) > 0 || it.id in armed)
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (list.isEmpty()) {
            Text(
                "开局前道具：暂无",
                fontSize = 10.5.sp,
                color = Tokens.InkFaint,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        } else {
            list.forEach { item ->
                val n = counts[item.id] ?: 0
                val on = item.id in armed
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (on) Color(0xFFE9F7EC) else Color.White.copy(alpha = 0.86f))
                        .border(1.dp, if (on) Tokens.Green.copy(alpha = 0.5f) else Tokens.Line, RoundedCornerShape(12.dp))
                        .clickable(enabled = !on) { onArm(item) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ItemIcon(item, 28.dp)
                    Spacer(Modifier.width(7.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${item.name} ×$n",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Tokens.Ink
                        )
                        Text(item.desc, fontSize = 9.5.sp, color = Tokens.InkSoft, lineHeight = 13.sp)
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (on) "✓ 已备好" else "点此备好",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (on) Color(0xFF3F8F4A) else Tokens.Tomato
                    )
                }
            }
        }
    }
}

/**
 * 通关后解锁的「无尽模式」开关：没通关记录时不显示（默认隐藏），解锁后也默认关闭。
 * 开启后这一局不触发通关目标，一直玩到时间/生命耗尽。
 */
@Composable
fun EndlessToggle(
    unlocked: Boolean,
    endless: Boolean,
    onChange: (Boolean) -> Unit,
    accent: Color,
    modifier: Modifier = Modifier
) {
    if (!unlocked) return
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (endless) accent.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.86f))
            .border(1.dp, if (endless) accent.copy(alpha = 0.55f) else Tokens.Line, RoundedCornerShape(12.dp))
            .clickable { onChange(!endless) }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("♾️", fontSize = 14.sp)
        Spacer(Modifier.width(7.dp))
        Column(Modifier.weight(1f)) {
            Text("无尽模式 · 已通关解锁", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Tokens.Ink)
            Text(
                if (endless) "本局不触发通关目标，一直刷到结束" else "默认关闭：按正常通关目标来",
                fontSize = 9.5.sp,
                color = Tokens.InkSoft
            )
        }
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier
                .width(38.dp)
                .height(21.dp)
                .clip(RoundedCornerShape(50))
                .background(if (endless) accent else Color(0xFFD8CFC4)),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                Modifier
                    .padding(start = if (endless) 19.dp else 2.dp)
                    .size(17.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White)
            )
        }
    }
}

/** 大厅道具背包：默认折叠，点开才看库存；道具胶囊可点，点一下显示它的效果 */
@Composable
fun ItemBagCard(
    counts: Map<String, Int>,
    expanded: Boolean = false,
    onToggle: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val owned = ARCADE_ITEMS.filter { (counts[it.id] ?: 0) > 0 }
    val total = owned.sumOf { counts[it.id] ?: 0 }
    var detailId by remember { mutableStateOf<String?>(null) }
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Tokens.RCard))
            .background(Brush.linearGradient(listOf(Tokens.SurfaceWarm, Tokens.SurfaceDeep)))
            .padding(horizontal = 14.dp, vertical = if (expanded) 14.dp else 11.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .then(if (onToggle != null) Modifier.clickable { onToggle() } else Modifier)
                .padding(vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("道具背包", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Tokens.Ink)
            Spacer(Modifier.width(8.dp))
            Text(
                if (total > 0) "$total 件" else "空",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (total > 0) Tokens.Tomato else Tokens.InkFaint
            )
            Spacer(Modifier.weight(1f))
            if (onToggle != null) {
                Text(
                    if (expanded) "收起 ▴" else "展开 ▾",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Tokens.InkSoft
                )
            }
        }
        if (!expanded) return@Column
        Spacer(Modifier.height(4.dp))
        Text("消耗品 · 用完即止 · 点道具看效果", fontSize = 9.5.sp, color = Tokens.InkFaint)
        Spacer(Modifier.height(8.dp))
        if (owned.isEmpty()) {
            Text(
                "还没有道具。推今日进度到节点，老板会送开局前 / 局内用的道具。",
                fontSize = 11.sp,
                color = Tokens.InkSoft,
                lineHeight = 15.sp
            )
        } else {
            (ARCADE_GAME_IDS + ARCADE_ALL_GAMES).forEach { gid ->
                val list = owned.filter { it.gameId == gid }
                if (list.isNotEmpty()) {
                    val gname = when (gid) {
                        "merge" -> "合成大龙虾"
                        "mole" -> "拍蒜"
                        "memory" -> "记菜单"
                        ARCADE_ALL_GAMES -> "通用 · 分数加成（任何游戏都能备）"
                        else -> "哐哐吃"
                    }
                    // 游戏名单独一行，道具按每行 4 个排：之前名字和道具挤在同一行，后面几个被压成竖排字
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(gname, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = Tokens.InkSoft)
                        Spacer(Modifier.height(3.dp))
                        list.chunked(4).forEach { line ->
                            Row(
                                Modifier.fillMaxWidth().padding(bottom = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                line.forEach { it2 ->
                                    val c = counts[it2.id] ?: 0
                                    val opened = detailId == it2.id
                                    Row(
                                        Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(if (opened) Color(0xFFFFE9C2) else Color.White.copy(alpha = 0.8f))
                                            .clickable { detailId = if (opened) null else it2.id }
                                            .padding(horizontal = 5.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        ItemIcon(it2, 18.dp)
                                        Spacer(Modifier.width(3.dp))
                                        Text(
                                            "${it2.name}×$c",
                                            fontSize = 9.sp,
                                            color = Tokens.Ink,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                        // 点中的道具：在它所属游戏下面展开效果说明
                        val sel = detailId?.let { arcadeItem(it) }?.takeIf { it.gameId == gid }
                        if (sel != null) {
                            Text(
                                "${sel.name}：${sel.desc}",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF7A4A12),
                                lineHeight = 14.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(Color(0xFFFFF3D9))
                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

// ————————————————————— 结算「差一点」提示条 —————————————————————

@Composable
fun HintRows(hints: List<String>, accent: Color, modifier: Modifier = Modifier) {
    if (hints.isEmpty()) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        hints.forEach { h ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.09f))
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("💡", fontSize = 11.sp)
                Spacer(Modifier.width(5.dp))
                Text(h, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = Tokens.Ink, lineHeight = 16.sp)
            }
        }
    }
}

/** 小气泡对话框（客人/娃娃/蒜头共用） */
@Composable
fun SpeechBubble(
    text: String,
    modifier: Modifier = Modifier,
    bg: Color = Color.White,
    fg: Color = Tokens.Ink,
    fontSize: Int = 12,
    tail: Boolean = true
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text,
            fontSize = fontSize.sp,
            fontWeight = FontWeight.Bold,
            color = fg,
            lineHeight = (fontSize + 4).sp,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(bg)
                .border(1.2.dp, fg.copy(alpha = 0.18f), RoundedCornerShape(12.dp))
                .padding(horizontal = 9.dp, vertical = 5.dp)
        )
        if (tail) {
            Text("▼", fontSize = 8.sp, color = bg, modifier = Modifier.offset(y = (-2).dp))
        }
    }
}
