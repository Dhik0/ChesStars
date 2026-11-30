package com.brawldraft.assistant.ui.screens.history

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 大数值展示（伤害 / 治疗 / 承伤 / 金库伤害）。
 *
 * 中文按「万」、英文按「k」——两个语言圈对同一量级的直觉单位不一样，
 * 强行统一成一种反而要用户自己换算。繁中用「萬」，简中用「万」。
 */
internal fun formatBigNumber(value: Int?, languageTag: String): String {
    if (value == null) return "—"
    val abs = kotlin.math.abs(value)
    if (languageTag.startsWith("zh", ignoreCase = true)) {
        val unit = if (languageTag.contains("TW", true) ||
            languageTag.contains("HK", true) ||
            languageTag.contains("Hant", true)
        ) {
            "萬"
        } else {
            "万"
        }
        return if (abs >= 10000) {
            String.format(Locale.US, "%.1f%s", value / 10000.0, unit)
        } else {
            value.toString()
        }
    }
    return if (abs >= 1000) {
        String.format(Locale.US, "%.1fk", value / 1000.0)
    } else {
        value.toString()
    }
}

/** 战绩列表的时间：只到分钟，长串会挤掉地图名。 */
internal fun formatMatchTime(timestamp: Long, languageTag: String): String {
    if (timestamp <= 0) return ""
    return runCatching {
        val locale = Locale.forLanguageTag(languageTag.ifBlank { "en" })
        SimpleDateFormat("MM-dd HH:mm", locale).format(Date(timestamp))
    }.getOrDefault("")
}

/** 带符号的百分点文本，如 `+3.2`。 */
internal fun signedPp(value: Double): String =
    (if (value > 0) "+" else "") + String.format(Locale.US, "%.1f", value)
