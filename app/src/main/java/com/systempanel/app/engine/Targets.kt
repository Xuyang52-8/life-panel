package com.systempanel.app.engine

/**
 * 属性 target 常量与种子数据（v0.2 §1，单一事实来源）。
 * 六大主属性：body 体力 / mind 智力 / skill 技能 / exp 经验 / spirit 精神 / charm 魅力。
 * 技能为动态列表：用户可"＋添加技能"（target=skill.custom<时间戳>，初始值 10.0）。
 */
object Targets {

    /** 种子条目：target + 分组 + 中文名 + 初始值 */
    data class Seed(
        val target: String,
        val groupKey: String,
        val displayName: String,
        val initialValue: Double
    )

    /** 六大主属性分组（固定顺序） */
    val GROUPS = listOf("body", "mind", "skill", "exp", "spirit", "charm")

    /** SPEC_v0.2 §1 种子数据 */
    val SEEDS = listOf(
        // 体力
        Seed("body.strength", "body", "力量", 32.5),
        Seed("body.endurance", "body", "耐力", 28.0),
        Seed("body.shape", "body", "形体", 45.0),
        // 智力
        Seed("mind.knowledge", "mind", "知识", 30.0),
        Seed("mind.thinking", "mind", "思维", 35.0),
        Seed("mind.learning", "mind", "学习力", 38.0),
        // 技能（动态列表，种子两项）
        Seed("skill.python", "skill", "Python(备考中)", 12.0),
        Seed("skill.cad", "skill", "CAD(基础)", 20.0),
        // 经验
        Seed("exp.project", "exp", "项目实战", 15.0),
        Seed("exp.social", "exp", "社会阅历", 22.0),
        Seed("exp.pitfall", "exp", "踩坑记录", 18.0),
        // 精神
        Seed("spirit.discipline", "spirit", "自律", 35.0),
        Seed("spirit.mood", "spirit", "心境", 60.0),
        // 魅力（v0.3 新增子项 charm.sexual 性能力，初始 35.0，与体质强相关）
        Seed("charm.expression", "charm", "表达", 40.0),
        Seed("charm.image", "charm", "形象", 45.0),
        Seed("charm.social", "charm", "社交", 38.0),
        Seed("charm.sexual", "charm", "性能力", 35.0)
    )

    /** HP 初始值 */
    const val INITIAL_HP = 96.5

    /** 新增技能初始值（SPEC_v0.2 §1） */
    const val NEW_SKILL_INITIAL = 10.0

    /** HP 在 DeltaRecord 中使用的伪 target */
    const val HP_TARGET = "hp"

    /** 竞争力指数在 DeltaRecord 中使用的伪 target（v0.3 §1.1，source=system） */
    const val META_COMPETITIVENESS = "meta.competitiveness"

    /** 取 target 归属的主属性分组（groupKey 即 target 前缀） */
    fun groupOf(target: String): String =
        if (target.contains('.')) target.substringBefore('.') else target

    /** 主属性分组中文名 */
    fun groupDisplayName(groupKey: String): String = when (groupKey) {
        "body" -> "体力"
        "mind" -> "智力"
        "skill" -> "技能"
        "exp" -> "经验"
        "spirit" -> "精神"
        "charm" -> "魅力"
        else -> groupKey
    }

    /** 时间线/日志里 target 的显示名（hp/竞争力 特殊处理，其余回退原名） */
    fun displayNameOf(target: String, entityName: String? = null): String = when {
        target == HP_TARGET -> "HP"
        target == META_COMPETITIVENESS -> "竞争力指数"
        entityName != null -> entityName
        else -> target
    }

    /** 数值统一显示 4 位小数 */
    fun fmt(value: Double): String = String.format("%.4f", value)
}
