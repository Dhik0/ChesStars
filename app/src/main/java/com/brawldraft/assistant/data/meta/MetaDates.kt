package com.brawldraft.assistant.data.meta

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * 数据新鲜度判定：三个纯函数，与旧工程 `metaRemote.ts` / `metaStore.ts` 逐条对齐。
 *
 * 抽出来是为了能被单测直接盯住——这段逻辑一旦跑偏，表现是「明明后端更新了却提示
 * 已是最新」或者「把本地回滚成旧数据」，都属于最难复现的那类 bug。
 */
object MetaDates {

    private val UTC_PATTERNS = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd",
    )

    private val ISO_DATE_PREFIX = Regex("^(\\d{4})-(\\d{2})-(\\d{2})")

    /**
     * 解析 `updated_at` 为毫秒时间戳。
     *
     * 后端可能给出 6 位微秒（`2026-11-23T01:11:11.656144Z`），而 ISO 8601 只保证
     * 3 位毫秒；先把多余小数位截到 3 位再解析。
     */
    fun parseUpdatedAt(raw: String?): Long? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val normalized = text.replace(Regex("\\.(\\d{3})\\d+"), ".$1")
        for (pattern in UTC_PATTERNS) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                    isLenient = false
                }.parse(normalized)
            }.getOrNull()
            if (parsed != null) return parsed.time
        }
        return null
    }

    /**
     * 任意时间串 → 本地时区的 `YYYY-MM-DD`；解析不了返回 null。
     *
     * 兜底走裸日期正则，避开各端 `SimpleDateFormat` 对非标准格式的差异。
     */
    fun toLocalDateString(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null

        val normalized = text.replace(Regex("\\.(\\d{3})\\d+"), ".$1")
        for (pattern in UTC_PATTERNS) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(normalized)
            }.getOrNull()
            if (parsed != null) {
                return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(parsed)
            }
        }

        val match = ISO_DATE_PREFIX.find(text) ?: return null
        return "${match.groupValues[1]}-${match.groupValues[2]}-${match.groupValues[3]}"
    }

    /**
     * 是否需要用远程数据覆盖本地。
     *
     * 判定顺序：
     *   1. **版本号不同**：升版必换、降版不换。schema 升级意味着字段语义变了，
     *      哪怕 `updated_at` 相同也要换，否则旧缓存会一直卡在「解析得动但少了新字段」。
     *   2. 其余只看 `updated_at`：远程更新 → 覆盖；远程更旧 → 不覆盖；
     *      时间相同 → 只有本地还没有缓存时才落盘；远程时间戳解析不了 → 拒绝脏数据。
     */
    fun shouldReplace(
        incomingVersion: Int?,
        incomingUpdatedAt: String?,
        currentVersion: Int?,
        currentUpdatedAt: String?,
        hasCache: Boolean,
    ): Boolean {
        if (incomingVersion != null && currentVersion != null && incomingVersion != currentVersion) {
            return incomingVersion > currentVersion
        }

        val next = parseUpdatedAt(incomingUpdatedAt)
        val prev = parseUpdatedAt(currentUpdatedAt)
        if (prev == null) return true
        if (next == null) return false
        if (next > prev) return true
        if (next < prev) return false
        return !hasCache
    }
}
