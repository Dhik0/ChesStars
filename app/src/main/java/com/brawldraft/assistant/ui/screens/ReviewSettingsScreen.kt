package com.brawldraft.assistant.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.brawldraft.assistant.R
import com.brawldraft.assistant.data.model.GradeTier
import com.brawldraft.assistant.data.model.HistoryDisplayMode
import com.brawldraft.assistant.data.model.SfxPreset
import com.brawldraft.assistant.ui.window.LocalIsLandscapeWindow
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 复盘与战绩二级页（`settings/review`）。
 *
 * 战绩显示模式、得分展示间隔、评级音效与音量都影响「战绩怎么展示、复盘怎么揭晓」，
 * 收在同一页里，选项统一走原地浮层菜单。
 */
@Composable
fun ReviewSettingsScreen(
    historyDisplayMode: HistoryDisplayMode,
    revealInterval: Float,
    reviewSfxByTier: Map<GradeTier, SfxPreset>,
    reviewSfxVolume: Float,
    reviewSfxCustomUris: Map<GradeTier, String>,
    onHistoryDisplayModeChange: (HistoryDisplayMode) -> Unit,
    onRevealIntervalChange: (Float) -> Unit,
    onReviewSfxForTierChange: (GradeTier, SfxPreset) -> Unit,
    onReviewSfxVolumeChange: (Float) -> Unit,
    onImportReviewSfx: (GradeTier, Uri) -> Unit,
    onDeleteReviewSfx: (GradeTier) -> Unit,
    onPreviewReviewSfx: (SfxPreset, String?) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var pendingImportTier by rememberSaveable { mutableStateOf<GradeTier?>(null) }
    var pendingDeleteTier by rememberSaveable { mutableStateOf<GradeTier?>(null) }

    // 每次点「自定义音频」都重新选文件，已导入的音频可以被新文件覆盖。
    val importAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val tier = pendingImportTier
        if (uri != null && tier != null) {
            onImportReviewSfx(tier, uri)
        }
        pendingImportTier = null
    }

    SettingsPage(
        title = stringResource(R.string.settings_review),
        onBack = onBack,
        modifier = modifier,
    ) {
        @Composable
        fun DisplayGroup() {
            SettingsGroup {
                item {
                    OptionMenuRow(
                        options = HistoryDisplayMode.entries,
                        selected = historyDisplayMode,
                        labelOf = { stringResource(it.labelRes) },
                        onSelect = onHistoryDisplayModeChange,
                        leadingContent = { Icon(Icons.Rounded.BarChart, contentDescription = null) },
                        title = stringResource(R.string.settings_history_mode),
                    )
                }
                slider(
                    icon = Icons.Rounded.Timer,
                    title = stringResource(R.string.settings_reveal_interval),
                    value = revealInterval,
                    valueRange = 0.2f..2f,
                    steps = 17,
                    formatValue = { String.format(Locale.US, "%.1fs", it) },
                    onValueChangeFinished = onRevealIntervalChange,
                )
            }
        }

        @Composable
        fun SoundGroup() {
            SettingsGroup(title = stringResource(R.string.settings_review_sfx)) {
                GradeTier.entries.forEach { tier ->
                    item {
                        val hasCustomAudio = reviewSfxCustomUris[tier]?.isNotBlank() == true
                        GradeSfxRow(
                            tier = tier,
                            preset = reviewSfxByTier[tier] ?: SfxPreset.None,
                            onSelect = { preset ->
                                if (preset == SfxPreset.Custom) {
                                    pendingImportTier = tier
                                    importAudioLauncher.launch(arrayOf("audio/*"))
                                } else {
                                    onReviewSfxForTierChange(tier, preset)
                                    onPreviewReviewSfx(preset, null)
                                }
                            },
                            onLongClick = if (hasCustomAudio) {
                                { pendingDeleteTier = tier }
                            } else {
                                null
                            },
                        )
                    }
                }
                slider(
                    icon = Icons.AutoMirrored.Rounded.VolumeUp,
                    title = stringResource(R.string.settings_sfx_volume),
                    value = reviewSfxVolume,
                    valueRange = 0f..1f,
                    steps = 0,
                    formatValue = { "${(it * 100).roundToInt()}%" },
                    onValueChangeFinished = onReviewSfxVolumeChange,
                )
            }
        }

        Box(modifier = Modifier.fillMaxWidth()) {
            // 双栏只看窗口宽高比：横着放就分两栏，竖着放单栏。
            if (LocalIsLandscapeWindow.current) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) { DisplayGroup() }
                    Column(modifier = Modifier.weight(1f)) { SoundGroup() }
                }
            } else {
                Column(modifier = Modifier.fillMaxWidth()) {
                    DisplayGroup()
                    SoundGroup()
                }
            }
        }
    }

    pendingDeleteTier?.let { tier ->
        AlertDialog(
            onDismissRequest = { pendingDeleteTier = null },
            title = { Text(stringResource(R.string.sfx_custom_delete_title)) },
            text = { Text(stringResource(R.string.sfx_custom_delete_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteReviewSfx(tier)
                        pendingDeleteTier = null
                    },
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteTier = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

/**
 * 单档评级音效行。
 *
 * 左侧统一是单色图标位：`谱着` 用 Material 的 `MenuBook` 矢量图标，其余档位
 * 保持国象记谱的纯字符形态。右侧交给 [OptionMenuRow] 显示当前音效与双箭头；
 * 已保存自定义音频时，长按行可删除该音频。
 */
@Composable
private fun GradeSfxRow(
    tier: GradeTier,
    preset: SfxPreset,
    onSelect: (SfxPreset) -> Unit,
    onLongClick: (() -> Unit)?,
) {
    OptionMenuRow(
        options = SfxPreset.entries,
        selected = preset,
        labelOf = { stringResource(it.labelRes) },
        onSelect = onSelect,
        leadingContent = {
            Box(
                modifier = Modifier.width(28.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (tier == GradeTier.Book) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.MenuBook,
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
        title = stringResource(tier.labelRes),
        onLongClick = onLongClick,
    )
}
