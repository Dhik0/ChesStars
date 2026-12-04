package com.brawldraft.assistant.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.brawldraft.assistant.R
import com.brawldraft.assistant.data.model.ALL_PALETTES
import com.brawldraft.assistant.data.model.PaletteStyle
import com.brawldraft.assistant.data.model.ThemeMode
import com.brawldraft.assistant.data.model.ThemePalette
import com.brawldraft.assistant.ui.theme.resolveIsDark
import com.brawldraft.assistant.ui.theme.toKolorStyle
import com.materialkolor.dynamicColorScheme
import com.materialkolor.dynamiccolor.ColorSpec
import kotlin.math.roundToInt

/**
 * 主题设置二级页。
 *
 * 预览卡用当前生效的 MaterialTheme 配色绘制；色卡、模式、风格与透明度改动
 * 落盘后由 MainActivity 重建主题，预览卡随全局配色一起刷新。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeSettingsScreen(
    themeMode: ThemeMode,
    paletteId: String,
    hasWallpaper: Boolean,
    wallpaper: ImageBitmap?,
    wallpaperLoading: Boolean,
    wallpaperTint: Boolean,
    surfaceOpacity: Float,
    paletteStyle: PaletteStyle,
    colorSpec: ColorSpec.SpecVersion,
    onThemeModeChange: (ThemeMode) -> Unit,
    onPaletteChange: (String, PaletteStyle?) -> Unit,
    onWallpaperSelected: (Uri) -> Unit,
    onWallpaperTintChange: (Boolean) -> Unit,
    onDeleteWallpaper: () -> Unit,
    onSurfaceOpacityChange: (Float) -> Unit,
    onPaletteStyleChange: (PaletteStyle) -> Unit,
    onColorSpecChange: (ColorSpec.SpecVersion) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = themeMode.resolveIsDark(isSystemInDarkTheme())
    val segmentedMode = if (themeMode == ThemeMode.PureBlack) ThemeMode.Dark else themeMode
    val context = LocalContext.current
    var confirmDeleteWallpaper by rememberSaveable { mutableStateOf(false) }
    val wallpaperPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) onWallpaperSelected(uri)
    }

    SettingsPage(
        title = stringResource(R.string.settings_theme),
        onBack = onBack,
        modifier = modifier,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            // 这一页不是分栏，只是正文最大宽度：可用宽度超过 640dp 才封顶，
            // 与设备方向无关。小窗再窄也保持满宽，不靠 orientation 猜。
            val wide = maxWidth >= 640.dp
            Column(
                modifier = if (wide) {
                    Modifier.widthIn(max = 640.dp)
                } else {
                    Modifier.fillMaxWidth()
                },
            ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            MiniPreviewCard()
        }

        SettingsGroup(title = stringResource(R.string.seed_color_title)) {
            item {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        PaletteSwatch(
                            label = stringResource(R.string.theme_custom_wallpaper),
                            selected = hasWallpaper,
                            showName = hasWallpaper,
                            onClick = { wallpaperPicker.launch("image/*") },
                            onLongClick = if (hasWallpaper) {
                                { confirmDeleteWallpaper = true }
                            } else {
                                null
                            },
                        ) {
                            when {
                                // 换图后先转圈：预览只认 DataStore 里的新路径，不拿旧 bitmap 顶替
                                wallpaperLoading -> CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                )

                                wallpaper != null -> Image(
                                    bitmap = wallpaper,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(42.dp).clip(CircleShape),
                                )

                                else -> WallpaperPickerMark()
                            }
                        }
                    }
                    items(ALL_PALETTES, key = { it.id }) { palette ->
                        PaletteSwatch(
                            label = stringResource(palette.labelRes),
                            // 壁纸与色卡互相独立：壁纸生效时色卡仍标出当前选中项，点它不会退出壁纸
                            selected = paletteId == palette.id,
                            showName = paletteId == palette.id,
                            onClick = { onPaletteChange(palette.id, palette.preferredStyle) },
                        ) {
                            PaletteRing(
                                palette = palette,
                                spec = colorSpec,
                                isDark = isDark,
                            )
                        }
                    }
                }
            }
        }

        // 移除壁纸是独立动作，不藏在色卡点击里；确认弹窗仍走长按同一条路径
        if (hasWallpaper) {
            SettingsGroup {
                item {
                    ListItem(
                        leadingContent = {
                            Icon(Icons.Rounded.Colorize, contentDescription = null)
                        },
                        trailingContent = {
                            Switch(
                                checked = wallpaperTint,
                                onCheckedChange = onWallpaperTintChange,
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    ) {
                        Text(stringResource(R.string.theme_wallpaper_tint))
                    }
                }
                action(
                    icon = Icons.Rounded.Delete,
                    title = stringResource(R.string.theme_wallpaper_remove),
                    onClick = { confirmDeleteWallpaper = true },
                )
            }
        }

        SettingsGroup(title = stringResource(R.string.theme_mode_title)) {
            item {
                val segments = listOf(ThemeMode.System, ThemeMode.Light, ThemeMode.Dark)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    segments.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = segmentedMode == mode,
                            onClick = { onThemeModeChange(mode) },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = segments.size),
                            icon = {},
                            label = {
                                Text(
                                    text = stringResource(mode.labelRes),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
            }
            item {
                ListItem(
                    leadingContent = { Icon(Icons.Rounded.DarkMode, contentDescription = null) },
                    trailingContent = {
                        Switch(
                            checked = themeMode == ThemeMode.PureBlack,
                            onCheckedChange = { checked ->
                                onThemeModeChange(if (checked) ThemeMode.PureBlack else ThemeMode.Dark)
                            },
                            enabled = segmentedMode == ThemeMode.Dark,
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                ) {
                    Text(stringResource(R.string.theme_mode_pure_black))
                }
            }
        }

        SettingsGroup {
            slider(
                icon = Icons.Rounded.Opacity,
                title = stringResource(R.string.theme_surface_opacity),
                value = surfaceOpacity,
                valueRange = 0f..1f,
                steps = 9,
                formatValue = {
                    context.getString(R.string.theme_opacity_value, (it * 100).roundToInt())
                },
                onValueChangeFinished = onSurfaceOpacityChange,
            )
        }

        SettingsGroup {
            item {
                OptionMenuRow(
                    options = PaletteStyle.entries,
                    selected = paletteStyle,
                    labelOf = { stringResource(it.labelRes) },
                    onSelect = onPaletteStyleChange,
                    leadingContent = { Icon(Icons.Rounded.Palette, contentDescription = null) },
                    title = stringResource(R.string.palette_style_title),
                )
            }
        }

        SettingsGroup {
            item {
                OptionMenuRow(
                    options = ColorSpec.SpecVersion.entries,
                    selected = colorSpec,
                    labelOf = { stringResource(colorSpecLabel(it)) },
                    onSelect = onColorSpecChange,
                    leadingContent = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                    title = stringResource(R.string.color_spec_title),
                )
            }
        }
            }
        }
    }

    if (confirmDeleteWallpaper) {
        AlertDialog(
            onDismissRequest = { confirmDeleteWallpaper = false },
            title = { Text(stringResource(R.string.theme_wallpaper_delete_title)) },
            text = { Text(stringResource(R.string.theme_wallpaper_delete_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteWallpaper()
                        confirmDeleteWallpaper = false
                    },
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteWallpaper = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

/** 微缩手机界面：标题栏、主色横幅、两张信息卡与底部激活指示器。 */
@Composable
private fun MiniPreviewCard(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.size(width = 160.dp, height = 250.dp),
        shape = RoundedCornerShape(24.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .background(colors.surfaceContainer),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurface,
                    modifier = Modifier.padding(start = 10.dp),
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.primaryContainer),
                )
                repeat(2) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surfaceContainerHigh),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .background(colors.surfaceContainer),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 18.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(colors.primary),
                )
                repeat(2) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(colors.outline),
                    )
                }
            }
        }
    }
}

