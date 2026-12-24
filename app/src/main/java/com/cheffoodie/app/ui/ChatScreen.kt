package com.cheffoodie.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cheffoodie.app.AppViewModel
import com.cheffoodie.app.data.ChatCrypto
import com.cheffoodie.app.data.ChatMessage
import com.cheffoodie.app.data.Role
import com.cheffoodie.app.data.StickerSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** 快捷招呼语：日常聊天大量是固定表达，点一下比打一行字快 */
private val QUICK_PHRASES = listOf(
    "今晚想吃什么？",
    "我到家了",
    "辛苦啦",
    "好吃！",
    "还要一碗饭"
)

/** 两条消息隔这么久（或跨天）就插一条居中的时间 */
private const val SEGMENT_GAP_MS = 5 * 60 * 1000L

private sealed interface ChatRow {
    data class Seg(val at: Long) : ChatRow
    data class Msg(val m: ChatMessage) : ChatRow
}

@Composable
fun ChatScreen(vm: AppViewModel) {
    val isChef = vm.role == Role.CHEF
    val otherName = if (isChef) "吃货" else (vm.kitchen.chefName.ifBlank { "厨神" })
    val draft = vm.chatDraft
    var panel by remember { mutableStateOf("") }        // "" / "emoji" / "sticker"
    var showQuick by remember { mutableStateOf(vm.chatQuick) }
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val chatFocus = remember { MutableInteractionSource() }
    val chatFocused by chatFocus.collectIsFocusedAsState()
    val chatScope = rememberCoroutineScope()
    // 长按图片/表情包 → 保存到系统相册；全屏看图里的「保存到本地」也走这里
    val gallerySave = rememberGallerySaver { ok -> vm.notifySaved(ok) }
    val saveMsgImage: (ChatMessage) -> Unit = { m ->
        val path = m.photo
        if (path == null) {
            vm.notifySaved(false)
        } else {
            chatScope.launch {
                val bytes = withContext(Dispatchers.IO) {
                    StickerSaver.fetchChatPhotoBytes(vm.photoUrl(path), vm.chatPhotoKey(), vm.kitchen.code)
                }
                if (bytes == null || bytes.isEmpty()) {
                    vm.notifySaved(false)
                } else {
                    val label = if (m.isStickerImage) m.stickerLabel.ifBlank { "表情包" } else "聊天图片"
                    gallerySave(bytes, label, StickerSaver.mimeOfBytes(bytes))
                }
            }
        }
    }

    val pickImage = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri -> if (uri != null) vm.sendImageFromUri(uri) }

    LaunchedEffect(Unit) { vm.refreshChat() }
    val rows = remember(vm.chat) { buildRows(vm.chat) }
    // 发送后列表会往上跑：根因是 rows 里夹了时间分段，vm.chat.lastIndex 已经不是最后一行。
    // 以 rows 的真实末行索引为准；用最后一条消息 id 当 key，避免分段插入时漏滚。
    val lastRowKey = rows.lastOrNull()?.let { r ->
        when (r) { is ChatRow.Msg -> r.m.id; is ChatRow.Seg -> "seg-${r.at}" }
    }
    LaunchedEffect(lastRowKey) {
        if (rows.isNotEmpty()) listState.animateScrollToItem(rows.lastIndex)
    }

    val panelOpen = panel.isNotEmpty()
    // 点输入框开始打字：收起表情面板，别让面板和键盘一起把聊天记录挤没
    LaunchedEffect(chatFocused) { if (chatFocused) panel = "" }
    // 键盘弹出时窗口变矮，列表默认还停在原来的锚点，最后几条就被键盘挡住了。
    // 等 insets 生效后再滚回末行（键盘动画期间补一次），最近的消息始终露在键盘上方。
    LaunchedEffect(imeVisible) {
        if (imeVisible && rows.isNotEmpty()) {
            delay(90)
            listState.scrollToItem(rows.lastIndex)
            delay(240)
            listState.scrollToItem(rows.lastIndex)
        }
    }
    // 输入框换行 / 变高时列表继续贴底
    LaunchedEffect(draft.length) {
        if (imeVisible && rows.isNotEmpty() && panel.isEmpty()) {
            delay(40)
            listState.scrollToItem(rows.lastIndex)
        }
    }

    Column(Modifier.fillMaxSize().background(Tokens.Cream)) {
        AppTopBar(
            title = "打个招呼",
            onBack = { vm.pop() },
            subtitle = if (vm.kitchen.code.isBlank()) "还没进厨房" else "和 $otherName 说句话 · 端到端加密",
            right = {
                // 拍一拍：不打扰正文，只留一行「拍了拍」
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Tokens.SurfaceWarm)
                        .clickable { vm.sendNudge() },
                    contentAlignment = Alignment.Center
                ) { GlyphIcon(Glyph.Hand, Tokens.Tomato, size = 20.dp) }
            }
        )

        // 在面板里打字时（搜表情 / 合成表情），键盘 + 面板已占满屏幕，聊天记录先让位给面板（同微信）
        if (!(panelOpen && imeVisible)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (vm.chat.isEmpty()) {
                EmptyState(
                    title = if (vm.chatLoading) "正在翻聊天记录" else "还没说过话",
                    desc = if (vm.chatLoading) "稍等一下" else "发一句「今晚想吃什么」，比在菜单里猜快得多"
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(rows, key = { _, r ->
                        when (r) {
                            is ChatRow.Seg -> "seg-${r.at}"
                            is ChatRow.Msg -> r.m.id
                        }
                    }) { i, r ->
                        when (r) {
                            is ChatRow.Seg -> TimeDivider(r.at)
                            is ChatRow.Msg -> {
                                val m = r.m
                                when {
                                    m.isNudge -> NudgeLine(m, vm.myName, otherName)
                                    else -> Bubble(
                                        msg = m,
                                        // 一串连着的消息只在最后一条下面标时间，每条都标太吵
                                        // 单独一条的时间已经由上面的分段说了，别重复标一遍
                                        showTime = (i == rows.lastIndex || rows[i + 1] is ChatRow.Seg) &&
                                            (i == 0 || rows[i - 1] !is ChatRow.Seg),
                                        mine = m.from == vm.myName,
                                        otherName = otherName,
                                        photoUrl = { p -> vm.photoUrl(p) },
                                        photoKey = { vm.chatPhotoKey() },
                                        kitchenCode = vm.kitchen.code,
                                        onRetry = { vm.retryChat(m.id) },
                                        onQuote = { vm.setReply(m) },
                                        onCopy = { clipboard.setText(AnnotatedString(m.text)) },
                                        onNudge = { vm.sendNudge() },
                                        onSaveImage = { saveMsgImage(m) },
                                        stickerFaved = m.isStickerImage && m.photo != null &&
                                            vm.favoriteStickers.any { it.key == "chat:${m.photo}" },
                                        onToggleStickerFav = { vm.toggleChatStickerFavorite(m) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        }

        // 快捷招呼语：给个小叉，嫌占地方就收起来（设置里也能再打开）；开了面板就让位
        if (showQuick && !panelOpen) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LazyRow(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(QUICK_PHRASES) { p ->
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(Tokens.RPill))
                                .background(Tokens.Surface)
                                .border(1.dp, Tokens.Line, RoundedCornerShape(Tokens.RPill))
                                .clickable { vm.sendText(p) }
                                .padding(horizontal = 13.dp, vertical = 9.dp)
                        ) {
                            Text(p, fontSize = 13.sp, color = Tokens.InkSoft)
                        }
                    }
                }
                Box(
                    Modifier.size(44.dp).clickable {
                        showQuick = false
                        vm.toggleChatQuick(false)
                    },
                    contentAlignment = Alignment.Center
                ) { GlyphIcon(Glyph.Close, Tokens.InkFaint, size = 14.dp) }
            }
        } else if (!panelOpen) {
            Box(
                Modifier.fillMaxWidth().clickable {
                    showQuick = true
                    vm.toggleChatQuick(true)
                }.padding(vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("展开常用语", fontSize = 11.sp, color = Tokens.InkFaint)
            }
        }

        // 引用条：挂在输入框上方，发出去就带上
        vm.replyTarget?.let { target ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Tokens.SurfaceWarm)
                    .padding(start = 10.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .width(2.dp)
                        .height(26.dp)
                        .background(Tokens.Tomato, RoundedCornerShape(1.dp))
                )
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "回复 ${target.from.ifBlank { otherName }}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Tokens.Tomato
                    )
                    Text(
                        previewOf(target),
                        fontSize = 11.5.sp,
                        color = Tokens.InkFaint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    Modifier.size(36.dp).clickable { vm.setReply(null) },
                    contentAlignment = Alignment.Center
                ) { GlyphIcon(Glyph.Close, Tokens.InkFaint, size = 14.dp) }
            }
        }

        // 表情 / 表情包 / 合成表情 面板
        if (panelOpen) {
            StickerPanel(
                vm = vm,
                mode = panel,
                onMode = { panel = it },
                onEmoji = { e -> if (draft.length < 490) vm.chatDraft = draft + e },
                onClose = { panel = "" },
                initialQuery = draft.trim(),
                // 键盘没出来时固定高度；在面板里打字时占满键盘以上的全部空间，内容可滚动也不被遮
                modifier = if (imeVisible) Modifier.weight(1f) else Modifier.height(380.dp)
            )
        }

        // 输入区：相机 + 输入框 + 表情 + 发送
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Tokens.SurfaceWarm)
                    .clickable { pickImage.launch("image/*") },
                contentAlignment = Alignment.Center
            ) { GlyphIcon(Glyph.Camera, Tokens.InkSoft, size = 20.dp) }

            Spacer(Modifier.width(8.dp))

            Box(Modifier.weight(1f)) {
                AppField(
                    value = draft,
                    onValueChange = { if (it.length <= 500) vm.chatDraft = it },
                    placeholder = "说点什么…（可换行）",
                    singleLine = false,
                    maxLines = 5,
                    textSize = 15,
                    interaction = chatFocus
                )
            }

            Spacer(Modifier.width(6.dp))

            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (panel.isNotEmpty()) Tokens.RedSoft else Color.Transparent)
                    .clickable {
                        // 开面板前先把键盘收掉，不然键盘 + 面板一起顶着，聊天记录只剩一条缝
                        focusManager.clearFocus()
                        panel = if (panel.isEmpty()) "sticker" else ""
                    },
                contentAlignment = Alignment.Center
            ) { GlyphIcon(Glyph.Smile, if (panel.isNotEmpty()) Tokens.Tomato else Tokens.InkSoft, size = 21.dp) }

            Spacer(Modifier.width(4.dp))

            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (draft.isBlank()) Tokens.SurfaceDeep else Tokens.Tomato)
                    .clickable(enabled = draft.isNotBlank()) {
                        vm.sendText(draft)
                        vm.chatDraft = ""
                        panel = ""
                    },
                contentAlignment = Alignment.Center
            ) {
                GlyphIcon(
                    Glyph.Share,
                    if (draft.isBlank()) Tokens.InkFaint else Color.White,
                    size = 19.dp
                )
            }
        }
    }
}

