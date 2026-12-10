package com.brawldraft.assistant.ui.screens.draft

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import com.brawldraft.assistant.data.engine.ActiveKind
import com.brawldraft.assistant.data.engine.ActiveSlot
import com.brawldraft.assistant.data.engine.BAN_SLOTS
import com.brawldraft.assistant.data.engine.BAN_SLOTS_PER_TEAM
import com.brawldraft.assistant.data.engine.DraftSide
import com.brawldraft.assistant.data.engine.DraftState
import com.brawldraft.assistant.data.engine.EMPTY_BAN
import com.brawldraft.assistant.data.engine.SlotPickNumbers
import com.brawldraft.assistant.data.engine.TEAM_SLOTS
import com.brawldraft.assistant.data.engine.UNDO_LIMIT
import com.brawldraft.assistant.data.engine.applyPick
import com.brawldraft.assistant.data.engine.clearSlot
import com.brawldraft.assistant.data.engine.createDraft
import com.brawldraft.assistant.data.engine.currentPosition
import com.brawldraft.assistant.data.engine.nextSlot
import com.brawldraft.assistant.data.engine.resetDraft
import com.brawldraft.assistant.data.engine.slotPickNumbers
import com.brawldraft.assistant.data.engine.toContext
import com.brawldraft.assistant.data.model.DraftGrade
import com.brawldraft.assistant.data.model.MatchRecord
import com.brawldraft.assistant.data.model.MatchResult
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** 一个选人槽位（界面定位用）。 */
@Immutable
data class DraftSlot(
    val side: DraftSide,
    val index: Int,
)

/**
 * 一局 BP 的会话状态。
 *
 * 真正的对局数据在 [state] 里（不可变的 [DraftState]，含 6 个 Ban 槽与蛇形顺位），
 * 这里额外维护两样东西：
 *
 * 1. **[scores]**：每个英雄落子当时的动态推荐分。槽位展示的是本图静态基础分
 *    （与旧版同口径），而整局评级需要动态分，所以单独存一份，撤回时随状态一起回滚。
 * 2. **撤回栈**：所有会改变 BP 结果的操作都入栈（只切换激活槽位不入栈）。
 *
 * [sessionId] 同时用作战绩记录 id：同一局重复完成不会写出第二条记录。
 */
