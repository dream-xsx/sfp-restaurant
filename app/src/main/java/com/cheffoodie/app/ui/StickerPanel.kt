package com.cheffoodie.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cheffoodie.app.AppViewModel
import com.cheffoodie.app.data.DiyTemplate
import com.cheffoodie.app.data.HotSticker
import com.cheffoodie.app.data.StickerHit
import com.cheffoodie.app.data.StickerHub
import com.cheffoodie.app.data.StickerMaker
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

/** 搜索框下的热门搜索词：点一下直接搜，微信那种「猜你想搜」 */
private val HOT_QUERIES = listOf(
    "无语", "笑死", "摸鱼", "穷", "打工人", "干饭", "收到", "生气", "震惊", "加油", "可爱", "晚安"
)

/** DIY 文案示例：不知道写什么点一下就有 */
private val DIY_EXAMPLES = listOf(
    "今天不想上班", "老板又画饼了", "笑死我了", "穷得吃土",
    "谢谢老板", "无语了", "今天也要加油", "晚安世界"
)

/** 面板高度：三列缩略图能露出近两行，又不至于把聊天记录挤没 */
private val PANEL_HEIGHT = 352.dp

@Composable
fun StickerPanel(
    vm: AppViewModel,
    mode: String,
    onMode: (String) -> Unit,
    onEmoji: (String) -> Unit,
    onClose: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val diy = remember { DiyState() }

    // 生成是异步的：用序号丢弃「文案已经改了才回来的旧结果」
    fun launchGenerate(raw: String, off: Int) {
        val t = raw.trim()
        if (t.isEmpty()) return
        val my = ++diy.genSeq
        diy.busy = true
        diy.selected = -1
        diy.generatingFor = t
        scope.launch {
            val list = withContext(Dispatchers.Default) {
                StickerMaker.batch(t, off).mapNotNull { tpl ->
                    StickerMaker.render(ctx, tpl, t)?.let { r ->
                        DiyCandidate(tpl, r.bitmap.asImageBitmap(), r.jpeg)
                    }
                }
            }
            if (my != diy.genSeq) return@launch
            diy.candidates = list
            diy.generatedFor = t
            diy.offset = off
            diy.busy = false
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .height(PANEL_HEIGHT)
            .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            .background(Tokens.Surface)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 10.dp, end = 6.dp, top = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StickerTab("表情", mode == "emoji", Tokens.Tomato) { onMode("emoji") }
            StickerTab("表情包", mode == "sticker", Tokens.Green) { onMode("sticker") }
            StickerTab("DIY 合成", mode == "diy", Tokens.Caramel) { onMode("diy") }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.size(34.dp).clip(CircleShape).clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) { GlyphIcon(Glyph.Close, Tokens.InkFaint, size = 13.dp) }
        }
        when (mode) {
            "emoji" -> EmojiPane(onEmoji)
            "diy" -> DiyPane(
                vm = vm,
                diy = diy,
                onText = { v ->
                    val t = v.take(32)
                    diy.text = t
                    diy.selected = -1
                    if (diy.busy && diy.generatingFor != t.trim()) {
                        // 文案改了，路上那批不算数
                        diy.genSeq++
                        diy.busy = false
                    }
                    if (diy.generatedFor.isNotEmpty() && diy.generatedFor != t.trim()) {
                        diy.candidates = emptyList()
                        diy.generatedFor = ""
                    }
                },
                onGenerate = { raw, off -> launchGenerate(raw, off) },
                onSent = onClose
            )
            else -> HotPane(
                vm = vm,
                onUseForDiy = { q ->
                    val t = q.trim().take(32)
                    diy.text = t
                    diy.selected = -1
                    diy.candidates = emptyList()
                    diy.generatedFor = ""
                    diy.genSeq++
                    diy.busy = false
                    onMode("diy")
                }
            )
        }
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

// ---------- 表情包（热门库 + 智能搜索）----------

@Composable
private fun HotPane(vm: AppViewModel, onUseForDiy: (String) -> Unit) {
    val ctx = LocalContext.current
    var query by remember { mutableStateOf("") }
    val hits = remember(query) { StickerHub.get(ctx).search(query) }
    val focus = LocalFocusManager.current
    val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    // 换了搜索词就回到结果最前面，避免沿用上一次滚动位置错过最相关的几张
    androidx.compose.runtime.LaunchedEffect(query) { gridState.scrollToItem(0) }
    // 在网格外面读「最近使用」：发完一张后这里要重组，网格里的头部才会跟着刷新
    val recent = if (query.isBlank()) vm.recentStickers.mapNotNull { StickerHub.get(ctx).byId(it) } else emptyList()

    Column(Modifier.fillMaxSize()) {
        // 搜索框
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                Modifier.weight(1f).height(36.dp)
                    .clip(RoundedCornerShape(Tokens.RPill))
                    .background(Tokens.SurfaceWarm)
                    .padding(horizontal = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlyphIcon(Glyph.Search, Tokens.InkFaint, size = 14.dp)
                Spacer(Modifier.width(6.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text("搜表情包，如：无语、摸鱼、穷、下班", fontSize = 12.sp, color = Tokens.InkFaint, maxLines = 1)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it.replace("\n", "").take(20) },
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
                        Modifier.size(22.dp).clip(CircleShape).clickable { query = "" },
                        contentAlignment = Alignment.Center
                    ) { GlyphIcon(Glyph.Close, Tokens.InkFaint, size = 10.dp) }
                }
            }
        }

        // 热搜词
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(HOT_QUERIES.size) { i ->
                val kw = HOT_QUERIES[i]
                val active = query == kw
                Box(
                    Modifier
                        .clip(RoundedCornerShape(Tokens.RPill))
                        .background(if (active) Tokens.GreenSoft else Tokens.Surface)
                        .border(1.dp, if (active) Tokens.Green.copy(alpha = 0.45f) else Tokens.Line, RoundedCornerShape(Tokens.RPill))
                        .clickable { query = if (active) "" else kw }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        kw,
                        fontSize = 11.sp,
                        color = if (active) Tokens.Green else Tokens.InkSoft,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }

        if (hits.isEmpty() && query.isNotBlank()) {
            // 没搜到：引导用这句话直接 DIY 一张
            Column(
                Modifier.fillMaxWidth().padding(top = 24.dp, start = 20.dp, end = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                GlyphIcon(Glyph.Smile, Tokens.SurfaceDeep, size = 38.dp)
                Spacer(Modifier.height(8.dp))
                Text("没找到「$query」相关的表情包", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Tokens.InkSoft)
                Spacer(Modifier.height(4.dp))
                Text("换个说法试试，或者用这句话合成一张专属的", fontSize = 11.sp, color = Tokens.InkFaint)
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier
                        .clip(RoundedCornerShape(Tokens.RPill))
                        .background(Tokens.Tomato)
                        .clickable { onUseForDiy(query) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlyphIcon(Glyph.Sparkle, Color.White, size = 13.dp)
                    Spacer(Modifier.width(5.dp))
                    Text("用「$query」DIY 合成", fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
            return@Column
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 2.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 最近用过：只在不搜索时出现，排在热门前面
            if (query.isBlank()) {
                if (recent.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "recent") {
                        RecentStrip(vm, recent)
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }, key = "hot-header") {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                        GlyphIcon(Glyph.Fire, Tokens.Tomato, size = 13.dp)
                        Spacer(Modifier.width(4.dp))
                        Text("网络热门表情包", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Tokens.Ink)
                        Spacer(Modifier.width(6.dp))
                        Text("${hits.size} 张 · 点一下直接发", fontSize = 10.sp, color = Tokens.InkFaint)
                    }
                }
            } else {
                item(span = { GridItemSpan(maxLineSpan) }, key = "result-header") {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                        GlyphIcon(Glyph.Sparkle, Tokens.Green, size = 13.dp)
                        Spacer(Modifier.width(4.dp))
                        Text("为你匹配「$query」", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Tokens.Ink)
                        Spacer(Modifier.width(6.dp))
                        Text("${hits.size} 张 · 按相关度排序", fontSize = 10.sp, color = Tokens.InkFaint)
                    }
                }
            }
            items(hits.size, key = { hits[it].sticker.id }) { i ->
                HotCard(vm, hits[i], searching = query.isNotBlank())
            }
        }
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

@Composable
private fun HotCard(vm: AppViewModel, hit: StickerHit, searching: Boolean) {
    val s = hit.sticker
    Column(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Tokens.SurfaceWarm)
            .clickable {
                vm.markStickerUsed(s.id)
                vm.sendStickerAsset(s.assetPath, s.title)
            }
            .padding(5.dp)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.06f), contentAlignment = Alignment.Center) {
            StickerThumb(s.assetPath, Modifier.fillMaxSize())
            // 搜索时在左上角标出为什么推这张（命中词）
            if (searching) {
                val why = hit.reasons.firstOrNull { it != "标题" }
                if (why != null) {
                    Text(
                        why,
                        fontSize = 8.5.sp,
                        color = Tokens.Green,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .clip(RoundedCornerShape(Tokens.RPill))
                            .background(Tokens.GreenSoft.copy(alpha = 0.94f))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
        }
        Text(
            s.title,
            fontSize = 9.5.sp,
            color = Tokens.InkSoft,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 3.dp, start = 2.dp, end = 2.dp, bottom = 1.dp)
        )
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

// ---------- DIY 合成 ----------

private class DiyState {
    var text by mutableStateOf("")
    var candidates by mutableStateOf<List<DiyCandidate>>(emptyList())
    var generatedFor by mutableStateOf("")
    var generatingFor by mutableStateOf("")
    var offset by mutableStateOf(0)
    var selected by mutableStateOf(-1)
    var busy by mutableStateOf(false)
    var genSeq by mutableStateOf(0)
}

private data class DiyCandidate(
    val template: DiyTemplate,
    val image: ImageBitmap,
    val bytes: ByteArray
)

@Composable
private fun DiyPane(
    vm: AppViewModel,
    diy: DiyState,
    onText: (String) -> Unit,
    onGenerate: (String, Int) -> Unit,
    onSent: () -> Unit
) {
    val focus = LocalFocusManager.current
    val text = diy.text
    val matched = remember(text) { StickerMaker.rankTemplates(text).take(6) }
    val valid = diy.candidates.isNotEmpty() && diy.generatedFor == text.trim()

    Column(Modifier.fillMaxSize()) {
        // 文案输入 + 生成按钮
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                Modifier.weight(1f).height(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Tokens.SurfaceWarm)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (text.isEmpty()) {
                        Text("输入台词，自动匹配模板，如：今天不想上班", fontSize = 12.5.sp, color = Tokens.InkFaint, maxLines = 1)
                    }
                    BasicTextField(
                        value = text,
                        onValueChange = { onText(it.replace("\n", "")) },
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 13.sp, color = Tokens.Ink, fontWeight = FontWeight.Medium),
                        cursorBrush = SolidColor(Tokens.Tomato),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = {
                            focus.clearFocus()
                            if (text.isNotBlank()) onGenerate(text, 0)
                        }),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (text.isNotEmpty()) {
                    Box(
                        Modifier.size(24.dp).clip(CircleShape).clickable { onText("") },
                        contentAlignment = Alignment.Center
                    ) { GlyphIcon(Glyph.Close, Tokens.InkFaint, size = 10.dp) }
                }
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .height(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (text.isNotBlank() && !diy.busy) Tokens.Tomato else Tokens.SurfaceDeep)
                    .clickable(enabled = text.isNotBlank() && !diy.busy) {
                        focus.clearFocus()
                        onGenerate(text, 0)
                    }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlyphIcon(Glyph.Sparkle, if (text.isNotBlank() && !diy.busy) Color.White else Tokens.InkFaint, size = 14.dp)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (diy.busy) "生成中" else "生成 6 张",
                        fontSize = 12.5.sp,
                        color = if (text.isNotBlank() && !diy.busy) Color.White else Tokens.InkFaint,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 自动匹配到的模板 / 示例
        if (text.isNotBlank()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(top = 2.dp)
            ) {
                item(key = "match-label") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GlyphIcon(Glyph.Sparkle, Tokens.Caramel, size = 12.dp)
                        Spacer(Modifier.width(3.dp))
                        Text("已匹配", fontSize = 10.5.sp, color = Tokens.Caramel, fontWeight = FontWeight.SemiBold)
                    }
                }
                items(matched.size, key = { "m-" + matched[it].id }) { i ->
                    val t = matched[i]
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(Tokens.RPill))
                            .background(Tokens.SurfaceWarm)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(t.name, fontSize = 10.sp, color = Tokens.InkSoft, maxLines = 1)
                    }
                }
            }
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 3.dp)
            ) {
                items(DIY_EXAMPLES.size) { i ->
                    val ex = DIY_EXAMPLES[i]
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(Tokens.RPill))
                            .background(Tokens.SurfaceWarm)
                            .border(1.dp, Tokens.Line, RoundedCornerShape(Tokens.RPill))
                            .clickable {
                                onText(ex)
                                onGenerate(ex, 0)
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) { Text(ex, fontSize = 11.sp, color = Tokens.InkSoft) }
                }
            }
        }

        // 候选成品区
        Box(Modifier.fillMaxWidth().weight(1f).padding(top = 6.dp)) {
            when {
                diy.busy -> Column(
                    Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("正在批量生成 6 张成品…", fontSize = 12.sp, color = Tokens.InkSoft, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(4.dp))
                    Text("自动套用最合适的模板，马上就好", fontSize = 10.5.sp, color = Tokens.InkFaint)
                }

                valid -> Column(Modifier.fillMaxSize()) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(diy.candidates.size) { idx ->
                            val c = diy.candidates[idx]
                            val sel = diy.selected == idx
                            Column(
                                Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (sel) Tokens.RedSoft else Tokens.SurfaceWarm)
                                    .border(
                                        if (sel) 2.dp else 1.dp,
                                        if (sel) Tokens.Tomato else Tokens.Line.copy(alpha = 0.7f),
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable { diy.selected = idx }
                                    .padding(5.dp)
                            ) {
                                Box(Modifier.fillMaxWidth().aspectRatio(1.08f), contentAlignment = Alignment.Center) {
                                    Image(
                                        bitmap = c.image,
                                        contentDescription = c.template.name,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    if (sel) {
                                        Box(
                                            Modifier.align(Alignment.TopEnd).size(20.dp).clip(CircleShape).background(Tokens.Tomato),
                                            contentAlignment = Alignment.Center
                                        ) { GlyphIcon(Glyph.Check, Color.White, size = 11.dp) }
                                    }
                                }
                                Text(
                                    c.template.name,
                                    fontSize = 9.5.sp,
                                    color = if (sel) Tokens.Tomato else Tokens.InkSoft,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 3.dp, start = 2.dp, end = 2.dp, bottom = 1.dp)
                                )
                            }
                        }
                    }
                    // 底部操作条：换一批 / 发送
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (diy.selected in diy.candidates.indices) "已选：${diy.candidates[diy.selected].template.name}" else "点选一张成品再发送",
                            fontSize = 11.sp,
                            color = if (diy.selected in diy.candidates.indices) Tokens.Tomato else Tokens.InkFaint,
                            fontWeight = if (diy.selected in diy.candidates.indices) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(Tokens.RPill))
                                .background(Tokens.SurfaceWarm)
                                .clickable(enabled = !diy.busy) {
                                    onGenerate(text, (diy.offset + 5) % StickerMaker.templates.size)
                                }
                                .padding(horizontal = 11.dp, vertical = 7.dp)
                        ) { Text("换一批", fontSize = 11.5.sp, color = Tokens.InkSoft, fontWeight = FontWeight.Medium) }
                        Spacer(Modifier.width(7.dp))
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(Tokens.RPill))
                                .background(if (diy.selected in diy.candidates.indices) Tokens.Tomato else Tokens.SurfaceDeep)
                                .clickable(enabled = diy.selected in diy.candidates.indices) {
                                    val c = diy.candidates.getOrNull(diy.selected)
                                    if (c != null) {
                                        diy.candidates = emptyList()
                                        diy.generatedFor = ""
                                        diy.selected = -1
                                        vm.sendStickerImage(c.bytes, c.template.name)
                                        onSent()
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Text(
                                "发送表情",
                                fontSize = 11.5.sp,
                                color = if (diy.selected in diy.candidates.indices) Color.White else Tokens.InkFaint,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                else -> Column(
                    Modifier.fillMaxSize().padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        if (text.isBlank()) "输入一句台词，自动匹配 6 个模板批量出图" else "点「生成 6 张」或按回车，马上出成品",
                        fontSize = 12.sp,
                        color = Tokens.InkSoft,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (text.isBlank()) "共 ${StickerMaker.templates.size} 套模板：龙图熊猫 · 粉毛举牌 · 猫猫举牌 · 我的意见 · 一巴掌 · 无语流汗 · 微信气泡 · 黑底大字 · 爆炸贴 · 红底黄字"
                        else "会优先套用：" + matched.joinToString(" · ") { it.name },
                        fontSize = 10.sp,
                        color = Tokens.InkFaint
                    )
                }
            }
        }
    }
}
