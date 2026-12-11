package com.brawldraft.assistant.data.capture

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** 徽章归属：己方（蓝面板）/ 敌方（红面板） */
enum class BadgeSide { ALLY, ENEMY }

/** 截图里找到的一个红色禁止符号 */
data class Badge(val cx: Float, val cy: Float, val r: Float, val side: BadgeSide)

/** 一个 ban 位的识别结果 */
data class BanHit(
    val brawlerId: Int,
    val score: Float,
    /** 与次优（不同英雄）的差距 */
    val margin: Float,
    /**
     * 次优的几个英雄，按分数降序。识别器不做「对/错」判断——实测靠分数下结论会
     * 把错的打勾、把对的标待确认，所以把候选交给用户，界面上给「识别有误？」自己挑。
     */
    val alternatives: List<Int>,
    val badge: Badge,
)

enum class Metric { RGB, GRAY }

data class RecognizeOptions(
    /**
     * 尺寸档位数：0.85~1.45 倍之间均分。
     *
     * 7 档在桌面样本上差一档：某个 ban 位因为检出半径 r 差了 0.3px，尺寸网格整体
     * 挪了 2.6%，结果就翻了。9 档多花 28% 时间，把这个抖动吃掉了。
     */
    val scaleSteps: Int = 9,
    /** 粗搜的偏移网格（每轴格数） */
    val coarseGrid: Int = 7,
    /** 粗搜的偏移范围（相对图标宽度） */
    val coarseRange: Float = 0.6f,
    /** 粗搜中心相对徽章的偏移（单位：图标宽度）。实测图标中心约在 (-0.39, -0.31) */
    val coarseCenterX: Float = -0.35f,
    val coarseCenterY: Float = -0.28f,
    /**
     * 粗搜分辨率。实测 32 比 16 更差：32×32 上 alpha 交集只剩两成格子，
     * 半像素错位就能把结构化模板的相关性打掉，而 16×16 的降采样相当于先低通，
     * 对位置误差宽容得多。同一批 15 个真值样本，16×16 命中 12、32×32 只有 11，
     * 而且后者慢 18 倍。所以粗筛固定 16×16，锐利度留给精修。
     */
    val coarseSize: Int = 16,
    /** 精修候选数：粗搜排名前这么多才进精修 */
    val refineCount: Int = 12,
    /** 精修的位置网格（每轴格数），范围 ±[refineRange] 个图标宽 */
    val refineGrid: Int = 9,
    /** 精修的位置搜索半径（相对图标宽度） */
    val refineRange: Float = 0.12f,
    /** 精修的尺寸搜索半径（相对粗搜最优尺寸）与档数 */
    val refineScaleRange: Float = 0.15f,
    val refineScaleSteps: Int = 5,
    /** 「识别有误？」里列出的候选个数 */
    val alternativeCount: Int = 12,

    /**
     * 打分方式。**默认灰度**。
     *
     * 颜色在「框已经框准」时确实更准：手工框住 NORI 图标，灰度 NCC 只给 0.484，
     * 三通道 RGB 能到 0.811 且排第一。但接进搜索之后反而崩了——同一批 15 个样本：
     *   灰度 NCC 12/15
     *   RGB 逐格 L1 差值 0/15（对位移太敏感，专挑「颜色平均」的模板）
     *   RGB 三通道 NCC 3/15
     * 因为搜索窗口普遍比图标大，颜色项会把背景红底一起算进去，而灰度 NCC 的
     * alpha 掩膜 + 均值归一化对这种污染宽容得多。所以位置没框准之前，颜色是负资产。
     *
     * 2026-12-09 更正：上面这些结论全部作废。真正的原因是解析 v3/v4 时读 alpha 位图
     * 之后忘了把偏移推 `bits` 字节，颜色/直方图一直在读错位数据。修完之后同一批
     * 15 个样本：灰度 9/15、RGB 13/15、RGB+直方图 **15/15**。
     * 所以默认 RGB + 颜色权重 0.5。
     */
    val metric: Metric = Metric.RGB,
    /**
     * 颜色项权重。分数 = 灰度 NCC + colorWeight × (色度相似度 − 0.8)。
     *
     * **默认 0（关闭）**。特征文件里已经带了 8×8 颜色层，代码路径也是通的，但实测
     * 打开之后 15 个真值样本仍然是 12/15，一个都没多；在干净的合成图上甚至会变差
     * （阿渤从第 10 名掉出去）。原因是颜色层和灰度层继承了同一个归一化口径
     * （按长边缩到 56、居中留边），而运行时采样是方形窗口铺满，非正方形 pin 的
     * 颜色格子本来就对不上；再加上 8×8 分辨率下有大量格子被禁止符号和背景吃掉，
     * 剩下能比的格子只有 0.70 上下的常数，没有区分度。
     *
     * 要真正用上颜色，得先把归一化口径统一（模板按内容拉伸 vs 运行时方形采样），
     * 这事没定论之前别打开，开了只会拖慢并引入误判。
     */
    val colorWeight: Float = 0.5f,
    /**
     * 粗搜时用颜色直方图先筛一遍模板：交集低于这个值的直接不做 RGB 打分。
     * 直方图只要 9 次比较，RGB 打分要 1024 格，筛掉一半就能省一半时间。
     */
    val histogramGate: Float = 0.55f,
)

