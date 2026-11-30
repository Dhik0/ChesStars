package com.brawldraft.assistant.ui

import com.brawldraft.assistant.data.engine.MetaIndex

/**
 * BP 引擎的加载状态。
 */
data class EngineUiState(
    val index: MetaIndex? = null,
    val isLoading: Boolean = true,
    val hasError: Boolean = false,
)
