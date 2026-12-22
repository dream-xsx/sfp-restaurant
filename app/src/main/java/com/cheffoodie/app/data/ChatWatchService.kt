package com.cheffoodie.app.data

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 后台守候：App 退到后台后，挂着服务端的长轮询等新消息，有就立刻弹通知。
 *
 * 为什么必须是前台服务：Android 8 以后后台服务会被系统停掉，
 * 而聊天要做到「手机在后台也能看到」，就得有一个活着的进程一直听着。
 * 常驻通知压到最低优先级，设置里给了开关，不想要可以关掉。
 *
 * 几条保命措施（缺一条都会表现为「后台经常收不到」）：
 *  - 前台服务类型用 remoteMessaging：Android 15 起 dataSync 每天只准跑 6 小时，超时会被系统掐掉；
 *  - 持 PARTIAL_WAKE_LOCK：息屏后 CPU 不睡，长轮询/定时器才不会被冻住；
 *  - 服务端支持 wait 长轮询：新消息一到立刻回，延迟从 20 秒级降到 1 秒级；
 *  - 开机 / 覆盖安装后由 ChatWatchBootReceiver 自动拉起来；
 *  - 设置页会提示去开通知权限、允许忽略电池优化。
 *
 * 它不写业务数据，只负责「提醒」：未读状态仍由界面自己算，两边互不干扰。
 */
class ChatWatchService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val store by lazy { LocalStore(applicationContext) }

    override fun onCreate() {
        super.onCreate()
        alive = true
        ChatNotifier.ensureChannels(this)
        val started = runCatching { startAsForeground() }.isSuccess
        if (!started) {
            // 个别 ROM 拒绝前台服务启动：不崩溃，关掉存活标记让看门狗稍后重试
            alive = false
            stopSelf()
            return
        }
        holdWakeLock()
        job = scope.launch { loop() }
    }

    private fun startAsForeground() {
        val n = ChatNotifier.watchNotification(this)
        when {
            Build.VERSION.SDK_INT >= 34 ->
                startForeground(ChatNotifier.ID_WATCH, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING)
            Build.VERSION.SDK_INT >= 29 ->
                startForeground(ChatNotifier.ID_WATCH, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else -> startForeground(ChatNotifier.ID_WATCH, n)
        }
    }

    private fun holdWakeLock() {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ChefFoodie:chat-watch")
            wl.setReferenceCounted(false)
            wl.acquire()
            wakeLock = wl
        }
    }

    private fun releaseWakeLock() {
        runCatching { wakeLock?.let { if (it.isHeld) it.release() } }
        wakeLock = null
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        alive = false
        job?.cancel()
        scope.cancel()
        releaseWakeLock()
        super.onDestroy()
    }

    private suspend fun loop() {
        var failures = 0
        while (currentCoroutineContext().isActive) {
            if (!store.chatNotify) { delay(5_000); continue }
            val code = store.lastCode
            if (code.isBlank()) { delay(5_000); continue }
            val pass = store.loadPass(code)
            if (pass.isBlank()) { delay(5_000); continue }
            // 前台时由界面自己每 2 秒刷，红点也在界面上；这里不弹通知，也不推进水位
            if (ChatNotifier.appVisible) { delay(2_000); continue }

            // 基线取「已通知水位」和「已读水位」里更大的那个：
            //  - 在聊天页看过的不该再通知
            //  - 前台时界面已经拉过的消息，切后台后不能再补推
            val seen = store.chatSeenSeq(code)
            val after = maxOf(store.chatNotifySeq(code), seen)

            val client = CloudClient(store.serverUrl) { CloudClient.fingerprint(pass) }
            val startedAt = SystemClock.elapsedRealtime()
            // 长轮询：没新消息服务端先挂着（WAIT_SEC 秒），有新消息立刻回
            val res = client.fetchChat(code, after, limit = 100, waitSec = WAIT_SEC)
            val elapsed = SystemClock.elapsedRealtime() - startedAt

            if (res == null) {
                // 断网 / 超时：短退避重试，别放弃
                failures = (failures + 1).coerceAtMost(5)
                delay(1_500L * failures)
                continue
            }
            failures = 0
            val (seq, list) = res

            val me = store.nickName.ifBlank {
                if (store.role == Role.CHEF) "厨神" else "吃货"
            }
            // 自己发的不提醒：本机用过的名字都算自己（改过名之后老消息仍是旧名）
            val mine = store.ownNames(code) + me
            val now = System.currentTimeMillis()
            val fresh = list.filter { m ->
                if (m.seq <= after || m.from in mine) return@filter false
                // 水位还没建立（after<=0，比如刚建房 / 重装）：只提醒近半小时的，
                // 免得把云端的整段老历史当成一堆新消息一次推出来；第一条新消息不会再被吞掉
                after > 0L || m.at >= now - FRESH_WINDOW_MS
            }
            // 水位往前推；自己发的消息也顺带推过去，免得下次重复拉
            val nextSeq = maxOf(after, seq)
            if (nextSeq > store.chatNotifySeq(code)) store.saveChatNotifySeq(code, nextSeq)

            // 长轮询挂起期间用户回到前台了：界面自己会显示，别在聊天页再弹一条
            if (fresh.isNotEmpty() && !ChatNotifier.appVisible) {
                val key = store.loadChatKey(code)?.first
                val last = fresh.last()
                val from = last.from.ifBlank { "对方" }
                ChatNotifier.notifyMessage(this, from, previewOf(last, key, code), fresh.size)
                continue
            }

            // 老服务端不认 wait 时请求会秒回空：别空转；正常长轮询返回则立刻接着挂
            if (elapsed < 1_000L) delay(3_000)
        }
    }

    private fun previewOf(m: ChatMessage, key: ByteArray?, code: String): String = when {
        m.isStickerImage -> "［表情包］"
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
        /** 一次长轮询挂多久（秒）。太大怕代理超时，太小退化成轮询；15–20 秒比较稳 */
        private const val WAIT_SEC = 20
        private const val FRESH_WINDOW_MS = 30 * 60 * 1000L

        /** 守候服务当前是否在本进程里活着（看门狗和无障碍保活据此判断要不要重拉） */
        @Volatile
        private var alive = false
        fun isAlive(): Boolean = alive

        fun start(ctx: Context) {
            runCatching {
                androidx.core.content.ContextCompat.startForegroundService(
                    ctx, Intent(ctx, ChatWatchService::class.java)
                )
            }
            KeepAliveJob.schedule(ctx)
        }

        fun stop(ctx: Context) {
            runCatching { ctx.stopService(Intent(ctx, ChatWatchService::class.java)) }
            KeepAliveJob.cancel(ctx)
        }
    }
}
