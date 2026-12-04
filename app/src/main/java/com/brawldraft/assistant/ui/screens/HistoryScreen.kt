package com.brawldraft.assistant.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.brawldraft.assistant.R
import com.brawldraft.assistant.data.engine.MetaIndex
import com.brawldraft.assistant.data.model.GradeTier
import com.brawldraft.assistant.data.model.HistoryDisplayMode
import com.brawldraft.assistant.data.model.MatchRecord
import com.brawldraft.assistant.data.model.MatchResult
import com.brawldraft.assistant.data.review.ReviewEngine
import com.brawldraft.assistant.ui.components.EmptyState
import com.brawldraft.assistant.ui.image.BrawlerAvatar
import com.brawldraft.assistant.ui.image.MapThumb
import com.brawldraft.assistant.ui.image.ModeIcon
import com.brawldraft.assistant.ui.screens.history.MatchReviewSheet
import com.brawldraft.assistant.ui.screens.history.MatchSaveSheet
import com.brawldraft.assistant.ui.screens.history.formatMatchTime
import com.brawldraft.assistant.ui.theme.SemanticColors
import com.brawldraft.assistant.ui.theme.TeamColors
import com.brawldraft.assistant.ui.window.LocalIsLandscapeWindow
import java.util.Locale
import kotlin.math.roundToInt

/** 战绩条目新增 / 删除时的淡入淡出与位移补间时长。 */
private const val ITEM_FADE_MS = 180
private const val ITEM_PLACEMENT_MS = 220

/** 卡片内「确认删除」这一行的进出时长；退场比进场再快一点。 */
private const val DELETE_ROW_MS = 200
private const val DELETE_ROW_EXIT_MS = 150

