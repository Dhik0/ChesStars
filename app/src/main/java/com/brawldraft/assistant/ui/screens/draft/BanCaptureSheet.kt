package com.brawldraft.assistant.ui.screens.draft

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.brawldraft.assistant.R
import com.brawldraft.assistant.ui.components.fastVerticalScroll
import com.brawldraft.assistant.data.capture.Badge
import com.brawldraft.assistant.data.capture.BadgeSide
import com.brawldraft.assistant.data.capture.BanCalibration
import com.brawldraft.assistant.data.capture.BanCalibrationStore
import com.brawldraft.assistant.data.capture.PickFeatures
import com.brawldraft.assistant.data.capture.PickRecognizer
import com.brawldraft.assistant.data.capture.BanHit
import com.brawldraft.assistant.data.capture.BanRecognizer
import com.brawldraft.assistant.data.capture.CaptureException
import com.brawldraft.assistant.data.capture.PinFeatures
import com.brawldraft.assistant.data.capture.ScreenCapture
import com.brawldraft.assistant.data.engine.MetaIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.brawldraft.assistant.ui.image.BrawlerAvatar
import com.brawldraft.assistant.ui.window.LocalWindowHeightDp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 弹层的几个阶段。失败单独拆出来，是因为四种原因的引导话术完全不同。 */
/** 截图识别的两种目标：Ban 位 / Pick 位，由操作台上的两个按钮决定 */
enum class CaptureMode { BAN, PICK }

private sealed interface CapturePhase {
    data object Checking : CapturePhase
    data object Unsupported : CapturePhase
    data class Guide(val granted: Boolean, val batteryOk: Boolean) : CapturePhase
    data object Capturing : CapturePhase

    /** 抓到了帧但一个 ban 位都没找到——和「抓帧失败」不是一回事，话术也不同 */
    data object Empty : CapturePhase
    /**
     * [skippedPicks]：盘面上已经选好的 pick 位置。这些位置即使识别出来了也不报，
     * 用户要的是「补空位」。
     */
    data class Preview(
        val hits: List<BanHit>,
        val picks: List<BanHit>,
        val skippedPicks: Set<Int>,
    ) : CapturePhase
    data class Failed(val reason: CaptureException.Reason) : CapturePhase
}

