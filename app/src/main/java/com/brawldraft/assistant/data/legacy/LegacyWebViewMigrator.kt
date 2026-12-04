package com.brawldraft.assistant.data.legacy

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.brawldraft.assistant.data.HistoryRepository
import com.brawldraft.assistant.data.SettingsRepository
import com.brawldraft.assistant.data.history.HistoryCodec
import com.brawldraft.assistant.data.model.AppLanguage
import com.brawldraft.assistant.data.model.AppSettings
import com.brawldraft.assistant.data.model.HistoryDisplayMode
import com.brawldraft.assistant.data.model.MatchRecord
import com.brawldraft.assistant.data.model.ThemeMode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream
import java.io.File

/**
 * 覆盖安装后的一次性静默迁移：把旧版 WebView 壳的 localStorage 数据搬进原生仓库。
 *
 * 旧壳由 Capacitor 提供，页面 Origin 为 `https://localhost`，战绩写在
 * `brawl.draft.matchHistory`，偏好写在若干 `brawl.draft.*` 键里。同源读取必须在
 * WebView 里做：本类只在确认存在旧 `app_webview` 且未迁移过时创建不可见 WebView，
 * 用本地空页应答该 Origin 的请求后枚举 localStorage，随后立即销毁。
 *
 * 战绩转换复用 [HistoryCodec]（与「导入备份」同一套解析），字段口径如下：
 * `mapId → map`、`createdAt → timestamp`、`firstPick:'enemy' → allyFirst=false`、
 * `allyPicks[].brawlerId/pickOrder → ally/allyOrders`、`result` 小写 → 枚举名，
 * KDA 六项与 isSelf/isStarPlayer 原样保留；由 [HistoryRepository.mergeAll] 按 id 去重。
 */
