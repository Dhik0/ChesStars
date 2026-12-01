package com.brawldraft.assistant.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.brawldraft.assistant.data.model.BrawlerClass
import com.brawldraft.assistant.data.model.GradeTier
import com.brawldraft.assistant.data.model.Rarity

/**
 * 业务语义色：不随主题种子色变化，也不允许散落到业务代码里。
 *
 * 这些颜色描述的是「游戏内的固定含义」——模式、职业、稀有度、评级、克制方向，
 * 换成任何主题都必须是同一个色相，否则玩家无法靠颜色建立肌肉记忆。
 * 取值与旧工程 `brawlerProfile.ts` / `rarity.ts` / `index.css` 的 `.grade-*` 一致。
 */
object SemanticColors {

    /** 6 个模式的主题色（旧工程 `MODE_COLOR`）。 */
    private val modeColors = mapOf(
        "bounty" to Color(0xFFF59E0B),
        "brawlBall" to Color(0xFF22C55E),
        "knockout" to Color(0xFFA855F7),
        "hotZone" to Color(0xFFEF4444),
        "gemGrab" to Color(0xFF8B5CF6),
        "heist" to Color(0xFF06B6D4),
    )

    /** 模式在 UI 中的展示顺序（旧工程 `MODE_ORDER`）。 */
    val MODE_ORDER: List<String> = listOf(
        "bounty",
        "brawlBall",
        "knockout",
        "hotZone",
        "gemGrab",
        "heist",
    )

    fun mode(mode: String): Color = modeColors[mode] ?: Color(0xFF64748B)

    /** 职业主题色（旧工程 `CLASS_COLOR`）。 */
    fun brawlerClass(brawlerClass: BrawlerClass): Color = when (brawlerClass) {
        BrawlerClass.TANK -> Color(0xFFF97316)
        BrawlerClass.DAMAGE -> Color(0xFFEF4444)
        BrawlerClass.MARKSMAN -> Color(0xFF38BDF8)
        BrawlerClass.ARTILLERY -> Color(0xFFA855F7)
        BrawlerClass.ASSASSIN -> Color(0xFFEC4899)
        BrawlerClass.CONTROL -> Color(0xFF14B8A6)
        BrawlerClass.SUPPORT -> Color(0xFF22C55E)
    }

    /** 稀有度主题色（直接取枚举上的官方值）。 */
    fun rarity(rarity: Rarity): Color = Color(rarity.color)

    /** 克制方向：绿 = 优势，红 = 劣势，黄 = 均势（有数据），灰 = 无数据。 */
    val CounterGood = Color(0xFF22C55E)
    val CounterBad = Color(0xFFEF4444)
    val CounterEven = Color(0xFFFBBF24)
    val CounterNone = Color(0xFF4B5563)

    /** 综合分分档色：头部主力 / 常规主力 / 可用 / 冷门。 */
    val ScoreHead = Color(0xFF22C55E)
    val ScoreMain = Color(0xFF38BDF8)
    val ScoreUsable = Color(0xFF94A3B8)
    val ScoreCold = Color(0xFF64748B)

    /** 金标（全场最高项）。 */
    val Gold = Color(0xFFFCD34D)

    /**
     * Ban 位叉号色。
     *
     * 比阵营红（`TeamColors.Enemy`）更深一档：叉号压在灰阶头像上，需要靠明度差
     * 而不是饱和度来保证可读，浅色主题下也不会糊成一片粉。
     */
    val BanCross = Color(0xFFE53935)

    /**
     * 评级配色，对齐 Chess.com 的记谱习惯。
     *
     * 9 档全覆盖：`📖 谱着` 走棕，`× 错失良机` 走浅红——这两档只在赛后复盘出现，
     * 但颜色必须常驻，否则复盘浮层里会有一档没有色。
     */
    fun grade(tier: GradeTier): Color = when (tier) {
        GradeTier.Brilliant -> Color(0xFF22D3EE)
        GradeTier.Great -> Color(0xFF60A5FA)
        GradeTier.Best -> Color(0xFF4ADE80)
        GradeTier.Good -> Color(0xFF86EFAC)
        GradeTier.Book -> Color(0xFFD6A46A)
        GradeTier.Inaccuracy -> Color(0xFFFBBF24)
        GradeTier.Mistake -> Color(0xFFFB923C)
        GradeTier.Miss -> Color(0xFFF87171)
        GradeTier.Blunder -> Color(0xFFDC2626)
    }

    /**
     * 把「按深底挑的高饱和色」压到浅色主题上。
     *
     * 传奇黄 `#FFF11E`、赏金橙 `#F59E0B` 直接放到近白底上会亮到看不清，
     * 所以浅色主题统一向黑色混合 58%（保留色相，档位仍可区分）。
     */
    fun forSurface(color: Color, isDark: Boolean): Color =
        if (isDark) color else lerp(color, Color.Black, 0.42f)

    /** 综合分分档（v5 跨图统一标尺：≥65 头部 / 55~65 主力 / 40~55 可用 / <40 冷门）。 */
    fun scoreColor(score: Double, isDark: Boolean): Color = when {
        score >= 65 -> forSurface(ScoreHead, isDark)
        score >= 55 -> forSurface(ScoreMain, isDark)
        score >= 40 -> forSurface(ScoreUsable, isDark)
        else -> forSurface(ScoreCold, isDark)
    }
}
