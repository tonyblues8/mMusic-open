package cn.mmusic.app.data.api

import android.content.Context
import cn.mmusic.app.data.SecureStore

/**
 * 保存登录后的 cookie 串（形如 `MUSIC_U=xxx; __csrf=yyy`）。
 * 密文存 SharedPreferences，密钥在 Android Keystore 里。
 */
class CookieStore(context: Context) {
    private val prefs = context.getSharedPreferences("mmusic_auth", Context.MODE_PRIVATE)

    /**
     * 解密一次就缓存，别再让主线程每次组合都去敲 Keystore。
     *
     * 注意：这个缓存必须是**进程级**的（companion object）。
     * 之前是每个实例一份，登录页 `CookieStore` 写入后，AppRoot 手里的另一个实例还认为没登录，
     * 导致"登录成功但界面停在登录页，重启 App 才好"。
     */
    var cookie: String
        get() = cache ?: readAndDecrypt().also { cache = it }
        set(value) {
            val normalized = if (value.isBlank()) "" else CookieUtils.normalize(value)
            cache = normalized
            if (normalized.isEmpty()) {
                prefs.edit().remove(KEY_COOKIE).apply()
            } else {
                prefs.edit().putString(KEY_COOKIE, SecureStore.encrypt(normalized)).apply()
            }
        }

    private fun readAndDecrypt(): String {
        val blob = prefs.getString(KEY_COOKIE, null) ?: return ""
        // 升级/换机后 Keystore 可能解不开旧密文：当成未登录，不能让它把冷启动打崩
        return runCatching { SecureStore.decrypt(blob) }.getOrNull() ?: ""
    }

    val isLoggedIn: Boolean get() = CookieUtils.hasMusicU(cookie)

    fun clear() {
        cache = ""
        prefs.edit().remove(KEY_COOKIE).apply()
    }

    /** 合并服务端返回的 Set-Cookie（登录成功后拿 MUSIC_U 就靠它） */
    fun mergeFromResponse(setCookies: List<String>) {
        val merged = CookieUtils.merge(cookie, setCookies)
        if (merged.isNotBlank()) cookie = merged
    }

    private companion object {
        const val KEY_COOKIE = "cookie_v1"

        /** 全进程共享的 cookie 缓存；null 表示还没读过 */
        @Volatile
        var cache: String? = null
    }
}
