package com.brawldraft.assistant.data.meta

import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.net.SocketTimeoutException

/**
 * 一个「GitHub 仓库 + 分支 + 文件路径」的引用。
 * 数据仓库的 `brawl_meta.json` 与 App 仓库的 `version.json` 都走同一套链路。
 */
data class RepoRef(
    val owner: String,
    val repo: String,
    val branch: String,
    /** 文件在仓库内的相对路径（不带前导 `/`） */
    val path: String,
)

/** 数据实际从哪一段拿到的（仅用于内部排查，不在界面展示）。 */
enum class MetaChannel {
    /** jsDelivr 精确 commit（不可变引用，无分支缓存） */
    CDN_SHA,

    /** GitHub Raw 直连 */
    RAW,

    /** ghfast.top 反代同一份 Raw（国内 raw 常连不上） */
    MIRROR,

    /** jsDelivr 分支直连：**可能拿到最长 12 小时的旧副本** */
    CDN_BRANCH,
}

/** 单段失败的性质：上层据此把「超时 / 断网 / 被拒」翻译成人话。 */
enum class FailureKind {
    TIMEOUT,
    OFFLINE,
    HTTP,
    OTHER,
}

data class MetaFailure(
    val kind: FailureKind,
    /** 仅 [FailureKind.HTTP] 时有值 */
    val status: Int? = null,
)

/** 一次成功拉取的结果。 */
data class RepoFetchResult(
    val body: String,
    /** 响应头 Last-Modified（数据日期兜底） */
    val lastModified: String?,
    /** 响应在共享缓存里躺了多久（秒） */
    val ageSeconds: Long?,
    /** 实际命中的链路 */
    val channel: MetaChannel,
    /** 实际请求的地址（不含防缓存参数） */
    val url: String,
)

/** 所有段都失败。`kinds` 与 `failures` 一一对应，供上层分类提示。 */
class MetaRemoteException(
    val failures: List<String>,
    val kinds: List<MetaFailure>,
) : Exception(failures.joinToString(" | ").ifEmpty { "所有远程链路均失败" })

/**
 * 远程元数据拉取：多段降级链路，**新鲜优先**。
 *
 * 背景：jsDelivr 对**分支引用**（`@main`）的文件在边缘节点缓存 12 小时，
 * 后端推送新数据后 App 可能半天都拉不到——这不是 URL 写错，而是 CDN 分支缓存，
 * 且 `?t=` 绕不过去（jsDelivr 按「解析后的分支版本」建缓存键，不看 query）。
 *
 * 链路顺序（与旧工程一致）：
 *   1. GitHub Commit API 取 main 最新 sha（4s 超时）→ `jsDelivr@<sha>`，不可变引用；
 *   2. 第一兜底：GitHub Raw 直连（`max-age=300`，同样不走分支缓存）；
 *   3. 第二兜底：ghfast.top 反代同一份 Raw；
 *   4. 最终兜底：`jsDelivr@main`——可能是旧副本，调用方靠响应头 `Age` 识别。
 *
 * 每段都带 `?t=<时间戳>` 防缓存参数（对第 2/3/4 段有效）。
 */
object MetaRemote {

    const val META_OWNER = "Dhik0"
    const val META_REPO = "-brawl-draft-core-"
    const val META_BRANCH = "main"
    const val META_FILE_PATH = "dist/brawl_meta.json"

    val META_REF = RepoRef(
        owner = META_OWNER,
        repo = META_REPO,
        branch = META_BRANCH,
        path = META_FILE_PATH,
    )

    /** 国内加速镜像前缀（与 APK 下载用的是同一套）。 */
    const val MIRROR_PREFIX = "https://ghfast.top/"

    /** 取 sha 的超时：拿不到就立刻走兜底，不值得等。 */
    const val COMMIT_TIMEOUT_MS = 4_000L

    /**
     * JSON 下载超时。
     *
     * 8.6 MB 在移动端弱网下 6s 明显不够，放宽到 15s；链路本身有多段兜底，
     * 所以每段只尝试一次——重试等于从头再下一遍 8.6 MB。
     */
    const val DOWNLOAD_TIMEOUT_MS = 15_000L

    /** 分支缓存副本的「过期」判定线：超过 10 分钟就不能断言「已是最新」。 */
    const val STALE_AFTER_SECONDS = 600L

    private val SHA_RE = Regex("^[0-9a-f]{7,40}$", RegexOption.IGNORE_CASE)

    fun commitApiUrl(ref: RepoRef): String =
        "https://api.github.com/repos/${ref.owner}/${ref.repo}/commits/${ref.branch}"

    fun pinnedUrl(ref: RepoRef, sha: String): String =
        "https://cdn.jsdelivr.net/gh/${ref.owner}/${ref.repo}@$sha/${ref.path}"

