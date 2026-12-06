package com.brawldraft.assistant.data.engine

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.brawldraft.assistant.R
import com.brawldraft.assistant.data.model.BrawlerClass
import com.brawldraft.assistant.data.model.MapBrawlerStat
import com.brawldraft.assistant.data.model.PickOrder
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * 选人顺位：先手（1-2 选）/ 中位（3-4 选）/ 后手（5-6 选）。
 */
enum class PickPosition {
    FIRST,
    MIDDLE,
    LAST,
}

/** 算分视角：录入我方时对手是敌方，反之亦然。 */
enum class DraftPerspective {
    ALLY,
    ENEMY,
}

/** 一个候选来自哪个阶段。 */
enum class DraftPhase {
    BAN,
    PICK,
    ENEMY_PICK,
}

/** 色条档位：绿（优势）/ 红（劣势）/ 黄（均势，有五五开数据）/ 空白（无数据）。 */
enum class CounterLight {
    GOOD,
    BAD,
    EVEN,
    NONE,
}

/** 明细 / 标签的语义方向。 */
enum class Tone {
    GOOD,
    BAD,
    NEUTRAL,
}

/**
 * 一次 BP 的算分上下文（由 [DraftState] 投影而来，不可变）。
 */
@Immutable
data class DraftContext(
    val mapName: String,
    val mode: String,
    val allyIds: List<Int> = emptyList(),
    val enemyIds: List<Int> = emptyList(),
    val bans: List<Int?> = List(BAN_SLOTS) { null },
    val position: PickPosition = PickPosition.MIDDLE,
    val phase: DraftPhase = DraftPhase.PICK,
    /** Ban 阶段当前激活槽位归属方；Pick 阶段为 null */
    val banSide: DraftSide? = null,
)

/** 把对局状态投影成算分上下文。 */
fun DraftState.toContext(): DraftContext = DraftContext(
    mapName = mapName,
    mode = mode,
    allyIds = ally,
    enemyIds = enemy,
    bans = bans,
    position = currentPosition(this),
    phase = when (active.kind) {
        ActiveKind.BAN -> DraftPhase.BAN
        ActiveKind.ALLY -> DraftPhase.PICK
        ActiveKind.ENEMY -> DraftPhase.ENEMY_PICK
    },
    banSide = if (active.kind == ActiveKind.BAN) banSideOfIndex(active.index) else null,
)

/**
 * 一条加减分明细。
 *
 * [textRes] 与 [args] 交给界面用 `stringResource` 组装——引擎本身不认识任何语言，
 * 也不持有 `Context`，纯函数性质与单测结果不受界面语言影响。
 */
@Immutable
data class ScoreReason(
    val tone: Tone,
    @param:StringRes val textRes: Int,
    val args: List<Any> = emptyList(),
    /** 该项对总分的实际加减分（用于明细面板右侧数字） */
    val delta: Double? = null,
)

/**
 * 一张卡片的加减分拆解：每一项都给出「分值 × 权重 → 贡献」，拒绝黑盒。
 */
@Immutable
data class ScoreBreakdown(
    val base: Double,
    val baseWeight: Double,
    val baseContribution: Double,
    val counter: Double,
    val counterWeight: Double,
    val counterContribution: Double,
    val winRate: Double? = null,
    val winRateWeight: Double? = null,
    val winRateContribution: Double? = null,
    val comp: Double,
    val compWeight: Double,
    val compContribution: Double,
    val orderAdjust: Double,
    val total: Double,
    val reasons: List<ScoreReason>,
)

/** 一条对位明细（算分、色条、弹窗共用）。 */
@Immutable
data class CounterDetail(
    val opponentId: Int,
    val opponentName: String,
    /** 后端原始 delta（百分点），不做任何收缩或抹零。 */
    val delta: Double,
    /** v5 的 `n_eff`，后端已完成分层平滑折算。 */
    val samples: Double,
    /** 数据来源：地图 / 模式 / 全局；三层都没命中时为 null。 */
    val source: MatchupSource?,
    /** 是否存在可用对位记录（false 只代表「三层查表都没有这一对」）。 */
    val hasSample: Boolean,
    /** 本图预期胜率（0~1），任一方缺基准胜率时为 null，仅用于展示。 */
    val predictedWinRate: Double?,
)

/** 一组对手的对位汇总。 */
@Immutable
data class CounterSummary(
    val avgDelta: Double,
    val trustedCount: Int,
    val details: List<CounterDetail>,
)

/** 标签方向：克制 / 怕 / 威胁我方 / 怕我方。 */
enum class TagKind {
    COUNTER,
    FEAR,
    THREAT,
    THREAT_FEAR,
}

/** 卡片上的短标签。只带结构化数据，文案由界面按当前语言组装。 */
@Immutable
data class DraftTag(
    val kind: TagKind,
    val opponentId: Int,
    val delta: Double,
)

/**
 * 一个候选英雄的完整评估结果（Ban / Pick / 敌方预判共用）。
 */
@Immutable
data class Candidate(
    val id: Int,
    /** 英文原名；译名由界面按当前语言解析 */
    val name: String,
    /** 排序用总分 0-100（Ban 分或 Pick 动态分） */
    val score: Double,
    /** 本图静态基础分 0-100（与底部槽位同口径） */
    val mapScore: Double,
    val baseWinRate: Double,
    val useRate: Double,
    val pickOrder: PickOrder,
    val brawlerClass: BrawlerClass,
    val tags: List<DraftTag>,
    val counterDetails: List<CounterDetail>,
    val breakdown: ScoreBreakdown,
    val phase: DraftPhase,
    val position: PickPosition,
    /** 该图是否有真实统计样本；false 时分数按中性占位计算 */
    val hasData: Boolean,
)

/**
 * 推荐榜的克制分：对每个**有样本**的对手按灯色累加，绿 `2` / 黄 `1` / 红 `0`。
 *
 * 三人阵容满分 6 分，因此「绿绿黄」(5) > 「绿绿红」(4)，符合「先看谁绿得多、
 * 再看谁不红」的直觉。没有样本的对手不计入（既不奖励也不惩罚）。
 *
 * 判色与 3×3 网格**同一套规则**（残差与 ±[DraftScoring.MATCHUP_DEAD_ZONE_PP] 比较），
 * 否则会出现「灯是绿的、排序按克制分却算黄」的口径分裂。
 *
 * 只在后手位（5-6 号）作为排序主键；前四手用综合分，克制分只影响灯色。
 */
internal fun Candidate.counterScore(): Int {
    var total = 0
    for (detail in counterDetails) {
        // 和灯同一道门槛：有效样本不足 1000 的对位在格子里是灰的，
        // 排序里也不能拿它计分，否则「灰格英雄」会靠薄样本爬到榜首。
        if (!detail.isReliable()) continue
        total += when (DraftScoring.lightOfResidual(detail.delta, detail.samples)) {
            CounterLight.GOOD -> 2
            CounterLight.EVEN -> 1
            else -> 0
        }
    }
    return total
}

