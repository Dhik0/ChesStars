package com.brawldraft.assistant.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavBackStackEntry
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.brawldraft.assistant.R
import com.brawldraft.assistant.data.capture.ScreenCapture
import com.brawldraft.assistant.data.encodeAliases
import com.brawldraft.assistant.data.model.AppLanguage
import com.brawldraft.assistant.data.model.AppSettings
import com.brawldraft.assistant.data.model.GradeTier
import com.brawldraft.assistant.data.model.HistoryDisplayMode
import com.brawldraft.assistant.data.model.MatchRecord
import com.brawldraft.assistant.data.model.MatchResult
import com.brawldraft.assistant.data.model.PaletteStyle
import com.brawldraft.assistant.data.model.SfxPreset
import com.brawldraft.assistant.data.model.ThemeMode
import com.brawldraft.assistant.data.backup.BackupStore
import com.materialkolor.dynamiccolor.ColorSpec
import com.brawldraft.assistant.data.update.UpdateInfo
import com.brawldraft.assistant.ui.components.UpdateDialog
import com.brawldraft.assistant.ui.navigation.AppRoutes
import com.brawldraft.assistant.ui.navigation.TopLevelDestination
import com.brawldraft.assistant.ui.orientation.FullscreenLandscapeController
import com.brawldraft.assistant.ui.screens.AboutScreen
import com.brawldraft.assistant.ui.screens.BlockedBrawlersScreen
import com.brawldraft.assistant.ui.screens.CitationsScreen
import com.brawldraft.assistant.ui.screens.CustomAliasScreen
import com.brawldraft.assistant.ui.screens.DataSettingsScreen
import com.brawldraft.assistant.ui.screens.DraftScreen
import com.brawldraft.assistant.ui.screens.EngineErrorScreen
import com.brawldraft.assistant.ui.screens.EngineLoadingScreen
import com.brawldraft.assistant.ui.screens.HistoryScreen
import com.brawldraft.assistant.ui.screens.MapPickerScreen
import com.brawldraft.assistant.ui.screens.ReviewSettingsScreen
import com.brawldraft.assistant.ui.screens.SettingsScreen
import com.brawldraft.assistant.ui.screens.ThemeSettingsScreen
import com.brawldraft.assistant.ui.screens.draft.DraftSession
import com.brawldraft.assistant.ui.screens.draft.DraftSessionSaver
import com.brawldraft.assistant.ui.theme.LocalSurfaceOpacity
import com.brawldraft.assistant.ui.window.LocalIsLandscapeWindow
import kotlinx.coroutines.launch

/** 双击退出的时间窗：首次返回后这段时间内再按一次才真正退出。 */
private const val EXIT_CONFIRM_WINDOW_MS = 2000L

/** 主界面路由；四个一级 Tab 由其内部的 HorizontalPager 承载。 */
private const val MAIN_ROUTE = "main"

/**
 * 二级页进出的共享轴时长：入场 220ms / 退场 180ms。
 *
 * 两者都在 150～250ms 的克制区间内：120Hz 下约 26 帧走完全程，
 * 手指刚离开屏幕动画就已经收尾，不会出现「点完还得等它演完」的拖沓感。
 */
private const val PUSH_ENTER_MS = 220
private const val PUSH_EXIT_MS = 180

/**
 * 共享轴位移除数：进出页各自只平移五分之一屏宽。
 *
 * 这不是 iOS 那种整页推走，而是 M3 shared-axis X——新旧两页同向平移、交叉淡入，
 * 位移量刚好够交代「层级往前 / 往后」，又不至于让整页横飞出去。1/5 屏宽在
 * 360dp 的机器上约 72dp，够看清方向，也不会把注意力从内容上拽走。
 */
private const val SHARED_AXIS_DIVISOR = 5

