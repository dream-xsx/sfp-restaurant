package com.cheffoodie.app.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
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

    /** 会话型通知用的长效动态快捷方式：系统据此把本 App 当「即时通讯应用」对待 */
    private const val SHORTCUT_CHAT = "kitchen_chat"
    private const val CATEGORY_CONVERSATION = "android.shortcut.conversation"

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
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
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

    /**
     * 系统层有没有拦着新消息通知：null = 正常，否则返回一句给人看的原因。
     * 设置页拿它做诊断：用户自己关了通知、或把「厨房消息」调成静默时，App 里是看不出来的。
     */
    fun blockedReason(ctx: Context): String? {
        if (!canNotify(ctx)) return "系统里把本 App 的通知关掉了，新消息弹不出来"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = nm.getNotificationChannel(CHANNEL_CHAT) ?: return "通知通道还没建好，开一下通知开关重试"
            if (ch.importance < NotificationManager.IMPORTANCE_HIGH) {
                return "「厨房消息」通知被设成了静默 / 不弹横幅，锁屏时看不到提醒"
            }
        }
        return null
    }

    /**
     * 是否已被系统允许「忽略电池优化」。
     * 没允许的话，手机息屏深睡后会挂起网络和定时器，后台再勤快也收不到消息。
     */
    fun batteryUnrestricted(ctx: Context): Boolean = runCatching {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        pm.isIgnoringBatteryOptimizations(ctx.packageName)
    }.getOrDefault(false)

    /** 去系统里开本 App 的通知 */
    fun openNotificationSettings(ctx: Context) {
        runCatching {
            val i = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))
            }
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
        }
    }

    /** 直接去「厨房消息」通知渠道的设置页（被静音时用） */
    fun openChannelSettings(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) { openNotificationSettings(ctx); return }
        runCatching {
            val i = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL_CHAT)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
        }.onFailure { openNotificationSettings(ctx) }
    }

    /** 申请忽略电池优化（系统弹窗点「允许」即可）；个别 ROM 没这个页面就退回应用详情 */
    fun requestIgnoreBattery(ctx: Context) {
        runCatching {
            val i = Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:" + ctx.packageName)
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
        }.onFailure {
            runCatching {
                ctx.startActivity(
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }.onFailure {
                runCatching {
                    ctx.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
        }
    }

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

    /**
     * 通讯软件标识（一）：注册一个「会话」类型的长期动态快捷方式，并把对方挂成会话参与者。
     * 通知再引用这个快捷方式（setShortcutId）后，Android 11+ 会把它当成「对话通知」：
     * 归到通知栏顶部的优先对话区、按通讯类通知排序，不参与普通通知的折叠/限额；
     * 系统也据此把本 App 识别为即时通讯应用（Android 14+ 配合 remoteMessaging 前台服务类型）。
     */
    private fun ensureChatShortcut(ctx: Context, from: String) {
        runCatching {
            val intent = Intent(ctx, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("open_chat", true)
            }
            val person = Person.Builder().setName(from.ifBlank { "对方" }).setImportant(true).build()
            val shortcut = ShortcutInfoCompat.Builder(ctx, SHORTCUT_CHAT)
                .setShortLabel("厨房消息")
                .setLongLabel("厨房消息 · 和${from.ifBlank { "对方" }}聊天")
                .setIcon(IconCompat.createWithResource(ctx, R.drawable.ic_stat_chat))
                .setIntent(intent)
                .setLongLived(true)
                .setCategories(setOf(CATEGORY_CONVERSATION))
                .setPerson(person)
                .build()
            ShortcutManagerCompat.pushDynamicShortcut(ctx, shortcut)
        }
    }

    /** 新消息提醒。点一下直接进聊天页 */
    fun notifyMessage(ctx: Context, from: String, body: String, count: Int) {
        ensureChannels(ctx)
        if (!canNotify(ctx)) return
        ensureChatShortcut(ctx, from)
        val now = System.currentTimeMillis()
        val title = if (count > 1) "$from · $count 条新消息" else from
        // 通讯软件标识（二）：MessagingStyle + Person 的对话式通知，
        // 与上面的会话快捷方式配套，系统识别为「通讯/对话」通知。
        val style = NotificationCompat.MessagingStyle(
            Person.Builder().setName("我").setImportant(true).build()
        )
            .setConversationTitle("厨房消息")
            .addMessage(body, now, Person.Builder().setName(from.ifBlank { "对方" }).setImportant(true).build())
        val n = NotificationCompat.Builder(ctx, CHANNEL_CHAT)
            .setSmallIcon(R.drawable.ic_stat_chat)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(style)
            .setShortcutId(SHORTCUT_CHAT)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setShowWhen(true)
            .setWhen(now)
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
