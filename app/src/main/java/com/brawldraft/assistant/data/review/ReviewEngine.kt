package com.brawldraft.assistant.data.review

import com.brawldraft.assistant.data.engine.DraftSide
import com.brawldraft.assistant.data.engine.MetaIndex
import com.brawldraft.assistant.data.model.BrawlerClass
import com.brawldraft.assistant.data.model.GradeTier
import com.brawldraft.assistant.data.model.MatchRecord
import com.brawldraft.assistant.data.model.MatchResult
import com.brawldraft.assistant.data.model.MatchScore
import com.brawldraft.assistant.data.model.ObjectiveKind
import com.brawldraft.assistant.data.model.PlayerStat
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * 局后技术复盘引擎（纯本地、无 IO、无随机）。
 *
 * 两层结构：
 *   1. 场均表现（2:0 按 2 局、2:1 按 3 局归一化；只对录入了的项计分）
 *   2. 9 档国象式评级 + 高亮数据格
 *
 * 评分按**英雄画像**差异化：奶妈、功能辅助、阵地坦、刺客、射手、默认输出各一套权重，
 * 新增英雄只要职业对得上就自动落到默认画像，不需要维护名单。
 * 承伤只对前排（阵地坦 / 刺客）计分，且门槛提高到实战量级，射手脆皮不再蹭「有效抗伤」；
 * 治疗扣除脱战自然回血：非奶妈场均 < 22000 的治疗不参与计分。
 *
 * 逐行对齐旧工程 `src/services/reviewEngine.ts`。
 */

/* ------------------------------------------------------------------ *
 * 英雄画像
 * ------------------------------------------------------------------ */

/** 评分画像：决定「这个英雄该被哪些指标考核」。 */
enum class BrawlerArchetype {
    Healer,
    UtilitySupport,
    FrontlineTank,
    Assassin,
    MarksmanArtillery,
    DamageController,
}

/**
 * 细分画像覆盖表（key = 英文名归一化后的 key，与 `Brawler.key` 同口径）。
 *
 * 只列「官方职业不足以描述职责」的英雄；其余按官方职业兜底：
 * MARKSMAN / ARTILLERY → 射手投掷，SUPPORT → 功能辅助，其它 → 主力输出。
 * 新英雄即使没进这张表，也会自动落到兜底画像，不会算错。
 */
private val ARCHETYPE_BY_KEY: Map<String, BrawlerArchetype> = mapOf(
    // 专职治疗
    "poco" to BrawlerArchetype.Healer,
    "byron" to BrawlerArchetype.Healer,
    "berry" to BrawlerArchetype.Healer,
    "pam" to BrawlerArchetype.Healer,
    "doug" to BrawlerArchetype.Healer,
    "kit" to BrawlerArchetype.Healer,
    // 功能辅助（不靠治疗吃饭）
    "max" to BrawlerArchetype.UtilitySupport,
    "gray" to BrawlerArchetype.UtilitySupport,
    "gus" to BrawlerArchetype.UtilitySupport,
    "ruffs" to BrawlerArchetype.UtilitySupport,
    // 阵地纯坦
    "frank" to BrawlerArchetype.FrontlineTank,
    "rosa" to BrawlerArchetype.FrontlineTank,
    "hank" to BrawlerArchetype.FrontlineTank,
    "buster" to BrawlerArchetype.FrontlineTank,
    "elprimo" to BrawlerArchetype.FrontlineTank,
    "ash" to BrawlerArchetype.FrontlineTank,
    "jacky" to BrawlerArchetype.FrontlineTank,
    "draco" to BrawlerArchetype.FrontlineTank,
    "ollie" to BrawlerArchetype.FrontlineTank,
    // 刺客 / 突进收割
    "mortis" to BrawlerArchetype.Assassin,
    "edgar" to BrawlerArchetype.Assassin,
    "lily" to BrawlerArchetype.Assassin,
    "leon" to BrawlerArchetype.Assassin,
    "fang" to BrawlerArchetype.Assassin,
    "melodie" to BrawlerArchetype.Assassin,
    "kenji" to BrawlerArchetype.Assassin,
    "mico" to BrawlerArchetype.Assassin,
    "darryl" to BrawlerArchetype.Assassin,
)

/** 官方职业 → 兜底画像。 */
private fun archetypeFromClass(brawlerClass: BrawlerClass): BrawlerArchetype =
    when (brawlerClass) {
        BrawlerClass.MARKSMAN, BrawlerClass.ARTILLERY -> BrawlerArchetype.MarksmanArtillery
        BrawlerClass.SUPPORT -> BrawlerArchetype.UtilitySupport
        else -> BrawlerArchetype.DamageController
    }

/** 取英雄画像：先查覆盖表，再按官方职业兜底。 */
fun archetypeOf(index: MetaIndex, brawlerId: Int): BrawlerArchetype {
    val key = index.brawlerById[brawlerId]?.key
    val override = key?.let { ARCHETYPE_BY_KEY[it] }
    if (override != null) return override
    return archetypeFromClass(index.brawlerClass(brawlerId))
}

