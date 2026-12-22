package com.cheffoodie.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cheffoodie.app.AppViewModel
import com.cheffoodie.app.Route
import com.cheffoodie.app.data.Dish
import com.cheffoodie.app.data.Order
import com.cheffoodie.app.data.OrderStatus

@Composable
fun MenuScreen(vm: AppViewModel) {
    var cat by remember { mutableStateOf("全部") }
    val cats = listOf("全部") + vm.dishes.filter { it.available }.map { it.category }.distinct()
    val list = vm.dishes.filter { it.available && (cat == "全部" || it.category == cat) }

    Box(Modifier.fillMaxSize().background(Tokens.Cream)) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 18.dp, end = 18.dp, top = 8.dp,
                bottom = if (vm.cartCount > 0) 96.dp else 24.dp
            )
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${vm.kitchen.chefName} 的厨房",
                            style = MaterialTheme.typography.headlineMedium,
                            color = Tokens.Ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Dot(if (vm.kitchen.isOpen) Tokens.Green else Tokens.InkFaint)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (vm.kitchen.isOpen) "灶台热着 · ${vm.dishes.count { it.available }} 道菜" else "厨神暂时休息中",
                                style = MaterialTheme.typography.bodySmall,
                                color = Tokens.InkFaint
                            )
                        }
                    }
                    Box(
                        Modifier
                            .size(42.dp).clip(CircleShape).background(Color.White)
                            .border(1.dp, Tokens.Line, CircleShape)
                            .clickable { vm.root(Route.Me) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(vm.nick.take(1).ifBlank { "我" }, color = Tokens.Tomato, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (!vm.kitchen.isOpen) {
                item {
                    Spacer(Modifier.height(14.dp))
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFFFFF6E2)).padding(13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlyphIcon(Glyph.Clock, Tokens.Gold, size = 16.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("厨神把灶台关了，现在可以先看看菜单。", fontSize = 12.5.sp, color = Color(0xFF7A5B12))
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }

            if (cats.size > 1) {
                item {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        cats.forEach { c ->
                            PillChip(c, cat == c) { cat = c }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                }
            }

            // 菜单上没有的：让吃货自己开口
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Tokens.RCard))
                        .background(Color(0xFFFFFBF6))
                        .border(
                            1.2.dp,
                            Tokens.Caramel.copy(alpha = 0.45f),
                            RoundedCornerShape(Tokens.RCard)
                        )
                        .clickable { vm.pendingCustomDish = true }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(34.dp).clip(CircleShape).background(Tokens.Caramel.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) { GlyphIcon(Glyph.Plus, Tokens.Caramel, size = 18.dp, stroke = 2.4.dp) }
                    Spacer(Modifier.width(11.dp))
                    Column(Modifier.weight(1f)) {
                        Text("想吃点菜单上没有的？", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Tokens.Ink)
                        Text("报个菜名和价钱，厨神看着做", style = MaterialTheme.typography.bodySmall, color = Tokens.InkFaint)
                    }
                    GlyphIcon(Glyph.Chevron, Tokens.InkFaint, size = 16.dp)
                }
                Spacer(Modifier.height(12.dp))
            }

            // 今天有什么料：吃货点菜前先看一眼
            item {
                val pantry = vm.pantry
                val waiting = pantry.ping?.let { it.at > pantry.updatedAt } == true
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Tokens.RCard))
                        .background(Color.White)
                        .border(1.dp, Tokens.Line, RoundedCornerShape(Tokens.RCard))
                        .clickable { vm.push(Route.Pantry) }
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(34.dp).clip(CircleShape).background(Tokens.SurfaceWarm),
                        contentAlignment = Alignment.Center
                    ) { GlyphIcon(Glyph.List, Tokens.InkSoft, size = 17.dp, stroke = 1.9.dp) }
                    Spacer(Modifier.width(11.dp))
                    Column(Modifier.weight(1f)) {
                        Text("今天的食材", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Tokens.Ink)
                        Text(
                            when {
                                pantry.items.isEmpty() -> "厨神还没填，去催一声"
                                waiting -> "你 ${timeAgo(pantry.ping!!.at)} 催过，等他更新"
                                else -> "${pantry.items.size} 样 · 更新于 ${timeAgo(pantry.updatedAt)}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (waiting) Tokens.Caramel else Tokens.InkFaint
                        )
                    }
                    GlyphIcon(Glyph.Chevron, Tokens.InkFaint, size = 16.dp)
                }
                Spacer(Modifier.height(12.dp))
            }

            // 跟厨神说句话：固定表达点一下就走，不用打字
            item {
                val unread = vm.unreadChat
                val last = vm.chat.lastOrNull()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Tokens.RCard))
                        .background(Color.White)
                        .border(1.dp, Tokens.Line, RoundedCornerShape(Tokens.RCard))
                        .clickable { vm.openChat() }
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(34.dp).clip(CircleShape).background(
                            if (unread > 0) Tokens.RedSoft else Tokens.SurfaceWarm
                        ),
                        contentAlignment = Alignment.Center
                    ) {
                        GlyphIcon(
                            Glyph.Bell,
                            if (unread > 0) Tokens.Tomato else Tokens.InkSoft,
                            size = 17.dp,
                            stroke = 1.9.dp
                        )
                    }
                    Spacer(Modifier.width(11.dp))
                    Column(Modifier.weight(1f)) {
                        Text("打个招呼", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Tokens.Ink)
                        Text(
                            when {
                                unread > 0 -> "$unread 条新消息"
                                last == null -> "问一句今晚想吃什么"
                                last.isStickerImage -> "厨神：［表情包］"
                                last.isImage -> "厨神：［图片］"
                                else -> "厨神：${last.text}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (unread > 0) Tokens.Tomato else Tokens.InkFaint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    GlyphIcon(Glyph.Chevron, Tokens.InkFaint, size = 16.dp)
                }
                Spacer(Modifier.height(12.dp))
            }

            if (list.isEmpty()) {
                item {
                    EmptyState(
                        title = "这栏还空着",
                        desc = if (vm.dishes.isEmpty()) "厨神还没写菜单，先去催催他。" else "换个分类看看吧。"
                    )
                }
            } else {
                items(list.size) { i ->
                    DishCard(vm, list[i])
                    Spacer(Modifier.height(12.dp))
                }
            }
        }

        if (vm.cartCount > 0) {
            CartBar(vm, Modifier.align(Alignment.BottomCenter))
        }
    }

}

