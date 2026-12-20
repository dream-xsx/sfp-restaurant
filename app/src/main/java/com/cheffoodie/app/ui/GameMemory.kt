package com.cheffoodie.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random
import com.cheffoodie.app.data.Sound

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
    "红烧肉" to "mm_dish_hongshaorou",
    "油焖虾" to "mm_dish_youmenxia",
    "蒸蛋" to "mm_dish_zhengdan",
    "炒青菜" to "mm_dish_chaoqingcai",
    "阳春面" to "mm_dish_yangchunmian",
    "例汤" to "mm_dish_lishuitang",
    "清蒸鱼" to "mm_dish_qingzhengyu",
    "麻婆豆腐" to "mm_dish_mapodofu",
    "口水鸡" to "mm_dish_koushuiji",
    "蒜泥黄瓜" to "mm_dish_suannihuanggua",
    "蛋炒饭" to "mm_dish_dancaofan",
    "辣子鸡" to "mm_dish_laziji"
)

private val MenuItem.art: String get() = DISH_ART[name] ?: ""

/** 今日隐藏菜在牌堆里的占位 id */
private const val HIDDEN_ID = 100
private const val HIDDEN_BONUS = 25

/**
 * 第 N 关几对牌、给多长时间。
 * 初始 8 张牌（4 对）保留，之后每三关多一对；时间放宽（45s 起、每关 -1s）。
 * 难度封顶：最多 7 对（14 张牌，第 10 关起）、每关时间最低 32 秒（第 14 关起）——
 * 之后关卡号继续涨（多拿分数），但牌数与耐心不再变苛刻。
 */
private fun memoryConfig(level: Int): Pair<Int, Int> {
    val lv = level.coerceAtLeast(1)
    val pairs = (4 + (lv - 1) / 3).coerceAtMost(7)
    val secs = (45 - (lv - 1)).coerceAtLeast(32)
    return pairs to secs
}

/** 过关时剩余时间折算成分数：一秒 5 分，鼓励记牢了快收 */
private const val TIME_BONUS_PER_SEC = 5

/** 客人心情：期待 → 无聊 → 打哈欠 → 看手机（表情图 + 兜底 emoji + 文案） */
private fun guestMood(frac: Float): Triple<String, String, String> = when {
    frac > 0.65f -> Triple("😊", "期待", "mm_guest_happy")
    frac > 0.40f -> Triple("😐", "无聊", "mm_guest_bored")
    frac > 0.20f -> Triple("🥱", "打哈欠", "mm_guest_yawn")
    else -> Triple("📱", "看手机", "mm_guest_phone")
}

