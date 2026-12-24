package com.cheffoodie.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.cheffoodie.app.AppViewModel
import com.cheffoodie.app.data.DiyTemplate
import com.cheffoodie.app.data.FavSticker
import com.cheffoodie.app.data.HotSticker
import com.cheffoodie.app.data.MemeEngine
import com.cheffoodie.app.data.MemeTemplate
import com.cheffoodie.app.data.OnlineHit
import com.cheffoodie.app.data.OnlineStickers
import com.cheffoodie.app.data.StickerHit
import com.cheffoodie.app.data.StickerHub
import com.cheffoodie.app.data.StickerMaker
import com.cheffoodie.app.data.StickerSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 面板里那排小表情：点了插进输入框，和文字一起发出去 */
internal val CHAT_EMOJIS = listOf(
    "😀", "😂", "😅", "😍", "🥲", "😭", "😡", "😴",
    "👍", "👏", "🙏", "🔥", "❤️", "🎉", "🍜", "🥢",
    "🍚", "🌶️", "🍲", "🥟", "🍳", "🍗", "🍰", "☕",
    "🤣", "🥹", "😋", "🤤", "😎", "🤔", "🙈", "💪"
)

/** 热门搜索词：点一下直接搜 */
private val HOT_QUERIES = listOf(
    "无语", "笑死", "摸鱼", "穷", "打工人", "干饭", "收到", "生气", "震惊", "加油",
    "贱贱", "熊猫头", "狗狗", "修勾", "坏笑", "得意", "可爱", "晚安", "可恶", "委屈",
    "好困", "在吗", "谢谢", "疑问", "吃瓜", "拒绝"
)

/** 一页多少张（下滑自动加载下一页） */
private const val PAGE = 36

/** 合成页每页加载多少张模板 */
private const val SYNTH_PAGE = 30

/** 面板默认高度（键盘没出来时）：五列纯图，去掉文字后一屏能露出更多表情 */
private val PANEL_HEIGHT = 380.dp

/** 每行几张表情（纯图无标题，5 列更紧凑） */
private const val GRID_COLS = 5

@Composable
fun StickerPanel(
    vm: AppViewModel,
    mode: String,
    onMode: (String) -> Unit,
    onEmoji: (String) -> Unit,
    onClose: () -> Unit,
    /** 打开面板时聊天输入框里的内容：搜索 / 合成默认直接用它，不用再打一遍 */
    initialQuery: String = "",
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            .background(Tokens.Surface)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 10.dp, end = 6.dp, top = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StickerTab("表情", mode == "emoji", Tokens.Tomato) { onMode("emoji") }
            StickerTab("表情包", mode != "emoji", Tokens.Green) { onMode("sticker") }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.size(34.dp).clip(CircleShape).clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) { GlyphIcon(Glyph.Close, Tokens.InkFaint, size = 13.dp) }
        }
        if (mode == "emoji") EmojiPane(onEmoji) else StickerSearchPane(vm, onClose, initialQuery)
    }
}

@Composable
private fun StickerTab(label: String, active: Boolean, tone: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .padding(end = 4.dp)
            .clip(RoundedCornerShape(Tokens.RPill))
            .background(if (active) tone.copy(alpha = 0.13f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            label,
            fontSize = 12.5.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            color = if (active) tone else Tokens.InkFaint
        )
    }
}

// ---------- 表情（emoji）----------

@Composable
private fun EmojiPane(onEmoji: (String) -> Unit) {
    Column(Modifier.fillMaxSize().padding(start = 10.dp, end = 10.dp, top = 6.dp)) {
        Text("点一下插到输入框，和文字一起发", fontSize = 10.5.sp, color = Tokens.InkFaint, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
        LazyVerticalGrid(
            columns = GridCells.Fixed(8),
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            items(CHAT_EMOJIS.size) { i ->
                val e = CHAT_EMOJIS[i]
                Box(
                    Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).clickable { onEmoji(e) },
                    contentAlignment = Alignment.Center
                ) { Text(e, fontSize = 22.sp) }
            }
        }
    }
}

// ---------- 表情搜索：全部表情 / 合成表情 ----------

@Composable
private fun StickerSearchPane(vm: AppViewModel, onClose: () -> Unit, initialQuery: String = "") {
    val ctx = LocalContext.current
    val hub = remember { StickerHub.get(ctx) }
    val focus = LocalFocusManager.current
    // 默认用聊天框里已经打的字：打开面板就能直接搜 / 直接合成
    var query by remember {
        mutableStateOf(initialQuery.replace("\n", " ").trim().take(40))
    }
    var tab by remember { mutableStateOf(0) } // 0 = 全部表情（热门库），1 = 合成表情（DIY），2 = 收藏夹
    val gallerySave = rememberGallerySaver { ok -> vm.notifySaved(ok) }

    // 启动时后台把 2000 张的索引读出来，第一次输入不卡
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { runCatching { hub.hot.size } } }

    Column(Modifier.fillMaxSize()) {
        // 搜索框
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                Modifier.weight(1f).height(38.dp)
                    .clip(RoundedCornerShape(Tokens.RPill))
                    .background(Tokens.SurfaceWarm)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlyphIcon(Glyph.Search, Tokens.InkFaint, size = 14.dp)
                Spacer(Modifier.width(6.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text("搜表情 / 在线搜 · 或输入一句话合成，如：贱贱、熊猫头", fontSize = 12.sp, color = Tokens.InkFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it.replace("\n", "").take(40) },
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 12.5.sp, color = Tokens.Ink, fontWeight = FontWeight.Medium),
                        cursorBrush = SolidColor(Tokens.Tomato),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (query.isNotEmpty()) {
                    Box(
                        Modifier.size(24.dp).clip(CircleShape).clickable { query = "" },
                        contentAlignment = Alignment.Center
                    ) { GlyphIcon(Glyph.Close, Tokens.InkFaint, size = 10.dp) }
                }
            }
        }

        // 微信式二级页签
        Row(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 2.dp), horizontalArrangement = Arrangement.Center) {
            SubTab("全部表情", tab == 0) { tab = 0 }
            Spacer(Modifier.width(24.dp))
            SubTab("合成表情", tab == 1) { tab = 1 }
            Spacer(Modifier.width(24.dp))
            SubTab(if (vm.favoriteStickers.isEmpty()) "收藏" else "收藏 ${vm.favoriteStickers.size}", tab == 2) { tab = 2 }
        }

        // 没输入时给热搜词，点了直接填进搜索框（只在「全部表情」页签显示，收藏/合成页签不需要）
        if (query.isBlank() && tab == 0) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(bottom = 4.dp)
            ) {
                items(HOT_QUERIES.size) { i ->
                    val kw = HOT_QUERIES[i]
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(Tokens.RPill))
                            .background(Tokens.SurfaceWarm)
                            .border(1.dp, Tokens.Line, RoundedCornerShape(Tokens.RPill))
                            .clickable { query = kw }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(kw, fontSize = 11.sp, color = Tokens.InkSoft)
                    }
                }
            }
        }

        if (tab == 0) {
            RealResults(vm = vm, hub = hub, query = query, gallerySave = gallerySave, onSynthesize = { tab = 1 })
        } else if (tab == 1) {
            SynthResults(vm = vm, rawText = query, gallerySave = gallerySave, onClose = onClose)
        } else {
            FavResults(vm = vm, gallerySave = gallerySave, onGoTab = { tab = it })
        }
    }
}

