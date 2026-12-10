package com.brawldraft.assistant.data.capture

/**
 * Ban 位截图识别用的模板特征（由 `scripts/build-pin-features.py` 生成）。
 *
 * 为什么不直接打包 109 张 pin 原图：
 *   识别只需要灰度结构，不需要颜色和 4 倍分辨率。预先把每张图按 alpha 外接框裁紧、
 *   等比缩放居中、降采样成 16×16 + 32×32 灰度 + alpha 掩膜，109 个英雄合计约 150 KB，
 *   比原图（1.1 MB）小一个数量级，运行时也不用解码 109 张图。
 *
 * v3 带一层「9 桶颜色占比」：灰度 NCC 先减均值，对亮度和对比度完全免疫，于是
 * 「深蓝兜帽 + 浅脸」和「黄脸 + 白兜帽」在灰度里都退化成一个亮斑，互相拿高分。
 * 颜色不用逐格色度——黑色/深蓝这类暗部色度本来就接近 0，逐格比会变成「百搭」，
 * 全库最黑的 CROW 因此对什么都能拿 0.7。改成统计 9 个色桶的占比再比分布，
 * 暗部才有自己的桶。
 *
 * 二进制格式（小端）：
 *   header 12 字节：'BPF1' | u16 version | u16 count | u8 coarse | u8 fine | u16 reserved
 *   v1 每条 1412 字节：u32 id | 16×16 灰度 | 32×32 灰度 | 32×32 alpha 位图(128B)
 *   v3 每条 1421 字节：v1 + 9 字节颜色占比（黑/灰/白/红/黄/绿/蓝/紫/粉）
 *   v4 每条 4493 字节：v3 + 32×32 RGB（3072B，透明区补 0）
 */
class PinFeatures(
    val ids: IntArray,
    val coarse: Int,
    val fine: Int,
    val coarseGray: IntArray,
    val fineGray: IntArray,
    val coarseAlpha: BooleanArray,
    val fineAlpha: BooleanArray,
    /** 每个英雄 9 个色桶的占比，0~255；v1/v2 文件里全为 0 */
    val colorHistogram: IntArray,
    /** 每个英雄 32×32 的 RGB（每格 3 字节），透明区为 0；v1~v3 文件里全为 0 */
    val fineRgb: ByteArray,
    /** 由 [fineRgb] 2×2 平均出来的 16×16 RGB，给粗搜用 */
    val coarseRgb: IntArray,
) {
    val count: Int get() = ids.size

    companion object {
        /** 'BPF1' 小端 */
        private const val MAGIC = 0x31465042

        /** 颜色桶个数；v1 文件没有这一层，解析时补 0 */
        private const val PALETTE = 9

        private fun u16(b: ByteArray, o: Int): Int =
            (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

        private fun u32(b: ByteArray, o: Int): Int =
            (b[o].toInt() and 0xFF) or
                ((b[o + 1].toInt() and 0xFF) shl 8) or
                ((b[o + 2].toInt() and 0xFF) shl 16) or
                ((b[o + 3].toInt() and 0xFF) shl 24)

        /**
         * 解析特征文件。校验失败直接抛 [IllegalArgumentException]——这类错误只会在
         * 打包环节出问题，运行期不该静默降级成「识别率莫名其妙变低」。
         */
        fun parse(bytes: ByteArray): PinFeatures {
            require(bytes.size >= 12) { "pin features: 文件不完整" }
            require(u32(bytes, 0) == MAGIC) { "pin features: 魔数不符" }
            val version = u16(bytes, 4)
            require(version in 1..4) { "pin features: 不支持的版本 $version" }
            val count = u16(bytes, 6)
            val coarse = bytes[8].toInt() and 0xFF
            val fine = bytes[9].toInt() and 0xFF
            val bits = fine * fine / 8
            val colorBytes = if (version >= 3) PALETTE else 0
            val rgbBytes = if (version >= 4) fine * fine * 3 else 0
            val entry = 4 + coarse * coarse + fine * fine + bits + colorBytes + rgbBytes
            require(bytes.size >= 12 + count * entry) { "pin features: 长度不足" }

            val ids = IntArray(count)
            val coarseGray = IntArray(count * coarse * coarse)
            val fineGray = IntArray(count * fine * fine)
            val coarseAlpha = BooleanArray(count * coarse * coarse)
            val fineAlpha = BooleanArray(count * fine * fine)
            val colorHistogram = IntArray(count * PALETTE)
            val fineRgb = ByteArray(count * fine * fine * 3)

            for (k in 0 until count) {
                var o = 12 + k * entry
                ids[k] = u32(bytes, o)
                o += 4

                val co = k * coarse * coarse
                for (i in 0 until coarse * coarse) {
                    coarseGray[co + i] = bytes[o + i].toInt() and 0xFF
                }
                o += coarse * coarse

                val fo = k * fine * fine
                for (i in 0 until fine * fine) {
                    fineGray[fo + i] = bytes[o + i].toInt() and 0xFF
                }
                o += fine * fine

                for (i in 0 until fine * fine) {
                    fineAlpha[fo + i] = ((bytes[o + (i shr 3)].toInt() shr (i and 7)) and 1) == 1
                }
                o += bits

                for (i in 0 until PALETTE) {
                    colorHistogram[k * PALETTE + i] = bytes[o + i].toInt() and 0xFF
                }
                o += colorBytes

                if (rgbBytes > 0) {
                    System.arraycopy(bytes, o, fineRgb, k * fine * fine * 3, rgbBytes)
                }
                o += rgbBytes

                // 粗特征的 alpha 由精特征 2×2 块取多数得到，保证两级掩膜口径一致
                for (y in 0 until coarse) {
                    for (x in 0 until coarse) {
                        var hit = 0
                        for (dy in 0..1) {
                            for (dx in 0..1) {
                                val sx = x * 2 + dx
                                val sy = y * 2 + dy
                                if (fineAlpha[fo + sy * fine + sx]) hit++
                            }
                        }
                        coarseAlpha[co + y * coarse + x] = hit >= 2
                    }
                }
            }

            // 16×16 RGB 从 32×32 平均下来，省一次文件读取也省得分块口径不一致
            val coarseRgb = IntArray(count * coarse * coarse * 3)
            val block = fine / coarse
            for (k in 0 until count) {
                for (cy in 0 until coarse) {
                    for (cx in 0 until coarse) {
                        var r = 0
                        var g = 0
                        var b = 0
                        for (dy in 0 until block) {
                            for (dx in 0 until block) {
                                val o = ((k * fine + cy * block + dy) * fine + cx * block + dx) * 3
                                r += fineRgb[o].toInt() and 0xFF
                                g += fineRgb[o + 1].toInt() and 0xFF
                                b += fineRgb[o + 2].toInt() and 0xFF
                            }
                        }
                        val o = ((k * coarse + cy) * coarse + cx) * 3
                        val n = block * block
                        coarseRgb[o] = r / n
                        coarseRgb[o + 1] = g / n
                        coarseRgb[o + 2] = b / n
                    }
                }
            }

            return PinFeatures(
                ids = ids,
                coarse = coarse,
                fine = fine,
                coarseGray = coarseGray,
                fineGray = fineGray,
                coarseAlpha = coarseAlpha,
                fineAlpha = fineAlpha,
                colorHistogram = colorHistogram,
                fineRgb = fineRgb,
                coarseRgb = coarseRgb,
            )
        }
    }
}