/**
 * 战绩一级页面：概览统计 + 历史对局列表。
 *
 * 一张卡片只回答「这一局是什么、谁上场、结果如何、打得怎么样」，
 * 详细拆解交给复盘浮层；录入 / 修改交给保存抽屉。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HistoryScreen(
    records: List<MatchRecord>,
    index: MetaIndex?,
    displayMode: HistoryDisplayMode,
    languageTag: String,
    revealIntervalMs: Int,
    sfxMuted: Boolean,
    onToggleSfxMuted: () -> Unit,
    onPlaySfx: (GradeTier) -> Unit,
    onSaveRecord: (MatchRecord) -> Unit,
    onDelete: (String) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showClearDialog by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var reviewingId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingHint by rememberSaveable { mutableStateOf(false) }
    val gridState = rememberLazyGridState()

    val editing = records.firstOrNull { it.id == editingId }
    val reviewing = records.firstOrNull { it.id == reviewingId }?.takeIf { it.isReviewable }

    PageSurface(modifier = modifier) {
        Column(modifier = Modifier.fillMaxSize()) {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_history)) },
                actions = {
                    IconButton(
                        onClick = { showClearDialog = true },
                        enabled = records.isNotEmpty(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = stringResource(R.string.history_clear),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )

            if (records.isEmpty()) {
                EmptyState(
                    icon = Icons.Rounded.History,
                    text = stringResource(R.string.history_empty),
                    modifier = Modifier.weight(1f),
                )
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    // 双列只看窗口宽高比：小窗横屏也排两列
                    val columns = if (LocalIsLandscapeWindow.current) 2 else 1
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(columns),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = 8.dp,
                            bottom = 24.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item(
                            key = "summary",
                            contentType = "summary",
                            span = { GridItemSpan(maxLineSpan) },
                        ) {
                            HistorySummaryCard(records = records, displayMode = displayMode)
                        }

                        val pending = records.count { it.result == MatchResult.Pending }
                        if (pending > 0) {
                            item(
                                key = "pendingHint",
                                contentType = "hint",
                                span = { GridItemSpan(maxLineSpan) },
                            ) {
                                Text(
                                    text = stringResource(R.string.history_pending_hint, pending),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SemanticColors.Gold,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )
                            }
                        }

                        if (pendingHint) {
                            item(
                                key = "reviewHint",
                                contentType = "hint",
                                span = { GridItemSpan(maxLineSpan) },
                            ) {
                                Text(
                                    text = stringResource(R.string.review_pending_hint),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )
                            }
                        }

                        items(records, key = { it.id }, contentType = { "match" }) { record ->
                            MatchCard(
                                record = record,
                                index = index,
                                languageTag = languageTag,
                                displayMode = displayMode,
                                modifier = Modifier.animateItem(
                                    fadeInSpec = tween(ITEM_FADE_MS, easing = FastOutSlowInEasing),
                                    placementSpec = tween(ITEM_PLACEMENT_MS, easing = FastOutSlowInEasing),
                                    fadeOutSpec = tween(ITEM_FADE_MS, easing = FastOutSlowInEasing),
                                ),
                                onOpenReview = {
                                    if (record.isReviewable) {
                                        reviewingId = record.id
                                    } else {
                                        pendingHint = true
                                        editingId = record.id
                                    }
                                },
                                onEdit = { editingId = record.id },
                                onDelete = { onDelete(record.id) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(stringResource(R.string.history_clear_confirm_title)) },
            text = { Text(stringResource(R.string.history_clear_confirm_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onClearAll()
                        showClearDialog = false
                    },
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    editing?.let { record ->
        if (index != null) {
            MatchSaveSheet(
                index = index,
                record = record,
                isNew = record.result == MatchResult.Pending && !record.hasAnyStat,
                languageTag = languageTag,
                onDismiss = { editingId = null },
                onSave = { saved ->
                    onSaveRecord(saved)
                    editingId = null
                },
                onSaveAndReview = { saved ->
                    onSaveRecord(saved)
                    editingId = null
                    if (saved.isReviewable) reviewingId = saved.id
                },
            )
        }
    }

    if (reviewing != null && index != null) {
        MatchReviewSheet(
            index = index,
            record = reviewing,
            languageTag = languageTag,
            revealIntervalMs = revealIntervalMs,
            muted = sfxMuted,
            onToggleMute = onToggleSfxMuted,
            onPlaySfx = onPlaySfx,
            onEdit = {
                reviewingId = null
                editingId = reviewing.id
            },
            onDismiss = { reviewingId = null },
        )
    }
}

@Composable
private fun HistorySummaryCard(
    records: List<MatchRecord>,
    displayMode: HistoryDisplayMode,
) {
    val decided = records.filter { it.result != MatchResult.Pending }
    val winRate = if (decided.isEmpty()) {
        null
    } else {
        decided.count { it.result == MatchResult.Win }.toDouble() / decided.size
    }
    val pending = records.count { it.result == MatchResult.Pending }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp),
        ) {
            SummaryCell(
                label = stringResource(R.string.history_total),
                value = records.size.toString(),
                modifier = Modifier.weight(1f),
            )
            SummaryCell(
                label = stringResource(R.string.history_win_rate),
                value = formatPercent(winRate, displayMode),
                modifier = Modifier.weight(1f),
            )
            SummaryCell(
                label = stringResource(R.string.history_stat_pending),
                value = pending.toString(),
                accent = pending > 0,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun SummaryCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = if (accent) SemanticColors.Gold else MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 单场对局卡片。
 *
 * 只摊开「这一局是什么、谁上场、结果如何」；详细拆解留给复盘浮层。
 * 点整张卡 = 复盘（不可复盘时退化为打开编辑抽屉）。
 */
