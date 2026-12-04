package com.brawldraft.assistant.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.brawldraft.assistant.data.model.AppLanguage
import com.brawldraft.assistant.data.model.AppSettings
import com.brawldraft.assistant.data.model.GradeTier
import com.brawldraft.assistant.data.model.HistoryDisplayMode
import com.brawldraft.assistant.data.model.PaletteStyle
import com.brawldraft.assistant.data.model.SfxPreset
import com.brawldraft.assistant.data.model.ThemeMode
import com.brawldraft.assistant.data.model.paletteById
import com.materialkolor.dynamiccolor.ColorSpec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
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
                paletteId = paletteById(
                    preferences[Keys.PaletteId]
                        ?: preferences[Keys.SeedColor]
                        ?: defaults.paletteId,
                ).id,
                wallpaperPath = preferences[Keys.WallpaperPath] ?: defaults.wallpaperPath,
                wallpaperTint = preferences[Keys.WallpaperTint] ?: defaults.wallpaperTint,
                surfaceOpacity = (preferences[Keys.SurfaceOpacity] ?: defaults.surfaceOpacity)
                    .coerceIn(0f, 1f),
                colorSpec = preferences[Keys.ColorSpec].asEnum(defaults.colorSpec),
                language = preferences[Keys.Language].asEnum(defaults.language),
                historyDisplayMode = preferences[Keys.HistoryDisplayMode].asEnum(defaults.historyDisplayMode),
                blockedBrawlerIds = decodeBrawlerIdSet(preferences[Keys.BlockedBrawlerIds]),
                reviewSfxByTier = GradeTier.entries.associateWith { tier ->
                    preferences[sfxKey(tier)].asEnum(defaults.reviewSfxByTier.getValue(tier))
                },
                reviewSfxVolume = preferences[Keys.ReviewSfxVolume] ?: defaults.reviewSfxVolume,
                revealInterval = preferences[Keys.RevealInterval] ?: defaults.revealInterval,
                reviewSfxMuted = preferences[Keys.ReviewSfxMuted] ?: defaults.reviewSfxMuted,
                reviewSfxCustomUris = GradeTier.entries.mapNotNull { tier ->
                    preferences[sfxUriKey(tier)]?.let { tier to it }
                }.toMap(),
                ignoredUpdateVersions = decodeVersionSet(preferences[Keys.IgnoredVersions]),
            )
        }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[Keys.ThemeMode] = mode.name }
    }

    suspend fun setPaletteStyle(style: PaletteStyle) {
        dataStore.edit { it[Keys.PaletteStyle] = style.name }
    }

    /**
     * 只改色卡 ID，不碰 `wallpaper_path`。
     *
     * 壁纸与色卡是两条独立的设置：色卡在壁纸之下作为回落，切色卡不该把壁纸弄丢。
     */
    suspend fun setPaletteId(id: String) {
        val normalized = paletteById(id).id
        dataStore.edit { it[Keys.PaletteId] = normalized }
    }

    suspend fun setWallpaperPath(path: String?) {
        dataStore.edit { preferences ->
            if (path == null) {
                preferences.remove(Keys.WallpaperPath)
            } else {
                preferences[Keys.WallpaperPath] = path
            }
        }
    }

    /** 壁纸取色开关；与 `wallpaper_path` 独立，删壁纸不会顺手改掉用户的偏好。 */
    suspend fun setWallpaperTint(enabled: Boolean) {
        dataStore.edit { it[Keys.WallpaperTint] = enabled }
    }

    suspend fun setSurfaceOpacity(opacity: Float) {
        dataStore.edit { it[Keys.SurfaceOpacity] = opacity.coerceIn(0f, 1f) }
    }

    suspend fun setColorSpec(spec: ColorSpec.SpecVersion) {
        dataStore.edit { it[Keys.ColorSpec] = spec.name }
    }

    suspend fun setLanguage(language: AppLanguage) {
        dataStore.edit { it[Keys.Language] = language.name }
    }

    suspend fun setHistoryDisplayMode(mode: HistoryDisplayMode) {
        dataStore.edit { it[Keys.HistoryDisplayMode] = mode.name }
    }

    /**
     * 写入屏蔽名单。
     *
     * 存成字符串集合（`StringSet`），写入前只保留正整数并去重——脏值进不来，
     * 界面侧也就不必再防一遍。清空时直接删键，不留一个空集合在偏好里。
     */
    suspend fun setBlockedBrawlerIds(ids: Set<Int>) {
        val normalized = ids.filter { it > 0 }.map(Int::toString).toSet()
        dataStore.edit { preferences ->
            if (normalized.isEmpty()) {
                preferences.remove(Keys.BlockedBrawlerIds)
            } else {
                preferences[Keys.BlockedBrawlerIds] = normalized
            }
        }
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
            preferences[Keys.PaletteId] = next.paletteId
            if (next.wallpaperPath == null) {
                preferences.remove(Keys.WallpaperPath)
            } else {
                preferences[Keys.WallpaperPath] = next.wallpaperPath
            }
            preferences[Keys.WallpaperTint] = next.wallpaperTint
            preferences[Keys.SurfaceOpacity] = next.surfaceOpacity.coerceIn(0f, 1f)
            preferences[Keys.ColorSpec] = next.colorSpec.name
            preferences[Keys.Language] = next.language.name
            preferences[Keys.HistoryDisplayMode] = next.historyDisplayMode.name
            val blocked = next.blockedBrawlerIds.filter { it > 0 }.map(Int::toString).toSet()
            if (blocked.isEmpty()) {
                preferences.remove(Keys.BlockedBrawlerIds)
            } else {
                preferences[Keys.BlockedBrawlerIds] = blocked
            }
            preferences[Keys.ReviewSfxVolume] = next.reviewSfxVolume.coerceIn(0f, 1f)
            preferences[Keys.RevealInterval] = next.revealInterval.coerceIn(0.2f, 2f)
            preferences[Keys.ReviewSfxMuted] = next.reviewSfxMuted
            GradeTier.entries.forEach { tier ->
                val preset = next.reviewSfxByTier[tier] ?: SfxPreset.None
                preferences[sfxKey(tier)] = preset.name
                val uri = next.reviewSfxCustomUris[tier]
                if (uri == null) {
                    preferences.remove(sfxUriKey(tier))
                } else {
                    preferences[sfxUriKey(tier)] = uri
                }
            }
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

    /** 旧 WebView 数据是否已迁移；迁移器用它保证冷启动只做一次。 */
    suspend fun isLegacyWebViewMigrated(): Boolean =
        dataStore.data.map { it[Keys.LegacyWebViewMigrated] ?: false }.first()

    suspend fun markLegacyWebViewMigrated() {
        dataStore.edit { it[Keys.LegacyWebViewMigrated] = true }
    }

    private object Keys {
        val ThemeMode = stringPreferencesKey("theme_mode")
        val PaletteStyle = stringPreferencesKey("palette_style")
        /** 新字段：色卡 ID；旧字段 seed_color 仅在首次读取时兜底。 */
        val PaletteId = stringPreferencesKey("palette_id")
        val SeedColor = stringPreferencesKey("seed_color")
        val WallpaperPath = stringPreferencesKey("wallpaper_path")
        val WallpaperTint = booleanPreferencesKey("wallpaper_tint")
        val SurfaceOpacity = floatPreferencesKey("surface_opacity")
        val ColorSpec = stringPreferencesKey("color_spec")
        val Language = stringPreferencesKey("language")
        val HistoryDisplayMode = stringPreferencesKey("history_display_mode")
        /** 屏蔽名单：英雄 ID 的字符串集合；缺键 = 没有屏蔽任何英雄。 */
        val BlockedBrawlerIds = stringSetPreferencesKey("blocked_brawler_ids")
        val ReviewSfxVolume = floatPreferencesKey("review_sfx_volume")
        val RevealInterval = floatPreferencesKey("reveal_interval")
        val ReviewSfxMuted = booleanPreferencesKey("review_sfx_muted")
        val IgnoredVersions = stringPreferencesKey("ignored_update_versions")
        val LegacyWebViewMigrated = booleanPreferencesKey("legacy_webview_migrated")
    }

    companion object {
        fun create(context: Context): SettingsRepository =
            SettingsRepository(context.applicationContext.settingsDataStore)
    }
}

private inline fun <reified T : Enum<T>> String?.asEnum(default: T): T =
    enumValues<T>().firstOrNull { it.name == this } ?: default

/**
 * 屏蔽名单：字符串集合 → 正整数集合。
 *
 * 只认能被解析成正整数的项；旧版本 / 手改过的备份里混进 `"-3"`、`"abc"` 这类脏值
 * 一律丢弃，坏数据最多等于「少屏蔽一个」，不会让整个设置读取失败。
 */
private fun decodeBrawlerIdSet(raw: Set<String>?): Set<Int> =
    raw.orEmpty().mapNotNullTo(HashSet<Int>()) { value ->
        value.toIntOrNull()?.takeIf { id -> id > 0 }
    }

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
