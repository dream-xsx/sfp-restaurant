package com.cheffoodie.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.cheffoodie.app.AppViewModel
import com.cheffoodie.app.Route
import com.cheffoodie.app.data.ChatNotifier
import com.cheffoodie.app.data.KeepAlive
import com.cheffoodie.app.data.Role
import kotlinx.coroutines.withTimeoutOrNull

/** 长按解锁开发者选项需要按住多久 */
private const val HOLD_MS = 5000


@Composable
fun MeScreen(vm: AppViewModel) {
    var editing by remember { mutableStateOf(false) }
    var nameDraft by remember { mutableStateOf(vm.nick) }
    var confirmReset by remember { mutableStateOf(false) }
    var showServer by remember { mutableStateOf(false) }
    var showPass by remember { mutableStateOf(false) }
    var backupMsg by remember { mutableStateOf("") }

    // Release 发布：选本地的 public 包上传
    var repoDraft by remember { mutableStateOf(vm.githubRepo) }
    var tokenDraft by remember { mutableStateOf("") }
    var tagDraft by remember { mutableStateOf("v${com.cheffoodie.app.BuildConfig.VERSION_NAME}") }
    var apkUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var apkName by remember { mutableStateOf("") }
    val apkPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            apkUri = uri
            apkName = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                ?: "sfp-restaurant.apk"
        }
    }


    // 备份导出/恢复都走系统文件选择器，用户可以存到网盘或电脑
    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            val ok = vm.exportVaultTo(uri)
            backupMsg = if (ok) "备份已导出" else "导出失败：先设一个口令"
        }
    }
    val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val list = vm.importVaultFrom(uri)
            backupMsg = if (list == null) "打不开：口令不对或文件损坏"
            else "恢复 ${vm.mergeImported(list)} 条消息"
        }
    }
    var serverDraft by remember { mutableStateOf(vm.serverUrl) }
    // 开发者选项平时不露头：按住底部那行版本信息满 5 秒才解锁，已经开着就一直显示
    var devUnlocked by remember { mutableStateOf(vm.devMode) }
    val clipboard = LocalClipboardManager.current
    val isChef = vm.role == Role.CHEF

    Column(
        Modifier
            .fillMaxSize()
            .background(Tokens.Cream)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
    ) {
        AppTopBar(
            title = "我的",
            onBack = { vm.root(if (isChef) Route.ChefHome else Route.Menu) }
        )

        Spacer(Modifier.height(6.dp))

        SoftCard(Modifier.fillMaxWidth(), padding = 18.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(60.dp).clip(CircleShape).background(Tokens.Tomato), contentAlignment = Alignment.Center) {
                    Text(vm.nick.take(1).ifBlank { "我" }, color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    if (!editing) {
                        Text(
                            vm.nick.ifBlank { "还没起名" },
                            style = MaterialTheme.typography.headlineSmall,
                            color = Tokens.Ink
                        )
                    } else {
                        AppField(
                            nameDraft,
                            { nameDraft = it.take(12) },
                            "你的名字",
                            Modifier.fillMaxWidth(),
                            textSize = 15
                        )
                    }
                    Spacer(Modifier.height(5.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Tag(
                            if (isChef) "厨神" else "吃货",
                            if (isChef) Tokens.TomatoDeep else Tokens.Green,
                            if (isChef) Tokens.SurfaceDeep else Tokens.GreenSoft
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("厨房 ${vm.kitchen.code}", fontSize = 12.sp, color = Tokens.InkFaint)
                    }
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Tokens.SurfaceWarm)
                        .clickable {
                            if (editing) {
                                vm.updateNick(nameDraft)
                                vm.renameKitchen(nameDraft)
                            } else {
                                nameDraft = vm.nick
                            }
                            editing = !editing
                        }
                        .padding(horizontal = 13.dp, vertical = 9.dp)
                ) {
                    Text(
                        if (editing) "保存" else "改名",
                        color = Tokens.Tomato,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        SoftCard(Modifier.fillMaxWidth(), padding = 0.dp, onClick = { vm.push(Route.Arcade) }) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    ARCADE_GAMES.forEach { g ->
                        Box(
                            Modifier
                                .size(27.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(g.accent.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            GameMark(g.id, 20.dp)
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "小游戏",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Tokens.Ink
                    )
                    Text(
                        "厨房榜",
                        fontSize = 11.sp,
                        color = Tokens.InkFaint
                    )
                }
                GlyphIcon(Glyph.Chevron, Tokens.InkFaint, size = 18.dp)
            }
        }

        Spacer(Modifier.height(18.dp))

        if (isChef) {
            var showPassHere by remember { mutableStateOf(false) }
            SoftCard(Modifier.fillMaxWidth(), color = Color(0xFFFFF3E7), elevation = 0.dp) {
                Text("厨房口令", fontSize = 11.5.sp, color = Tokens.InkSoft)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (vm.pass.isBlank()) "本机没记住"
                        else if (showPassHere) vm.pass else "•".repeat(vm.pass.length.coerceAtMost(10)),
                        color = Tokens.TomatoDeep,
                        fontSize = if (showPassHere) 22.sp else 26.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = if (showPassHere) 0.5.sp else 4.sp,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (vm.pass.isNotBlank()) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White)
                                .clickable { showPassHere = !showPassHere }
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Text(
                                if (showPassHere) "藏起来" else "看一眼",
                                color = Tokens.InkSoft, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(Tokens.Tomato)
                                .clickable { clipboard.setText(AnnotatedString(vm.pass)) }
                                .padding(horizontal = 14.dp, vertical = 9.dp)
                        ) { Text("复制", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
        }

        SectionTitle("设置")
        Spacer(Modifier.height(10.dp))

        SettingRow(
            title = "云端同步",
            sub = if (vm.connected) "已连接 · 两台手机实时互通" else "未连接 · 现在只在本机",
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(if (vm.connected) Tokens.Green else Tokens.InkFaint, size = 8.dp)
                    Spacer(Modifier.width(7.dp))
                    GlyphIcon(Glyph.Chevron, Tokens.InkFaint, size = 18.dp)
                }
            },
            onClick = { serverDraft = vm.serverUrl; showServer = true }
        )
        Spacer(Modifier.height(9.dp))
        SettingRow(
            title = "提示音",
            sub = if (vm.soundOn) "下单、接单、拒单都有声音" else "静音，只看横幅",
            trailing = {
                Switch(
                    checked = vm.soundOn,
                    onCheckedChange = { vm.toggleSound() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = Tokens.Tomato,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = Color(0xFFE2D3C6),
                        uncheckedBorderColor = Color.Transparent
                    )
                )
            }
        )
        Spacer(Modifier.height(9.dp))
        SettingRow(
            title = "做菜过程",
            sub = if (vm.cookGame) "已开启 · 一步步做，对方能看着" else "关闭 · 接单一键到出餐",
            trailing = {
                Switch(
                    checked = vm.cookGame,
                    onCheckedChange = { vm.toggleCookGame(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = Tokens.Caramel,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = Color(0xFFE2D3C6),
                        uncheckedBorderColor = Color.Transparent
                    )
                )
            }
        )
        Spacer(Modifier.height(9.dp))
        SettingRow(
            title = "消息通知",
            sub = if (vm.chatNotify) "后台也会守着 · 有消息在通知栏提醒" else "关闭 · 只有打开 App 才看到新消息",
            trailing = {
                Switch(
                    checked = vm.chatNotify,
                    onCheckedChange = { vm.toggleChatNotify(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = Tokens.Green,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = Color(0xFFE2D3C6),
                        uncheckedBorderColor = Color.Transparent
                    )
                )
            }
        )
        if (vm.chatNotify) {
            Spacer(Modifier.height(9.dp))
            NotifyHealthCard()
        }
        Spacer(Modifier.height(9.dp))
        SettingRow(
            title = "常用语",
            sub = if (vm.chatQuick) "聊天页上方显示一排快捷招呼语" else "已收起 · 聊天页更干净",
            trailing = {
                Switch(
                    checked = vm.chatQuick,
                    onCheckedChange = { vm.toggleChatQuick(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = Tokens.Caramel,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = Color(0xFFE2D3C6),
                        uncheckedBorderColor = Color.Transparent
                    )
                )
            }
        )
        Spacer(Modifier.height(9.dp))
        SettingRow(
            title = "厨房口令",
            sub = when {
                vm.kitchen.hasPass -> "就是这间房的门牌 · 对方输同一句进来，备份也用它加密"
                else -> "还没设 · 这间房还没有门牌"
            },
            trailing = { GlyphIcon(Glyph.Chevron, Tokens.InkFaint, size = 18.dp) },
            onClick = { showPass = true }
        )
        if (devUnlocked || vm.devMode) {
            Spacer(Modifier.height(9.dp))
            SettingRow(
                title = "开发模式",
                sub = if (vm.devMode) "已开启 · 改动先攒本机，点「同步」才上云" else "默认关闭 · 不影响日常使用",
                trailing = {
                    Switch(
                        checked = vm.devMode,
                        onCheckedChange = { vm.toggleDevMode(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Tokens.InkSoft,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = Color(0xFFE2D3C6),
                            uncheckedBorderColor = Color.Transparent
                        )
                    )
                }
            )
            if (vm.devMode) {
                Spacer(Modifier.height(9.dp))
                SettingRow(
                    title = "菜品照片上传云端",
                    sub = if (vm.cloudPhotos) {
                        "开启 · 同步时会一起传上去"
                    } else {
                        "关闭 · 照片只留在这台手机，对端看到插画"
                    },
                    trailing = {
                        Switch(
                            checked = vm.cloudPhotos,
                            onCheckedChange = { vm.toggleCloudPhotos(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = Tokens.Green,
                                uncheckedThumbColor = Color.White,
                                uncheckedTrackColor = Color(0xFFE2D3C6),
                                uncheckedBorderColor = Color.Transparent
                            )
                        )
                    }
                )
                Spacer(Modifier.height(12.dp))
                DevSyncCard(vm)
                Spacer(Modifier.height(12.dp))
                UsageCard(vm)
                Spacer(Modifier.height(12.dp))
                BackupCard(
                    vm = vm,
                    msg = backupMsg,
                    onExport = { exportLauncher.launch("sfp-chat-${vm.kitchen.code}.sfpvault") },
                    onImport = { importLauncher.launch(arrayOf("*/*")) }
                )
                Spacer(Modifier.height(12.dp))
                // 「填 PAT 直接发 GitHub Release」只留给 debug 包：
                // 正式版用户用不到这块，而 token 存在手机上只是白白多一个风险面。
                if (com.cheffoodie.app.BuildConfig.DEBUG) {
                    ReleaseCard(
                        vm = vm,
                        repo = repoDraft,
                        onRepo = { repoDraft = it },
                        token = tokenDraft,
                        onToken = { tokenDraft = it },
                        tag = tagDraft,
                        onTag = { tagDraft = it },
                        apkName = apkName,
                        onPick = { apkPicker.launch(arrayOf("*/*")) },
                        onSave = { vm.saveReleaseConfig(repoDraft, tokenDraft); tokenDraft = "" },
                        onPublish = {
                            val u = apkUri
                            if (u == null) vm.releaseHint("先选一个 APK 文件")
                            else {
                                vm.saveReleaseConfig(repoDraft, tokenDraft)
                                tokenDraft = ""
                                vm.publishRelease(tagDraft, "sfp餐馆 $tagDraft", "手机上直接发的版本", u, apkName)
                            }
                        }
                    )
                }
            }
        }
        Spacer(Modifier.height(9.dp))
        SettingRow(
            title = "换个角色",
            sub = if (isChef) "切成吃货，看看菜单长什么样" else "切成厨神，去接单",
            trailing = { GlyphIcon(Glyph.Chevron, Tokens.InkFaint, size = 18.dp) },
            onClick = {
                vm.pickRole(if (isChef) Role.FOODIE else Role.CHEF)
            }
        )
        Spacer(Modifier.height(9.dp))
        SettingRow(
            title = "退出厨房",
            sub = "回到角色选择，数据还在",
            trailing = { GlyphIcon(Glyph.Chevron, Tokens.InkFaint, size = 18.dp) },
            onClick = { vm.backToRolePick() }
        )
        Spacer(Modifier.height(9.dp))
        SettingRow(
            title = "清空所有数据",
            sub = "菜品、订单、厨房记录全部删除",
            tone = Tokens.Red,
            trailing = { GlyphIcon(Glyph.Trash, Tokens.Red, size = 18.dp) },
            onClick = { confirmReset = true }
        )

        Spacer(Modifier.height(24.dp))
        Text(
            "sfp餐馆 · v${com.cheffoodie.app.BuildConfig.VERSION_NAME}\n一份菜，两个人，一顿饭。",
            fontSize = 11.5.sp,
            color = Tokens.InkFaint,
            lineHeight = 18.sp,
            modifier = Modifier
                .fillMaxWidth()
                // 开发者选项的唯一入口：按住这行版本信息满 5 秒。
                // 不给进度条、不给震动 —— 界面上不该有任何东西暗示这里能按。
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            // 按满 5 秒就解锁；中途松手 tryAwaitRelease 正常返回，什么也不发生。
                            // 不用 delay + launch：这块的 receiver 不是 CoroutineScope，拿超时更干净。
                            val held = withTimeoutOrNull(HOLD_MS.toLong()) { tryAwaitRelease() }
                            if (held == null) devUnlocked = true
                        }
                    )
                },
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        Spacer(Modifier.height(40.dp))
    }

    if (showPass) {
        PassSheet(vm) { showPass = false }
    }

    if (showServer) {
        AlertDialog(
            onDismissRequest = { showServer = false },
            title = { Text("云端服务器", color = Tokens.Ink) },
            text = {
                Column {
                    Text(
                        "两台手机要连同一个地址才能互相收单。默认已经填好，换环境时才需要改。",
                        color = Tokens.InkSoft,
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(12.dp))
                    AppField(serverDraft, { serverDraft = it }, "https://…/?sharecode=…", Modifier.fillMaxWidth(), textSize = 13)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.setServer(serverDraft)
                    showServer = false
                }) { Text("保存", color = Tokens.Tomato, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { showServer = false }) { Text("取消", color = Tokens.InkSoft) }
            },
            containerColor = Color.White
        )
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("清空所有数据？", color = Tokens.Ink) },
            text = { Text("菜品、订单和这间厨房都会消失，无法恢复。", color = Tokens.InkSoft, fontSize = 14.sp) },
            confirmButton = {
                TextButton(onClick = { vm.resetAll(); confirmReset = false }) {
                    Text("清空", color = Tokens.Red, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) {
                    Text("算了", color = Tokens.InkSoft)
                }
            },
            containerColor = Color.White
        )
    }
}

@Composable
private fun SettingRow(
    title: String,
    sub: String,
    tone: Color = Tokens.Ink,
    trailing: @Composable () -> Unit,
    onClick: (() -> Unit)? = null,
    /** 按住满 [HOLD_MS] 才触发；触发后松手不再当成一次点击。单击仍走 onClick */
    onHold: (() -> Unit)? = null
) {
    var progress by remember { mutableFloatStateOf(0f) }
    var holding by remember { mutableStateOf(false) }
    var suppressTap by remember { mutableStateOf(false) }

    LaunchedEffect(holding) {
        if (!holding) {
            progress = 0f
            return@LaunchedEffect
        }
        animate(0f, 1f, animationSpec = tween(HOLD_MS, easing = LinearEasing)) { v, _ -> progress = v }
        if (onHold != null) {
            suppressTap = true
            onHold()
        }
    }

    val gesture = when {
        onHold != null -> Modifier.pointerInput(onHold) {
            detectTapGestures(
                onPress = {
                    holding = true
                    tryAwaitRelease()
                    holding = false
                },
                onTap = {
                    if (suppressTap) suppressTap = false else onClick?.invoke()
                }
            )
        }
        onClick != null -> Modifier.clickable(onClick = onClick)
        else -> Modifier
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Tokens.RBtn))
            .background(Color.White)
            .border(1.dp, Tokens.Line, RoundedCornerShape(Tokens.RBtn))
            .then(gesture)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = tone)
                Spacer(Modifier.height(2.dp))
                Text(sub, style = MaterialTheme.typography.bodySmall, color = Tokens.InkFaint)
            }
            trailing()
        }
        // 长按计时：按住时露出细进度条，松开就归零，不打扰日常
        if (onHold != null && progress > 0f) {
            Spacer(Modifier.height(9.dp))
            Box(
                Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(Tokens.SurfaceWarm)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(progress.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(Tokens.InkSoft)
                )
            }
            Spacer(Modifier.height(5.dp))
            Text(
                if (progress >= 1f) "开发者选项已解锁"
                else "再按住 ${((1f - progress) * (HOLD_MS / 1000f)).toInt() + 1} 秒…",
                fontSize = 10.5.sp,
                color = Tokens.InkSoft
            )
        }
    }
}

