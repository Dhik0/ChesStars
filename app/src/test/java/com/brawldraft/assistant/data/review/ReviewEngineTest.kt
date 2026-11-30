package com.brawldraft.assistant.data.review

import com.brawldraft.assistant.data.engine.DraftSide
import com.brawldraft.assistant.data.engine.MetaIndex
import com.brawldraft.assistant.data.engine.WinRateMatrix
import com.brawldraft.assistant.data.model.Brawler
import com.brawldraft.assistant.data.model.BrawlerClass
import com.brawldraft.assistant.data.model.BrawlerRef
import com.brawldraft.assistant.data.model.BrawlMeta
import com.brawldraft.assistant.data.model.GradeTier
import com.brawldraft.assistant.data.model.LocalizedNames
import com.brawldraft.assistant.data.model.MatchRecord
import com.brawldraft.assistant.data.model.MatchResult
import com.brawldraft.assistant.data.model.MatchScore
import com.brawldraft.assistant.data.model.MetaParams
import com.brawldraft.assistant.data.model.PlayerStat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 复盘引擎回归测试：锁住旧版 990 行里最容易被改写错的几条规则。
 *
 * 1. 场均归一化（2:0 按 2 局、2:1 按 3 局）；
 * 2. 承伤只对前排画像计分；
 * 3. 非奶妈的治疗要过 22000 门槛才计分；
 * 4. 9 档评级里的情境规则（妙手 / 败招 / 错失良机 / 谱着）；
 * 5. 敌方视角完全镜像。
 */
class ReviewEngineTest {

    private fun names(name: String) = LocalizedNames(en = name, zhCN = name, zhTW = name)

