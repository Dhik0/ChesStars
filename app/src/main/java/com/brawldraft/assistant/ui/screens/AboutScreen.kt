package com.brawldraft.assistant.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.brawldraft.assistant.R
import kotlin.math.PI
import kotlin.math.sin

private const val DEVELOPER_URL = "https://github.com/Dhik0"
private const val REPOSITORY_URL = "https://github.com/Dhik0/ChesStars"
private const val CHANGELOG_URL = "https://github.com/Dhik0/ChesStars/releases"
private const val DISCORD_URL = "https://discord.gg/RXM7E5e4U"
private const val QQ_GROUP_URL = "https://qm.qq.com/q/yJm7ocJ5fO"
private const val FAN_CONTENT_POLICY_URL = "https://www.supercell.com/fan-content-policy"

/* ---------------- 尺寸与节奏 ---------------- */

/** Hero 占视口高度的比例：跟着屏幕高度走，标准屏与超高屏的首屏留白一致。 */
private const val HeroHeightFraction = 0.74f

/**
 * 流光比 Hero 多铺出去的高度。
 *
 * 「开发者」分组从 Hero 下沿起算约 144dp（22dp 分组间距 + 22dp 标题 + 10dp 间隙 +
 * 90dp 卡片），这里再多留 24dp，渐隐正好落在卡片下沿之后，不会在卡片中间收口。
 */
private val AuroraOverflow = 168.dp

/** 流光开始收进底色的位置（相对 Hero 自身高度），余下的部分在延伸段里渐隐。 */
private const val AuroraFadeStart = 0.86f

/** 单色标记边长：去掉外层方框后，Logo 自己撑起首屏的视觉重心。 */
private val HeroLogoSize = 92.dp

/** 分组卡片圆角。 */
private val AboutGroupShape = RoundedCornerShape(22.dp)

/** 分组标题与卡片之间 / 分组与分组之间的间距。 */
private val AboutTitleGap = 10.dp
private val AboutGroupSpacing = 22.dp

/** 卡片左右内边距，所有行共用。 */
private val RowHorizontalPadding = 18.dp

/** 常规行 / 开发者行的上下内边距。 */
private val RowVerticalPadding = 16.dp
private val DeveloperRowVerticalPadding = 18.dp

/** 行内左图标、右行尾与图文间距。 */
private val RowIconSize = 24.dp
private val RowTrailingSize = 22.dp
private val RowContentGap = 16.dp

/** 开发者头像徽章直径。 */
private val AboutAvatarSize = 54.dp

/** 禁用态文字透明度，与 M3 的 disabled 一档。 */
private const val DisabledTextAlpha = 0.38f

/** 单色标记的栅格边长：256 足够 4x 下采样，逐像素扫描也只有 6.5 万次。 */
private const val LogoRasterSize = 256

/** 亮度阈值：低于它的像素算「深色骷髅」，留空成负形。 */
private const val LogoLumaThreshold = 128

/** 三个光斑各自错开的循环周期，5.5 / 7 / 8.5 秒，进页面就能看完一次完整游走。 */
private const val AuroraPrimaryPeriodMs = 5_500
private const val AuroraTertiaryPeriodMs = 7_000
private const val AuroraSecondaryPeriodMs = 8_500

/** 邻近色相偏移：暖侧 +32°，冷侧 -28°，三个光斑同族但色相拉开。 */
private const val WarmHueOffset = 32f
private const val CoolHueOffset = -28f

/** 2π 的 Float 形式，供正弦漂移用。 */
private val TwoPi: Float = (PI * 2).toFloat()

/**
 * 当前配色是否为深色。
 *
 * 直接比较背景与前景的亮度，而不是读系统深色开关 —— 主题可被用户强制成亮色 / 暗色 /
 * 纯黑，与系统状态无关，只有配色方案本身才反映真实结果。
 */
private val ColorScheme.isDarkScheme: Boolean
    get() = background.luminance() < onBackground.luminance()

/**
 * 「关于」页。
 *
 * 版面是「按视口比例撑开的 Hero + 分组卡片」：Hero 高度取视口的 [HeroHeightFraction]，
 * 流光的尾巴再往下多铺 [AuroraOverflow]，一直铺到「开发者」卡片身后才收进底色，
 * 首屏底部因此刚好只露出「开发者」分组，「讨论」及后续分组留在下方滚动区。
 */
