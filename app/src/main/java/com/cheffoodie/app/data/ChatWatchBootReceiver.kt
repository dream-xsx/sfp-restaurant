package com.cheffoodie.app.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * 重启手机 / 覆盖安装后把后台守候重新拉起来。
 * 只在用户开着「消息通知」、且本机记着厨房和口令时才启动，不打扰没开通知的人。
 */
class ChatWatchBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        runCatching {
            val app = context.applicationContext
            val store = LocalStore(app)
            if (!store.chatNotify) return
            val code = store.lastCode
            if (code.isBlank()) return
            if (store.loadPass(code).isBlank()) return
            ChatWatchService.start(app)
        }
    }
}
