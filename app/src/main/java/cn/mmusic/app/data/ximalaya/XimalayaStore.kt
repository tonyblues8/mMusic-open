package cn.mmusic.app.data.ximalaya

import android.content.Context
import android.content.SharedPreferences
import cn.mmusic.app.data.SecureStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/** R-469：构造喜马拉雅 App 格式的 `1&_token` 鉴权 cookie（评论等 www 接口用）。 */
internal fun buildApkAuthCookie(deviceId: String, uid: String, token: String): String =
    "1&_device=android&$deviceId&9.5.1;channel=and-d10;" +
        "impl=com.ximalaya.ting.android;qimei36=;osversion=31;" +
        "device_model=M2102J2SC;XIM=;net-mode=WIFI;manufacturer=Xiaomi;" +
        "1&_token=$uid&$token;"

/** 喜马拉雅账号展示信息（昵称/头像可来自网页账号信息接口，UID 可能来自 cookie 或接口）。 */
data class XimalayaProfile(
    val uid: String = "",
    val nickname: String = "",
    val avatar: String = "",
)

/** 喜马拉雅登录态：网页 cookie 与 APK uid/token 是两套独立身份，任一登录都算已登录。 */
data class XimalayaAuthState(
    val webLoggedIn: Boolean = false,
    val apkLoggedIn: Boolean = false,
    val apkUid: String = "",
    val webProfile: XimalayaProfile = XimalayaProfile(),
    val apkProfile: XimalayaProfile = XimalayaProfile(),
) {
    val loggedIn: Boolean get() = webLoggedIn || apkLoggedIn
}

/**
 * 喜马拉雅凭据存储（与网易 CookieStore、mMusic/Maccms 登录完全隔离）。
 *
 * - 网页 cookie：扫码 / H5 短信登录得到，判定标志是 `1&_token=`（与参考实现一致）。
 * - APK 登录：uid/token/device_id 分开保存，不覆盖网页 cookie。
 * - 敏感内容用 SecureStore 加密后落 SharedPreferences（C-11）。
 */
object XimalayaStore {
    private const val PREFS = "mmusic_ximalaya_auth"
    private const val KEY_WEB_COOKIE = "web_cookie_v1"
    private const val KEY_WEB_UID = "web_uid_v1"
    private const val KEY_WEB_NICKNAME = "web_nickname_v1"
    private const val KEY_WEB_AVATAR = "web_avatar_v1"
    private const val KEY_APK_UID = "apk_uid_v1"
    private const val KEY_APK_TOKEN = "apk_token_v1"
    private const val KEY_APK_NICKNAME = "apk_nickname_v1"
    private const val KEY_APK_AVATAR = "apk_avatar_v1"
    private const val KEY_DEVICE_ID = "apk_device_id_v1"

    private var prefs: SharedPreferences? = null
    private var webCookie = ""
    private var apkUid = ""
    private var apkToken = ""
    private var deviceId = ""
    private var webProfile = XimalayaProfile()
    private var apkProfile = XimalayaProfile()

