package com.brawldraft.assistant.data.model

import androidx.annotation.StringRes
import com.brawldraft.assistant.R
import kotlin.math.roundToInt

/**
 * 评级档位，符号与顺序对齐旧工程 `GRADE_SYMBOL` / `GRADE_ORDER`（9 档，国象记谱）。
 *
 * 其中两档**只可能由赛后复盘产出**，因为它们依赖对局上下文而不是分数：
 * - `📖` 谱着：赢局里按剧本走完（中上稳健区间，既没 carry 也没失误）；
 * - `×` 错失良机：机制拖后腿导致输局，且面板本身还行。
 *
 * 草稿评级（只看单手动态分）没有胜负与机制信息，所以 [of] 会跳过这两档。
 */
enum class GradeTier(
    val symbol: String,
    val minScore: Int,
    @param:StringRes val labelRes: Int,
    /** true = 需要胜负 / 机制 / 面板上下文才能判定，纯分数映射不会产出 */
    val contextOnly: Boolean = false,
) {
    Brilliant("!!", 92, R.string.grade_brilliant),
    Great("!", 80, R.string.grade_great),
    Best("★", 78, R.string.grade_best),
    Good("✓", 58, R.string.grade_good),
    Book("📖", 55, R.string.grade_book, contextOnly = true),
    Inaccuracy("?!", 44, R.string.grade_inaccuracy),
    Mistake("?", 31, R.string.grade_mistake),
    Miss("×", 0, R.string.grade_miss, contextOnly = true),
    Blunder("??", 0, R.string.grade_blunder),
    ;

    companion object {
        /** 由高到低的档位顺序（统计、排序、图例共用）。 */
        val ORDER: List<GradeTier> = entries.toList()

        /**
         * 分数 → 档位（草稿评级用）。
         *
         * 跳过两档情境评级：它们没有独立的分数区间，硬塞进纯分数映射只会让
         * 「选了 62 分的英雄」莫名显示成「谱着」。
         */
        fun of(score: Double): GradeTier =
            entries.first { !it.contextOnly && score >= it.minScore }
    }
}

/**
 * 一次草稿的评级结果：0~100 的分数 + 对应档位。
 */
data class DraftGrade(
    val score: Double,
    val tier: GradeTier,
) {
    val scoreInt: Int get() = score.roundToInt()

    companion object {
        fun fromScore(score: Double): DraftGrade {
            val clamped = score.coerceIn(0.0, 100.0)
            return DraftGrade(score = clamped, tier = GradeTier.of(clamped))
        }

        /** 整局评级：取各手评分的均值。 */
        fun average(scores: List<Double>): DraftGrade? =
            if (scores.isEmpty()) null else fromScore(scores.average())
    }
}
