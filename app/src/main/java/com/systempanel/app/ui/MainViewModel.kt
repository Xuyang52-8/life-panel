package com.systempanel.app.ui

import android.app.Application
import android.net.Uri
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.systempanel.app.api.ApiConfig
import com.systempanel.app.api.ApiException
import com.systempanel.app.api.DeepSeekClient
import com.systempanel.app.api.InitImportResponse
import com.systempanel.app.api.SuggestSkill
import com.systempanel.app.data.ActionLogEntity
import com.systempanel.app.data.AttributeEntity
import com.systempanel.app.data.DailyReportEntity
import com.systempanel.app.data.DeltaRecordEntity
import com.systempanel.app.data.FocusItemEntity
import com.systempanel.app.data.MediaEntity
import com.systempanel.app.data.MediaFileStore
import com.systempanel.app.data.PanelDatabase
import com.systempanel.app.data.ScarcityReportEntity
import com.systempanel.app.data.SettingsStore
import com.systempanel.app.data.ThoughtEntity
import com.systempanel.app.data.TitleEntity
import com.systempanel.app.data.WealthAccountEntity
import com.systempanel.app.data.WealthLogEntity
import com.systempanel.app.data.WeeklyReportEntity
import com.systempanel.app.engine.AppliedDetail
import com.systempanel.app.engine.DingBus
import com.systempanel.app.engine.MetaCalc
import com.systempanel.app.engine.StatEngine
import com.systempanel.app.engine.Targets
import com.systempanel.app.engine.TitleEngine
import com.systempanel.app.location.LocationHelper
import com.systempanel.app.widget.PanelWidget
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

