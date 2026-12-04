package com.brawldraft.assistant.data.theme

import android.content.Context
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** 读取壁纸路径的结果：未设置 / 解码成功 / 路径已失效。 */
sealed interface WallpaperLoadResult {

    /** 没有配置自定义壁纸。 */
    data object Absent : WallpaperLoadResult

    /** 文件存在且解码成功。 */
    data class Loaded(val bitmap: ImageBitmap) : WallpaperLoadResult

    /** 文件缺失、为空或无法解码，路径已经不可用。 */
    data object Invalid : WallpaperLoadResult
}

/**
 * 自定义壁纸的本地副本。
 *
 * 选择器的 `content://` 授权不保证长期有效，选图后立刻把图片复制进应用内部
 * 文件；主题只读取这份副本，删除时也只清理应用内部文件。
 *
 * 每次导入都写一个新文件名：旧文件在新路径落盘之后才删，写入失败时旧壁纸
 * 仍然可用；路径字符串变化也让界面能重新解码新图。
 */
class WallpaperStore(private val context: Context) {

    /**
     * 导入或替换壁纸，返回新内部文件的绝对路径；失败返回 null。
     *
     * 只负责写新文件，不碰旧文件——旧文件由调用方在路径落盘成功后删除。
     */
    suspend fun import(source: Uri): String? = withContext(Dispatchers.IO) {
        val file = File(context.filesDir, newFileName())
        runCatching {
            val stream = context.contentResolver.openInputStream(source) ?: error("open failed")
            stream.use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
            if (file.length() <= 0L) error("empty file")
            file.absolutePath
        }.getOrElse {
            // 半截文件不留在磁盘上，避免之后被当成有效壁纸
            file.delete()
            null
        }
    }

    /** 导出备份用：读回当前壁纸的文件字节。 */
    suspend fun readBytes(path: String?): ByteArray? = withContext(Dispatchers.IO) {
        path?.takeIf { it.isNotBlank() }
            ?.let(::File)
            ?.takeIf { it.isFile && it.length() > 0L }
            ?.readBytes()
    }

    /** 导入备份用：把字节写进新的内部文件，返回新路径；失败返回 null。 */
    suspend fun importBytes(bytes: ByteArray): String? = withContext(Dispatchers.IO) {
        val file = File(context.filesDir, newFileName())
        runCatching {
            file.writeBytes(bytes)
            if (file.length() <= 0L) error("empty file")
            file.absolutePath
        }.getOrElse {
            file.delete()
            null
        }
    }

    /** 读取并解码壁纸；文件缺失、为空或解码失败时返回 [WallpaperLoadResult.Invalid]。 */
    suspend fun load(path: String?): WallpaperLoadResult = withContext(Dispatchers.Default) {
        if (path.isNullOrBlank()) return@withContext WallpaperLoadResult.Absent
        val file = File(path)
        if (!file.isFile || file.length() <= 0L) return@withContext WallpaperLoadResult.Invalid

        runCatching {
            val source = ImageDecoder.createSource(file)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val sample = maxOf(1, minOf(info.size.width, info.size.height) / 1080)
                decoder.setTargetSampleSize(sample)
            }.asImageBitmap()
        }.fold(
            onSuccess = { WallpaperLoadResult.Loaded(it) },
            onFailure = { WallpaperLoadResult.Invalid },
        )
    }

    /** 删除壁纸副本；只处理应用内部路径，避免误删备份里写入的外部文件。 */
    suspend fun delete(path: String?) = withContext(Dispatchers.IO) {
        runCatching {
            val internalRoot = context.filesDir.canonicalPath + File.separator
            path?.takeIf { it.isNotBlank() }
                ?.let(::File)
                ?.takeIf { it.canonicalPath.startsWith(internalRoot) }
                ?.delete()
        }
    }

    /** 唯一文件名：换壁纸时路径必然变化，界面据此重新解码。 */
    private fun newFileName(): String = "${FILE_PREFIX}${System.currentTimeMillis()}$FILE_SUFFIX"

    private companion object {
        const val FILE_PREFIX = "theme_wallpaper_"
        const val FILE_SUFFIX = ".img"
    }
}
