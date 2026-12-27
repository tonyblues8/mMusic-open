package cn.mmusic.app.data

import android.content.Context
import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 每日签到本地记录：同一用户同一天只自动签一次。 */
object SignInStore {
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences("mmusic_signin", Context.MODE_PRIVATE)
        }
    }

    private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())

    private fun key(uid: Long) = "$uid:${today()}"

    fun isSigned(uid: Long): Boolean = prefs?.getBoolean(key(uid), false) == true

    fun mark(uid: Long) {
        prefs?.edit()?.putBoolean(key(uid), true)?.apply()
    }
}
