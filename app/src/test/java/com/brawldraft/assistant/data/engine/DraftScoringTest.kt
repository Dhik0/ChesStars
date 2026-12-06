package com.brawldraft.assistant.data.engine

import com.brawldraft.assistant.data.model.Brawler
import com.brawldraft.assistant.data.model.BrawlerClass
import com.brawldraft.assistant.data.model.BrawlerRef
import com.brawldraft.assistant.data.model.BrawlMeta
import com.brawldraft.assistant.data.model.LocalizedNames
import com.brawldraft.assistant.data.model.MapBrawlerStat
import com.brawldraft.assistant.data.model.MapEntry
import com.brawldraft.assistant.data.model.MatchupTuple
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

    /* ------------------------------------------------------------------ *
     * 3×3 网格灯色：赢面口径 + 显著性 + 证据闸门
     * ------------------------------------------------------------------ */

    /** 只带对位查表的两英雄索引：Alpha 基础胜率 [wrA]，Bravo 为 [wrB]。 */
    private fun buildMatchupIndex(
        wrA: Double,
        wrB: Double,
        useA: Double = 0.20,
        useB: Double = 0.20,
        deltaPp: Double = 0.0,
        nEff: Double = 500.0,
    ): MetaIndex {
        val meta = BrawlMeta(
            schemaVersion = 5,
            updatedAt = "2026-12-05T00:00:00Z",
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
            brawlers = listOf(BrawlerRef(1, "Alpha"), BrawlerRef(2, "Bravo")),
            maps = listOf(
                MapEntry(
                    mapName = mapName,
                    mode = mode,
                    totalGames = 1000,
                    brawlers = listOf(
                        stat(1, "Alpha", score = 60.0, useRate = useA, winRate = wrA),
                        stat(2, "Bravo", score = 60.0, useRate = useB, winRate = wrB),
                    ),
                    matchupTable = listOf(MatchupTuple(1, 2, deltaPp, nEff)),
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
            ),
            mapConfigs = emptyList(),
            modeConfigs = emptyList(),
        )
    }

    @Test
    fun `grid light follows residual sign`() {
        // 残差 +2.5pp 且样本充足 → 绿；−2.5pp → 红。基础胜率不参与。
        val up = buildMatchupIndex(wrA = 0.50, wrB = 0.50, deltaPp = 2.5, nEff = 5000.0)
        val down = buildMatchupIndex(wrA = 0.50, wrB = 0.50, deltaPp = -2.5, nEff = 5000.0)

        assertEquals(CounterLight.GOOD, DraftScoring.matchupCell(up, mapName, mode, 1, 2).light)
        assertEquals(CounterLight.BAD, DraftScoring.matchupCell(down, mapName, mode, 1, 2).light)
    }

    @Test
    fun `grid light is mirrored between the two sides`() {
        val index = buildMatchupIndex(wrA = 0.55, wrB = 0.45, deltaPp = 2.5, nEff = 5000.0)

        val forward = DraftScoring.matchupCell(index, mapName, mode, 1, 2)
        val backward = DraftScoring.matchupCell(index, mapName, mode, 2, 1)

        assertEquals(CounterLight.GOOD, forward.light)
        assertEquals(CounterLight.BAD, backward.light)
        assertEquals(forward.deltaPp!!, -backward.deltaPp!!, 1e-9)
    }

    @Test
    fun `grid light stays even when both sides are equal`() {
        val index = buildMatchupIndex(wrA = 0.50, wrB = 0.50, deltaPp = 0.0, nEff = 5000.0)

        assertEquals(CounterLight.EVEN, DraftScoring.matchupCell(index, mapName, mode, 1, 2).light)
    }

    @Test
    fun `grid light goes grey on thin samples instead of yellow`() {
        // 残差看着是绿的，但 n_eff 只有 50（低于 1000 的可信门槛），必须判灰
        val index = buildMatchupIndex(wrA = 0.55, wrB = 0.45, deltaPp = 2.5, nEff = 50.0)

        val cell = DraftScoring.matchupCell(index, mapName, mode, 1, 2)

        assertEquals(CounterLight.NONE, cell.light)
        // 数据仍在，只是不可信——详情页还要用
        assertTrue(cell.nEff!! > 0.0)
    }

    @Test
    fun `grid light ignores base win rate and map pick rate`() {
        // 珠珠 / Open Business 的形状：出场 0.92%、3506 场、胜率 58.3%。
        // 残差 0 → 均势；基础胜率差和出场率都不参与判色。
        val index = buildMatchupIndex(wrA = 0.55, wrB = 0.45, useA = 0.20, useB = 0.005, nEff = 5000.0)

        val cell = DraftScoring.matchupCell(index, mapName, mode, 1, 2)
        assertEquals(CounterLight.EVEN, cell.light)
    }

    @Test
    fun `grid light follows residual with a 1_45pp dead zone`() {
        // 均势带 ±1.45pp（与同类工具逐格标定一致）：带内判均势，带外才判色
        assertEquals(CounterLight.EVEN, DraftScoring.lightOfResidual(0.0))
        assertEquals(CounterLight.EVEN, DraftScoring.lightOfResidual(1.4))
        assertEquals(CounterLight.EVEN, DraftScoring.lightOfResidual(-1.4))
        assertEquals(CounterLight.GOOD, DraftScoring.lightOfResidual(1.46))
        assertEquals(CounterLight.BAD, DraftScoring.lightOfResidual(-1.46))
        assertEquals(CounterLight.NONE, DraftScoring.lightOfResidual(null))
        // 标准误仍保留，供详情页展示证据强度
        assertTrue(DraftScoring.standardErrorPp(400.0) < DraftScoring.standardErrorPp(150.0))
    }

    @Test
    fun `grid light requires evidence not just magnitude`() {
        // 2.0pp 的残差：n_eff 400（SE 2.5pp）→ 证据不足，判黄
        assertEquals(CounterLight.EVEN, DraftScoring.lightOfResidual(2.0, 400.0))
        // 同样 2.0pp：n_eff 1600（SE 1.25pp）→ 判绿
        assertEquals(CounterLight.GOOD, DraftScoring.lightOfResidual(2.0, 1600.0))
        // 幅度不够时，样本再多也不判色
        assertEquals(CounterLight.EVEN, DraftScoring.lightOfResidual(1.0, 100000.0))
        // 网格入口同样生效：+2.5pp 但 n_eff 200 低于可信门槛 → 灰，不是绿
        val thin = buildMatchupIndex(wrA = 0.50, wrB = 0.50, deltaPp = 2.5, nEff = 200.0)
        assertEquals(CounterLight.NONE, DraftScoring.matchupCell(thin, mapName, mode, 1, 2).light)
    }

    /**
     * 三人索引：1 号高分但被 3 号克制，2 号低分但克制 3 号。
     *
     * 用来验证「1-4 号按综合分、5-6 号按克制」的分段排序。
     */
    private fun buildPickIndex(): MetaIndex {
        val meta = BrawlMeta(
            schemaVersion = 5,
            updatedAt = "2026-12-05T00:00:00Z",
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
            brawlers = listOf(BrawlerRef(1, "Alpha"), BrawlerRef(2, "Bravo"), BrawlerRef(3, "Charlie")),
            maps = listOf(
                MapEntry(
                    mapName = mapName,
                    mode = mode,
                    totalGames = 1000,
                    brawlers = listOf(
                        stat(1, "Alpha", score = 90.0, useRate = 0.20),
                        stat(2, "Bravo", score = 50.0, useRate = 0.20),
                        stat(3, "Charlie", score = 60.0, useRate = 0.20),
                    ),
                    matchupTable = listOf(
                        MatchupTuple(1, 3, -3.0, 5000.0), // 1 被 3 克制
                        MatchupTuple(2, 3, 3.0, 5000.0), // 2 克制 3
                    ),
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

    private fun pickOrderOf(position: PickPosition): List<Int> {
        val context = DraftContext(
            mapName = mapName,
            mode = mode,
            enemyIds = listOf(3),
            position = position,
            phase = DraftPhase.PICK,
        )
        return DraftScoring.recommend(buildPickIndex(), context, limit = 10)
            .map { it.id }
            .filter { it != 3 }
    }

    @Test
    fun `early picks are ordered by score, late picks by counter`() {
        // 1-4 号（FIRST / MIDDLE）：高分优先，克制只作提示
        assertEquals(listOf(1, 2), pickOrderOf(PickPosition.MIDDLE))
        // 5-6 号（LAST）：2 号克制对面，提到前面
        assertEquals(listOf(2, 1), pickOrderOf(PickPosition.LAST))
    }

    @Test
    fun `counter score weights green two, yellow one, red zero`() {
        val context = DraftContext(
            mapName = mapName,
            mode = mode,
            enemyIds = listOf(3),
            position = PickPosition.LAST,
            phase = DraftPhase.PICK,
        )
        val byId = DraftScoring.recommend(buildPickIndex(), context, limit = 10).associateBy { it.id }
        // 2 号对 3 号残差 +3pp → 绿 → 2 分；1 号 −3pp → 红 → 0 分
        assertEquals(2, byId.getValue(2).counterScore())
        assertEquals(0, byId.getValue(1).counterScore())
    }
}
