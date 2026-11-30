package com.brawldraft.assistant.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.brawldraft.assistant.R
import com.brawldraft.assistant.data.backup.BackupStore
import com.brawldraft.assistant.data.engine.MetaIndex
import com.brawldraft.assistant.data.model.BrawlMeta
import com.brawldraft.assistant.ui.localizedTierLabel
import java.util.Locale

/**
 * 数据与备份二级页（`settings/data`）。
 *
 * 版面自上而下：数据概览卡（来源胶囊 + 更新时间 + 双列核心指标）→ 独立的全宽拉取按钮
 * → 备份导入导出分组。概览卡只放读数，动作全部移出卡片，避免「看一眼」和「点一下」
 * 混在同一块区域里。
 */
@Composable
fun DataSettingsScreen(
    index: MetaIndex?,
    dataDate: String?,
    dataSourceLabel: String?,
    isPullingData: Boolean,
    onPullData: () -> Unit,
    buildBackupJson: () -> String,
    onImportBackupText: (String) -> Unit,
    onBackupMessage: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val meta = index?.meta

    // 导出备份：系统「另存为」，写成功后回一条提示
    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val written = runCatching {
            context.contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(buildBackupJson().toByteArray(Charsets.UTF_8))
            } ?: error("无法打开目标文件")
        }.isSuccess
        onBackupMessage(
            context.getString(
                if (written) R.string.backup_exported else R.string.backup_failed,
            ),
        )
    }

    // 导入备份：只读文件内容，校验与落盘交给上层（先校验再写，坏文件不碰现有数据）
    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                stream.readBytes().toString(Charsets.UTF_8)
            }
        }.getOrNull()
        if (text == null) {
            onBackupMessage(context.getString(R.string.backup_failed))
        } else {
            onImportBackupText(text)
        }
    }

    SettingsPage(
        title = stringResource(R.string.settings_data),
        onBack = onBack,
        modifier = modifier,
    ) {
        DataOverviewCard(
            meta = meta,
            dataDate = dataDate,
            dataSourceLabel = dataSourceLabel,
        )

        PullDataButton(isPullingData = isPullingData, onPullData = onPullData)

        SettingsGroup {
            nav(
                icon = Icons.Rounded.UploadFile,
                title = stringResource(R.string.settings_backup_export),
                onClick = { exportBackupLauncher.launch(BackupStore.fileName()) },
            )
            nav(
                icon = Icons.Rounded.Download,
                title = stringResource(R.string.settings_backup_import),
                onClick = {
                    importBackupLauncher.launch(arrayOf("application/json", "text/plain"))
                },
            )
        }
    }
}

/* ---------------- 数据概览卡 ---------------- */

/** 概览卡圆角：比设置分段的 20dp 更圆，一眼和下方列表区分开。 */
private val OverviewCardRadius = 24.dp

/** 拉取主按钮高度。 */
private val PullButtonHeight = 52.dp

/**
 * 数据概览卡：顶部一行「来源胶囊 + 更新日期」，下方双列核心指标。
 *
 * 底色用 `surfaceContainerLowest`（比页面底色更「凹」），配合 24dp 圆角做成一张
 * 独立的数据卡，而不是又一条设置分组。
 */
@Composable
private fun DataOverviewCard(
    meta: BrawlMeta?,
    dataDate: String?,
    dataSourceLabel: String?,
) {
    val unknown = stringResource(R.string.settings_unknown)
    val dateText = dataDate ?: unknown

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        shape = RoundedCornerShape(OverviewCardRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SourcePill(label = dataSourceLabel)
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = dateText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    MetricRow(
                        label = stringResource(R.string.settings_data_date),
                        value = dateText,
                    )
                    MetricRow(
                        label = stringResource(R.string.settings_min_tier),
                        value = minTierText(meta) ?: unknown,
                    )
                    MetricRow(
                        label = stringResource(R.string.settings_brawler_count),
                        value = meta?.brawlers?.size?.takeIf { it > 0 }?.let(::formatCount) ?: unknown,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    MetricRow(
                        label = stringResource(R.string.settings_total_battles),
                        value = meta?.totalBattles?.takeIf { it > 0 }?.let(::formatCount) ?: unknown,
                    )
                    MetricRow(
                        label = stringResource(R.string.settings_map_count),
                        value = meta?.maps?.size?.takeIf { it > 0 }?.let(::formatCount) ?: unknown,
                    )
                }
            }
        }
    }
}

/**
 * 数据来源胶囊。
 *
 * 上游可能给原始口径（`local cache` / `built-in` / `remote`），也可能已经是本地化文案，
 * 两种都收敛到同一套 `R.string.source_*`，保证切语言后胶囊文案跟着变。
 */
@Composable
private fun SourcePill(label: String?) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Text(
            text = localizedSourceLabel(label),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

/** 「次要灰字标签 + 深色数值」同行排布，双列网格的一格。 */
@Composable
private fun MetricRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

/* ---------------- 拉取主按钮 ---------------- */

/** 全宽胶囊按钮：拉取中换成加载指示器，按钮本身禁用防重复触发。 */
@Composable
private fun PullDataButton(
    isPullingData: Boolean,
    onPullData: () -> Unit,
) {
    Button(
        onClick = onPullData,
        enabled = !isPullingData,
        shape = CircleShape,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(top = 4.dp, bottom = 8.dp)
            .height(PullButtonHeight),
    ) {
        if (isPullingData) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = LocalContentColor.current,
            )
            Spacer(modifier = Modifier.width(10.dp))
        }
        Text(
            text = stringResource(R.string.settings_pull_data),
            style = MaterialTheme.typography.titleSmall,
        )
    }
}

/* ---------------- 取值与本地化 ---------------- */

/**
 * 最低段位门槛：数据里是 `min_tier = 16` + `minTierLabel = 传奇 I`，
 * 展示成 `传奇 I+`（表示「该段位及以上」）。缺标签时退回原始档位数字。
 */
@Composable
private fun minTierText(meta: BrawlMeta?): String? {
    if (meta == null || meta.minTier <= 0) return null
    val label = localizedTierLabel(meta.minTierLabel)
    return if (label.isBlank()) {
        formatCount(meta.minTier)
    } else {
        stringResource(R.string.tier_at_least, label)
    }
}

/** 数据来源口径 → 本地化文案；认不出的原样透传，空值退回「未知」。 */
@Composable
private fun localizedSourceLabel(raw: String?): String {
    val key = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
    val res = when (key) {
        "local cache", "cache", "本地缓存", "本機快取" -> R.string.source_cache
        "built-in", "builtin", "内置数据", "內建資料" -> R.string.source_builtin
        "remote", "remote update", "远程更新", "遠端更新" -> R.string.source_remote
        else -> null
    }
    if (res != null) return stringResource(res)
    return raw?.takeIf { it.isNotBlank() } ?: stringResource(R.string.settings_unknown)
}

/**
 * 千分位整数：`3653233` → `3,653,233`。
 *
 * 用固定 `Locale.US` 而不是默认 Locale，保证三套语言下分隔符一致——
 * 这里是数据口径的读数，不是金额，不需要按地区换成点号或空格。
 */
private fun formatCount(value: Long): String = String.format(Locale.US, "%,d", value)

private fun formatCount(value: Int): String = formatCount(value.toLong())
