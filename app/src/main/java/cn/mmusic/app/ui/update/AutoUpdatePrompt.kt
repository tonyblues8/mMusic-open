package cn.mmusic.app.ui.update

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import cn.mmusic.app.data.update.UpdateChecker
import cn.mmusic.app.data.update.UpdateInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * R-271：启动 30 秒后后台检查更新；有新版本弹 [UpdateDialog] 让用户选择「升级/稍后」。
 *
 * 用 UpdateChecker 的 ETag 缓存：服务器包没变时只发 HEAD，不会每次启动都下载整包。
 */
@Composable
fun AutoUpdatePrompt() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<UpdateInfo?>(null) }
    var progress by remember { mutableStateOf<Int?>(null) }
    var dismissed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(30_000)
        if (dismissed || info != null) return@LaunchedEffect
        when (val r = UpdateChecker.check(context)) {
            is UpdateChecker.Result.Newer -> if (!dismissed) info = r.info
            else -> Unit // 已最新/网络失败都静默，不打扰
        }
    }

    info?.let { update ->
        UpdateDialog(
            info = update,
            progress = progress,
            onDismiss = {
                dismissed = true
                info = null
            },
            onInstall = {
                val ready = update.localFile
                if (ready != null) {
                    installApk(context, ready)
                } else {
                    scope.launch {
                        progress = 0
                        val file = UpdateChecker.download(
                            context, update.downloadUrl,
                            expectedSha256 = update.sha256,
                            expectedSize = update.size,
                        ) { p ->
                            progress = p
                        }
                        progress = null
                        if (file != null) {
                            installApk(context, file)
                        } else {
                            android.widget.Toast.makeText(
                                context,
                                "下载失败，检查网络后重试",
                                android.widget.Toast.LENGTH_LONG,
                            ).show()
                        }
                    }
                }
            },
        )
    }
}
