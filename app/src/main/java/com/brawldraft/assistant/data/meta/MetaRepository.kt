package com.brawldraft.assistant.data.meta

import android.content.res.AssetManager
import com.brawldraft.assistant.data.engine.MetaIndex
import com.brawldraft.assistant.data.engine.MetaParser
import com.brawldraft.assistant.data.engine.WinRateMatrix
import com.brawldraft.assistant.data.model.BrawlMeta
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** 当前这份数据从哪儿来。 */
enum class MetaSource {
    /** 上次成功拉取后落盘的缓存 */
    CACHE,

    /** 随包内置的 assets */
    BUILTIN,

    /** 本次运行内从远端拉到的 */
    REMOTE,
}

/**
 * 一份可用的数据集：解析后的 meta + 展平索引 + 来源信息。
 */
data class MetaSnapshot(
    val meta: BrawlMeta,
    val index: MetaIndex,
    val source: MetaSource,
    /** 数据文件自带的更新时间（原始串） */
    val updatedAt: String,
    /** 格式化后的数据日期（YYYY-MM-DD），给界面直接展示 */
    val dataDate: String?,
    val totalBattles: Long,
)

/** 手动拉取的结果。服务层只回结构化结果，具体文案由界面按当前语言组装。 */
sealed interface PullResult {
    /** 数据尚未初始化 */
    data object NotReady : PullResult

    /** 远端没有更新（甚至比本地更旧） */
    data class Latest(val date: String?, val battles: Long) : PullResult

    /** 已更新到新数据 */
    data class Updated(
        val date: String?,
        val battles: Long,
        /** false = 仅本次启动内有效（落盘失败） */
        val persisted: Boolean,
    ) : PullResult

    /** 只拿到 CDN 的旧副本，不能断言「已是最新」 */
    data class Stale(val hours: Long) : PullResult

    data class Failed(val reason: PullFailureReason) : PullResult
}

/** 拉取失败的性质：给界面一句「具体原因」，而不是笼统的「失败」。 */
enum class PullFailureReason {
    TIMEOUT,
    OFFLINE,
    BLOCKED,
    UNAVAILABLE,
}

/**
 * 数据仓库：离线优先 + 远程热更新（Stale-While-Revalidate）。
 *
 * 读取优先级：
 *   1. `filesDir` 缓存（上次成功拉取的完整 JSON）→ [MetaSource.CACHE]
 *   2. 打包内置 `assets/data/brawl_meta.json`（断网零延迟兜底）→ [MetaSource.BUILTIN]
 *   3. 进入界面后**后台静默**拉取远端，`updated_at` 更新则替换 → [MetaSource.REMOTE]
 *
 * 远端链路一律在进入界面之后异步跑，绝不挡在首屏前面——弱网下每段都可能超时，
 * 叠起来就是「一直转圈」。
 *
 * 解析（8.6 MB JSON → MetaIndex）放在 [compute] 上做，不阻塞主线程。
 */
