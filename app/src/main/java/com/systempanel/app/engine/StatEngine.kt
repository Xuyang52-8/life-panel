package com.systempanel.app.engine

import android.content.Context
import androidx.room.withTransaction
import com.systempanel.app.api.HpSignal
import com.systempanel.app.api.Judgment
import com.systempanel.app.data.AttributeEntity
import com.systempanel.app.data.DeltaRecordEntity
import com.systempanel.app.data.HpEntity
import com.systempanel.app.data.PanelDatabase
import com.systempanel.app.data.SettingsStore
import com.systempanel.app.location.LocationHelper
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** 单条已应用变动：target + 变动量 + 类型（gain 增益 / penalty 扣分） */
@Serializable
data class AppliedDelta(
    val target: String,
    val delta: Double,
    val kind: String
)

/** 引擎最终应用的变动明细（写入 ActionLog.appliedDeltasJson） */
@Serializable
data class AppliedDetail(
    val deltas: List<AppliedDelta> = emptyList(),
    val hpDelta: Double = 0.0
)

/**
 * 数值引擎（纯本地，灵魂模块）：
 * - 行动增益：quality × difficulty × 0.3，单条封顶 0.6，每 target 每日增益封顶 1.2，HP<60 增益 ×0.7
 * - 扣分：penalty 直接扣（0~0.5），不走增益公式、不受每日增益上限影响，但写 todayDelta
 * - HP 规则与每日衰减严格按 SPEC §4.2 / §4.3
 * - v0.2 §3：引擎每次写数值都必须写一条 DeltaRecord（judge/appeal/decay/health/usage/init/manual）
 */
