package com.cheffoodie.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random
import com.cheffoodie.app.data.Sound

// 拍蒜 V2.0：目标分层，每种蒜/辣椒的声音和后果都不一样
private const val H_GARLIC = 1   // 白蒜 +10，闷闷的「啪」，拍扁
private const val H_PURPLE = 2   // 紫皮蒜 +30，更脆，溅紫色汁水
private const val H_SOLO = 3     // 独头蒜 +50，出现时间短，「哇，独头！」
private const val H_PEPPER = 4   // 干辣椒 -20，娃娃捂嘴跳两下 + 屏幕泛红 + 断连击
private const val H_KING = 5     // 蒜你狠金蒜 +100，7 关后出现，全场蒜头一起抖一下
private const val H_CLOCK = 6    // 闹钟：不加分，+5 秒
private const val H_PEEK = 7     // 假动作：吐舌嘲讽

/** 洞里的东西：kind + token（token 变了就重放一次冒头动画） */
private data class Hole(val kind: Int, val token: Int)

enum class GamePhase { INTRO, PLAY, CLEAR, OVER }

/** 拍蒜通关线：本局最终得分到 1 万分提示通关（通关记录解锁无尽模式） */
const val MOLE_CLEAR_SCORE = 10_000

/** 难度封顶关：第 10 关起出怪节奏、目标档位与停留时间都不再变难（只涨关卡号） */
private const val MOLE_MAX_LV = 10

/** 除假动作外，所有目标的最小停留时间 0.7 秒（停留整体收紧，第 10 关压到这个下限） */
private const val MOLE_MIN_STAY_MS = 700L

/** 单颗蒜最高分值：关卡再高也不超过 500 分 */
const val MOLE_POINT_CAP = 500

/**
 * 过关分值成长倍率：每过一关单颗蒜分值 +18%（复利），第 1 关为 1.0 倍。
 * 关卡越高分数涨得越明显，单颗封顶 500 分。
 */
private fun molePointMul(level: Int): Float =
    Math.pow(1.18, (level - 1).coerceAtLeast(0).toDouble()).toFloat()

/** 每关基础（第 1 关）分值：白蒜 10 / 紫皮蒜 20 / 独头蒜 30 / 蒜你狠 50 */
private fun garlicBase(kind: Int): Int = when (kind) {
    H_PURPLE -> 20
    H_SOLO -> 30
    H_KING -> 50
    else -> 10
}

/** 某关某种蒜的分值 = 基础分 × 关卡倍率，封顶 500 分 */
private fun garlicPoints(kind: Int, level: Int): Int =
    (garlicBase(kind) * molePointMul(level)).toInt().coerceIn(1, MOLE_POINT_CAP)

/** 某关干辣椒扣分（与分值同倍率成长） */
private fun pepperPenalty(level: Int): Int =
    (20 * molePointMul(level)).toInt().coerceAtLeast(20)

/** 某关疯狂加时单次加分（基础 5 分，同倍率成长） */
private fun overtimeBonus(level: Int): Int =
    (5 * molePointMul(level)).toInt().coerceAtLeast(5)

/** 连击加分：连得越多每颗多给分（封顶 +20×倍率/4，随关卡成长） */
private fun moleComboBonus(combo: Int, level: Int): Int =
    ((combo - 1).coerceIn(0, 20) * molePointMul(level) / 4f).toInt()

/** 各目标出现概率（与 rollKind 同一套参数；给过关目标估算用） */
private data class MoleRates(
    val white: Float, val purple: Float, val solo: Float, val king: Float,
    val pepper: Float, val clock: Float, val peek: Float
)

private fun moleRates(level: Int, tier: Int): MoleRates {
    val pepperRate = (0.09f + tier * 0.01f).coerceAtMost(0.15f)
    val highMul = when {
        level <= 2 -> 0f
        level == 3 -> 0.30f
        level == 4 -> 0.55f
        level == 5 -> 0.80f
        else -> 1f
    }
    val purpleRate = (0.13f + tier * 0.02f).coerceAtMost(0.30f) * highMul
    val soloRate = if (level <= 2) 0f else (0.06f + tier * 0.008f).coerceAtMost(0.14f) * highMul
    val peekRate = if (tier >= 1) (0.03f + (tier - 1) * 0.04f).coerceAtMost(0.16f) else 0f
    val kingRate = if (level >= 7) (0.03f + (level - 7) * 0.012f).coerceAtMost(0.11f) else 0f
    val clockRate = 0.035f
    val white = (1f - pepperRate - purpleRate - soloRate - kingRate - clockRate - peekRate).coerceAtLeast(0f)
    return MoleRates(white, purpleRate, soloRate, kingRate, pepperRate, clockRate, peekRate)
}

/**
 * 过关目标分：按「正常手速拍满约 30 秒能拿到的期望分」反推（出怪越快、单颗分越高，目标同步抬高），
 * 保证每关都要拍 30 秒左右，不会几秒就过一关。
 */
private fun moleGoal(level: Int): Int {
    val t = tuneOf(level)
    val (speed, density) = molePace(level)
    val gapMs = 540f / (speed * density)
    // 30 秒内冒头数（第 3 档起 22% 概率一次冒两颗，同样计入）
    var spawns = 30_000.0 / gapMs
    if (t.tier >= 3) spawns *= 1.22
    val mul = molePointMul(level)
    fun pts(base: Int) = (base * mul).toInt().coerceIn(1, MOLE_POINT_CAP).toDouble()
    val r = moleRates(level, t.tier)
    val ev = r.white * pts(10) + r.purple * pts(20) + r.solo * pts(30) + r.king * pts(50)
    // 0.65：按「正常手速能拍到六成半」估，目标大约要拍满 30 秒才够得着；取整到 10 分
    return (Math.round(ev * spawns * 0.65 / 10.0) * 10).coerceAtLeast(100).toInt()
}

