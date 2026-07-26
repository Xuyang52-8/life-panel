package com.systempanel.app.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * DeepSeek API 客户端（契约见 SPEC §5 + SPEC_v0.2 §4/§6 + SPEC_v0.2.1 修1/修2）：
 * POST {apiBaseUrl}/chat/completions，模型与地址全部来自 DataStore 配置
 * （默认 deepseek-v4-flash / https://api.deepseek.com；不额外传 thinking 参数，
 * v4-flash 默认非思考模式，行为等同旧 deepseek-chat）。
 * 判定/导入/周报请求 response_format=json_object，temperature 0.3，超时 60s，网络类失败重试 1 次。
 *
 * v0.2.1 模型兼容层：
 * - 收到 HTTP 400 且响应体含 "supported API model names are" 时，正则解析模型名列表，
 *   取第一个自动重试一次；成功后通过 onModelAutoSwitch 回调把新模型名写回 DataStore 持久化。
 * - 错误人话化（ApiException.humanMessage）：401/402/403/400/超时各有中文主文案，
 *   原始错误保留在 rawDetail 供"查看详情"展开。
 */

/** 一次请求所需的 API 配置（来自 DataStore，每次调用实时读取） */
data class ApiConfig(
    val apiKey: String,
    val baseUrl: String,
    val model: String
)

/** API 异常：kind 决定人话主文案，rawDetail 保留 HTTP 状态码与原始响应体供展开查看 */
class ApiException(
    val kind: Kind,
    val rawDetail: String
) : Exception(kind.humanMessage) {

    /** 错误类别 → 人话主文案（SPEC_v0.2.1 修1） */
    enum class Kind(val humanMessage: String) {
        INVALID_KEY("API Key 无效，请到设置页检查"),
        NO_BALANCE("账户余额不足或无权限，请到 DeepSeek 控制台查看"),
        BAD_REQUEST("请求格式异常（详情可展开）"),
        NETWORK("网络不通，请检查网络（API 无需梯子）"),
        SERVER("DeepSeek 服务暂时异常，请稍后再试"),
        UNKNOWN("请求失败（详情可展开）")
    }
}

