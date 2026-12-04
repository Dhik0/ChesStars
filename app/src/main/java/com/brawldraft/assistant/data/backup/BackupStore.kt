package com.brawldraft.assistant.data.backup

import com.brawldraft.assistant.data.history.HistoryCodec
import com.brawldraft.assistant.data.model.AppLanguage
import com.brawldraft.assistant.data.model.AppSettings
import com.brawldraft.assistant.data.model.GradeTier
import com.brawldraft.assistant.data.model.HistoryDisplayMode
import com.brawldraft.assistant.data.model.MatchRecord
import com.brawldraft.assistant.data.model.PaletteStyle
import com.brawldraft.assistant.data.model.SfxPreset
import com.brawldraft.assistant.data.model.ThemeMode
import com.brawldraft.assistant.data.model.paletteById
import com.materialkolor.dynamiccolor.ColorSpec
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 本地备份：把「战绩记录 + 外观/语言偏好」打包成一个 JSON 文件，也能反向恢复。
 *
 * 为什么需要它：这个应用所有数据都只存在本机——换机、重装、清缓存都会一次性丢掉
 * 全部战绩。备份文件是唯一能把数据带走的通道。
 *
 * 三条硬约束：
 *   1. **先校验再落盘**：[parse] 只读不写，格式不对时一个字都不写进存储，
 *      用户的现有数据不会因为导入了一个错文件而消失。
 *   2. **合并 / 覆盖二选一**：语义分别是「补上缺的那部分」与「恢复到备份那一刻」，
 *      由界面显式确认，不做隐式猜测。
 *   3. **偏好逐项兜底**：记录必须整体合法，偏好则逐字段回落当前值——
 *      文件来自旧版本时不该因为少一个字段就整份拒绝。
 */
object BackupStore {

    const val SCHEMA = "chesstars.backup"

    /** 当前导出的版本号；导入时允许旧版本（≤ 当前）。 */
    const val VERSION = 2

    /** 可移植的偏好子集（主题 / 语言 / 复盘节奏），不含设备相关的自定义音频 Uri。 */
    data class Prefs(
        val themeMode: String,
        val paletteStyle: String,
        /** JSON 里沿用旧字段名 seedColor，内容现在是色卡 ID（旧枚举名即内置色卡 ID）。 */
        val seedColor: String,
        val surfaceOpacity: Float,
        val colorSpec: String,
        val language: String,
        val historyDisplayMode: String,
        val revealInterval: Float,
        val reviewSfxVolume: Float,
        val reviewSfxMuted: Boolean,
        /**
         * 自定义英雄别名，沿用 DataStore 里的 JSON 对象字符串。
         * null = 备份来自还没支持该字段的旧版本，导入时保持现状。
         */
        val customBrawlerAliasesJson: String? = null,
        /** 可空 = 旧备份没有这个字段，导入时保持现状。 */
        val wallpaperTint: Boolean? = null,
        /** 屏蔽英雄 ID；可空含义同上。 */
        val blockedBrawlerIds: Set<Int>? = null,
        /** 评级 → 音效预设名；可空含义同上。 */
        val reviewSfxByTier: Map<String, String>? = null,
    )

    /**
     * 设备相关、无法只靠路径带走的文件内容。
     *
     * 壁纸与自定义音频在应用内部存的是新生成的文件名 / file Uri，换机后原路径无效，
     * 所以备份里放字节（Base64），恢复时由各 Store 重新落盘并生成新路径。
     */
    data class Assets(
        val wallpaper: String? = null,
        val reviewSfx: Map<String, String> = emptyMap(),
    )

    data class File(
        val schema: String,
        val version: Int,
        val exportedAt: String,
        val appVersion: String,
        val records: List<MatchRecord>,
        val prefs: Prefs,
        /** null = 旧备份，没有文件载荷，导入时保持现状。 */
        val assets: Assets? = null,
    )

    /** 导入失败的原因分类，界面据此给不同提示（都只说结论，不暴露内部结构）。 */
    enum class Reason {
        JSON,
        SCHEMA,
        VERSION,
        RECORDS,
    }

    sealed interface ParseResult {
        data class Ok(val file: File) : ParseResult

        data class Invalid(val reason: Reason) : ParseResult
    }

