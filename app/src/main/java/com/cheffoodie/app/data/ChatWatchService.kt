package com.cheffoodie.app.data

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 后台守候：App 退到后台后，继续每 20 秒拉一次新消息，有就弹通知。
 *
 * 为什么必须是前台服务：Android 8 以后后台服务会被系统停掉，
 * 而聊天要做到「手机在后台也能看到」，就得有一个活着的进程定期去问云端。
 * 代价是一条最低优先级的常驻通知，所以设置里给了开关，不想要可以关掉。
 *
 * 它不写业务数据，只负责「提醒」：未读状态仍由界面自己算，两边互不干扰。
 */
class ChatWatchService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    override fun onCreate() {
        super.onCreate()
        ChatNotifier.ensureChannels(this)
        startForeground(ChatNotifier.ID_WATCH, ChatNotifier.watchNotification(this))
        job = scope.launch {
            while (true) {
                runCatching { tick() }
                delay(20_000)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        job?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun tick() {
        val store = LocalStore(this)
        if (!store.chatNotify) return
        val code = store.lastCode
        if (code.isBlank()) return
        val pass = store.loadPass(code)
        if (pass.isBlank()) return

        val client = CloudClient(store.serverUrl) { CloudClient.fingerprint(pass) }
        val after = store.chatNotifySeq(code)
        val (seq, list) = client.fetchChat(code, after) ?: return

        // 基线：首次运行、或 App 在前台时，只把「已经看到哪」往前推，不弹通知。
        // 之前先判 appVisible 就 return，前台期间基线永远不初始化；切后台后的第一条
        // 消息会被当成基线吞掉，看起来就是「后台收不到通知」。
        if (after <= 0L || ChatNotifier.appVisible) {
            store.saveChatNotifySeq(code, maxOf(seq, after))
            return
        }

        val me = store.nickName.ifBlank {
            if (store.role == Role.CHEF) "厨神" else "吃货"
        }
        // 自己发的不提醒：本机用过的名字都算自己（改过名之后老消息仍是旧名）
        val mine = store.ownNames(code) + me
        val fresh = list.filter { it.seq > after && it.from !in mine }
        store.saveChatNotifySeq(code, maxOf(seq, after))
        if (fresh.isEmpty()) return

        val key = store.loadChatKey(code)?.first
        val last = fresh.last()
        val from = last.from.ifBlank { "对方" }
        ChatNotifier.notifyMessage(this, from, previewOf(last, key, code), fresh.size)
    }

    private fun previewOf(m: ChatMessage, key: ByteArray?, code: String): String = when {
        m.isImage -> "［图片］"
        m.isSticker -> "［表情］ ${m.text}"
        m.isNudge -> "拍了拍你"
        else -> {
            val plain = if (m.enc.isNotBlank() && key != null) {
                ChatCrypto.open(m.enc, key, code)
                    ?.let { runCatching { org.json.JSONObject(it).optString("t") }.getOrNull() }
                    ?: "收到一条加密消息"
            } else m.text
            plain.ifBlank { "收到一条新消息" }
        }
    }

    companion object {
        fun start(ctx: Context) {
            runCatching {
                androidx.core.content.ContextCompat.startForegroundService(
                    ctx, Intent(ctx, ChatWatchService::class.java)
                )
            }
        }

        fun stop(ctx: Context) {
            runCatching { ctx.stopService(Intent(ctx, ChatWatchService::class.java)) }
        }
    }
}
