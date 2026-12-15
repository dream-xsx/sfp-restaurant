package com.cheffoodie.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cheffoodie.app.AppViewModel
import com.cheffoodie.app.data.ArcadeScore

/**
 * 灶台边的四款小游戏。
 * 玩法全在界面里，这里不放说明文案 —— 打开就玩，成绩进厨房的榜。
 */
data class ArcadeGame(val id: String, val name: String, val accent: Color)

val ARCADE_GAMES = listOf(
    ArcadeGame("merge", "叠锅", Tokens.Tomato),
    ArcadeGame("mole", "拍蒜", Tokens.Caramel),
    ArcadeGame("memory", "记菜单", Tokens.Green),
    ArcadeGame("catch", "接单", Tokens.Gold),
    ArcadeGame("zombie", "僵尸开炮", Color(0xFF7FA968))
)

fun arcadeGameById(id: String): ArcadeGame? = ARCADE_GAMES.firstOrNull { it.id == id }

// ————————————————————— 大厅 —————————————————————

@Composable
fun ArcadeHubScreen(vm: AppViewModel) {
    LaunchedEffect(Unit) { vm.refreshArcade() }
    val bests = vm.arcadeBest
    val levels = vm.arcadeBestLevel
    val board = vm.arcadeBoard

    Column(Modifier.fillMaxSize().background(Tokens.Cream)) {
        AppTopBar(title = "小游戏", onBack = { vm.pop() })
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            KitchenBoard(board = board, myName = vm.myName)
            Spacer(Modifier.height(14.dp))

            ARCADE_GAMES.chunked(2).forEach { row ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    row.forEach { g ->
                        GameTile(
                            game = g,
                            best = bests[g.id] ?: 0,
                            bestLevel = levels[g.id] ?: 0,
                            modifier = Modifier.weight(1f)
                        ) { vm.push(com.cheffoodie.app.Route.Game(g.id)) }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

/** 厨房总榜：四款加起来算总分，自己那一行标出来 */
@Composable
private fun KitchenBoard(board: Map<String, List<ArcadeScore>>, myName: String) {
    val totals = LinkedHashMap<String, Int>()
    val gamesOf = LinkedHashMap<String, Int>()
    board.values.forEach { list ->
        list.forEach { e ->
            if (e.name.isBlank()) return@forEach
            totals[e.name] = (totals[e.name] ?: 0) + e.score
            gamesOf[e.name] = (gamesOf[e.name] ?: 0) + 1
        }
    }
    val rows = totals.entries
        .sortedByDescending { it.value }
        .take(5)

    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Tokens.RCard))
            .background(Brush.linearGradient(listOf(Tokens.SurfaceWarm, Tokens.SurfaceDeep)))
            .padding(16.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("厨房榜", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Tokens.Ink)
                Spacer(Modifier.weight(1f))
                GameArt(Modifier.size(26.dp)) { u -> starArt(u, Color(0xFFF5C542)) }
            }
            Spacer(Modifier.height(10.dp))
            if (rows.isEmpty()) {
                Text("还没有人上榜", fontSize = 12.sp, color = Tokens.InkFaint)
            } else {
                rows.forEachIndexed { i, (name, total) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (name == myName) Color.White.copy(alpha = 0.72f) else Color.Transparent
                            )
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${i + 1}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Black,
                            color = when (i) {
                                0 -> Color(0xFFC79A16)
                                1 -> Color(0xFF8C8C8C)
                                2 -> Color(0xFFB07B4B)
                                else -> Tokens.InkFaint
                            },
                            modifier = Modifier.width(18.dp)
                        )
                        Text(
                            name,
                            fontSize = 13.sp,
                            fontWeight = if (name == myName) FontWeight.Bold else FontWeight.Medium,
                            color = Tokens.Ink,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            // 各游戏「关卡」的含义不一样（接单存的是时长），这里只报玩了几项
                            "${gamesOf[name] ?: 0} 项",
                            fontSize = 10.sp,
                            color = Tokens.InkFaint
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "$total",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Tokens.TomatoDeep
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun MiniStat(label: String, value: String) {
    Column(
        Modifier
            .clip(RoundedCornerShape(Tokens.RChip))
            .background(Color.White.copy(alpha = 0.7f))
            .padding(horizontal = 11.dp, vertical = 6.dp)
    ) {
        Text(label, fontSize = 9.5.sp, color = Tokens.InkFaint)
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Tokens.Ink)
    }
}

@Composable
private fun GameTile(
    game: ArcadeGame,
    best: Int,
    bestLevel: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier
            .clip(RoundedCornerShape(Tokens.RCard))
            .background(game.accent.copy(alpha = 0.07f))
            .border(1.dp, game.accent.copy(alpha = 0.18f), RoundedCornerShape(Tokens.RCard))
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Box(
            Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(game.accent.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center
        ) {
            GameArt(Modifier.size(40.dp), zoom = 1.15f) { u -> gameMarkArt(u, game.id) }
        }
        Spacer(Modifier.height(10.dp))
        Text(game.name, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = Tokens.Ink)
        Spacer(Modifier.height(6.dp))
        if (best > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "$best",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Black,
                    color = game.accent
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    when {
                        bestLevel <= 0 -> "分"
                        // 接单是单关无尽局，纪录存的是坚持的秒数
                        game.id == "catch" -> "分 · 最长 ${fmtDur(bestLevel)}"
                        else -> "分 · 第 $bestLevel 关"
                    },
                    fontSize = 10.sp,
                    color = Tokens.InkFaint
                )
            }
        } else {
            Text("—", fontSize = 13.sp, color = Tokens.InkFaint)
        }
    }
}

// ————————————————————— 单款游戏 —————————————————————

@Composable
fun ArcadeGameScreen(vm: AppViewModel, gameId: String) {
    val game = arcadeGameById(gameId)
    if (game == null) {
        Column(Modifier.fillMaxSize().background(Tokens.Cream)) {
            AppTopBar(title = "小游戏", onBack = { vm.pop() })
            EmptyState(title = "没有这一款", desc = "回大厅重新挑一个")
        }
        return
    }
    val best = vm.bestOf(game.id)
    val bestLevel = vm.bestLevelOf(game.id)
    val onRunOver: (Int, Int) -> Boolean = { s, lv -> vm.submitArcade(game.id, s, lv) }
    val back = { vm.pop() }
    // 失败时喊搭子：状态跟着厨房轮询走，动作直接交给 ViewModel
    val assist = AssistBridge(
        state = vm.myAssist,
        ask = { lv -> vm.askAssist(game.id, lv) },
        consume = { vm.consumeAssist() }
    )

    when (game.id) {
        "merge" -> MergePotScreen(game, best, bestLevel, assist, onRunOver, back)
        "mole" -> TapGarlicScreen(game, best, bestLevel, assist, onRunOver, back)
        "memory" -> MenuMemoryScreen(game, best, bestLevel, assist, onRunOver, back)
        "zombie" -> ZombieCannonScreen(game, best, bestLevel, assist, onRunOver, back)
        else -> CatchOrderScreen(game, best, bestLevel, assist, onRunOver, back)
    }
}

/**
 * 每款游戏共用的外框：顶栏 + 当前关卡 + 一个可放结算层的区域。
 * hud 是一行状态胶囊（分数、倒计时、命数……），各游戏自己决定放什么。
 */
@Composable
fun GameScaffold(
    game: ArcadeGame,
    best: Int,
    onBack: () -> Unit,
    level: Int = 0,
    hud: @Composable RowScope.() -> Unit = {},
    overlay: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(Modifier.fillMaxSize().background(Tokens.Cream)) {
        AppTopBar(
            title = game.name,
            onBack = onBack,
            subtitle = if (level > 0) "第 $level 关" else null,
            right = {
                Column(horizontalAlignment = Alignment.End) {
                    Text("最高", fontSize = 9.5.sp, color = Tokens.InkFaint)
                    Text(
                        if (best > 0) "$best" else "—",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (best > 0) game.accent else Tokens.InkFaint
                    )
                }
            }
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = hud
                )
                content()
            }
            if (overlay != null) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Tokens.Ink.copy(alpha = 0.34f)),
                    contentAlignment = Alignment.Center
                ) { overlay() }
            }
        }
    }
}

/** 游戏里的分数胶囊 */
@Composable
fun GameChip(label: String, value: String, accent: Color = Tokens.Ink, alert: Boolean = false) {
    Column(
        Modifier
            .clip(RoundedCornerShape(Tokens.RChip))
            .background(if (alert) Tokens.RedSoft else Color.White)
            .border(
                1.dp,
                if (alert) Tokens.Red.copy(alpha = 0.3f) else Tokens.Line,
                RoundedCornerShape(Tokens.RChip)
            )
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(label, fontSize = 9.5.sp, color = Tokens.InkFaint)
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (alert) Tokens.Red else accent)
    }
}
