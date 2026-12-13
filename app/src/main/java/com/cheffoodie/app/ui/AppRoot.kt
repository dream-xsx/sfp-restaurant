package com.cheffoodie.app.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cheffoodie.app.AppViewModel
import com.cheffoodie.app.Route
import com.cheffoodie.app.data.OrderStatus
import com.cheffoodie.app.data.Role

private data class TabSpec(val label: String, val glyph: Glyph, val route: Route)

@Composable
fun AppRoot(vm: AppViewModel) {
    val cur = vm.current
    val isChef = vm.role == Role.CHEF

    // 返回键 / 右滑手势：先关弹层，再按栈退回上一页，只有站在首页根部才真的退出
    val homeRoute = if (isChef) Route.ChefHome else Route.Menu
    val canGoBack = vm.stack.size > 1 ||
        cur != homeRoute ||
        vm.pendingReject != null || vm.pendingReview != null || vm.pendingCustomDish
    BackHandler(enabled = canGoBack) {
        when {
            vm.pendingReject != null -> vm.pendingReject = null
            vm.pendingReview != null -> vm.pendingReview = null
            vm.pendingCustomDish -> vm.pendingCustomDish = false
            vm.stack.size > 1 -> vm.pop()
            else -> vm.root(homeRoute)
        }
    }

    val chefTabs = listOf(
        TabSpec("厨房", Glyph.Pot, Route.ChefHome),
        TabSpec("菜单", Glyph.List, Route.DishList),
        TabSpec("订单", Glyph.Bell, Route.ChefOrders),
        TabSpec("我的", Glyph.User, Route.Me)
    )
    val foodieTabs = listOf(
        TabSpec("菜单", Glyph.Pot, Route.Menu),
        TabSpec("订单", Glyph.Bell, Route.Track),
        TabSpec("我的", Glyph.User, Route.Me)
    )
    val tabs = if (isChef) chefTabs else foodieTabs
    val density = androidx.compose.ui.platform.LocalDensity.current
    val imeBottom = androidx.compose.foundation.layout.WindowInsets.ime.getBottom(density)
    val hidden = setOf(Route.RolePick, Route.Setup, Route.Cart, Route.Pantry, Route.Chat) as Set<Route>
    val isDetail = cur is Route.DishEdit || cur is Route.DishDetail || cur is Route.CookGame ||
        cur == Route.Arcade || cur is Route.Game
    val showTabs = !hidden.contains(cur) && !isDetail && imeBottom == 0

    val badge = if (isChef) vm.orders.count { it.status == OrderStatus.PENDING }
    else vm.orders.count { it.status == OrderStatus.PENDING || it.status == OrderStatus.ACCEPTED }

    Box(Modifier.fillMaxSize().background(Tokens.Cream)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            BannerHost(banner = vm.banner, modifier = Modifier.padding(top = 2.dp))
            Box(Modifier.weight(1f)) {
                Crossfade(targetState = cur, animationSpec = tween(200), label = "nav") { r ->
                    when (r) {
                        Route.RolePick -> RolePickScreen(vm)
                        Route.Setup -> SetupScreen(vm)
                        Route.ChefHome -> ChefHomeScreen(vm)
                        Route.DishList -> DishManageScreen(vm)
                        is Route.DishEdit -> DishEditScreen(vm, r.dishId)
                        Route.ChefOrders -> ChefOrdersScreen(vm)
                        Route.Menu -> MenuScreen(vm)
                        is Route.DishDetail -> DishDetailScreen(vm, r.dishId)
                        is Route.CookGame -> CookGameScreen(vm, r.orderId)
                        Route.Arcade -> ArcadeHubScreen(vm)
                        is Route.Game -> ArcadeGameScreen(vm, r.id)
                        Route.Cart -> CartScreen(vm)
                        Route.Track -> TrackScreen(vm)
                        Route.Pantry -> PantryScreen(vm)
                        Route.Chat -> ChatScreen(vm)
                        Route.Me -> MeScreen(vm)
                    }
                }
            }
            if (showTabs) {
                AppTabBar(
                    tabs = tabs,
                    current = cur,
                    badge = badge,
                    onSelect = { vm.root(it) }
                )
            }
        }

        // 对面在小游戏里喊我：不管在哪一页都要看得见
        val ask = vm.incomingAssist
        if (ask != null) {
            AssistCallCard(
                req = ask,
                onAccept = { vm.answerAssist(true) },
                onDecline = { vm.answerAssist(false) },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        RejectSheet(vm)
        ReviewSheet(vm)
        // 云端回 404：这间厨房真的没了。老实说清楚，别拿本机缓存装作没事
        if (vm.kitchenGone) {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(Tokens.Cream)
                    .padding(horizontal = 32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier
                        .size(74.dp)
                        .clip(CircleShape)
                        .background(Tokens.SurfaceWarm),
                    contentAlignment = Alignment.Center
                ) { GlyphIcon(Glyph.Pot, Tokens.Tomato, size = 32.dp, stroke = 2.dp) }
                Spacer(Modifier.height(16.dp))
                Text(
                    "这间厨房不在了",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = Tokens.Ink
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "云端找不到它，可能已经被清掉了。重新开一间，或者问对方要新的口令。",
                    fontSize = 12.5.sp,
                    color = Tokens.InkFaint,
                    lineHeight = 19.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Spacer(Modifier.height(22.dp))
                PrimaryButton(
                    text = "重新开始",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { vm.forgetGoneKitchen() }
                )
            }
        }

        // 厨房上了锁而本机还没记住口令：先把下面的内容整体盖住（连菜名都不给瞄），再叠口令弹层
        if (vm.needsUnlock && !vm.kitchenGone) {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(Tokens.Cream),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier
                        .size(74.dp)
                        .clip(CircleShape)
                        .background(Tokens.SurfaceWarm),
                    contentAlignment = Alignment.Center
                ) { GlyphIcon(Glyph.Lock, Tokens.Tomato, size = 32.dp, stroke = 2.dp) }
                Spacer(Modifier.height(14.dp))
                Text(
                    "锁着的厨房",
                    fontSize = 13.sp,
                    color = Tokens.InkFaint,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 2.sp
                )
            }
            UnlockSheet(vm)
        }
        if (vm.pendingCustomDish) {
            CustomDishSheet(vm) { vm.pendingCustomDish = false }
        }
    }
}