/** 开发模式下的手动同步卡片：攒了多少改动、一点全推上去 */
@Composable
private fun DevSyncCard(vm: AppViewModel) {
    val pending = vm.pendingSync
    SoftCard(Modifier.fillMaxWidth(), color = Color(0xFFF6F1EC), elevation = 0.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(Tokens.InkSoft.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) { GlyphIcon(Glyph.Switch, Tokens.InkSoft, size = 17.dp) }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text("同步到云端", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Tokens.Ink)
                Text(
                    when {
                        vm.syncing -> "正在往上推…"
                        pending > 0 -> "有 $pending 处改动还没上云"
                        else -> "本机和云端一致"
                    },
                    fontSize = 11.5.sp,
                    color = if (pending > 0) Tokens.Tomato else Tokens.InkFaint
                )
            }
            Box(
                Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (vm.syncing) Tokens.SurfaceDeep else Tokens.Ink)
                    .clickable(enabled = !vm.syncing) { vm.syncNow() }
                    .padding(horizontal = 16.dp, vertical = 9.dp)
            ) {
                Text(
                    if (vm.syncing) "同步中" else "同步",
                    color = if (vm.syncing) Tokens.InkFaint else Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        Spacer(Modifier.height(9.dp))
        Text(
            "开发模式下改菜、改食材都只落本机，服务端不会跟着抖。点「同步」才把当前菜单、食材和灶台状态整包推上去。",
            fontSize = 11.sp,
            color = Tokens.InkFaint,
            lineHeight = 16.sp
        )
    }
}


