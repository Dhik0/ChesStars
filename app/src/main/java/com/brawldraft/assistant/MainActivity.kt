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
import androidx.compose.ui.platform.LocalContext
import com.brawldraft.assistant.data.HistoryRepository
import com.brawldraft.assistant.data.SettingsRepository
import com.brawldraft.assistant.data.backup.BackupStore
import com.brawldraft.assistant.data.meta.MetaRepository
import com.brawldraft.assistant.data.meta.MetaSource
import com.brawldraft.assistant.data.meta.PullFailureReason
import com.brawldraft.assistant.data.meta.PullResult
import com.brawldraft.assistant.data.model.AppLanguage
import com.brawldraft.assistant.data.model.AppSettings
import com.brawldraft.assistant.data.model.SfxPreset
import com.brawldraft.assistant.data.sfx.SfxPlayer
import com.brawldraft.assistant.data.update.UpdateChecker
import com.brawldraft.assistant.data.update.UpdateInfo
import com.brawldraft.assistant.data.update.UpdateResult
import com.brawldraft.assistant.ui.ChesStarsApp
import com.brawldraft.assistant.ui.EngineUiState
import com.brawldraft.assistant.ui.ProvideAppLocale
import com.brawldraft.assistant.ui.theme.ChesStarsTheme
import com.brawldraft.assistant.ui.theme.resolveIsDark
import com.brawldraft.assistant.ui.withAppLanguage
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val settingsRepository by lazy { SettingsRepository.create(this) }

    private val historyRepository by lazy { HistoryRepository.create(this) }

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

            ProvideAppLocale(language = settings.language) {
                ChesStarsTheme(
                    themeMode = settings.themeMode,
                    paletteStyle = settings.paletteStyle,
                    seedColor = settings.seedColor,
                ) {
                    ChesStarsApp(
                        settings = settings,
                        engineState = engineState,
                        records = records,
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
                                settingsRepository.applySettings(
                                    BackupStore.toSettings(file.prefs, settings),
                                )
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
                            val preset = settings.reviewSfxByTier[tier] ?: SfxPreset.None
                            if (!settings.reviewSfxMuted && preset != SfxPreset.None) {
                                sfxPlayer.play(
                                    preset = preset,
                                    customUri = settings.reviewSfxCustomUris[tier],
                                    volume = settings.reviewSfxVolume,
                                )
                            }
                        },
                        onSaveMatch = { record -> scope.launch { historyRepository.save(record) } },
                        onDeleteMatch = { id -> scope.launch { historyRepository.delete(id) } },
                        onClearHistory = { scope.launch { historyRepository.clear() } },
                        onThemeModeChange = { scope.launch { settingsRepository.setThemeMode(it) } },
                        onPaletteStyleChange = { scope.launch { settingsRepository.setPaletteStyle(it) } },
                        onSeedColorChange = { scope.launch { settingsRepository.setSeedColor(it) } },
                        onLanguageChange = { scope.launch { settingsRepository.setLanguage(it) } },
                        onHistoryDisplayModeChange = { scope.launch { settingsRepository.setHistoryDisplayMode(it) } },
                        onReviewSfxForTierChange = { tier, preset ->
                            scope.launch { settingsRepository.setReviewSfxForTier(tier, preset) }
                        },
                        onReviewSfxVolumeChange = { scope.launch { settingsRepository.setReviewSfxVolume(it) } },
                        onRevealIntervalChange = { scope.launch { settingsRepository.setRevealInterval(it) } },
                        onReviewSfxMutedChange = { scope.launch { settingsRepository.setReviewSfxMuted(it) } },
                        onReviewSfxCustomUriChange = { tier, uri ->
                            scope.launch { settingsRepository.setReviewSfxCustomUri(tier, uri) }
                        },
                        onHapticsChange = { scope.launch { settingsRepository.setHapticsEnabled(it) } },
                        onAnimationsChange = { scope.launch { settingsRepository.setAnimationsEnabled(it) } },
                    )
                }
            }
        }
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
