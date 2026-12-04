package com.brawldraft.assistant.ui.orientation

import android.app.Activity
import android.content.ComponentCallbacks
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * BP 页「全屏横屏」开关的宿主侧实现。
 *
 * 与旧版 Capacitor 的 `ScreenOrientation.lock('landscape')` 行为一致：锁横屏 + 隐藏系统栏，
 * 退出时恢复系统方向并重新显示系统栏。方向变化交给 Manifest 的 configChanges 自行处理，
 * 不重建 Activity。
 *
 * 两条硬约束：
 * 1. **多窗口下不参与**。小窗 / 分屏里 `setRequestedOrientation` 会被系统忽略
 *    （Android 16 起在 ≥600dp 屏幕上直接禁用固定方向），调用了也不会有任何效果，
 *    只会让按钮状态骗人。所以 [available] 为 false 时入口整个隐藏，[enter] 直接返回。
 * 2. **锁定态从窗口实际宽高读**，不再用 `requestedOrientation` 反推——请求被系统否决时
 *    两者会不一致，而界面必须反映用户真正看到的东西。
 */
class FullscreenLandscapeController(private val activity: Activity) {

    /** 是否允许使用「全屏横屏」：多窗口（小窗 / 分屏）下一律禁用。 */
    var available by mutableStateOf(!activity.isInMultiWindowMode)
        private set

    /** 当前是否处于横屏，以窗口实际宽高判定（宽 > 高）。 */
    var active by mutableStateOf(activity.isLandscapeByWindow())
        private set

    /** 是否由本控制器发起过方向锁定，只用于退出时恢复系统方向。 */
    private var locked = false

    /** 窗口尺寸 / 多窗口状态变化都会走到这里，避免按钮状态停在旧值。 */
    private val windowCallbacks = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) = refresh()

        override fun onLowMemory() = Unit
    }

    init {
        activity.application.registerComponentCallbacks(windowCallbacks)
        refresh()
    }

    fun enter() {
        // 小窗 / 分屏里请求方向没有意义，直接不发出请求
        if (!available) return
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        insetsController()?.hide(WindowInsetsCompat.Type.systemBars())
        locked = true
        refresh()
    }

    fun exit() {
        insetsController()?.show(WindowInsetsCompat.Type.systemBars())
        if (available) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        locked = false
        refresh()
    }

    fun toggle() {
        if (active) exit() else enter()
    }

    /** 宿主销毁时调用：恢复系统方向并摘掉监听，避免 Application 持有已销毁的 Activity。 */
    fun dispose() {
        if (locked) exit()
        runCatching { activity.application.unregisterComponentCallbacks(windowCallbacks) }
    }

    private fun refresh() {
        available = !activity.isInMultiWindowMode
        active = activity.isLandscapeByWindow()
    }

    /** 以窗口实际 bounds 判横竖屏；API 30 以下退回到 displayMetrics。 */
    private fun Activity.isLandscapeByWindow(): Boolean {
        val bounds = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics.bounds
        } else {
            Rect(0, 0, resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
        }
        return bounds.width() > bounds.height()
    }

    private fun insetsController(): WindowInsetsControllerCompat? = runCatching {
        WindowCompat.getInsetsController(activity.window, activity.window.decorView)
    }.getOrNull()
}