@Composable
fun AboutScreen(
    currentVersion: String,
    checkingUpdate: Boolean,
    buildBackupJson: () -> String,
    onImportBackupText: (String) -> Unit,
    onBackupMessage: (String) -> Unit,
    onCheckUpdate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val openFailedMessage = stringResource(R.string.about_open_failed)
    val backupActions = rememberBackupActions(
        buildBackupJson = buildBackupJson,
        onImportBackupText = onImportBackupText,
        onBackupMessage = onBackupMessage,
    )
    var showCitations by remember { mutableStateOf(false) }
    // 头像徽章取开发者名首字母，避免把字母硬编码进代码。
    val developerInitial = stringResource(R.string.about_developer_name).take(1).uppercase()

    PageSurface(modifier = modifier) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            item(key = "hero") {
                HeroSection(
                    currentVersion = currentVersion,
                    modifier = Modifier.fillParentMaxHeight(HeroHeightFraction),
                )
            }

            item(key = "developer") {
                AboutGroup(title = stringResource(R.string.about_group_developer)) {
                    developer(
                        initial = developerInitial,
                        title = stringResource(R.string.about_developer_name),
                        subtitle = stringResource(R.string.about_developer_handle),
                        onClick = { context.openUrl(DEVELOPER_URL, openFailedMessage) },
                    )
                }
            }

            item(key = "discussion") {
                AboutGroup(title = stringResource(R.string.about_group_discussion)) {
                    external(
                        icon = Icons.Outlined.Forum,
                        title = stringResource(R.string.about_discord),
                        onClick = { context.openUrl(DISCORD_URL, openFailedMessage) },
                    )
                    external(
                        icon = Icons.Outlined.Groups,
                        title = stringResource(R.string.about_qq_group),
                        onClick = { context.openUrl(QQ_GROUP_URL, openFailedMessage) },
                    )
                }
            }

            item(key = "app_data") {
                AboutGroup(title = stringResource(R.string.about_group_app_data)) {
                    action(
                        icon = Icons.Outlined.UploadFile,
                        title = stringResource(R.string.settings_backup_export),
                        onClick = backupActions.export,
                    )
                    action(
                        icon = Icons.Outlined.Download,
                        title = stringResource(R.string.settings_backup_import),
                        onClick = backupActions.import,
                    )
                    action(
                        icon = Icons.Outlined.SystemUpdate,
                        title = stringResource(R.string.settings_check_update),
                        inProgress = checkingUpdate,
                        onClick = onCheckUpdate,
                    )
                }
            }

            item(key = "project") {
                AboutGroup(title = stringResource(R.string.about_group_project)) {
                    external(
                        icon = Icons.Outlined.Code,
                        title = stringResource(R.string.about_repository),
                        onClick = { context.openUrl(REPOSITORY_URL, openFailedMessage) },
                    )
                    external(
                        icon = Icons.Outlined.NewReleases,
                        title = stringResource(R.string.about_changelog),
                        onClick = { context.openUrl(CHANGELOG_URL, openFailedMessage) },
                    )
                    action(
                        icon = Icons.Outlined.FormatQuote,
                        title = stringResource(R.string.about_citations),
                        onClick = { showCitations = true },
                    )
                }
            }
        }
    }

    if (showCitations) {
        CitationsDialog(onDismiss = { showCitations = false })
    }
}

/* ---------------- Hero ---------------- */

/**
 * 首屏 Hero：实色流光打底，纯白标记居中，下方是应用名与版本号。
 *
 * 高度由调用方用 `fillParentMaxHeight` 按视口比例给出；流光层用 `requiredHeight`
 * 比 Hero 多铺 [AuroraOverflow]，越过 Hero 的下边界盖到「开发者」分组身后 ——
 * 分组标题与卡片间隙透出的是同一层渐变，不会出现一条横向的色块断层。
 *
 * 内容在 Hero 内垂直居中（状态栏算在 Hero 高度里，靠 `statusBarsPadding` 避让），
 * 首屏的视觉重心因此落在 Logo 与流光上，而不是顶部的一条色带。
 */
