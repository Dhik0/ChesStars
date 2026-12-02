package com.brawldraft.assistant.data.engine

import androidx.compose.runtime.Immutable

/**
 * 对局双方。蓝方固定为我方，红方固定为敌方。
 */
enum class DraftSide {
    ALLY,
    ENEMY,
    ;

    val opponent: DraftSide
        get() = if (this == ALLY) ENEMY else ALLY
}

/** Ban 槽位总数（双方各 3 个，盲 Ban 同时进行）。 */
const val BAN_SLOTS = 6

/** 单边 Ban 位数：前 3 槽属蓝队（己方），后 3 槽属红队（敌方）。 */
const val BAN_SLOTS_PER_TEAM = 3

/** 每队选人位数。 */
const val TEAM_SLOTS = 3

/**
 * 「空 Ban」哨兵：占满当前 Ban 槽但不锁定任何英雄，也不参与推荐计算。
 *
 * 用负数是因为真实英雄 id 都是 8 位正整数，绝不会撞上。
 */
const val EMPTY_BAN = -1

/** 撤回栈上限，与旧工程一致。 */
const val UNDO_LIMIT = 30

/** 激活槽位属于哪一类。 */
enum class ActiveKind {
    BAN,
    ALLY,
    ENEMY,
}

/**
 * 当前激活的槽位。[index] 对 Ban 是 0..5，对选人是 0..2。
 */
@Immutable
data class ActiveSlot(
    val kind: ActiveKind,
    val index: Int,
) {
    val side: DraftSide?
        get() = when (kind) {
            ActiveKind.BAN -> null
            ActiveKind.ALLY -> DraftSide.ALLY
            ActiveKind.ENEMY -> DraftSide.ENEMY
        }
}

/**
 * 一局 BP 的不可变状态。
 *
 * [bans] **定长 6 格**，位置即归属（0-2 蓝 / 3-5 红）。用定长列表而不是「填一个加一个」，
 * 是为了清空中间某格时后面的槽不会整体前移、把红队的 Ban 挤进蓝队。
 *
 * [firstPick] 为 null 表示还没选先手方：进图后的前置态，禁止任何 Ban / Pick 录入。
 */
@Immutable
data class DraftState(
    val mapName: String,
    val mode: String,
    val ally: List<Int> = emptyList(),
    val enemy: List<Int> = emptyList(),
    val bans: List<Int?> = List(BAN_SLOTS) { null },
    val firstPick: DraftSide? = null,
    val active: ActiveSlot = ActiveSlot(ActiveKind.BAN, 0),
)

/** 双方槽位对应的全局顺位号（1-6）。 */
@Immutable
data class SlotPickNumbers(
    val ally: List<Int>,
    val enemy: List<Int>,
)

/** 蛇形顺位序列：先手 A1 → B1 → B2 → A2 → A3 → B3。 */
private val PICK_SEQUENCE = listOf(
    DraftSide.ALLY,
    DraftSide.ENEMY,
    DraftSide.ENEMY,
    DraftSide.ALLY,
    DraftSide.ALLY,
    DraftSide.ENEMY,
)

/** 该英雄是否为空 Ban 占位。 */
fun isEmptyBan(id: Int?): Boolean = id == EMPTY_BAN

/** Ban 槽 index 归属哪一方（0-2 蓝 / 3-5 红）。 */
fun banSideOfIndex(index: Int): DraftSide =
    if (index < BAN_SLOTS_PER_TEAM) DraftSide.ALLY else DraftSide.ENEMY

/** 已选总人数（双方合计）。 */
fun totalPicked(state: DraftState): Int = state.ally.size + state.enemy.size

/** 当前是第几手（1-6）。 */
fun pickNumber(state: DraftState): Int = minOf(6, totalPicked(state) + 1)