/**
 * 56.dp 圆角方形色卡底板。底板底色由色卡自己绘制，选中态的外圈描边与右下角
 * 勾选徽章取当前生效主题色，选中项在底板下方显示英文名，便于辨认收藏色卡。
 */
@Composable
private fun PaletteSwatch(
    label: String,
    selected: Boolean,
    showName: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    val outline = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    val clickModifier = if (onLongClick == null) {
        Modifier
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label }
    } else {
        Modifier
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .semantics {
                role = Role.RadioButton
                contentDescription = label
            }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(width = if (selected) 2.dp else 1.dp, color = outline, shape = shape)
                .then(clickModifier),
            contentAlignment = Alignment.Center,
        ) {
            content()
            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(11.dp),
                    )
                }
            }
        }
        if (showName) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(56.dp),
            )
        }
    }
}

/** 未设置壁纸时的选图入口图标。 */
@Composable
private fun WallpaperPickerMark() {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    listOf(
                        MaterialTheme.colorScheme.primary,
                        MaterialTheme.colorScheme.secondary,
                        MaterialTheme.colorScheme.tertiary,
                    ),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Wallpaper,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(22.dp),
        )
    }
}

/**
 * 色卡外观：底色取该色卡自己的 `primaryContainer`，中心一枚 `primary → tertiary`
 * 的渐变圆点，比原来的三色环更容易分辨色相。
 *
 * 风格只取色卡自带的 [ThemePalette.preferredStyle]，不读全局「色彩风格」，
 * 因此任意一张色卡的选中都不会让其他色卡变色。
 */
@Composable
private fun PaletteRing(
    palette: ThemePalette,
    spec: ColorSpec.SpecVersion,
    isDark: Boolean,
) {
    val style = palette.preferredStyle ?: PaletteStyle.TonalSpot
    val scheme = remember(palette, style, spec, isDark) {
        dynamicColorScheme(
            seedColor = Color(palette.seedColor),
            isDark = isDark,
            secondary = palette.secondary?.let(::Color),
            tertiary = palette.tertiary?.let(::Color),
            style = style.toKolorStyle(),
            specVersion = spec,
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(scheme.primary, scheme.tertiary),
                    ),
                ),
        )
    }
}

private fun colorSpecLabel(spec: ColorSpec.SpecVersion): Int = when (spec) {
    ColorSpec.SpecVersion.SPEC_2025 -> R.string.color_spec_2025
    else -> R.string.color_spec_2021
}
