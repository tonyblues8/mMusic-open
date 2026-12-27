package cn.mmusic.app.data.maccms

import android.content.Context
import cn.mmusic.app.data.SecureStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/**
 * Maccms 登录态是 PHP session + 一组 cookie（PHPSESSID/user_id/user_check...）。
 * 必须持久化，否则重启 App 就掉登录（Maccms 单会话，丢了 session 只能重新登录）。
 * cookie 串用 SecureStore 加密后存 SharedPreferences，不落明文。
 */
class MaccmsCookieJar(context: Context) : CookieJar {
    private val prefs = context.applicationContext.getSharedPreferences("mmusic_maccms_auth", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val store = mutableMapOf<String, MutableList<Cookie>>()

    init {
        runCatching { load() }
    }

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val host = url.host
        val list = store.getOrPut(host) { mutableListOf() }
        cookies.forEach { c ->
            list.removeAll { it.name == c.name }
            if (c.expiresAt > System.currentTimeMillis()) list.add(c)
        }
        persist()
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val list = store[url.host] ?: return emptyList()
        val now = System.currentTimeMillis()
        list.removeAll { it.expiresAt <= now }
        return list
    }

    @Synchronized
    fun clear() {
        store.clear()
        prefs.edit().remove(KEY).apply()
    }

    fun hasSession(): Boolean = store.values.any { list ->
        list.any { it.name == "PHPSESSID" || it.name == "gdfshopsession" }
    }

    private fun persist() {
        val raw = buildString {
            store.forEach { (host, list) ->
                list.forEach { c ->
                    append(host).append('\t')
                        .append(c.name).append('=').append(c.value).append('\t')
                        .append(c.path).append('\t')
                        .append(c.expiresAt).append('\n')
                }
            }
        }
        runCatching { prefs.edit().putString(KEY, SecureStore.encrypt(raw)).apply() }
    }

    private fun load() {
        val blob = prefs.getString(KEY, null) ?: return
        val raw = SecureStore.decrypt(blob) ?: return
        raw.lineSequence().filter { it.isNotBlank() }.forEach { line ->
            val p = line.split('\t')
            if (p.size < 4) return@forEach
            val host = p[0]
            val nv = p[1].split('=', limit = 2)
            if (nv.size != 2) return@forEach
            val cookie = runCatching {
                Cookie.Builder()
                    .domain(host)
                    .path(p[2].ifBlank { "/" })
                    .name(nv[0])
                    .value(nv[1])
                    .expiresAt(p[3].toLongOrNull() ?: Long.MAX_VALUE)
                    .build()
            }.getOrNull() ?: return@forEach
            store.getOrPut(host) { mutableListOf() }.add(cookie)
        }
    }

    private companion object {
        const val KEY = "cookies_v1"
    }
}
