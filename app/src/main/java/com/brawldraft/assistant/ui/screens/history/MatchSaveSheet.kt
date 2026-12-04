package com.brawldraft.assistant.ui.screens.history

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.brawldraft.assistant.R
import com.brawldraft.assistant.data.engine.MetaIndex
import com.brawldraft.assistant.data.model.MatchRecord
import com.brawldraft.assistant.data.model.MatchResult
import com.brawldraft.assistant.data.model.MatchScore
import com.brawldraft.assistant.data.model.ObjectiveKind
import com.brawldraft.assistant.data.model.PlayerStat
import com.brawldraft.assistant.ui.image.BrawlerAvatar
import com.brawldraft.assistant.ui.theme.SemanticColors
import com.brawldraft.assistant.ui.theme.TeamColors
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/** 大数值统一按「万」录入：界面 `8.02` ↔ 存储 `80200`。 */
private const val WAN = 10000

/** 未保存的 6 人输入随 SavedState 走，旋转 / 进程回收后继续编辑。 */
private val StatDraftsSaver = Saver<SnapshotStateList<StatDraft>, String>(
    save = { drafts ->
        JSONArray().apply {
            drafts.forEach { draft ->
                put(
                    JSONObject().apply {
                        put("k", draft.kills)
                        put("d", draft.deaths)
                        put("dm", draft.damage)
                        put("h", draft.healing)
                        put("t", draft.taken)
                        put("o", draft.objective)
                        put("self", draft.isSelf)
                        put("star", draft.isStar)
                    },
                )
            }
        }.toString()
    },
    restore = { raw ->
        mutableStateListOf<StatDraft>().apply {
            runCatching { JSONArray(raw) }.getOrNull()?.let { array ->
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    add(
                        StatDraft(
                            kills = item.optString("k"),
                            deaths = item.optString("d"),
                            damage = item.optString("dm"),
                            healing = item.optString("h"),
                            taken = item.optString("t"),
                            objective = item.optString("o"),
                            isSelf = item.optBoolean("self"),
                            isStar = item.optBoolean("star"),
                        ),
                    )
                }
            }
        }
    },
)