/** 主 ViewModel：聚合 Room Flow 供 UI 实时刷新，承载判定/分流/申诉/简报/想法/财富/导入/主题等操作 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val db = PanelDatabase.get(application)
    private val settings = SettingsStore(application)
    private val engine = StatEngine(db, settings, application)

    /**
     * DeepSeek 客户端（v0.2.1 修1 模型兼容层）：
     * 每次请求实时读取 DataStore 的 key/baseUrl/model；
     * 400 模型错误自动切换成功后，把新模型名持久化并 toast 提示。
     */
    private val api = DeepSeekClient(
        configProvider = {
            ApiConfig(
                apiKey = settings.apiKey.first(),
                baseUrl = settings.apiBaseUrl.first(),
                model = settings.apiModel.first()
            )
        },
        onModelAutoSwitch = { newModel ->
            settings.setApiModel(newModel)
            _message.value = "模型已自动切换为 $newModel"
        }
    )

    // ---------- Room Flow（界面实时数据源） ----------

    /** 全部属性（按 sortOrder 排序） */
    val attributes: StateFlow<List<AttributeEntity>> =
        db.attributeDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** HP */
    val hp: StateFlow<Double> =
        kotlinx.coroutines.flow.flow {
            db.hpDao().observe().collect { emit(it?.value ?: Targets.INITIAL_HP) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Targets.INITIAL_HP)

    /** 今日日志（录入页列表） */
    val todayLogs: StateFlow<List<ActionLogEntity>> =
        kotlinx.coroutines.flow.flow {
            val start = engine.dayStartMillis()
            emit(start to start + 24L * 3600 * 1000)
        }.flatMapLatest { (start, end) ->
            db.actionLogDao().observeRange(start, end)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** 历史简报（按日期倒序） */
    val reports: StateFlow<List<DailyReportEntity>> =
        db.dailyReportDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** 想法时间流（v0.2 §4） */
    val thoughts: StateFlow<List<ThoughtEntity>> =
        db.thoughtDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** 想法周报历史（按周倒序） */
    val weeklyReports: StateFlow<List<WeeklyReportEntity>> =
        db.weeklyReportDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** 财富账户（v0.2 §5 余额制） */
    val wealthAccounts: StateFlow<List<WealthAccountEntity>> =
        db.wealthAccountDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** 余额调整日志 */
    val wealthLogs: StateFlow<List<WealthLogEntity>> =
        db.wealthLogDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** 当前事项（v0.3 §4：进行中在前，已完成在后） */
    val focusItems: StateFlow<List<FocusItemEntity>> =
        db.focusItemDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** 称号墙（v0.3 §3：8 个初始称号，unlockedAt 非空即已解锁） */
    val titles: StateFlow<List<TitleEntity>> =
        db.titleDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** 稀缺性评估（v0.3 §1.3，"我的"页卡片；null 表示尚未评估过） */
    val scarcity: StateFlow<ScarcityReportEntity?> =
        db.scarcityDao().observe()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** 总经验（v0.3 §1.2：全部正向 DeltaRecord 累加，只增不减） */
    val totalExp: StateFlow<Double> =
        db.deltaRecordDao().observeTotalExp()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    /** 竞争力指数（v0.3 §1.1：六大主属性均值加权合成，属性变动即时重算） */
    val competitiveness: StateFlow<Double> =
        attributes.map { MetaCalc.competitiveness(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    /** 等级信息（LV + 当前级进度 + 距下一级经验，由总经验派生） */
    val levelInfo: StateFlow<MetaCalc.LevelInfo> =
        totalExp.map { MetaCalc.levelInfo(it) }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5000),
                MetaCalc.levelInfo(0.0)
            )

    /** DeepSeek API Key */
    val apiKey: StateFlow<String> =
        settings.apiKey.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    /** API 模型名（v0.2.1，设置页可改；400 自动容错成功后也会更新） */
    val apiModel: StateFlow<String> =
        settings.apiModel.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsStore.DEFAULT_API_MODEL)

    /** API Base URL（v0.2.1，设置页"高级"折叠中可改） */
    val apiBaseUrl: StateFlow<String> =
        settings.apiBaseUrl.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsStore.DEFAULT_API_BASE_URL)

    /** 新手引导是否已完成（v0.2.1 修5；初始 true 避免首帧闪弹，DataStore 读出后为准） */
    val onboardingDone: StateFlow<Boolean> =
        settings.onboardingDone.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    /** 当前主题键（v0.2 §7：night/qing/paper） */
    val themeKey: StateFlow<String> =
        settings.themeKey.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsStore.THEME_NIGHT)

    /** 全部图片附件（v0.3.1 §2：想法 Tab 相册网格 + 各条目缩略图按 owner 过滤） */
    val allMedia: StateFlow<List<MediaEntity>> =
        db.mediaDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** 今日已记录条数（v0.3.1 §1.1：今日 ActionLog + Thought 合计，实时） */
    val todayRecordCount: StateFlow<Int> =
        combine(todayLogs, thoughts) { logs, allThoughts ->
            val dayStart = engine.dayStartMillis()
            logs.size + allThoughts.count { it.createdAt >= dayStart }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    /** 连续记录天数（v0.3.1 §1.1：最近连续有记录（日志或想法）的天数；今天还没记录则从昨天起算） */
    val recordStreak: StateFlow<Int> =
        combine(db.actionLogDao().observeAllCreatedAt(), thoughts) { logTimes, allThoughts ->
            computeRecordStreak(logTimes + allThoughts.map { it.createdAt })
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    /** 连续记录天数计算：有记录的自然日集合，从今天（无记录则昨天）向前逐日连续计数 */
    private fun computeRecordStreak(times: List<Long>): Int {
        if (times.isEmpty()) return 0
        val days = times.map { engine.dayStartMillis(it) }.toSet()
        var cursor = engine.dayStartMillis()
        if (cursor !in days) cursor -= 24L * 3600 * 1000 // 今天暂无记录：streak 从昨天起算不清零
        var streak = 0
        while (cursor in days) {
            streak++
            cursor -= 24L * 3600 * 1000
        }
        return streak
    }

    // ---------- 操作状态 ----------

    private val _busy = MutableStateFlow(false)       // 判定/申诉/简报/周报/导入进行中
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _panelRefreshing = MutableStateFlow(false)  // 面板页下拉刷新中（v0.3.1 §1.2）
    val panelRefreshing: StateFlow<Boolean> = _panelRefreshing.asStateFlow()

    private val _reportRefreshing = MutableStateFlow(false) // 简报页下拉刷新中（v0.3.1 §1.2）
    val reportRefreshing: StateFlow<Boolean> = _reportRefreshing.asStateFlow()

    private val _message = MutableStateFlow<String?>(null) // 错误/提示信息
    val message: StateFlow<String?> = _message.asStateFlow()

    /** AI 建议的新技能（待用户确认，v0.2 §1） */
    private val _pendingSkillSuggestion = MutableStateFlow<SuggestSkill?>(null)
    val pendingSkillSuggestion: StateFlow<SuggestSkill?> = _pendingSkillSuggestion.asStateFlow()

    /** 初始化导入预览（AI 解析结果，待用户确认，v0.2 §6） */
    private val _initPreview = MutableStateFlow<InitImportResponse?>(null)
    val initPreview: StateFlow<InitImportResponse?> = _initPreview.asStateFlow()

    /** 测试连接结果（v0.2.1 修2：设置页/新手引导共用；null 表示未测试） */
    data class ConnTestState(
        val running: Boolean = false,
        val success: Boolean = false,
        val message: String = "",  // 人话主文案
        val detail: String = ""    // 原始错误（"查看详情"展开）
    )

    private val _connTest = MutableStateFlow<ConnTestState?>(null)
    val connTest: StateFlow<ConnTestState?> = _connTest.asStateFlow()

    init {
        // v0.3 §3：启动时检查一次称号（覆盖"每日结算后检查"场景；新解锁弹"叮！"横幅）
        viewModelScope.launch {
            try {
                TitleEngine.checkAndUnlock(db).forEach { DingBus.titleUnlocked(it.name) }
            } catch (e: Exception) {
                // 称号检查失败静默，不影响主流程
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    /** 某 target 的变动时间线（详情页用，倒序） */
    fun deltaRecordsFor(target: String): Flow<List<DeltaRecordEntity>> =
        db.deltaRecordDao().observeByTarget(target)

    // ---------- 录入：统一入口，AI 分流（v0.2 §4） ----------

    /**
     * 提交录入（统一入口）：
     * route=action → 判定写属性；route=thought → 写想法集；route=mixed → 两者都做。
     * 未配置 API key → 仅存草稿日志。
     * v0.3.1 §2：可带最多 3 张图片附件，先复制进私有目录再关联条目；图片不上传 AI。
     */
    fun submitEntry(rawText: String, imageUris: List<Uri> = emptyList()) {
        val text = rawText.trim()
        if (text.isEmpty() || _busy.value) return
        viewModelScope.launch {
            _busy.value = true
            try {
                // 图片先落地私有目录（无论判定成败都不丢，v0.2.1 录入防丢精神延伸到图片）
                val imagePaths = if (imageUris.isEmpty()) {
                    emptyList()
                } else {
                    MediaFileStore.importImages(getApplication(), imageUris)
                }
                val key = settings.apiKey.first()
                if (key.isBlank()) {
                    // 草稿：判定功能不可用但可存草稿日志（SPEC §5）；
                    // v0.2.1 修3：标记 pending，配置好 key 后可在今日日志点按重试，内容不丢
                    insertPendingLog(text, "草稿：未配置 API Key，未判定。请到设置页填写后点按本条重试。", imagePaths)
                    _message.value = "已存草稿（未配置 API Key，配置后可在今日日志点按重试）"
                    return@launch
                }

                val snapshot = buildAttributeSnapshot()
                // v0.3 §4：附上进行中事项供 AI 匹配 complete
                val focusTexts = db.focusItemDao().getActive().map { it.text }
                val result = api.judge(text, snapshot, activeFocusItems = focusTexts)
                result.onSuccess { outcome ->
                    applyJudgeOutcome(text, outcome, imagePaths)
                    _message.value = when (outcome.parsed.route.lowercase()) {
                        "thought" -> "已记入想法集"
                        "mixed" -> "已判定行动，并记入想法集"
                        else -> null
                    }
                }.onFailure { e ->
                    // v0.2.1 修3 录入防丢：判定失败也写入 ActionLog（judgeStatus=pending），
                    // 今日日志显示"判定失败 · 点按重试"，绝不让用户输入无声丢失
                    insertPendingLog(text, "判定失败：${e.message ?: "网络错误"}", imagePaths)
                    _message.value = "判定失败（${e.message ?: "网络错误"}），录入已保存，可在今日日志点按重试"
                }
            } finally {
                _busy.value = false
            }
        }
    }

    /**
     * 重试判定（v0.2.1 修3）：今日日志中 pending 的录入，用当前配置重新判定。
     * 成功后覆盖该日志为正常判定结果（judgeStatus=done）。
     */
    fun retryJudge(logId: Long) {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            try {
                val key = settings.apiKey.first()
                if (key.isBlank()) {
                    _message.value = "未配置 API Key，无法重试判定，请到设置页填写"
                    return@launch
                }
                val log = db.actionLogDao().getById(logId) ?: return@launch
                if (log.judgeStatus != "pending") return@launch // 已判定的不重复加分
                val snapshot = buildAttributeSnapshot()
                val focusTexts = db.focusItemDao().getActive().map { it.text }
                val result = api.judge(log.rawText, snapshot, activeFocusItems = focusTexts)
                result.onSuccess { outcome ->
                    val route = outcome.parsed.route.lowercase()
                    if (route == "thought" || route == "mixed") {
                        saveThought(log.rawText)
                    }
                    var appliedDetail: AppliedDetail? = null
                    val newLog = if (route != "thought") {
                        val detail = engine.applyJudgment(outcome.parsed.judgments, outcome.parsed.hp)
                        appliedDetail = detail
                        log.copy(
                            judgmentsJson = outcome.rawJson,
                            appliedDeltasJson = engine.serializeApplied(detail),
                            comment = outcome.parsed.comment,
                            judgeStatus = "done"
                        )
                    } else {
                        log.copy(
                            judgmentsJson = outcome.rawJson,
                            appliedDeltasJson = "",
                            comment = outcome.parsed.comment,
                            judgeStatus = "done"
                        )
                    }
                    db.actionLogDao().update(newLog)
                    outcome.parsed.suggestSkill?.let { _pendingSkillSuggestion.value = it }
                    // v0.3：当前事项 add/complete + "叮！"加点横幅 + 称号检查
                    handleFocusSignal(outcome.parsed.focus)
                    appliedDetail?.let { emitDingEvents(it) }
                    checkTitlesWithDing()
                    PanelWidget().updateAll(getApplication())
                    _message.value = "重试判定成功"
                }.onFailure { e ->
                    _message.value = "重试仍失败：${e.message ?: "网络错误"}"
                }
            } finally {
                _busy.value = false
            }
        }
    }

    /** 写一条 pending 日志（判定失败/未配置 key 时的防丢落点）；v0.3.1：图片附件同步关联不丢 */
    private suspend fun insertPendingLog(text: String, comment: String, imagePaths: List<String> = emptyList()) {
        val logId = db.actionLogDao().insert(
            ActionLogEntity(
                createdAt = System.currentTimeMillis(),
                rawText = text,
                judgmentsJson = "",
                appliedDeltasJson = "",
                comment = comment,
                appealed = 0,
                judgeStatus = "pending"
            )
        )
        attachMedia(MediaEntity.OWNER_ACTION_LOG, logId, imagePaths)
    }

    /** 把图片文件关联到条目（v0.3.1 §2：写 media 表，文件已在私有目录） */
    private suspend fun attachMedia(ownerType: String, ownerId: Long, paths: List<String>) {
        if (paths.isEmpty() || ownerId <= 0) return
        val now = System.currentTimeMillis()
        paths.forEach { path ->
            db.mediaDao().insert(
                MediaEntity(ownerType = ownerType, ownerId = ownerId, filePath = path, createdAt = now)
            )
        }
    }

    /** 判定成功的统一落点：AI 分流（想法集）+ 引擎本地算分 + 写日志 + 图片关联 + 当前事项 + 叮横幅 + Widget 刷新 */
    private suspend fun applyJudgeOutcome(
        text: String,
        outcome: DeepSeekClient.JudgmentOutcome,
        imagePaths: List<String> = emptyList()
    ) {
        val parsed = outcome.parsed
        val route = parsed.route.lowercase()
        // 想法部分：thought / mixed 都写想法集（不写属性分）
        var thoughtId: Long? = null
        if (route == "thought" || route == "mixed") {
            thoughtId = saveThought(text)
        }
        var appliedDetail: AppliedDetail? = null
        var logId: Long? = null
        // 行动部分：action / mixed 都走判定流程
        if (route != "thought") {
            // 引擎本地算分（绝不直接接受 AI 给的数值）
            val detail = engine.applyJudgment(parsed.judgments, parsed.hp)
            appliedDetail = detail
            logId = db.actionLogDao().insert(
                ActionLogEntity(
                    createdAt = System.currentTimeMillis(),
                    rawText = text,
                    judgmentsJson = outcome.rawJson,
                    appliedDeltasJson = engine.serializeApplied(detail),
                    comment = parsed.comment,
                    appealed = 0,
                    judgeStatus = "done"
                )
            )
        }
        // v0.3.1 §2：图片关联——行动优先挂 ActionLog；纯想法挂 Thought
        // （mixed 归 ActionLog，避免一图两主导致级联删除互相干扰）
        when {
            logId != null -> attachMedia(MediaEntity.OWNER_ACTION_LOG, logId, imagePaths)
            thoughtId != null -> attachMedia(MediaEntity.OWNER_THOUGHT, thoughtId, imagePaths)
        }
        // AI 建议新技能 → 弹窗待用户确认
        parsed.suggestSkill?.let { _pendingSkillSuggestion.value = it }
        // v0.3 §4：当前事项 add/complete 识别（AI 只做识别，不主动派任务）
        handleFocusSignal(parsed.focus)
        // v0.3 §3："叮！"加点即时反馈横幅 + 称号解锁检查
        appliedDetail?.let { emitDingEvents(it) }
        checkTitlesWithDing()
        // 判定应用后刷新 Widget
        PanelWidget().updateAll(getApplication())
    }

    // ---------- v0.3 判定善后：当前事项 / 叮横幅 / 称号 ----------

    /**
     * 处理 AI 的当前事项信号（v0.3 §4）：
     * add → 新增进行中事项（按文本去重）；complete → 匹配已有事项标记完成（精确优先，其次互相包含）。
     */
    private suspend fun handleFocusSignal(focus: com.systempanel.app.api.FocusSignal?) {
        val signal = focus ?: return
        val text = signal.text.trim()
        if (text.isEmpty()) return
        val now = System.currentTimeMillis()
        when (signal.action.lowercase()) {
            "add" -> {
                val active = db.focusItemDao().getActive()
                if (active.any { it.text == text }) return // 相同事项不重复添加
                // 新事项排到最前：sortOrder 取当前最小值 -1
                val minOrder = active.minOfOrNull { it.sortOrder } ?: 0
                db.focusItemDao().insert(
                    FocusItemEntity(
                        text = text,
                        status = "active",
                        createdAt = now,
                        updatedAt = now,
                        sortOrder = minOrder - 1
                    )
                )
            }
            "complete" -> {
                val active = db.focusItemDao().getActive()
                val hit = active.firstOrNull { it.text == text }
                    ?: active.firstOrNull { it.text.contains(text) || text.contains(it.text) }
                    ?: return // 匹配不到则静默忽略（AI 只做识别）
                db.focusItemDao().update(hit.copy(status = "done", updatedAt = now))
            }
            // none 或其他：不处理
        }
    }

    /** 按引擎应用结果发"叮！"横幅事件（加点主色 / 扣分警告色，v0.3 §3） */
    private suspend fun emitDingEvents(detail: AppliedDetail) {
        val names = db.attributeDao().getAll().associate { it.target to it.displayName }
        detail.deltas.forEach { d ->
            val name = names[d.target] ?: Targets.displayNameOf(d.target)
            val sign = if (d.delta >= 0) "+" else ""
            val text = "$name $sign${Targets.fmt(d.delta)}"
            if (d.delta >= 0) DingBus.gain(text) else DingBus.penalty(text)
        }
        if (detail.hpDelta != 0.0) {
            val sign = if (detail.hpDelta >= 0) "+" else ""
            val text = "HP $sign${Targets.fmt(detail.hpDelta)}"
            if (detail.hpDelta >= 0) DingBus.gain(text) else DingBus.penalty(text)
        }
    }

    /** 称号检查：新解锁的逐个发"叮！解锁称号【XXX】"横幅（v0.3 §3） */
    private suspend fun checkTitlesWithDing() {
        try {
            TitleEngine.checkAndUnlock(db).forEach { DingBus.titleUnlocked(it.name) }
        } catch (e: Exception) {
            // 称号检查失败静默，不影响主流程
        }
    }

    // ---------- 当前事项管理（v0.3 §4，"我的"页长按手动完成/删除） ----------

    /** 手动完成事项 */
    fun completeFocusItem(id: Long) {
        viewModelScope.launch {
            val item = db.focusItemDao().observeAll().first().firstOrNull { it.id == id } ?: return@launch
            db.focusItemDao().update(item.copy(status = "done", updatedAt = System.currentTimeMillis()))
            PanelWidget().updateAll(getApplication())
            _message.value = "事项已完成"
        }
    }

    /** 删除事项 */
    fun deleteFocusItem(id: Long) {
        viewModelScope.launch {
            db.focusItemDao().deleteById(id)
            PanelWidget().updateAll(getApplication())
            _message.value = "事项已删除"
        }
    }

    // ---------- 稀缺性月度评估（v0.3 §1.3） ----------

    /** 距下次可评估的剩余天数（0 表示现在可评估；评估间隔 25 天） */
    fun scarcityCooldownDays(report: ScarcityReportEntity?): Int {
        if (report == null) return 0
        val elapsed = System.currentTimeMillis() - report.evaluatedAt
        val remaining = 25L * 24 * 3600 * 1000 - elapsed
        return if (remaining <= 0) 0 else (remaining / (24L * 3600 * 1000)).toInt() + 1
    }

    /**
     * 发起稀缺性评估：技能组全项 + 经验组全项 + 近30天变动摘要 + 最近想法关键词 → DeepSeek。
     * 距上次 <25 天则拒绝并提示（按钮在 UI 层已置灰，这里做兜底）。
     */
    fun evaluateScarcity() {
        if (_busy.value) return
        viewModelScope.launch {
            val last = db.scarcityDao().get()
            val cooldown = scarcityCooldownDays(last)
            if (cooldown > 0) {
                _message.value = "距上次评估不足 25 天，还需等待 $cooldown 天"
                return@launch
            }
            val key = settings.apiKey.first()
            if (key.isBlank()) {
                _message.value = "未配置 API Key，无法评估"
                return@launch
            }
            _busy.value = true
            try {
                val summary = buildScarcitySummary()
                val result = api.evaluateScarcity(summary)
                result.onSuccess { outcome ->
                    db.scarcityDao().upsert(
                        ScarcityReportEntity(
                            id = 1,
                            score = outcome.score,
                            comment = outcome.comment,
                            evaluatedAt = System.currentTimeMillis()
                        )
                    )
                    _message.value = "稀缺性评估完成"
                }.onFailure { e ->
                    _message.value = "评估失败：${e.message ?: "网络错误"}"
                }
            } finally {
                _busy.value = false
            }
        }
    }

    /** 稀缺性评估输入汇总：技能/经验全项 + 近30天 DeltaRecord 摘要 + 最近想法关键词 */
    private suspend fun buildScarcitySummary(): String {
        val now = System.currentTimeMillis()
        val attrs = db.attributeDao().getAll()
        val recentRecords = db.deltaRecordDao().getSince(now - 30L * 24 * 3600 * 1000)
        val recentThoughts = db.thoughtDao().getRange(now - 30L * 24 * 3600 * 1000, now + 60_000)
        val attrNames = attrs.associate { it.target to it.displayName }
        return buildString {
            append("【技能组全项】\n")
            attrs.filter { it.groupKey == "skill" }.forEach {
                append("- ").append(it.displayName).append("：").append(Targets.fmt(it.value)).append("\n")
            }
            append("\n【经验组全项】\n")
            attrs.filter { it.groupKey == "exp" }.forEach {
                append("- ").append(it.displayName).append("：").append(Targets.fmt(it.value)).append("\n")
            }
            append("\n【近30天变动摘要】\n")
            if (recentRecords.isEmpty()) {
                append("（无变动记录）\n")
            } else {
                // 按 target 聚合：正向次数 + 累计变动，取变动最大的 15 项
                recentRecords
                    .groupBy { it.target }
                    .map { (target, list) -> target to list.sumOf { it.delta } }
                    .sortedByDescending { kotlin.math.abs(it.second) }
                    .take(15)
                    .forEach { (target, sum) ->
                        val sign = if (sum >= 0) "+" else ""
                        append("- ").append(attrNames[target] ?: Targets.displayNameOf(target))
                            .append(" ").append(sign).append(Targets.fmt(sum)).append("\n")
                    }
            }
            append("\n【最近想法关键词】\n")
            append(highFrequencyWords(recentThoughts.takeLast(100).map { it.text }))
        }
    }

    /** 写一条想法（可选定位：已授权则取大概地名，失败静默留空）；v0.3.1：返回新行 id 供图片关联 */
    private suspend fun saveThought(text: String): Long {
        val place = LocationHelper.fetchCoarsePlace(getApplication())
        return db.thoughtDao().insert(
            ThoughtEntity(
                createdAt = System.currentTimeMillis(),
                text = text,
                locationName = place?.name,
                lat = place?.lat,
                lng = place?.lng,
                clusterLabel = null
            )
        )
    }

    // ---------- 想法左滑删除（v0.3.1 §1.2/§2：撤销窗口 + 级联删除图片） ----------

    // 撤销窗口内的暂存：DB 行先删，图片文件等撤销期过了（或下一条删除覆盖）才真正删
    private var pendingDeletedThought: ThoughtEntity? = null
    private var pendingDeletedMedia: List<MediaEntity> = emptyList()

    /** 左滑删除想法：删除想法行与其 media 记录（图片文件暂留，撤销可完整恢复） */
    fun deleteThought(thought: ThoughtEntity) {
        viewModelScope.launch {
            purgePendingDeletion() // 上一条撤销窗口已过期，真正清理其图片文件
            val media = db.mediaDao().getByOwner(MediaEntity.OWNER_THOUGHT, thought.id)
            db.mediaDao().deleteByOwner(MediaEntity.OWNER_THOUGHT, thought.id)
            db.thoughtDao().deleteById(thought.id)
            pendingDeletedThought = thought
            pendingDeletedMedia = media
        }
    }

    /** 撤销删除：按原 id 恢复想法行与 media 记录（文件未被删，直接可显示） */
    fun undoDeleteThought() {
        val thought = pendingDeletedThought ?: return
        val media = pendingDeletedMedia
        pendingDeletedThought = null
        pendingDeletedMedia = emptyList()
        viewModelScope.launch {
            db.thoughtDao().insert(thought) // REPLACE：原 id 恢复
            media.forEach { db.mediaDao().insert(it) }
            _message.value = "已撤销删除"
        }
    }

    /** 撤销窗口结束：真正删除暂存的图片文件（Snackbar 超时/下一条删除时调用） */
    fun purgePendingDeletion() {
        val media = pendingDeletedMedia
        pendingDeletedThought = null
        pendingDeletedMedia = emptyList()
        if (media.isEmpty()) return
        viewModelScope.launch {
            MediaFileStore.deleteFiles(media.map { it.filePath }) // 级联删除图片文件
        }
    }

    // ---------- 下拉刷新（v0.3.1 §1.2） ----------

    /** 面板页下拉刷新：补一次每日结算（幂等，跨天场景）+ 称号检查 + 小组件刷新；数据由 Room Flow 自动重载 */
    fun refreshPanel() {
        if (_panelRefreshing.value) return
        viewModelScope.launch {
            _panelRefreshing.value = true
            try {
                engine.settleIfNeeded() // 幂等：同一天只结算一次
                checkTitlesWithDing()
                PanelWidget().updateAll(getApplication())
                delay(500) // 刷新指示最少停留，避免闪烁
            } finally {
                _panelRefreshing.value = false
            }
        }
    }

    /** 简报页下拉刷新：简报列表由 Room Flow 自动重载，此处补一次今日数据结算并保持刷新指示 */
    fun refreshReports() {
        if (_reportRefreshing.value) return
        viewModelScope.launch {
            _reportRefreshing.value = true
            try {
                engine.settleIfNeeded() // 幂等
                delay(500)
            } finally {
                _reportRefreshing.value = false
            }
        }
    }

    // ---------- 申诉 ----------

    /** 申诉：原判定 JSON + 申诉理由重新请求，终审结果覆盖旧变动 */
    fun appeal(logId: Long, reason: String) {
        if (reason.isBlank() || _busy.value) return
        viewModelScope.launch {
            _busy.value = true
            try {
                val key = settings.apiKey.first()
                if (key.isBlank()) {
                    _message.value = "未配置 API Key，无法申诉"
                    return@launch
                }
                val log = db.actionLogDao().getById(logId) ?: return@launch
                val appealContext = "原判定 JSON：\n${log.judgmentsJson}\n\n用户申诉理由：\n$reason"
                val result = api.judge(
                    rawText = log.rawText,
                    attributeSnapshot = buildAttributeSnapshot(),
                    appealContext = appealContext
                )
                result.onSuccess { outcome ->
                    // 应用终审：回滚旧值 + 加新值（引擎内部完成，写 appeal 记录）
                    val detail = engine.applyAppeal(
                        logId = logId,
                        newJudgments = outcome.parsed.judgments,
                        newHpSignal = outcome.parsed.hp
                    )
                    // 覆盖日志为终审结果
                    db.actionLogDao().update(
                        log.copy(
                            judgmentsJson = outcome.rawJson,
                            appliedDeltasJson = engine.serializeApplied(detail),
                            comment = outcome.parsed.comment,
                            appealed = 1
                        )
                    )
                    // v0.3 §3：终审产生的加点也弹"叮！"横幅 + 称号检查
                    emitDingEvents(detail)
                    checkTitlesWithDing()
                    PanelWidget().updateAll(getApplication())
                    _message.value = "申诉已完成终审"
                }.onFailure { e ->
                    _message.value = "申诉失败：${e.message ?: "网络错误"}"
                }
            } finally {
                _busy.value = false
            }
        }
    }

    // ---------- 动态技能（v0.2 §1） ----------

    /** 用户确认采纳 AI 建议的技能 */
    fun acceptSkillSuggestion() {
        val suggestion = _pendingSkillSuggestion.value ?: return
        _pendingSkillSuggestion.value = null
        addSkill(suggestion.name)
    }

    /** 用户拒绝 AI 建议的技能 */
    fun dismissSkillSuggestion() {
        _pendingSkillSuggestion.value = null
    }

    /** 新建技能（面板技能卡"＋添加技能"或 AI 建议确认） */
    fun addSkill(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            engine.addSkill(name)
            PanelWidget().updateAll(getApplication())
            _message.value = "已添加技能「${name.trim()}」（初始值 ${Targets.fmt(Targets.NEW_SKILL_INITIAL)}）"
        }
    }

    /** 手动调整技能数值（详情页直接改分） */
    fun adjustSkillValue(target: String, newValue: Double, note: String) {
        viewModelScope.launch {
            engine.adjustSkillValue(target, newValue, note)
            PanelWidget().updateAll(getApplication())
            _message.value = "技能数值已调整"
        }
    }

    // ---------- 简报 ----------

    /** 生成今日简报：当日日志 + 属性变动 + 断档警告 + 今日碎碎念 → AI 日报（300 字内） */
    fun generateTodayReport() {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            try {
                val key = settings.apiKey.first()
                if (key.isBlank()) {
                    _message.value = "未配置 API Key，无法生成简报"
                    return@launch
                }
                val summary = buildReportSummary()
                val result = api.generateReport(summary)
                result.onSuccess { content ->
                    db.dailyReportDao().upsert(
                        DailyReportEntity(
                            date = engine.todayStr(),
                            content = content.trim(),
                            createdAt = System.currentTimeMillis()
                        )
                    )
                }.onFailure { e ->
                    _message.value = "简报生成失败：${e.message ?: "网络错误"}"
                }
            } finally {
                _busy.value = false
            }
        }
    }

    // ---------- 想法周报（v0.2 §4） ----------

    /** 生成本周想法周报：近 7 天全部想法（超长截断保留最近 200 条）→ AI 聚类 + 点评 */
    fun generateWeeklyReport() {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            try {
                val key = settings.apiKey.first()
                if (key.isBlank()) {
                    _message.value = "未配置 API Key，无法生成周报"
                    return@launch
                }
                val now = System.currentTimeMillis()
                val weekThoughts = db.thoughtDao()
                    .getRange(now - 7L * 24 * 3600 * 1000, now + 60_000)
                    .takeLast(200) // 超长截断保留最近 200 条
                if (weekThoughts.isEmpty()) {
                    _message.value = "近 7 天没有想法，先念叨几句吧"
                    return@launch
                }
                // 编号列表供 AI 聚类与回填标签
                val indexed = weekThoughts.mapIndexed { i, t -> "[$i] ${t.text}" }
                    .joinToString("\n")
                val result = api.generateWeeklyReport(indexed)
                result.onSuccess { resp ->
                    // 回填每条想法的临时标签
                    resp.labels.forEach { label ->
                        weekThoughts.getOrNull(label.i)?.let { thought ->
                            db.thoughtDao().update(thought.copy(clusterLabel = label.label))
                        }
                    }
                    // 存周报（主键为本周周一日期）
                    db.weeklyReportDao().upsert(
                        WeeklyReportEntity(
                            weekStartDate = currentWeekStartDate(),
                            content = resp.report.trim(),
                            createdAt = System.currentTimeMillis()
                        )
                    )
                    checkTitlesWithDing() // v0.3 §3：【先知】首次生成想法周报
                    _message.value = "本周想法周报已生成"
                }.onFailure { e ->
                    _message.value = "周报生成失败：${e.message ?: "网络错误"}"
                }
            } finally {
                _busy.value = false
            }
        }
    }

    /** 本周周一的 yyyy-MM-dd（周报主键） */
    private fun currentWeekStartDate(): String {
        val cal = Calendar.getInstance()
        cal.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
        return engine.todayStr(cal.timeInMillis)
    }

    // ---------- 财富（v0.2 §5 余额制三桶） ----------

    /** 新增账户 */
    fun addWealthAccount(name: String, bucket: String, initialBalance: Double) {
        if (name.isBlank()) return
        viewModelScope.launch {
            db.wealthAccountDao().insert(
                WealthAccountEntity(
                    name = name.trim(),
                    bucket = bucket,
                    balance = initialBalance,
                    updatedAt = System.currentTimeMillis()
                )
            )
            _message.value = "账户已添加"
        }
    }

    /** 删除账户 */
    fun deleteWealthAccount(id: Long) {
        viewModelScope.launch {
            db.wealthAccountDao().deleteById(id)
            _message.value = "账户已删除"
        }
    }

    /** 修改账户余额（写一条调整日志 WealthLogEntity） */
    fun updateWealthBalance(accountId: Long, newBalance: Double, note: String) {
        viewModelScope.launch {
            val account = db.wealthAccountDao().getById(accountId) ?: return@launch
            val now = System.currentTimeMillis()
            db.wealthLogDao().insert(
                WealthLogEntity(
                    accountId = accountId,
                    oldBalance = account.balance,
                    newBalance = newBalance,
                    createdAt = now,
                    note = note.trim()
                )
            )
            db.wealthAccountDao().update(account.copy(balance = newBalance, updatedAt = now))
            _message.value = "余额已更新"
        }
    }

    // ---------- 初始化导入（v0.2 §6 评估档案） ----------

    /** 第一步：粘贴档案 → AI 解析为各 target 初始值预览 */
    fun previewInitImport(profileText: String) {
        if (profileText.isBlank() || _busy.value) return
        viewModelScope.launch {
            _busy.value = true
            try {
                val key = settings.apiKey.first()
                if (key.isBlank()) {
                    _message.value = "未配置 API Key，无法解析档案"
                    return@launch
                }
                val result = api.parseInitProfile(profileText)
                result.onSuccess { resp ->
                    if (resp.values.isEmpty()) {
                        _message.value = "未能从档案中解析出有效属性，请补充更多描述"
                    } else {
                        _initPreview.value = resp
                    }
                }.onFailure { e ->
                    _message.value = "档案解析失败：${e.message ?: "网络错误"}"
                }
            } finally {
                _busy.value = false
            }
        }
    }

    /** 第二步：用户确认预览 → 覆盖写入属性值（每条写 init 记录） */
    fun confirmInitImport() {
        val preview = _initPreview.value ?: return
        _initPreview.value = null
        viewModelScope.launch {
            engine.applyInitImport(
                values = preview.values.associate { it.target to it.value },
                evidences = preview.values.associate { it.target to it.evidence }
            )
            PanelWidget().updateAll(getApplication())
            _message.value = "评估档案已导入，属性初始值已更新"
        }
    }

    /** 取消导入预览 */
    fun dismissInitImport() {
        _initPreview.value = null
    }

    // ---------- 设置 ----------

    /** 保存 API Key 到 DataStore */
    fun saveApiKey(key: String) {
        viewModelScope.launch {
            settings.setApiKey(key)
            _message.value = "API Key 已保存"
        }
    }

    /** 保存 API 模型名（v0.2.1 修1，设置页可改） */
    fun saveApiModel(model: String) {
        viewModelScope.launch {
            settings.setApiModel(model)
            _message.value = "模型已保存"
        }
    }

    /** 保存 API Base URL（v0.2.1 修1，设置页"高级"折叠中可改） */
    fun saveApiBaseUrl(url: String) {
        viewModelScope.launch {
            settings.setApiBaseUrl(url)
            _message.value = "Base URL 已保存"
        }
    }

    /**
     * 测试连接（v0.2.1 修2）：最小请求，模型用配置值；
     * 模型问题会先走 400 自动容错（成功则自动持久化新模型名）再报结果。
     */
    fun testConnection() {
        if (_connTest.value?.running == true) return
        viewModelScope.launch {
            val key = settings.apiKey.first()
            if (key.isBlank()) {
                _connTest.value = ConnTestState(
                    success = false,
                    message = "请先填写并保存 API Key",
                    detail = ""
                )
                return@launch
            }
            _connTest.value = ConnTestState(running = true)
            val result = api.testConnection()
            result.onSuccess { model ->
                _connTest.value = ConnTestState(
                    success = true,
                    message = "连接正常，模型 $model 可用",
                    detail = ""
                )
            }.onFailure { e ->
                _connTest.value = ConnTestState(
                    success = false,
                    message = e.message ?: "网络错误",
                    detail = (e as? ApiException)?.rawDetail ?: (e.message ?: "")
                )
            }
        }
    }

    // ---------- 新手引导（v0.2.1 修5） ----------

    /** 标记新手引导完成（任何一步"完成/跳过"都调用） */
    fun completeOnboarding() {
        viewModelScope.launch { settings.setOnboardingDone(true) }
    }

    /** 设置页"重新查看新手指引"：重置标记，主界面重新弹出向导 */
    fun reopenOnboarding() {
        viewModelScope.launch { settings.setOnboardingDone(false) }
    }

    /**
     * 新手引导第三步"说第一句话试试"：直接提交一次判定并回调结果。
     * 失败同样走录入防丢（写 pending 日志），错误按人话映射。
     */
    fun tryFirstEntry(rawText: String, onResult: (Boolean, String) -> Unit) {
        val text = rawText.trim()
        if (text.isEmpty() || _busy.value) return
        viewModelScope.launch {
            _busy.value = true
            try {
                val key = settings.apiKey.first()
                if (key.isBlank()) {
                    onResult(false, "未配置 API Key，请回第一步填写并保存")
                    return@launch
                }
                val snapshot = buildAttributeSnapshot()
                // v0.3 §4：附上进行中事项供 AI 匹配 complete
                val focusTexts = db.focusItemDao().getActive().map { it.text }
                val result = api.judge(text, snapshot, activeFocusItems = focusTexts)
                result.onSuccess { outcome ->
                    applyJudgeOutcome(text, outcome)
                    val route = outcome.parsed.route.lowercase()
                    val summary = when (route) {
                        "thought" -> "已记入想法集"
                        "mixed" -> "已判定行动，并记入想法集"
                        else -> "判定成功"
                    }
                    val comment = outcome.parsed.comment
                    onResult(true, if (comment.isBlank()) summary else "$summary：$comment")
                }.onFailure { e ->
                    insertPendingLog(text, "判定失败：${e.message ?: "网络错误"}")
                    onResult(false, "${e.message ?: "网络错误"}（内容已保存，可稍后在录入页重试）")
                }
            } finally {
                _busy.value = false
            }
        }
    }

    /** 切换主题（v0.2 §7，全 App 即时生效） */
    fun setTheme(themeKey: String) {
        viewModelScope.launch {
            settings.setThemeKey(themeKey)
        }
    }

    // ---------- 内部工具 ----------

    /** 当前属性快照文本（供 AI 了解基数；含动态技能） */
    private suspend fun buildAttributeSnapshot(): String {
        val attrs = db.attributeDao().getAll()
        val hpValue = db.hpDao().get()?.value ?: Targets.INITIAL_HP
        return buildString {
            append("HP=").append(Targets.fmt(hpValue)).append("\n")
            attrs.forEach { a ->
                append(a.target)
                    .append("(").append(a.displayName).append(")")
                    .append("=").append(Targets.fmt(a.value))
                    .append(" 连续未行动").append(a.missedDays).append("天\n")
            }
        }
    }

    /** 简报输入汇总：当日日志 + 属性变动 + 断档警告 + 今日碎碎念（v0.2 §4 附加段落） */
    private suspend fun buildReportSummary(): String {
        val dayStart = engine.dayStartMillis()
        val dayEnd = dayStart + 24L * 3600 * 1000
        val logs = db.actionLogDao().getRange(dayStart, dayEnd)
        val attrs = db.attributeDao().getAll()
        val hpValue = db.hpDao().get()?.value ?: Targets.INITIAL_HP
        val attrNames = attrs.associate { it.target to it.displayName }
        return buildString {
            append("【今日行动日志】\n")
            if (logs.isEmpty()) {
                append("（今日无行动记录）\n")
            } else {
                logs.forEach { log ->
                    append("- ").append(log.rawText)
                    val detail = engine.parseApplied(log.appliedDeltasJson)
                    if (detail != null && detail.deltas.isNotEmpty()) {
                        append(" → ")
                        append(
                            detail.deltas.joinToString(", ") { d ->
                                val sign = if (d.delta >= 0) "+" else ""
                                "${attrNames[d.target] ?: d.target}$sign${Targets.fmt(d.delta)}"
                            }
                        )
                    }
                    if (detail != null && detail.hpDelta != 0.0) {
                        val sign = if (detail.hpDelta >= 0) "+" else ""
                        append(" HP$sign${Targets.fmt(detail.hpDelta)}")
                    }
                    append("\n")
                }
            }
            append("\n【当前属性（今日变动）】\n")
            append("HP=").append(Targets.fmt(hpValue)).append("\n")
            attrs.forEach { a ->
                val sign = if (a.todayDelta >= 0) "+" else ""
                append(a.displayName).append("=")
                    .append(Targets.fmt(a.value))
                    .append("（今日").append(sign).append(Targets.fmt(a.todayDelta)).append("）\n")
            }
            append("\n【断档警告】\n")
            val warned = attrs.filter { it.missedDays >= 2 }
            if (warned.isEmpty()) {
                append("（无）\n")
            } else {
                warned.forEach { a ->
                    if (a.missedDays >= 3) {
                        append(a.displayName)
                            .append(" 衰减中 −").append(Targets.fmt(engine.currentDecayRate(a.missedDays)))
                            .append("/天\n")
                    } else {
                        append(a.displayName).append(" 已冻结2天，明日开始衰减\n")
                    }
                }
            }
            // v0.2 §4：附加"今日碎碎念X条+高频词"段落
            val todayThoughts = db.thoughtDao().getRange(dayStart, dayEnd)
            append("\n【今日碎碎念】\n")
            if (todayThoughts.isEmpty()) {
                append("（今日无碎碎念）")
            } else {
                append("共").append(todayThoughts.size).append("条，高频词：")
                    .append(highFrequencyWords(todayThoughts.map { it.text }))
                    .append("\n")
                todayThoughts.takeLast(10).forEach { append("- ").append(it.text).append("\n") }
            }
        }
    }

    /** 简易高频词：中文二字串频次统计取前 5（碎碎念段落用） */
    private fun highFrequencyWords(texts: List<String>): String {
        val counter = mutableMapOf<String, Int>()
        texts.forEach { text ->
            val clean = text.filter { it in '一'..'鿿' } // 只留中文字符
            for (i in 0 until clean.length - 1) {
                val gram = clean.substring(i, i + 2)
                counter[gram] = (counter[gram] ?: 0) + 1
            }
        }
        return counter.entries
            .filter { it.value >= 2 }
            .sortedByDescending { it.value }
            .take(5)
            .joinToString("、") { "${it.key}(${it.value})" }
            .ifBlank { "（无明显高频词）" }
    }
}
