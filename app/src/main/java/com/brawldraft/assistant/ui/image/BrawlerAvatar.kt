package com.brawldraft.assistant.ui.image

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 英雄头像的内存缓存。
 *
 * 108 张头像单张只有 8~12 KB，全部解码后约 4 MB，用 `LruCache` 按字节数封顶
 * （取堆上限的 1/8），滚动时命中缓存即同步返回，不会再触发磁盘读取。
 */
object BrawlerAvatarCache {

    private val maxBytes: Int = (Runtime.getRuntime().maxMemory() / 8).toInt()

    private val cache = object : LruCache<String, ImageBitmap>(maxBytes) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }

    /** 同步取缓存，未命中返回 null（供 Compose 首帧避免闪烁）。 */
    fun peek(path: String): ImageBitmap? = cache.get(path)

    /** 异步解码并写入缓存。 */
    suspend fun load(assets: AssetManager, path: String): ImageBitmap? {
        cache.get(path)?.let { return it }
        val decoded = withContext(Dispatchers.IO) { decode(assets, path) }
        if (decoded != null) cache.put(path, decoded)
        return decoded
    }

    private fun decode(assets: AssetManager, path: String): ImageBitmap? = runCatching {
        assets.open(path).use { stream ->
            BitmapFactory.decodeStream(stream)?.asImageBitmap()
        }
    }.getOrNull()
}

/**
 * 英雄头像：命中缓存直接显示，未命中先占位再异步加载。
 *
 * 素材是 **170×170 的正方形脸部特写**（`assets/brawlers` 目录下的 PNG），人物几乎顶到
 * 画布四边，任何裁切都会直接切掉头发或下巴。所以默认用 [ContentScale.Fit] 等比
 * 缩放、居中不裁——配合调用方给的正方形槽位，图片正好铺满，一格像素都不丢。
 *
 * [shape] 默认圆形；BP 面板的槽位与英雄格用圆角矩形（与旧版一致，
 * 方块头像在密集网格里更容易对齐）。
 */
@Composable
fun BrawlerAvatar(
    avatarAsset: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    contentScale: ContentScale = ContentScale.Fit,
    alignment: Alignment = Alignment.Center,
    colorFilter: ColorFilter? = null,
) {
    val context = LocalContext.current
    var image by remember(avatarAsset) {
        mutableStateOf(avatarAsset?.let { BrawlerAvatarCache.peek(it) })
    }

    LaunchedEffect(avatarAsset) {
        if (avatarAsset != null && image == null) {
            image = BrawlerAvatarCache.load(context.assets, avatarAsset)
        }
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        val bitmap = image
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale,
                alignment = alignment,
                colorFilter = colorFilter,
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxSize(0.55f),
            )
        }
    }
}