/**
 * 战绩录入抽屉。
 *
 * 三个入口共用这一份：
 * - BP 选完 6 手后「记录本局」（[isNew] = true）；
 * - 战绩卡片「补录 / 编辑」（编辑已有记录）；
 * - 复盘浮层底部「编辑战绩」。
 *
 * 交互取舍：
 * - **顶部直接进比分**：暂存阵容由「本局 BP 已完成」页的快捷按钮负责，抽屉里不再重复
 *   放一枚同功能卡片；
 * - **我方 / 敌方分栏**：一次只铺当前阵营 3 行，6 行全平铺会把抽屉撑到两屏；
 * - **底部固定保存栏**：只选了比分或填了半行也能随时保存，不用滑到底；
 * - 大数值按「万」录入（`8.02` = `80200`），结算面板就是万级量级，手机上一个
 *   5 位数键盘敲起来太慢；
 * - 数值输入框**不做默认 0**：空串就是「没填」，0 才是真的 0。用 0 兜底会让复盘引擎
 *   把「没记录」当成「零输出」。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MatchSaveSheet(
    index: MetaIndex,
    record: MatchRecord,
    isNew: Boolean,
    languageTag: String,
    /** false = 当前页面没有复盘出口，主按钮退回「保存」，不承诺跳转 */
    allowReview: Boolean = true,
    onDismiss: () -> Unit,
    onSave: (MatchRecord) -> Unit,
    onSaveAndReview: (MatchRecord) -> Unit,
) {
    val objectiveKind = ObjectiveKind.of(record.mode)
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    var score by rememberSaveable { mutableStateOf(record.score) }
    /** 战绩分栏：false = 我方，true = 敌方。一次只渲染一边的 3 行。 */
    var enemyTab by rememberSaveable { mutableStateOf(false) }
    val allyDrafts = rememberSaveable(saver = StatDraftsSaver) {
        mutableStateListOf<StatDraft>().apply {
            record.statsOf(ally = true).forEach { add(StatDraft.from(it, objectiveKind)) }
        }
    }
    val enemyDrafts = rememberSaveable(saver = StatDraftsSaver) {
        mutableStateListOf<StatDraft>().apply {
            record.statsOf(ally = false).forEach { add(StatDraft.from(it, objectiveKind)) }
        }
    }

    /** 全场单项最高（6 人一起比），用于输入框的金标。 */
    val leaders = remember(allyDrafts.toList(), enemyDrafts.toList(), objectiveKind) {
        computeLeaders(allyDrafts.toList(), enemyDrafts.toList(), objectiveKind)
    }

    fun build(nextScore: MatchScore?): MatchRecord = record.copy(
        result = nextScore?.result ?: MatchResult.Pending,
        score = nextScore,
        allyStats = allyDrafts.mapIndexed { i, draft ->
            draft.toStat(record.allyPicks.getOrNull(i) ?: 0, objectiveKind)
        },
        enemyStats = enemyDrafts.mapIndexed { i, draft ->
            draft.toStat(record.enemyPicks.getOrNull(i) ?: 0, objectiveKind)
        },
        updatedAt = System.currentTimeMillis(),
    )

    fun isDirty(): Boolean =
        score != null || allyDrafts.any { it.hasInput } || enemyDrafts.any { it.hasInput }

    fun close() {
        if (isDirty()) onSave(build(score)) else onDismiss()
    }

    /** 「我」全局最多一个，切换时把同队其它人清掉。 */
    fun toggleSelf(position: Int) {
        val next = !allyDrafts[position].isSelf
        for (i in allyDrafts.indices) {
            allyDrafts[i] = allyDrafts[i].copy(isSelf = i == position && next)
        }
    }

    /** 「最佳」跨双方最多一个，点亮一边时把另一边的标记撤掉。 */
    fun toggleStar(position: Int, enemy: Boolean) {
        val list = if (enemy) enemyDrafts else allyDrafts
        val next = !list[position].isStar
        for (i in list.indices) list[i] = list[i].copy(isStar = i == position && next)
        val other = if (enemy) allyDrafts else enemyDrafts
        for (i in other.indices) other[i] = other[i].copy(isStar = false)
    }

    ModalBottomSheet(onDismissRequest = { close() }, sheetState = sheetState) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .align(Alignment.Center),
        ) {
            // 头部：这一局是哪张图、哪个模式
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(
                            if (isNew) R.string.save_title else R.string.save_edit_title,
                        ),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "${index.mapNames(record.mapName)?.forLanguageTag(languageTag) ?: record.mapName} · " +
                            (index.modeConfig(record.mode)?.names?.forLanguageTag(languageTag) ?: record.mode),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { close() }) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.save_close),
                    )
                }
            }

            // 表单区：内容短时抽屉跟着收窄，内容长时只滚动这一段，底部保存栏始终可见
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 4.dp),
            ) {
                Spacer(Modifier.height(8.dp))

                // 胜负与比分：4 枚胶囊，点中即选，再点取消回到待补录
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.save_score_title),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(R.string.save_score_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MatchScore.OPTIONS.forEach { option ->
                        val selected = score == option
                        val tone = if (option.isWin) {
                            SemanticColors.CounterGood
                        } else {
                            SemanticColors.CounterBad
                        }
                        val prefix = stringResource(
                            if (option.isWin) R.string.save_score_win else R.string.save_score_loss,
                        )
                        FilterChip(
                            selected = selected,
                            onClick = { score = if (selected) null else option },
                            label = {
                                Text(
                                    text = "$prefix ${option.label}",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontSize = 12.sp,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tone.copy(alpha = 0.18f),
                                selectedLabelColor = tone,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                selectedBorderColor = tone.copy(alpha = 0.6f),
                            ),
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                // 双方战绩（选填）：标题 + 我方 / 敌方分栏
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.save_stats_title),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(R.string.save_stats_optional),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(Modifier.height(6.dp))

                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    val labels = listOf(
                        stringResource(R.string.save_team_ally),
                        stringResource(R.string.save_team_enemy),
                    )
                    labels.forEachIndexed { position, label ->
                        val enemy = position == 1
                        SegmentedButton(
                            selected = enemyTab == enemy,
                            onClick = { enemyTab = enemy },
                            shape = SegmentedButtonDefaults.itemShape(position, labels.size),
                            icon = {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .background(
                                            color = if (enemy) TeamColors.Enemy else TeamColors.Ally,
                                            shape = CircleShape,
                                        ),
                                )
                            },
                            label = { Text(label) },
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))

                val sideDrafts = if (enemyTab) enemyDrafts else allyDrafts
                val sidePicks = if (enemyTab) record.enemyPicks else record.allyPicks
                val sideKey = if (enemyTab) "e" else "a"
                val sideColor = if (enemyTab) TeamColors.Enemy else TeamColors.Ally

                sideDrafts.forEachIndexed { position, draft ->
                    val brawlerId = sidePicks.getOrNull(position) ?: return@forEachIndexed
                    StatRowEditor(
                        index = index,
                        brawlerId = brawlerId,
                        languageTag = languageTag,
                        draft = draft,
                        sideColor = sideColor,
                        objectiveKind = objectiveKind,
                        allowSelf = !enemyTab,
                        isLeader = { field -> "$sideKey-$position-$field" in leaders },
                        onToggleSelf = if (enemyTab) null else ({ toggleSelf(position) }),
                        onToggleStar = { toggleStar(position, enemyTab) },
                        onChange = { field, value ->
                            if (enemyTab) {
                                enemyDrafts[position] = enemyDrafts[position].with(field, value)
                            } else {
                                allyDrafts[position] = allyDrafts[position].with(field, value)
                            }
                        },
                    )
                }
            }

            // 固定底部保存栏：不随表单滚动，选完比分就能直接保存
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Button(
                onClick = {
                    val next = build(score)
                    if (allowReview && score != null) onSaveAndReview(next) else onSave(next)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .height(48.dp),
                shape = CircleShape,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    stringResource(
                        if (allowReview && score != null) {
                            R.string.save_save_and_review
                        } else {
                            R.string.save_save_match
                        },
                    ),
                )
            }
        }
        }
    }
}

