package com.brawldraft.assistant.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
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

/** 五列网格的列数：与屏蔽英雄页、BP 英雄池的稀有度分区保持一致。 */
private const val ALIAS_COLUMNS = 5

/** 格子间隙：与屏蔽英雄页同宽，两个页面切换不会有视觉跳动。 */
private val TileGap = 6.dp

/** 单条别名的字符上限。 */
private const val MAX_ALIAS_LENGTH = 20

/** 单个英雄可添加的别名条数上限。 */
private const val MAX_ALIASES = 10

/**
 * 自定义别名二级页（`settings/custom_alias`）。
 *
 * 骨架与「屏蔽英雄」页一致：顶部返回 + 大标题 + 右侧信息按钮、一句副标题、
 * 统计卡、职业筛选 + 搜索框，下面是按稀有度分区的五列网格。点格子打开别名
 * 编辑面板，增删立即写入 [com.brawldraft.assistant.data.CustomAliasRepository]。
 */
@Composable
fun CustomAliasScreen(
    index: MetaIndex?,
    aliases: Map<Int, List<String>>,
    onAddAlias: (Int, String) -> Unit,
    onRemoveAlias: (Int, String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var classFilter by rememberSaveable { mutableStateOf<BrawlerClass?>(null) }
    var infoVisible by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<Int?>(null) }

    val all = remember(index) { index?.brawlers?.sortedBy { it.id }.orEmpty() }
    val filtered = remember(all, classFilter, query, aliases) {
        all.filter { brawler ->
            val matchesClass = classFilter == null || brawler.brawlerClass == classFilter
            matchesClass &&
                BrawlerSearch.matches(brawler, query, aliases[brawler.id].orEmpty())
        }
    }
    // 初始档并入稀有档（与建池同规则），空分区不渲染
    val sections = remember(filtered) {
        Rarity.ORDER.filter { it != Rarity.Common }.mapNotNull { rarity ->
            val items = filtered.filter { Rarity.sectionOf(it.id) == rarity }
            items.takeIf { it.isNotEmpty() }?.let { rarity to it }
        }
    }
    val totalAliases = remember(aliases) { aliases.values.sumOf { it.size } }

    SettingsPage(
        title = stringResource(R.string.settings_custom_alias),
        onBack = onBack,
        modifier = modifier,
        actions = {
            IconButton(onClick = { infoVisible = true }) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = stringResource(R.string.custom_alias_info),
                )
            }
        },
    ) {
        Text(
            text = stringResource(R.string.custom_alias_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 4.dp),
        )

        SettingsGroup {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.custom_alias_total, totalAliases),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                    )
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
                text = stringResource(R.string.custom_alias_empty),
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
                val tileWidth = (maxWidth - 24.dp - 20.dp - (TileGap * (ALIAS_COLUMNS - 1))) /
                    ALIAS_COLUMNS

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
                                    items.chunked(ALIAS_COLUMNS).forEach { row ->
                                        Row(horizontalArrangement = Arrangement.spacedBy(TileGap)) {
                                            row.forEach { brawler ->
                                                AliasTile(
                                                    brawler = brawler,
                                                    aliasCount = aliases[brawler.id]?.size ?: 0,
                                                    width = tileWidth,
                                                    onClick = { editingId = brawler.id },
                                                )
                                            }
                                            repeat(ALIAS_COLUMNS - row.size) {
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

    if (infoVisible) {
        AlertDialog(
            onDismissRequest = { infoVisible = false },
            title = { Text(stringResource(R.string.settings_custom_alias)) },
            text = { Text(stringResource(R.string.custom_alias_info_body)) },
            confirmButton = {
                TextButton(onClick = { infoVisible = false }) {
                    Text(stringResource(R.string.action_ok))
                }
            },
        )
    }

    val editing = editingId?.let { id -> index?.brawlerById?.get(id) }
    if (editing != null) {
        AliasEditorSheet(
            brawler = editing,
            aliases = aliases[editing.id].orEmpty(),
            onAdd = { alias -> onAddAlias(editing.id, alias) },
            onRemove = { alias -> onRemoveAlias(editing.id, alias) },
            onDismiss = { editingId = null },
        )
    }
}

/** 单个英雄格：头像 + 名称 + 已添加数量角标，点击打开别名编辑面板。 */
@Composable
private fun AliasTile(
    brawler: Brawler,
    aliasCount: Int,
    width: Dp,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(width)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            BrawlerAvatar(
                avatarAsset = brawler.avatarAsset,
                contentDescription = null,
                modifier = Modifier.size(width - 8.dp),
                shape = RoundedCornerShape(8.dp),
            )
            if (aliasCount > 0) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(16.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = aliasCount.toString(),
                            style = LocalTextStyle.current.copy(
                                fontSize = 9.sp,
                                lineHeight = 9.sp,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum",
                            ),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(2.dp))

        Text(
            text = brawler.names.zhCN,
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

/**
 * 别名编辑底部面板。
 *
 * 输入即校验：空值、重复、已满 [MAX_ALIASES] 条时添加按钮不可用；输入框截断到
 * [MAX_ALIAS_LENGTH] 字符。添加与删除都直接回调上层写 DataStore，面板里的列表
 * 由 `aliases` 参数随 Flow 更新，不在本地留副本。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AliasEditorSheet(
    brawler: Brawler,
    aliases: List<String>,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    // 跳过半展开：面板内容随别名条数变高变矮，停在半高会让输入框被键盘顶走
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var draft by rememberSaveable(brawler.id) { mutableStateOf("") }
    var pendingDelete by rememberSaveable { mutableStateOf<String?>(null) }

    val trimmed = draft.trim()
    val atLimit = aliases.size >= MAX_ALIASES
    val canAdd = trimmed.isNotEmpty() && !atLimit && trimmed !in aliases

    fun submit() {
        if (!canAdd) return
        onAdd(trimmed)
        draft = ""
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrawlerAvatar(
                    avatarAsset = brawler.avatarAsset,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                    shape = RoundedCornerShape(10.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = brawler.names.zhCN,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.custom_alias_count, aliases.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(MAX_ALIAS_LENGTH) },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(stringResource(R.string.custom_alias_input_hint)) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.extraLarge,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                )
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(onClick = { submit() }, enabled = canAdd) {
                    Text(stringResource(R.string.custom_alias_add))
                }
            }

            if (atLimit) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.custom_alias_limit, MAX_ALIASES),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(16.dp))

            if (aliases.isEmpty()) {
                Text(
                    text = stringResource(R.string.custom_alias_empty_sheet),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    aliases.forEach { alias ->
                        AliasChip(
                            alias = alias,
                            onLongClick = { pendingDelete = alias },
                        )
                    }
                }
            }
        }
    }

    pendingDelete?.let { alias ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.custom_alias_delete_title)) },
            text = { Text(stringResource(R.string.custom_alias_delete_message, alias)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRemove(alias)
                        pendingDelete = null
                    },
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

/**
 * 别名标签：长按删除。
 *
 * Material3 的 chip 没有 `onLongClick` 槽位，而外挂 `combinedClickable` 会被 chip
 * 内部的点击手势先消费掉按下事件，所以这里用 `Surface` + `combinedClickable`
 * 组一个 chip 形态的标签，配色与内距跟 M3 chip 对齐。
 */
@Composable
private fun AliasChip(
    alias: String,
    onLongClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier
            .clip(CircleShape)
            .combinedClickable(onClick = {}, onLongClick = onLongClick),
    ) {
        Text(
            text = alias,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}
