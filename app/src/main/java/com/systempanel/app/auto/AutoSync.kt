package com.systempanel.app.auto

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.systempanel.app.data.PanelDatabase
import com.systempanel.app.data.SettingsStore
import com.systempanel.app.engine.StatEngine
import java.time.Instant

/**
 * 自动化同步（SPEC_v0.2 §8/§9）：
 * 每日结算时调用 runAll —— 先 Health Connect 同步（睡眠/运动），再屏幕使用统计扣分。
 * 两者均幂等（同一天不重复计，靠 DeltaRecord 的 kind 标记去重），权限未开时静默跳过。
 */
object AutoSync {

    // ---------- 屏幕使用统计阈值常量（SPEC_v0.2 §9） ----------
    const val SHORT_VIDEO_LIMIT_MS = 2L * 60 * 60 * 1000  // 短视频每日上限：2 小时
    const val LATE_NIGHT_LIMIT_MS = 30L * 60 * 1000       // 凌晨 0:00-5:00 娱乐上限：30 分钟
    const val LATE_NIGHT_END_HOUR = 5                     // 熬夜时段截止：凌晨 5 点

    /** 统计对象：抖音 + 快手（凌晨娱乐 App 同样按此名单） */
    val SHORT_VIDEO_PACKAGES = listOf(
        "com.ss.android.ugc.aweme", // 抖音
        "com.smile.gifmaker"        // 快手
    )

    /** Health Connect 读取权限集合（与 Manifest 声明一致） */
    val HEALTH_PERMISSIONS = setOf(
        HealthPermission.getReadPermission(SleepSessionRecord::class),
        HealthPermission.getReadPermission(ExerciseSessionRecord::class),
        HealthPermission.getReadPermission(StepsRecord::class)
    )

    /** 每日结算后自动同步入口（权限缺失时静默跳过对应项） */
    suspend fun runAll(context: Context) {
        val db = PanelDatabase.get(context)
        val engine = StatEngine(db, SettingsStore(context), context)
        try {
            syncHealth(context, engine)
        } catch (e: Exception) {
            // 健康同步失败静默（无 Health Connect / 无权限 / 无数据均属正常）
        }
        try {
            checkUsageStats(context, engine)
        } catch (e: Exception) {
            // 屏幕统计失败静默
        }
    }

    // ---------- 自动化第一层：Health Connect（§8） ----------

    /** Health Connect 是否可用且已授权 */
    suspend fun healthAvailable(context: Context): Boolean {
        if (HealthConnectClient.getSdkStatus(context) != HealthConnectClient.SDK_AVAILABLE) return false
        val client = HealthConnectClient.getOrCreate(context)
        return client.permissionController.getGrantedPermissions().containsAll(HEALTH_PERMISSIONS)
    }

    /**
     * 读昨日数据并写引擎：
     * - SleepSession 总时长 → 按 HP 规则给分（用户口述优先：ActionLog 已有睡眠信息则只补缺失项）
     * - ExerciseSession / Steps 有记录 → body.endurance +0.05 且 HP +3
     */
    private suspend fun syncHealth(context: Context, engine: StatEngine) {
        if (!healthAvailable(context)) return
        val client = HealthConnectClient.getOrCreate(context)
        val todayStart = engine.dayStartMillis()
        val yesterdayStart = todayStart - 24L * 3600 * 1000
        val range = TimeRangeFilter.between(Instant.ofEpochMilli(yesterdayStart), Instant.ofEpochMilli(todayStart))
        val db = PanelDatabase.get(context)

        // --- 睡眠：读昨日 SleepSession 总时长 ---
        val sleepResp = client.readRecords(
            ReadRecordsRequest(recordType = SleepSessionRecord::class, timeRangeFilter = range)
        )
        if (sleepResp.records.isNotEmpty()) {
            val totalMillis = sleepResp.records.sumOf { it.endTime.toEpochMilli() - it.startTime.toEpochMilli() }
            val hours = totalMillis / 3600000.0
            // 用户口述优先：当天/昨日 ActionLog 已有睡眠信息（judgmentsJson 里 sleepHours 非空）→ 跳过健康睡眠
            val userReportedSleep = db.actionLogDao()
                .getRange(yesterdayStart, todayStart + 24L * 3600 * 1000)
                .any { log ->
                    log.judgmentsJson.contains("\"sleepHours\"") &&
                        !log.judgmentsJson.contains("\"sleepHours\":null")
                }
            if (!userReportedSleep) {
                engine.applyHealthSleep(hours) // 内部幂等 + 写 DeltaRecord(source=health)
            }
        }

        // --- 运动：ExerciseSession 有记录，或 Steps 昨日总步数 > 0 ---
        val exerciseResp = client.readRecords(
            ReadRecordsRequest(recordType = ExerciseSessionRecord::class, timeRangeFilter = range)
        )
        val stepsResp = client.readRecords(
            ReadRecordsRequest(recordType = StepsRecord::class, timeRangeFilter = range)
        )
        val exercised = exerciseResp.records.isNotEmpty() || stepsResp.records.sumOf { it.count } > 0
        if (exercised) {
            engine.applyHealthExercise() // 内部幂等 + 写 DeltaRecord(source=health)
        }
    }

    // ---------- 自动化第二层：屏幕使用统计（§9） ----------

    /** 是否已授予"使用情况访问"特殊权限 */
    fun hasUsageAccess(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /**
     * 查昨日屏幕使用并写引擎：
     * - 抖音+快手前台总时长 > 2h → spirit.discipline −0.2
     * - 今日 0:00-5:00 娱乐 App 前台 > 30min → 熬夜标记 HP −8
     */
    private suspend fun checkUsageStats(context: Context, engine: StatEngine) {
        if (!hasUsageAccess(context)) return
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val todayStart = engine.dayStartMillis()
        val yesterdayStart = todayStart - 24L * 3600 * 1000

        // --- 昨日短视频总时长（按日聚合） ---
        val yesterdayStats = usm.queryUsageStats(
            UsageStatsManager.INTERVAL_DAILY, yesterdayStart, todayStart
        ).orEmpty()
        val shortVideoMs = yesterdayStats
            .filter { it.packageName in SHORT_VIDEO_PACKAGES }
            .sumOf { it.totalTimeInForeground }
        if (shortVideoMs > SHORT_VIDEO_LIMIT_MS) {
            engine.applyUsageShortVideoPenalty(shortVideoMs) // 内部幂等
        }

        // --- 今日 0:00-5:00 娱乐 App 前台时长（按事件累计） ---
        val nightEnd = todayStart + LATE_NIGHT_END_HOUR * 3600_000L
        val events = usm.queryEvents(todayStart, nightEnd)
        val event = UsageEvents.Event()
        var nightMs = 0L
        var sessionStart = 0L // 当前娱乐 App 前台段起点（一次只跟踪一个）
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.packageName !in SHORT_VIDEO_PACKAGES) continue
            when (event.eventType) {
                // MOVE_TO_FOREGROUND / MOVE_TO_BACKGROUND（兼容 API 26+ 的旧常量）
                UsageEvents.Event.MOVE_TO_FOREGROUND -> sessionStart = event.timeStamp
                UsageEvents.Event.MOVE_TO_BACKGROUND -> {
                    if (sessionStart > 0 && event.timeStamp > sessionStart) {
                        nightMs += event.timeStamp - sessionStart
                        sessionStart = 0
                    }
                }
            }
        }
        if (nightMs > LATE_NIGHT_LIMIT_MS) {
            engine.applyUsageLateNight(nightMs) // 内部幂等
        }
    }
}
