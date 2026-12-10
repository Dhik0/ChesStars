package com.brawldraft.assistant.data.capture

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.Display
import androidx.annotation.RequiresApi
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** 抓一帧的结果：ARGB_8888 像素 + 尺寸，直接能喂给 [BanRecognizer] */
data class Shot(val pixels: IntArray, val width: Int, val height: Int)

/** 截图失败的原因，界面按这个给不同引导 */
sealed class CaptureException(val reason: Reason) : Exception() {
    enum class Reason { UNSUPPORTED, DISABLED, FAILED }

    class Unsupported : CaptureException(Reason.UNSUPPORTED)
    class Disabled : CaptureException(Reason.DISABLED)
    class Failed : CaptureException(Reason.FAILED)
}

/**
 * 截图能力的对外门面。
 *
 * 为什么用无障碍而不是 MediaProjection：
 *   MediaProjection 每次会话都要弹一次系统授权（Android 14 起更严），对「每局都要
 *   识别一次」的工具来说摩擦太大。无障碍只需用户开一次，之后零弹窗、无常驻通知。
 *
 * 代价：国产 ROM 会清无障碍服务，掉线后 takeScreenshot 直接失败且没有回调通知。
 * 所以 [isGranted] 每次都要现查，不能缓存——缓存会让界面显示「已开启」但实际抓不到。
 */
object ScreenCapture {

    /** 再大就没有意义了：识别内部只用到 32×32，传原图纯属浪费内存 */
    private const val MAX_SIDE = 1920

    /** Android 11（API 30）起才有 AccessibilityService.takeScreenshot */
    val isSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    val isGranted: Boolean get() = ScreenCaptureService.isRunning()

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun openAccessibilitySettings(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    /**
     * 直接弹「忽略电池优化」的系统确认框；部分 ROM 没有这个入口就退回列表页。
     * 不做这一步的话，无障碍服务在后台几分钟就会被清掉，用户会以为是功能坏了。
     */
    fun requestIgnoreBattery(context: Context) {
        if (isIgnoringBatteryOptimizations(context)) return
        val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            .setData(Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val ok = runCatching { context.startActivity(direct) }.isSuccess
        if (!ok) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }

    /** 抓一帧整屏。失败抛 [CaptureException]，由界面决定提示哪一句。 */
    suspend fun capture(): Shot {
        if (!isSupported) throw CaptureException.Unsupported()
        val service = ScreenCaptureService.instance() ?: throw CaptureException.Disabled()
        val bitmap = try {
            takeShot(service)
        } catch (e: CaptureException) {
            throw e
        } catch (e: Exception) {
            throw CaptureException.Failed()
        }
        return try {
            val scaled = downscale(bitmap)
            val w = scaled.width
            val h = scaled.height
            val pixels = IntArray(w * h)
            scaled.getPixels(pixels, 0, w, 0, 0, w, h)
            Shot(pixels, w, h)
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun takeShot(service: ScreenCaptureService): Bitmap =
        suspendCancellableCoroutine { cont ->
            service.takeScreenshot(
                Display.DEFAULT_DISPLAY,
                service.mainExecutor,
                object : AccessibilityService.TakeScreenshotCallback {
                    override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                        val buffer = result.hardwareBuffer
                        val out = try {
                            // HardwareBuffer 支撑的 Bitmap 不能直接读像素，必须拷成软件位图
                            Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                                ?.copy(Bitmap.Config.ARGB_8888, false)
                        } catch (e: Exception) {
                            null
                        } finally {
                            buffer.close()
                        }
                        if (out == null) {
                            cont.resumeWithException(CaptureException.Failed())
                        } else {
                            cont.resume(out)
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        cont.resumeWithException(CaptureException.Failed())
                    }
                },
            )
        }

    private fun downscale(src: Bitmap): Bitmap {
        val longest = maxOf(src.width, src.height)
        if (longest <= MAX_SIDE) return src
        val k = MAX_SIDE.toFloat() / longest
        return Bitmap.createScaledBitmap(
            src,
            (src.width * k).toInt().coerceAtLeast(1),
            (src.height * k).toInt().coerceAtLeast(1),
            true,
        )
    }
}