/** 当前处于先手位（1-2 选）/ 中位（3-4 选）/ 后手位（5-6 选）。 */
fun currentPosition(state: DraftState): PickPosition {
    val n = pickNumber(state)
    return when {
        n <= 2 -> PickPosition.FIRST
        n >= 5 -> PickPosition.LAST
        else -> PickPosition.MIDDLE
    }
}

/** 已填的 Ban 槽数量（含「空 Ban」占位）——阶段流转按这个判定。 */
fun banCount(state: DraftState): Int = state.bans.count { it != null }

/** 第一个还没填的 Ban 槽 index；全满返回 null。 */
fun firstEmptyBanSlot(state: DraftState): Int? {
    for (i in 0 until BAN_SLOTS) if (state.bans[i] == null) return i
    return null
}

/** 双方所有非空 Ban 的英雄 id（去重；「空 Ban」不贡献任何 id）。 */
fun bannedIds(state: DraftState): List<Int> {
    val out = LinkedHashSet<Int>()
    for (value in state.bans) {
        if (value != null && value != EMPTY_BAN) out += value
    }
    return out.toList()
}

/** 已选（不含 Ban）。 */
fun isPicked(state: DraftState, id: Int): Boolean = id in state.ally || id in state.enemy

/** 该英雄是否已被任意一方 Ban。 */
fun isBanned(state: DraftState, id: Int): Boolean {
    if (id == EMPTY_BAN) return false
    return state.bans.any { it == id }
}

/** 该英雄是否已被指定阵营 Ban 过（同队互斥用）。 */
fun isBannedBySide(state: DraftState, side: DraftSide, id: Int): Boolean {
    if (id == EMPTY_BAN) return false
    return state.bans.withIndex().any { (i, value) ->
        value == id && banSideOfIndex(i) == side
    }
}

/** 是否已占用（被 Ban 或已 Pick）——Pick 池的判定口径，双方 Ban 一并剔除。 */
fun isTaken(state: DraftState, id: Int): Boolean = isBanned(state, id) || isPicked(state, id)

/** 该顺位序列上，第 [n] 手是哪一方（按 firstPick 换算）。 */
fun sideOfPick(state: DraftState, n: Int): DraftSide {
    val base = PICK_SEQUENCE[n.coerceIn(1, 6) - 1]
    if (state.firstPick != DraftSide.ENEMY) return base
    return base.opponent
}

/** 全局蛇形顺位号：先手方拿 1 / 4 / 5，后手方拿 2 / 3 / 6。 */
fun slotPickNumbers(state: DraftState): SlotPickNumbers {
    val ally = ArrayList<Int>(TEAM_SLOTS)
    val enemy = ArrayList<Int>(TEAM_SLOTS)
    for (n in 1..6) {
        if (sideOfPick(state, n) == DraftSide.ALLY) ally += n else enemy += n
    }
    return SlotPickNumbers(ally, enemy)
}

/**
 * 智能跳转：从当前阶段往后找下一个合理空槽。
 *
 * 顺序：先补完当前阶段（Ban 未满继续 Ban），再按 BP 序列推进；全部填满返回 null。
 * Ban 阶段的推进只看「已填槽位数（含空 Ban）」而不是去重后的英雄数——
 * 双方重复 Ban 同一英雄、或连续空 Ban，都不会让流程卡在 Ban 阶段。
 */
fun nextSlot(state: DraftState): ActiveSlot? {
    if (state.active.kind == ActiveKind.BAN) {
        firstEmptyBanSlot(state)?.let { return ActiveSlot(ActiveKind.BAN, it) }
    }

    val n = totalPicked(state) + 1
    for (i in n..6) {
        val side = sideOfPick(state, i)
        val size = if (side == DraftSide.ALLY) state.ally.size else state.enemy.size
        if (size < TEAM_SLOTS) {
            return ActiveSlot(if (side == DraftSide.ALLY) ActiveKind.ALLY else ActiveKind.ENEMY, size)
        }
    }

    // 序列走完但仍有空位（用户手动跳选过）→ 补任意空槽
    if (state.ally.size < TEAM_SLOTS) return ActiveSlot(ActiveKind.ALLY, state.ally.size)
    if (state.enemy.size < TEAM_SLOTS) return ActiveSlot(ActiveKind.ENEMY, state.enemy.size)
    firstEmptyBanSlot(state)?.let { return ActiveSlot(ActiveKind.BAN, it) }
    return null
}