/** 设置/修改厨房口令。口令同时是备份加密的密钥源，所以只在本机存密文 */
@Composable
private fun PassSheet(vm: AppViewModel, onClose: () -> Unit) {
    var oldPass by remember { mutableStateOf("") }
    var newPass by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val has = vm.kitchen.hasPass

    BottomPanel(onDismiss = onClose) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp)) {
            Spacer(Modifier.height(10.dp))
            Text(
                if (has) "换一句口令" else "给厨房上把锁",
                style = MaterialTheme.typography.headlineSmall,
                color = Tokens.Ink
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "这句话就是门牌：对方用同一句找到这间厨房，聊天备份也拿它加密。换了之后，他手机上的旧口令就进不来了，记得同步告诉他。",
                style = MaterialTheme.typography.bodySmall,
                color = Tokens.InkFaint,
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(16.dp))

            if (has) {
                AppField(oldPass, { oldPass = it; err = "" }, "现在的口令")
                Spacer(Modifier.height(10.dp))
            }
            AppField(newPass, { if (it.codePointCount(0, it.length) <= 20) { newPass = it; err = "" } },
                "新口令（最多 20 个字符）")

            Spacer(Modifier.height(8.dp))
            Text("${newPass.codePointCount(0, newPass.length)} / 20", fontSize = 11.sp, color = Tokens.InkFaint)
            if (err.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(err, color = Tokens.Red, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }

            Spacer(Modifier.height(16.dp))
            PrimaryButton(
                text = if (busy) "正在保存…" else if (has) "换掉它" else "上锁",
                enabled = newPass.isNotBlank() && !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                busy = true
                vm.changeKitchenPass(newPass, oldPass) { ok, msg ->
                    busy = false
                    if (ok) onClose() else err = msg
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "忘了口令等于换个厨房：云端只存哈希，谁也找不回来。",
                fontSize = 11.sp,
                color = Tokens.InkFaint
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}

/** 开发模式下的额度面板：全是服务端自统计，不假装知道平台配额 */
@Composable
private fun UsageCard(vm: AppViewModel) {
    val u = vm.usage
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.refreshUsage() }

    SoftCard(Modifier.fillMaxWidth(), padding = 14.dp, elevation = 0.dp, color = Color.White, borderColor = Tokens.Line) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("云端用量", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = Tokens.Ink)
            Spacer(Modifier.weight(1f))
            if (vm.usageLoading) {
                Text("读取中…", fontSize = 12.sp, color = Tokens.InkFaint)
            } else {
                Text("刷新", fontSize = 12.5.sp, color = Tokens.Tomato, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(Tokens.RChip)).clickable { vm.refreshUsage() }
                        .padding(horizontal = 8.dp, vertical = 4.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        if (u == null) {
            Text("没读到数据，检查一下云端连接", fontSize = 12.5.sp, color = Tokens.InkFaint)
        } else {
            UsageRow("整个数据文件", bytesText(u.dataBytes) + "（含所有厨房）")
            UsageRow("这间厨房", bytesText(u.kitchenBytes))
            UsageRow("聊天图片", bytesText(u.photoBytes) + " · ${u.photoCount} 张")
            UsageRow("溢出归档", bytesText(u.archiveBytes))
            UsageRow("聊天条数", "${u.chatCount} 条（文件内保留 ${u.keptInFile}）")
            UsageRow("今日请求", "${u.requestsToday} 次")
            UsageRow("按当前节奏", "一年约 ${bytesText(u.estChatYearBytes)} 聊天")
        }
    }
}

@Composable
private fun UsageRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, fontSize = 12.5.sp, color = Tokens.InkSoft)
        Spacer(Modifier.weight(1f))
        Text(value, fontSize = 12.5.sp, color = Tokens.Ink, fontWeight = FontWeight.Medium)
    }
}

