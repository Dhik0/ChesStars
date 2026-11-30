package com.brawldraft.assistant.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.brawldraft.assistant.R
import com.brawldraft.assistant.data.model.HistoryDisplayMode
import java.util.Locale

private enum class ReviewSheet { None, HistoryMode }

/**
 * 复盘与战绩二级页（`settings/review`）。
 *
 * 两项都只影响「战绩怎么展示、复盘怎么揭晓」，改动频率低但每局都在起作用，
 * 从一级页收进来后一级页不再被滑块撑高。
 */
@Composable
fun ReviewSettingsScreen(
    historyDisplayMode: HistoryDisplayMode,
    revealInterval: Float,
    onHistoryDisplayModeChange: (HistoryDisplayMode) -> Unit,
    onRevealIntervalChange: (Float) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var activeSheet by rememberSaveable { mutableStateOf(ReviewSheet.None) }

    SettingsPage(
        title = stringResource(R.string.settings_review),
        onBack = onBack,
        modifier = modifier,
    ) {
        SettingsGroup {
            value(
                icon = Icons.Rounded.BarChart,
                title = stringResource(R.string.settings_history_mode),
                value = stringResource(historyDisplayMode.labelRes),
                onClick = { activeSheet = ReviewSheet.HistoryMode },
            )
            slider(
                icon = Icons.Rounded.Timer,
                title = stringResource(R.string.settings_reveal_interval),
                value = revealInterval,
                valueRange = 0.2f..2f,
                steps = 17,
                formatValue = { String.format(Locale.US, "%.1fs", it) },
                onValueChangeFinished = onRevealIntervalChange,
            )
        }
    }

    when (activeSheet) {
        ReviewSheet.None -> Unit

        ReviewSheet.HistoryMode -> OptionPickerSheet(
            options = HistoryDisplayMode.entries,
            selected = historyDisplayMode,
            labelOf = { stringResource(it.labelRes) },
            onSelect = onHistoryDisplayModeChange,
            onDismiss = { activeSheet = ReviewSheet.None },
        )
    }
}
