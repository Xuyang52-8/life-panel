package com.systempanel.app.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * DeepSeek API 客户端（契约见 SPEC §5 + SPEC_v0.2 §4/§6）：
 * POST https://api.deepseek.com/chat/completions，model=deepseek-chat，
 * 判定/导入/周报请求 response_format=json_object，temperature 0.3，超时 60s，失败重试 1 次。
 */
class DeepSeekClient {

    companion object {
        private const val ENDPOINT = "https://api.deepseek.com/chat/completions"
        private const val MODEL = "deepseek-chat"

        /** 判定 system prompt（SPEC §5 + v0.2 §1/§4：target 枚举扩展 + route 分流 + suggestSkill） */
        private const val JUDGE_SYSTEM_PROMPT = """
你是"人生系统"的判定核心，冷静、精确、不讨好用户。
先判断用户录入内容的性质，输出严格 JSON，不要输出任何其他文字。格式如下：
{
  "route": "action 或 thought 或 mixed",
  "judgments": [
    {"target": "枚举之一", "quality": 0.0~1.0, "difficulty": 0.2/0.5/1.0/1.5/2.0 之一, "reason": "一句话"}
  ],
  "hp": {"sleepHours": 数字或null, "stayedUpLate": true/false, "exercised": true/false, "sick": true/false, "extraDelta": -10~+3 的数字, "reason": "一句话"},
  "suggestSkill": {"name": "技能名", "reason": "一句话"} 或 null,
  "comment": "一句系统旁白，冷静注视感，不尬"
}
route 分流规则：
- action：内容主要是已经发生的行为/行动 → 正常判定属性，不写想法。
- thought：内容主要是想法、碎碎念、情绪、幻想、计划、灵感（没有实际行动）→ judgments 为空、hp 为 null，不写任何属性。
- mixed：既有实际行动又有想法感慨 → 只判行动部分（想法部分由系统另行保存）。
target 枚举：body.strength, body.endurance, body.shape, mind.knowledge, mind.thinking, mind.learning, skill.python, skill.cad, exp.project, exp.social, exp.pitfall, spirit.discipline, spirit.mood, charm.expression, charm.image, charm.social，以及用户自定义技能（见快照中的 skill.custom* 条目）。
规则：
1. 只判与行为明确相关的 target，不确定的行为宁可不判，不要乱加分。
2. 普通日常小事（吃饭、走路、闲聊）quality 应很低（0.05~0.15）。
3. 若行为属于堕落类（熬夜刷短视频、暴食、酗酒、拖延摆烂等），该项用 {"target": "...", "penalty": 0~0.5, "reason": "..."} 代替 quality/difficulty。
4. hp 对象仅在用户提到睡眠、熬夜、运动、生病或明显影响健康的行为时给出，否则 hp 为 null。
5. extraDelta 用于其他明显影响健康的行为，范围 -10~+3，没有就给 0。
6. 若行为体现了一项快照中不存在的技能（如新学的工具/语言/手艺），不要直接判定该技能，改为填 suggestSkill（名字简短），由用户确认后创建；不需要建议时 suggestSkill 为 null。
"""

        /** 申诉追加说明（SPEC §5：终审，可维持或修改，输出同格式 JSON） */
        private const val APPEAL_SUFFIX = """
这是用户申诉。你是终审，可维持或修改原判定，输出与原来完全同格式的 JSON。
"""

        /** 简报 system prompt（SPEC §5：300 字内中文日报，不用 json_object；v0.2 附加碎碎念段落） */
        private const val REPORT_SYSTEM_PROMPT = """
你是"人生系统"的旁白。根据用户给出的当日行动日志、属性变动汇总、断档警告与今日碎碎念，
写一份 300 字以内的中文日报，系统旁白风格（冷静、克制、有注视感）：
包含今日变动总结、即将衰减的警告、今日碎碎念的简要点评（若有）、以及明日的一个具体建议。
直接输出日报正文，不要输出标题或其他格式标记。
"""

        /** 初始化导入 system prompt（v0.2 §6：档案 → 各 target 初始值 + 证据，json_object） */
        private const val INIT_IMPORT_PROMPT = """
你是"人生系统"的评估档案解析器。用户会粘贴一段个人评估档案（自我描述/测评结果），
请把它映射为各属性 target 的初始值（0-100 的数值，务必保守：普通人大部分在 20~50 之间，
没有证据支持的项给低值），每条附一句来自档案的证据。
输出严格 JSON，不要输出任何其他文字：
{"values": [{"target": "枚举之一", "value": 0~100, "evidence": "一句证据"}]}
target 枚举：body.strength, body.endurance, body.shape, mind.knowledge, mind.thinking, mind.learning, skill.python, skill.cad, exp.project, exp.social, exp.pitfall, spirit.discipline, spirit.mood, charm.expression, charm.image, charm.social。
只输出档案中有依据的 target，没有依据的不要输出。
"""

        /** 想法周报 system prompt（v0.2 §4：聚类 + 总结 + 幻想:计划:行动 比例点评，json_object） */
        private const val WEEKLY_REPORT_PROMPT = """
你是"人生系统"的周报分析员。用户会给出近 7 天的全部想法（碎碎念），格式为"[序号] 内容"。
请完成：
1. 按内容聚类分类（分类名由你根据内容自创，如 幻想/展望/灵感/计划/吐槽），给出每类条数。
2. 一句总结本周想法状态。
3. 点评"幻想:计划:行动"的比例（空谈多还是落地多）。
同时给每条想法打一个临时标签（分类名之一）。
输出严格 JSON：
{"report": "周报正文（含分类条数、一句总结、比例点评，300 字以内）",
 "labels": [{"i": 序号数字, "label": "分类名"}]}
labels 必须覆盖输入的每一条，序号与输入一致。
"""
    }

