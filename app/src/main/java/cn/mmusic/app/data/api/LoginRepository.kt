package cn.mmusic.app.data.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class QrKeyResponse(val code: Int = 0, val data: QrKeyData? = null)

@Serializable
data class QrKeyData(val unikey: String? = null)

@Serializable
data class QrCreateResponse(val code: Int = 0, val data: QrCreateData? = null)

@Serializable
data class QrCreateData(val qrurl: String? = null, val qrimg: String? = null)

@Serializable
data class QrCheckResponse(val code: Int = 0, val message: String? = null, val cookie: String? = null)

@Serializable
private data class SimpleResponse(val code: Int = 0, val message: String? = null, val msg: String? = null)

/** 二维码扫描状态，对应服务端 code */
enum class QrStatus { EXPIRED, WAITING, SCANNED, SUCCESS, UNKNOWN }

data class QrCheckResult(val status: QrStatus, val message: String?, val cookie: String?)

/** 登录接口响应 → 页面状态/文案。纯函数，供 JVM 契约测试（R-526 AUTH-01/02）。 */
internal object LoginResponses {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    /** 网易 /login/qr/check 的 code → 页面状态 */
    fun qrStatus(code: Int): QrStatus = when (code) {
        800 -> QrStatus.EXPIRED
        801 -> QrStatus.WAITING
        802 -> QrStatus.SCANNED
        803 -> QrStatus.SUCCESS
        else -> QrStatus.UNKNOWN
    }

    fun qrKey(body: String): String {
        val resp = json.decodeFromString<QrKeyResponse>(body)
        return resp.data?.unikey ?: error("生成二维码 key 失败（code=${resp.code}）")
    }

    fun qrCreate(body: String): QrCreateData {
        val resp = json.decodeFromString<QrCreateResponse>(body)
        return resp.data ?: error("生成二维码失败（code=${resp.code}）")
    }

    fun qrCheck(body: String): QrCheckResult {
        val resp = json.decodeFromString<QrCheckResponse>(body)
        return QrCheckResult(qrStatus(resp.code), resp.message, resp.cookie)
    }

    /** null = 发送成功，否则是给用户看的错误文案 */
    fun captchaSentError(body: String): String? {
        val resp = json.decodeFromString<SimpleResponse>(body)
        return if (resp.code == 200) null else (resp.message ?: resp.msg ?: "发送失败(${resp.code})")
    }

    /** null = 登录成功，否则是给用户看的错误文案 */
    fun captchaLoginError(body: String): String? {
        val resp = json.decodeFromString<SimpleResponse>(body)
        return if (resp.code == 200) null else (resp.message ?: resp.msg ?: "登录失败(${resp.code})")
    }
}

class LoginRepository(
    private val client: NeteaseClient,
    private val cookies: CookieStore,
) {
    suspend fun requestKey(): String =
        LoginResponses.qrKey(client.get("/login/qr/key"))

    suspend fun createQr(key: String): QrCreateData =
        LoginResponses.qrCreate(
            client.get("/login/qr/create", mapOf("key" to key, "qrimg" to "true")),
        )

    suspend fun checkQr(key: String): QrCheckResult =
        LoginResponses.qrCheck(client.get("/login/qr/check", mapOf("key" to key)))

    fun saveCookie(raw: String) {
        if (raw.isNotBlank()) cookies.cookie = raw
    }

    /** 发送短信验证码；返回 null 表示发送成功，否则是错误文案 */
    suspend fun sendCaptcha(phone: String): String? {
        val body = client.get(
            "/captcha/sent",
            mapOf("phone" to phone, "ctcode" to "86"),
        )
        return LoginResponses.captchaSentError(body)
    }

    /** 手机验证码登录；成功后凭证在 Set-Cookie 里，已被 NeteaseClient 合并进 CookieStore */
    suspend fun loginByCaptcha(phone: String, captcha: String): Result<Unit> = apiRunCatching {
        val body = client.get(
            "/login/cellphone",
            mapOf("phone" to phone, "captcha" to captcha, "countrycode" to "86"),
        )
        LoginResponses.captchaLoginError(body)?.let { error(it) }
        if (!cookies.isLoggedIn) error("登录成功但没拿到凭证，可能是服务端风控")
    }
}
