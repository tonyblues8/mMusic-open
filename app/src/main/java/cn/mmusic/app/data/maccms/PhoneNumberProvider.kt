package cn.mmusic.app.data.maccms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

/**
 * R-279：对齐 Web2App 的做法（TelephonyManager.getLine1Number）。
 *
 * 注意：Android 没有可靠的「读本机号」API，很多 SIM 不写 MSISDN，会返回空；
 * 这里只作为一键登录的尝试，失败必须回退手动输入，不能报「网络错误」。
 */
object PhoneNumberProvider {
    // R-617 SEC-103：minSdk=26，getLine1Number() 可用 READ_PHONE_NUMBERS；
    // 不再请求更宽的 READ_PHONE_STATE。
    val permissions: Array<String> = arrayOf(Manifest.permission.READ_PHONE_NUMBERS)

    fun hasPermission(context: Context): Boolean =
        permissions.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }

    @android.annotation.SuppressLint("MissingPermission")
    fun read(context: Context): String? {
        if (!hasPermission(context)) return null
        return runCatching {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
                ?: return@runCatching null
            @Suppress("DEPRECATION")
            val raw = tm.line1Number
            normalize(raw)
        }.getOrNull()
    }

    private fun normalize(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        var s = raw.trim().replace(" ", "").replace("-", "")
        if (s.startsWith("+86")) s = s.removePrefix("+86")
        else if (s.startsWith("86") && s.length > 11) s = s.removePrefix("86")
        s = s.filter { it.isDigit() }
        return s.takeIf { it.length == 11 && it.startsWith("1") }
    }
}