/** 该条对位是否达到可信门槛（与灯、分组共用 `MATCHUP_MIN_N_EFF`）。 */
internal fun CounterDetail.isReliable(): Boolean =
    hasSample && samples >= DraftScoring.MATCHUP_MIN_N_EFF

/** 是否至少有一条可靠对位；全灰的候选据此沉底。 */
internal fun Candidate.hasAnyCounterSample(): Boolean = counterDetails.any { it.isReliable() }

/**
 * 是否对**全部三个**已亮对手都占优。
 *
 * 只在对位样本齐全（三条都有数据）时才判定——否则「一条绿」也会被当成全绿，
 * 单人对局下会把推荐榜压成一个。
 */
internal fun Candidate.isAllGreenAgainstRevealed(): Boolean {
    val sampled = counterDetails.filter { it.isReliable() }
    if (sampled.size < 3) return false
    return sampled.all {
        DraftScoring.lightOfResidual(it.delta, it.samples) == CounterLight.GOOD
    }
}

/** 弹窗里的一行对位。 */
@Immutable
data class MatchupRow(
    val opponentId: Int,
    val opponentName: String,
    /** 对手在该图的地图评分；该图无数据为 null */
    val opponentScore: Double?,
    /** 对手在该图的顺位；该图无数据为 null */
    val opponentPickOrder: PickOrder?,
    /** 百分点，+ 表示该英雄占优（去偏残差） */
    val delta: Double,
    val samples: Double,
)

/** 某英雄在当前地图的完整对位表，按 delta 拆成「劣势 / 优势」两组。 */
@Immutable
data class MatchupBreakdown(
    val source: MatchupSource?,
    /** 判红：残差够大且证据够强 */
    val weak: List<MatchupRow>,
    /** 判黄：幅度不到 ±1.45pp，或样本不够下结论 */
    val even: List<MatchupRow>,
    /** 判绿 */
    val strong: List<MatchupRow>,
)

/** 3×3 对位格的一格：颜色 + 原始数值（供悬浮提示与核对表使用）。 */
@Immutable
data class MatchupCellView(
    val light: CounterLight,
    /** 百分点，+ 表示 idA 占优；无数据为 null */
    val deltaPp: Double?,
    /** 有效样本量；无数据为 null */
    val nEff: Double?,
    val source: MatchupSource?,
)

/** 槽位展示用的静态基础分。 */
@Immutable
data class SlotBase(
    val score: Double,
    val pickOrder: PickOrder,
    val hasData: Boolean,
)

/**
 * BP 算分引擎 —— 全部纯函数，无 IO、无随机、无副作用，本地毫秒级完成。
 *
 * 逐项对齐旧工程 `src/utils/draftEngine.ts`：
 * - **Ban 分**：出场率 50% / 地图强度 35% / 先手优先级 15%；
 * - **Pick 分**：对位克制 40%（按敌方亮牌数缩放，中后手放大）/ 本图胜率 25% /
 *   地图强度 25% / 阵容结构 10%，最后叠加顺位修正；
 * - **敌方录入**：地图强度 70% + 出场率 30%，只求快速定位。
 *
 * Ban 与 Pick 是两套独立权重：Ban 的目的拦住对面「会选」的英雄（出场率主导），
 * Pick 的目的选出「能赢」的英雄（克制 + 胜率主导）。
 */
object DraftScoring {

    /** 本图基准胜率的钳制区间，与后端 analyzer.rs 的 BASE_RATE_FLOOR/CEIL 一致。 */
    const val BASE_RATE_MIN = 0.05
    const val BASE_RATE_MAX = 0.95

    /** Ban 三项权重。 */
    const val W_BAN_USE = 0.5
    const val W_BAN_SCORE = 0.35
    const val W_BAN_FIRST = 0.15

    /** Pick 四项权重。 */
    const val W_PICK_COUNTER = 0.4
    const val W_PICK_WIN_RATE = 0.25
    const val W_PICK_SCORE = 0.25
    const val W_PICK_COMP = 0.1

    /** 敌方槽位录入：只求快速定位。 */
    const val W_ENEMY_SCORE = 0.7
    const val W_ENEMY_USE = 0.3

    /** 克制分刻度：对位 delta 达到 ±15 个百分点即视为满格。 */
    const val COUNTER_FULL_SCALE = 15.0

    /** 胜率置信度：15 场以下纯噪音，80 场以上完全采信，中间线性收缩。 */
    const val WR_MIN_SAMPLE = 15.0
    const val WR_FULL_SAMPLE = 80.0

    /** 算分口径的克制阈值（百分点），判双绿/三绿协同用。 */
    const val TAG_THRESHOLD = 5.0

    /** 文案口径的克制标签阈值（百分点）。 */
    const val TAG_LABEL_PP = 4.0

    /** 色条口径的绿/红分界：|delta| < 1.5 是「有数据但接近五五开」。 */
    const val MATCHUP_LIGHT_PP = 1.5

    /**
     * 可信度门槛：`n_eff < 1000` 一律判灰，**不进任何推荐或对位分组**。
     *
     * 取 1000 而不是 107：107 只保证标准误不超过 4.8pp，方向上依然可能是噪音
     * （DOUG 对 CHUCK 有效样本 168、残差 +6.7pp 却能排到榜首，就是例子）。
     * 1000 时标准误 1.58pp，配 ±1.45pp 的均势带才谈得上「判得出方向」。
     *
     * 代价是灰格变多：实战网格（两端出场率 ≥5%）里 41% 会变灰，
     * 全库对位里 94% 会变灰——但那批本来就是「出场率极低、不该推荐」的英雄。
     */
    const val MATCHUP_MIN_N_EFF = 1000.0

    /**
     * 色条分界：**去偏残差**（百分点）。
     *
     * 与同类工具逐格标定得出：残差 ≤ −1.5 判红、≥ +1.35 判绿，中间为均势带 ±1.45。
     * 标定依据（同图同英雄对，对方长按可读到的数值）：
     * SIRIUS −4.02 / HANK −3.85 / JACKY −2.76 / GRIFF −2.15，我方对应残差
     * −3.26 / −2.46 / −1.62 / −2.24，逐条吻合；而按赢面口径这些格会差 3 倍以上。
     *
     * 全库实测（`n_eff ≥ 107`）：绿 31% / 黄 41% / 红 28%（±1.45 时）。
     *
     * 幅度只是第一道闸，第二道是 [MATCHUP_LIGHT_Z] 的证据倍数——没有那道闸，
     * 薄样本会大量刷出假绿。
     */
    const val MATCHUP_DEAD_ZONE_PP = 1.45

