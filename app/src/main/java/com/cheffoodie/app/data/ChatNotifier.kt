package com.cheffoodie.app.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.cheffoodie.app.MainActivity
import com.cheffoodie.app.R

/**
 * 聊天通知：一条「有新消息」，一条「在门口听着」。
 *
 * 后者是前台服务的常驻通知 —— 后台要能收到消息，就必须有一个活着的进程去拉，
 * 而 Android 只允许前台服务在那里长期活着。它被压到最低优先级、静音、不进状态栏图标，
 * 尽量做到「知道它在，但不打扰」。
 */
object ChatNotifier {

    const val CHANNEL_CHAT = "sfp_chat"
    const val CHANNEL_WATCH = "sfp_chat_watch"
    const val ID_CHAT = 4101
    const val ID_WATCH = 4102

    /** 应用是否在前台：前台时由界面自己显示红点，不必再弹通知 */
    @Volatile
    var appVisible: Boolean = false

    fun ensureChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_CHAT) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_CHAT, "厨房消息", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "对方发来新消息时提醒"
                    enableVibration(true)
                }
            )
        }
        if (nm.getNotificationChannel(CHANNEL_WATCH) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_WATCH, "后台守候", NotificationManager.IMPORTANCE_MIN).apply {
                    description = "在后台留意新消息时，显示的一条安静提示"
                    setShowBadge(false)
                }
            )
        }
    }

    fun canNotify(ctx: Context): Boolean =
        runCatching { NotificationManagerCompat.from(ctx).areNotificationsEnabled() }.getOrDefault(false)

    private fun openChatIntent(ctx: Context): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("open_chat", true)
        }
        return PendingIntent.getActivity(
            ctx, 7, i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** 新消息提醒。点一下直接进聊天页 */
    fun notifyMessage(ctx: Context, from: String, body: String, count: Int) {
        ensureChannels(ctx)
        if (!canNotify(ctx)) return
        val title = if (count > 1) "$from · $count 条新消息" else from
        val n = NotificationCompat.Builder(ctx, CHANNEL_CHAT)
            .setSmallIcon(R.drawable.ic_stat_chat)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setNumber(count)
            .setContentIntent(openChatIntent(ctx))
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(ID_CHAT, n) }
    }

    fun watchNotification(ctx: Context): Notification {
        ensureChannels(ctx)
        return NotificationCompat.Builder(ctx, CHANNEL_WATCH)
            .setSmallIcon(R.drawable.ic_stat_chat)
            .setContentTitle("sfp餐馆")
            .setContentText("在门口帮你听着消息 · 点一下回聊天")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setSilent(true)
            .setOngoing(true)
            .setShowWhen(false)
            // 常驻通知也要能点进 App 的聊天页（之前没挂 PendingIntent，点了没反应）
            .setContentIntent(openChatIntent(ctx))
            .build()
    }

    /** 进聊天页就把提醒收掉 */
    fun clear(ctx: Context) {
        runCatching { NotificationManagerCompat.from(ctx).cancel(ID_CHAT) }
    }
}
