package cn.mmusic.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll

/**
 * R-471：顶部过滤标签的「上划隐藏、下划显示」共享状态。
 *
 * 用法：
 * 1. 在列表/网格的 Modifier 上加 [nestedScrollConnection]；
 * 2. 用 [HideOnScrollFilterBar] 包住过滤标签（一个或多个 LazyRow/TabRow）。
 *
 * 只在真实滚动消耗发生时切换，避免小抖动；隐藏/显示用 AnimatedVisibility 收缩高度，
 * 不额外占用屏幕；各页面共享同一行为，不在业务页重复写手势逻辑。
 */
@Stable
class FilterBarScrollState {
    var visible by mutableStateOf(true)
        private set

    val nestedScrollConnection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource,
        ): Offset {
            // Compose 的 consumed.y：手指上划（内容向下滚动）为负，手指下划为为正。
            // 所以上划隐藏，下划显示。
            if (consumed.y < -4f) {
                visible = false
            } else if (consumed.y > 4f) {
                visible = true
            }
            return Offset.Zero
        }
    }

    fun show() {
        visible = true
    }
}

@Composable
fun rememberFilterBarScrollState(): FilterBarScrollState =
    remember { FilterBarScrollState() }

/** 过滤标签容器：状态为隐藏时不占高度。 */
@Composable
fun HideOnScrollFilterBar(
    state: FilterBarScrollState,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = state.visible,
        // R-501：目标高度与内容必须一起收起/展开；只做 slide/fade 会让背景区域多占一截，
        // 深色模式下表现为黑底慢半拍。使用 expand/shrink + fade，整块同一时间收起。
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
    ) {
        Column { content() }
    }
}

/** 供滚动容器直接使用：Modifier.nestedScroll(state.nestedScrollConnection)。 */
fun FilterBarScrollState.scrollModifier(): Modifier =
    Modifier.nestedScroll(nestedScrollConnection)