/**
 * 排位 BP 界面的 ban 位识别。
 *
 * 为什么是模板匹配而不是模型：
 *   ban 位显示的是英雄的 pin 表情图，官方素材能拿到；同一张画在 30~80px 下灰度结构
 *   足够区分 109 个英雄。实测正确匹配 0.76~0.94、错误匹配 ≤0.55，分得很开，
 *   不需要训练也不需要推理框架。
 *
 * 为什么不能写死坐标：
 *   1. 分辨率、横竖屏、机型不同，图标绝对位置全不一样；
 *   2. 更关键的是**每个 ban 图标的显示尺寸本来就不一样**——实测同一张截图里三个
 *      图标是 80/80/96px。游戏按每个英雄自己的缩放值贴图，固定尺寸必错。
 *   所以用「红色禁止符号」当锚点（它永远是图标右下角那个圆形标记，颜色特征极稳），
 *   再在锚点周围搜尺寸和位置。
 *
 * 归一化口径必须和 `scripts/build-pin-features.py` 一致：按 alpha 外接框裁紧、
 * 等比缩放居中，再降采样。改其中一边就要同步改另一边，否则匹配会整体失准。
 */
object BanRecognizer {

    /** 颜色桶个数，和 PinFeatures 一致 */
    private const val PALETTE = 9

    /** 「结构像但颜色不像」时的典型直方图交集，当零点用 */
    private const val COLOR_NEUTRAL = 0.55f

    private const val BADGE_RED = 165
    private const val BADGE_GREEN_MAX = 70
    private const val BADGE_BLUE_MAX = 70

    /** 已经接近整圆（长宽比接近 1、填充率像圆环）就不需要再合并 */
    private fun isRoundEnough(b: Box): Boolean {
        val w = b.maxX - b.minX + 1
        val h = b.maxY - b.minY + 1
        if (w < 12 || h < 12) return false
        val aspect = w.toFloat() / h
        val fill = b.area.toFloat() / (w * h)
        return aspect in 0.8f..1.25f && fill in 0.45f..0.8f
    }

    fun detectBadges(pixels: IntArray, width: Int, height: Int): List<Badge> {
        val mask = BooleanArray(width * height)
        for (i in mask.indices) {
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            if (r >= BADGE_RED && g <= BADGE_GREEN_MAX && b <= BADGE_BLUE_MAX) mask[i] = true
        }

        val seen = BooleanArray(width * height)
        val stack = IntArray(width * height)
        val boxes = ArrayList<Box>()

        for (start in mask.indices) {
            if (!mask[start] || seen[start]) continue
            var top = 0
            stack[top++] = start
            seen[start] = true
            val box = Box(width, height)
            while (top > 0) {
                val idx = stack[--top]
                val x = idx % width
                val y = idx / width
                box.add(x, y)
                if (x > 0 && mask[idx - 1] && !seen[idx - 1]) {
                    seen[idx - 1] = true
                    stack[top++] = idx - 1
                }
                if (x + 1 < width && mask[idx + 1] && !seen[idx + 1]) {
                    seen[idx + 1] = true
                    stack[top++] = idx + 1
                }
                if (y > 0 && mask[idx - width] && !seen[idx - width]) {
                    seen[idx - width] = true
                    stack[top++] = idx - width
                }
                if (y + 1 < height && mask[idx + width] && !seen[idx + width]) {
                    seen[idx + width] = true
                    stack[top++] = idx + width
                }
            }
            boxes.add(box)
        }

        // 徽章中间那道深红斜杠比面板还暗，会把红色圆环切成两个弧段。弧段本身又矮又长，
        // 会被长宽比过滤掉，所以先把贴得很近、体量相当的框合并回一个整圆。
        val gap = 5
        var merged = true
        while (merged) {
            merged = false
            loop@ for (i in boxes.indices) {
                for (j in i + 1 until boxes.size) {
                    val a = boxes[i]
                    val b = boxes[j]
                    val near = a.minX - gap <= b.maxX && b.minX - gap <= a.maxX &&
                        a.minY - gap <= b.maxY && b.minY - gap <= a.maxY
                    if (!near) continue
                    val ratio = max(a.area, b.area).toFloat() / min(a.area, b.area)
                    if (ratio > 2.5f) continue
                    val aw = a.maxX - a.minX + 1
                    val bw = b.maxX - b.minX + 1
                    if (max(aw, bw).toFloat() / min(aw, bw) > 2f) continue
                    // 合并后的外框不能比原框大太多：圆弧合回整圆只会长一点点（约 1.3 倍），
                    // 但一枚徽章和旁边的红色碎片反复合并会长成 85×78 的大块，
                    // 半径跟其他两枚差一倍，整条线就凑不齐了
                    val ah = a.maxY - a.minY + 1
                    val bh = b.maxY - b.minY + 1
                    val uw = max(a.maxX, b.maxX) - min(a.minX, b.minX) + 1
                    val uh = max(a.maxY, b.maxY) - min(a.minY, b.minY) + 1
                    if (uw > max(aw, bw) * 1.45f || uh > max(ah, bh) * 1.45f) continue
                    boxes[i] = a.merge(b)
                    boxes.removeAt(j)
                    merged = true
                    break@loop
                }
            }
        }

        val candidates = ArrayList<Badge>()
        for (box in boxes) {
            val bw = box.maxX - box.minX + 1
            val bh = box.maxY - box.minY + 1
            val aspect = bw.toFloat() / bh
            val fill = box.area.toFloat() / (bw * bh)
            val r = (bw + bh) / 4f
            if (box.area < 120 || box.area > 12000) continue
            if (aspect < 0.6f || aspect > 1.6f) continue
            if (fill < 0.35f || fill > 0.92f) continue
            if (r < 5f || r > 70f) continue
            val cx = box.sumX.toFloat() / box.area
            val cy = box.sumY.toFloat() / box.area
            candidates.add(
                Badge(
                    cx = cx,
                    cy = cy,
                    r = r,
                    side = if (ringIsBlue(pixels, width, height, cx, cy, r)) {
                        BadgeSide.ALLY
                    } else {
                        BadgeSide.ENEMY
                    },
                ),
            )
        }

        return pickRows(candidates)
    }

