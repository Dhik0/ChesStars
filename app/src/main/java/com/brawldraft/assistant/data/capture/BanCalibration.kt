package com.brawldraft.assistant.data.capture

import android.content.Context

/**
 * 用户自己框出来的 6 个 ban 位（相对坐标 0~1）。
 *
 * 为什么要有这条路径：自动识别靠「红色禁止符号当锚点 + 按半径推图标尺寸」，
 * 这套几何关系是在 1920×864 的横屏截图上量出来的。平板、折叠屏、分屏下的
 * BP 版式比例不一定一样，推错了就会整排偏掉。让用户把框拖紧，等于把几何交给眼睛，
 * 换任何分辨率都只要框一次。
 *
 * 存相对值而不是像素：同一台设备换分辨率（分屏、旋转）不用重新框。
 */
data class BanCalibration(
    /** 6 个框，顺序：我方 1/2/3、敌方 1/2/3 */
    val boxes: List<Box>,
) {
    data class Box(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
    ) {
        val width: Float get() = right - left
        val height: Float get() = bottom - top
    }

    val isComplete: Boolean
        get() = boxes.size == SLOT_COUNT &&
            boxes.all { it.width > 0.005f && it.height > 0.005f }

    companion object {
        const val SLOT_COUNT = 6

        /** 初始版式：横排两段的常见布局，用户在此基础上拖到贴合 */
        fun default(): BanCalibration = BanCalibration(
            listOf(
                Box(0.18f, 0.86f, 0.22f, 0.95f),
                Box(0.26f, 0.86f, 0.30f, 0.95f),
                Box(0.34f, 0.86f, 0.38f, 0.95f),
                Box(0.52f, 0.86f, 0.56f, 0.95f),
                Box(0.60f, 0.86f, 0.64f, 0.95f),
                Box(0.68f, 0.86f, 0.72f, 0.95f),
            ),
        )
    }
}

/** 校准结果持久化：相对坐标，换分辨率不用重来。 */
object BanCalibrationStore {

    private const val PREFS = "ban_capture"
    private const val KEY = "boxes"
    private const val KEY_PICK = "pick_boxes"

    /** 框选的两套点：ban 位一套、pick 位一套，各自独立存 */
    fun load(context: Context): BanCalibration? = loadByKey(context, KEY)

    fun loadPicks(context: Context): BanCalibration? = loadByKey(context, KEY_PICK)

    fun save(context: Context, calibration: BanCalibration) = saveByKey(context, KEY, calibration)

    fun savePicks(context: Context, calibration: BanCalibration) =
        saveByKey(context, KEY_PICK, calibration)

    private fun loadByKey(context: Context, key: String): BanCalibration? {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(key, null) ?: return null
        val nums = raw.split(',').mapNotNull { it.toFloatOrNull() }
        if (nums.size != BanCalibration.SLOT_COUNT * 4) return null
        val boxes = (0 until BanCalibration.SLOT_COUNT).map { i ->
            val o = i * 4
            BanCalibration.Box(nums[o], nums[o + 1], nums[o + 2], nums[o + 3])
        }
        return BanCalibration(boxes).takeIf { it.isComplete }
    }

    private fun saveByKey(context: Context, key: String, calibration: BanCalibration) {
        val text = calibration.boxes.joinToString(",") {
            "${it.left},${it.top},${it.right},${it.bottom}"
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(key, text).apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(KEY).apply()
    }
}