    private val _state = MutableStateFlow(XimalayaAuthState())
    val state: StateFlow<XimalayaAuthState> = _state.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        webCookie = decrypt(p.getString(KEY_WEB_COOKIE, null))
        apkUid = decrypt(p.getString(KEY_APK_UID, null))
        apkToken = decrypt(p.getString(KEY_APK_TOKEN, null))
        webProfile = XimalayaProfile(
            uid = decrypt(p.getString(KEY_WEB_UID, null)),
            nickname = decrypt(p.getString(KEY_WEB_NICKNAME, null)),
            avatar = decrypt(p.getString(KEY_WEB_AVATAR, null)),
        )
        apkProfile = XimalayaProfile(
            uid = apkUid,
            nickname = decrypt(p.getString(KEY_APK_NICKNAME, null)),
            avatar = decrypt(p.getString(KEY_APK_AVATAR, null)),
        )
        val storedDevice = decrypt(p.getString(KEY_DEVICE_ID, null))
        deviceId = storedDevice.ifBlank { UUID.randomUUID().toString() }
        if (storedDevice.isBlank()) persist(KEY_DEVICE_ID, deviceId)
        publish()
    }

    @Synchronized
    fun webCookie(): String = webCookie

    /**
     * R-469：评论等 www 接口的鉴权 cookie。
     * web 登录优先；只有 APK 登录时按喜马拉雅 App 的格式合成
     * `1&_device=...;1&_token=<uid>&<token>;`，与 fetchApkProfile 一致。
     * 无任何登录态时返回空串。
     */
    @Synchronized
    fun commentCookie(): String {
        if (hasWebToken(webCookie)) return webCookie
        if (apkUid.isNotBlank() && apkToken.isNotBlank()) {
            return buildApkAuthCookie(deviceId(), apkUid, apkToken)
        }
        return ""
    }

    @Synchronized
    fun deviceId(): String {
        if (deviceId.isBlank()) deviceId = UUID.randomUUID().toString()
        return deviceId
    }

    @Synchronized
    internal fun apkToken(): String = apkToken

    @Synchronized
    fun saveWebCookie(cookie: String) {
        webCookie = cookie
        // 新会话先用 cookie 里的 uid 兜底；昵称/头像等账号信息由账号弹窗按需拉取。
        webProfile = XimalayaProfile(uid = uidFromWebCookie(cookie))
        persist(KEY_WEB_COOKIE, cookie)
        persist(KEY_WEB_UID, webProfile.uid)
        persist(KEY_WEB_NICKNAME, "")
        persist(KEY_WEB_AVATAR, "")
        publish()
    }

    @Synchronized
    fun saveApkAuth(uid: String, token: String) {
        require(uid.isNotBlank() && token.isNotBlank()) { "登录响应缺少 uid/token" }
        apkUid = uid
        apkToken = token
        apkProfile = XimalayaProfile(uid = uid)
        persist(KEY_APK_UID, uid)
        persist(KEY_APK_TOKEN, token)
        persist(KEY_APK_NICKNAME, "")
        persist(KEY_APK_AVATAR, "")
        publish()
    }

    @Synchronized
    fun saveWebProfile(profile: XimalayaProfile) {
        val merged = profile.copy(uid = profile.uid.ifBlank { webProfile.uid })
        webProfile = merged
        persist(KEY_WEB_UID, merged.uid)
        persist(KEY_WEB_NICKNAME, merged.nickname)
        persist(KEY_WEB_AVATAR, merged.avatar)
        publish()
    }

    @Synchronized
    fun saveApkProfile(profile: XimalayaProfile) {
        val merged = profile.copy(uid = profile.uid.ifBlank { apkUid })
        apkProfile = merged
        persist(KEY_APK_NICKNAME, merged.nickname)
        persist(KEY_APK_AVATAR, merged.avatar)
        publish()
    }

    /** 退出喜马拉雅：网页与 APK 凭据全部清除；device_id 保留（设备标识，不是账号）。 */
    @Synchronized
    fun clearAll() {
        webCookie = ""
        apkUid = ""
        apkToken = ""
        webProfile = XimalayaProfile()
        apkProfile = XimalayaProfile()
        prefs?.edit()
            ?.remove(KEY_WEB_COOKIE)
            ?.remove(KEY_WEB_UID)
            ?.remove(KEY_WEB_NICKNAME)
            ?.remove(KEY_WEB_AVATAR)
            ?.remove(KEY_APK_UID)
            ?.remove(KEY_APK_TOKEN)
            ?.remove(KEY_APK_NICKNAME)
            ?.remove(KEY_APK_AVATAR)
            ?.apply()
        publish()
    }

    fun hasWebToken(cookie: String): Boolean =
        cookie.split(';').any { it.trim().startsWith("1&_token=") }

    private fun uidFromWebCookie(cookie: String): String {
        val token = cookie.split(';')
            .map { it.trim() }
            .firstOrNull { it.startsWith("1&_token=") }
            ?.substringAfter("1&_token=")
            .orEmpty()
        if (!token.contains('&')) return ""
        return token.substringBefore('&')
            .takeIf { it.isNotEmpty() && it.all { ch -> ch.isDigit() } }
            .orEmpty()
    }

    private fun decrypt(blob: String?): String = blob?.let { SecureStore.decrypt(it) }.orEmpty()

    private fun persist(key: String, value: String) {
        val p = prefs ?: return
        runCatching { p.edit().putString(key, SecureStore.encrypt(value)).apply() }
    }

    private fun publish() {
        _state.value = XimalayaAuthState(
            webLoggedIn = hasWebToken(webCookie),
            apkLoggedIn = apkUid.isNotBlank() && apkToken.isNotBlank(),
            apkUid = apkUid,
            webProfile = webProfile,
            apkProfile = apkProfile,
        )
    }
}