@Composable
private fun HeroSection(
    currentVersion: String,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val heroHeight = maxHeight
        val backdropHeight = heroHeight + AuroraOverflow
        // 收口起点按 Hero 自身高度算，再折算成整块流光的高度比例：
        // 渐变要越过 Hero 下边界、盖完「开发者」卡片才彻底化进底色。
        val fadeStart = if (backdropHeight.value > 0f) {
            (heroHeight * AuroraFadeStart) / backdropHeight
        } else {
            AuroraFadeStart
        }

        AuroraBackdrop(
            fadeStart = fadeStart,
            modifier = Modifier
                .fillMaxWidth()
                .requiredHeight(backdropHeight),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(heroHeight)
                .statusBarsPadding()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            HeroLogo()

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                fontSize = 32.sp,
                lineHeight = 40.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = stringResource(R.string.about_version, currentVersion),
                style = MaterialTheme.typography.bodyMedium,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                color = Color.White.copy(alpha = 0.85f),
            )
        }
    }
}

/** 纯白标记，不带任何底板：干净地浮在流光上。 */
@Composable
private fun HeroLogo() {
    val glyph = rememberMonochromeLogo()

    if (glyph == null) {
        // 资源异常时留出同样的空位，标题不会往上跳。
        Spacer(modifier = Modifier.size(HeroLogoSize))
        return
    }

    Image(
        bitmap = glyph,
        contentDescription = null,
        modifier = Modifier.size(HeroLogoSize),
        colorFilter = ColorFilter.tint(Color.White),
    )
}

/**
 * 把启动图标前景转成单色标记（白色，由调用方决定最终染色）。
 *
 * 前景图本身是「白色星芒 + 白色八边形 + 黑色骷髅」的组合，直接上屏会带一块深色骷髅；
 * 这里逐像素取亮度：浅色像素染成白色，深色像素留空，骷髅于是变成镂空负形 ——
 * 既满足单色要求，又没把标志性的骷髅轮廓抹平。
 */
@Composable
private fun rememberMonochromeLogo(): ImageBitmap? {
    val context = LocalContext.current
    return remember(context) {
        runCatching<ImageBitmap?> {
            val drawable = ContextCompat.getDrawable(context, R.mipmap.ic_launcher_foreground)
                ?: return@runCatching null

            val size = LogoRasterSize
            val raw = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(AndroidCanvas(raw))

            val pixels = IntArray(size * size)
            raw.getPixels(pixels, 0, size, 0, 0, size, size)
            for (index in pixels.indices) {
                val pixel = pixels[index]
                val alpha = (pixel ushr 24) and 0xFF
                val luma = (
                    ((pixel ushr 16) and 0xFF) * 77 +
                        ((pixel ushr 8) and 0xFF) * 151 +
                        (pixel and 0xFF) * 28
                    ) shr 8
                pixels[index] = if (luma < LogoLumaThreshold) 0 else (alpha shl 24) or 0xFFFFFF
            }

            val mono = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            mono.setPixels(pixels, 0, size, 0, 0, size, size)
            mono.asImageBitmap()
        }.getOrNull()
    }
}

/* ---------------- 流光 ---------------- */

/**
 * 动态弥散流光（Aurora Mesh Gradient），全部由当前主题色的色相派生。
 *
 * 三层叠出来：三个邻近色相的实色竖向渐变打底 → 3 个 `radialGradient` 光斑在
 * [Canvas] 上做大幅度的圆周漂移 → 从 [fadeStart] 起用 `verticalGradient` 融进页面底色。
 *
 * 关键在于「实色」：光斑不是把低透明度的主题色刷在白底上（那只会得到一片发白的
 * 灰雾），而是用 HSV 直接生成高饱和、中等明度的实色。浅色下底色明度 0.52–0.54、
 * 光斑 0.72–0.73，0.18–0.22 的明度差把光斑从底色里推出来；深色下 0.24–0.25 对
 * 0.41–0.43。主题色一变，色相跟着变，整块 Hero 实时换色。
 */