/* ------------------------------------------------------------------ *
 * 可调参数
 * ------------------------------------------------------------------ */

/**
 * 模式权重表。
 *
 * 这些数字**不需要加起来等于 1**——计分时只取「本局录入了的项」，
 * 再按它们的权重和做归一化。这样「只填了 K/D 和伤害」的人不会被治疗/承伤拖死。
 *
 * 模式专属指标固定占 27%~28%，淘汰赛没有第 5 项，权重回到基础四项。
 */
private data class WeightSet(
    val kd: Double,
    val kill: Double,
    val survival: Double,
    val damage: Double,
    val healing: Double,
    val tanking: Double,
    val objective: Double,
)

private val MODE_WEIGHTS: Map<String, WeightSet> = mapOf(
    "knockout" to WeightSet(kd = 0.26, kill = 0.16, survival = 0.30, damage = 0.28, healing = 0.14, tanking = 0.18, objective = 0.0),
    "bounty" to WeightSet(kd = 0.20, kill = 0.14, survival = 0.24, damage = 0.18, healing = 0.10, tanking = 0.14, objective = 0.27),
    "brawlBall" to WeightSet(kd = 0.18, kill = 0.12, survival = 0.20, damage = 0.17, healing = 0.10, tanking = 0.16, objective = 0.27),
    "hotZone" to WeightSet(kd = 0.18, kill = 0.12, survival = 0.20, damage = 0.18, healing = 0.10, tanking = 0.17, objective = 0.27),
    "heist" to WeightSet(kd = 0.18, kill = 0.12, survival = 0.18, damage = 0.18, healing = 0.08, tanking = 0.14, objective = 0.28),
    "gemGrab" to WeightSet(kd = 0.20, kill = 0.14, survival = 0.22, damage = 0.18, healing = 0.10, tanking = 0.16, objective = 0.27),
)

/** 未登记的模式按 gemGrab 处理（有专属指标但不算极端）。 */
private val DEFAULT_WEIGHTS: WeightSet = MODE_WEIGHTS.getValue("gemGrab")

/** 权重项标识，用于表达「只覆盖其中几项」的画像系数。 */
private enum class W {
    KD,
    KILL,
    SURVIVAL,
    DAMAGE,
    HEALING,
    TANKING,
    OBJECTIVE,
}

/**
 * 画像权重系数（乘在模式权重上）。
 *
 * 每个画像只改「它真正在乎的那几项」，其余保持模式默认：
 *   - 奶妈：治疗拉满、少死、不苛求伤害；
 *   - 功能辅助：不考核治疗，侧重生存 + 机制 + 辅助输出；
 *   - 阵地坦：承伤是本职，给独立权重，机制贡献略提；
 *   - 刺客：击杀效率与占比说话，不拿总伤害跟射手比；
 *   - 射手：伤害 + 严格死亡惩罚，承伤不计；
 *   - 默认输出：模式标准权重均衡。
 */
private val ARCHETYPE_WEIGHT_FACTORS: Map<BrawlerArchetype, Map<W, Double>> = mapOf(
    BrawlerArchetype.Healer to mapOf(
        W.HEALING to 3.2,
        W.SURVIVAL to 1.25,
        W.DAMAGE to 0.65,
        W.KILL to 0.8,
        W.TANKING to 0.5,
    ),
    BrawlerArchetype.UtilitySupport to mapOf(
        W.HEALING to 0.5,
        W.SURVIVAL to 1.2,
        W.OBJECTIVE to 1.3,
        W.DAMAGE to 0.95,
        W.KILL to 0.9,
    ),
    BrawlerArchetype.FrontlineTank to mapOf(
        W.TANKING to 1.9,
        W.SURVIVAL to 1.15,
        W.DAMAGE to 0.85,
        W.OBJECTIVE to 1.15,
    ),
    BrawlerArchetype.Assassin to mapOf(
        W.KILL to 1.55,
        W.KD to 1.25,
        W.DAMAGE to 0.8,
        W.SURVIVAL to 0.95,
        W.TANKING to 0.7,
    ),
    BrawlerArchetype.MarksmanArtillery to mapOf(
        W.DAMAGE to 1.3,
        W.SURVIVAL to 1.2,
        W.KILL to 0.9,
    ),
    BrawlerArchetype.DamageController to emptyMap(),
)

/**
 * 金库模式下的刺客：击杀 / 对人伤害的极端倾斜收一收，机制权重抬上来。
 * 金库的胜负是「谁先把箱子拆了」，拆箱流不该被击杀面板压死。
 */
private val HEIST_ASSASSIN_FACTOR: Map<W, Double> = mapOf(
    W.KILL to 1.15,
    W.KD to 1.0,
    W.DAMAGE to 0.9,
    W.OBJECTIVE to 1.35,
)