/** 加密压缩备份：导出到任选目录，恢复时按 id 合并 */
@Composable
private fun BackupCard(vm: AppViewModel, msg: String, onExport: () -> Unit, onImport: () -> Unit) {
    SoftCard(Modifier.fillMaxWidth(), padding = 14.dp, elevation = 0.dp, color = Color.White, borderColor = Tokens.Line) {
        Text("聊天备份", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = Tokens.Ink)
        Spacer(Modifier.height(12.dp))
        Row {
            Box(Modifier.weight(1f)) {
                SecondaryButton(text = "导出备份", modifier = Modifier.fillMaxWidth(), onClick = onExport)
            }
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                SecondaryButton(text = "从备份恢复", modifier = Modifier.fillMaxWidth(), onClick = onImport)
            }
        }
        if (msg.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(msg, fontSize = 12.sp, color = Tokens.Green, fontWeight = FontWeight.Medium)
        }
        if (vm.pass.isBlank()) {
            Spacer(Modifier.height(8.dp))
            Text("还没有口令，导出前先在上面设一句。", fontSize = 11.sp, color = Tokens.Caramel)
        }
    }
}

private fun bytesText(b: Long): String = when {
    b >= 1024L * 1024 -> String.format("%.1f MB", b / 1048576.0)
    b >= 1024L -> String.format("%.1f KB", b / 1024.0)
    else -> "$b B"
}

