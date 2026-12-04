package com.brawldraft.assistant.ui.screens.draft

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.brawldraft.assistant.R
import com.brawldraft.assistant.data.engine.Candidate
import com.brawldraft.assistant.data.engine.CounterLight
import com.brawldraft.assistant.data.engine.DraftSide
import com.brawldraft.assistant.data.engine.EMPTY_BAN
import com.brawldraft.assistant.data.engine.SlotBase
import com.brawldraft.assistant.data.model.Brawler
import com.brawldraft.assistant.data.model.BrawlerClass
import com.brawldraft.assistant.data.model.PickOrder
import com.brawldraft.assistant.ui.image.BrawlerAvatar
import com.brawldraft.assistant.ui.theme.SemanticColors
import com.brawldraft.assistant.ui.theme.TeamColors
import java.util.Locale

/**
 * 槽位微交互的统一时长。
 *
 * 这一屏的动画密度是全应用最高的（一次落子会同时牵动槽位、色条、分数三处），
 * 所以每一条都必须压在 250ms 以内，否则同时播放的几条会互相拖慢观感。
 */
private const val SLOT_STATE_MS = 180
private const val SLOT_ENTER_MS = 200
private const val SLOT_EXIT_MS = 140
private const val SLOT_SCORE_MS = 240

/** 落位起始缩放：0.88 刚好看出「贴上来」，再小就像弹窗了。 */
private const val SLOT_SCALE_FROM = 0.88f

/** Ban 位方框边长：与网页版一致，整行高度不再被 Ban 位撑开。 */
private val BAN_CELL_SIZE = 36.dp

/**
 * 紧凑档 Ban 位边长。
 *
 * 只在「窗口高度不足」时启用（见 `DraftScreen` 的 compact 分支）：两行 Ban 从 72dp
 * 压到 56dp，省下的 16dp 直接还给英雄池，避免矮窗口里操作台把列表挤没。
 */
private val BAN_CELL_COMPACT_SIZE = 28.dp

/** 槽位行高：竖屏 52dp；横屏左栏由调用方给定固定 40dp 行高。 */
private val SLOT_CELL_HEIGHT = 52.dp

/** Ban 叉号：20dp 见方、2.5dp 线宽。 */
private val BAN_CROSS_SIZE = 20.dp
private val BAN_CROSS_STROKE = 2.5.dp

/** 被 Ban 头像的压暗程度：灰阶之后再压一层，红色叉号才能跳出来。 */
private const val BAN_DIM_ALPHA = 0.65f

/** 被 Ban 头像的去色滤镜（饱和度归零）。 */
private val BanGrayscale = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

/** 网格小头像的解码上限：原图 170px，压到 128px 后快速滑动时内存占用更低。 */
private const val GRID_AVATAR_MAX_DIMENSION = 128

@StringRes
internal fun BrawlerClass.labelRes(): Int = when (this) {
    BrawlerClass.TANK -> R.string.class_tank
    BrawlerClass.DAMAGE -> R.string.class_damage
    BrawlerClass.MARKSMAN -> R.string.class_marksman
    BrawlerClass.ARTILLERY -> R.string.class_artillery
    BrawlerClass.ASSASSIN -> R.string.class_assassin
    BrawlerClass.CONTROL -> R.string.class_control
    BrawlerClass.SUPPORT -> R.string.class_support
}

internal fun signedPp(value: Double): String =
    (if (value > 0) "+" else "") + String.format(Locale.US, "%.1f", value)

internal fun formatScore(value: Double): String = String.format(Locale.US, "%.1f", value)

/**
 * 候选卡片展示口径：无对位时用静态本图分，场上有 Pick 后切到实时动态分。
 * 详情页顶部用的是同一个 [Candidate.score]，因此有 Pick 时两处数值必然一致。
 */
internal fun Candidate.visibleScore(useDynamicScore: Boolean): Double =
    if (useDynamicScore) score else mapScore

