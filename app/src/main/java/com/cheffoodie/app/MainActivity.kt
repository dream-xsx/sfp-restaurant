package com.cheffoodie.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cheffoodie.app.data.ChatNotifier
import com.cheffoodie.app.data.ChatWatchService
import com.cheffoodie.app.data.LocalStore
import com.cheffoodie.app.ui.AppRoot
import com.cheffoodie.app.ui.ChefFoodieTheme

class MainActivity : ComponentActivity() {

    /** 从通知点进来时要直接打开聊天页 */
    private var openChatRequest by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        openChatRequest = intent?.getBooleanExtra("open_chat", false) == true
        ChatNotifier.ensureChannels(this)

        setContent {
            ChefFoodieTheme {
                val vm: AppViewModel = viewModel()
                val permLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { /* 拒了也不影响用，只是收不到通知 */ }
                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            this@MainActivity, Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                // 等厨房信息读出来再跳：冷启动点通知时首帧 kitchen 可能还没就位，
                // 以前这里直接 if 判断失败就把请求吞了，表现为「点了通知没进聊天页」。
                LaunchedEffect(openChatRequest, vm.kitchen.code) {
                    if (openChatRequest && vm.kitchen.code.isNotBlank()) {
                        openChatRequest = false
                        vm.openChat()
                    }
                }
                AppRoot(vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("open_chat", false)) openChatRequest = true
    }

    override fun onStart() {
        super.onStart()
        ChatNotifier.appVisible = true
        ChatNotifier.clear(this)
        val store = LocalStore(this)
        if (store.chatNotify && store.lastCode.isNotBlank()) ChatWatchService.start(this)
    }

    override fun onStop() {
        ChatNotifier.appVisible = false
        super.onStop()
    }

    // 注意：这里不要停 ChatWatchService。
    // 按返回键退出 App 会走 onDestroy，之前在这里 stop 服务，结果「退出去就再也收不到后台通知」。
    // 服务只由设置里的「消息通知」开关控制（在 onStart 里按开关状态确保启动）。
}
