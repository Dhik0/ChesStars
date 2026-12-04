package com.brawldraft.assistant.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.brawldraft.assistant.R
import com.brawldraft.assistant.data.engine.BrawlerSearch
import com.brawldraft.assistant.data.engine.MetaIndex
import com.brawldraft.assistant.data.model.Brawler
import com.brawldraft.assistant.data.model.BrawlerClass
import com.brawldraft.assistant.data.model.Rarity
import com.brawldraft.assistant.ui.image.BrawlerAvatar
import com.brawldraft.assistant.ui.screens.draft.DraftFilterSection
import com.brawldraft.assistant.ui.screens.draft.PoolSectionHeader
import com.brawldraft.assistant.ui.screens.draft.luminanceIsDark
import com.brawldraft.assistant.ui.theme.SemanticColors

/** 五列网格的列数：与 BP 英雄池的稀有度分区保持一致。 */
private const val BLOCKED_COLUMNS = 5

/** 格子间隙：与 `DraftScreen` 的稀有度网格同宽，切页面不会有视觉跳动。 */
private val TileGap = 6.dp

/**
 * 屏蔽英雄二级页（`settings/blocked`）。
 *
 * 沿用旧版「批量屏蔽」的形态：搜索 + 职业筛选 + 稀有度分区，点一下即切换并落盘。
 * 这里列的是**全部英雄**（不受屏蔽状态影响），否则屏蔽完就再也找不到取消入口了。
 */
@Composable
fun BlockedBrawlersScreen(
    index: MetaIndex?,
    blockedIds: Set<Int>,
    customAliases: Map<Int, List<String>>,
    languageTag: String,
    onBlockedIdsChange: (Set<Int>) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var classFilter by rememberSaveable { mutableStateOf<BrawlerClass?>(null) }

    val all = remember(index) { index?.brawlers?.sortedBy { it.id }.orEmpty() }
    val filtered = remember(all, classFilter, query, customAliases) {
        all.filter { brawler ->
            val matchesClass = classFilter == null || brawler.brawlerClass == classFilter
            matchesClass &&
                BrawlerSearch.matches(brawler, query, customAliases[brawler.id].orEmpty())
        }
    }
    // 初始档并入稀有档（与建池同规则），空分区不渲染
    val sections = remember(filtered) {
        Rarity.ORDER.filter { it != Rarity.Common }.mapNotNull { rarity ->
            val items = filtered.filter { Rarity.sectionOf(it.id) == rarity }
            items.takeIf { it.isNotEmpty() }?.let { rarity to it }
        }
    }

    fun toggle(id: Int) {
        onBlockedIdsChange(if (id in blockedIds) blockedIds - id else blockedIds + id)
    }

    SettingsPage(
        title = stringResource(R.string.settings_blocked),
        onBack = onBack,
        modifier = modifier,
    ) {
        Text(
            text = stringResource(R.string.settings_blocked_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 4.dp),
        )

        SettingsGroup {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.settings_blocked_count, blockedIds.size),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { onBlockedIdsChange(emptySet()) },
                        enabled = blockedIds.isNotEmpty(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.settings_blocked_clear))
                    }
                }
            }
        }

        DraftFilterSection(
            selectedClass = classFilter,
            onSelectClass = { classFilter = it },
            query = query,
            onQueryChange = { query = it },
        )

        if (sections.isEmpty()) {
            Text(
                text = stringResource(R.string.settings_blocked_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 32.dp),
            )
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val isDark = MaterialTheme.colorScheme.surface.luminanceIsDark()
                // 扣掉卡片左右外距 24dp、卡片内距 20dp 与 4 道 6dp 间隙
                val tileWidth = (maxWidth - 24.dp - 20.dp - (TileGap * (BLOCKED_COLUMNS - 1))) /
                    BLOCKED_COLUMNS

                Column {
                    sections.forEach { (rarity, items) ->
                        val rarityColor = SemanticColors.forSurface(
                            color = SemanticColors.rarity(rarity),
                            isDark = isDark,
                        )
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = rarityColor.copy(alpha = 0.08f),
                            ),
                            border = BorderStroke(1.dp, rarityColor.copy(alpha = 0.24f)),
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                PoolSectionHeader(
                                    title = stringResource(rarity.labelRes),
                                    color = rarityColor,
                                    count = items.size,
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    items.chunked(BLOCKED_COLUMNS).forEach { row ->
                                        Row(horizontalArrangement = Arrangement.spacedBy(TileGap)) {
                                            row.forEach { brawler ->
                                                BlockedTile(
                                                    brawler = brawler,
                                                    selected = brawler.id in blockedIds,
                                                    languageTag = languageTag,
                                                    width = tileWidth,
                                                    onToggle = { toggle(brawler.id) },
                                                )
                                            }
                                            repeat(BLOCKED_COLUMNS - row.size) {
                                                Spacer(Modifier.width(tileWidth))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 单个英雄格：点一下切换屏蔽状态。
 *
 * 选中态用主题色描边 + 容器底色 + 右上角对勾，头像压暗——三处同时变化，
 * 滚动时不用逐格辨认边框也能看清哪些已经屏蔽。
 */
@Composable
private fun BlockedTile(
    brawler: Brawler,
    selected: Boolean,
    languageTag: String,
    width: Dp,
    onToggle: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    val accent = MaterialTheme.colorScheme.primary

    Column(
        modifier = Modifier
            .width(width)
            .clip(shape)
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                } else {
                    Color.Transparent
                },
            )
            .border(
                width = 1.dp,
                color = if (selected) accent else Color.Transparent,
                shape = shape,
            )
            .clickable(onClick = onToggle)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            BrawlerAvatar(
                avatarAsset = brawler.avatarAsset,
                contentDescription = null,
                modifier = Modifier
                    .size(width - 8.dp)
                    .alpha(if (selected) 0.6f else 1f),
                shape = RoundedCornerShape(8.dp),
            )
            if (selected) {
                Surface(
                    shape = CircleShape,
                    color = accent,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(14.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.padding(2.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(2.dp))

        Text(
            text = brawler.names.forLanguageTag(languageTag),
            fontSize = 10.sp,
            lineHeight = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
