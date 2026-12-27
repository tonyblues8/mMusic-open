package cn.mmusic.app.ui.update

import android.content.Context
import android.app.PendingIntent
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import cn.mmusic.app.BuildConfig
import cn.mmusic.app.data.update.UpdateInfo
import java.io.File

/** 发现新版本时的弹窗；downloading 时显示进度 */
@Composable
fun UpdateDialog(
    info: UpdateInfo,
    progress: Int?,
    onDismiss: () -> Unit,
    onInstall: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (progress == null) onDismiss() },
        title = { Text("发现新版本 ${info.version}") },
        text = {
            Column {
                if (progress != null) {
                    Text("正在下载 ${progress}%", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    if (!androidx.core.app.NotificationManagerCompat.from(androidx.compose.ui.platform.LocalContext.current)
                            .areNotificationsEnabled()
                    ) {
                        Text(
                            "通知未开启：升级完成后无法提醒你打开新版本（R-133）",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.labelSmall,
                        )
                        Spacer(Modifier.height(4.dp))
                        val ctx = androidx.compose.ui.platform.LocalContext.current
                        TextButton(onClick = {
                            runCatching {
                                ctx.startActivity(
                                    Intent(
                                        android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS,
                                    ).putExtra(
                                        android.provider.Settings.EXTRA_APP_PACKAGE,
                                        ctx.packageName,
                                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            }
                        }) { Text("去开启通知") }
                    }
                    val notes = info.notes.trim().take(400)
                    Text(
                        if (notes.isBlank()) "点击下方按钮下载并安装。" else notes,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    info.localFile?.let { f ->
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "安装包 ${f.name} · ${f.length() / 1024 / 1024} MB",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onInstall, enabled = progress == null) { Text("下载并安装") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = progress == null) { Text("以后再说") }
        },
    )
}

/**
 * 调起安装。优先走 [PackageInstaller] 会话：App 自己把 APK 字节写进安装会话，
 * 不经过文件路径或 content:// URI，避免某些系统安装器按固定 URI 复用上次的旧副本（R-132）。
 * 会话不可用时退回 ACTION_VIEW。
 */
fun installApk(context: Context, file: File) {
    // 记录本次升级前版本，供安装结果回调判断“虽然回了失败但实际已覆盖安装成功”。
    runCatching {
        context.getSharedPreferences("mmusic_update", Context.MODE_PRIVATE)
            .edit()
            .putLong("install_from_code", BuildConfig.VERSION_CODE.toLong())
            .apply()
    }
    scheduleRelaunch(context)
    if (installViaSession(context, file)) return
    installViaIntent(context, file)
}

/**
 * 安装前先排一个延时启动（R-133）。
 * 换包会把 App 杀掉，`MY_PACKAGE_REPLACED` 在部分 ROM（ColorOS 等）上被后台限制或干脆不投递，
 * 所以提前用闹钟式 PendingIntent 兜底：安装完成后约 20 秒由系统把主界面拉起来。
 */
private fun scheduleRelaunch(context: Context) {
    runCatching {
        val am = context.getSystemService(android.app.AlarmManager::class.java) ?: return
        val pi = relaunchPendingIntent(context)
        // 90 秒：足够用户看完安装确认页并完成安装，避免闹钟在确认过程中把安装器顶掉
        // （之前 20 秒会打断安装，系统回 STATUS_FAILURE_ABORTED=3）
        val at = System.currentTimeMillis() + 90_000L
        // 精确闹钟要权限，拿不到就退回不精确的 set()
        val exact = android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        if (exact) {
            am.setExactAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, at, pi)
        } else {
            am.set(android.app.AlarmManager.RTC_WAKEUP, at, pi)
        }
        android.util.Log.d("mMusic", "update: 已排定安装后自动打开 at=$at exact=$exact")
    }.onFailure { android.util.Log.w("mMusic", "update: 排定自动打开失败 ${it.message}") }
}

/** 安装后自动打开用的 PendingIntent（请求码固定，便于取消） */
private fun relaunchPendingIntent(context: Context): PendingIntent = PendingIntent.getActivity(
    context,
    4101,
    Intent(context, cn.mmusic.app.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
)

/** 安装被取消/失败时把预约的自动打开撤掉，避免过一会儿莫名其妙弹出 App */
fun cancelRelaunch(context: Context) {
    runCatching {
        val am = context.getSystemService(android.app.AlarmManager::class.java) ?: return
        am.cancel(relaunchPendingIntent(context))
        android.util.Log.d("mMusic", "update: 已撤销安装后自动打开")
    }
}

private fun installViaSession(context: Context, file: File): Boolean = runCatching {
    if (android.os.Build.VERSION.SDK_INT < 21) error("too old")
    val installer = context.packageManager.packageInstaller
    val params = android.content.pm.PackageInstaller.SessionParams(
        android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL,
    )
    val sessionId = installer.createSession(params)
    installer.openSession(sessionId).use { session ->
        file.inputStream().use { input ->
            session.openWrite("mMusic.apk", 0, file.length()).use { out ->
                input.copyTo(out, 64 * 1024)
                session.fsync(out)
            }
        }
        val result = Intent(context, InstallResultReceiver::class.java)
            .setAction(InstallResultReceiver.ACTION_INSTALL_RESULT)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        val pi = PendingIntent.getBroadcast(context, sessionId, result, flags)
        session.commit(pi.intentSender)
    }
    true
}.getOrElse { e ->
    android.util.Log.w("mMusic", "update: PackageInstaller 会话失败：${e.message}")
    // 没有「允许安装应用」权限时，别退回可能复用旧包的 ACTION_VIEW，直接引导用户授权
    val noPermission = runCatching {
        android.os.Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()
    }.getOrDefault(false)
    if (noPermission) {
        runCatching {
            context.startActivity(
                Intent(
                    android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    android.net.Uri.parse("package:${context.packageName}"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
        android.widget.Toast.makeText(
            context,
            "请允许 mMusic 安装应用，然后回来再点一次「下载并安装」",
            android.widget.Toast.LENGTH_LONG,
        ).show()
        true
    } else {
        false
    }
}

private fun installViaIntent(context: Context, file: File) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.onFailure {
        android.widget.Toast.makeText(context, "打不开安装器：${it.message}", android.widget.Toast.LENGTH_LONG).show()
    }
}