/**
 * 每关基础时长与过关分（出怪难度第 10 关后封顶；过关分按约 30 秒的期望收益算）。
 * 限时必须比「拍满 30 秒」宽裕：45 秒 × margin，最少 40 秒，留出失误与被辣椒扣分的余量。
 */
private fun moleConfig(level: Int): Pair<Int, Int> {
    val t = tuneOf(level.coerceIn(1, MOLE_MAX_LV))
    val ms = (45_000 * t.margin).toInt().coerceAtLeast(40_000)
    return ms to moleGoal(level)
}

/**
 * 拍蒜的节奏曲线：前 6 关照旧；6 关之后对数缓增，越往后加得越少。
 * 第 10 关起封顶（speed≈1.352 / density≈1.315），再往后只涨关卡号不加难度。
 */
private fun molePace(level: Int): Pair<Float, Float> {
    val lv = level.coerceIn(1, MOLE_MAX_LV)
    if (lv <= 6) {
        val t = tuneOf(lv)
        return t.speed to t.density
    }
    val over = (lv - 6).toFloat()
    val speed = 1.15f + 0.60f * kotlin.math.ln(1f + over * 0.10f)
    val density = 1.18f + 0.40f * kotlin.math.ln(1f + over * 0.10f)
    return speed to density
}

private fun isGarlicKind(kind: Int): Boolean =
    kind == H_GARLIC || kind == H_PURPLE || kind == H_SOLO || kind == H_KING

private fun garlicName(kind: Int): String = when (kind) {
    H_PURPLE -> "紫皮蒜"
    H_SOLO -> "独头蒜"
    H_KING -> "蒜你狠"
    else -> "白蒜"
}

