package com.brawldraft.assistant.data.model

import androidx.annotation.StringRes
import com.brawldraft.assistant.R

/**
 * 一局对局的胜负状态。
 */
enum class MatchResult(@param:StringRes val labelRes: Int) {
    Pending(R.string.history_result_pending),
    Win(R.string.history_result_win),
    Loss(R.string.history_result_loss),
}

/**
 * 单个英雄的赛后战绩。
 *
 * 六个数值**全部可空**：`null` = 没填，`0` = 真的是 0。
 * 用 0 兜底会把「没记录」当成「零输出」，复盘引擎会直接给出错误评级。
 */
data class PlayerStat(
    val brawlerId: Int,
    val kills: Int? = null,
    val deaths: Int? = null,
    /** 造成伤害（原始整数） */
    val damage: Int? = null,
    /** 治疗量（原始整数） */
    val healing: Int? = null,
    /** 承受伤害（原始整数） */
    val damageTaken: Int? = null,
    /** 模式专属指标原值（进球 / 秒 / 星 / 金库伤害 / 颗）；淘汰赛恒为 null */
    val objectiveValue: Int? = null,
    /** 是否标记为「我」（仅我方，全局最多 1 人） */
    val isSelf: Boolean = false,
    /** 是否标记为「最佳玩家」（跨双方合计最多 1 人） */
    val isStarPlayer: Boolean = false,
) {
    /** 六项里只要有一项有值就参与评级。 */
    val hasAnyStat: Boolean
        get() = kills != null || deaths != null || damage != null ||
            healing != null || damageTaken != null || objectiveValue != null

    companion object {
        /** 该英雄的空战绩行（未录入）。 */
        fun empty(brawlerId: Int): PlayerStat = PlayerStat(brawlerId = brawlerId)
    }
}

/**
 * 一条已完成的 BP 战绩。
 *
 * [id] 直接复用 `DraftSession.sessionId`，同一局重复完成不会写出第二条记录。
 *
 * 字段口径与旧工程 `matchHistoryStore.ts` 对齐，并保留两段迁移期兼容：
 * - [allyPickOrders] / [enemyPickOrders] 缺失时按 [allyFirst] 现算，老记录不会因此丢阵容；
 * - [pickScores] / [gradeScore] 是本工程特有的「草稿动态分」快照，与赛后复盘评级是两套体系。
 */
data class MatchRecord(
    val id: String,
    val timestamp: Long,
    /** 最后一次编辑时间；新记录等于 [timestamp] */
    val updatedAt: Long = timestamp,
    /** 地图规范名（数据里的英文地图名），渲染时按当前语言实时翻译 */
    val mapName: String,
    /** 模式 key（如 brawlBall） */
    val mode: String,
    /** 我方是否先手 */
    val allyFirst: Boolean,
    /** 本局被 Ban 的英雄 id（不含「空 Ban」占位） */
    val bans: List<Int> = emptyList(),
    val allyPicks: List<Int>,
    val enemyPicks: List<Int>,
    /** 与 [allyPicks] 一一对应的全局顺位（1-6） */
    val allyPickOrders: List<Int> = emptyList(),
    /** 与 [enemyPicks] 一一对应的全局顺位（1-6） */
    val enemyPickOrders: List<Int> = emptyList(),
    val result: MatchResult = MatchResult.Pending,
    /** 小分；待补录时为 null */
    val score: MatchScore? = null,
    /** 与 [allyPicks] 一一对应，长度不足按空战绩补齐 */
    val allyStats: List<PlayerStat> = emptyList(),
    /** 与 [enemyPicks] 一一对应，旧记录可能为空 */
    val enemyStats: List<PlayerStat> = emptyList(),
    /** 落子当时的动态推荐分，用于整局草稿评级 */
    val pickScores: List<Double> = emptyList(),
    /** 整局草稿评级分（0-100） */
    val gradeScore: Double = 0.0,
) {
    /** 某一边某个位置的全局顺位；没有记录时退回队内序号。 */
    fun pickOrderOf(ally: Boolean, index: Int): Int {
        val orders = if (ally) allyPickOrders else enemyPickOrders
        return orders.getOrNull(index) ?: (index + 1)
    }

    /** 我方 / 敌方的战绩行，长度与选人一一对齐（缺的补空行）。 */
    fun statsOf(ally: Boolean): List<PlayerStat> {
        val picks = if (ally) allyPicks else enemyPicks
        val stats = if (ally) allyStats else enemyStats
        return picks.mapIndexed { index, id -> stats.getOrNull(index) ?: PlayerStat.empty(id) }
    }

    /** 是否已录入任何战绩（决定能否复盘出评级）。 */
    val hasAnyStat: Boolean
        get() = allyStats.any { it.hasAnyStat } || enemyStats.any { it.hasAnyStat }

    /** 可以复盘：已完赛且有小分。 */
    val isReviewable: Boolean
        get() = (result == MatchResult.Win || result == MatchResult.Loss) && score != null
}