@Composable
private fun AuroraBackdrop(
    fadeStart: Float,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.isDarkScheme
    val palette = remember(scheme.primary, dark) { AuroraPalette.of(scheme.primary, dark) }
    val background = scheme.background
    val fadeFrom = fadeStart.coerceIn(0.35f, 0.9f)

    // 深色下压低光斑强度，纯黑背景上不至于过曝。
    val blobAlpha = if (dark) 0.78f else 0.92f

    val transition = rememberInfiniteTransition(label = "aurora")
    val primaryPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(AuroraPrimaryPeriodMs, easing = LinearEasing),
        ),
        label = "primary",
    )
    val tertiaryPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(AuroraTertiaryPeriodMs, easing = LinearEasing),
        ),
        label = "tertiary",
    )
    val secondaryPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(AuroraSecondaryPeriodMs, easing = LinearEasing),
        ),
        label = "secondary",
    )

    // 光斑的半径按画布宽度算，边缘会溢出流光层；这里必须显式裁剪，
    // 否则溢出的那一圈会画到下方分组卡片的背景上，看起来像一层脏渐变。
    Box(modifier = modifier.clipToBounds()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            drawRect(
                brush = Brush.verticalGradient(
                    0.00f to palette.baseWarm,
                    0.42f to palette.baseCore,
                    1.00f to palette.baseCool,
                ),
            )

            // 光斑 1：左上主色，负责顶部那一抹亮。圆周漂移取画布宽高的 35%–45%，
            // 幅度再小就只剩「呼吸」，看不出流动。
            drawAuroraBlob(
                center = Offset(
                    x = w * (0.24f + 0.40f * drift(primaryPhase, 0f)),
                    y = h * (0.18f + 0.38f * drift(primaryPhase, 0.33f)),
                ),
                radius = w * (0.86f + 0.07f * drift(primaryPhase, 0.66f)),
                color = palette.glowCore,
                alpha = blobAlpha,
            )

            // 光斑 2：右侧暖调，在打底渐变上推开一层邻近色。
            drawAuroraBlob(
                center = Offset(
                    x = w * (0.78f + 0.42f * drift(tertiaryPhase, 0.10f)),
                    y = h * (0.34f + 0.40f * drift(tertiaryPhase, 0.55f)),
                ),
                radius = w * (0.80f + 0.07f * drift(tertiaryPhase, 0.80f)),
                color = palette.glowWarm,
                alpha = blobAlpha * 0.88f,
            )

            // 光斑 3：左下冷调，把下半段压出层次。
            drawAuroraBlob(
                center = Offset(
                    x = w * (0.28f + 0.42f * drift(secondaryPhase, 0.40f)),
                    y = h * (0.64f + 0.36f * drift(secondaryPhase, 0.75f)),
                ),
                radius = w * (0.86f + 0.08f * drift(secondaryPhase, 0.20f)),
                color = palette.glowCool,
                alpha = blobAlpha * 0.84f,
            )
        }

        // 从 Hero 的下段一路收进页面底色：渐变在延伸段末尾才彻底消失，
        // 卡片与分组标题都压在这层收口上，不存在生硬的横向分界。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.00f to Color.Transparent,
                        fadeFrom to Color.Transparent,
                        fadeFrom + (1f - fadeFrom) * 0.45f to background.copy(alpha = 0.30f),
                        fadeFrom + (1f - fadeFrom) * 0.80f to background.copy(alpha = 0.78f),
                        1.00f to background,
                    ),
                ),
        )
    }
}

/**
 * 流光配色：以主题色色相为基准，向两侧各取一个邻近色相（+32° / -28°）。
 *
 * 全部走 HSV 实色生成，不做「低透明度主题色叠白底」那套 —— 那样在浅色主题下
 * 只会得到一片发白的灰雾。浅色底色压在 0.52–0.54、光斑抬到 0.72–0.73，
 * 0.18–0.22 的明度差让光斑从底色里浮出来；深色底色 0.24–0.25、光斑 0.41–0.43。
 */
private class AuroraPalette(
    val baseCore: Color,
    val baseWarm: Color,
    val baseCool: Color,
    val glowCore: Color,
    val glowWarm: Color,
    val glowCool: Color,
) {
    companion object {
        fun of(primary: Color, dark: Boolean): AuroraPalette {
            val hue = primary.hueDegrees()
            return if (dark) {
                AuroraPalette(
                    baseCore = auroraSolid(hue, 0.66f, 0.24f),
                    baseWarm = auroraSolid(hue + WarmHueOffset, 0.60f, 0.25f),
                    baseCool = auroraSolid(hue + CoolHueOffset, 0.68f, 0.24f),
                    glowCore = auroraSolid(hue, 0.52f, 0.42f),
                    glowWarm = auroraSolid(hue + WarmHueOffset, 0.46f, 0.43f),
                    glowCool = auroraSolid(hue + CoolHueOffset, 0.54f, 0.41f),
                )
            } else {
                AuroraPalette(
                    baseCore = auroraSolid(hue, 0.70f, 0.52f),
                    baseWarm = auroraSolid(hue + WarmHueOffset, 0.64f, 0.54f),
                    baseCool = auroraSolid(hue + CoolHueOffset, 0.72f, 0.52f),
                    glowCore = auroraSolid(hue, 0.56f, 0.72f),
                    glowWarm = auroraSolid(hue + WarmHueOffset, 0.50f, 0.73f),
                    glowCool = auroraSolid(hue + CoolHueOffset, 0.58f, 0.73f),
                )
            }
        }
    }
}

