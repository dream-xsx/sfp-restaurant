package com.cheffoodie.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cheffoodie.app.data.Sound
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * 哐哐吃 V2.0：把「接物」做成「喂饱一个馋娃娃」。
 *
 * 去掉辣椒、炸弹、护盾，道具语义全部视觉化：
 *  - 菜品（冒热气）+10 / 大份 +20 / 加急 +30
 *  - 黄焖土豆（加命主角，金圈+旋转金光+「♥ +1 命」）**+1 命 + 100 分**，最多补到 5 条命；
 *    它不是普通菜品，漏接不扣命，缺命时掉率明显提高
 *  - 星星 +15：集 3 颗进 20 秒暴走
 *  - 大碗：短时变大（碗扣头上，露出两只眼睛）
 *  - 小风扇：落物变慢（贴着「凉」字）
 *  - 黑暗料理：-1 命、断连击（娃娃脸发绿 + 「这啥啊」），越到后期越常出来
 * 漏接菜品同样 -1 命、断连击（暴走期间不扣命）。
 * 初始 3 条命、上限 5 条（老板奖励可把初始抬到 5）；「回魂汤」高级道具/搭子助力可复活并加 1 条命。
 * 娃娃状态画在脸上/身上：饭粒=连击、鼓肚子=变大、身上绕星=暴走将至、脸发青=中毒。
 */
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
private const val K_POTATO = 3
private const val K_STAR = 4
private const val K_BOWL = 5
private const val K_FAN = 6
private const val K_DARK = 7

/** 初始生命 3 条、上限 5 条（常量在 ArcadeKit：CATCH_START_LIVES / CATCH_MAX_LIVES） */

/** 撑到 90 秒难度摸顶，之后稳住 */
private const val HEAT_MS = 90_000f

/** 暴走模式：连吃 3 颗星星触发，持续 20 秒 */
private const val RAGE_MS = 20_000
private const val RAGE_STAR_NEED = 3

/** 道具效果时长 */
private const val BOWL_MS = 6_000
private const val FAN_MS = 6_000

/** 接菜线：掉到娃娃头顶这条线就判定接没接到（头顶碰到就算接到），越靠上越宽容 */
private const val CATCH_LINE = 0.805f

/** 普通菜品：漏接会 -1 命。黄焖土豆是加命道具，不算菜品，漏了不扣命 */
private fun isDishKind(kind: Int): Boolean =
    kind == K_DISH || kind == K_BIG || kind == K_RUSH

/** 每样东西值多少分（固定分值，不随连击/暴走改变基础值） */
private fun dropScore(kind: Int): Int = when (kind) {
    K_DISH -> 10
    K_BIG -> 20
    K_RUSH -> 30
    K_POTATO -> 100
    K_STAR -> 15
    else -> 0
}

/** 分值档位的配色：角标和光圈共用 */
private fun tierColor(kind: Int): Color = when (kind) {
    K_STAR -> Color(0xFFC79A16)
    K_BIG -> Color(0xFFE07A2E)
    K_RUSH -> Color(0xFFC13F1B)
    K_POTATO -> Color(0xFFD9820B)
    K_BOWL -> Color(0xFF3F8F8F)
    K_FAN -> Color(0xFF4E86A8)
    K_DARK -> Color(0xFF6B3FA0)
    else -> Tokens.InkSoft
}

/** 是哪类拾取反馈：给动画和音效分色 */
private fun kindTone(kind: Int): Int = when (kind) {
    K_POTATO -> 4
    K_STAR -> 3
    K_BOWL, K_FAN -> 2
    K_DARK -> 1
    else -> 0
}

/** 接到的那一刻，在锅上方炸一下 */
private data class Spark(val x: Float, val tone: Int, val token: Int)

/** 黑暗料理吃到时的紫色烟圈 */
private data class DarkFx(val x: Float, val token: Int)