    fun branchCdnUrl(ref: RepoRef): String =
        "https://cdn.jsdelivr.net/gh/${ref.owner}/${ref.repo}@${ref.branch}/${ref.path}"

    fun rawUrl(ref: RepoRef): String =
        "https://raw.githubusercontent.com/${ref.owner}/${ref.repo}/${ref.branch}/${ref.path}"

    fun mirrorRawUrl(ref: RepoRef): String = "$MIRROR_PREFIX${rawUrl(ref)}"

    /** 追加防缓存参数（URL 已带 query 时用 `&` 连接）。 */
    fun withCacheBust(url: String, stamp: Long = System.currentTimeMillis()): String {
        val separator = if (url.contains('?')) '&' else '?'
        return "$url${separator}t=$stamp"
    }

    /**
     * 按顺序尝试各段，谁先成功用谁。全部失败抛 [MetaRemoteException]。
     */
    suspend fun fetchRepoJson(
        ref: RepoRef,
        timeoutMs: Long = DOWNLOAD_TIMEOUT_MS,
        cacheBust: Long = System.currentTimeMillis(),
    ): RepoFetchResult {
        val failures = ArrayList<String>(4)
        val kinds = ArrayList<MetaFailure>(4)

        // 1) 精确 Commit SHA：既能绕开分支缓存，又能走 jsDelivr 的快车
        val sha = resolveLatestSha(ref, failures, kinds, cacheBust)
        if (sha != null) {
            val url = pinnedUrl(ref, sha)
            try {
                val res = download(url, timeoutMs, cacheBust)
                return RepoFetchResult(res.body, res.lastModified, res.ageSeconds, MetaChannel.CDN_SHA, url)
            } catch (error: Throwable) {
                failures += "jsDelivr@${sha.take(7)}: ${error.message}"
                kinds += failureOf(error)
            }
        }

        // 2) 两个「不经过分支缓存」的源，最后才是 jsDelivr 分支
        val fallbacks = listOf(
            Triple(MetaChannel.RAW, rawUrl(ref), "GitHub Raw"),
            Triple(MetaChannel.MIRROR, mirrorRawUrl(ref), "国内反代"),
            Triple(MetaChannel.CDN_BRANCH, branchCdnUrl(ref), "jsDelivr@${ref.branch}"),
        )
        for ((channel, url, label) in fallbacks) {
            try {
                val res = download(url, timeoutMs, cacheBust)
                return RepoFetchResult(res.body, res.lastModified, res.ageSeconds, channel, url)
            } catch (error: Throwable) {
                failures += "$label: ${error.message}"
                kinds += failureOf(error)
            }
        }

        throw MetaRemoteException(failures, kinds)
    }

    /** 取目标仓库最新提交 sha；失败返回 null 并把原因记进 failures。 */
    private suspend fun resolveLatestSha(
        ref: RepoRef,
        failures: MutableList<String>,
        kinds: MutableList<MetaFailure>,
        cacheBust: Long,
    ): String? = try {
        val res = download(
            url = withCacheBust(commitApiUrl(ref), cacheBust),
            timeoutMs = COMMIT_TIMEOUT_MS,
            cacheBust = null,
            accept = "application/vnd.github.v3+json",
        )
        val sha = Regex("\"sha\"\\s*:\\s*\"([0-9a-fA-F]{7,40})\"")
            .find(res.body)?.groupValues?.get(1)
            ?.trim()
            .orEmpty()
        if (SHA_RE.matches(sha)) {
            sha
        } else {
            failures += "GitHub 提交接口：返回体缺少有效 sha"
            kinds += MetaFailure(FailureKind.OTHER)
            null
        }
    } catch (error: Throwable) {
        failures += "GitHub 提交接口：${error.message}"
        kinds += failureOf(error)
        null
    }

    private suspend fun download(
        url: String,
        timeoutMs: Long,
        cacheBust: Long?,
        accept: String = "application/json",
    ): HttpTextResult {
        val target = if (cacheBust == null) url else withCacheBust(url, cacheBust)
        return try {
            withTimeout(timeoutMs) { Http.get(target, timeoutMs, accept) }
        } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) {
            throw SocketTimeoutException("请求超时（${timeoutMs / 1000}s）")
        }
    }

    private fun failureOf(error: Throwable): MetaFailure = when (error) {
        is SocketTimeoutException -> MetaFailure(FailureKind.TIMEOUT)
        is kotlinx.coroutines.TimeoutCancellationException -> MetaFailure(FailureKind.TIMEOUT)
        is HttpStatusException -> MetaFailure(FailureKind.HTTP, error.status)
        is IOException -> MetaFailure(FailureKind.OFFLINE)
        else -> MetaFailure(FailureKind.OTHER)
    }
}
