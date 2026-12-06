package com.brawldraft.assistant.data.engine

import androidx.compose.runtime.Immutable
import com.brawldraft.assistant.data.model.Rarity

/**
 * 英雄池分区：顶部「高优先推荐」+ 下方按官方稀有度分栏的全英雄池。
 *
 * 两块**各自独立、互不去重**：顶部推荐只是同一批英雄的高亮视图，
 * 下方全池必须完整——用户可能按稀有度或习惯位置找英雄，
 * 少了 Top N 会变成「这个英雄怎么找不到了」。
 *
 * 抽成纯函数是为了能被单测覆盖——分区顺序、总数、漏人一旦错位，
 * 界面上表现就是「某个英雄凭空消失」，很难肉眼发现。
 */

/** 顶部高优先推荐区取前多少名（5 列 × 2 行 + 2）。 */
const val TOP_PICK_COUNT = 20

/** 一个稀有度分区。 */
@Immutable
data class PoolSection(
    val rarity: Rarity,
    val items: List<Candidate>,
)

/** 建池结果。 */
@Immutable
data class BrawlerPool(
    /** 推荐分前 N 名（顶部推荐区，是下方全池的高亮子集） */
    val top: List<Candidate>,
    /** 全英雄池，按稀有度从低到高；**包含** top 里的英雄 */
    val sections: List<PoolSection>,
)

/**
 * 把候选列表切成「Top 推荐 + 稀有度分区」。
 *
 * 约定：入参必须是已按推荐分降序排好的列表（`recommend()` 的输出），
 * 这样 top 是真正的前 N 名，且各分区内部也保持推荐分顺序。
 */
fun buildBrawlerPool(
    candidates: List<Candidate>,
    topCount: Int = TOP_PICK_COUNT,
): BrawlerPool {
    val take = topCount.coerceIn(0, candidates.size)
    val top = candidates.subList(0, take).toList()

    val buckets = LinkedHashMap<Rarity, MutableList<Candidate>>()
    for (candidate in candidates) {
        val key = Rarity.sectionOf(candidate.id)
        buckets.getOrPut(key) { ArrayList() } += candidate
    }

    val sections = ArrayList<PoolSection>(buckets.size)
    for (rarity in Rarity.ORDER) {
        // 初始档已并进稀有档，跳过避免重复
        if (rarity == Rarity.Common) continue
        val items = buckets[rarity] ?: continue
        if (items.isEmpty()) continue
        sections += PoolSection(rarity = rarity, items = items)
    }

    return BrawlerPool(top = top, sections = sections)
}

/** 推荐分排名表：id → 名次（1 起），给卡片角标用。 */
fun rankMap(candidates: List<Candidate>): Map<Int, Int> {
    val map = HashMap<Int, Int>(candidates.size * 2)
    candidates.forEachIndexed { index, candidate -> map[candidate.id] = index + 1 }
    return map
}
