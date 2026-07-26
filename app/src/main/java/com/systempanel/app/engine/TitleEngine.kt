package com.systempanel.app.engine

import com.systempanel.app.data.PanelDatabase
import com.systempanel.app.data.TitleEntity
import kotlinx.coroutines.flow.first
import java.util.Calendar

/**
 * 称号系统（v0.3 §3）：
 * 8 个初始称号由 seedIfEmpty 播种；条件在每日结算 + 每次判定后检查，
 * 满足即回填 unlockedAt 并返回新解锁列表（UI 弹"叮！解锁称号【XXX】"横幅）。
 */
object TitleEngine {

    /** 8 个初始称号（key 固定，name/条件描述随播种写入） */
    val SEEDS = listOf(
        TitleEntity("first_judge", "初醒", "首次完成判定"),
        TitleEntity("reviver", "复苏者", "连续3天有锻炼判定"),
        TitleEntity("disciplined", "自律者", "连续7天精神·自律有加分"),
        TitleEntity("climber", "攀登者", "等级达到 LV.5"),
        TitleEntity("breaker", "破壁人", "任一技能升到 50"),
        TitleEntity("generalist", "多面手", "六大主属性全部 ≥ 40"),
        TitleEntity("collector", "收藏家", "想法集满 50 条"),
        TitleEntity("prophet", "先知", "首次生成想法周报")
    )

    /** 首次启动播种称号表（幂等：已有数据则不重复写） */
    suspend fun seedIfEmpty(db: PanelDatabase) {
        if (db.titleDao().count() == 0) {
            db.titleDao().upsertAll(SEEDS)
        }
    }

    /**
     * 检查全部未解锁称号的条件，满足即解锁。
     * @return 本次新解锁的称号列表（用于"叮！"横幅；无新解锁则为空表）
     */
    suspend fun checkAndUnlock(db: PanelDatabase, now: Long = System.currentTimeMillis()): List<TitleEntity> {
        val locked = db.titleDao().getAll().filter { it.unlockedAt == null }
        if (locked.isEmpty()) return emptyList()

        val attrs = db.attributeDao().getAll()
        val totalExp = db.deltaRecordDao().observeTotalExp().first()
        // 近 8 天的变动记录（覆盖 复苏者3天 / 自律者7天 的连续检查窗口）
        val recent = db.deltaRecordDao().getSince(now - 8L * 24 * 3600 * 1000)

        val newlyUnlocked = mutableListOf<TitleEntity>()
        for (title in locked) {
            val satisfied = when (title.key) {
                // 【初醒】首次完成判定
                "first_judge" -> db.actionLogDao().countDone() > 0
                // 【复苏者】连续3天有锻炼判定（体力组判定加分）
                "reviver" -> hasConsecutiveDays(recent, 3, now) { r ->
                    r.source == StatEngine.SRC_JUDGE && r.target.startsWith("body.") && r.delta > 0
                }
                // 【自律者】连续7天精神·自律有加分
                "disciplined" -> hasConsecutiveDays(recent, 7, now) { r ->
                    r.target == "spirit.discipline" && r.delta > 0
                }
                // 【攀登者】LV.5
                "climber" -> MetaCalc.levelInfo(totalExp).level >= 5
                // 【破壁人】任一技能升到 50
                "breaker" -> attrs.any { it.groupKey == "skill" && it.value >= 50.0 }
                // 【多面手】六大主属性全部 ≥ 40
                "generalist" -> Targets.GROUPS.all { MetaCalc.groupMean(attrs, it) >= 40.0 }
                // 【收藏家】想法集满 50 条
                "collector" -> db.thoughtDao().countAll() >= 50
                // 【先知】首次生成想法周报
                "prophet" -> db.weeklyReportDao().countAll() >= 1
                else -> false
            }
            if (satisfied) {
                val unlocked = title.copy(unlockedAt = now)
                db.titleDao().update(unlocked)
                newlyUnlocked.add(unlocked)
            }
        }
        return newlyUnlocked
    }

    /**
     * 连续天数检查：以今天（含）往前数 days 天，每一天都至少有一条满足条件的记录。
     */
    private fun hasConsecutiveDays(
        records: List<com.systempanel.app.data.DeltaRecordEntity>,
        days: Int,
        now: Long,
        predicate: (com.systempanel.app.data.DeltaRecordEntity) -> Boolean
    ): Boolean {
        val dayStart = dayStartMillis(now)
        val dayMillis = 24L * 3600 * 1000
        return (0 until days).all { offset ->
            val start = dayStart - offset * dayMillis
            val end = start + dayMillis
            records.any { it.createdAt in start until end && predicate(it) }
        }
    }

    /** 某天零点时间戳（与 StatEngine 口径一致） */
    private fun dayStartMillis(now: Long): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = now
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }
}