    fun recognize(
        pixels: IntArray,
        width: Int,
        height: Int,
        features: PinFeatures,
        options: RecognizeOptions = RecognizeOptions(),
    ): List<BanHit> {
        val badges = detectBadges(pixels, width, height)
        val ranked = badges.map { rank(it, pixels, width, height, features, options) }
        // 采样区域整片死板（全黑/全同色）时一个候选都算不出来，这种徽章直接丢掉，
        // 不要留个 -1 的空 id 让上层去填空槽
        val usable = badges.indices.filter { ranked[it].isNotEmpty() }

        // 注意：两个徽章命中同一个英雄是**正常**的——敌我双方可以禁同一个英雄，
        // 所以这里不做去重，每个徽章各取各的最高分。
        return usable.map { i ->
            val pick = ranked[i].first()
            val runnerUp = ranked[i].firstOrNull { it.first != pick.first }?.second ?: -1f
            BanHit(
                brawlerId = features.ids[pick.first],
                score = pick.second,
                margin = pick.second - runnerUp,
                alternatives = ranked[i]
                    .asSequence()
                    .filter { it.first != pick.first }
                    .take(options.alternativeCount)
                    .map { features.ids[it.first] }
                    .toList(),
                badge = badges[i],
            )
        }
    }

    /**
     * 按用户框好的 6 个区域识别，不做任何位置搜索。
     *
     * 框是用户拖紧的，每格归一化之后几何完全确定，所以换平板、换分辨率都一样。
     * 打分口径和自动路径一致（RGB 三通道 NCC），只是位置不用搜了，快得多。
     */
    fun recognizeAt(
        pixels: IntArray,
        width: Int,
        height: Int,
        calibration: BanCalibration,
        features: PinFeatures,
        options: RecognizeOptions = RecognizeOptions(),
    ): List<BanHit> {
        val fn = features.fine
        val noCover = BooleanArray(fn * fn)
        return calibration.boxes.mapIndexed { slot, box ->
            val patch = Patch(fn)
            sampleRect(pixels, width, height, box, fn, patch)
            val ranked = (0 until features.count)
                .map { id ->
                    id to rgbNccFine(patch, features.fineRgb, features.fineAlpha, id, fn, noCover)
                }
                .filter { it.second > 0f }
                .sortedByDescending { it.second }
            val best = ranked.firstOrNull()
            val runnerUp = ranked.firstOrNull { it.first != best?.first }?.second ?: -1f
            BanHit(
                brawlerId = best?.let { features.ids[it.first] } ?: -1,
                score = best?.second ?: -1f,
                margin = (best?.second ?: -1f) - runnerUp,
                alternatives = ranked.drop(1).take(options.alternativeCount)
                    .map { features.ids[it.first] },
                badge = Badge(
                    cx = ((box.left + box.right) / 2f) * width,
                    cy = ((box.top + box.bottom) / 2f) * height,
                    r = box.width * width / 8f,
                    side = if (slot < BanCalibration.SLOT_COUNT / 2) {
                        BadgeSide.ALLY
                    } else {
                        BadgeSide.ENEMY
                    },
                ),
            )
        }
    }

    /** 把一块任意比例的矩形区域面积平均成 n×n */
    private fun sampleRect(
        pixels: IntArray,
        width: Int,
        height: Int,
        box: BanCalibration.Box,
        n: Int,
        out: Patch,
    ) {
        val x0 = box.left * width
        val y0 = box.top * height
        val w = box.width * width
        val h = box.height * height
        for (i in 0 until n) {
            val sy0 = max(0, (y0 + i * h / n).roundToInt())
            val sy1 = max(sy0 + 1, (y0 + (i + 1) * h / n).roundToInt())
            for (j in 0 until n) {
                val sx0 = max(0, (x0 + j * w / n).roundToInt())
                val sx1 = max(sx0 + 1, (x0 + (j + 1) * w / n).roundToInt())
                var sr = 0
                var sg = 0
                var sb = 0
                var c = 0
                for (sy in sy0 until min(sy1, height)) {
                    val row = sy * width
                    for (sx in sx0 until min(sx1, width)) {
                        val p = pixels[row + sx]
                        sr += (p shr 16) and 0xFF
                        sg += (p shr 8) and 0xFF
                        sb += p and 0xFF
                        c++
                    }
                }
                val o = i * n + j
                out.r[o] = sr
                out.g[o] = sg
                out.b[o] = sb
                out.cnt[o] = c
                out.gray[o] = if (c > 0) (0.299f * sr + 0.587f * sg + 0.114f * sb) / c else 0f
            }
        }
    }