    /**
     * 判色所需的证据倍数：`|delta| ≥ Z × SE` 才算「说得出方向」。
     *
     * 这条挡掉的是薄样本刷出来的假绿。Ring of Fire 对 CHUCK 的 26 个绿里，
     * 18 个不到 2σ（KIT 0.4σ、DYNAMIKE 0.4σ、JACKY 0.3σ、MAISIE 0.3σ……）。
     *
     * 取 1.0 而不是 1.96，是因为标准误用的是 `sqrt(0.25/n)`（单场方差的上界），
     * 本身就偏保守：1.96 会把实战网格里 79% 的格子判黄，等于回到「满屏黄」；
     * 1.0 只增加约 7pp 黄灯，却能把 0.3σ～0.7σ 那批噪音全部挡在外面。
     *
     * 实测（两端出场率 ≥ 5% 的 12,303 条）：绿 20% / 黄 59% / 红 21%。
     */
    const val MATCHUP_LIGHT_Z = 1.0

    /**
     * 后手位推荐里「三个对手全绿」的候选最多保留几个。
     *
     * 全绿候选按克制分必然占据前排，但玩家只需要一个「三面通吃」的答案；
     * 剩下的位置应留给有取舍信息的选择（两绿一红、红黄绿等）。
     */
    const val MAX_ALL_GREEN_PICKS = 1

    private val COUNTER_POSITION_MULT = mapOf(
        PickPosition.FIRST to 1.0,
        PickPosition.MIDDLE to 1.2,
        PickPosition.LAST to 1.55,
    )

    private val COUNTER_SYNERGY = mapOf(2 to 1.15, 3 to 1.35)

    /**
     * 该图没有此英雄数据时的中性占位。
     *
     * 新英雄或冷门图会命中——仍然要能被选中录入，所以给中性值而不是剔除。
     */
    private fun neutralStat(id: Int, name: String): MapBrawlerStat = MapBrawlerStat(
        id = id,
        name = name,
        games = 0,
        wins = 0,
        winRate = 0.5,
        smoothedWinRate = 0.5,
        useRate = 0.0,
        score = 50.0,
        pickOrder = PickOrder.MIDDLE,
        matchups = emptyList(),
    )

    /** 取地图统计；该图没有该英雄时返回中性占位并标记 hasData=false。 */
    private fun statFor(
        index: MetaIndex,
        mapName: String,
        id: Int,
        name: String,
    ): Pair<MapBrawlerStat, Boolean> {
        val found = index.mapStat(mapName, id)
        return if (found != null) found to true else neutralStat(id, name) to false
    }

    /* ------------------------------------------------------------------ *
     * 胜率口径
     * ------------------------------------------------------------------ */

    /** 把胜率字段归一化成概率并钳制到 `[0.05, 0.95]`。 */
    fun toProbability(value: Double?): Double {
        if (value == null || value.isNaN() || value.isInfinite()) return 0.5
        val p = if (value > 1) value / 100 else value
        return p.coerceIn(BASE_RATE_MIN, BASE_RATE_MAX)
    }

    /** 英雄在某张图的基准胜率：`smoothed_wr`（解析时已回落到 `win_rate`）。 */
    fun baseRateOf(stat: MapBrawlerStat?): Double {
        if (stat == null) return 0.5
        return toProbability(stat.smoothedWinRate)
    }

    /** Log5 预期对位胜率：`E = pA(1-pB) / (pA(1-pB) + (1-pA)pB)`。 */
    fun log5(pA: Double, pB: Double): Double {
        val a = pA.coerceIn(BASE_RATE_MIN, BASE_RATE_MAX)
        val b = pB.coerceIn(BASE_RATE_MIN, BASE_RATE_MAX)
        val num = a * (1 - b)
        val den = num + (1 - a) * b
        return if (den <= Double.MIN_VALUE) 0.5 else num / den
    }

    /** 本图预期胜率 = Log5 基准 + 残差（delta 单位是百分点，必须先 /100）。 */
    fun predictedWinRate(pA: Double, pB: Double, deltaPp: Double): Double {
        val delta = if (deltaPp.isNaN()) 0.0 else deltaPp / 100.0
        return (log5(pA, pB) + delta).coerceIn(0.0, 1.0)
    }

    /* ------------------------------------------------------------------ *
     * 色条
     * ------------------------------------------------------------------ */

    /** 纯数值版色条判定：null → 空白；否则按 `|delta|` 与 1.5pp 的关系三态划分。 */
    fun lightOfDelta(delta: Double?): CounterLight = when {
        delta == null || delta.isNaN() -> CounterLight.NONE
        delta >= MATCHUP_LIGHT_PP -> CounterLight.GOOD
        delta <= -MATCHUP_LIGHT_PP -> CounterLight.BAD
        else -> CounterLight.EVEN
    }

    /**
     * 色条：按**去偏残差**判色，并要求幅度与显著性同时达标。
     *
     * * 残差 ≥ +1.45pp 且 ≥ [MATCHUP_LIGHT_Z]×SE → 绿
     * * 残差 ≤ −1.45pp 且 ≥ [MATCHUP_LIGHT_Z]×SE → 红
     * * 其余 → 黄（含「幅度不够」和「样本太薄说不清」两种）
     *
     * 残差已扣掉双方基础强度，所以「强英雄对谁都绿」不会发生：
     * CHUCK 本图 62% 胜率，但对 SIRIUS / HANK / JACKY / GRIFF 仍是负残差，
     * 这四格显示红——玩家需要知道「谁治得了他」。
     *
     * 传 `nEff = null` 时跳过显著性检查（只有纯数值展示场景才这么做）。
     */
    fun lightOfResidual(deltaPp: Double?, nEff: Double? = null): CounterLight {
        if (deltaPp == null || deltaPp.isNaN()) return CounterLight.NONE
        val magnitude = abs(deltaPp)
        if (magnitude < MATCHUP_DEAD_ZONE_PP) return CounterLight.EVEN
        if (nEff != null) {
            val se = standardErrorPp(nEff)
            if (magnitude < MATCHUP_LIGHT_Z * se) return CounterLight.EVEN
        }
        return if (deltaPp > 0) CounterLight.GOOD else CounterLight.BAD
    }

    /**
     * 对位残差的标准误（百分点）。
     *
     * 用 `sqrt(p(1-p)/n)` 的上界 `sqrt(0.25/n)` 近似：后端没有导出每条边的后验方差，
     * 这是目前能拿到的最稳估计。详情页展示证据强度时用它，**不参与色条判定**。
     */
    fun standardErrorPp(nEff: Double?): Double {
        if (nEff == null || nEff <= 0.0 || nEff.isNaN()) return Double.POSITIVE_INFINITY
        return sqrt(0.25 / nEff) * 100.0
    }

    /** 把一条对位明细映射成色条；只看 delta 一个变量，换边必然互为镜像。 */
    fun counterLight(detail: CounterDetail?): CounterLight {
        if (detail == null || !detail.hasSample) return CounterLight.NONE
        return lightOfDelta(detail.delta)
    }

