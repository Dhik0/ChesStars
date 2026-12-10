package com.brawldraft.assistant.data.capture

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * pick 位识别。
 *
 * 游戏在 pick 位显示的是英雄横版头像（Fan Kit `Portrait_XXX`）的**放大裁切**：
 * 同一张头像只露出一块，而且不同英雄露出的比例不一样。所以不能整张模板直接比
 * （实测只有 0.2~0.3），必须在模板内部搜索「哪一块、放大多少倍」。
 *
 * 两段搜索控制开销：
 *   1. 粗搜：每个英雄 3 档缩放 × 4×4 位置，8×8 分辨率——把 109 个英雄压到 10 个候选；
 *   2. 精搜：10 个候选 × 7 档缩放 × 6×6 位置，24×24 分辨率。
 *
 * 裁切框由用户自己画（设置里的 pick 位圆圈），所以这里只做一次 4% 内缩，
 * 剩下交给搜索——框稍微松一点也能找回来。
 */
object PickRecognizer {

    /** 框内缩：用户画圈时难免带一点面板底色 */
    private const val INSET = 0.04f

    private const val COARSE_N = 8
    private const val COARSE_SCALES = 5
    private const val COARSE_GRID = 5
    private const val SHORTLIST = 16
    private const val FINE_N = 24
    private const val FINE_SCALES = 7
    private const val FINE_GRID = 6

    /** 返回按分降序的 (英雄 id, 分数) */
    fun rank(
        pixels: IntArray,
        width: Int,
        height: Int,
        box: BanCalibration.Box,
        features: PickFeatures,
    ): List<Pair<Int, Float>> {
        val crop = cropOf(pixels, width, height, box) ?: return emptyList()
        val aspect = crop.w.toFloat() / crop.h

        val coarse = FloatArray(features.count) { -2f }
        for (k in 0 until features.count) {
            coarse[k] = bestScore(features, k, crop, aspect, COARSE_N, COARSE_SCALES, COARSE_GRID)
        }
        val shortlist = (0 until features.count)
            .filter { coarse[it] > -1f }
            .sortedByDescending { coarse[it] }
            .take(SHORTLIST)

        return shortlist
            .map { k ->
                features.ids[k] to bestScore(features, k, crop, aspect, FINE_N, FINE_SCALES, FINE_GRID)
            }
            .filter { it.second > 0f }
            .sortedByDescending { it.second }
    }

    private class Crop(val rgb: IntArray, val w: Int, val h: Int)

    /** 把用户框出来的区域采样成 w×h 的 RGB（内缩 [INSET]），并去掉面板底色 */
    private fun cropOf(pixels: IntArray, width: Int, height: Int, box: BanCalibration.Box): Crop? {
        var left = box.left + box.width * INSET
        var top = box.top + box.height * INSET
        var right = box.right - box.width * INSET
        var bottom = box.bottom - box.height * INSET
        if (right <= left || bottom <= top) return null

        val x0 = (left * width).roundToInt()
        val y0 = (top * height).roundToInt()
        val x1 = (right * width).roundToInt()
        val y1 = (bottom * height).roundToInt()
        if (x1 - x0 < 8 || y1 - y0 < 8) return null

        val w = x1 - x0
        val h = y1 - y0
        val rgb = IntArray(w * h * 3)
        for (y in 0 until h) {
            val sy = min(y0 + y, height - 1)
            for (x in 0 until w) {
                val p = pixels[sy * width + min(x0 + x, width - 1)]
                val o = (y * w + x) * 3
                rgb[o] = (p shr 16) and 0xFF
                rgb[o + 1] = (p shr 8) and 0xFF
                rgb[o + 2] = p and 0xFF
            }
        }
        return Crop(rgb, w, h)
    }

