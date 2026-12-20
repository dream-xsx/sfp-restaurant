package com.cheffoodie.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 四款共用的关卡曲线。
 *
 * 手感目标是「一直想再开一局」：每三关提一档，第 7、13、19 关往回松一格 —— 
 * 玩家刚觉得吃力就被送一关，正上瘾时再狠狠加难度。
 * 所有倍率都从第 1 关的 1.0 起算，方便各游戏自己乘上去。
 */
data class LevelTune(
    val level: Int,
    /** 难度档，从 0 起，每三关 +1 */
    val tier: Int,
    /** 这一关是「喘气关」：难度回落到上一档 */
    val breath: Boolean,
    /** 出怪 / 掉落 / 翻牌的整体速度倍率 */
    val speed: Float,
    /** 密度：出怪频率、牌数、道具率 */
    val density: Float,
    /** 容错：给的时间与命数倍率，越低越紧 */
    val margin: Float
)

fun tuneOf(level: Int): LevelTune {
    val lv = level.coerceAtLeast(1)
    val raw = ((lv - 1) / 3).coerceIn(0, 9)
    // 第 7、13、19、25 关往回松一档
    val breath = lv > 3 && (lv - 1) % 6 == 0
    val tier = if (breath) (raw - 1).coerceAtLeast(0) else raw
    return LevelTune(
        level = lv,
        tier = tier,
        breath = breath,
        speed = 1f + tier * 0.15f,
        density = 1f + tier * 0.18f,
        margin = (1f - tier * 0.055f).coerceAtLeast(0.6f)
    )
}

/** 关卡名：给玩家一个「到哪儿了」的感觉，不写玩法说明 */
fun levelTag(tune: LevelTune): String = when {
    tune.breath -> "松口气"
    tune.level <= 3 -> "热身"
    tune.level <= 6 -> "上劲"
    tune.level <= 9 -> "起势"
    tune.level <= 12 -> "硬茬"
    tune.level <= 15 -> "老手"
    else -> "灶王"
}

/** 秒数写成 1:07；0 或负数写「—」，单关无尽局用它代替「第 N 关」 */
fun fmtDur(sec: Int): String {
    if (sec <= 0) return "—"
    val m = sec / 60
    val s = sec % 60
    return if (m > 0) "$m:${if (s < 10) "0$s" else "$s"}" else "0:${if (s < 10) "0$s" else "$s"}"
}

// ————————————————————— 喊搭子帮忙 —————————————————————

/**
 * 小游戏与厨房求助之间的一层薄桥。
 *
 * 状态由 ViewModel 给（它跟着 2 秒轮询变），游戏只管在失败时把按钮摆出来：
 * 对方点头 → state 变 "ok" → 游戏自己把这一局接上（各游戏的复活方式不同）。
 */
data class AssistBridge(
    val state: String,
    /** 传当前关卡；接单那种单关无尽局传坚持的秒数 */
    val ask: (Int) -> Unit,
    /** 复活用掉了：把云端那条清掉，别让对方屏幕一直挂着 */
    val consume: () -> Unit
)

/** 终局时背包里还能用的救场道具：点了立刻在暂停的这一局里生效 */
data class RescueOption(val label: String, val onUse: () -> Unit)

/** 搭子送来的临时救场道具：只能当前这局马上用，不能留到下一局 */
data class AssistOffer(
    val itemName: String,
    val effect: String,
    val onUse: () -> Unit,
    val onDecline: () -> Unit
)

