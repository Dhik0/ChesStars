package com.brawldraft.assistant.data.backup

import com.brawldraft.assistant.data.history.HistoryCodec
import com.brawldraft.assistant.data.model.AppLanguage
import com.brawldraft.assistant.data.model.AppSettings
import com.brawldraft.assistant.data.model.HistoryDisplayMode
import com.brawldraft.assistant.data.model.MatchRecord
import com.brawldraft.assistant.data.model.PaletteStyle
import com.brawldraft.assistant.data.model.SeedColor
import com.brawldraft.assistant.data.model.ThemeMode
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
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
        val seedColor: String,
        val language: String,
        val historyDisplayMode: String,
        val revealInterval: Float,
        val reviewSfxVolume: Float,
        val reviewSfxMuted: Boolean,
        val hapticsEnabled: Boolean,
        val animationsEnabled: Boolean,
    )

    data class File(
        val schema: String,
        val version: Int,
        val exportedAt: String,
        val appVersion: String,
        val records: List<MatchRecord>,
        val prefs: Prefs,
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
                put("language", prefs.language)
                put("historyDisplayMode", prefs.historyDisplayMode)
                put("revealInterval", prefs.revealInterval.toDouble())
                put("reviewSfxVolume", prefs.reviewSfxVolume.toDouble())
                put("reviewSfxMuted", prefs.reviewSfxMuted)
                put("hapticsEnabled", prefs.hapticsEnabled)
                put("animationsEnabled", prefs.animationsEnabled)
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
            ),
        )
    }

    /** 当前设置 → 可导出的偏好子集。 */
    fun fromSettings(settings: AppSettings): Prefs = Prefs(
        themeMode = settings.themeMode.name,
        paletteStyle = settings.paletteStyle.name,
        seedColor = settings.seedColor.name,
        language = settings.language.name,
        historyDisplayMode = settings.historyDisplayMode.name,
        revealInterval = settings.revealInterval,
        reviewSfxVolume = settings.reviewSfxVolume,
        reviewSfxMuted = settings.reviewSfxMuted,
        hapticsEnabled = settings.hapticsEnabled,
        animationsEnabled = settings.animationsEnabled,
    )

    /**
     * 备份偏好 → 应用设置。逐字段回落 [current]：
     * 文件来自旧版本时少一个字段不该整份拒绝，只把这一项保持现状。
     */
    fun toSettings(prefs: Prefs, current: AppSettings): AppSettings = current.copy(
        themeMode = enumOf(prefs.themeMode, ThemeMode.entries, current.themeMode),
        paletteStyle = enumOf(prefs.paletteStyle, PaletteStyle.entries, current.paletteStyle),
        seedColor = enumOf(prefs.seedColor, SeedColor.entries, current.seedColor),
        language = enumOf(prefs.language, AppLanguage.entries, current.language),
        historyDisplayMode = enumOf(
            prefs.historyDisplayMode,
            HistoryDisplayMode.entries,
            current.historyDisplayMode,
        ),
        revealInterval = prefs.revealInterval.coerceIn(0.2f, 2f),
        reviewSfxVolume = prefs.reviewSfxVolume.coerceIn(0f, 1f),
        reviewSfxMuted = prefs.reviewSfxMuted,
        hapticsEnabled = prefs.hapticsEnabled,
        animationsEnabled = prefs.animationsEnabled,
    )

    /** 导出文件名：`chesstars-backup-2026-11-29.json`，按日期排序天然有序。 */
    fun fileName(now: Long = System.currentTimeMillis()): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))
        return "chesstars-backup-$stamp.json"
    }

    private fun readPrefs(raw: JSONObject?, current: AppSettings?): Prefs {
        val fallback = current?.let(::fromSettings) ?: Prefs(
            themeMode = ThemeMode.System.name,
            paletteStyle = PaletteStyle.TonalSpot.name,
            seedColor = SeedColor.KleinBlue.name,
            language = AppLanguage.System.name,
            historyDisplayMode = HistoryDisplayMode.Precise.name,
            revealInterval = 0.8f,
            reviewSfxVolume = 0.8f,
            reviewSfxMuted = false,
            hapticsEnabled = true,
            animationsEnabled = true,
        )
        if (raw == null) return fallback

        return Prefs(
            themeMode = raw.optString("themeMode", fallback.themeMode),
            paletteStyle = raw.optString("paletteStyle", fallback.paletteStyle),
            seedColor = raw.optString("seedColor", fallback.seedColor),
            language = raw.optString("language", fallback.language),
            historyDisplayMode = raw.optString("historyDisplayMode", fallback.historyDisplayMode),
            revealInterval = raw.optDouble("revealInterval", fallback.revealInterval.toDouble())
                .toFloat(),
            reviewSfxVolume = raw.optDouble("reviewSfxVolume", fallback.reviewSfxVolume.toDouble())
                .toFloat(),
            reviewSfxMuted = raw.optBoolean("reviewSfxMuted", fallback.reviewSfxMuted),
            hapticsEnabled = raw.optBoolean("hapticsEnabled", fallback.hapticsEnabled),
            animationsEnabled = raw.optBoolean("animationsEnabled", fallback.animationsEnabled),
        )
    }

    private fun <T : Enum<T>> enumOf(name: String, values: List<T>, fallback: T): T =
        values.firstOrNull { it.name == name } ?: fallback

    private fun isoNow(now: Long): String = SimpleDateFormat(
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        Locale.US,
    ).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date(now))
}
