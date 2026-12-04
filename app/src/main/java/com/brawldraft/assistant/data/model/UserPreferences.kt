package com.brawldraft.assistant.data.model

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.brawldraft.assistant.R
import com.materialkolor.dynamiccolor.ColorSpec

/**
 * 主题模式：跟随系统 / 浅色 / 深色 / 纯黑 AMOLED。
 */
enum class ThemeMode(@param:StringRes val labelRes: Int) {
    System(R.string.theme_mode_system),
    Light(R.string.theme_mode_light),
    Dark(R.string.theme_mode_dark),
    PureBlack(R.string.theme_mode_pure_black),
}

/**
 * 色彩风格，映射到 MaterialKolor 的 [com.materialkolor.PaletteStyle]。
 */
enum class PaletteStyle(@param:StringRes val labelRes: Int) {
    TonalSpot(R.string.palette_tonal_spot),
    Neutral(R.string.palette_neutral),
    Vibrant(R.string.palette_vibrant),
    Expressive(R.string.palette_expressive),
    Rainbow(R.string.palette_rainbow),
    FruitSalad(R.string.palette_fruit_salad),
    Monochrome(R.string.palette_monochrome),
    Fidelity(R.string.palette_fidelity),
    Content(R.string.palette_content),
}

/**
 * 内置种子色预设。[argb] 为 0xAARRGGBB 形式的颜色值。
 */
