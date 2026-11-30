package com.brawldraft.assistant.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.brawldraft.assistant.data.model.AppLanguage
import com.brawldraft.assistant.data.model.AppSettings
import com.brawldraft.assistant.data.model.GradeTier
import com.brawldraft.assistant.data.model.HistoryDisplayMode
import com.brawldraft.assistant.data.model.PaletteStyle
import com.brawldraft.assistant.data.model.SeedColor
import com.brawldraft.assistant.data.model.SfxPreset
import com.brawldraft.assistant.data.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private const val SETTINGS_FILE_NAME = "chesstars_settings"

val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = SETTINGS_FILE_NAME)

/**
 * 基于 DataStore Preferences 的本地设置仓库。
 *
 * 所有写入均为挂起操作，读取以 [Flow] 形式暴露，界面订阅后即可实时刷新。
 */
class SettingsRepository(private val dataStore: DataStore<Preferences>) {

    val settings: Flow<AppSettings> = dataStore.data
        .catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { preferences ->
            val defaults = AppSettings()
            AppSettings(
                themeMode = preferences[Keys.ThemeMode].asEnum(defaults.themeMode),
                paletteStyle = preferences[Keys.PaletteStyle].asEnum(defaults.paletteStyle),
                seedColor = preferences[Keys.SeedColor].asEnum(defaults.seedColor),
                language = preferences[Keys.Language].asEnum(defaults.language),
                historyDisplayMode = preferences[Keys.HistoryDisplayMode].asEnum(defaults.historyDisplayMode),
                reviewSfxByTier = GradeTier.entries.associateWith { tier ->
                    preferences[sfxKey(tier)].asEnum(defaults.reviewSfxByTier.getValue(tier))
                },
                reviewSfxVolume = preferences[Keys.ReviewSfxVolume] ?: defaults.reviewSfxVolume,
                revealInterval = preferences[Keys.RevealInterval] ?: defaults.revealInterval,
                reviewSfxMuted = preferences[Keys.ReviewSfxMuted] ?: defaults.reviewSfxMuted,
                reviewSfxCustomUris = GradeTier.entries.mapNotNull { tier ->
                    preferences[sfxUriKey(tier)]?.let { tier to it }
                }.toMap(),
                hapticsEnabled = preferences[Keys.HapticsEnabled] ?: defaults.hapticsEnabled,
                animationsEnabled = preferences[Keys.AnimationsEnabled] ?: defaults.animationsEnabled,
                ignoredUpdateVersions = decodeVersionSet(preferences[Keys.IgnoredVersions]),
            )
        }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[Keys.ThemeMode] = mode.name }
    }

    suspend fun setPaletteStyle(style: PaletteStyle) {
        dataStore.edit { it[Keys.PaletteStyle] = style.name }
    }

    suspend fun setSeedColor(seedColor: SeedColor) {
        dataStore.edit { it[Keys.SeedColor] = seedColor.name }
    }

    suspend fun setLanguage(language: AppLanguage) {
        dataStore.edit { it[Keys.Language] = language.name }
    }

    suspend fun setHistoryDisplayMode(mode: HistoryDisplayMode) {
        dataStore.edit { it[Keys.HistoryDisplayMode] = mode.name }
    }

    suspend fun setReviewSfxForTier(tier: GradeTier, preset: SfxPreset) {
        dataStore.edit { it[sfxKey(tier)] = preset.name }
    }

    suspend fun setReviewSfxVolume(volume: Float) {
        dataStore.edit { it[Keys.ReviewSfxVolume] = volume.coerceIn(0f, 1f) }
    }

    suspend fun setRevealInterval(seconds: Float) {
        dataStore.edit { it[Keys.RevealInterval] = seconds.coerceIn(0.2f, 2f) }
    }

    suspend fun setReviewSfxMuted(muted: Boolean) {
        dataStore.edit { it[Keys.ReviewSfxMuted] = muted }
    }

    suspend fun addIgnoredUpdateVersion(version: String) {
        val normalized = version.trim()
        if (normalized.isEmpty()) return
        dataStore.edit { preferences ->
            val current = decodeVersionSet(preferences[Keys.IgnoredVersions])
            if (normalized in current) return@edit
            preferences[Keys.IgnoredVersions] = encodeVersionSet(current + normalized)
        }
    }

    /**
     * 备份恢复：把一份完整设置一次性写回。
     *
     * 逐项写入而不是整表替换——DataStore 的 `edit` 是事务性的，中途失败不会留下半份配置。
     */
    suspend fun applySettings(next: AppSettings) {
        dataStore.edit { preferences ->
            preferences[Keys.ThemeMode] = next.themeMode.name
            preferences[Keys.PaletteStyle] = next.paletteStyle.name
            preferences[Keys.SeedColor] = next.seedColor.name
            preferences[Keys.Language] = next.language.name
            preferences[Keys.HistoryDisplayMode] = next.historyDisplayMode.name
            preferences[Keys.ReviewSfxVolume] = next.reviewSfxVolume.coerceIn(0f, 1f)
            preferences[Keys.RevealInterval] = next.revealInterval.coerceIn(0.2f, 2f)
            preferences[Keys.ReviewSfxMuted] = next.reviewSfxMuted
            preferences[Keys.HapticsEnabled] = next.hapticsEnabled
            preferences[Keys.AnimationsEnabled] = next.animationsEnabled
        }
    }

    suspend fun setReviewSfxCustomUri(tier: GradeTier, uri: String?) {
        dataStore.edit { preferences ->
            if (uri == null) {
                preferences.remove(sfxUriKey(tier))
            } else {
                preferences[sfxUriKey(tier)] = uri
            }
        }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.HapticsEnabled] = enabled }
    }

    suspend fun setAnimationsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.AnimationsEnabled] = enabled }
    }

    private object Keys {
        val ThemeMode = stringPreferencesKey("theme_mode")
        val PaletteStyle = stringPreferencesKey("palette_style")
        val SeedColor = stringPreferencesKey("seed_color")
        val Language = stringPreferencesKey("language")
        val HistoryDisplayMode = stringPreferencesKey("history_display_mode")
        val ReviewSfxVolume = floatPreferencesKey("review_sfx_volume")
        val RevealInterval = floatPreferencesKey("reveal_interval")
        val ReviewSfxMuted = booleanPreferencesKey("review_sfx_muted")
        val IgnoredVersions = stringPreferencesKey("ignored_update_versions")
        val HapticsEnabled = booleanPreferencesKey("haptics_enabled")
        val AnimationsEnabled = booleanPreferencesKey("animations_enabled")
    }

    companion object {
        fun create(context: Context): SettingsRepository =
            SettingsRepository(context.applicationContext.settingsDataStore)
    }
}

private inline fun <reified T : Enum<T>> String?.asEnum(default: T): T =
    enumValues<T>().firstOrNull { it.name == this } ?: default

/** 忽略版本列表存成 JSON 数组字符串；损坏时当作空集。 */
private fun decodeVersionSet(raw: String?): Set<String> {
    if (raw.isNullOrBlank()) return emptySet()
    return runCatching {
        val array = org.json.JSONArray(raw)
        buildSet { for (i in 0 until array.length()) array.optString(i).takeIf { it.isNotBlank() }?.let(::add) }
    }.getOrDefault(emptySet())
}

private fun encodeVersionSet(values: Set<String>): String =
    org.json.JSONArray().apply { values.forEach { put(it) } }.toString()

/** 每个评级一个独立的音效键。 */
private fun sfxKey(tier: GradeTier) = stringPreferencesKey("review_sfx_${tier.name}")

/** 每个评级一个独立的自定义音频 Uri 键。 */
private fun sfxUriKey(tier: GradeTier) = stringPreferencesKey("review_sfx_uri_${tier.name}")
