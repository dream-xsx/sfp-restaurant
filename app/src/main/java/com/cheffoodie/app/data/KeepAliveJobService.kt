package com.cheffoodie.app.data

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context

/**
 * 看门狗任务：系统把后台守候清掉后，JobScheduler 会定期把进程拉起来执行这里，
 * 只做一件事 —— 把 ChatWatchService 重新启动（要不要启动由通知开关和厨房信息决定）。
 *
 * 每 15 分钟一次（JobScheduler 周期下限）；配合前台服务 + 唤醒锁 + 忽略电池优化，
 * 被系统清后台后最多一刻钟内自动恢复。它不联网、不改业务数据；
 * 关闭「消息通知」时会取消这个任务。
 */
class KeepAliveJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        KeepAlive.ensureWatchIfNeeded(this)
        return false
    }

    override fun onStopJob(params: JobParameters): Boolean = false
}

object KeepAliveJob {
    private const val JOB_ID = 4310
    private const val PERIOD_MS = 15 * 60 * 1000L

    fun schedule(ctx: Context) {
        runCatching {
            val js = ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            if (js.getPendingJob(JOB_ID) != null) return
            val job = JobInfo.Builder(JOB_ID, ComponentName(ctx, KeepAliveJobService::class.java))
                .setPeriodic(PERIOD_MS)
                .setPersisted(true)
                .build()
            js.schedule(job)
        }
    }

    fun cancel(ctx: Context) {
        runCatching {
            val js = ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            js.cancel(JOB_ID)
        }
    }
}
