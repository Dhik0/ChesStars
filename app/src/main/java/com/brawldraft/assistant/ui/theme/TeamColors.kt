package com.brawldraft.assistant.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * 阵营语义色：蓝方（我方）/ 红方（敌方）。
 *
 * 与主题种子色无关，属于「阵营」这一固定语义，故单独常量管理，
 * 不散落到业务代码里。取值与旧工程 tailwind 的 blue-500 / red-500 一致。
 */
object TeamColors {
    val Ally = Color(0xFF3B82F6)
    val Enemy = Color(0xFFEF4444)
}
