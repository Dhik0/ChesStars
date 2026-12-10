package com.brawldraft.assistant.data.capture

/**
 * pick 位用的英雄横版头像模板（Fan Kit 的 `Portrait_XXX`）。
 *
 * 为什么和 ban 位的 `PinFeatures` 分开：ban 位是方形 pin 表情、pick 位是宽幅头像，
 * 而且游戏对 pick 位做的是**放大裁切**——同一张头像只露出一块。所以模板不能压成
 * 32×32 就完事，得保留原始比例（长边 64），运行时在模板内部搜索「取了哪一块」。
 *
 * 文件格式（小端）：
 *   'PKF1' | u16 version | u16 count
 *   每条：u32 id | u8 w | u8 h | w*h*3 RGB | ceil(w*h/8) alpha 位图
 */
class PickFeatures(
    val ids: IntArray,
    val widths: IntArray,
    val heights: IntArray,
    val rgb: Array<ByteArray>,
    val alpha: Array<BooleanArray>,
) {
    val count: Int get() = ids.size

    companion object {
        fun parse(bytes: ByteArray): PickFeatures {
            require(bytes.size > 8 && bytes[0] == 'P'.code.toByte()) { "pick features: 文件头不对" }
            val version = u16(bytes, 4)
            require(version == 1) { "pick features: 不支持的版本 $version" }
            val count = u16(bytes, 6)
            val ids = IntArray(count)
            val widths = IntArray(count)
            val heights = IntArray(count)
            val rgb = arrayOfNulls<ByteArray>(count)
            val alpha = arrayOfNulls<BooleanArray>(count)

            var o = 8
            for (k in 0 until count) {
                ids[k] = u32(bytes, o)
                o += 4
                val w = bytes[o].toInt() and 0xFF
                val h = bytes[o + 1].toInt() and 0xFF
                o += 2
                widths[k] = w
                heights[k] = h
                val n = w * h
                val px = ByteArray(n * 3)
                System.arraycopy(bytes, o, px, 0, n * 3)
                o += n * 3
                val a = BooleanArray(n)
                val bits = (n + 7) / 8
                for (i in 0 until n) {
                    a[i] = ((bytes[o + (i shr 3)].toInt() shr (i and 7)) and 1) == 1
                }
                o += bits
                rgb[k] = px
                alpha[k] = a
            }
            @Suppress("UNCHECKED_CAST")
            return PickFeatures(ids, widths, heights, rgb as Array<ByteArray>, alpha as Array<BooleanArray>)
        }

        private fun u16(b: ByteArray, o: Int): Int =
            (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

        private fun u32(b: ByteArray, o: Int): Int =
            (b[o].toInt() and 0xFF) or
                ((b[o + 1].toInt() and 0xFF) shl 8) or
                ((b[o + 2].toInt() and 0xFF) shl 16) or
                ((b[o + 3].toInt() and 0xFF) shl 24)
    }
}