@Composable
private fun SubTab(label: String, active: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(onClick = onClick)) {
        Text(
            label,
            fontSize = 13.5.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            color = if (active) Tokens.Ink else Tokens.InkFaint,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
        Box(
            Modifier
                .width(if (active) 46.dp else 0.dp)
                .height(2.5.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Tokens.Ink)
        )
    }
}

/** 「全部表情」：热门库 / 搜索结果，下滑自动加载更多 */
@Composable
private fun RealResults(
    vm: AppViewModel,
    hub: StickerHub,
    query: String,
    gallerySave: (ByteArray, String, String) -> Unit,
    onSynthesize: () -> Unit
) {
    val ctx = LocalContext.current
    val searching = query.isNotBlank()
    var onlineMode by remember(query) { mutableStateOf(false) }
    var showHidden by remember { mutableStateOf(false) }

    // 联网搜在线表情库（独立视图，可随时返回本地结果）
    if (searching && onlineMode) {
        OnlineSearchPane(vm = vm, query = query, gallerySave = gallerySave, onBack = { onlineMode = false })
        return
    }

    if (!searching) {
        var all by remember { mutableStateOf<List<HotSticker>>(emptyList()) }
        LaunchedEffect(Unit) {
            if (all.isEmpty()) all = withContext(Dispatchers.IO) { hub.hot }
        }
        if (all.isEmpty()) {
            LoadingBox("正在整理表情库…")
            return
        }
        // 用户隐藏过的单张 / 整类不再出现
        val list = all.filter { !vm.isStickerHidden(it) }
        val total = list.size
        val hiddenN = vm.hiddenStickerIds.size
        val hiddenC = vm.hiddenStickerCats.size
        var page by remember { mutableStateOf(1) }
        val shown = minOf(total, page * PAGE)
        val gridState = rememberLazyGridState()
        // 隐藏状态变化时回到顶部：保证「已隐藏」入口条立即可见（否则 Lazy 会锚定原首项把它顶到屏幕外）
        LaunchedEffect(hiddenN, hiddenC) {
            if (hiddenN > 0 || hiddenC > 0) gridState.scrollToItem(0)
        }
        val nearBottom by remember {
            derivedStateOf {
                val info = gridState.layoutInfo
                val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                info.totalItemsCount > 0 && last >= info.totalItemsCount - 8
            }
        }
        LaunchedEffect(nearBottom, page, total) {
            if (nearBottom && shown < total) page++
        }
        // 最近用过：发完一张要刷新这里；被隐藏的也不显示
        val recent = vm.recentStickers.mapNotNull { hub.byId(it) }.filter { !vm.isStickerHidden(it) }
        LazyVerticalGrid(
            columns = GridCells.Fixed(GRID_COLS),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 2.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (hiddenN > 0 || hiddenC > 0) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "hidden-entry") {
                    HiddenEntryBar(hiddenN, hiddenC) { showHidden = true }
                }
            }
            if (recent.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "recent") { RecentStrip(vm, recent) }
            }
            item(span = { GridItemSpan(maxLineSpan) }, key = "hot-header") {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                    GlyphIcon(Glyph.Fire, Tokens.Tomato, size = 13.dp)
                    Spacer(Modifier.width(4.dp))
                    Text("网络热门表情包", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Tokens.Ink)
                    Spacer(Modifier.width(6.dp))
                    Text("$total 张 · 点图发 · 长按收藏 / 隐藏", fontSize = 10.sp, color = Tokens.InkFaint, maxLines = 1)
                }
            }
            items(shown, key = { list[it].id }) { i ->
                HotCard(vm, StickerHit(list[i], 0, emptyList()), searching = false, gallerySave = gallerySave)
            }
            item(span = { GridItemSpan(maxLineSpan) }, key = "hot-footer") {
                if (shown < total) FooterHint("继续下滑，自动加载更多（$shown/$total）")
                else FooterHint("已加载全部 $total 张表情 · 长按表情可收藏 / 保存 / 隐藏")
            }
        }
        if (showHidden) HiddenManagerDialog(vm) { showHidden = false }
        return
    }

    // 搜索：异步算分，避免在输入时卡主线程；隐藏过的单张 / 整类不参与
    var hits by remember(query, vm.hiddenStickerIds, vm.hiddenStickerCats) { mutableStateOf<List<StickerHit>?>(null) }
    LaunchedEffect(query, vm.hiddenStickerIds, vm.hiddenStickerCats) {
        val visible = hub.hot.filter { !vm.isStickerHidden(it) }
        hits = withContext(Dispatchers.Default) { hub.search(query, 300, visible) }
    }
    val h = hits
    if (h == null) {
        LoadingBox("正在匹配「$query」…")
        return
    }
    if (h.isEmpty()) {
        Column(
            Modifier.fillMaxWidth().padding(top = 26.dp, start = 20.dp, end = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            GlyphIcon(Glyph.Smile, Tokens.SurfaceDeep, size = 38.dp)
            Spacer(Modifier.height(8.dp))
            Text("库里暂时没有「$query」相关的表情", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Tokens.InkSoft)
            Spacer(Modifier.height(4.dp))
            Text("换个更常见的说法，或者用这句话合成一张专属的", fontSize = 11.sp, color = Tokens.InkFaint, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(Tokens.RPill))
                        .background(Tokens.Tomato)
                        .clickable { onSynthesize() }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GlyphIcon(Glyph.Sparkle, Color.White, size = 13.dp)
                        Spacer(Modifier.width(5.dp))
                        Text("用「$query」合成表情", fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(Tokens.RPill))
                        .background(Tokens.GreenSoft)
                        .clickable { onlineMode = true }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) { Text("在线搜「$query」", fontSize = 12.sp, color = Tokens.Green, fontWeight = FontWeight.Bold, maxLines = 1) }
            }
        }
        return
    }
    var page by remember(query, vm.hiddenStickerIds, vm.hiddenStickerCats) { mutableStateOf(1) }
    val shown = minOf(h.size, page * PAGE)
    val gridState = rememberLazyGridState()
    LaunchedEffect(query, vm.hiddenStickerIds, vm.hiddenStickerCats) { gridState.scrollToItem(0) }
    val nearBottom by remember {
        derivedStateOf {
            val info = gridState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 8
        }
    }
    LaunchedEffect(nearBottom, page, h.size) {
        if (nearBottom && shown < h.size) page++
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(GRID_COLS),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 2.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "result-header") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
                GlyphIcon(Glyph.Sparkle, Tokens.Green, size = 13.dp)
                Spacer(Modifier.width(4.dp))
                Text("为你匹配「$query」", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Tokens.Ink)
                Spacer(Modifier.width(6.dp))
                Text("${h.size} 张 · 按相关度排序", fontSize = 10.sp, color = Tokens.InkFaint, maxLines = 1, modifier = Modifier.weight(1f))
                Box(
                    Modifier.clip(RoundedCornerShape(Tokens.RPill)).background(Tokens.GreenSoft)
                        .clickable { onlineMode = true }.padding(horizontal = 9.dp, vertical = 4.dp)
                ) { Text("在线搜 ›", fontSize = 10.sp, color = Tokens.Green, fontWeight = FontWeight.Bold) }
            }
        }
        items(shown, key = { h[it].sticker.id }) { i ->
            HotCard(vm, h[i], searching = true, gallerySave = gallerySave)
        }
        item(span = { GridItemSpan(maxLineSpan) }, key = "result-footer") {
            if (shown < h.size) FooterHint("继续下滑，自动加载更多（$shown/${h.size}）")
            else FooterHint("已加载全部 ${h.size} 张 · 长按可收藏 / 保存 · 不满意可以切到「合成表情」自己合")
        }
    }
}

