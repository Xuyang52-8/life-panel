package com.systempanel.app.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * 主数据库：panel.db，version 6。
 * v0.2 破坏性迁移（SPEC_v0.2 §0）：v0.1 初始值无依据已被用户否定，允许清空，
 * 直接 fallbackToDestructiveMigration()。
 * v0.2.1（v2 → v3）：ActionLog 新增 judgeStatus 字段（录入防丢），继续破坏性迁移。
 * v0.3.0（v3 → v5）：DeltaRecord 加 locationName；新增 focus_items / titles / scarcity_reports
 * 三表；魅力组新增子项 charm.sexual 种子。继续破坏性迁移（升级会清空数据）。
 * v0.3.1（v5 → v6）：仅新增 media 图片附件表，改用 Room autoMigration(5→6)，
 * 旧数据完整保留不再清空；fallbackToDestructiveMigration 仅作其它版本跳跃的兜底。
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
        ScarcityReportEntity::class,
        MediaEntity::class
    ],
    version = 6,
    autoMigrations = [
        AutoMigration(from = 5, to = 6) // v0.3.1：只加 media 表，自动迁移保数据
    ],
    exportSchema = true // autoMigration 需要导出 schema（ksp room.schemaLocation）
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
    abstract fun mediaDao(): MediaDao

    companion object {
        @Volatile
        private var instance: PanelDatabase? = null

        /** 单例获取（v5 → v6 走 autoMigration 保数据；fallback 仅作其它版本跳跃的兜底） */
        fun get(context: Context): PanelDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    PanelDatabase::class.java,
                    "panel.db"
                )
                    .fallbackToDestructiveMigration() // 兜底：非 autoMigration 覆盖的版本跳跃才清空
                    .build().also { instance = it }
            }
        }
    }
}