/** 游戏中点返回 / 系统返回：先确认再退出，防止误触把一局丢了 */
@Composable
fun ExitConfirmDialog(visible: Boolean, onKeep: () -> Unit, onLeave: () -> Unit) {
    if (!visible) return
    AlertDialog(
        onDismissRequest = onKeep,
        title = { Text("这局还没打完，要退出吗？", color = Tokens.Ink, fontWeight = FontWeight.Bold) },
        text = { Text("退出后会按当前分数结算进榜。", color = Tokens.InkSoft, fontSize = 13.sp) },
        confirmButton = {
            TextButton(onClick = onLeave) {
                Text("退出", color = Tokens.Red, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onKeep) {
                Text("继续玩", color = Tokens.InkSoft)
            }
        },
        containerColor = Color.White
    )
}

/** 状态之外的说明：只写一句，不解释功能 */
private fun assistHint(state: String): String = when (state) {
    "wait" -> "原局先暂停着，等搭子点头…"
    "no" -> "搭子装没看见"
    "timeout" -> "喊破喉咙也没人应"
    "busy" -> "对方自己也在手忙脚乱"
    "offline" -> "网断了，搭子听不见"
    else -> ""
}

@Composable
fun AssistEntry(
    bridge: AssistBridge,
    level: Int,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val hint = assistHint(bridge.state)
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (hint.isNotBlank()) {
            Text(hint, fontSize = 11.sp, color = Tokens.InkFaint)
            Spacer(Modifier.height(6.dp))
        }
        SecondaryButton(
            text = if (bridge.state == "wait") "已喊搭子，本局暂停中…" else "喊搭子救场",
            modifier = Modifier.fillMaxWidth(),
            enabled = bridge.state != "wait",
            tone = accent,
            height = 46.dp
        ) { bridge.ask(level) }
    }
}

// ————————————————————— 关卡之间的小卡 —————————————————————

/**
 * 开局前的关卡卡：只报关卡与目标，不写玩法。
 * 玩法靠界面自己解释，玩家点两下就懂了。
 */
@Composable
fun androidx.compose.foundation.layout.ColumnScope.LevelBanner(
    level: Int,
    goal: String,
    accent: Color,
    title: String = "第 $level 关",
    hideTag: Boolean = false,
    startLabel: String = "开始",
    perk: String? = null,
    muted: Boolean = false,
    /** 开局前道具选择器等附加内容（放在说明卡与开始按钮之间） */
    extra: (@Composable () -> Unit)? = null,
    onStart: () -> Unit
) {
    val tune = tuneOf(level)
    Spacer(Modifier.weight(1f))
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .clip(RoundedCornerShape(Tokens.RCard))
                .background(
                    Brush.verticalGradient(
                        listOf(accent.copy(alpha = 0.12f), accent.copy(alpha = 0.04f))
                    )
                )
                .border(1.dp, accent.copy(alpha = 0.2f), RoundedCornerShape(Tokens.RCard))
                .padding(horizontal = 30.dp, vertical = 22.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    title,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Black,
                    color = Tokens.Ink
                )
                if (!hideTag) {
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            levelTag(tune),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = accent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(Tokens.RChip))
                                .background(accent.copy(alpha = 0.12f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(goal, fontSize = 12.5.sp, color = Tokens.InkSoft)
                if (!perk.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "🎁 老板奖励：$perk",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF9A5B12),
                        modifier = Modifier
                            .clip(RoundedCornerShape(Tokens.RChip))
                            .background(Color(0xFFFFE9C2))
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }
        }
        if (extra != null) {
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth(0.94f)) { extra() }
        }
        Spacer(Modifier.height(18.dp))
        // 小木牌按钮：按下挤压回弹
        ArcadePrimary(
            text = startLabel,
            modifier = Modifier.fillMaxWidth(),
            enabled = !muted,
            tone = accent,
            onClick = onStart
        )
    }
    Spacer(Modifier.weight(1f))
}

/** 过关的浮层：报了成绩就往下一关 */
@Composable
fun LevelClearCard(
    level: Int,
    gained: String,
    accent: Color,
    onNext: () -> Unit
) {
    SoftCard(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 30.dp),
        padding = 22.dp
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Text("过啦！", fontSize = 26.sp, fontWeight = FontWeight.Black, color = accent)
            Spacer(Modifier.height(6.dp))
            Text("第 $level 关，你行", fontSize = 13.sp, color = Tokens.InkSoft)
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier
                    .clip(RoundedCornerShape(Tokens.RChip))
                    .background(accent.copy(alpha = 0.1f))
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(gained, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = accent)
            }
            Spacer(Modifier.height(20.dp))
            ArcadePrimary(text = "继续浪", modifier = Modifier.fillMaxWidth(), tone = accent, onClick = onNext)
        }
    }
}