class DraftSession(
    initial: DraftState = DraftState(mapName = "", mode = ""),
) {
    var state by mutableStateOf(initial)
        private set

    var sessionId by mutableStateOf(UUID.randomUUID().toString())
        private set

    /** 英雄 id → 落子当时的动态分。 */
    var scores by mutableStateOf<Map<Int, Double>>(emptyMap())
        private set

    /** 撤回栈深度；单独暴露成 state 是为了让「撤回」按钮能跟着变灰。 */
    var undoDepth by mutableStateOf(0)
        private set

    private val undoStack = ArrayDeque<Snapshot>()

    private data class Snapshot(
        val state: DraftState,
        val scores: Map<Int, Double>,
    )

    val canUndo: Boolean get() = undoDepth > 0

    /* ---------------- 查询 ---------------- */

    fun pickAt(slot: DraftSlot): Int? {
        val list = if (slot.side == DraftSide.ALLY) state.ally else state.enemy
        return list.getOrNull(slot.index)
    }

    fun bannedAt(index: Int): Int? = state.bans.getOrNull(index)

    fun isComplete(): Boolean =
        state.ally.size == TEAM_SLOTS && state.enemy.size == TEAM_SLOTS

    fun pickNumbers(): SlotPickNumbers = slotPickNumbers(state)

    fun context() = state.toContext()

    fun position() = currentPosition(state)

    /** 我方三手的动态评分，用于整局评级。 */
    fun allyScores(): List<Double> = state.ally.map { scores[it] ?: 0.0 }

    /* ---------------- 写入 ---------------- */

    /**
     * 换图 = 开新局：清空 Ban、双方选人与撤回栈，先手方回到「未选择」前置态。
     * 同一张图重复选择由调用方短路，不走这里。
     */
    fun startNewDraft(mapName: String, mode: String) {
        undoStack.clear()
        undoDepth = 0
        scores = emptyMap()
        state = createDraft(mapName, mode)
        sessionId = UUID.randomUUID().toString()
    }

    /**
     * 选择 / 切换先手方。
     *
     * 前置态（[DraftState.firstPick] 为 null）第一次选边不入撤回栈——那时还没有
     * 可撤回的操作；BP 中途从 Ban 行右侧切边则算一次操作，可撤回。
     */
    fun setFirstPick(side: DraftSide) {
        if (state.firstPick == side) return
        if (state.firstPick == null) {
            state = state.copy(firstPick = side)
        } else {
            pushUndo()
            state = state.copy(firstPick = side)
        }
    }

    /** 只切换激活槽位，不入撤回栈——那不算一次操作。 */
    fun activate(slot: ActiveSlot) {
        if (state.active == slot) return
        state = state.copy(active = slot)
    }

    /** 落子（Ban / Pick 共用）。[score] 只在 Pick 时写入，Ban 传 null。 */
    fun place(brawlerId: Int, score: Double? = null) {
        val next = applyPick(state, brawlerId)
        if (next === state) return
        pushUndo()
        if (score != null && brawlerId != EMPTY_BAN) {
            scores = scores + (brawlerId to score)
        }
        state = next
    }

    /** 「空 Ban」：占满当前槽位但不锁定英雄。 */
    fun placeEmptyBan() = place(EMPTY_BAN)

    /**
     * 截图识别回填 Ban 位。
     *
     * 槽位归属固定（0-2 己方 / 3-5 敌方），识别结果按边顺序写入，不足 3 个就留空——
     * 不做任何猜测性填充。整批只入一次撤回栈，撤回一下能全退掉。
     */
    /**
     * 把截图识别出来的 pick 直接填进双方阵容。
     *
     * 只填空着的尾部，不覆盖已有选择——识别结果里认不出的槽位是空字符串级别的缺失
     * （列表里可能短一截），不能把用户已经手动放好的英雄冲掉。
     */
    fun applyPicks(ally: List<Int?>, enemy: List<Int?>) {
        if (ally.all { it == null } && enemy.all { it == null }) return
        // 按位置填：识别不出来的槽位（null）保留用户原来放的英雄，不能因为空位把后面的挤上来
        val nextAlly = List(TEAM_SLOTS) { i -> ally.getOrNull(i) ?: state.ally.getOrNull(i) }
            .filterNotNull()
        val nextEnemy = List(TEAM_SLOTS) { i -> enemy.getOrNull(i) ?: state.enemy.getOrNull(i) }
            .filterNotNull()
        if (nextAlly == state.ally && nextEnemy == state.enemy) return
        pushUndo()
        state = state.copy(ally = nextAlly, enemy = nextEnemy)
    }

    fun applyBans(ally: List<Int>, enemy: List<Int>) {
        // 只识别 pick 的场合会传两个空列表进来，不能因此把已填的 ban 清掉
        if (ally.isEmpty() && enemy.isEmpty()) return
        val next = List(BAN_SLOTS) { i ->
            if (i < BAN_SLOTS_PER_TEAM) {
                ally.getOrNull(i)
            } else {
                enemy.getOrNull(i - BAN_SLOTS_PER_TEAM)
            }
        }
        if (next == state.bans) return
        pushUndo()
        val updated = state.copy(bans = next)
        state = updated.copy(active = nextSlot(updated) ?: updated.active)
    }

    fun clear(slot: ActiveSlot) {
        pushUndo()
        val clearedId = when (slot.kind) {
            ActiveKind.BAN -> state.bans.getOrNull(slot.index)
            ActiveKind.ALLY -> state.ally.getOrNull(slot.index)
            ActiveKind.ENEMY -> state.enemy.getOrNull(slot.index)
        }
        if (clearedId != null && clearedId != EMPTY_BAN) {
            scores = scores - clearedId
        }
        state = clearSlot(state, slot)
    }

    /** 重置整局：清空 Ban 与双方选人，回到 Ban 第 1 位（保留地图与先手方）。 */
    fun reset() {
        if (state.ally.isEmpty() && state.enemy.isEmpty() && state.bans.all { it == null }) return
        pushUndo()
        scores = emptyMap()
        state = resetDraft(state)
    }

    fun undo() {
        val previous = undoStack.removeLastOrNull() ?: return
        state = previous.state
        scores = previous.scores
        undoDepth = undoStack.size
    }

    private fun pushUndo() {
        undoStack.addLast(Snapshot(state, scores))
        while (undoStack.size > UNDO_LIMIT) undoStack.removeFirst()
        undoDepth = undoStack.size
    }

    /* ---------------- 持久化 ---------------- */

    /**
     * 序列化成一段 JSON 存进 SavedState。
     *
     * 覆盖：地图 / 模式 / 先手方 / 6 个 Ban 槽（含空 Ban 哨兵）/ 双方选人 /
     * 动态分 / 整条撤回栈。旋转屏幕与进程被回收后恢复，不会丢进度。
     */
    fun encode(): String {
        val root = JSONObject()
        root.put("map", state.mapName)
        root.put("mode", state.mode)
        root.put("first", state.firstPick?.name ?: JSONObject.NULL)
        root.put("sid", sessionId)
        root.put("bans", bansToJson(state.bans))
        root.put("ally", JSONArray(state.ally))
        root.put("enemy", JSONArray(state.enemy))
        root.put("scores", scoresToJson(scores))
        root.put("active", state.active.kind.name)
        root.put("activeIndex", state.active.index)

        val undo = JSONArray()
        for (snapshot in undoStack) {
            undo.put(
                JSONObject().apply {
                    put("map", snapshot.state.mapName)
                    put("mode", snapshot.state.mode)
                    put("first", snapshot.state.firstPick?.name ?: JSONObject.NULL)
                    put("bans", bansToJson(snapshot.state.bans))
                    put("ally", JSONArray(snapshot.state.ally))
                    put("enemy", JSONArray(snapshot.state.enemy))
                    put("scores", scoresToJson(snapshot.scores))
                    put("active", snapshot.state.active.kind.name)
                    put("activeIndex", snapshot.state.active.index)
                },
            )
        }
        root.put("undo", undo)
        return root.toString()
    }

    companion object {
        private fun bansToJson(bans: List<Int?>): JSONArray = JSONArray().apply {
            for (i in 0 until BAN_SLOTS) put(bans.getOrNull(i) ?: JSONObject.NULL)
        }

        private fun scoresToJson(scores: Map<Int, Double>): JSONObject = JSONObject().apply {
            for ((id, score) in scores) put(id.toString(), score)
        }

        private fun readBans(array: JSONArray?): List<Int?> = List(BAN_SLOTS) { index ->
            if (array == null || array.isNull(index)) null else array.optInt(index, 0)
        }

        private fun readInts(array: JSONArray?): List<Int> {
            if (array == null) return emptyList()
            return List(array.length()) { array.optInt(it, 0) }.filter { it > 0 }
        }

        private fun readScores(json: JSONObject?): Map<Int, Double> {
            if (json == null) return emptyMap()
            val out = HashMap<Int, Double>(json.length() * 2)
            for (key in json.keys()) {
                val id = key.toIntOrNull() ?: continue
                out[id] = json.optDouble(key, 0.0)
            }
            return out
        }

        private fun readState(json: JSONObject): DraftState {
            val first = if (json.isNull("first")) {
                null
            } else {
                DraftSide.entries.firstOrNull { it.name == json.optString("first") }
            }
            val kind = ActiveKind.entries.firstOrNull { it.name == json.optString("active") }
                ?: ActiveKind.BAN
            return DraftState(
                mapName = json.optString("map"),
                mode = json.optString("mode"),
                ally = readInts(json.optJSONArray("ally")),
                enemy = readInts(json.optJSONArray("enemy")),
                bans = readBans(json.optJSONArray("bans")),
                firstPick = first,
                active = ActiveSlot(kind, json.optInt("activeIndex", 0)),
            )
        }

        fun decode(raw: String): DraftSession {
            val json = runCatching { JSONObject(raw) }.getOrNull()
                ?: return DraftSession()
            val session = DraftSession(readState(json))
            session.sessionId = json.optString("sid").takeIf { it.isNotBlank() }
                ?: UUID.randomUUID().toString()
            session.scores = readScores(json.optJSONObject("scores"))

            val undo = json.optJSONArray("undo")
            if (undo != null) {
                for (i in 0 until undo.length()) {
                    val item = undo.optJSONObject(i) ?: continue
                    session.undoStack.addLast(
                        Snapshot(readState(item), readScores(item.optJSONObject("scores"))),
                    )
                }
                session.undoDepth = session.undoStack.size
            }
            return session
        }
    }
}