    private val json = Json { ignoreUnknownKeys = true }

    /** 60s 超时的 OkHttp 客户端 */
    private val client = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    /** 判定结果：原始 JSON 文本 + 解析结构（原始 JSON 需入库留档） */
    data class JudgmentOutcome(
        val rawJson: String,
        val parsed: JudgmentResponse
    )

    /**
     * 行为判定（统一入口，AI 分流）：用户录入原文 + 当前属性快照 → 判定结果（含 route）。
     * @param appealContext 非空时表示申诉：传入"原判定JSON + 用户申诉理由"
     */
    suspend fun judge(
        apiKey: String,
        rawText: String,
        attributeSnapshot: String,
        appealContext: String? = null
    ): Result<JudgmentOutcome> = withContext(Dispatchers.IO) {
        val systemPrompt = if (appealContext == null) JUDGE_SYSTEM_PROMPT
        else JUDGE_SYSTEM_PROMPT + APPEAL_SUFFIX
        val userContent = buildString {
            if (appealContext != null) {
                append("【原判定 JSON 与申诉理由】\n").append(appealContext).append("\n\n")
            }
            append("【录入内容】\n").append(rawText)
            append("\n\n【当前属性快照（基数参考）】\n").append(attributeSnapshot)
        }
        val request = ChatRequest(
            model = MODEL,
            messages = listOf(
                ChatMessage(role = "system", content = systemPrompt),
                ChatMessage(role = "user", content = userContent)
            ),
            temperature = 0.3,
            response_format = ResponseFormat(type = "json_object")
        )
        postWithRetry(apiKey, request).mapCatching { body ->
            val content = extractContent(body)
            JudgmentOutcome(
                rawJson = content,
                parsed = json.decodeFromString(JudgmentResponse.serializer(), content)
            )
        }
    }

    /**
     * 生成每日简报（不用 json_object，输出纯文本日报）
     * @param summary 当日日志 + 属性变动汇总 + 断档警告 + 今日碎碎念
     */
    suspend fun generateReport(apiKey: String, summary: String): Result<String> =
        withContext(Dispatchers.IO) {
            val request = ChatRequest(
                model = MODEL,
                messages = listOf(
                    ChatMessage(role = "system", content = REPORT_SYSTEM_PROMPT),
                    ChatMessage(role = "user", content = summary)
                ),
                temperature = 0.3,
                response_format = null
            )
            postWithRetry(apiKey, request).mapCatching { extractContent(it) }
        }

    /** 初始化导入：评估档案原文 → 各 target 初始值 + 证据（json_object，保守） */
    suspend fun parseInitProfile(apiKey: String, profileText: String): Result<InitImportResponse> =
        withContext(Dispatchers.IO) {
            val request = ChatRequest(
                model = MODEL,
                messages = listOf(
                    ChatMessage(role = "system", content = INIT_IMPORT_PROMPT),
                    ChatMessage(role = "user", content = profileText.take(4000)) // 超长截断
                ),
                temperature = 0.3,
                response_format = ResponseFormat(type = "json_object")
            )
            postWithRetry(apiKey, request).mapCatching { body ->
                json.decodeFromString(InitImportResponse.serializer(), extractContent(body))
            }
        }

    /** 想法周报：编号想法列表文本 → 周报正文 + 每条聚类标签（json_object） */
    suspend fun generateWeeklyReport(apiKey: String, indexedThoughts: String): Result<WeeklyReportResponse> =
        withContext(Dispatchers.IO) {
            val request = ChatRequest(
                model = MODEL,
                messages = listOf(
                    ChatMessage(role = "system", content = WEEKLY_REPORT_PROMPT),
                    ChatMessage(role = "user", content = indexedThoughts)
                ),
                temperature = 0.3,
                response_format = ResponseFormat(type = "json_object")
            )
            postWithRetry(apiKey, request).mapCatching { body ->
                json.decodeFromString(WeeklyReportResponse.serializer(), extractContent(body))
            }
        }

    /** POST 请求，失败重试 1 次 */
    private fun postWithRetry(apiKey: String, chatRequest: ChatRequest): Result<String> {
        var lastError: Throwable? = null
        repeat(2) { attempt ->
            try {
                return executePost(apiKey, chatRequest)
            } catch (e: Throwable) {
                lastError = e // 第 1 次失败进入重试
            }
        }
        return Result.failure(lastError ?: IllegalStateException("请求失败"))
    }

    /** 单次 POST 执行 */
    private fun executePost(apiKey: String, chatRequest: ChatRequest): Result<String> {
        val bodyJson = json.encodeToString(ChatRequest.serializer(), chatRequest)
        val request = Request.Builder()
            .url(ENDPOINT)
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("DeepSeek API 错误 ${response.code}: ${body.take(200)}")
            }
            return Result.success(body)
        }
    }

    /** 从 chat completions 响应中提取 message.content */
    private fun extractContent(responseBody: String): String {
        val chat = json.decodeFromString(ChatResponse.serializer(), responseBody)
        return chat.choices.firstOrNull()?.message?.content
            ?: throw IllegalStateException("API 响应缺少 choices")
    }
}