/**
 * Ban 位截图识别弹层。
 *
 * 流程：查权限 → 没开就先引导（无障碍 + 电池白名单）→ 抓一帧 → 识别 → 预览 → 回填。
 * 抓到的帧只在内存里过一遍，不落任何文件。
 *
 * 识别不确定的槽位会单独标出来——宁可在界面上提醒一次，也不要静默填错。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BanCaptureSheet(
    index: MetaIndex,
    languageTag: String,
    /** 这次点的是「识别 Ban」还是「识别 Pick」 */
    mode: CaptureMode,
    /** 盘面上已经选好的 pick（我方 3 + 对方 3，按位置；null 表示空位） */
    existingPicks: List<Int?>,
    onApply: (
        ally: List<Int>,
        enemy: List<Int>,
        allyPicks: List<Int?>,
        enemyPicks: List<Int?>,
    ) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var phase by remember { mutableStateOf<CapturePhase>(CapturePhase.Checking) }

    /** 用户手动改过的槽位：key 是 hits 里的下标，value 是改成的英雄 */
    var overrides by remember { mutableStateOf<Map<Int, Int>>(emptyMap()) }
    var pickOverrides by remember { mutableStateOf<Map<Int, Int>>(emptyMap()) }

    /** 用户在设置里框好的版式；没有就自动识别 */
    val calibration = remember { BanCalibrationStore.load(context) }

    /** pick 位只能靠用户框（没有 ban 那种红色符号当锚点）；没框就跳过 */
    val pickCalibration = remember { BanCalibrationStore.loadPicks(context) }

    suspend fun runCapture() {
        phase = CapturePhase.Capturing
        overrides = emptyMap()
        pickOverrides = emptyMap()
        phase = try {
            val shot = ScreenCapture.capture()
            val features = loadFeatures(context)
            val portraits = loadPortraitFeatures(context)
            val cal = calibration
            val pickCal = pickCalibration
            val picks = withContext(Dispatchers.Default) {
                if (mode == CaptureMode.PICK && PICK_RECOGNITION_READY && pickCal != null) {
                    pickCal.boxes.mapIndexed { slot, box ->
                        val ranked = PickRecognizer.rank(
                            shot.pixels,
                            shot.width,
                            shot.height,
                            box,
                            portraits,
                        )
                        val best = ranked.firstOrNull()
                        BanHit(
                            brawlerId = best?.first ?: -1,
                            score = best?.second ?: -1f,
                            margin = (best?.second ?: -1f) - (ranked.getOrNull(1)?.second ?: -1f),
                            alternatives = ranked.drop(1).take(12).map { it.first },
                            badge = Badge(
                                cx = ((box.left + box.right) / 2f) * shot.width,
                                cy = ((box.top + box.bottom) / 2f) * shot.height,
                                r = box.width * shot.width / 8f,
                                side = if (slot < 3) BadgeSide.ALLY else BadgeSide.ENEMY,
                            ),
                        )
                    }
                } else {
                    emptyList()
                }
            }
            val hits = withContext(Dispatchers.Default) {
                // 按用户点的按钮走：识别 pick 的时候不碰 ban，否则选人阶段屏幕上
                // 那圈红色禁止符号会被当成新的 ban 灌进来
                if (mode == CaptureMode.PICK) {
                    emptyList()
                } else {
                    // 自动识别优先：它带位置/尺寸搜索，比"按框直接取样"稳得多。
                    // 框选只在自动一个都没找到时兜底（例如平板上版式推不出来）。
                    val auto = BanRecognizer.recognize(
                        shot.pixels,
                        shot.width,
                        shot.height,
                        features,
                    )
                    if (auto.isNotEmpty() || cal == null) {
                        auto
                    } else {
                        BanRecognizer.recognizeAt(
                            shot.pixels,
                            shot.width,
                            shot.height,
                            cal,
                            features,
                        )
                    }
                }
            }
            // 已经选好的位置不用再报：用户要的是「补空位」，不是把整排重填一遍
            val skipped = picks.indices
                .filter { existingPicks.getOrNull(it) != null }
                .toSet()
            val pending = picks.indices.any { it !in skipped && picks[it].brawlerId > 0 }
            if (hits.isEmpty() && !pending) {
                CapturePhase.Empty
            } else {
                CapturePhase.Preview(hits, picks, skipped)
            }
        } catch (e: CaptureException) {
            CapturePhase.Failed(e.reason)
        } catch (e: Exception) {
            CapturePhase.Failed(CaptureException.Reason.FAILED)
        }
    }

    suspend fun refresh() {
        if (!ScreenCapture.isSupported) {
            phase = CapturePhase.Unsupported
            return
        }
        val granted = ScreenCapture.isGranted
        if (!granted) {
            phase = CapturePhase.Guide(false, ScreenCapture.isIgnoringBatteryOptimizations(context))
            return
        }
        ScreenCapture.rememberGranted(context)
        runCapture()
    }

    LaunchedEffect(Unit) { refresh() }

    // 用户去系统设置开权限时应用会退到后台，回来时 Composition 不会重建、
    // LaunchedEffect 也不会重跑。这里挂一个 ON_RESUME 观察者，回来立刻重查一次。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event != Lifecycle.Event.ON_RESUME) return@LifecycleEventObserver
            val waiting = phase is CapturePhase.Guide ||
                (phase as? CapturePhase.Failed)?.reason == CaptureException.Reason.DISABLED
            if (waiting) scope.launch { refresh() }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            // 跳过半展开：预览条数不固定，停在半高会让下方的「重扫 / 填入」被挡住
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        // 列表按窗口剩余高度收缩：横屏窗口只有 360~410dp，固定按 380dp 撑开时
        // 六条结果会把下方按钮整排挤出屏幕，用户怎么上滑都拉不出来
        val listMaxHeight = (LocalWindowHeightDp.current - SHEET_CHROME_HEIGHT)
            .coerceIn(72.dp, 380.dp)
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.CameraAlt,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.capture_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = null, Modifier.size(18.dp))
                }
            }

            when (val current = phase) {
                CapturePhase.Checking -> HintText(stringResource(R.string.capture_checking))

                CapturePhase.Unsupported -> HintText(stringResource(R.string.capture_unsupported))

                is CapturePhase.Guide -> GuideBody(
                    granted = current.granted,
                    batteryOk = current.batteryOk,
                    onOpenAccessibility = { ScreenCapture.openAccessibilitySettings(context) },
                    onRequestBattery = { ScreenCapture.requestIgnoreBattery(context) },
                    onRecheck = { scope.launch { refresh() } },
                )

                CapturePhase.Capturing -> HintText(stringResource(R.string.capture_capturing))

                CapturePhase.Empty -> EmptyBody(
                    isPickMode = mode == CaptureMode.PICK,
                    pickCalibrated = pickCalibration != null,
                    onRescan = { scope.launch { runCapture() } },
                )

                is CapturePhase.Preview -> PreviewBody(
                    hits = current.hits,
                    picks = current.picks,
                    skippedPicks = current.skippedPicks,
                    listMaxHeight = listMaxHeight,
                    overrides = overrides,
                    pickOverrides = pickOverrides,
                    index = index,
                    languageTag = languageTag,
                    onRescan = { scope.launch { runCapture() } },
                    onFix = { slot, id -> overrides = overrides + (slot to id) },
                    onPickFix = { slot, id -> pickOverrides = pickOverrides + (slot to id) },
                    onApply = {
                        val (ally, enemy) = splitSides(current.hits)
                        fun idOf(slot: Int) = overrides[slot] ?: current.hits[slot].brawlerId
                        val (allyPicks, enemyPicks) = splitSides(current.picks)
                        // 分数太低的多半是空位（显示问号那种），按 null 传下去、
                        // 交给 applyPicks 保留原值，别把占位符认成英雄
                        fun pickIdOf(slot: Int): Int? {
                            if (slot in current.skippedPicks) return null
                            val hit = current.picks[slot]
                            val id = pickOverrides[slot] ?: hit.brawlerId
                            return if (pickOverrides[slot] != null || hit.score >= PICK_MIN_SCORE) id else null
                        }
                        onApply(
                            ally.map(::idOf),
                            enemy.map(::idOf),
                            allyPicks.map(::pickIdOf),
                            enemyPicks.map(::pickIdOf),
                        )
                        onDismiss()
                    },
                )

                is CapturePhase.Failed -> FailedBody(
                    reason = current.reason,
                    onOpenAccessibility = { ScreenCapture.openAccessibilitySettings(context) },
                    onRetry = { scope.launch { runCapture() } },
                )
            }

            Spacer(Modifier.height(16.dp))
        }
    }

}