enum class SeedColor(
    @param:StringRes val labelRes: Int,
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
 * 一张可选色卡。[seedColor] 为 0xAARRGGBB 主种子色，
 * [secondary] / [tertiary] 为可选的覆盖色，留空时由 MaterialKolor 从种子色推导。
 * [preferredStyle] 是该色卡自带的外观风格：色卡预览只按它渲染，不读全局「色彩风格」，
 * 因此任意一张的选中都不会改变其他色卡的观感。留空时预览固定按 TonalSpot 渲染。
 */
@Immutable
data class ThemePalette(
    val id: String,
    @param:StringRes val labelRes: Int,
    val seedColor: Long,
    val secondary: Long? = null,
    val tertiary: Long? = null,
    val preferredStyle: PaletteStyle? = null,
)

/** 内置精选色卡：沿用旧版种子色，保证历史 DataStore / 备份里的 ID 能原样恢复。
 *  不带 preferredStyle：点击时保持用户当前的「色彩风格」，预览固定按 TonalSpot 渲染。 */
val BUILT_IN_PALETTES: List<ThemePalette> = SeedColor.entries.map { seed ->
    ThemePalette(id = seed.name, labelRes = seed.labelRes, seedColor = seed.argb)
}

/**
 * 收藏色卡的独立扩展位，顺序即横向列表顺序。
 *
 * 追加一组收藏色只需在这里加一行 [ThemePalette]：填好名称、主种子色与推荐风格，
 * 需要固定辅助色时再补 [secondary] / [tertiary] 的 Hex 值。
 */
val CUSTOM_FAVORITE_PALETTES: List<ThemePalette> = listOf(
    ThemePalette(
        id = "paper",
        labelRes = R.string.palette_favorite_paper,
        seedColor = 0xFFF2F0EBL,
        preferredStyle = PaletteStyle.Neutral,
    ),
    ThemePalette(
        id = "glass",
        labelRes = R.string.palette_favorite_glass,
        seedColor = 0xFFCDD8D6L,
        preferredStyle = PaletteStyle.Neutral,
    ),
    ThemePalette(
        id = "stone",
        labelRes = R.string.palette_favorite_stone,
        seedColor = 0xFF9A958AL,
        preferredStyle = PaletteStyle.Neutral,
    ),
    ThemePalette(
        id = "graphite",
        labelRes = R.string.palette_favorite_graphite,
        seedColor = 0xFF1F1E1CL,
        preferredStyle = PaletteStyle.Monochrome,
    ),
    ThemePalette(
        id = "carbon",
        labelRes = R.string.palette_favorite_carbon,
        seedColor = 0xFF121314L,
        preferredStyle = PaletteStyle.Monochrome,
    ),
    ThemePalette(
        id = "sodium",
        labelRes = R.string.palette_favorite_sodium,
        seedColor = 0xFFF28C28L,
        preferredStyle = PaletteStyle.Fidelity,
    ),
    ThemePalette(
        id = "lichen",
        labelRes = R.string.palette_favorite_lichen,
        seedColor = 0xFF7B968DL,
        preferredStyle = PaletteStyle.TonalSpot,
    ),
    ThemePalette(
        id = "patina",
        labelRes = R.string.palette_favorite_patina,
        seedColor = 0xFF345E50L,
        preferredStyle = PaletteStyle.Fidelity,
    ),
    ThemePalette(
        id = "moss",
        labelRes = R.string.palette_favorite_moss,
        seedColor = 0xFF2A423BL,
        preferredStyle = PaletteStyle.TonalSpot,
    ),
    ThemePalette(
        id = "indigo",
        labelRes = R.string.palette_favorite_indigo,
        seedColor = 0xFF3A4FD1L,
        preferredStyle = PaletteStyle.Fidelity,
    ),
    ThemePalette(
        id = "sky",
        labelRes = R.string.palette_favorite_sky,
        seedColor = 0xFF4C93C9L,
        preferredStyle = PaletteStyle.TonalSpot,
    ),
    ThemePalette(
        id = "coral",
        labelRes = R.string.palette_favorite_coral,
        seedColor = 0xFFE2664BL,
        preferredStyle = PaletteStyle.Fidelity,
    ),
    ThemePalette(
        id = "amber",
        labelRes = R.string.palette_favorite_amber,
        seedColor = 0xFFE0A23AL,
        preferredStyle = PaletteStyle.Fidelity,
    ),
    ThemePalette(
        id = "crimson",
        labelRes = R.string.palette_favorite_crimson,
        seedColor = 0xFFC23B3BL,
        preferredStyle = PaletteStyle.Fidelity,
    ),
)

/** 全部可选色卡：内置在前，收藏在后。 */
val ALL_PALETTES: List<ThemePalette> = BUILT_IN_PALETTES + CUSTOM_FAVORITE_PALETTES

/** 持久化 ID → 色卡；未知 ID（旧数据或手工改过的备份）回落到默认色卡。 */
fun paletteById(id: String): ThemePalette =
    ALL_PALETTES.firstOrNull { it.id == id } ?: BUILT_IN_PALETTES.first()

/**
 * 应用内语言。[languageTag] 为 null 表示跟随系统。
 */
enum class AppLanguage(
    @param:StringRes val labelRes: Int,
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
enum class HistoryDisplayMode(@param:StringRes val labelRes: Int) {
    Precise(R.string.history_mode_precise),
    Approximate(R.string.history_mode_approximate),
}

/**
 * 本地设置快照。
 */
@Immutable
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    val paletteStyle: PaletteStyle = PaletteStyle.TonalSpot,
    /** 当前色卡 ID；设置自定义壁纸后它仍然保留，作为移除壁纸后的回落色卡。 */
    val paletteId: String = SeedColor.KleinBlue.name,
    /** 用户自定义壁纸在应用内部文件的路径；null 表示未设置。 */
    val wallpaperPath: String? = null,
    /** 是否用壁纸图片提取的颜色当主题种子色；false 时主题只用 [paletteId] 的种子色。 */
    val wallpaperTint: Boolean = false,
    /** 底部导航栏与设置项胶囊底板的透明度，1f 为完全不透明。 */
    val surfaceOpacity: Float = 1f,
    val colorSpec: ColorSpec.SpecVersion = ColorSpec.SpecVersion.SPEC_2021,
    val language: AppLanguage = AppLanguage.System,
    val historyDisplayMode: HistoryDisplayMode = HistoryDisplayMode.Precise,
    /**
     * 个人屏蔽的英雄 ID 集合。
     *
     * 只影响展示层：推荐候选与英雄池都会跳过这些英雄，算分引擎、Ban 顺位与
     * 已保存的战绩一律不受影响。空集 = 与未引入该功能时完全一致。
     */
    val blockedBrawlerIds: Set<Int> = emptySet(),
    val reviewSfxByTier: Map<GradeTier, SfxPreset> = defaultSfxByTier(),
    val reviewSfxVolume: Float = 0.8f,
    /** 复盘逐个揭晓评级的间隔（秒），0.2~2.0，0.1 步进；音效与流光跟着同一拍 */
    val revealInterval: Float = 0.8f,
    /** 复盘浮层里的静音开关（只影响揭晓音效，不动物理音量） */
    val reviewSfxMuted: Boolean = false,
    /** 每个评级各自导入的自定义音频本地文件 Uri，互不覆盖。 */
    val reviewSfxCustomUris: Map<GradeTier, String> = emptyMap(),
    /** 用户点过「忽略此版本」的版本号；同版本不再自动弹窗 */
    val ignoredUpdateVersions: Set<String> = emptySet(),
) {
    /** 当前色卡对象；持久化的是 ID，渲染时按需解析。 */
    val palette: ThemePalette get() = paletteById(paletteId)
}