/** 取主题色的色相（0..360）。 */
private fun Color.hueDegrees(): Float {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(toArgb(), hsv)
    return hsv[0]
}

/** 用 HSV 生成一颗实色光斑的颜色；色相先归一化，避免负角度被截断。 */
private fun auroraSolid(hue: Float, saturation: Float, value: Float): Color {
    val wrapped = ((hue % 360f) + 360f) % 360f
    return Color(
        android.graphics.Color.HSVToColor(
            floatArrayOf(
                wrapped,
                saturation.coerceIn(0f, 1f),
                value.coerceIn(0f, 1f),
            ),
        ),
    )
}

/**
 * 单颗光斑：中心实、边缘散尽的径向渐变。
 *
 * 用多档 alpha 而不是三色线性插值，衰减曲线更接近真实的弥散光，不会出现一圈亮环。
 */
private fun DrawScope.drawAuroraBlob(
    center: Offset,
    radius: Float,
    color: Color,
    alpha: Float,
) {
    drawCircle(
        brush = Brush.radialGradient(
            0.00f to color.copy(alpha = alpha),
            0.38f to color.copy(alpha = alpha * 0.60f),
            0.68f to color.copy(alpha = alpha * 0.24f),
            0.86f to color.copy(alpha = alpha * 0.06f),
            1.00f to color.copy(alpha = 0f),
            center = center,
            radius = radius,
        ),
        radius = radius,
        center = center,
    )
}

/**
 * 把 0..1 的循环进度映射成 -1..1 的正弦波。
 *
 * 正弦在周期首尾取值相同，所以 [infiniteRepeatable] 重启时不会有位置跳变。
 */
private fun drift(progress: Float, phase: Float): Float = sin((progress + phase) * TwoPi)

/* ---------------- 分组 ---------------- */

/** 行尾样式：外链 `OpenInNew` / 页内箭头 / 进行中进度圈。 */
private enum class AboutTrailing {
    External,
    Chevron,
    Progress,
}

/**
 * 分组的行构建器。
 *
 * 每行登记成 lambda，再由 [AboutGroup] 统一渲染 —— 卡片里不再切分割线，
 * 行与行之间靠各自的内边距区分。
 */
private class AboutGroupScope {

    internal val rows = mutableListOf<@Composable () -> Unit>()

    /** 开发者行：首字母徽章 + 名字 + 账号，整张卡只有这一条，是页面的视觉主锚点。 */
    fun developer(
        initial: String,
        title: String,
        subtitle: String,
        onClick: () -> Unit,
    ) {
        rows += {
            DeveloperRow(
                initial = initial,
                title = title,
                subtitle = subtitle,
                onClick = onClick,
            )
        }
    }

    /** 外链行：右侧 `OpenInNew` 图标，点了跳浏览器。 */
    fun external(
        icon: ImageVector,
        title: String,
        onClick: () -> Unit,
    ) {
        rows += {
            AboutRow(
                icon = icon,
                title = title,
                trailing = AboutTrailing.External,
                enabled = true,
                onClick = onClick,
            )
        }
    }

    /** 页内动作行：右侧箭头；[inProgress] 为真时换成进度圈并禁用点击。 */
    fun action(
        icon: ImageVector,
        title: String,
        inProgress: Boolean = false,
        onClick: () -> Unit,
    ) {
        rows += {
            AboutRow(
                icon = icon,
                title = title,
                trailing = if (inProgress) AboutTrailing.Progress else AboutTrailing.Chevron,
                enabled = !inProgress,
                onClick = onClick,
            )
        }
    }
}

/**
 * 一个分组：小标题 + 一整张聚合圆角卡片。
 *
 * 卡片底色用 `surfaceContainer`，让它跟着动态取色带上主题色倾向；行本身各自可点，
 * 涟漪由卡片圆角裁切，按压时不会越出卡片轮廓。
 */