@Composable
private fun HintText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp),
    )
}

@Composable
private fun GuideBody(
    granted: Boolean,
    batteryOk: Boolean,
    onOpenAccessibility: () -> Unit,
    onRequestBattery: () -> Unit,
    onRecheck: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.capture_guide_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        GuideStep(
            label = stringResource(R.string.capture_step_permission),
            done = granted,
            onOpen = onOpenAccessibility,
        )
        GuideStep(
            label = stringResource(R.string.capture_step_battery),
            done = batteryOk,
            onOpen = onRequestBattery,
        )
        OutlinedButton(
            onClick = onRecheck,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 10.dp),
        ) {
            Icon(Icons.Rounded.Shield, contentDescription = null, Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.capture_recheck))
        }
    }
}

@Composable
private fun GuideStep(label: String, done: Boolean, onOpen: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (done) {
            Text(
                text = stringResource(R.string.capture_step_done),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        } else {
            TextButton(onClick = onOpen) {
                Text(stringResource(R.string.capture_step_open))
            }
        }
    }
}

@Composable
private fun PreviewBody(
    hits: List<BanHit>,
    picks: List<BanHit>,
    skippedPicks: Set<Int>,
    listMaxHeight: Dp,
    overrides: Map<Int, Int>,
    pickOverrides: Map<Int, Int>,
    index: MetaIndex,
    languageTag: String,
    onRescan: () -> Unit,
    onFix: (Int, Int) -> Unit,
    onPickFix: (Int, Int) -> Unit,
    onApply: () -> Unit,
) {
    val (ally, enemy) = splitSides(hits)
    val (allyPicks, enemyPicks) = splitSides(picks)
    val guessed = ally.size != 3 || enemy.size != 3
    var fixing by remember { mutableStateOf<Int?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = listMaxHeight)
            .fastVerticalScroll(),
    ) {
        if (ally.isNotEmpty()) {
            SectionLabel(stringResource(R.string.capture_ally_bans))
            ally.forEach { slot ->
                HitRow(
                    hit = hits[slot],
                    currentId = overrides[slot] ?: hits[slot].brawlerId,
                    expanded = fixing == slot,
                    index = index,
                    languageTag = languageTag,
                    onToggleFix = { fixing = if (fixing == slot) null else slot },
                    onPick = { id ->
                        onFix(slot, id)
                        fixing = null
                    },
                )
            }
        }
        if (picks.isNotEmpty()) {
            // 只认 pick 的时候（ban 已满）按阵营分开列，顺序就是框选顺序
            @Composable
            fun PickRow(slot: Int) {
                if (slot in skippedPicks) return
                // 分数不够就当成空位显示，别把一个没把握的名字摆出来
                val confident = pickOverrides[slot] != null || picks[slot].score >= PICK_MIN_SCORE
                HitRow(
                    hit = picks[slot],
                    currentId = pickOverrides[slot] ?: if (confident) picks[slot].brawlerId else -1,
                    expanded = fixing == 100 + slot,
                    index = index,
                    languageTag = languageTag,
                    onToggleFix = { fixing = if (fixing == 100 + slot) null else 100 + slot },
                    onPick = { id ->
                        onPickFix(slot, id)
                        fixing = null
                    },
                )
            }
            if (hits.isEmpty()) {
                if (allyPicks.isNotEmpty()) {
                    SectionLabel(stringResource(R.string.capture_ally_picks))
                    allyPicks.forEach { PickRow(it) }
                }
                if (enemyPicks.isNotEmpty()) {
                    SectionLabel(stringResource(R.string.capture_enemy_picks))
                    enemyPicks.forEach { PickRow(it) }
                }
            } else {
                SectionLabel(stringResource(R.string.capture_picks))
                (allyPicks + enemyPicks).forEach { PickRow(it) }
            }
        }
        if (enemy.isNotEmpty()) {
            SectionLabel(stringResource(R.string.capture_enemy_bans))
            enemy.forEach { slot ->
                HitRow(
                    hit = hits[slot],
                    currentId = overrides[slot] ?: hits[slot].brawlerId,
                    expanded = fixing == slot,
                    index = index,
                    languageTag = languageTag,
                    onToggleFix = { fixing = if (fixing == slot) null else slot },
                    onPick = { id ->
                        onFix(slot, id)
                        fixing = null
                    },
                )
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(
            onClick = onRescan,
            modifier = Modifier
                .weight(1f)
                .height(42.dp),
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.capture_rescan))
        }
        Button(
            onClick = onApply,
            modifier = Modifier
                .weight(1f)
                .height(42.dp),
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null, Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.capture_apply))
        }
    }

    Text(
        text = stringResource(
            if (guessed) R.string.capture_hint_order else R.string.capture_hint,
        ),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
}

