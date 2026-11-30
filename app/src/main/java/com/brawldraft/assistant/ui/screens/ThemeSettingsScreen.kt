package com.brawldraft.assistant.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.brawldraft.assistant.R
import com.brawldraft.assistant.data.model.PaletteStyle
import com.brawldraft.assistant.data.model.SeedColor
import com.brawldraft.assistant.data.model.ThemeMode

/**
 * 主题设置二级页（`settings/theme`）。
 *
 * 三组控件各占一张分段卡片：主题模式是分段按钮、色彩风格是筛选芯片、种子色是色板。
 * 分组规范与列表行一致（组内 2dp 缝、组间 16dp），所以主题页和设置一级页读起来是同一套节奏。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ThemeSettingsScreen(
    themeMode: ThemeMode,
    paletteStyle: PaletteStyle,
    seedColor: SeedColor,
    onThemeModeChange: (ThemeMode) -> Unit,
    onPaletteStyleChange: (PaletteStyle) -> Unit,
    onSeedColorChange: (SeedColor) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsPage(
        title = stringResource(R.string.settings_theme),
        onBack = onBack,
        modifier = modifier,
    ) {
        SettingsGroup(title = stringResource(R.string.theme_mode_title)) {
            item {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                ) {
                    ThemeMode.entries.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = themeMode == mode,
                            onClick = { onThemeModeChange(mode) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = ThemeMode.entries.size,
                            ),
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
        }

        SettingsGroup(title = stringResource(R.string.palette_style_title)) {
            item {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PaletteStyle.entries.forEach { style ->
                        FilterChip(
                            selected = paletteStyle == style,
                            onClick = { onPaletteStyleChange(style) },
                            label = { Text(stringResource(style.labelRes)) },
                        )
                    }
                }
            }
        }

        SettingsGroup(title = stringResource(R.string.seed_color_title)) {
            item {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    SeedColor.entries.forEach { seed ->
                        SeedSwatch(
                            seed = seed,
                            selected = seedColor == seed,
                            onClick = { onSeedColorChange(seed) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * 双层圆环种子色选择器：外圈描边 + 内圈色块，选中时外圈加粗并显示对勾。
 */
@Composable
private fun SeedSwatch(
    seed: SeedColor,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val color = Color(seed.argb)
    val label = stringResource(seed.labelRes)
    val ringColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }

    Box(
        modifier = modifier
            .size(56.dp)
            .clip(CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(width = if (selected) 2.dp else 1.dp, color = ringColor, shape = CircleShape),
        )
        Box(
            modifier = Modifier
                .size(if (selected) 44.dp else 42.dp)
                .clip(CircleShape)
                .background(color),
        )
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = if (color.luminance() > 0.5f) Color.Black else Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