    /** 一个徽章在短名单里每个模板的最高分，按分数降序 */
    internal fun rank(
        badge: Badge,
        pixels: IntArray,
        width: Int,
        height: Int,
        features: PinFeatures,
        options: RecognizeOptions,
    ): List<Pair<Int, Float>> {
        val fn = features.fine
        val cn = features.coarse
        val coarseN = options.coarseSize.coerceIn(cn, fn)
        val coarseGray = if (coarseN == fn) features.fineGray else features.coarseGray
        val coarseAlpha = if (coarseN == fn) features.fineAlpha else features.coarseAlpha
        val count = features.count
        val base = 2.2f * badge.r * 2f
        // 每个模板只留它自己的最高分位置，否则同一个模板会在不同位置重复占满候选位，
        // 精修阶段就看不到别的英雄了（实测会退化成一个英雄连中）。
        val bestScore = FloatArray(count) { -1f }
        val bestX = FloatArray(count)
        val bestY = FloatArray(count)
        val bestSize = FloatArray(count)

        val useColor = options.colorWeight != 0f
        val histBuf = FloatArray(PALETTE)
        val coarsePatch = Patch(coarseN)
        val finePatch = Patch(fn)

        // 粗搜在 16×16 上排名：这个分辨率相当于先低通，对位置误差宽容；
        // 换成 32×32 反而更差（同一批样本 12/15 → 11/15，还慢 18 倍），
        // 因为 32×32 上 alpha 交集只剩两成格子，半像素错位就把相关峰打掉。
        // 锐利度交给精修，不靠粗筛。
        val step = options.coarseGrid - 1
        for (s in 0 until options.scaleSteps) {
            val size = base * (0.85f + 0.6f * s / (options.scaleSteps - 1))
            for (gy in 0..step) {
                val dy = (options.coarseCenterY - options.coarseRange +
                    2f * options.coarseRange * gy / step) * size
                for (gx in 0..step) {
                    val dx = (options.coarseCenterX - options.coarseRange +
                        2f * options.coarseRange * gx / step) * size
                    val x = badge.cx + dx - size / 2f
                    val y = badge.cy + dy - size / 2f
                    samplePatch(pixels, width, height, x, y, size, coarseN, coarsePatch)
                    val cov = badgeCoverage(badge, x, y, size, coarseN)
                    if (useColor) paletteHistogram(coarsePatch, coarseN, cov, histBuf)
                    for (k in 0 until count) {
                        if (useColor) {
                            val hi = histogramIntersection(
                                histBuf,
                                features.colorHistogram,
                                k * PALETTE,
                            )
                            if (hi < options.histogramGate) continue
                        }
                        val sc = if (options.metric == Metric.RGB) {
                            rgbNcc(
                                coarsePatch,
                                features.coarseRgb,
                                coarseAlpha,
                                k,
                                coarseN,
                                cov,
                            )
                        } else {
                            ncc(
                                coarsePatch.gray,
                                coarseGray,
                                k * coarseN * coarseN,
                                coarseAlpha,
                                cov,
                                coarseN,
                            )
                        }
                        if (sc <= 0f) continue
                        // 颜色和位置一起判：只在最后比颜色的话，比的是「灰度觉得最像的地方」，
                        // 每个候选都只有 0.70 上下，完全没有区分度（实测过）。
                        val total = if (useColor) {
                            sc + options.colorWeight *
                                (histogramIntersection(histBuf, features.colorHistogram, k * PALETTE) - COLOR_NEUTRAL)
                        } else {
                            sc
                        }
                        if (total > bestScore[k]) {
                            bestScore[k] = total
                            bestX[k] = x
                            bestY[k] = y
                            bestSize[k] = size
                        }
                    }
                }
            }
        }

        val order = (0 until count)
            .filter { bestScore[it] > 0f }
            .sortedByDescending { bestScore[it] }
            .take(options.refineCount)

        // 粗网格步长还有十几个像素，位置和尺寸都要再局部搜一遍——
        // 差半个身位就足以把正确英雄从 0.8 压到 0.5。
        val refineStep = options.refineGrid - 1
        val scaleStep = options.refineScaleSteps - 1
        return order.map { id ->
            var top = -1f
            for (si in 0..scaleStep) {
                val ds = -options.refineScaleRange +
                    2f * options.refineScaleRange * si / scaleStep
                val size = bestSize[id] * (1f + ds)
                for (oi in 0..refineStep) {
                    val oy = -options.refineRange + 2f * options.refineRange * oi / refineStep
                    for (oj in 0..refineStep) {
                        val ox = -options.refineRange + 2f * options.refineRange * oj / refineStep
                        val x = bestX[id] + ox * bestSize[id] - (size - bestSize[id]) / 2f
                        val y = bestY[id] + oy * bestSize[id] - (size - bestSize[id]) / 2f
                        samplePatch(pixels, width, height, x, y, size, fn, finePatch)
                        val cov = badgeCoverage(badge, x, y, size, fn)
                        if (useColor) paletteHistogram(finePatch, fn, cov, histBuf)
                        val sc = if (options.metric == Metric.RGB) {
                            rgbNccFine(finePatch, features.fineRgb, features.fineAlpha, id, fn, cov)
                        } else {
                            ncc(
                                finePatch.gray,
                                features.fineGray,
                                id * fn * fn,
                                features.fineAlpha,
                                cov,
                                fn,
                            )
                        }
                        if (sc <= 0f) continue
                        val total = if (useColor) {
                            sc + options.colorWeight *
                                (histogramIntersection(histBuf, features.colorHistogram, id * PALETTE) - COLOR_NEUTRAL)
                        } else {
                            sc
                        }
                        if (total > top) top = total
                    }
                }
            }
            id to top
        }.sortedByDescending { it.second }
    }