    /**
     * 在模板内部搜索与 crop 最像的一块。
     *
     * 窗口长宽比必须和 crop 一致——两边是同一张画的不同缩放，比例不会变。
     */
    private fun bestScore(
        features: PickFeatures,
        k: Int,
        crop: Crop,
        aspect: Float,
        n: Int,
        scaleSteps: Int,
        grid: Int,
    ): Float {
        val tw = features.widths[k]
        val th = features.heights[k]
        val rgb = features.rgb[k]
        val alpha = features.alpha[k]
        val query = downsample(crop.rgb, crop.w, crop.h, n)

        var best = -2f
        for (si in 0 until scaleSteps) {
            // 0.45 ~ 0.95：游戏露出的比例大概在这个区间
            val scale = 0.45f + 0.5f * si / max(1, scaleSteps - 1)
            var ww = (tw * scale).roundToInt()
            var wh = (ww / aspect).roundToInt()
            if (wh > th) {
                wh = th
                ww = (wh * aspect).roundToInt()
            }
            if (ww < 8 || wh < 8) continue
            val maxX = tw - ww
            val maxY = th - wh
            if (maxX < 0 || maxY < 0) continue
            for (gy in 0 until grid) {
                val y = (maxY * gy / max(1, grid - 1))
                for (gx in 0 until grid) {
                    val x = (maxX * gx / max(1, grid - 1))
                    val score = ncc(rgb, alpha, tw, x, y, ww, wh, query, n)
                    if (score > best) best = score
                }
            }
        }
        return best
    }

    /** 把一块区域面积平均成 n×n 的 RGB */
    private fun downsample(src: IntArray, w: Int, h: Int, n: Int): FloatArray {
        val out = FloatArray(n * n * 3)
        for (i in 0 until n) {
            val sy0 = i * h / n
            val sy1 = max(sy0 + 1, (i + 1) * h / n)
            for (j in 0 until n) {
                val sx0 = j * w / n
                val sx1 = max(sx0 + 1, (j + 1) * w / n)
                var r = 0
                var g = 0
                var b = 0
                var c = 0
                for (y in sy0 until min(sy1, h)) {
                    val row = y * w
                    for (x in sx0 until min(sx1, w)) {
                        val o = (row + x) * 3
                        r += src[o]
                        g += src[o + 1]
                        b += src[o + 2]
                        c++
                    }
                }
                val o = (i * n + j) * 3
                if (c > 0) {
                    out[o] = r.toFloat() / c
                    out[o + 1] = g.toFloat() / c
                    out[o + 2] = b.toFloat() / c
                }
            }
        }
        return out
    }

    /** 模板里取一块 ww×wh，缩到 n×n，和 query 做三通道相关 */
    private fun ncc(
        rgb: ByteArray,
        alpha: BooleanArray,
        tw: Int,
        x0: Int,
        y0: Int,
        ww: Int,
        wh: Int,
        query: FloatArray,
        n: Int,
    ): Float {
        var sumA = 0.0
        var sumB = 0.0
        var dot = 0.0
        var na = 0.0
        var nb = 0.0
        var cnt = 0
        val tmp = FloatArray(n * n * 3)
        for (i in 0 until n) {
            val sy0 = y0 + i * wh / n
            val sy1 = max(sy0 + 1, y0 + (i + 1) * wh / n)
            for (j in 0 until n) {
                val sx0 = x0 + j * ww / n
                val sx1 = max(sx0 + 1, x0 + (j + 1) * ww / n)
                var r = 0
                var g = 0
                var b = 0
                var c = 0
                for (y in sy0 until min(sy1, y0 + wh)) {
                    val row = y * tw
                    for (x in sx0 until min(sx1, x0 + ww)) {
                        val ai = row + x
                        if (ai !in alpha.indices || !alpha[ai]) continue
                        val o = ai * 3
                        r += rgb[o].toInt() and 0xFF
                        g += rgb[o + 1].toInt() and 0xFF
                        b += rgb[o + 2].toInt() and 0xFF
                        c++
                    }
                }
                val o = (i * n + j) * 3
                if (c > 0) {
                    tmp[o] = r.toFloat() / c
                    tmp[o + 1] = g.toFloat() / c
                    tmp[o + 2] = b.toFloat() / c
                    cnt++
                }
            }
        }
        if (cnt < n * n / 3) return -1f
        for (i in 0 until n * n * 3) {
            sumA += tmp[i]
            sumB += query[i]
        }
        val ma = sumA / (n * n * 3)
        val mb = sumB / (n * n * 3)
        for (i in 0 until n * n * 3) {
            val a = tmp[i] - ma
            val b = query[i] - mb
            dot += a * b
            na += a * a
            nb += b * b
        }
        val denom = sqrt(na * nb)
        return if (denom < 1e-6) -1f else (dot / denom).toFloat()
    }
}
