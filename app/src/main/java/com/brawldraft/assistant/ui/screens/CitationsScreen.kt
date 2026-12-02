package com.brawldraft.assistant.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.brawldraft.assistant.R

/**
 * 「引用」二级页列出的项目与数据源。
 *
 * 数据源与图标沿用旧版 Web，框架部分换成原生版实际依赖；展示名走字符串资源，
 * 地址只作为跳转目标，副标题由地址派生，不额外存一份文案。
 */
private data class CitationItem(
    @StringRes val nameRes: Int,
    val url: String,
)

private val Citations = listOf(
    CitationItem(R.string.about_citation_brawlapi, "https://brawlapi.com"),
    CitationItem(R.string.about_citation_brawlify, "https://brawlify.com"),
    CitationItem(R.string.about_citation_lucide, "https://lucide.dev"),
    CitationItem(R.string.about_citation_compose, "https://developer.android.com/jetpack/compose"),
    CitationItem(R.string.about_citation_material3, "https://m3.material.io"),
    CitationItem(R.string.about_citation_materialkolor, "https://github.com/jordond/materialkolor"),
    CitationItem(
        R.string.about_citation_datastore,
        "https://developer.android.com/jetpack/androidx/releases/datastore",
    ),
    CitationItem(
        R.string.about_citation_coroutines,
        "https://kotlinlang.org/docs/coroutines-overview.html",
    ),
)

/** 致谢卡与列表卡统一 24dp 圆角。 */
private val CitationCardShape = RoundedCornerShape(24.dp)

/**
 * 「引用」二级页：返回箭头 + 大标题由 [SettingsPage] 提供，预测性返回由 NavHost 接管。
 *
 * 上方一张致谢说明卡，下方是「引用项目」分组与一张列表卡；每行显示项目名、网址副标题
 * 和右侧外链图标，点击在浏览器打开。
 */
@Composable
fun CitationsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val openFailedMessage = stringResource(R.string.about_open_failed)

    SettingsPage(
        title = stringResource(R.string.about_citations),
        onBack = onBack,
        modifier = modifier,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            shape = CitationCardShape,
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Text(
                text = stringResource(R.string.about_citations_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }

        Text(
            text = stringResource(R.string.about_citations_projects),
            fontSize = 16.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 20.dp, top = 16.dp, end = 20.dp, bottom = 10.dp),
        )

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = CitationCardShape,
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column {
                Citations.forEach { item ->
                    CitationRow(
                        name = stringResource(item.nameRes),
                        url = item.url,
                        onClick = { context.openUrl(item.url, openFailedMessage) },
                    )
                }
            }
        }
    }
}

/** 一条引用：项目名 + 网址副标题 + 外链图标，整行可点。 */
@Composable
private fun CitationRow(
    name: String,
    url: String,
    onClick: () -> Unit,
) {
    ListItem(
        headlineContent = { Text(text = name) },
        supportingContent = { Text(text = url.removePrefix("https://")) },
        trailingContent = {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}
