package com.brawldraft.assistant.data.history

import com.brawldraft.assistant.data.model.MatchRecord
import com.brawldraft.assistant.data.model.MatchResult
import com.brawldraft.assistant.data.model.MatchScore
import com.brawldraft.assistant.data.model.PlayerStat
import org.json.JSONArray
import org.json.JSONObject

/**
 * 战绩记录的 JSON 编解码。
 *
 * 单独抽出来是因为有两个消费方：`HistoryRepository`（DataStore 单键存全量）
 * 与 `BackupStore`（导出 / 导入文件）。两边必须用同一份归一化逻辑，
 * 否则「导出的文件自己读不回来」这种问题极难发现。
 *
 * **兼容性**：第一阶段存下的记录只有选人、胜负与草稿分，没有小分与战绩行。
 * 读取时缺失字段一律回落默认值，老数据不会因为多了字段就被整条丢弃。
 */
object HistoryCodec {

    /** 单条记录的 schema 版本；缺失视为 v1。 */
    private const val SCHEMA_VERSION = 2

    /** 历史记录上限，与旧工程 `MATCH_HISTORY_LIMIT` 一致。 */
    const val HISTORY_LIMIT = 200

    fun encode(records: List<MatchRecord>): String = toJsonArray(records).toString()

    fun decode(raw: String?): List<MatchRecord> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { fromJsonArray(JSONArray(raw)) }.getOrDefault(emptyList())
    }

    fun toJsonArray(records: List<MatchRecord>): JSONArray = JSONArray().apply {
        records.forEach { record ->
            put(
                JSONObject().apply {
                    put("v", SCHEMA_VERSION)
                    put("id", record.id)
                    put("timestamp", record.timestamp)
                    put("updatedAt", record.updatedAt)
                    put("map", record.mapName)
                    put("mode", record.mode)
                    put("allyFirst", record.allyFirst)
                    put("bans", JSONArray(record.bans))
                    put("ally", JSONArray(record.allyPicks))
                    put("enemy", JSONArray(record.enemyPicks))
                    put("allyOrders", JSONArray(record.allyPickOrders))
                    put("enemyOrders", JSONArray(record.enemyPickOrders))
                    put("result", record.result.name)
                    put("score", record.score?.label ?: JSONObject.NULL)
                    put("allyStats", statsToJson(record.allyStats))
                    put("enemyStats", statsToJson(record.enemyStats))
                    put("scores", JSONArray(record.pickScores))
                    put("grade", record.gradeScore)
                },
            )
        }
    }

    /** 逐条修复 → 按 id 去重 → 按时间倒序 → 截断到上限。 */
    fun fromJsonArray(array: JSONArray): List<MatchRecord> {
        val out = ArrayList<MatchRecord>(array.length())
        val seen = HashSet<String>(array.length() * 2)
        for (index in 0 until array.length()) {
            val record = decodeRecord(array.optJSONObject(index) ?: continue) ?: continue
            if (!seen.add(record.id)) continue
            out += record
        }
        return out.sortedByDescending { it.timestamp }.take(HISTORY_LIMIT)
    }

    private fun statsToJson(stats: List<PlayerStat>): JSONArray = JSONArray().apply {
        stats.forEach { stat ->
            put(
                JSONObject().apply {
                    put("id", stat.brawlerId)
                    put("k", stat.kills ?: JSONObject.NULL)
                    put("d", stat.deaths ?: JSONObject.NULL)
                    put("dmg", stat.damage ?: JSONObject.NULL)
                    put("heal", stat.healing ?: JSONObject.NULL)
                    put("taken", stat.damageTaken ?: JSONObject.NULL)
                    put("obj", stat.objectiveValue ?: JSONObject.NULL)
                    put("self", stat.isSelf)
                    put("star", stat.isStarPlayer)
                },
            )
        }
    }

    private fun decodeRecord(item: JSONObject): MatchRecord? {
        val id = item.optString("id").trim()
        // 兼容 Web 版备份的 `mapId` 键名
        val map = item.optString("map").trim().ifBlank { item.optString("mapId").trim() }
        if (id.isEmpty() || map.isEmpty()) return null

        // Web 版把选人存成 `allyPicks: [{brawlerId, pickOrder}]`，原生版存 `ally: [id]`
        val allyRaw = item.optJSONArray("ally") ?: item.optJSONArray("allyPicks")
        val enemyRaw = item.optJSONArray("enemy") ?: item.optJSONArray("enemyPicks")
        val allyPicks = picksOf(allyRaw)
        val enemyPicks = picksOf(enemyRaw)
        val allyFirst = if (item.has("allyFirst")) {
            item.optBoolean("allyFirst", true)
        } else {
            // Web 版用 `firstPick: 'ally' | 'enemy'`
            item.optString("firstPick") != "enemy"
        }
        val timestamp = item.optLong("timestamp", 0L).takeIf { it > 0 } ?: 0L
        val updatedAt = item.optLong("updatedAt", timestamp).takeIf { it > 0 } ?: timestamp

        // 比分与胜负自洽：有小分时以小分为准，没有小分时保留原胜负标记
        val score = MatchScore.ofLabel(item.optString("score"))
        val rawResult = runCatching { MatchResult.valueOf(item.optString("result")) }
            .getOrDefault(MatchResult.Pending)
        val result = score?.result ?: rawResult

        return MatchRecord(
            id = id,
            timestamp = timestamp,
            updatedAt = updatedAt,
            mapName = map,
            mode = item.optString("mode"),
            allyFirst = allyFirst,
            bans = intList(item.optJSONArray("bans")).filter { it > 0 }.distinct().take(6),
            allyPicks = allyPicks,
            enemyPicks = enemyPicks,
            // 第一阶段没有存顺位：按先手方现算，老记录不会因此丢阵容顺序
            allyPickOrders = intList(item.optJSONArray("allyOrders"))
                .ifEmpty { pickOrdersOf(allyRaw) }
                .ifEmpty { pickOrders(allyFirst, ally = true, count = allyPicks.size) },
            enemyPickOrders = intList(item.optJSONArray("enemyOrders"))
                .ifEmpty { pickOrdersOf(enemyRaw) }
                .ifEmpty { pickOrders(allyFirst, ally = false, count = enemyPicks.size) },
            result = result,
            score = score,
            allyStats = statsFromJson(item.optJSONArray("allyStats"), allyPicks),
            enemyStats = statsFromJson(item.optJSONArray("enemyStats"), enemyPicks),
            pickScores = doubleList(item.optJSONArray("scores")),
            gradeScore = item.optDouble("grade", 0.0),
        )
    }

    /** 按蛇形顺位现算：先手方拿 1/4/5，后手方拿 2/3/6。 */
    private fun pickOrders(allyFirst: Boolean, ally: Boolean, count: Int): List<Int> {
        val allyOrders = if (allyFirst) listOf(1, 4, 5) else listOf(2, 3, 6)
        val enemyOrders = if (allyFirst) listOf(2, 3, 6) else listOf(1, 4, 5)
        val source = if (ally) allyOrders else enemyOrders
        return List(count) { index -> source.getOrNull(index) ?: (index + 1) }
    }

    private fun statsFromJson(array: JSONArray?, picks: List<Int>): List<PlayerStat> {
        if (array == null) return emptyList()
        val out = ArrayList<PlayerStat>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val brawlerId = item.intOrNull("id")?.takeIf { it > 0 }
                ?: item.intOrNull("brawlerId")?.takeIf { it > 0 }
                ?: picks.getOrNull(index)
                ?: continue
            out += PlayerStat(
                brawlerId = brawlerId,
                // 短键是本工程写法，长键兼容 Web 版备份
                kills = item.intOrNull("k") ?: item.intOrNull("kills"),
                deaths = item.intOrNull("d") ?: item.intOrNull("deaths"),
                damage = item.intOrNull("dmg") ?: item.intOrNull("damage"),
                healing = item.intOrNull("heal") ?: item.intOrNull("healing"),
                damageTaken = item.intOrNull("taken") ?: item.intOrNull("damageTaken"),
                objectiveValue = item.intOrNull("obj") ?: item.intOrNull("objectiveValue"),
                isSelf = item.optBoolean("self", item.optBoolean("isSelf", false)),
                isStarPlayer = item.optBoolean("star", item.optBoolean("isStarPlayer", false)),
            )
        }
        return out
    }

    /** 选人数组：既接受 `[id, id]`，也接受 `[{brawlerId, pickOrder}]`。 */
    private fun picksOf(array: JSONArray?): List<Int> {
        if (array == null) return emptyList()
        val out = ArrayList<Int>(array.length())
        for (index in 0 until array.length()) {
            val obj = array.optJSONObject(index)
            val id = if (obj != null) {
                obj.intOrNull("brawlerId") ?: obj.intOrNull("id")
            } else {
                elementInt(array, index)
            }
            if (id != null && id > 0) out += id
        }
        return out
    }

    /** Web 版把顺位写在 `picks[].pickOrder` 里。 */
    private fun pickOrdersOf(array: JSONArray?): List<Int> {
        if (array == null) return emptyList()
        val out = ArrayList<Int>(array.length())
        for (index in 0 until array.length()) {
            val obj = array.optJSONObject(index) ?: return emptyList()
            out += obj.intOrNull("pickOrder") ?: return emptyList()
        }
        return out
    }

    /** 数组元素既可能是数字，也可能是数字字符串（Web 版英雄 id 存成 string）。 */
    private fun elementInt(array: JSONArray, index: Int): Int? {
        if (array.isNull(index)) return null
        val raw = array.opt(index)
        return when (raw) {
            is Number -> raw.toInt()
            is String -> raw.trim().toIntOrNull()
            else -> null
        }
    }

    /** 缺失或显式 null 都按「没填」处理，绝不补 0。 */
    private fun JSONObject.intOrNull(key: String): Int? {
        if (isNull(key)) return null
        val value = optInt(key, Int.MIN_VALUE)
        return if (value == Int.MIN_VALUE) null else value
    }

    private fun intList(array: JSONArray?): List<Int> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { elementInt(array, it) }.filter { it > 0 }
    }

    private fun doubleList(array: JSONArray?): List<Double> {
        if (array == null) return emptyList()
        return List(array.length()) { array.optDouble(it, 0.0) }
    }
}