/** 死亡惩罚系数（每场阵亡扣多少分）：赏金 / 淘汰赛死一次代价更高。 */
private const val DEATH_PENALTY_DEFAULT = 13.0
private const val DEATH_PENALTY_HEAVY = 18.0
private val HEAVY_DEATH_MODES = setOf("bounty", "knockout")

/** 队内占比在总分里的权重（三人数据齐全时才启用）。 */
private const val SHARE_BLEND = 0.28

/** 比分基线修正。 */
private fun scoreBonus(score: MatchScore): Double = when (score) {
    MatchScore.Win2_0 -> 6.0
    MatchScore.Win2_1 -> 3.0
    MatchScore.Loss1_2 -> 0.0
    MatchScore.Loss0_2 -> -6.0
}

/** 👑 最佳玩家的表现加分（覆盖拆金库 / 进球 / 带钻 / 治疗等面板外贡献）。 */
private const val STAR_PLAYER_BONUS = 8.0

/**
 * 承伤参考值：单命承伤达到它给 55 分，超出线性加分到 100。
 *
 * 只给前排两个画像开放：阵地坦 1 万、刺客 1.3 万（刺客不是专职抗伤，门槛更高）。
 * 射手 / 投掷 / 辅助 / 奶妈一律不计——他们的高承伤通常是站位问题，不该被当成抗压。
 */
private val TANKING_TARGET_BY_ARCHETYPE: Map<BrawlerArchetype, Double> = mapOf(
    BrawlerArchetype.FrontlineTank to 10000.0,
    BrawlerArchetype.Assassin to 13000.0,
)

/** 场均死亡 ≥ 3.5 直接取消承伤加分（防止送人头混分）。 */
private const val TANKING_DEATH_GATE = 3.5

/**
 * 金库「拆箱换命流」保护：对金库贡献足够大的人，不该因为击杀少被判欠佳。
 * 判定口径是「场均金库伤 ≥ 25000」或「占本队金库总伤 ≥ 30%」。
 */
private const val HEIST_CARRY_DAMAGE = 25000.0
private const val HEIST_CARRY_SHARE = 0.3
private const val HEIST_CARRY_FLOOR = 58
private const val HEIST_CARRY_DEATH_RELIEF = 0.6

/** 单项领跑加分：每个领跑项 +2，最多 +5（承伤领跑不加分，只做金标）。 */
private const val LEADER_BONUS = 2.0
private const val LEADER_BONUS_CAP = 5.0

/** 脱战自然回血会计入面板：非奶妈场均低于 22000 时不计治疗分。 */
private const val SELF_HEAL_MIN = 22000.0
private const val SELF_HEAL_WEIGHT_FACTOR = 0.6

/** 模式专属指标的「满分线」（场均值）。 */
private fun objectiveTarget(kind: ObjectiveKind): Double = when (kind) {
    ObjectiveKind.Goals -> 2.0
    ObjectiveKind.ZoneSeconds -> 45.0
    ObjectiveKind.Stars -> 10.0
    ObjectiveKind.SafeDamage -> 20000.0
    ObjectiveKind.Gems -> 10.0
}

/** 「面板尚可」的门槛：真实 K/D 与队内伤害占比都不能垫底。 */
private const val PANEL_OK_KD = 1.0
private const val PANEL_OK_SHARE = 0.25

private fun clamp(value: Double, lo: Double, hi: Double): Double =
    if (value.isNaN()) lo else value.coerceIn(lo, hi)

private fun round(value: Double, digits: Int): Double {
    var factor = 1.0
    repeat(digits) { factor *= 10 }
    return (value * factor).roundToInt() / factor
}

private fun log2(value: Double): Double = ln(value) / ln(2.0)

/* ------------------------------------------------------------------ *
 * 结果类型
 * ------------------------------------------------------------------ */

/** 可比较、可高亮的单项指标（死亡不算「领跑项」）。 */
enum class MetricKey {
    Kills,
    Damage,
    Healing,
    DamageTaken,
    Objective,
}

/** 界面金标 / 引擎领跑判定用的指标顺序。 */
val LEADER_METRICS: List<MetricKey> = listOf(
    MetricKey.Kills,
    MetricKey.Damage,
    MetricKey.Healing,
    MetricKey.DamageTaken,
    MetricKey.Objective,
)

/** 六项总局原值（与游戏结算面板 1:1 对应，界面直接展示它）。 */
data class ReviewTotals(
    val kills: Int?,
    val deaths: Int?,
    val damage: Int?,
    val healing: Int?,
    val damageTaken: Int?,
    val objectiveValue: Int?,
)

