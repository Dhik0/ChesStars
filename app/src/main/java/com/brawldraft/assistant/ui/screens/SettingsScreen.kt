package com.brawldraft.assistant.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.brawldraft.assistant.R

/**
 * 设置一级页。
 *
 * 只保留三组分段导航入口，具体选项全部收进二级页：
 * 外观与体验（主题 / 音效 / 通用）/ 复盘与战绩 / 数据与备份。
 * 一级页因此不再被滑块、开关与数据状态撑长，三项入口一屏可见。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onOpenThemeSettings: () -> Unit,
    onOpenSoundSettings: () -> Unit,
    onOpenGeneralSettings: () -> Unit,
    onOpenReviewSettings: () -> Unit,
    onOpenDataSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
                /* ---------------- 外观与体验 ---------------- */
                SettingsGroup(modifier = Modifier.padding(top = 4.dp)) {
                    nav(
                        icon = Icons.Rounded.Palette,
                        title = stringResource(R.string.settings_theme),
                        onClick = onOpenThemeSettings,
                    )
                    nav(
                        icon = Icons.Rounded.VolumeUp,
                        title = stringResource(R.string.settings_sound),
                        onClick = onOpenSoundSettings,
                    )
                    nav(
                        icon = Icons.Rounded.Tune,
                        title = stringResource(R.string.settings_general),
                        onClick = onOpenGeneralSettings,
                    )
                }

                /* ---------------- 复盘与战绩 ---------------- */
                SettingsGroup {
                    nav(
                        icon = Icons.Rounded.BarChart,
                        title = stringResource(R.string.settings_review),
                        onClick = onOpenReviewSettings,
                    )
                }

                /* ---------------- 数据与备份 ---------------- */
                SettingsGroup {
                    nav(
                        icon = Icons.Rounded.Storage,
                        title = stringResource(R.string.settings_data),
                        onClick = onOpenDataSettings,
                    )
                }
            }
        }
    }
}
