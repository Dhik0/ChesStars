package com.brawldraft.assistant.data.model

import androidx.compose.runtime.Immutable

/**
 * 三语名称映射，key 与 `assets/data/` 下各 JSON 里的 `names` 字段一致。
 */
@Immutable
data class LocalizedNames(
    val en: String,
    val zhCN: String,
    val zhTW: String,
) {
    /**
     * 按 BCP-47 语言标签取名称，未匹配时回落英文。
     */
    fun forLanguageTag(tag: String?): String = when {
        tag == null -> en
        tag.startsWith("zh", ignoreCase = true) &&
            (tag.contains("TW", true) || tag.contains("HK", true) || tag.contains("Hant", true)) -> zhTW

        tag.startsWith("zh", ignoreCase = true) -> zhCN
        else -> en
    }
}

/**
 * 英雄（Brawler）静态配置，对应 `assets/data/brawlers.json` 的一条记录。
 *
 * [id] 是后端稳定的英雄 id（16_000_000 起），[key] 是英文名归一化后的 key
 * （小写 + 去掉非字母数字，如 `EL PRIMO` → `elprimo`），[avatarAsset] 是 assets 内相对路径。
 */
@Immutable
data class Brawler(
    val id: Int,
    val key: String,
    val name: String,
    val brawlerClass: BrawlerClass,
    val avatarAsset: String?,
    val names: LocalizedNames,
)

/**
 * 官方英雄职业（一级标签，单选），与旧版 `BRAWLER_CLASS` 一致。
 *
 * 注意「破墙」「召唤」这类是**能力**而非职业，不在此列。
 */
enum class BrawlerClass {
    TANK,
    DAMAGE,
    MARKSMAN,
    ARTILLERY,
    ASSASSIN,
    CONTROL,
    SUPPORT,
    ;

    companion object {
        /** 未收录时兜底为火力手，与旧版 `classOf` 行为一致。 */
        fun fromKey(raw: String?): BrawlerClass =
            entries.firstOrNull { it.name == raw?.uppercase() } ?: DAMAGE
    }
}