class DeepSeekClient(
    /** 实时读取当前 API 配置（key/baseUrl/model） */
    private val configProvider: suspend () -> ApiConfig,
    /** 400 自动容错成功后回调：把自动切换的模型名持久化并提示用户 */
    private val onModelAutoSwitch: suspend (newModel: String) -> Unit = {}
) {

    companion object {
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
  "focus": {"action": "add 或 complete 或 none", "text": "事项文本"},
  "comment": "一句系统旁白，冷静注视感，不尬"
}
route 分流规则：
- action：内容主要是已经发生的行为/行动 → 正常判定属性，不写想法。
- thought：内容主要是想法、碎碎念、情绪、幻想、计划、灵感（没有实际行动）→ judgments 为空、hp 为 null，不写任何属性。
- mixed：既有实际行动又有想法感慨 → 只判行动部分（想法部分由系统另行保存）。
target 枚举：body.strength, body.endurance, body.shape, mind.knowledge, mind.thinking, mind.learning, skill.python, skill.cad, exp.project, exp.social, exp.pitfall, spirit.discipline, spirit.mood, charm.expression, charm.image, charm.social, charm.sexual，以及用户自定义技能（见快照中的 skill.custom* 条目）。
charm.sexual（性能力）说明：该项与体质强相关——锻炼、作息、睡眠、健康状态等判定可联动该项（如规律锻炼/良好睡眠可小幅加分，长期熬夜/生病可扣分）。
focus 当前事项识别规则（只做识别，不主动派任务）：
- 用户明确说"我开始做某事"（如"我开始备考Python"）→ {"action": "add", "text": "备考Python"}。
- 用户明确说某件进行中的事完成了（如"我考完二级了"）→ 从【当前事项列表】中匹配最相近的一项，{"action": "complete", "text": "匹配到的列表原文"}。
- 其余情况一律 {"action": "none", "text": ""}。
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
target 枚举：body.strength, body.endurance, body.shape, mind.knowledge, mind.thinking, mind.learning, skill.python, skill.cad, exp.project, exp.social, exp.pitfall, spirit.discipline, spirit.mood, charm.expression, charm.image, charm.social, charm.sexual。
只输出档案中有依据的 target，没有依据的不要输出。
"""

        /** 稀缺性评估 system prompt（v0.3 §1.3：非 json_object，两行纯文本：分数 + 一句评语） */
        private const val SCARCITY_PROMPT = """
你是"人生系统"的稀缺性评估员。用户会给出其技能组与经验组全项数值、近30天变动摘要与最近想法关键词。
请从"组合稀缺度"视角评估此人在人群中的稀缺性：单项常见不算稀缺，独特的技能×经验组合才算。
冷静、克制、不吹捧，宁低勿高。
输出恰好两行纯文本，不要输出任何其他内容：
第一行：0-100 的稀缺性分数（保留 4 位小数，如 42.7315）
第二行：一句评语（30 字以内，指出组合亮点或平庸之处）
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

        /** 从 400 响应体中解析官方给出的可用模型名列表（"supported API model names are: a, b, c"） */
        fun parseSupportedModels(errorBody: String): List<String> {
            val match = Regex(
                """supported API model names are[:：]?\s*([A-Za-z0-9.,_\- ]+)""",
                RegexOption.IGNORE_CASE
            ).find(errorBody) ?: return emptyList()
            return match.groupValues[1]
                .split(',', '，')
                .map { it.trim().trimEnd('.') }
                .filter { it.isNotBlank() }
        }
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
        rawText: String,
        attributeSnapshot: String,
        appealContext: String? = null,
        activeFocusItems: List<String> = emptyList() // v0.3 §4：当前事项列表（complete 匹配用）
    ): Result<JudgmentOutcome> = withContext(Dispatchers.IO) {
        val systemPrompt = if (appealContext == null) JUDGE_SYSTEM_PROMPT
        else JUDGE_SYSTEM_PROMPT + APPEAL_SUFFIX
        val userContent = buildString {
            if (appealContext != null) {
                append("【原判定 JSON 与申诉理由】\n").append(appealContext).append("\n\n")
            }
            append("【录入内容】\n").append(rawText)
            append("\n\n【当前属性快照（基数参考）】\n").append(attributeSnapshot)
            // v0.3 §4：附上进行中事项，供 focus.complete 匹配原文
            append("\n\n【当前事项列表】\n")
            if (activeFocusItems.isEmpty()) {
                append("（空）")
            } else {
                activeFocusItems.forEach { append("- ").append(it).append("\n") }
            }
        }
        postWithModelFallback { model ->
            ChatRequest(
                model = model,
                messages = listOf(
                    ChatMessage(role = "system", content = systemPrompt),
                    ChatMessage(role = "user", content = userContent)
                ),
                temperature = 0.3,
                response_format = ResponseFormat(type = "json_object")
            )
        }.mapCatching { (body, _) ->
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
    suspend fun generateReport(summary: String): Result<String> =
        withContext(Dispatchers.IO) {
            postWithModelFallback { model ->
                ChatRequest(
                    model = model,
                    messages = listOf(
                        ChatMessage(role = "system", content = REPORT_SYSTEM_PROMPT),
                        ChatMessage(role = "user", content = summary)
                    ),
                    temperature = 0.3,
                    response_format = null
                )
            }.mapCatching { (body, _) -> extractContent(body) }
        }

    /** 初始化导入：评估档案原文 → 各 target 初始值 + 证据（json_object，保守） */
    suspend fun parseInitProfile(profileText: String): Result<InitImportResponse> =
        withContext(Dispatchers.IO) {
            postWithModelFallback { model ->
                ChatRequest(
                    model = model,
                    messages = listOf(
                        ChatMessage(role = "system", content = INIT_IMPORT_PROMPT),
                        ChatMessage(role = "user", content = profileText.take(4000)) // 超长截断
                    ),
                    temperature = 0.3,
                    response_format = ResponseFormat(type = "json_object")
                )
            }.mapCatching { (body, _) ->
                json.decodeFromString(InitImportResponse.serializer(), extractContent(body))
            }
        }

    /** 稀缺性评估结果：分数(0-100，4位小数) + 一句评语 */
    data class ScarcityOutcome(
        val score: Double,
        val comment: String
    )

    /**
     * 稀缺性月度评估（v0.3 §1.3，非 json_object）：
     * 输入技能/经验全项 + 近30天变动摘要 + 最近想法关键词；输出两行纯文本（分数 + 评语）并解析。
     */
    suspend fun evaluateScarcity(summary: String): Result<ScarcityOutcome> =
        withContext(Dispatchers.IO) {
            postWithModelFallback { model ->
                ChatRequest(
                    model = model,
                    messages = listOf(
                        ChatMessage(role = "system", content = SCARCITY_PROMPT),
                        ChatMessage(role = "user", content = summary)
                    ),
                    temperature = 0.3,
                    response_format = null
                )
            }.mapCatching { (body, _) ->
                val lines = extractContent(body).lines()
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                // 第一行分数（容错：从行中提取第一个数字），第二行评语
                val scoreRaw = lines.firstOrNull()
                    ?: throw IllegalStateException("稀缺性评估响应为空")
                val score = Regex("""\d+(\.\d+)?""").find(scoreRaw)?.value?.toDoubleOrNull()
                    ?: throw IllegalStateException("稀缺性评估分数解析失败：$scoreRaw")
                ScarcityOutcome(
                    score = score.coerceIn(0.0, 100.0),
                    comment = lines.getOrNull(1) ?: ""
                )
            }
        }

    /** 想法周报：编号想法列表文本 → 周报正文 + 每条聚类标签（json_object） */
    suspend fun generateWeeklyReport(indexedThoughts: String): Result<WeeklyReportResponse> =
        withContext(Dispatchers.IO) {
            postWithModelFallback { model ->
                ChatRequest(
                    model = model,
                    messages = listOf(
                        ChatMessage(role = "system", content = WEEKLY_REPORT_PROMPT),
                        ChatMessage(role = "user", content = indexedThoughts)
                    ),
                    temperature = 0.3,
                    response_format = ResponseFormat(type = "json_object")
                )
            }.mapCatching { (body, _) ->
                json.decodeFromString(WeeklyReportResponse.serializer(), extractContent(body))
            }
        }

    /**
     * 测试连接（SPEC_v0.2.1 修2）：最小请求（max_tokens=10，不开 json_object）。
     * 成功返回实际可用的模型名（若走了 400 自动容错则为切换后的模型）；失败按人话映射抛 ApiException。
     */
    suspend fun testConnection(): Result<String> = withContext(Dispatchers.IO) {
        postWithModelFallback { model ->
            ChatRequest(
                model = model,
                messages = listOf(ChatMessage(role = "user", content = "回复：连接正常")),
                temperature = 0.3,
                response_format = null,
                max_tokens = 10
            )
        }.mapCatching { (body, usedConfig) ->
            extractContent(body) // 确认响应结构完整
            usedConfig.model
        }
    }

    /**
     * 带 400 模型容错的请求执行：
     * 先用配置模型请求；若 HTTP 400 且响应体含 "supported API model names are"，
     * 解析模型列表取第一个自动重试一次，成功后回调持久化新模型名。
     * @return 响应体 + 实际生效的配置（模型可能已被自动切换）
     */
    private suspend fun postWithModelFallback(
        requestFor: (model: String) -> ChatRequest
    ): Result<Pair<String, ApiConfig>> {
        val config = configProvider()
        val first = postWithRetry(config, requestFor(config.model))
        if (first.isSuccess) {
            return Result.success(first.getOrThrow() to config)
        }
        val error = first.exceptionOrNull() ?: return first.map { it to config }
        // 仅"400 + 官方模型名提示"走自动容错
        if (error is ApiException && error.kind == ApiException.Kind.BAD_REQUEST &&
            error.rawDetail.contains("supported API model names are", ignoreCase = true)
        ) {
            val candidates = parseSupportedModels(error.rawDetail)
            val newModel = candidates.firstOrNull { it != config.model } ?: candidates.firstOrNull()
            if (newModel != null) {
                val retryConfig = config.copy(model = newModel)
                val second = postWithRetry(retryConfig, requestFor(newModel))
                if (second.isSuccess) {
                    onModelAutoSwitch(newModel) // 持久化 + UI 提示"模型已自动切换为 XXX"
                    return Result.success(second.getOrThrow() to retryConfig)
                }
                return Result.failure(
                    second.exceptionOrNull() ?: ApiException(ApiException.Kind.UNKNOWN, "自动切换模型后重试失败")
                )
            }
        }
        return Result.failure(error)
    }

    /** POST 请求：仅网络类/服务端类失败重试 1 次（4xx 客户端错误重试无意义） */
    private fun postWithRetry(config: ApiConfig, chatRequest: ChatRequest): Result<String> {
        var lastError: Throwable? = null
        repeat(2) { attempt ->
            val result = executePost(config, chatRequest)
            if (result.isSuccess) return result
            val e = result.exceptionOrNull() ?: IllegalStateException("请求失败")
            lastError = e
            // 只有网络超时/IOException 或服务端 5xx 才重试一次
            val retryable = e is ApiException &&
                (e.kind == ApiException.Kind.NETWORK || e.kind == ApiException.Kind.SERVER)
            if (!retryable) return Result.failure(e)
        }
        return Result.failure(lastError ?: IllegalStateException("请求失败"))
    }

    /** 单次 POST 执行（异常统一映射为 ApiException 人话类别） */
    private fun executePost(config: ApiConfig, chatRequest: ChatRequest): Result<String> {
        val bodyJson = json.encodeToString(ChatRequest.serializer(), chatRequest)
        val endpoint = config.baseUrl.trimEnd('/') + "/chat/completions"
        val request = Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer ${config.apiKey}")
            .header("Content-Type", "application/json")
            .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    // 按 HTTP 状态码做人话映射（SPEC_v0.2.1 修1），原始响应体保留供"查看详情"
                    val kind = when (response.code) {
                        401 -> ApiException.Kind.INVALID_KEY
                        402, 403 -> ApiException.Kind.NO_BALANCE
                        400 -> ApiException.Kind.BAD_REQUEST
                        in 500..599 -> ApiException.Kind.SERVER
                        else -> ApiException.Kind.UNKNOWN
                    }
                    return Result.failure(
                        ApiException(kind, "HTTP ${response.code}: ${body.take(500)}")
                    )
                }
                Result.success(body)
            }
        } catch (e: IOException) {
            // 超时/断网/DNS 失败等
            Result.failure(ApiException(ApiException.Kind.NETWORK, "${e.javaClass.simpleName}: ${e.message}"))
        } catch (e: Exception) {
            Result.failure(ApiException(ApiException.Kind.UNKNOWN, "${e.javaClass.simpleName}: ${e.message}"))
        }
    }

    /** 从 chat completions 响应中提取 message.content */
    private fun extractContent(responseBody: String): String {
        val chat = json.decodeFromString(ChatResponse.serializer(), responseBody)
        return chat.choices.firstOrNull()?.message?.content
            ?: throw IllegalStateException("API 响应缺少 choices")
    }
}
