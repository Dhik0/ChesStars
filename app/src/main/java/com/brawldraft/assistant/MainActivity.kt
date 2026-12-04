package com.brawldraft.assistant

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.brawldraft.assistant.data.CustomAliasRepository
import com.brawldraft.assistant.data.HistoryRepository
import com.brawldraft.assistant.data.decodeAliases
import com.brawldraft.assistant.data.SettingsRepository
import com.brawldraft.assistant.data.backup.BackupStore
import com.brawldraft.assistant.data.legacy.LegacyWebViewMigrator
import com.brawldraft.assistant.data.meta.MetaRepository
import com.brawldraft.assistant.data.meta.MetaSource
import com.brawldraft.assistant.data.meta.PullFailureReason
import com.brawldraft.assistant.data.meta.PullResult
import com.brawldraft.assistant.data.model.AppLanguage
import com.brawldraft.assistant.data.model.AppSettings
import com.brawldraft.assistant.data.model.GradeTier
import com.brawldraft.assistant.data.model.SfxPreset
import com.brawldraft.assistant.data.sfx.ReviewSfxStore
import com.brawldraft.assistant.data.sfx.SfxPlayer
import com.brawldraft.assistant.data.theme.WallpaperLoadResult
import com.brawldraft.assistant.data.theme.WallpaperStore
import com.brawldraft.assistant.data.update.UpdateChecker
import com.brawldraft.assistant.data.update.UpdateInfo
import com.brawldraft.assistant.data.update.UpdateResult
import com.brawldraft.assistant.ui.ChesStarsApp
import com.brawldraft.assistant.ui.EngineUiState
import com.brawldraft.assistant.ui.ProvideAppLocale
import com.brawldraft.assistant.ui.orientation.FullscreenLandscapeController
import com.brawldraft.assistant.ui.theme.ChesStarsTheme
import com.brawldraft.assistant.ui.theme.resolveIsDark
import com.brawldraft.assistant.ui.window.ProvideWindowLayout
import com.brawldraft.assistant.ui.withAppLanguage
import com.materialkolor.ktx.themeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private val settingsRepository by lazy { SettingsRepository.create(this) }

    private val customAliasRepository by lazy { CustomAliasRepository.create(this) }

    private val historyRepository by lazy { HistoryRepository.create(this) }

    private val reviewSfxStore by lazy { ReviewSfxStore(applicationContext) }

    private val wallpaperStore by lazy { WallpaperStore(applicationContext) }

    /** BP 页全屏横屏开关；只在该页显示，不强制其它页面横屏。 */
    private val fullscreenLandscape by lazy { FullscreenLandscapeController(this) }

    /**
     * 语言偏好通过同步缓存读取，避免 attachBaseContext 阻塞等待 DataStore。
     */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.withAppLanguage(AppLanguageCache.read(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val settingsFlow = remember {
                settingsRepository.settings.onEach { AppLanguageCache.write(applicationContext, it.language) }
            }
            val settings by settingsFlow.collectAsState(initial = AppSettings())
            val records by historyRepository.records.collectAsState(initial = emptyList())
            val customAliases by customAliasRepository.aliases.collectAsState(initial = emptyMap())
            val isDark = settings.themeMode.resolveIsDark(isSystemInDarkTheme())

            LaunchedEffect(isDark) {
                applySystemBarAppearance(isDark)
            }

            /* ---------------- 数据仓库：缓存 → 内置 → 静默远端 ---------------- */

            val metaRepository = remember { MetaRepository.create(applicationContext) }
            val snapshot by metaRepository.snapshot.collectAsState()
            val metaLoading by metaRepository.loading.collectAsState()
            val metaFailed by metaRepository.failed.collectAsState()

            var retryToken by remember { mutableIntStateOf(0) }
            LaunchedEffect(retryToken) {
                metaRepository.load()
            }

            val engineState = EngineUiState(
                index = snapshot?.index,
                isLoading = metaLoading,
                hasError = metaFailed,
            )

            val sourceLabel = snapshot?.source?.let { source ->
                context.getString(
                    when (source) {
                        MetaSource.BUILTIN -> R.string.source_builtin
                        MetaSource.CACHE -> R.string.source_cache
                        MetaSource.REMOTE -> R.string.source_remote
                    },
                )
            }

            /* ---------------- 提示 / 拉取 / 更新 / 备份 ---------------- */

            val scope = rememberCoroutineScope()
            var message by remember { mutableStateOf<String?>(null) }
            var pulling by remember { mutableStateOf(false) }
            var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
            var checkingUpdate by remember { mutableStateOf(false) }

            /* ---------------- 自定义壁纸：解码 + 提取主题种子色 ---------------- */

            var wallpaperBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
            var wallpaperSeed by remember { mutableStateOf<ComposeColor?>(null) }
            var wallpaperLoading by remember { mutableStateOf(false) }

            LaunchedEffect(settings.wallpaperPath, settings.wallpaperTint) {
                val path = settings.wallpaperPath
                wallpaperLoading = !path.isNullOrBlank()
                when (val result = wallpaperStore.load(path)) {
                    WallpaperLoadResult.Absent -> {
                        wallpaperBitmap = null
                        wallpaperSeed = null
                    }

                    is WallpaperLoadResult.Loaded -> {
                        wallpaperBitmap = result.bitmap
                        // 只有打开「跟随壁纸取色」才做提色；否则省掉这次开销，主题用色卡种子色
                        wallpaperSeed = if (settings.wallpaperTint) {
                            withContext(Dispatchers.Default) {
                                runCatching {
                                    result.bitmap.themeColor(
                                        fallback = ComposeColor(settings.palette.seedColor),
                                    )
                                }.getOrNull()
                            }
                        } else {
                            null
                        }
                    }

                    // 路径指向的文件已经不可用：清掉无效路径，界面回落色卡并提示一次
                    WallpaperLoadResult.Invalid -> {
                        wallpaperBitmap = null
                        wallpaperSeed = null
                        settingsRepository.setWallpaperPath(null)
                        message = context.getString(R.string.wallpaper_invalid)
                    }
                }
                wallpaperLoading = false
            }

            /** 相册选图落到应用内部文件，避免 URI 授权过期后壁纸失效。 */
            fun applyWallpaper(uri: Uri) {
                scope.launch {
                    val previous = settings.wallpaperPath
                    val path = withContext(Dispatchers.IO) { wallpaperStore.import(uri) }
                    if (path == null) {
                        message = context.getString(R.string.wallpaper_failed)
                        return@launch
                    }
                    // 新文件写成功才动路径；路径写不进去就撤掉新文件，旧壁纸原样保留
                    val saved = runCatching { settingsRepository.setWallpaperPath(path) }.isSuccess
                    if (!saved) {
                        withContext(Dispatchers.IO) { wallpaperStore.delete(path) }
                        message = context.getString(R.string.wallpaper_failed)
                        return@launch
                    }
                    withContext(Dispatchers.IO) { wallpaperStore.delete(previous) }
                }
            }

            fun deleteWallpaper() {
                scope.launch {
                    withContext(Dispatchers.IO) {
                        wallpaperStore.delete(settings.wallpaperPath)
                    }
                    settingsRepository.setWallpaperPath(null)
                }
            }

            val legacyMigrator = remember {
                LegacyWebViewMigrator(applicationContext, settingsRepository, historyRepository)
            }
            LaunchedEffect(Unit) {
                val restored = legacyMigrator.migrate()
                if (restored > 0) {
                    message = context.getString(R.string.legacy_migration_restored, restored)
                }
            }

            val updateChecker = remember { UpdateChecker(BuildConfig.VERSION_NAME) }

            /** 静默检查：失败一律忽略；手动检查才把结果讲给用户。 */
            fun checkUpdate(silent: Boolean) {
                if (checkingUpdate) return
                checkingUpdate = true
                scope.launch {
                    val result = updateChecker.check()
                    checkingUpdate = false
                    when (result) {
                        is UpdateResult.Available -> {
                            // 手动检查一定给结果；只有静默检查才尊重「忽略此版本」
                            if (!silent || result.info.version !in settings.ignoredUpdateVersions) {
                                updateInfo = result.info
                            }
                        }

                        is UpdateResult.Latest -> if (!silent) {
                            message = context.getString(R.string.update_latest, result.current)
                        }

                        is UpdateResult.Failed -> if (!silent) {
                            message = context.getString(R.string.update_failed)
                        }
                    }
                }
            }

            LaunchedEffect(Unit) { checkUpdate(silent = true) }

            val sfxPlayer = remember { SfxPlayer(applicationContext) }
            DisposableEffect(Unit) {
                onDispose { sfxPlayer.release() }
            }

            /** 自定义评级音频落到应用内部文件，同一档位可反复导入覆盖。 */
            fun importReviewSfx(tier: GradeTier, uri: Uri) {
                scope.launch {
                    val savedUri = withContext(Dispatchers.IO) {
                        reviewSfxStore.import(tier, uri)
                    }
                    if (savedUri == null) {
                        message = context.getString(R.string.sfx_import_failed)
                        return@launch
                    }
                    settingsRepository.setReviewSfxCustomUri(tier, savedUri)
                    settingsRepository.setReviewSfxForTier(tier, SfxPreset.Custom)
                    if (settings.reviewSfxVolume > 0f) {
                        sfxPlayer.play(SfxPreset.Custom, savedUri, settings.reviewSfxVolume)
                    }
                }
            }

            fun deleteReviewSfx(tier: GradeTier) {
                scope.launch {
                    sfxPlayer.stop()
                    withContext(Dispatchers.IO) {
                        reviewSfxStore.delete(tier, settings.reviewSfxCustomUris[tier])
                    }
                    settingsRepository.setReviewSfxCustomUri(tier, null)
                }
            }

            /** 备份导出：壁纸与自定义音频以字节入档，路径 / Uri 在恢复时重新生成。 */
            suspend fun buildBackupAssets(): BackupStore.Assets {
                val wallpaper = wallpaperStore.readBytes(settings.wallpaperPath)
                    ?.let(BackupStore::encodePayload)
                val sfx = buildMap {
                    GradeTier.entries.forEach { tier ->
                        val uri = settings.reviewSfxCustomUris[tier] ?: return@forEach
                        val bytes = reviewSfxStore.readBytes(uri) ?: return@forEach
                        put(tier.name, BackupStore.encodePayload(bytes))
                    }
                }
                return BackupStore.Assets(wallpaper = wallpaper, reviewSfx = sfx)
            }

            ProvideWindowLayout {
                ProvideAppLocale(language = settings.language) {
                    ChesStarsTheme(settings = settings, wallpaperSeedColor = wallpaperSeed) {
                        ChesStarsApp(
                            settings = settings,
                            fullscreenLandscape = fullscreenLandscape,
                            wallpaper = wallpaperBitmap,
                            wallpaperLoading = wallpaperLoading,
                            engineState = engineState,
                            records = records,
                            customAliases = customAliases,
                            dataDate = snapshot?.dataDate,
                            dataSourceLabel = sourceLabel,
                            isPullingData = pulling,
                            currentVersion = BuildConfig.VERSION_NAME,
                            updateInfo = updateInfo,
                            checkingUpdate = checkingUpdate,
                            message = message,
                            // 重试只递增 token，由 LaunchedEffect 统一走 load()，避免重复读盘
                            onRetryEngine = { retryToken += 1 },
                            onPullData = {
                                if (!pulling) {
                                    pulling = true
                                    scope.launch {
                                        message = formatPullResult(context, metaRepository.pullNow())
                                        pulling = false
                                    }
                                }
                            },
                            onApplyBackup = { file, overwrite ->
                                scope.launch {
                                    if (overwrite) {
                                        historyRepository.replaceAll(file.records)
                                    } else {
                                        historyRepository.mergeAll(file.records)
                                    }
                                    val previousWallpaper = settings.wallpaperPath
                                    var nextSettings = BackupStore.toSettings(file.prefs, settings)
                                    file.assets?.let { assets ->
                                        if (overwrite || previousWallpaper.isNullOrBlank()) {
                                            val bytes = assets.wallpaper
                                                ?.let { runCatching { BackupStore.decodePayload(it) }.getOrNull() }
                                            nextSettings = nextSettings.copy(
                                                wallpaperPath = bytes?.let { wallpaperStore.importBytes(it) },
                                            )
                                        }
                                        val restoredSfx = buildMap {
                                            assets.reviewSfx.forEach { (tierName, payload) ->
                                                val tier = GradeTier.entries.firstOrNull { it.name == tierName }
                                                    ?: return@forEach
                                                if (!overwrite && settings.reviewSfxCustomUris.containsKey(tier)) {
                                                    return@forEach
                                                }
                                                val bytes = runCatching { BackupStore.decodePayload(payload) }
                                                    .getOrNull() ?: return@forEach
                                                reviewSfxStore.importBytes(tier, bytes)?.let { put(tier, it) }
                                            }
                                        }
                                        val sfxUris = if (overwrite) {
                                            restoredSfx
                                        } else {
                                            settings.reviewSfxCustomUris + restoredSfx
                                        }
                                        nextSettings = nextSettings.copy(
                                            reviewSfxCustomUris = sfxUris,
                                            reviewSfxByTier = nextSettings.reviewSfxByTier.mapValues { (tier, preset) ->
                                                if (preset == SfxPreset.Custom && !sfxUris.containsKey(tier)) {
                                                    SfxPreset.None
                                                } else {
                                                    preset
                                                }
                                            },
                                        )
                                        if (overwrite) {
                                            GradeTier.entries.forEach { tier ->
                                                if (tier !in restoredSfx) {
                                                    reviewSfxStore.delete(tier, settings.reviewSfxCustomUris[tier])
                                                }
                                            }
                                        }
                                    }
                                    settingsRepository.applySettings(nextSettings)
                                    if (file.assets != null && nextSettings.wallpaperPath != previousWallpaper) {
                                        wallpaperStore.delete(previousWallpaper)
                                    }
                                    // 旧备份没有这个字段时保持现状；有则覆盖或按英雄并集恢复。
                                    file.prefs.customBrawlerAliasesJson?.let { json ->
                                        val imported = decodeAliases(json)
                                        if (overwrite) {
                                            customAliasRepository.saveAll(imported)
                                        } else {
                                            val merged = customAliasRepository.getAliases().toMutableMap()
                                            imported.forEach { (id, names) ->
                                                merged[id] = (merged[id].orEmpty() + names).distinct()
                                            }
                                            customAliasRepository.saveAll(merged)
                                        }
                                    }
                                    message = context.getString(
                                        if (overwrite) R.string.backup_imported else R.string.backup_merged,
                                        file.records.size,
                                    )
                                }
                            },
                            onMessageShown = { message = null },
                            showMessage = { message = it },
                            onCheckUpdate = { checkUpdate(silent = false) },
                            onDismissUpdate = { updateInfo = null },
                            onIgnoreUpdate = {
                                updateInfo?.let { info ->
                                    scope.launch { settingsRepository.addIgnoredUpdateVersion(info.version) }
                                }
                                updateInfo = null
                            },
                            onOpenUrl = { url -> context.openUrl(url) },
                            onPlayReviewSfx = { tier ->
                                if (!settings.reviewSfxMuted && settings.reviewSfxVolume > 0f) {
                                    // 妙手兜底：旧版的全局预设只在 `!!` 出声。该档缺失或被清成 None 时
                                    // 回落到内置预设，避免迁移/备份恢复后双叹号变成哑弹；自定义音频始终优先。
                                    val configured = settings.reviewSfxByTier[tier]
                                    val preset = if (tier == GradeTier.Brilliant &&
                                        (configured == null || configured == SfxPreset.None)
                                    ) {
                                        SfxPreset.Pro2025
                                    } else {
                                        configured ?: SfxPreset.None
                                    }
                                    if (preset != SfxPreset.None) {
                                        sfxPlayer.play(
                                            preset = preset,
                                            customUri = settings.reviewSfxCustomUris[tier],
                                            volume = settings.reviewSfxVolume,
                                        )
                                    }
                                }
                            },
                            // 试听用选择器给出的目标音效，不依赖 DataStore 回写；音量为 0 直接跳过。
                            onPreviewReviewSfx = { preset, customUri ->
                                if (preset != SfxPreset.None && settings.reviewSfxVolume > 0f) {
                                    sfxPlayer.play(
                                        preset = preset,
                                        customUri = customUri,
                                        volume = settings.reviewSfxVolume,
                                    )
                                }
                            },
                            onSaveMatch = { record -> scope.launch { historyRepository.save(record) } },
                            onDeleteMatch = { id -> scope.launch { historyRepository.delete(id) } },
                            onClearHistory = { scope.launch { historyRepository.clear() } },
                            onThemeModeChange = { scope.launch { settingsRepository.setThemeMode(it) } },
                            onPaletteStyleChange = { scope.launch { settingsRepository.setPaletteStyle(it) } },
                            onPaletteChange = { id, style ->
                                scope.launch {
                                    settingsRepository.setPaletteId(id)
                                    if (style != null) settingsRepository.setPaletteStyle(style)
                                }
                            },
                            onWallpaperSelected = ::applyWallpaper,
                            onWallpaperTintChange = { scope.launch { settingsRepository.setWallpaperTint(it) } },
                            onDeleteWallpaper = ::deleteWallpaper,
                            onSurfaceOpacityChange = { scope.launch { settingsRepository.setSurfaceOpacity(it) } },
                            onColorSpecChange = { scope.launch { settingsRepository.setColorSpec(it) } },
                            onLanguageChange = { scope.launch { settingsRepository.setLanguage(it) } },
                            onHistoryDisplayModeChange = { scope.launch { settingsRepository.setHistoryDisplayMode(it) } },
                            onBlockedBrawlerIdsChange = { ids ->
                                scope.launch { settingsRepository.setBlockedBrawlerIds(ids) }
                            },
                            onAddCustomAlias = { id, alias ->
                                scope.launch { customAliasRepository.addAlias(id, alias) }
                            },
                            onRemoveCustomAlias = { id, alias ->
                                scope.launch { customAliasRepository.removeAlias(id, alias) }
                            },
                            onReviewSfxForTierChange = { tier, preset ->
                                scope.launch { settingsRepository.setReviewSfxForTier(tier, preset) }
                            },
                            onReviewSfxVolumeChange = { scope.launch { settingsRepository.setReviewSfxVolume(it) } },
                            onRevealIntervalChange = { scope.launch { settingsRepository.setRevealInterval(it) } },
                            onReviewSfxMutedChange = { scope.launch { settingsRepository.setReviewSfxMuted(it) } },
                            onImportReviewSfx = ::importReviewSfx,
                            onDeleteReviewSfx = ::deleteReviewSfx,
                            buildBackupAssets = ::buildBackupAssets,
                        )
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        fullscreenLandscape.dispose()
        super.onDestroy()
    }

    /**
     * 状态栏与导航栏保持透明，图标亮暗跟随当前主题的明暗。
     */
    private fun applySystemBarAppearance(isDark: Boolean) {
        val statusBarStyle = if (isDark) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        val navigationBarStyle = if (isDark) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(
            statusBarStyle = statusBarStyle,
            navigationBarStyle = navigationBarStyle,
        )
    }
}

/** 拉取结果 → 一句人话。服务层不认识任何语言，文案在这里组装。 */
private fun formatPullResult(context: Context, result: PullResult): String = when (result) {
    is PullResult.NotReady -> context.getString(R.string.pull_failed_unavailable)
    is PullResult.Latest -> context.getString(
        R.string.pull_latest,
        result.date ?: context.getString(R.string.settings_unknown),
    )

    is PullResult.Updated -> context.getString(
        if (result.persisted) R.string.pull_updated else R.string.pull_updated_no_persist,
        result.date ?: context.getString(R.string.settings_unknown),
    )

    is PullResult.Stale -> context.getString(R.string.pull_stale, result.hours)
    is PullResult.Failed -> context.getString(
        when (result.reason) {
            PullFailureReason.TIMEOUT -> R.string.pull_failed_timeout
            PullFailureReason.OFFLINE -> R.string.pull_failed_offline
            PullFailureReason.BLOCKED -> R.string.pull_failed_blocked
            PullFailureReason.UNAVAILABLE -> R.string.pull_failed_unavailable
        },
    )
}

/** 安全跳转：没有可处理的 Activity 时用 Toast 兜底。 */
private fun Context.openUrl(url: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, getString(R.string.about_open_failed), Toast.LENGTH_SHORT).show()
    }
}

/** attachBaseContext 同步读取的轻量语言缓存；首次读取 DataStore 后同步填充。 */
private object AppLanguageCache {
    private const val PREFERENCES_NAME = "chesstars_language_cache"
    private const val LANGUAGE_KEY = "language"

    fun read(context: Context): AppLanguage {
        val name = context.applicationContext
            .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .getString(LANGUAGE_KEY, null)
        return AppLanguage.entries.firstOrNull { it.name == name } ?: AppLanguage.System
    }

    fun write(context: Context, language: AppLanguage) {
        context.applicationContext
            .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(LANGUAGE_KEY, language.name)
            .apply()
    }
}
