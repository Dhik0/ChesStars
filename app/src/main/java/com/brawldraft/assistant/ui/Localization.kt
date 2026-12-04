package com.brawldraft.assistant.ui

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.brawldraft.assistant.R
import com.brawldraft.assistant.data.model.AppLanguage
import java.util.Locale

/**
 * 语言偏好转成 [Locale]，跟随系统时返回 null。
 */
fun AppLanguage.toLocale(): Locale? = languageTag?.let(Locale::forLanguageTag)

/**
 * 系统当前的 Locale。
 */
fun systemLocale(): Locale = Resources.getSystem().configuration.locales[0]

/** 段位名的罗马数字后缀（`传奇 III` → `III`）。 */
private val TIER_LABEL_PATTERN = Regex("^(.+?)\\s*([IVX]+)?$")

/**
 * 段位标签本地化：数据里是 `传奇 I` 这类中文标签，这里只换段位名，罗马数字原样保留。
 * 认不出的标签原样返回——宁可显示原文，也不要抹成空白。
 *
 * BP 页的段位徽标与「数据与备份」的最低段位门槛共用同一份映射，避免两处口径漂移。
 */
@Composable
fun localizedTierLabel(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    val matched = TIER_LABEL_PATTERN.find(trimmed) ?: return trimmed
    val base = matched.groupValues[1]
    val roman = matched.groupValues[2]
    val res = when (base.lowercase(Locale.ROOT)) {
        "青铜", "青銅", "bronze" -> R.string.tier_bronze
        "白银", "白銀", "silver" -> R.string.tier_silver
        "黄金", "黃金", "gold" -> R.string.tier_gold
        "钻石", "鑽石", "diamond" -> R.string.tier_diamond
        "神话", "神話", "mythic" -> R.string.tier_mythic
        "传奇", "傳奇", "legendary" -> R.string.tier_legendary
        "大师", "大師", "master", "masters" -> R.string.tier_masters
        "职业", "職業", "pro" -> R.string.tier_pro
        else -> return trimmed
    }
    val localized = stringResource(res)
    return if (roman.isNotBlank()) "$localized $roman" else localized
}

/**
 * 用指定语言包装 Context，用于 [android.app.Activity.attachBaseContext] 冷启动即生效。
 * 跟随系统时原样返回。
 */
fun Context.withAppLanguage(language: AppLanguage): Context {
    val locale = language.toLocale() ?: return this
    val configuration = Configuration(resources.configuration).apply { setLocale(locale) }
    return createConfigurationContext(configuration)
}

/**
 * 当前生效的语言标签：显式选择时用偏好，跟随系统时取系统首选语言。
 */
@Composable
fun currentLanguageTag(language: AppLanguage): String {
    val configuration = LocalConfiguration.current
    return language.languageTag ?: configuration.locales[0].toLanguageTag()
}

/**
 * 在 Compose 顶层注入语言配置。
 *
 * 只替换 [LocalResources]，[LocalContext] 保持为 Activity（[androidx.compose.material3.ModalBottomSheet]
 * 这类需要 Window token 的组件不能拿到 ConfigurationContext），
 * [LocalConfiguration] 也不再覆盖，保持系统给的实时值。
 */
@Composable
fun ProvideAppLocale(
    language: AppLanguage,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val locale = language.toLocale() ?: systemLocale()

    // 这里**不能**把 `context.resources.configuration` 再塞回 LocalConfiguration：
    // 它是 Activity 首次创建时的快照，而 Manifest 的 configChanges 已接管旋转与
    // 小窗尺寸变化，Activity 不会重建，那份快照就永远停在启动那一刻。
    //
    // 之前就是这么写的，导致任何读 LocalConfiguration 的地方（设置页的横竖屏判断）
    // 在小窗里读到的都是冷启动时的方向。现在只替换语言资源，LocalConfiguration 保持
    // 系统实时值，窗口拖动 / 旋转 / 分屏都能立刻反映出来。
    val localizedResources = remember(context, language) {
        val configuration = Configuration(context.resources.configuration).apply { setLocale(locale) }
        context.createConfigurationContext(configuration).resources
    }

    SideEffect { Locale.setDefault(locale) }

    CompositionLocalProvider(
        LocalResources provides localizedResources,
        content = content,
    )
}
