package com.brawldraft.assistant.ui.screens.history

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.brawldraft.assistant.R
import com.brawldraft.assistant.data.engine.DraftSide
import com.brawldraft.assistant.data.engine.MetaIndex
import com.brawldraft.assistant.data.model.GradeTier
import com.brawldraft.assistant.data.model.MatchRecord
import com.brawldraft.assistant.data.model.MatchResult
import com.brawldraft.assistant.data.review.MatchReview
import com.brawldraft.assistant.data.review.MetricKey
import com.brawldraft.assistant.data.review.PlayerReview
import com.brawldraft.assistant.data.review.ReviewEngine
import com.brawldraft.assistant.ui.image.BrawlerAvatar
import com.brawldraft.assistant.ui.image.ModeIcon
import com.brawldraft.assistant.ui.theme.SemanticColors
import com.brawldraft.assistant.ui.theme.TeamColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 评级角标底框与描边的出现时长。 */
private const val REVEAL_BADGE_MS = 200
/** 妙手外圈波纹的单次时长（项目动效上限 250ms）。 */
private const val BRILLIANT_FX_MS = 220
/**
 * 评级角标揭晓动画，数值直接取自旧版 Web 的 `tailwind.config.js`：
 * `grade-pop 340ms cubic-bezier(0.2, 0.9, 0.3, 1.35) both`，
 * 关键帧 `scale(0.4) rotate(-10°)` / `opacity 0` → 60% `scale(1.14) rotate(3°)` / `opacity 1`
 * → 100% `scale(1) rotate(0°)` / `opacity 1`。
 *
 * 注：AGENTS.md 规定过渡动画 150~250ms；这里按用户要求完整还原旧版数值。
 */
private const val GRADE_POP_MS = 340
private val GradePopEasing = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1.35f)
/** 旧版 60% 关键帧所在时刻。 */
private const val GRADE_POP_OVERSHOOT_MS = 204