/** 场均指标。 */
data class ReviewMetrics(
    /** 实际局数（2:0 / 0:2 = 2，2:1 / 1:2 = 3） */
    val games: Int,
    /** 总局原值：界面展示用，评分仍走下面的场均 */
    val totals: ReviewTotals,
    val killsPerGame: Double?,
    val deathsPerGame: Double?,
    val damagePerGame: Int?,
    val healingPerGame: Int?,
    val damageTakenPerGame: Int?,
    /** 模式专属指标的场均值；淘汰赛 / 未填为 null */
    val objectivePerGame: Int?,
    /** 算分用的平滑 K/D：(kills + 0.5) / (deaths + 1) */
    val kd: Double?,
    /** 展示用的真实 K/D：`kills / deaths`，0 死显示 ∞，0/0 显示 0.00 */
    val displayKd: String?,
    /** 单命承伤 = 场均承伤 / (场均死亡 + 1)，用于判断「有效抗伤」 */
    val damageTakenPerLife: Int?,
    /** 队内伤害占比 0~1；三人数据不全时为 null */
    val damageShare: Double?,
    /** 队内击杀占比 0~1；三人数据不全时为 null */
    val killShare: Double?,
)

/** 单名英雄的复盘结果。 */
data class PlayerReview(
    val brawlerId: Int,
    val side: DraftSide,
    val archetype: BrawlerArchetype,
    val isSelf: Boolean,
    val isStarPlayer: Boolean,
    /** 是否录入了至少一项战绩（false = 未录入，不评级） */
    val hasData: Boolean,
    val grade: GradeTier?,
    /** 0~100 表现分；未评级为 null */
    val score: Int?,
    /** 本局的模式专属指标类型（淘汰赛为 null） */
    val objectiveKind: ObjectiveKind?,
    val metrics: ReviewMetrics?,
    /** 全场最高项（界面金标；含承伤，但承伤只在画像允许时才加分） */
    val highlights: List<MetricKey>,
)

/** 整局复盘结果。 */
data class MatchReview(
    val recordId: String,
    /** 只有完赛（win / loss）才可复盘 */
    val eligible: Boolean,
    val result: MatchResult?,
    val score: MatchScore?,
    /** 我方均分（只统计有数据的人）；全员未录入为 null */
    val allyAvgScore: Int?,
    /** 敌方均分；敌方全员未录入时为 null（界面据此收起敌方区） */
    val enemyAvgScore: Int?,
    /** 与我方选人顺序一致 */
    val allyReviews: List<PlayerReview>,
    /** 与敌方选人顺序一致；旧记录没有敌方战绩时，这里仍会返回 3 条「未录入」 */
    val enemyReviews: List<PlayerReview>,
    /** 本局模式专属指标类型（界面渲染第 5 列用） */
    val objectiveKind: ObjectiveKind?,
)

/** 队内占比。 */
data class TeamShares(
    val damage: Double,
    val kills: Double,
)

/** 单名英雄的评分输入（与 meta 解耦，单测可以直接构造）。 */
data class PlayerEvalInput(
    val brawlerId: Int,
    val side: DraftSide = DraftSide.ALLY,
    val archetype: BrawlerArchetype,
    val isSelf: Boolean = false,
    val isStarPlayer: Boolean = false,
    val stat: PlayerStat,
    /** 本局模式专属指标类型；null = 淘汰赛 / 未知模式 */
    val objectiveKind: ObjectiveKind? = null,
    /** 全场最高项（用于加分与金框高亮） */
    val leaders: List<MetricKey> = emptyList(),
    /** 队内占比；只有三人伤害 / 击杀都录入时才有 */
    val shares: TeamShares? = null,
    /** 本队模式机制总占比（金库拆箱流保护用）；null = 无机制指标 */
    val objectiveShare: Double? = null,
    val result: MatchResult,
    val score: MatchScore,
    val mode: String,
)

/**
 * 复盘引擎。所有函数都是纯函数：给定同样的输入必然得到同样的输出。
 */
object ReviewEngine {

    /** 比分 → 实际局数。 */
    fun gamesOfScore(score: MatchScore): Int = score.games

    /** 六项指标里只要有一项有值就参与评级。 */
    fun hasAnyStat(stat: PlayerStat): Boolean = stat.hasAnyStat

    /** 算分用的平滑 K/D：(kills + 0.5) / (deaths + 1)，0 死亡不除零。 */
    fun kdOf(kills: Int, deaths: Int): Double = (kills + 0.5) / (deaths + 1.0)

    /**
     * 展示用的真实 K/D（与游戏内一致）：`kills / deaths` 两位小数；
     * 0 死有击杀显示 `∞`；0/0 显示 `0.00`。
     */
    fun displayKdOf(kills: Int?, deaths: Int?): String? {
        if (kills == null || deaths == null) return null
        if (deaths == 0) return if (kills > 0) "∞" else "0.00"
        return String.format(java.util.Locale.US, "%.2f", kills.toDouble() / deaths)
    }