/**
 * 被二级页覆盖时，底层页面盖上的黑色蒙版浓度。
 *
 * 只靠 `fadeOut(targetAlpha = 0.85f)` 压不暗任何东西：页面底色本来就是不透明的
 * `background`，85% 叠在同色的 Scaffold 底上肉眼看不出差别。真正能拉开层次的是
 * 这层压在底层页面内容之上的黑蒙版——前景页右滑时，它后面的世界是暗的。
 */
private const val COVERED_SCRIM_ALPHA = 0.25f

/**
 * 被二级页覆盖时，底层页面的高斯模糊半径。
 *
 * 模糊只能柔化内容，压暗还得靠蒙版；两者叠在一起才有「前景浮在虚化的背景之上」的剥离感。
 * 仅在 Android 12（API 31）及以上生效，低版本只保留蒙版。
 */
private val COVERED_BLUR_RADIUS = 12.dp

/**
 * 预测性返回的起步死区：手势位移的前 8% 完全不产生画面位移。
 *
 * 侧滑返回的手势是从屏幕边缘开始累积的，`FastOutSlowInEasing` 在 t 极小时斜率最大，
 * 手指刚动一点画面就窜出去一大截，看起来像失控。把起步这段直接吞掉，
 * 手势必须先「站稳」再带动画面，反馈和手指才对齐。
 */
private const val PREDICTIVE_DEAD_ZONE = 0.08f

/**
 * 预测性返回专用缓动：起步死区 + 死区后线性跟进并轻微缓入。
 *
 * - `fraction <= 0.08`：返回 `0f`，画面完全不动。
 * - `0.08 .. 1`：先归一化到 `0 .. 1`，再与 smoothstep 按 65 : 35 混合。
 *   保留线性主干的即时跟手感，只用 35% 的缓入削掉曲线拐点，
 *   避免纯 `EaseInOut` 在死区出口处形成第二个「迟滞区」。
 *
 * 曲线严格单调、值域恰好 `[0f, 1f]`，不会过冲，回弹时不会出现画面抢跑。
 */
private val PredictiveBackEasing = Easing { fraction ->
    val linear = ((fraction - PREDICTIVE_DEAD_ZONE) / (1f - PREDICTIVE_DEAD_ZONE))
        .coerceIn(0f, 1f)
    val soft = linear * linear * (3f - 2f * linear)
    linear * 0.65f + soft * 0.35f
}

/**
 * 预测性返回时底层页淡入的起始透明度。
 *
 * 手势拖拽阶段前景页只跟手移动，底层页还没完全露出来；给它一个接近不透明的起点，
 * 手指刚推起来时下层不会透出黑底，松手完成回退时再补满到 1。
 */
private const val PREDICTIVE_POP_ALPHA = 0.85f

/** 除主界面容器外的路由均为推入式二级页。 */
private fun NavBackStackEntry.isSecondaryPage(): Boolean = destination.route != MAIN_ROUTE

/**
 * 底层页面效果层：被上层页面覆盖时做高斯模糊 + 压暗。
 *
 * 两个值都从 NavHost 的 [Transition] 里读，而不是按「路由有没有被覆盖」做布尔开关。
 * 预测性返回的手势会 seek 这条 Transition 的播放进度，子动画因此跟着手指走——
 * 拖到一半时模糊与蒙版也刚好走到一半，松手回退时再一起退回去。
 *
 * [covered] 只在主界面被二级页覆盖时启用；一级 Tab 的左右切换由 HorizontalPager 处理。
 */
