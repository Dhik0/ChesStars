package com.brawldraft.assistant.data.meta

import java.io.File

/**
 * 数据缓存落盘：`filesDir/brawl_meta.cache.json`。
 *
 * 存的是**远端原始 JSON 文本**而不是解析后的对象：一来省掉序列化开销，
 * 二来远端换了 schema 也能原样留着，下次解析失败就自动回落到内置资产。
 *
 * 写入走「临时文件 + 原子改名」：8.6 MB 写到一半被系统杀掉不会留下半截文件，
 * 否则下次启动会读到一份解析不了的缓存。
 */
class MetaCache(private val dir: File) {

    private val file = File(dir, FILE_NAME)
    private val temp = File(dir, "$FILE_NAME.tmp")

    /** 是否已有可用缓存（决定 `updated_at` 相同时要不要落盘）。 */
    fun exists(): Boolean = file.isFile && file.length() > 0

    /** 读缓存文本；不存在或读失败返回 null（缓存是加速项，不能拖垮启动）。 */
    fun read(): String? = runCatching {
        if (!exists()) null else file.readText()
    }.getOrNull()

    /** 写缓存；返回 false 表示没写进去（磁盘满 / 权限问题）。 */
    fun write(json: String): Boolean = runCatching {
        dir.mkdirs()
        temp.writeText(json)
        if (file.exists() && !file.delete()) {
            // 改名在某些文件系统上不允许覆盖已有文件，先删再试
            temp.delete()
            return false
        }
        temp.renameTo(file)
    }.getOrDefault(false)

    fun clear() {
        runCatching { file.delete() }
        runCatching { temp.delete() }
    }

    private companion object {
        const val FILE_NAME = "brawl_meta.cache.json"
    }
}
