package com.cheffoodie.app.data

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager

/**
 * 无障碍保活服务：只负责在系统清理后台后把消息守候重新拉起来，不读取屏幕内容。
 *
 * 系统回收 App 进程后，只要用户开启了这个无障碍服务，系统会重新绑定它；
 * 绑定回来的 onServiceConnected 里把 ChatWatchService 重新启动，
 * 于是「通知开关开着 + 曾经进过厨房」的用户被清后台后还能继续收到消息提醒。
 *
 * 无障碍权限不能由 App 自己授予，只能由用户在系统设置里手动开启；
 * 设置页「通知体检卡」里给了状态显示和「去开启无障碍保活」入口。
 * 本服务 canRetrieveWindowContent=false，不读取任何屏幕内容。
 */
class KeepAliveAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        KeepAlive.ensureWatchIfNeeded(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // 只借窗口切换事件做低频体检：不读节点、不记录内容
        if (event == null) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastCheckAt < CHECK_GAP_MS) return
        lastCheckAt = now
        KeepAlive.ensureWatchIfNeeded(this)
    }

    override fun onInterrupt() {}

    private companion object {
        const val CHECK_GAP_MS = 20_000L
        var lastCheckAt = 0L
    }
}

/**
 * 保活相关的本机状态与入口。
 */
object KeepAlive {
    private val serviceClass = KeepAliveAccessibilityService::class.java

    /** 无障碍保活服务是否已被用户在系统设置里开启 */
    fun accessibilityEnabled(ctx: Context): Boolean {
        val cn = ComponentName(ctx, serviceClass)
        val am = ctx.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val enabled = am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).orEmpty()
        if (enabled.any { info ->
                val si = info?.resolveInfo?.serviceInfo
                si != null && si.packageName == ctx.packageName && si.name == cn.className
            }
        ) return true
        // 兜底：部分 ROM 的列表接口有延迟，直接看安全设置里登记的组件名
        val raw = runCatching {
            Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        }.getOrNull() ?: return false
        val full = cn.flattenToString()
        val short = cn.flattenToShortString()
        return raw.split(':').any { t ->
            val s = t.trim()
            s.equals(full, true) || s.equals(short, true)
        }
    }

    /**
     * 消息通知开着、且本机记着厨房和口令时，确保守候服务活着，并把看门狗任务排上。
     * 无障碍重连（系统清后台后重新绑定）和看门狗任务都调这里。
     */
    fun ensureWatchIfNeeded(ctx: Context) {
        val app = ctx.applicationContext
        runCatching {
            val store = LocalStore(app)
            if (!store.chatNotify) return
            val code = store.lastCode
            if (code.isBlank()) return
            if (store.loadPass(code).isBlank()) return
            KeepAliveJob.schedule(app)
            if (!ChatWatchService.isAlive()) ChatWatchService.start(app)
        }
    }

    /** 去系统无障碍设置开启「sfp餐馆 · 后台保活」 */
    fun openAccessibilitySettings(ctx: Context) {
        val cn = ComponentName(ctx, serviceClass)
        val detail = Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
            .putExtra(Intent.EXTRA_COMPONENT_NAME, cn.flattenToString())
            .putExtra("android.provider.extra.ACCESSIBILITY_SERVICE_COMPONENT_NAME", cn.flattenToString())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val opened = runCatching {
            ctx.startActivity(detail)
            true
        }.getOrDefault(false)
        if (!opened) runCatching {
            ctx.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