/** 阵营色。 */
internal fun sideColor(side: DraftSide): Color =
    if (side == DraftSide.ALLY) TeamColors.Ally else TeamColors.Enemy

/** 色条档位 → 颜色。 */
internal fun lightColor(light: CounterLight): Color = when (light) {
    CounterLight.GOOD -> SemanticColors.CounterGood
    CounterLight.BAD -> SemanticColors.CounterBad
    CounterLight.EVEN -> SemanticColors.CounterEven
    CounterLight.NONE -> SemanticColors.CounterNone
}

/**
 * 中轴竖排对位色条：**固定 3 格**，自上而下对应对方第 1/2/3 槽。
 *
 * 绿 = 优势 / 红 = 劣势 / 黄 = 均势（有五五开数据）/ 灰 = 无数据。
 * 「黄」与「灰」必须能一眼区分——v5 取消了均势剪枝，命中里大量是 ±1pp 的
 * 五五开条目，渲染成空白等于谎报数据缺失。
 */
@Composable
internal fun CounterStrip(
    lights: List<CounterLight>,
    modifier: Modifier = Modifier,
    width: Dp = 6.dp,
) {
    Column(
        modifier = modifier
            .width(width)
            .fillMaxHeight()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        repeat(3) { index ->
            val light = lights.getOrNull(index) ?: CounterLight.NONE
            // 对位关系随对手落子而变：绿↔红之间硬切会让整条色条闪一下，
            // 用 180ms 的颜色过渡把它压成「变色」而不是「重画」。
            val cellColor by animateColorAsState(
                targetValue = lightColor(light),
                animationSpec = tween(SLOT_STATE_MS, easing = FastOutSlowInEasing),
                label = "counterLight$index",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(1.dp))
                    .background(cellColor),
            )
        }
    }
}

/** 顺位角标：只标先手 / 后手，中位不显示（绝大多数英雄都是中位，标出来只是噪音）。 */
@Composable
internal fun PickOrderChip(pickOrder: PickOrder, modifier: Modifier = Modifier) {
    val res = when (pickOrder) {
        PickOrder.FIRST -> R.string.order_first
        PickOrder.LAST -> R.string.order_last
        PickOrder.MIDDLE -> return
    }
    val color = if (pickOrder == PickOrder.FIRST) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.tertiary
    }
    Text(
        text = stringResource(res),
        style = MaterialTheme.typography.labelSmall,
        fontSize = 8.sp,
        lineHeight = 12.sp,
        color = color,
        modifier = modifier
            .clip(RoundedCornerShape(3.dp))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 3.dp),
    )
}

/**
 * Ban 叉号：两条 45° 对角线。
 *
 * 不用 `Icons.Rounded.Close`——那个图标的字形只占 24dp 视口的 ~13dp，
 * 放到 20dp 时真正画出来的叉只有 11dp，在 36dp 方框里细得像划痕。
 * 这里按需求给定的 20dp 见方、2.5dp 线宽直接画，灰阶头像上才够醒目。
 */
