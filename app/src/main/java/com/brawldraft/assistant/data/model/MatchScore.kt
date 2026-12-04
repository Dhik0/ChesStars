package com.brawldraft.assistant.data.model

import androidx.annotation.StringRes
import com.brawldraft.assistant.R

/**
 * 一局的比分。四档固定组合，胜负由小分直接推导，避免出现「胜 0:2」这种脏数据。
 */
enum class MatchScore(
    val ally: Int,
    val enemy: Int,
) {
    Win2_0(2, 0),
    Win2_1(2, 1),
    Loss1_2(1, 2),
    Loss0_2(0, 2),
    ;

    /** 小分文本，如 `2:1`。 */
    val label: String get() = "$ally:$enemy"

    val isWin: Boolean get() = ally > enemy

    /** 由比分推导的胜负，永远自洽。 */
    val result: MatchResult get() = if (isWin) MatchResult.Win else MatchResult.Loss

    /**
     * 实际打了多少小局：2:0 / 0:2 是两局，2:1 / 1:2 是三局。
     * 场均归一化按这个数除，否则 2:0 的人会被按 3 局摊薄。
     */
    val games: Int get() = if (ally + enemy == 2) 2 else 3

    /** 敌方视角的镜像比分（2:0 ↔ 0:2，2:1 ↔ 1:2）。 */
    val flipped: MatchScore get() = when (this) {
        Win2_0 -> Loss0_2
        Win2_1 -> Loss1_2
        Loss1_2 -> Win2_1
        Loss0_2 -> Win2_0
    }

    companion object {
        val WIN: List<MatchScore> = listOf(Win2_0, Win2_1)
        val LOSS: List<MatchScore> = listOf(Loss1_2, Loss0_2)

        /** 录入区按这个顺序渲染 4 枚胶囊：胜 2:0 / 胜 2:1 / 负 1:2 / 负 0:2。 */
        val OPTIONS: List<MatchScore> = WIN + LOSS

        /** 解析存储里的 `2:0` 文本；认不出返回 null。 */
        fun ofLabel(raw: String?): MatchScore? {
            val text = raw?.trim().orEmpty()
            if (text.isEmpty()) return null
            return entries.firstOrNull { it.label == text }
        }
    }
}

/**
 * 模式专属指标（结算面板第 5 项）。淘汰赛没有这一项，所以允许为 null。
 */
enum class ObjectiveKind(
    @param:StringRes val labelRes: Int,
) {
    Goals(R.string.objective_goals),
    ZoneSeconds(R.string.objective_zone_seconds),
    Stars(R.string.objective_stars),
    SafeDamage(R.string.objective_safe_damage),
    Gems(R.string.objective_gems),
    ;

    /** 金库伤害是唯一按「万」录入的模式指标，其余是进球 / 秒数 / 星星 / 颗数的整数。 */
    val isWan: Boolean get() = this == SafeDamage

    companion object {
        /** 该模式的专属指标类型；淘汰赛与未知模式返回 null（只有 4 项基础指标）。 */
        fun of(mode: String): ObjectiveKind? = when (mode) {
            "brawlBall" -> Goals
            "hotZone" -> ZoneSeconds
            "bounty" -> Stars
            "heist" -> SafeDamage
            "gemGrab" -> Gems
            else -> null
        }
    }
}