    /* ------------------------------------------------------------------ *
     * 对位
     * ------------------------------------------------------------------ */

    /**
     * 计算候选英雄对一组对手的平均对位 delta 与明细。
     *
     * 数据源是 v5 无序查表（地图 → 模式 → 全局）；后端已按 `eff_n` 过滤并做分层平滑，
     * 这里**不再**做样本收缩，只有三层都查不到才按缺失处理、不计入均值。
     */
    fun counterDetail(
        index: MetaIndex,
        mapName: String,
        mode: String,
        candidateId: Int,
        opponentIds: List<Int>,
    ): CounterSummary {
        val candidateStat = index.mapStat(mapName, candidateId)
        val pA = candidateStat?.let { baseRateOf(it) }

        val details = ArrayList<CounterDetail>(opponentIds.size)
        var sum = 0.0
        var trusted = 0

        for (opponentId in opponentIds) {
            val opponentName = index.brawlerById[opponentId]?.name ?: opponentId.toString()
            val hit = index.matrix.lookup(mapName, mode, candidateId, opponentId)

            if (hit == null) {
                details += CounterDetail(
                    opponentId = opponentId,
                    opponentName = opponentName,
                    delta = 0.0,
                    samples = 0.0,
                    source = null,
                    hasSample = false,
                    predictedWinRate = null,
                )
                continue
            }

            val opponentStat = index.mapStat(mapName, opponentId)
            val predicted = if (pA != null && opponentStat != null) {
                predictedWinRate(pA, baseRateOf(opponentStat), hit.deltaPp)
            } else {
                null
            }

            details += CounterDetail(
                opponentId = opponentId,
                opponentName = opponentName,
                delta = hit.deltaPp,
                samples = hit.nEff,
                source = hit.source,
                hasSample = true,
                predictedWinRate = predicted,
            )
            // 与灯同门槛：薄样本不进均值，否则综合分会被噪音抬高
            if (hit.nEff >= MATCHUP_MIN_N_EFF) {
                sum += hit.deltaPp
                trusted += 1
            }
        }

        return CounterSummary(
            avgDelta = if (trusted == 0) 0.0 else sum / trusted,
            trustedCount = trusted,
            details = details,
        )
    }

    /**
     * 3×3 对位格的唯一取数入口：直接吃 `lookupMatchup`，不经过任何列表兜底。
     *
     * 灯色按**去偏残差**判定：
     *
     * * 灰 `NONE`：`n_eff < 1000`——样本太薄，连方向都判不出来；
     * * 绿 `GOOD`：残差 ≥ +1.45pp **且** ≥ [MATCHUP_LIGHT_Z]×SE；
     * * 红 `BAD`：残差 ≤ −1.45pp **且** ≥ [MATCHUP_LIGHT_Z]×SE；
     * * 黄 `EVEN`：残差在均势带内。
     *
     * 主界面与详情页共用这一个判定；详情页展示的也是同一个残差，排序同样按它。
     *
     * 对称性由 `lookup` 保证：`matchupCell(A,B).deltaPp == -matchupCell(B,A).deltaPp`，
     * 因此两格颜色必然互为镜像——一张绿，另一张必红。
     */
    fun matchupCell(
        index: MetaIndex,
        mapName: String,
        mode: String,
        idA: Int,
        idB: Int,
    ): MatchupCellView {
        val hit = index.matrix.lookup(mapName, mode, idA, idB)
            ?: return MatchupCellView(CounterLight.NONE, null, null, null)

        // 证据闸门：只看有效样本量。
        // 闸门只看有效样本量，不按出场率：低出场英雄只要对局够多、方向稳定，
        // 仍可能出现在格里（珠珠 / Open Business 出场 0.92%、3506 场、胜率 58.3%）。
        // 但门槛抬到 1000 之后，实战网格里 41% 的格子会是灰的。
        if (hit.nEff < MATCHUP_MIN_N_EFF) {
            return MatchupCellView(CounterLight.NONE, hit.deltaPp, hit.nEff, hit.source)
        }

        return MatchupCellView(
            light = lightOfResidual(hit.deltaPp, hit.nEff),
            deltaPp = hit.deltaPp,
            nEff = hit.nEff,
            source = hit.source,
        )
    }

    /**
     * 某英雄在当前地图的完整对位表，按 delta 拆成「劣势 / 优势」两组。
     *
     * 旧工程读的是 `brawlers[].matchups` 的 Top-K 边，且需要把「别人指向自己」的边
     * 取负合并；这里直接对 v5 对称查表逐对取数——同一份数据、覆盖更全，也不需要
     * 在解析阶段额外展开近一半的 JSON 节点（`includeMatchupEdges` 保持关闭）。
     */
    fun brawlerMatchups(
        index: MetaIndex,
        mapName: String,
        mode: String,
        brawlerId: Int,
    ): MatchupBreakdown {
        val mapStats = index.mapStatTable[mapName]
        val opponentIds: Collection<Int> = when {
            !mapStats.isNullOrEmpty() -> mapStats.keys
            else -> index.modeByName[mode]?.brawlers?.map { it.id }.orEmpty()
        }
        if (opponentIds.isEmpty()) {
            return MatchupBreakdown(null, emptyList(), emptyList(), emptyList())
        }

        val rows = ArrayList<MatchupRow>(opponentIds.size)
        var source: MatchupSource? = null

        for (opponentId in opponentIds) {
            if (opponentId == brawlerId) continue
            val hit = index.matrix.lookup(mapName, mode, brawlerId, opponentId) ?: continue
            // 灰格不进分组：有效样本不足 1000 的对位连方向都判不出来，
            // 放进「劣势/优势」只会把低出场英雄混进推荐名单。
            if (hit.nEff < MATCHUP_MIN_N_EFF) continue
            val oppStat = mapStats?.get(opponentId)
            val current = source
            if (current == null || (current == MatchupSource.GLOBAL && hit.source != MatchupSource.GLOBAL)) {
                source = hit.source
            }
            rows += MatchupRow(
                opponentId = opponentId,
                opponentName = index.brawlerById[opponentId]?.name ?: opponentId.toString(),
                opponentScore = oppStat?.score,
                opponentPickOrder = oppStat?.pickOrder,
                delta = hit.deltaPp,
                samples = hit.nEff,
            )
        }

        // 与色条同一口径：按**灯色**分组，而不是按残差符号。
        // 按符号分组会把「样本太薄、判不出方向」的那批也算进劣势/优势，
        // 页签上的数字就会被读成「有 39 个人克制他」——那是行数，不是红格数。
        val weak = ArrayList<MatchupRow>()
        val even = ArrayList<MatchupRow>()
        val strong = ArrayList<MatchupRow>()
        for (row in rows) {
            when (lightOfResidual(row.delta, row.samples)) {
                CounterLight.BAD -> weak += row
                CounterLight.GOOD -> strong += row
                else -> even += row
            }
        }
        weak.sortBy { it.delta }
        strong.sortByDescending { it.delta }
        even.sortByDescending { abs(it.delta) }

        return MatchupBreakdown(source = source, weak = weak, even = even, strong = strong)
    }

