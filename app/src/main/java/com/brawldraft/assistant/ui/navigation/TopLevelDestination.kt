package com.brawldraft.assistant.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import com.brawldraft.assistant.R

/**
 * 底部导航的四个一级页面。
 */
enum class TopLevelDestination(
    val route: String,
    @StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    Draft(
        route = "draft",
        labelRes = R.string.nav_draft,
        selectedIcon = Icons.Rounded.EditNote,
        unselectedIcon = Icons.Outlined.EditNote,
    ),
    History(
        route = "history",
        labelRes = R.string.nav_history,
        selectedIcon = Icons.Rounded.History,
        unselectedIcon = Icons.Outlined.History,
    ),
    Settings(
        route = "settings",
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Rounded.Settings,
        unselectedIcon = Icons.Outlined.Settings,
    ),
    About(
        route = "about",
        labelRes = R.string.nav_about,
        selectedIcon = Icons.Rounded.Info,
        unselectedIcon = Icons.Outlined.Info,
    ),
}

/**
 * 二级页面路由。
 */
object AppRoutes {
    const val THEME_SETTINGS = "settings/theme"

    /** 复盘与战绩二级页：战绩显示模式 / 得分展示间隔 / 评级音效与音量。 */
    const val REVIEW_SETTINGS = "settings/review"

    /** 数据与备份二级页：数据日期 / 来源 / 拉取 / 导入导出。 */
    const val DATA_SETTINGS = "settings/data"

    /** 引用二级页：数据来源与项目致谢。 */
    const val CITATIONS = "about/citations"

    /** BP 选人界面。选图页是 `draft` 本身，两者共用「BP 助手」这个一级 Tab。 */
    const val DRAFT_BOARD = "draft/board"
}