/**
 * 局后技术复盘浮层（我方 + 敌方 6 人）。
 *
 * 进来先算分（纯本地），再按「我方 → 敌方」的固定顺序逐个揭晓评级角标；
 * 只揭晓真正有评级的英雄——没录数据的人没有角标，不该占节奏。
 * 每档按「得分展示间隔」的节奏揭晓（默认 0.8 秒）；还没演完时点列表区可以直接全部亮出来。
 *
 * 声音按评级分发：某个评级在设置里配过音效就播它，而预设默认只在 `!!` 出声。
 * 妙手揭晓时额外给卡片青色描边、角标弹跳波纹，并在总览下方浮出一条通报。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MatchReviewSheet(
    index: MetaIndex,
    record: MatchRecord,
    languageTag: String,
    revealIntervalMs: Int,
    muted: Boolean,
    onToggleMute: () -> Unit,
    onPlaySfx: (GradeTier) -> Unit,
    onEdit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val review = remember(index, record) { ReviewEngine.reviewMatch(index, record) }
    if (!review.eligible) return

    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var legendOpen by rememberSaveable { mutableStateOf(false) }

    /** 有评级的英雄，按我方 → 敌方排列。 */
    val rated = remember(review) {
        (review.allyReviews + review.enemyReviews).filter { it.grade != null }
    }
    val revealIndexOf = remember(rated) {
        rated.withIndex().associate { (i, player) -> cardKey(player) to i }
    }

    var revealed by rememberSaveable(review.recordId) { mutableIntStateOf(0) }
    /** 每张妙手卡片的特效计数：+1 即重放徽章弹跳与波纹。 */
    var fxNonces by remember(review.recordId) { mutableStateOf(emptyMap<String, Int>()) }
    /** 顶部通报条：后揭晓的妙手替换前一个，与角标同时出现。 */
    var bannerPlayer by remember(review.recordId) { mutableStateOf<PlayerReview?>(null) }
    var revealJob by remember(review.recordId) { mutableStateOf<Job?>(null) }

    // 逐个揭晓：角标起播、发声、妙手特效与旧版同帧触发
    LaunchedEffect(rated, revealIntervalMs) {
        revealed = 0
        revealJob = null
        val step = revealIntervalMs.coerceIn(100, 4000).toLong()
        val job = launch {
            rated.forEachIndexed { position, player ->
                delay(step)
                revealed = position + 1
                val grade = player.grade ?: return@forEachIndexed
                if (!muted) onPlaySfx(grade)
                if (grade == GradeTier.Brilliant) {
                    val key = cardKey(player)
                    fxNonces = fxNonces + (key to (fxNonces[key] ?: 0) + 1)
                    bannerPlayer = player
                }
            }
        }
        revealJob = job
    }

    /** 还没演完就点一下：取消剩余揭晓，全员立刻亮出来。 */
    val skipReveal = {
        if (revealed < rated.size) {
            revealJob?.cancel()
            revealed = rated.size
        }
    }

    val win = record.result == MatchResult.Win
    val enemyHasData = review.enemyReviews.any { it.hasData }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        // 固定占 90% 高度：中部列表滚动、底部「编辑战绩」常驻，小屏也不会被顶出窗口
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .align(Alignment.Center)
                .fillMaxHeight(0.9f),
        ) {
            // 顶部：地图 / 模式 / 比分 / 图例 / 音效 / 关闭
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ModeIcon(mode = record.mode, size = 18.dp)
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = index.mapNames(record.mapName)?.forLanguageTag(languageTag)
                            ?: record.mapName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = index.modeConfig(record.mode)?.names?.forLanguageTag(languageTag)
                            ?: record.mode,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                record.score?.let { score ->
                    Surface(
                        color = if (win) {
                            SemanticColors.CounterGood.copy(alpha = 0.16f)
                        } else {
                            SemanticColors.CounterBad.copy(alpha = 0.16f)
                        },
                        shape = CircleShape,
                    ) {
                        Text(
                            text = score.label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFeatureSettings = "tnum",
                            ),
                            fontWeight = FontWeight.Bold,
                            color = if (win) SemanticColors.CounterGood else SemanticColors.CounterBad,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                }
                IconButton(onClick = { legendOpen = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = stringResource(R.string.review_legend_aria),
                    )
                }
                IconButton(onClick = onToggleMute) {
                    Icon(
                        imageVector = if (muted) {
                            Icons.AutoMirrored.Rounded.VolumeOff
                        } else {
                            Icons.AutoMirrored.Rounded.VolumeUp
                        },
                        contentDescription = stringResource(
                            if (muted) R.string.review_sound_off else R.string.review_sound_on,
                        ),
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.save_close),
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            // 对局总览：双色均分 + 本局出现过的档位汇总
            Overview(review = review)

            Spacer(Modifier.height(6.dp))

            // 妙手通报：挂在汇总区下方、滚动区之外，揭晓时淡入，不挤动列表
            AnimatedVisibility(
                visible = bannerPlayer != null,
                enter = fadeIn(tween(BRILLIANT_FX_MS)) +
                    slideInVertically(
                        initialOffsetY = { -it / 2 },
                        animationSpec = tween(BRILLIANT_FX_MS),
                    ),
                exit = fadeOut(tween(BRILLIANT_FX_MS)),
            ) {
                val player = bannerPlayer
                if (player != null) {
                    BrilliantBanner(
                        index = index,
                        player = player,
                        languageTag = languageTag,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    // 揭晓未完成时点列表区直接全亮（妙手角标自己的点击不落到这里）
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = skipReveal,
                    )
                    .padding(horizontal = 16.dp),
            ) {
                TeamHeader(
                    side = DraftSide.ALLY,
                    title = stringResource(R.string.review_ally_team),
                )
                review.allyReviews.forEach { player ->
                    PlayerCard(
                        index = index,
                        player = player,
                        languageTag = languageTag,
                        revealed = revealed > (revealIndexOf[cardKey(player)] ?: -1),
                        fxNonce = fxNonces[cardKey(player)] ?: 0,
                    )
                }

                Spacer(Modifier.height(8.dp))

                TeamHeader(
                    side = DraftSide.ENEMY,
                    title = stringResource(R.string.review_enemy_team),
                )
                if (enemyHasData) {
                    review.enemyReviews.forEach { player ->
                        PlayerCard(
                            index = index,
                            player = player,
                            languageTag = languageTag,
                            revealed = revealed > (revealIndexOf[cardKey(player)] ?: -1),
                            fxNonce = fxNonces[cardKey(player)] ?: 0,
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.review_enemy_empty),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }

                Spacer(Modifier.height(12.dp))
            }

            Spacer(Modifier.height(8.dp))

            Button(
                onClick = onEdit,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.review_edit))
            }

            Spacer(Modifier.height(20.dp))
        }
        }
    }

    if (legendOpen) {
        GradeLegend(onDismiss = { legendOpen = false })
    }
}

