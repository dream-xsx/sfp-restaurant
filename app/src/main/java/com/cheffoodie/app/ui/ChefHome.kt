package com.cheffoodie.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cheffoodie.app.AppViewModel
import com.cheffoodie.app.Route
import com.cheffoodie.app.data.Order
import com.cheffoodie.app.data.OrderStatus

@Composable
fun ChefHomeScreen(vm: AppViewModel) {
    val pending = vm.orders.filter { it.status == OrderStatus.PENDING }
    val today = vm.orders.filter { isToday(it.createdAt) }
    val income = today.filter { it.status == OrderStatus.ACCEPTED || it.status == OrderStatus.DONE }.sumOf { it.total }
    val reviews = vm.orders.filter { it.reviewed }
    val avgStars = if (reviews.isEmpty()) 0.0 else reviews.sumOf { it.stars }.toDouble() / reviews.size
    val clipboard = LocalClipboardManager.current

    LazyColumn(
        Modifier.fillMaxSize().background(Tokens.Cream),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 24.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${greeting()}，${vm.kitchen.chefName}",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Tokens.Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${vm.kitchen.chefName.ifBlank { "自家" }}的厨房 · ${if (vm.kitchen.isOpen) "灶台热着" else "今天歇了"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Tokens.InkFaint
                    )
                }
                OpenSwitch(vm.kitchen.isOpen) { vm.setOpen(!vm.kitchen.isOpen) }
            }
        }

        item { Spacer(Modifier.height(18.dp)) }

        item { IncomeCard(income, today.size, pending.size) }

        if (reviews.isNotEmpty()) {
            item {
                Spacer(Modifier.height(12.dp))
                SoftCard(
                    Modifier.fillMaxWidth(),
                    padding = 14.dp,
                    elevation = 0.dp,
                    color = Color.White,
                    borderColor = Tokens.Line,
                    onClick = { vm.root(Route.ChefOrders) }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StarRow(avgStars.toInt(), size = 15.dp, emptyTone = Color(0xFFE7D9CC))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            String.format("%.1f", avgStars),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Tokens.Ink
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("${reviews.size} 条评价", style = MaterialTheme.typography.bodySmall, color = Tokens.InkFaint)
                        Spacer(Modifier.weight(1f))
                        GlyphIcon(Glyph.Chevron, Tokens.InkFaint, size = 16.dp)
                    }
                    val latest = reviews.firstOrNull { it.reviewText.isNotBlank() }
                    if (latest != null) {
                        Spacer(Modifier.height(7.dp))
                        Text(
                            "「${latest.reviewText}」— ${latest.fromName}",
                            fontSize = 12.5.sp,
                            color = Tokens.InkSoft,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }

        item {
            PantryEntryCard(vm)
            Spacer(Modifier.height(9.dp))
            ChatEntryCard(vm)
        }

        item { Spacer(Modifier.height(22.dp)) }

        item {
            SectionTitle("等着你掌勺", trailing = {
                Row(
                    Modifier.clip(RoundedCornerShape(8.dp)).clickable { vm.root(Route.ChefOrders) }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("全部订单", color = Tokens.Tomato, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    GlyphIcon(Glyph.Chevron, Tokens.Tomato, size = 14.dp, stroke = 2.2.dp)
                }
            })
        }

        item { Spacer(Modifier.height(12.dp)) }

        if (pending.isEmpty()) {
            item {
                SoftCard(Modifier.fillMaxWidth(), elevation = 0.dp, color = Color.White, borderColor = Tokens.Line) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(44.dp).clip(CircleShape).background(Tokens.GreenSoft),
                            contentAlignment = Alignment.Center
                        ) { GlyphIcon(Glyph.Check, Tokens.Green, size = 22.dp, stroke = 2.2.dp) }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("暂时没有新订单", style = MaterialTheme.typography.titleSmall, color = Tokens.Ink)
                            Text(
                                if (vm.kitchen.isOpen) "菜单挂出去了，等着他挑。" else "把营业开关打开，他才能下单。",
                                style = MaterialTheme.typography.bodySmall,
                                color = Tokens.InkFaint
                            )
                        }
                    }
                }
            }
        } else {
            items(pending.take(3).size) { i ->
                val o = pending[i]
                PendingOrderCard(vm, o)
                Spacer(Modifier.height(12.dp))
            }
        }

        item { Spacer(Modifier.height(10.dp)) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                QuickTile(
                    title = "我的菜单",
                    value = "${vm.dishes.size} 道",
                    sub = "改价 / 上下架",
                    glyph = Glyph.List,
                    modifier = Modifier.weight(1f)
                ) { vm.root(Route.DishList) }
                QuickTile(
                    title = "今日订单",
                    value = "${today.size} 单",
                    sub = if (pending.isEmpty()) "都处理完了" else "${pending.size} 单待接",
                    glyph = Glyph.Bell,
                    modifier = Modifier.weight(1f),
                    highlight = pending.isNotEmpty()
                ) { vm.root(Route.ChefOrders) }
            }
        }

        item { Spacer(Modifier.height(18.dp)) }

        if (vm.dishes.isNotEmpty()) {
            item {
                SectionTitle("菜单速览", trailing = {
                    Row(
                        Modifier.clip(RoundedCornerShape(8.dp)).clickable { vm.root(Route.DishList) }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("管理", color = Tokens.Tomato, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        GlyphIcon(Glyph.Chevron, Tokens.Tomato, size = 14.dp, stroke = 2.2.dp)
                    }
                })
            }
            item {
                Spacer(Modifier.height(12.dp))
                androidx.compose.foundation.lazy.LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(11.dp)
                ) {
                    items(vm.dishes.size) { i ->
                        val d = vm.dishes[i]
                        Column(
                            Modifier
                                .width(128.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color.White)
                                .clickable { vm.push(Route.DishEdit(d.id)) }
                                .padding(9.dp)
                        ) {
                            Box(
                                Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(13.dp))
                                    .background(Tokens.SurfaceWarm)
                            ) { PhotoOrArt(d.photo, d.art, Modifier.fillMaxSize()) }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                d.name,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (d.available) Tokens.Ink else Tokens.InkFaint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(3.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("¥${fmtMoney(d.price)}", fontSize = 13.5.sp, color = Tokens.Tomato, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.weight(1f))
                                if (!d.available) Text("下架", fontSize = 10.sp, color = Tokens.InkFaint)
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(18.dp)) }

        item {
            // 口令就是门牌：不再有单独的邀请码，告诉他这一句就够
            var showPass by remember { mutableStateOf(false) }
            val p = vm.pass
            SoftCard(Modifier.fillMaxWidth(), color = Color(0xFFFFF3E7), elevation = 0.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("把这句口令告诉他", style = MaterialTheme.typography.bodySmall, color = Tokens.InkSoft)
                        Spacer(Modifier.height(5.dp))
                        if (p.isBlank()) {
                            Text(
                                "本机没记住口令",
                                color = Tokens.InkFaint,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            )
                        } else {
                            Text(
                                if (showPass) p else "•".repeat(p.length.coerceAtMost(10)),
                                color = Tokens.TomatoDeep,
                                fontSize = if (showPass) 20.sp else 22.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = if (showPass) 0.5.sp else 4.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "同一句话既开门，也是聊天备份的密码",
                            fontSize = 11.sp,
                            color = Tokens.InkFaint
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        if (p.isNotBlank()) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White)
                                    .border(1.dp, Tokens.Line, RoundedCornerShape(12.dp))
                                    .clickable { showPass = !showPass }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    if (showPass) "藏起来" else "看一眼",
                                    color = Tokens.InkSoft,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Tokens.Tomato)
                                    .clickable { clipboard.setText(AnnotatedString(p)) }
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text("复制", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun OpenSwitch(open: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(Tokens.RPill))
            .background(if (open) Tokens.GreenSoft else Tokens.SurfaceWarm)
            .border(1.dp, if (open) Tokens.Green.copy(alpha = 0.25f) else Tokens.Line, RoundedCornerShape(Tokens.RPill))
            .clickable(onClick = onToggle)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Dot(if (open) Tokens.Green else Tokens.InkFaint, size = 7.dp)
        Spacer(Modifier.width(6.dp))
        Text(
            if (open) "营业中" else "休息中",
            color = if (open) Tokens.Green else Tokens.InkSoft,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun IncomeCard(income: Double, orderCount: Int, pendingCount: Int) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(158.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(Tokens.Tomato, Color(0xFFED7A3C), Tokens.Caramel)))
    ) {
        Box(
            Modifier
                .size(210.dp)
                .offset(x = 218.dp, y = 40.dp)
                .clip(CircleShape)
                .background(Color(0x1FFFFFFF))
        )
        Box(
            Modifier
                .size(120.dp)
                .offset(x = 268.dp, y = 118.dp)
                .clip(CircleShape)
                .background(Color(0x14FFFFFF))
        )
        Column(Modifier.fillMaxSize().padding(20.dp)) {
            Text("今日流水", color = Color(0xCCFFFFFF), fontSize = 12.5.sp, letterSpacing = 0.6.sp)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text("¥", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 5.dp))
                Text(
                    fmtMoney(income),
                    color = Color.White,
                    fontSize = 42.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-1).sp
                )
            }
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                HeroStat("${orderCount}", "单子")
                Spacer(Modifier.width(10.dp))
                Box(Modifier.width(1.dp).height(20.dp).background(Color(0x33FFFFFF)))
                Spacer(Modifier.width(10.dp))
                HeroStat("${pendingCount}", "待接单", highlight = pendingCount > 0)
            }
        }
    }
}

