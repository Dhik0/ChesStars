package com.brawldraft.assistant.data.update

import com.brawldraft.assistant.data.meta.Http
import com.brawldraft.assistant.data.meta.HttpStatusException
import com.brawldraft.assistant.data.meta.MetaRemote
import com.brawldraft.assistant.data.meta.RepoFetchResult
import com.brawldraft.assistant.data.meta.RepoRef
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException

/** 仓库根目录 `version.json` 的结构。 */
private data class VersionManifest(
    /** 已按平台解析出的目标版本号（原生优先取 `androidVersion`，见 [parseManifest]） */
    val version: String,
    val releaseUrl: String,
    val apkUrl: String,
    val mirrorPrefixes: List<String>,
    val qqGroupUrl: String,
    val notes: String,
)

/** 检测到的新版本信息。 */
data class UpdateInfo(
    /** 去掉 v 前缀的版本号，如 1.2.0 */
    val version: String,
    /** 更新摘要（纯文本） */
    val notes: String,
    /** Release 页面地址 */
    val htmlUrl: String,
    /** APK 直链（GitHub 原链）；拿不到时为 null */
    val apkUrl: String?,
    /** 国内加速前缀，可能为空（为空时直接用 apkUrl） */
    val mirrorPrefixes: List<String>,
    /** QQ 群分享链接，未配置时为 null */
    val qqGroupUrl: String?,
    val publishedAt: String?,
)

/** 检查结果。失败不抛异常，统一收敛成 [Failed]。 */
sealed interface UpdateResult {
    data class Available(val info: UpdateInfo) : UpdateResult

    data class Latest(val current: String) : UpdateResult

    data class Failed(val reason: String) : UpdateResult
}

/**
 * App 新版本检测：双通道，永不打扰。
 *
 * 通道 1（主）：仓库根目录 `version.json`，复用数据拉取那套多段链路。
 * 好处是不吃 GitHub API 的 60 次/小时限流，还能顺带下发下载镜像与 QQ 群链接。
 * 通道 2（兜底）：GitHub Releases API，只在 version.json 全链路失败时才请求。
 *
 * 启动时后台静默请求，超时 / 限流 / 断网一律当作「没有更新」；
 * 只有真的拿到更高版本号才返回 [UpdateResult.Available]。
 */
