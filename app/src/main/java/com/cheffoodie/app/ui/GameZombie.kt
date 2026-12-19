package com.cheffoodie.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.abs
import kotlin.random.Random
import com.cheffoodie.app.data.Sound

// ————————————————————— 数值 —————————————————————

/** 僵尸种类：0 普通 1 疾跑 2 铁桶 3 大头目（每 5 关一个） */
internal const val Z_WALK = 0
private const val Z_RUN = 1
private const val Z_BARREL = 2
private const val Z_BOSS = 3

private data class ZombieStat(val hp: Int, val speed: Float, val score: Int, val size: Dp)

private fun zombStat(kind: Int, tier: Int): ZombieStat = when (kind) {
    Z_RUN -> ZombieStat(1 + tier / 4, 0.085f + tier * 0.006f, 15, 46.dp)
    Z_BARREL -> ZombieStat(4 + tier, 0.038f + tier * 0.003f, 25, 60.dp)
    Z_BOSS -> ZombieStat(14 + tier * 3, 0.030f + tier * 0.002f, 60, 76.dp)
    else -> ZombieStat(1 + tier / 3, 0.050f + tier * 0.004f, 10, 52.dp)
}

/** 一关要顶多少只：密度跟着关卡走 */
private fun waveSize(level: Int): Int = 8 + level * 2

/** 炮台每发多久打一次（秒），升级后缩短 */
private fun fireInterval(levelOfGun: Int): Float = (0.62f - (levelOfGun - 1) * 0.07f).coerceAtLeast(0.22f)

/** 子弹伤害 */
private fun bulletDamage(levelOfGun: Int): Int = levelOfGun

/** 技能三选一：id 固定，等级可叠 */
private data class ZSkill(val id: String, val name: String, val desc: String, val accent: Color)

private val Z_SKILLS = listOf(
    ZSkill("fire", "猛火", "伤害 +1", Tokens.Tomato),
    ZSkill("rapid", "连灶", "开火更快", Tokens.Caramel),
    ZSkill("wall", "加固", "灶墙 +30 耐久", Tokens.Green),
    ZSkill("crit", "爆香", "25% 概率双倍伤害", Tokens.Gold)
)

/** 每关的出怪配置：种类权重 + 头目关 */
private fun zombRoll(tier: Int, left: Int, bossLevel: Boolean): Int {
    if (bossLevel && left == 1) return Z_BOSS
    val r = Random.nextFloat()
    val runP = (0.12f + tier * 0.05f).coerceAtMost(0.38f)
    val barrelP = (0.08f + tier * 0.05f).coerceAtMost(0.30f)
    return when {
        r < runP -> Z_RUN
        r < runP + barrelP -> Z_BARREL
        else -> Z_WALK
    }
}
// ————————————————————— 场面状态 —————————————————————

/** 场上的一只僵尸：x 是 0(灶墙)~1(右侧出场线) 的行进进度 */
private class Mob(
    val kind: Int,
    var x: Float,
    var hp: Int,
    val maxHp: Int,
    val speed: Float,
    val score: Int,
    var hitFlash: Int = 0
)

/** 灶台上飞出去的丸子 */
private class Shot(var x: Float, var dmg: Int, var crit: Boolean)

private const val WALL_MAX = 100

