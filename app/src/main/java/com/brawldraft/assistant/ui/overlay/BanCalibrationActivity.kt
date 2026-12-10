package com.brawldraft.assistant.ui.overlay

import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.activity.ComponentActivity
import com.brawldraft.assistant.R
import com.brawldraft.assistant.data.capture.BanCalibrationStore

/**
 * 框选悬浮层的宿主。
 *
 * 流程：进来自检「悬浮窗权限」→ 没有就跳系统授权页 → 有了就把悬浮层挂到屏幕上、
 * 然后把自己退到后台。这样用户切到游戏时，圆点还浮在游戏上方，不会出现「截到自己」
 * 的套娃。
 *
 * 用 applicationContext 挂 WindowManager：窗口不绑定当前 Activity 的 token，
 * Activity 退到后台甚至被回收，悬浮层都不会跟着消失。
 */
class BanCalibrationActivity : ComponentActivity() {

    private var overlay: BanCalibrationOverlayView? = null
    private var askedPermission = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Settings.canDrawOverlays(this)) {
            showOverlay()
        } else {
            askedPermission = true
            runCatching {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName"),
                    ),
                )
            }.onFailure { finish() }
        }
    }

    override fun onResume() {
        super.onResume()
        // 从授权页回来：给了权限就直接开，没给就退出去（不留在空白页）
        if (askedPermission) {
            if (Settings.canDrawOverlays(this)) {
                askedPermission = false
                showOverlay()
            } else {
                finish()
            }
        }
    }

    private fun showOverlay() {
        if (overlay != null) return
        val view = BanCalibrationOverlayView(
            context = applicationContext,
            banBoxes = BanCalibrationStore.load(this),
            pickBoxes = BanCalibrationStore.loadPicks(this),
            onDone = { isPick, calibration ->
                if (isPick) {
                    BanCalibrationStore.savePicks(this, calibration)
                } else {
                    BanCalibrationStore.save(this, calibration)
                }
                dismiss()
            },
            onCancel = { dismiss() },
        )
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
        val wm = getSystemService(WindowManager::class.java)
        runCatching { wm.addView(view, params) }.onFailure { e ->
            // 加不上多半是 ROM 拦了全屏悬浮窗，别静默退出——给个能复述的提示
            android.widget.Toast.makeText(
                this,
                getString(R.string.capture_calibrate_overlay_failed) + " (" + (e.message ?: "?") + ")",
                android.widget.Toast.LENGTH_LONG,
            ).show()
            finish()
            return
        }
        view.setBackgroundColor(Color.TRANSPARENT)
        overlay = view

        // 自己退到后台，把屏幕让给游戏
        moveTaskToBack(true)
    }

    private fun dismiss() {
        overlay?.let { v ->
            runCatching { getSystemService(WindowManager::class.java).removeView(v) }
        }
        overlay = null
        finish()
    }

    override fun onDestroy() {
        overlay?.let { v ->
            runCatching { getSystemService(WindowManager::class.java).removeView(v) }
        }
        overlay = null
        super.onDestroy()
    }
}
