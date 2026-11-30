package com.brawldraft.assistant.data.engine

import com.brawldraft.assistant.data.model.Brawler
import com.brawldraft.assistant.data.model.BrawlerClass
import com.brawldraft.assistant.data.model.BrawlerRef
import com.brawldraft.assistant.data.model.BrawlMeta
import com.brawldraft.assistant.data.model.LocalizedNames
import com.brawldraft.assistant.data.model.MapBrawlerStat
import com.brawldraft.assistant.data.model.MapConfig
import com.brawldraft.assistant.data.model.MapEntry
import com.brawldraft.assistant.data.model.MatchupEdge
import com.brawldraft.assistant.data.model.MatchupTuple
import com.brawldraft.assistant.data.model.MetaParams
import com.brawldraft.assistant.data.model.ModeBrawlerStat
import com.brawldraft.assistant.data.model.ModeConfig
import com.brawldraft.assistant.data.model.ModeEntry
import com.brawldraft.assistant.data.model.PickOrder
import com.brawldraft.assistant.data.model.RoleDef
import org.json.JSONArray
import org.json.JSONObject

/**
 * `assets/data/` 下各 JSON 的解析器，字段口径与旧版 `src/types/meta.ts` 的 `validateMeta` 保持一致。
 */
object MetaParser {

    /**
     * 解析 `brawl_meta.json`。
     *
     * [includeMatchupEdges] 控制是否解析 `brawlers[].matchups[]` 里的 Top-K 对位边：
     * v5 起 BP 算分只走 `matchup_table` 查表，这些边只服务英雄详情页榜单，
     * 而它们占了整份 JSON 近一半的节点量，默认跳过以免首次加载解析过重。
     */
    fun parseMeta(json: String, includeMatchupEdges: Boolean = false): BrawlMeta {
        val root = JSONObject(json)
        val params = parseParams(root.optJSONObject("params"))
        val minTier = root.optInt("min_tier", 0)

        return BrawlMeta(
            schemaVersion = root.optInt("schema_version", 0),
            updatedAt = root.optString("updated_at"),
            seasonStart = root.optString("season_start"),
            totalBattles = root.optLong("total_battles"),
            minTier = minTier,
            minTierLabel = parseTierLabel(root.optJSONObject("tier_audit"), minTier),
            params = params,
            brawlers = parseBrawlerRefs(root.optJSONArray("brawlers")),
            maps = parseMaps(root.optJSONArray("maps"), includeMatchupEdges),
            modes = parseModes(root.optJSONArray("modes"), includeMatchupEdges),
            globalMatchups = parseMatchupTable(root.optJSONArray("global_matchups")),
            roles = parseRoles(root.optJSONObject("roles")),
        )
    }

    /**
     * 解析 `brawlers.json`（英雄配置表：定位 + 三语名称 + 头像路径）。
     */
    fun parseBrawlers(json: String): List<Brawler> {
        val array = JSONObject(json).optJSONArray("brawlers") ?: JSONArray()
        return List(array.length()) { index ->
            val item = array.optJSONObject(index) ?: JSONObject()
            val name = item.optString("name")
            Brawler(
                id = item.optInt("id", 0),
                key = item.optString("key"),
                name = name,
                brawlerClass = BrawlerClass.fromKey(item.optString("class")),
                avatarAsset = item.optString("avatar").takeIf { it.isNotBlank() },
                names = parseNames(item.optJSONObject("names"), fallback = name),
            )
        }
    }

    /**
     * 解析 `maps.json`。
     */
    fun parseMapConfigs(json: String): List<MapConfig> {
        val array = JSONObject(json).optJSONArray("maps") ?: JSONArray()
        return List(array.length()) { index ->
            val item = array.optJSONObject(index) ?: JSONObject()
            val name = item.optString("name")
            MapConfig(
                name = name,
                mode = item.optString("mode"),
                totalGames = item.optLong("total_games"),
                names = parseNames(item.optJSONObject("names"), fallback = name),
            )
        }
    }

