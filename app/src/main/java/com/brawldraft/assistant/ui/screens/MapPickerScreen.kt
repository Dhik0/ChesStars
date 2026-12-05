package com.brawldraft.assistant.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.brawldraft.assistant.R
import com.brawldraft.assistant.data.engine.MetaIndex
import com.brawldraft.assistant.data.model.MapConfig
import com.brawldraft.assistant.ui.image.MapThumb
import com.brawldraft.assistant.ui.image.ModeIcon
import com.brawldraft.assistant.ui.theme.SemanticColors
import com.brawldraft.assistant.ui.window.LocalIsLandscapeWindow

/**
 * 模式展开 / 收起的时长。
 *
 * 展开比收起慢 40ms：展开是「我要看内容」，值得多看几帧；收起是「我走了」，
 * 越快越好。两者都压在 220ms 以内，连点同一个模式行不会排出一串待播动画。
 */
private const val EXPAND_MS = 220
private const val EXPAND_FADE_MS = 200
private const val COLLAPSE_MS = 180
private const val COLLAPSE_FADE_MS = 140

/**
 * 选择地图页（独立页面，不是浮层）。
 *
 * 布局是**一二级折叠**：一级按游戏模式分组（图标 + 模式名 + 地图数量 + 展开箭头），
 * 点标题展开该模式下的全部地图；二级是地图网格（缩略图 + 译名 + 样本量）。
 * 默认全部收起——用户点某个模式行时才展开该模式下的地图列表。
 *
 * [onBack] 为空表示这是应用首屏（尚未建局），此时不显示返回按钮。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapPickerScreen(
    index: MetaIndex,
    currentMap: String,
    languageTag: String,
    onSelect: (MapConfig) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    /** 展开状态（多开，非手风琴）：用户可以同时摊开几个模式对比着看。 */
    var openModes by rememberSaveable { mutableStateOf(emptySet<String>()) }
    val listState = rememberLazyListState()

    val grouped = remember(index) {
        SemanticColors.MODE_ORDER.mapNotNull { mode ->
            val items = index.mapConfigs.filter { it.mode == mode }
            if (items.isEmpty()) null else mode to items
        }
    }

    PageSurface(modifier = modifier) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 列数只看窗口宽高比：小窗横屏同样排三列，不要求绝对宽度够 600dp
            val columns = if (LocalIsLandscapeWindow.current) 3 else 2
            Column(modifier = Modifier.fillMaxSize()) {
                TopAppBar(
                title = { Text(stringResource(R.string.picker_title)) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.action_back),
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                grouped.forEach { (mode, maps) ->
                    // 模式行与它的地图网格必须是**同一个 item**：展开动画靠
                    // `AnimatedVisibility` 改变内容高度，而 LazyColumn 只能看到 item 的
                    // 测量结果。拆成两个 item 的话，网格项是凭空出现 / 消失的，
                    // 高度补间根本没机会发生。
                    item(key = "group-$mode", contentType = "modeGroup") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            ModeGroupRow(
                                mode = mode,
                                label = index.modeConfig(mode)?.names?.forLanguageTag(languageTag) ?: mode,
                                count = maps.size,
                                open = mode in openModes,
                                onClick = {
                                    openModes = if (mode in openModes) openModes - mode else openModes + mode
                                },
                            )
                            AnimatedVisibility(
                                visible = mode in openModes,
                                enter = expandVertically(
                                    animationSpec = tween(EXPAND_MS, easing = FastOutSlowInEasing),
                                    expandFrom = Alignment.Top,
                                ) + fadeIn(tween(EXPAND_FADE_MS, easing = FastOutSlowInEasing)),
                                exit = shrinkVertically(
                                    animationSpec = tween(COLLAPSE_MS, easing = FastOutSlowInEasing),
                                    shrinkTowards = Alignment.Top,
                                ) + fadeOut(tween(COLLAPSE_FADE_MS, easing = FastOutSlowInEasing)),
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    maps.chunked(columns).forEach { row ->
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            row.forEach { map ->
                                                MapCard(
                                                    map = map,
                                                    label = map.names.forLanguageTag(languageTag),
                                                    games = index.mapByName[map.name]?.totalGames
                                                        ?: map.totalGames,
                                                    selected = map.name == currentMap,
                                                    onClick = { onSelect(map) },
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                            // 单数行补一个空位，避免最后一张卡被拉成整行宽
                                            repeat(columns - row.size) {
                                                Spacer(Modifier.weight(1f))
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
}

/** 一级：整行分段卡片，只留柔和模式色蒙版，没有左侧竖条。 */
@Composable
private fun ModeGroupRow(
    mode: String,
    label: String,
    count: Int,
    open: Boolean,
    onClick: () -> Unit,
) {
    val accent = SemanticColors.mode(mode)
    // 箭头跟着网格一起转：和高度补间同一条曲线、同一个时长，两者不会各转各的
    val arrowRotation by animateFloatAsState(
        targetValue = if (open) 180f else 0f,
        animationSpec = tween(EXPAND_MS, easing = FastOutSlowInEasing),
        label = "modeArrowRotation",
    )
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Box(modifier = Modifier.background(accent.copy(alpha = 0.08f))) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ModeIcon(mode = mode, size = 30.dp)
                Spacer(Modifier.width(12.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "$count",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.5f))
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                )
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.rotate(arrowRotation),
                )
            }
        }
    }
}

/** 二级：地图卡片（整张竖向地图按原比例完整显示 + 译名 + 样本量）。 */
@Composable
private fun MapCard(
    map: MapConfig,
    label: String,
    /**
     * 样本量。**必须由调用方从 `brawl_meta.json` 的 `maps[].total_games` 传入**：
     * `MapConfig`（`assets/data/maps.json`）里的 `total_games` 是一份静态旧快照，
     * 与元数据不同步，直接用它会出现「总场次 941 万、单图只有 15 万」的矛盾。
     */
    games: Long,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            },
        ),
        border = if (selected) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
        } else {
            null
        },
    ) {
        Column {
            MapThumb(
                mapName = map.name,
                mode = map.mode,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp),
                contentScale = ContentScale.Fit,
                iconSize = 24.dp,
            )
            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (selected) {
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = map.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(R.string.common_games, games),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
