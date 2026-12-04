package com.brawldraft.assistant.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.brawldraft.assistant.R
import com.brawldraft.assistant.ui.theme.LocalSurfaceOpacity
import com.brawldraft.assistant.ui.theme.LocalWallpaperActive

/**
 * 设置页的通用骨架。
 *
 * 一级页与各二级页共用同一套「分段卡片 + 行」的写法，避免同一个 `ListItem`
 * 在多个文件里各写一遍、间距各调一遍。
 */

/* ---------------- 分段卡片 ---------------- */

/** 组内行之间的垂直间隙。 */
private val SegmentGap = 2.dp

/** 分段卡片的大圆角（组首 / 组尾 / 单行）。 */
private val SegmentRadiusLarge = 20.dp

/** 分段卡片的小圆角（组内相邻处）。 */
private val SegmentRadiusSmall = 4.dp

/**
 * 按行在组内的位置决定圆角：单行四角全大、首行上大下小、末行上小下大、中间行全小。
 *
 * 这样一组行拼起来仍然是一张连续卡片，但每行都是独立 `Surface`，
 * 行间 2dp 缝隙把条目切开，比整块容器 + 分割线更接近 M3 Expressive 的分段列表。
 */
private fun segmentShape(index: Int, count: Int): Shape = when {
    count <= 1 -> RoundedCornerShape(SegmentRadiusLarge)
    index == 0 -> RoundedCornerShape(
        topStart = SegmentRadiusLarge,
        topEnd = SegmentRadiusLarge,
        bottomStart = SegmentRadiusSmall,
        bottomEnd = SegmentRadiusSmall,
    )

    index == count - 1 -> RoundedCornerShape(
        topStart = SegmentRadiusSmall,
        topEnd = SegmentRadiusSmall,
        bottomStart = SegmentRadiusLarge,
        bottomEnd = SegmentRadiusLarge,
    )

    else -> RoundedCornerShape(SegmentRadiusSmall)
}

/**
 * 设置分组的行构建器。
 *
 * 行的数量决定每行的圆角，所以必须先收集再统一渲染——用 [SettingsGroupScope]
 * 把 `content` 里的每次调用登记成一行，由 [SettingsGroup] 拿到总行数后按位置切圆角。
 */
internal class SettingsGroupScope {

    internal val rows = mutableListOf<@Composable () -> Unit>()

    /** 任意自定义内容作为一行（主题页的分段按钮、色板这类非 `ListItem` 控件）。 */
    fun item(content: @Composable () -> Unit) {
        rows += content
    }

    /** 可点击跳转的行（二级页入口）。 */
    fun nav(icon: ImageVector, title: String, onClick: () -> Unit) {
        rows += { NavigationRow(icon = icon, title = title, onClick = onClick) }
    }

    /** 「标题 + 当前值」行；[onClick] 为 null 时是只读信息行。 */
    fun value(
        icon: ImageVector,
        title: String,
        value: String,
        onClick: (() -> Unit)? = null,
    ) {
        rows += { ValueRow(icon = icon, title = title, value = value, onClick = onClick) }
    }

    /**
     * 「标题 + 当前值 + 滑块」行。
     *
     * [onValueChangeFinished] 只在抬手（或键盘/无障碍调整结束）时回调一次，
     * 用于持久化；拖动过程中的值由行内部草稿状态接管。
     */
    fun slider(
        icon: ImageVector,
        title: String,
        value: Float,
        valueRange: ClosedFloatingPointRange<Float>,
        steps: Int,
        formatValue: (Float) -> String,
        onValueChangeFinished: (Float) -> Unit,
    ) {
        rows += {
            SliderRow(
                icon = icon,
                title = title,
                value = value,
                valueRange = valueRange,
                steps = steps,
                formatValue = formatValue,
                onValueChangeFinished = onValueChangeFinished,
            )
        }
    }

    /** 触发一次动作的行（拉取数据这类带进度的即时操作）。 */
    fun action(
        icon: ImageVector,
        title: String,
        enabled: Boolean = true,
        inProgress: Boolean = false,
        onClick: () -> Unit,
    ) {
        rows += {
            ActionRow(
                icon = icon,
                title = title,
                enabled = enabled,
                inProgress = inProgress,
                onClick = onClick,
            )
        }
    }
}

/**
 * 一个设置分组：可选小标题 + 若干独立分段卡片。
 *
 * 分组之间靠 16dp 留白切开（每组自带 8dp 上下内边距），组内行间只留 2dp。
 */
@Composable
internal fun SettingsGroup(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable SettingsGroupScope.() -> Unit,
) {
    val scope = SettingsGroupScope()
    scope.content()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(SegmentGap)) {
            scope.rows.forEachIndexed { index, row ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = segmentShape(index, scope.rows.size),
                    color = MaterialTheme.colorScheme.surfaceContainer.copy(
                        alpha = LocalSurfaceOpacity.current,
                    ),
                ) {
                    row()
                }
            }
        }
    }
}

/**
 * 页面根容器：强制纯不透明底色。
 *
 * `NavHost` 做推入 / 弹出转场时两个页面会在同一块区域叠着画，页面底色只要有一点透明，
 * 上层页面的卡片缝隙里就会透出下层内容。所以每一页的最外层都必须是不透明的 [Surface]，
 * 让整页作为一个整体平移、淡出。
 *
 * [elevated] 只给推入式二级页：整页右滑时左缘投出一道柔和阴影，
 * 和底下的父页面之间有条明确的边界，不会白底贴白底糊成一片。
 */