    /* ------------------------------------------------------------------ *
     * 阵容结构
     * ------------------------------------------------------------------ */

    private @Immutable
data class CompProfile(
        val tanks: Int,
        val damage: Int,
        val melee: Int,
        val assassins: Int,
        val throwers: Int,
        val controls: Int,
        val supports: Int,
    )

    private fun compProfileOf(index: MetaIndex, ids: List<Int>): CompProfile {
        var tanks = 0
        var damage = 0
        var melee = 0
        var assassins = 0
        var throwers = 0
        var controls = 0
        var supports = 0

        for (id in ids) {
            when (index.brawlerClass(id)) {
                BrawlerClass.TANK -> {
                    tanks += 1
                    melee += 1
                }

                BrawlerClass.DAMAGE, BrawlerClass.MARKSMAN -> damage += 1
                BrawlerClass.ASSASSIN -> {
                    assassins += 1
                    melee += 1
                }

                BrawlerClass.ARTILLERY -> throwers += 1
                BrawlerClass.CONTROL -> controls += 1
                BrawlerClass.SUPPORT -> supports += 1
            }
        }

        return CompProfile(tanks, damage, melee, assassins, throwers, controls, supports)
    }

    /** 阵容结构分：基准 50，命中补位需求加分，重复冗余扣分。 */
    fun compScoreFor(index: MetaIndex, context: DraftContext, candidateId: Int): Double {
        val mine = compProfileOf(index, context.allyIds)
        val theirs = compProfileOf(index, context.enemyIds)
        val brawlerClass = index.brawlerClass(candidateId)

        val isTank = brawlerClass == BrawlerClass.TANK
        val isDamage = brawlerClass == BrawlerClass.DAMAGE || brawlerClass == BrawlerClass.MARKSMAN
        val isControl = brawlerClass == BrawlerClass.CONTROL
        val isAssassin = brawlerClass == BrawlerClass.ASSASSIN
        val isSupport = brawlerClass == BrawlerClass.SUPPORT

        var score = 50.0

        // 1) 双脆皮无前排 → 补坦克
        if (mine.damage >= 2 && mine.tanks == 0 && isTank) score += 30

        // 2) 双近战短手 → 补中远程控场/输出
        if (mine.melee >= 2 && (isControl || isDamage)) score += 22

        // 3) 敌方有投手且我方无刺客 → 补刺客切后排
        if (theirs.throwers > 0 && mine.assassins == 0 && isAssassin) score += 25

        // 4) 阵容同质化冗余
        val sameRoleCount =
            (if (isTank) mine.tanks else 0) +
                (if (isDamage) mine.damage else 0) +
                (if (isAssassin) mine.assassins else 0) +
                (if (isControl) mine.controls else 0) +
                (if (isSupport) mine.supports else 0)
        if (context.allyIds.size >= 2 && sameRoleCount >= 3) score -= 14

        // 5) 缺输出时的补位
        if (context.allyIds.size >= 2 && mine.damage == 0 && isDamage) score += 16

        return score.coerceIn(0.0, 100.0)
    }

    /* ------------------------------------------------------------------ *
     * 顺位
     * ------------------------------------------------------------------ */

    /** 顺位加权：先手位吃 FIRST，后手位吃 LAST。 */
    fun orderAdjust(position: PickPosition, pickOrder: PickOrder): Double = when (position) {
        PickPosition.FIRST -> when (pickOrder) {
            PickOrder.FIRST -> 7.0
            PickOrder.LAST -> -5.0
            PickOrder.MIDDLE -> 0.0
        }

        PickPosition.LAST -> when (pickOrder) {
            PickOrder.LAST -> 6.0
            PickOrder.FIRST -> -2.0
            PickOrder.MIDDLE -> 0.0
        }

        PickPosition.MIDDLE -> 0.0
    }

    private fun orderReasons(position: PickPosition, pickOrder: PickOrder): List<ScoreReason> =
        when (position) {
            PickPosition.FIRST -> when (pickOrder) {
                PickOrder.FIRST -> listOf(
                    ScoreReason(Tone.GOOD, R.string.reason_order_first_first, delta = 7.0),
                )

                PickOrder.LAST -> listOf(
                    ScoreReason(Tone.BAD, R.string.reason_order_first_last, delta = -5.0),
                )

                PickOrder.MIDDLE -> emptyList()
            }

            PickPosition.LAST -> when (pickOrder) {
                PickOrder.LAST -> listOf(
                    ScoreReason(Tone.GOOD, R.string.reason_order_last_last, delta = 6.0),
                )

                PickOrder.FIRST -> listOf(
                    ScoreReason(Tone.NEUTRAL, R.string.reason_order_last_first, delta = -2.0),
                )

                PickOrder.MIDDLE -> emptyList()
            }

            PickPosition.MIDDLE -> emptyList()
        }

    /* ------------------------------------------------------------------ *
     * 标签
     * ------------------------------------------------------------------ */

    private fun signedPp(value: Double): String =
        (if (value > 0) "+" else "") + String.format(Locale.US, "%.1f", value)

    /** 从对位明细里挑出最显著的克制 / 被克制关系生成短标签。 */
    private fun counterTags(details: List<CounterDetail>): List<DraftTag> {
        val scored = details.filter { it.isReliable() }
            .sortedByDescending { kotlin.math.abs(it.delta) }
        val tags = ArrayList<DraftTag>(2)
        for (detail in scored) {
            if (tags.size >= 2) break
            when {
                detail.delta >= TAG_LABEL_PP ->
                    tags += DraftTag(TagKind.COUNTER, detail.opponentId, detail.delta)

                detail.delta <= -TAG_LABEL_PP ->
                    tags += DraftTag(TagKind.FEAR, detail.opponentId, detail.delta)
            }
        }
        return tags
    }

    /** 敌方视角：标签表达的是「这个英雄会威胁我方谁」。 */
    private fun enemyThreatTags(details: List<CounterDetail>): List<DraftTag> {
        val scored = details.filter { it.isReliable() }
            .sortedByDescending { kotlin.math.abs(it.delta) }
        val tags = ArrayList<DraftTag>(2)
        for (detail in scored) {
            if (tags.size >= 2) break
            when {
                detail.delta >= TAG_LABEL_PP ->
                    tags += DraftTag(TagKind.THREAT, detail.opponentId, detail.delta)

                detail.delta <= -TAG_LABEL_PP ->
                    tags += DraftTag(TagKind.THREAT_FEAR, detail.opponentId, detail.delta)
            }
        }
        return tags
    }

    /* ------------------------------------------------------------------ *
     * Ban 推荐
     * ------------------------------------------------------------------ */

