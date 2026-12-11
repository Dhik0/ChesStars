package com.brawldraft.assistant.ui.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.brawldraft.assistant.R
import com.brawldraft.assistant.data.capture.BanCalibration
import kotlin.math.hypot
import kotlin.math.min

/**
 * 悬浮在游戏上方的框选层。
 *
 * 为什么必须是系统悬浮窗：之前是「应用内截一帧再在上面画框」，截出来的图里就含着
 * 我们自己的窗口，框选等于对着自己的界面画——用户说的套娃。悬浮窗直接盖在游戏上，
 * 不截屏、不经过应用窗口，框到哪就是哪。
 *
 * 6 个圆 + 左侧一条工具栏，全部自绘：悬浮窗里不挂 Compose，省得引入额外依赖和生命周期。
 */
@SuppressLint("ViewConstructor")
internal class BanCalibrationOverlayView(
    context: Context,
    banBoxes: BanCalibration?,
    pickBoxes: BanCalibration?,
    private val onDone: (isPick: Boolean, calibration: BanCalibration) -> Unit,
    private val onCancel: () -> Unit,
) : View(context) {

    /** 当前在编辑哪一套：false = ban 位，true = pick 位 */
    private var isPick = false
    private val sets = arrayOf(
        boxesToCenters(banBoxes, isPick = false),
        boxesToCenters(pickBoxes, isPick = true),
    )
    private val ratios = floatArrayOf(
        banBoxes?.boxes?.firstOrNull()?.height ?: DEFAULT_RATIO,
        pickBoxes?.boxes?.firstOrNull()?.height ?: PICK_RATIO,
    )

    private var centers: MutableList<Pair<Float, Float>> = sets[0]
    private var ratio: Float = ratios[0]

    private val density = resources.displayMetrics.density

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(170, 0, 0, 0)
        style = Paint.Style.FILL
    }

    private var selected = 0
    private var dragging = -1
    private var pressedButton = -1

    private val toolbarHeight = 5 * BUTTON_SIZE_DP * density + 16 * density
    private val toolbarWidth = BUTTON_SIZE_DP * density + 16 * density

    private fun toolbarLeft() = 10f * density
    private fun toolbarTop() = height / 2f - toolbarHeight / 2f

    private fun buttonRect(i: Int): RectF {
        val size = BUTTON_SIZE_DP * density
        val l = toolbarLeft() + 8 * density
        val t = toolbarTop() + 8 * density + i * size
        return RectF(l, t, l + size, t + size)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        // 六个圆：拖动它们对准 ban 位
        val r = ratio / 2f * height
        centers.forEachIndexed { i, (fx, fy) ->
            val cx = fx * width
            val cy = fy * height
            val color = when {
                i == selected -> Color.rgb(124, 255, 124)
                i < 3 -> Color.rgb(79, 195, 247)
                else -> Color.rgb(255, 138, 128)
            }
            fillPaint.color = Color.argb(60, 0, 0, 0)
            canvas.drawCircle(cx, cy, r, fillPaint)
            ringPaint.color = color
            canvas.drawCircle(cx, cy, r, ringPaint)
            textPaint.color = color
            textPaint.textSize = r * 0.9f
            val baseline = cy - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText("${i + 1}", cx, baseline, textPaint)
        }

        // 左上角说明条（跟点击器那种一样，文字直接挂在悬浮层上）
        val hint = context.getString(R.string.capture_calibrate_hint_short)
        val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 11f * density
        }
        val pad = 9f * density
        val lineHeight = 15f * density
        val maxWidth = 190f * density - pad * 2
        val lines = wrap(hint, hintPaint, maxWidth)
        val cardW = maxWidth + pad * 2
        val cardH = lines.size * lineHeight + pad * 2
        val card = RectF(10f * density, 24f * density, 10f * density + cardW, 24f * density + cardH)
        canvas.drawRoundRect(card, 12f * density, 12f * density, barPaint)
        lines.forEachIndexed { i, line ->
            // 每行单独画，而不是交给 StaticLayout——这里只有两行，没必要引排版库
            canvas.drawText(
                line,
                card.left + pad,
                card.top + pad + lineHeight * (i + 0.8f),
                hintPaint,
            )
        }

        // 左侧工具栏
        val bar = RectF(toolbarLeft(), toolbarTop(), toolbarLeft() + toolbarWidth, toolbarTop() + toolbarHeight)
        canvas.drawRoundRect(bar, bar.width() / 2f, bar.width() / 2f, barPaint)
        val glyphs = listOf("+", "−", "↺", "✕", "✓")
        glyphs.forEachIndexed { i, g ->
            val rect = buttonRect(i)
            val cx = rect.centerX()
            val cy = rect.centerY()
            fillPaint.color = when (i) {
                4 -> Color.rgb(124, 255, 124)
                else -> Color.WHITE
            }
            textPaint.color = fillPaint.color
            textPaint.textSize = 20f * density
            canvas.drawText(g, cx, cy - (textPaint.descent() + textPaint.ascent()) / 2f, textPaint)
            if (i == 3) {
                // 取消和保存之间来条分隔线
                fillPaint.color = Color.argb(90, 255, 255, 255)
                canvas.drawRect(rect.left, rect.bottom + 2 * density, rect.right, rect.bottom + 3 * density, fillPaint)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressedButton = (0 until 5).firstOrNull { buttonRect(it).contains(x, y) } ?: -1
                if (pressedButton >= 0) {
                    invalidate()
                    return true
                }
                val r = ratio / 2f * height
                var best = -1
                var bestD = Float.MAX_VALUE
                centers.forEachIndexed { i, (fx, fy) ->
                    val d = hypot(x - fx * width, y - fy * height)
                    if (d < r * 1.6f && d < bestD) {
                        best = i
                        bestD = d
                    }
                }
                dragging = best
                if (best >= 0) {
                    selected = best
                    invalidate()
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (dragging >= 0) {
                    val fx = (x / width).coerceIn(0f, 1f)
                    val fy = (y / height).coerceIn(0f, 1f)
                    centers[dragging] = fx to fy
                    invalidate()
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (pressedButton >= 0) {
                    val btn = pressedButton
                    pressedButton = -1
                    when (btn) {
                        0 -> ratio = (ratio + 0.008f).coerceAtMost(MAX_RATIO)
                        1 -> ratio = (ratio - 0.008f).coerceAtLeast(MIN_RATIO)
                        2 -> {
                            centers = defaultCenters(isPick).toMutableList()
                            ratio = DEFAULT_RATIO
                            selected = 0
                        }
                        3 -> onCancel()
                        4 -> onDone(isPick, buildCalibration())
                    }
                    invalidate()
                    return true
                }
                dragging = -1
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    /** 按宽度把说明文字切成几行（中英混排都按字符宽度算） */
    private fun wrap(text: String, paint: Paint, maxWidth: Float): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        for (ch in text) {
            sb.append(ch)
            if (paint.measureText(sb.toString()) > maxWidth) {
                sb.deleteCharAt(sb.length - 1)
                out.add(sb.toString())
                sb.setLength(0)
                sb.append(ch)
            }
        }
        if (sb.isNotEmpty()) out.add(sb.toString())
        return out
    }

    private fun buildCalibration(): BanCalibration {
        val half = ratio / 2f
        return BanCalibration(
            centers.map { (fx, fy) ->
                BanCalibration.Box(
                    left = (fx - half).coerceIn(0f, 1f),
                    top = (fy - half).coerceIn(0f, 1f),
                    right = (fx + half).coerceIn(0f, 1f),
                    bottom = (fy + half).coerceIn(0f, 1f),
                )
            },
        )
    }

    companion object {
        private const val BUTTON_SIZE_DP = 42f

        /** 圆心直径占屏高的比例，默认 0.097 ≈ 84/864 */
        const val DEFAULT_RATIO = 0.097f

        /** pick 位比 ban 图标大一圈：蓝栏里的英雄图约 0.19 屏高 */
        const val PICK_RATIO = 0.19f

        /** 把存下来的框还原成圆心，没存过就用默认布局 */
        private fun boxesToCenters(
            cal: BanCalibration?,
            isPick: Boolean = false,
        ): MutableList<Pair<Float, Float>> =
            cal?.boxes?.map { (it.left + it.right) / 2f to (it.top + it.bottom) / 2f }
                ?.toMutableList()
                ?: defaultCenters(isPick).toMutableList()
        const val MIN_RATIO = 0.05f
        const val MAX_RATIO = 0.20f

        /** 顺序固定：我方 1/2/3 → 敌方 1/2/3 */
        fun defaultCenters(isPick: Boolean = false): List<Pair<Float, Float>> = if (isPick) {
            // pick 位：我方三行在蓝栏左侧，敌方三格在底部红区
            listOf(
                0.130f to 0.210f,
                0.130f to 0.400f,
                0.130f to 0.600f,
                0.130f to 0.760f,
                0.200f to 0.760f,
                0.270f to 0.760f,
            )
        } else {
            // ban 位：我方竖排在左栏右缘，敌方横排在底部
            listOf(
                0.187f to 0.800f,
                0.187f to 0.885f,
                0.187f to 0.965f,
                0.135f to 0.930f,
                0.219f to 0.930f,
                0.303f to 0.930f,
            )
        }
    }
}
