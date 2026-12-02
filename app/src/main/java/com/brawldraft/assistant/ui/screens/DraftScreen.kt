package com.brawldraft.assistant.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.LocalFireDepartment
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.brawldraft.assistant.R
import com.brawldraft.assistant.data.engine.ActiveKind
import com.brawldraft.assistant.data.engine.ActiveSlot
import com.brawldraft.assistant.data.engine.Candidate
import com.brawldraft.assistant.data.engine.CounterLight
import com.brawldraft.assistant.data.engine.DraftPhase
import com.brawldraft.assistant.data.engine.DraftScoring
import com.brawldraft.assistant.data.engine.DraftSide
import com.brawldraft.assistant.data.engine.DraftState
import com.brawldraft.assistant.data.engine.MetaIndex
import com.brawldraft.assistant.data.engine.SlotPickNumbers
import com.brawldraft.assistant.data.engine.TEAM_SLOTS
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
import com.brawldraft.assistant.ui.image.MapThumb
import com.brawldraft.assistant.ui.image.ModeIcon
import com.brawldraft.assistant.ui.localizedTierLabel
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
import java.util.Locale

/** 底部操作台与推荐卡的高度补间时长。与槽位微交互同一档节奏，不超过 250ms。 */
private const val OPERATING_BAR_RESIZE_MS = 220