    /** 归一化 use_rate 到 0-100（以该图最高出场率为 100）。 */
    private fun maxUseRate(index: MetaIndex, mapName: String): Double {
        val statMap = index.mapStatTable[mapName] ?: return 1.0
        var max = 0.0
        for (stat in statMap.values) if (stat.useRate > max) max = stat.useRate
        return if (max > 0) max else 1.0
    }

    /**
     * Ban 分：出场率 50% + 地图强度 35% + 先手优先级 15%。
     * 出场率权重最高——热门英雄被对面抢走的概率最大，Ban 掉收益最直接。
     */
    fun banScoreOf(index: MetaIndex, mapName: String, stat: MapBrawlerStat): Double {
        val maxUse = maxUseRate(index, mapName)
        val useNorm = (stat.useRate / maxUse) * 100
        val firstBonus = if (stat.pickOrder == PickOrder.FIRST) 100.0 else 0.0
        return (useNorm * W_BAN_USE + stat.score * W_BAN_SCORE + firstBonus * W_BAN_FIRST)
            .coerceIn(0.0, 100.0)
    }

    private fun banReasons(
        index: MetaIndex,
        mapName: String,
        stat: MapBrawlerStat,
        banScore: Double,
        hasData: Boolean,
    ): List<ScoreReason> {
        if (!hasData) return listOf(ScoreReason(Tone.NEUTRAL, R.string.reason_ban_no_sample))

        val maxUse = maxUseRate(index, mapName)
        val useNorm = (stat.useRate / maxUse) * 100
        val scoreText = String.format(Locale.US, "%.0f", stat.score)
        val reasons = ArrayList<ScoreReason>(4)

        when {
            stat.score >= 92 -> reasons += ScoreReason(
                Tone.BAD,
                R.string.reason_ban_top_tier,
                listOf(scoreText),
            )

            stat.score >= 75 -> reasons += ScoreReason(
                Tone.NEUTRAL,
                R.string.reason_ban_high_tier,
                listOf(scoreText),
            )
        }

        when {
            useNorm >= 80 -> reasons += ScoreReason(Tone.BAD, R.string.reason_ban_use_max)
            useNorm >= 55 -> reasons += ScoreReason(
                Tone.NEUTRAL,
                R.string.reason_ban_use_high,
                listOf(String.format(Locale.US, "%.0f", useNorm)),
            )
        }

        if (stat.pickOrder == PickOrder.FIRST) {
            reasons += ScoreReason(Tone.BAD, R.string.reason_ban_first_pickable)
        }

        if (stat.smoothedWinRate >= 0.55) {
            reasons += ScoreReason(
                Tone.NEUTRAL,
                R.string.reason_ban_win_rate,
                listOf("${Math.round(stat.smoothedWinRate * 100)}%", stat.games.toInt()),
            )
        }

        if (banScore >= 80) reasons += ScoreReason(Tone.BAD, R.string.reason_ban_threat)

        return reasons
    }

    /**
     * Ban 推荐列表。
     *
     * 剔除口径与 Pick 池不同：
     * - 已被任何一方 **Pick** 的英雄不能再 Ban；
     * - 同队已 Ban 的英雄剔除（队内 3 位互斥）；
     * - 对方已 Ban 的英雄**保留**——排位盲 Ban 里双方同时 Ban 同一英雄是常态，
     *   保留下来才能让红队 Ban 掉蓝队刚 Ban 的人。
     */
    fun banRecommendations(
        index: MetaIndex,
        context: DraftContext,
        limit: Int = 60,
    ): List<Candidate> {
        if (index.mapByName[context.mapName] == null) return emptyList()

        val banSide = context.banSide
        val maxUse = maxUseRate(index, context.mapName)
        val result = ArrayList<Candidate>(index.brawlers.size)

        for (brawler in index.brawlers) {
            if (isPicked(context, brawler.id)) continue
            val excluded = if (banSide != null) {
                isBannedBySide(context, banSide, brawler.id)
            } else {
                isBanned(context, brawler.id)
            }
            if (excluded) continue

            val (stat, hasData) = statFor(index, context.mapName, brawler.id, brawler.name)
            val banScore = banScoreOf(index, context.mapName, stat)
            val useNorm = ((stat.useRate / maxUse) * 100).coerceIn(0.0, 100.0)
            val firstBonus = if (stat.pickOrder == PickOrder.FIRST) 100.0 else 0.0

            result += Candidate(
                id = stat.id,
                name = stat.name,
                score = banScore,
                mapScore = stat.score,
                baseWinRate = stat.smoothedWinRate,
                useRate = stat.useRate,
                pickOrder = stat.pickOrder,
                brawlerClass = index.brawlerClass(stat.id),
                tags = emptyList(),
                counterDetails = emptyList(),
                phase = DraftPhase.BAN,
                position = context.position,
                hasData = hasData,
                breakdown = ScoreBreakdown(
                    base = stat.score,
                    baseWeight = W_BAN_SCORE,
                    baseContribution = stat.score * W_BAN_SCORE,
                    counter = useNorm,
                    counterWeight = W_BAN_USE,
                    counterContribution = useNorm * W_BAN_USE,
                    comp = firstBonus,
                    compWeight = W_BAN_FIRST,
                    compContribution = firstBonus * W_BAN_FIRST,
                    orderAdjust = 0.0,
                    total = banScore,
                    reasons = banReasons(index, context.mapName, stat, banScore, hasData),
                ),
            )
        }

        // 有数据的排前面；同组内按分数降序
        return result
            .sortedWith(compareByDescending<Candidate> { it.hasData }.thenByDescending { it.score })
            .take(limit)
    }

    /* ------------------------------------------------------------------ *
     * Pick 推荐
     * ------------------------------------------------------------------ */

