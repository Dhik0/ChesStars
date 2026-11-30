package com.brawldraft.assistant.data.engine

import com.brawldraft.assistant.data.model.Brawler
import com.brawldraft.assistant.data.model.BrawlerClass
import com.brawldraft.assistant.data.model.BrawlerRef
import com.brawldraft.assistant.data.model.BrawlMeta
import com.brawldraft.assistant.data.model.LocalizedNames
import com.brawldraft.assistant.data.model.MapBrawlerStat
import com.brawldraft.assistant.data.model.MapEntry
import com.brawldraft.assistant.data.model.MetaParams
import com.brawldraft.assistant.data.model.PickOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 引擎回归测试：锁住第一阶段迁移最容易回退的三条行为。
 *
 * 1. 推荐列表遍历**全量**英雄，该图无统计的英雄按中性 50 占位并沉底，但仍可选中；
 * 2. Ban 分权重是出场率 50% / 强度 35% / 先手 15%；
 * 3. `revealRatio` 只数对手**已选**英雄，Ban 数不计入——第一手克制权重必须为 0。
 */
class DraftScoringTest {

    private val mapName = "Test Map"
    private val mode = "brawlBall"

    private fun stat(
        id: Int,
        name: String,
        score: Double,
        useRate: Double,
        winRate: Double = 0.5,
        games: Long = 100,
        pickOrder: PickOrder = PickOrder.MIDDLE,
    ) = MapBrawlerStat(
        id = id,
        name = name,
        games = games,
        wins = (games * winRate).toLong(),
        winRate = winRate,
        smoothedWinRate = winRate,
        useRate = useRate,
        score = score,
        pickOrder = pickOrder,
        matchups = emptyList(),
    )

    private fun names(name: String) = LocalizedNames(en = name, zhCN = name, zhTW = name)

    /** 地图里只收录 1 号与 2 号英雄；3 号英雄没有统计（用于验证中性占位）。 */
    private fun buildIndex(): MetaIndex {
        val meta = BrawlMeta(
            schemaVersion = 5,
            updatedAt = "2026-11-29T00:00:00Z",
            seasonStart = "",
            totalBattles = 1000,
            minTier = 0,
            params = MetaParams(
                bayesPriorWeight = 0.0,
                matchupSmoothingC = 15.0,
                matchupMinSamples = 0.0,
                mapMatchupMinSamples = 0.0,
                mapMatchupTrustSamples = 15.0,
                decayHalfLifeDays = 0.0,
                matchupMinEffSamples = 15.0,
                matchupMinAbsDelta = 0.02,
                sameModeWeight = 0.6,
                sameModeCap = 40.0,
                otherModeWeight = 0.3,
                otherModeCap = 25.0,
            ),
            brawlers = listOf(
                BrawlerRef(1, "Alpha"),
                BrawlerRef(2, "Bravo"),
                BrawlerRef(3, "Charlie"),
            ),
            maps = listOf(
                MapEntry(
                    mapName = mapName,
                    mode = mode,
                    totalGames = 1000,
                    brawlers = listOf(
                        stat(1, "Alpha", score = 80.0, useRate = 0.10, pickOrder = PickOrder.FIRST),
                        stat(2, "Bravo", score = 60.0, useRate = 0.05),
                    ),
                    matchupTable = emptyList(),
                ),
            ),
            modes = emptyList(),
            globalMatchups = emptyList(),
            roles = emptyList(),
        )
        return MetaIndex(
            meta = meta,
            matrix = WinRateMatrix.from(meta),
            brawlers = listOf(
                Brawler(1, "alpha", "Alpha", BrawlerClass.DAMAGE, null, names("Alpha")),
                Brawler(2, "bravo", "Bravo", BrawlerClass.TANK, null, names("Bravo")),
                Brawler(3, "charlie", "Charlie", BrawlerClass.SUPPORT, null, names("Charlie")),
            ),
            mapConfigs = emptyList(),
            modeConfigs = emptyList(),
        )
    }

    @Test
    fun `pick recommendations keep brawlers without map data, sorted last`() {
        val index = buildIndex()
        val context = DraftContext(
            mapName = mapName,
            mode = mode,
            phase = DraftPhase.PICK,
        )

        val result = DraftScoring.pickRecommendations(index, context, limit = 200)

        assertEquals(3, result.size)
        // 无样本的 3 号英雄仍然在列表里，只是沉底
        assertEquals(3, result.last().id)
        assertFalse(result.last().hasData)
        // 该图有数据的两名英雄按动态分降序，且都带 hasData
        assertTrue(result[0].hasData)
        assertTrue(result[1].hasData)
        assertTrue(result[0].score >= result[1].score)
    }

    @Test
    fun `ban score uses pick rate 50 percent, strength 35 percent and first pick 15 percent`() {
        val index = buildIndex()
        val alpha = stat(1, "Alpha", score = 80.0, useRate = 0.10, pickOrder = PickOrder.FIRST)
        // 该图最高出场率是 0.10，所以 Alpha 归一化出场率 = 100
        val expected = 100.0 * 0.5 + 80.0 * 0.35 + 100.0 * 0.15
        assertEquals(expected, DraftScoring.banScoreOf(index, mapName, alpha), 0.0001)
    }

    @Test
    fun `ban pool drops same side bans but keeps the other side's bans`() {
        val index = buildIndex()
        // 蓝方已 Ban 1 号；红方已 Ban 2 号
        val bans = listOf(1, null, null, 2, null, null)
        val context = DraftContext(
            mapName = mapName,
            mode = mode,
            bans = bans,
            phase = DraftPhase.BAN,
            banSide = DraftSide.ALLY,
        )

        val allySide = DraftScoring.banRecommendations(index, context, limit = 200)
        // 蓝方视角：1 号是同队已 Ban，剔除；2 号是对面 Ban 的，保留（盲 Ban 可重复）
        assertEquals(listOf(2, 3), allySide.map { it.id })

        val enemySide = DraftScoring.banRecommendations(
            index,
            context.copy(banSide = DraftSide.ENEMY),
            limit = 200,
        )
        assertEquals(listOf(1, 3), enemySide.map { it.id })
    }

    @Test
    fun `first pick has zero counter weight because bans do not count as revealed`() {
        val index = buildIndex()
        val alpha = stat(1, "Alpha", score = 80.0, useRate = 0.10)
        val context = DraftContext(
            mapName = mapName,
            mode = mode,
            // 六手 Ban 全部填满，但双方都还没选人
            bans = listOf(2, 3, -1, 2, 3, -1),
            phase = DraftPhase.PICK,
        )

        val candidate = DraftScoring.evaluatePick(index, context, alpha)

        assertEquals(0.0, candidate.breakdown.counterWeight, 0.0001)
        assertTrue(candidate.counterDetails.isEmpty())
    }
}