@Composable
fun ZombieCannonScreen(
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
    var wallHp by remember { mutableIntStateOf(WALL_MAX) }
    var killed by remember { mutableIntStateOf(0) }
    var spawned by remember { mutableIntStateOf(0) }
    var mobs by remember { mutableStateOf(listOf<Mob>()) }
    var shots by remember { mutableStateOf(listOf<Shot>()) }
    var gunLevel by remember { mutableIntStateOf(1) }
    var critPct by remember { mutableIntStateOf(0) }
    var offers by remember { mutableStateOf(List(3) { Z_SKILLS[it] }) }
    var pickFx by remember { mutableIntStateOf(0) }
    var runId by remember { mutableIntStateOf(0) }
    var isNew by remember { mutableStateOf(false) }
    var submitted by remember { mutableStateOf(false) }
    var assistUsed by remember { mutableStateOf(false) }
    var popGain by remember { mutableIntStateOf(0) }
    var popToken by remember { mutableIntStateOf(0) }
    var wallAcc by remember { mutableFloatStateOf(0f) }
    var rapidLv by remember { mutableIntStateOf(0) }
    var wallLv by remember { mutableIntStateOf(0) }

    val haptic = LocalHapticFeedback.current

    fun startRun() {
        level = 1; score = 0; levelScore = 0; wallHp = WALL_MAX
        killed = 0; spawned = 0; gunLevel = 1; critPct = 0
        rapidLv = 0; wallLv = 0; wallAcc = 0f
        mobs = emptyList(); shots = emptyList()
        isNew = false; submitted = false; assistUsed = false; popGain = 0
        offers = List(3) { Z_SKILLS[it] }
        if (assist.state == "ok") assist.consume()
        runId += 1
        Sound.play(Sound.Cue.START, force = soundOn)
        phase = GamePhase.PLAY
    }

    /** 开下一关：墙修一半，怪更多更凶 */
    fun startLevel(lv: Int) {
        level = lv
        levelScore = 0; killed = 0; spawned = 0
        wallHp = (wallHp + 30).coerceAtMost(WALL_MAX)
        mobs = emptyList(); shots = emptyList()
        runId += 1
        phase = GamePhase.PLAY
    }

    fun finish() {
        if (phase == GamePhase.OVER) return
        phase = GamePhase.OVER
        mobs = emptyList(); shots = emptyList()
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

    /** 搭子助力：墙修满，场上僵尸清一波 */
    LaunchedEffect(assist.state, phase) {
        if (phase != GamePhase.OVER || assistUsed || assist.state != "ok") return@LaunchedEffect
        assistUsed = true
        assist.consume()
        wallHp = WALL_MAX
        mobs = emptyList()
        phase = GamePhase.PLAY
        runId += 1
    }

    // 加分浮字散掉
    LaunchedEffect(popToken) {
        if (popToken > 0) {
            kotlinx.coroutines.delay(520)
            popGain = 0
        }
    }

    // ————————————————————— 主循环 —————————————————————

    LaunchedEffect(runId, phase) {
        if (phase != GamePhase.PLAY) return@LaunchedEffect
        val tune = tuneOf(level)
        var last = 0L
        var acc = 0.5f
        var fireAcc = 0f
        val total = waveSize(level)
        val bossLevel = level % 5 == 0
        while (phase == GamePhase.PLAY) {
            withFrameNanos { now ->
                if (last == 0L) last = now
                val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                last = now

                // 出怪：一波打完就过关
                acc -= dt * tune.speed
                if (acc <= 0f && spawned < total) {
                    acc = (1.15f - tune.density * 0.22f).coerceIn(0.34f, 1.1f)
                    val kind = zombRoll(tune.tier, total - spawned, bossLevel)
                    val st = zombStat(kind, tune.tier)
                    mobs = mobs + Mob(kind, 1f, st.hp, st.hp, st.speed * tune.speed, st.score)
                    spawned += 1
                }

                // 炮台自动开火：打最靠前（x 最小）的那只；连灶技能缩短间隔
                fireAcc -= dt
                if (fireAcc <= 0f && mobs.isNotEmpty()) {
                    fireAcc = (fireInterval(gunLevel) - rapidLv * 0.05f).coerceAtLeast(0.18f)
                    val target = mobs.minByOrNull { it.x }
                    if (target != null) {
                        val crit = critPct > 0 && Random.nextInt(100) < critPct
                        shots = shots + Shot(0.14f, bulletDamage(gunLevel) * if (crit) 2 else 1, crit)
                    }
                }

                // 丸子往前飞，撞上就扣血
                val keptShots = ArrayList<Shot>(shots.size)
                shots.forEach { s ->
                    s.x += 1.5f * dt
                    val hit = mobs.firstOrNull { abs(it.x - s.x) < 0.045f }
                    if (hit != null) {
                        hit.hp -= s.dmg
                        hit.hitFlash = 120
                        if (s.crit) popGain = s.dmg
                    } else if (s.x < 1.02f) {
                        keptShots.add(s)
                    }
                }
                shots = keptShots

                // 僵尸往灶墙挪，啃墙掉耐久
                var wallLoss = 0
                val keptMobs = ArrayList<Mob>(mobs.size)
                var gained = 0
                mobs.forEach { m ->
                    if (m.hp <= 0) {
                        killed += 1
                        gained += m.score
                        return@forEach
                    }
                    if (m.hitFlash > 0) m.hitFlash -= (dt * 1000f).toInt()
                    m.x -= m.speed * dt
                    if (m.x <= 0.16f) {
                        // 顶到灶台开始啃：每 0.9 秒掉一格耐久
                        wallLoss += 1
                        m.x = 0.16f
                    }
                    keptMobs.add(m)
                }
                mobs = keptMobs
                if (gained > 0) {
                    score += gained
                    levelScore += gained
                    popGain = gained
                    popToken += 1
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    Sound.play(Sound.Cue.HIT, force = soundOn)
                }
                if (wallLoss > 0) {
                    // 每 0.9 秒结算一次啃墙伤害
                    wallAcc += dt
                    if (wallAcc >= 0.9f) {
                        wallAcc = 0f
                        wallHp = (wallHp - wallLoss).coerceAtLeast(0)
                        if (wallHp <= 0) finish()
                    }
                } else {
                    wallAcc = 0f
                }

                // 这一波清完 → 三选一：已拥有的技能优先再摆出来，好叠级；凑不够就补新的
                if (phase == GamePhase.PLAY && spawned >= total && mobs.isEmpty()) {
                    Sound.play(Sound.Cue.CLEAR, force = soundOn)
                    phase = GamePhase.CLEAR
                    val ownedIds = mutableSetOf<String>()
                    if (gunLevel > 1) ownedIds += "fire"
                    if (rapidLv > 0) ownedIds += "rapid"
                    if (wallLv > 0) ownedIds += "wall"
                    if (critPct > 0) ownedIds += "crit"
                    val owned = Z_SKILLS.filter { it.id in ownedIds }.shuffled()
                    val rest = Z_SKILLS.filter { it.id !in ownedIds }.shuffled()
                    offers = (owned + rest).take(3)
                }
            }
        }
    }

// ————————————————————— 界面 —————————————————————

    GameScaffold(
        game = game,
        best = best,
        onBack = { exit() },
        level = if (phase == GamePhase.PLAY || phase == GamePhase.CLEAR) level else 0,
        hud = {
            GameChip("分数", "$score", accent = game.accent)
            GameChip("灶墙", "$wallHp", alert = wallHp <= 30)
            GameChip("炮台", "Lv$gunLevel")
            Spacer(Modifier.weight(1f))
            Text(
                "${killed}/${waveSize(level)}",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Tokens.InkSoft
            )
        },
        fail = phase == GamePhase.OVER,
        overlay = when (phase) {
            GamePhase.OVER -> {
                {
                    RunOverCard(
                        game = game,
                        title = "灶墙塌了",
                        score = score,
                        level = level,
                        bestScore = best,
                        bestLevel = bestLevel,
                        isNew = isNew,
                        note = "守住 $level 关，打倒 $killed 只僵尸，炮台 Lv$gunLevel。",
                        assist = if (assistUsed) null else assist,
                        onRetry = { startRun() },
                        onExit = { exit() }
                    )
                }
            }
            GamePhase.CLEAR -> {
                {
                    SkillPickCard(
                        level = level,
                        gained = "+$levelScore 分",
                        accent = game.accent,
                        offers = offers,
                        onPick = { skill ->
                            when (skill.id) {
                                "fire" -> gunLevel += 1
                                "rapid" -> rapidLv += 1
                                "wall" -> { wallLv += 1; wallHp = (wallHp + 30).coerceAtMost(WALL_MAX) }
                                "crit" -> critPct = (critPct + 25).coerceAtMost(75)
                            }
                            pickFx += 1
                            startLevel(level + 1)
                        }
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
                    .background(Brush.verticalGradient(listOf(Color(0xFFEFF3E4), Color(0xFFE2E9D2))))
                    .border(1.dp, Color(0xFFCBD6B4), RoundedCornerShape(Tokens.RCard))
            ) {
                val w: Dp = maxWidth
                val h: Dp = maxHeight
                // 地面：一条暖色跑道，僵尸从右边踩过来
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(64.dp)
                        .background(
                            Brush.verticalGradient(listOf(Color(0x00D9C79B), Color(0x55C9B183)))
                        )
                )
                // 灶墙（左边）
                val wallW = 0.14f
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .offset(x = w * 0.015f, y = (-6).dp)
                        .size(width = w * wallW, height = 120.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 8.dp, bottomEnd = 8.dp))
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        if (wallHp > 30) Color(0xFF8A6A4F) else Color(0xFF9A5A44),
                                        if (wallHp > 30) Color(0xFF6E523C) else Color(0xFF7C4633)
                                    )
                                )
                            )
                    ) {
                        // 墙上的砖缝
                        repeat(3) { i ->
                            Box(
                                Modifier
                                    .align(Alignment.TopCenter)
                                    .offset(y = (18 + i * 30).dp)
                                    .fillMaxWidth()
                                    .height(2.dp)
                                    .background(Color(0x33FFFFFF))
                            )
                        }
                        // 灶火：墙还立着就有火
                        GameArt(Modifier.align(Alignment.TopCenter).offset(y = (-14).dp).size(52.dp)) { u ->
                            potArt(u, Face.HAPPY)
                        }
                    }
                }
                // 炮口的小火苗提示火力等级
                Text(
                    "Lv$gunLevel",
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Black,
                    color = game.accent,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .offset(x = w * 0.02f, y = (-128).dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.9f))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                )
                // 僵尸
                mobs.forEach { m ->
                    val st = zombStat(m.kind, tuneOf(level).tier)
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .offset(x = w * (m.x - 0.5f), y = (-14).dp)
                            .size(st.size)
                    ) {
                        GameArt(Modifier.fillMaxSize(), zoom = 1.12f) { u ->
                            zombArt(u, m.kind, if (m.hitFlash > 0) Face.HIT else Face.ANGRY)
                        }
                        // 血条：掉过血才显示
                        if (m.hp < m.maxHp && m.hp > 0) {
                            Box(
                                Modifier
                                    .align(Alignment.TopCenter)
                                    .offset(y = (-2).dp)
                                    .width(34.dp)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.Black.copy(alpha = 0.18f))
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth((m.hp.toFloat() / m.maxHp).coerceIn(0f, 1f))
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(
                                            if (m.kind == Z_BOSS) Tokens.Gold else Tokens.Green
                                        )
                                )
                            }
                        }
                    }
                }
                // 丸子
                shots.forEach { s ->
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .offset(x = w * (s.x - 0.5f), y = (-58).dp)
                            .size(if (s.crit) 18.dp else 13.dp)
                            .clip(CircleShape)
                            .background(if (s.crit) Tokens.Amber else Color(0xFF7C5B40))
                            .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                    )
                }
                // 击杀加分浮字
                if (popGain > 0) {
                    Text(
                        "+$popGain",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Black,
                        color = Tokens.TomatoDeep,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .offset(y = (-90).dp)
                    )
                }
                // 技能生效提示
                Row(
                    Modifier.align(Alignment.TopStart).padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (rapidLv > 0) EffectPill("连灶 x$rapidLv", Color(0xFFE08A2E))
                    if (critPct > 0) EffectPill("爆香 $critPct%", Color(0xFFB98900))
                }
            }
        }
        if (phase == GamePhase.INTRO) {
            LevelBanner(
                level = 1,
                goal = "灶墙立住 · 僵尸开炮",
                accent = game.accent,
                title = "守灶",
                hideTag = true,
                startLabel = "开炮",
                onStart = { startRun() }
            )
        }
    }
}