@Composable
private fun AppTabBar(
    tabs: List<TabSpec>,
    current: Route,
    badge: Int,
    onSelect: (Route) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .shadow(16.dp, RoundedCornerShape(24.dp), ambientColor = Tokens.Shadow, spotColor = Tokens.Shadow)
            .clip(RoundedCornerShape(24.dp))
            .background(Color.White)
            .padding(6.dp)
    ) {
        tabs.forEach { tab ->
            val selected = current == tab.route ||
                (tab.route == Route.DishList && current is Route.DishEdit)
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (selected) Tokens.SurfaceDeep else Color.Transparent)
                    .clickable { onSelect(tab.route) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box {
                        GlyphIcon(
                            tab.glyph,
                            if (selected) Tokens.Tomato else Tokens.InkFaint,
                            size = 21.dp,
                            stroke = if (selected) 2.1.dp else 1.7.dp,
                            filled = selected && tab.glyph == Glyph.Pot
                        )
                        if (tab.glyph == Glyph.Bell && badge > 0) {
                            Box(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = 7.dp, y = (-4).dp)
                                    .size(15.dp)
                                    .clip(CircleShape)
                                    .background(Tokens.Tomato),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    if (badge > 9) "9+" else "$badge",
                                    color = Color.White,
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        tab.label,
                        color = if (selected) Tokens.TomatoDeep else Tokens.InkFaint,
                        fontSize = 10.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                    )
                }
            }
        }
    }
}