@Composable
private fun AboutGroup(
    title: String,
    content: @Composable AboutGroupScope.() -> Unit,
) {
    val scope = AboutGroupScope()
    scope.content()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = AboutGroupSpacing),
    ) {
        Text(
            text = title,
            fontSize = 16.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 4.dp, bottom = AboutTitleGap),
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = AboutGroupShape,
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column { scope.rows.forEach { row -> row() } }
        }
    }
}

/**
 * 开发者行：54dp 首字母徽章 + 名字 / 账号，右侧外链图标。
 *
 * 比常规行高出一档（18dp 内边距、18sp 名字），作为整页的视觉主锚点。
 */
@Composable
private fun DeveloperRow(
    initial: String,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(
                horizontal = RowHorizontalPadding,
                vertical = DeveloperRowVerticalPadding,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InitialAvatar(initial)

        Spacer(modifier = Modifier.width(RowContentGap))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 18.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Icon(
            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
            contentDescription = null,
            modifier = Modifier.size(RowTrailingSize),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 常规行：24dp 线性图标 + 标题，右侧行尾图标；整行铺满点击涟漪。 */
@Composable
private fun AboutRow(
    icon: ImageVector,
    title: String,
    trailing: AboutTrailing,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val contentColor = MaterialTheme.colorScheme.onSurface
        .copy(alpha = if (enabled) 1f else DisabledTextAlpha)
    val iconColor = MaterialTheme.colorScheme.onSurfaceVariant
        .copy(alpha = if (enabled) 1f else DisabledTextAlpha)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = RowHorizontalPadding, vertical = RowVerticalPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(RowIconSize),
            tint = iconColor,
        )

        Spacer(modifier = Modifier.width(RowContentGap))

        Text(
            text = title,
            modifier = Modifier.weight(1f),
            fontSize = 16.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
        )

        Spacer(modifier = Modifier.width(12.dp))

        when (trailing) {
            AboutTrailing.External -> Icon(
                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = null,
                modifier = Modifier.size(RowTrailingSize),
                tint = iconColor,
            )

            AboutTrailing.Chevron -> Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(RowTrailingSize),
                tint = iconColor,
            )

            AboutTrailing.Progress -> CircularProgressIndicator(
                modifier = Modifier.size(RowTrailingSize),
                color = iconColor,
                strokeWidth = 2.dp,
            )
        }
    }
}

/**
 * 首字母头像徽章：`primaryContainer` 圆形底 + 加粗首字母。
 *
 * 比默认人形图标更有辨识度，也不用引入额外的图片资源。
 */
@Composable
private fun InitialAvatar(initial: String) {
    Box(
        modifier = Modifier
            .size(AboutAvatarSize)
            .background(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial,
            fontSize = 20.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

/* ---------------- 引用弹窗 ---------------- */

/**
 * 「引用」弹窗：数据来源 / 粉丝内容政策 / 开源组件三段。
 *
 * 正文按屏高的一半封顶并允许滚动 —— 三套语言里中文最短、英文最长，固定高度
 * 要么在英文下溢出、要么在中文下留一大片空白。
 */
@Composable
private fun CitationsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val openFailedMessage = stringResource(R.string.about_open_failed)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.about_citations)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                CitationSection(
                    title = stringResource(R.string.about_citations_sources_title),
                    body = stringResource(R.string.about_citations_sources_body),
                )
                CitationSection(
                    title = stringResource(R.string.about_citations_policy_title),
                    body = stringResource(R.string.about_citations_policy_body),
                ) {
                    TextButton(
                        onClick = { context.openUrl(FAN_CONTENT_POLICY_URL, openFailedMessage) },
                        contentPadding = PaddingValues(horizontal = 0.dp),
                    ) {
                        Text(stringResource(R.string.about_citations_policy_link))
                    }
                }
                CitationSection(
                    title = stringResource(R.string.about_citations_oss_title),
                    body = stringResource(R.string.about_citations_oss_body),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}

/** 弹窗里的一段：小标题 + 正文 + 可选的动作（政策外链）。 */
@Composable
private fun CitationSection(
    title: String,
    body: String,
    action: (@Composable () -> Unit)? = null,
) {
    Column(modifier = Modifier.padding(bottom = 16.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        action?.invoke()
    }
}

/**
 * 安全跳转：没有可处理的 Activity 时用 Toast 兜底。
 */
private fun Context.openUrl(url: String, failedMessage: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, failedMessage, Toast.LENGTH_SHORT).show()
    }
}
