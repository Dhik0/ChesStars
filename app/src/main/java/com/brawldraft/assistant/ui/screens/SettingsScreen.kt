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
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.brawldraft.assistant.R
import com.brawldraft.assistant.data.model.AppLanguage

/**
 * 设置一级页。
 *
 * 语言卡片直接展开原地浮层菜单；主题 / 复盘与战绩 / 数据与备份走二级页。
 * 评级音效与音量已归入「复盘与战绩」，这里不再单列音效入口。
 */
@Composable
fun SettingsScreen(
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    onOpenThemeSettings: () -> Unit,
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

                SettingsGroup {
                    nav(
                        icon = Icons.Rounded.BarChart,
                        title = stringResource(R.string.settings_review),
                        onClick = onOpenReviewSettings,
                    )
                }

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