/** 卡片的稳定标识（同一英雄在同一侧不会重复）。 */
private fun cardKey(player: PlayerReview): String = "${player.side.name}-${player.brawlerId}"

/** 妙手通报条：头像 + 名称 + `!! 妙手` 胶囊，配色取评级的语义青色。 */
@Composable
private fun BrilliantBanner(
    index: MetaIndex,
    player: PlayerReview,
    languageTag: String,
) {
    val color = SemanticColors.grade(GradeTier.Brilliant)
    val brawler = index.brawlerById[player.brawlerId]
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(20.dp),
        color = color.copy(alpha = 0.12f),
        border = BorderStroke(width = 1.dp, color = color.copy(alpha = 0.5f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BrawlerAvatar(
                avatarAsset = brawler?.avatarAsset,
                contentDescription = null,
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = brawler?.names?.forLanguageTag(languageTag) ?: "#${player.brawlerId}",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Surface(color = color.copy(alpha = 0.18f), shape = CircleShape) {
                Text(
                    text = "${GradeTier.Brilliant.symbol} ${stringResource(R.string.grade_brilliant)}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = color,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun Overview(review: MatchReview) {
    val gradeSummary = remember(review) {
        GradeTier.ORDER.mapNotNull { tier ->
            val count = (review.allyReviews + review.enemyReviews).count { it.grade == tier }
            if (count == 0) null else tier to count
        }
    }
    val hasCompare = review.enemyAvgScore != null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AvgBlock(
                label = stringResource(
                    if (hasCompare) R.string.review_ally_team else R.string.review_team_avg,
                ),
                value = review.allyAvgScore,
                color = TeamColors.Ally,
                modifier = if (hasCompare) Modifier.weight(1f) else Modifier.fillMaxWidth(),
            )
            if (hasCompare) {
                Text(
                    text = "vs",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AvgBlock(
                    label = stringResource(R.string.review_enemy_team),
                    value = review.enemyAvgScore,
                    color = TeamColors.Enemy,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (gradeSummary.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            ) {
                gradeSummary.forEach { (tier, count) ->
                    val color = SemanticColors.grade(tier)
                    Surface(
                        color = color.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            GradeGlyph(tier = tier, size = 11)
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = "$count",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFeatureSettings = "tnum",
                                ),
                                color = color,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AvgBlock(
    label: String,
    value: Int?,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = color.copy(alpha = 0.10f),
        border = BorderStroke(width = 1.dp, color = color.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = color.copy(alpha = 0.8f),
            )
            Text(
                text = value?.toString() ?: "—",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFeatureSettings = "tnum",
                ),
                fontWeight = FontWeight.Bold,
                color = color,
            )
        }
    }
}

@Composable
private fun TeamHeader(side: DraftSide, title: String) {
    val color = if (side == DraftSide.ALLY) TeamColors.Ally else TeamColors.Enemy
    Row(
        modifier = Modifier.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(color, CircleShape),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = color,
        )
    }
}

/** 单名英雄的复盘卡片（数值一律是总局原值，与结算面板 1:1）。 */
@Composable
private fun PlayerCard(
    index: MetaIndex,
    player: PlayerReview,
    languageTag: String,
    revealed: Boolean,
    fxNonce: Int,
) {
    val brawler = index.brawlerById[player.brawlerId]
    val ally = player.side == DraftSide.ALLY
    val brilliant = player.grade == GradeTier.Brilliant && revealed
    val outline = if (brilliant) {
        SemanticColors.grade(GradeTier.Brilliant)
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }

    // 每人一张独立卡片：细描边 + 圆角把头像/评级与下方指标格同其他人明确隔开
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(width = 1.dp, color = outline),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrawlerAvatar(
                    avatarAsset = brawler?.avatarAsset,
                    contentDescription = null,
                    modifier = Modifier.size(38.dp),
                    shape = RoundedCornerShape(9.dp),
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = brawler?.names?.forLanguageTag(languageTag)
                                ?: "#${player.brawlerId}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (player.isSelf) {
                            Spacer(Modifier.width(4.dp))
                            Tag(
                                text = stringResource(R.string.history_self_tag),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (player.isStarPlayer) {
                            Spacer(Modifier.width(4.dp))
                            Tag(
                                text = stringResource(R.string.history_star_tag),
                                color = SemanticColors.Gold,
                                icon = Icons.Rounded.EmojiEvents,
                            )
                        }
                    }
                    player.score?.let { score ->
                        Text(
                            text = "${stringResource(R.string.review_score_label)} $score",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFeatureSettings = "tnum",
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                val grade = player.grade
                if (grade != null) {
                    GradeBadge(tier = grade, revealed = revealed, fxNonce = fxNonce)
                } else {
                    Text(
                        text = stringResource(R.string.review_no_data),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                }
            }

            val metrics = player.metrics
            if (metrics == null) {
                Text(
                    text = stringResource(R.string.review_no_data_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
                return@Column
            }

            val totals = metrics.totals
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                StatCell(
                    label = stringResource(R.string.review_kd),
                    value = metrics.displayKd ?: "—",
                    modifier = Modifier.weight(1f),
                )
                StatCell(
                    label = stringResource(R.string.review_stat_kills),
                    value = totals.kills?.toString() ?: "—",
                    gold = MetricKey.Kills in player.highlights,
                    modifier = Modifier.weight(1f),
                )
                StatCell(
                    label = stringResource(R.string.review_stat_deaths),
                    value = totals.deaths?.toString() ?: "—",
                    modifier = Modifier.weight(1f),
                )
                StatCell(
                    label = stringResource(R.string.review_stat_damage),
                    value = formatBigNumber(totals.damage, languageTag),
                    gold = MetricKey.Damage in player.highlights,
                    modifier = Modifier.weight(1f),
                )
            }

            val extras = buildList {
                totals.healing?.let {
                    add(
                        Triple(
                            stringResource(R.string.review_healing),
                            formatBigNumber(it, languageTag),
                            MetricKey.Healing in player.highlights,
                        ),
                    )
                }
                totals.damageTaken?.let {
                    add(
                        Triple(
                            stringResource(R.string.review_damage_taken),
                            formatBigNumber(it, languageTag),
                            MetricKey.DamageTaken in player.highlights,
                        ),
                    )
                }
                val kind = player.objectiveKind
                if (totals.objectiveValue != null && kind != null) {
                    add(
                        Triple(
                            stringResource(kind.labelRes),
                            if (kind.isWan) {
                                formatBigNumber(totals.objectiveValue, languageTag)
                            } else {
                                totals.objectiveValue.toString()
                            },
                            MetricKey.Objective in player.highlights,
                        ),
                    )
                }
            }

            if (extras.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    extras.forEach { (label, value, gold) ->
                        StatCell(
                            label = label,
                            value = value,
                            gold = gold,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            val damageShare = metrics.damageShare
            val killShare = metrics.killShare
            if (damageShare != null && killShare != null) {
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "${stringResource(R.string.review_dmg_share)} ${(damageShare * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "${stringResource(R.string.review_kill_share)} ${(killShare * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun Tag(
    text: String,
    color: Color,
    icon: ImageVector? = null,
) {
    Surface(color = color.copy(alpha = 0.16f), shape = CircleShape) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(9.dp),
                )
                Spacer(Modifier.width(2.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 9.sp,
                color = color,
            )
        }
    }
}

/** 一个指标格：上小字标签、下数值；[gold] = 全场最高（金标）。 */
@Composable
private fun StatCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    gold: Boolean = false,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(
                if (gold) {
                    SemanticColors.Gold.copy(alpha = 0.10f)
                } else {
                    MaterialTheme.colorScheme.surface
                },
            )
            .padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            fontSize = 8.5.sp,
            lineHeight = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (gold) SemanticColors.Gold else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
            fontSize = 12.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (gold) SemanticColors.Gold else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * 评级角标：方块里只放符号，名称交给右上角的评级说明弹窗。
 *
 * 揭晓动画逐项还原旧版 Web 的 `grade-pop`：缩放 / 倾斜 / 不透明度三条
 * [Animatable] 并行驱动 [graphicsLayer]，0.4 倍 -10° 起、60% 到 1.14 倍 3°、
 * 340ms 落到 1 倍 0°，全程 cubic-bezier(0.2, 0.9, 0.3, 1.35)。
 * 音效由父级在揭晓当帧触发，与旧版一致。
 */
@Composable
private fun GradeBadge(tier: GradeTier, revealed: Boolean, fxNonce: Int) {
    val color = SemanticColors.grade(tier)
    val brilliant = tier == GradeTier.Brilliant
    val containerColor by animateColorAsState(
        targetValue = if (revealed) color.copy(alpha = 0.16f) else Color.Transparent,
        animationSpec = tween(REVEAL_BADGE_MS, easing = FastOutSlowInEasing),
        label = "gradeBadgeContainer",
    )
    val borderColor by animateColorAsState(
        targetValue = if (revealed) color.copy(alpha = 0.6f) else Color.Transparent,
        animationSpec = tween(REVEAL_BADGE_MS, easing = FastOutSlowInEasing),
        label = "gradeBadgeBorder",
    )

    val stampScale = remember { Animatable(0.4f) }
    val stampTilt = remember { Animatable(-10f) }
    val stampAlpha = remember { Animatable(0f) }
    LaunchedEffect(revealed) {
        if (!revealed) {
            stampScale.snapTo(0.4f)
            stampTilt.snapTo(-10f)
            stampAlpha.snapTo(0f)
            return@LaunchedEffect
        }
        // 从旧版 0% 关键帧起播，动画结束后停在 100% 状态（fill-mode both）
        stampScale.snapTo(0.4f)
        stampTilt.snapTo(-10f)
        stampAlpha.snapTo(0f)
        launch {
            stampScale.animateTo(
                targetValue = 1f,
                animationSpec = keyframes {
                    durationMillis = GRADE_POP_MS
                    0.4f at 0 using GradePopEasing
                    1.14f at GRADE_POP_OVERSHOOT_MS using GradePopEasing
                    1f at GRADE_POP_MS
                },
            )
        }
        launch {
            stampTilt.animateTo(
                targetValue = 0f,
                animationSpec = keyframes {
                    durationMillis = GRADE_POP_MS
                    -10f at 0 using GradePopEasing
                    3f at GRADE_POP_OVERSHOOT_MS using GradePopEasing
                    0f at GRADE_POP_MS
                },
            )
        }
        launch {
            stampAlpha.animateTo(
                targetValue = 1f,
                animationSpec = keyframes {
                    durationMillis = GRADE_POP_MS
                    0f at 0 using GradePopEasing
                    1f at GRADE_POP_OVERSHOOT_MS using GradePopEasing
                    1f at GRADE_POP_MS
                },
            )
        }
    }

    // 妙手专属外圈波纹：父级在揭晓当帧递增 fxNonce，这里直接起播
    val ripple = remember { Animatable(0f) }
    LaunchedEffect(brilliant, revealed, fxNonce) {
        if (!brilliant || !revealed) return@LaunchedEffect
        ripple.snapTo(0f)
        ripple.animateTo(1f, tween(BRILLIANT_FX_MS, easing = FastOutSlowInEasing))
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(width = 1.dp, color = borderColor),
    ) {
        Box(
            modifier = Modifier.size(38.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (brilliant) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            val progress = ripple.value
                            scaleX = 1f + progress * 0.55f
                            scaleY = 1f + progress * 0.55f
                            alpha = (1f - progress) * stampAlpha.value
                        }
                        .border(
                            width = 2.dp,
                            color = color.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(10.dp),
                        ),
                )
            }
            Box(
                modifier = Modifier.graphicsLayer {
                    scaleX = stampScale.value
                    scaleY = stampScale.value
                    rotationZ = stampTilt.value
                    alpha = stampAlpha.value
                },
            ) {
                GradeGlyph(tier = tier, size = 18)
            }
        }
    }
}

/** 评级符号。`📖` 用书本图标而不是 emoji——小角标里 emoji 又糊又跳。 */
@Composable
private fun GradeGlyph(tier: GradeTier, size: Int) {
    val color = SemanticColors.grade(tier)
    if (tier == GradeTier.Book) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.MenuBook,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size((size - 2).dp),
        )
        return
    }
    Text(
        text = tier.symbol,
        fontSize = size.sp,
        lineHeight = (size + 2).sp,
        fontWeight = FontWeight.Black,
        color = color,
    )
}

/** 评级说明弹窗：9 档符号 → 名称，一行一档，不再附解释。 */
@Composable
private fun GradeLegend(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.review_legend_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                GradeTier.ORDER.forEach { tier ->
                    val color = SemanticColors.grade(tier)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(color.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            GradeGlyph(tier = tier, size = 13)
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(tier.labelRes),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
