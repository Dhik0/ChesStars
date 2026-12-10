package com.brawldraft.assistant.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SportsKabaddi
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.brawldraft.assistant.BuildConfig
import com.brawldraft.assistant.R
import com.brawldraft.assistant.ui.components.fastVerticalScroll
import com.brawldraft.assistant.data.engine.ActiveKind
import com.brawldraft.assistant.data.engine.ActiveSlot
import com.brawldraft.assistant.data.engine.BrawlerSearch
import com.brawldraft.assistant.data.engine.Candidate
import com.brawldraft.assistant.data.engine.CounterLight
import com.brawldraft.assistant.data.engine.DraftPhase
import com.brawldraft.assistant.data.engine.DraftScoring
import com.brawldraft.assistant.data.engine.DraftSide
import com.brawldraft.assistant.data.engine.DraftState
import com.brawldraft.assistant.data.engine.MetaIndex
import com.brawldraft.assistant.data.engine.SlotPickNumbers
import com.brawldraft.assistant.data.engine.TEAM_SLOTS
import com.brawldraft.assistant.data.engine.TOP_PICK_COUNT
import com.brawldraft.assistant.data.engine.banCount
import com.brawldraft.assistant.data.engine.bannedIds
import com.brawldraft.assistant.data.engine.buildBrawlerPool
import com.brawldraft.assistant.data.engine.rankMap
import com.brawldraft.assistant.data.model.AppSettings
import com.brawldraft.assistant.data.model.BrawlerClass
import com.brawldraft.assistant.data.model.DraftGrade
import com.brawldraft.assistant.data.model.GradeTier
import com.brawldraft.assistant.data.model.MatchRecord
import com.brawldraft.assistant.ui.currentLanguageTag
import com.brawldraft.assistant.ui.debug.WindowDiagnosticsOverlay
import com.brawldraft.assistant.ui.image.MapThumb
import com.brawldraft.assistant.ui.image.ModeIcon
import com.brawldraft.assistant.ui.localizedTierLabel
import com.brawldraft.assistant.ui.orientation.FullscreenLandscapeController
import com.brawldraft.assistant.ui.screens.draft.BanCaptureSheet
import com.brawldraft.assistant.ui.screens.draft.CaptureMode
import com.brawldraft.assistant.ui.screens.draft.BanCell
import com.brawldraft.assistant.ui.screens.draft.BrawlerTile
import com.brawldraft.assistant.ui.screens.draft.BreakdownSheet
import com.brawldraft.assistant.ui.screens.draft.DraftCompleteBlock
import com.brawldraft.assistant.ui.screens.draft.DraftFilterSection
import com.brawldraft.assistant.ui.screens.draft.DraftSession
import com.brawldraft.assistant.ui.screens.draft.DraftSlot
import com.brawldraft.assistant.ui.screens.draft.MatchupSheet
import com.brawldraft.assistant.ui.screens.draft.PoolSectionHeader
import com.brawldraft.assistant.ui.screens.draft.SlotCell
import com.brawldraft.assistant.ui.screens.draft.luminanceIsDark
import com.brawldraft.assistant.ui.screens.draft.sideColor
import com.brawldraft.assistant.ui.screens.draft.visibleScore
import com.brawldraft.assistant.ui.screens.draft.toMatchRecord
import com.brawldraft.assistant.ui.screens.history.MatchSaveSheet
import com.brawldraft.assistant.ui.theme.SemanticColors

/** 底部操作台与推荐卡的高度补间时长。与槽位微交互同一档节奏，不超过 250ms。 */
private const val OPERATING_BAR_RESIZE_MS = 220

/** Ban 行节奏：组内槽位间距 / 分割线两侧留白。 */
private val BAN_CELL_GAP = 4.dp
private val BAN_GROUP_GAP = 8.dp

/** 横屏左栏的槽位行高：固定 40dp，不参与等分，配合左栏整体滚动。 */
private val LANDSCAPE_SLOT_HEIGHT = 40.dp