@Composable
fun TapGarlicScreen(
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
    var phase by remember { mutableStateOf(GamePhase.INTRO) }
    var endless by remember { mutableStateOf(false) }
    var level by remember { mutableIntStateOf(1) }
    var score by remember { mutableIntStateOf(0) }
    var levelScore by remember { mutableIntStateOf(0) }
    var combo by remember { mutableIntStateOf(0) }
    var maxCombo by remember { mutableIntStateOf(0) }
    var garlicHit by remember { mutableIntStateOf(0) }
    var purpleHit by remember { mutableIntStateOf(0) }
    var soloHit by remember { mutableIntStateOf(0) }
    var kingHit by remember { mutableIntStateOf(0) }
    var clockHit by remember { mutableIntStateOf(0) }
    var pepperHit by remember { mutableIntStateOf(0) }
    // 初始值给开局页预览用：与第 1 关真实限时一致（V2.7 起第 1 关 45 秒），开打后由 startLevel 重新赋值
    var leftMs by remember { mutableIntStateOf(moleConfig(1).first) }
    var holes by remember { mutableStateOf(List(9) { Hole(0, 0) }) }
    var stampAt by remember { mutableStateOf(List(9) { 0 }) }
    var stampText by remember { mutableStateOf(List(9) { "" }) }
    // 被拍后的定格状态：kind + token（token 变了就重放一次拍扁/拍爆动画）
    var hitKind by remember { mutableStateOf(List(9) { 0 }) }
    var hitAt by remember { mutableStateOf(List(9) { 0 }) }
    var runId by remember { mutableIntStateOf(0) }
    var fireToken by remember { mutableIntStateOf(0) }
    var isNew by remember { mutableStateOf(false) }
    var submitted by remember { mutableStateOf(false) }
    var clearGain by remember { mutableStateOf("") }
    var assistUsed by remember { mutableStateOf(false) }
    // 计分弹跳 / 小娃娃说话 / 吃辣跳两下 / 屏幕泛红 / 全场蒜抖一抖
    var popToken by remember { mutableIntStateOf(0) }
    var dollSay by remember { mutableStateOf("拍就完事了") }
    var dollSayToken by remember { mutableIntStateOf(0) }
    var dollHop by remember { mutableIntStateOf(0) }
    var edgeFlash by remember { mutableStateOf(false) }
    var edgeToken by remember { mutableIntStateOf(0) }
    var quakeToken by remember { mutableIntStateOf(0) }
    // 本关内「蒜你狠」与闹钟的次数限制
    var kingCount by remember { mutableIntStateOf(0) }
    var kingMax by remember { mutableIntStateOf(1) }
    var clockCount by remember { mutableIntStateOf(0) }
    var clockMax by remember { mutableIntStateOf(0) }
    // 疯狂加时：最后 3 秒，每拍中一个蒜 +5 分并 +0.5s，最多延 3s
    var bonusAddedMs by remember { mutableIntStateOf(0) }
    // 道具：开局前（铜铃 +4s / 金蒜种子必出金蒜）+ 局内（桃木拍清辣椒 / 酸梅汤冻结 4s）
    var armedPre by remember { mutableStateOf(setOf<String>()) }
    var runBonusMs by remember { mutableIntStateOf(0) }
    // 本局分数加成道具（10% / 20% / 50%，同一局只备一个）与是否通关收尾
    var runBonusPct by remember { mutableIntStateOf(0) }
    var clearedRun by remember { mutableStateOf(false) }
    var seedKingPending by remember { mutableStateOf(false) }
    var freezeMs by remember { mutableIntStateOf(0) }
    // 长香（高级道具）：本局时间到了自动再续 5 秒，只救一次
    var rescueLeft by remember { mutableIntStateOf(0) }
    // 本局累计的「差一点」数据
    val prevScore = remember { prevScoreIn }
    var comment by remember { mutableStateOf("") }
    var hints by remember { mutableStateOf(listOf<String>()) }
    var endTitle by remember { mutableStateOf(bossRunTitle()) }
    // 中途点返回：先弹确认，防误触
    var confirmExit by remember { mutableStateOf(false) }

    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val cfg = moleConfig(level)

    /** 本关实际时长 = 基础时长 + 铜铃道具（本局每关多 4 秒） */
    fun totalMs(lv: Int): Int = moleConfig(lv).first + runBonusMs

    /** 本局最终得分：原始分 + 分数加成道具 */
    fun finalOf(raw: Int): Int = withScoreBonus(raw, runBonusPct)

    fun dollTalk(text: String) {
        dollSay = text
        dollSayToken += 1
    }

    fun armPre(item: ArcadeItem) {
        if (item.id in armedPre) return
        if ((itemCounts[item.id] ?: 0) <= 0) return
        // 分数加成道具同一局只能备一个（10% / 20% / 50% 不叠加）
        if (!canArmScoreBonus(armedPre, item)) return
        // 先只在本页标记「备好」，真正开打（startRun）才扣道具：中途退出不亏
        armedPre = armedPre + item.id
    }

    /** 局内道具 */
    fun useItem(item: ArcadeItem) {
        if (phase != GamePhase.PLAY) return
        when (item.id) {
            "ga_sweep" -> {
                if (!onConsumeItem(item.id)) return
                holes = holes.map { if (it.kind == H_PEPPER) Hole(0, 0) else it }
                dollTalk("辣椒都拍扁啦！")
                Sound.play(Sound.Cue.WOOD, force = soundOn)
            }
            "ga_tea" -> {
                if (!onConsumeItem(item.id)) return
                freezeMs += 4_000
                dollTalk("嘶——透心凉！")
                Sound.play(Sound.Cue.ITEM, force = soundOn)
            }
        }
    }

    /** 闹钟每局随机出现 0~2 次（小概率冒出来，看运气） */
    fun randomClockCount(): Int {
        val r = Random.nextFloat()
        return when {
            r < 0.45f -> 0
            r < 0.85f -> 1
            else -> 2
        }
    }

    /** 抽这一格冒什么，概率按关卡与次数限制动态调 */
    fun rollKind(lv: Int, tier: Int): Int {
        val pepperRate = (0.09f + tier * 0.01f).coerceAtMost(0.15f)   // 低难度 ≤15%
        // 高分道具（紫皮 +30 / 独头 +50）前期收紧：1-2 关不出，3-5 关逐步放开，避免前期太容易过关
        val highMul = when {
            lv <= 2 -> 0f
            lv == 3 -> 0.30f
            lv == 4 -> 0.55f
            lv == 5 -> 0.80f
            else -> 1f
        }
        val purpleRate = (0.13f + tier * 0.02f).coerceAtMost(0.30f) * highMul
        val soloRate = if (lv <= 2) 0f else (0.06f + tier * 0.008f).coerceAtMost(0.14f) * highMul
        val peekRate = if (tier >= 1) (0.03f + (tier - 1) * 0.04f).coerceAtMost(0.16f) else 0f
        val clockRate = if (clockCount < clockMax) 0.035f else 0f
        // 蒜你狠：7 关以后才有，关卡越高概率越大；前期一局最多 1 次，后期放宽
        val kingRate = if (lv >= 7 && kingCount < kingMax) {
            (0.03f + (lv - 7) * 0.012f).coerceAtMost(0.11f)
        } else 0f
        // 金蒜种子：本局还没出过金蒜时，每次冒头 45% 概率直接塞一个（必出一次）
        if (seedKingPending && Random.nextFloat() < 0.45f) {
            seedKingPending = false
            return H_KING
        }
        val roll = Random.nextFloat()
        var acc = 0f
        acc += pepperRate; if (roll < acc) return H_PEPPER
        acc += purpleRate; if (roll < acc) return H_PURPLE
        acc += soloRate; if (roll < acc) return H_SOLO
        acc += kingRate; if (roll < acc) return H_KING
        acc += clockRate; if (roll < acc) return H_CLOCK
        acc += peekRate; if (roll < acc) return H_PEEK
        return H_GARLIC
    }

    fun startRun() {
        val armed = armedPre.filter { onConsumeItem(it) }.toSet()
        armedPre = emptySet()
        runBonusMs = if ("ga_bell" in armed) 4_000 else 0
        runBonusPct = scoreBonusPct(armed)
        clearedRun = false
        seedKingPending = "ga_lucky" in armed
        rescueLeft = if ("ga_incense" in armed) 1 else 0
        freezeMs = 0
        level = 1; score = 0; levelScore = 0; combo = 0; maxCombo = 0
        garlicHit = 0; purpleHit = 0; soloHit = 0; kingHit = 0; clockHit = 0; pepperHit = 0
        isNew = false; submitted = false
        leftMs = totalMs(1)
        holes = List(9) { Hole(0, 0) }
        stampAt = List(9) { 0 }
        stampText = List(9) { "" }
        hitKind = List(9) { 0 }
        hitAt = List(9) { 0 }
        assistUsed = false
        bonusAddedMs = 0
        kingCount = 0; kingMax = 1
        clockCount = 0; clockMax = randomClockCount()
        dollTalk("开拍！")
        if (assist.state == "ok" || assist.state == "wait") assist.consume()
        runId += 1
        fireToken += 1
        Sound.play(Sound.Cue.IGNITE, force = soundOn)
        phase = GamePhase.PLAY
    }

    fun startLevel(lv: Int) {
        level = lv
        levelScore = 0
        leftMs = totalMs(lv)
        holes = List(9) { Hole(0, 0) }
        stampAt = List(9) { 0 }
        stampText = List(9) { "" }
        hitKind = List(9) { 0 }
        hitAt = List(9) { 0 }
        bonusAddedMs = 0
        freezeMs = 0
        kingCount = 0
        kingMax = 1 + if (lv >= 11) 1 else 0
        clockCount = 0
        clockMax = randomClockCount()
        dollTalk("第 $lv 关，开拍！")
        runId += 1
        fireToken += 1
        Sound.play(Sound.Cue.IGNITE, force = soundOn)
        phase = GamePhase.PLAY
    }

    fun finish(cleared: Boolean = false) {
        if (phase == GamePhase.OVER) return
        phase = GamePhase.OVER
        holes = List(9) { Hole(0, 0) }
        clearedRun = cleared
        if (cleared) onCleared()
        Sound.play(Sound.Cue.COVER, force = soundOn)
        val total = finalOf(score)
        // 先不提交：本局可能还会用救场道具续上；真正收摊 / 下一局 / 退出时再由 settle() 提交一次
        isNew = total > best
        comment = randomBossComment()
        endTitle = if (cleared) "通关！一万分蒜王就是你" else bossRunTitle()
        val goal = moleConfig(level).second
        val list = ArrayList<String>()
        diffHint(total, prevScore)?.let { list.add(it) }
        if (cleared) {
            list.add("已通关！开局页解锁「无尽模式」，打开后不触发通关一直刷")
        } else if (levelScore in 1 until goal) {
            list.add("第 $level 关差 ${goal - levelScore} 分就过了，再来一把")
        }
        if (maxCombo >= 5) list.add("最长连击 x$maxCombo，手速还能更快")
        hints = list
    }

    /** 真正收摊：按最终得分（含加成）结算进榜一次；没用上的搭子请求顺带清掉 */
    fun settle() {
        if (submitted) return
        submitted = true
        if (score > 0) onRunOver(finalOf(score), level)
        if (assist.state == "wait" || assist.state == "ok") {
            assistUsed = true
            assist.consume()
        }
    }

    /** 中途退出：按当前分数（含加成）结算进榜 */
    fun exit() {
        settle()
        onBack()
    }

    /** 游戏中途点返回 / 系统返回：先确认再退出 */
    fun requestExit() {
        if (phase == GamePhase.PLAY || phase == GamePhase.CLEAR) confirmExit = true else exit()
    }

    /** 续 5 秒接着拍：背包里的长香（本局已备或现用一支）与搭子送的长香都走这里 */
    fun revive() {
        leftMs = 5_000
        holes = List(9) { Hole(0, 0) }
        stampAt = List(9) { 0 }
        stampText = List(9) { "" }
        hitKind = List(9) { 0 }
        hitAt = List(9) { 0 }
        dollTalk("长香续上了！")
        Sound.play(Sound.Cue.ITEM, force = soundOn)
        phase = GamePhase.PLAY
    }

    /** 本局还能自己救：已备长香，或背包里还有长香 */
    fun canSelfRescue(): Boolean = rescueLeft > 0 || (itemCounts["ga_incense"] ?: 0) > 0

    fun useOwnRescue() {
        if (phase != GamePhase.OVER || clearedRun) return
        if (rescueLeft > 0) rescueLeft -= 1
        else if (!onConsumeItem("ga_incense")) return
        // 用道具救场就放弃这次搭子助力（每局只救一次）
        assistUsed = true
        if (assist.state == "wait" || assist.state == "ok") assist.consume()
        revive()
    }

    /** 搭子答应送来的长香：只能这局马上用，不能留到下一局 */
    fun useAssistGift() {
        if (phase != GamePhase.OVER || assistUsed) return
        assistUsed = true
        if (assist.state == "ok") assist.consume()
        revive()
    }

    fun declineAssistGift() {
        assistUsed = true
        if (assist.state == "ok") assist.consume()
    }

    DisposableEffect(Unit) {
        Sound.setScene(Sound.Scene.MOLE)
        onDispose {
            Sound.setScene(Sound.Scene.HOME)
            Sound.stopAmbient()
        }
    }

    fun passLevel() {
        if (phase != GamePhase.PLAY) return
        phase = GamePhase.CLEAR
        clearGain = "本关 ${levelScore} 分"
        holes = List(9) { Hole(0, 0) }
        Sound.play(Sound.Cue.CLEAR, force = soundOn)
    }

    // 倒计时（酸梅汤冻结时先走冻结时间；长香在时间到点自动续 5 秒，只救一次）
    LaunchedEffect(phase, level, runId) {
        if (phase != GamePhase.PLAY) return@LaunchedEffect
        while (phase == GamePhase.PLAY) {
            delay(100)
            if (freezeMs > 0) freezeMs = (freezeMs - 100).coerceAtLeast(0)
            else leftMs = (leftMs - 100).coerceAtLeast(0)
            if (leftMs <= 0) {
                if (!endless && finalOf(score) >= MOLE_CLEAR_SCORE) {
                    finish(cleared = true)
                    break
                }
                if (levelScore >= moleConfig(level).second) {
                    passLevel()
                    break
                }
                // 不再自动续：先进入终局暂停，由玩家在结算卡上选用长香 / 搭子道具或直接收摊
                finish()
                break
            }
        }
    }

    LowTimeTicker(leftMs = leftMs, soundOn = soundOn, thresholdMs = 8000)

    // 冒头
    LaunchedEffect(phase, level, runId) {
        if (phase != GamePhase.PLAY) return@LaunchedEffect
        val t = tuneOf(level)
        val (paceSpeed, paceDensity) = molePace(level)
        while (phase == GamePhase.PLAY) {
            // 停留时间收紧（较原放宽 30% 缩短）；第 10 关 paceSpeed≈1.352 时压到 0.7 秒下限
            val stayBase = (830f / paceSpeed * 1.05f).toLong().coerceAtLeast(MOLE_MIN_STAY_MS)
            val gap = (540f / (paceSpeed * paceDensity)).toLong().coerceAtLeast(180L)
            // 10 连后：所有蒜头提前 0.1 秒冒头（给「预判」的爽感，而不是一味加快速度）
            val lead = if (combo >= 10) 100L else 0L
            delay((gap - lead).coerceAtLeast(120L))
            if (phase != GamePhase.PLAY) break

            val free = holes.indices.filter { holes[it].kind == 0 }
            if (free.isEmpty()) continue
            val count = if (t.tier >= 3 && Random.nextFloat() < 0.22f && free.size >= 2) 2 else 1
            val picks = free.shuffled().take(count)
            picks.forEach { i ->
                val kind = rollKind(level, t.tier)
                if (kind == H_KING) kingCount += 1
                if (kind == H_CLOCK) clockCount += 1
                val token = holes[i].token + 1
                holes = holes.toMutableList().also { it[i] = Hole(kind, token) }
                // 各目标停留时间：除假动作外最小 0.8 秒；辣椒比普通蒜长 25%（好躲），
                // 独头 / 金蒜 / 闹钟也整体略微延长，第 10 关全部压到最低 0.8 秒
                val stayRaw = when (kind) {
                    H_PEPPER -> stayBase * 1.25f
                    H_SOLO -> stayBase * 0.80f
                    H_KING -> stayBase * 0.95f
                    H_CLOCK -> stayBase * 1.0f
                    H_PEEK -> stayBase * 0.45f
                    else -> stayBase.toFloat()
                }
                val stay = if (kind == H_PEEK) stayRaw.toLong() else stayRaw.toLong().coerceAtLeast(MOLE_MIN_STAY_MS)
                launch {
                    delay(stay)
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
        // 被拍后的定格：保留一下「拍扁的蒜 / 拍爆的辣椒 / 略略略」，然后再淡出
        val hitToken = hitAt[i] + 1
        hitAt = hitAt.toMutableList().also { it[i] = hitToken }
        hitKind = hitKind.toMutableList().also { it[i] = h.kind }
        val freezeMs = when (h.kind) {
            H_PEPPER -> 320L
            H_SOLO -> 300L
            H_KING -> 420L
            H_CLOCK -> 260L
            else -> 250L
        }
        scope.launch {
            delay(freezeMs)
            if (hitAt[i] == hitToken) {
                hitKind = hitKind.toMutableList().also { it[i] = 0 }
            }
        }
        val stampToken = stampAt[i] + 1
        // 最后 3 秒「疯狂加时」：拍中蒜额外 +5 分并 +0.5s（最多延 3s）
        val overtime = isGarlicKind(h.kind) && leftMs in 1..3000
        var addSec = 0
        when (h.kind) {
            H_GARLIC, H_PURPLE, H_SOLO, H_KING -> {
                combo += 1
                var add = garlicPoints(h.kind, level)
                // 连击加分：连得越多每颗多给分（随关卡成长，封顶见 moleComboBonus）
                add += moleComboBonus(combo, level)
                if (overtime) {
                    add += overtimeBonus(level)
                    val room = 3000 - bonusAddedMs
                    if (room > 0) {
                        val ext = minOf(500, room)
                        bonusAddedMs += ext
                        leftMs += ext
                        addSec = ext
                    }
                }
                score += add
                levelScore += add
                popToken += 1
                when (h.kind) {
                    H_GARLIC -> {
                        garlicHit += 1
                        Sound.playGarlic(force = soundOn, pitch = 0.92f + Random.nextFloat() * 0.12f)
                    }
                    H_PURPLE -> {
                        purpleHit += 1
                        Sound.playGarlic(force = soundOn, pitch = 1.28f)
                    }
                    H_SOLO -> {
                        soloHit += 1
                        dollTalk("哇，独头！")
                        Sound.playGarlic(force = soundOn, pitch = 1.42f)
                        Sound.play(Sound.Cue.POP, force = soundOn)
                    }
                    H_KING -> {
                        kingHit += 1
                        dollTalk("蒜你狠！")
                        quakeToken += 1
                        Sound.play(Sound.Cue.GOLD, force = soundOn)
                        Sound.playGarlic(force = soundOn, pitch = 0.78f)
                    }
                }
                stampText = stampText.toMutableList().also { it[i] = "+$add" }
                haptic.performHapticFeedback(
                    if (h.kind == H_GARLIC) HapticFeedbackType.TextHandleMove else HapticFeedbackType.LongPress
                )
                // 每 5 连：切菜声加速一档
                if (combo % 5 == 0) {
                    Sound.playChop(force = soundOn, step = (combo / 5 - 1).coerceIn(0, 4))
                    dollTalk("连击 x$combo！")
                }
                
            }
            H_CLOCK -> {
                clockHit += 1
                leftMs += 5000
                dollTalk("闹钟！")
                stampText = stampText.toMutableList().also { it[i] = "+5s" }
                Sound.play(Sound.Cue.ITEM, force = soundOn)
            }
            H_PEPPER -> {
                // 辣椒：扣分（基础 -20，同倍率成长）、断连击；娃娃捂嘴跳两下，屏幕边缘泛红 0.5 秒
                val penalty = pepperPenalty(level)
                pepperHit += 1
                combo = 0
                score = (score - penalty).coerceAtLeast(0)
                levelScore = (levelScore - penalty).coerceAtLeast(0)
                popToken += 1
                stampText = stampText.toMutableList().also { it[i] = "-$penalty" }
                dollTalk("好辣啊！嘶——哈")
                dollHop += 1
                edgeToken += 1
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                Sound.play(Sound.Cue.CHILI, force = soundOn)
            }
            H_PEEK -> {
                // 假动作：缩回去的那一下才算数，点到了只白拍一手，断连击不扣分
                combo = 0
                stampText = stampText.toMutableList().also { it[i] = "拍不着~" }
                dollTalk("略略略~")
                Sound.play(Sound.Cue.TAUNT, force = soundOn)
            }
        }
        stampAt = stampAt.toMutableList().also { it[i] = stampToken }
        scope.launch {
            delay(460)
            if (stampAt[i] == stampToken) {
                stampText = stampText.toMutableList().also { it[i] = "" }
            }
        }
        if (combo > maxCombo) maxCombo = combo
        // 通关：本局最终得分到 1 万分（无尽模式下不触发，一直拍到时间用尽）
        if (!endless && finalOf(score) >= MOLE_CLEAR_SCORE) {
            finish(cleared = true)
            return
        }
        if (levelScore >= moleConfig(level).second) passLevel()
    }

    // 屏幕边缘泛红 0.5 秒
    LaunchedEffect(edgeToken) {
        if (edgeToken > 0) {
            edgeFlash = true
            delay(500)
            edgeFlash = false
        }
    }
    LaunchedEffect(dollSayToken) {
        if (dollSayToken > 0) {
            delay(1500)
            dollSay = "继续拍！"
        }
    }
    LaunchedEffect(phase) {
        if (phase == GamePhase.PLAY) Sound.startAmbient(force = soundOn) else Sound.stopAmbient()
    }

    Box(Modifier.fillMaxSize()) {
        // 系统返回键 / 顶栏返回：游戏中先确认再退出，防止误触把一局丢了
        BackHandler { requestExit() }
        GameScaffold(
            game = game,
            best = best,
            onBack = { requestExit() },
            level = if (phase == GamePhase.INTRO) 1 else level,
            soundOn = soundOn,
            onToggleSound = onToggleSound,
            hud = {
                GameChip("第 $level 关", "$levelScore/${cfg.second}", accent = game.accent)
                GameChip("剩余", "${(leftMs + 999) / 1000}s", alert = leftMs <= 8_000)
                if (freezeMs > 0) GameChip("冻结", "${(freezeMs + 999) / 1000}s", accent = Color(0xFF3F7FA8))
                InGameItemChips(gameId = "mole", counts = itemCounts, onUse = { useItem(it) })
                Spacer(Modifier.weight(1f))
                PopScore(
                    score = score,
                    popToken = popToken,
                    combo = combo,
                    accent = game.accent,
                    fontSize = 30
                )
            },
            // 通关收尾不走灰色「翻车」回味层，直接弹通关结算；有救场道具 / 搭子道具时也直接弹提示
            fail = phase == GamePhase.OVER && !clearedRun && !canSelfRescue() && (assistUsed || assist.state != "ok"),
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
                            title = endTitle,
                            score = finalOf(score),
                            level = level,
                            bestScore = best,
                            bestLevel = bestLevel,
                            isNew = isNew,
                            note = "拍中 $garlicHit 颗白蒜" +
                                (if (purpleHit > 0) "、$purpleHit 颗紫皮蒜" else "") +
                                (if (soloHit > 0) "、$soloHit 颗独头蒜" else "") +
                                (if (kingHit > 0) "、$kingHit 颗蒜你狠" else "") +
                                (if (clockHit > 0) "、$clockHit 个闹钟" else "") +
                                (if (pepperHit > 0) "，误拍 $pepperHit 次辣椒" else "") +
                                "，最长连击 $maxCombo。" +
                                (if (clearedRun) " 达成通关目标！" else ""),
                            comment = comment,
                            hints = hints,
                            bonusPct = runBonusPct,
                            bonus = finalOf(score) - score,
                            rescueOptions = if (!clearedRun && canSelfRescue()) {
                                listOf(
                                    RescueOption(
                                        if (rescueLeft > 0) "用「长香」（本局已备）续 5 秒接着拍"
                                        else "用「长香」×${itemCounts["ga_incense"] ?: 0} 续 5 秒接着拍"
                                    ) { useOwnRescue() }
                                )
                            } else emptyList(),
                            assistOffer = if (!clearedRun && !assistUsed && assist.state == "ok") {
                                AssistOffer(
                                    itemName = "长香",
                                    effect = "再续 5 秒接着拍",
                                    onUse = { useAssistGift() },
                                    onDecline = { declineAssistGift() }
                                )
                            } else null,
                            assist = if (assistUsed || assist.state == "ok" || clearedRun) null else assist,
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
            if (phase == GamePhase.PLAY || phase == GamePhase.CLEAR || phase == GamePhase.OVER) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NoodleTimerBar(leftMs = leftMs, totalMs = totalMs(level), accent = game.accent, modifier = Modifier.weight(1f))
                    if (leftMs <= 3000 && phase == GamePhase.PLAY) {
                        Text(
                            "疯狂加时！",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Black,
                            color = Tokens.Red,
                            fontStyle = FontStyle.Italic
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                // 小娃娃 + 对话框：被辣椒辣到会捂嘴跳两下
                MoleDoll(say = dollSay, hopToken = dollHop, modifier = Modifier.height(46.dp))
                Spacer(Modifier.height(4.dp))
                MoleBoard(
                    holes = holes,
                    stampAt = stampAt,
                    stampText = stampText,
                    hitKind = hitKind,
                    hitAt = hitAt,
                    quakeToken = quakeToken,
                    accent = game.accent,
                    modifier = Modifier.weight(1f)
                ) { tap(it) }
            }
            if (phase == GamePhase.INTRO) {
                LevelBanner(
                    level = 1,
                    goal = "看见蒜就拍！",
                    accent = game.accent,
                    title = "拍它！",
                    startLabel = "抡起小手",
                    extra = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            PreItemPicker(
                                gameId = "mole",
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
        // 时间告急：整屏边缘闪烁
        if (phase == GamePhase.PLAY && leftMs <= 8000) {
            UrgentFlash(active = true, modifier = Modifier.fillMaxSize())
        }
        // 吃到辣椒：屏幕边缘泛红 0.5 秒
        if (edgeFlash) {
            Box(
                Modifier
                    .fillMaxSize()
                    .border(9.dp, Tokens.Red.copy(alpha = 0.5f))
            )
        }
        // 最后 3 秒疯狂加时：底部闪烁字
        if (phase == GamePhase.PLAY && leftMs in 1..3000) {
            val pulse by rememberInfiniteTransition(label = "ot").animateFloat(
                initialValue = 0.35f, targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(200), RepeatMode.Reverse), label = "op"
            )
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                Text(
                    "疯狂加时！",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Black,
                    fontStyle = FontStyle.Italic,
                    color = Color(0xFFD9351E),
                    modifier = Modifier
                        .padding(bottom = 6.dp)
                        .graphicsLayer { alpha = pulse }
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.9f))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
        }
        ExitConfirmDialog(
            visible = confirmExit,
            onKeep = { confirmExit = false },
            onLeave = { confirmExit = false; exit() }
        )
    }
}

/** 拍蒜里的小娃娃：辣到会捂嘴跳两下，平时说说骚话 */
@Composable
private fun MoleDoll(say: String, hopToken: Int, modifier: Modifier = Modifier) {
    val hop = remember { Animatable(0f) }
    LaunchedEffect(hopToken) {
        if (hopToken > 0) {
            hop.snapTo(0f)
            hop.animateTo(1f, tween(520, easing = LinearEasing))
        }
    }
    val t = if (hopToken > 0) hop.value else 1f
    // 两次小跳
    val jump = if (hopToken > 0 && t < 1f) {
        val a = (t / 0.5f).coerceIn(0f, 1f)
        val b = ((t - 0.5f) / 0.5f).coerceIn(0f, 1f)
        if (t < 0.5f) kotlin.math.sin(a * Math.PI).toFloat() else kotlin.math.sin(b * Math.PI).toFloat() * 0.8f
    } else 0f
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(46.dp)
                .graphicsLayer { translationY = -8.dp.toPx() * jump }
        ) {
            if (hasSprite("ct_girl")) {
                Sprite("ct_girl", Modifier.fillMaxSize())
            } else {
                GameArt(Modifier.fillMaxSize(), zoom = 1.35f) { u -> fatBoyArt(u, Face.HAPPY) }
            }
            if (jump > 0.05f) {
                Text("🤭", fontSize = 16.sp, modifier = Modifier.align(Alignment.Center))
            }
        }
        Spacer(Modifier.width(6.dp))
        SpeechBubble(text = say, fontSize = 11, tail = false)
    }
}

@Composable
private fun MoleBoard(
    holes: List<Hole>,
    stampAt: List<Int>,
    stampText: List<String>,
    hitKind: List<Int>,
    hitAt: List<Int>,
    quakeToken: Int,
    accent: Color,
    modifier: Modifier = Modifier,
    onTap: (Int) -> Unit
) {
    Box(modifier.fillMaxWidth().padding(top = 2.dp), contentAlignment = Alignment.Center) {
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
                            hit = hitKind[i],
                            hitToken = hitAt[i],
                            quakeToken = quakeToken,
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
    hit: Int,
    hitToken: Int,
    quakeToken: Int,
    accent: Color,
    modifier: Modifier = Modifier,
    onTap: () -> Unit
) {
    val active = hole.kind != 0
    val peek = hole.kind == H_PEEK
    val taunt by rememberInfiniteTransition(label = "taunt").animateFloat(
        initialValue = -9f,
        targetValue = 9f,
        animationSpec = infiniteRepeatable(tween(130), RepeatMode.Reverse),
        label = "tauntDeg"
    )
    val rise by animateFloatAsState(
        if (active) 1f else 0f,
        tween(if (peek) 70 else 130),
        label = "rise"
    )
    val sink = if (peek) 0.24f else 0f
    // 蒜你狠被拍中：所有洞里的蒜跟着抖一下
    val quake = remember { Animatable(0f) }
    LaunchedEffect(quakeToken) {
        if (quakeToken > 0) {
            quake.snapTo(0f)
            quake.animateTo(1f, tween(420, easing = LinearEasing))
        }
    }
    val sh = if (quakeToken > 0) (1f - quake.value).coerceIn(0f, 1f) else 0f
    val shakeX = kotlin.math.sin(quake.value * 6f * Math.PI).toFloat() * 3.2f * sh

    Box(
        modifier
            .fillMaxSize()
            .graphicsLayer { translationX = shakeX.dp.toPx() }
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
                    when (hole.kind) {
                        // 辣椒洞红底，远远也能看出「别拍」
                        H_PEPPER -> Brush.verticalGradient(listOf(Color(0xFFE88B7A), Color(0xFFC05A4A)))
                        H_PURPLE -> Brush.verticalGradient(listOf(Color(0xFFD9B3E8), Color(0xFFA77AC0)))
                        H_SOLO -> Brush.verticalGradient(listOf(Color(0xFFFFF0C2), Color(0xFFE8C46A)))
                        H_KING -> Brush.verticalGradient(listOf(Color(0xFFFFE27A), Color(0xFFD9A61E)))
                        H_CLOCK -> Brush.verticalGradient(listOf(Color(0xFFBFE3F2), Color(0xFF7FB6CF)))
                        else -> Brush.verticalGradient(listOf(Color(0xFFCBAE8C), Color(0xFFB69470)))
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
                    .scale(if (peek) 0.72f else rise)
                    .graphicsLayer { rotationZ = if (peek) taunt else 0f }
            ) {
                when (hole.kind) {
                    H_GARLIC -> Sprite("garlic", Modifier.fillMaxSize().padding(3.dp))
                    H_PURPLE -> PlusGarlic("purple_garlic", "garlic", Modifier.fillMaxSize().padding(3.dp), glow = Color(0x555B2A7A))
                    H_SOLO -> PlusGarlic("solo_garlic", "garlic_gold", Modifier.fillMaxSize().padding(3.dp), glow = Color(0x66FFE9A8))
                    H_KING -> Sprite("garlic_gold", Modifier.fillMaxSize().padding(3.dp), glow = Color(0x66F5C542))
                    H_PEPPER -> Sprite("chili", Modifier.fillMaxSize().padding(3.dp))
                    H_CLOCK -> PlusGarlic("clock", "garlic", Modifier.fillMaxSize().padding(6.dp), glow = Color(0x66A8D8F0))
                    else -> if (hasSprite("garlic_taunt")) {
                        Sprite("garlic_taunt", Modifier.fillMaxSize().padding(3.dp))
                    } else {
                        Sprite("garlic_peek", Modifier.fillMaxSize().padding(6.dp))
                    }
                }
            }
            // 假动作的嘲讽气泡
            if (peek) {
                Text(
                    "略略略~",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    color = Tokens.TomatoDeep,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.96f))
                        .padding(horizontal = 7.dp, vertical = 1.dp)
                )
            }
            // 稀有目标的小名牌
            if (hole.kind == H_KING || hole.kind == H_SOLO || hole.kind == H_CLOCK) {
                Text(
                    when (hole.kind) {
                        H_KING -> "蒜你狠"
                        H_SOLO -> "独头"
                        else -> "+5s"
                    },
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Black,
                    color = when (hole.kind) {
                        H_KING -> Color(0xFF8A5A00)
                        H_SOLO -> Color(0xFF7A5A12)
                        else -> Color(0xFF1F5F7A)
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.92f))
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                )
            }
        }
        // 被拍后的定格：拍扁的蒜 / 拍爆的辣椒 / 点了假动作后的嘲讽
        if (!active && hit != 0) {
            MoleHit(hit, hitToken, Modifier.fillMaxSize().padding(6.dp))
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
                fontSize = if (stampText.startsWith("+5s")) 18.sp else 20.sp,
                fontWeight = FontWeight.Black,
                color = when {
                    stampText.startsWith("+") -> when (hole.kind) {
                        H_CLOCK -> Color(0xFF1F7A9A)
                        H_KING -> Color(0xFFB8860B)
                        H_PURPLE -> Color(0xFF7B3FA0)
                        else -> Tokens.Green
                    }
                    stampText.startsWith("-") -> Tokens.Red
                    stampText.startsWith("拍") || stampText.startsWith("略") -> Tokens.TomatoDeep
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

/** 有素材就用素材，没有就用兜底素材（新素材未安装时也能玩） */
@Composable
private fun PlusGarlic(id: String, fallback: String, modifier: Modifier = Modifier, glow: Color? = null) {
    Sprite(if (hasSprite(id)) id else fallback, modifier, glow = glow)
}

/** 拍中后短暂定格的恶搞画面：蒜压扁回弹，辣椒拍爆四溅，假动作被点则吐舌嘲讽。 */
@Composable
private fun MoleHit(kind: Int, token: Int, modifier: Modifier = Modifier) {
    val p = remember { Animatable(0f) }
    val dur = when (kind) {
        H_PEPPER -> 320
        H_SOLO -> 300
        H_KING -> 420
        else -> 250
    }
    LaunchedEffect(token) {
        p.snapTo(0f)
        p.animateTo(1f, tween(dur, easing = LinearEasing))
    }
    val t = p.value
    val fade = if (t > 0.68f) ((1f - t) / 0.32f).coerceIn(0f, 1f) else 1f

    Box(modifier, contentAlignment = Alignment.Center) {
        when (kind) {
            H_PEPPER -> {
                if (hasSprite("chili_burst")) {
                    Sprite(
                        "chili_burst",
                        Modifier.fillMaxSize().graphicsLayer {
                            // 拍爆：猛地鼓开再散掉，带一点旋转
                            val s = 0.78f + t * 0.42f
                            scaleX = s
                            scaleY = s
                            rotationZ = -10f + t * 26f
                            alpha = fade
                        },
                        glow = Color(0x66F2994A)
                    )
                } else {
                    GameArt(
                        Modifier.fillMaxSize().graphicsLayer {
                            val s = 0.85f + t * 0.3f
                            scaleX = s
                            scaleY = s
                            alpha = fade
                        }
                    ) { u -> chiliArt(u) }
                }
                if (t < 0.55f) {
                    Text(
                        "啪！",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Black,
                        color = Tokens.TomatoDeep,
                        modifier = Modifier.align(Alignment.TopEnd)
                    )
                }
            }
            H_PEEK -> {
                Sprite(
                    "garlic_taunt",
                    Modifier.fillMaxSize().graphicsLayer {
                        scaleX = 0.95f + t * 0.2f
                        scaleY = 0.95f + t * 0.2f
                        rotationZ = -12f + (t * 48f)
                        alpha = fade
                    }
                )
            }
            H_CLOCK -> {
                PlusGarlic(
                    "clock",
                    "garlic_gold",
                    Modifier.fillMaxSize().graphicsLayer {
                        scaleX = 1f + t * 0.25f
                        scaleY = 1f + t * 0.25f
                        alpha = fade
                    },
                    glow = Color(0x88A8D8F0)
                )
            }
            else -> {
                val squashId = if (hasSprite("garlic_squash")) "garlic_squash" else "garlic"
                val glow = when (kind) {
                    H_PURPLE -> Color(0xAA7B3FA0)
                    H_SOLO -> Color(0x88FFE9A8)
                    H_KING -> Color(0xAAF5C542)
                    else -> null
                }
                Sprite(
                    squashId,
                    Modifier.fillMaxSize().graphicsLayer {
                        // 拍扁：先被压扁，再轻微回弹
                        val press = (t / 0.3f).coerceAtMost(1f)
                        val settle = ((t - 0.3f) / 0.7f).coerceAtLeast(0f)
                        scaleX = 1.04f + press * 0.26f - settle * 0.1f
                        scaleY = 1.04f - press * 0.46f + settle * 0.08f
                        rotationZ = if (t < 0.45f) -5f + t * 12f else 0f
                        alpha = fade
                    },
                    glow = glow
                )
                // 紫皮蒜：溅出紫色汁水粒子
                if (kind == H_PURPLE && t < 1f) {
                    GameArt(Modifier.fillMaxSize()) { u ->
                        val juice = Color(0xFF8E44AD).copy(alpha = fade)
                        repeat(7) { k ->
                            val ang = (k * 51f + 20f) * Math.PI.toFloat() / 180f
                            val rr = (10f + t * 38f) * u
                            drawCircle(
                                juice,
                                radius = (4.2f - t * 2.4f).coerceAtLeast(1.2f) * u,
                                center = Offset(50f * u + kotlin.math.cos(ang) * rr, 50f * u + kotlin.math.sin(ang) * rr * 0.9f)
                            )
                        }
                    }
                }
                if (t < 0.5f) {
                    Text(
                        "啪！",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Black,
                        color = when (kind) {
                            H_PURPLE -> Color(0xFF7B3FA0)
                            H_KING -> Color(0xFFB8860B)
                            else -> Tokens.TomatoDeep
                        },
                        modifier = Modifier.align(Alignment.TopEnd)
                    )
                }
            }
        }
    }
}