/**
 * 把 [DraftSession] 存进 SavedState：旋转屏幕、切深浅色重建 Activity 后，
 * 地图、先手方、6 个 Ban 位、双方选人与撤回栈都不会丢。
 */
val DraftSessionSaver: Saver<DraftSession, String> = Saver(
    save = { session -> session.encode() },
    restore = { raw -> DraftSession.decode(raw) },
)

/**
 * 把当前 BP 会话投影成一条战绩记录。
 *
 * 阵容相关字段永远取自会话本身；比分与战绩行沿用 [existing]（用户可能已经补录过）。
 * BP 界面在改动选人后会重发一次，仓库层会把「自动记录」限制成只更新阵容，
 * 不会抹掉已经填好的赛后数据。
 */
fun DraftSession.toMatchRecord(existing: MatchRecord? = null): MatchRecord {
    val numbers = pickNumbers()
    val now = System.currentTimeMillis()
    val grade = DraftGrade.average(allyScores())
    return MatchRecord(
        id = sessionId,
        timestamp = existing?.timestamp ?: now,
        updatedAt = now,
        mapName = state.mapName,
        mode = state.mode,
        allyFirst = state.firstPick == DraftSide.ALLY,
        bans = state.bans.mapNotNull { it?.takeIf { id -> id > 0 } },
        allyPicks = state.ally,
        enemyPicks = state.enemy,
        allyPickOrders = numbers.ally.take(state.ally.size),
        enemyPickOrders = numbers.enemy.take(state.enemy.size),
        result = existing?.result ?: MatchResult.Pending,
        score = existing?.score,
        allyStats = existing?.allyStats ?: emptyList(),
        enemyStats = existing?.enemyStats ?: emptyList(),
        pickScores = allyScores(),
        gradeScore = grade?.score ?: 0.0,
    )
}