    /** 模式权重 × 画像系数。 */
    private fun weightsOf(mode: String, archetype: BrawlerArchetype): WeightSet {
        val base = MODE_WEIGHTS[mode] ?: DEFAULT_WEIGHTS
        val factor = if (mode == "heist" && archetype == BrawlerArchetype.Assassin) {
            ARCHETYPE_WEIGHT_FACTORS[archetype].orEmpty() + HEIST_ASSASSIN_FACTOR
        } else {
            ARCHETYPE_WEIGHT_FACTORS[archetype].orEmpty()
        }
        return WeightSet(
            kd = base.kd * (factor[W.KD] ?: 1.0),
            kill = base.kill * (factor[W.KILL] ?: 1.0),
            survival = base.survival * (factor[W.SURVIVAL] ?: 1.0),
            damage = base.damage * (factor[W.DAMAGE] ?: 1.0),
            healing = base.healing * (factor[W.HEALING] ?: 1.0),
            tanking = base.tanking * (factor[W.TANKING] ?: 1.0),
            objective = base.objective * (factor[W.OBJECTIVE] ?: 1.0),
        )
    }

    /** 单个计分项：权重 + 0~100 分。 */
    private data class Component(val weight: Double, val score: Double)

    /**
     * 单名英雄评级。
     *
     * 分数结构：`perf`（已录入项的加权归一化）→ 叠加比分 / 👑 / 领跑修正 → 0~100。
     */
    fun evaluatePlayer(input: PlayerEvalInput): PlayerReview {
        val archetype = input.archetype
        val objectiveKind = input.objectiveKind
        val leaders = input.leaders

        val kills = input.stat.kills
        val deaths = input.stat.deaths
        val damage = input.stat.damage
        val healing = input.stat.healing
        val damageTaken = input.stat.damageTaken
        val objectiveValue = if (objectiveKind == null) null else input.stat.objectiveValue

        val hasData = input.stat.hasAnyStat

        val base = PlayerReview(
            brawlerId = input.brawlerId,
            side = input.side,
            archetype = archetype,
            isSelf = input.isSelf,
            isStarPlayer = input.isStarPlayer,
            hasData = hasData,
            grade = null,
            score = null,
            objectiveKind = objectiveKind,
            metrics = null,
            highlights = emptyList(),
        )

        // 未录入：不给虚假低分，也不产出指标
        if (!hasData) return base

        val games = gamesOfScore(input.score)
        fun perGame(value: Int?): Double? = value?.let { it.toDouble() / games }

        val killsPerGame = perGame(kills)
        val deathsPerGame = perGame(deaths)
        val damagePerGame = perGame(damage)
        val healingPerGame = perGame(healing)
        val damageTakenPerGame = perGame(damageTaken)
        val objectivePerGame = perGame(objectiveValue)

        val kd = if (kills != null && deaths != null) kdOf(kills, deaths) else null
        val takenPerLife = if (damageTakenPerGame != null && deathsPerGame != null) {
            damageTakenPerGame / (deathsPerGame + 1.0)
        } else {
            null
        }

        val damageShare = input.shares?.damage
        val killShare = input.shares?.kills
        val objectiveShare = input.objectiveShare

        // 金库拆箱流：机制贡献足够大时给保底 + 死亡减免
        val heistCarry = input.mode == "heist" &&
            objectivePerGame != null &&
            (objectivePerGame >= HEIST_CARRY_DAMAGE ||
                (objectiveShare != null && objectiveShare >= HEIST_CARRY_SHARE))

        val metrics = ReviewMetrics(
            games = games,
            totals = ReviewTotals(
                kills = kills,
                deaths = deaths,
                damage = damage,
                healing = healing,
                damageTaken = damageTaken,
                objectiveValue = objectiveValue,
            ),
            killsPerGame = killsPerGame?.let { round(it, 2) },
            deathsPerGame = deathsPerGame?.let { round(it, 2) },
            damagePerGame = damagePerGame?.roundToInt(),
            healingPerGame = healingPerGame?.roundToInt(),
            damageTakenPerGame = damageTakenPerGame?.roundToInt(),
            objectivePerGame = objectivePerGame?.roundToInt(),
            kd = kd?.let { round(it, 2) },
            displayKd = displayKdOf(kills, deaths),
            damageTakenPerLife = takenPerLife?.roundToInt(),
            damageShare = damageShare?.let { round(it, 3) },
            killShare = killShare?.let { round(it, 3) },
        )

        /* --- 分项打分（只给录入了的项算，权重按已录入项归一化） --- */
        val w = weightsOf(input.mode, archetype)
        val components = ArrayList<Component>(7)

        if (kills != null) {
            components += Component(
                weight = w.kill,
                score = clamp(((killsPerGame ?: 0.0) / 10.0) * 100.0, 0.0, 100.0),
            )
        }

        if (deaths != null) {
            val basePenalty = if (input.mode in HEAVY_DEATH_MODES) {
                DEATH_PENALTY_HEAVY
            } else {
                DEATH_PENALTY_DEFAULT
            }
            // 金库拆箱流是「换命」不是「送」：死亡惩罚打折
            val penalty = basePenalty * if (heistCarry) HEIST_CARRY_DEATH_RELIEF else 1.0
            components += Component(
                weight = w.survival,
                score = clamp(100.0 - (deathsPerGame ?: 0.0) * penalty, 0.0, 100.0),
            )
        }

        if (kd != null) {
            components += Component(
                weight = w.kd,
                score = clamp(20.0 + 35.0 * log2(1.0 + kd), 0.0, 100.0),
            )
        }

        if (damagePerGame != null) {
            components += Component(
                weight = w.damage,
                score = clamp((damagePerGame / 35000.0) * 100.0, 0.0, 100.0),
            )
        }

        // 治疗：脱战自然回血会算进面板，所以奶妈始终计分，其它画像 ≥ 22000 才计分且只给轻度权重
        if (healingPerGame != null) {
            val isHealer = archetype == BrawlerArchetype.Healer
            if (isHealer || healingPerGame >= SELF_HEAL_MIN) {
                components += Component(
                    weight = w.healing * (if (isHealer) 1.0 else SELF_HEAL_WEIGHT_FACTOR),
                    score = clamp((healingPerGame / 8000.0) * 100.0, 0.0, 100.0),
                )
            }
        }

        // 承伤：只有前排画像参与；场均死亡 ≥ 3.5 直接剔除该项
        val tankingTarget = TANKING_TARGET_BY_ARCHETYPE[archetype]
        if (tankingTarget != null &&
            takenPerLife != null &&
            (deathsPerGame ?: 0.0) < TANKING_DEATH_GATE
        ) {
            components += Component(
                weight = w.tanking,
                score = clamp((takenPerLife / tankingTarget) * 55.0, 0.0, 100.0),
            )
        }

        var objectiveScore: Double? = null
        if (objectivePerGame != null && objectiveKind != null) {
            objectiveScore = clamp(
                (objectivePerGame / objectiveTarget(objectiveKind)) * 100.0,
                0.0,
                100.0,
            )
            components += Component(weight = w.objective, score = objectiveScore)
        }

        val weightSum = components.sumOf { it.weight }
        var perf = if (weightSum > 0.0) {
            components.sumOf { it.weight * it.score } / weightSum
        } else {
            // 只填了「淘汰赛模式指标」这类无意义组合时的中性兜底
            50.0
        }

        // 队内占比：三人都有数据时才有意义，它衡量「队内相对贡献」
        if (damageShare != null && killShare != null) {
            val shareScore = clamp(
                50.0 + ((damageShare - 1.0 / 3.0) + (killShare - 1.0 / 3.0)) * 120.0,
                0.0,
                100.0,
            )
            perf = perf * (1.0 - SHARE_BLEND) + shareScore * SHARE_BLEND
        }

        /* --- 修正项 --- */
        val outcomeAdj = scoreBonus(input.score)
        val starAdj = if (input.isStarPlayer) STAR_PLAYER_BONUS else 0.0

        // 领跑加分：只有伤害 / 治疗 / 模式指标算，承伤最高只做金标
        val leaderBonus = clamp(
            (if (MetricKey.Damage in leaders && damagePerGame != null) LEADER_BONUS else 0.0) +
                (if (MetricKey.Healing in leaders && healingPerGame != null) LEADER_BONUS else 0.0) +
                (if (MetricKey.Objective in leaders && objectivePerGame != null) LEADER_BONUS else 0.0),
            0.0,
            LEADER_BONUS_CAP,
        )

        val rawScore = clamp(perf + outcomeAdj + starAdj + leaderBonus, 0.0, 100.0).roundToInt()
        val score100 = if (heistCarry) maxOf(rawScore, HEIST_CARRY_FLOOR) else rawScore

        val objectiveLeader = MetricKey.Objective in leaders && objectivePerGame != null
        val objectiveWeak = objectiveScore != null && objectiveScore < 25.0
        // 真实 K/D（用于评级里的「面板尚可」判定，不吃平滑公式的便宜）
        val kdRatio = if (kills == null || deaths == null) {
            null
        } else if (deaths == 0) {
            if (kills > 0) Double.POSITIVE_INFINITY else 0.0
        } else {
            kills.toDouble() / deaths
        }

        val grade = gradeOf(
            GradeContext(
                score = score100,
                result = input.result,
                isStarPlayer = input.isStarPlayer,
                objectiveLeader = objectiveLeader,
                objectiveWeak = objectiveWeak,
                kdRatio = kdRatio,
                damageShare = damageShare,
            ),
        )

        return base.copy(
            grade = grade,
            score = score100,
            metrics = metrics,
            highlights = leaders.filter { metricPresent(it, metrics, objectiveKind) },
        )
    }