@Composable
fun CatchOrderScreen(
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
    onBack: () -> Unit,
    /** 吃相样式：0 原味不画嘴 / 1 鼓腮 / 2 小口 / 3 圆润大嘴 */
    mouthStyle: Int = 1,
    onMouthStyle: (Int) -> Unit = {}
) {
    var phase by remember { mutableStateOf(GamePhase.INTRO) }
    var score by remember { mutableIntStateOf(0) }
    var caught by remember { mutableIntStateOf(0) }
    var bigCaught by remember { mutableIntStateOf(0) }
    var rushCaught by remember { mutableIntStateOf(0) }
    var potatoCaught by remember { mutableIntStateOf(0) }
    var darkCaught by remember { mutableIntStateOf(0) }
    var missedDishes by remember { mutableIntStateOf(0) }
    var lives by remember { mutableIntStateOf(CATCH_START_LIVES) }
    var combo by remember { mutableIntStateOf(0) }
    var maxCombo by remember { mutableIntStateOf(0) }
    var elapsedMs by remember { mutableIntStateOf(0) }
    var items by remember { mutableStateOf(listOf<Drop>()) }
    var basketX by remember { mutableFloatStateOf(0.5f) }
    var runId by remember { mutableIntStateOf(0) }
    var isNew by remember { mutableStateOf(false) }
    var submitted by remember { mutableStateOf(false) }
    var slowMs by remember { mutableIntStateOf(0) }
    var bigMs by remember { mutableIntStateOf(0) }
    var flash by remember { mutableIntStateOf(0) }
    var popToken by remember { mutableIntStateOf(0) }
    var spark by remember { mutableStateOf<Spark?>(null) }
    var assistUsed by remember { mutableStateOf(false) }
    // 暴走：连吃星星计数 + 剩余时间 + 开场艺术字
    var rageMs by remember { mutableIntStateOf(0) }
    var starStreak by remember { mutableIntStateOf(0) }
    var maxStarStreak by remember { mutableIntStateOf(0) }
    var rageToken by remember { mutableIntStateOf(0) }
    var rageArt by remember { mutableStateOf("") }
    var rageCount by remember { mutableIntStateOf(0) }
    // 娃娃反馈
    var biteToken by remember { mutableIntStateOf(0) }
    var blushToken by remember { mutableIntStateOf(0) }
    var sickToken by remember { mutableIntStateOf(0) }
    var lifeLostToken by remember { mutableIntStateOf(0) }
    var showLifeLost by remember { mutableStateOf(false) }
    var showLifeGain by remember { mutableStateOf(false) }
    var lifeGainToken by remember { mutableIntStateOf(0) }
    var darkFx by remember { mutableStateOf<DarkFx?>(null) }
    var sayText by remember { mutableStateOf("") }
    var sayToken by remember { mutableIntStateOf(0) }
    // 换零食：改变下一局的道具分布
    var distVariant by remember { mutableIntStateOf(0) }
    var fireToken by remember { mutableIntStateOf(0) }
    // 道具：开局前（开胃汤/加命煎蛋）在 startRun 时生效；局内（超级大碗/吸菜勺）现场用
    var armedPre by remember { mutableStateOf(setOf<String>()) }
    var runSlowMul by remember { mutableFloatStateOf(1f) }
    var runExtraLife by remember { mutableIntStateOf(0) }
    var magnetMs by remember { mutableIntStateOf(0) }
    // 回魂汤（高级道具）：本局命用光时自动复活并加 1 条命，只救一次
    var reviveLeft by remember { mutableIntStateOf(0) }
    // 结算
    val prevScore = remember { prevScoreIn }
    var comment by remember { mutableStateOf("") }
    var hints by remember { mutableStateOf(listOf<String>()) }
    var endTitle by remember { mutableStateOf(bossRunTitle()) }
    var fullness by remember { mutableStateOf("") }
    // 黄焖土豆闪耀、暴走边框 / 星星光环
    val potatoShine by rememberInfiniteTransition(label = "pt").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(280), RepeatMode.Reverse), label = "sp"
    )
    val ragePulse by rememberInfiniteTransition(label = "ragePulse").animateFloat(
        initialValue = 0.35f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(300, easing = LinearEasing), RepeatMode.Reverse), label = "rp"
    )
    val starAura by rememberInfiniteTransition(label = "starAura").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(850, easing = LinearEasing), RepeatMode.Restart), label = "sa"
    )

    // 上限固定 5 条；「加命煎蛋」道具可把本局初始命 +1（封顶 5）
    val maxLives = CATCH_MAX_LIVES
    val startLives = (CATCH_START_LIVES + runExtraLife).coerceIn(CATCH_START_LIVES, maxLives)

    fun play(cue: Sound.Cue) = Sound.play(cue, force = soundOn)

    fun say(text: String) {
        sayText = text
        sayToken += 1
    }

    fun armPre(item: ArcadeItem) {
        if (item.id in armedPre) return
        if ((itemCounts[item.id] ?: 0) <= 0) return
        // 先只在本页标记「备好」，真正开打（startRun）才扣道具：中途退出不亏
        armedPre = armedPre + item.id
    }

    fun useItem(item: ArcadeItem) {
        if (phase != GamePhase.PLAY) return
        when (item.id) {
            "ct_bowl" -> if (onConsumeItem(item.id)) {
                bigMs = 8_000
                say("超级大碗！变大大大！")
                play(Sound.Cue.ITEM)
            }
            "ct_magnet" -> if (onConsumeItem(item.id)) {
                magnetMs = 3_000
                say("吸菜勺发功，全接住！")
                play(Sound.Cue.ITEM)
            }
            else -> {}
        }
    }

    fun startRun(reshuffle: Boolean = false) {
        if (reshuffle) distVariant = (distVariant + 1) % 3
        val armed = armedPre.filter { onConsumeItem(it) }.toSet()
        armedPre = emptySet()
        runSlowMul = if ("ct_soup" in armed) 0.85f else 1f
        runExtraLife = if ("ct_heart" in armed) 1 else 0
        reviveLeft = if ("ct_revive" in armed) 1 else 0
        magnetMs = 0
        score = 0; caught = 0; bigCaught = 0; rushCaught = 0; potatoCaught = 0
        darkCaught = 0; missedDishes = 0
        lives = (CATCH_START_LIVES + runExtraLife).coerceAtMost(maxLives); combo = 0; maxCombo = 0; elapsedMs = 0
        items = emptyList(); basketX = 0.5f; slowMs = 0; bigMs = 0
        isNew = false; submitted = false; assistUsed = false
        starStreak = 0; maxStarStreak = 0; rageMs = 0; rageArt = ""; rageCount = 0
        darkFx = null; showLifeLost = false; showLifeGain = false; spark = null; sayText = ""
        Sound.stopLoop()
        if (assist.state == "ok") assist.consume()
        runId += 1
        fireToken += 1
        play(Sound.Cue.IGNITE)
        phase = GamePhase.PLAY
        if (distVariant != 0) say("这局口味：${snackFlavor(distVariant)}")
    }

    fun finish() {
        if (phase == GamePhase.OVER) return
        phase = GamePhase.OVER
        items = emptyList()
        rageMs = 0
        rageArt = ""
        starStreak = 0
        darkFx = null
        Sound.stopLoop()
        Sound.stopAmbient()
        play(Sound.Cue.COVER)
        isNew = onRunOver(score, elapsedMs / 1000)
        submitted = true
        comment = randomBossComment()
        endTitle = bossRunTitle()
        fullness = when {
            caught >= 18 -> "撑到走不动，但嘴还想吃"
            caught >= 8 -> "七分饱，还能再战"
            else -> "这娃娃上辈子是饿死鬼"
        }
        val list = ArrayList<String>()
        diffHint(score, prevScore)?.let { list.add(it) }
        if (darkCaught > 0) {
            list.add("刚才如果没接那个黑暗料理，连击能上 ${maxCombo + darkCaught}")
        } else if (missedDishes > 0) {
            list.add("刚才漏了 $missedDishes 份菜，接稳点能多撑好久")
        }
        if (rageCount == 0 && maxStarStreak >= 2) {
            list.add("再来一次，最多还能多凑 ${3 - maxStarStreak} 颗星")
        }
        if (list.isEmpty()) list.add("接菜连击不断，分数翻着涨")
        hints = list
    }

    /** 中途退出：按当前分数结算进榜，已经结算过就不重复 */
    fun exit() {
        Sound.stopLoop()
        Sound.stopAmbient()
        if (!submitted && score > 0) onRunOver(score, elapsedMs / 1000)
        submitted = true
        onBack()
    }

    /** 搭子拉一把 / 复活：加 1 条命接着吃（与高级道具「回魂汤」同效果） */
    fun revive() {
        lives = 1
        items = emptyList()
        rageMs = 0
        rageArt = ""
        starStreak = 0
        darkFx = null
        magnetMs = 0
        showLifeLost = false
        say("回魂汤！又活过来啦")
        phase = GamePhase.PLAY
        runId += 1
    }

    LaunchedEffect(rageMs > 0) {
        if (rageMs > 0) Sound.startLoop(Sound.Cue.RAGE, force = soundOn) else Sound.stopLoop()
    }
    LaunchedEffect(phase) {
        if (phase == GamePhase.PLAY) Sound.startAmbient(force = soundOn) else Sound.stopAmbient()
    }
    DisposableEffect(Unit) {
        Sound.setScene(Sound.Scene.CATCH)
        onDispose {
            Sound.setScene(Sound.Scene.HOME)
            Sound.stopLoop()
            Sound.stopAmbient()
        }
    }
    LaunchedEffect(rageToken) {
        if (rageToken > 0) {
            rageArt = "暴走啦！"
            kotlinx.coroutines.delay(1100)
            rageArt = ""
        }
    }
    LaunchedEffect(darkFx?.token) {
        if (darkFx != null) {
            kotlinx.coroutines.delay(650)
            darkFx = null
        }
    }
    LaunchedEffect(lifeLostToken) {
        if (lifeLostToken > 0) {
            showLifeLost = true
            kotlinx.coroutines.delay(900)
            showLifeLost = false
        }
    }
    LaunchedEffect(lifeGainToken) {
        if (lifeGainToken > 0) {
            showLifeGain = true
            kotlinx.coroutines.delay(900)
            showLifeGain = false
        }
    }
    LaunchedEffect(sayToken) {
        if (sayToken > 0) {
            kotlinx.coroutines.delay(1000)
            sayText = ""
        }
    }

    // 只剩 1 条命：滴答 + 整屏边缘闪
    LaunchedEffect(lives, phase) {
        if (phase == GamePhase.PLAY && lives == 1) {
            while (phase == GamePhase.PLAY && lives == 1) {
                play(Sound.Cue.TICK)
                kotlinx.coroutines.delay(1000)
            }
        }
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
                if (bigMs > 0) bigMs = (bigMs - dtMs).coerceAtLeast(0)
                if (rageMs > 0) rageMs = (rageMs - dtMs).coerceAtLeast(0)
                if (magnetMs > 0) magnetMs = (magnetMs - dtMs).coerceAtLeast(0)

                val heat = (elapsedMs / HEAT_MS).coerceIn(0f, 1f)
                val inRage = rageMs > 0
                // 暴走期间风扇减速失效（凉风被热血盖过去了）；开胃汤的全程减速仍有效
                val slow = (if (slowMs > 0 && !inRage) 0.55f else 1f) * runSlowMul
                // 暴走期间掉落速度大幅加快（比平时 2 倍更猛，肉眼可见地往下砸）
                val rush = if (inRage) 2.4f else 1f
                val big = bigMs > 0

                acc -= dt
                if (acc <= 0f) {
                    // 暴走期间出得更密：间隔压到 40% → 满屏菜往下掉
                    val interval = (0.82f - heat * 0.32f).coerceIn(0.40f, 0.90f)
                    acc = interval * (if (inRage) 0.40f else 1f)
                    val kind = rollKind(elapsedMs, lives, maxLives, distVariant, inRage)
                    val base = 0.26f + heat * 0.30f
                    val speed = when (kind) {
                        K_POTATO -> 1.22f      // 黄焖土豆：略快一点，逼你盯紧它
                        K_RUSH -> 1.28f
                        K_DARK -> 1.08f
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

                // 接物判定：娃娃头顶接到就算，横向范围给足（大碗再宽一圈）
                val half = if (big) 0.36f else 0.26f
                val kept = ArrayList<Drop>(items.size)
                var plates = 0
                var bigs = 0
                var gainBase = 0
                var lifeDelta = 0
                var breakCombo = false
                var gotTone = -1
                var ate = false
                var darkNow: DarkFx? = null
                var itemTone = -1
                var caughtDish = false

                items.forEach { d ->
                    val ny = d.y + d.vy * slow * rush * dt
                    // 掉到娃娃头顶线（CATCH_LINE）就结算；横向也放宽，贴着边也算接到
                    if (ny >= CATCH_LINE && d.y < CATCH_LINE) {
                        val got = abs(d.x - basketX) <= half + 0.04f || magnetMs > 0
                        if (!got) {
                            // 漏接菜品：-1 命 + 断连击（暴走期间不扣命）
                            if (isDishKind(d.kind)) {
                                missedDishes += 1
                                if (!inRage) {
                                    lifeDelta -= 1
                                    breakCombo = true
                                    gotTone = 1
                                }
                            }
                        } else {
                            when (d.kind) {
                                K_DISH, K_BIG, K_RUSH -> {
                                    plates += 1
                                    if (d.kind == K_BIG) bigs += 1
                                    if (d.kind == K_RUSH) rushCaught += 1
                                    gainBase += dropScore(d.kind)
                                    ate = true
                                    caughtDish = true
                                }
                                K_STAR -> {
                                    gainBase += dropScore(d.kind)
                                    ate = true
                                    // 连吃 3 颗星星进暴走；暴走期间再吃星星只加分
                                    if (!inRage) {
                                        starStreak += 1
                                        if (starStreak > maxStarStreak) maxStarStreak = starStreak
                                        if (starStreak >= RAGE_STAR_NEED) {
                                            starStreak = 0
                                            rageMs = RAGE_MS
                                            rageToken += 1
                                            rageCount += 1
                                            say("暴走啦！")
                                        }
                                    }
                                }
                                K_POTATO -> {
                                    // 黄焖土豆（加命主角）：+1 命（封顶 5）+ 100 分，专属金光/音效/「♥ +1 命」
                                    gainBase += dropScore(K_POTATO)
                                    potatoCaught += 1
                                    lifeDelta += 1
                                    ate = true
                                    caughtDish = true
                                    say(if (lives < maxLives) "黄焖土豆！加一条命～" else "黄焖土豆！满血也香～")
                                    itemTone = 4
                                }
                                K_BOWL -> {
                                    bigMs = BOWL_MS
                                    ate = true
                                    say("大碗扣头上，变大啦！")
                                    itemTone = 2
                                }
                                K_FAN -> {
                                    slowMs = FAN_MS
                                    ate = true
                                    say("呼——凉快！")
                                    itemTone = 2
                                }
                                K_DARK -> {
                                    // 黑暗料理：-1 命、断连击；娃娃脸发绿 + 「这啥啊」
                                    darkNow = DarkFx(d.x, (darkFx?.token ?: 0) + 1)
                                    darkCaught += 1
                                    ate = true
                                    say("这啥啊！")
                                    itemTone = 1
                                    if (!inRage) {
                                        lifeDelta -= 1
                                        breakCombo = true
                                        starStreak = 0
                                    }
                                }
                            }
                            if (gotTone < 0) gotTone = kindTone(d.kind)
                            if (itemTone < 0 && !isDishKind(d.kind)) itemTone = kindTone(d.kind)
                        }
                    } else if (ny < 1.05f) {
                        kept.add(d.copy(y = ny))
                    }
                }
                items = kept
                if (darkNow != null) darkFx = darkNow
                if (ate) biteToken += 1
                if (caughtDish) blushToken += 1
                if (bigs > 0) bigCaught += bigs
                if (plates > 0) {
                    caught += plates
                    combo += plates
                    if (combo > maxCombo) maxCombo = combo
                }
                if (gainBase > 0) {
                    val comboMult = 1f + combo.coerceAtMost(20) / 20f
                    // 暴走时分数翻倍
                    val rageMult = if (inRage) 2 else 1
                    val gain = (gainBase * comboMult * rageMult).toInt()
                    score += gain
                    popToken += 1
                }
                if (gotTone >= 0) {
                    spark = Spark(basketX, gotTone, (spark?.token ?: 0) + 1)
                    when {
                        darkNow != null -> play(Sound.Cue.PUNISH)
                        itemTone == 2 -> play(Sound.Cue.ITEM)
                        gotTone == 3 -> play(Sound.Cue.STAR)
                        gotTone == 4 -> play(Sound.Cue.POTATO)
                        gotTone == 1 -> play(Sound.Cue.MISS)
                        else -> play(Sound.Cue.POP)
                    }
                }
                if (breakCombo) combo = 0
                if (lifeDelta != 0) {
                    val before = lives
                    lives = (lives + lifeDelta).coerceIn(0, maxLives)
                    if (lives > before) lifeGainToken += 1
                    if (lifeDelta < 0) {
                        flash += 1
                        lifeLostToken += 1
                        // 吃到黑暗料理：脸发绿、吐泡泡
                        if (darkNow != null) sickToken += 1
                    }
                }
                if (lives <= 0) {
                    if (reviveLeft > 0) {
                        reviveLeft -= 1
                        lives = 1
                        items = emptyList()
                        rageMs = 0
                        rageArt = ""
                        starStreak = 0
                        darkFx = null
                        magnetMs = 0
                        showLifeLost = false
                        lifeGainToken += 1
                        say("回魂汤！又活过来啦")
                        play(Sound.Cue.ITEM)
                    } else {
                        finish()
                    }
                }
            }
        }
    }

    LaunchedEffect(spark) {
        if (spark != null) {
            kotlinx.coroutines.delay(460)
            spark = null
        }
    }

    Box(Modifier.fillMaxSize()) {
        // 系统返回键也走 exit()：中途退出同样按当前分数结算进榜
        BackHandler { exit() }
        GameScaffold(
            game = game,
            best = best,
            onBack = { exit() },
            // 上方 UI 栏缩成半透明小条，直接叠在菜品下落区顶部，把高度全让给掉落区
            hudOverlay = true,
            soundOn = soundOn,
            onToggleSound = onToggleSound,
            hud = {
                GameChip("时间", fmtDur(elapsedMs / 1000), compact = true)
                GameChip("接到", "$caught", compact = true)
                if (potatoCaught > 0) GameChip("土豆", "$potatoCaught", accent = Color(0xFFB8860B), compact = true)
                if (rageMs > 0) GameChip("暴走", "${(rageMs + 999) / 1000}s", accent = Color(0xFFD9351E), alert = true, compact = true)
                Spacer(Modifier.width(4.dp))
                InGameItemChips(gameId = "catch", counts = itemCounts, onUse = { useItem(it) })
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // 命数格：一开始 3 格（加命煎蛋可到 4 格），吃到黄焖土豆补出来的命也会多出一格
                    repeat(maxOf(startLives, lives).coerceAtMost(maxLives)) { i ->
                        Text(
                            if (i < lives) "❤" else "🤍",
                            fontSize = 12.sp,
                            modifier = Modifier.padding(end = 0.5.dp)
                        )
                    }
                }
            },
            fail = phase == GamePhase.OVER,
            overlay = when (phase) {
                GamePhase.OVER -> {
                    {
                        RunOverCard(
                            game = game,
                            title = endTitle,
                            score = score,
                            level = elapsedMs / 1000,
                            bestScore = best,
                            bestLevel = bestLevel,
                            isNew = isNew,
                            note = "吃饱程度：$fullness。$caught 份菜下肚" +
                                (if (potatoCaught > 0) "，黄焖土豆 $potatoCaught 个" else "") +
                                "，最长连击 $maxCombo" +
                                (if (rageCount > 0) "，暴走 $rageCount 次" else "") + "。" +
                                " 本局口味：${snackFlavor(distVariant)}。",
                            comment = comment,
                            hints = hints,
                            retryLabel = "再喂一轮",
                            extraLabel = "换个零食（${snackFlavor((distVariant + 1) % 3)}）",
                            onExtra = {
                                // 重新随机开局道具分布（下一轮换一套掉落口味）
                                Sound.play(Sound.Cue.NEXT, force = soundOn)
                                startRun(reshuffle = true)
                            },
                            assist = if (assistUsed) null else assist,
                            onRetry = {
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
                BoxWithConstraints(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(top = 2.dp)
                        .clip(RoundedCornerShape(Tokens.RCard))
                        .background(Brush.verticalGradient(listOf(Color(0xFFFDF1E2), Color(0xFFF6E3CB))))
                        .then(
                            if (rageMs > 0) {
                                Modifier.border(
                                    (2 + 2 * ragePulse).dp,
                                    Color(0xFFF5C542).copy(alpha = 0.35f + 0.55f * ragePulse),
                                    RoundedCornerShape(Tokens.RCard)
                                )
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
                    // —— 掉落物 ——
                    items.forEach { d ->
                        val s = when (d.kind) {
                            K_BIG -> 84.dp
                            K_DISH -> 70.dp
                            K_RUSH -> 72.dp
                            K_POTATO -> 96.dp      // 加命主角：全场最大
                            K_STAR -> 64.dp
                            K_BOWL -> 80.dp
                            K_FAN -> 64.dp
                            K_DARK -> 74.dp
                            else -> 60.dp
                        }
                        Box(
                            Modifier
                                .offset(x = w * d.x - s / 2, y = h * d.y.coerceAtMost(0.98f))
                                .size(s)
                        ) {
                            // 星星：放大 + 旋转光环，远远就能认出来
                            if (d.kind == K_STAR) {
                                GameArt(Modifier.fillMaxSize()) { u ->
                                    val c = Offset(50f * u, 50f * u)
                                    drawCircle(
                                        Color(0xFFF5C542).copy(alpha = 0.22f + 0.22f * starAura),
                                        radius = 47f * u, center = c
                                    )
                                    drawCircle(
                                        Color(0xFFFFE066).copy(alpha = 0.55f + 0.4f * starAura),
                                        radius = (34f + 3.5f * starAura) * u, center = c,
                                        style = Stroke(width = (2.6f + 1.6f * starAura) * u)
                                    )
                                    repeat(4) { k ->
                                        val ang = (k * 90f + 45f + (starAura / 0.85f) * 90f) * PI.toFloat() / 180f
                                        val rr = 41f * u
                                        drawCircle(
                                            Color(0xFFFFF2B0).copy(alpha = 0.9f),
                                            radius = 2.4f * u,
                                            center = Offset(50f * u + rr * cos(ang), 50f * u + rr * sin(ang))
                                        )
                                    }
                                }
                            }
                            // 黄焖土豆（加命主角）：旋转金色光芒 + 呼吸金圈，一眼锁定
                            if (d.kind == K_POTATO) {
                                GameArt(Modifier.fillMaxSize()) { u ->
                                    val c = Offset(50f * u, 50f * u)
                                    drawCircle(
                                        Color(0xFFFFD75E).copy(alpha = 0.22f + 0.20f * potatoShine),
                                        radius = (45f + 3f * potatoShine) * u, center = c
                                    )
                                    drawCircle(
                                        Color(0xFFFFE082).copy(alpha = 0.85f),
                                        radius = (40f + 2.5f * potatoShine) * u, center = c,
                                        style = Stroke(width = (2.4f + 1.6f * potatoShine) * u)
                                    )
                                    repeat(10) { k ->
                                        val ang = (k * 36f + potatoShine * 36f) * PI.toFloat() / 180f
                                        val inner = 41f * u
                                        val outer = (45f + 5f * potatoShine) * u
                                        drawLine(
                                            Color(0xFFFFB300).copy(alpha = 0.85f),
                                            Offset(c.x + inner * cos(ang), c.y + inner * sin(ang)),
                                            Offset(c.x + outer * cos(ang), c.y + outer * sin(ang)),
                                            strokeWidth = 3.4f * u,
                                            cap = StrokeCap.Round
                                        )
                                    }
                                }
                            }
                            // 黑暗料理：紫色烟雾往上飘
                            if (d.kind == K_DARK) {
                                GameArt(Modifier.fillMaxSize()) { u ->
                                    repeat(3) { k ->
                                        val ph = (potatoShine + k * 0.33f) % 1f
                                        drawCircle(
                                            Color(0xFF8E44AD).copy(alpha = (0.35f * (1f - ph)).coerceIn(0f, 0.35f)),
                                            radius = (12f + ph * 10f) * u,
                                            center = Offset((36f + k * 14f) * u, (44f - ph * 34f) * u)
                                        )
                                    }
                                }
                            }
                            // 菜品冒热气（大份/加急同样冒）
                            if (d.kind == K_DISH || d.kind == K_BIG || d.kind == K_RUSH) {
                                GameArt(Modifier.fillMaxSize()) { u ->
                                    repeat(2) { k ->
                                        val ph = (starAura + k * 0.5f) % 1f
                                        drawCircle(
                                            Color.White.copy(alpha = 0.62f * (1f - ph)),
                                            radius = (5.5f + ph * 6f) * u,
                                            center = Offset((40f + k * 22f) * u, (26f - ph * 20f) * u)
                                        )
                                    }
                                }
                            }
                            when (d.kind) {
                                K_DISH -> Sprite(dishSpriteId(d.dish), Modifier.fillMaxSize())
                                K_BIG -> Sprite(dishSpriteId(d.dish), Modifier.fillMaxSize(), glow = Color(0x55F2994A))
                                K_RUSH -> Sprite(dishSpriteId(d.dish), Modifier.fillMaxSize(), glow = Color(0x88F5C542))
                                K_POTATO -> if (hasSprite("ct_potato")) {
                                    Sprite(
                                        "ct_potato",
                                        Modifier.fillMaxSize().graphicsLayer {
                                            val sc = 1f + 0.07f * potatoShine
                                            scaleX = sc; scaleY = sc
                                        },
                                        glow = Color(0xFFFFC83D).copy(alpha = 0.45f + 0.45f * potatoShine)
                                    )
                                } else {
                                    GameArt(Modifier.fillMaxSize(), zoom = 1.2f) { u ->
                                        potatoArt(u, sparkle = potatoShine)
                                    }
                                }
                                K_STAR -> if (hasSprite("ct_star")) {
                                    Sprite("ct_star", Modifier.fillMaxSize().padding(6.dp), glow = Color(0x88F5C542))
                                } else {
                                    GameArt(Modifier.fillMaxSize().padding(6.dp), zoom = 1.3f) { u -> starArt(u, Color(0xFFF5C542)) }
                                }
                                K_BOWL -> if (hasSprite("ct_bowl")) {
                                    Sprite("ct_bowl", Modifier.fillMaxSize(), glow = Color(0x5547B7C7))
                                } else {
                                    Box(
                                        Modifier.fillMaxSize().clip(CircleShape).background(Color(0xFFE6F4F5)),
                                        contentAlignment = Alignment.Center
                                    ) { Text("🥣", fontSize = 32.sp) }
                                }
                                K_FAN -> if (hasSprite("ct_fan")) {
                                    Sprite("ct_fan", Modifier.fillMaxSize(), glow = Color(0x5547B7C7))
                                } else {
                                    Box(
                                        Modifier.fillMaxSize().clip(CircleShape).background(Color(0xFFE6F4F5)),
                                        contentAlignment = Alignment.Center
                                    ) { Text("🌀", fontSize = 30.sp) }
                                }
                                K_DARK -> if (hasSprite("ct_darkdish")) {
                                    Sprite("ct_darkdish", Modifier.fillMaxSize(), glow = Color(0x668E44AD))
                                } else {
                                    Box(
                                        Modifier.fillMaxSize().clip(CircleShape).background(Color(0xFF4A2E5C)),
                                        contentAlignment = Alignment.Center
                                    ) { Text("🍲", fontSize = 32.sp) }
                                }
                            }
                            // 分值角标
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
                            // 语义小标签：看到就知道该不该接
                            val tag = when (d.kind) {
                                K_BOWL -> "变大" to Color(0xFF2E8B8B)
                                K_FAN -> "减速" to Color(0xFF3F7FA8)
                                K_DARK -> "黑暗料理" to Color(0xFF6B3FA0)
                                else -> null
                            }
                            if (tag != null) {
                                Text(
                                    tag.first,
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Color.White,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .offset(x = (-4).dp, y = (-2).dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(tag.second.copy(alpha = 0.92f))
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                            // 加命主角：头顶大红底白字「♥ +1 命」，跟着心跳放大缩小
                            if (d.kind == K_POTATO) {
                                Text(
                                    "♥ +1 命",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Color.White,
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .offset(y = (-11).dp)
                                        .graphicsLayer {
                                            val sc = 1f + 0.10f * potatoShine
                                            scaleX = sc; scaleY = sc
                                        }
                                        .clip(RoundedCornerShape(50))
                                        .background(Color(0xFFE0453A))
                                        .border(1.2.dp, Color.White, RoundedCornerShape(50))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            if (d.kind == K_DARK) {
                                Text(
                                    "☠",
                                    fontSize = 13.sp,
                                    modifier = Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-4).dp)
                                )
                            }
                            if (d.kind == K_FAN) {
                                Text(
                                    "凉",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Color(0xFF2F6F9F),
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .clip(RoundedCornerShape(50))
                                        .background(Color.White.copy(alpha = 0.90f))
                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    // 大分数显示：暴走时更大、更炸眼；让开顶部叠放的 HUD 条
                    BigScore(
                        score = score,
                        rage = rageMs > 0,
                        popToken = popToken,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 30.dp)
                    )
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
                    // 接单的馋娃娃：大碗变大时整只变宽，碗扣在头上
                    val catcherW = if (bigMs > 0) 0.46f else 0.31f
                    val catcherAlpha = if (lives <= 1) (0.62f + 0.38f * (flash % 2)) else 1f
                    CatcherGirl(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .offset(x = w * (basketX - 0.5f), y = (-22).dp)
                            .size(width = w * catcherW, height = w * catcherW * 0.94f),
                        biteToken = biteToken,
                        alpha = catcherAlpha,
                        rage = rageMs > 0,
                        big = bigMs > 0,
                        combo = combo,
                        starStreak = starStreak,
                        orbit = starAura * 2f,
                        sickToken = sickToken,
                        blushToken = blushToken,
                        mouthStyle = mouthStyle
                    )
                    // 接到时的炸裂光圈
                    spark?.let { sp ->
                        val p = remember(sp.token) { Animatable(0f) }
                        LaunchedEffect(sp.token) {
                            p.snapTo(0f)
                            p.animateTo(1f, tween(430, easing = LinearEasing))
                        }
                        val fade = (1f - p.value).coerceIn(0f, 1f)
                        val color = when (sp.tone) {
                            1 -> Color(0xFF6B3FA0)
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
                    // 娃娃说话气泡
                    if (sayText.isNotEmpty()) {
                        SpeechBubble(
                            text = sayText,
                            fontSize = 11,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .offset(x = w * (basketX - 0.5f), y = (-160).dp)
                        )
                    }
                    // 黑暗料理：紫色烟圈
                    darkFx?.let { b ->
                        key(b.token) {
                            DarkFxView(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .offset(x = w * b.x - 60.dp, y = h * 0.72f - 60.dp)
                                    .size(120.dp)
                            )
                        }
                    }
                    // 掉命提示：生命 -1
                    if (showLifeLost) {
                        key(lifeLostToken) {
                            LifeLostFx(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .offset(y = (-30).dp)
                            )
                        }
                    }
                    // 加命提示：生命 +1（黄焖土豆）
                    if (showLifeGain) {
                        key(lifeGainToken) {
                            LifeGainFx(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .offset(y = (-96).dp)
                            )
                        }
                    }
                    // 生效中的道具
                    Row(
                        Modifier.align(Alignment.TopStart).padding(start = 8.dp, top = 36.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (bigMs > 0) EffectPill("变大 ${(bigMs + 999) / 1000}", Color(0xFF2E8B8B))
                        if (slowMs > 0 && rageMs <= 0) EffectPill("凉 ${(slowMs + 999) / 1000}", Color(0xFF3F7FA8))
                        if (magnetMs > 0) EffectPill("吸 ${(magnetMs + 999) / 1000}", Color(0xFFB8860B))
                    }
                    // 暴走持续横幅：贴在分数下方，一直在提醒「只掉菜 + 加速」
                    if (rageMs > 0) {
                        val pulse = 0.85f + 0.15f * ragePulse
                        Text(
                            "🔥 暴走中",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.White,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 96.dp)
                                .graphicsLayer { scaleX = pulse; scaleY = pulse }
                                .clip(RoundedCornerShape(50))
                                .background(Color(0xFFD9351E).copy(alpha = 0.86f))
                                .border(1.dp, Color(0xFFFFE082), RoundedCornerShape(50))
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }
            }
            if (phase == GamePhase.INTRO) {
                LevelBanner(
                    level = 1,
                    goal = "接住菜，喂饱馋娃娃",
                    accent = game.accent,
                    title = "哐哐开吃",
                    hideTag = true,
                    startLabel = "开吃！",
                    extra = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            PreItemPicker(
                                gameId = "catch",
                                counts = itemCounts,
                                armed = armedPre,
                                onArm = { armPre(it) }
                            )
                            MouthStylePicker(current = mouthStyle, onPick = onMouthStyle)
                        }
                    },
                    onStart = { startRun() }
                )
            }
        }
        FireSignal(token = if (phase == GamePhase.PLAY) fireToken else 0, modifier = Modifier.align(Alignment.TopCenter))
        // 低生命：整屏边缘闪烁
        if (phase == GamePhase.PLAY && lives <= 1) {
            UrgentFlash(active = true, modifier = Modifier.fillMaxSize())
        }
        // 暴走：整个屏幕边框闪耀
        if (rageMs > 0 && phase == GamePhase.PLAY) {
            Box(
                Modifier.fillMaxSize().border(
                    (8 + 5 * ragePulse).dp,
                    Color(0xFFFFD34D).copy(alpha = 0.20f + 0.28f * ragePulse)
                )
            )
            Box(
                Modifier.fillMaxSize().border(
                    (3 + 2 * ragePulse).dp,
                    Color(0xFFFFF2A8).copy(alpha = 0.55f + 0.45f * ragePulse)
                )
            )
        }
        // 暴走开场艺术字：进入暴走模式 → 猛猛吃
        if (rageArt.isNotEmpty() && phase == GamePhase.PLAY) {
            key(rageToken) { RageArtWord(rageArt) }
        }
    }
}

/**
 * 馋娃娃：吃到东西压扁弹起「啊呜」；嘴角饭粒=连击；鼓肚子+碗扣头=变大；
 * 头顶星星转=暴走将至；脸色发青=吃了黑暗料理。
 */
@Composable
private fun CatcherGirl(
    biteToken: Int,
    alpha: Float,
    rage: Boolean,
    big: Boolean,
    combo: Int,
    starStreak: Int,
    orbit: Float,
    sickToken: Int,
    blushToken: Int,
    mouthStyle: Int = 1,
    modifier: Modifier = Modifier
) {
    val bite = remember { Animatable(1f) }
    LaunchedEffect(biteToken) {
        if (biteToken > 0) {
            bite.snapTo(0f)
            bite.animateTo(1f, tween(380, easing = LinearEasing))
        }
    }
    val t = if (biteToken > 0) bite.value else 1f
    val chomp = if (biteToken > 0 && t < 1f) sin(t * PI.toFloat()).coerceAtLeast(0f) else 0f
    // 幸福红晕
    val blush = remember { Animatable(0f) }
    LaunchedEffect(blushToken) {
        if (blushToken > 0) {
            blush.snapTo(0f)
            blush.animateTo(1f, tween(700, easing = LinearEasing))
        }
    }
    val blushA = if (blushToken > 0) (1f - blush.value).coerceIn(0f, 1f) else 0f
    // 吃坏肚子：脸发青
    val sick = remember { Animatable(0f) }
    LaunchedEffect(sickToken) {
        if (sickToken > 0) {
            sick.snapTo(0f)
            sick.animateTo(1f, tween(1600, easing = LinearEasing))
        }
    }
    val sickA = if (sickToken > 0) {
        val v = sick.value
        when {
            v < 0.15f -> v / 0.15f
            v > 0.7f -> ((1f - v) / 0.3f).coerceIn(0f, 1f)
            else -> 1f
        }
    } else 0f

    Box(
        modifier.graphicsLayer {
            scaleX = (1f - 0.07f * chomp) * if (big) 1.1f else 1f
            scaleY = (1f + 0.18f * chomp) * if (big) 1.03f else 1f
            translationY = -10f * chomp
        },
        contentAlignment = Alignment.Center
    ) {
        when {
            hasSprite("ct_girl") -> Sprite("ct_girl", Modifier.fillMaxSize(), alpha = alpha, glow = if (rage) Color(0x55F5C542) else null)
            hasSprite("ct_fatboy") -> Sprite("ct_fatboy", Modifier.fillMaxSize(), alpha = alpha)
            else -> GameArt(Modifier.fillMaxSize(), zoom = 1.35f) { u -> fatBoyArt(u, Face.HAPPY, glow = rage) }
        }
        // 状态都画在脸和身上，不靠 UI 文字解释
        GameArt(Modifier.fillMaxSize()) { u ->
            // 幸福红晕
            if (blushA > 0f) {
                drawCircle(Color(0xFFFF7A9A).copy(alpha = 0.42f * blushA), 7.5f * u, Offset(33f * u, 52f * u))
                drawCircle(Color(0xFFFF7A9A).copy(alpha = 0.42f * blushA), 7.5f * u, Offset(67f * u, 52f * u))
            }
            // 吃到黑暗料理：脸色发青
            if (sickA > 0f) {
                drawCircle(Color(0xFF4F9E63).copy(alpha = 0.42f * sickA), 30f * u, Offset(50f * u, 44f * u))
            }
            // 连击饭粒
            if (combo >= 3) {
                val grain = Color(0xFFFFF6DC)
                drawCircle(grain, 2.6f * u, Offset(62f * u, 62f * u))
                drawCircle(grain, 2.1f * u, Offset(68f * u, 58f * u))
                if (combo >= 6) drawCircle(grain, 2.3f * u, Offset(66f * u, 66f * u))
            }
            // 吃到东西的「吃相」：按玩家选的样式画（原味 / 鼓腮 / 小口 / 圆润大嘴）
            ChompMouth(style = mouthStyle, chomp = chomp, u = u)
            // 星星环绕在娃娃身体周围转圈（集满 3 颗进暴走）
            if (starStreak > 0) {
                val cx = 50f
                val cy = 53f
                val rx = 43f
                val ry = 26f
                repeat(RAGE_STAR_NEED) { k ->
                    val ang = (orbit * 360f + k * 120f) * PI.toFloat() / 180f
                    val x = cx + rx * cos(ang)
                    val y = cy + ry * sin(ang)
                    val on = k < starStreak
                    val front = 0.86f + 0.14f * sin(ang)
                    if (on) {
                        drawCircle(
                            Color(0xFFFFD34D).copy(alpha = 0.32f),
                            radius = 13f * front * u,
                            center = Offset(x * u, y * u)
                        )
                    }
                    starArt(
                        u,
                        if (on) Color(0xFFFFD34D) else Color(0x77FFFFFF),
                        r = (if (on) 8.6f else 4.4f) * front,
                        cx = x, cy = y
                    )
                }
            }
        }
        // 变大：碗扣在头上，露出两只眼睛
        if (big) {
            if (hasSprite("ct_bowl")) {
                Sprite(
                    "ct_bowl",
                    Modifier
                        .fillMaxWidth(0.82f)
                        .align(Alignment.TopCenter)
                        .offset(y = (-8).dp)
                )
            } else {
                Text("🥣", fontSize = 30.sp, modifier = Modifier.align(Alignment.TopCenter).offset(y = (-6).dp))
            }
        }
        // 吃坏肚子：吐个小泡泡
        if (sickA > 0.05f) {
            Text(
                "💭",
                fontSize = 14.sp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 4.dp, y = 6.dp)
                    .graphicsLayer { this.alpha = sickA }
            )
        }
        if (biteToken > 0 && t < 0.85f) {
            Text(
                "啊呜！",
                fontSize = 14.sp,
                fontWeight = FontWeight.Black,
                color = Tokens.TomatoDeep,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = (-6).dp)
                    .graphicsLayer {
                        this.alpha = (1f - t).coerceIn(0f, 1f)
                        scaleX = 0.8f + 0.45f * t
                        scaleY = 0.8f + 0.45f * t
                    }
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.92f))
                    .padding(horizontal = 7.dp, vertical = 1.dp)
            )
        }
    }
}

/**
 * 吃相嘴巴：chomp 0~1（吃到东西时从 0 弹到 1 再回落）。
 * 0 原味不画嘴（靠挤压弹跳 + 红晕 + 「啊呜！」气泡）；1 鼓腮；2 小口；3 圆润大嘴。
 */
private fun DrawScope.ChompMouth(style: Int, chomp: Float, u: Float) {
    if (chomp <= 0.02f) return
    val k = chomp.coerceIn(0f, 1f)
    // 贴图原嘴在 (50, 52) 附近：所有嘴型都盖在原嘴上，不会出现「两个嘴」
    val cx = 50f * u
    when (style) {
        1 -> {
            // 鼓腮：两腮像憋着饭一样鼓起来（暖肤色柔光层叠），嘴只轻轻张开
            val r = (5.4f + 2.6f * k) * u
            listOf(33.5f, 66.5f).forEach { gx ->
                drawCircle(Color(0xFFFFC4B0).copy(alpha = 0.14f * k), r * 1.35f, Offset(gx * u, 51.5f * u))
                drawCircle(Color(0xFFFFC4B0).copy(alpha = 0.30f * k), r, Offset(gx * u, 51.5f * u))
                drawCircle(Color(0xFFFF8E86).copy(alpha = 0.26f * k), r * 0.58f, Offset(gx * u, 51.5f * u))
            }
            val rw = (4.0f + 2.2f * k) * u
            val rh = (2.8f + 2.8f * k) * u
            val cy = 52f * u
            drawOval(Color(0xFF6B231C), topLeft = Offset(cx - rw, cy - rh), size = Size(rw * 2f, rh * 2f))
            drawOval(Color(0xFFF58A8E), topLeft = Offset(cx - rw * 0.6f, cy + rh * 0.05f), size = Size(rw * 1.2f, rh * 0.85f))
            drawOval(Color(0xFF7A2A24), topLeft = Offset(cx - rw, cy - rh), size = Size(rw * 2f, rh * 2f), style = Stroke(1.0f * u))
        }
        2 -> {
            // 小口：原位一个小圆口，干净不夸张
            val rw = (4.0f + 2.4f * k) * u
            val rh = (3.0f + 3.0f * k) * u
            val cy = 52f * u
            drawOval(Color(0xFF6B231C), topLeft = Offset(cx - rw, cy - rh), size = Size(rw * 2f, rh * 2f))
            drawOval(Color(0xFFF58A8E), topLeft = Offset(cx - rw * 0.58f, cy + rh * 0.08f), size = Size(rw * 1.16f, rh * 0.8f))
            drawOval(Color(0xFF802C24), topLeft = Offset(cx - rw, cy - rh), size = Size(rw * 2f, rh * 2f), style = Stroke(1.1f * u))
        }
        3 -> {
            // 圆润大嘴（重做）：尺寸克制、圆角柔边，上排两颗小圆牙 + 舌头 + 奶油描边高光
            val rw = (4.2f + 4.2f * k) * u
            val rh = (2.9f + 4.0f * k) * u
            val cy = 52.5f * u
            drawOval(Color(0xFF5E1E19), topLeft = Offset(cx - rw, cy - rh), size = Size(rw * 2f, rh * 2f))
            // 舌头（下半）
            drawOval(Color(0xFFF07E86), topLeft = Offset(cx - rw * 0.60f, cy + rh * 0.06f), size = Size(rw * 1.20f, rh * 0.90f))
            drawOval(Color(0xFFFFB3B8).copy(alpha = 0.7f), topLeft = Offset(cx - rw * 0.28f, cy + rh * 0.26f), size = Size(rw * 0.56f, rh * 0.32f))
            // 上排小圆牙
            val toothR = (rw * 0.22f).coerceAtMost(1.5f * u)
            drawCircle(Color(0xFFFFF6E8), toothR, Offset(cx - rw * 0.36f, cy - rh * 0.62f))
            drawCircle(Color(0xFFFFF6E8), toothR, Offset(cx + rw * 0.36f, cy - rh * 0.62f))
            // 奶油色外描边 + 高光点
            drawOval(Color(0xFFFFE9D2).copy(alpha = 0.92f), topLeft = Offset(cx - rw, cy - rh), size = Size(rw * 2f, rh * 2f), style = Stroke(1.1f * u))
            drawCircle(Color.White.copy(alpha = 0.5f), 0.8f * u, Offset(cx - rw * 0.55f, cy - rh * 0.5f))
        }
        else -> Unit // 0 原味：不额外画嘴
    }
}

/** 吃相选择：开局说明页里点一下切换（吃的时候的嘴型） */
@Composable
private fun MouthStylePicker(current: Int, onPick: (Int) -> Unit) {
    val opts = listOf(
        0 to "① 原味",
        1 to "② 鼓腮",
        2 to "③ 小口",
        3 to "④ 大嘴"
    )
    val desc = when (current) {
        0 -> "不额外画嘴：靠挤压弹跳 + 红晕 + 「啊呜！」表达"
        1 -> "鼓腮：两腮随咀嚼鼓起来，不挡原画"
        2 -> "小口：嘴的位置张开一个小圆口，干净利落"
        else -> "大嘴：重做的圆润款，两颗小牙 + 舌头 + 奶油描边"
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.72f))
            .border(1.dp, Tokens.Line, RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("吃相样式", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = Tokens.InkSoft)
            Spacer(Modifier.width(6.dp))
            Text("点一下换成别的嘴型", fontSize = 8.5.sp, color = Tokens.InkFaint)
        }
        Spacer(Modifier.height(5.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            opts.forEach { (id, label) ->
                val on = id == current
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (on) Color(0xFFFFF1E4) else Color.White)
                        .border(if (on) 1.6.dp else 1.dp, if (on) Tokens.Tomato else Tokens.Line, RoundedCornerShape(10.dp))
                        .clickable { onPick(id) }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    GameArt(Modifier.size(40.dp)) { u ->
                        drawCircle(Color(0xFFFFE2CE), radius = 44f * u, center = Offset(50f * u, 50f * u))
                        drawCircle(Color(0xFFFFB9A6).copy(alpha = 0.5f), radius = 6f * u, center = Offset(30f * u, 56f * u))
                        drawCircle(Color(0xFFFFB9A6).copy(alpha = 0.5f), radius = 6f * u, center = Offset(70f * u, 56f * u))
                        drawCircle(Color(0xFF3B2A22), radius = 4.4f * u, center = Offset(38f * u, 43f * u))
                        drawCircle(Color(0xFF3B2A22), radius = 4.4f * u, center = Offset(62f * u, 43f * u))
                        drawCircle(Color.White, radius = 1.3f * u, center = Offset(39.4f * u, 41.4f * u))
                        drawCircle(Color.White, radius = 1.3f * u, center = Offset(63.4f * u, 41.4f * u))
                        if (id == 0) {
                            // 原味：预览画原画自带的小嘴
                            drawOval(Color(0xFF74261F), topLeft = Offset(45.2f * u, 55.6f * u), size = Size(9.6f * u, 8.2f * u))
                            drawOval(Color(0xFFF58A8E), topLeft = Offset(47.6f * u, 60f * u), size = Size(4.8f * u, 3.2f * u))
                        } else {
                            ChompMouth(style = id, chomp = 0.9f, u = u)
                        }
                    }
                    Spacer(Modifier.height(1.dp))
                    Text(
                        label,
                        fontSize = 9.sp,
                        fontWeight = if (on) FontWeight.Black else FontWeight.SemiBold,
                        color = if (on) Tokens.TomatoDeep else Tokens.InkSoft,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(desc, fontSize = 8.5.sp, color = Tokens.InkSoft, lineHeight = 12.sp)
    }
}

/** 醒目大分数：吃中时弹一下，暴走时字号更大、金色描影 */
@Composable
private fun BigScore(
    score: Int,
    rage: Boolean,
    popToken: Int,
    modifier: Modifier = Modifier
) {
    val pop = remember { Animatable(1f) }
    LaunchedEffect(popToken) {
        if (popToken > 0) {
            pop.snapTo(1f)
            pop.animateTo(1.26f, tween(90))
            pop.animateTo(1f, tween(170))
        }
    }
    Column(
        modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            "$score",
            fontSize = if (rage) 46.sp else 34.sp,
            fontStyle = FontStyle.Italic,
            fontWeight = FontWeight.Black,
            color = if (rage) Color(0xFFFFE066) else Tokens.TomatoDeep,
            style = TextStyle(
                shadow = Shadow(
                    color = if (rage) Color(0xFF9A2A0E) else Color.White,
                    blurRadius = if (rage) 16f else 8f,
                    offset = Offset(2f, 3f)
                )
            )
        )
        if (rage) {
            Text(
                "暴走中",
                fontSize = 13.sp,
                fontWeight = FontWeight.Black,
                color = Color(0xFFD9351E),
                style = TextStyle(shadow = Shadow(color = Color.White, blurRadius = 4f, offset = Offset(0f, 1f)))
            )
        }
    }
}

/** 黑暗料理：紫色烟圈扩散 + 小骷髅 */
@Composable
private fun DarkFxView(modifier: Modifier = Modifier) {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(650, easing = LinearEasing)) }
    val t = p.value
    val fade = (1f - t).coerceIn(0f, 1f)
    Box(modifier, contentAlignment = Alignment.Center) {
        GameArt(Modifier.fillMaxSize()) { u ->
            val c = Offset(50f * u, 50f * u)
            drawCircle(Color(0xFF8E44AD).copy(alpha = 0.4f * fade), radius = (12f + t * 36f) * u, center = c)
            drawCircle(
                Color(0xFF5B2A7A).copy(alpha = 0.7f * fade),
                radius = (8f + t * 38f) * u, center = c,
                style = Stroke(width = (3f + 3f * fade) * u)
            )
            drawCircle(Color(0xFF4F9E63).copy(alpha = 0.5f * fade), radius = (6f + t * 22f) * u, center = c)
        }
        Text(
            "☠",
            fontSize = 24.sp,
            modifier = Modifier.graphicsLayer { alpha = fade; scaleX = 0.8f + 0.5f * t; scaleY = 0.8f + 0.5f * t }
        )
    }
}

/** 掉命「生命 -1」：弹出来再往上飘走 */
@Composable
private fun LifeLostFx(modifier: Modifier = Modifier) {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(900, easing = LinearEasing)) }
    val t = p.value
    val fade = if (t < 0.65f) 1f else ((1f - t) / 0.35f).coerceIn(0f, 1f)
    val pop = when {
        t < 0.18f -> 0.6f + (t / 0.18f) * 0.55f
        t < 0.34f -> 1.15f - ((t - 0.18f) / 0.16f) * 0.15f
        else -> 1f
    }
    Text(
        "生命 -1",
        fontSize = 30.sp,
        fontStyle = FontStyle.Italic,
        fontWeight = FontWeight.Black,
        color = Color(0xFFD9351E),
        style = TextStyle(shadow = Shadow(color = Color.White, blurRadius = 6f, offset = Offset(0f, 2f))),
        modifier = modifier.graphicsLayer {
            alpha = fade
            scaleX = pop
            scaleY = pop
            translationY = -22f * t
            rotationZ = -4f
        }
    )
}

/** 加命「生命 +1」（黄焖土豆）：金红大字弹出来再往上飘 */
@Composable
private fun LifeGainFx(modifier: Modifier = Modifier) {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(900, easing = LinearEasing)) }
    val t = p.value
    val fade = if (t < 0.7f) 1f else ((1f - t) / 0.3f).coerceIn(0f, 1f)
    val pop = when {
        t < 0.16f -> 0.5f + (t / 0.16f) * 0.75f
        t < 0.30f -> 1.25f - ((t - 0.16f) / 0.14f) * 0.25f
        else -> 1f
    }
    Text(
        "♥ 生命 +1",
        fontSize = 28.sp,
        fontStyle = FontStyle.Italic,
        fontWeight = FontWeight.Black,
        color = Color(0xFFE0453A),
        style = TextStyle(
            shadow = Shadow(color = Color(0xFFFFE082), blurRadius = 10f, offset = Offset(0f, 2f))
        ),
        modifier = modifier.graphicsLayer {
            alpha = fade
            scaleX = pop
            scaleY = pop
            translationY = -26f * t
            rotationZ = 3f
        }
    )
}

/** 暴走开场艺术字：进入暴走模式 → 猛猛吃 */
@Composable
private fun RageArtWord(text: String, modifier: Modifier = Modifier) {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(320)) }
    val t = p.value
    val big = text.length <= 4
    val fs = if (big) 62.sp else 40.sp
    val sc = 0.5f + 0.5f * t + if (big) 0.06f * t else 0f
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // 背后炸开一团火光，让暴走提示更醒目
        GameArt(Modifier.fillMaxSize()) { u ->
            drawCircle(Color(0xFFFFC83D).copy(alpha = 0.30f * t), radius = (90f + 30f * t) * u, center = Offset(50f * u, 46f * u))
            drawCircle(Color(0xFFD9351E).copy(alpha = 0.22f * t), radius = (64f + 16f * t) * u, center = Offset(50f * u, 46f * u))
        }
        Text(
            text,
            fontSize = fs,
            fontStyle = FontStyle.Italic,
            fontWeight = FontWeight.Black,
            color = Color(0xFF8E1B0E),
            style = TextStyle(drawStyle = Stroke(width = 9f)),
            modifier = Modifier.graphicsLayer {
                scaleX = sc; scaleY = sc; rotationZ = -6f
            }
        )
        Text(
            text,
            fontSize = fs,
            fontStyle = FontStyle.Italic,
            fontWeight = FontWeight.Black,
            color = Color(0xFFFFF3B0),
            style = TextStyle(
                shadow = Shadow(color = Color(0xFFD9351E), blurRadius = 10f, offset = Offset(2f, 4f))
            ),
            modifier = Modifier.graphicsLayer {
                scaleX = sc; scaleY = sc; rotationZ = -6f
            }
        )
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

/** 零食口味：「再喂一轮」保持同一种掉法，「换个零食」才换口味 */
private fun snackFlavor(v: Int): String = when (v) {
    1 -> "大份多"
    2 -> "道具多"
    else -> "经典"
}

/**
 * 掉什么：不同菜品分值固定，越到后期高分菜越多、黑暗料理越密；头 12 秒不扔黑暗料理。
 * variant：0 经典 · 1 大份多（普通菜少、大份/加急多）· 2 道具多（土豆/星星/大碗/风扇更多、黑暗料理更少）
 * inRage：暴走期间只掉各种菜品（大份/加急权重拉满），不掉星星/土豆/大碗/风扇/黑暗料理
 */
private fun rollKind(elapsedMs: Int, lives: Int, maxLives: Int, variant: Int, inRage: Boolean = false): Int {
    val heat = (elapsedMs / HEAT_MS).coerceIn(0f, 1f)
    if (inRage) {
        val table = ArrayList<Pair<Int, Int>>()
        fun add(k: Int, v: Float) { if (v > 0f) table.add(k to (v * 10f).toInt().coerceAtLeast(1)) }
        add(K_DISH, 26f - heat * 10f)
        add(K_BIG, 42f + heat * 14f + if (variant == 1) 8f else 0f)
        add(K_RUSH, 36f + heat * 18f + if (variant == 1) 8f else 0f)
        var total = 0
        table.forEach { total += it.second }
        var r = Random.nextInt(total)
        for (row in table) {
            r -= row.second
            if (r < 0) return row.first
        }
        return K_DISH
    }
    val early = elapsedMs < 12_000
    val table = ArrayList<Pair<Int, Int>>()
    fun add(k: Int, v: Float) {
        if (v > 0f) table.add(k to (v * 10f).toInt().coerceAtLeast(1))
    }
    // 菜品：后期低分菜变少、高分菜变多；三大口味权重差得明显，换口味能感觉出来
    add(K_DISH, (40f - heat * 26f) * when (variant) { 1 -> 0.72f; 2 -> 0.86f; else -> 1f })
    add(K_BIG, (14f + heat * 10f) + (if (variant == 1) 12f else if (variant == 2) 4f else 0f))
    add(K_RUSH, (5f + heat * 13f) + (if (variant == 1) 10f else if (variant == 2) 4f else 0f))
    // 黄焖土豆：唯一的加命道具。缺命时掉率明显抬高（约 7%），满血时也少量出现（白送 100 分）
    add(K_POTATO, (if (lives < maxLives) 6.5f else 2.4f) * if (variant == 2) 2.0f else 1f)
    add(K_STAR, 5f + (if (variant == 2) 4f else if (variant == 1) 1f else 0f))
    add(K_BOWL, 3.6f * if (variant == 2) 2.2f else 1f)
    add(K_FAN, 3.6f * if (variant == 2) 2.2f else 1f)
    // 黑暗料理：越到后期越多（二次曲线，最后 30 秒明显变密）
    if (!early) add(K_DARK, (4f + heat * heat * 16f) * when (variant) { 1 -> 1.15f; 2 -> 0.6f; else -> 1f })
    var total = 0
    table.forEach { total += it.second }
    var r = Random.nextInt(total)
    for (row in table) {
        r -= row.second
        if (r < 0) return row.first
    }
    return K_DISH
}
