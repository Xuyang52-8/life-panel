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
    val source: String,            // judge/appeal/decay/health/usage/init/manual/system
    val reason: String,            // 一句话理由
    val detailJson: String,        // 完整判定/上下文 JSON
    val locationName: String? = null // v0.3：大概位置（定位权限已开时记录，可空）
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

/**
 * 当前事项实体（v0.3 §4，最近在干的事）：
 * AI 判定契约的 focus 字段维护（add/complete），也可在"我的"页手动完成/删除。
 */
@Entity(tableName = "focus_items")
data class FocusItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,              // 事项内容（如"备考 Python"）
    val status: String,            // active 进行中 / done 已完成
    val createdAt: Long,
    val updatedAt: Long,
    val sortOrder: Int             // 展示排序（越小越靠前）
)

/**
 * 称号实体（v0.3 §3 称号系统）：
 * 8 个初始称号由引擎播种，条件满足时回填 unlockedAt，"我的"页称号墙展示。
 */
@Entity(tableName = "titles")
data class TitleEntity(
    @PrimaryKey val key: String,   // 称号唯一键（如 first_judge）
    val name: String,              // 称号名（如 初醒）
    val conditionDesc: String,     // 解锁条件描述
    val unlockedAt: Long? = null   // 解锁时间戳，null 表示未解锁
)

/**
 * 稀缺性评估实体（v0.3 §1.3，单行 id=1）：
 * 每月 AI 评估一次（距上次 <25 天则按钮置灰），分数 0-100（4 位小数）+ 一句评语。
 */
@Entity(tableName = "scarcity_reports")
data class ScarcityReportEntity(
    @PrimaryKey val id: Int = 1,
    val score: Double,             // 稀缺性分数 0-100，显示 4 位小数
    val comment: String,           // AI 一句评语（组合稀缺度视角，冷静不吹捧）
    val evaluatedAt: Long          // 评估时间戳
)

/**
 * 图片附件实体（v0.3.1 §2，DB v6 新增表，autoMigration 5→6）：
 * 录入/想法可带最多 3 张图片，图片复制到 App 私有目录 files/media/（UUID 文件名），
 * filePath 存绝对路径；图片纯本地存档展示，不上传 AI。
 * 删除所属条目时级联删除本表记录与图片文件。
 */
@Entity(tableName = "media")
data class MediaEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ownerType: String,         // 所属条目类型：actionLog / thought
    val ownerId: Long,             // 所属条目主键 id
    val filePath: String,          // 私有目录内图片绝对路径
    val createdAt: Long
) {
    companion object {
        const val OWNER_ACTION_LOG = "actionLog" // 行动日志附件
        const val OWNER_THOUGHT = "thought"      // 想法附件
    }
}
