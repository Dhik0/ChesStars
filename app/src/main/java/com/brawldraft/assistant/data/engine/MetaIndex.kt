package com.brawldraft.assistant.data.engine

import androidx.compose.runtime.Immutable
import com.brawldraft.assistant.data.model.Brawler
import com.brawldraft.assistant.data.model.BrawlerClass
import com.brawldraft.assistant.data.model.BrawlMeta
import com.brawldraft.assistant.data.model.LocalizedNames
import com.brawldraft.assistant.data.model.MapBrawlerStat
import com.brawldraft.assistant.data.model.MapConfig
import com.brawldraft.assistant.data.model.MapEntry
import com.brawldraft.assistant.data.model.ModeConfig
import com.brawldraft.assistant.data.model.ModeEntry

/**
 * 运行时索引：把 meta JSON 的嵌套结构展平成 O(1) 查询，供算分引擎高频调用。
 *
 * 对位数据只用 v5 的无序查表（[matrix]），`brawlers[].matchups` 的 Top-K 边不参与算分。
 */
@Immutable
class MetaIndex(
    val meta: BrawlMeta,
    val matrix: WinRateMatrix,
    val brawlers: List<Brawler>,
    val mapConfigs: List<MapConfig>,
    val modeConfigs: List<ModeConfig>,
) {
    val brawlerById: Map<Int, Brawler> = brawlers.associateBy { it.id }

    val classById: Map<Int, BrawlerClass> = brawlers.associate { it.id to it.brawlerClass }

    val mapByName: Map<String, MapEntry> = meta.maps.associateBy { it.mapName }

    val modeByName: Map<String, ModeEntry> = meta.modes.associateBy { it.mode }

    val mapsByMode: Map<String, List<MapEntry>> = meta.maps.groupBy { it.mode }

    val mapStatTable: Map<String, Map<Int, MapBrawlerStat>> =
        meta.maps.associate { entry -> entry.mapName to entry.brawlers.associateBy { it.id } }

    private val mapNamesByKey: Map<String, LocalizedNames> = mapConfigs.associate { it.name to it.names }

    private val modeConfigByKey: Map<String, ModeConfig> = modeConfigs.associateBy { it.key }

    fun mapStat(mapName: String, brawlerId: Int): MapBrawlerStat? =
        mapStatTable[mapName]?.get(brawlerId)

    /** 取英雄职业；未收录时兜底为火力手，不抛错。 */
    fun brawlerClass(brawlerId: Int): BrawlerClass = classById[brawlerId] ?: BrawlerClass.DAMAGE

    /** 取英雄显示名，按语言标签回落英文。 */
    fun brawlerName(brawlerId: Int, languageTag: String? = null): String =
        brawlerById[brawlerId]?.names?.forLanguageTag(languageTag)
            ?: brawlerById[brawlerId]?.name
            ?: brawlerId.toString()

    fun mapNames(mapName: String): LocalizedNames? = mapNamesByKey[mapName]

    fun modeConfig(mode: String): ModeConfig? = modeConfigByKey[mode]

    fun mapsOfMode(mode: String): List<MapEntry> = mapsByMode[mode].orEmpty()
}