    /* ------------------------------------------------------------------ *
     * 内部实现
     * ------------------------------------------------------------------ */

    private class Box(width: Int, height: Int) {
        var minX = width
        var minY = height
        var maxX = 0
        var maxY = 0
        var area = 0
        var sumX = 0
        var sumY = 0

        fun add(x: Int, y: Int) {
            area++
            sumX += x
            sumY += y
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
        }

        fun merge(other: Box): Box {
            val out = Box(maxX + 1, maxY + 1)
            out.minX = min(minX, other.minX)
            out.minY = min(minY, other.minY)
            out.maxX = max(maxX, other.maxX)
            out.maxY = max(maxY, other.maxY)
            out.area = area + other.area
            out.sumX = sumX + other.sumX
            out.sumY = sumY + other.sumY
            return out
        }
    }

    /**
     * 从候选里挑出「排成一条线且间距均匀」的组。
     *
     * 名单面板的两队 ban 位一定是三个一组等距排列（横排或竖排）；网格里的零散
     * 角标凑不出这种结构，这一步就是靠结构把它们过滤掉的。
     */
    private fun pickRows(candidates: List<Badge>): List<Badge> {
        class Line(val members: List<Badge>, val spread: Float, val vertical: Boolean) {
            val medianX: Float
                get() = members.map { it.cx }.sorted()[members.size / 2]

            /**
             * 归属看排列方向，不看颜色：我方 ban 位竖着排（上下三个），敌方横着排。
             * 之前按徽章外圈采样判蓝/红，在深色面板上会漏判，把一条竖线拆成 2+4。
             */
            val side: BadgeSide get() = if (vertical) BadgeSide.ALLY else BadgeSide.ENEMY
        }

        val lines = ArrayList<Line>()
        for (horizontal in booleanArrayOf(true, false)) {
            for (base in candidates) {
                val tol = max(4f, base.r * 0.9f)
                val group = candidates.filter { c ->
                    abs(c.r - base.r) <= base.r * 0.35f &&
                        abs(if (horizontal) c.cy - base.cy else c.cx - base.cx) <= tol
                }
                if (group.size < 3) continue
                val sorted = group.sortedBy { if (horizontal) it.cx else it.cy }
                val gaps = sorted.zipWithNext { a, b -> if (horizontal) b.cx - a.cx else b.cy - a.cy }
                val minGap = gaps.min()
                val maxGap = gaps.max()
                if (minGap < base.r * 2.2f) continue
                if (maxGap / minGap > 1.3f) continue
                lines.add(Line(sorted.take(3), maxGap / minGap, vertical = !horizontal))
            }
        }

        // 名单面板在屏幕左侧、英雄网格在右侧，两边都会出现同款徽章（网格用同一个
        // 符号标「已禁用」）。按中位 x 从左往右取，先拿到的就是名单面板的两组。
        lines.sortWith(compareBy({ it.medianX }, { it.spread }))

        val picked = ArrayList<Badge>()
        val sides = HashSet<BadgeSide>()
        for (line in lines) {
            if (picked.size >= 6) break
            var side = line.side
            // 方向已经用过（例如网格里的「已禁用」格子也连成一条横线），退回按外圈颜色判
            if (side in sides) {
                side = if (line.members.count { it.side == BadgeSide.ALLY } * 2 > line.members.size) {
                    BadgeSide.ALLY
                } else {
                    BadgeSide.ENEMY
                }
            }
            // 每边只认最靠左的那一组：网格里同一批「已禁用」格子也会连成一条线，
            // 但它和名单面板同属一边，取左优先就自动把它排除了。
            if (side in sides) continue
            val clash = line.members.any { c ->
                picked.any { p -> abs(p.cx - c.cx) < 3f && abs(p.cy - c.cy) < 3f }
            }
            if (clash) continue
            sides.add(side)
            picked.addAll(line.members.map { it.copy(side = side) })
        }

        // 结构没认出来时：只有零星一两个（可能 ban 位还没揭晓完）就照单返回，
        // 由调用方按置信度取舍；一堆散落的（多半是网格里的角标）一律丢掉。
        if (picked.isNotEmpty()) {
            // 同一枚徽章可能因为弧段没合并干净被算两次，按距离去重
            val deduped = ArrayList<Badge>()
            for (b in picked) {
                val dup = deduped.any {
                    abs(it.cx - b.cx) < b.r * 1.2f && abs(it.cy - b.cy) < b.r * 1.2f
                }
                if (!dup) deduped.add(b)
            }
            return deduped
        }
        return if (candidates.size <= 3) candidates else emptyList()
    }