    /**
     * 解析 `modes.json`。
     */
    fun parseModeConfigs(json: String): List<ModeConfig> {
        val array = JSONObject(json).optJSONArray("modes") ?: JSONArray()
        return List(array.length()) { index ->
            val item = array.optJSONObject(index) ?: JSONObject()
            val key = item.optString("key")
            ModeConfig(
                key = key,
                totalGames = item.optLong("total_games"),
                names = parseNames(item.optJSONObject("names"), fallback = key),
                shortNames = parseNames(item.optJSONObject("short_names"), fallback = key),
            )
        }
    }

    /* ---------------- 内部 ---------------- */

    private fun parseNames(raw: JSONObject?, fallback: String): LocalizedNames = LocalizedNames(
        en = raw?.optString("en").orEmpty().ifBlank { fallback },
        zhCN = raw?.optString("zhCN").orEmpty().ifBlank { fallback },
        zhTW = raw?.optString("zhTW").orEmpty().ifBlank { fallback },
    )

    private fun parseParams(raw: JSONObject?): MetaParams = MetaParams(
        bayesPriorWeight = raw?.optDouble("bayes_prior_weight", 0.0) ?: 0.0,
        matchupSmoothingC = raw?.optDouble("matchup_smoothing_c", 15.0) ?: 15.0,
        matchupMinSamples = raw?.optDouble("matchup_min_samples", 0.0) ?: 0.0,
        mapMatchupMinSamples = raw?.optDouble("map_matchup_min_samples", 0.0) ?: 0.0,
        mapMatchupTrustSamples = raw?.optDouble("map_matchup_trust_samples", 15.0) ?: 15.0,
        decayHalfLifeDays = raw?.optDouble("decay_half_life_days", 0.0) ?: 0.0,
        matchupMinEffSamples = raw?.optDouble("matchup_min_eff_samples", 15.0) ?: 15.0,
        matchupMinAbsDelta = raw?.optDouble("matchup_min_abs_delta", 0.02) ?: 0.02,
        sameModeWeight = raw?.optDouble("same_mode_weight", 0.6) ?: 0.6,
        sameModeCap = raw?.optDouble("same_mode_cap", 40.0) ?: 40.0,
        otherModeWeight = raw?.optDouble("other_mode_weight", 0.3) ?: 0.3,
        otherModeCap = raw?.optDouble("other_mode_cap", 25.0) ?: 25.0,
    )

    /**
     * 取数据门槛对应的段位名（`tier_audit.distribution` 里 tier == min_tier 那条的 label）。
     * 缺失时返回空串，界面据此整块隐藏段位标签，而不是显示一个数字代号。
     */
    private fun parseTierLabel(raw: JSONObject?, minTier: Int): String {
        val distribution = raw?.optJSONArray("distribution") ?: return ""
        for (index in 0 until distribution.length()) {
            val item = distribution.optJSONObject(index) ?: continue
            if (item.optInt("tier", -1) == minTier) return item.optString("label")
        }
        return ""
    }

    private fun parseBrawlerRefs(array: JSONArray?): List<BrawlerRef> {
        if (array == null) return emptyList()
        return List(array.length()) { index ->
            val item = array.optJSONObject(index) ?: JSONObject()
            BrawlerRef(id = item.optInt("id", 0), name = item.optString("name"))
        }
    }

    private fun parseMaps(array: JSONArray?, includeEdges: Boolean): List<MapEntry> {
        if (array == null) return emptyList()
        return List(array.length()) { index ->
            val item = array.optJSONObject(index) ?: JSONObject()
            MapEntry(
                mapName = item.optString("map_name"),
                mode = item.optString("mode"),
                totalGames = item.optLong("total_games"),
                brawlers = parseMapBrawlers(item.optJSONArray("brawlers"), includeEdges),
                matchupTable = parseMatchupTable(item.optJSONArray("matchup_table")),
            )
        }
    }

    private fun parseModes(array: JSONArray?, includeEdges: Boolean): List<ModeEntry> {
        if (array == null) return emptyList()
        return List(array.length()) { index ->
            val item = array.optJSONObject(index) ?: JSONObject()
            ModeEntry(
                mode = item.optString("mode"),
                totalGames = item.optLong("total_games"),
                brawlers = parseModeBrawlers(item.optJSONArray("brawlers"), includeEdges),
                matchupTable = parseMatchupTable(item.optJSONArray("matchup_table")),
            )
        }
    }