@Composable
private fun LoadingBox(text: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
        Text(text, fontSize = 12.sp, color = Tokens.InkFaint)
    }
}

@Composable
private fun FooterHint(text: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
        Text(text, fontSize = 10.5.sp, color = Tokens.InkFaint)
    }
}

@Composable
private fun RecentStrip(vm: AppViewModel, recent: List<HotSticker>) {
    Column {
        Text("最近使用", fontSize = 10.5.sp, color = Tokens.InkFaint, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 2.dp, bottom = 4.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            items(recent.size, key = { "recent-" + recent[it].id }) { i ->
                val s = recent[i]
                Box(
                    Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(Tokens.SurfaceWarm)
                        .clickable {
                            vm.markStickerUsed(s.id)
                            vm.sendStickerAsset(s.assetPath, s.title)
                        }
                        .padding(3.dp),
                    contentAlignment = Alignment.Center
                ) { StickerThumb(s.assetPath, Modifier.fillMaxSize()) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HotCard(
    vm: AppViewModel,
    hit: StickerHit,
    searching: Boolean,
    gallerySave: (ByteArray, String, String) -> Unit
) {
    val s = hit.sticker
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val fav = vm.isFavorite("hot:${s.id}")
    var menu by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Tokens.SurfaceWarm)
                .combinedClickable(
                    onClick = {
                        vm.markStickerUsed(s.id)
                        vm.sendStickerAsset(s.assetPath, s.title)
                    },
                    onLongClick = { menu = true }
                )
                .padding(3.dp)
        ) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
                StickerThumb(s.assetPath, Modifier.fillMaxSize())
                // 搜索时在左上角标出为什么推这张（命中词）
                if (searching) {
                    val why = hit.reasons.firstOrNull { it != "标题" }
                    if (why != null) {
                        Text(
                            why,
                            fontSize = 8.sp,
                            color = Tokens.Green,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .clip(RoundedCornerShape(Tokens.RPill))
                                .background(Tokens.GreenSoft.copy(alpha = 0.94f))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
            }
        }
        // 长按菜单：收藏 / 保存 / 隐藏（平时不占卡片位置，一屏能放更多图）
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(if (fav) "取消收藏" else "收藏", fontSize = 12.sp, color = if (fav) Tokens.Tomato else Tokens.Ink) },
                onClick = { menu = false; vm.toggleHotFavorite(s) }
            )
            DropdownMenuItem(
                text = { Text("保存到相册", fontSize = 12.sp, color = Tokens.Ink) },
                onClick = {
                    menu = false
                    scope.launch {
                        val bytes = withContext(Dispatchers.IO) { StickerHub.get(ctx).assetBytes(s.assetPath) }
                        if (bytes == null || bytes.isEmpty()) vm.notifySaved(false)
                        else gallerySave(bytes, s.title, StickerSaver.mimeOf(s.assetPath))
                    }
                }
            )
            DropdownMenuItem(
                text = { Text("不显示这张", fontSize = 12.sp, color = Tokens.Ink) },
                onClick = { menu = false; vm.hideSticker(s) }
            )
            DropdownMenuItem(
                text = { Text("不显示「${s.cat}」整类", fontSize = 12.sp, color = Tokens.Ink) },
                onClick = { menu = false; vm.hideStickerCategory(s.cat) }
            )
        }
    }
}

