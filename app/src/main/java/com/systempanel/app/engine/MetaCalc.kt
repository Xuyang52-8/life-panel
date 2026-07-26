package com.systempanel.app.engine

import com.systempanel.app.data.AttributeEntity
import kotlin.math.pow

/**
 * 高档属性纯计算（v0.3 §1，只读合成值，不可手动改）：
 * - 竞争力指数：六大主属性均值的加权合成（body×0.15 + mind×0.15 + skill×0.25 + exp×0.20 + spirit×0.15 + charm×0.10）
 * - 等级与经验：总经验 = 全部正向 DeltaRecord 的 delta 累加（只增不减）；
 *   升到 LV.n 所需累计经验 = 3×n^1.6（n 从 1 起）。
 * 本对象无状态，ViewModel 与 Widget 共用同一套公式。
 */
object MetaCalc {

    /** 六大主属性 → 竞争力权重（v0.3 §1.1） */
    val COMP_WEIGHTS = mapOf(
        "body" to 0.15,
        "mind" to 0.15,
        "skill" to 0.25,
        "exp" to 0.20,
        "spirit" to 0.15,
        "charm" to 0.10
    )

    /** 某主属性分组的总值（子项均值；空组按 0 计） */
    fun groupMean(attrs: List<AttributeEntity>, groupKey: String): Double {
        val values = attrs.filter { it.groupKey == groupKey }.map { it.value }
        return if (values.isEmpty()) 0.0 else values.sum() / values.size
    }

    /** 竞争力指数 = 六大主属性均值的加权合成（0-100，显示 4 位小数） */
    fun competitiveness(attrs: List<AttributeEntity>): Double =
        COMP_WEIGHTS.entries.sumOf { (group, weight) -> groupMean(attrs, group) * weight }

    /** 升到 LV.n 所需累计经验（n 从 1 起） */
    fun expForLevel(n: Int): Double = 3.0 * n.toDouble().pow(1.6)

    /** 等级信息快照 */
    data class LevelInfo(
        val level: Int,          // 当前等级（最低 LV.1）
        val totalExp: Double,    // 总经验
        val levelBase: Double,   // 当前等级所需累计经验
        val nextLevelExp: Double // 下一级所需累计经验
    ) {
        /** 当前级经验进度 0f~1f（经验条用） */
        val progress: Float
            get() = ((totalExp - levelBase) / (nextLevelExp - levelBase))
                .toFloat().coerceIn(0f, 1f)

        /** 距下一级还差的经验（"距 LV.n+1 还差 X.XX"） */
        val remaining: Double get() = (nextLevelExp - totalExp).coerceAtLeast(0.0)
    }

    /**
     * 由总经验计算等级信息：
     * 等级 = 满足 totalExp >= 3×n^1.6 的最大 n，最低 LV.1（新用户从 LV.1 起步）。
     */
    fun levelInfo(totalExp: Double): LevelInfo {
        var level = 1
        while (totalExp >= expForLevel(level + 1)) {
            level++
            if (level > 999) break // 防御性上限，避免异常数据死循环
        }
        return LevelInfo(
            level = level,
            totalExp = totalExp,
            levelBase = expForLevel(level),
            nextLevelExp = expForLevel(level + 1)
        )
    }
}