/** 开发者模式里的发布面板：填 PAT、选 public 包、传给 GitHub Release */
@Composable
private fun ReleaseCard(
    vm: AppViewModel,
    repo: String,
    onRepo: (String) -> Unit,
    token: String,
    onToken: (String) -> Unit,
    tag: String,
    onTag: (String) -> Unit,
    apkName: String,
    onPick: () -> Unit,
    onSave: () -> Unit,
    onPublish: () -> Unit
) {
    SoftCard(Modifier.fillMaxWidth(), padding = 14.dp, elevation = 0.dp, color = Color.White, borderColor = Tokens.Line) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("发 Release", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = Tokens.Ink)
            Spacer(Modifier.weight(1f))
            if (vm.hasGithubToken) Tag("令牌已存", Tokens.Green, Tokens.GreenSoft)
        }
        Spacer(Modifier.height(6.dp))

        // 最要命的一条：自用包里编进了真实云端地址，传上去等于公开
        if (com.cheffoodie.app.BuildConfig.DEFAULT_SERVER.isNotBlank()) {
            Text(
                "注意：当前这个包内编了云端地址，不能公开上传。要发版请用 cloud.server 留空的 public 包。",
                fontSize = 11.5.sp,
                color = Tokens.Red,
                lineHeight = 17.sp
            )
            Spacer(Modifier.height(10.dp))
        }

        AppField(repo, onRepo, "仓库名，如 dream-xsx/sfp-restaurant", textSize = 13)
        Spacer(Modifier.height(8.dp))
        AppField(token, onToken, if (vm.hasGithubToken) "令牌已保存，要换再填" else "细粒度 PAT（只给 Contents 读写）", textSize = 13)
        Spacer(Modifier.height(8.dp))
        AppField(tag, onTag, "v1.2.0", textSize = 13)
        Spacer(Modifier.height(12.dp))
        Row {
            Box(Modifier.weight(1f)) {
                SecondaryButton(
                    text = if (apkName.isBlank()) "选 APK" else apkName,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onPick
                )
            }
            Spacer(Modifier.width(10.dp))
            Box(Modifier.width(92.dp)) {
                SecondaryButton(text = "存配置", modifier = Modifier.fillMaxWidth(), onClick = onSave)
            }
        }
        Spacer(Modifier.height(10.dp))
        PrimaryButton(
            text = when {
                vm.releaseBusy -> "正在发…"
                else -> "发布到 GitHub"
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !vm.releaseBusy
        ) { onPublish() }

        if (vm.releaseMsg.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                vm.releaseMsg,
                fontSize = 11.5.sp,
                color = if (vm.releaseMsg.startsWith("已发布")) Tokens.Green else Tokens.InkSoft,
                lineHeight = 16.sp
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "令牌用系统 Keystore 加密后存在本机，不进代码也不进日志。建议给它 30 天过期。",
            fontSize = 11.sp,
            color = Tokens.InkFaint,
            lineHeight = 16.sp
        )
    }
}

