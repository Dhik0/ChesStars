package com.brawldraft.assistant.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.brawldraft.assistant.data.model.PaletteStyle
import com.brawldraft.assistant.data.model.SeedColor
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

/**
 * ChesStars 主题入口。
 *
 * 配色由 MaterialKolor 基于 HCT 色彩空间从 [seedColor] 推导，
 * [paletteStyle] 决定色板风格，[themeMode] 决定明暗与是否启用纯黑。
 */
@Composable
fun ChesStarsTheme(
    themeMode: ThemeMode = ThemeMode.System,
    paletteStyle: PaletteStyle = PaletteStyle.TonalSpot,
    seedColor: SeedColor = SeedColor.KleinBlue,
    content: @Composable () -> Unit,
) {
    DynamicMaterialTheme(
        seedColor = Color(seedColor.argb),
        isDark = themeMode.resolveIsDark(isSystemInDarkTheme()),
        isAmoled = themeMode.isAmoled,
        style = paletteStyle.toKolorStyle(),
        typography = Typography,
        animate = true,
        content = content,
    )
}

internal fun PaletteStyle.toKolorStyle(): KolorPaletteStyle = when (this) {
    PaletteStyle.TonalSpot -> KolorPaletteStyle.TonalSpot
    PaletteStyle.Expressive -> KolorPaletteStyle.Expressive
    PaletteStyle.Neutral -> KolorPaletteStyle.Neutral
    PaletteStyle.Vibrant -> KolorPaletteStyle.Vibrant
}
