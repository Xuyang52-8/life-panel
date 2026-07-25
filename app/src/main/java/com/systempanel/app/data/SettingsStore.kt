package com.systempanel.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// 顶层 DataStore 单例（设置项存储）
private val Context.settingsDataStore by preferencesDataStore(name = "settings")

/** 设置存储：DeepSeek API key、最近一次每日结算时间戳、主题选择（v0.2 §7） */
class SettingsStore(private val context: Context) {

    companion object {
        private val KEY_API_KEY = stringPreferencesKey("deepseek_api_key")
        private val KEY_LAST_SETTLEMENT = longPreferencesKey("last_settlement_day_start")
        private val KEY_THEME = stringPreferencesKey("theme_key")

        /** 主题键：night 暗夜（默认）/ qing 玄青 / paper 宣纸 */
        const val THEME_NIGHT = "night"
        const val THEME_QING = "qing"
        const val THEME_PAPER = "paper"
    }

    /** API key 流 */
    val apiKey: Flow<String> = context.settingsDataStore.data.map { prefs ->
        prefs[KEY_API_KEY] ?: ""
    }

    /** 保存 API key */
    suspend fun setApiKey(key: String) {
        context.settingsDataStore.edit { it[KEY_API_KEY] = key.trim() }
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
}
