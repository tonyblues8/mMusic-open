package cn.mmusic.app.ui.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast
import cn.mmusic.app.data.update.UpdateChecker

/**
 * 接 [PackageInstaller] 会话的安装结果（R-132）。
 *
 * 关键：`commit()` 之后系统通常先回 `STATUS_PENDING_USER_ACTION`，并带上一个确认页 Intent，
 * App 必须把它拉起来安装才会继续；之前把它当失败处理，于是只弹出「安装未完成」。
 */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_INSTALL_RESULT) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        android.util.Log.d("mMusic", "update: session result status=$status msg=$message")

        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirm = readIntent(intent)
            if (confirm == null) {
                Toast.makeText(context, "系统没有返回安装确认页，请重试", Toast.LENGTH_LONG).show()
                return
            }
            confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(confirm) }
                .onFailure {
                    Toast.makeText(context, "打不开安装确认页：${it.message}", Toast.LENGTH_LONG).show()
                }
            return
        }

        // 有些 ROM 在覆盖安装完成后仍回 FAILURE_ABORTED；只要目标 versionCode 已安装，
        // 就按成功处理，不能取消“安装后自动打开”的兜底，也不能弹“已取消安装”。
        if (status == PackageInstaller.STATUS_SUCCESS || isTargetInstalled(context)) {
            openAfterUpdate(context)
            return
        }

        when (status) {
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                // 用户自己取消 / 安装器被切走：不是错误，别吓人
                cancelRelaunch(context)
                Toast.makeText(context, "已取消安装", Toast.LENGTH_SHORT).show()
            }
            else -> {
                cancelRelaunch(context)
                Toast.makeText(context, "安装未完成（code=$status）：${describe(status, message)}", Toast.LENGTH_LONG).show()
            }
        }
    }

    /**
     * 判断本次升级目标是否已经装上。
     * UpdateChecker 在发起安装前会把目标 apk_code 写入 mmusic_update；
     * 旧版本没有 install_from_code 时也能借 apk_code 判断。新版本则额外记录发起安装时的版本。
     */
    private fun isTargetInstalled(context: Context): Boolean {
        val prefs = context.getSharedPreferences("mmusic_update", Context.MODE_PRIVATE)
        val installed = UpdateChecker.currentVersionCode(context)
        val target = prefs.getLong("apk_code", -1L)
        val from = prefs.getLong("install_from_code", -1L)
        return isTargetVersionInstalled(installed, target, from)
    }

    private fun describe(status: Int, message: String): String = when (status) {
        PackageInstaller.STATUS_FAILURE -> "安装失败"
        PackageInstaller.STATUS_FAILURE_BLOCKED -> "被系统拦截"
        PackageInstaller.STATUS_FAILURE_INVALID -> "安装包无效"
        PackageInstaller.STATUS_FAILURE_CONFLICT -> "与已装版本冲突"
        PackageInstaller.STATUS_FAILURE_STORAGE -> "存储空间不足"
        PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "与系统不兼容"
        else -> message.ifBlank { "未知原因" }
    }

    private fun readIntent(intent: Intent): Intent? = runCatching {
        if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_INTENT) as? Intent
        }
    }.getOrNull()

    companion object {
        const val ACTION_INSTALL_RESULT = "cn.mmusic.app.INSTALL_RESULT"
    }
}

internal fun isTargetVersionInstalled(installedCode: Long, targetCode: Long, fromCode: Long): Boolean =
    (targetCode > 0 && installedCode >= targetCode) ||
        (fromCode > 0 && installedCode > fromCode)