    /** 生成备份内容。记录先过一遍归一化，导出的文件永远是自己能读回来的形状。 */
    fun build(
        records: List<MatchRecord>,
        prefs: Prefs,
        appVersion: String,
        now: Long = System.currentTimeMillis(),
        assets: Assets = Assets(),
    ): String = JSONObject().apply {
        put("schema", SCHEMA)
        put("version", VERSION)
        put("exportedAt", isoNow(now))
        put("appVersion", appVersion)
        put("records", HistoryCodec.toJsonArray(records))
        put(
            "prefs",
            JSONObject().apply {
                put("themeMode", prefs.themeMode)
                put("paletteStyle", prefs.paletteStyle)
                put("seedColor", prefs.seedColor)
                put("surfaceOpacity", prefs.surfaceOpacity.toDouble())
                put("colorSpec", prefs.colorSpec)
                put("language", prefs.language)
                put("historyDisplayMode", prefs.historyDisplayMode)
                put("revealInterval", prefs.revealInterval.toDouble())
                put("reviewSfxVolume", prefs.reviewSfxVolume.toDouble())
                put("reviewSfxMuted", prefs.reviewSfxMuted)
                prefs.customBrawlerAliasesJson?.let {
                    put("customBrawlerAliasesJson", it)
                }
                prefs.wallpaperTint?.let { put("wallpaperTint", it) }
                prefs.blockedBrawlerIds?.let { ids ->
                    put("blockedBrawlerIds", JSONArray().apply { ids.forEach(::put) })
                }
                prefs.reviewSfxByTier?.let { byTier ->
                    put(
                        "reviewSfxByTier",
                        JSONObject().apply { byTier.forEach { (tier, preset) -> put(tier, preset) } },
                    )
                }
            },
        )
        put(
            "assets",
            JSONObject().apply {
                assets.wallpaper?.let { put("wallpaper", it) }
                if (assets.reviewSfx.isNotEmpty()) {
                    put(
                        "reviewSfx",
                        JSONObject().apply {
                            assets.reviewSfx.forEach { (tier, payload) -> put(tier, payload) }
                        },
                    )
                }
            },
        )
    }.toString()

    /**
     * 校验并解析备份文件（**纯函数，不写任何存储**）。
     *
     * 拒绝的情形：
     *   - 不是合法 JSON → [Reason.JSON]
     *   - 不是本应用的备份 / 缺版本号 → [Reason.SCHEMA]
     *   - 备份来自更新版本的应用 → [Reason.VERSION]
     *   - 没有 records 数组，或数组里一条都认不出 → [Reason.RECORDS]
     */
    fun parse(raw: String): ParseResult {
        val root = runCatching { JSONObject(raw) }.getOrNull()
            ?: return ParseResult.Invalid(Reason.JSON)

        if (root.optString("schema") != SCHEMA) {
            return ParseResult.Invalid(Reason.SCHEMA)
        }
        val version = root.optInt("version", -1)
        if (version < 1) return ParseResult.Invalid(Reason.SCHEMA)
        if (version > VERSION) return ParseResult.Invalid(Reason.VERSION)

        val array: JSONArray = root.optJSONArray("records")
            ?: return ParseResult.Invalid(Reason.RECORDS)
        val records = HistoryCodec.fromJsonArray(array)
        // 文件里有记录但一条都没通过校验：多半是别的应用的文件或严重损坏，
        // 这种时候静默导入等于清空用户现有战绩，必须拒绝
        if (array.length() > 0 && records.isEmpty()) {
            return ParseResult.Invalid(Reason.RECORDS)
        }

        return ParseResult.Ok(
            File(
                schema = SCHEMA,
                version = version,
                exportedAt = root.optString("exportedAt"),
                appVersion = root.optString("appVersion"),
                records = records,
                prefs = readPrefs(root.optJSONObject("prefs"), current = null),
                assets = readAssets(root.optJSONObject("assets")),
            ),
        )
    }

    /** 当前设置 → 可导出的偏好子集。 */
    fun fromSettings(
        settings: AppSettings,
        customBrawlerAliasesJson: String? = null,
    ): Prefs = Prefs(
        themeMode = settings.themeMode.name,
        paletteStyle = settings.paletteStyle.name,
        seedColor = settings.paletteId,
        surfaceOpacity = settings.surfaceOpacity,
        colorSpec = settings.colorSpec.name,
        language = settings.language.name,
        historyDisplayMode = settings.historyDisplayMode.name,
        revealInterval = settings.revealInterval,
        reviewSfxVolume = settings.reviewSfxVolume,
        reviewSfxMuted = settings.reviewSfxMuted,
        customBrawlerAliasesJson = customBrawlerAliasesJson,
        wallpaperTint = settings.wallpaperTint,
        blockedBrawlerIds = settings.blockedBrawlerIds,
        reviewSfxByTier = buildMap {
            settings.reviewSfxByTier.forEach { (tier, preset) ->
                put(tier.name, preset.name)
            }
        },
    )