/**
 * 把识别结果分成 3+3，返回的是 hits 里的下标（用户改过的槽位按下标记）。
 *
 * 归属判不准时（某一边凑不满 3 个）就不按归属分，直接按识别顺序——名单面板那两组
 * 本来就是一上一下按顺序出的，前三个填己方、后三个填敌方。宁可敌我搞反，
 * 也不要把识别到的英雄丢掉。
 */
private fun splitSides(hits: List<BanHit>): Pair<List<Int>, List<Int>> {
    val ally = hits.indices.filter { hits[it].badge.side == BadgeSide.ALLY }
    val enemy = hits.indices.filter { hits[it].badge.side == BadgeSide.ENEMY }
    return if (ally.size == 3 && enemy.size == 3) {
        ally to enemy
    } else {
        hits.indices.take(3) to hits.indices.drop(3).take(3)
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
    )
}

/**
 * 一条识别结果。
 *
 * 刻意不标「对/错」：实测按分数下结论会把错的打勾、把对的标待确认，用户反而被误导。
 * 所以每一行都给一个「识别有误？」，点开列出识别器排在前面的几个候选，自己挑。
 */
@Composable
private fun HitRow(
    hit: BanHit,
    currentId: Int,
    expanded: Boolean,
    index: MetaIndex,
    languageTag: String,
    onToggleFix: () -> Unit,
    onPick: (Int) -> Unit,
) {
    val brawler = index.brawlerById[currentId]
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BrawlerAvatar(
                avatarAsset = brawler?.avatarAsset,
                contentDescription = null,
                modifier = Modifier.size(30.dp),
                shape = RoundedCornerShape(8.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = when {
                    currentId <= 0 -> stringResource(R.string.capture_slot_empty)
                    else -> brawler?.names?.forLanguageTag(languageTag) ?: "#$currentId"
                },
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.capture_fix),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clickable(onClick = onToggleFix)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
            )
        }
        if (expanded) {
            Column(modifier = Modifier.padding(start = 38.dp, bottom = 6.dp)) {
                hit.alternatives.forEach { id ->
                    CandidateRow(id, index, languageTag, onPick)
                }
            }
        }
    }
}

