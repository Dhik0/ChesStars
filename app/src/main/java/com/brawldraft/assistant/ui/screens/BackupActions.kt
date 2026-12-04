package com.brawldraft.assistant.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.brawldraft.assistant.R
import com.brawldraft.assistant.data.backup.BackupStore
import kotlinx.coroutines.launch

/**
 * 备份导入 / 导出的两个入口。
 *
 * 「数据与备份」二级页和「关于」页都要放这两条，但系统文件选择器的启动逻辑
 * （CreateDocument / OpenDocument + 读写 ContentResolver + 结果提示）只该有一份：
 * 两个页面各写一遍，早晚会有一边忘记处理取消或写失败。
 */
@Stable
internal class BackupActions(
    val export: () -> Unit,
    val import: () -> Unit,
)

/**
 * 绑定两个文件选择器。
 *
 * 导出走系统「另存为」，写成功后回一条提示；导入只把文件读成文本，校验与落盘
 * 交给上层（先校验再写，坏文件不碰现有数据）。
 */
@Composable
internal fun rememberBackupActions(
    buildBackupJson: suspend () -> String,
    onImportBackupText: (String) -> Unit,
    onBackupMessage: (String) -> Unit,
): BackupActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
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
    }

    val importLauncher = rememberLauncherForActivityResult(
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

    return remember(exportLauncher, importLauncher) {
        BackupActions(
            export = { exportLauncher.launch(BackupStore.fileName()) },
            import = { importLauncher.launch(arrayOf("application/json", "text/plain")) },
        )
    }
}