// ---------- 时间分段 ----------

private fun buildRows(list: List<ChatMessage>): List<ChatRow> {
    val out = ArrayList<ChatRow>(list.size + 8)
    var prev: ChatMessage? = null
    for (m in list) {
        val p = prev
        if (p == null || m.at - p.at >= SEGMENT_GAP_MS || !sameDay(p.at, m.at)) {
            out += ChatRow.Seg(m.at)
        }
        out += ChatRow.Msg(m)
        prev = m
    }
    return out
}

private fun sameDay(a: Long, b: Long): Boolean {
    val ca = Calendar.getInstance().apply { timeInMillis = a }
    val cb = Calendar.getInstance().apply { timeInMillis = b }
    return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) &&
        ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
}

/** 钉钉那种：隔得久了给一条居中的时间，扫一眼就知道哪句是哪个时段说的 */
@Composable
private fun TimeDivider(at: Long) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        Box(
            Modifier
                .clip(RoundedCornerShape(Tokens.RPill))
                .background(Tokens.SurfaceDeep)
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text(fmtSegment(at), fontSize = 10.5.sp, color = Tokens.InkFaint)
        }
    }
}

private fun fmtSegment(at: Long): String {
    if (at <= 0L) return ""
    val now = System.currentTimeMillis()
    val hm = SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(at))
    if (sameDay(now, at)) return hm
    val yest = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }.timeInMillis
    if (sameDay(yest, at)) return "昨天 $hm"
    return SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(at))
}