/** 资产图缩略图：首次解码在 IO 线程，LRU 命中时首帧就有图 */
@Composable
internal fun StickerThumb(path: String, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(initialValue = StickerHub.get(ctx).peek(path), path) {
        if (value == null) {
            value = withContext(Dispatchers.IO) { StickerHub.get(ctx).bitmap(path) }
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) {
            Image(bitmap = b.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        } else {
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(9.dp)).background(Tokens.SurfaceDeep))
        }
    }
}

// ---------- 合成表情（DIY）：精选 27 套 + 图库模板（推荐 / 热门 / 按分类 / 按文案 / 切换风格，全部可选） ----------

/** 合成列表里的一项：精选 27 套（StickerMaker）或图库模板（MemeEngine） */
private sealed interface SynthEntry {
    val key: String
    val title: String
}

private data class SynthCurated(val tpl: DiyTemplate) : SynthEntry {
    override val key: String get() = "c:" + tpl.id
    override val title: String get() = tpl.name
}

private data class SynthLibrary(val tpl: MemeTemplate) : SynthEntry {
    override val key: String get() = "l:" + tpl.id
    override val title: String get() = tpl.displayName
}

/** 图库模板分类名 = tags 第一个元素（导入脚本写入的分类） */
private val MemeTemplate.catName: String
    get() = tags.firstOrNull().orEmpty().ifBlank { "其他" }

/** 图库模板可选风格（null = 自动，用模板自带默认样式） */
private val SYNTH_STYLES: List<Pair<String?, String>> = listOf(
    null to "自动",
    "classic" to "经典白字",
    "caption_bar" to "字幕条",
    "center_bold" to "居中大字",
    "neon" to "霓虹",
    "top_bottom" to "上下字幕"
)

private const val SYNTH_CAT_RECOMMEND = "推荐"
private const val SYNTH_CAT_HOT = "热门"

