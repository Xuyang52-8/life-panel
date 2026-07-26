package com.systempanel.app.api

import kotlinx.serialization.Serializable

/** 单条判定：增益型（quality+difficulty）或扣分型（penalty） */
@Serializable
data class Judgment(
    val target: String,
    val quality: Double? = null,
    val difficulty: Double? = null,
    val penalty: Double? = null,
    val reason: String = ""
)

/** HP 结构化信号：数值由本地引擎计算，绝不直接采用 AI 给的数值 */
@Serializable
data class HpSignal(
    val sleepHours: Double? = null,
    val stayedUpLate: Boolean = false,
    val exercised: Boolean = false,
    val sick: Boolean = false,
    val extraDelta: Double? = null,
    val reason: String = ""
)

/** AI 建议的新技能（v0.2 §1：skill 类允许 AI 建议，用户确认后才创建） */
@Serializable
data class SuggestSkill(
    val name: String,
    val reason: String = ""
)

/**
 * 当前事项信号（v0.3 §4）：
 * AI 只做识别，不主动派任务——用户说"我开始备考Python"→ add；
 * 说"我考完二级了"→ 匹配已有事项 complete；无关则 none。
 */
@Serializable
data class FocusSignal(
    val action: String = "none", // add / complete / none
    val text: String = ""        // 事项文本（complete 时为匹配到的已有事项原文）
)

/**
 * AI 判定响应（response_format=json_object 的解析结果）。
 * v0.2 §4：route 分流 —— action 只判行动 / thought 只写想法集 / mixed 两者都做。
 */
@Serializable
data class JudgmentResponse(
    val route: String = "action",
    val judgments: List<Judgment> = emptyList(),
    val hp: HpSignal? = null,
    val suggestSkill: SuggestSkill? = null,
    val focus: FocusSignal? = null, // v0.3 §4：当前事项识别（add/complete/none）
    val comment: String = ""
)

// ---------- 初始化导入（v0.2 §6 评估档案） ----------

/** 单条档案映射：target 初始值（0-100，保守）+ 一句证据 */
@Serializable
data class InitValue(
    val target: String,
    val value: Double,
    val evidence: String = ""
)

/** 评估档案解析响应 */
@Serializable
data class InitImportResponse(
    val values: List<InitValue> = emptyList()
)

// ---------- 想法周报（v0.2 §4） ----------

/** 周报聚类标签回填：i 为输入列表中的序号（0 起），label 为 AI 自创分类名 */
@Serializable
data class ThoughtLabel(
    val i: Int,
    val label: String
)

/** 周报响应：report 为周报正文；labels 用于回填每条想法的 clusterLabel */
@Serializable
data class WeeklyReportResponse(
    val report: String = "",
    val labels: List<ThoughtLabel> = emptyList()
)

// ---------- DeepSeek API 请求/响应结构 ----------

@Serializable
data class ChatMessage(
    val role: String,
    val content: String
)

@Serializable
data class ResponseFormat(
    val type: String
)

@Serializable
data class ChatRequest(
    val model: String,
    val messages: List<ChatMessage>,
    val temperature: Double = 0.3,
    val response_format: ResponseFormat? = null,
    val max_tokens: Int? = null // v0.2.1：测试连接用最小请求（10），其余请求不限
)

@Serializable
data class ChatChoice(
    val message: ChatMessage
)

@Serializable
data class ChatResponse(
    val choices: List<ChatChoice> = emptyList()
)