@Composable
private fun HeroStat(value: String, label: String, highlight: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(value, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(4.dp))
        Text(label, color = if (highlight) Color(0xFFFFE7C2) else Color(0xB3FFFFFF), fontSize = 12.sp)
    }
}

@Composable
fun PendingOrderCard(vm: AppViewModel, order: Order) {
    SoftCard(Modifier.fillMaxWidth(), padding = 15.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(30.dp).clip(CircleShape).background(Tokens.SurfaceWarm), contentAlignment = Alignment.Center) {
                Text(order.fromName.take(1), color = Tokens.TomatoDeep, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Text(order.fromName, style = MaterialTheme.typography.titleSmall, color = Tokens.Ink)
                Text(timeAgo(order.createdAt), style = MaterialTheme.typography.bodySmall, color = Tokens.InkFaint)
            }
            Tag("待接单", Tokens.Tomato, Tokens.RedSoft)
        }
        Spacer(Modifier.height(12.dp))
        order.items.forEach { item ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(item.name, fontSize = 13.5.sp, color = Tokens.InkSoft)
                    if (item.custom) {
                        Spacer(Modifier.width(5.dp))
                        Tag("自定义", Tokens.Caramel, Color(0xFFFFF1DE))
                    }
                }
                Text("×${item.qty}", fontSize = 13.5.sp, color = Tokens.InkSoft, fontWeight = FontWeight.Medium)
            }
            if (item.note.isNotBlank()) {
                Text("这道菜：${item.note}", fontSize = 11.5.sp, color = Tokens.Caramel)
            }
            Spacer(Modifier.height(3.dp))
        }
        if (order.note.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xFFFFF6E2))
                    .padding(horizontal = 10.dp, vertical = 7.dp)
            ) {
                Text("备注：${order.note}", fontSize = 12.5.sp, color = Color(0xFF7A5B12))
            }
        }
        Spacer(Modifier.height(13.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Money(order.total, Tokens.Ink, 19)
            Spacer(Modifier.weight(1f))
            RejectButton { vm.pendingReject = order.id }
            Spacer(Modifier.width(9.dp))
            Box(
                Modifier
                    .height(40.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(Tokens.Tomato)
                    .clickable { vm.acceptOrder(order.id) }
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("接单", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun RejectButton(onClick: () -> Unit) {
    Box(
        Modifier
            .height(40.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(Color.White)
            .border(1.dp, Tokens.Line, RoundedCornerShape(13.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text("拒绝", color = Tokens.InkSoft, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun QuickTile(
    title: String,
    value: String,
    sub: String,
    glyph: Glyph,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
    onClick: () -> Unit
) {
    SoftCard(modifier, padding = 15.dp, onClick = onClick, elevation = 8.dp) {
        Box(
            Modifier.size(34.dp).clip(CircleShape)
                .background(if (highlight) Tokens.RedSoft else Tokens.SurfaceWarm),
            contentAlignment = Alignment.Center
        ) {
            GlyphIcon(glyph, if (highlight) Tokens.Tomato else Tokens.InkSoft, size = 18.dp)
        }
        Spacer(Modifier.height(11.dp))
        Text(value, style = MaterialTheme.typography.headlineSmall, color = Tokens.Ink)
        Text(title, style = MaterialTheme.typography.bodySmall, color = Tokens.InkSoft)
        Spacer(Modifier.height(2.dp))
        Text(sub, style = MaterialTheme.typography.labelSmall, color = Tokens.InkFaint)
    }
}

/** 首页的「打个招呼」入口：有未读就亮起来，顺便把最后一句带出来 */
@Composable
private fun ChatEntryCard(vm: AppViewModel) {
    val unread = vm.unreadChat
    val last = vm.chat.lastOrNull()
    SoftCard(
        Modifier.fillMaxWidth(),
        padding = 14.dp,
        elevation = 0.dp,
        color = Color.White,
        borderColor = Tokens.Line,
        onClick = { vm.openChat() }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(38.dp).clip(CircleShape).background(
                    if (unread > 0) Tokens.RedSoft else Tokens.SurfaceWarm
                ),
                contentAlignment = Alignment.Center
            ) {
                GlyphIcon(
                    Glyph.Bell,
                    if (unread > 0) Tokens.Tomato else Tokens.InkSoft,
                    size = 19.dp,
                    stroke = 1.9.dp
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "打个招呼",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Tokens.Ink
                    )
                    if (unread > 0) {
                        Spacer(Modifier.width(6.dp))
                        Tag("$unread 条新消息", Tokens.Tomato, Tokens.RedSoft)
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    when {
                        last == null -> "还没说过话，问一句今晚想吃什么"
                        last.isStickerImage -> "${last.from.ifBlank { "对方" }}：［表情包］"
                        last.isImage -> "${last.from.ifBlank { "对方" }}：［图片］"
                        else -> "${last.from.ifBlank { "对方" }}：${last.text}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (unread > 0) Tokens.Tomato else Tokens.InkFaint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            GlyphIcon(Glyph.Chevron, Tokens.InkFaint, size = 16.dp)
        }
    }
}

/** 首页那张「今天的食材」入口：一眼看到几样、什么时候更新的、吃货有没有催 */
@Composable
private fun PantryEntryCard(vm: AppViewModel) {
    val pantry = vm.pantry
    val pendingPing = pantry.ping?.let { it.at > pantry.updatedAt } == true
    val low = pantry.items.count { it.stock != com.cheffoodie.app.data.Stock.ENOUGH }

    SoftCard(
        Modifier.fillMaxWidth(),
        padding = 14.dp,
        elevation = 0.dp,
        color = Color.White,
        borderColor = Tokens.Line,
        onClick = { vm.push(Route.Pantry) }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(38.dp).clip(CircleShape).background(
                    if (pendingPing) Color(0xFFFDF3DC) else Tokens.SurfaceWarm
                ),
                contentAlignment = Alignment.Center
            ) {
                GlyphIcon(
                    if (pendingPing) Glyph.Bell else Glyph.List,
                    if (pendingPing) Tokens.Caramel else Tokens.InkSoft,
                    size = 19.dp,
                    stroke = 1.9.dp
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "今天的食材",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Tokens.Ink
                    )
                    if (pendingPing) {
                        Spacer(Modifier.width(6.dp))
                        Tag("该更新了", Tokens.Caramel, Color(0xFFFDF3DC))
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    when {
                        pantry.items.isEmpty() -> "还没填，写一下今天有什么"
                        pendingPing -> "${pantry.ping!!.by.ifBlank { "吃货" }} 在 ${timeAgo(pantry.ping!!.at)} 催过"
                        else -> "${pantry.items.size} 样" +
                            (if (low > 0) " · $low 样该补了" else "") +
                            " · 更新于 ${timeAgo(pantry.updatedAt)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (pendingPing) Tokens.Caramel else Tokens.InkFaint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            GlyphIcon(Glyph.Chevron, Tokens.InkFaint, size = 16.dp)
        }
    }
}