@Composable
private fun CoveredPageLayer(
    covered: Boolean,
    transition: Transition<EnterExitState>,
    content: @Composable () -> Unit,
) {
    // 被覆盖（PreEnter / PostExit）才起效果；Visible 一律归零，静止状态不挂任何修饰符
    val blurRadius by transition.animateDp(
        transitionSpec = { tween(PUSH_EXIT_MS, easing = FastOutSlowInEasing) },
        label = "coveredBlurRadius",
    ) { state ->
        if (covered && state != EnterExitState.Visible) {
            COVERED_BLUR_RADIUS
        } else {
            0.dp
        }
    }
    val scrimAlpha by transition.animateFloat(
        transitionSpec = { tween(PUSH_EXIT_MS, easing = FastOutSlowInEasing) },
        label = "coveredScrimAlpha",
    ) { state ->
        if (covered && state != EnterExitState.Visible) {
            COVERED_SCRIM_ALPHA
        } else {
            0f
        }
    }

    // 高斯模糊走离屏渲染，静止时（0.dp）绝不挂载；API 31 以下没有 Blur，只降级为蒙版
    val blurApplied = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurRadius > 0.dp

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = if (blurApplied) {
                Modifier.fillMaxSize().blur(blurRadius)
            } else {
                Modifier.fillMaxSize()
            },
        ) {
            content()
        }
        // 蒙版压在模糊层之上：它自己不能被糊，否则边界会跟着软掉
        if (scrimAlpha > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = scrimAlpha)),
            )
        }
    }
}

/**
 * 应用主骨架：底部四页导航 + NavHost，二级页面自动隐藏底部导航。
 *
 * 「BP 助手」这一级有两个页面：`draft`（选图）与 `draft/board`（BP 选人）。
 * 选图页是应用首屏，未建局时没有返回按钮；建局后返回键先回选图页（BP 进度留在
 * [DraftSession] 里，重新选同一张图可以继续）。
 */