@Composable
private fun SynthResults(
    vm: AppViewModel,
    rawText: String,
    gallerySave: (ByteArray, String, String) -> Unit,
    onClose: () -> Unit
) {
    val ctx = LocalContext.current
    val text = rawText.trim()
    val scope = rememberCoroutineScope()

    // 全量图库模板（一次加载；推荐 / 热门 / 分类浏览都基于它）
    val libAll by produceState<List<MemeTemplate>>(initialValue = emptyList()) {
        value = withContext(Dispatchers.Default) {
            runCatching { MemeEngine.templates(ctx) }.getOrDefault(emptyList())
        }
    }
    // 热门包（hot_pack.json 指向的模板，按热榜顺序）
    val hotEntries by produceState<List<SynthLibrary>>(initialValue = emptyList(), libAll) {
        value = withContext(Dispatchers.Default) {
            if (libAll.isEmpty()) return@withContext emptyList()
            runCatching {
                val byId = libAll.associateBy { it.id }
                MemeEngine.hotPack(ctx).items.mapNotNull { item -> byId[item.templateId]?.let { SynthLibrary(it) } }
            }.getOrDefault(emptyList())
        }
    }
    // 分类清单（按模板数降序）
    val categories = remember(libAll) {
        if (libAll.isEmpty()) emptyList()
        else libAll.groupBy { it.catName }.map { (k, v) -> k to v.size }.sortedByDescending { it.second }
    }
    val ranked = remember(text) {
        if (text.isEmpty()) emptyList() else StickerMaker.rankTemplates(ctx, text)
    }
    // 图库模板按文案命中：从全部模板里搜（热门加权），不再截断前 12 个
    val libHits by produceState<List<SynthLibrary>>(initialValue = emptyList(), text, libAll) {
        value = withContext(Dispatchers.Default) {
            if (text.isEmpty() || libAll.isEmpty()) emptyList()
            else runCatching { MemeEngine.searchMemes(ctx, text, source = "all").map { SynthLibrary(it) } }.getOrDefault(emptyList())
        }
    }

    var cat by remember { mutableStateOf(SYNTH_CAT_RECOMMEND) }
    var styleOpt by remember { mutableStateOf<String?>(null) }
    var offset by remember(cat) { mutableStateOf(0) }

    val entries: List<SynthEntry> = remember(cat, text, ranked, libHits, hotEntries, libAll, categories) {
        when (cat) {
            SYNTH_CAT_RECOMMEND -> {
                if (text.isNotEmpty()) {
                    // 有文案：27 套精选在最前，后面是全部命中的图库模板（按匹配度排）
                    ranked.map { SynthCurated(it) } + libHits
                } else {
                    // 没文案：热门模板 + 其余图库模板（按分类热度排）
                    val hotIds = hotEntries.map { it.tpl.id }.toSet()
                    val catOrder = categories.map { it.first }
                    val rest = libAll.filter { it.id !in hotIds }
                        .sortedWith(compareBy({ c -> catOrder.indexOf(c.catName).let { if (it < 0) 999 else it } }, { it.name }))
                        .map { SynthLibrary(it) }
                    hotEntries + rest
                }
            }
            SYNTH_CAT_HOT -> {
                if (text.isEmpty()) hotEntries
                else {
                    val hotIds = hotEntries.map { it.tpl.id }.toSet()
                    val hitIds = libHits.map { it.tpl.id }.toSet()
                    hotEntries.filter { it.tpl.id in hitIds } + libHits.filter { it.tpl.id !in hotIds }
                }
            }
            else -> libAll.filter { it.catName == cat }.map { SynthLibrary(it) }
        }
    }
    val total = entries.size
    val ordered = remember(entries, offset) {
        if (total == 0) entries else if (offset == 0) entries else (0 until total).map { entries[(offset + it) % total] }
    }
    var count by remember(entries) { mutableStateOf(minOf(total, SYNTH_PAGE)) }
    var selected by remember(entries) { mutableStateOf(-1) }
    var sending by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()
    LaunchedEffect(entries) { gridState.scrollToItem(0) }
    val nearBottom by remember {
        derivedStateOf {
            val info = gridState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 6
        }
    }
    LaunchedEffect(nearBottom, count, total) {
        if (nearBottom && count < total) count = minOf(total, count + SYNTH_PAGE)
    }

    Column(Modifier.fillMaxSize()) {
        // 分类条：推荐 / 热门 / 各分类（图库模板全量可选）
        LazyRow(
            contentPadding = PaddingValues(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(top = 2.dp)
        ) {
            item(key = "cat-recommend") { SynthChip(SYNTH_CAT_RECOMMEND, cat == SYNTH_CAT_RECOMMEND) { cat = SYNTH_CAT_RECOMMEND } }
            item(key = "cat-hot") { SynthChip(SYNTH_CAT_HOT, cat == SYNTH_CAT_HOT) { cat = SYNTH_CAT_HOT } }
            items(categories.size, key = { "cat-" + categories[it].first }) { i ->
                val c = categories[i]
                SynthChip("${c.first} ${c.second}", cat == c.first) { cat = c.first }
            }
        }
        // 风格条：只作用于图库模板
        LazyRow(
            contentPadding = PaddingValues(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(top = 3.dp, bottom = 2.dp)
        ) {
            items(SYNTH_STYLES.size, key = { "style-" + (SYNTH_STYLES[it].first ?: "auto") }) { i ->
                val st = SYNTH_STYLES[i]
                SynthChip(st.second, styleOpt == st.first) { styleOpt = st.first }
            }
        }
        if (text.isEmpty()) {
            Text(
                "未输入文案：可直接按分类选图库模板发图，或在聊天框输入一句话自动配字合成",
                fontSize = 10.sp,
                color = Tokens.InkFaint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 1.dp)
            )
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(GRID_COLS),
            state = gridState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 2.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(count, key = { ordered[it].key }) { idx ->
                when (val entry = ordered[idx]) {
                    is SynthCurated -> SynthTile(
                        vm = vm,
                        tpl = entry.tpl,
                        text = text,
                        selected = selected == idx,
                        gallerySave = gallerySave,
                        onClick = { selected = idx }
                    )
                    is SynthLibrary -> LibrarySynthTile(
                        vm = vm,
                        tpl = entry.tpl,
                        styleId = styleOpt,
                        text = text,
                        selected = selected == idx,
                        gallerySave = gallerySave,
                        onClick = { selected = idx }
                    )
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }, key = "synth-footer") {
                when {
                    libAll.isEmpty() -> FooterHint("正在加载模板库…")
                    count < total -> FooterHint("继续下滑，自动加载更多模板（$count/$total）")
                    else -> FooterHint("全部 $total 套模板都在这了 · 长按可保存 · 切换上方分类 / 风格看更多")
                }
            }
        }

        // 底部操作条：已选 / 换一批 / 发送表情
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                when {
                    selected in ordered.indices && selected < count -> "已选：${ordered[selected].title}"
                    else -> "点选一张成品再发送 · 共 $total 套模板"
                },
                fontSize = 11.sp,
                color = if (selected >= 0) Tokens.Tomato else Tokens.InkFaint,
                fontWeight = if (selected >= 0) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Box(
                Modifier
                    .clip(RoundedCornerShape(Tokens.RPill))
                    .background(Tokens.SurfaceWarm)
                    .clickable(enabled = total > 1) {
                        offset = (offset + SYNTH_PAGE) % total
                    }
                    .padding(horizontal = 11.dp, vertical = 7.dp)
            ) { Text("换一批", fontSize = 11.5.sp, color = Tokens.InkSoft, fontWeight = FontWeight.Medium) }
            Spacer(Modifier.width(7.dp))
            val canSend = selected in 0 until count && !sending
            Box(
                Modifier
                    .clip(RoundedCornerShape(Tokens.RPill))
                    .background(if (canSend) Tokens.Tomato else Tokens.SurfaceDeep)
                    .clickable(enabled = canSend) {
                        val entry = ordered.getOrNull(selected) ?: return@clickable
                        selected = -1
                        sending = true
                        scope.launch {
                            val bytes = withContext(Dispatchers.Default) {
                                when (entry) {
                                    is SynthCurated -> StickerMaker.render(ctx, entry.tpl, text)?.jpeg
                                    is SynthLibrary -> MemeEngine.renderText(ctx, entry.tpl, text, styleOpt)?.png
                                }
                            }
                            sending = false
                            if (bytes != null) {
                                vm.sendStickerImage(bytes, entry.title)
                                onClose()
                            } else {
                                selected = -1
                            }
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text(
                    if (sending) "发送中" else "发送表情",
                    fontSize = 11.5.sp,
                    color = if (canSend) Color.White else Tokens.InkFaint,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun SynthChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(Tokens.RPill))
            .background(if (selected) Tokens.Tomato else Tokens.SurfaceWarm)
            .border(1.dp, if (selected) Tokens.Tomato else Tokens.Line, RoundedCornerShape(Tokens.RPill))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(
            label,
            fontSize = 10.5.sp,
            color = if (selected) Color.White else Tokens.InkSoft,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SynthTile(
    vm: AppViewModel,
    tpl: DiyTemplate,
    text: String,
    selected: Boolean,
    gallerySave: (ByteArray, String, String) -> Unit,
    onClick: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val bmp by produceState<ImageBitmap?>(initialValue = null, tpl.id, text) {
        value = withContext(Dispatchers.Default) {
            StickerMaker.renderBitmap(ctx, tpl, text)?.asImageBitmap()
        }
    }
    val favKey = vm.diyFavoriteKey(tpl.id, text)
    val fav = vm.isFavorite(favKey)
    var menu by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(if (selected) Tokens.RedSoft else Tokens.SurfaceWarm)
                .border(
                    if (selected) 2.dp else 1.dp,
                    if (selected) Tokens.Tomato else Tokens.Line.copy(alpha = 0.7f),
                    RoundedCornerShape(10.dp)
                )
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { menu = true }
                )
                .padding(3.dp)
        ) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
                val im = bmp
                if (im != null) {
                    Image(
                        bitmap = im,
                        contentDescription = tpl.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(7.dp)).background(Tokens.SurfaceDeep))
                }
                if (selected) {
                    Box(
                        Modifier.align(Alignment.TopStart).size(18.dp).clip(CircleShape).background(Tokens.Tomato),
                        contentAlignment = Alignment.Center
                    ) { GlyphIcon(Glyph.Check, Color.White, size = 10.dp) }
                }
            }
        }
        // 长按菜单：收藏这套成品 / 存相册（平时不占卡片位置）
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(if (fav) "取消收藏" else "收藏", fontSize = 12.sp, color = if (fav) Tokens.Tomato else Tokens.Ink) },
                onClick = { menu = false; vm.toggleDiyFavorite(tpl, text) }
            )
            DropdownMenuItem(
                text = { Text("保存到相册", fontSize = 12.sp, color = Tokens.Ink) },
                onClick = {
                    menu = false
                    scope.launch {
                        val res = withContext(Dispatchers.Default) { StickerMaker.render(ctx, tpl, text) }
                        if (res == null) vm.notifySaved(false)
                        else gallerySave(res.jpeg, "${tpl.name}_${text.take(10)}", "image/jpeg")
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibrarySynthTile(
    vm: AppViewModel,
    tpl: MemeTemplate,
    styleId: String?,
    text: String,
    selected: Boolean,
    gallerySave: (ByteArray, String, String) -> Unit,
    onClick: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val bmp by produceState<ImageBitmap?>(initialValue = null, tpl.id, text, styleId) {
        value = withContext(Dispatchers.Default) {
            MemeEngine.renderText(ctx, tpl, text, styleId)?.bitmap?.asImageBitmap()
        }
    }
    var menu by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(if (selected) Tokens.RedSoft else Tokens.SurfaceWarm)
                .border(
                    if (selected) 2.dp else 1.dp,
                    if (selected) Tokens.Tomato else Tokens.Line.copy(alpha = 0.7f),
                    RoundedCornerShape(10.dp)
                )
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { menu = true }
                )
                .padding(3.dp)
        ) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
                val im = bmp
                if (im != null) {
                    Image(
                        bitmap = im,
                        contentDescription = tpl.displayName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(7.dp)).background(Tokens.SurfaceDeep))
                }
                if (selected) {
                    Box(
                        Modifier.align(Alignment.TopStart).size(18.dp).clip(CircleShape).background(Tokens.Tomato),
                        contentAlignment = Alignment.Center
                    ) { GlyphIcon(Glyph.Check, Color.White, size = 10.dp) }
                }
            }
        }
        // 图库模板：长按保存到相册（PNG 成品）
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text("保存到相册", fontSize = 12.sp, color = Tokens.Ink) },
                onClick = {
                    menu = false
                    scope.launch {
                        val res = withContext(Dispatchers.Default) { MemeEngine.renderText(ctx, tpl, text, styleId) }
                        if (res == null) vm.notifySaved(false)
                        else gallerySave(res.png, "${tpl.displayName}_${text.take(10)}", "image/png")
                    }
                }
            )
        }
    }
}