    /** 徽章外圈采样：偏蓝判己方（蓝面板），否则判敌方（红面板） */
    private fun ringIsBlue(
        pixels: IntArray,
        width: Int,
        height: Int,
        cx: Float,
        cy: Float,
        r: Float,
    ): Boolean {
        val samples = ArrayList<IntArray>(12)
        for (k in 0 until 12) {
            val a = k / 12f * 2f * PI.toFloat()
            val x = (cx + cos(a) * r * 2.8f).roundToInt()
            val y = (cy + sin(a) * r * 2.8f).roundToInt()
            if (x < 0 || y < 0 || x >= width || y >= height) continue
            val p = pixels[y * width + x]
            samples.add(intArrayOf((p shr 16) and 0xFF, (p shr 8) and 0xFF, p and 0xFF))
        }
        if (samples.size < 4) return false
        // 按蓝通道排序取中位样本，再看这个样本本身偏不偏蓝——比「先算差值再取中位」稳，
        // 面板和图标混在采样环里时，差值的分布会被两极拉扯。
        val mid = samples.sortedBy { it[2] }[samples.size / 2]
        return mid[2] > mid[0] + 25
    }

    /** 面积平均采样成 n×n 的 RGB，用于颜色比对 */
    private fun sampleColor(
        pixels: IntArray,
        width: Int,
        height: Int,
        x: Float,
        y: Float,
        size: Float,
        n: Int,
    ): IntArray {
        val out = IntArray(n * n * 3)
        for (i in 0 until n) {
            val sy0 = max(0, (y + i * size / n).roundToInt())
            val sy1 = max(sy0 + 1, (y + (i + 1) * size / n).roundToInt())
            for (j in 0 until n) {
                val sx0 = max(0, (x + j * size / n).roundToInt())
                val sx1 = max(sx0 + 1, (x + (j + 1) * size / n).roundToInt())
                var r = 0
                var g = 0
                var b = 0
                var cnt = 0
                for (sy in sy0 until min(sy1, height)) {
                    val row = sy * width
                    for (sx in sx0 until min(sx1, width)) {
                        val p = pixels[row + sx]
                        r += (p shr 16) and 0xFF
                        g += (p shr 8) and 0xFF
                        b += p and 0xFF
                        cnt++
                    }
                }
                val o = (i * n + j) * 3
                if (cnt > 0) {
                    out[o] = r / cnt
                    out[o + 1] = g / cnt
                    out[o + 2] = b / cnt
                }
            }
        }
        return out
    }

    /**
     * 一次采样同时拿到灰度和颜色。
     *
     * 每个格子只累加 R/G/B 三个和，灰度在最后按格子的均值算——比逐像素乘三个系数
     * 便宜，而且颜色层（8×8）正好是灰度层（16×16 或 32×32）的整数倍分块，
     * 直接从同一份累加结果里平均出来，不用再扫一遍图像。
     *
     * 为什么颜色必须和搜索绑在一起：位置是灰度选出来的，如果只在最后拿那个位置比颜色，
     * 比的是「灰度认为最像的地方」，颜色再准也救不回来（实测每个候选都只有 0.70 左右，
     * 完全没有区分度）。
     */
    private class Patch(n: Int) {
        val r = IntArray(n * n)
        val g = IntArray(n * n)
        val b = IntArray(n * n)
        val cnt = IntArray(n * n)
        val gray = FloatArray(n * n)
    }

    private fun samplePatch(
        pixels: IntArray,
        width: Int,
        height: Int,
        x: Float,
        y: Float,
        size: Float,
        n: Int,
        out: Patch,
    ) {
        for (i in 0 until n) {
            val sy0 = max(0, (y + i * size / n).roundToInt())
            val sy1 = max(sy0 + 1, (y + (i + 1) * size / n).roundToInt())
            for (j in 0 until n) {
                val sx0 = max(0, (x + j * size / n).roundToInt())
                val sx1 = max(sx0 + 1, (x + (j + 1) * size / n).roundToInt())
                var sr = 0
                var sg = 0
                var sb = 0
                var c = 0
                for (sy in sy0 until min(sy1, height)) {
                    val row = sy * width
                    for (sx in sx0 until min(sx1, width)) {
                        val p = pixels[row + sx]
                        sr += (p shr 16) and 0xFF
                        sg += (p shr 8) and 0xFF
                        sb += p and 0xFF
                        c++
                    }
                }
                val o = i * n + j
                out.r[o] = sr
                out.g[o] = sg
                out.b[o] = sb
                out.cnt[o] = c
                out.gray[o] = if (c > 0) {
                    (0.299f * sr + 0.587f * sg + 0.114f * sb) / c
                } else {
                    0f
                }
            }
        }
    }