    /** 该指标在本局是否真的有值（用于过滤金标）。 */
    private fun metricPresent(
        key: MetricKey,
        metrics: ReviewMetrics,
        objectiveKind: ObjectiveKind?,
    ): Boolean = when (key) {
        MetricKey.Kills -> metrics.killsPerGame != null
        MetricKey.Damage -> metrics.damagePerGame != null
        MetricKey.Healing -> metrics.healingPerGame != null
        MetricKey.DamageTaken -> metrics.damageTakenPerGame != null
        MetricKey.Objective -> objectiveKind != null && metrics.objectivePerGame != null
    }

    /* ------------------------------------------------------------------ *
     * 第 2 层：评级映射（9 档）
     * ------------------------------------------------------------------ */

    /** 评级上下文。 */
    data class GradeContext(
        val score: Int,
        val result: MatchResult,
        val isStarPlayer: Boolean = false,
        /** 是否拿到本局模式机制最高 */
        val objectiveLeader: Boolean = false,
        /** 有机制指标但明显拖后腿 */
        val objectiveWeak: Boolean = false,
        /** 真实 K/D（kills / deaths），用于「面板尚可」判定 */
        val kdRatio: Double? = null,
        /** 队内伤害占比 0~1 */
        val damageShare: Double? = null,
    )