@Composable
private fun BanCross(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(BAN_CROSS_SIZE)) {
        val stroke = BAN_CROSS_STROKE.toPx()
        val inset = stroke / 2f
        drawLine(
            color = SemanticColors.BanCross,
            start = Offset(inset, inset),
            end = Offset(size.width - inset, size.height - inset),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = SemanticColors.BanCross,
            start = Offset(size.width - inset, inset),
            end = Offset(inset, size.height - inset),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

/**
 * 单个 Ban 格。三种形态：
 * - 空槽 → 显示全局序号（按归属方着色）
 * - 空 Ban → 中性 `Ø` 占位
 * - 有英雄 → 头像去色压暗 + 红色叉号
 */
@Composable
internal fun BanCell(
    index: Int,
    value: Int?,
    brawler: Brawler?,
    active: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val side = if (index < 3) DraftSide.ALLY else DraftSide.ENEMY
    val blank = value == EMPTY_BAN
    val filled = value != null && value != EMPTY_BAN && brawler != null
    val shape = RoundedCornerShape(6.dp)
    val cellSize = if (compact) BAN_CELL_COMPACT_SIZE else BAN_CELL_SIZE

    // 激活态的描边不是「换一根线」：颜色与粗细一起过渡。直接 if 切换会在
    // 1dp ↔ 2dp 之间硬跳一帧，整格看起来像被挤了一下。
    val borderColor by animateColorAsState(
        targetValue = if (active) {
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.outlineVariant
        },
        animationSpec = tween(SLOT_STATE_MS, easing = FastOutSlowInEasing),
        label = "banCellBorderColor",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (active) 2.dp else 1.dp,
        animationSpec = tween(SLOT_STATE_MS, easing = FastOutSlowInEasing),
        label = "banCellBorderWidth",
    )

    Box(
        modifier = modifier
            .size(cellSize)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(BorderStroke(borderWidth, borderColor), shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.Center,
    ) {
        // targetState 直接拿英雄本身而不是布尔值：AnimatedContent 在出场动画期间
        // 会把**旧值**传回来，被 Ban 掉的头像因此能完整地缩出去，不会在清空的一瞬间
        // 变成一张占位图。空槽序号 / 空 Ban 占位都在同一个内容分支里，切回时一并淡入。
        AnimatedContent(
            targetState = if (filled) brawler else null,
            transitionSpec = {
                (scaleIn(
                    initialScale = SLOT_SCALE_FROM,
                    animationSpec = tween(SLOT_ENTER_MS, easing = FastOutSlowInEasing),
                ) + fadeIn(tween(SLOT_ENTER_MS, easing = FastOutSlowInEasing)))
                    .togetherWith(
                        scaleOut(
                            targetScale = SLOT_SCALE_FROM,
                            animationSpec = tween(SLOT_EXIT_MS, easing = FastOutSlowInEasing),
                        ) + fadeOut(tween(SLOT_EXIT_MS, easing = FastOutSlowInEasing)),
                    )
            },
            label = "banCellContent",
        ) { shown ->
            if (shown != null) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    BrawlerAvatar(
                        avatarAsset = shown.avatarAsset,
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(1.dp)
                            .alpha(BAN_DIM_ALPHA),
                        shape = RoundedCornerShape(5.dp),
                        colorFilter = BanGrayscale,
                    )
                    // 红叉：压在灰阶头像正中，比原来两根细横线更像「判出局」
                    BanCross()
                }
            } else {
                Text(
                    text = if (blank) "Ø" else "${index + 1}",
                    style = if (blank) {
                        MaterialTheme.typography.labelLarge
                    } else {
                        MaterialTheme.typography.labelSmall
                    },
                    color = if (blank) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        sideColor(side).copy(alpha = 0.55f)
                    },
                )
            }
        }
    }
}

/**
 * 单个选人槽位。
 *
 * 布局按阵营镜像：我方是 `头像 | 信息 | 色条`，敌方是 `色条 | 信息 | 头像`，
 * 于是两条色条在中间相邻——读一行就能看出「这个英雄对对面三手分别什么关系」。
 */
