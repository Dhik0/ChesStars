package com.brawldraft.assistant.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import com.brawldraft.assistant.data.model.AppSettings
import com.brawldraft.assistant.data.model.PaletteStyle
import com.brawldraft.assistant.data.model.ThemeMode
import com.materialkolor.DynamicMaterialTheme
import com.materialkolor.PaletteStyle as KolorPaletteStyle

/**
 * 把主题模式解析为「当前是否为暗色」，[ThemeMode.System] 跟随系统。
 */
fun ThemeMode.resolveIsDark(systemInDark: Boolean): Boolean = when (this) {
    ThemeMode.System -> systemInDark
    ThemeMode.Light -> false
    ThemeMode.Dark, ThemeMode.PureBlack -> true
}

/**
 * 纯黑 AMOLED 模式：暗色 + 纯黑背景。
 */
val ThemeMode.isAmoled: Boolean
    get() = this == ThemeMode.PureBlack

/** 底部导航栏与设置项胶囊底板的透明度，1f 表示不透明。 */
val LocalSurfaceOpacity = compositionLocalOf { 1f }

/** 当前是否启用了用户自定义壁纸，页面底色据此决定是否透出壁纸。 */
val LocalWallpaperActive = compositionLocalOf { false }

/**
 * ChesStars 主题入口。
 *
 * 壁纸只负责背景：主题种子色默认取当前色卡的 `seedColor`，只有用户显式打开
 * 「跟随壁纸取色」时，才用 [wallpaperSeedColor]（从图片提取的颜色）顶替种子色。
 * 风格、色彩标准与纯黑选项在两种情况下都生效。
 */
@Composable
fun ChesStarsTheme(
    settings: AppSettings,
    wallpaperSeedColor: Color? = null,
    content: @Composable () -> Unit,
) {
    val isDark = settings.themeMode.resolveIsDark(isSystemInDarkTheme())
    val palette = settings.palette
    val useWallpaperSeed = settings.wallpaperTint && wallpaperSeedColor != null
    val seedColor = if (useWallpaperSeed) {
        wallpaperSeedColor ?: Color(palette.seedColor)
    } else {
        Color(palette.seedColor)
    }
    val usePaletteColors = !useWallpaperSeed

    CompositionLocalProvider(
        LocalSurfaceOpacity provides settings.surfaceOpacity.coerceIn(0f, 1f),
        LocalWallpaperActive provides (settings.wallpaperPath != null),
    ) {
        DynamicMaterialTheme(
            seedColor = seedColor,
            isDark = isDark,
            isAmoled = settings.themeMode.isAmoled,
            secondary = if (usePaletteColors) palette.secondary?.let(::Color) else null,
            tertiary = if (usePaletteColors) palette.tertiary?.let(::Color) else null,
            style = settings.paletteStyle.toKolorStyle(),
            specVersion = settings.colorSpec,
            typography = Typography,
            animate = true,
            content = content,
        )
    }
}

internal fun PaletteStyle.toKolorStyle(): KolorPaletteStyle = when (this) {
    PaletteStyle.TonalSpot -> KolorPaletteStyle.TonalSpot
    PaletteStyle.Neutral -> KolorPaletteStyle.Neutral
    PaletteStyle.Vibrant -> KolorPaletteStyle.Vibrant
    PaletteStyle.Expressive -> KolorPaletteStyle.Expressive
    PaletteStyle.Rainbow -> KolorPaletteStyle.Rainbow
    PaletteStyle.FruitSalad -> KolorPaletteStyle.FruitSalad
    PaletteStyle.Monochrome -> KolorPaletteStyle.Monochrome
    PaletteStyle.Fidelity -> KolorPaletteStyle.Fidelity
    PaletteStyle.Content -> KolorPaletteStyle.Content
}