    /**
     * 备份偏好 → 应用设置。逐字段回落 [current]：
     * 文件来自旧版本时少一个字段不该整份拒绝，只把这一项保持现状。
     */
    fun toSettings(prefs: Prefs, current: AppSettings): AppSettings = current.copy(
        themeMode = enumOf(prefs.themeMode, ThemeMode.entries, current.themeMode),
        paletteStyle = enumOf(prefs.paletteStyle, PaletteStyle.entries, current.paletteStyle),
        paletteId = paletteById(prefs.seedColor).id,
        surfaceOpacity = prefs.surfaceOpacity.coerceIn(0f, 1f),
        colorSpec = enumOf(prefs.colorSpec, ColorSpec.SpecVersion.entries, current.colorSpec),
        language = enumOf(prefs.language, AppLanguage.entries, current.language),
        historyDisplayMode = enumOf(
            prefs.historyDisplayMode,
            HistoryDisplayMode.entries,
            current.historyDisplayMode,
        ),
        revealInterval = prefs.revealInterval.coerceIn(0.2f, 2f),
        reviewSfxVolume = prefs.reviewSfxVolume.coerceIn(0f, 1f),
        reviewSfxMuted = prefs.reviewSfxMuted,
        wallpaperTint = prefs.wallpaperTint ?: current.wallpaperTint,
        blockedBrawlerIds = prefs.blockedBrawlerIds ?: current.blockedBrawlerIds,
        reviewSfxByTier = GradeTier.entries.associateWith { tier ->
            val saved = prefs.reviewSfxByTier?.get(tier.name)
            val fallback = current.reviewSfxByTier[tier] ?: SfxPreset.None
            saved?.let { enumOf(it, SfxPreset.entries, fallback) } ?: fallback
        },
    )

    /** 导出文件名：`chesstars-backup-2026-11-29.json`，按日期排序天然有序。 */
    fun fileName(now: Long = System.currentTimeMillis()): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))
        return "chesstars-backup-$stamp.json"
    }

    private fun readPrefs(raw: JSONObject?, current: AppSettings?): Prefs {
        val fallback = fromSettings(current ?: AppSettings())
        if (raw == null) return fallback

        return Prefs(
            themeMode = raw.optString("themeMode", fallback.themeMode),
            paletteStyle = raw.optString("paletteStyle", fallback.paletteStyle),
            seedColor = raw.optString("seedColor", fallback.seedColor),
            surfaceOpacity = raw.optDouble("surfaceOpacity", fallback.surfaceOpacity.toDouble())
                .toFloat(),
            colorSpec = raw.optString("colorSpec", fallback.colorSpec),
            language = raw.optString("language", fallback.language),
            historyDisplayMode = raw.optString("historyDisplayMode", fallback.historyDisplayMode),
            revealInterval = raw.optDouble("revealInterval", fallback.revealInterval.toDouble())
                .toFloat(),
            reviewSfxVolume = raw.optDouble("reviewSfxVolume", fallback.reviewSfxVolume.toDouble())
                .toFloat(),
            reviewSfxMuted = raw.optBoolean("reviewSfxMuted", fallback.reviewSfxMuted),
            customBrawlerAliasesJson = raw
                .optString("customBrawlerAliasesJson", "")
                .takeIf { it.isNotEmpty() },
            wallpaperTint = raw.takeIf { it.has("wallpaperTint") }
                ?.optBoolean("wallpaperTint"),
            blockedBrawlerIds = raw.optJSONArray("blockedBrawlerIds")?.let { array ->
                buildSet {
                    for (i in 0 until array.length()) {
                        array.optInt(i, -1).takeIf { it > 0 }?.let(::add)
                    }
                }
            },
            reviewSfxByTier = raw.optJSONObject("reviewSfxByTier")?.let { obj ->
                buildMap {
                    GradeTier.entries.forEach { tier ->
                        obj.optString(tier.name, "").takeIf { it.isNotEmpty() }?.let { put(tier.name, it) }
                    }
                }
            },
        )
    }

    private fun readAssets(raw: JSONObject?): Assets? {
        if (raw == null) return null
        val wallpaper = raw.optString("wallpaper", "").takeIf { it.isNotEmpty() }
        val sfx = raw.optJSONObject("reviewSfx")?.let { obj ->
            buildMap {
                GradeTier.entries.forEach { tier ->
                    obj.optString(tier.name, "").takeIf { it.isNotEmpty() }?.let { put(tier.name, it) }
                }
            }
        }.orEmpty()
        return Assets(wallpaper = wallpaper, reviewSfx = sfx)
    }

    /** 文件载荷统一走 Base64，备份仍是一个纯 JSON 文件。 */
    fun encodePayload(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    /** 载荷损坏时由调用方 runCatching，坏数据不该让整份备份导入失败。 */
    fun decodePayload(payload: String): ByteArray = Base64.getDecoder().decode(payload)

    private fun <T : Enum<T>> enumOf(name: String, values: List<T>, fallback: T): T =
        values.firstOrNull { it.name == name } ?: fallback

    private fun isoNow(now: Long): String = SimpleDateFormat(
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        Locale.US,
    ).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date(now))
}