@Composable
internal fun SlotCell(
    side: DraftSide,
    index: Int,
    pickNo: Int,
    brawler: Brawler?,
    base: SlotBase?,
    lights: List<CounterLight>,
    languageTag: String,
    active: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    fillHeight: Boolean = false,
) {
    val color = sideColor(side)
    val shape = RoundedCornerShape(8.dp)
    val filled = brawler != null

    // 当前选人槽位的高亮是一组连续量：描边色、描边粗细、底色浓度同时过渡。
    // 三者如果各自 if 硬切，切换槽位时整行会「闪」一下，看起来像重绘而不是高亮。
    val borderColor by animateColorAsState(
        targetValue = if (active) color else color.copy(alpha = 0.45f),
        animationSpec = tween(SLOT_STATE_MS, easing = FastOutSlowInEasing),
        label = "slotBorderColor",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (active) 2.dp else 1.dp,
        animationSpec = tween(SLOT_STATE_MS, easing = FastOutSlowInEasing),
        label = "slotBorderWidth",
    )
    val containerColor by animateColorAsState(
        targetValue = color.copy(alpha = if (active) 0.20f else 0.12f),
        animationSpec = tween(SLOT_STATE_MS, easing = FastOutSlowInEasing),
        label = "slotContainerColor",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (fillHeight) Modifier.fillMaxHeight() else Modifier.height(SLOT_CELL_HEIGHT))
            .clip(shape)
            .background(containerColor)
            .border(
                width = borderWidth,
                color = borderColor,
                shape = shape,
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (side == DraftSide.ENEMY) CounterStrip(lights = lights)

        if (side == DraftSide.ALLY) {
            SlotPortrait(brawler = brawler, pickNo = pickNo, side = side)
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp),
            horizontalArrangement = if (side == DraftSide.ALLY) {
                Arrangement.End
            } else {
                Arrangement.Start
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (filled && base != null) {
                if (side == DraftSide.ALLY) {
                    PickOrderChip(base.pickOrder)
                    Spacer(Modifier.width(4.dp))
                    SlotScore(base)
                } else {
                    SlotScore(base)
                    Spacer(Modifier.width(4.dp))
                    PickOrderChip(base.pickOrder)
                }
            } else if (active) {
                Text(
                    text = "+",
                    style = MaterialTheme.typography.titleMedium,
                    color = color.copy(alpha = 0.6f),
                )
            }
        }

        if (side == DraftSide.ALLY) CounterStrip(lights = lights)

        if (side == DraftSide.ENEMY) {
            SlotPortrait(brawler = brawler, pickNo = pickNo, side = side)
        }
    }
}