    private fun parseMapBrawlers(array: JSONArray?, includeEdges: Boolean): List<MapBrawlerStat> {
        if (array == null) return emptyList()
        return List(array.length()) { index ->
            val item = array.optJSONObject(index) ?: JSONObject()
            MapBrawlerStat(
                id = item.optInt("id", 0),
                name = item.optString("name"),
                games = item.optLong("games"),
                wins = item.optLong("wins"),
                winRate = item.optDouble("win_rate", 0.5),
                smoothedWinRate = item.optDouble("smoothed_wr", item.optDouble("win_rate", 0.5)),
                useRate = item.optDouble("use_rate", 0.0),
                score = item.optDouble("score", 0.0),
                pickOrder = PickOrder.fromKey(item.optString("pick_order")),
                matchups = if (includeEdges) parseEdges(item.optJSONArray("matchups")) else emptyList(),
            )
        }
    }

    private fun parseModeBrawlers(array: JSONArray?, includeEdges: Boolean): List<ModeBrawlerStat> {
        if (array == null) return emptyList()
        return List(array.length()) { index ->
            val item = array.optJSONObject(index) ?: JSONObject()
            ModeBrawlerStat(
                id = item.optInt("id", 0),
                name = item.optString("name"),
                games = item.optLong("games"),
                wins = item.optLong("wins"),
                winRate = item.optDouble("win_rate", 0.5),
                smoothedWinRate = item.optDouble("smoothed_wr", item.optDouble("win_rate", 0.5)),
                useRate = item.optDouble("use_rate", 0.0),
                matchups = if (includeEdges) parseEdges(item.optJSONArray("matchups")) else emptyList(),
            )
        }
    }

    private fun parseEdges(array: JSONArray?): List<MatchupEdge> {
        if (array == null) return emptyList()
        return List(array.length()) { index ->
            val item = array.optJSONObject(index) ?: JSONObject()
            MatchupEdge(
                opponentId = item.optInt("opponent", 0),
                delta = item.optDouble("delta", 0.0),
                samples = item.optDouble("samples", 0.0),
                effSamples = item.optDouble("eff_samples", 0.0),
            )
        }
    }

    /**
     * 解析 `[min_id, max_id, delta_pp, n_eff][]`。
     *
     * 单行结构不对时跳过该行而不是整体失败；若两个 id 写反了，按「小的在前」规整
     * 并同步翻转 delta 符号，保证方向始终是 `minId → maxId`。
     */
    private fun parseMatchupTable(array: JSONArray?): List<MatchupTuple> {
        if (array == null) return emptyList()
        val out = ArrayList<MatchupTuple>(array.length())
        for (index in 0 until array.length()) {
            val row = array.optJSONArray(index) ?: continue
            if (row.length() < 4) continue
            val a = row.optInt(0, -1)
            val b = row.optInt(1, -1)
            if (a <= 0 || b <= 0 || a == b) continue
            val delta = row.optDouble(2, Double.NaN)
            val nEff = row.optDouble(3, Double.NaN)
            if (delta.isNaN() || nEff.isNaN()) continue
            out += MatchupTuple(
                minId = minOf(a, b),
                maxId = maxOf(a, b),
                deltaPp = if (a <= b) delta else -delta,
                nEff = maxOf(0.0, nEff),
            )
        }
        return out
    }

    private fun parseRoles(raw: JSONObject?): List<RoleDef> {
        val array = raw?.optJSONArray("roles") ?: return emptyList()
        return List(array.length()) { index ->
            val item = array.optJSONObject(index) ?: JSONObject()
            val names = item.optJSONArray("brawlers") ?: JSONArray()
            val ids = item.optJSONArray("brawler_ids") ?: JSONArray()
            RoleDef(
                key = item.optString("key"),
                label = item.optString("label"),
                description = item.optString("description"),
                brawlers = List(names.length()) { names.optString(it) },
                brawlerIds = List(ids.length()) { ids.optInt(it, 0) },
            )
        }
    }
}