/**
 * BP 选人界面。
 *
 * 版面自上而下：地图卡（返回按钮嵌在卡内右下角，随英雄池一起滚走）→ 英雄池（可滚）→
 * 底部操作台（固定）。操作台承担旧版 `DraftBar` 的全部职责：Ban 行、双方各 3 个槽位、
 * 撤回 / 重置。
 *
 * 未选先手方时英雄池**照常完整展示**（推荐区 / 筛选 / 搜索 / 稀有度分区全部可用，
 * 长按看对位也不受影响），只是点击英雄格子不会落子；底部操作台此时换成
 * 「蓝先 / 红先」两个大按钮，引擎侧 [com.brawldraft.assistant.data.engine.applyPick]
 * 同样有一道保险。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DraftScreen(
    index: MetaIndex,
    session: DraftSession,
    settings: AppSettings,
    fullscreenLandscape: FullscreenLandscapeController,
    /** 根布局实测的窗口横竖判定；横屏双栏 / 竖屏单栏只由它决定。 */
    isLandscapeWindow: Boolean,
    records: List<MatchRecord>,
    customAliases: Map<Int, List<String>>,
    dataDate: String?,
    onBack: () -> Unit,
    onOpenMapPicker: () -> Unit,
    onPlayReviewSfx: (GradeTier) -> Unit,
    onSaveMatch: (MatchRecord) -> Unit,
    onShowMessage: (String) -> Unit,
    diagnosticsVisible: Boolean,
    onDismissDiagnostics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val languageTag = currentLanguageTag(settings.language)
    val state = session.state
    val context = session.context()
    // 场上没有任何 Pick 时才退回静态本图分；一旦有人亮牌，卡片、排序、色档都跟动态分走。
    val hasPicks = state.ally.isNotEmpty() || state.enemy.isNotEmpty()

    var classFilter by rememberSaveable { mutableStateOf<BrawlerClass?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var matchupId by rememberSaveable { mutableStateOf<Int?>(null) }
    var breakdownId by rememberSaveable { mutableStateOf<Int?>(null) }

    var recordedSessionId by rememberSaveable { mutableStateOf<String?>(null) }
    var saveSheetOpen by rememberSaveable { mutableStateOf(false) }
    /** 截图识别弹层的目标：null = 关闭，BAN / PICK 由操作台上两个按钮决定 */
    var captureMode by rememberSaveable { mutableStateOf<CaptureMode?>(null) }

    // rememberLazyListState 内部走 rememberSaveable：旋转后英雄池滚动位置不丢。
    val poolListState = rememberLazyListState()

    /** 暂存成功的提示语：走应用级 Snackbar，不额外占一块常驻区域。 */
    val stagedHint = stringResource(R.string.draft_stage_saved)

    /** 全量候选（Ban 阶段是 Ban 推荐，Pick 阶段是 Pick 推荐）。 */
    val candidates = remember(index, context) {
        DraftScoring.recommend(index = index, context = context, limit = 200)
    }

    // 引擎已按动态分排好有 Pick 的场景；无 Pick 时改用静态本图分重排，
    // 让「高优先推荐」与卡片上的数字保持同一口径。
    val orderedCandidates = remember(candidates, hasPicks) {
        if (hasPicks) {
            candidates
        } else {
            candidates.sortedWith(
                compareByDescending<Candidate> { it.hasData }
                    .thenByDescending { it.visibleScore(false) },
            )
        }
    }

    /**
     * 个人屏蔽名单：只影响己方选人阶段的顶部推荐栏，全英雄池照常完整。
     *
     * 纯展示层过滤——算分、Ban 顺位、已存战绩都不经过这里；集合为空时
     * 推荐区就是原来的 `pool.top`，行为与未引入该功能时完全一致。
     */
    val blockedIds = settings.blockedBrawlerIds

    val filtered = remember(orderedCandidates, classFilter, query, index, customAliases) {
        orderedCandidates.filter { candidate ->
            val brawler = index.brawlerById[candidate.id]
            val matchesClass = classFilter == null || brawler?.brawlerClass == classFilter
            matchesClass &&
                BrawlerSearch.matches(brawler, query, customAliases[candidate.id].orEmpty())
        }
    }

    val pool = remember(filtered) { buildBrawlerPool(filtered) }

    /**
     * 己方选人阶段：只有这一阶段的推荐栏会过滤个人屏蔽。
     *
     * 沿用旧版语义——屏蔽是个人口味，不能让人因此漏掉高威胁 Ban 位，
     * 也不能让敌方选人 / 手动录入时点不到英雄，所以 Ban 推荐与全英雄池都不受影响。
     */
    val allyPickPhase = state.active.kind == ActiveKind.ALLY

    /**
     * 顶部推荐区：己方选人阶段剔除个人屏蔽，并从后面的高分英雄**顺位补齐**
     * 原定数量（`filtered` 已按推荐分降序，直接截断即可）。
     * 纯展示层过滤，算分引擎与排序一行未改；集合为空时就是 `pool.top` 本身。
     */
    val topPicks = remember(pool, filtered, blockedIds, allyPickPhase) {
        if (!allyPickPhase || blockedIds.isEmpty()) {
            pool.top
        } else {
            filtered.filterNot { it.id in blockedIds }.take(TOP_PICK_COUNT)
        }
    }
    val ranks = remember(orderedCandidates) { rankMap(orderedCandidates) }

    val complete = session.isComplete()

    /** 本局是否已经落过战绩（id 就是 sessionId，天然幂等）。 */
    val savedRecord = records.firstOrNull { it.id == session.sessionId }

    // 本局只计一次数、只响一次；**不自动写战绩**——记录是用户显式动作
    // （旧版同样是「保存到历史对局」按钮），避免战绩页被没打完的局塞满待补录。
    LaunchedEffect(complete) {
        if (!complete) return@LaunchedEffect
        val currentGrade = DraftGrade.average(session.allyScores()) ?: return@LaunchedEffect
        if (recordedSessionId != session.sessionId) {
            recordedSessionId = session.sessionId
            onPlayReviewSfx(currentGrade.tier)
        }
    }

    val mapLabel = index.mapNames(state.mapName)?.forLanguageTag(languageTag) ?: state.mapName
    // 场次以 brawl_meta 为准：`mapConfigs`（assets/data/maps.json）的 totalGames 是
    // 静态旧快照，和元数据不同步，会显示成「单图 15 万、总计 941 万」。
    val mapGames = index.mapByName[state.mapName]?.totalGames
        ?: index.mapConfigs.firstOrNull { it.name == state.mapName }?.totalGames
        ?: 0L

    /** 英雄池：竖屏固定 5 列，横屏按右栏宽度自适应 4~6 列。 */
    @Composable
    fun PoolList(poolWidth: Dp, landscape: Boolean) {
        val columns = if (landscape) {
            ((poolWidth - 44.dp) / 72.dp).toInt().coerceIn(3, 6)
        } else {
            5
        }
        // 卡片左右外距 24dp、卡片内距 20dp、列间隙 6dp
        val tileWidth = (poolWidth - 44.dp - 6.dp * (columns - 1)) / columns
        val topColumns = if (landscape) {
            ((poolWidth - 64.dp) / 72.dp).toInt().coerceIn(2, 6)
        } else {
            4
        }
        // 横屏推荐区额外扣掉列表 24dp + 卡片 24dp + 内距 16dp；竖屏沿用原尺寸
        val topTileWidth = if (landscape) {
            (poolWidth - 64.dp - 4.dp * (topColumns - 1)) / topColumns
        } else {
            (poolWidth - 24.dp - 16.dp - 12.dp) / 4
        }
        val isDark = MaterialTheme.colorScheme.surface.luminanceIsDark()

        LazyColumn(
            state = poolListState,
            modifier = Modifier.fillMaxSize(),
            // 状态栏避让已由页面根部的 safeDrawing 统一处理，这里不再重复加内距
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            // 横屏地图信息只在左栏顶部出现一次，右栏不再重复地图卡与返回按钮
            if (!landscape) {
                item(key = "map", contentType = "map") {
                    MapHeaderCard(
                        mapName = state.mapName,
                        mode = state.mode,
                        label = mapLabel,
                        modeLabel = index.modeConfig(state.mode)?.names?.forLanguageTag(languageTag)
                            ?: state.mode,
                        tierLabel = index.meta.minTierLabel,
                        games = mapGames,
                        dataDate = dataDate,
                        fullscreenLandscape = fullscreenLandscape,
                        onOpenMap = onOpenMapPicker,
                        onBack = onBack,
                    )
                }
            }

            if (complete) {
                item(key = "complete", contentType = "complete") {
                    Box(
                        modifier = Modifier
                            .fillParentMaxHeight()
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        DraftCompleteBlock(
                            recorded = savedRecord != null,
                            onStage = {
                                onSaveMatch(session.toMatchRecord(existing = savedRecord))
                                onShowMessage(stagedHint)
                            },
                            onRecord = { saveSheetOpen = true },
                        )
                    }
                }
            } else {
                if (state.active.kind == ActiveKind.BAN) {
                    item(key = "emptyBan", contentType = "emptyBan") {
                        EmptyBanEntry(
                            enabled = state.firstPick != null,
                            onClick = { session.placeEmptyBan() },
                        )
                    }
                }

                if (topPicks.isNotEmpty()) {
                    item(key = "top", contentType = "top") {
                        TopPickSection(
                            title = stringResource(
                                if (state.active.kind == ActiveKind.ENEMY) {
                                    R.string.pool_head_enemy
                                } else {
                                    R.string.pool_head_ally
                                },
                            ),
                            enemy = state.active.kind == ActiveKind.ENEMY,
                            count = topPicks.size,
                            items = topPicks,
                            index = index,
                            session = session,
                            ranks = ranks,
                            tileWidth = topTileWidth,
                            columns = topColumns,
                            useDynamicScore = hasPicks,
                            languageTag = languageTag,
                            bannedElsewhere = if (state.active.kind == ActiveKind.BAN) {
                                bannedIds(state).toSet()
                            } else {
                                emptySet()
                            },
                            blockedIds = blockedIds,
                            onPick = { candidate -> placeCandidate(session, candidate) },
                            onLongPress = { candidate -> matchupId = candidate.id },
                        )
                    }
                }

                item(key = "filter", contentType = "filter") {
                    DraftFilterSection(
                        selectedClass = classFilter,
                        onSelectClass = { classFilter = it },
                        query = query,
                        onQueryChange = { query = it },
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }

                if (filtered.isEmpty()) {
                    item(key = "empty", contentType = "empty") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.pool_no_candidates),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                pool.sections.forEach { section ->
                    val rarityColor = SemanticColors.forSurface(
                        color = SemanticColors.rarity(section.rarity),
                        isDark = isDark,
                    )
                    item(
                        key = "sec-${section.rarity.name}",
                        contentType = "raritySection",
                    ) {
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
                                    title = stringResource(section.rarity.labelRes),
                                    color = rarityColor,
                                    count = section.items.size,
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    section.items.chunked(columns).forEach { row ->
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            row.forEach { candidate ->
                                                BrawlerTile(
                                                    candidate = candidate,
                                                    rank = ranks[candidate.id] ?: 0,
                                                    brawler = index.brawlerById[candidate.id],
                                                    lights = counterLights(index, state.mapName, state.mode, candidate.id, opponentsOf(state, state.active.kind)),
                                                    languageTag = languageTag,
                                                    bannedElsewhere = false,
                                                    blocked = candidate.id in blockedIds,
                                                    width = tileWidth,
                                                    useDynamicScore = hasPicks,
                                                    dense = true,
                                                    onPick = { placeCandidate(session, candidate) },
                                                    onLongPress = { matchupId = candidate.id },
                                                )
                                            }
                                            repeat(columns - row.size) {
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

    PageSurface(modifier = modifier, elevated = true) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                // 系统栏与刘海先让开再测量：下面所有断点都用**可用**尺寸。
                // 否则 380dp 高的小窗会把 48dp 系统栏也算进去，误判成放得下双栏。
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                )
                .windowInsetsPadding(
                    WindowInsets.navigationBars.only(WindowInsetsSides.Bottom),
                ),
        ) {
            // 布局只由窗口的实际宽高比决定：宽 > 高（带容差）就是横屏，双栏。
            // 不看绝对宽度——小窗横屏同样要进横屏版面；也不看高度——矮窗口交给
            // 左栏滚动消化，不靠换布局来救。
            val landscape = isLandscapeWindow
            if (landscape) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        // 键盘弹出时整列一起收缩：只压英雄池会留下一块和键盘等高的空白，
                        // 而且操作台会被顶到键盘后面
                        .imePadding(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(0.4f)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        MapHeaderStrip(
                            mapName = state.mapName,
                            mode = state.mode,
                            label = mapLabel,
                            modeLabel = index.modeConfig(state.mode)?.names?.forLanguageTag(languageTag)
                                ?: state.mode,
                            fullscreenLandscape = fullscreenLandscape,
                            onOpenMap = onOpenMapPicker,
                            onBack = onBack,
                        )
                        if (state.firstPick == null) {
                            LandscapeFirstPickPanel(
                                mapName = state.mapName,
                                mode = state.mode,
                                label = mapLabel,
                                modeLabel = index.modeConfig(state.mode)?.names?.forLanguageTag(languageTag)
                                    ?: state.mode,
                                games = mapGames,
                                tierLabel = localizedTierLabel(index.meta.minTierLabel),
                                dataDate = dataDate,
                                onChoose = { side -> session.setFirstPick(side) },
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            DraftBoardBarLandscape(
                                session = session,
                                index = index,
                                languageTag = languageTag,
                                onOpenMatchup = { brawlerId -> matchupId = brawlerId },
                                onCapture = { captureMode = it },
                            )
                        }
                    }
                    Box(modifier = Modifier.weight(0.6f).fillMaxHeight()) {
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            PoolList(poolWidth = maxWidth, landscape = true)
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        // 同横屏：键盘让整列收缩，搜索框不被盖住，操作台也留在键盘之上
                        .imePadding(),
                ) {
                    BoxWithConstraints(modifier = Modifier.weight(1f)) {
                        PoolList(poolWidth = maxWidth, landscape = false)
                    }
                    DraftBoardBar(
                        onCapture = { captureMode = it },
                        session = session,
                        index = index,
                        languageTag = languageTag,
                        onOpenMatchup = { brawlerId -> matchupId = brawlerId },
                    )
                }
            }

            // 仅 Debug：把窗口实际可用尺寸与据此选中的布局分支摊在屏幕上。
            // Release 下 BuildConfig.DEBUG 恒为 false，这整块连同浮层实现会被 R8 裁掉。
            if (BuildConfig.DEBUG && diagnosticsVisible) {
                WindowDiagnosticsOverlay(
                    maxWidth = maxWidth,
                    maxHeight = maxHeight,
                    layoutBranch = if (landscape) "twoPane" else "singleColumn",
                    onDismiss = onDismissDiagnostics,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp),
                )
            }
        }
    }

    if (saveSheetOpen) {
        MatchSaveSheet(
            index = index,
            record = session.toMatchRecord(existing = savedRecord),
            isNew = savedRecord == null,
            languageTag = languageTag,
            allowReview = false,
            onDismiss = { saveSheetOpen = false },
            onSave = { saved ->
                onSaveMatch(saved)
                saveSheetOpen = false
            },
            onSaveAndReview = { saved ->
                onSaveMatch(saved)
                saveSheetOpen = false
            },
        )
    }

    matchupId?.let { brawlerId ->
        MatchupSheet(
            index = index,
            mapName = state.mapName,
            mode = state.mode,
            brawlerId = brawlerId,
            languageTag = languageTag,
            onOpenBreakdown = {
                matchupId = null
                breakdownId = brawlerId
            },
            onDismiss = { matchupId = null },
        )
    }

    breakdownId?.let { brawlerId ->
        val candidate = candidates.firstOrNull { it.id == brawlerId }
            ?: DraftScoring.evaluateBrawler(index, context, brawlerId)
        if (candidate != null) {
            BreakdownSheet(
                index = index,
                candidate = candidate,
                languageTag = languageTag,
                onDismiss = { breakdownId = null },
            )
        }
    }

    val mode = captureMode
    if (mode != null) {
        BanCaptureSheet(
            index = index,
            languageTag = languageTag,
            mode = mode,
            // 已经选好的 pick 位置按顺序传进去，识别到这些位置直接丢掉
            existingPicks = List(TEAM_SLOTS) { session.state.ally.getOrNull(it) } +
                List(TEAM_SLOTS) { session.state.enemy.getOrNull(it) },
            onApply = { ally, enemy, allyPicks, enemyPicks ->
                session.applyBans(ally, enemy)
                session.applyPicks(allyPicks, enemyPicks)
                captureMode = null
            },
            onDismiss = { captureMode = null },
        )
    }
}

/**
 * 落子：Ban 阶段只记 id，Pick 阶段额外记下当时的动态分（用于整局评级）。
 *
 * 未选先手方时直接忽略——那时还没有 Ban / Pick 顺序可言，点格子不该有任何反应
 * （长按看对位走的是另一条回调，不受影响）。
 */
private fun placeCandidate(session: DraftSession, candidate: Candidate) {
    if (session.state.firstPick == null) return
    session.place(
        brawlerId = candidate.id,
        score = if (candidate.phase == DraftPhase.BAN) {
            null
        } else {
            candidate.score
        },
    )
}

/** 当前激活槽位的对手列表：录我方时对手是敌方，反之亦然。 */
private fun opponentsOf(
    state: DraftState,
    kind: ActiveKind,
): List<Int> = if (kind == ActiveKind.ENEMY) state.ally else state.enemy

/**
 * 某个英雄对一组对手的 3 格色条。
 *
 * 每一格都由同一条对称查表记录得出：蓝方第 i 行对红方第 j 行、红方第 j 行对蓝方第 i 行
 * 取到的是同一个数值的正负两面，所以换边后颜色**必然互为镜像**——一张卡绿、另一张必红。
 *
 * 因此敌方槽位**不能**再做绿红对调。对调会把 `f(-x)` 变回 `f(x)`，两张卡永远同色：
 * 1v1 头对头时会出现双绿或双红，等于说「A 克制 B、B 也克制 A」，逻辑不成立。
 */
private fun counterLights(
    index: MetaIndex,
    mapName: String,
    mode: String,
    selfId: Int,
    opponents: List<Int>,
): List<CounterLight> = List(TEAM_SLOTS) { position ->
    val opponentId = opponents.getOrNull(position) ?: return@List CounterLight.NONE
    DraftScoring.matchupCell(index, mapName, mode, selfId, opponentId).light
}

/**
 * 顶部地图卡：缩略图 + 译名 + 英文名 + 模式 + 样本量 / 段位 / 数据日期，
 * 点卡片本身回选图页换图，「返回」按钮压在卡片右下角。
 *
 * 不再单独占一条 `TopAppBar`——那会和这张卡的标题重复一遍，白吃掉一条 64dp 的高度。
 */
@Composable
private fun MapHeaderCard(
    mapName: String,
    mode: String,
    label: String,
    modeLabel: String,
    tierLabel: String,
    games: Long,
    dataDate: String?,
    fullscreenLandscape: FullscreenLandscapeController,
    onOpenMap: () -> Unit,
    onBack: () -> Unit,
) {
    val modeColor = SemanticColors.mode(mode)
    val localizedTier = localizedTierLabel(tierLabel)

    Card(
        onClick = onOpenMap,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp),
        ) {
            MapThumb(
                mapName = mapName,
                mode = mode,
                modifier = Modifier
                    .width(78.dp)
                    .height(140.dp),
                contentScale = ContentScale.Fit,
                iconSize = 24.dp,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(start = 12.dp, end = 10.dp, top = 6.dp, bottom = 2.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = mapName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ModeIcon(mode = mode, size = 15.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = modeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = modeColor,
                            maxLines = 1,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(modeColor.copy(alpha = 0.16f))
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.common_games, games),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (localizedTier.isNotBlank()) {
                            Text(
                                text = "$localizedTier+",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                        if (!dataDate.isNullOrBlank()) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = dataDate,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }

                // 返回按钮贴在卡片右下角，与地图卡标题同处一块，不再单占一条顶栏
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FullscreenToggle(fullscreenLandscape)
                    Spacer(Modifier.width(4.dp))
                    OutlinedButton(
                        onClick = onBack,
                        modifier = Modifier.height(30.dp),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.action_back),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
    }
}

/** 旧版顶栏同款全屏横屏开关：进入时锁横屏并隐藏系统栏，退出后恢复系统方向。 */
@Composable
private fun FullscreenToggle(controller: FullscreenLandscapeController) {
    // 小窗 / 分屏里系统不接受固定方向请求，入口直接不出现，避免按了没反应
    if (!controller.available) return
    val active = controller.active
    IconButton(onClick = { controller.toggle() }) {
        Icon(
            imageVector = if (active) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
            contentDescription = stringResource(
                if (active) R.string.action_exit_fullscreen else R.string.action_fullscreen_landscape,
            ),
        )
    }
}

/** 横屏左栏顶部的紧凑地图条：缩略图 + 译名 + 模式 + 全屏开关 + 返回。 */
@Composable
private fun MapHeaderStrip(
    mapName: String,
    mode: String,
    label: String,
    modeLabel: String,
    fullscreenLandscape: FullscreenLandscapeController,
    onOpenMap: () -> Unit,
    onBack: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                )
            }
            Surface(
                onClick = onOpenMap,
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                MapThumb(
                    mapName = mapName,
                    mode = mode,
                    modifier = Modifier.size(36.dp),
                    contentScale = ContentScale.Fit,
                    iconSize = 12.dp,
                )
            }
            Spacer(Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = modeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FullscreenToggle(fullscreenLandscape)
        }
    }
}

/**
 * 横屏左栏「未选先手」区域：紧凑选择卡 + 地图信息 + 等待空状态。
 * 竖屏仍走 [FirstPickPrompt]，这里只负责填掉横屏左栏的空白。
 */
@Composable
private fun LandscapeFirstPickPanel(
    mapName: String,
    mode: String,
    label: String,
    modeLabel: String,
    games: Long,
    tierLabel: String,
    dataDate: String?,
    onChoose: (DraftSide) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminanceIsDark()
    Column(
        modifier = modifier
            .fillMaxWidth()
            // 与操作台同一策略：矮窗口靠滚动，不换布局；小窗里滚动按比例加速
            .fastVerticalScroll()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainer),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.draft_first_pick_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 320.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DraftSide.entries.forEach { side ->
                        val accent = sideColor(side)
                        val container = accent.copy(alpha = if (isDark) 0.22f else 0.12f)
                        val content = if (isDark) {
                            lerp(accent, scheme.onSurface, 0.32f)
                        } else {
                            accent
                        }
                        FilledTonalButton(
                            onClick = { onChoose(side) },
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp),
                            shape = CircleShape,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = container,
                                contentColor = content,
                            ),
                            border = BorderStroke(1.5.dp, accent),
                        ) {
                            Text(
                                text = stringResource(
                                    if (side == DraftSide.ALLY) {
                                        R.string.draft_first_ally
                                    } else {
                                        R.string.draft_first_enemy
                                    },
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainerLowest),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MapThumb(
                    mapName = mapName,
                    mode = mode,
                    modifier = Modifier.size(64.dp),
                    contentScale = ContentScale.Fit,
                    iconSize = 18.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ModeIcon(mode = mode, size = 14.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = modeLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = SemanticColors.mode(mode),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.common_games, games),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    Row(modifier = Modifier.padding(top = 4.dp)) {
                        if (tierLabel.isNotBlank()) {
                            Text(
                                text = "$tierLabel+",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        if (!dataDate.isNullOrBlank()) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = dataDate,
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.draft_waiting_first_pick),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

/** 顶部「高优先推荐 / 敌方可能会选」区块。 */
@Composable
private fun TopPickSection(
    title: String,
    enemy: Boolean,
    count: Int,
    items: List<Candidate>,
    index: MetaIndex,
    session: DraftSession,
    ranks: Map<Int, Int>,
    tileWidth: Dp,
    columns: Int = 4,
    useDynamicScore: Boolean,
    languageTag: String,
    bannedElsewhere: Set<Int>,
    blockedIds: Set<Int>,
    onPick: (Candidate) -> Unit,
    onLongPress: (Candidate) -> Unit,
) {
    val accent = if (enemy) SemanticColors.CounterBad else MaterialTheme.colorScheme.primary
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        // 推荐区会随阶段变化（Ban 推荐 / 己方推荐 / 敌方可能选）整块换高度，
        // 高度补间让英雄池不会被瞬间推走。
        Column(
            modifier = Modifier
                .animateContentSize(
                    animationSpec = tween(OPERATING_BAR_RESIZE_MS, easing = FastOutSlowInEasing),
                )
                .padding(horizontal = 8.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (enemy) {
                        Icons.Rounded.SportsKabaddi
                    } else {
                        Icons.Rounded.LocalFireDepartment
                    },
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = accent,
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "$count",
                    style = MaterialTheme.typography.labelSmall,
                    color = accent.copy(alpha = 0.6f),
                )
            }
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items.chunked(columns).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        row.forEach { candidate ->
                            BrawlerTile(
                                candidate = candidate,
                                rank = ranks[candidate.id] ?: 0,
                                brawler = index.brawlerById[candidate.id],
                                lights = counterLights(
                                    index = index,
                                    mapName = session.state.mapName,
                                    mode = session.state.mode,
                                    selfId = candidate.id,
                                    opponents = opponentsOf(session.state, session.state.active.kind),
                                ),
                                languageTag = languageTag,
                                bannedElsewhere = candidate.id in bannedElsewhere,
                                blocked = candidate.id in blockedIds,
                                width = tileWidth,
                                useDynamicScore = useDynamicScore,
                                onPick = { onPick(candidate) },
                                onLongPress = { onLongPress(candidate) },
                            )
                        }
                        repeat(columns - row.size) { Spacer(Modifier.width(tileWidth)) }
                    }
                }
            }
        }
    }
}

/**
 * 「空 Ban」入口：Ban 阶段常驻在英雄池最前面。
 *
 * 未选先手方时以禁用态出现（[enabled] = false）——条目不消失，用户能提前看到
 * 这里将来是什么，但点了不会有任何写入。
 */
@Composable
private fun EmptyBanEntry(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .alpha(if (enabled) 1f else 0.45f),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Block,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.pool_empty_ban_title),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.pool_empty_ban_desc),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = stringResource(R.string.pool_empty_ban_skip),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * 截图识别入口：只保留「识别 Ban」。
 *
 * pick 识别那条链路（校准 + PickRecognizer + CaptureMode.PICK）代码都还在，
 * 只是不放出入口——实测不稳定，留着按钮容易误点，反而要手动删六个填错的位置。
 * 靠右放，单手拇指够得到。
 */
@Composable
private fun CaptureButtons(
    actionHeight: Dp,
    onCapture: (CaptureMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        OutlinedButton(
            onClick = { onCapture(CaptureMode.BAN) },
            modifier = Modifier
                .widthIn(min = 132.dp)
                .height(actionHeight),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Block,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.capture_ban_action))
        }
    }
}

