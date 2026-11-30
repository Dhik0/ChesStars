package com.brawldraft.assistant.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.brawldraft.assistant.R
import com.brawldraft.assistant.data.model.AppLanguage

/**
 * 通用与交互二级页（`settings/general`）。
 *
 * 语言、触感反馈、过渡动画这三项都属于「整机行为」，跟主题配色、复盘战绩
 * 没有从属关系，所以单独成页，一级页只留入口。
 */
@Composable
fun GeneralSettingsScreen(
    language: AppLanguage,
    hapticsEnabled: Boolean,
    animationsEnabled: Boolean,
    onLanguageChange: (AppLanguage) -> Unit,
    onHapticsChange: (Boolean) -> Unit,
    onAnimationsChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showLanguagePicker by rememberSaveable { mutableStateOf(false) }

    SettingsPage(
        title = stringResource(R.string.settings_general),
        onBack = onBack,
        modifier = modifier,
    ) {
        SettingsGroup {
            value(
                icon = Icons.Rounded.Language,
                title = stringResource(R.string.settings_language),
                value = stringResource(language.labelRes),
                onClick = { showLanguagePicker = true },
            )
            toggle(
                icon = Icons.Rounded.Vibration,
                title = stringResource(R.string.settings_haptics),
                checked = hapticsEnabled,
                onCheckedChange = onHapticsChange,
            )
            toggle(
                icon = Icons.Rounded.Animation,
                title = stringResource(R.string.settings_animations),
                checked = animationsEnabled,
                onCheckedChange = onAnimationsChange,
            )
        }
    }

    if (showLanguagePicker) {
        OptionPickerSheet(
            options = AppLanguage.entries,
            selected = language,
            labelOf = { stringResource(it.labelRes) },
            onSelect = onLanguageChange,
            onDismiss = { showLanguagePicker = false },
        )
    }
}
