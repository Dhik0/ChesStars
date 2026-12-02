package com.brawldraft.assistant.data.model

import androidx.compose.runtime.Immutable

/**
 * 选人顺位：先手万金油 / 中位 / 后手。
 */
enum class PickOrder {
    FIRST,
    MIDDLE,
    LAST,
    ;

    companion object {
        fun fromKey(raw: String?): PickOrder =
            entries.firstOrNull { it.name == raw } ?: MIDDLE
    }
}

/**
 * 顶层英雄字典元素（`brawlers[]`），只有 id 与英文名。
 */
@Immutable
data class BrawlerRef(
    val id: Int,
    val name: String,
)

/**
 * v5 无序对位查表的一行：`[min_id, max_id, delta_pp, n_eff]`。
 *
 * 两个 id 已按数值升序排列，同一对英雄只有一条记录；[deltaPp] 的单位是**百分点**，
 * 方向为 [minId] 对 [maxId]；[nEff] 是后端分层平滑后的有效样本量。
 */
@Immutable
data class MatchupTuple(
    val minId: Int,
    val maxId: Int,
    val deltaPp: Double,
    val nEff: Double,
)

/**
 * 一条 Top-K 对位边（`brawlers[].matchups[]`），仅服务详情页榜单，不参与 BP 算分。
 */
@Immutable
data class MatchupEdge(
    val opponentId: Int,
    val delta: Double,
    val samples: Double,
    val effSamples: Double,
)

/**
 * 地图层单个英雄的统计（`maps[].brawlers[]`）。
 */
@Immutable
data class MapBrawlerStat(
    val id: Int,
    val name: String,
    val games: Long,
    val wins: Long,
    val winRate: Double,
    val smoothedWinRate: Double,
    val useRate: Double,
    val score: Double,
    val pickOrder: PickOrder,
    val matchups: List<MatchupEdge>,
)

/**
 * 模式层单个英雄的统计（`modes[].brawlers[]`）。
 */
@Immutable
data class ModeBrawlerStat(
    val id: Int,
    val name: String,
    val games: Long,
    val wins: Long,
    val winRate: Double,
    val smoothedWinRate: Double,
    val useRate: Double,
    val matchups: List<MatchupEdge>,
)

/**
 * 一张地图。
 */
@Immutable
data class MapEntry(
    val mapName: String,
    val mode: String,
    val totalGames: Long,
    val brawlers: List<MapBrawlerStat>,
    val matchupTable: List<MatchupTuple>,
)

/**
 * 一个模式。
 */
@Immutable
data class ModeEntry(
    val mode: String,
    val totalGames: Long,
    val brawlers: List<ModeBrawlerStat>,
    val matchupTable: List<MatchupTuple>,
)

/**
 * 后端统计参数，用于解释分数来源。
 */
@Immutable
data class MetaParams(
    val bayesPriorWeight: Double,
    val matchupSmoothingC: Double,
    val matchupMinSamples: Double,
    val mapMatchupMinSamples: Double,
    val mapMatchupTrustSamples: Double,
    val decayHalfLifeDays: Double,
    val matchupMinEffSamples: Double,
    val matchupMinAbsDelta: Double,
    val sameModeWeight: Double,
    val sameModeCap: Double,
    val otherModeWeight: Double,
    val otherModeCap: Double,
)

/**
 * `roles` 表的一条：注意这是数据结构的真实描述，混装了「破墙」这类能力项，
 * 业务分类请用 [Brawler.brawlerClass]。
 */
@Immutable
data class RoleDef(
    val key: String,
    val label: String,
    val description: String,
    val brawlers: List<String>,
    val brawlerIds: List<Int>,
)

/**
 * `brawl_meta.json` 的根对象（Schema v5）。
 */
@Immutable
data class BrawlMeta(
    val schemaVersion: Int,
    val updatedAt: String,
    val seasonStart: String,
    val totalBattles: Long,
    val minTier: Int,
    /** [minTier] 对应的段位名（数据里是 `传奇 I` 这类中文标签），缺失时为空串。 */
    val minTierLabel: String = "",
    val params: MetaParams,
    val brawlers: List<BrawlerRef>,
    val maps: List<MapEntry>,
    val modes: List<ModeEntry>,
    val globalMatchups: List<MatchupTuple>,
    val roles: List<RoleDef>,
)

/**
 * `maps.json` 的一条：地图名 + 所属模式 + 三语名。
 */
@Immutable
data class MapConfig(
    val name: String,
    val mode: String,
    val totalGames: Long,
    val names: LocalizedNames,
)

/**
 * `modes.json` 的一条：模式 key + 三语名与简称。
 */
@Immutable
data class ModeConfig(
    val key: String,
    val totalGames: Long,
    val names: LocalizedNames,
    val shortNames: LocalizedNames,
)