    /**
     * 三通道 NCC：把每个格子当成一个 RGB 向量，逐通道减均值后算整体相关。
     *
     * 为什么不是直接比 RGB 差值：L1 距离对位移极其敏感，搜索网格差几个像素就直接崩，
     * 结果会选中「颜色平均」的模板（实测 0/15）。逐通道减均值再归一化，既保留了
     * 颜色差异（深蓝不会匹配黄色），又和灰度 NCC 一样耐位置误差。
     */
    private fun rgbNcc(
        patch: Patch,
        rgb: IntArray,
        alpha: BooleanArray,
        id: Int,
        n: Int,
        cov: BooleanArray,
    ): Float {
        val base = id * n * n * 3
        val aBase = id * n * n
        var sPr = 0.0
        var sPg = 0.0
        var sPb = 0.0
        var sTr = 0.0
        var sTg = 0.0
        var sTb = 0.0
        var cnt = 0
        for (i in 0 until n * n) {
            val c = patch.cnt[i]
            if (c == 0 || cov[i] || !alpha[aBase + i]) continue
            val o = base + i * 3
            sPr += patch.r[i].toDouble() / c
            sPg += patch.g[i].toDouble() / c
            sPb += patch.b[i].toDouble() / c
            sTr += rgb[o].toDouble()
            sTg += rgb[o + 1].toDouble()
            sTb += rgb[o + 2].toDouble()
            cnt++
        }
        if (cnt < n * n * 0.08) return -1f
        val mPr = sPr / cnt
        val mPg = sPg / cnt
        val mPb = sPb / cnt
        val mTr = sTr / cnt
        val mTg = sTg / cnt
        val mTb = sTb / cnt
        var dot = 0.0
        var na = 0.0
        var nb = 0.0
        for (i in 0 until n * n) {
            val c = patch.cnt[i]
            if (c == 0 || cov[i] || !alpha[aBase + i]) continue
            val o = base + i * 3
            val ar = patch.r[i].toDouble() / c - mPr
            val ag = patch.g[i].toDouble() / c - mPg
            val ab = patch.b[i].toDouble() / c - mPb
            val br = rgb[o].toDouble() - mTr
            val bg = rgb[o + 1].toDouble() - mTg
            val bb = rgb[o + 2].toDouble() - mTb
            dot += ar * br + ag * bg + ab * bb
            na += ar * ar + ag * ag + ab * ab
            nb += br * br + bg * bg + bb * bb
        }
        val denom = sqrt(na * nb)
        if (denom < 1e-6) return -1f
        return (dot / denom).toFloat()
    }

    /** 32×32 版本：模板 RGB 以 ByteArray 存，逻辑和 [rgbNcc] 一致 */
    private fun rgbNccFine(
        patch: Patch,
        rgb: ByteArray,
        alpha: BooleanArray,
        id: Int,
        n: Int,
        cov: BooleanArray,
    ): Float {
        val base = id * n * n * 3
        val aBase = id * n * n
        var sPr = 0.0
        var sPg = 0.0
        var sPb = 0.0
        var sTr = 0.0
        var sTg = 0.0
        var sTb = 0.0
        var cnt = 0
        for (i in 0 until n * n) {
            val c = patch.cnt[i]
            if (c == 0 || cov[i] || !alpha[aBase + i]) continue
            val o = base + i * 3
            sPr += patch.r[i].toDouble() / c
            sPg += patch.g[i].toDouble() / c
            sPb += patch.b[i].toDouble() / c
            sTr += (rgb[o].toInt() and 0xFF).toDouble()
            sTg += (rgb[o + 1].toInt() and 0xFF).toDouble()
            sTb += (rgb[o + 2].toInt() and 0xFF).toDouble()
            cnt++
        }
        if (cnt < n * n * 0.08) return -1f
        val mPr = sPr / cnt
        val mPg = sPg / cnt
        val mPb = sPb / cnt
        val mTr = sTr / cnt
        val mTg = sTg / cnt
        val mTb = sTb / cnt
        var dot = 0.0
        var na = 0.0
        var nb = 0.0
        for (i in 0 until n * n) {
            val c = patch.cnt[i]
            if (c == 0 || cov[i] || !alpha[aBase + i]) continue
            val o = base + i * 3
            val ar = patch.r[i].toDouble() / c - mPr
            val ag = patch.g[i].toDouble() / c - mPg
            val ab = patch.b[i].toDouble() / c - mPb
            val br = (rgb[o].toInt() and 0xFF).toDouble() - mTr
            val bg = (rgb[o + 1].toInt() and 0xFF).toDouble() - mTg
            val bb = (rgb[o + 2].toInt() and 0xFF).toDouble() - mTb
            dot += ar * br + ag * bg + ab * bb
            na += ar * ar + ag * ag + ab * ab
            nb += br * br + bg * bg + bb * bb
        }
        val denom = sqrt(na * nb)
        if (denom < 1e-6) return -1f
        return (dot / denom).toFloat()
    }