class StatEngine(
    private val db: PanelDatabase,
    private val settings: SettingsStore,
    /** v0.3：可选 Context，定位权限已开时为判定/健康/屏幕统计记录写大概位置 */
    private val appContext: Context? = null
) {
    private val json = Json { ignoreUnknownKeys = true }

    companion object {
        /** AI 允许的 difficulty 取值集合 */
        val ALLOWED_DIFFICULTY = listOf(0.2, 0.5, 1.0, 1.5, 2.0)
        const val GAIN_FACTOR = 0.3          // 增益系数
        const val SINGLE_GAIN_CAP = 0.6      // 单条增益封顶
        const val DAILY_GAIN_CAP = 1.2       // 每 target 每日累计增益封顶
        const val LOW_HP_THRESHOLD = 60.0    // HP 低迷阈值
        const val LOW_HP_FACTOR = 0.7        // HP<60 时增益折扣
        const val DECAY_BASE = 0.05          // 衰减基数
        const val DECAY_EXPONENT = 1.2       // 衰减指数

        // DeltaRecord 来源标记（SPEC_v0.2 §3）
        const val SRC_JUDGE = "judge"        // AI 判定
        const val SRC_APPEAL = "appeal"      // 申诉改判
        const val SRC_DECAY = "decay"        // 逆水行舟衰减
        const val SRC_HEALTH = "health"      // Health Connect 同步
        const val SRC_USAGE = "usage"        // 屏幕使用统计
        const val SRC_INIT = "init"          // 初始化导入
        const val SRC_MANUAL = "manual"      // 手动技能调整
        const val SRC_SYSTEM = "system"      // 系统合成（v0.3：竞争力指数重算）

        // 健康/屏幕统计自动加成常量（SPEC_v0.2 §8/§9）
        const val HEALTH_EXERCISE_ENDURANCE_GAIN = 0.05 // 有运动 → body.endurance +0.05
        const val HEALTH_EXERCISE_HP_GAIN = 3.0         // 有运动 → HP +3
        const val SHORT_VIDEO_DISCIPLINE_PENALTY = 0.2  // 短视频超 2h → spirit.discipline −0.2
        const val LATE_NIGHT_HP_PENALTY = 8.0           // 熬夜标记 → HP −8

        private val staticJson = Json { ignoreUnknownKeys = true }

        /** 静态解析 appliedDeltasJson（UI 展示用，无需引擎实例） */
        fun parseAppliedDetail(raw: String): AppliedDetail? {
            if (raw.isBlank()) return null
            return try {
                staticJson.decodeFromString(AppliedDetail.serializer(), raw)
            } catch (e: Exception) {
                null
            }
        }
    }

    // ---------- 日期工具 ----------

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    /** 今天的 yyyy-MM-dd */
    fun todayStr(now: Long = System.currentTimeMillis()): String = dateFormat.format(now)

    /** 某天零点时间戳 */
    fun dayStartMillis(now: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = now
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    // ---------- DeltaRecord 写入（§3：任何数值变动必须留痕） ----------

    /** 写一条变动记录（须在事务内调用）；locationName 为可选大概位置（v0.3 §5） */
    private suspend fun record(
        target: String,
        delta: Double,
        source: String,
        reason: String,
        detailJson: String = "{}",
        now: Long = System.currentTimeMillis(),
        locationName: String? = null
    ) {
        db.deltaRecordDao().insert(
            DeltaRecordEntity(
                createdAt = now,
                target = target,
                delta = delta,
                source = source,
                reason = reason,
                detailJson = detailJson,
                locationName = locationName
            )
        )
    }

    /** 取一次大概位置名（定位权限未开/失败静默返回 null，v0.3 §5） */
    private suspend fun fetchPlaceName(): String? {
        val ctx = appContext ?: return null
        return try {
            LocationHelper.fetchCoarsePlace(ctx)?.name
        } catch (e: Exception) {
            null
        }
    }

    // ---------- 竞争力指数（v0.3 §1.1，只读合成值） ----------

    /**
     * 重算竞争力指数：六大主属性均值加权合成；
     * 与上次记录值相比变化 >0.01 时写一条 DeltaRecord（target=meta.competitiveness，source=system）。
     * 每次属性变动后由引擎各入口调用。
     */
    suspend fun refreshCompetitiveness(now: Long = System.currentTimeMillis()) {
        val attrs = db.attributeDao().getAll()
        if (attrs.isEmpty()) return
        val comp = MetaCalc.competitiveness(attrs)
        val last = settings.lastCompetitiveness.first()
        if (last < 0.0 || kotlin.math.abs(comp - last) > 0.01) {
            db.withTransaction {
                record(
                    target = Targets.META_COMPETITIVENESS,
                    delta = if (last < 0.0) comp else comp - last,
                    source = SRC_SYSTEM,
                    reason = "竞争力指数重算：${Targets.fmt(comp)}",
                    detailJson = "{\"value\":$comp}",
                    now = now
                )
            }
            settings.setLastCompetitiveness(comp)
        }
    }

    // ---------- 初始化 ----------

    /** 首次启动写入六大主属性种子值与 HP 96.5（SPEC_v0.2 §1；未导入评估档案前使用） */
    suspend fun seedIfEmpty() {
        val now = System.currentTimeMillis()
        if (db.attributeDao().count() == 0) {
            db.attributeDao().upsertAll(
                Targets.SEEDS.mapIndexed { index, seed ->
                    AttributeEntity(
                        target = seed.target,
                        groupKey = seed.groupKey,
                        displayName = seed.displayName,
                        sortOrder = index,
                        value = seed.initialValue,
                        lastActionDate = "",
                        missedDays = 0,
                        todayDelta = 0.0,
                        updatedAt = now
                    )
                }
            )
        }
        if (db.hpDao().get() == null) {
            db.hpDao().upsert(HpEntity(id = 1, value = Targets.INITIAL_HP, updatedAt = now))
        }
        // v0.3 §3：播种 8 个初始称号
        TitleEngine.seedIfEmpty(db)
    }

    // ---------- 行动判定应用 ----------

    /**
     * 应用一次 AI 判定（SPEC §4.1 / §4.4 / §4.3）：
     * 只接受 AI 给的 quality/difficulty/penalty/hp 信号，数值全部本地计算。
     * @param source DeltaRecord 来源（judge 判定 / appeal 申诉终审）
     * @param excludeLogId 申诉重算时排除原日志，避免旧增益重复计入每日上限
     * @return 引擎最终应用的变动明细
     */
    suspend fun applyJudgment(
        judgments: List<Judgment>,
        hpSignal: HpSignal?,
        source: String = SRC_JUDGE,
        excludeLogId: Long? = null,
        now: Long = System.currentTimeMillis()
    ): AppliedDetail {
        // v0.3 §5：定位权限已开则记录大概位置（整个判定共用一次定位结果）
        val placeName = fetchPlaceName()
        val detail = db.withTransaction {
            val hpEntity = db.hpDao().get() ?: HpEntity(id = 1, value = Targets.INITIAL_HP, updatedAt = now)
            // HP<60 → 成长效率 ×0.7
            val efficiency = if (hpEntity.value < LOW_HP_THRESHOLD) LOW_HP_FACTOR else 1.0

            // 统计今日每个 target 已用增益（用于每日 1.2 上限）
            val gainsUsedToday = mutableMapOf<String, Double>()
            val dayStart = dayStartMillis(now)
            db.actionLogDao().getRange(dayStart, dayStart + 24L * 3600 * 1000)
                .filter { it.id != excludeLogId }
                .forEach { log ->
                    parseApplied(log.appliedDeltasJson)?.deltas
                        ?.filter { it.kind == "gain" && it.delta > 0 }
                        ?.forEach { d ->
                            gainsUsedToday[d.target] = (gainsUsedToday[d.target] ?: 0.0) + d.delta
                        }
                }

            val today = todayStr(now)
            val applied = mutableListOf<AppliedDelta>()

            for (j in judgments) {
                // target 必须存在于库中且归属六大分组（动态技能天然支持）
                if (Targets.groupOf(j.target) !in Targets.GROUPS) continue
                val attr = db.attributeDao().getByTarget(j.target) ?: continue

                val delta: Double
                val kind: String
                if (j.penalty != null) {
                    // 扣分行为：直接扣 penalty（0~0.5），不走增益公式，不受每日增益上限影响
                    val p = j.penalty.coerceIn(0.0, 0.5)
                    delta = -p
                    kind = "penalty"
                } else {
                    // 增益：quality × difficulty × 0.3，单条封顶 0.6，HP<60 ×0.7，每日累计封顶 1.2
                    val quality = (j.quality ?: 0.0).coerceIn(0.0, 1.0)
                    val difficulty = nearestAllowedDifficulty(j.difficulty)
                    var gain = min(quality * difficulty * GAIN_FACTOR, SINGLE_GAIN_CAP)
                    gain *= efficiency
                    val used = gainsUsedToday[j.target] ?: 0.0
                    gain = min(gain, max(0.0, DAILY_GAIN_CAP - used))
                    if (gain <= 0.0) continue // 已达上限，本条不再变动
                    gainsUsedToday[j.target] = used + gain
                    delta = gain
                    kind = "gain"
                }

                // 应用：数值钳制 0–100；missedDays 归零、lastActionDate=今天；写 todayDelta
                db.attributeDao().update(
                    attr.copy(
                        value = (attr.value + delta).coerceIn(0.0, 100.0),
                        todayDelta = attr.todayDelta + delta,
                        missedDays = 0,
                        lastActionDate = today,
                        updatedAt = now
                    )
                )
                // §3：写变动记录（一句话理由来自 AI 判定 reason）
                record(
                    target = j.target,
                    delta = delta,
                    source = source,
                    reason = j.reason.ifBlank { if (kind == "penalty") "堕落行为扣分" else "行动增益" },
                    detailJson = json.encodeToString(Judgment.serializer(), j),
                    now = now,
                    locationName = placeName
                )
                applied.add(AppliedDelta(target = j.target, delta = delta, kind = kind))
            }

            // HP 信号本地计算并钳制 0–100
            val hpDelta = computeHpDelta(hpSignal)
            if (hpDelta != 0.0) {
                db.hpDao().upsert(
                    hpEntity.copy(
                        value = (hpEntity.value + hpDelta).coerceIn(0.0, 100.0),
                        updatedAt = now
                    )
                )
                record(
                    target = Targets.HP_TARGET,
                    delta = hpDelta,
                    source = source,
                    reason = hpSignal?.reason?.ifBlank { "健康信号" } ?: "健康信号",
                    detailJson = hpSignal?.let {
                        json.encodeToString(HpSignal.serializer(), it)
                    } ?: "{}",
                    now = now,
                    locationName = placeName
                )
            }

            AppliedDetail(deltas = applied, hpDelta = hpDelta)
        }
        // v0.3 §1.1：属性变动后即时重算竞争力指数
        refreshCompetitiveness(now)
        return detail
    }

    /** 申诉终审应用：先回滚旧变动，再按终审结果重新应用（SPEC §6.3，回滚与新值均写 appeal 记录） */
    suspend fun applyAppeal(
        logId: Long,
        newJudgments: List<Judgment>,
        newHpSignal: HpSignal?,
        now: Long = System.currentTimeMillis()
    ): AppliedDetail {
        val log = db.actionLogDao().getById(logId)
            ?: throw IllegalStateException("日志不存在: $logId")
        // 1) 回滚旧变动：差值回滚旧值（写 appeal 回滚记录）
        rollbackApplied(log.appliedDeltasJson, now)
        // 2) 应用终审新值（排除本日志，避免旧增益占每日上限）
        val detail = applyJudgment(newJudgments, newHpSignal, source = SRC_APPEAL, excludeLogId = logId, now = now)
        // 3) 日志更新为终审结果
        db.actionLogDao().update(log.copy(appealed = 1))
        return detail
    }

    /** 回滚一条日志已应用的变动（属性 todayDelta 同步回滚，HP 同步回滚，写 appeal 记录） */
    private suspend fun rollbackApplied(appliedDeltasJson: String, now: Long) {
        val detail = parseApplied(appliedDeltasJson) ?: return
        db.withTransaction {
            for (d in detail.deltas) {
                val attr = db.attributeDao().getByTarget(d.target) ?: continue
                db.attributeDao().update(
                    attr.copy(
                        value = (attr.value - d.delta).coerceIn(0.0, 100.0),
                        todayDelta = attr.todayDelta - d.delta,
                        updatedAt = now
                    )
                )
                record(
                    target = d.target,
                    delta = -d.delta,
                    source = SRC_APPEAL,
                    reason = "申诉回滚原判定",
                    detailJson = appliedDeltasJson,
                    now = now
                )
            }
            if (detail.hpDelta != 0.0) {
                val hp = db.hpDao().get()
                if (hp != null) {
                    db.hpDao().upsert(
                        hp.copy(
                            value = (hp.value - detail.hpDelta).coerceIn(0.0, 100.0),
                            updatedAt = now
                        )
                    )
                    record(
                        target = Targets.HP_TARGET,
                        delta = -detail.hpDelta,
                        source = SRC_APPEAL,
                        reason = "申诉回滚原 HP 判定",
                        detailJson = appliedDeltasJson,
                        now = now
                    )
                }
            }
        }
    }

    /** 解析 appliedDeltasJson，失败返回 null */
    fun parseApplied(appliedDeltasJson: String): AppliedDetail? =
        parseAppliedDetail(appliedDeltasJson)

    /** 序列化应用明细 */
    fun serializeApplied(detail: AppliedDetail): String =
        json.encodeToString(AppliedDetail.serializer(), detail)

    /** difficulty 取最近合法值（AI 乱给值时的兜底） */
    private fun nearestAllowedDifficulty(raw: Double?): Double {
        if (raw == null) return 0.5
        return ALLOWED_DIFFICULTY.minByOrNull { kotlin.math.abs(it - raw) } ?: 0.5
    }

    /**
     * HP 规则（SPEC §4.3）：
     * sleepHours≥7 → +2；6~7 → 0；<6 → −5；stayedUpLate → −8（叠加）；
     * exercised → +3；sick → −10；extraDelta 直接相加（钳制 −10~+3）
     */
    fun computeHpDelta(signal: HpSignal?): Double {
        if (signal == null) return 0.0
        var delta = 0.0
        signal.sleepHours?.let { hours ->
            delta += when {
                hours >= 7.0 -> 2.0
                hours >= 6.0 -> 0.0
                else -> -5.0
            }
        }
        if (signal.stayedUpLate) delta -= 8.0
        if (signal.exercised) delta += 3.0
        if (signal.sick) delta -= 10.0
        delta += (signal.extraDelta ?: 0.0).coerceIn(-10.0, 3.0)
        return delta
    }

    // ---------- 每日结算（逆水行舟） ----------

    /**
     * 每日结算（SPEC §4.2），幂等：同一天只执行一次。
     * App 启动 + WorkManager 都会调用本方法。
     */
    suspend fun settleIfNeeded(now: Long = System.currentTimeMillis()): Boolean {
        val todayStart = dayStartMillis(now)
        val last = settings.lastSettlementDayStart.first()
        if (last >= todayStart) return false // 今天已结算过
        applyDailySettlement(now)
        settings.setLastSettlementDayStart(todayStart)
        return true
    }

    /**
     * 逆水行舟每日结算：
     * 按 groupKey 判断"昨天是否有相关行动"（查昨日 ActionLog 的 appliedDeltasJson）；
     * 无行动 missedDays+1；≤2 冻结；≥3 衰减 0.05 × (missedDays-2)^1.2，下限 0 不破；
     * 最后清零所有 todayDelta。每次衰减写 DeltaRecord（source=decay）。
     */
    suspend fun applyDailySettlement(now: Long = System.currentTimeMillis()) {
        db.withTransaction {
            val todayStart = dayStartMillis(now)
            val yesterdayStart = todayStart - 24L * 3600 * 1000

            // 收集昨天有行动的主属性分组集合（按 groupKey）
            val actedGroups = mutableSetOf<String>()
            db.actionLogDao().getRange(yesterdayStart, todayStart).forEach { log ->
                parseApplied(log.appliedDeltasJson)?.deltas?.forEach { d ->
                    actedGroups.add(Targets.groupOf(d.target))
                }
            }

            val updated = mutableListOf<AttributeEntity>()
            db.attributeDao().getAll().forEach { attr ->
                val group = attr.groupKey
                if (group in actedGroups) {
                    // 昨天有行动 → missedDays=0，数值不变动
                    updated.add(attr.copy(missedDays = 0, todayDelta = 0.0, updatedAt = now))
                } else {
                    // 昨天无行动 → missedDays+1
                    val missed = attr.missedDays + 1
                    var value = attr.value
                    if (missed >= 3) {
                        // 当日衰减 0.05 × (missedDays - 2)^1.2，下限 0 不破（衰减不返还）
                        val decay = DECAY_BASE * (missed - 2).toDouble().pow(DECAY_EXPONENT)
                        val appliedDecay = min(decay, value) // 实际衰减量（不破 0）
                        value -= appliedDecay
                        if (appliedDecay > 0.0) {
                            record(
                                target = attr.target,
                                delta = -appliedDecay,
                                source = SRC_DECAY,
                                reason = "连续未行动${missed}天，逆水行舟衰减",
                                detailJson = "{\"missedDays\":$missed,\"rate\":$decay}",
                                now = now
                            )
                        }
                    }
                    // missedDays ≤ 2 → 冻结，数值不变
                    updated.add(attr.copy(value = value, missedDays = missed, todayDelta = 0.0, updatedAt = now))
                }
            }
            db.attributeDao().upsertAll(updated)
        }
        // v0.3.1 §3：charm.sexual 每日被动修正（与衰减同批结算，settleIfNeeded 保证一天一次幂等）
        applySexualLinkage(now)
        // v0.3 §1.1：每日衰减后重算竞争力指数
        refreshCompetitiveness(now)
    }

    // ---------- charm.sexual 间接联动（v0.3.1 §3，每日结算时执行） ----------

    /**
     * 性能力每日被动修正（与体质/精神联动，AI 判定契约不变仍可判定该 target）：
     * - 体力组均值 ≥60 → +0.02/天（"体力充沛带动"）；<40 → −0.02/天（"体力亏虚拖累"）；中间 0
     * - 精神 spirit.mood >85（亢奋）→ −0.01/天；<50（低迷）→ −0.01/天
     * 每条修正写 DeltaRecord（target=charm.sexual，source=system，带原因），
     * 由 settleIfNeeded 的"一天一次"保证幂等。数值钳制 0–100，计入 todayDelta。
     */
    suspend fun applySexualLinkage(now: Long = System.currentTimeMillis()) {
        val attrs = db.attributeDao().getAll()
        val sexual = db.attributeDao().getByTarget("charm.sexual") ?: return // 无该子项则跳过
        val bodyAttrs = attrs.filter { it.groupKey == "body" }
        if (bodyAttrs.isEmpty()) return
        val bodyMean = bodyAttrs.map { it.value }.average()
        val mood = attrs.firstOrNull { it.target == "spirit.mood" }?.value

        // 逐条修正规则：(变动量, 原因)
        val adjustments = mutableListOf<Pair<Double, String>>()
        when {
            bodyMean >= 60.0 -> adjustments.add(0.02 to "体力充沛带动+0.02")
            bodyMean < 40.0 -> adjustments.add(-0.02 to "体力亏虚拖累−0.02")
        }
        if (mood != null) {
            when {
                mood > 85.0 -> adjustments.add(-0.01 to "精神亢奋损耗−0.01")
                mood < 50.0 -> adjustments.add(-0.01 to "精神低迷损耗−0.01")
            }
        }
        if (adjustments.isEmpty()) return

        db.withTransaction {
            var current = sexual
            adjustments.forEach { (delta, reason) ->
                val newValue = (current.value + delta).coerceIn(0.0, 100.0)
                val applied = newValue - current.value // 钳制后的实际变动（贴边时不写 0 变动记录）
                if (applied != 0.0) {
                    current = current.copy(
                        value = newValue,
                        todayDelta = current.todayDelta + applied,
                        updatedAt = now
                    )
                    db.attributeDao().update(current)
                    record(
                        target = "charm.sexual",
                        delta = applied,
                        source = SRC_SYSTEM,
                        reason = reason,
                        detailJson = "{\"kind\":\"sexual_linkage\",\"bodyMean\":$bodyMean,\"mood\":${mood ?: -1}}",
                        now = now
                    )
                }
            }
        }
    }

    /** 当前每日衰减速率（用于"衰减中 −x.xxxx/天"提示；missedDays<3 返回 0） */
    fun currentDecayRate(missedDays: Int): Double =
        if (missedDays >= 3) DECAY_BASE * (missedDays - 2).toDouble().pow(DECAY_EXPONENT) else 0.0

    // ---------- 动态技能（v0.2 §1） ----------

    /** 新建技能：target=skill.custom<时间戳>，初始值 10.0，写 manual 记录 */
    suspend fun addSkill(name: String, now: Long = System.currentTimeMillis()): AttributeEntity {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "技能名不能为空" }
        val maxOrder = db.attributeDao().getAll().maxOfOrNull { it.sortOrder } ?: 0
        val entity = AttributeEntity(
            target = "skill.custom$now", // 自定义技能用时间戳保证唯一
            groupKey = "skill",
            displayName = trimmed,
            sortOrder = maxOrder + 1,
            value = Targets.NEW_SKILL_INITIAL,
            lastActionDate = "",
            missedDays = 0,
            todayDelta = 0.0,
            updatedAt = now
        )
        db.withTransaction {
            db.attributeDao().upsert(entity)
            record(
                target = entity.target,
                delta = Targets.NEW_SKILL_INITIAL,
                source = SRC_MANUAL,
                reason = "新建技能「$trimmed」，初始值 ${Targets.fmt(Targets.NEW_SKILL_INITIAL)}",
                detailJson = "{\"name\":\"$trimmed\"}",
                now = now
            )
        }
        refreshCompetitiveness(now) // v0.3：新技能影响技能组均值
        return entity
    }

    /** 手动调整技能数值（技能详情页直接改分），写 manual 记录 */
    suspend fun adjustSkillValue(target: String, newValue: Double, note: String, now: Long = System.currentTimeMillis()) {
        val attr = db.attributeDao().getByTarget(target) ?: return
        val clamped = newValue.coerceIn(0.0, 100.0)
        val delta = clamped - attr.value
        if (delta == 0.0) return
        db.withTransaction {
            db.attributeDao().update(
                attr.copy(value = clamped, todayDelta = attr.todayDelta + delta, updatedAt = now)
            )
            record(
                target = target,
                delta = delta,
                source = SRC_MANUAL,
                reason = note.ifBlank { "手动调整技能数值" },
                detailJson = "{\"oldValue\":${attr.value},\"newValue\":$clamped}",
                now = now
            )
        }
        refreshCompetitiveness(now) // v0.3 §1.1
    }

    // ---------- 初始化导入（v0.2 §6 评估档案） ----------

    /** 导入评估档案结果：覆盖写入属性值，每条写 init 记录（reason=AI 给出的证据） */
    suspend fun applyInitImport(values: Map<String, Double>, evidences: Map<String, String>, now: Long = System.currentTimeMillis()) {
        db.withTransaction {
            values.forEach { (target, rawValue) ->
                val attr = db.attributeDao().getByTarget(target) ?: return@forEach // 未知 target 忽略
                val newValue = rawValue.coerceIn(0.0, 100.0)
                val delta = newValue - attr.value
                db.attributeDao().update(attr.copy(value = newValue, updatedAt = now))
                if (delta != 0.0) {
                    record(
                        target = target,
                        delta = delta,
                        source = SRC_INIT,
                        reason = evidences[target]?.ifBlank { "评估档案导入" } ?: "评估档案导入",
                        detailJson = "{\"oldValue\":${attr.value},\"newValue\":$newValue}",
                        now = now
                    )
                }
            }
        }
        refreshCompetitiveness(now) // v0.3 §1.1
    }

    // ---------- 自动化：Health Connect（v0.2 §8） ----------

    /** 今日是否已写过某类健康记录（幂等去重，kind 标记在 detailJson 里） */
    suspend fun hasAutoRecordToday(source: String, kind: String, now: Long = System.currentTimeMillis()): Boolean {
        val dayStart = dayStartMillis(now)
        return db.deltaRecordDao()
            .getBySourceInRange(source, dayStart, dayStart + 24L * 3600 * 1000)
            .any { it.detailJson.contains("\"kind\":\"$kind\"") }
    }

    /**
     * 健康同步·睡眠：昨日总睡眠时长按 HP 规则给分（HP<6h −5 / ≥7h +2 / 6~7h 0），写 health 记录。
     * @return true 表示实际写入
     */
    suspend fun applyHealthSleep(sleepHours: Double, now: Long = System.currentTimeMillis()): Boolean {
        if (hasAutoRecordToday(SRC_HEALTH, "sleep", now)) return false // 幂等：当天不重复计
        val hpDelta = computeHpDelta(HpSignal(sleepHours = sleepHours))
        if (hpDelta == 0.0) {
            // 即使 0 变动也写一条 0 记录占位防重复（不影响数值显示，详情页可看到来源）
            db.withTransaction {
                record(
                    target = Targets.HP_TARGET,
                    delta = 0.0,
                    source = SRC_HEALTH,
                    reason = "健康同步：昨日睡眠 ${Targets.fmt(sleepHours)}h，HP 不变",
                    detailJson = "{\"kind\":\"sleep\",\"sleepHours\":$sleepHours}",
                    now = now
                )
            }
            return true
        }
        db.withTransaction {
            val hp = db.hpDao().get() ?: HpEntity(id = 1, value = Targets.INITIAL_HP, updatedAt = now)
            db.hpDao().upsert(hp.copy(value = (hp.value + hpDelta).coerceIn(0.0, 100.0), updatedAt = now))
            record(
                target = Targets.HP_TARGET,
                delta = hpDelta,
                source = SRC_HEALTH,
                reason = "健康同步：昨日睡眠 ${Targets.fmt(sleepHours)}h",
                detailJson = "{\"kind\":\"sleep\",\"sleepHours\":$sleepHours}",
                now = now
            )
        }
        return true
    }

    /**
     * 健康同步·运动：昨日有运动 → body.endurance +0.05 且 HP +3（幂等，同一天不重复计）。
     * @return true 表示实际写入
     */
    suspend fun applyHealthExercise(now: Long = System.currentTimeMillis()): Boolean {
        if (hasAutoRecordToday(SRC_HEALTH, "exercise", now)) return false // 幂等
        val placeName = fetchPlaceName() // v0.3 §5：定位权限已开则记录大概位置
        db.withTransaction {
            // 耐力 +0.05（自动化加成不走增益公式、不占每日上限，但仍写 todayDelta）
            db.attributeDao().getByTarget("body.endurance")?.let { attr ->
                db.attributeDao().update(
                    attr.copy(
                        value = (attr.value + HEALTH_EXERCISE_ENDURANCE_GAIN).coerceIn(0.0, 100.0),
                        todayDelta = attr.todayDelta + HEALTH_EXERCISE_ENDURANCE_GAIN,
                        updatedAt = now
                    )
                )
                record(
                    target = "body.endurance",
                    delta = HEALTH_EXERCISE_ENDURANCE_GAIN,
                    source = SRC_HEALTH,
                    reason = "健康同步：昨日有运动记录",
                    detailJson = "{\"kind\":\"exercise\"}",
                    now = now,
                    locationName = placeName
                )
            }
            // HP +3
            val hp = db.hpDao().get() ?: HpEntity(id = 1, value = Targets.INITIAL_HP, updatedAt = now)
            db.hpDao().upsert(hp.copy(value = (hp.value + HEALTH_EXERCISE_HP_GAIN).coerceIn(0.0, 100.0), updatedAt = now))
            record(
                target = Targets.HP_TARGET,
                delta = HEALTH_EXERCISE_HP_GAIN,
                source = SRC_HEALTH,
                reason = "健康同步：昨日有运动记录，HP +3",
                detailJson = "{\"kind\":\"exercise\"}",
                now = now,
                locationName = placeName
            )
        }
        refreshCompetitiveness(now) // v0.3 §1.1：耐力变动影响竞争力
        return true
    }

    // ---------- 自动化：屏幕使用统计（v0.2 §9） ----------

    /** 短视频超标扣分：昨日抖音+快手前台 > 2h → spirit.discipline −0.2（幂等，写 usage 记录） */
    suspend fun applyUsageShortVideoPenalty(totalMillis: Long, now: Long = System.currentTimeMillis()): Boolean {
        if (hasAutoRecordToday(SRC_USAGE, "shortvideo", now)) return false // 幂等
        val placeName = fetchPlaceName() // v0.3 §5
        db.withTransaction {
            db.attributeDao().getByTarget("spirit.discipline")?.let { attr ->
                db.attributeDao().update(
                    attr.copy(
                        value = (attr.value - SHORT_VIDEO_DISCIPLINE_PENALTY).coerceIn(0.0, 100.0),
                        todayDelta = attr.todayDelta - SHORT_VIDEO_DISCIPLINE_PENALTY,
                        updatedAt = now
                    )
                )
                record(
                    target = "spirit.discipline",
                    delta = -SHORT_VIDEO_DISCIPLINE_PENALTY,
                    source = SRC_USAGE,
                    reason = "昨日短视频 ${totalMillis / 60000} 分钟，超过 2 小时上限",
                    detailJson = "{\"kind\":\"shortvideo\",\"totalMillis\":$totalMillis}",
                    now = now,
                    locationName = placeName
                )
            }
        }
        refreshCompetitiveness(now) // v0.3 §1.1：自律扣分影响竞争力
        return true
    }

    /** 熬夜标记：0:00-5:00 娱乐 App 前台 > 30min → HP −8（幂等，写 usage 记录） */
    suspend fun applyUsageLateNight(totalMillis: Long, now: Long = System.currentTimeMillis()): Boolean {
        if (hasAutoRecordToday(SRC_USAGE, "latenight", now)) return false // 幂等
        db.withTransaction {
            val hp = db.hpDao().get() ?: HpEntity(id = 1, value = Targets.INITIAL_HP, updatedAt = now)
            db.hpDao().upsert(hp.copy(value = (hp.value - LATE_NIGHT_HP_PENALTY).coerceIn(0.0, 100.0), updatedAt = now))
            record(
                target = Targets.HP_TARGET,
                delta = -LATE_NIGHT_HP_PENALTY,
                source = SRC_USAGE,
                reason = "熬夜标记：凌晨 0-5 点娱乐 App ${totalMillis / 60000} 分钟",
                detailJson = "{\"kind\":\"latenight\",\"totalMillis\":$totalMillis}",
                now = now
            )
        }
        return true
    }
}
