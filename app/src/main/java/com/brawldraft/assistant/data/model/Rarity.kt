package com.brawldraft.assistant.data.model

import androidx.annotation.StringRes
import com.brawldraft.assistant.R

/**
 * 英雄稀有度，档位顺序与旧工程 `src/data/rarity.ts` 的 `RARITY_ORDER` 一致（从低到高）。
 *
 * [color] 是官方主题色，只用于分区标题与描边；浅色主题下需要先压深再使用，
 * 由 `ui/theme/SemanticColors.kt` 的 `forSurface` 统一处理。
 */
enum class Rarity(
    @param:StringRes val labelRes: Int,
    val color: Long,
) {
    Common(R.string.rarity_common, 0xFF68FD58),
    Rare(R.string.rarity_rare, 0xFF68FD58),
    SuperRare(R.string.rarity_super_rare, 0xFF5AB3FF),
    Epic(R.string.rarity_epic, 0xFFD850FF),
    Mythic(R.string.rarity_mythic, 0xFFFE5E72),
    Legendary(R.string.rarity_legendary, 0xFFFFF11E),
    UltraLegendary(R.string.rarity_ultra_legendary, 0xFF2DD4BF),
    ;

    companion object {
        /** 分区展示顺序（`Common` 已并入 `Rare`，建池时跳过）。 */
        val ORDER: List<Rarity> = entries.toList()

        /**
         * 取英雄稀有度；表里没有的一律按「神话」兜底。
         * 表由旧工程 `scripts/gen-rarity.mjs` 生成，109 个英雄全覆盖。
         */
        fun of(brawlerId: Int): Rarity = BY_ID[brawlerId] ?: Mythic

        /** 分区归属：初始并入稀有，避免出现只有 1 个英雄的独立分区。 */
        fun sectionOf(brawlerId: Int): Rarity = of(brawlerId).let {
            if (it == Common) Rare else it
        }
    }
}

/** 英雄 id → 稀有度（109 项，与旧工程 `RARITY_BY_ID` 逐条一致）。 */
private val BY_ID: Map<Int, Rarity> = buildMap(128) {
    put(16000000, Rarity.Common)
    put(16000001, Rarity.Rare)
    put(16000002, Rarity.Rare)
    put(16000003, Rarity.Rare)
    put(16000006, Rarity.Rare)
    put(16000008, Rarity.Rare)
    put(16000010, Rarity.Rare)
    put(16000013, Rarity.Rare)
    put(16000024, Rarity.Rare)
    put(16000004, Rarity.SuperRare)
    put(16000007, Rarity.SuperRare)
    put(16000009, Rarity.SuperRare)
    put(16000018, Rarity.SuperRare)
    put(16000019, Rarity.SuperRare)
    put(16000022, Rarity.SuperRare)
    put(16000025, Rarity.SuperRare)
    put(16000027, Rarity.SuperRare)
    put(16000034, Rarity.SuperRare)
    put(16000061, Rarity.SuperRare)
    put(16000014, Rarity.Epic)
    put(16000015, Rarity.Epic)
    put(16000016, Rarity.Epic)
    put(16000020, Rarity.Epic)
    put(16000026, Rarity.Epic)
    put(16000029, Rarity.Epic)
    put(16000030, Rarity.Epic)
    put(16000035, Rarity.Epic)
    put(16000036, Rarity.Epic)
    put(16000039, Rarity.Epic)
    put(16000043, Rarity.Epic)
    put(16000045, Rarity.Epic)
    put(16000046, Rarity.Epic)
    put(16000048, Rarity.Epic)
    put(16000050, Rarity.Epic)
    put(16000051, Rarity.Epic)
    put(16000053, Rarity.Epic)
    put(16000058, Rarity.Epic)
    put(16000060, Rarity.Epic)
    put(16000065, Rarity.Epic)
    put(16000068, Rarity.Epic)
    put(16000069, Rarity.Epic)
    put(16000072, Rarity.Epic)
    put(16000077, Rarity.Epic)
    put(16000079, Rarity.Epic)
    put(16000082, Rarity.Epic)
    put(16000086, Rarity.Epic)
    put(16000089, Rarity.Epic)
    put(16000096, Rarity.Epic)
    put(16000106, Rarity.Epic)
    put(16000011, Rarity.Mythic)
    put(16000017, Rarity.Mythic)
    put(16000021, Rarity.Mythic)
    put(16000031, Rarity.Mythic)
    put(16000032, Rarity.Mythic)
    put(16000037, Rarity.Mythic)
    put(16000041, Rarity.Mythic)
    put(16000042, Rarity.Mythic)
    put(16000044, Rarity.Mythic)
    put(16000047, Rarity.Mythic)
    put(16000049, Rarity.Mythic)
    put(16000054, Rarity.Mythic)
    put(16000056, Rarity.Mythic)
    put(16000057, Rarity.Mythic)
    put(16000059, Rarity.Mythic)
    put(16000062, Rarity.Mythic)
    put(16000064, Rarity.Mythic)
    put(16000066, Rarity.Mythic)
    put(16000067, Rarity.Mythic)
    put(16000071, Rarity.Mythic)
    put(16000073, Rarity.Mythic)
    put(16000074, Rarity.Mythic)
    put(16000075, Rarity.Mythic)
    put(16000078, Rarity.Mythic)
    put(16000081, Rarity.Mythic)
    put(16000083, Rarity.Mythic)
    put(16000084, Rarity.Mythic)
    put(16000087, Rarity.Mythic)
    put(16000090, Rarity.Mythic)
    put(16000091, Rarity.Mythic)
    put(16000092, Rarity.Mythic)
    put(16000093, Rarity.Mythic)
    put(16000095, Rarity.Mythic)
    put(16000097, Rarity.Mythic)
    put(16000098, Rarity.Mythic)
    put(16000100, Rarity.Mythic)
    put(16000101, Rarity.Mythic)
    put(16000103, Rarity.Mythic)
    put(16000104, Rarity.Mythic)
    put(16000105, Rarity.Mythic)
    put(16000108, Rarity.Mythic)
    put(16000109, Rarity.Mythic)
    put(16000110, Rarity.Mythic)
    put(16000005, Rarity.Legendary)
    put(16000012, Rarity.Legendary)
    put(16000023, Rarity.Legendary)
    put(16000028, Rarity.Legendary)
    put(16000038, Rarity.Legendary)
    put(16000040, Rarity.Legendary)
    put(16000052, Rarity.Legendary)
    put(16000063, Rarity.Legendary)
    put(16000070, Rarity.Legendary)
    put(16000076, Rarity.Legendary)
    put(16000080, Rarity.Legendary)
    put(16000085, Rarity.Legendary)
    put(16000099, Rarity.Legendary)
    put(16000107, Rarity.Legendary)
    put(16000111, Rarity.Legendary)
    put(16000094, Rarity.UltraLegendary)
    put(16000102, Rarity.UltraLegendary)
}