/** 僵尸小人：绿脸圆头，铁桶戴盔，大头目系围裙 —— 全代码绘制 */
internal fun DrawScope.zombArt(u: Float, kind: Int, face: Face) {
    val skin = when (kind) {
        Z_RUN -> Color(0xFFB9D18A)
        Z_BARREL -> Color(0xFF9DBE7E)
        Z_BOSS -> Color(0xFF7FA968)
        else -> Color(0xFFA8C87E)
    }
    val dark = skin.darker(0.14f)
    groundShadow(u, 90f, 40f)
    // 身体
    drawRoundRect(
        if (kind == Z_BOSS) Color(0xFF6B5548) else dark,
        Offset(32f * u, 56f * u), Size(36f * u, 30f * u), CornerRadius(12f * u)
    )
    // 头
    drawCircle(skin, 24f * u, Offset(50f * u, 40f * u))
    drawCircle(dark, 24f * u, Offset(50f * u, 40f * u), style = Stroke(1.6f * u))
    // 呆毛
    drawLine(dark, Offset(50f * u, 16f * u), Offset(47f * u, 8f * u), 2.2f * u, StrokeCap.Round)
    drawLine(dark, Offset(50f * u, 16f * u), Offset(54f * u, 9f * u), 2.2f * u, StrokeCap.Round)
    when (kind) {
        Z_BARREL -> {
            // 铁桶盔
            drawRoundRect(Color(0xFF9AA3AD), Offset(28f * u, 12f * u), Size(44f * u, 20f * u), CornerRadius(7f * u))
            drawRoundRect(Color(0xFF7C858F), Offset(28f * u, 12f * u), Size(44f * u, 6f * u), CornerRadius(3f * u))
            drawRoundRect(Color(0x55FFFFFF), Offset(33f * u, 16f * u), Size(7f * u, 12f * u), CornerRadius(3.5f * u))
        }
        Z_BOSS -> {
            // 大头目：双角 + 王冠色带
            drawPath(
                Path().apply {
                    moveTo(30f * u, 24f * u)
                    quadraticBezierTo(20f * u, 10f * u, 30f * u, 6f * u)
                    quadraticBezierTo(34f * u, 14f * u, 38f * u, 20f * u)
                    close()
                }, Color(0xFFE8DCC8)
            )
            drawPath(
                Path().apply {
                    moveTo(70f * u, 24f * u)
                    quadraticBezierTo(80f * u, 10f * u, 70f * u, 6f * u)
                    quadraticBezierTo(66f * u, 14f * u, 62f * u, 20f * u)
                    close()
                }, Color(0xFFE8DCC8)
            )
            drawRoundRect(Color(0xFFC99A20), Offset(30f * u, 22f * u), Size(40f * u, 6f * u), CornerRadius(3f * u))
        }
        else -> Unit
    }
    faceEyes(u, face, cy = 40f, gap = 8.5f, r = 3.2f)
    faceMouth(u, face, 52f)
    blush(u, 48f, 16f)
}