/** 撤回 / 重置。竖屏 38dp、横屏左栏 32dp，高度由调用方给。 */
@Composable
private fun BoardActionRow(
    session: DraftSession,
    actionHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val state = session.state
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { session.undo() },
            enabled = session.canUndo,
            modifier = Modifier
                .weight(1f)
                .height(actionHeight),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Undo,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.draft_undo))
        }
        OutlinedButton(
            onClick = { session.reset() },
            enabled = banCount(state) > 0 || state.ally.isNotEmpty() || state.enemy.isNotEmpty(),
            modifier = Modifier
                .weight(1f)
                .height(actionHeight),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.RestartAlt,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.action_reset))
        }
    }
}

/**
 * 竖屏底部操作台：Ban 行 + 双方各 3 个槽位 + 撤回 / 重置。
 *
 * 未选先手方时整体换成「蓝先 / 红先」两个大按钮——那时任何录入都没有意义。
 */
@Composable
private fun DraftBoardBar(
    session: DraftSession,
    index: MetaIndex,
    languageTag: String,
    onOpenMatchup: (Int) -> Unit,
    onCapture: (CaptureMode) -> Unit,
) {
    val state = session.state
    val pickNumbers = session.pickNumbers()

    // 操作台在「蓝先 / 红先」两个大按钮与 Ban 行 + 六个槽位之间切换，
    // 高度差接近 200dp。animateContentSize 让这块底板长高 / 缩短时有补间，
    // 而不是整块内容瞬间顶上去把英雄池挤走。
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = tween(OPERATING_BAR_RESIZE_MS, easing = FastOutSlowInEasing),
            )
            .background(MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        // 底板与上方英雄池之间补一道细分割线：surfaceContainerLow 与 background
        // 的明度差在纯黑主题下几乎为零，只靠底色分不出层级。
        HorizontalDivider(
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            // 先决定这次认什么，再往下是「蓝先 / 红先」和 Ban 行
            CaptureButtons(actionHeight = 34.dp, onCapture = onCapture)
            Spacer(Modifier.height(6.dp))
            if (state.firstPick == null) {
                FirstPickPrompt(onChoose = { side -> session.setFirstPick(side) })
                return@Column
            }

            BanRow(
                session = session,
                index = index,
                languageTag = languageTag,
                onOpenMatchup = onOpenMatchup,
            )

            Spacer(Modifier.height(6.dp))

            SlotColumns(
                session = session,
                index = index,
                languageTag = languageTag,
                pickNumbers = pickNumbers,
                onOpenMatchup = onOpenMatchup,
            )

            Spacer(Modifier.height(6.dp))

            BoardActionRow(session = session, actionHeight = 38.dp)
        }
    }
}

