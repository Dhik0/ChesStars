package com.brawldraft.assistant.data.capture

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/**
 * 只做一件事的无障碍服务：让应用能调用 `AccessibilityService.takeScreenshot()`。
 *
 * 刻意不消费任何无障碍事件、也不读取窗口内容——只申请截屏这一项能力，
 * 见 `res/xml/screen_capture_service.xml`。
 *
 * 注意：服务被系统回收时 `onUnbind` 不一定会被调用，所以 [isRunning] 只能当作
 * 「刚才还活着」的近似判断；真正抓帧失败时仍然要按「已关闭」引导用户重开。
 */
class ScreenCaptureService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        current = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // 不使用事件流
    }

    override fun onInterrupt() {
        // 无需处理
    }

    override fun onUnbind(intent: Intent?): Boolean {
        current = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        current = null
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var current: ScreenCaptureService? = null

        fun instance(): ScreenCaptureService? = current

        fun isRunning(): Boolean = current != null
    }
}