class UpdateChecker(
    private val currentVersion: String,
    private val remote: suspend (RepoRef) -> RepoFetchResult = { MetaRemote.fetchRepoJson(it) },
) {

    private val manifestRef = RepoRef(
        owner = GITHUB_OWNER,
        repo = GITHUB_REPO,
        branch = "main",
        path = VERSION_MANIFEST_PATH,
    )

    suspend fun check(): UpdateResult {
        val failures = ArrayList<String>(2)

        try {
            return checkViaManifest()
        } catch (error: Throwable) {
            failures += "版本清单：${error.message}"
        }

        try {
            return checkViaReleases()
        } catch (error: Throwable) {
            failures += "Releases 接口：${error.message}"
        }

        return UpdateResult.Failed(failures.joinToString(" | "))
    }

    /** 通道 1：`version.json`（多段链路）。 */
    private suspend fun checkViaManifest(): UpdateResult {
        val res = remote(manifestRef)
        val manifest = parseManifest(JSONObject(res.body))

        val info = UpdateInfo(
            version = manifest.version,
            notes = summarizeNotes(manifest.notes),
            htmlUrl = manifest.releaseUrl,
            apkUrl = manifest.apkUrl,
            mirrorPrefixes = manifest.mirrorPrefixes,
            qqGroupUrl = manifest.qqGroupUrl.ifBlank { null },
            publishedAt = null,
        )
        return if (VersionCompare.isNewer(manifest.version, currentVersion)) {
            UpdateResult.Available(info)
        } else {
            UpdateResult.Latest(currentVersion)
        }
    }

    /** 通道 2：GitHub Releases API（兜底）。 */
    private suspend fun checkViaReleases(): UpdateResult {
        val res = try {
            withTimeout(RELEASE_TIMEOUT_MS) {
                Http.get(
                    url = GITHUB_RELEASES_API,
                    timeoutMs = RELEASE_TIMEOUT_MS,
                    accept = "application/vnd.github+json",
                )
            }
        } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) {
            throw SocketTimeoutException("请求超时")
        } catch (error: HttpStatusException) {
            throw error
        } catch (error: IOException) {
            throw error
        }

        val json = JSONObject(res.body)
        val version = VersionCompare.normalize(json.optString("tag_name"))
        if (!VersionCompare.isValid(version)) error("发布信息缺少版本号")

        val info = UpdateInfo(
            version = version,
            notes = summarizeNotes(json.optString("body")),
            htmlUrl = httpUrl(json.optString("html_url")) ?: GITHUB_RELEASES_PAGE,
            apkUrl = pickApkAsset(json, version),
            mirrorPrefixes = DEFAULT_MIRROR_PREFIXES,
            qqGroupUrl = null,
            publishedAt = json.optString("published_at").ifBlank { null },
        )
        return if (VersionCompare.isNewer(version, currentVersion)) {
            UpdateResult.Available(info)
        } else {
            UpdateResult.Latest(currentVersion)
        }
    }

    /**
     * 校验 `version.json`。字段缺失时抛错，交给上层降级到 Releases 通道，
     * 避免把半截配置（例如没有 apkUrl）当成有效更新推给用户。
     *
     * 版本号优先取平台专属字段 [PLATFORM_VERSION_FIELD]：同一份清单同时描述 Web 与原生，
     * 通用 `version` 是 Web 产品线的版本（2.x），原生是 3.x。只在平台字段缺失时才回退通用字段，
     * 否则 Web 一旦升到 2.2.0，原生 3.0.0 会被当成「有新版本」反复弹窗。
     */
    private fun parseManifest(json: JSONObject): VersionManifest {
        val version = resolvePlatformVersion(json)
            ?: error("version.json 缺少有效的 $PLATFORM_VERSION_FIELD / version")
        val apkUrl = httpUrl(json.optString("apkUrl"))
            ?: error("version.json 缺少有效 apkUrl")

        val mirrors = json.optJSONArray("mirrorPrefixes")
        val prefixes = if (mirrors == null) {
            emptyList()
        } else {
            List(mirrors.length()) { mirrors.optString(it) }
                .mapNotNull(::httpUrl)
        }

        return VersionManifest(
            version = version,
            releaseUrl = httpUrl(json.optString("releaseUrl")) ?: GITHUB_RELEASES_PAGE,
            apkUrl = apkUrl,
            mirrorPrefixes = prefixes,
            qqGroupUrl = httpUrl(json.optString("qqGroupUrl")).orEmpty(),
            notes = json.optString("notes"),
        )
    }

    /** 平台专属字段优先，缺失或非法时回退通用 `version`；两者都不可用返回 null。 */
    private fun resolvePlatformVersion(json: JSONObject): String? {
        val platform = VersionCompare.normalize(json.optString(PLATFORM_VERSION_FIELD))
        if (VersionCompare.isValid(platform)) return platform

        val generic = VersionCompare.normalize(json.optString("version"))
        return generic.takeIf { VersionCompare.isValid(it) }
    }

    /** 从 Release 资产里挑 APK 直链（优先名字里带版本号的那个）。 */
    private fun pickApkAsset(json: JSONObject, version: String): String? {
        val assets = json.optJSONArray("assets") ?: return null
        val apks = ArrayList<JSONObject>(assets.length())
        for (index in 0 until assets.length()) {
            val item = assets.optJSONObject(index) ?: continue
            if (item.optString("name").endsWith(".apk", ignoreCase = true)) apks += item
        }
        val preferred = apks.firstOrNull { it.optString("name").contains(version) } ?: apks.firstOrNull()
        return preferred?.let { httpUrl(it.optString("browser_download_url")) }
    }

    companion object {
        const val GITHUB_OWNER = "Dhik0"
        const val GITHUB_REPO = "ChesStars"
        const val VERSION_MANIFEST_PATH = "version.json"

        /**
         * `version.json` 里原生 App 的专属版本字段。
         *
         * Web 与原生共用一份清单，但版本号各走一条线（Web 2.x / 原生 3.x）。
         * 读清单时以本字段为准，缺失才回退通用 `version`。
         */
        const val PLATFORM_VERSION_FIELD = "androidVersion"
        const val GITHUB_RELEASES_PAGE = "https://github.com/Dhik0/ChesStars/releases/latest"
        const val GITHUB_RELEASES_API = "https://api.github.com/repos/Dhik0/ChesStars/releases/latest"

        /** 启动检测的超时：比数据拉取更短，避免弱网下拖住后台线程太久。 */
        const val RELEASE_TIMEOUT_MS = 6_000L

        /** `version.json` 没下发时的默认镜像前缀。 */
        val DEFAULT_MIRROR_PREFIXES: List<String> = listOf(
            "https://ghfast.top/",
            "https://gh-proxy.com/",
        )

        private const val NOTES_MAX = 1200

        private fun httpUrl(value: String?): String? {
            val text = value?.trim().orEmpty()
            return if (text.startsWith("http://", true) || text.startsWith("https://", true)) {
                text
            } else {
                null
            }
        }

        /**
         * Release 正文压成纯文本摘要。
         *
         * GitHub 的 body 是 Markdown，弹窗里直接渲染会出现一堆 `##` / `**` 噪音，
         * 所以做最轻量的清洗：去标题井号、列表符统一成「•」、去强调与代码标记、压空行。
         */
        fun summarizeNotes(body: String?): String {
            val text = body.orEmpty()
                .replace("\r\n", "\n")
                .replace(Regex("!\\[[^\\]]*\\]\\([^)]*\\)"), "")
                .replace(Regex("<!--[\\s\\S]*?-->"), "")
                .replace(Regex("^\\s{0,3}#{1,6}\\s+", RegexOption.MULTILINE), "")
                .replace(Regex("^\\s{0,3}[-*+]\\s+", RegexOption.MULTILINE), "• ")
                .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
                .replace(Regex("`([^`]+)`"), "$1")
                .replace(Regex("\\[([^\\]]+)\\]\\([^)]*\\)"), "$1")
                .replace(Regex("\n{3,}"), "\n\n")
                .trim()
            if (text.length <= NOTES_MAX) return text
            return text.take(NOTES_MAX).trimEnd() + "…"
        }

        /** 国内加速下载地址：`${mirrorPrefixes[0]}${apkUrl}`。 */
        fun mirrorDownloadUrl(prefixes: List<String>, apkUrl: String?): String? {
            if (apkUrl.isNullOrBlank()) return null
            val prefix = prefixes.firstOrNull {
                it.startsWith("http://", true) || it.startsWith("https://", true)
            } ?: return apkUrl
            return if (prefix.endsWith("/")) "$prefix$apkUrl" else "$prefix/$apkUrl"
        }
    }
}