class MetaRepository(
    private val assets: AssetManager,
    private val cache: MetaCache,
    private val remote: suspend () -> RepoFetchResult = { MetaRemote.fetchRepoJson(MetaRemote.META_REF) },
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val compute: CoroutineDispatcher = Dispatchers.Default,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {

    private val _snapshot = MutableStateFlow<MetaSnapshot?>(null)
    val snapshot: StateFlow<MetaSnapshot?> = _snapshot.asStateFlow()

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _failed = MutableStateFlow(false)
    val failed: StateFlow<Boolean> = _failed.asStateFlow()

    private val loadMutex = Mutex()
    private val remoteMutex = Mutex()

    /** 随包配置表（英雄 / 地图 / 模式）只读一次，远端只热更新 `brawl_meta.json`。 */
    private var configTables: ConfigTables? = null

    private data class ConfigTables(
        val brawlers: String?,
        val maps: String?,
        val modes: String?,
    )

    /** 解析后的一份数据（尚未挂到 [snapshot] 上）。 */
    private data class Parsed(
        val meta: BrawlMeta,
        val index: MetaIndex,
    )

    /**
     * 首屏加载：缓存优先，其次内置资产。返回 true 表示可以进界面。
     *
     * 成功后立刻起一个后台静默检查；失败也不会卡住——重试由界面按钮触发。
     */
    suspend fun load(): Boolean = loadMutex.withLock {
        if (_snapshot.value != null) return true
        _loading.value = true
        _failed.value = false

        val loaded = runCatching {
            val cached = withContext(io) { cache.read() }
            if (cached != null) {
                val parsed = parse(cached)
                _snapshot.value = snapshotOf(parsed, MetaSource.CACHE, lastModified = null)
                true
            } else {
                val builtin = withContext(io) { readAsset(META_ASSET) }
                    ?: error("缺少内置资产 $META_ASSET，请检查打包配置")
                val parsed = parse(builtin)
                _snapshot.value = snapshotOf(parsed, MetaSource.BUILTIN, lastModified = null)
                true
            }
        }.getOrDefault(false)

        _loading.value = false
        _failed.value = !loaded
        if (loaded) scope.launch { silentCheck() }
        loaded
    }

    /** 重试：清掉失败态后重跑 [load]。 */
    suspend fun retry(): Boolean {
        _failed.value = false
        return load()
    }

    /**
     * 启动后的静默检查：超时 / 失败一律忽略（用户手动拉取时才需要看到失败原因）。
     */
    suspend fun silentCheck() {
        if (_snapshot.value == null) return
        remoteMutex.withLock {
            try {
                val res = remote()
                val parsed = parse(res.body)
                val current = _snapshot.value ?: return@withLock
                val replace = MetaDates.shouldReplace(
                    incomingVersion = parsed.meta.schemaVersion,
                    incomingUpdatedAt = parsed.meta.updatedAt,
                    currentVersion = current.meta.schemaVersion,
                    currentUpdatedAt = current.meta.updatedAt,
                    hasCache = cache.exists(),
                )
                if (!replace) return@withLock
                // 落盘失败也不影响本次会话可用，只是重启后会退回上一份缓存
                withContext(io) { cache.write(res.body) }
                _snapshot.value = snapshotOf(parsed, MetaSource.REMOTE, res.lastModified)
            } catch (_: Throwable) {
                /* 静默失败：下次启动或用户手动拉取时再试 */
            }
        }
    }

    /**
     * 手动「立即拉取最新数据」：强制走网络，不查任何冷却时间，
     * 并把「已更新 / 已是最新 / 失败 / 只拿到缓存副本」明确回报给界面。
     */
    suspend fun pullNow(): PullResult {
        val current = _snapshot.value ?: return PullResult.NotReady

        return remoteMutex.withLock {
            try {
                val res = remote()
                val parsed = parse(res.body)
                val date = MetaDates.toLocalDateString(parsed.meta.updatedAt) ?: parsed.meta.updatedAt
                val battles = parsed.meta.totalBattles

                val replace = MetaDates.shouldReplace(
                    incomingVersion = parsed.meta.schemaVersion,
                    incomingUpdatedAt = parsed.meta.updatedAt,
                    currentVersion = current.meta.schemaVersion,
                    currentUpdatedAt = current.meta.updatedAt,
                    hasCache = cache.exists(),
                )

                if (!replace) {
                    // 只拿到 jsDelivr 分支缓存副本时不能说「已是最新」：
                    // 那份文件可能已经在边缘节点躺了几个小时，本地反而才是新的
                    val age = res.ageSeconds
                    if (res.channel == MetaChannel.CDN_BRANCH &&
                        age != null &&
                        age > MetaRemote.STALE_AFTER_SECONDS
                    ) {
                        return@withLock PullResult.Stale(hours = maxOf(1L, Math.round(age / 3600.0)))
                    }
                    // 远端确实没有更新：报本地当前数据的日期，不能把远端旧日期讲成最新
                    return@withLock PullResult.Latest(
                        date = current.dataDate ?: date,
                        battles = current.totalBattles,
                    )
                }

                val persisted = withContext(io) { cache.write(res.body) }
                _snapshot.value = snapshotOf(parsed, MetaSource.REMOTE, res.lastModified)
                PullResult.Updated(date = date, battles = battles, persisted = persisted)
            } catch (error: MetaRemoteException) {
                PullResult.Failed(reasonOf(error))
            } catch (error: Throwable) {
                PullResult.Failed(PullFailureReason.UNAVAILABLE)
            }
        }
    }

    /** 清掉本地缓存（调试 / 数据修复用），下次启动会回落到内置资产。 */
    suspend fun clearCache() {
        withContext(io) { cache.clear() }
    }

    /* ------------------------------------------------------------------ *
     * 内部
     * ------------------------------------------------------------------ */

    private suspend fun parse(json: String): Parsed = withContext(compute) {
        val meta = MetaParser.parseMeta(json)
        val tables = configTables ?: withContext(io) {
            ConfigTables(
                brawlers = readAsset(BRAWLERS_ASSET),
                maps = readAsset(MAPS_ASSET),
                modes = readAsset(MODES_ASSET),
            )
        }.also { configTables = it }

        val index = MetaIndex(
            meta = meta,
            matrix = WinRateMatrix.from(meta),
            brawlers = tables.brawlers?.let(MetaParser::parseBrawlers).orEmpty(),
            mapConfigs = tables.maps?.let(MetaParser::parseMapConfigs).orEmpty(),
            modeConfigs = tables.modes?.let(MetaParser::parseModeConfigs).orEmpty(),
        )
        Parsed(meta = meta, index = index)
    }

    private fun snapshotOf(parsed: Parsed, source: MetaSource, lastModified: String?): MetaSnapshot =
        MetaSnapshot(
            meta = parsed.meta,
            index = parsed.index,
            source = source,
            updatedAt = parsed.meta.updatedAt,
            dataDate = MetaDates.toLocalDateString(parsed.meta.updatedAt)
                ?: MetaDates.toLocalDateString(lastModified),
            totalBattles = parsed.meta.totalBattles,
        )

    private fun readAsset(path: String): String? = runCatching {
        assets.open(path).bufferedReader().use { it.readText() }
    }.getOrNull()

    private fun reasonOf(error: MetaRemoteException): PullFailureReason {
        val kinds = error.kinds
        if (kinds.isEmpty()) return PullFailureReason.UNAVAILABLE
        if (kinds.all { it.kind == FailureKind.TIMEOUT }) return PullFailureReason.TIMEOUT
        if (kinds.all { it.kind == FailureKind.OFFLINE }) return PullFailureReason.OFFLINE
        // 未认证的 GitHub 接口每小时只有 60 次，被限流时是 403 / 429
        if (kinds.any { it.kind == FailureKind.HTTP && (it.status == 403 || it.status == 429) }) {
            return PullFailureReason.BLOCKED
        }
        return PullFailureReason.UNAVAILABLE
    }

    companion object {
        const val META_ASSET = "data/brawl_meta.json"
        const val BRAWLERS_ASSET = "data/brawlers.json"
        const val MAPS_ASSET = "data/maps.json"
        const val MODES_ASSET = "data/modes.json"

        /** 进程级单例：旋转屏幕重建 Activity 时不会重新解析 8.6 MB JSON。 */
        @Volatile
        private var instance: MetaRepository? = null

        fun create(context: android.content.Context): MetaRepository {
            instance?.let { return it }
            return synchronized(this) {
                instance ?: MetaRepository(
                    assets = context.applicationContext.assets,
                    cache = MetaCache(File(context.applicationContext.filesDir, "meta")),
                ).also { instance = it }
            }
        }
    }
}
