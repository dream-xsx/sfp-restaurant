package com.cheffoodie.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 位图素材入口。素材是 AI 生成的 320px 透明底 WebP，放在 res/drawable-nodpi。
 * id → drawable 的映射由 .art/gen_sprite.py 扫描资源目录自动生成（SpriteAssets.kt），
 * 新加素材只要把图丢进目录再跑一次脚本，不用手改代码。
 */
@Composable
fun Sprite(
    id: String,
    modifier: Modifier = Modifier,
    glow: Color? = null,
    alpha: Float = 1f
) {
    val res = SPRITE_IDS[id] ?: return
    val m = if (glow != null) {
        modifier.drawBehind { drawCircle(glow, radius = size.minDimension * 0.44f) }
    } else modifier
    Image(
        painter = painterResource(res),
        contentDescription = null,
        modifier = m.alpha(alpha),
        contentScale = ContentScale.Fit
    )
}

/** 该 id 是否有位图素材；没有时可退回代码绘制。 */
fun hasSprite(id: String): Boolean = SPRITE_IDS.containsKey(id)

/**
 * 合成第 level 级食材对应的素材 id（马卡龙果冻风，独立前缀避免串风格）。
 * 9 级新链：蒜 → 葱 → 蛋 → 鸡腿 → 蟹 → 鲍鱼 → 海参 → 和牛 → 大龙虾
 */
fun mergeSpriteId(level: Int): String = when (level) {
    1 -> "mg_garlic"
    2 -> "mg_scallion"
    3 -> "mg_egg"
    4 -> "mg_chicken"
    5 -> "mg_crab"
    6 -> "mg_abalone"
    7 -> "mg_seacucumber"
    8 -> "mg_wagyu"
    else -> "mg_lobster"
}

/** 哐哐吃里四种订单图，按 Drop.dish 的下标取（奶油软萌风，独立前缀）。 */
private val CATCH_DISHES = listOf(
    "ct_dish_hongshaorou", "ct_dish_youmenxia", "ct_dish_mapodofu", "ct_dish_laziji"
)

fun dishSpriteId(index: Int): String = CATCH_DISHES[index % CATCH_DISHES.size]

/** 大厅/结算卡上的小图标，优先用各游戏定稿风格的位图；僵尸仍走代码绘制。 */
fun gameMarkSprite(id: String): String? = when (id) {
    "merge" -> "mg_lobster"
    "mole" -> "garlic"
    "memory" -> "mm_dish_hongshaorou"
    "catch" -> "ct_girl"
    else -> null
}

@Composable
fun GameMark(id: String, size: Dp) {
    val sprite = gameMarkSprite(id)
    if (sprite != null) {
        Sprite(sprite, Modifier.size(size))
    } else {
        GameArt(Modifier.size(size)) { u -> gameMarkArt(u, id) }
    }
}
