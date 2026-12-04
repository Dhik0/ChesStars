package com.brawldraft.assistant.data.sfx

import android.content.Context
import android.net.Uri
import com.brawldraft.assistant.data.model.GradeTier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 评级自定义音频的本地副本。
 *
 * 选择器的 `content://` 授权可能随应用更新或设备重启失效，导入时把音频复制进
 * 应用内部文件，持久化 `file://` Uri；这样同一档位可以反复导入覆盖，删除时
 * 也能直接清理磁盘文件。
 */
class ReviewSfxStore(private val context: Context) {

    /** 导入或替换一档音频，返回可供播放器直接使用的本地文件 Uri。 */
    suspend fun import(tier: GradeTier, source: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, DIRECTORY).apply { mkdirs() }
            val file = File(dir, fileName(tier))
            val stream = context.contentResolver.openInputStream(source) ?: return@runCatching null
            stream.use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
            Uri.fromFile(file).toString()
        }.getOrNull()
    }

    /** 导出备份用：读回一档自定义音频的文件字节；只认应用内部的 file Uri。 */
    suspend fun readBytes(storedUri: String?): ByteArray? = withContext(Dispatchers.IO) {
        storedUri?.takeIf { it.startsWith("file://") }
            ?.let { Uri.parse(it).path }
            ?.let(::File)
            ?.takeIf { it.isFile && it.length() > 0L }
            ?.readBytes()
    }

    /** 导入备份用：写一档音频的内部副本，返回新的 file Uri。 */
    suspend fun importBytes(tier: GradeTier, bytes: ByteArray): String? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, DIRECTORY).apply { mkdirs() }
            val file = File(dir, fileName(tier))
            file.writeBytes(bytes)
            Uri.fromFile(file).toString()
        }.getOrNull()
    }

    /** 删除一档自定义音频的本地副本；旧版本留下的 content Uri 只清记录。 */
    suspend fun delete(tier: GradeTier, storedUri: String?) = withContext(Dispatchers.IO) {
        runCatching {
            storedUri?.takeIf { it.startsWith("file://") }
                ?.let { Uri.parse(it) }
                ?.path
                ?.let(::File)
                ?.delete()
            File(File(context.filesDir, DIRECTORY), fileName(tier)).delete()
        }
    }

    private fun fileName(tier: GradeTier) = "${tier.name}.audio"

    private companion object {
        const val DIRECTORY = "review_sfx"
    }
}
