package com.brawldraft.assistant.ui.debug

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.brawldraft.assistant.BuildConfig
import com.brawldraft.assistant.R
import java.util.Locale

/**
 * 窗口诊断浮层（**仅 Debug 构建**）。
 *
 * 只回答测试用户真正要确认的两件事：这台设备 / 这个窗口给的可用尺寸是多少，
 * 以及页面因此走了哪条布局分支。六个字段都是客观读数，不含任何推断。
 *
 * 整个函数体以 [BuildConfig.DEBUG] 开头短路；Release 构建里该常量恒为 false，
 * R8 会连同下面所有代码与字符串常量一起裁掉。
 *
 * 关闭方式有两条：长按浮层标题栏，或在「设置 → 窗口诊断浮层」把开关关掉。
 */
@Composable
fun WindowDiagnosticsOverlay(
    maxWidth: Dp,
    maxHeight: Dp,
    layoutBranch: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!BuildConfig.DEBUG) return

    val context = LocalContext.current
    // 分屏 / 小窗切换会换掉一份 Configuration；跟着它重新读一次窗口模式，
    // 否则浮层会一直显示进入多窗口之前的旧值。
    val configuration = LocalConfiguration.current
    val multiWindow = remember(configuration, context) {
        context.findActivity()?.isInMultiWindowMode == true
    }

    Surface(
        modifier = modifier
            .widthIn(max = 220.dp)
            // 长按标题栏关闭；点击吞掉，避免浮层底下的英雄格子被误触
            .combinedClickable(onClick = {}, onLongClick = onDismiss),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 6.dp,
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = stringResource(R.string.debug_diagnostics_title),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(4.dp))
            DiagnosticLine(label = "versionName", value = BuildConfig.VERSION_NAME)
            DiagnosticLine(label = "versionCode", value = BuildConfig.VERSION_CODE.toString())
            DiagnosticLine(label = "maxWidth", value = maxWidth.readableDp())
            DiagnosticLine(label = "maxHeight", value = maxHeight.readableDp())
            DiagnosticLine(label = "isInMultiWindowMode", value = multiWindow.toString())
            DiagnosticLine(label = "layout", value = layoutBranch)
        }
    }
}

/** 一行「字段名 + 读数」。字段名保持英文原名，方便测试用户逐项回传。 */
@Composable
private fun DiagnosticLine(label: String, value: String) {
    Text(
        text = "$label $value",
        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
        color = MaterialTheme.colorScheme.onSurface,
    )
}

/** 保留一位小数：断点判定就在 600dp 附近，取整会把 599.6 显示成 600 误导排查。 */
private fun Dp.readableDp(): String = String.format(Locale.ROOT, "%.1fdp", value)

/** 从任意 Context 里找宿主 Activity（多窗口状态只有 Activity 知道）。 */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