/** Ban 行节奏：组内槽位间距 / 分割线两侧留白。 */
private val BAN_CELL_GAP = 4.dp
private val BAN_GROUP_GAP = 8.dp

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
    records: List<MatchRecord>,
    dataDate: String?,
    onBack: () -> Unit,
    onOpenMapPicker: () -> Unit,
    onPlayReviewSfx: (GradeTier) -> Unit,
    onSaveMatch: (MatchRecord) -> Unit,
    onShowMessage: (String) -> Unit,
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

    val filtered = remember(orderedCandidates, classFilter, query, languageTag, index) {
        orderedCandidates.filter { candidate ->
            val brawler = index.brawlerById[candidate.id]
            val matchesClass = classFilter == null || brawler?.brawlerClass == classFilter
            val matchesQuery = query.isBlank() ||
                brawler?.names?.forLanguageTag(languageTag)?.contains(query, ignoreCase = true) == true ||
                brawler?.name?.contains(query, ignoreCase = true) == true ||
                brawler?.key?.contains(query.lowercase(Locale.US)) == true
            matchesClass && matchesQuery
        }
    }

    val pool = remember(filtered) { buildBrawlerPool(filtered) }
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
    val mapGames = index.mapConfigs.firstOrNull { it.name == state.mapName }?.totalGames ?: 0L

    PageSurface(modifier = modifier, elevated = true) {
        Column(modifier = Modifier.fillMaxSize()) {
            BoxWithConstraints(modifier = Modifier.weight(1f)) {
                // 5 列网格：扣掉稀有度卡片左右外距 24dp、卡片内距 20dp 与 4 道 6dp 间隙
                val tileWidth: Dp = (maxWidth - 24.dp - 20.dp - 24.dp) / 5
                // 顶部推荐卡仍是 4 列，且多一层 8dp 内距，格子要再窄一点，否则最后一张会被卡片圆角裁掉
                val topTileWidth: Dp = (maxWidth - 24.dp - 16.dp - 12.dp) / 4
                // 稀有度色是「按深底挑的高饱和色」，浅色主题要先压深再用（见 SemanticColors.forSurface）
                val isDark = MaterialTheme.colorScheme.surface.luminanceIsDark()
                // 顶部没有 TopAppBar 了，状态栏高度改由列表首项的内距让出来；
                // 放在 contentPadding 里意味着往下滑时地图卡会滚到状态栏下方，不额外占高度。
                val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = statusBarTop, bottom = 16.dp),
                ) {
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
                            onOpenMap = onOpenMapPicker,
                            onBack = onBack,
                        )
                    }

                    if (complete) {
                        // 六手选完：只留一块轻量收尾，垂直居中放在英雄池原来的位置，
                        // 顶部不再插入整局复盘大卡（那要等赛后数据录完才有意义）。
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
                                        // 一键暂存：只落阵容，比分与战绩留空 → 战绩页显示「待补录」。
                                        // 同 id 重发只更新阵容，仓库层不会抹掉已补录的数据。
                                        onSaveMatch(session.toMatchRecord(existing = savedRecord))
                                        onShowMessage(stagedHint)
                                    },
                                    onRecord = { saveSheetOpen = true },
                                )
                            }
                        }
                    } else {
                        // 未选先手方时同样走这一整段：推荐区、筛选、搜索、稀有度池全部照常，
                        // 只是「空 Ban」条切成禁用态、点英雄格子不落子（落子由 placeCandidate 拦截）。
                        if (state.active.kind == ActiveKind.BAN) {
                            item(key = "emptyBan", contentType = "emptyBan") {
                                EmptyBanEntry(
                                    enabled = state.firstPick != null,
                                    onClick = { session.placeEmptyBan() },
                                )
                            }
                        }

                        if (pool.top.isNotEmpty()) {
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
                                    count = pool.top.size,
                                    items = pool.top,
                                    index = index,
                                    session = session,
                                    ranks = ranks,
                                    tileWidth = topTileWidth,
                                    useDynamicScore = hasPicks,
                                    languageTag = languageTag,
                                    bannedElsewhere = if (state.active.kind == ActiveKind.BAN) {
                                        bannedIds(state).toSet()
                                    } else {
                                        emptySet()
                                    },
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
                            // 一个稀有度 = 一个圆角卡片：标题行与 4 列网格同处一块底色，
                            // 对齐网页版「按稀有度分组」的视觉层次。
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
                                        // 卡片内部用常规 Column + Row 铺 5 列，不嵌套 LazyVerticalGrid
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            section.items.chunked(5).forEach { row ->
                                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    row.forEach { candidate ->
                                                        BrawlerTile(
                                                            candidate = candidate,
                                                            rank = ranks[candidate.id] ?: 0,
                                                            brawler = index.brawlerById[candidate.id],
                                                            lights = counterLights(index, state.mapName, state.mode, candidate.id, opponentsOf(state, state.active.kind)),
                                                            languageTag = languageTag,
                                                            bannedElsewhere = false,
                                                            blocked = false,
                                                            width = tileWidth,
                                                            useDynamicScore = hasPicks,
                                                            dense = true,
                                                            onPick = { placeCandidate(session, candidate) },
                                                            onLongPress = { matchupId = candidate.id },
                                                        )
                                                    }
                                                    repeat(5 - row.size) { Spacer(Modifier.width(tileWidth)) }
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

            DraftBoardBar(
                session = session,
                index = index,
                languageTag = languageTag,
                onOpenMatchup = { brawlerId -> matchupId = brawlerId },
            )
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
 * 取到的是同一个数值的正负两面，所以换边后颜色必然互为镜像。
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
                ) {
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
    useDynamicScore: Boolean,
    languageTag: String,
    bannedElsewhere: Set<Int>,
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
                items.chunked(4).forEach { row ->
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
                                blocked = false,
                                width = tileWidth,
                                useDynamicScore = useDynamicScore,
                                onPick = { onPick(candidate) },
                                onLongPress = { onLongPress(candidate) },
                            )
                        }
                        repeat(4 - row.size) { Spacer(Modifier.width(tileWidth)) }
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
 * 底部操作台：Ban 行 + 双方各 3 个槽位 + 撤回 / 重置。
 *
 * 未选先手方时整体换成「蓝先 / 红先」两个大按钮——那时任何录入都没有意义。
 */
@Composable
private fun DraftBoardBar(
    session: DraftSession,
    index: MetaIndex,
    languageTag: String,
    onOpenMatchup: (Int) -> Unit,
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

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { session.undo() },
                    enabled = session.canUndo,
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp),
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
                        .height(38.dp),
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

/** 双方各 3 个槽位，左右两列；色条贴在内侧，读一行就能横向对比。 */
@Composable
private fun SlotColumns(
    session: DraftSession,
    index: MetaIndex,
    languageTag: String,
    pickNumbers: SlotPickNumbers,
    onOpenMatchup: (Int) -> Unit,
) {
    val state = session.state
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (position in 0 until TEAM_SLOTS) {
                val slot = DraftSlot(DraftSide.ALLY, position)
                val brawlerId = session.pickAt(slot)
                val base = brawlerId?.let { DraftScoring.slotBase(index, state.mapName, it) }
                SlotCell(
                    side = DraftSide.ALLY,
                    index = position,
                    pickNo = pickNumbers.ally.getOrNull(position) ?: position + 1,
                    brawler = brawlerId?.let { index.brawlerById[it] },
                    base = base,
                    lights = counterLights(
                        index = index,
                        mapName = state.mapName,
                        mode = state.mode,
                        selfId = brawlerId ?: -1,
                        opponents = state.enemy,
                    ),
                    languageTag = languageTag,
                    active = state.active.kind == ActiveKind.ALLY && state.active.index == position,
                    onClick = {
                        if (brawlerId == null) {
                            session.activate(ActiveSlot(ActiveKind.ALLY, position))
                        } else {
                            session.clear(ActiveSlot(ActiveKind.ALLY, position))
                        }
                    },
                    onLongClick = { brawlerId?.let(onOpenMatchup) },
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (position in 0 until TEAM_SLOTS) {
                val slot = DraftSlot(DraftSide.ENEMY, position)
                val brawlerId = session.pickAt(slot)
                val base = brawlerId?.let { DraftScoring.slotBase(index, state.mapName, it) }
                SlotCell(
                    side = DraftSide.ENEMY,
                    index = position,
                    pickNo = pickNumbers.enemy.getOrNull(position) ?: position + 1,
                    brawler = brawlerId?.let { index.brawlerById[it] },
                    base = base,
                    lights = counterLights(
                        index = index,
                        mapName = state.mapName,
                        mode = state.mode,
                        selfId = brawlerId ?: -1,
                        opponents = state.ally,
                    ),
                    languageTag = languageTag,
                    active = state.active.kind == ActiveKind.ENEMY && state.active.index == position,
                    onClick = {
                        if (brawlerId == null) {
                            session.activate(ActiveSlot(ActiveKind.ENEMY, position))
                        } else {
                            session.clear(ActiveSlot(ActiveKind.ENEMY, position))
                        }
                    },
                    onLongClick = { brawlerId?.let(onOpenMatchup) },
                )
            }
        }
    }
}
