package com.brawldraft.assistant.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.brawldraft.assistant.R
import com.brawldraft.assistant.data.model.GradeTier
import com.brawldraft.assistant.data.model.SfxPreset
import kotlin.math.roundToInt

/**
 * 音效二级页（`settings/sounds`）。
 *
 * 9 档评级音效是一张长列表，摊在一级页里会把入口推到好几屏之后。这里单独成页，
 * 结构跟 [ThemeSettingsScreen] 一致——顶栏返回 + 分段卡片。
 *
 * 音量滑块跟 9 档放在同一组：它只作用于这 9 档评级音效，拆开反而要解释归属。
 */
@Composable
fun SoundSettingsScreen(
    reviewSfxByTier: Map<GradeTier, SfxPreset>,
    reviewSfxVolume: Float,
    reviewSfxCustomUris: Map<GradeTier, String>,
    onReviewSfxForTierChange: (GradeTier, SfxPreset) -> Unit,
    onReviewSfxVolumeChange: (Float) -> Unit,
    onReviewSfxCustomUriChange: (GradeTier, String?) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var activeTier by remember { mutableStateOf<GradeTier?>(null) }
    val context = LocalContext.current

    // 系统文件选择器：拿到 Uri 后立刻持久化读权限，否则重启就失效
    val importAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val tier = activeTier
        if (uri != null && tier != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            onReviewSfxCustomUriChange(tier, uri.toString())
            onReviewSfxForTierChange(tier, SfxPreset.Custom)
        }
    }

    SettingsPage(
        title = stringResource(R.string.settings_sound),
        onBack = onBack,
        modifier = modifier,
    ) {
        SettingsGroup(title = stringResource(R.string.settings_review_sfx)) {
            GradeTier.entries.forEach { tier ->
                item {
                    GradeSfxRow(
                        tier = tier,
                        preset = reviewSfxByTier[tier] ?: SfxPreset.None,
                        onClick = { activeTier = tier },
                    )
                }
            }
            slider(
                icon = Icons.Rounded.VolumeUp,
                title = stringResource(R.string.settings_sfx_volume),
                value = reviewSfxVolume,
                valueRange = 0f..1f,
                steps = 0,
                formatValue = { "${(it * 100).roundToInt()}%" },
                onValueChangeFinished = onReviewSfxVolumeChange,
            )
        }
    }

    activeTier?.let { tier ->
        OptionPickerSheet(
            options = SfxPreset.entries,
            selected = reviewSfxByTier[tier] ?: SfxPreset.None,
            labelOf = { stringResource(it.labelRes) },
            onSelect = { preset ->
                onReviewSfxForTierChange(tier, preset)
                if (preset == SfxPreset.Custom && reviewSfxCustomUris[tier] == null) {
                    importAudioLauncher.launch(arrayOf("audio/*"))
                }
            },
            onDismiss = { activeTier = null },
        )
    }
}

/**
 * 单档评级音效行。
 *
 * 左侧统一是**单色图标位**：`谱着` 原本直接用 `📖`，彩色 Emoji 在整页灰色图标里
 * 格外刺眼，也跟主题色无关；这里换成 Material 的 `MenuBook` 矢量图标。
 * 其余 8 档本来就是国象记谱的纯字符（`!!` / `?` / `★`），保持字符形态。
 */
@Composable
private fun GradeSfxRow(
    tier: GradeTier,
    preset: SfxPreset,
    onClick: () -> Unit,
) {
    ListItem(
        leadingContent = {
            Box(
                modifier = Modifier.width(28.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (tier == GradeTier.Book) {
                    Icon(
                        imageVector = Icons.Rounded.MenuBook,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                } else {
                    Text(
                        text = tier.symbol,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        },
        headlineContent = { Text(stringResource(tier.labelRes)) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(preset.labelRes),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Icon(Icons.Rounded.ChevronRight, contentDescription = null)
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}
