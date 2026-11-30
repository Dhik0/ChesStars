package com.brawldraft.assistant.data.meta

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

/**
 * 一次文本 GET 的结果。
 *
 * [ageSeconds] 取自响应头 `Age`，用途只有一个：判断「这份数据是不是从 CDN 缓存里
 * 翻出来的旧副本」。jsDelivr 的分支地址边缘缓存 12 小时，`?t=` 也绕不过去，
 * 只有 `Age` 能证明它有多旧。
 */
internal data class HttpTextResult(
    val body: String,
    val lastModified: String?,
    val ageSeconds: Long?,
)

/** 非 2xx 响应。单独成类是为了让上层把「状态码」与「断网」分开提示。 */
internal class HttpStatusException(val status: Int) : Exception("HTTP $status")

/**
 * 极简 HTTP 客户端。
 *
 * 刻意不引 OkHttp：整份数据只有一次 GET，多一个依赖不划算。
 * 超时用 [HttpURLConnection] 的 connect/read 两个字段，外层再套一层
 * `withTimeout` 兜住「连接建立后一直不返回」的极端情况。
 */
internal object Http {

    /** GitHub API 强制要求 User-Agent，缺了直接 403。 */
    private const val USER_AGENT = "ChesStars-Android"

    suspend fun get(
        url: String,
        timeoutMs: Long,
        accept: String = "application/json",
    ): HttpTextResult = withContext(Dispatchers.IO) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs.toInt()
            readTimeout = timeoutMs.toInt()
            instanceFollowRedirects = true
            setRequestProperty("Accept", accept)
            setRequestProperty("User-Agent", USER_AGENT)
            // 防缓存交给 URL 上的 ?t= 参数：请求头里的 no-cache 不属于 CORS 安全列表头，
            // 在这里反而可能被中间层直接拒掉
        }

        try {
            val code = connection.responseCode
            if (code !in 200..299) throw HttpStatusException(code)
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            HttpTextResult(
                body = body,
                lastModified = connection.getHeaderField("Last-Modified"),
                ageSeconds = connection.getHeaderField("Age")?.toLongOrNull()?.takeIf { it >= 0 },
            )
        } catch (timeout: SocketTimeoutException) {
            throw timeout
        } catch (io: IOException) {
            throw io
        } finally {
            connection.disconnect()
        }
    }
}