@Composable
private fun MatchCard(
    record: MatchRecord,
    index: MetaIndex?,
    languageTag: String,
    displayMode: HistoryDisplayMode,
    onOpenReview: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    val win = record.result == MatchResult.Win
    val loss = record.result == MatchResult.Loss

    // 卡片上的评级徽章用「赛后复盘」的团队均分，不是草稿动态分
    val teamGrade = remember(record, index) {
        if (index == null || !record.isReviewable || !record.hasAnyStat) return@remember null
        val review = ReviewEngine.reviewMatch(index, record)
        review.allyAvgScore?.let { GradeTier.of(it.toDouble()) }
    }

    val resultColor = when {
        win -> SemanticColors.CounterGood
        loss -> SemanticColors.CounterBad
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Card(
        onClick = onOpenReview,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MapThumb(
                    mapName = record.mapName,
                    mode = record.mode,
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(10.dp)),
                    iconSize = 18.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = index?.mapNames(record.mapName)?.forLanguageTag(languageTag)
                            ?: record.mapName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ModeIcon(mode = record.mode, size = 12.dp)
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = index?.modeConfig(record.mode)?.names?.forLanguageTag(languageTag)
                                ?: record.mode,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = formatMatchTime(record.timestamp, languageTag),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Surface(
                        color = resultColor.copy(alpha = 0.16f),
                        shape = CircleShape,
                    ) {
                        Text(
                            text = record.score?.label
                                ?: stringResource(R.string.history_result_pending),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = resultColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                    if (teamGrade != null) {
                        Spacer(Modifier.height(4.dp))
                        GradeBadge(tier = teamGrade)
                    }
                }
            }

            if (record.bans.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.history_bans),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(6.dp))
                    record.bans.take(6).forEach { brawlerId ->
                        BanAvatar(brawlerId = brawlerId, index = index)
                        Spacer(Modifier.width(3.dp))
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                record.allyPicks.forEach { brawlerId ->
                    TeamAvatar(
                        brawlerId = brawlerId,
                        index = index,
                        ringColor = TeamColors.Ally,
                    )
                    Spacer(Modifier.width(3.dp))
                }
                Text(
                    text = "VS",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                record.enemyPicks.forEach { brawlerId ->
                    TeamAvatar(
                        brawlerId = brawlerId,
                        index = index,
                        ringColor = TeamColors.Enemy,
                    )
                    Spacer(Modifier.width(3.dp))
                }
            }

            AnimatedVisibility(
                visible = confirming,
                enter = fadeIn(tween(DELETE_ROW_MS, easing = FastOutSlowInEasing)) +
                    scaleIn(
                        initialScale = 0.96f,
                        animationSpec = tween(DELETE_ROW_MS, easing = FastOutSlowInEasing),
                    ),
                exit = fadeOut(tween(DELETE_ROW_EXIT_MS, easing = FastOutSlowInEasing)) +
                    scaleOut(
                        targetScale = 0.96f,
                        animationSpec = tween(DELETE_ROW_EXIT_MS, easing = FastOutSlowInEasing),
                    ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.history_delete_title),
                            style = MaterialTheme.typography.labelMedium,
                            color = SemanticColors.CounterBad,
                        )
                        Text(
                            text = stringResource(R.string.history_delete_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { confirming = false }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    TextButton(onClick = onDelete) {
                        Text(
                            text = stringResource(R.string.action_delete),
                            color = SemanticColors.CounterBad,
                        )
                    }
                }
            }

            if (!confirming) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OutlinedButton(
                        onClick = onOpenReview,
                        modifier = Modifier.weight(1.2f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BarChart,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.review_cta),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    OutlinedButton(
                        onClick = onEdit,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(
                                if (record.result == MatchResult.Pending) {
                                    R.string.history_record
                                } else {
                                    R.string.history_edit
                                },
                            ),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    IconButton(onClick = { confirming = true }) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.history_delete),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** 卡片上的评级徽章：符号 + 档位色。 */
@Composable
private fun GradeBadge(tier: GradeTier) {
    val color = SemanticColors.grade(tier)
    Surface(
        color = color.copy(alpha = 0.16f),
        shape = RoundedCornerShape(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        ) {
            Text(
                text = tier.symbol,
                fontSize = 12.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.Black,
                color = color,
            )
        }
    }
}

/**
 * 阵容里的英雄头像：方框 + 阵营色描边。
 *
 * 刻意不用圆形：素材是紧贴画布的脸部特写，圆形遮罩会把四角（头发、下巴）
 * 直接抹掉，看起来像被裁过。
 */
@Composable
private fun TeamAvatar(
    brawlerId: Int,
    index: MetaIndex?,
    ringColor: Color,
) {
    val brawler = index?.brawlerById?.get(brawlerId)
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier
            .size(28.dp)
            .border(width = 1.5.dp, color = ringColor, shape = shape)
            .padding(2.dp),
    ) {
        BrawlerAvatar(
            avatarAsset = brawler?.avatarAsset,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            shape = shape,
        )
    }
}

/** 已 Ban 的小头像：灰度 + 红叉。 */
@Composable
private fun BanAvatar(brawlerId: Int, index: MetaIndex?) {
    val brawler = index?.brawlerById?.get(brawlerId)
    Box(modifier = Modifier.size(18.dp), contentAlignment = Alignment.Center) {
        BrawlerAvatar(
            avatarAsset = brawler?.avatarAsset,
            contentDescription = null,
            modifier = Modifier
                .fillMaxSize()
                .alpha(0.4f),
            shape = RoundedCornerShape(4.dp),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(0.75f)
                .height(1.dp)
                .background(TeamColors.Enemy)
                .rotate(45f),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(0.75f)
                .height(1.dp)
                .background(TeamColors.Enemy)
                .rotate(-45f),
        )
    }
}

/**
 * 精确模式保留一位小数，大致模式取整。
 */
private fun formatPercent(value: Double?, mode: HistoryDisplayMode): String = when {
    value == null -> "—"
    mode == HistoryDisplayMode.Precise -> String.format(Locale.US, "%.1f%%", value * 100)
    else -> "${(value * 100).roundToInt()}%"
}