/**
 * 横屏左栏 BP 台。
 *
 * 固定紧凑尺寸：Ban 28dp、槽位行 40dp、按钮 32dp。整块可滚动——
 * 矮窗口（小窗横屏、分屏下半屏）靠滚动看全，而不是换成单栏。
 */
@Composable
private fun DraftBoardBarLandscape(
    session: DraftSession,
    index: MetaIndex,
    languageTag: String,
    onOpenMatchup: (Int) -> Unit,
    onCapture: (CaptureMode) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .fastVerticalScroll()
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        CaptureButtons(actionHeight = 30.dp, onCapture = onCapture)
        Spacer(Modifier.height(6.dp))
        BanRowLandscape(
            session = session,
            index = index,
            onOpenMatchup = onOpenMatchup,
        )
        Spacer(Modifier.height(8.dp))
        SlotColumns(
            session = session,
            index = index,
            languageTag = languageTag,
            pickNumbers = session.pickNumbers(),
            onOpenMatchup = onOpenMatchup,
            landscape = true,
        )
        Spacer(Modifier.height(8.dp))
        BoardActionRow(session = session, actionHeight = 32.dp)
    }
}

/** 横屏窄左栏里的 Ban 位：3+3 两行，先手切换放在第一行右侧。 */
@Composable
private fun BanRowLandscape(
    session: DraftSession,
    index: MetaIndex,
    onOpenMatchup: (Int) -> Unit,
) {
    val state = session.state
    Column(modifier = Modifier.fillMaxWidth()) {
        for (group in 0 until 2) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(BAN_CELL_GAP),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (k in 0 until 3) {
                    val slotIndex = group * 3 + k
                    val value = session.bannedAt(slotIndex)
                    val brawler = value?.takeIf { it > 0 }?.let { index.brawlerById[it] }
                    BanCell(
                        index = slotIndex,
                        value = value,
                        brawler = brawler,
                        active = state.active.kind == ActiveKind.BAN && state.active.index == slotIndex,
                        onClick = {
                            if (value == null) {
                                session.activate(ActiveSlot(ActiveKind.BAN, slotIndex))
                            } else {
                                session.clear(ActiveSlot(ActiveKind.BAN, slotIndex))
                            }
                        },
                        onLongClick = { brawler?.let { onOpenMatchup(it.id) } },
                        compact = true,
                    )
                }
                Spacer(Modifier.weight(1f))
                if (group == 0) {
                    AssistChip(
                        onClick = {
                            session.setFirstPick(state.firstPick?.opponent ?: DraftSide.ALLY)
                        },
                        label = {
                            Text(
                                text = stringResource(
                                    if (state.firstPick == DraftSide.ENEMY) {
                                        R.string.draft_first_enemy_chip
                                    } else {
                                        R.string.draft_first_ally_chip
                                    },
                                ),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        },
                        colors = AssistChipDefaults.assistChipColors(
                            labelColor = sideColor(state.firstPick ?: DraftSide.ALLY),
                        ),
                    )
                }
            }
        }
    }
}