@Composable
private fun CandidateRow(id: Int, index: MetaIndex, languageTag: String, onPick: (Int) -> Unit) {
    val brawler = index.brawlerById[id]
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onPick(id) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BrawlerAvatar(
            avatarAsset = brawler?.avatarAsset,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            shape = RoundedCornerShape(6.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = brawler?.names?.forLanguageTag(languageTag) ?: "#$id",
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun EmptyBody(isPickMode: Boolean, pickCalibrated: Boolean, onRescan: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(
                when {
                    // 点了「识别 pick」但没框过 pick 位：先去设置里框
                    isPickMode && !pickCalibrated -> R.string.capture_empty_pick_uncalibrated
                    isPickMode -> R.string.capture_empty_pick
                    else -> R.string.capture_empty
                },
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        Button(onClick = onRescan, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.capture_rescan))
        }
    }
}

@Composable
private fun FailedBody(
    reason: CaptureException.Reason,
    onOpenAccessibility: () -> Unit,
    onRetry: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val message = when (reason) {
            CaptureException.Reason.UNSUPPORTED -> R.string.capture_unsupported
            CaptureException.Reason.DISABLED -> R.string.capture_disabled
            CaptureException.Reason.FAILED -> R.string.capture_failed
        }
        Text(
            text = stringResource(message),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        if (reason == CaptureException.Reason.DISABLED) {
            OutlinedButton(onClick = onOpenAccessibility, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.capture_step_open))
            }
        }
        if (reason != CaptureException.Reason.UNSUPPORTED) {
            Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.capture_retry))
            }
        }
    }
}

/* ------------------------------------------------------------------ *
 * 特征文件
 * ------------------------------------------------------------------ */

/** 150 KB 的特征只解一次；解出来是十几个 IntArray，常驻内存没有压力。 */
private var cachedFeatures: PinFeatures? = null

/**
 * 预览弹层里列表以外的固定高度：标题行 48 + 按钮 50 + 提示 24 + 底部留白 16，
 * 再加拖拽手柄、系统栏和弹层顶部留白的余量。列表上限 = 窗口高度 - 这个值。
 */
private val SHEET_CHROME_HEIGHT = 230.dp

/** pick 识别开关：模板已换成 Fan Kit 的 Portrait，先用真实样本验过再决定 */
private const val PICK_RECOGNITION_READY = true

/**
 * pick 位模板文件：目前是用英雄头像凑的，但游戏里 pick 位画的是**模型渲染特写**，
 * 两者对不上（拿 NANI 的已知样本试过，头像模板下它排 42~95 名）。等拿到正确的
 * 素材重建这个文件即可，代码不用改。
 */
/**
 * pick 位低于这个分数就当成空位（没选、显示问号）。
 * 实测正确匹配在 0.73~0.95，认错的都在 0.65 以下，0.70 附近是分界。
 */
private const val PICK_MIN_SCORE = 0.70f

private var cachedPortraits: PickFeatures? = null

/** pick 位用的横版头像模板，和 ban 位的 pin 模板分开解 */
private suspend fun loadPortraitFeatures(context: Context): PickFeatures {
    cachedPortraits?.let { return it }
    return withContext(Dispatchers.IO) {
        cachedPortraits ?: PickFeatures.parse(
            context.assets.open("pins/pick-features.bin").use { it.readBytes() },
        ).also { cachedPortraits = it }
    }
}

private suspend fun loadFeatures(context: Context): PinFeatures {
    cachedFeatures?.let { return it }
    return withContext(Dispatchers.IO) {
        cachedFeatures ?: PinFeatures.parse(
            context.assets.open("pins/features.bin").use { it.readBytes() },
        ).also { cachedFeatures = it }
    }
}
