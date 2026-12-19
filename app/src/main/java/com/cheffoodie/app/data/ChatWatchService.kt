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
        // 基线取「已通知水位」和「已读水位」里更大的那个：
        //  - 在聊天页看过的不该再通知（之前只看通知水位，切后台后会补推已经看过的消息）
        //  - 前台时不再把水位直接推到服务端最新 seq，否则前台没刷到的消息切后台后会被当成旧消息吞掉
        val seen = store.chatSeenSeq(code)
        val after = maxOf(store.chatNotifySeq(code), seen)
        if (after <= 0L) {
            // 首次运行 / 老数据：拿当前最新 seq 当基线，不补推历史
            val (seq0, _) = client.fetchChat(code, 0L) ?: return
            store.saveChatNotifySeq(code, maxOf(seq0, after))
            return
        }
        // 前台由界面自己每 2 秒刷，红点也在界面上；这里不弹通知，也不推进水位
        if (ChatNotifier.appVisible) return

        val (seq, list) = client.fetchChat(code, after) ?: return

        val me = store.nickName.ifBlank {
            if (store.role == Role.CHEF) "厨神" else "吃货"
        }
        // 自己发的不提醒：本机用过的名字都算自己（改过名之后老消息仍是旧名）
        val mine = store.ownNames(code) + me
        val fresh = list.filter { it.seq > after && it.from !in mine }
        // 水位只往前推进到这次拉到的位置；自己发的消息也顺带推过去，免得下次重复拉
        store.saveChatNotifySeq(code, maxOf(seen, after, seq))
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