/**
 * 后台通知体检卡：开着消息通知时显示在开关下面。
 * 系统通知权限被关、通知渠道被调成静默、或没给「忽略电池优化」时，
 * 光开着 App 里的开关还是收不到后台提醒 —— 这里把原因和去处理的按钮直接摆出来。
 */
@Composable
private fun NotifyHealthCard() {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var reason by remember { mutableStateOf(ChatNotifier.blockedReason(ctx)) }
    var batteryOk by remember { mutableStateOf(ChatNotifier.batteryUnrestricted(ctx)) }
    var accessOk by remember { mutableStateOf(KeepAlive.accessibilityEnabled(ctx)) }
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                reason = ChatNotifier.blockedReason(ctx)
                batteryOk = ChatNotifier.batteryUnrestricted(ctx)
                accessOk = KeepAlive.accessibilityEnabled(ctx)
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val allOk = reason == null && batteryOk
    SoftCard(
        Modifier.fillMaxWidth(),
        color = if (allOk) Color(0xFFEAF5EC) else Color(0xFFFFF3E7),
        elevation = 0.dp,
        padding = 14.dp
    ) {
        Text(
            if (allOk) "后台通知已就绪" else "后台通知可能收不到",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = if (allOk) Tokens.Green else Tokens.TomatoDeep
        )
        Spacer(Modifier.height(5.dp))
        if (allOk) {
            Text(
                "通知权限已开 · 已允许后台运行，锁屏或退回桌面也能收到提醒",
                fontSize = 11.5.sp,
                color = Tokens.InkSoft,
                lineHeight = 16.sp
            )
        } else {
            val r = reason
            if (r != null) {
                Text(r, fontSize = 11.5.sp, color = Tokens.InkSoft, lineHeight = 16.sp)
                Spacer(Modifier.height(7.dp))
                val silent = r.contains("静默") || r.contains("横幅")
                NotifyFixButton(if (silent) "去把通知调回响铃/横幅" else "去开启通知") {
                    if (silent) ChatNotifier.openChannelSettings(ctx)
                    else ChatNotifier.openNotificationSettings(ctx)
                }
            }
            if (!batteryOk) {
                if (r != null) Spacer(Modifier.height(9.dp))
                Text(
                    "还没允许「忽略电池优化」：息屏深睡后系统会挂起后台联网，消息可能拖到亮屏才到",
                    fontSize = 11.5.sp,
                    color = Tokens.InkSoft,
                    lineHeight = 16.sp
                )
                Spacer(Modifier.height(7.dp))
                NotifyFixButton("允许后台运行") { ChatNotifier.requestIgnoreBattery(ctx) }
            }
        }
        // 无障碍保活：增强项，不影响上面必选项是否通过
        Spacer(Modifier.height(10.dp))
        if (accessOk) {
            Text(
                "无障碍保活已开启：被系统清后台后会自动把消息守候拉回来（只监听窗口切换，不读屏）",
                fontSize = 11.5.sp,
                color = Tokens.InkSoft,
                lineHeight = 16.sp
            )
        } else {
            Text(
                "建议开启无障碍保活：被系统清后台后，系统会重新绑定它并把消息守候拉回来。只监听窗口切换，不读取屏幕内容",
                fontSize = 11.5.sp,
                color = Tokens.InkSoft,
                lineHeight = 16.sp
            )
            Spacer(Modifier.height(7.dp))
            NotifyFixButton("去开启无障碍保活") { KeepAlive.openAccessibilitySettings(ctx) }
        }
    }
}

@Composable
private fun NotifyFixButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Tokens.Tomato)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(label, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
    }
}
