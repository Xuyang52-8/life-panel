package com.systempanel.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// 顶层 DataStore 单例（设置项存储）
private val Context.settingsDataStore by preferencesDataStore(name = "settings")

/** 设置存储：DeepSeek API key、模型/Base URL（v0.2.1）、最近一次每日结算时间戳、主题选择（v0.2 §7）、新手引导标记（v0.2.1） */
class SettingsStore(private val context: Context) {

    companion object {
        private val KEY_API_KEY = stringPreferencesKey("deepseek_api_key")
        private val KEY_API_MODEL = stringPreferencesKey("deepseek_api_model")
        private val KEY_API_BASE_URL = stringPreferencesKey("deepseek_api_base_url")
        private val KEY_LAST_SETTLEMENT = longPreferencesKey("last_settlement_day_start")
        private val KEY_THEME = stringPreferencesKey("theme_key")
        private val KEY_ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        private val KEY_LAST_COMPETITIVENESS = doublePreferencesKey("last_competitiveness")

        /** 主题键：night 暗夜（默认）/ qing 玄青 / paper 宣纸 */
        const val THEME_NIGHT = "night"
        const val THEME_QING = "qing"
        const val THEME_PAPER = "paper"

        /** v0.2.1：默认模型（deepseek-chat/deepseek-reasoner 已于 2026-07-24 被官方弃用） */
        const val DEFAULT_API_MODEL = "deepseek-v4-flash"

        /** v0.2.1：默认 API 根地址（聊天接口为其下 /chat/completions） */
        const val DEFAULT_API_BASE_URL = "https://api.deepseek.com"
    }

    /** API key 流 */
    val apiKey: Flow<String> = context.settingsDataStore.data.map { prefs ->
        prefs[KEY_API_KEY] ?: ""
    }

    /** 保存 API key */
    suspend fun setApiKey(key: String) {
        context.settingsDataStore.edit { it[KEY_API_KEY] = key.trim() }
    }

    /** API 模型名流（v0.2.1，默认 deepseek-v4-flash；400 自动容错成功后会写回新模型名） */
    val apiModel: Flow<String> = context.settingsDataStore.data.map { prefs ->
        prefs[KEY_API_MODEL] ?: DEFAULT_API_MODEL
    }

    /** 保存 API 模型名 */
    suspend fun setApiModel(model: String) {
        if (model.isBlank()) return
        context.settingsDataStore.edit { it[KEY_API_MODEL] = model.trim() }
    }

    /** API Base URL 流（v0.2.1，默认官方地址，可在设置页"高级"中修改） */
    val apiBaseUrl: Flow<String> = context.settingsDataStore.data.map { prefs ->
        prefs[KEY_API_BASE_URL] ?: DEFAULT_API_BASE_URL
    }

    /** 保存 API Base URL（去掉尾部斜杠，拼接端点时统一处理） */
    suspend fun setApiBaseUrl(url: String) {
        if (url.isBlank()) return
        context.settingsDataStore.edit { it[KEY_API_BASE_URL] = url.trim().trimEnd('/') }
    }

    /** 新手引导是否已完成（v0.2.1：首启一次，任何一步"完成/跳过"都标记完成） */
    val onboardingDone: Flow<Boolean> = context.settingsDataStore.data.map { prefs ->
        prefs[KEY_ONBOARDING_DONE] ?: false
    }

    /** 标记新手引导完成/重置（设置页"重新查看新手指引"用） */
    suspend fun setOnboardingDone(done: Boolean) {
        context.settingsDataStore.edit { it[KEY_ONBOARDING_DONE] = done }
    }

    /** 最近一次完成每日结算的当天零点时间戳（用于幂等，防止一天重复结算） */
    val lastSettlementDayStart: Flow<Long> = context.settingsDataStore.data.map { prefs ->
        prefs[KEY_LAST_SETTLEMENT] ?: 0L
    }

    suspend fun setLastSettlementDayStart(dayStart: Long) {
        context.settingsDataStore.edit { it[KEY_LAST_SETTLEMENT] = dayStart }
    }

    /** 当前主题键流（默认 night 暗夜） */
    val themeKey: Flow<String> = context.settingsDataStore.data.map { prefs ->
        prefs[KEY_THEME] ?: THEME_NIGHT
    }

    /** 保存主题选择（全 App 即时切换） */
    suspend fun setThemeKey(key: String) {
        context.settingsDataStore.edit { it[KEY_THEME] = key }
    }

    /** 最近一次记录的竞争力指数（v0.3 §1.1：变化 >0.01 才写 DeltaRecord，用本值比对） */
    val lastCompetitiveness: Flow<Double> = context.settingsDataStore.data.map { prefs ->
        prefs[KEY_LAST_COMPETITIVENESS] ?: -1.0 // -1 表示从未记录，首次必然写入
    }

    /** 保存最近一次记录的竞争力指数 */
    suspend fun setLastCompetitiveness(value: Double) {
        context.settingsDataStore.edit { it[KEY_LAST_COMPETITIVENESS] = value }
    }
}