@Composable
internal fun PageSurface(
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier
            .fillMaxSize()
            .then(if (elevated) Modifier.shadow(PageShadowElevation) else Modifier),
        color = if (LocalWallpaperActive.current) {
            Color.Transparent
        } else {
            MaterialTheme.colorScheme.background
        },
        content = content,
    )
}

/** 二级页左缘投影高度。16dp 足够看出层次，又不会在深色主题下糊成黑边。 */
private val PageShadowElevation = 16.dp

/**
 * 二级页骨架：顶栏返回 + 大标题 + 可滚动内容。
 *
 * 所有设置二级页（主题 / 复盘 / 数据）共用，保证返回按钮位置与
 * 内容起始留白一致。返回走 `NavHost` 弹栈，预测性返回手势由系统接管。
 *
 * 版面分三层：固定的一行返回按钮与可选右侧图标（自带状态栏避让，替代原先 `TopAppBar`
 * 的内边距），随后是可滚动区里左对齐的 `headlineMedium` 大标题与正文。
 */
@Composable
internal fun SettingsPage(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    PageSurface(modifier = modifier, elevated = true) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                )
                .windowInsetsPadding(
                    WindowInsets.navigationBars.only(WindowInsetsSides.Bottom),
                ),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                    )
                }
                Spacer(Modifier.weight(1f))
                Row(
                    modifier = Modifier.padding(end = 4.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
                )
                content()
            }
        }
    }
}

/* ---------------- 行 ---------------- */

/** 可点击跳转的行（二级页入口）。 */
@Composable
private fun NavigationRow(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
) {
    ListItem(
        leadingContent = { Icon(icon, contentDescription = null) },
        content = { Text(title) },
        trailingContent = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

/** 「标题 + 当前值」行；[onClick] 为 null 时是只读信息行。 */
@Composable
private fun ValueRow(
    icon: ImageVector,
    title: String,
    value: String,
    onClick: (() -> Unit)?,
) {
    ListItem(
        leadingContent = { Icon(icon, contentDescription = null) },
        content = { Text(title) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = value,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                )
                if (onClick != null) {
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null)
                }
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
    )
}

/**
 * 「标题 + 当前值 + 滑块」行（得分展示间隔这类连续量）。
 *
 * 拖动期间滑块只认行内的 [draftValue]，右侧数值也跟着草稿实时变；
 * 抬手才把最终值交给 [onValueChangeFinished] 落盘。若直接用外部传入的
 * 持久化值当 `value`，DataStore 异步回写慢于拖拽帧率，滑块会被旧值拽回去。
 */
@Composable
private fun SliderRow(
    icon: ImageVector,
    title: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    formatValue: (Float) -> String,
    onValueChangeFinished: (Float) -> Unit,
) {
    var draftValue by remember(value) { mutableFloatStateOf(value) }

    Column {
        ListItem(
            leadingContent = { Icon(icon, contentDescription = null) },
            content = { Text(title) },
            trailingContent = {
                Text(
                    text = formatValue(draftValue),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
        Slider(
            value = draftValue,
            onValueChange = { draftValue = it },
            onValueChangeFinished = { onValueChangeFinished(draftValue) },
            valueRange = valueRange,
            steps = steps,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .padding(bottom = 8.dp),
        )
    }
}

/** 触发一次动作的行，右侧可用小进度圈表示正在执行。 */
@Composable
private fun ActionRow(
    icon: ImageVector,
    title: String,
    enabled: Boolean,
    inProgress: Boolean,
    onClick: () -> Unit,
) {
    ListItem(
        leadingContent = { Icon(icon, contentDescription = null) },
        content = { Text(title) },
        trailingContent = {
            if (inProgress) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                )
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick),
    )
}

/* ---------------- 原地选项菜单 ---------------- */

/** 选项菜单圆角，与主卡片 24.dp 落在同一档。 */
private val OptionMenuRadius = 22.dp

/**
 * 与「语言」菜单完全一致的原地浮层：大圆角容器、选中项主色加粗并带 Check。
 */
@Composable
internal fun <T> OptionMenu(
    expanded: Boolean,
    options: List<T>,
    selected: T,
    labelOf: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    onDismissRequest: () -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        shape = RoundedCornerShape(OptionMenuRadius),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(
            alpha = LocalSurfaceOpacity.current,
        ),
        modifier = Modifier
            .padding(horizontal = 4.dp)
            .widthIn(min = 200.dp),
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            DropdownMenuItem(
                text = {
                    Text(
                        text = labelOf(option),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            LocalContentColor.current
                        },
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    )
                },
                trailingIcon = if (isSelected) {
                    {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                } else {
                    null
                },
                onClick = {
                    onSelect(option)
                    onDismissRequest()
                },
            )
        }
    }
}

/**
 * 「标题 + 当前值 + 上下双箭头」行，点击就地展开 [OptionMenu]。
 */
@Composable
internal fun <T> OptionMenuRow(
    options: List<T>,
    selected: T,
    labelOf: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    leadingContent: @Composable () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        ListItem(
            leadingContent = leadingContent,
            content = { Text(title) },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = labelOf(selected),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Icon(Icons.Rounded.UnfoldMore, contentDescription = null)
                }
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = if (onLongClick == null) {
                modifier.clickable { expanded = true }
            } else {
                modifier.combinedClickable(
                    onClick = { expanded = true },
                    onLongClick = onLongClick,
                )
            },
        )

        OptionMenu(
            expanded = expanded,
            options = options,
            selected = selected,
            labelOf = labelOf,
            onSelect = onSelect,
            onDismissRequest = { expanded = false },
        )
    }
}
