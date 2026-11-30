package com.brawldraft.assistant.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.brawldraft.assistant.R
import com.brawldraft.assistant.data.update.UpdateChecker
import com.brawldraft.assistant.data.update.UpdateInfo

/**
 * 新版本提示。
 *
 * 只回答三件事：是什么版本、改了什么、去哪儿下。
 * 下载走系统浏览器：应用商店外分发本来就要用户自己点安装，内置下载器只会多一层权限。
 *
 * 备用下载（国内镜像）只在清单下发了前缀时出现——GitHub 直连在部分网络下不可达，
 * 但把镜像做成默认入口又会让人以为那是官方地址。
 */
@Composable
fun UpdateDialog(
    info: UpdateInfo,
    currentVersion: String,
    onDownload: (url: String) -> Unit,
    onDismiss: () -> Unit,
    onIgnore: () -> Unit,
) {
    val mirrorUrl = UpdateChecker.mirrorDownloadUrl(info.mirrorPrefixes, info.apkUrl)
    val primaryUrl = info.apkUrl ?: info.htmlUrl

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(R.string.update_title, info.version))
        },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.update_current, currentVersion),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (info.notes.isNotBlank()) {
                    Text(
                        text = info.notes,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .padding(top = 10.dp)
                            .verticalScroll(rememberScrollState()),
                    )
                }

                if (mirrorUrl != null && mirrorUrl != primaryUrl) {
                    TextButton(
                        onClick = { onDownload(mirrorUrl) },
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        Text(stringResource(R.string.update_mirror))
                    }
                }

                TextButton(onClick = onIgnore) {
                    Text(stringResource(R.string.update_ignore))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onDownload(primaryUrl) }) {
                Text(stringResource(R.string.update_download))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.update_later))
            }
        },
    )
}