/**
 * 单名英雄的录入行：头像 + 译名 + 我/最佳 + 6 个数字框。
 */
@Composable
private fun StatRowEditor(
    index: MetaIndex,
    brawlerId: Int,
    languageTag: String,
    draft: StatDraft,
    sideColor: Color,
    objectiveKind: ObjectiveKind?,
    allowSelf: Boolean,
    isLeader: (StatField) -> Boolean,
    onToggleSelf: (() -> Unit)?,
    onToggleStar: () -> Unit,
    onChange: (StatField, String) -> Unit,
) {
    val brawler = index.brawlerById[brawlerId]
    val wanUnit = stringResource(R.string.save_unit_wan)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrawlerAvatar(
                    avatarAsset = brawler?.avatarAsset,
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                    shape = RoundedCornerShape(7.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = brawler?.names?.forLanguageTag(languageTag) ?: "#$brawlerId",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (allowSelf && onToggleSelf != null) {
                    FlagChip(
                        active = draft.isSelf,
                        label = stringResource(R.string.save_self),
                        icon = Icons.Rounded.Person,
                        activeColor = MaterialTheme.colorScheme.primary,
                        onClick = onToggleSelf,
                    )
                    Spacer(Modifier.width(4.dp))
                }
                FlagChip(
                    active = draft.isStar,
                    label = stringResource(R.string.save_star),
                    icon = Icons.Rounded.EmojiEvents,
                    activeColor = SemanticColors.Gold,
                    onClick = onToggleStar,
                )
            }

            Spacer(Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatField(
                    label = stringResource(R.string.save_kills),
                    value = draft.kills,
                    gold = isLeader(StatField.Kills),
                    onChange = { onChange(StatField.Kills, it) },
                    modifier = Modifier.weight(1f),
                )
                StatField(
                    label = stringResource(R.string.save_deaths),
                    value = draft.deaths,
                    gold = false,
                    onChange = { onChange(StatField.Deaths, it) },
                    modifier = Modifier.weight(1f),
                )
                StatField(
                    label = stringResource(R.string.save_damage),
                    value = draft.damage,
                    unit = wanUnit,
                    gold = isLeader(StatField.Damage),
                    onChange = { onChange(StatField.Damage, it) },
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(6.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatField(
                    label = stringResource(R.string.save_healing),
                    value = draft.healing,
                    unit = wanUnit,
                    gold = isLeader(StatField.Healing),
                    onChange = { onChange(StatField.Healing, it) },
                    modifier = Modifier.weight(1f),
                )
                StatField(
                    label = stringResource(R.string.save_damage_taken),
                    value = draft.taken,
                    unit = wanUnit,
                    gold = isLeader(StatField.Taken),
                    onChange = { onChange(StatField.Taken, it) },
                    modifier = Modifier.weight(1f),
                )
                if (objectiveKind != null) {
                    StatField(
                        label = stringResource(objectiveKind.labelRes),
                        value = draft.objective,
                        unit = if (objectiveKind.isWan) wanUnit else null,
                        gold = isLeader(StatField.Objective),
                        onChange = { onChange(StatField.Objective, it) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** 「我 / 最佳」轻量切换标签。 */
@Composable
private fun FlagChip(
    active: Boolean,
    label: String,
    icon: ImageVector,
    activeColor: Color,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = active,
        onClick = onClick,
        label = { Text(label, fontSize = 10.sp) },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = activeColor.copy(alpha = 0.18f),
            selectedLabelColor = activeColor,
            selectedLeadingIconColor = activeColor,
        ),
    )
}

/**
 * 紧凑数字输入框。
 *
 * [unit] 有值时右侧显示单位角标（万），此时接受小数点；否则只收非负整数。
 * [gold] 是「全场最高」的金标高亮。
 */
@Composable
private fun StatField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    gold: Boolean = false,
    onChange: (String) -> Unit,
) {
    val tone = if (gold) SemanticColors.Gold else MaterialTheme.colorScheme.outline
    Column(modifier = modifier) {
        Text(
            text = label,
            fontSize = 9.sp,
            lineHeight = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (gold) SemanticColors.Gold else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = value,
            onValueChange = { raw ->
                onChange(if (unit != null) sanitizeWan(raw) else raw.filter { it.isDigit() })
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            textStyle = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            placeholder = {
                Text("—", style = MaterialTheme.typography.bodySmall)
            },
            suffix = unit?.let { { Text(it, fontSize = 9.sp) } },
            singleLine = true,
            shape = RoundedCornerShape(8.dp),
            keyboardOptions = KeyboardOptions(
                keyboardType = if (unit != null) KeyboardType.Decimal else KeyboardType.Number,
            ),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = tone,
                unfocusedBorderColor = if (gold) tone.copy(alpha = 0.7f) else tone.copy(alpha = 0.5f),
            ),
        )
    }
}

/* ------------------------------------------------------------------ *
 * 草稿与解析
 * ------------------------------------------------------------------ */

/** 参与金标比较的项（死亡不算领跑项）。 */
internal enum class StatField {
    Kills,
    Deaths,
    Damage,
    Healing,
    Taken,
    Objective,
}

/** 输入框草稿：数值一律以字符串保存，空串 = 未填。 */
internal data class StatDraft(
    val kills: String = "",
    val deaths: String = "",
    val damage: String = "",
    val healing: String = "",
    val taken: String = "",
    val objective: String = "",
    val isSelf: Boolean = false,
    val isStar: Boolean = false,
) {
    val hasInput: Boolean
        get() = kills.isNotBlank() || deaths.isNotBlank() || damage.isNotBlank() ||
            healing.isNotBlank() || taken.isNotBlank() || objective.isNotBlank() ||
            isSelf || isStar

    fun with(field: StatField, value: String): StatDraft = when (field) {
        StatField.Kills -> copy(kills = value)
        StatField.Deaths -> copy(deaths = value)
        StatField.Damage -> copy(damage = value)
        StatField.Healing -> copy(healing = value)
        StatField.Taken -> copy(taken = value)
        StatField.Objective -> copy(objective = value)
    }

    /** 原始数值（金标比较用）。 */
    fun rawOf(field: StatField, objectiveKind: ObjectiveKind?): Int? = when (field) {
        StatField.Kills -> intOf(kills)
        // 死亡不是领跑项，永远不参与金标比较
        StatField.Deaths -> null
        StatField.Damage -> parseWan(damage)
        StatField.Healing -> parseWan(healing)
        StatField.Taken -> parseWan(taken)
        StatField.Objective -> if (objectiveKind?.isWan == true) {
            parseWan(objective)
        } else {
            intOf(objective)
        }
    }

    fun toStat(brawlerId: Int, objectiveKind: ObjectiveKind?): PlayerStat = PlayerStat(
        brawlerId = brawlerId,
        kills = intOf(kills),
        deaths = intOf(deaths),
        damage = parseWan(damage),
        healing = parseWan(healing),
        damageTaken = parseWan(taken),
        // 淘汰赛没有第 5 项，历史里残留的值也一并清成 null
        objectiveValue = if (objectiveKind == null) null else rawOf(StatField.Objective, objectiveKind),
        isSelf = isSelf,
        isStarPlayer = isStar,
    )

    companion object {
        fun from(stat: PlayerStat, objectiveKind: ObjectiveKind?): StatDraft = StatDraft(
            kills = stat.kills?.toString().orEmpty(),
            deaths = stat.deaths?.toString().orEmpty(),
            damage = formatWan(stat.damage),
            healing = formatWan(stat.healing),
            taken = formatWan(stat.damageTaken),
            objective = if (objectiveKind?.isWan == true) {
                formatWan(stat.objectiveValue)
            } else {
                stat.objectiveValue?.toString().orEmpty()
            },
            isSelf = stat.isSelf,
            isStar = stat.isStarPlayer,
        )
    }
}

/**
 * 全场单项最高（6 人一起比）：返回 `${side}-${index}-${field}` 集合。
 * 只统计「有值且 > 0」的项，并列都算领跑——和游戏结算面板的金标口径一致。
 */
private fun computeLeaders(
    ally: List<StatDraft>,
    enemy: List<StatDraft>,
    objectiveKind: ObjectiveKind?,
): Set<String> {
    val rows = buildList {
        ally.forEachIndexed { i, draft -> add(Triple("a", i, draft)) }
        enemy.forEachIndexed { i, draft -> add(Triple("e", i, draft)) }
    }
    val best = HashMap<StatField, Int>()
    for (field in StatField.entries) best[field] = 0
    for ((_, _, draft) in rows) {
        for (field in StatField.entries) {
            if (field == StatField.Objective && objectiveKind == null) continue
            val value = draft.rawOf(field, objectiveKind) ?: continue
            if (value > (best[field] ?: 0)) best[field] = value
        }
    }
    val keys = HashSet<String>()
    for ((side, index, draft) in rows) {
        for (field in StatField.entries) {
            if (field == StatField.Objective && objectiveKind == null) continue
            val value = draft.rawOf(field, objectiveKind) ?: continue
            if (value > 0 && value == best[field]) keys += "$side-$index-$field"
        }
    }
    return keys
}

private fun intOf(text: String): Int? {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return null
    return trimmed.toIntOrNull()?.takeIf { it >= 0 }
}

/** 输入框文本 → 原始整数；空串 / 非法 / 负数 → null。 */
internal fun parseWan(text: String): Int? {
    val trimmed = text.trim()
    if (trimmed.isEmpty() || trimmed == ".") return null
    val value = trimmed.toDoubleOrNull() ?: return null
    if (value < 0) return null
    return (value * WAN).roundToInt()
}

/** 原始整数 → 输入框文本（最多 2 位小数，去掉无意义的尾零）。 */
internal fun formatWan(value: Int?): String {
    if (value == null) return ""
    val wan = (value.toDouble() / WAN * 100).roundToInt() / 100.0
    return if (wan == wan.toLong().toDouble()) wan.toLong().toString() else wan.toString()
}

/** 输入过程中的清洗：只留数字与一个小数点，小数最多 2 位。 */
internal fun sanitizeWan(text: String): String {
    val cleaned = text.filter { it.isDigit() || it == '.' }
    val head = cleaned.substringBefore('.', cleaned)
    if (!cleaned.contains('.')) return head
    val rest = cleaned.substringAfter('.').filter { it.isDigit() }.take(2)
    return "$head.$rest"
}
