package com.brawldraft.assistant.data.model

import androidx.annotation.RawRes
import androidx.annotation.StringRes
import com.brawldraft.assistant.R

/**
 * 复盘音效预设。内置三套素材来自旧工程 `src/assets/sfx/`。
 *
 * [Custom] 指向用户导入的音频，导入时会复制进应用内部文件，Uri 存在
 * [AppSettings.reviewSfxCustomUris] 里。
 */
enum class SfxPreset(
    @param:StringRes val labelRes: Int,
    @param:RawRes val rawRes: Int?,
) {
    None(R.string.sfx_none, null),
    Pro2025(R.string.sfx_pro_2025, R.raw.sfx_pro_2025),
    Pro2026(R.string.sfx_pro_2026, R.raw.sfx_pro_2026),
    Hypercharge(R.string.sfx_hypercharge, R.raw.sfx_hypercharge),
    Custom(R.string.sfx_custom, null),
}

/**
 * 各评级的默认音效：只有「妙手」出声，其余静音——与旧工程「只有 `!!` 会出声」一致。
 */
fun defaultSfxByTier(): Map<GradeTier, SfxPreset> = GradeTier.entries.associateWith { tier ->
    if (tier == GradeTier.Brilliant) SfxPreset.Pro2025 else SfxPreset.None
}
