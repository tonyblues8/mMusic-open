package cn.mmusic.app.ui.login

import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.LoginRepository
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.api.QrStatus
import kotlinx.coroutines.delay

private const val POLL_INTERVAL_MS = 2_000L

@Composable
fun LoginScreen(
    onLoggedIn: () -> Unit,
    /** 游客模式点进来的登录页：允许返回继续浏览（R-258）；强制登录时为 null */
    onCancel: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val cookies = remember { CookieStore(context) }
    val repo = remember { LoginRepository(NeteaseClient(cookies), cookies) }
    var tab by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(top = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (onCancel != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                IconButton(onClick = onCancel) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                }
            }
        }
        Text("mMusic", style = MaterialTheme.typography.headlineLarge)
        Text(
            "登录你的网易云账号",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 20.dp),
        )

        // 登录页也能检查更新：老版本出问题时，用户至少能升上来
        var checking by remember { mutableStateOf(false) }
        var updateInfo by remember { mutableStateOf<cn.mmusic.app.data.update.UpdateInfo?>(null) }
        var progress by remember { mutableStateOf<Int?>(null) }
        val scope = rememberCoroutineScope()
        val context = LocalContext.current
        TextButton(
            onClick = {
                if (checking) return@TextButton
                checking = true
                scope.launch {
                    val result = cn.mmusic.app.data.update.UpdateChecker.check(context, onProgress = { p -> progress = p }, force = true)
                    checking = false
                    progress = null
                    when (result) {
                        is cn.mmusic.app.data.update.UpdateChecker.Result.Newer -> updateInfo = result.info
                        is cn.mmusic.app.data.update.UpdateChecker.Result.UpToDate ->
                            android.widget.Toast.makeText(
                                context,
                                "已是最新版本（${cn.mmusic.app.data.update.UpdateChecker.currentVersion(context)}）",
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        is cn.mmusic.app.data.update.UpdateChecker.Result.NotConfigured ->
                            android.widget.Toast.makeText(context, "还没有配置更新地址", android.widget.Toast.LENGTH_SHORT).show()
                        is cn.mmusic.app.data.update.UpdateChecker.Result.Failed ->
                            android.widget.Toast.makeText(context, result.message, android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            },
            modifier = Modifier.padding(top = 12.dp),
        ) {
            Text(if (checking) "检查更新中…" else "检查更新")
        }

        updateInfo?.let { info ->
            cn.mmusic.app.ui.update.UpdateDialog(
                info = info,
                progress = progress,
                onDismiss = { updateInfo = null },
                onInstall = {
                    val ready = info.localFile
                    if (ready != null) {
                        cn.mmusic.app.ui.update.installApk(context, ready)
                    } else {
                        scope.launch {
                            progress = 0
                            val f = cn.mmusic.app.data.update.UpdateChecker.download(
                                context, info.downloadUrl,
                                expectedSha256 = info.sha256,
                                expectedSize = info.size,
                            ) { p -> progress = p }
                            progress = null
                            if (f != null) cn.mmusic.app.ui.update.installApk(context, f)
                        }
                    }
                },
            )
        }

        TabRow(selectedTabIndex = tab, modifier = Modifier.padding(horizontal = 32.dp)) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("二维码登录") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("验证码登录") })
        }

        if (tab == 0) {
            QrLoginSection(repo, onLoggedIn)
        } else {
            SmsLoginSection(repo, onLoggedIn)
        }

    }
}

@Composable
private fun QrLoginSection(repo: LoginRepository, onLoggedIn: () -> Unit) {
    var qrImage by remember { mutableStateOf<ImageBitmap?>(null) }
    var statusText by remember { mutableStateOf("正在生成二维码…") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(reloadKey) {
        errorText = null
        qrImage = null
        statusText = "正在生成二维码…"
        val key = try {
            repo.requestKey()
        } catch (e: Exception) {
            errorText = "生成二维码失败：${e.message}"
            return@LaunchedEffect
        }
        val qr = try {
            repo.createQr(key)
        } catch (e: Exception) {
            errorText = "获取二维码图片失败：${e.message}"
            return@LaunchedEffect
        }
        qrImage = qr.qrimg?.let { decodeDataUri(it) }
        statusText = "打开网易云音乐 App 扫码登录"

        while (true) {
            delay(POLL_INTERVAL_MS)
            val result = try {
                repo.checkQr(key)
            } catch (e: Exception) {
                statusText = "网络异常，重试中…"
                continue
            }
            when (result.status) {
                QrStatus.WAITING -> statusText = "等待扫码…"
                QrStatus.SCANNED -> statusText = "已扫码，请在手机上确认"
                QrStatus.EXPIRED -> {
                    statusText = "二维码已过期"
                    return@LaunchedEffect
                }
                QrStatus.SUCCESS -> {
                    repo.saveCookie(result.cookie.orEmpty())
                    statusText = "登录成功"
                    onLoggedIn()
                    return@LaunchedEffect
                }
                QrStatus.UNKNOWN -> statusText = result.message ?: "未知状态"
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(240.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White),
            contentAlignment = Alignment.Center,
        ) {
            val img = qrImage
            if (img != null) {
                Image(
                    bitmap = img,
                    contentDescription = "登录二维码",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(212.dp),
                )
            } else if (errorText == null) {
                CircularProgressIndicator()
            }
        }

        Text(
            text = errorText ?: statusText,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = if (errorText != null) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 24.dp),
        )

        if (errorText != null || statusText == "二维码已过期") {
            TextButton(onClick = { reloadKey++ }) { Text("重新生成二维码") }
        }
    }
}

private fun decodeDataUri(dataUri: String): ImageBitmap? = runCatching {
    val base64 = dataUri.substringAfter("base64,", dataUri)
    val bytes = Base64.decode(base64, Base64.DEFAULT)
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
}.getOrNull()