// ---------- 收藏夹：热门库 + DIY 合成 + 聊天里收藏的表情，都在这直接发 ----------

@Composable
private fun FavResults(
    vm: AppViewModel,
    gallerySave: (ByteArray, String, String) -> Unit,
    onGoTab: (Int) -> Unit
) {
    val ctx = LocalContext.current
    val hub = remember { StickerHub.get(ctx) }
    // 被用户隐藏的热门表情，即使在收藏里也不再显示（恢复后自动回来）
    val favs = vm.favoriteStickers.filter { f ->
        if (!f.key.startsWith("hot:")) true
        else hub.byId(f.id)?.let { !vm.isStickerHidden(it) } ?: true
    }
    if (favs.isEmpty()) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("♡", fontSize = 36.sp, color = Tokens.Tomato.copy(alpha = 0.55f))
            Spacer(Modifier.height(6.dp))
            Text("收藏夹还是空的", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Tokens.Ink)
            Spacer(Modifier.height(4.dp))
            Text(
                "长按「全部表情」或「合成表情」里的表情，选「收藏」就能存到这；聊天里长按表情包也能收藏。收过的会留在这，下次点一下直接发。",
                fontSize = 11.sp,
                color = Tokens.InkFaint,
                textAlign = TextAlign.Center,
                lineHeight = 16.sp
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier.clip(RoundedCornerShape(Tokens.RPill)).background(Tokens.Tomato)
                        .clickable { onGoTab(0) }.padding(horizontal = 14.dp, vertical = 8.dp)
                ) { Text("去挑表情", fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.SemiBold) }
                Box(
                    Modifier.clip(RoundedCornerShape(Tokens.RPill)).background(Tokens.SurfaceWarm)
                        .border(1.dp, Tokens.Line, RoundedCornerShape(Tokens.RPill))
                        .clickable { onGoTab(1) }.padding(horizontal = 14.dp, vertical = 8.dp)
                ) { Text("去合成一张", fontSize = 12.sp, color = Tokens.InkSoft, fontWeight = FontWeight.Medium) }
            }
        }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(GRID_COLS),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 2.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "fav-header") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp, bottom = 1.dp)) {
                Text("♥", fontSize = 12.sp, color = Tokens.Tomato, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(4.dp))
                Text("我的收藏", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Tokens.Ink)
                Spacer(Modifier.width(6.dp))
                Text("${favs.size} 张 · 点图直接发 · 长按取消收藏 / 保存", fontSize = 10.sp, color = Tokens.InkFaint, maxLines = 1)
            }
        }
        items(favs.size, key = { favs[it].key }) { i ->
            FavCard(vm, favs[i], gallerySave)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FavCard(vm: AppViewModel, f: FavSticker, gallerySave: (ByteArray, String, String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Tokens.SurfaceWarm)
                .combinedClickable(
                    onClick = {
                        if (f.key.startsWith("hot:")) vm.markStickerUsed(f.id)
                        vm.sendStickerAsset(f.path, f.label)
                    },
                    onLongClick = { menu = true }
                )
                .padding(3.dp)
        ) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
                StickerThumb(f.path, Modifier.fillMaxSize())
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text("取消收藏", fontSize = 12.sp, color = Tokens.Tomato) },
                onClick = { menu = false; vm.removeFavorite(f.key) }
            )
            DropdownMenuItem(
                text = { Text("保存到相册", fontSize = 12.sp, color = Tokens.Ink) },
                onClick = {
                    menu = false
                    scope.launch {
                        val bytes = withContext(Dispatchers.IO) { StickerHub.get(ctx).assetBytes(f.path) }
                        if (bytes == null || bytes.isEmpty()) vm.notifySaved(false)
                        else gallerySave(bytes, f.label, StickerSaver.mimeOf(f.path))
                    }
                }
            )
        }
    }
}