/** 局终浮层：不写「游戏结束」，改成老板的碎碎念 + 随机评语 + 差一点提示 */
@Composable
fun RunOverCard(
    game: ArcadeGame,
    title: String,
    score: Int,
    level: Int,
    bestScore: Int,
    bestLevel: Int,
    isNew: Boolean,
    note: String,
    /** 随机评语（火候可以，蒜味太冲 ……） */
    comment: String = "",
    /** 从本局数据真实算出来的「差一点」提示 */
    hints: List<String> = emptyList(),
    /** 本局用了分数加成道具：百分比与结算额外加上的分数（score 已是加完后的总分） */
    bonusPct: Int = 0,
    bonus: Int = 0,
    retryLabel: String = "再来一局",
    exitLabel: String = "先撤了",
    /** 第二个再来按钮（哐哐吃：换个零食） */
    extraLabel: String? = null,
    onExtra: (() -> Unit)? = null,
    /** 失败时把「喊搭子助力」摆出来；这一局已经用过或已经答应（改走 offer）就传 null */
    assist: AssistBridge? = null,
    /** 终局时背包里还可用的救场道具（点一下直接在当前这局里生效） */
    rescueOptions: List<RescueOption> = emptyList(),
    /** 搭子答应后送来的临时道具：仅本局可用，不能留到下一局 */
    assistOffer: AssistOffer? = null,
    onRetry: () -> Unit,
    onExit: () -> Unit
) {
    // 单关无尽游戏：level 这一栏存的是坚持的秒数，不显示「第 N 关」
    val timed = game.id == "catch"
    SoftCard(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp),
        padding = 22.dp
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GameMark(game.id, 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.Black, color = Tokens.Ink, lineHeight = 22.sp)
                Text(
                    if (isNew) "刷新了自己的纪录" else "自己最高 $bestScore 分",
                    fontSize = 11.5.sp,
                    color = if (isNew) game.accent else Tokens.InkFaint,
                    fontWeight = if (isNew) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                "$score",
                fontSize = 44.sp,
                fontWeight = FontWeight.Black,
                color = Tokens.Ink
            )
            Spacer(Modifier.width(5.dp))
            Text("分", fontSize = 13.sp, color = Tokens.InkFaint, modifier = Modifier.padding(bottom = 9.dp))
        }
        if (bonus > 0) {
            Spacer(Modifier.height(3.dp))
            Text(
                "含道具加成 +$bonusPct%：额外 +$bonus 分",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF9A5B12),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFFFFE9C2))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
        if (comment.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                "「$comment」",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = Tokens.TomatoDeep,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFFFEFE2))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
        // 合成只有一关，不显示「第 N 关」这类关卡进度
        if (game.id != "merge") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatPill(if (timed) "坚持" else "到达", if (timed) fmtDur(level) else "第 $level 关", game.accent)
                StatPill(
                    if (timed) "最长" else "最好",
                    if (timed) fmtDur(bestLevel) else if (bestLevel > 0) "第 $bestLevel 关" else "—",
                    Tokens.InkSoft
                )
            }
        }
        if (hints.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            HintRows(hints = hints, accent = game.accent)
        }
        if (note.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(note, fontSize = 12.sp, color = Tokens.InkSoft, lineHeight = 18.sp)
        }
        if (rescueOptions.isNotEmpty() || assistOffer != null) {
            Spacer(Modifier.height(12.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFFFFF3D6))
                    .border(1.dp, Color(0xFFF0D49A), RoundedCornerShape(14.dp))
                    .padding(10.dp)
            ) {
                Text(
                    "还有道具能救场",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Black,
                    color = Color(0xFF9A5B12)
                )
                rescueOptions.forEach { opt ->
                    Spacer(Modifier.height(6.dp))
                    ArcadeSecondary(
                        text = opt.label,
                        modifier = Modifier.fillMaxWidth(),
                        tone = game.accent,
                        onClick = opt.onUse
                    )
                }
                if (assistOffer != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "🤝 搭子送来了「${assistOffer.itemName}」",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFF2E6B3F)
                    )
                    Text(
                        "只能本局马上用：${assistOffer.effect}（不能留到下一局）",
                        fontSize = 10.5.sp,
                        color = Tokens.InkSoft
                    )
                    Spacer(Modifier.height(6.dp))
                    ArcadePrimary(
                        text = "马上用「${assistOffer.itemName}」",
                        modifier = Modifier.fillMaxWidth(),
                        tone = game.accent,
                        onClick = assistOffer.onUse
                    )
                    Spacer(Modifier.height(6.dp))
                    ArcadeSecondary(
                        text = "不用了，收摊",
                        modifier = Modifier.fillMaxWidth(),
                        tone = Tokens.InkSoft,
                        onClick = assistOffer.onDecline
                    )
                }
            }
        }
        if (assist != null) {
            Spacer(Modifier.height(16.dp))
            AssistEntry(bridge = assist, level = level, accent = game.accent)
        }
        Spacer(Modifier.height(18.dp))
        ArcadePrimary(text = retryLabel, modifier = Modifier.fillMaxWidth(), tone = game.accent, onClick = onRetry)
        if (extraLabel != null && onExtra != null) {
            Spacer(Modifier.height(10.dp))
            ArcadeSecondary(text = extraLabel, modifier = Modifier.fillMaxWidth(), tone = game.accent, onClick = onExtra)
        }
        Spacer(Modifier.height(10.dp))
        ArcadeSecondary(text = exitLabel, modifier = Modifier.fillMaxWidth(), tone = game.accent, onClick = onExit)
    }
}