    /**
     * 单个英雄的 Pick 动态分（[perspective] 决定对手是谁）。
     *
     * 克制权重 `revealRatio` 只按**对手已选英雄数**缩放，Ban 数不计入——
     * 盲 Ban 不暴露阵容，把它算进「亮牌数」会让第一手就凭空多出克制权重。
     */
    fun evaluatePick(
        index: MetaIndex,
        context: DraftContext,
        stat: MapBrawlerStat,
        hasData: Boolean = true,
        perspective: DraftPerspective = DraftPerspective.ALLY,
    ): Candidate {
        val opponentIds = when (perspective) {
            DraftPerspective.ALLY -> context.enemyIds
            DraftPerspective.ENEMY -> context.allyIds
        }
        val counter = counterDetail(index, context.mapName, context.mode, stat.id, opponentIds)

        // 克制分：Log5 残差（百分点）映射到 0-100，±15pp 满格
        val counterScore =
            (50.0 + 50.0 * (counter.avgDelta / COUNTER_FULL_SCALE).coerceIn(-1.0, 1.0))
                .coerceIn(0.0, 100.0)

        // 本图胜率分：50% 为中性，±10% 胜率差映射到 0/100；样本不足时降权而不是塞中性分
        val confidence =
            if (stat.games < WR_MIN_SAMPLE) 0.0 else minOf(1.0, stat.games / WR_FULL_SAMPLE)
        val winRateScore = (50.0 + (stat.smoothedWinRate - 0.5) * 500).coerceIn(0.0, 100.0)
        val winRateWeight = W_PICK_WIN_RATE * confidence

        // 克制权重随敌方亮牌数平滑生效；中后手放大，双绿/三绿再叠协同加成
        val revealRatio = minOf(1.0, opponentIds.size / 3.0)
        val greenCount = counter.details.count {
            it.isReliable() && lightOfResidual(it.delta, it.samples) == CounterLight.GOOD
        }
        val synergy = COUNTER_SYNERGY[greenCount] ?: 1.0
        val positionMult = COUNTER_POSITION_MULT.getValue(context.position)
        val counterWeight = W_PICK_COUNTER * revealRatio * positionMult * synergy

        val compScore = compScoreFor(index, context, stat.id)
        val orderAdjust = orderAdjust(context.position, stat.pickOrder)

        val totalWeight = W_PICK_SCORE + counterWeight + winRateWeight + W_PICK_COMP
        val weighted = (
            stat.score * W_PICK_SCORE +
                counterScore * counterWeight +
                winRateScore * winRateWeight +
                compScore * W_PICK_COMP
            ) / totalWeight
        val total = (weighted + orderAdjust).coerceIn(0.0, 100.0)

        val reasons = ArrayList<ScoreReason>(6)
        reasons += if (hasData) {
            ScoreReason(
                Tone.NEUTRAL,
                R.string.reason_pick_base,
                listOf(String.format(Locale.US, "%.0f", stat.score)),
            )
        } else {
            ScoreReason(Tone.NEUTRAL, R.string.reason_pick_base_neutral)
        }

        when {
            opponentIds.isEmpty() ->
                reasons += ScoreReason(Tone.NEUTRAL, R.string.reason_pick_no_reveal)

            counter.trustedCount == 0 ->
                reasons += ScoreReason(Tone.NEUTRAL, R.string.reason_pick_no_matchup)

            else -> {
                val tone = when {
                    counter.avgDelta >= TAG_THRESHOLD -> Tone.GOOD
                    counter.avgDelta <= -TAG_THRESHOLD -> Tone.BAD
                    else -> Tone.NEUTRAL
                }
                reasons += ScoreReason(
                    tone = tone,
                    textRes = R.string.reason_pick_counter_avg,
                    args = listOf(
                        signedPp(counter.avgDelta),
                        counter.trustedCount,
                        opponentIds.size,
                    ),
                    delta = (counterScore - 50.0) * (counterWeight / totalWeight),
                )
            }
        }

        if (counter.trustedCount in 1 until opponentIds.size) {
            reasons += ScoreReason(Tone.NEUTRAL, R.string.reason_pick_partial)
        }

        if (greenCount >= 2) {
            reasons += ScoreReason(
                Tone.GOOD,
                R.string.reason_pick_synergy,
                listOf(greenCount, String.format(Locale.US, "%.2f", positionMult * synergy)),
            )
        }

        if (confidence == 0.0) {
            reasons += ScoreReason(
                Tone.NEUTRAL,
                R.string.reason_pick_sample_none,
                listOf(stat.games.toInt()),
            )
        } else if (confidence < 1.0) {
            reasons += ScoreReason(
                Tone.NEUTRAL,
                R.string.reason_pick_sample_low,
                listOf(stat.games.toInt(), Math.round(confidence * 100).toInt()),
            )
        }

        reasons += orderReasons(context.position, stat.pickOrder)

        return Candidate(
            id = stat.id,
            name = stat.name,
            score = total,
            mapScore = stat.score,
            baseWinRate = stat.smoothedWinRate,
            useRate = stat.useRate,
            pickOrder = stat.pickOrder,
            brawlerClass = index.brawlerClass(stat.id),
            tags = if (perspective == DraftPerspective.ALLY) {
                counterTags(counter.details)
            } else {
                enemyThreatTags(counter.details)
            },
            counterDetails = counter.details,
            phase = if (perspective == DraftPerspective.ALLY) {
                DraftPhase.PICK
            } else {
                DraftPhase.ENEMY_PICK
            },
            position = context.position,
            hasData = hasData,
            breakdown = ScoreBreakdown(
                base = stat.score,
                baseWeight = W_PICK_SCORE,
                baseContribution = (stat.score * W_PICK_SCORE) / totalWeight,
                counter = counterScore,
                counterWeight = counterWeight,
                counterContribution = (counterScore * counterWeight) / totalWeight,
                winRate = winRateScore,
                winRateWeight = winRateWeight,
                winRateContribution = (winRateScore * winRateWeight) / totalWeight,
                comp = compScore,
                compWeight = W_PICK_COMP,
                compContribution = (compScore * W_PICK_COMP) / totalWeight,
                orderAdjust = orderAdjust,
                total = total,
                reasons = reasons,
            ),
        )
    }

    /** 敌方槽位排序分：地图强度 + 热度，不做克制修正。 */
    private fun enemyPickScoreOf(index: MetaIndex, mapName: String, stat: MapBrawlerStat): Double {
        val maxUse = maxUseRate(index, mapName)
        val useNorm = (stat.useRate / maxUse) * 100
        return (stat.score * W_ENEMY_SCORE + useNorm * W_ENEMY_USE).coerceIn(0.0, 100.0)
    }

