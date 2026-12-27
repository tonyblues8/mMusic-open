package cn.mmusic.app.data.api

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 自建网易云 API 地址（R-184）：不再写死，首次启动由用户填写，之后可在「我的」里修改。
 */
object ApiConfig {
    private const val PREF = "mmusic_api"
    private const val KEY_BASE_URL = "base_url"

    private var prefs: SharedPreferences? = null
    /** 设置页里显式填的（覆盖 config.json 的 music.apiBase） */
    private var overrideUrl: String = ""
    /** config.json 里的 music.apiBase（兜底） */
    private var fileUrl: String = ""
    private val _baseUrl = MutableStateFlow("")
    val baseUrlFlow: StateFlow<String> = _baseUrl

    /** 服务端按 UA 返回不同音质，用移动端 UA 更贴近网易云 App */
    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/126.0.0.0 Mobile Safari/537.36"

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            overrideUrl = prefs?.getString(KEY_BASE_URL, "") ?: ""
            publish()
        }
    }

    /** 由 AppConfig 调用：config.json 里的音乐 API 地址作为兜底 */
    fun setFileBase(raw: String) {
        fileUrl = normalize(raw)
        publish()
    }

    private fun publish() {
        _baseUrl.value = overrideUrl.ifBlank { fileUrl }
    }

    /** 当前 API 根地址（空 = 未配置） */
    val baseUrl: String
        get() = _baseUrl.value

    val isConfigured: Boolean
        get() = _baseUrl.value.isNotBlank()

    fun setBaseUrl(raw: String) {
        val normalized = normalize(raw)
        overrideUrl = normalized
        prefs?.edit()?.putString(KEY_BASE_URL, normalized)?.apply()
        publish()
    }

    /** 去掉尾部斜杠；没写协议时补 https:// */
    fun normalize(raw: String): String {
        var u = raw.trim()
        if (u.isEmpty()) return ""
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "https://$u"
        if (u.startsWith("http://")) u = "https://" + u.substring(7)
        return u.trimEnd('/')
    }
}
