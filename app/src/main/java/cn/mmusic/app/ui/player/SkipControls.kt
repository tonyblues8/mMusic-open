package cn.mmusic.app.ui.player

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.mmusic.app.data.SkipModule
import cn.mmusic.app.data.SkipSettings
import cn.mmusic.app.playback.PlayerCapabilities
import kotlin.math.roundToLong

/**
 * 片头/片尾设置按钮 + 弹窗（0.9.365 / R-418 共享组件）。
 * - 只在支持该能力的模块显示（影视/听书/Z家音频；音乐/MV 不调用 → 不显示），由 [PlayerCapabilities] 决定；
 * - 秒数按模块存（[SkipSettings]），0 = 不跳过；没有全局开关，秒数 > 0 即生效；
 * - 音乐播放器/ MV 页不接入（按模块能力表）。
 */
@Composable
fun SkipIntroButton(
    module: SkipModule,
    size: Dp = 46.dp,
    textSize: TextUnit = 15.sp,
    slot: String = "movie-intro",
    icon: ImageVector? = null,
    onDialogOpen: () -> Unit = {},
    onDialogClose: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (!PlayerCapabilities.supportsSkip(module)) return
    val context = LocalContext.current
    var current by remember { mutableStateOf(SkipSettings.intro(context, module)) }
    var show by remember { mutableStateOf(false) }
    CircleControl(
        icon = icon,
        text = "头",
        size = size,
        textSize = textSize,
        slot = slot,
        modifier = modifier,
        description = "${module.label}片头跳过时间",
        onClick = {
            current = SkipSettings.intro(context, module)
            show = true
            onDialogOpen()
        },
    )
    if (show) {
        SkipDialog("${module.label} · 片头跳过", current, "设置后整个${module.label}模块全局有效") { v ->
            current = v
            SkipSettings.setIntro(context, module, v)
            show = false
            onDialogClose()
        }
    }
}

@Composable
fun SkipOutroButton(
    module: SkipModule,
    size: Dp = 46.dp,
    textSize: TextUnit = 15.sp,
    slot: String = "movie-outro",
    icon: ImageVector? = null,
    onDialogOpen: () -> Unit = {},
    onDialogClose: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (!PlayerCapabilities.supportsSkip(module)) return
    val context = LocalContext.current
    var current by remember { mutableStateOf(SkipSettings.outro(context, module)) }
    var show by remember { mutableStateOf(false) }
    CircleControl(
        icon = icon,
        text = "尾",
        size = size,
        textSize = textSize,
        slot = slot,
        modifier = modifier,
        description = "${module.label}片尾跳过时间",
        onClick = {
            current = SkipSettings.outro(context, module)
            show = true
            onDialogOpen()
        },
    )
    if (show) {
        SkipDialog("${module.label} · 片尾跳过", current, "设置后整个${module.label}模块全局有效") { v ->
            current = v
            SkipSettings.setOutro(context, module, v)
            show = false
            onDialogClose()
        }
    }
}

@Composable
private fun SkipDialog(title: String, current: Int, scopeHint: String, onSet: (Int) -> Unit) {
    var value by remember { mutableStateOf(current.coerceIn(0, 300).toFloat()) }
    AlertDialog(
        onDismissRequest = { onSet(current) },
        title = { Text(title) },
        text = {
            Column {
                Text(
                    "${value.toInt()} 秒",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.secondary,
                )
                ThinSeekBar(
                    value = value,
                    valueRange = 0f..300f,
                    onValueChange = { value = (it / 5f).roundToLong() * 5f },
                    modifier = Modifier.fillMaxWidth(),
                    activeColor = MaterialTheme.colorScheme.secondary,
                    trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f),
                )
                Text(
                    "0 表示不跳过；$scopeHint（只在播放页设置，秒数 > 0 即生效）",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSet(value.toInt()) }) { Text("保存") } },
        dismissButton = { TextButton(onClick = { onSet(current) }) { Text("取消") } },
    )
}