@Composable
fun DishCard(vm: AppViewModel, dish: Dish) {
    SoftCard(
        Modifier.fillMaxWidth(),
        padding = 12.dp,
        onClick = { vm.push(Route.DishDetail(dish.id)) }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(100.dp).clip(RoundedCornerShape(18.dp)).background(Tokens.SurfaceWarm)
            ) { PhotoOrArt(dish.photo, dish.art, Modifier.fillMaxSize()) }

            Spacer(Modifier.width(13.dp))

            Column(Modifier.height(100.dp).weight(1f)) {
                Text(
                    dish.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = Tokens.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    dish.desc.ifBlank { "${dish.category} · 约 ${dish.minutes} 分钟" },
                    style = MaterialTheme.typography.bodySmall,
                    color = Tokens.InkFaint,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Money(dish.price, Tokens.Tomato, 19)
                    Spacer(Modifier.weight(1f))
                    val q = vm.cartQtyOf(dish.id)
                    if (q > 0) {
                        Stepper(
                            q,
                            { vm.addToCart(dish.id, -1) },
                            { vm.addToCart(dish.id, 1) },
                            compact = true
                        )
                    } else {
                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable { vm.addToCart(dish.id, 1) },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                Modifier.size(34.dp).clip(CircleShape).background(Tokens.Tomato),
                                contentAlignment = Alignment.Center
                            ) { GlyphIcon(Glyph.Plus, Color.White, size = 18.dp, stroke = 2.6.dp) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CartBar(vm: AppViewModel, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 12.dp)
            .shadow(20.dp, RoundedCornerShape(20.dp), ambientColor = Tokens.Shadow, spotColor = Tokens.Shadow)
            .clip(RoundedCornerShape(20.dp))
            .background(Tokens.Ink)
            .clickable { vm.push(Route.Cart) }
            .padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(38.dp).clip(CircleShape).background(Color(0x26FFFFFF)),
            contentAlignment = Alignment.Center
        ) {
            GlyphIcon(Glyph.Cart, Color.White, size = 20.dp)
            Box(
                Modifier.align(Alignment.TopEnd).offset(x = 5.dp, y = (-3).dp).size(15.dp).clip(CircleShape).background(Tokens.Tomato),
                contentAlignment = Alignment.Center
            ) { Text("${vm.cartCount}", color = Color.White, fontSize = 9.5.sp, fontWeight = FontWeight.Bold) }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("${vm.cartCount} 份菜", color = Color(0xB3FFFFFF), fontSize = 11.5.sp)
            Text("¥${fmtMoney(vm.cartTotal)}", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        Box(
            Modifier.clip(RoundedCornerShape(14.dp)).background(Tokens.Tomato)
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Text("去结算", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun DishDetailScreen(vm: AppViewModel, dishId: String) {
    val dish = vm.dishById(dishId)
    if (dish == null) {
        EmptyState("这道菜不在了", "可能刚被厨神删掉了。")
        return
    }
    var qty by remember { mutableIntStateOf(1) }

    Box(Modifier.fillMaxSize().background(Tokens.Cream)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 96.dp)
        ) {
            Box(Modifier.fillMaxWidth().height(300.dp).background(Tokens.SurfaceWarm)) {
                PhotoOrArt(dish.photo, dish.art, Modifier.fillMaxSize())
                Box(
                    Modifier
                        .padding(14.dp)
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color(0xCCFFFFFF))
                        .clickable { vm.pop() }
                        .align(Alignment.TopStart),
                    contentAlignment = Alignment.Center
                ) { GlyphIcon(Glyph.Back, Tokens.Ink, size = 21.dp) }
            }

            Column(Modifier.padding(horizontal = 20.dp)) {
                Spacer(Modifier.height(20.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Tag(dish.category, Tokens.TomatoDeep, Tokens.SurfaceDeep)
                    Spacer(Modifier.width(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GlyphIcon(Glyph.Clock, Tokens.InkFaint, size = 13.dp)
                        Spacer(Modifier.width(4.dp))
                        Text("约 ${dish.minutes} 分钟", fontSize = 12.sp, color = Tokens.InkFaint)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(dish.name, style = MaterialTheme.typography.displayMedium, color = Tokens.Ink)
                Spacer(Modifier.height(8.dp))
                Text(
                    dish.desc.ifBlank { "厨神没多写，但这道菜一定有点东西。" },
                    style = MaterialTheme.typography.bodyLarge,
                    color = Tokens.InkSoft,
                    lineHeight = 24.sp
                )
                Spacer(Modifier.height(20.dp))
                SoftDivider()
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("单价", fontSize = 11.5.sp, color = Tokens.InkFaint)
                        Spacer(Modifier.height(2.dp))
                        Money(dish.price, Tokens.Tomato, 26)
                    }
                    Stepper(qty, { qty = (qty - 1).coerceAtLeast(1) }, { qty = (qty + 1).coerceAtMost(20) })
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    "加进购物车后，可以给这道菜单独写要求，比如「不要葱」。",
                    fontSize = 12.sp,
                    color = Tokens.InkFaint
                )
            }
        }

        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color(0xF2FFF8F1))
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.padding(end = 14.dp)) {
                Text("合计", fontSize = 11.5.sp, color = Tokens.InkFaint)
                Money(dish.price * qty, Tokens.Ink, 22)
            }
            PrimaryButton(
                text = "加入购物车 ¥${fmtMoney(dish.price * qty)}",
                modifier = Modifier.weight(1f),
                enabled = dish.available,
                onClick = {
                    vm.addToCart(dish.id, qty)
                    vm.pop()
                }
            )
        }
    }
}

@Composable
fun CartScreen(vm: AppViewModel) {
    var note by remember { mutableStateOf("") }
    var openNote by remember { mutableStateOf<String?>(null) }
    val lines = vm.cartLines

    Column(Modifier.fillMaxSize().background(Tokens.Cream)) {
        AppTopBar(title = "确认这顿", onBack = { vm.pop() }, subtitle = "${vm.cartCount} 份菜")

        if (lines.isEmpty()) {
            EmptyState(title = "还没挑菜", desc = "回菜单看看，总有一道想吃的。")
        } else {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
                SoftCard(Modifier.fillMaxWidth(), padding = 14.dp) {
                    lines.forEachIndexed { idx, line ->
                        val custom = line.dish.id.startsWith("custom-")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(Tokens.SurfaceWarm)) {
                                PhotoOrArt(line.dish.photo, line.dish.art, Modifier.fillMaxSize())
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        line.dish.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = Tokens.Ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (custom) {
                                        Spacer(Modifier.width(5.dp))
                                        Tag("自定义", Tokens.Caramel, Color(0xFFFFF1DE))
                                    }
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    "¥${fmtMoney(line.dish.price)}" + if (custom) " · 你报的价" else "",
                                    fontSize = 12.5.sp,
                                    color = Tokens.InkFaint
                                )
                            }
                            Stepper(
                                line.qty,
                                { vm.addToCart(line.dish.id, -1) },
                                { vm.addToCart(line.dish.id, 1) },
                                compact = true
                            )
                        }

                        // 这一份菜的单独备注
                        Row(
                            Modifier
                                .padding(start = 68.dp, top = 6.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { openNote = if (openNote == line.dish.id) null else line.dish.id },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GlyphIcon(
                                Glyph.Pencil,
                                if (line.note.isBlank()) Tokens.InkFaint else Tokens.Caramel,
                                size = 12.dp,
                                stroke = 2.dp
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                if (line.note.isBlank()) "给这道菜加备注" else "备注：${line.note}",
                                fontSize = 11.5.sp,
                                color = if (line.note.isBlank()) Tokens.InkFaint else Tokens.Caramel,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (openNote == line.dish.id) {
                            Spacer(Modifier.height(7.dp))
                            AppField(
                                value = line.note,
                                onValueChange = { vm.setLineNote(line.dish.id, it) },
                                placeholder = "少辣 / 不要葱 / 煎老一点",
                                modifier = Modifier.fillMaxWidth(),
                                textSize = 14
                            )
                        }

                        if (idx != lines.lastIndex) {
                            Spacer(Modifier.height(12.dp))
                            SoftDivider()
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                FieldLabel("给厨神带句话")
                AppField(
                    note,
                    { note = it.take(50) },
                    "整单的要求，比如「七点前送到」",
                    Modifier.fillMaxWidth(),
                    singleLine = false,
                    textSize = 14
                )

                Spacer(Modifier.height(16.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Tokens.SurfaceWarm).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlyphIcon(Glyph.Bell, Tokens.Tomato, size = 16.dp)
                    Spacer(Modifier.width(9.dp))
                    Text(
                        "下单后厨神会收到提示音，接单了你这也会响。",
                        fontSize = 12.sp,
                        color = Tokens.InkSoft
                    )
                }
                Spacer(Modifier.height(24.dp))
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Color(0xF2FFF8F1))
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.padding(end = 14.dp)) {
                    Text("合计", fontSize = 11.5.sp, color = Tokens.InkFaint)
                    Money(vm.cartTotal, Tokens.Ink, 22)
                }
                PrimaryButton(
                    text = "下单，叫他开火",
                    modifier = Modifier.weight(1f),
                    onClick = { vm.placeOrder(note) }
                )
            }
        }
    }
}

@Composable
fun TrackScreen(vm: AppViewModel) {
    val active = vm.orders.filter { it.status == OrderStatus.PENDING || it.status == OrderStatus.ACCEPTED }
    val history = vm.orders.filter { it.status == OrderStatus.DONE || it.status == OrderStatus.REJECTED }

    LazyColumn(
        Modifier.fillMaxSize().background(Tokens.Cream),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 18.dp, end = 18.dp, top = 8.dp, bottom = 24.dp
        )
    ) {
        item {
            AppTopBar(title = "我的订单", right = {
                Text("${vm.orders.size} 单", style = MaterialTheme.typography.bodySmall, color = Tokens.InkFaint)
            })
        }

        if (vm.orders.isEmpty()) {
            item {
                EmptyState(
                    title = "还没点过菜",
                    desc = "今天想吃点什么？厨神已经挂好菜单了。",
                    action = {
                        PrimaryButton("去看看菜单", modifier = Modifier.width(190.dp)) { vm.root(Route.Menu) }
                    }
                )
            }
        }

        if (active.isNotEmpty()) {
            item {
                Spacer(Modifier.height(14.dp))
                SectionTitle("正在处理")
                Spacer(Modifier.height(12.dp))
            }
            items(active.size) { i ->
                ActiveOrderCard(active[i])
                // 厨神正在做菜：给个入口看实时过程
                val cs = vm.cookStates[active[i].id]
                if (cs != null && !cs.done) {
                    Spacer(Modifier.height(8.dp))
                    CookWatchEntry(vm, active[i].id, cs.stage, cs.combo)
                }
                Spacer(Modifier.height(12.dp))
            }
        }

        if (history.isNotEmpty()) {
            item {
                Spacer(Modifier.height(18.dp))
                SectionTitle("过去的")
                Spacer(Modifier.height(12.dp))
            }
            items(history.size) { i ->
                HistoryOrderCard(history[i], vm)
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun CookWatchEntry(vm: AppViewModel, orderId: String, stage: String, combo: Int) {
    val label = when (stage) {
        "PREP" -> "正在洗切配"
        "ADD" -> "正在下料"
        "HEAT" -> "正在控火"
        else -> "正在装盘"
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Tokens.RCard))
            .background(Color(0xFFFFF9EC))
            .border(1.dp, Color(0xFFF3E4C8), RoundedCornerShape(Tokens.RCard))
            .clickable { vm.push(Route.CookGame(orderId)) }
            .padding(horizontal = 15.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(32.dp).clip(CircleShape).background(Color(0xFFFDEFD8)),
            contentAlignment = Alignment.Center
        ) { GlyphIcon(Glyph.Fire, Tokens.Caramel, size = 17.dp) }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text("厨神在灶台前", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = Tokens.Ink)
            Text(
                "$label" + if (combo > 0) " · 连击 x$combo" else "",
                style = MaterialTheme.typography.bodySmall,
                color = Tokens.Caramel
            )
        }
        Text("看过程", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = Tokens.Tomato)
    }
}

@Composable
private fun ActiveOrderCard(order: Order) {
    val accepted = order.status == OrderStatus.ACCEPTED
    SoftCard(Modifier.fillMaxWidth(), padding = 17.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(CircleShape)
                    .background(if (accepted) Tokens.GreenSoft else Color(0xFFFFF1E4)),
                contentAlignment = Alignment.Center
            ) {
                GlyphIcon(if (accepted) Glyph.Pot else Glyph.Clock, if (accepted) Tokens.Green else Tokens.Tomato, size = 21.dp)
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (accepted) "厨神接单了，正在做" else "已下单，等厨神确认",
                    style = MaterialTheme.typography.titleMedium,
                    color = Tokens.Ink
                )
                Text(timeAgo(order.createdAt) + "下的单", style = MaterialTheme.typography.bodySmall, color = Tokens.InkFaint)
            }
        }

        Spacer(Modifier.height(15.dp))
        // 时间线
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            StepDot("已下单", true, true, Modifier.weight(1f))
            StepDot("厨神接单", accepted, accepted, Modifier.weight(1f))
            StepDot("出餐", false, false, Modifier.weight(1f))
        }

        Spacer(Modifier.height(15.dp))
        SoftDivider()
        Spacer(Modifier.height(12.dp))

        order.items.forEach { item ->
            Row {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${item.name} × ${item.qty}", fontSize = 13.5.sp, color = Tokens.InkSoft)
                        if (item.custom) {
                            Spacer(Modifier.width(5.dp))
                            Tag("自定义", Tokens.Caramel, Color(0xFFFFF1DE))
                        }
                    }
                    if (item.note.isNotBlank()) {
                        Text("备注：${item.note}", fontSize = 11.5.sp, color = Tokens.Caramel)
                    }
                }
                Text("¥${fmtMoney(item.price * item.qty)}", fontSize = 13.5.sp, color = Tokens.Ink)
            }
            Spacer(Modifier.height(5.dp))
        }
        if (order.note.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text("整单备注：${order.note}", fontSize = 12.sp, color = Tokens.InkFaint)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("合计", fontSize = 12.sp, color = Tokens.InkFaint)
            Spacer(Modifier.width(6.dp))
            Money(order.total, Tokens.Ink, 18)
        }
    }
}