    /**
     * 分数 + 情境 → 9 档。
     *
     * 判定顺序即优先级，几条**情境专属**的规则必须排在纯分数阈值之前：
     *   - `!!` 断层统治（≥92 且 👑 / ≥95）；
     *   - `??` 全场断层（≤30）；
     *   - `×` 机制拖后腿致败；
     *   - `!` 关键制胜（👑 且良好 / ≥80 / 机制最高 + 赢）；
     *   - `📖` 赢局里按剧本稳稳拿下（中上稳健区间，无 carry 也无失误）。
     */
    fun gradeOf(context: GradeContext): GradeTier {
        val score = context.score
        val win = context.result == MatchResult.Win
        val loss = context.result == MatchResult.Loss

        // 妙手
        if (score >= 92 && (context.isStarPlayer || score >= 95)) return GradeTier.Brilliant

        // 败招：全场断层
        if (score <= 30) return GradeTier.Blunder

        // 错失良机（机制拖后腿）：只有「面板真的还行」的人配这条
        val panelOk = (context.kdRatio ?: 0.0) >= PANEL_OK_KD &&
            (context.damageShare ?: 0.0) >= PANEL_OK_SHARE
        if (context.objectiveWeak && loss && score < 78 && panelOk) return GradeTier.Miss

        // 好棋：关键制胜发挥
        if (context.isStarPlayer && score >= 78) return GradeTier.Great
        if (score >= 80) return GradeTier.Great
        // 机制最高 + 赢：加底分保护，且不能是「躺赢」
        if (context.objectiveLeader && win && score >= 65 &&
            ((context.kdRatio ?: 0.0) >= PANEL_OK_KD || score >= 78)
        ) {
            return GradeTier.Great
        }

        // 谱着：赢局里按剧本走完（分数中段，既没 carry 也没失误）
        if (win && score >= 55 && score < 70 && !context.isStarPlayer && !context.objectiveLeader) {
            return GradeTier.Book
        }

        if (score >= 78) return GradeTier.Best
        if (score >= 58) return GradeTier.Good
        if (score >= 44) return GradeTier.Inaccuracy
        return GradeTier.Mistake
    }

    /* ------------------------------------------------------------------ *
     * 整局复盘
     * ------------------------------------------------------------------ */

    /** 胜负镜像。 */
    fun flipResult(result: MatchResult): MatchResult = when (result) {
        MatchResult.Win -> MatchResult.Loss
        MatchResult.Loss -> MatchResult.Win
        MatchResult.Pending -> MatchResult.Pending
    }

    /** 某一方的 6 项原始指标（用于算全场最高）。 */
    private fun metricsOfStat(stat: PlayerStat?): Map<MetricKey, Int?> = mapOf(
        MetricKey.Kills to stat?.kills,
        MetricKey.Damage to stat?.damage,
        MetricKey.Healing to stat?.healing,
        MetricKey.DamageTaken to stat?.damageTaken,
        MetricKey.Objective to stat?.objectiveValue,
    )

    /**
     * 全场单项最高：只比较「有值且 > 0」的项；并列时都算领跑。
     * 返回 key = `ally-0` / `enemy-2` → 领跑的指标列表。
     */
    private fun computeLeaders(
        entries: List<Pair<String, Map<MetricKey, Int?>>>,
    ): Map<String, List<MetricKey>> {
        val best = HashMap<MetricKey, Int>(LEADER_METRICS.size)
        for (key in LEADER_METRICS) best[key] = 0

        for ((_, values) in entries) {
            for (key in LEADER_METRICS) {
                val value = values[key] ?: continue
                if (value > (best[key] ?: 0)) best[key] = value
            }
        }

        val out = HashMap<String, List<MetricKey>>(entries.size * 2)
        for ((entryKey, values) in entries) {
            out[entryKey] = LEADER_METRICS.filter { key ->
                val value = values[key]
                value != null && value > 0 && value == best[key]
            }
        }
        return out
    }

