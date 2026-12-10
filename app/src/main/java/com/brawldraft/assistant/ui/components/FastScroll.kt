package com.brawldraft.assistant.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.brawldraft.assistant.ui.window.LocalWindowHeightDp
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * 矮窗口下的滚动：越界回弹 + 按窗口高度加速。
 *
 * 两个手感问题一起解决：
 *
 * 1. **粘滞感**：Compose 的滚动到底就是硬停，只有系统那层很轻的边缘光效，小窗里
 *    一手划下去直接在尽头"撞墙"。这里把滚动容器吃不下、剩下的那部分位移
 *    （`available`）转成阻尼位移，最多拉出 72dp，松手用弹簧收回——社媒那种手感。
 * 2. **推不动**：小窗内容仍按固定 dp 排版，一屏装不下，按像素 1:1 滚显得太慢，
 *    所以再按窗口高度补一段同方向位移。
 *
 * 加速不能直接乘手势 delta（要猜 dispatchRawDelta 的正负号，猜错就反向），
 * 改成按「这一帧实际滚了多少」补，方向天然一致。惯性甩动本身不放大。
 */
@Composable
fun Modifier.fastVerticalScroll(): Modifier {
    val height = LocalWindowHeightDp.current
    val factor = when {
        height < 420.dp -> 1.55f
        height < 520.dp -> 1.4f
        height < 640.dp -> 1.2f
        else -> 1f
    }
    val state = rememberScrollState()
    val bounce = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val maxBounce = with(LocalDensity.current) { 72.dp.toPx() }

    val connection = remember(factor, state, maxBounce) {
        object : NestedScrollConnection {
            private var lastValue = 0f

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source != NestedScrollSource.UserInput) {
                    lastValue = state.value.toFloat()
                    return Offset.Zero
                }
                // 加速：补一段和本帧实际位移同方向的量
                val delta = state.value - lastValue
                lastValue = state.value.toFloat()
                if (factor > 1f && delta != 0f) {
                    state.dispatchRawDelta(delta * (factor - 1f))
                }

                // 越界：滚动容器吃不下的是 available，把它转成阻尼位移
                if (available.y != 0f) {
                    val current = bounce.value
                    // 越拉越沉：接近上限时增量趋近 0
                    val room = 1f - (abs(current) / maxBounce).coerceIn(0f, 1f)
                    val next = (current + available.y * 0.5f * room)
                        .coerceIn(-maxBounce, maxBounce)
                    scope.launch { bounce.snapTo(next) }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (bounce.value != 0f) {
                    bounce.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = 0.45f,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    )
                }
                return Velocity.Zero
            }
        }
    }

    // 手指抬起时兜底回弹：轻拖（速度接近 0）不一定会触发 onPostFling，
    // 只靠它会出现「拉出去停在那儿」的情况
    LaunchedEffect(state.isScrollInProgress) {
        if (!state.isScrollInProgress && bounce.value != 0f) {
            bounce.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = 0.45f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        }
    }

    return this
        // 先裁再位移：回弹时内容会越过容器边界，不裁会画到别的组件上
        .clipToBounds()
        .nestedScroll(connection)
        .graphicsLayer { translationY = bounce.value }
        .verticalScroll(state)
}
