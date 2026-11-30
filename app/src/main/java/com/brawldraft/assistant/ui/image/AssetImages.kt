package com.brawldraft.assistant.ui.image

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.brawldraft.assistant.ui.theme.SemanticColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 地图缩略图与模式图标的资源缓存。
 *
 * 两类图都很小（缩略图约 35 KB、模式图标约 4 KB），但地图选择页一屏就要铺十几张，
 * 滚动时反复解码会掉帧，所以统一走一个按字节数封顶的 `LruCache`。
 */
object AssetImageCache {

    private val maxBytes: Int = (Runtime.getRuntime().maxMemory() / 10).toInt()

    private val cache = object : LruCache<String, ImageBitmap>(maxBytes) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }

    /** 同步取缓存，未命中返回 null（供首帧避免闪烁）。 */
    fun peek(path: String): ImageBitmap? = cache.get(path)

    /** 异步解码并写入缓存；资源不存在时返回 null，由调用方走兜底视觉。 */
    suspend fun load(assets: AssetManager, path: String): ImageBitmap? {
        cache.get(path)?.let { return it }
        val decoded = withContext(Dispatchers.IO) {
            runCatching {
                assets.open(path).use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
            }.getOrNull()
        }
        if (decoded != null) cache.put(path, decoded)
        return decoded
    }
}

/**
 * 地图名 → 资源文件名。
 *
 * 规则与旧工程 `utils/mapImage.ts` 的 `mapSlug()` 完全一致：
 * 小写 → 去掉撇号 → 其余非字母数字压成单个连字符 → 去首尾连字符。
 * （`Hard Rock Mine` → `hard-rock-mine`）
 */
fun mapSlug(mapName: String): String = mapName
    .lowercase()
    .replace(Regex("['\u2019`]"), "")
    .replace(Regex("[^a-z0-9]+"), "-")
    .trim('-')

private fun mapAssetPath(mapName: String): String = "maps/${mapSlug(mapName)}.png"

private fun modeAssetPath(mode: String): String = "modes/$mode.png"

/**
 * 地图缩略图。
 *
 * 图片缺失或解码失败时**不会出现裂图**：退化成按模式主题色渲染的占位块
 * （斜向渐变 + 6dp 网格纹理 + 地图图标），视觉上仍然是一张「地图」。
 */
@Composable
fun MapThumb(
    mapName: String,
    mode: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    iconSize: Dp = 22.dp,
) {
    val context = LocalContext.current
    val path = mapAssetPath(mapName)
    var image by remember(path) { mutableStateOf(AssetImageCache.peek(path)) }

    LaunchedEffect(path) {
        if (image == null) image = AssetImageCache.load(context.assets, path)
    }

    val bitmap = image
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            modifier = modifier,
            contentScale = contentScale,
        )
        return
    }

    val accent = SemanticColors.mode(mode)
    Box(
        modifier = modifier
            .background(
                Brush.linearGradient(
                    colors = listOf(accent.copy(alpha = 0.36f), Color(0xFF0B1220)),
                ),
            )
            .drawBehind {
                val step = 6.dp.toPx()
                val stroke = 1.dp.toPx()
                var x = 0f
                while (x <= size.width) {
                    drawLine(accent.copy(alpha = 0.2f), Offset(x, 0f), Offset(x, size.height), stroke)
                    x += step
                }
                var y = 0f
                while (y <= size.height) {
                    drawLine(accent.copy(alpha = 0.2f), Offset(0f, y), Offset(size.width, y), stroke)
                    y += step
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Map,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(iconSize),
        )
    }
}

/**
 * 官方模式图标（`assets/modes/{mode}.png`，随包离线）。
 * 加载失败时退回该模式主题色的圆点，不会出现裂图。
 */
@Composable
fun ModeIcon(
    mode: String,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val path = modeAssetPath(mode)
    var image by remember(path) { mutableStateOf(AssetImageCache.peek(path)) }

    LaunchedEffect(path) {
        if (image == null) image = AssetImageCache.load(context.assets, path)
    }

    val bitmap = image
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            modifier = modifier.size(size),
            contentScale = ContentScale.Fit,
        )
        return
    }

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size * 0.5f)
                .clip(CircleShape)
                .background(SemanticColors.mode(mode)),
        )
    }
}

/** 供 `LazyColumn` 的 key 使用，避免重复计算。 */
internal fun mapThumbKey(mapName: String): String = mapAssetPath(mapName)

/** 让全屏占位也能复用同一份兜底视觉。 */
@Composable
internal fun MapThumbFill(mapName: String, mode: String, modifier: Modifier = Modifier) {
    MapThumb(
        mapName = mapName,
        mode = mode,
        modifier = modifier.fillMaxSize(),
        contentScale = ContentScale.Fit,
    )
}
