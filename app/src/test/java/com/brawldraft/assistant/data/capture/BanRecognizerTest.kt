package com.brawldraft.assistant.data.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.hypot

/**
 * 识别管线的自洽性测试。
 *
 * 不依赖任何真实截图：用特征文件里的模板本身拼一张假截图（底板 + 图标 + 禁止符号），
 * 再让识别器把它认回来。只要这条能过，说明采样口径、掩膜、尺寸/位置搜索、
 * 归一化相关这几段数学是自洽的——真机上认不出来就只可能是素材或对齐问题，
 * 而不是代码本身错。
 */
class BanRecognizerTest {

    private val features: PinFeatures by lazy {
        PinFeatures.parse(File("src/main/assets/pins/features.bin").readBytes())
    }

    private val width = 320
    private val height = 160

    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    private fun drawBadge(pixels: IntArray, cx: Float, cy: Float, r: Float) {
        for (y in (cy - r).toInt()..(cy + r).toInt()) {
            for (x in (cx - r).toInt()..(cx + r).toInt()) {
                if (x < 0 || y < 0 || x >= width || y >= height) continue
                if (hypot(x - cx, y - cy) > r) continue
                val slash = kotlin.math.abs(x - cx + (y - cy)) < r * 0.28f
                pixels[y * width + x] = if (slash) argb(120, 10, 10) else argb(214, 45, 38)
            }
        }
    }

    // 96 = 32×3，模板的每个 32×32 格子正好铺 3×3 像素，避免最近邻放大的锯齿
    // 反过来污染「能不能认回自己」这件事
    private fun synth(index: Int, size: Int = 96): IntArray =
        blank().also { paint(it, index, 40, 24, size) }

    private fun blank() = IntArray(width * height) { argb(22, 52, 186) }

    /**
     * 把第 index 个模板画成一张 size×size 的图标，并在右下角压上禁止符号。
     *
     * 用模板自带的 RGB 画（不是灰度）——识别器的默认打分是三通道 NCC，
     * 拿灰图去比彩色模板等于故意制造的错配，测的就不是管线自洽性了。
     */
    private fun paint(pixels: IntArray, index: Int, ox: Int, oy: Int, size: Int = 96) {
        val n = features.fine
        val base = index * n * n
        for (y in 0 until size) {
            for (x in 0 until size) {
                val i = y * n / size * n + x * n / size
                if (!features.fineAlpha[base + i]) continue
                val o = (base + i) * 3
                pixels[(oy + y) * width + ox + x] = argb(
                    features.fineRgb[o].toInt() and 0xFF,
                    features.fineRgb[o + 1].toInt() and 0xFF,
                    features.fineRgb[o + 2].toInt() and 0xFF,
                )
            }
        }
        drawBadge(pixels, ox + size * 0.86f, oy + size * 0.86f, size * 0.24f)
    }

    @Test
    fun `特征文件覆盖全部英雄`() {
        assertTrue("英雄数量异常：${features.count}", features.count in 100..200)
        assertEquals(16, features.coarse)
        assertEquals(32, features.fine)
        assertTrue(features.ids.all { it > 0 })
    }

    @Test
    fun `模板渲染回假截图后能认回自己`() {
        val probes = listOf(0, 5, 12, 20, 31, 47, 60, 82, 100, 108)
        val wrong = probes.mapNotNull { index ->
            val hit = BanRecognizer.recognize(synth(index), width, height, features).firstOrNull()
            if (hit != null && hit.brawlerId == features.ids[index]) {
                null
            } else {
                "${features.ids[index]} → ${hit?.brawlerId} (${hit?.score})"
            }
        }
        assertTrue("认错的样本：$wrong", wrong.isEmpty())
    }

    @Test
    fun `横排的一组算敌方 竖排的一组算我方`() {
        // 归属只看排列方向：我方三个 ban 位竖着排，敌方横着排
        val h = blank()
        for (cx in listOf(70f, 160f, 250f)) drawBadge(h, cx, 100f, 16f)
        val horizontal = BanRecognizer.detectBadges(h, width, height)
        assertEquals(3, horizontal.size)
        assertTrue(horizontal.all { it.side == BadgeSide.ENEMY })

        val v = blank()
        for (cy in listOf(20f, 75f, 130f)) drawBadge(v, 60f, cy, 16f)
        val vertical = BanRecognizer.detectBadges(v, width, height)
        assertEquals(3, vertical.size)
        assertTrue(vertical.all { it.side == BadgeSide.ALLY })
        // 半径只用来定搜索窗口（0.85~1.45 倍都搜），禁止符号的斜杠会削掉一点外沿，
        // 估出来偏小是正常的；容差放到 6px，别把「大致对」当成错
        assertTrue(kotlin.math.abs(vertical[0].r - 16f) < 6f)
    }

    @Test
    fun `零散分布的徽章不当作 ban 位`() {
        val pixels = IntArray(width * height) { argb(10, 10, 12) }
        drawBadge(pixels, 60f, 50f, 14f)
        drawBadge(pixels, 250f, 60f, 14f)
        drawBadge(pixels, 300f, 130f, 14f)
        drawBadge(pixels, 70f, 140f, 14f)
        assertTrue(BanRecognizer.detectBadges(pixels, width, height).isEmpty())
    }

    @Test
    fun `每个结果都带着可选的候选英雄`() {
        // 界面不给「对/错」，改成让用户从候选里挑，所以每个 hit 必须带够候选
        val hit = BanRecognizer.recognize(synth(20), width, height, features).first()
        assertEquals(features.ids[20], hit.brawlerId)
        assertTrue("候选太少：${hit.alternatives.size}", hit.alternatives.size >= 4)
        assertTrue("候选里混进了自己", hit.alternatives.none { it == hit.brawlerId })
        assertEquals(hit.alternatives.size, hit.alternatives.distinct().size)
    }
}
