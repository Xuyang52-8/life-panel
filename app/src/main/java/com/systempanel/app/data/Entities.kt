package com.systempanel.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 属性实体（v0.2 重构）：六大主属性分组 + 动态技能。
 * 主键为 target 字符串（如 body.strength / skill.python / skill.custom<时间戳>）。
 * 六大 groupKey：body 体力 / mind 智力 / skill 技能 / exp 经验 / spirit 精神 / charm 魅力。
 */
@Entity(tableName = "attributes")
data class AttributeEntity(
    @PrimaryKey val target: String,
    val groupKey: String,         // 归属主属性分组
    val displayName: String,      // 中文名（技能类可自定义）
    val sortOrder: Int,           // 展示排序（越小越靠前）
    val value: Double,            // 0–100，显示 4 位小数
    val lastActionDate: String,   // yyyy-MM-dd，无行动则为空串
    val missedDays: Int,          // 连续未行动天数
    val todayDelta: Double,       // 今日累计变动，每日零点由引擎重置
    val updatedAt: Long
)

/** HP 实体：单行，主键固定 id=1 */
@Entity(tableName = "hp")
data class HpEntity(
    @PrimaryKey val id: Int = 1,
    val value: Double,            // 0–100，初始 96.5
    val updatedAt: Long
)

/**
 * 行动日志实体：记录一次录入及 AI 判定、引擎应用结果。
 * v0.2.1 修3：新增 judgeStatus —— done 已判定 / pending 判定失败待重试（录入防丢，
 * 今日日志里显示"判定失败 · 点按重试"）。旧行默认 done。
 */
@Entity(tableName = "action_logs")
data class ActionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: Long,
    val rawText: String,           // 用户录入原文
    val judgmentsJson: String,     // AI 返回的原始 JSON
    val appliedDeltasJson: String, // 引擎最终应用的变动明细
    val comment: String,           // AI 旁白
    val appealed: Int,             // 0/1：是否经过申诉终审
    val judgeStatus: String = "done" // done/pending（v0.2.1 新增）
)

/** 每日简报实体：主键为日期 yyyy-MM-dd */
@Entity(tableName = "daily_reports")
data class DailyReportEntity(
    @PrimaryKey val date: String,
    val content: String,
    val createdAt: Long
)

/**
 * 变动时间线实体（v0.2 新增，SPEC_v0.2 §3）：
 * 引擎每次写数值（增益/衰减/申诉改判/健康同步/屏幕统计/初始化导入/手动技能调整）都必须写一条。
 * target 为属性 target；HP 变动用 target="hp"。
 */
@Entity(tableName = "delta_records")
data class DeltaRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: Long,
    val target: String,
    val delta: Double,             // 正负变动量
    val source: String,            // judge/appeal/decay/health/usage/init/manual
    val reason: String,            // 一句话理由
    val detailJson: String         // 完整判定/上下文 JSON
)

/**
 * 想法实体（v0.2 念叨模式，SPEC_v0.2 §4）：
 * AI 分流为 thought 的录入写入本表，不影响属性分。
 */
@Entity(tableName = "thoughts")
data class ThoughtEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: Long,
    val text: String,
    val locationName: String?,     // 可选大概地名（如"江宁区"），未授权/失败为 null
    val lat: Double?,
    val lng: Double?,
    val clusterLabel: String?      // AI 周报聚类时回填的临时标签，可空
)

/** 想法周报实体：主键为本周周一日期 yyyy-MM-dd */
@Entity(tableName = "weekly_reports")
data class WeeklyReportEntity(
    @PrimaryKey val weekStartDate: String,
    val content: String,
    val createdAt: Long
)

/**
 * 财富账户实体（v0.2 余额制，SPEC_v0.2 §5）：
 * bucket：available 可支配 / locked 锁定 / investment 投资。
 * 净资产 = 全部账户余额合计。
 */
@Entity(tableName = "wealth_accounts")
data class WealthAccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,              // 如"招商银行卡"
    val bucket: String,            // available/locked/investment
    val balance: Double,
    val updatedAt: Long
)

/** 余额调整日志：每次修改账户余额写一条 */
@Entity(tableName = "wealth_logs")
data class WealthLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    val oldBalance: Double,
    val newBalance: Double,
    val createdAt: Long,
    val note: String
)