    private fun buildIndex(): MetaIndex {
        val meta = BrawlMeta(
            schemaVersion = 5,
            updatedAt = "",
            seasonStart = "",
            totalBattles = 0,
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
                BrawlerRef(1, "Shooter"),
                BrawlerRef(2, "FRANK"),
                BrawlerRef(3, "POCO"),
                BrawlerRef(4, "Ally2"),
                BrawlerRef(5, "Ally3"),
                BrawlerRef(6, "Enemy1"),
                BrawlerRef(7, "Enemy2"),
                BrawlerRef(8, "Enemy3"),
            ),
            maps = emptyList(),
            modes = emptyList(),
            globalMatchups = emptyList(),
            roles = emptyList(),
        )
        return MetaIndex(
            meta = meta,
            matrix = WinRateMatrix.from(meta),
            brawlers = listOf(
                // 射手：承伤不计分
                Brawler(1, "shooter", "Shooter", BrawlerClass.MARKSMAN, null, names("Shooter")),
                // 覆盖表命中 → 阵地坦
                Brawler(2, "frank", "FRANK", BrawlerClass.TANK, null, names("FRANK")),
                // 覆盖表命中 → 奶妈
                Brawler(3, "poco", "POCO", BrawlerClass.SUPPORT, null, names("POCO")),
                Brawler(4, "ally2", "Ally2", BrawlerClass.DAMAGE, null, names("Ally2")),
                Brawler(5, "ally3", "Ally3", BrawlerClass.DAMAGE, null, names("Ally3")),
                Brawler(6, "enemy1", "Enemy1", BrawlerClass.DAMAGE, null, names("Enemy1")),
                Brawler(7, "enemy2", "Enemy2", BrawlerClass.DAMAGE, null, names("Enemy2")),
                Brawler(8, "enemy3", "Enemy3", BrawlerClass.DAMAGE, null, names("Enemy3")),
            ),
            mapConfigs = emptyList(),
            modeConfigs = emptyList(),
        )
    }

    private fun input(
        brawlerId: Int,
        stat: PlayerStat,
        score: MatchScore = MatchScore.Win2_0,
        result: MatchResult = MatchResult.Win,
        mode: String = "gemGrab",
        leaders: List<MetricKey> = emptyList(),
        shares: TeamShares? = null,
        objectiveKind: com.brawldraft.assistant.data.model.ObjectiveKind? =
            com.brawldraft.assistant.data.model.ObjectiveKind.Gems,
    ): PlayerEvalInput {
        val index = buildIndex()
        return PlayerEvalInput(
            brawlerId = brawlerId,
            side = DraftSide.ALLY,
            archetype = archetypeOf(index, brawlerId),
            stat = stat,
            objectiveKind = objectiveKind,
            leaders = leaders,
            shares = shares,
            result = result,
            score = score,
            mode = mode,
        )
    }

    @Test
    fun `per-game normalization divides by actual game count`() {
        val review = ReviewEngine.evaluatePlayer(
            input(
                brawlerId = 1,
                stat = PlayerStat(brawlerId = 1, kills = 6, deaths = 2, damage = 30000),
            ),
        )

        val metrics = review.metrics!!
        assertEquals(2, metrics.games)
        assertEquals(3.0, metrics.killsPerGame!!, 0.0001)
        assertEquals(15000, metrics.damagePerGame)

        val threeGames = ReviewEngine.evaluatePlayer(
            input(
                brawlerId = 1,
                stat = PlayerStat(brawlerId = 1, kills = 6, deaths = 2, damage = 30000),
                score = MatchScore.Win2_1,
            ),
        )
        assertEquals(3, threeGames.metrics!!.games)
        assertEquals(10000, threeGames.metrics!!.damagePerGame)
    }

    @Test
    fun `damage taken is scored only for frontline archetypes`() {
        val base = PlayerStat(brawlerId = 1, kills = 5, deaths = 2, damage = 20000)
        val withTaken = base.copy(damageTaken = 40000)

        // 射手：承伤不计分，加不加数据分数完全一样
        val marksmanBase = ReviewEngine.evaluatePlayer(input(1, base)).score
        val marksmanTaken = ReviewEngine.evaluatePlayer(input(1, withTaken)).score
        assertEquals(marksmanBase, marksmanTaken)

        // 阵地坦：承伤计入，分数会变
        val tankBase = ReviewEngine.evaluatePlayer(input(2, base)).score
        val tankTaken = ReviewEngine.evaluatePlayer(input(2, withTaken)).score
        assertNotEquals(tankBase, tankTaken)
    }

    @Test
    fun `healing below the self-heal threshold is ignored for non-healers`() {
        val base = PlayerStat(brawlerId = 1, kills = 5, deaths = 2, damage = 20000)
        // 30000 总量 ÷ 2 局 = 15000/局 < 22000 → 非奶妈不计分
        val withHeal = base.copy(healing = 30000)

        assertEquals(
            ReviewEngine.evaluatePlayer(input(1, base)).score,
            ReviewEngine.evaluatePlayer(input(1, withHeal)).score,
        )

        // 奶妈始终计分
        val healerBase = ReviewEngine.evaluatePlayer(input(3, base)).score
        val healerHeal = ReviewEngine.evaluatePlayer(input(3, withHeal)).score
        assertNotEquals(healerBase, healerHeal)
    }

    @Test
    fun `nine tier grade keeps the context-only rules in the right order`() {
        // 妙手：≥92 且（👑 或 ≥95）
        assertEquals(
            GradeTier.Brilliant,
            ReviewEngine.gradeOf(
                ReviewEngine.GradeContext(score = 95, result = MatchResult.Win),
            ),
        )
        assertEquals(
            GradeTier.Brilliant,
            ReviewEngine.gradeOf(
                ReviewEngine.GradeContext(score = 92, result = MatchResult.Win, isStarPlayer = true),
            ),
        )
        // 92 但没有 👑 → 只是好棋
        assertEquals(
            GradeTier.Great,
            ReviewEngine.gradeOf(
                ReviewEngine.GradeContext(score = 92, result = MatchResult.Win),
            ),
        )

        // 败招：全场断层
        assertEquals(
            GradeTier.Blunder,
            ReviewEngine.gradeOf(
                ReviewEngine.GradeContext(score = 30, result = MatchResult.Loss),
            ),
        )

        // 错失良机：机制拖后腿致败，且面板尚可
        assertEquals(
            GradeTier.Miss,
            ReviewEngine.gradeOf(
                ReviewEngine.GradeContext(
                    score = 60,
                    result = MatchResult.Loss,
                    objectiveWeak = true,
                    kdRatio = 1.2,
                    damageShare = 0.3,
                ),
            ),
        )
        // 同样的分数但面板不行（K/D < 1）→ 不能拿 × 洗白
        assertNotEquals(
            GradeTier.Miss,
            ReviewEngine.gradeOf(
                ReviewEngine.GradeContext(
                    score = 60,
                    result = MatchResult.Loss,
                    objectiveWeak = true,
                    kdRatio = 0.8,
                    damageShare = 0.3,
                ),
            ),
        )

        // 谱着：赢局里 55~70 分、非最佳、非机制最高
        assertEquals(
            GradeTier.Book,
            ReviewEngine.gradeOf(
                ReviewEngine.GradeContext(score = 62, result = MatchResult.Win),
            ),
        )
        // 输局同样分数不是谱着
        assertNotEquals(
            GradeTier.Book,
            ReviewEngine.gradeOf(
                ReviewEngine.GradeContext(score = 62, result = MatchResult.Loss),
            ),
        )

        assertEquals(
            GradeTier.Best,
            ReviewEngine.gradeOf(ReviewEngine.GradeContext(score = 78, result = MatchResult.Win)),
        )
        // 58 分的赢局先被「谱着」接住（55~70 的中段区间），轮不到稳健
        assertEquals(
            GradeTier.Book,
            ReviewEngine.gradeOf(ReviewEngine.GradeContext(score = 58, result = MatchResult.Win)),
        )
        // 出了谱着区间、又没到最佳 → 稳健
        assertEquals(
            GradeTier.Good,
            ReviewEngine.gradeOf(ReviewEngine.GradeContext(score = 72, result = MatchResult.Win)),
        )
        assertEquals(
            GradeTier.Inaccuracy,
            ReviewEngine.gradeOf(ReviewEngine.GradeContext(score = 44, result = MatchResult.Loss)),
        )
        assertEquals(
            GradeTier.Mistake,
            ReviewEngine.gradeOf(ReviewEngine.GradeContext(score = 31, result = MatchResult.Loss)),
        )
    }

    @Test
    fun `players without stats are not graded`() {
        val review = ReviewEngine.evaluatePlayer(
            input(brawlerId = 1, stat = PlayerStat(brawlerId = 1)),
        )
        assertFalse(review.hasData)
        assertNull(review.grade)
        assertNull(review.score)
        assertNull(review.metrics)
    }

    @Test
    fun `pending records are not eligible and enemy view mirrors the result`() {
        val index = buildIndex()
        val pending = MatchRecord(
            id = "pending",
            timestamp = 1L,
            mapName = "Test",
            mode = "gemGrab",
            allyFirst = true,
            allyPicks = listOf(1, 4, 5),
            enemyPicks = listOf(6, 7, 8),
            result = MatchResult.Pending,
        )
        assertFalse(ReviewEngine.reviewMatch(index, pending).eligible)

        val win = MatchRecord(
            id = "win",
            timestamp = 1L,
            mapName = "Test",
            mode = "gemGrab",
            allyFirst = true,
            allyPicks = listOf(1, 4, 5),
            enemyPicks = listOf(6, 7, 8),
            result = MatchResult.Win,
            score = MatchScore.Win2_0,
            allyStats = listOf(
                PlayerStat(1, kills = 8, deaths = 1, damage = 40000),
                PlayerStat(4, kills = 6, deaths = 2, damage = 30000),
                PlayerStat(5, kills = 4, deaths = 3, damage = 20000),
            ),
            enemyStats = listOf(
                PlayerStat(6, kills = 4, deaths = 4, damage = 25000),
                PlayerStat(7, kills = 3, deaths = 4, damage = 20000),
                PlayerStat(8, kills = 2, deaths = 5, damage = 15000),
            ),
        )

        val review = ReviewEngine.reviewMatch(index, win)
        assertTrue(review.eligible)
        assertEquals(3, review.allyReviews.size)
        assertEquals(3, review.enemyReviews.size)
        assertNotNull(review.allyAvgScore)
        assertNotNull(review.enemyAvgScore)
        // 我方 2:0 赢，敌方是 0:2 输；同样量级的战绩，敌方被比分基线压低
        assertTrue(review.allyAvgScore!! > review.enemyAvgScore!!)

        assertEquals(MatchResult.Loss, ReviewEngine.flipResult(MatchResult.Win))
        assertEquals(MatchScore.Loss0_2, MatchScore.Win2_0.flipped)
    }

    @Test
    fun `kd display keeps the in-game conventions`() {
        assertEquals("0.00", ReviewEngine.displayKdOf(0, 0))
        assertEquals("∞", ReviewEngine.displayKdOf(3, 0))
        assertEquals("2.50", ReviewEngine.displayKdOf(5, 2))
        assertEquals(1.8333, ReviewEngine.kdOf(5, 2), 0.001)
    }
}