/** 前置态：还没选先手方。两个等宽大按钮，蓝=己方先选，红=敌方先选。 */
@Composable
private fun FirstPickPrompt(onChoose: (DraftSide) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminanceIsDark()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        DraftSide.entries.forEach { side ->
            val accent = sideColor(side)
            // 同色系三层：柔和同色底 + 1.5dp 高饱和实线描边 + 高对比文字。
            // 深色主题下 #3B82F6 压在同色柔底上只有 ~2.5:1，文字需往 onSurface
            // 提亮一档才够 3:1；浅色主题下反过来靠低 alpha 底色保证文字仍是原色相。
            val container = accent.copy(alpha = if (isDark) 0.22f else 0.12f)
            val label = if (isDark) lerp(accent, scheme.onSurface, 0.32f) else accent
            FilledTonalButton(
                onClick = { onChoose(side) },
                modifier = Modifier
                    .weight(1f)
                    .height(96.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = container,
                    contentColor = label,
                ),
                border = BorderStroke(1.5.dp, accent),
            ) {
                Text(
                    text = stringResource(
                        if (side == DraftSide.ALLY) R.string.draft_first_ally else R.string.draft_first_enemy,
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/** Ban 行：6 个 Ban 位（前 3 己方 / 后 3 敌方）+ 右端先手切换。 */
@Composable
private fun BanRow(
    session: DraftSession,
    index: MetaIndex,
    languageTag: String,
    onOpenMatchup: (Int) -> Unit,
) {
    val state = session.state
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (group in 0 until 2) {
            if (group > 0) {
                // 分割线两侧各留 8dp：贴着方框会看起来像方框的一部分
                Spacer(Modifier.width(BAN_GROUP_GAP))
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(20.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )
                Spacer(Modifier.width(BAN_GROUP_GAP))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(BAN_CELL_GAP)) {
                for (k in 0 until 3) {
                    val slotIndex = group * 3 + k
                    val value = session.bannedAt(slotIndex)
                    val brawler = value?.takeIf { it > 0 }?.let { index.brawlerById[it] }
                    BanCell(
                        index = slotIndex,
                        value = value,
                        brawler = brawler,
                        active = state.active.kind == ActiveKind.BAN && state.active.index == slotIndex,
                        onClick = {
                            if (value == null) {
                                session.activate(ActiveSlot(ActiveKind.BAN, slotIndex))
                            } else {
                                session.clear(ActiveSlot(ActiveKind.BAN, slotIndex))
                            }
                        },
                        onLongClick = { brawler?.let { onOpenMatchup(it.id) } },
                    )
                }
            }
        }

        // Ban 位改成固定边长后右侧会空出一截：整块交给标签，顺带拉开呼吸感
        Spacer(Modifier.weight(1f))

        AssistChip(
            onClick = {
                session.setFirstPick(state.firstPick?.opponent ?: DraftSide.ALLY)
            },
            label = {
                Text(
                    text = stringResource(
                        if (state.firstPick == DraftSide.ENEMY) {
                            R.string.draft_first_enemy_chip
                        } else {
                            R.string.draft_first_ally_chip
                        },
                    ),
                    style = MaterialTheme.typography.labelMedium,
                )
            },
            colors = AssistChipDefaults.assistChipColors(
                labelColor = sideColor(state.firstPick ?: DraftSide.ALLY),
            ),
        )
    }
}

/** 双方各 3 个槽位：竖屏左右两列（52dp 行高），横屏三行固定 40dp 行高。 */
@Composable
private fun SlotColumns(
    session: DraftSession,
    index: MetaIndex,
    languageTag: String,
    pickNumbers: SlotPickNumbers,
    onOpenMatchup: (Int) -> Unit,
    landscape: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val state = session.state

    @Composable
    fun OneSlot(
        side: DraftSide,
        position: Int,
        slotModifier: Modifier,
        fillHeight: Boolean = false,
    ) {
        val brawlerId = session.pickAt(DraftSlot(side, position))
        val base = brawlerId?.let { DraftScoring.slotBase(index, state.mapName, it) }
        val kind = if (side == DraftSide.ALLY) ActiveKind.ALLY else ActiveKind.ENEMY
        val numbers = if (side == DraftSide.ALLY) pickNumbers.ally else pickNumbers.enemy
        SlotCell(
            side = side,
            index = position,
            pickNo = numbers.getOrNull(position) ?: position + 1,
            brawler = brawlerId?.let { index.brawlerById[it] },
            base = base,
            lights = counterLights(
                index = index,
                mapName = state.mapName,
                mode = state.mode,
                selfId = brawlerId ?: -1,
                opponents = if (side == DraftSide.ALLY) state.enemy else state.ally,
            ),
            languageTag = languageTag,
            active = state.active.kind == kind && state.active.index == position,
            onClick = {
                if (brawlerId == null) {
                    session.activate(ActiveSlot(kind, position))
                } else {
                    session.clear(ActiveSlot(kind, position))
                }
            },
            onLongClick = { brawlerId?.let(onOpenMatchup) },
            modifier = slotModifier,
            fillHeight = fillHeight,
        )
    }

    if (landscape) {
        // 固定 40dp 行高，不做等分：左栏整体可滚动，高度由内容决定而不是由窗口决定
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (position in 0 until TEAM_SLOTS) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(LANDSCAPE_SLOT_HEIGHT),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OneSlot(
                        side = DraftSide.ALLY,
                        position = position,
                        slotModifier = Modifier.weight(1f).fillMaxHeight(),
                        fillHeight = true,
                    )
                    OneSlot(
                        side = DraftSide.ENEMY,
                        position = position,
                        slotModifier = Modifier.weight(1f).fillMaxHeight(),
                        fillHeight = true,
                    )
                }
            }
        }
    } else {
        Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (position in 0 until TEAM_SLOTS) {
                    OneSlot(DraftSide.ALLY, position, Modifier)
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (position in 0 until TEAM_SLOTS) {
                    OneSlot(DraftSide.ENEMY, position, Modifier)
                }
            }
        }
    }
}
