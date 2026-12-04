package com.brawldraft.assistant.ui.window

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min

/**
 * 窗口当前是否为横屏（宽 > 高，带容差）。
 *
 * 值来自根布局 [ProvideWindowLayout] 实测的窗口 bounds，页面直接读它，
 * 不再各自去问 `LocalConfiguration.orientation`——自由窗口的宽高比与设备方向无关，
 * 而且小窗里 `orientation` 会滞后于真实窗口。
 */
val LocalIsLandscapeWindow = compositionLocalOf { false }

/**
 * 在根布局读取一次窗口尺寸并向下提供。
 *
 * 尺寸来源优先级：
 * 1. 有宿主 Activity 时，API 30+ 读 `WindowManager.currentWindowMetrics.bounds`，
 *    API 28–29 回退到 `resources.displayMetrics`——这两级读的都是**窗口**而不是显示器；
 * 2. 拿不到 Activity（预览、测试宿主）时用 Compose 的 `LocalWindowInfo.containerSize`。
 *
 * `containerSize` 同时充当失效信号：窗口一改尺寸它就变，整棵树随之重算。
 */
@Composable
fun ProvideWindowLayout(content: @Composable () -> Unit) {
    val isLandscape = rememberIsLandscapeWindow()
    CompositionLocalProvider(LocalIsLandscapeWindow provides isLandscape, content = content)
}

/**
 * 窗口是否横置。
 *
 * 容差取「短边的 5%」与「24dp」中的较大者：小窗里 5% 可能只有十几像素，
 * 挡不住拖拽时的抖动，24dp 兜住下限；接近正方形时不会来回翻版。
 */
@Composable
private fun rememberIsLandscapeWindow(): Boolean {
    val containerSize = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }

    val size = remember(containerSize, activity) {
        activity?.measuredWindowSize()
            ?.takeIf { it.width > 0 && it.height > 0 }
            ?: containerSize
    }

    val tolerancePx = with(density) {
        max(24.dp.toPx(), min(size.width, size.height) * LANDSCAPE_TOLERANCE_RATIO)
    }
    return size.width > size.height + tolerancePx
}

/** 横竖判定的相对容差：短边的 5%。 */
private const val LANDSCAPE_TOLERANCE_RATIO = 0.05f

/**
 * 读宿主窗口的实际像素尺寸。
 *
 * `currentWindowMetrics` 只在 API 30+ 可用；28–29 没有窗口级 API，
 * 退回 `displayMetrics`（此时应用窗口即显示器可用区域）。
 */
private fun Activity.measuredWindowSize(): IntSize {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val bounds = windowManager.currentWindowMetrics.bounds
        if (!bounds.isEmpty) return IntSize(bounds.width(), bounds.height())
    }
    val metrics = resources.displayMetrics
    return IntSize(metrics.widthPixels, metrics.heightPixels)
}

/** 从任意 Context 里找宿主 Activity（窗口尺寸只有它读得到）。 */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