/** 解析实际写入目标：激活槽位有效就用它，否则回退到 [nextSlot]。 */
private fun resolveTargetSlot(state: DraftState): ActiveSlot? {
    val active = state.active
    if (active.kind == ActiveKind.BAN &&
        active.index in 0 until BAN_SLOTS &&
        state.bans[active.index] == null
    ) {
        return active
    }
    if (active.kind == ActiveKind.ALLY && state.ally.size < TEAM_SLOTS) return active
    if (active.kind == ActiveKind.ENEMY && state.enemy.size < TEAM_SLOTS) return active
    return nextSlot(state)
}

/**
 * 填入英雄，返回新状态（纯函数）。
 *
 * Ban 与 Pick 的规则不同：
 * - Pick：任何已被 Ban（双方）或已选的英雄都不能再选；
 * - Ban：允许 Ban 掉对方已经 Ban 的英雄（盲 Ban 重复），但队内 3 位互斥；
 * - 「空 Ban」不锁英雄，可重复填任意槽位。
 *
 * 未选先手方时一律拒绝写入——那时底部面板整体被「蓝先 / 红先」按钮替换。
 */
fun applyPick(state: DraftState, brawlerId: Int): DraftState {
    if (state.firstPick == null) return state
    val target = resolveTargetSlot(state) ?: return state

    val next = when (target.kind) {
        ActiveKind.BAN -> {
            if (brawlerId != EMPTY_BAN) {
                if (isPicked(state, brawlerId)) return state
                if (isBannedBySide(state, banSideOfIndex(target.index), brawlerId)) return state
            }
            val bans = state.bans.toMutableList()
            bans[target.index] = brawlerId
            state.copy(bans = bans)
        }

        ActiveKind.ALLY -> {
            if (isTaken(state, brawlerId)) return state
            state.copy(ally = state.ally + brawlerId)
        }

        ActiveKind.ENEMY -> {
            if (isTaken(state, brawlerId)) return state
            state.copy(enemy = state.enemy + brawlerId)
        }
    }

    return next.copy(active = nextSlot(next) ?: target)
}

/** 清空某个槽位（Ban 位只置 null，后面的槽不前移，避免串队）。 */
fun clearSlot(state: DraftState, slot: ActiveSlot): DraftState {
    val next = when (slot.kind) {
        ActiveKind.BAN -> {
            val bans = state.bans.toMutableList()
            if (slot.index in 0 until BAN_SLOTS) bans[slot.index] = null
            state.copy(bans = bans)
        }

        ActiveKind.ALLY -> state.copy(
            ally = state.ally.filterIndexed { i, _ -> i != slot.index },
        )

        ActiveKind.ENEMY -> state.copy(
            enemy = state.enemy.filterIndexed { i, _ -> i != slot.index },
        )
    }
    return next.copy(active = slot)
}

/** 初始化一局。 */
fun createDraft(
    mapName: String,
    mode: String,
    firstPick: DraftSide? = null,
): DraftState = DraftState(
    mapName = mapName,
    mode = mode,
    firstPick = firstPick,
    active = ActiveSlot(ActiveKind.BAN, 0),
)

/**
 * 重置整局：清空 6 个 Ban 位与双方已选，回到 Ban 第 1 位。
 * 保留地图与先手方（这两项属于「本局设置」，不是对局进度）。
 */
fun resetDraft(state: DraftState): DraftState = state.copy(
    ally = emptyList(),
    enemy = emptyList(),
    bans = List(BAN_SLOTS) { null },
    active = ActiveSlot(ActiveKind.BAN, 0),
)
