package com.systempanel.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * 主数据库：panel.db，version 5。
 * v0.2 破坏性迁移（SPEC_v0.2 §0）：v0.1 初始值无依据已被用户否定，允许清空，
 * 直接 fallbackToDestructiveMigration()。
 * v0.2.1（v2 → v3）：ActionLog 新增 judgeStatus 字段（录入防丢），继续破坏性迁移。
 * v0.3.0（v3 → v5）：DeltaRecord 加 locationName；新增 focus_items / titles / scarcity_reports
 * 三表；魅力组新增子项 charm.sexual 种子。继续破坏性迁移（升级会清空数据）。
 */
@Database(
    entities = [
        AttributeEntity::class,
        HpEntity::class,
        ActionLogEntity::class,
        DailyReportEntity::class,
        DeltaRecordEntity::class,
        ThoughtEntity::class,
        WeeklyReportEntity::class,
        WealthAccountEntity::class,
        WealthLogEntity::class,
        FocusItemEntity::class,
        TitleEntity::class,
        ScarcityReportEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class PanelDatabase : RoomDatabase() {

    abstract fun attributeDao(): AttributeDao
    abstract fun hpDao(): HpDao
    abstract fun actionLogDao(): ActionLogDao
    abstract fun dailyReportDao(): DailyReportDao
    abstract fun deltaRecordDao(): DeltaRecordDao
    abstract fun thoughtDao(): ThoughtDao
    abstract fun weeklyReportDao(): WeeklyReportDao
    abstract fun wealthAccountDao(): WealthAccountDao
    abstract fun wealthLogDao(): WealthLogDao
    abstract fun focusItemDao(): FocusItemDao
    abstract fun titleDao(): TitleDao
    abstract fun scarcityDao(): ScarcityDao

    companion object {
        @Volatile
        private var instance: PanelDatabase? = null

        /** 单例获取（v1 → v2 直接破坏性迁移，清空旧数据） */
        fun get(context: Context): PanelDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    PanelDatabase::class.java,
                    "panel.db"
                )
                    .fallbackToDestructiveMigration() // SPEC_v0.2 §0
                    .build().also { instance = it }
            }
        }
    }
}
