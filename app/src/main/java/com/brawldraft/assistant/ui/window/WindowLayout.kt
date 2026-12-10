package com.brawldraft.assistant.ui.window

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Dp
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
 * 窗口高度（dp），用来判断「是不是矮窗口」。
 *
 * 小窗 / 分屏下内容按固定 dp 排版，一屏装不下，按像素 1:1 滚动手感就是「推不动」，
 * 所以滚动速度和标签尺寸都得按这个值分档。
 */
val LocalWindowHeightDp = compositionLocalOf { 800.dp }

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
    val height = rememberWindowHeightDp()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    // 分屏 / 小窗切换会换掉一份 Configuration；containerSize 一起当失效信号，
    // 免得自由窗口里只改了窗口 bounds、Configuration 没换时读到旧值。
    val configuration = LocalConfiguration.current
    val containerSize = LocalWindowInfo.current.containerSize
    val inMultiWindow = remember(configuration, containerSize, activity) {
        activity?.isInMultiWindowMode == true
    }

    CompositionLocalProvider(
        LocalIsLandscapeWindow provides isLandscape,
        LocalWindowHeightDp provides height,
    ) {
        // 矮窗口里内容行程短，惯性一甩就撞到底。Compose 1.10 的 EdgeEffect 在
        // 已经拉伸的状态下反向拖动时，每帧的 delta 会被整段判为已消费
        // （AndroidOverscroll.android.kt 的 pullTop/pullBottom 在 distanceCompat != 0
        // 时直接 return scroll.y），手指要划很长一段才把橡皮筋收回去，页面几乎不动。
        // 全屏横屏高度也在 400dp 量级，所以必须同时看 isInMultiWindowMode，不能只看高度。
        if (inMultiWindow && height < NoOverscrollHeightThreshold) {
            CompositionLocalProvider(LocalOverscrollFactory provides null, content = content)
        } else {
            content()
        }
    }
}

/** 小窗 / 分屏下关闭 overscroll 的窗口高度阈值。 */
private val NoOverscrollHeightThreshold = 640.dp

/** 窗口高度（dp）。和横竖判定用同一份尺寸来源，避免两处口径打架。 */
@Composable
private fun rememberWindowHeightDp(): Dp {
    val containerSize = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val size = remember(containerSize, activity) {
        activity?.measuredWindowSize()
            ?.takeIf { it.width > 0 && it.height > 0 }
            ?: containerSize
    }
    return with(density) { size.height.toDp() }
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
