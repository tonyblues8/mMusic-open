package cn.mmusic.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import kotlinx.coroutines.delay
import cn.mmusic.app.data.telemetry.CrashReporting
import cn.mmusic.app.ui.AppRoot
import cn.mmusic.app.ui.theme.MMusicTheme

class MainActivity : ComponentActivity() {
    // 调试深链：进程已在运行时也能把新的 extras 应用上
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // 只有调试深链才需要重建；升级后自动拉起的空 intent 重建可能导致界面反复重建/黑屏
        if (intent.extras != null && !isFinishing) recreate()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // R-574：debug 包可用 adb 触发一次崩溃上报测试（release 不包含此入口）
        if ((BuildConfig.DEBUG || BuildConfig.SENTRY_TEST_CRASH) && intent.getBooleanExtra("sentry_test_crash", false)) {
            throw IllegalStateException("mMusic Sentry test crash")
        }
        if ((BuildConfig.DEBUG || BuildConfig.SENTRY_TEST_CRASH) && intent.getBooleanExtra("sentry_test_nonfatal", false)) {
            CrashReporting.captureNonFatal(IllegalStateException("mMusic Sentry test nonfatal"), "manual_test")
        }
        enableEdgeToEdge()
        // 升级后自动重启时，把「点我打开」的兜底通知撤掉（R-133）
        runCatching {
            androidx.core.app.NotificationManagerCompat.from(this)
                .cancel(cn.mmusic.app.ui.update.PackageReplacedReceiver.NOTIF_ID)
        }
        runCatching { cn.mmusic.app.ui.update.cancelRelaunch(this) }

        // Android 13+ 媒体通知需要运行时授权，否则通知栏不显示
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
                .launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        // 调试用深链：adb shell am start -n cn.mmusic.app/.MainActivity --es open_playlist 123456
        val debugPlaylistId = intent.getStringExtra("open_playlist")?.toLongOrNull()
        val debugSongId = intent.getStringExtra("open_song")?.toLongOrNull()
        val debugShowLogin = intent.getBooleanExtra("open_login", false)
        android.util.Log.d("mMusic", "intent extras=" + intent.extras?.keySet()?.joinToString() + " -> playlist=" + debugPlaylistId)
        setContent {
            // 启动初始化全部兜底：升级后旧数据/Keystore 异常不能把冷启动打崩
            runCatching { cn.mmusic.app.data.Settings.init(this) }
            runCatching {
                cn.mmusic.app.data.config.AppConfig.init(this)
                cn.mmusic.app.data.api.ApiConfig.init(this)
                cn.mmusic.app.data.config.SkinPackStore.init(this)
            }
            runCatching { cn.mmusic.app.data.PlaylistResume.init(this) }
            runCatching { cn.mmusic.app.data.DownloadStore.init(this) }
            // ST-05：冷启动恢复上次「正在播放」的在线列表（有调试深链时不抢）
            val noRestore = intent.getBooleanExtra("no_restore", false)
            val canRestore = debugPlaylistId == null && debugSongId == null && !debugShowLogin && !noRestore
            androidx.compose.runtime.LaunchedEffect(Unit) {
                runCatching {
                    // R-436/R-564：mMusic 登录态在内存里，冷启动先刷新；Z家 VIP 门禁也依赖用户组。
                    // 再判断快照恢复门禁；否则只登录 mMusic（网易云没登）时在线歌曲能播但快照永远不恢复。
                    runCatching { cn.mmusic.app.data.maccms.MaccmsAuth.init(this@MainActivity) }
                    runCatching { cn.mmusic.app.data.zjia.ZJiaApi.init(this@MainActivity) }
                    runCatching { cn.mmusic.app.data.maccms.MaccmsAuth.refresh() }
                    if (canRestore) {
                        val neteaseLoggedIn = cn.mmusic.app.data.api.CookieStore(this@MainActivity).isLoggedIn
                        val maccmsLoggedIn = cn.mmusic.app.data.maccms.MaccmsAuth.isLoggedIn
                        if (cn.mmusic.app.playback.SnapshotRestorePolicy.canRestore(neteaseLoggedIn, maccmsLoggedIn)) {
                            cn.mmusic.app.player.Playback.restoreSnapshotIfNeeded(this@MainActivity)
                        }
                    }
                }.onFailure {
                    android.util.Log.w("mMusic", "cold start restore failed: ${it.message}")
                }
            }
            val themeMode by cn.mmusic.app.data.Settings.themeModeFlow.collectAsState()
            val elder = themeMode == cn.mmusic.app.data.ThemeMode.ELDER
            val darkTheme = when (themeMode) {
                cn.mmusic.app.data.ThemeMode.LIGHT -> false
                cn.mmusic.app.data.ThemeMode.DARK -> true
                cn.mmusic.app.data.ThemeMode.SYSTEM -> androidx.compose.foundation.isSystemInDarkTheme()
                cn.mmusic.app.data.ThemeMode.ELDER -> true
            }
            val appCfg by cn.mmusic.app.data.config.AppConfig.state.collectAsState()
            val packState by cn.mmusic.app.data.config.SkinPackStore.state.collectAsState()
            val activeId = appCfg.resolved.theme
            val activePack = packState.packs.firstOrNull { it.id == activeId }
            // R-447：活动皮肤只能是内置皮肤或整包；旧单文件 skin.json 不再读取
            val activeDef = when {
                elder -> cn.mmusic.app.ui.theme.SystemElderSkin.definition
                activePack != null -> activePack.definition
                else -> null
            }
            val activeAssets = if (elder) cn.mmusic.app.data.config.SkinAssets() else activePack?.assets ?: cn.mmusic.app.data.config.SkinAssets()
            // 主题模式由 App 自己管，系统栏图标也要跟随（否则暗色/长者模式下状态栏时间等是黑字黑底）
            val view = LocalView.current
            LaunchedEffect(darkTheme) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
            // R-441：仅冷启动显示 App 内开屏（当前包带 splash 时；时长由 App 控制；长者模式不显示）
            var splashVisible by remember { mutableStateOf(true) }
            LaunchedEffect(Unit) {
                if (activeAssets.splash != null && !elder) delay(1600) else splashVisible = false
                splashVisible = false
            }
            MMusicTheme(
                dark = darkTheme,
                skin = if (elder) cn.mmusic.app.ui.theme.SystemElderSkin.ID else activeId,
                externalSkin = activeDef,
                assets = activeAssets,
                elder = elder,
            ) {
                Box(Modifier.fillMaxSize()) {
                    AppRoot(initialPlaylistId = debugPlaylistId, initialSongId = debugSongId, forceLogin = debugShowLogin)
                    if (splashVisible && !elder) {
                        activeAssets.splash?.let { cn.mmusic.app.ui.components.SplashOverlay(it) }
                    }
                }
            }
        }
    }
}