@Composable
private fun StepDot(label: String, done: Boolean, active: Boolean, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(if (active) 14.dp else 10.dp).clip(CircleShape)
                .background(if (done) Tokens.Tomato else Color(0xFFE4D6C9))
        )
        Spacer(Modifier.height(6.dp))
        Text(label, fontSize = 11.sp, color = if (done) Tokens.Ink else Tokens.InkFaint, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun HistoryOrderCard(order: Order, vm: AppViewModel) {
    val rejected = order.status == OrderStatus.REJECTED
    SoftCard(Modifier.fillMaxWidth(), padding = 15.dp, elevation = 0.dp, color = Color.White, borderColor = Tokens.Line) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    order.items.joinToString("、") { it.name }.take(30),
                    style = MaterialTheme.typography.titleSmall,
                    color = Tokens.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text("${clock(order.createdAt)} · ¥${fmtMoney(order.total)}", style = MaterialTheme.typography.bodySmall, color = Tokens.InkFaint)
            }
            if (rejected) Tag("被拒绝", Tokens.Red, Tokens.RedSoft) else Tag("已完成", Tokens.Green, Tokens.GreenSoft)
        }
        if (rejected && !order.rejectReason.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Tokens.RedSoft).padding(10.dp)
            ) {
                Text("厨神说：${order.rejectReason}", fontSize = 12.5.sp, color = Tokens.Red)
            }
        }

        if (!rejected) {
            if (order.reviewed) {
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFFFFF9EC)).padding(11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StarRow(order.stars, size = 14.dp, emptyTone = Color(0xFFE7D9CC))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        order.reviewText.ifBlank { "只打了分，没写评语" },
                        fontSize = 12.sp,
                        color = Color(0xFF7A5B12),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("这顿吃得怎么样？", fontSize = 12.5.sp, color = Tokens.InkFaint)
                    Spacer(Modifier.weight(1f))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(11.dp))
                            .background(Tokens.SurfaceWarm)
                            .clickable { vm.pendingReview = order.id }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GlyphIcon(Glyph.Star, Tokens.Amber, size = 13.dp, stroke = 2.dp)
                            Spacer(Modifier.width(4.dp))
                            Text("去评价", color = Tokens.TomatoDeep, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

/** 吃货提一道菜单上没有的菜 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomDishSheet(vm: AppViewModel, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val p = price.toDoubleOrNull() ?: 0.0
    val canAdd = name.isNotBlank() && p > 0

    BottomPanel(onDismiss = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text("点一道菜单外的菜", style = MaterialTheme.typography.headlineSmall, color = Tokens.Ink)
            Spacer(Modifier.height(4.dp))
            Text(
                "写清想吃什么、愿意出多少。厨神接了单就会照做，做不了可以拒绝。",
                style = MaterialTheme.typography.bodySmall,
                color = Tokens.InkFaint,
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(18.dp))

            FieldLabel("想吃什么")
            AppField(name, { name = it.take(16) }, "比如：番茄炒蛋", Modifier.fillMaxWidth())

            Spacer(Modifier.height(14.dp))
            FieldLabel("你愿意出多少")
            AppField(
                value = price,
                onValueChange = { v -> price = v.filter { it.isDigit() || it == '.' }.take(6) },
                placeholder = "20",
                modifier = Modifier.fillMaxWidth(),
                keyboard = KeyboardType.Decimal,
                textSize = 18,
                trailing = { Text("元", color = Tokens.InkFaint, fontSize = 14.sp) }
            )

            Spacer(Modifier.height(14.dp))
            FieldLabel("有什么要求")
            AppField(
                note,
                { note = it.take(30) },
                "两个人的量 / 不要香菜 / 少放盐",
                Modifier.fillMaxWidth(),
                singleLine = false,
                textSize = 14
            )

            Spacer(Modifier.height(20.dp))
            PrimaryButton(
                text = if (p > 0) "加进购物车 ¥${fmtMoney(p)}" else "加进购物车",
                modifier = Modifier.fillMaxWidth(),
                enabled = canAdd,
                onClick = {
                    vm.addCustomDish(name, p, note)
                    onDismiss()
                }
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "自定义菜不占菜单，下一次想点还得再说一次。",
                fontSize = 11.5.sp,
                color = Tokens.InkFaint,
                modifier = Modifier.fillMaxWidth(),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}

/** 订单评价弹层：打星 + 一句话 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewSheet(vm: AppViewModel) {
    val orderId = vm.pendingReview ?: return
    val order = vm.orders.firstOrNull { it.id == orderId } ?: return
    var stars by remember(orderId) { mutableIntStateOf(0) }
    var text by remember(orderId) { mutableStateOf("") }

    val quick = if (stars >= 4) {
        listOf("很好吃", "分量足", "下次还点", "汤都想喝完")
    } else {
        listOf("有点咸", "凉了", "分量偏少", "等太久")
    }

    BottomPanel(onDismiss = { vm.pendingReview = null }) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 26.dp)) {
            Text("给这顿打个分", style = MaterialTheme.typography.headlineSmall, color = Tokens.Ink)
            Spacer(Modifier.height(4.dp))
            Text(
                order.items.joinToString("、") { it.name }.take(24) + " · ¥" + fmtMoney(order.total),
                style = MaterialTheme.typography.bodySmall,
                color = Tokens.InkFaint
            )

            Spacer(Modifier.height(14.dp))
            StarRow(stars, size = 34.dp, onPick = { stars = it })
            Spacer(Modifier.height(2.dp))
            Text(
                when {
                    stars == 0 -> "点星星打分"
                    stars <= 2 -> "不太满意，说两句让厨神知道"
                    stars == 3 -> "还行，还有进步空间"
                    stars == 4 -> "不错，愿意再点"
                    else -> "很满意，厨神会记住这单"
                },
                fontSize = 12.5.sp,
                color = if (stars == 0) Tokens.InkFaint else Tokens.Caramel
            )

            if (stars > 0) {
                Spacer(Modifier.height(14.dp))
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    quick.forEach { q ->
                        PillChip(
                            text = q,
                            selected = text.contains(q),
                            tone = Tokens.Caramel
                        ) {
                            text = if (text.contains(q)) {
                                // 取消选中：连同前面那个顿号一起收掉，别留下「，好吃」
                                text.replace(q, "").replace("，，", "，").trim().trimStart('，').trim()
                            } else if (text.isBlank()) {
                                q
                            } else {
                                ("$text，" + q).take(60)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            AppField(
                text,
                { text = it.take(60) },
                "再说两句（可选）",
                Modifier.fillMaxWidth(),
                singleLine = false,
                textSize = 14
            )

            Spacer(Modifier.height(20.dp))
            PrimaryButton(
                text = "提交评价",
                modifier = Modifier.fillMaxWidth(),
                enabled = stars > 0,
                onClick = {
                    vm.reviewOrder(orderId, stars, text)
                    vm.pendingReview = null
                }
            )
        }
    }
}