// ---------- 拍一拍 ----------

@Composable
private fun NudgeLine(m: ChatMessage, me: String, otherName: String) {
    val who = m.from.ifBlank { otherName }
    val target = if (who == me) otherName else me
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        GlyphIcon(Glyph.Hand, Tokens.InkFaint, size = 13.dp)
        Spacer(Modifier.width(5.dp))
        Text(
            "$who 拍了拍 $target",
            fontSize = 11.sp,
            color = Tokens.InkFaint
        )
    }
}

// ---------- 气泡 ----------

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Bubble(
    msg: ChatMessage,
    showTime: Boolean,
    mine: Boolean,
    otherName: String,
    photoUrl: (String) -> String,
    photoKey: () -> ByteArray?,
    kitchenCode: String,
    onRetry: () -> Unit,
    onQuote: () -> Unit,
    onCopy: () -> Unit,
    onNudge: () -> Unit,
    onSaveImage: () -> Unit,
    stickerFaved: Boolean,
    onToggleStickerFav: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    val failed = msg.state == "FAILED" ||
        (msg.isImage && msg.photo == null && msg.state.isEmpty()) // 旧版本落盘的失败消息没存 state

    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start
    ) {
        Column(
            horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
            modifier = Modifier.widthIn(max = 300.dp)
        ) {
            if (!mine) {
                Text(
                    msg.from.ifBlank { otherName },
                    fontSize = 11.sp,
                    color = Tokens.InkFaint,
                    modifier = Modifier.padding(start = 4.dp, bottom = 3.dp)
                )
            }

            Box {
                when {
                    msg.isSticker -> Text(
                        msg.text,
                        fontSize = 44.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .combinedClickable(
                                onClick = { if (failed) onRetry() },
                                onLongClick = { menu = true }
                            )
                            .padding(4.dp)
                    )

                    // 表情包：整张贴纸直接显示，不套气泡（和微信里发表情包一样）
                    msg.isStickerImage -> Box(
                        Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .combinedClickable(
                                onClick = { if (failed) onRetry() },
                                onLongClick = { menu = true }
                            )
                    ) {
                        ChatPhoto(
                            msg, photoUrl, photoKey, kitchenCode,
                            maxW = 132.dp, maxH = 132.dp, bare = true, onSave = onSaveImage,
                            onLongPress = { menu = true }
                        )
                    }

                    else -> {
                        val shape = RoundedCornerShape(
                            topStart = if (mine) 18.dp else 6.dp,
                            topEnd = if (mine) 6.dp else 18.dp,
                            bottomStart = 18.dp,
                            bottomEnd = 18.dp
                        )
                        Column(
                            Modifier
                                .clip(shape)
                                .background(if (mine) Tokens.Tomato else Tokens.Surface)
                                .then(if (mine) Modifier else Modifier.border(1.dp, Tokens.Line, shape))
                                .combinedClickable(
                                    onClick = { if (failed) onRetry() },
                                    onLongClick = { menu = true }
                                )
                        ) {
                            // 引用块：钉钉/微信都这么放，看一眼就知道在接哪句
                            msg.reply?.let { r ->
                                Row(
                                    Modifier
                                        .padding(start = 12.dp, end = 12.dp, top = 9.dp)
                                        .fillMaxWidth()
                                ) {
                                    Box(
                                        Modifier
                                            .width(2.dp)
                                            .height(24.dp)
                                            .background(if (mine) Color.White.copy(alpha = 0.5f) else Tokens.Tomato.copy(alpha = 0.5f))
                                    )
                                    Spacer(Modifier.width(7.dp))
                                    Column {
                                        Text(
                                            r.from.ifBlank { otherName },
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (mine) Color.White.copy(alpha = 0.85f) else Tokens.Tomato
                                        )
                                        Text(
                                            r.preview,
                                            fontSize = 11.sp,
                                            color = if (mine) Color.White.copy(alpha = 0.7f) else Tokens.InkFaint,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            if (msg.isImage) {
                                ChatPhoto(msg, photoUrl, photoKey, kitchenCode, onSave = onSaveImage, onLongPress = { menu = true })
                            } else {
                                Text(
                                    msg.text,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    color = if (mine) Color.White else Tokens.Ink,
                                    fontSize = 15.sp
                                )
                            }
                        }
                    }
                }

                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("引用回复", fontSize = 14.sp) },
                        onClick = { menu = false; onQuote() }
                    )
                    // 图片：聊天拍的图、别人发的图都能存到系统相册
                    if (msg.isImage && msg.photo != null && !failed) {
                        DropdownMenuItem(
                            text = { Text("保存到本地", fontSize = 14.sp) },
                            onClick = { menu = false; onSaveImage() }
                        )
                    }
                    // 表情包消息（热门库 / DIY 合成 / 别人发的）：收进收藏夹，下次直接发
                    if (msg.isStickerImage && msg.photo != null && !failed) {
                        DropdownMenuItem(
                            text = { Text(if (stickerFaved) "取消收藏表情" else "收藏表情", fontSize = 14.sp) },
                            onClick = { menu = false; onToggleStickerFav() }
                        )
                    }
                    if (msg.text.isNotBlank() && !msg.isStickerImage) {
                        DropdownMenuItem(
                            text = { Text("复制", fontSize = 14.sp) },
                            onClick = { menu = false; onCopy() }
                        )
                    }
                    if (!mine) {
                        DropdownMenuItem(
                            text = { Text("拍一拍", fontSize = 14.sp) },
                            onClick = { menu = false; onNudge() }
                        )
                    }
                    if (failed) {
                        DropdownMenuItem(
                            text = { Text("重新发送", fontSize = 14.sp) },
                            onClick = { menu = false; onRetry() }
                        )
                    }
                }
            }

            if (!showTime && !failed) return@Column
            Row(
                Modifier.padding(top = 3.dp, start = 4.dp, end = 4.dp)
                    .then(if (failed) Modifier.clickable { onRetry() } else Modifier),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    when (msg.state) {
                        "SENDING" -> "发送中"
                        "FAILED" -> "没发出去 · 点一下重试"
                        else -> fmtTime(msg.at)
                    },
                    fontSize = 10.sp,
                    color = if (failed) Tokens.Red else Tokens.InkFaint,
                    fontWeight = if (failed) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}

// ---------- 聊天图：下载 → 解密 → 解码 ----------

private val chatPhotoCache = object :
    android.util.LruCache<String, ImageBitmap>(20 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4 / 1024
}

@Composable
private fun ChatPhoto(
    msg: ChatMessage,
    photoUrl: (String) -> String,
    photoKey: () -> ByteArray?,
    kitchenCode: String,
    /** 气泡内最大显示尺寸；表情包贴纸传小一点且 bare=true（不要底色、不圆角裁切） */
    maxW: androidx.compose.ui.unit.Dp = 220.dp,
    maxH: androidx.compose.ui.unit.Dp = 280.dp,
    bare: Boolean = false,
    onSave: (() -> Unit)? = null,
    /** 长按图片/表情：交给外层弹菜单；必须挂在图片自己身上，否则会被内层 clickable 吞掉，长按只会打开大图 */
    onLongPress: (() -> Unit)? = null
) {
    val path = msg.photo
    var zoom by remember { mutableStateOf(false) }
    val bmp by produceState<ImageBitmap?>(path?.let { chatPhotoCache.get(it) }, path) {
        if (path != null && value == null) {
            value = withContext(kotlinx.coroutines.Dispatchers.IO) {
                loadChatPhoto(photoUrl(path), photoKey(), kitchenCode)
            }
            value?.let { chatPhotoCache.put(path, it) }
        }
    }
    val image = bmp
    when {
        path == null -> Box(
            Modifier
                .width(if (bare) 118.dp else 200.dp)
                .heightIn(min = if (bare) 92.dp else 120.dp, max = if (bare) 118.dp else 240.dp)
                .background(Tokens.SurfaceWarm, RoundedCornerShape(if (bare) 12.dp else 0.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (msg.state == "SENDING") "表情上传中…" else "表情没发出去\n点一下重试",
                fontSize = 11.sp,
                color = Tokens.InkFaint,
                textAlign = TextAlign.Center
            )
        }

        image == null -> Box(
            Modifier
                .width(if (bare) 118.dp else 200.dp)
                .height(if (bare) 100.dp else 150.dp)
                .background(Tokens.SurfaceWarm, RoundedCornerShape(if (bare) 12.dp else 0.dp)),
            contentAlignment = Alignment.Center
        ) { Text("表情加载中…", fontSize = 11.sp, color = Tokens.InkFaint) }

        else -> {
            // 按原图比例给尺寸：固定 200×240 会把宽图裁成方块，菜拍了一半就没了
            val ratio = image.width.toFloat() / image.height.coerceAtLeast(1).toFloat()
            var w = maxW
            var h = w / ratio
            if (h > maxH) {
                h = maxH
                w = h * ratio
            }
            androidx.compose.foundation.Image(
                bitmap = image,
                contentDescription = if (bare) "表情包，点一下看大图" else "聊天图片，点一下看大图",
                modifier = Modifier.size(w, h).clip(RoundedCornerShape(if (bare) 12.dp else 0.dp)).then(
                    if (onLongPress != null) Modifier.combinedClickable(onClick = { zoom = true }, onLongClick = onLongPress)
                    else Modifier.clickable { zoom = true }
                ),
                contentScale = ContentScale.Crop
            )
            if (zoom) {
                PhotoZoom(path ?: "", image, photoUrl, photoKey, kitchenCode, onSave = onSave, onClose = { zoom = false })
            }
        }
    }
}

private fun loadChatPhoto(url: String, key: ByteArray?, code: String, sample: Int = 2): ImageBitmap? = runCatching {
    val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
    conn.connectTimeout = 8000
    conn.readTimeout = 12000
    val raw = conn.inputStream.use { it.readBytes() }
    // 新图是密文，旧图是明文：解不开就按原样解码，别让历史图片变成一块灰
    val bytes = if (key != null) ChatCrypto.openBytes(raw, key, code) ?: raw else raw
    android.graphics.BitmapFactory.decodeByteArray(
        bytes, 0, bytes.size, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
    )?.asImageBitmap()
}.getOrNull()

/** 点聊天里的图 → 全屏看大图；先拿缩略图顶着，高清版解开就替换，点任意处关闭 */
@Composable
private fun PhotoZoom(
    path: String,
    thumb: ImageBitmap,
    photoUrl: (String) -> String,
    photoKey: () -> ByteArray?,
    kitchenCode: String,
    onSave: (() -> Unit)? = null,
    onClose: () -> Unit
) {
    val full by produceState<ImageBitmap?>(null, path) {
        value = withContext(kotlinx.coroutines.Dispatchers.IO) {
            loadChatPhoto(photoUrl(path), photoKey(), kitchenCode, sample = 1)
        }
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0xFF101010).copy(alpha = 0.96f))
                .clickable { onClose() },
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.foundation.Image(
                bitmap = full ?: thumb,
                contentDescription = "大图",
                modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 36.dp),
                contentScale = ContentScale.Fit
            )
            Column(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (onSave != null) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(Tokens.RPill))
                            .background(Color.White.copy(alpha = 0.16f))
                            .clickable { onSave() }
                            .padding(horizontal = 18.dp, vertical = 9.dp)
                    ) {
                        Text("↓ 保存到本地", fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(10.dp))
                }
                Text(
                    if (full == null) "点空白处关闭 · 正在加载高清…" else "点空白处关闭",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.8f)
                )
            }
        }
    }
}

private fun previewOf(m: ChatMessage): String = when {
    m.isStickerImage -> "［表情包］"
    m.isImage -> "［图片］"
    m.isNudge -> "拍了拍"
    m.isSticker -> "［表情］ ${m.text}"
    else -> m.text
}

private fun fmtTime(at: Long): String {
    if (at <= 0L) return ""
    val now = System.currentTimeMillis()
    if (sameDay(now, at)) return SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(at))
    return SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(at))
}
