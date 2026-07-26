package com.systempanel.app.work

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.systempanel.app.data.PanelDatabase
import com.systempanel.app.data.SettingsStore
import com.systempanel.app.engine.StatEngine
import com.systempanel.app.widget.PanelWidget
import java.util.concurrent.TimeUnit

/**
 * 每日结算 Worker：PeriodicWorkRequest 24h（flex 1h）执行逆水行舟结算（SPEC §8）。
 * 结算后执行自动化同步（v0.2 §8 Health Connect + §9 屏幕使用统计），再刷新桌面小组件。
 */
class DailySettlementWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        private const val UNIQUE_WORK_NAME = "daily_settlement"

        /** 注册/更新每日周期任务（24h 周期 + 1h 弹性窗口） */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<DailySettlementWorker>(24, TimeUnit.HOURS, 1, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }

    override suspend fun doWork(): Result {
        return try {
            val db = PanelDatabase.get(applicationContext)
            val engine = StatEngine(db, SettingsStore(applicationContext), applicationContext)
            engine.settleIfNeeded() // 幂等：同一天只结算一次
            // v0.3 §3：每日结算后检查称号（解锁事件入总线，App 下次前台时弹出）
            try {
                com.systempanel.app.engine.TitleEngine.checkAndUnlock(db)
                    .forEach { com.systempanel.app.engine.DingBus.titleUnlocked(it.name) }
            } catch (e: Exception) {
                // 称号检查失败静默，不影响结算主流程
            }
            // 自动化同步：健康数据 + 屏幕使用统计（权限未开时内部静默跳过）
            com.systempanel.app.auto.AutoSync.runAll(applicationContext)
            // 每日结算后刷新 Widget
            PanelWidget().updateAll(applicationContext)
            Result.success()
        } catch (e: Exception) {
            Result.retry() // 失败重试，由 WorkManager 退避策略控制
        }
    }
}