    /**
     * 按格子统计 9 个色桶的占比，再和模板的分布比（直方图交集）。
     *
     * 为什么按占比而不是逐格比色度：逐格色度对黑色/深蓝这类暗部几乎为 0，
     * 于是「一片黑」对「一片黄」也能拿到 0.7，全库最黑的 CROW 成了百搭模板。
     * 分成桶之后黑色有自己的一格，占比一差就露馅。
     *
     * 只统计中间那块（四周各让掉 1/16）：窗口往往比图标略大，边缘一圈是槽位底色，
     * 不剔掉会把红底算进分布里。
     */
    private fun paletteHistogram(
        patch: Patch,
        n: Int,
        cov: BooleanArray,
        out: FloatArray,
    ) {
        out.fill(0f)
        var total = 0f
        val margin = n / 5
        for (y in margin until n - margin) {
            for (x in margin until n - margin) {
                val i = y * n + x
                val c = patch.cnt[i]
                if (c == 0 || cov[i]) continue
                val bin = paletteBin(patch.r[i] / c, patch.g[i] / c, patch.b[i] / c)
                out[bin] += c.toFloat()
                total += c
            }
        }
        if (total > 0f) for (i in out.indices) out[i] /= total
    }

    /** 直方图交集：完全一致是 1，毫无重叠是 0 */
    private fun histogramIntersection(a: FloatArray, b: IntArray, bBase: Int): Float {
        var sum = 0f
        for (i in a.indices) sum += min(a[i], b[bBase + i] / 255f)
        return sum
    }

    /**
     * 黑 / 灰 / 白 / 红 / 黄 / 绿 / 蓝 / 紫 / 粉。
     * 判定必须和 `scripts/build-pin-features.py` 的 `palette_bin` 逐字一致，
     * 改一边就要同步改另一边。
     */
    private fun paletteBin(r: Int, g: Int, b: Int): Int {
        val mx = max(r, max(g, b))
        val mn = min(r, min(g, b))
        val v = mx / 255f
        if (v < 0.20f) return 0
        val s = if (mx == 0) 0f else (mx - mn).toFloat() / mx
        if (s < 0.22f) return if (v > 0.75f) 2 else 1
        val d = (mx - mn).toFloat()
        val h = when (mx) {
            r -> (60f * (g - b) / d + 360f) % 360f
            g -> 60f * (b - r) / d + 120f
            else -> 60f * (r - g) / d + 240f
        }
        return when {
            h < 20f || h >= 340f -> 3
            h < 65f -> 4
            h < 160f -> 5
            h < 250f -> 6
            h < 290f -> 7
            else -> 8
        }
    }

    /**
     * 一次采样同时拿到灰度和颜色。
     *
     * 每个格子只累加 R/G/B 三个和，灰度在最后按格子的均值算——比逐像素乘三个系数
     * 便宜，而且颜色层（8×8）正好是灰度层（16×16 或 32×32）的整数倍分块，
     * 直接从同一份累加结果里平均出来，不用再扫一遍图像。
     *
     * 为什么颜色必须和搜索绑在一起：位置是灰度选出来的，如果只在最后拿那个位置比颜色，
     * 比的是「灰度认为最像的地方」，颜色再准也救不回来（实测每个候选都只有 0.70 左右，
     * 完全没有区分度）。
     */
    /** 禁止符号覆盖的格子置 true，比对时跳过 */
    private fun badgeCoverage(
        badge: Badge,
        x: Float,
        y: Float,
        size: Float,
        n: Int,
    ): BooleanArray {
        val cov = BooleanArray(n * n)
        val rr = badge.r * badge.r
        for (i in 0 until n) {
            val py = y + (i + 0.5f) * size / n - badge.cy
            for (j in 0 until n) {
                val px = x + (j + 0.5f) * size / n - badge.cx
                if (px * px + py * py <= rr) cov[i * n + j] = true
            }
        }
        return cov
    }

    /** 只在 alpha 覆盖且未被徽章遮挡的格子上算零均值归一化相关 */
    private fun ncc(
        input: FloatArray,
        tmpl: IntArray,
        base: Int,
        alpha: BooleanArray,
        cov: BooleanArray?,
        n: Int,
    ): Float {
        var sx = 0.0
        var sy = 0.0
        var sxx = 0.0
        var syy = 0.0
        var sxy = 0.0
        var cnt = 0
        for (i in 0 until n * n) {
            if (!alpha[base + i]) continue
            if (cov != null && cov[i]) continue
            val a = input[i].toDouble()
            val b = tmpl[base + i].toDouble()
            sx += a
            sy += b
            sxx += a * a
            syy += b * b
            sxy += a * b
            cnt++
        }
        if (cnt < n * n * 0.12) return -1f
        val denom = sqrt((sxx - sx * sx / cnt) * (syy - sy * sy / cnt))
        if (denom < 1e-6) return -1f
        return ((sxy - sx * sy / cnt) / denom).toFloat()
    }
}
