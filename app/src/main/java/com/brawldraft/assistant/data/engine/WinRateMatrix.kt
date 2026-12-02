package com.brawldraft.assistant.data.engine

import androidx.compose.runtime.Immutable
import com.brawldraft.assistant.data.model.BrawlMeta
import com.brawldraft.assistant.data.model.MatchupTuple

/**
 * 一条对位查表命中的来源：地图专属 / 模式 / 全局兜底。
 */
enum class MatchupSource {
    MAP,
    MODE,
    GLOBAL,
}

/**
 * 查表单元格：[deltaPp] 单位为百分点（+ 表示 minId 占优），[nEff] 为有效样本量。
 */
@Immutable
data class MatchupCell(
    val deltaPp: Double,
    val nEff: Double,
)

/**
 * 一次查表结果。
 */
@Immutable
data class MatchupHit(
    val deltaPp: Double,
    val nEff: Double,
    val source: MatchupSource,
)

/**
 * 无序对位查表，键为 `(minId shl 32) or maxId`。
 */
typealias MatchupTable = Map<Long, MatchupCell>

/**
 * v5 对称胜率矩阵。
 *
 * 查询顺序严格固定为 **地图 `matchup_table` → 模式 `matchup_table` → `global_matchups`**，
 * 命中即停。表里存的方向永远是 `minId → maxId`，所以：
 *
 * - `idA <= idB` 时直接取，`deltaPp` 就是 A 对 B 的值；
 * - `idA >  idB` 时取同一条记录并把 `deltaPp` 取负。
 *
 * 因此 `lookup(A, B).deltaPp == -lookup(B, A).deltaPp` 恒成立。
 *
 * **命中即有效**：`deltaPp == 0.0`（五五开）也返回记录，调用方不得用真假值判空；
 * 只有三层都没命中才返回 null。
 */
@Immutable
class WinRateMatrix private constructor(
    private val mapTables: Map<String, MatchupTable>,
    private val modeTables: Map<String, MatchupTable>,
    private val globalTable: MatchupTable,
) {

    /**
     * 查 [idA] 对 [idB] 的对位残差。同一 id 或三层都未命中时返回 null。
     */
    fun lookup(mapName: String, mode: String, idA: Int, idB: Int): MatchupHit? {
        if (idA == idB) return null
        val key = keyOf(idA, idB)
        val sign = if (idA > idB) -1.0 else 1.0

        mapTables[mapName]?.get(key)?.let {
            return MatchupHit(deltaPp = sign * it.deltaPp, nEff = it.nEff, source = MatchupSource.MAP)
        }
        modeTables[mode]?.get(key)?.let {
            return MatchupHit(deltaPp = sign * it.deltaPp, nEff = it.nEff, source = MatchupSource.MODE)
        }
        globalTable[key]?.let {
            return MatchupHit(deltaPp = sign * it.deltaPp, nEff = it.nEff, source = MatchupSource.GLOBAL)
        }
        return null
    }

    /** 这份数据里是否存在任何 v5 查表。 */
    val hasTables: Boolean
        get() = globalTable.isNotEmpty() ||
            mapTables.values.any { it.isNotEmpty() } ||
            modeTables.values.any { it.isNotEmpty() }

    companion object {
        /** 一对英雄的规范键：小的 id 在前，保证 (A,B) 与 (B,A) 落到同一个键。 */
        fun keyOf(a: Int, b: Int): Long {
            val lo = minOf(a, b).toLong()
            val hi = maxOf(a, b).toLong()
            return (lo shl 32) or hi
        }

        /** 把 `[min_id, max_id, delta_pp, n_eff][]` 折成查表，重复键后者覆盖前者。 */
        fun index(rows: List<MatchupTuple>): MatchupTable {
            if (rows.isEmpty()) return emptyMap()
            val table = HashMap<Long, MatchupCell>(rows.size * 2)
            for (row in rows) {
                table[keyOf(row.minId, row.maxId)] = MatchupCell(row.deltaPp, row.nEff)
            }
            return table
        }

        fun from(meta: BrawlMeta): WinRateMatrix = WinRateMatrix(
            mapTables = meta.maps.associate { it.mapName to index(it.matchupTable) },
            modeTables = meta.modes.associate { it.mode to index(it.matchupTable) },
            globalTable = index(meta.globalMatchups),
        )
    }
}
