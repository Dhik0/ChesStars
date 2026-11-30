package com.brawldraft.assistant.ui.screens.history

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import kotlin.math.roundToInt

/** 大数值统一按「万」录入：界面 `8.02` ↔ 存储 `80200`。 */
private const val WAN = 10000

/** 敌方折叠区的展开 / 收起时长。展开比收起略慢，收起要立刻把空间还给按钮。 */
private const val ENEMY_SECTION_MS = 220
private const val ENEMY_SECTION_EXIT_MS = 180

/**
 * 战绩录入抽屉。
 *
 * 三个入口共用这一份：
 * - BP 选完 6 手后「记录本局」（[isNew] = true）；
 * - 战绩卡片「补录 / 编辑」（编辑已有记录）；
 * - 复盘浮层底部「编辑战绩」。
 *
 * 交互取舍：
 * - **默认只展开我方 3 人**，敌方折叠成一行可点开的区域——大多数人只记得自己队的
 *   数据，把 6 行摊开会让抽屉长到必须滚两屏；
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
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var score by remember { mutableStateOf(record.score) }
    val allyDrafts = remember {
        mutableStateListOf<StatDraft>().apply {
            record.statsOf(ally = true).forEach { add(StatDraft.from(it, objectiveKind)) }
        }
    }
    val enemyDrafts = remember {
        mutableStateListOf<StatDraft>().apply {
            record.statsOf(ally = false).forEach { add(StatDraft.from(it, objectiveKind)) }
        }
    }
    var enemyExpanded by remember {
        mutableStateOf(record.enemyStats.any { it.hasAnyStat })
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

    ModalBottomSheet(onDismissRequest = { close() }, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 16.dp),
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

            Spacer(Modifier.height(8.dp))

            // 胜负与比分：4 枚胶囊，点中即选，再点取消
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
                    val tone = if (option.isWin) SemanticColors.CounterGood else SemanticColors.CounterBad
                    FilterChip(
                        selected = selected,
                        onClick = { score = if (selected) null else option },
                        label = { Text(option.label) },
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

            Spacer(Modifier.height(8.dp))

            // 我方 3 人：默认展开
            TeamHeader(title = stringResource(R.string.save_team_ally), color = TeamColors.Ally)
            allyDrafts.forEachIndexed { position, draft ->
                val brawlerId = record.allyPicks.getOrNull(position) ?: return@forEachIndexed
                StatRowEditor(
                    index = index,
                    brawlerId = brawlerId,
                    languageTag = languageTag,
                    draft = draft,
                    sideColor = TeamColors.Ally,
                    objectiveKind = objectiveKind,
                    allowSelf = true,
                    isLeader = { field -> "${'a'}-$position-$field" in leaders },
                    onToggleSelf = {
                        val next = !allyDrafts[position].isSelf
                        for (i in allyDrafts.indices) {
                            allyDrafts[i] = allyDrafts[i].copy(isSelf = i == position && next)
                        }
                    },
                    onToggleStar = {
                        val next = !allyDrafts[position].isStar
                        for (i in allyDrafts.indices) {
                            allyDrafts[i] = allyDrafts[i].copy(isStar = i == position && next)
                        }
                        for (i in enemyDrafts.indices) {
                            enemyDrafts[i] = enemyDrafts[i].copy(isStar = false)
                        }
                    },
                    onChange = { field, value -> allyDrafts[position] = allyDrafts[position].with(field, value) },
                )
            }

            Spacer(Modifier.height(6.dp))

            // 敌方 3 人：折叠区，需要时才展开
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.save_team_enemy),
                    style = MaterialTheme.typography.labelLarge,
                    color = TeamColors.Enemy,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(R.string.save_enemy_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                IconButton(onClick = { enemyExpanded = !enemyExpanded }) {
                    Icon(
                        imageVector = if (enemyExpanded) {
                            Icons.Rounded.ExpandLess
                        } else {
                            Icons.Rounded.ExpandMore
                        },
                        contentDescription = null,
                    )
                }
            }

            AnimatedVisibility(
                visible = enemyExpanded,
                enter = expandVertically(
                    animationSpec = tween(ENEMY_SECTION_MS, easing = FastOutSlowInEasing),
                    expandFrom = Alignment.Top,
                ) + fadeIn(tween(ENEMY_SECTION_MS, easing = FastOutSlowInEasing)),
                exit = shrinkVertically(
                    animationSpec = tween(ENEMY_SECTION_EXIT_MS, easing = FastOutSlowInEasing),
                    shrinkTowards = Alignment.Top,
                ) + fadeOut(tween(ENEMY_SECTION_EXIT_MS, easing = FastOutSlowInEasing)),
            ) {
                Column {
                    enemyDrafts.forEachIndexed { position, draft ->
                        val brawlerId = record.enemyPicks.getOrNull(position) ?: return@forEachIndexed
                        StatRowEditor(
                            index = index,
                            brawlerId = brawlerId,
                            languageTag = languageTag,
                            draft = draft,
                            sideColor = TeamColors.Enemy,
                            objectiveKind = objectiveKind,
                            allowSelf = false,
                            isLeader = { field -> "e-$position-$field" in leaders },
                            onToggleSelf = null,
                            onToggleStar = {
                                val next = !enemyDrafts[position].isStar
                                for (i in enemyDrafts.indices) {
                                    enemyDrafts[i] = enemyDrafts[i].copy(isStar = i == position && next)
                                }
                                for (i in allyDrafts.indices) {
                                    allyDrafts[i] = allyDrafts[i].copy(isStar = false)
                                }
                            },
                            onChange = { field, value ->
                                enemyDrafts[position] = enemyDrafts[position].with(field, value)
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { onSave(build(null)) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                ) {
                    Text(stringResource(R.string.save_quick))
                }
                Button(
                    onClick = {
                        val next = build(score)
                        if (allowReview && score != null) onSaveAndReview(next) else onSave(next)
                    },
                    modifier = Modifier
                        .weight(1.3f)
                        .height(48.dp),
                ) {
                    Text(
                        stringResource(
                            if (allowReview) R.string.save_save_and_review else R.string.save_save_only,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun TeamHeader(title: String, color: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(color, RoundedCornerShape(3.dp)),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = color,
        )
    }
}

/** 单名英雄的录入行：头像 + 译名 + 我/最佳 + 6 个数字框。 */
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