    /**
     * 评估一方 3 人。
     *
     * 双方共用这一份实现：敌方只是把 `result` / `score` 取反，
     * 其余（场均归一化、占比、画像权重、评级映射）完全一致。
     */
    private fun evaluateSide(
        index: MetaIndex,
        record: MatchRecord,
        side: DraftSide,
        picks: List<Int>,
        stats: List<PlayerStat>,
        sideResult: MatchResult,
        sideScore: MatchScore,
        leaders: Map<String, List<MetricKey>>,
        objectiveKind: ObjectiveKind?,
    ): List<PlayerReview> {
        val rows = picks.mapIndexed { i, id -> stats.getOrNull(i) ?: PlayerStat.empty(id) }

        val totalKills = rows.sumOf { it.kills ?: 0 }
        val totalDamage = rows.sumOf { it.damage ?: 0 }
        val totalObjective = rows.sumOf { it.objectiveValue ?: 0 }
        val sharesAvailable = rows.size == 3 &&
            rows.all { it.kills != null && it.damage != null } &&
            totalKills > 0 &&
            totalDamage > 0

        val prefix = if (side == DraftSide.ALLY) "ally" else "enemy"

        return picks.mapIndexed { i, id ->
            val stat = rows[i]
            val kills = stat.kills
            val damage = stat.damage
            val shares = if (sharesAvailable && kills != null && damage != null) {
                TeamShares(
                    damage = damage.toDouble() / totalDamage,
                    kills = kills.toDouble() / totalKills,
                )
            } else {
                null
            }
            val objectiveShare = stat.objectiveValue?.let { value ->
                if (totalObjective > 0) value.toDouble() / totalObjective else null
            }

            evaluatePlayer(
                PlayerEvalInput(
                    brawlerId = id,
                    side = side,
                    archetype = archetypeOf(index, id),
                    isSelf = side == DraftSide.ALLY && stat.isSelf,
                    isStarPlayer = stat.isStarPlayer,
                    stat = stat,
                    objectiveKind = objectiveKind,
                    leaders = leaders["$prefix-$i"] ?: emptyList(),
                    shares = shares,
                    objectiveShare = objectiveShare,
                    result = sideResult,
                    score = sideScore,
                    mode = record.mode,
                ),
            )
        }
    }

    /** 团队均分：只统计有评级的人；全员未录入返回 null。 */
    private fun averageOf(reviews: List<PlayerReview>): Int? {
        val rated = reviews.mapNotNull { it.score }
        if (rated.isEmpty()) return null
        return (rated.sum().toDouble() / rated.size).roundToInt()
    }

    /**
     * 复盘一局（我方 + 敌方 6 人）。
     *
     * 只有完赛对局参与评级；待补录直接返回 `eligible = false`（界面对它只开编辑抽屉）。
     * 队内占比要求「本方 3 人击杀与伤害都录入且总量 > 0」，两边各自独立判断。
     *
     * 敌方视角完全镜像：我方 win → 敌方 loss，2:0 → 0:2。
     * 旧记录没有敌方战绩时，敌方 3 人按「未录入」处理，不影响我方评级。
     */
    fun reviewMatch(index: MetaIndex, record: MatchRecord): MatchReview {
        val objectiveKind = ObjectiveKind.of(record.mode)
        val score = record.score
        val eligible = (record.result == MatchResult.Win || record.result == MatchResult.Loss) &&
            score != null

        // eligible 已经蕴含 score != null，这里不再重复判空
        if (!eligible) {
            return MatchReview(
                recordId = record.id,
                eligible = false,
                result = null,
                score = record.score,
                allyAvgScore = null,
                enemyAvgScore = null,
                allyReviews = emptyList(),
                enemyReviews = emptyList(),
                objectiveKind = objectiveKind,
            )
        }

        val allyStats = record.statsOf(ally = true)
        val enemyStats = record.statsOf(ally = false)

        // 全场最高项要先算：加分与高光都依赖它，而它只跟原始数值有关
        val entries = buildList {
            record.allyPicks.forEachIndexed { i, _ ->
                add("ally-$i" to metricsOfStat(allyStats.getOrNull(i)))
            }
            record.enemyPicks.forEachIndexed { i, _ ->
                add("enemy-$i" to metricsOfStat(enemyStats.getOrNull(i)))
            }
        }
        val leaders = computeLeaders(entries)

        val allyReviews = evaluateSide(
            index = index,
            record = record,
            side = DraftSide.ALLY,
            picks = record.allyPicks,
            stats = allyStats,
            sideResult = record.result,
            sideScore = score,
            leaders = leaders,
            objectiveKind = objectiveKind,
        )

        val enemyReviews = evaluateSide(
            index = index,
            record = record,
            side = DraftSide.ENEMY,
            picks = record.enemyPicks,
            stats = enemyStats,
            sideResult = flipResult(record.result),
            sideScore = score.flipped,
            leaders = leaders,
            objectiveKind = objectiveKind,
        )

        return MatchReview(
            recordId = record.id,
            eligible = true,
            result = record.result,
            score = score,
            allyAvgScore = averageOf(allyReviews),
            enemyAvgScore = averageOf(enemyReviews),
            allyReviews = allyReviews,
            enemyReviews = enemyReviews,
            objectiveKind = objectiveKind,
        )
    }
}
