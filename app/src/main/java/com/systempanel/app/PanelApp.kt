package com.systempanel.app

import android.app.Application
import androidx.glance.appwidget.updateAll
import com.systempanel.app.data.PanelDatabase
import com.systempanel.app.data.SettingsStore
import com.systempanel.app.engine.StatEngine
import com.systempanel.app.widget.PanelWidget
import com.systempanel.app.work.DailySettlementWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** 应用入口：数据库初始化、每日结算兜底、注册周期任务 */
class PanelApp : Application() {

    // 应用级协程作用域
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        val db = PanelDatabase.get(this)
        val engine = StatEngine(db, SettingsStore(this), this@PanelApp)

        appScope.launch {
            // 首次启动写入初始数据（v0.2 §1 六大主属性种子值）
            engine.seedIfEmpty()
            // App 启动时执行一次今日结算兜底（幂等，SPEC §4.2 / §8）
            engine.settleIfNeeded()
            // v0.3 §3：每日结算后检查称号（新解锁弹"叮！"横幅，App 在前台时可见）
            try {
                com.systempanel.app.engine.TitleEngine.checkAndUnlock(db)
                    .forEach { com.systempanel.app.engine.DingBus.titleUnlocked(it.name) }
            } catch (e: Exception) {
                // 称号检查失败静默，不影响主流程
            }
            // 自动化同步兜底：健康数据 + 屏幕使用统计（权限未开时静默跳过）
            com.systempanel.app.auto.AutoSync.runAll(this@PanelApp)
            // 结算后刷新桌面小组件
            PanelWidget().updateAll(this@PanelApp)
        }

        // 注册 WorkManager 每日结算周期任务（24h + flex 1h）
        DailySettlementWorker.schedule(this)
    }
}