@Composable
private fun StatPill(label: String, value: String, accent: Color) {
    Row(
        Modifier
            .clip(RoundedCornerShape(Tokens.RChip))
            .background(accent.copy(alpha = 0.1f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 10.sp, color = Tokens.InkFaint)
        Spacer(Modifier.width(5.dp))
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = accent)
    }
}

/**
 * 对面在小游戏里卡住了，任意页面顶部浮出来的一张卡。
 * 只有「拉一把」这一个正经选择，「不了」放在旁边 —— 不想帮也不用翻页去找。
 */
@Composable
fun AssistCallCard(
    req: com.cheffoodie.app.data.AssistReq,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    modifier: Modifier = Modifier
) {
    val gameName = arcadeGameById(req.game)?.name ?: req.game
    SoftCard(modifier = modifier.fillMaxWidth(), padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GameMark(req.game, 34.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "${req.from} 卡在「$gameName」了",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Tokens.Ink
                )
                Text("快去捞一把，人家快哭了", fontSize = 11.sp, color = Tokens.InkSoft)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(
                    text = "救一把",
                modifier = Modifier.weight(1f),
                tone = Tokens.Tomato,
                height = 42.dp,
                onClick = onAccept
            )
            SecondaryButton(
                text = "不了",
                modifier = Modifier.weight(1f),
                tone = Tokens.InkSoft,
                height = 42.dp,
                onClick = onDecline
            )
        }
    }
}

/** 大厅与结算卡上的小图标：用同一套可爱素材，不再拿汉字顶替 */
fun androidx.compose.ui.graphics.drawscope.DrawScope.gameMarkArt(u: Float, gameId: String) {
    when (gameId) {
        "merge" -> potArt(u, Face.HAPPY, gold = true)
        "mole" -> garlicArt(u, Face.HAPPY)
        "memory" -> ticketArt(u, 0, Face.HAPPY)
        "zombie" -> zombArt(u, Z_WALK, Face.ANGRY)
        else -> fatBoyArt(u, Face.HAPPY)   // 哐哐吃：胖孩子
    }
}
