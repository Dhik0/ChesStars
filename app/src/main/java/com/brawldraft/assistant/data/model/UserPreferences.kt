package com.brawldraft.assistant.data.model

import androidx.annotation.StringRes
import com.brawldraft.assistant.R

/**
 * 主题模式：跟随系统 / 浅色 / 深色 / 纯黑 AMOLED。
 */
enum class ThemeMode(@StringRes val labelRes: Int) {
    System(R.string.theme_mode_system),
    Light(R.string.theme_mode_light),
    Dark(R.string.theme_mode_dark),
    PureBlack(R.string.theme_mode_pure_black),
}

/**
 * 色彩风格，映射到 MaterialKolor 的 [com.materialkolor.PaletteStyle]。
 */
enum class PaletteStyle(@StringRes val labelRes: Int) {
    TonalSpot(R.string.palette_tonal_spot),
    Expressive(R.string.palette_expressive),
    Neutral(R.string.palette_neutral),
    Vibrant(R.string.palette_vibrant),
}

/**
 * 内置种子色预设。[argb] 为 0xAARRGGBB 形式的颜色值。
 */
enum class SeedColor(
    @StringRes val labelRes: Int,
    val argb: Long,
) {
    KleinBlue(R.string.seed_klein_blue, 0xFF002FA7L),
    Indigo(R.string.seed_indigo, 0xFF3F51B5L),
    Coral(R.string.seed_coral, 0xFFFF7F6AL),
    Mint(R.string.seed_mint, 0xFF00C48CL),
    Amber(R.string.seed_amber, 0xFFFFA000L),
    Violet(R.string.seed_violet, 0xFF8B5CF6L),
    Teal(R.string.seed_teal, 0xFF00897BL),
    Rose(R.string.seed_rose, 0xFFE0416EL),
}

/**
 * 应用内语言。[languageTag] 为 null 表示跟随系统。
 */
enum class AppLanguage(
    @StringRes val labelRes: Int,
    val languageTag: String?,
) {
    System(R.string.language_system, null),
    SimplifiedChinese(R.string.language_zh_cn, "zh-CN"),
    TraditionalChinese(R.string.language_zh_tw, "zh-TW"),
    English(R.string.language_en, "en"),
}

/**
 * 战绩数值的展示精度。
 */
enum class HistoryDisplayMode(@StringRes val labelRes: Int) {
    Precise(R.string.history_mode_precise),
    Approximate(R.string.history_mode_approximate),
}

/**
 * 本地设置快照。
 */
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    val paletteStyle: PaletteStyle = PaletteStyle.TonalSpot,
    val seedColor: SeedColor = SeedColor.KleinBlue,
    val language: AppLanguage = AppLanguage.System,
    val historyDisplayMode: HistoryDisplayMode = HistoryDisplayMode.Precise,
    val reviewSfxByTier: Map<GradeTier, SfxPreset> = defaultSfxByTier(),
    val reviewSfxVolume: Float = 0.8f,
    /** 复盘逐个揭晓评级的间隔（秒），0.2~2.0，0.1 步进；音效与流光跟着同一拍 */
    val revealInterval: Float = 0.8f,
    /** 复盘浮层里的静音开关（只影响揭晓音效，不动物理音量） */
    val reviewSfxMuted: Boolean = false,
    /** 每个评级各自导入的自定义音频 Uri，互不覆盖。 */
    val reviewSfxCustomUris: Map<GradeTier, String> = emptyMap(),
    val hapticsEnabled: Boolean = true,
    val animationsEnabled: Boolean = true,
    /** 用户点过「忽略此版本」的版本号；同版本不再自动弹窗 */
    val ignoredUpdateVersions: Set<String> = emptySet(),
)
