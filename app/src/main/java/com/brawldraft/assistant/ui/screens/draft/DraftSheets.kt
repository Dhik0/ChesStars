package com.brawldraft.assistant.ui.screens.draft

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.brawldraft.assistant.R
import com.brawldraft.assistant.data.engine.Candidate
import com.brawldraft.assistant.data.engine.CounterDetail
import com.brawldraft.assistant.data.engine.CounterLight
import com.brawldraft.assistant.data.engine.DraftPhase
import com.brawldraft.assistant.data.engine.DraftScoring
import com.brawldraft.assistant.data.engine.MatchupRow
import com.brawldraft.assistant.data.engine.MatchupSource
import com.brawldraft.assistant.data.engine.MetaIndex
import com.brawldraft.assistant.data.engine.ScoreReason
import com.brawldraft.assistant.data.engine.Tone
import com.brawldraft.assistant.ui.image.BrawlerAvatar
import com.brawldraft.assistant.ui.theme.SemanticColors
import java.util.Locale

/** 算分明细里权重条的推进时长。 */
private const val BREAKDOWN_BAR_MS = 240

/**
 * 长按英雄 / 槽位弹出的「本图详细对位」（与动态分详情明确区分）。
 *
 * 只做一件事：把后端 Log5 残差（delta，百分点）按强弱摊开。
 * 正数 = 我方占优（克谁），负数 = 我方吃亏（怕谁），排序按 |delta| 从高到低。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MatchupSheet(
    index: MetaIndex,
    mapName: String,
    mode: String,
    brawlerId: Int,
    languageTag: String,
    onOpenBreakdown: () -> Unit,
    onDismiss: () -> Unit,
) {
    val brawler = index.brawlerById[brawlerId] ?: return
    val stat = index.mapStat(mapName, brawlerId)
    val breakdown = remember(index, mapName, mode, brawlerId) {
        DraftScoring.brawlerMatchups(index, mapName, mode, brawlerId)
    }
    var tab by rememberSaveable { mutableStateOf(0) }
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)

    val rows = when (tab) {
        0 -> breakdown.weak
        1 -> breakdown.even
        else -> breakdown.strong
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        // 头部：英雄 + 本图评分 + 顺位
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BrawlerAvatar(
                avatarAsset = brawler.avatarAsset,
                contentDescription = null,
                modifier = Modifier.size(44.dp),
                shape = RoundedCornerShape(10.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = brawler.names.forLanguageTag(languageTag),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (stat != null) {
                        Spacer(Modifier.width(6.dp))
                        PickOrderChip(stat.pickOrder)
                    }
                }
                Text(
                    text = "${index.mapNames(mapName)?.forLanguageTag(languageTag) ?: mapName} · " +
                        (index.modeConfig(mode)?.names?.forLanguageTag(languageTag) ?: mode),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = stat?.let { formatScore(it.score) }
                        ?: stringResource(R.string.brawler_data_limited),
                    style = if (stat != null) {
                        MaterialTheme.typography.titleLarge
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(R.string.matchup_map_score),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            listOf(
                stringResource(R.string.matchup_weak) to breakdown.weak.size,
                stringResource(R.string.matchup_even) to breakdown.even.size,
                stringResource(R.string.matchup_strong) to breakdown.strong.size,
            ).forEachIndexed { position, (label, count) ->
                SegmentedButton(
                    selected = tab == position,
                    onClick = { tab = position },
                    shape = SegmentedButtonDefaults.itemShape(position, 3),
                    icon = {},
                    label = { Text("$label $count") },
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        if (rows.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(
                        when (tab) {
                            0 -> R.string.matchup_weak_empty
                            1 -> R.string.matchup_even_empty
                            else -> R.string.matchup_strong_empty
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(
                        if (breakdown.source == null) {
                            R.string.matchup_no_records
                        } else {
                            R.string.matchup_all_even
                        },
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                items(rows, key = { it.opponentId }, contentType = { "matchup" }) { row ->
                    MatchupRowItem(
                        row = row,
                        languageTag = languageTag,
                        index = index,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                }
            }
        }

        if (breakdown.source == MatchupSource.MODE) {
            Text(
                text = stringResource(R.string.matchup_mode_note),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        TextButton(
            onClick = onOpenBreakdown,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
        ) {
            Text(stringResource(R.string.matchup_open_breakdown))
            Icon(Icons.Rounded.ChevronRight, contentDescription = null)
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun MatchupRowItem(
    row: MatchupRow,
    languageTag: String,
    index: MetaIndex,
) {
    val brawler = index.brawlerById[row.opponentId]
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BrawlerAvatar(
            avatarAsset = brawler?.avatarAsset,
            contentDescription = null,
            modifier = Modifier.size(26.dp),
            shape = RoundedCornerShape(6.dp),
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = brawler?.names?.forLanguageTag(languageTag) ?: row.opponentName,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (row.opponentPickOrder != null) {
                    Spacer(Modifier.width(4.dp))
                    PickOrderChip(row.opponentPickOrder)
                }
            }
            Text(
                text = stringResource(
                    R.string.matchup_row_meta,
                    row.opponentScore?.let { String.format(Locale.US, "%.0f", it) }
                        ?: stringResource(R.string.matchup_no_map_data),
                    Math.round(row.samples).toString(),
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = signedPp(row.delta),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            // 颜色由灯决定，和 3×3 网格同一个判定
            color = when (DraftScoring.lightOfResidual(row.delta, row.samples)) {
                CounterLight.GOOD -> SemanticColors.CounterGood
                CounterLight.BAD -> SemanticColors.CounterBad
                else -> SemanticColors.CounterEven
            },
        )
    }
}

/**
 * 算分明细弹窗：拒绝黑盒，每一分都能追到来源。
 *
 * 权重条用官方 [LinearProgressIndicator]（宽度 = 该项分值），
 * 下方逐条列出加减分理由与对位明细。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BreakdownSheet(
    index: MetaIndex,
    candidate: Candidate,
    languageTag: String,
    onDismiss: () -> Unit,
) {
    val brawler = index.brawlerById[candidate.id]
    val breakdown = candidate.breakdown
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)

    // 权重归一化：敌方亮牌不足时克制权重会缩小，这里把各项折算成合计 100%
    val totalWeight = breakdown.baseWeight + breakdown.counterWeight +
        (breakdown.winRateWeight ?: 0.0) + breakdown.compWeight

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        LazyColumn(modifier = Modifier.heightIn(max = 520.dp)) {
            item(key = "header", contentType = "header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BrawlerAvatar(
                        avatarAsset = brawler?.avatarAsset,
                        contentDescription = null,
                        modifier = Modifier.size(44.dp),
                        shape = RoundedCornerShape(10.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = brawler?.names?.forLanguageTag(languageTag) ?: candidate.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.width(6.dp))
                            val classColor = SemanticColors.brawlerClass(candidate.brawlerClass)
                            Text(
                                text = stringResource(candidate.brawlerClass.labelRes()),
                                style = MaterialTheme.typography.labelSmall,
                                color = classColor,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(classColor.copy(alpha = 0.16f))
                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                            PickOrderChip(candidate.pickOrder)
                        }
                        Text(
                            text = if (candidate.hasData) {
                                stringResource(
                                    R.string.detail_win_rate_line,
                                    Math.round(candidate.baseWinRate * 100).toString(),
                                    formatPickRate(candidate.useRate),
                                )
                            } else {
                                stringResource(R.string.brawler_data_limited)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = if (candidate.hasData) {
                                formatScore(candidate.score)
                            } else {
                                stringResource(R.string.brawler_data_limited)
                            },
                            style = if (candidate.hasData) {
                                MaterialTheme.typography.headlineSmall
                            } else {
                                MaterialTheme.typography.titleMedium
                            },
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(
                                if (candidate.phase == DraftPhase.BAN) {
                                    R.string.detail_score_ban
                                } else {
                                    R.string.detail_score_dynamic
                                },
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            item(key = "bars", contentType = "bars") {
                BreakdownBar(
                    label = stringResource(R.string.detail_breakdown_base),
                    value = breakdown.base,
                    weight = breakdown.baseWeight / totalWeight,
                    contribution = breakdown.baseContribution,
                )
                BreakdownBar(
                    label = if (candidate.phase == DraftPhase.BAN) {
                        stringResource(R.string.detail_breakdown_use)
                    } else {
                        stringResource(R.string.detail_breakdown_counter)
                    },
                    value = breakdown.counter,
                    weight = breakdown.counterWeight / totalWeight,
                    contribution = breakdown.counterContribution,
                )
                if (breakdown.winRate != null && breakdown.winRateWeight != null) {
                    BreakdownBar(
                        label = stringResource(R.string.detail_breakdown_wr),
                        value = breakdown.winRate,
                        weight = breakdown.winRateWeight / totalWeight,
                        contribution = breakdown.winRateContribution ?: 0.0,
                    )
                }
                BreakdownBar(
                    label = if (candidate.phase == DraftPhase.BAN) {
                        stringResource(R.string.detail_breakdown_first)
                    } else {
                        stringResource(R.string.detail_breakdown_comp)
                    },
                    value = breakdown.comp,
                    weight = breakdown.compWeight / totalWeight,
                    contribution = breakdown.compContribution,
                )
                if (breakdown.orderAdjust != 0.0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.detail_order_adj),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = signedPp(breakdown.orderAdjust),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (breakdown.orderAdjust > 0) {
                                SemanticColors.CounterGood
                            } else {
                                SemanticColors.CounterBad
                            },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            item(key = "reasonsTitle", contentType = "title") {
                Text(
                    text = stringResource(R.string.detail_reasons_title),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }

            items(
                count = breakdown.reasons.size,
                key = { position -> "reason-$position" },
                contentType = { "reason" },
            ) { position ->
                ReasonRow(breakdown.reasons[position])
            }

            if (candidate.counterDetails.isNotEmpty()) {
                item(key = "counterTitle", contentType = "title") {
                    Text(
                        text = stringResource(
                            if (candidate.phase ==
                                DraftPhase.ENEMY_PICK
                            ) {
                                R.string.detail_vs_ally
                            } else {
                                R.string.detail_vs_enemy
                            },
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
                items(
                    candidate.counterDetails,
                    key = { it.opponentId },
                    contentType = { "counterDetail" },
                ) { detail ->
                    CounterDetailRow(detail = detail, languageTag = languageTag, index = index)
                }
            }

            item(key = "bottomSpacer", contentType = "spacer") {
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun BreakdownBar(
    label: String,
    value: Double,
    weight: Double,
    contribution: Double,
) {
    val color = when {
        value >= 75 -> SemanticColors.CounterGood
        value >= 55 -> SemanticColors.ScoreMain
        value >= 45 -> SemanticColors.ScoreUsable
        else -> SemanticColors.CounterBad
    }
    // 评分条的进度用动画推进：换一张图 / 换一个英雄时条子是「走过去」的，
    // 四条权重条一起动，读起来能看出各项此消彼长的关系。
    val animatedProgress by animateFloatAsState(
        targetValue = (value / 100.0).toFloat().coerceIn(0f, 1f),
        animationSpec = tween(BREAKDOWN_BAR_MS, easing = FastOutSlowInEasing),
        label = "breakdownBarProgress",
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "×${Math.round(weight * 100)}%",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = String.format(Locale.US, "%.0f → %.1f", value, contribution),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.height(3.dp))
        LinearProgressIndicator(
            progress = { animatedProgress },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            drawStopIndicator = {},
        )
    }
}

@Composable
private fun ReasonRow(reason: ScoreReason) {
    val dot = when (reason.tone) {
        Tone.GOOD -> SemanticColors.CounterGood
        Tone.BAD -> SemanticColors.CounterBad
        Tone.NEUTRAL -> MaterialTheme.colorScheme.outline
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 3.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(dot),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(reason.textRes, *reason.args.toTypedArray()),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (reason.delta != null) {
            Text(
                text = signedPp(reason.delta),
                style = MaterialTheme.typography.labelSmall,
                color = if (reason.delta > 0) SemanticColors.CounterGood else SemanticColors.CounterBad,
            )
        }
    }
}

@Composable
private fun CounterDetailRow(
    detail: CounterDetail,
    languageTag: String,
    index: MetaIndex,
) {
    val brawler = index.brawlerById[detail.opponentId]
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BrawlerAvatar(
            avatarAsset = brawler?.avatarAsset,
            contentDescription = null,
            modifier = Modifier.size(22.dp),
            shape = RoundedCornerShape(5.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = brawler?.names?.forLanguageTag(languageTag) ?: detail.opponentName,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (detail.hasSample) {
            Text(
                text = Math.round(detail.samples).toString(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = signedPp(detail.delta),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = when (DraftScoring.lightOfResidual(detail.delta, detail.samples)) {
                    CounterLight.GOOD -> SemanticColors.CounterGood
                    CounterLight.BAD -> SemanticColors.CounterBad
                    else -> SemanticColors.CounterEven
                },
            )
        } else {
            AssistChip(
                onClick = {},
                enabled = false,
                label = { Text(stringResource(R.string.detail_no_matchup)) },
                colors = AssistChipDefaults.assistChipColors(
                    disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
    }
}

/** 出场率展示：把 0~1 的比例转成带百分号的字符串，避免把「有人用但很少」说成「没人用」。 */
internal fun formatPickRate(rate: Double): String {
    if (!rate.isFinite() || rate <= 0) return "0%"
    val pct = rate * 100
    return when {
        pct < 0.1 -> "<0.1%"
        pct < 1 -> String.format(Locale.US, "%.1f%%", pct)
        else -> "${Math.round(pct)}%"
    }
}