// ---------- 用户自己隐藏表情：入口条 + 管理弹窗 ----------

@Composable
private fun HiddenEntryBar(hiddenIds: Int, hiddenCats: Int, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Tokens.SurfaceWarm)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("已隐藏", fontSize = 11.sp, color = Tokens.InkSoft, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(6.dp))
        val desc = buildString {
            if (hiddenIds > 0) append("$hiddenIds 张")
            if (hiddenIds > 0 && hiddenCats > 0) append(" · ")
            if (hiddenCats > 0) append("$hiddenCats 类")
        }
        Text(desc, fontSize = 11.sp, color = Tokens.InkFaint)
        Spacer(Modifier.weight(1f))
        Text("管理 / 恢复 ›", fontSize = 11.sp, color = Tokens.Tomato, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun HiddenManagerDialog(vm: AppViewModel, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val hub = remember { StickerHub.get(ctx) }
    val cats = vm.hiddenStickerCats.toList()
    val singles = vm.hiddenStickerIds.mapNotNull { hub.byId(it) }.filter { it.cat !in vm.hiddenStickerCats }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White)
                .padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("已隐藏的表情", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Tokens.Ink, modifier = Modifier.weight(1f))
                if (cats.isNotEmpty() || singles.isNotEmpty()) {
                    Box(
                        Modifier.clip(RoundedCornerShape(Tokens.RPill)).background(Tokens.GreenSoft)
                            .clickable { vm.unhideAllStickers() }.padding(horizontal = 10.dp, vertical = 5.dp)
                    ) { Text("全部恢复", fontSize = 11.sp, color = Tokens.Green, fontWeight = FontWeight.SemiBold) }
                    Spacer(Modifier.width(6.dp))
                }
                Box(
                    Modifier.size(26.dp).clip(CircleShape).clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) { GlyphIcon(Glyph.Close, Tokens.InkFaint, size = 10.dp) }
            }
            Spacer(Modifier.height(8.dp))
            if (cats.isEmpty() && singles.isEmpty()) {
                Text("现在没有隐藏的表情", fontSize = 12.sp, color = Tokens.InkFaint)
            } else {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 280.dp)) {
                    items(cats.size, key = { "hcat-" + cats[it] }) { i ->
                        val cat = cats[i]
                        HiddenRow("分类 · $cat", "恢复整类") { vm.unhideStickerCategory(cat) }
                    }
                    items(singles.size, key = { "hid-" + singles[it].id }) { i ->
                        val st = singles[i]
                        HiddenRow("${st.title}（${st.cat}）", "恢复") { vm.unhideSticker(st.id) }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "隐藏后，这张 / 这类表情不会再出现在全部表情、搜索结果、最近使用和收藏里；随时可以在这里恢复。",
                fontSize = 10.sp, color = Tokens.InkFaint, lineHeight = 14.sp
            )
        }
    }
}

@Composable
private fun HiddenRow(label: String, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label, fontSize = 12.sp, color = Tokens.InkSoft, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier.clip(RoundedCornerShape(Tokens.RPill)).background(Tokens.SurfaceWarm)
                .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 5.dp)
        ) { Text(action, fontSize = 10.5.sp, color = Tokens.Green, fontWeight = FontWeight.SemiBold) }
    }
}

// ---------- 在线搜索表情包（meme.smyhub.com）----------