@Composable
private fun SlotScore(base: SlotBase) {
    val isDark = MaterialTheme.colorScheme.surface.luminanceIsDark()

    // 分数是连续量：62 → 74 时让数字自己滚过去，比瞬间换一个数好读——
    // 眼睛能看出「涨了」，而不是只看到一个陌生数字。
    val animatedScore by animateFloatAsState(
        targetValue = if (base.hasData) base.score.toFloat() else 0f,
        animationSpec = tween(SLOT_SCORE_MS, easing = FastOutSlowInEasing),
        label = "slotScoreValue",
    )
    // 颜色取**目标分**而不是滚动中的分：取滚动值会让颜色动画每一帧都被重启动，
    // 结果是一段跟不上数字的迟滞色。
    val scoreColor by animateColorAsState(
        targetValue = if (base.hasData) {
            SemanticColors.scoreColor(base.score, isDark)
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(SLOT_STATE_MS, easing = FastOutSlowInEasing),
        label = "slotScoreColor",
    )

    Text(
        text = if (base.hasData) {
            formatScore(animatedScore.toDouble())
        } else {
            stringResource(R.string.brawler_data_limited)
        },
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = scoreColor,
        maxLines = 1,
    )
}

/**
 * 槽位头像：**正方形**，边长跟着槽位行高走。
 *
 * 之前写死 44dp 宽 + 行高 52dp，等于把 1:1 的头像塞进 0.85 的竖长框里，
 * `Crop` 会左右各切掉约 8%——人物鬓角与耳朵直接被切没。改成正方形后
 * 头像按原比例完整显示，顺位角标也还在角上。
 */
@Composable
private fun SlotPortrait(
    brawler: Brawler?,
    pickNo: Int,
    side: DraftSide,
) {
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .aspectRatio(1f),
    ) {
        // 头像落位 / 清空走同一条缩放淡入淡出。targetState 用英雄本身，
        // 出场那一侧拿到的仍是旧英雄，头像不会在清空瞬间退化成占位方块。
        AnimatedContent(
            targetState = brawler,
            transitionSpec = {
                (scaleIn(
                    initialScale = SLOT_SCALE_FROM,
                    animationSpec = tween(SLOT_ENTER_MS, easing = FastOutSlowInEasing),
                ) + fadeIn(tween(SLOT_ENTER_MS, easing = FastOutSlowInEasing)))
                    .togetherWith(
                        scaleOut(
                            targetScale = SLOT_SCALE_FROM,
                            animationSpec = tween(SLOT_EXIT_MS, easing = FastOutSlowInEasing),
                        ) + fadeOut(tween(SLOT_EXIT_MS, easing = FastOutSlowInEasing)),
                    )
            },
            label = "slotPortrait",
        ) { shown ->
            if (shown != null) {
                Box(modifier = Modifier.fillMaxSize()) {
                    BrawlerAvatar(
                        avatarAsset = shown.avatarAsset,
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(2.dp),
                        shape = RoundedCornerShape(6.dp),
                    )
                    // 顺位角标：已选槽位也标出它是全局第几手
                    Surface(
                        color = Color.Black.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(2.dp),
                        modifier = Modifier.align(
                            if (side == DraftSide.ALLY) Alignment.TopStart else Alignment.TopEnd,
                        ),
                    ) {
                        Text(
                            text = "$pickNo",
                            fontSize = 8.sp,
                            lineHeight = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 3.dp),
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "$pickNo",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * 英雄格：点按填入当前槽位，长按看本图对位。
 *
 * 左侧竖条 = 该候选对「当前对方已选英雄」的逐一克制关系，
 * 自上而下对应对方第 1/2/3 个槽位；对方还没亮牌时是中性灰。
 *
 * [dense] 给 5 列稀有度池用：格子更窄，名称与分数放大到 11sp 才看得清；
 * 4 列推荐区保持原字号。
 */
@Composable
internal fun BrawlerTile(
    candidate: Candidate,
    rank: Int,
    brawler: Brawler?,
    lights: List<CounterLight>,
    languageTag: String,
    bannedElsewhere: Boolean,
    blocked: Boolean,
    width: Dp,
    useDynamicScore: Boolean,
    dense: Boolean = false,
    onPick: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val name = brawler?.names?.forLanguageTag(languageTag) ?: candidate.name
    val isDark = MaterialTheme.colorScheme.surface.luminanceIsDark()
    val score = candidate.visibleScore(useDynamicScore)

    // 头像框必须正方形：格子宽 = 灯条 8dp + 间隙 3dp + 头像，所以行高取 width - 11dp，
    // 头像框正好是 (width - 11) 见方。素材是 1:1 脸部特写，框一扁就会切掉上下半张脸。
    val portraitSide: Dp = width - 11.dp

    Column(
        modifier = modifier
            .width(width)
            .combinedClickable(onClick = onPick, onLongClick = onLongPress)
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(portraitSide),
        ) {
            CounterStrip(lights = lights, width = 8.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(start = 3.dp),
            ) {
                BrawlerAvatar(
                    avatarAsset = brawler?.avatarAsset,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(
                            when {
                                blocked -> 0.4f
                                !candidate.hasData -> 0.55f
                                else -> 1f
                            },
                        ),
                    shape = RoundedCornerShape(8.dp),
                    maxImageDimension = GRID_AVATAR_MAX_DIMENSION,
                )
                // 推荐名次角标
                Surface(
                    color = Color.Black.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(bottomEnd = 3.dp),
                    modifier = Modifier.align(Alignment.TopStart),
                ) {
                    Text(
                        text = "$rank",
                        fontSize = 8.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 3.dp),
                    )
                }
                if (blocked) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(bottomStart = 3.dp),
                        modifier = Modifier.align(Alignment.TopEnd),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VisibilityOff,
                            contentDescription = null,
                            modifier = Modifier
                                .size(9.dp)
                                .padding(1.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (bannedElsewhere) {
                    Surface(
                        color = TeamColors.Enemy.copy(alpha = 0.9f),
                        shape = RoundedCornerShape(topStart = 3.dp),
                        modifier = Modifier.align(Alignment.BottomEnd),
                    ) {
                        Text(
                            text = stringResource(R.string.pool_banned),
                            fontSize = 8.sp,
                            lineHeight = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 3.dp),
                        )
                    }
                }
            }
        }

        Text(
            text = name,
            fontSize = if (dense) 11.sp else 9.sp,
            lineHeight = if (dense) 14.sp else 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = if (candidate.hasData) {
                    formatScore(score)
                } else {
                    stringResource(R.string.brawler_data_limited)
                },
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFeatureSettings = "tnum",
                ),
                fontSize = if (dense) 11.sp else 10.sp,
                lineHeight = if (dense) 14.sp else 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (candidate.hasData) {
                    SemanticColors.scoreColor(score, isDark)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            PickOrderChip(candidate.pickOrder)
        }
    }
}

/** 稀有度分区标题：色点 + 名称 + 数量。左右内距由外层稀有度卡片提供。 */
@Composable
internal fun PoolSectionHeader(
    title: String,
    color: Color,
    count: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = color,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = "$count",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 职业筛选（横向滚动）+ 关键词搜索。
 *
 * 选中态用职业色而不是主题色——职业色是玩家建立肌肉记忆的依据，
 * 混进主题色会让七个胶囊看起来像同一个东西。
 */
@Composable
internal fun DraftFilterSection(
    selectedClass: BrawlerClass?,
    onSelectClass: (BrawlerClass?) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(key = "all", contentType = "classFilter") {
                FilterChip(
                    selected = selectedClass == null,
                    onClick = { onSelectClass(null) },
                    label = { Text(stringResource(R.string.draft_filter_all)) },
                )
            }
            items(
                BrawlerClass.entries,
                key = { it.name },
                contentType = { "classFilter" },
            ) { brawlerClass ->
                val color = SemanticColors.brawlerClass(brawlerClass)
                FilterChip(
                    selected = selectedClass == brawlerClass,
                    onClick = { onSelectClass(brawlerClass) },
                    label = { Text(stringResource(brawlerClass.labelRes())) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = color.copy(alpha = 0.18f),
                        selectedLabelColor = color,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selectedClass == brawlerClass,
                        selectedBorderColor = color.copy(alpha = 0.6f),
                    ),
                )
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            placeholder = { Text(stringResource(R.string.draft_search_hint)) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = if (query.isEmpty()) {
                null
            } else {
                {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = null)
                    }
                }
            },
            singleLine = true,
            shape = MaterialTheme.shapes.extraLarge,
        )
    }
}

/**
 * 六手选完后的收尾块：一句标题 + 一句提示 + 一对并排操作。
 *
 * 「先存阵容」只落一条待补录记录（地图 / 先手方 / Ban / 双方阵容），比分与战绩回
 * 「战绩」页补；「记录战绩」才打开整页录入。两个按钮一左一右同级，先存阵容走
 * `secondaryContainer`，记录战绩走 `primaryContainer`，默认蓝种子下分别是浅蓝与浅主色。
 *
 * 这里**不做任何复盘评级**。复盘（9 档表现评级）依赖赛后 K/D/伤害这类数据，
 * 刚选完人根本无从谈起——草稿阶段的均分与槽位上的本图静态基础分也不是同一口径，
 * 摆出来只会被当成赛后评价。用户打完对局点这个按钮填完数据，复盘才在战绩/复盘浮层里展开。
 */
@Composable
internal fun DraftCompleteBlock(
    recorded: Boolean,
    onStage: () -> Unit,
    onRecord: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.pool_complete_title),
            style = MaterialTheme.typography.titleSmall,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.pool_complete_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier
                .widthIn(max = 320.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilledTonalButton(
                onClick = onStage,
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp),
                shape = CircleShape,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.BookmarkAdd,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.draft_stage_cta),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Button(
                onClick = onRecord,
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.FactCheck,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(
                        if (recorded) R.string.draft_recorded_cta else R.string.draft_record_cta,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 判断当前配色是否深色：主题背景亮度低于中值即视为深色。 */
internal fun Color.luminanceIsDark(): Boolean =
    (0.299f * red + 0.587f * green + 0.114f * blue) < 0.5f