@Composable
fun ChesStarsApp(
    settings: AppSettings,
    fullscreenLandscape: FullscreenLandscapeController,
    wallpaper: ImageBitmap?,
    wallpaperLoading: Boolean,
    engineState: EngineUiState,
    records: List<MatchRecord>,
    customAliases: Map<Int, List<String>>,
    dataDate: String?,
    dataSourceLabel: String?,
    isPullingData: Boolean,
    currentVersion: String,
    updateInfo: UpdateInfo?,
    checkingUpdate: Boolean,
    message: String?,
    onRetryEngine: () -> Unit,
    onPullData: () -> Unit,
    onApplyBackup: (BackupStore.File, Boolean) -> Unit,
    onMessageShown: () -> Unit,
    showMessage: (String) -> Unit,
    onCheckUpdate: () -> Unit,
    onDismissUpdate: () -> Unit,
    onIgnoreUpdate: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onPlayReviewSfx: (GradeTier) -> Unit,
    onPreviewReviewSfx: (SfxPreset, String?) -> Unit,
    onSaveMatch: (MatchRecord) -> Unit,
    onDeleteMatch: (String) -> Unit,
    onClearHistory: () -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onPaletteStyleChange: (PaletteStyle) -> Unit,
    onPaletteChange: (String, PaletteStyle?) -> Unit,
    onWallpaperSelected: (Uri) -> Unit,
    onWallpaperTintChange: (Boolean) -> Unit,
    onDeleteWallpaper: () -> Unit,
    onSurfaceOpacityChange: (Float) -> Unit,
    onColorSpecChange: (ColorSpec.SpecVersion) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onHistoryDisplayModeChange: (HistoryDisplayMode) -> Unit,
    onBlockedBrawlerIdsChange: (Set<Int>) -> Unit,
    onAddCustomAlias: (Int, String) -> Unit,
    onRemoveCustomAlias: (Int, String) -> Unit,
    onReviewSfxForTierChange: (GradeTier, SfxPreset) -> Unit,
    onReviewSfxVolumeChange: (Float) -> Unit,
    onRevealIntervalChange: (Float) -> Unit,
    onReviewSfxMutedChange: (Boolean) -> Unit,
    onImportReviewSfx: (GradeTier, Uri) -> Unit,
    onDeleteReviewSfx: (GradeTier) -> Unit,
    buildBackupAssets: suspend () -> BackupStore.Assets,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val pagerState = rememberPagerState(pageCount = { TopLevelDestination.entries.size })

    /** 窗口横竖由根布局实测，页面不再各自去猜 orientation。 */
    val isLandscapeWindow = LocalIsLandscapeWindow.current

    // BP 进度挂在应用层：退到选图页再进来不会丢，旋转屏幕也不会丢
    val draftSession = rememberSaveable(saver = DraftSessionSaver) { DraftSession() }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val exitHint = stringResource(R.string.exit_hint)
    val context = LocalContext.current

    /** 校验通过、等待用户选择「合并 / 覆盖」的备份文件 */
    var pendingBackup by remember { mutableStateOf<BackupStore.File?>(null) }

    /** 无障碍授权被系统后台清掉时的提示弹窗 */
    var showRevokedDialog by remember { mutableStateOf(false) }
    /** 本次失活只提醒一次；用户点了「稍后」后不再每次回前台都弹 */
    var revokedPrompted by remember { mutableStateOf(false) }

    // 无障碍服务被杀通常发生在后台，回到前台时查一次：以前授权过、现在系统里已关掉，
    // 就弹窗告诉用户并引导重新授权。已经开启则补记授权标记。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event != Lifecycle.Event.ON_RESUME) return@LifecycleEventObserver
            if (!ScreenCapture.isSupported) return@LifecycleEventObserver
            if (ScreenCapture.isGranted || ScreenCapture.isEnabledInSystem(context)) {
                ScreenCapture.rememberGranted(context)
                revokedPrompted = false
                showRevokedDialog = false
            } else if (!revokedPrompted && ScreenCapture.wasGrantedBefore(context)) {
                showRevokedDialog = true
                revokedPrompted = true
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    /** 外部推来的提示（拉取数据 / 备份 / 更新检查结果）统一走同一个 Snackbar */
    LaunchedEffect(message) {
        val text = message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(text)
        onMessageShown()
    }
    var lastBackAt by rememberSaveable { mutableLongStateOf(0L) }

    /**
     * Debug 构建的窗口诊断浮层开关。
     *
     * 状态挂在这里而不是 DataStore：它只服务于当次调试，进程重启回到默认开启，
     * 也不需要为 Release 预留一个永远用不到的持久化字段。
     */
    var diagnosticsVisible by rememberSaveable { mutableStateOf(true) }

    val currentTab = TopLevelDestination.entries.getOrNull(pagerState.targetPage)
        ?: TopLevelDestination.Draft
    val showBottomBar = currentRoute == MAIN_ROUTE

    /** 切到指定一级 Tab。 */
    fun goToTab(index: Int) {
        scope.launch { pagerState.animateScrollToPage(index) }
    }

    // 非「BP 助手」的一级页 → 返回键先回 BP 助手（二级页由 NavHost 自己弹栈）
    BackHandler(
        enabled = showBottomBar && currentTab != TopLevelDestination.Draft,
    ) {
        goToTab(TopLevelDestination.Draft.ordinal)
    }

    // 选图页是最顶层：双击退出，首次只提示
    val activity = LocalContext.current.findActivity()
    BackHandler(enabled = showBottomBar && currentTab == TopLevelDestination.Draft) {
        val now = System.currentTimeMillis()
        if (lastBackAt != 0L && now - lastBackAt <= EXIT_CONFIRM_WINDOW_MS) {
            activity?.finish()
        } else {
            lastBackAt = now
            scope.launch { snackbarHostState.showSnackbar(exitHint) }
        }
    }

    /** 导入文本先纯校验，坏文件一个字都不写；通过后弹「合并 / 覆盖」确认。 */
    fun handleImportBackup(text: String) {
        when (val result = BackupStore.parse(text)) {
            is BackupStore.ParseResult.Ok -> pendingBackup = result.file
            is BackupStore.ParseResult.Invalid -> showMessage(
                context.getString(
                    when (result.reason) {
                        BackupStore.Reason.JSON -> R.string.backup_invalid_json
                        BackupStore.Reason.SCHEMA -> R.string.backup_invalid_schema
                        BackupStore.Reason.VERSION -> R.string.backup_invalid_version
                        BackupStore.Reason.RECORDS -> R.string.backup_invalid_records
                    },
                ),
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (wallpaper != null) {
            Image(
                bitmap = wallpaper,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            // 壁纸之上压一层主题色蒙版，保证低透明度底板上的文字仍有对比度。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.45f)),
            )
        }
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = if (wallpaper != null) {
                Color.Transparent
            } else {
                MaterialTheme.colorScheme.background
            },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            AnimatedVisibility(
                visible = showBottomBar,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(
                        alpha = LocalSurfaceOpacity.current,
                    ),
                ) {
                    TopLevelDestination.entries.forEach { destination ->
                        val selected = currentTab == destination
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                if (!selected) goToTab(destination.ordinal)
                            },
                            icon = {
                                Icon(
                                    imageVector = if (selected) {
                                        destination.selectedIcon
                                    } else {
                                        destination.unselectedIcon
                                    },
                                    contentDescription = null,
                                )
                            },
                            label = { Text(stringResource(destination.labelRes)) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = MAIN_ROUTE,
            modifier = Modifier.padding(innerPadding),
            // 一级 Tab 在主界面的 HorizontalPager 中切换；二级页进出走 M3 共享轴 X。
            enterTransition = {
                val layered = initialState.isSecondaryPage() || targetState.isSecondaryPage()
                when {
                    layered -> slideInHorizontally(
                        animationSpec = tween(PUSH_ENTER_MS, easing = FastOutSlowInEasing),
                    ) { fullWidth -> fullWidth / SHARED_AXIS_DIVISOR } +
                        fadeIn(tween(PUSH_ENTER_MS, easing = FastOutSlowInEasing))

                    else -> EnterTransition.None
                }
            },
            exitTransition = {
                val layered = initialState.isSecondaryPage() || targetState.isSecondaryPage()
                when {
                    // 底层页同向跟出：左移 1/5 并淡出，模糊与压暗交给 CoveredPageLayer
                    layered -> slideOutHorizontally(
                        animationSpec = tween(PUSH_EXIT_MS, easing = FastOutSlowInEasing),
                    ) { fullWidth -> -fullWidth / SHARED_AXIS_DIVISOR } +
                        fadeOut(tween(PUSH_EXIT_MS, easing = FastOutSlowInEasing))

                    else -> ExitTransition.None
                }
            },
            popEnterTransition = {
                val layered = initialState.isSecondaryPage() || targetState.isSecondaryPage()
                when {
                    // 底层页从左侧 1/5 处回位，蒙版与模糊同步退去
                    layered -> slideInHorizontally(
                        animationSpec = tween(PUSH_ENTER_MS, easing = FastOutSlowInEasing),
                    ) { fullWidth -> -fullWidth / SHARED_AXIS_DIVISOR } +
                        fadeIn(tween(PUSH_ENTER_MS, easing = FastOutSlowInEasing))

                    else -> EnterTransition.None
                }
            },
            popExitTransition = {
                val layered = initialState.isSecondaryPage() || targetState.isSecondaryPage()
                when {
                    // 二级页右移 1/5 并淡出：与 popEnter 同一条曲线，前后景不会互相拖影
                    layered -> slideOutHorizontally(
                        animationSpec = tween(PUSH_EXIT_MS, easing = FastOutSlowInEasing),
                    ) { fullWidth -> fullWidth / SHARED_AXIS_DIVISOR } +
                        fadeOut(tween(PUSH_EXIT_MS, easing = FastOutSlowInEasing))

                    else -> ExitTransition.None
                }
            },
            // 预测性返回（边缘侧滑）必须单独给，否则落回 DefaultNavTransitions 的中心缩放。
            // 曲线换成带起步死区的 [PredictiveBackEasing]：手势必须先越过 8% 才带动画面。
            // 位移与淡出参数跟 popExitTransition 保持一致，手势松手后不会有第二套观感。
            predictivePopExitTransition = { _ ->
                val layered = initialState.isSecondaryPage() || targetState.isSecondaryPage()
                when {
                    layered -> slideOutHorizontally(
                        animationSpec = tween(PUSH_EXIT_MS, easing = PredictiveBackEasing),
                    ) { fullWidth -> fullWidth / SHARED_AXIS_DIVISOR } +
                        fadeOut(tween(PUSH_EXIT_MS, easing = PredictiveBackEasing))

                    else -> ExitTransition.None
                }
            },
            predictivePopEnterTransition = { _ ->
                val layered = initialState.isSecondaryPage() || targetState.isSecondaryPage()
                when {
                    // 与 popEnterTransition 同一条 1/5 回位，另外补一层轻微淡入；
                    // 两层必须共用同一条曲线，否则前后景会互相拖影
                    layered -> slideInHorizontally(
                        animationSpec = tween(PUSH_ENTER_MS, easing = PredictiveBackEasing),
                    ) { fullWidth -> -fullWidth / SHARED_AXIS_DIVISOR } +
                        fadeIn(
                            tween(PUSH_ENTER_MS, easing = PredictiveBackEasing),
                            initialAlpha = PREDICTIVE_POP_ALPHA,
                        )

                    else -> EnterTransition.None
                }
            },
        ) {
            composable(route = MAIN_ROUTE) {
                // 二级页推入时整组一级 Tab 沉到后面：模糊 + 压暗，全程跟手。
                CoveredPageLayer(
                    covered = currentRoute != MAIN_ROUTE,
                    transition = transition,
                ) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                        userScrollEnabled = currentRoute == MAIN_ROUTE,
                    ) { page ->
                        when (TopLevelDestination.entries[page]) {
                            TopLevelDestination.Draft -> {
                                val index = engineState.index
                                when {
                                    engineState.hasError -> EngineErrorScreen(onRetry = onRetryEngine)

                                    index == null -> EngineLoadingScreen()

                                    else -> MapPickerScreen(
                                        index = index,
                                        currentMap = draftSession.state.mapName,
                                        languageTag = currentLanguageTag(settings.language),
                                        onSelect = { map ->
                                            if (draftSession.state.mapName != map.name) {
                                                draftSession.startNewDraft(map.name, map.mode)
                                            }
                                            navController.navigate(AppRoutes.DRAFT_BOARD) {
                                                popUpTo(MAIN_ROUTE) { inclusive = false }
                                                launchSingleTop = true
                                            }
                                        },
                                        // 已建局才给返回按钮：首屏选图没有「上一页」
                                        onBack = if (draftSession.state.mapName.isNotBlank()) {
                                            {
                                                navController.navigate(AppRoutes.DRAFT_BOARD) {
                                                    popUpTo(MAIN_ROUTE) { inclusive = false }
                                                    launchSingleTop = true
                                                }
                                            }
                                        } else {
                                            null
                                        },
                                    )
                                }
                            }

                            TopLevelDestination.History -> HistoryScreen(
                                records = records,
                                index = engineState.index,
                                displayMode = settings.historyDisplayMode,
                                languageTag = currentLanguageTag(settings.language),
                                revealIntervalMs = (settings.revealInterval * 1000).toInt(),
                                sfxMuted = settings.reviewSfxMuted,
                                onToggleSfxMuted = { onReviewSfxMutedChange(!settings.reviewSfxMuted) },
                                onPlaySfx = onPlayReviewSfx,
                                onSaveRecord = onSaveMatch,
                                onDelete = onDeleteMatch,
                                onClearAll = onClearHistory,
                            )

                            TopLevelDestination.Settings -> SettingsScreen(
                                language = settings.language,
                                blockedCount = settings.blockedBrawlerIds.size,
                                customAliasCount = customAliases.values.sumOf { it.size },
                                diagnosticsVisible = diagnosticsVisible,
                                onDiagnosticsVisibleChange = { diagnosticsVisible = it },
                                onLanguageChange = onLanguageChange,
                                onOpenThemeSettings = { navController.navigate(AppRoutes.THEME_SETTINGS) },
                                onOpenReviewSettings = { navController.navigate(AppRoutes.REVIEW_SETTINGS) },
                                onOpenDataSettings = { navController.navigate(AppRoutes.DATA_SETTINGS) },
                                onOpenBlockedSettings = { navController.navigate(AppRoutes.BLOCKED_SETTINGS) },
                                onOpenCustomAliasSettings = {
                                    navController.navigate(AppRoutes.CUSTOM_ALIAS_SETTINGS)
                                },
                            )

                            TopLevelDestination.About -> AboutScreen(
                                currentVersion = currentVersion,
                                checkingUpdate = checkingUpdate,
                                buildBackupJson = {
                                    BackupStore.build(
                                        records = records,
                                        prefs = BackupStore.fromSettings(
                                            settings,
                                            encodeAliases(customAliases),
                                        ),
                                        appVersion = currentVersion,
                                        assets = buildBackupAssets(),
                                    )
                                },
                                onImportBackupText = ::handleImportBackup,
                                onBackupMessage = showMessage,
                                onCheckUpdate = onCheckUpdate,
                                onOpenCitations = { navController.navigate(AppRoutes.CITATIONS) },
                            )
                        }
                    }
                }
            }

            composable(route = AppRoutes.DRAFT_BOARD) {
                val index = engineState.index
                when {
                    engineState.hasError -> EngineErrorScreen(onRetry = onRetryEngine)

                    index == null -> EngineLoadingScreen()

                    else -> DraftScreen(
                        index = index,
                        session = draftSession,
                        settings = settings,
                        fullscreenLandscape = fullscreenLandscape,
                        isLandscapeWindow = isLandscapeWindow,
                        records = records,
                        customAliases = customAliases,
                        dataDate = dataDate,
                        onBack = { navController.popBackStack() },
                        onOpenMapPicker = {
                            navController.popBackStack(MAIN_ROUTE, inclusive = false)
                        },
                        onPlayReviewSfx = onPlayReviewSfx,
                        onSaveMatch = onSaveMatch,
                        onShowMessage = showMessage,
                        diagnosticsVisible = diagnosticsVisible,
                        onDismissDiagnostics = { diagnosticsVisible = false },
                    )
                }
            }

            composable(route = AppRoutes.THEME_SETTINGS) {
                ThemeSettingsScreen(
                    themeMode = settings.themeMode,
                    paletteId = settings.paletteId,
                    hasWallpaper = settings.wallpaperPath != null,
                    wallpaper = wallpaper,
                    wallpaperLoading = wallpaperLoading,
                    wallpaperTint = settings.wallpaperTint,
                    surfaceOpacity = settings.surfaceOpacity,
                    paletteStyle = settings.paletteStyle,
                    colorSpec = settings.colorSpec,
                    onThemeModeChange = onThemeModeChange,
                    onPaletteChange = onPaletteChange,
                    onWallpaperSelected = onWallpaperSelected,
                    onWallpaperTintChange = onWallpaperTintChange,
                    onDeleteWallpaper = onDeleteWallpaper,
                    onSurfaceOpacityChange = onSurfaceOpacityChange,
                    onPaletteStyleChange = onPaletteStyleChange,
                    onColorSpecChange = onColorSpecChange,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(route = AppRoutes.REVIEW_SETTINGS) {
                ReviewSettingsScreen(
                    historyDisplayMode = settings.historyDisplayMode,
                    revealInterval = settings.revealInterval,
                    reviewSfxByTier = settings.reviewSfxByTier,
                    reviewSfxVolume = settings.reviewSfxVolume,
                    reviewSfxCustomUris = settings.reviewSfxCustomUris,
                    onHistoryDisplayModeChange = onHistoryDisplayModeChange,
                    onRevealIntervalChange = onRevealIntervalChange,
                    onReviewSfxForTierChange = onReviewSfxForTierChange,
                    onReviewSfxVolumeChange = onReviewSfxVolumeChange,
                    onImportReviewSfx = onImportReviewSfx,
                    onDeleteReviewSfx = onDeleteReviewSfx,
                    onPreviewReviewSfx = onPreviewReviewSfx,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(route = AppRoutes.DATA_SETTINGS) {
                DataSettingsScreen(
                    index = engineState.index,
                    dataDate = dataDate,
                    dataSourceLabel = dataSourceLabel,
                    isPullingData = isPullingData,
                    onPullData = onPullData,
                    buildBackupJson = {
                        BackupStore.build(
                            records = records,
                            prefs = BackupStore.fromSettings(
                                settings,
                                encodeAliases(customAliases),
                            ),
                            appVersion = currentVersion,
                            assets = buildBackupAssets(),
                        )
                    },
                    onImportBackupText = ::handleImportBackup,
                    onBackupMessage = showMessage,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(route = AppRoutes.BLOCKED_SETTINGS) {
                BlockedBrawlersScreen(
                    index = engineState.index,
                    blockedIds = settings.blockedBrawlerIds,
                    customAliases = customAliases,
                    languageTag = currentLanguageTag(settings.language),
                    onBlockedIdsChange = onBlockedBrawlerIdsChange,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(route = AppRoutes.CUSTOM_ALIAS_SETTINGS) {
                CustomAliasScreen(
                    index = engineState.index,
                    aliases = customAliases,
                    onAddAlias = onAddCustomAlias,
                    onRemoveAlias = onRemoveCustomAlias,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(route = AppRoutes.CITATIONS) {
                CitationsScreen(
                    onBack = { navController.popBackStack() },
                )
            }
        }
        }
    }

    updateInfo?.let { info ->
        UpdateDialog(
            info = info,
            currentVersion = currentVersion,
            onDownload = onOpenUrl,
            onDismiss = onDismissUpdate,
            onIgnore = onIgnoreUpdate,
        )
    }

    pendingBackup?.let { file ->
        ImportBackupDialog(
            file = file,
            onMerge = {
                pendingBackup = null
                onApplyBackup(file, false)
            },
            onOverwrite = {
                pendingBackup = null
                onApplyBackup(file, true)
            },
            onDismiss = { pendingBackup = null },
        )
    }

    if (showRevokedDialog) {
        AlertDialog(
            onDismissRequest = { showRevokedDialog = false },
            title = { Text(stringResource(R.string.capture_revoked_title)) },
            text = { Text(stringResource(R.string.capture_revoked_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRevokedDialog = false
                        ScreenCapture.openAccessibilitySettings(context)
                    },
                ) {
                    Text(stringResource(R.string.capture_revoked_reauth))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRevokedDialog = false }) {
                    Text(stringResource(R.string.capture_revoked_later))
                }
            },
        )
    }
}

/**
 * 导入确认：合并与覆盖的语义完全不同，必须让用户显式选一次。
 *
 * M3 的 `AlertDialog` 只有主次两个按钮，所以「覆盖」放在正文里做成危险色文字按钮，
 * 主按钮留给更安全的「合并」。
 */
@Composable
private fun ImportBackupDialog(
    file: BackupStore.File,
    onMerge: () -> Unit,
    onOverwrite: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backup_import_title)) },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.backup_import_summary, file.records.size),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.backup_import_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
                TextButton(
                    onClick = onOverwrite,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text(stringResource(R.string.backup_import_overwrite))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onMerge) {
                Text(stringResource(R.string.backup_import_merge))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

/** 从任意 Context 里找宿主 Activity（双击退出需要 `finish()`）。 */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