    /** Pick 推荐列表（按激活槽位自动选择视角）。 */
    fun pickRecommendations(
        index: MetaIndex,
        context: DraftContext,
        limit: Int = 60,
    ): List<Candidate> {
        if (index.mapByName[context.mapName] == null) return emptyList()

        val enemyView = context.phase == DraftPhase.ENEMY_PICK
        val maxUse = maxUseRate(index, context.mapName)
        val out = ArrayList<Candidate>(index.brawlers.size)

        for (brawler in index.brawlers) {
            if (isTaken(context, brawler.id)) continue
            val (stat, hasData) = statFor(index, context.mapName, brawler.id, brawler.name)

            if (!enemyView) {
                out += evaluatePick(index, context, stat, hasData, DraftPerspective.ALLY)
                continue
            }

            val counter = counterDetail(index, context.mapName, context.mode, stat.id, context.allyIds)
            val baseScore = enemyPickScoreOf(index, context.mapName, stat)
            val useNorm = ((stat.useRate / maxUse) * 100).coerceIn(0.0, 100.0)

            out += Candidate(
                id = stat.id,
                name = stat.name,
                score = baseScore,
                mapScore = stat.score,
                baseWinRate = stat.smoothedWinRate,
                useRate = stat.useRate,
                pickOrder = stat.pickOrder,
                brawlerClass = index.brawlerClass(stat.id),
                tags = enemyThreatTags(counter.details),
                counterDetails = counter.details,
                phase = DraftPhase.ENEMY_PICK,
                position = context.position,
                hasData = hasData,
                breakdown = ScoreBreakdown(
                    base = stat.score,
                    baseWeight = W_ENEMY_SCORE,
                    baseContribution = stat.score * W_ENEMY_SCORE,
                    counter = useNorm,
                    counterWeight = W_ENEMY_USE,
                    counterContribution = useNorm * W_ENEMY_USE,
                    comp = 50.0,
                    compWeight = 0.0,
                    compContribution = 0.0,
                    orderAdjust = 0.0,
                    total = baseScore,
                    reasons = listOf(ScoreReason(Tone.NEUTRAL, R.string.reason_enemy_mode)),
                ),
            )
        }

        // 排序分两段：
        //   1-4 号（FIRST / MIDDLE）—— 按综合分降序，克制只作为灯色提示；
        //   5-6 号（LAST）—— 按克制分降序（绿 2 / 黄 1 / 红 0 求和），同分再看综合分。
        //
        // 后手位对面已经亮完，此时「谁克这套阵容」比「谁本身强」更决定胜负；
        // 前四手信息不足，克制分噪音大，仍然以综合分为准。
        //
        // 两段都先看「有没有任何一条可靠对位」：全灰的候选（本图有胜率统计、但对上
        // 这几个敌人全部 n_eff < 107）不该占着推荐位，沉到有对位数据的后面。
        val comparator = if (context.position == PickPosition.LAST) {
            compareByDescending<Candidate> { it.hasData }
                .thenByDescending { it.hasAnyCounterSample() }
                .thenByDescending { it.counterScore() }
                .thenByDescending { it.score }
        } else {
            compareByDescending<Candidate> { it.hasData }
                .thenByDescending { it.hasAnyCounterSample() }
                .thenByDescending { it.score }
        }
        val sorted = out.sortedWith(comparator)
        if (context.position != PickPosition.LAST) return sorted.take(limit)

        // 后手位按克制排序时，**全绿（三个对手都占优）的候选最多留
        // [MAX_ALL_GREEN_PICKS] 个**。
        //
        // 不加这个上限的话，全量候选里往往有八九个「三个全绿」，它们按克制分
        // 会挤满推荐榜前排——但玩家其实只需要一个「三面都占优」的答案，剩下
        // 的位置应该留给「两面绿一面红」这类有取舍信息的选择。
        // 同类工具 20 个推荐里也只有 1 个全绿，其余是 8/5/5 的两绿一红、红黄绿、
        // 两红一绿。
        val picked = ArrayList<Candidate>(limit)
        var allGreen = 0
        for (candidate in sorted) {
            if (candidate.isAllGreenAgainstRevealed()) {
                if (allGreen >= MAX_ALL_GREEN_PICKS) continue
                allGreen += 1
            }
            picked += candidate
            if (picked.size >= limit) break
        }
        return picked
    }

    /** 统一入口：按激活槽位自动分发 Ban / Pick 推荐。 */
    fun recommend(
        index: MetaIndex,
        context: DraftContext,
        limit: Int = 200,
    ): List<Candidate> = if (context.phase == DraftPhase.BAN) {
        banRecommendations(index, context, limit)
    } else {
        pickRecommendations(index, context, limit)
    }

    /**
     * 详情弹窗：对任意英雄（含已选 / 已禁）给出完整拆解。
     * 该图没数据也允许查看（分数按中性占位）。
     */
    fun evaluateBrawler(
        index: MetaIndex,
        context: DraftContext,
        brawlerId: Int,
    ): Candidate? {
        val brawler = index.brawlerById[brawlerId] ?: return null
        val (stat, hasData) = statFor(index, context.mapName, brawlerId, brawler.name)

        if (context.phase == DraftPhase.BAN) {
            val banScore = banScoreOf(index, context.mapName, stat)
            val maxUse = maxUseRate(index, context.mapName)
            val useNorm = ((stat.useRate / maxUse) * 100).coerceIn(0.0, 100.0)
            val firstBonus = if (stat.pickOrder == PickOrder.FIRST) 100.0 else 0.0
            return Candidate(
                id = stat.id,
                name = stat.name,
                score = banScore,
                mapScore = stat.score,
                baseWinRate = stat.smoothedWinRate,
                useRate = stat.useRate,
                pickOrder = stat.pickOrder,
                brawlerClass = index.brawlerClass(stat.id),
                tags = emptyList(),
                counterDetails = emptyList(),
                phase = DraftPhase.BAN,
                position = context.position,
                hasData = hasData,
                breakdown = ScoreBreakdown(
                    base = stat.score,
                    baseWeight = W_BAN_SCORE,
                    baseContribution = stat.score * W_BAN_SCORE,
                    counter = useNorm,
                    counterWeight = W_BAN_USE,
                    counterContribution = useNorm * W_BAN_USE,
                    comp = firstBonus,
                    compWeight = W_BAN_FIRST,
                    compContribution = firstBonus * W_BAN_FIRST,
                    orderAdjust = 0.0,
                    total = banScore,
                    reasons = banReasons(index, context.mapName, stat, banScore, hasData),
                ),
            )
        }

        val perspective = if (context.phase == DraftPhase.ENEMY_PICK) {
            DraftPerspective.ENEMY
        } else {
            DraftPerspective.ALLY
        }
        return evaluatePick(index, context, stat, hasData, perspective)
    }

    /**
     * 底部槽位用：只取该英雄的**本图静态基础分**与顺位，不带任何对局动态修正。
     *
     * 动态分会被克制 / 阵容项压到 60 上下，刚选完一个本图 99 分的英雄却显示 62 分，
     * 观感是「一选就被打折」。动态排序仍然在候选列表里按 score 走。
     */
    fun slotBase(index: MetaIndex, mapName: String, brawlerId: Int): SlotBase? {
        val brawler = index.brawlerById[brawlerId] ?: return null
        val (stat, hasData) = statFor(index, mapName, brawlerId, brawler.name)
        return SlotBase(score = stat.score, pickOrder = stat.pickOrder, hasData = hasData)
    }

    /* ------------------------------------------------------------------ *
     * 上下文辅助
     * ------------------------------------------------------------------ */

    fun isPicked(context: DraftContext, id: Int): Boolean =
        id in context.allyIds || id in context.enemyIds

    fun isBanned(context: DraftContext, id: Int): Boolean {
        if (id == EMPTY_BAN) return false
        return context.bans.any { it == id }
    }

    fun isBannedBySide(context: DraftContext, side: DraftSide, id: Int): Boolean {
        if (id == EMPTY_BAN) return false
        return context.bans.withIndex().any { (i, value) ->
            value == id && banSideOfIndex(i) == side
        }
    }

    fun isTaken(context: DraftContext, id: Int): Boolean =
        isBanned(context, id) || isPicked(context, id)
}