/** 给 skin 加深一点做描边/阴影色 */
private fun Color.darker(f: Float): Color = Color(
    red = (red * (1f - f)).coerceIn(0f, 1f),
    green = (green * (1f - f)).coerceIn(0f, 1f),
    blue = (blue * (1f - f)).coerceIn(0f, 1f),
    alpha = alpha
)

/** 过关三选一：点哪张拿哪张，拿完直接进下一关 */
@Composable
private fun SkillPickCard(
    level: Int,
    gained: String,
    accent: Color,
    offers: List<ZSkill>,
    onPick: (ZSkill) -> Unit
) {
    SoftCard(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
        padding = 20.dp
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Text("过了", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = accent)
            Spacer(Modifier.height(4.dp))
            Text("第 $level 关 · $gained", fontSize = 12.5.sp, color = Tokens.InkSoft)
            Spacer(Modifier.height(14.dp))
            Text("挑一样带走", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Tokens.Ink)
            Spacer(Modifier.height(12.dp))
            offers.forEach { s ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(Tokens.RBtn))
                        .background(s.accent.copy(alpha = 0.08f))
                        .border(1.2.dp, s.accent.copy(alpha = 0.3f), RoundedCornerShape(Tokens.RBtn))
                        .clickable { onPick(s) }
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(s.accent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        GameArt(Modifier.size(26.dp), zoom = 1.1f) { u ->
                            when (s.id) {
                                "fire" -> potArt(u, Face.HAPPY)
                                "rapid" -> boostArt(u, 0)
                                "wall" -> boostArt(u, 1)
                                else -> starArt(u, s.accent)
                            }
                        }
                    }
                    Spacer(Modifier.width(11.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.name, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = Tokens.Ink)
                        Text(s.desc, fontSize = 11.sp, color = Tokens.InkSoft)
                    }
                    Text("选", fontSize = 13.sp, fontWeight = FontWeight.Black, color = s.accent)
                }
            }
        }
    }
}