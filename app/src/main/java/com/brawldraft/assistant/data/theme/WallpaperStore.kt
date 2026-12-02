package com.brawldraft.assistant.data.theme

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 自定义壁纸的本地副本。
 *
 * 选择器的 `content://` 授权不保证长期有效，选图后立刻把图片复制进应用内部
 * 文件；主题只读取这份副本，删除时也只清理应用内部文件。
 */
class WallpaperStore(private val context: Context) {

    /** 导入或替换壁纸，返回内部文件的绝对路径。 */
    suspend fun import(source: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(context.filesDir, FILE_NAME)
            val stream = context.contentResolver.openInputStream(source) ?: return@runCatching null
            stream.use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
            file.absolutePath
        }.getOrNull()
    }

    /** 删除壁纸副本；只处理应用内部路径，避免误删备份里写入的外部文件。 */
    suspend fun delete(path: String?) = withContext(Dispatchers.IO) {
        runCatching {
            val internalRoot = context.filesDir.canonicalPath + File.separator
            path?.takeIf { it.isNotBlank() }
                ?.let(::File)
                ?.takeIf { it.canonicalPath.startsWith(internalRoot) }
                ?.delete()
            File(context.filesDir, FILE_NAME).delete()
        }
    }

    private companion object {
        const val FILE_NAME = "theme_wallpaper.img"
    }
}
