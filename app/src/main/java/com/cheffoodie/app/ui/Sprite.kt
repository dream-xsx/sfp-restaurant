package com.cheffoodie.app.ui

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource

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

/** 叠锅第 level 级食材对应的素材 id。 */
fun mergeSpriteId(level: Int): String = when (level) {
    1 -> "garlic"
    2 -> "scallion"
    3 -> "egg"
    4 -> "pork"
    5 -> "shrimp"
    6 -> "crab"
    7 -> "abalone"
    8 -> "fin"
    9 -> "sea"
    10 -> "tripe"
    else -> "potking"
}

/** 接单里四种订单图，按 Drop.dish 的下标取。 */
private val CATCH_DISHES = listOf("dish_hongshaorou", "dish_youmenxia", "dish_mapodofu", "dish_laziji")

fun dishSpriteId(index: Int): String = CATCH_DISHES[index % CATCH_DISHES.size]