class LegacyWebViewMigrator(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val historyRepository: HistoryRepository,
) {
    /** 已恢复的战绩条数；0 表示跳过或没有可恢复的记录。 */
    suspend fun migrate(): Int {
        if (settingsRepository.isLegacyWebViewMigrated()) return 0
        if (!File(context.applicationInfo.dataDir, LEGACY_WEBVIEW_DIR).isDirectory) return 0

        val dump = readLegacyStorage() ?: return 0
        val records = decodeRecords(dump.optString(KEY_HISTORY))
        val settings = settingsRepository.settings.first()

        // 全部写入成功才落迁移标记，失败留待下次冷启动重试。
        historyRepository.mergeAll(records)
        settingsRepository.applySettings(decodeSettings(dump, settings))
        decodeIgnoredVersions(dump).forEach { settingsRepository.addIgnoredUpdateVersion(it) }
        settingsRepository.markLegacyWebViewMigrated()
        return records.size
    }

    /** 在主线程创建不可见 WebView，同源读取旧 localStorage；任何异常都按「本次跳过」处理。 */
    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun readLegacyStorage(): JSONObject? = withContext(Dispatchers.Main) {
        val webView = runCatching { WebView(context.applicationContext) }.getOrNull()
            ?: return@withContext null
        try {
            webView.settings.javaScriptEnabled = true
            webView.settings.domStorageEnabled = true
            val loaded = CompletableDeferred<Unit>()
            webView.webViewClient = object : WebViewClient() {
                /** 用本地空页应答旧 Origin 的请求：URL 不变，localStorage 自然落在同一 Origin。 */
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): WebResourceResponse? {
                    val url = request?.url ?: return super.shouldInterceptRequest(view, request)
                    if (url.scheme == "https" && url.host == LEGACY_HOST) {
                        return WebResourceResponse(
                            "text/html",
                            "UTF-8",
                            ByteArrayInputStream(EMPTY_PAGE.toByteArray(Charsets.UTF_8)),
                        )
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    if (url == LEGACY_ORIGIN) loaded.complete(Unit)
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?,
                ) {
                    loaded.complete(Unit)
                }
            }
            webView.loadUrl(LEGACY_ORIGIN)
            if (withTimeoutOrNull(LOAD_TIMEOUT_MS) { loaded.await() } == null) return@withContext null

            val result = CompletableDeferred<String>()
            webView.evaluateJavascript(EXTRACT_SCRIPT) { value -> result.complete(value ?: "null") }
            val encoded = withTimeoutOrNull(EVALUATE_TIMEOUT_MS) { result.await() }
                ?: return@withContext null
            val raw = JSONTokener(encoded).nextValue() as? String ?: return@withContext null
            JSONObject(raw)
        } catch (_: Exception) {
            null
        } finally {
            webView.stopLoading()
            webView.destroy()
        }
    }

    /** 旧信封 `{schemaVersion, records}` 或裸数组 → 原生记录，字段映射交给 HistoryCodec。 */
    private fun decodeRecords(raw: String?): List<MatchRecord> {
        if (raw.isNullOrBlank()) return emptyList()
        val parsed = runCatching { JSONTokener(raw).nextValue() }.getOrNull() ?: return emptyList()
        val array = when (parsed) {
            is JSONArray -> parsed
            is JSONObject -> parsed.optJSONArray("records")
            else -> null
        } ?: return emptyList()

        val normalized = JSONArray()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            if (item.optString("id").isBlank()) continue
            if (item.optString("map").isBlank() && item.optString("mapId").isBlank()) continue
            val record = JSONObject(item.toString())
            if (!record.has("timestamp")) {
                record.put("timestamp", record.optLong("createdAt", 0L))
            }
            if (!record.has("updatedAt")) {
                record.put("updatedAt", record.optLong("timestamp", 0L))
            }
            when (record.optString("result")) {
                "win" -> record.put("result", "Win")
                "loss" -> record.put("result", "Loss")
                "pending" -> record.put("result", "Pending")
            }
            normalized.put(record)
        }
        return HistoryCodec.fromJsonArray(normalized)
    }

    /**
     * 旧偏好逐项映射；没有原生对应项的键（微染色等）保持现状。
     *
     * 屏蔽名单单独走 [decodeBlockedIds]：它是唯一一项「集合」形状的数据，
     * 解析失败只让这一项回落空集，不影响其它设置项与战绩的迁移。
     */
    private fun decodeSettings(dump: JSONObject, current: AppSettings): AppSettings {
        fun value(key: String): String? = dump.optString(key).takeIf { it.isNotBlank() }

        val legacyMode = value(KEY_THEME_MODE)
        val legacyPalette = value(KEY_DARK_PALETTE)
        val themeMode = when {
            legacyMode == "system" -> ThemeMode.System
            legacyMode == "light" -> ThemeMode.Light
            legacyMode == "oled" || legacyPalette == "oled" -> ThemeMode.PureBlack
            legacyMode == "dark" || legacyMode == null -> ThemeMode.Dark
            else -> current.themeMode
        }
        val language = when (value(KEY_LANG)) {
            "zh-CN" -> AppLanguage.SimplifiedChinese
            "zh-TW" -> AppLanguage.TraditionalChinese
            "en" -> AppLanguage.English
            else -> current.language
        }
        val displayMode = when (value(KEY_EXACT_STAT)) {
            "true" -> HistoryDisplayMode.Precise
            "false" -> HistoryDisplayMode.Approximate
            else -> current.historyDisplayMode
        }
        val volume = value(KEY_SFX_VOLUME)?.toFloatOrNull()
            ?.let { (it / 100f).coerceIn(0f, 1f) } ?: current.reviewSfxVolume
        val interval = value(KEY_REVEAL_INTERVAL)?.toFloatOrNull()
            ?.let { it.coerceIn(0.2f, 2f) } ?: current.revealInterval
        val muted = when (value(KEY_SFX_MUTED)) {
            "1" -> true
            "0" -> false
            else -> current.reviewSfxMuted
        }
        return current.copy(
            themeMode = themeMode,
            language = language,
            historyDisplayMode = displayMode,
            reviewSfxVolume = volume,
            revealInterval = interval,
            reviewSfxMuted = muted,
            blockedBrawlerIds = decodeBlockedIds(valueOf(dump, KEY_BLOCKED)),
        )
    }

    /**
     * 旧版屏蔽名单（`brawl.draft.blockedBrawlers`，JSON 正整数数组）→ ID 集合。
     *
     * 解析失败只记一条日志并回落空集：这条数据是可选偏好，不值得为了它
     * 让整次迁移（含战绩）作废，更不能把用户卡在「每次冷启动都重试」的状态里。
     */
    private fun decodeBlockedIds(raw: String?): Set<Int> {
        if (raw.isNullOrBlank()) return emptySet()
        return runCatching {
            val array = JSONArray(raw)
            buildSet {
                for (index in 0 until array.length()) {
                    val id = array.optInt(index, 0)
                    if (id > 0) add(id)
                }
            }
        }.onFailure { error ->
            Log.w(TAG, "旧版屏蔽名单解析失败，按空集处理", error)
        }.getOrDefault(emptySet())
    }

    private fun decodeIgnoredVersions(dump: JSONObject): List<String> {
        val raw = valueOf(dump, KEY_IGNORED_VERSIONS) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            array.optString(index).takeIf { it.isNotBlank() }
        }
    }

    private fun valueOf(dump: JSONObject, key: String): String? =
        dump.optString(key).takeIf { it.isNotBlank() }

    private companion object {
        const val TAG = "LegacyMigrator"
        const val LEGACY_WEBVIEW_DIR = "app_webview"
        const val LEGACY_HOST = "localhost"
        const val LEGACY_ORIGIN = "https://localhost/"
        const val EMPTY_PAGE = "<!doctype html><html><body></body></html>"
        const val LOAD_TIMEOUT_MS = 3_000L
        const val EVALUATE_TIMEOUT_MS = 3_000L

        const val KEY_HISTORY = "brawl.draft.matchHistory"
        const val KEY_THEME_MODE = "brawl.draft.themeMode"
        const val KEY_DARK_PALETTE = "brawl.draft.darkPalette"
        const val KEY_LANG = "brawl.draft.lang"
        const val KEY_EXACT_STAT = "brawl.draft.prefs.exactStatMode"
        /** 旧版个人屏蔽名单（JSON 正整数数组），与 `utils/blockedBrawlers` 同一个键。 */
        const val KEY_BLOCKED = "brawl.draft.blockedBrawlers"
        const val KEY_SFX_VOLUME = "brawl.draft.prefs.sfxVolume"
        const val KEY_REVEAL_INTERVAL = "brawl.draft.prefs.revealInterval"
        const val KEY_SFX_MUTED = "brawl.draft.sfxMuted"
        const val KEY_IGNORED_VERSIONS = "chesstars.update.ignored"

        /** 枚举旧 Origin 下全部 localStorage 键，交给 Kotlin 侧挑选。 */
        val EXTRACT_SCRIPT = """
            (function () {
              var out = {};
              try {
                for (var i = 0; i < localStorage.length; i++) {
                  var key = localStorage.key(i);
                  out[key] = localStorage.getItem(key);
                }
              } catch (e) {}
              return JSON.stringify(out);
            })()
        """.trimIndent()
    }
}