@Composable
private fun OnlineSearchPane(
    vm: AppViewModel,
    query: String,
    gallerySave: (ByteArray, String, String) -> Unit,
    onBack: () -> Unit
) {
    val ctx = LocalContext.current
    var loading by remember(query) { mutableStateOf(true) }
    var failed by remember(query) { mutableStateOf(false) }
    var hits by remember(query) { mutableStateOf<List<OnlineHit>>(emptyList()) }
    var reload by remember(query) { mutableStateOf(0) }
    LaunchedEffect(query, reload) {
        loading = true
        failed = false
        val res = withContext(Dispatchers.IO) { OnlineStickers.search(ctx, query) }
        res.onSuccess { hits = it; failed = false }.onFailure { failed = true }
        loading = false
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.clip(RoundedCornerShape(Tokens.RPill)).background(Tokens.SurfaceWarm)
                    .clickable(onClick = onBack).padding(horizontal = 10.dp, vertical = 5.dp)
            ) { Text("‹ 返回本地结果", fontSize = 11.sp, color = Tokens.InkSoft, fontWeight = FontWeight.Medium) }
            Spacer(Modifier.width(8.dp))
            Text(
                "在线搜「$query」" + if (!loading && !failed) " · ${hits.size} 张" else "",
                fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Tokens.Ink,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
            )
        }
        when {
            loading -> LoadingBox("正在联网搜索在线表情…")
            failed -> Column(
                Modifier.fillMaxWidth().padding(top = 28.dp, start = 24.dp, end = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("在线图库暂时连不上", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Tokens.InkSoft)
                Spacer(Modifier.height(4.dp))
                Text("检查一下网络后再试；本地表情和搜索不受影响", fontSize = 11.sp, color = Tokens.InkFaint, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(Tokens.RPill)).background(Tokens.Tomato)
                        .clickable { reload++ }.padding(horizontal = 14.dp, vertical = 7.dp)
                ) { Text("重试", fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.SemiBold) }
            }
            hits.isEmpty() -> Column(
                Modifier.fillMaxWidth().padding(top = 28.dp, start = 24.dp, end = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("在线图库没有找到「$query」", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Tokens.InkSoft)
                Spacer(Modifier.height(4.dp))
                Text(
                    "在线图库按分类收录（猫猫、狗狗、熊猫头、滑稽、打工人、程序员…），换个更常见的词试试",
                    fontSize = 11.sp, color = Tokens.InkFaint, textAlign = TextAlign.Center, lineHeight = 15.sp
                )
            }
            else -> {
                var page by remember(query) { mutableStateOf(1) }
                val shown = minOf(hits.size, page * PAGE)
                val gridState = rememberLazyGridState()
                val nearBottom by remember {
                    derivedStateOf {
                        val info = gridState.layoutInfo
                        val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                        info.totalItemsCount > 0 && last >= info.totalItemsCount - 8
                    }
                }
                LaunchedEffect(nearBottom, page, hits.size) {
                    if (nearBottom && shown < hits.size) page++
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(GRID_COLS),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 2.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "online-header") {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                            GlyphIcon(Glyph.Search, Tokens.Green, size = 12.dp)
                            Spacer(Modifier.width(4.dp))
                            Text("在线表情 · 萌芽图库", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Tokens.Ink)
                            Spacer(Modifier.width(6.dp))
                            Text("${hits.size} 张 · 点图发 · 需联网下载", fontSize = 10.sp, color = Tokens.InkFaint, maxLines = 1)
                        }
                    }
                    items(shown, key = { "on-" + hits[it].item.path }) { i ->
                        OnlineCard(vm = vm, hit = hits[i], gallerySave = gallerySave)
                    }
                    item(span = { GridItemSpan(maxLineSpan) }, key = "online-footer") {
                        if (shown < hits.size) FooterHint("继续下滑，自动加载更多（$shown/${hits.size}）")
                        else FooterHint("已加载全部 ${hits.size} 张在线表情 · 长按可收藏 / 保存，收藏后离线也能发")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OnlineCard(
    vm: AppViewModel,
    hit: OnlineHit,
    gallerySave: (ByteArray, String, String) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val fav = vm.isFavorite("online:${hit.item.path}")
    var menu by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Tokens.SurfaceWarm)
                .combinedClickable(
                    onClick = { vm.sendOnlineSticker(hit) },
                    onLongClick = { menu = true }
                )
                .padding(3.dp)
        ) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
                OnlineThumb(hit.item.url, Modifier.fillMaxSize())
                Box(
                    Modifier.align(Alignment.TopStart).clip(RoundedCornerShape(Tokens.RPill))
                        .background(Color.White.copy(alpha = 0.86f)).padding(horizontal = 4.dp, vertical = 1.dp)
                ) { Text("在线", fontSize = 8.sp, color = Tokens.Green, fontWeight = FontWeight.SemiBold) }
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(if (fav) "取消收藏" else "收藏", fontSize = 12.sp, color = if (fav) Tokens.Tomato else Tokens.Ink) },
                onClick = { menu = false; vm.toggleOnlineFavorite(hit) }
            )
            DropdownMenuItem(
                text = { Text("保存到相册", fontSize = 12.sp, color = Tokens.Ink) },
                onClick = {
                    menu = false
                    scope.launch {
                        val bytes = withContext(Dispatchers.IO) { OnlineStickers.imageBytes(ctx, hit.item.url) }
                        if (bytes == null || bytes.isEmpty()) vm.notifySaved(false)
                        else gallerySave(bytes, "在线·${hit.cat}", StickerSaver.mimeOfBytes(bytes))
                    }
                }
            )
        }
    }
}

@Composable
private fun OnlineThumb(url: String, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(initialValue = OnlineStickers.peek(url), url) {
        if (value == null) {
            value = withContext(Dispatchers.IO) { OnlineStickers.bitmap(ctx, url) }
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) {
            Image(bitmap = b.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        } else {
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(9.dp)).background(Tokens.SurfaceDeep))
        }
    }
}
