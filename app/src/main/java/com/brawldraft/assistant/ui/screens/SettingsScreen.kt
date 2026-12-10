package com.brawldraft.assistant.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.brawldraft.assistant.BuildConfig
import com.brawldraft.assistant.R
import com.brawldraft.assistant.data.model.AppLanguage
import com.brawldraft.assistant.ui.overlay.BanCalibrationActivity
import com.brawldraft.assistant.ui.window.LocalIsLandscapeWindow

/**
 * 设置一级页。
 *
 * 语言卡片直接展开原地浮层菜单；主题 / 复盘与战绩 / 数据与备份 / 屏蔽英雄 / 自定义别名走二级页。
 * 评级音效与音量已归入「复盘与战绩」，这里不再单列音效入口。
 */
@Composable
fun SettingsScreen(
    language: AppLanguage,
    blockedCount: Int,
    customAliasCount: Int,
    diagnosticsVisible: Boolean,
    onDiagnosticsVisibleChange: (Boolean) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onOpenThemeSettings: () -> Unit,
    onOpenReviewSettings: () -> Unit,
    onOpenDataSettings: () -> Unit,
    onOpenBlockedSettings: () -> Unit,
    onOpenCustomAliasSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val appContext = LocalContext.current
    var askOverlay by remember { mutableStateOf(false) }

    // 从系统授权页回来时再看一眼：给了权限就直接进悬浮层，不用用户再点一次
    val grantLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        if (Settings.canDrawOverlays(appContext)) {
            appContext.startActivity(Intent(appContext, BanCalibrationActivity::class.java))
        }
    }

    if (askOverlay) {
        AlertDialog(
            onDismissRequest = { askOverlay = false },
            title = { Text(stringResource(R.string.overlay_permission_title)) },
            text = { Text(stringResource(R.string.overlay_permission_body)) },
            confirmButton = {
                TextButton(onClick = {
                    askOverlay = false
                    runCatching {
                        grantLauncher.launch(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:" + appContext.packageName),
                            ),
                        )
                    }
                }) { Text(stringResource(R.string.overlay_permission_open)) }
            },
            dismissButton = {
                TextButton(onClick = { askOverlay = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    @Composable
    fun AppearanceGroup() {
        SettingsGroup(modifier = Modifier.padding(top = 4.dp)) {
            nav(
                icon = Icons.Rounded.Palette,
                title = stringResource(R.string.settings_theme),
                onClick = onOpenThemeSettings,
            )
            item {
                LanguageRow(
                    language = language,
                    onLanguageChange = onLanguageChange,
                )
            }
        }
    }

    @Composable
    fun ReviewGroup() {
        SettingsGroup {
            nav(
                icon = Icons.Rounded.BarChart,
                title = stringResource(R.string.settings_review),
                onClick = onOpenReviewSettings,
            )
        }
    }

    @Composable
    fun BlockedGroup() {
        SettingsGroup {
            value(
                icon = Icons.Rounded.VisibilityOff,
                title = stringResource(R.string.settings_blocked),
                value = stringResource(R.string.settings_blocked_count, blockedCount),
                onClick = onOpenBlockedSettings,
            )
        }
    }

    @Composable
    fun CustomAliasGroup() {
        SettingsGroup {
            value(
                icon = Icons.AutoMirrored.Rounded.Label,
                title = stringResource(R.string.settings_custom_alias),
                value = stringResource(R.string.custom_alias_count, customAliasCount),
                onClick = onOpenCustomAliasSettings,
            )
        }
    }

    /** 截图识别：Ban 位框选（平板 / 分屏版式不一样时用）。 */
    @Composable
    fun CaptureGroup() {
        SettingsGroup(title = stringResource(R.string.settings_capture_group)) {
            nav(
                icon = Icons.Rounded.CropFree,
                title = stringResource(R.string.settings_ban_calibration),
                onClick = {
                    // 没有悬浮窗权限时先说清楚要干什么，别把用户直接丢进系统列表页
                    if (Settings.canDrawOverlays(appContext)) {
                        appContext.startActivity(
                            Intent(appContext, BanCalibrationActivity::class.java),
                        )
                    } else {
                        askOverlay = true
                    }
                },
            )
        }
    }

    @Composable
    fun DataGroup() {
        SettingsGroup {
            nav(
                icon = Icons.Rounded.Storage,
                title = stringResource(R.string.settings_data),
                onClick = onOpenDataSettings,
            )
        }
    }

    /** 仅 Debug 构建：窗口诊断浮层的总开关。Release 下这一段不会被编译进界面。 */
    @Composable
    fun DiagnosticsGroup() {
        if (!BuildConfig.DEBUG) return
        SettingsGroup {
            item {
                DiagnosticsToggleRow(
                    visible = diagnosticsVisible,
                    onChange = onDiagnosticsVisibleChange,
                )
            }
        }
    }

    PageSurface(modifier = modifier) {
        Column(modifier = Modifier.fillMaxSize()) {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_settings)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
                        ),
                ) {
                    // 双栏只看窗口实际宽高比：窗口横着放就分两栏，竖着放单栏。
                    // 判定值来自根布局实测的窗口 bounds，不看设备方向，也不读
                    // LocalConfiguration.orientation——小窗里后者会滞后于真实窗口。
                    if (LocalIsLandscapeWindow.current) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                AppearanceGroup()
                                ReviewGroup()
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                BlockedGroup()
                                CustomAliasGroup()
                                CaptureGroup()
                                DataGroup()
                                DiagnosticsGroup()
                            }
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            AppearanceGroup()
                            ReviewGroup()
                            BlockedGroup()
                            CustomAliasGroup()
                            CaptureGroup()
                            DataGroup()
                            DiagnosticsGroup()
                        }
                    }
                }
            }
        }
    }
}

/** 语言行复用统一的行与菜单实现，样式与其它选项选择器完全一致。 */
@Composable
private fun LanguageRow(
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
) {
    OptionMenuRow(
        options = AppLanguage.entries,
        selected = language,
        labelOf = { stringResource(it.labelRes) },
        onSelect = onLanguageChange,
        leadingContent = { Icon(Icons.Rounded.Translate, contentDescription = null) },
        title = stringResource(R.string.settings_language),
    )
}

/**
 * 「标题 + 开关」行。
 *
 * 开关的 `onCheckedChange` 留空、整行接管点击：两边都挂回调时同一次点击会被处理两次，
 * 视觉上表现为「点了没反应」。这也是 M3 里把开关塞进 `ListItem` 的标准写法。
 */
@Composable
private fun DiagnosticsToggleRow(
    visible: Boolean,
    onChange: (Boolean) -> Unit,
) {
    ListItem(
        leadingContent = { Icon(Icons.Rounded.BugReport, contentDescription = null) },
        content = { Text(stringResource(R.string.debug_diagnostics_toggle)) },
        trailingContent = {
            Switch(checked = visible, onCheckedChange = null)
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable { onChange(!visible) },
    )
}