@Composable
fun MenuMemoryScreen(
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
    onBack: () -> Unit
) {
    var phase by remember { mutableStateOf(GamePhase.INTRO) }
    var level by remember { mutableIntStateOf(1) }
    var deck by remember { mutableStateOf(listOf<Int>()) }
    var flipped by remember { mutableStateOf(listOf<Int>()) }
    var matched by remember { mutableStateOf(setOf<Int>()) }
    var hiddenPos by remember { mutableIntStateOf(-1) }
    var hiddenItem by remember { mutableStateOf<MenuItem?>(null) }
    // 隐藏菜背面和普通菜一样；过了时间没人翻就自己翻开，但不加分
    var hiddenAutoOpen by remember { mutableStateOf(false) }
    // 道具：开局前（老花镜亮牌 / 温茶+8s）+ 局内（小抄自动配一对 / 沙漏冻结 5s）
    var armedPre by remember { mutableStateOf(setOf<String>()) }
    var runBonusMs by remember { mutableIntStateOf(0) }
    var runPeekMs by remember { mutableIntStateOf(0) }
    // 本局分数加成道具（10% / 20% / 50%，同一局只备一个）
    var runBonusPct by remember { mutableIntStateOf(0) }
    // 续壶茶（高级道具）：本局客人耐心用光时自动再等 5 秒，只救一次
    var rescueLeft by remember { mutableIntStateOf(0) }
    var peekAll by remember { mutableStateOf(false) }
    var freezeMs by remember { mutableIntStateOf(0) }
    var moves by remember { mutableIntStateOf(0) }
    var misses by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var levelScore by remember { mutableIntStateOf(0) }
    var chain by remember { mutableIntStateOf(0) }
    var maxChain by remember { mutableIntStateOf(0) }
    var leftMs by remember { mutableIntStateOf(memoryConfig(1).second * 1000) }
    var runId by remember { mutableIntStateOf(0) }
    var isNew by remember { mutableStateOf(false) }
    var submitted by remember { mutableStateOf(false) }
    var clearGain by remember { mutableStateOf("") }
    var assistUsed by remember { mutableStateOf(false) }
    var popToken by remember { mutableIntStateOf(0) }
    // 客人小剧场
    var guestSay by remember { mutableStateOf("老板，我今天想吃这几样！") }
    var wishDish by remember { mutableStateOf<MenuItem?>(null) }
    var wishText by remember { mutableStateOf("") }
    var timedOut by remember { mutableStateOf(false) }
    var fireToken by remember { mutableIntStateOf(0) }
    var edgeFlashToken by remember { mutableIntStateOf(0) }
    // 结算用
    val prevScore = remember { prevScoreIn }
    var comment by remember { mutableStateOf("") }
    var hints by remember { mutableStateOf(listOf<String>()) }
    var endTitle by remember { mutableStateOf(bossRunTitle()) }
    var endRetryLabel by remember { mutableStateOf("再来一局") }
    // 中途点返回：先弹确认，防误触
    var confirmExit by remember { mutableStateOf(false) }

    val cfg = memoryConfig(level)
    val pairs = cfg.first
    val totalMs = cfg.second * 1000 + runBonusMs
    val scope = rememberCoroutineScope()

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

    /** 局内道具：小抄（自动配一对）/ 沙漏（冻结耐心条 5 秒） */
    fun useItem(item: ArcadeItem) {
        if (phase != GamePhase.PLAY) return
        when (item.id) {
            "mm_note" -> {
                if (flipped.isNotEmpty()) return
                val busy = matched + hiddenPos
                val cand = deck.indices.filter { it !in busy }
                val pair = cand.firstOrNull { a -> cand.any { b -> b != a && deck.getOrNull(b) == deck.getOrNull(a) } }
                    ?.let { a -> a to cand.first { b -> b != a && deck.getOrNull(b) == deck.getOrNull(a) } }
                    ?: return
                if (!onConsumeItem(item.id)) return
                flipped = listOf(pair.first, pair.second)
                guestSay = "（小抄递上去了）"
            }
            "mm_hush" -> {
                if (!onConsumeItem(item.id)) return
                freezeMs += 5_000
                guestSay = "（客人愣了一下）"
                Sound.play(Sound.Cue.ITEM, force = soundOn)
            }
        }
    }

    fun pairCount(s: Set<Int>): Int = s.count { it != hiddenPos } / 2

    /** 发牌：上一局客人点的「下次想吃的」变成今日隐藏菜彩蛋牌 */
    fun deal(lv: Int) {
        val (p, _) = memoryConfig(lv)
        val wish = wishDish
        // 客人点名的「下次想吃的」不混进普通对子，保证一定以隐藏菜彩蛋牌出现
        val pool = if (wish != null) MENU_POOL.filter { it.name != wish.name } else MENU_POOL
        val picked = pool.shuffled(Random(System.nanoTime())).take(p)
        val base = (picked + picked).map { MENU_POOL.indexOf(it) }.toMutableList()
        val bonus = wish
        if (bonus != null) base.add(HIDDEN_ID)
        val shuffled = base.shuffled(Random(System.nanoTime()))
        deck = shuffled
        hiddenPos = shuffled.indexOf(HIDDEN_ID)
        hiddenItem = bonus
        flipped = emptyList()
        matched = emptySet()
        moves = 0
        misses = 0
        levelScore = 0
        chain = 0
        leftMs = memoryConfig(lv).second * 1000 + runBonusMs
        timedOut = false
        hiddenAutoOpen = false
        freezeMs = 0
        guestSay = "老板，我今天想吃这几样！"
        runId += 1
        fireToken += 1
        // 老花镜：每关开局先亮一遍牌面
        peekAll = runPeekMs > 0
        if (runPeekMs > 0) {
            scope.launch {
                delay(runPeekMs.toLong())
                peekAll = false
            }
        }
        Sound.play(Sound.Cue.IGNITE, force = soundOn)
        phase = GamePhase.PLAY
    }

    fun startRun() {
        val armed = armedPre.filter { onConsumeItem(it) }.toSet()
        armedPre = emptySet()
        runBonusMs = if ("mm_tea" in armed) 8_000 else 0
        runPeekMs = if ("mm_glasses" in armed) 1_500 else 0
        runBonusPct = scoreBonusPct(armed)
        rescueLeft = if ("mm_refill" in armed) 1 else 0
        level = 1
        score = 0
        isNew = false
        submitted = false
        assistUsed = false
        // 注意：wishDish 不能在这里清掉——客人上一局刚说的「下次想吃的」要在这一局的牌堆里变成隐藏菜
        if (assist.state == "ok" || assist.state == "wait") assist.consume()
        deal(1)
    }

    fun pickWish() {
        val cur = deck.mapNotNull { id -> MENU_POOL.getOrNull(id) }.map { it.name }.toSet()
        val cand = MENU_POOL.filter { it.name !in cur }.ifEmpty { MENU_POOL }
        val w = cand.random()
        wishDish = w
        wishText = if (Random.nextBoolean()) "下次我想吃${w.name}！" else "下次带朋友来，还想吃${w.name}！"
    }

    fun finish(timeout: Boolean = false) {
        if (phase == GamePhase.OVER) return
        phase = GamePhase.OVER
        Sound.stopAmbient()
        Sound.play(Sound.Cue.COVER, force = soundOn)
        timedOut = timeout
        val total = finalOf(score)
        // 先不提交：本局可能还会用续壶茶 / 搭子道具续上；真正收摊 / 下一局 / 退出时再由 settle() 提交一次
        isNew = total > best
        if (timeout) {
            endTitle = "客人：那我先走了……"
            comment = "客人：我等得花都谢了……"
            endRetryLabel = "追出去说马上好"
        } else {
            endTitle = bossRunTitle()
            comment = randomBossComment()
            endRetryLabel = "再来一局"
        }
        val list = ArrayList<String>()
        diffHint(total, prevScore)?.let { list.add(it) }
        val need = pairs - pairCount(matched)
        if (need > 0) list.add("第 $level 关还差 $need 对就翻完了")
        if (maxChain >= 2) list.add("最长连对 x$maxChain，翻对别停手")
        hints = list
        pickWish()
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

    /** 中途退出：按当前分数结算进榜 */
    fun exit() {
        Sound.stopAmbient()
        settle()
        onBack()
    }

    /** 游戏中途点返回 / 系统返回：先确认再退出 */
    fun requestExit() {
        if (phase == GamePhase.PLAY || phase == GamePhase.CLEAR) confirmExit = true else exit()
    }

    /** 续壶茶：这一关的牌原样留着，再等 5 秒接着记（背包道具 / 搭子送的都是这个效果） */
    fun revive() {
        leftMs = 5_000
        timedOut = false
        guestSay = "续壶茶续上了，客人又坐下了！"
        Sound.play(Sound.Cue.ITEM, force = soundOn)
        phase = GamePhase.PLAY
        runId += 1
        Sound.startAmbient(force = soundOn)
    }

    fun canSelfRescue(): Boolean = rescueLeft > 0 || (itemCounts["mm_refill"] ?: 0) > 0

    fun useOwnRescue() {
        if (phase != GamePhase.OVER) return
        if (rescueLeft > 0) rescueLeft -= 1
        else if (!onConsumeItem("mm_refill")) return
        assistUsed = true
        if (assist.state == "wait" || assist.state == "ok") assist.consume()
        revive()
    }

    /** 搭子答应送来的续壶茶：只能这局马上用，不能留到下一局 */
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

    LaunchedEffect(phase) {
        if (phase == GamePhase.PLAY) Sound.startAmbient(force = soundOn) else Sound.stopAmbient()
    }
    DisposableEffect(Unit) {
        Sound.setScene(Sound.Scene.MEMORY)
        onDispose {
            Sound.setScene(Sound.Scene.HOME)
            Sound.stopAmbient()
        }
    }

    // 计时（沙漏冻结时先走冻结时间；续壶茶在耐心用光时自动再等 5 秒，只救一次）
    LaunchedEffect(runId, phase) {
        if (phase != GamePhase.PLAY) return@LaunchedEffect
        while (phase == GamePhase.PLAY) {
            delay(100)
            if (freezeMs > 0) freezeMs = (freezeMs - 100).coerceAtLeast(0)
            else leftMs = (leftMs - 100).coerceAtLeast(0)
            if (leftMs <= 0) {
                // 不再自动续：先进入终局暂停，由玩家在结算卡上选用续壶茶 / 搭子道具或直接收摊
                edgeFlashToken += 1
                finish(timeout = true)
                break
            }
        }
    }
    LowTimeTicker(leftMs = leftMs, soundOn = soundOn, thresholdMs = 8000)

    // 翻满两张就判一次（翻错不立刻盖回：愣 0.8 秒再盖，给足记忆时间）
    LaunchedEffect(flipped, deck, phase) {
        if (phase != GamePhase.PLAY) return@LaunchedEffect
        if (flipped.size == 2) {
            delay(140)
            moves += 1
            val a = flipped[0]
            val b = flipped[1]
            if (deck.getOrNull(a) == deck.getOrNull(b) && deck.getOrNull(a) != HIDDEN_ID) {
                matched = matched + a + b
                chain += 1
                if (chain > maxChain) maxChain = chain
                val add = 8 + chain * 2
                score += add
                levelScore += add
                popToken += 1
                val item = MENU_POOL.getOrNull(deck.getOrNull(a) ?: 0)
                guestSay = "叮！${item?.name ?: "这道菜"}划掉～"
                Sound.play(Sound.Cue.POP, force = soundOn)
                if (chain % 3 == 0) Sound.playChop(force = soundOn, step = (chain / 3 - 1).coerceIn(0, 4))
                flipped = emptyList()
                if (pairCount(matched) == pairs) {
                    Sound.play(Sound.Cue.CLEAR, force = soundOn)
                    val perfect = misses == 0
                    if (perfect) {
                        score += 20
                        levelScore += 20
                    }
                    val leftSec = (leftMs + 999) / 1000
                    val timeBonus = leftSec * TIME_BONUS_PER_SEC
                    score += timeBonus
                    levelScore += timeBonus
                    clearGain = "本关 ${levelScore} 分" +
                        (if (perfect) " · 一次过 +20" else "") +
                        " · 剩 ${leftSec}s +$timeBonus" +
                        " · 客人：上菜速度可以，下次还来"
                    guestSay = "上菜速度可以，下次还来！"
                    pickWish()
                    // 客人当着面点下一局的菜（下一关隐藏菜彩蛋牌就是它）
                    if (wishText.isNotBlank()) clearGain = clearGain + " · $wishText"
                    phase = GamePhase.CLEAR
                }
            } else {
                delay(800)
                if (phase != GamePhase.PLAY) return@LaunchedEffect
                misses += 1
                chain = 0
                flipped = emptyList()
                if (Random.nextFloat() < 0.5f) guestSay = "老板，记错啦～"
            }
        }
    }

    // 客人台词过一会儿回到心情台词（开局那句点单也收起来，露出期待/无聊/打哈欠/看手机）
    LaunchedEffect(guestSay, phase) {
        if (phase == GamePhase.PLAY && guestSay.isNotEmpty()) {
            delay(1800)
            if (phase == GamePhase.PLAY) guestSay = ""
        }
    }

    // 隐藏菜一直没人翻：约 15 秒自己翻开（不加分）
    LaunchedEffect(phase, level, runId, hiddenPos) {
        if (phase != GamePhase.PLAY || hiddenPos < 0) return@LaunchedEffect
        delay(15_000)
        if (phase == GamePhase.PLAY && hiddenPos >= 0 && hiddenPos !in matched && !hiddenAutoOpen) {
            hiddenAutoOpen = true
            guestSay = "咦，那份隐藏菜自己翻过来了～"
        }
    }

    fun tapCard(i: Int) {
        if (phase != GamePhase.PLAY || peekAll) return
        if (flipped.size >= 2) return
        // 今日隐藏菜：翻到就加钱，不占配对数，不影响过关
        if (i == hiddenPos) {
            if (i in matched || hiddenAutoOpen) return
            matched = matched + i
            score += HIDDEN_BONUS
            levelScore += HIDDEN_BONUS
            popToken += 1
            guestSay = "今日隐藏菜！${hiddenItem?.name ?: "彩蛋"} +$HIDDEN_BONUS"
            Sound.play(Sound.Cue.GOLD, force = soundOn)
            return
        }
        if (i in matched || i in flipped) return
        flipped = flipped + i
        Sound.play(Sound.Cue.WOOD, force = soundOn)
    }

    val frac = (leftMs.toFloat() / totalMs.coerceAtLeast(1)).coerceIn(0f, 1f)
    val (moodEmoji, moodLabel, moodArt) = guestMood(frac)
    val moodHasArt = hasSprite(moodArt)
    val showSay = if (phase == GamePhase.PLAY) guestSay.ifBlank { when {
        frac > 0.65f -> "老板，慢慢记，我不急～"
        frac > 0.40f -> "老板，有点慢了哦……"
        frac > 0.20f -> "啊——哈——（打哈欠）"
        else -> "（客人开始看手机）"
    } } else guestSay

    Box(Modifier.fillMaxSize()) {
        // 系统返回键 / 顶栏返回：游戏中先确认再退出，防止误触把一局丢了
        BackHandler { requestExit() }
        GameScaffold(
            game = game,
            best = best,
            onBack = { requestExit() },
            level = level,
            soundOn = soundOn,
            onToggleSound = onToggleSound,
            hud = {
                GameChip("第 $level 关", "${pairCount(matched)}/$pairs", accent = game.accent)
                GameChip("时间", "${(leftMs + 999) / 1000}s", alert = leftMs <= 10_000)
                if (freezeMs > 0) GameChip("冻结", "${(freezeMs + 999) / 1000}s", accent = Color(0xFF3F7FA8))
                InGameItemChips(gameId = "memory", counts = itemCounts, onUse = { useItem(it) })
                Spacer(Modifier.weight(1f))
                PopScore(score = score, popToken = popToken, combo = chain, accent = game.accent, fontSize = 30)
            },
            fail = phase == GamePhase.OVER && !canSelfRescue() && (assistUsed || assist.state != "ok"),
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
                            title = endTitle,
                            score = finalOf(score),
                            level = level,
                            bestScore = best,
                            bestLevel = bestLevel,
                            isNew = isNew,
                            note = "第 $level 关 $moves 步收走 ${pairCount(matched)} 对。" +
                                (if (wishText.isNotBlank()) " 客人留言：$wishText" else ""),
                            comment = comment,
                            hints = hints,
                            bonusPct = runBonusPct,
                            bonus = finalOf(score) - score,
                            retryLabel = endRetryLabel,
                            rescueOptions = if (canSelfRescue()) {
                                listOf(
                                    RescueOption(
                                        if (rescueLeft > 0) "用「续壶茶」（本局已备）再等 5 秒接着记"
                                        else "用「续壶茶」×${itemCounts["mm_refill"] ?: 0} 再等 5 秒接着记"
                                    ) { useOwnRescue() }
                                )
                            } else emptyList(),
                            assistOffer = if (!assistUsed && assist.state == "ok") {
                                AssistOffer(
                                    itemName = "续壶茶",
                                    effect = "客人再等 5 秒接着记",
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
            if (phase == GamePhase.PLAY || phase == GamePhase.CLEAR || phase == GamePhase.OVER) {
                Column(Modifier.weight(1f)) {
                    // 客人耐心条（面条式）+ 客人心情表情
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("客人耐心", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Tokens.InkSoft)
                        NoodleTimerBar(leftMs = leftMs, totalMs = totalMs, accent = game.accent, modifier = Modifier.weight(1f))
                        Text(if (moodHasArt) moodLabel else "$moodEmoji $moodLabel", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = Tokens.InkSoft)
                    }
                    Spacer(Modifier.height(4.dp))
                    // 客人：头像 + 气泡 + 已划掉的菜
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xFFFFF1DF)),
                            contentAlignment = Alignment.Center
                        ) {
                            when {
                                moodHasArt -> Sprite(moodArt, Modifier.fillMaxSize().padding(1.dp))
                                hasSprite("mm_guest") -> Sprite("mm_guest", Modifier.fillMaxSize().padding(2.dp))
                                else -> GameArt(Modifier.fillMaxSize(), zoom = 1.3f) { u -> fatBoyArt(u, Face.HAPPY) }
                            }
                            if (!moodHasArt) {
                                Text(moodEmoji, fontSize = 15.sp, modifier = Modifier.align(Alignment.TopEnd))
                            }
                            // 翻对一对：客人头上冒出一个小勾
                            if (pairCount(matched) > 0) {
                                Box(
                                    Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 4.dp, y = (-4).dp)
                                        .size(20.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(Tokens.Green)
                                        .border(1.5.dp, Color.White, RoundedCornerShape(50)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("✓", fontSize = 12.sp, fontWeight = FontWeight.Black, color = Color.White)
                                }
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            SpeechBubble(text = showSay, fontSize = 11, tail = false, modifier = Modifier.fillMaxWidth())
                            if (pairCount(matched) > 0) {
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    "已划掉 " + "✓".repeat(pairCount(matched).coerceAtMost(9)),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Tokens.Green
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    if (peekAll) {
                        Text(
                            "老花镜：先看一眼牌面…",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF3F7FA8),
                            modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp)
                        )
                    }
                    MemoryBoard(
                        deck = deck,
                        flipped = flipped,
                        matched = matched,
                        hiddenPos = hiddenPos,
                        hiddenItem = hiddenItem,
                        accent = game.accent,
                        peekAll = peekAll,
                        hiddenAutoOpen = hiddenAutoOpen,
                        modifier = Modifier.weight(1f)
                    ) { tapCard(it) }
                }
            }
            if (phase == GamePhase.INTRO) {
                LevelBanner(
                    level = 1,
                    goal = "记住客人点的菜，翻成对",
                    accent = game.accent,
                    title = "老板，点菜！",
                    startLabel = "亮牌吧",
                    extra = {
                        PreItemPicker(
                            gameId = "memory",
                            counts = itemCounts,
                            armed = armedPre,
                            onArm = { armPre(it) }
                        )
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

@Composable
private fun MemoryBoard(
    deck: List<Int>,
    flipped: List<Int>,
    matched: Set<Int>,
    hiddenPos: Int,
    hiddenItem: MenuItem?,
    accent: Color,
    peekAll: Boolean = false,
    hiddenAutoOpen: Boolean = false,
    modifier: Modifier = Modifier,
    onTap: (Int) -> Unit
) {
    if (deck.isEmpty()) return
    val cols = if (deck.size <= 6) 3 else if (deck.size <= 12) 4 else 4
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
                            val hidden = i == hiddenPos
                            val item = if (hidden) hiddenItem else MENU_POOL.getOrNull(deck[i] % MENU_POOL.size)
                            MemoryCard(
                                item = item ?: MENU_POOL[0],
                                hidden = hidden,
                                open = peekAll || i in flipped || i in matched || (hidden && hiddenAutoOpen),
                                done = i in matched,
                                hiddenNoBonus = hidden && hiddenAutoOpen && i !in matched,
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
    hidden: Boolean,
    open: Boolean,
    done: Boolean,
    hiddenNoBonus: Boolean = false,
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
                    hidden && done -> Color(0xFFFFF6D6)
                    done -> Tokens.GreenSoft
                    open -> Color.White
                    else -> Color(0xFFD9BE9E)   // 隐藏菜背面与普通牌一模一样
                }
            )
            .border(
                if (hidden && done) 1.6.dp else 1.2.dp,
                when {
                    hidden && done -> Color(0xFFD9A61E)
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
            // 背面：压暗的菜牌，中间一个淡淡的「菜」——隐藏菜也完全一样，保持神秘
            Box(
                Modifier.fillMaxSize().padding(7.dp).clip(RoundedCornerShape(9.dp))
                    .background(Color(0x1FFFFFFF))
                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(9.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "菜",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Tokens.InkFaint.copy(alpha = 0.62f)
                )
            }
        } else {
            Column(
                Modifier.fillMaxSize().padding(5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (hasSprite(item.art)) {
                    // 菜图占满卡片主体；隐藏菜顶上留一条放金标
                    Sprite(item.art, Modifier.fillMaxWidth().weight(1f).padding(top = if (hidden) 14.dp else 0.dp))
                } else {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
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
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    item.name,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (done) Tokens.Green else Tokens.InkSoft,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                    maxLines = 1
                )
            }
            // 翻对了：角上一枚小勾，菜名被划掉
            if (done) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(3.dp)
                        .size(18.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (hidden) Color(0xFFD9A61E) else Tokens.Green),
                    contentAlignment = Alignment.Center
                ) {
                    Text("✓", fontSize = 11.sp, fontWeight = FontWeight.Black, color = Color.White)
                }
            }
            if (hidden) {
                Text(
                    if (hiddenNoBonus) "隐藏菜·自己翻开" else "隐藏菜 +$HIDDEN_BONUS",
                    fontSize = 7.5.sp,
                    fontWeight = FontWeight.Black,
                    color = if (hiddenNoBonus) Tokens.InkFaint else Color(0xFF9A5B12),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 2.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (hiddenNoBonus) Color(0xFFEDE4D6) else Color(0xFFFFE9A8))
                        .padding(horizontal = 5.dp, vertical = 0.5.dp)
                )
            }
        }
    }
}
