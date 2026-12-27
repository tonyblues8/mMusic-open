package cn.mmusic.app.data.ximalaya

import cn.mmusic.app.data.api.CookieUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class XimalayaLoginException(message: String, val ret: Int? = null) : Exception(message)

data class XimalayaQrCode(val qrId: String, val imgBase64: String, val cookie: String)
data class XimalayaQrCheck(val ret: Int, val msg: String, val cookie: String)
data class XimalayaH5Nonce(val nonce: String, val cookie: String)
data class XimalayaWebStep(val cookie: String)
data class XimalayaH5Verify(val smsKey: String, val cookie: String)
data class XimalayaH5Login(val cookie: String)
data class XimalayaApkAuth(val uid: String, val token: String)

/**
 * 喜马拉雅 passport 登录接口（只做登录，不接内容/下载 API）。
 *
 * 网页扫码和 H5 短信共用一套 web cookie；APK 短信使用独立的 device cookie + uid/token。
 * 协议细节见 docs/DESIGN-XIMALAYA-LOGIN.md。
 */
class XimalayaApi(
    private val client: OkHttpClient = defaultClient(),
) {
    private val json = Json { ignoreUnknownKeys = true }

    // ---- 扫码（官方 web QR；身份是 web cookie）-------------------------------

    suspend fun genQr(cookie: String): XimalayaQrCode {
        val raw = execute(webGet("web/qrCode/gen?level=L", cookie), cookie, "生成二维码失败")
        ensureOk(raw.obj, "生成二维码失败")
        val qrId = raw.obj.text("qrId")
        val img = raw.obj.text("img")
        if (qrId.isBlank() || img.isBlank()) throw XimalayaLoginException("生成二维码响应缺少 qrId/img")
        return XimalayaQrCode(qrId, img, raw.cookie)
    }

    /** ret=0 为成功；其余交给 UI 判断等待/过期，不写死未验证过的状态码。 */
    suspend fun checkQr(qrId: String, cookie: String): XimalayaQrCheck {
        val raw = execute(
            webGet("web/qrCode/check/$qrId/${System.currentTimeMillis()}", cookie),
            cookie,
            "检查二维码失败",
        )
        return XimalayaQrCheck(raw.obj.intValue("ret"), raw.obj.text("msg"), raw.cookie)
    }

    // ---- 验证码登录（H5 短信；身份是 web cookie）-----------------------------

    suspend fun h5Nonce(cookie: String): XimalayaH5Nonce {
        val raw = execute(h5Get("h5/nonce/${System.currentTimeMillis()}", cookie), cookie, "获取 nonce 失败")
        ensureOk(raw.obj, "获取 nonce 失败")
        val nonce = raw.obj.text("nonce")
        if (nonce.isBlank()) throw XimalayaLoginException("获取 nonce 失败：响应缺少 nonce")
        return XimalayaH5Nonce(nonce, raw.cookie)
    }

    suspend fun h5SendSms(
        mobileEncrypted: String,
        nonce: String,
        fdsOtp: String,
        cookie: String,
    ): XimalayaWebStep {
        val values = mapOf(
            "mobile" to mobileEncrypted,
            "sendType" to "1",
            "nonce" to nonce,
            "fdsOtp" to fdsOtp,
        )
        val body = buildJsonObject {
            put("mobile", mobileEncrypted)
            put("sendType", 1)
            put("nonce", nonce)
            put("fdsOtp", fdsOtp)
            put("signature", XimalayaCrypto.webSign(values))
        }
        val raw = execute(h5Post("h5/sms/forward", cookie, body), cookie, "发送验证码失败")
        ensureOk(raw.obj, "发送验证码失败")
        return XimalayaWebStep(raw.cookie)
    }

    suspend fun h5Verify(
        mobileEncrypted: String,
        code: String,
        nonce: String,
        cookie: String,
    ): XimalayaH5Verify {
        val values = mapOf(
            "mobile" to mobileEncrypted,
            "code" to code,
            "nonce" to nonce,
        )
        val body = buildJsonObject {
            put("mobile", mobileEncrypted)
            put("code", code)
            put("nonce", nonce)
            put("signature", XimalayaCrypto.webSign(values))
        }
        val raw = execute(h5Post("h5/sms/v2/verify", cookie, body), cookie, "验证码校验失败")
        ensureOk(raw.obj, "验证码校验失败")
        val smsKey = raw.obj.text("bizKey").ifBlank { raw.obj.text("smsKey") }
        if (smsKey.isBlank()) throw XimalayaLoginException("验证码校验失败：响应缺少 bizKey")
        return XimalayaH5Verify(smsKey, raw.cookie)
    }

    suspend fun h5Login(
        mobileEncrypted: String,
        smsKey: String,
        nonce: String,
        cookie: String,
    ): XimalayaH5Login {
        val values = mapOf(
            "mobile" to mobileEncrypted,
            "smsKey" to smsKey,
            "nonce" to nonce,
        )
        val body = buildJsonObject {
            put("mobile", mobileEncrypted)
            put("smsKey", smsKey)
            put("nonce", nonce)
            put("signature", XimalayaCrypto.webSign(values))
        }
        val raw = execute(h5Post("h5/login/quick/v2", cookie, body), cookie, "登录失败")
        ensureOk(raw.obj, "登录失败")
        return XimalayaH5Login(raw.cookie)
    }

    // ---- APK 登录（APK 9.5.1.3 协议短信；身份是 uid/token）-------------------

    suspend fun apkNonce(deviceId: String): String {
        val raw = execute(apkRequest("mobile/nonce/${System.currentTimeMillis()}", deviceId, null), "", "获取 nonce 失败")
        ensureOk(raw.obj, "获取 nonce 失败")
        val nonce = raw.obj.text("nonce").ifBlank { raw.obj.text("data") }
        if (nonce.isBlank()) throw XimalayaLoginException("获取 nonce 失败：响应缺少 nonce")
        return nonce
    }

    suspend fun apkSendSms(
        deviceId: String,
        mobileEncrypted: String,
        nonce: String,
        fdsOtp: String,
    ) {
        val values = mapOf(
            "mobile" to mobileEncrypted,
            "sendType" to "1",
            "biz" to "1",
            "nonce" to nonce,
            "fdsOtp" to fdsOtp,
        )
        val body = buildJsonObject {
            put("mobile", mobileEncrypted)
            put("sendType", "1")
            put("biz", "1")
            put("nonce", nonce)
            put("fdsOtp", fdsOtp)
            put("signature", XimalayaCrypto.apkSign(values))
        }
        val raw = execute(apkRequest("mobile/sms/v3/send", deviceId, body), "", "发送验证码失败")
        ensureOk(raw.obj, "发送验证码失败")
    }

    suspend fun apkVerify(
        deviceId: String,
        mobileEncrypted: String,
        code: String,
        nonce: String,
    ): String {
        val values = mapOf(
            "mobile" to mobileEncrypted,
            "code" to code,
            "nonce" to nonce,
        )
        val body = buildJsonObject {
            put("mobile", mobileEncrypted)
            put("code", code)
            put("nonce", nonce)
            put("signature", XimalayaCrypto.apkSign(values))
        }
        val raw = execute(apkRequest("mobile/sms/v2/verify", deviceId, body), "", "验证码校验失败")
        ensureOk(raw.obj, "验证码校验失败")
        val key = raw.obj.text("bizKey").ifBlank { raw.obj.text("smsKey") }
        if (key.isBlank()) throw XimalayaLoginException("验证码校验失败：响应缺少 smsKey")
        return key
    }

    suspend fun apkLogin(
        deviceId: String,
        mobileEncrypted: String,
        smsKey: String,
        nonce: String,
    ): XimalayaApkAuth {
        val values = mapOf(
            "mobile" to mobileEncrypted,
            "smsKey" to smsKey,
            "nonce" to nonce,
        )
        val body = buildJsonObject {
            put("mobile", mobileEncrypted)
            put("smsKey", smsKey)
            put("nonce", nonce)
            put("signature", XimalayaCrypto.apkSign(values))
        }
        val raw = execute(apkRequest("mobile/login/quick/v2", deviceId, body), "", "登录失败")
        ensureOk(raw.obj, "登录失败")
        val data = raw.obj["data"] as? JsonObject
        val uid = raw.obj.text("uid").ifBlank { data?.text("uid").orEmpty() }
        val token = raw.obj.text("token").ifBlank { data?.text("token").orEmpty() }
        if (uid.isBlank() || !uid.all { it.isDigit() } || token.isBlank()) {
            throw XimalayaLoginException("登录响应缺少有效 uid/token")
        }
        return XimalayaApkAuth(uid, token)
    }

    // ---- 账号信息（www 网页接口；不是内容/下载 API）---------------------------

    suspend fun fetchWebProfile(cookie: String): XimalayaProfile =
        fetchProfile(cookie, "获取喜马拉雅账号信息失败")

    suspend fun fetchApkProfile(deviceId: String, uid: String, token: String): XimalayaProfile =
        fetchProfile(apkCookie(deviceId) + "1&_token=$uid&$token;", "获取喜马拉雅账号信息失败")

    private suspend fun fetchProfile(cookieHeader: String, fallback: String): XimalayaProfile {
        val request = Request.Builder()
            .url("https://www.ximalaya.com/revision/my/getCurrentUserInfo")
            .header("User-Agent", WEB_UA)
            .header("Accept", "application/json, text/plain, */*")
            .header("Referer", "https://www.ximalaya.com/")
            .apply { if (cookieHeader.isNotBlank()) header("Cookie", cookieHeader) }
            .get()
            .build()
        val raw = execute(request, "", fallback)
        val ret = raw.obj.intValue("ret")
        if (ret != 200 && ret != 0) {
            throw XimalayaLoginException(raw.obj.text("msg").ifBlank { fallback }, ret)
        }
        val data = raw.obj["data"] as? JsonObject
            ?: throw XimalayaLoginException("$fallback：响应缺少 data")
        android.util.Log.d("mMusic", "ximalaya profile ret=$ret keys=${data.keys}")
        val uid = data.text("currentUserUid")
            .ifBlank { raw.obj.text("uid") }
            .ifBlank { data.text("uid") }
            .ifBlank { data.text("userId") }
            .ifBlank { data.text("id") }
        val nickname = data.text("nickname")
            .ifBlank { data.text("nickName") }
            .ifBlank { data.text("userName") }
            .ifBlank { data.text("name") }
        val avatar = data.text("avatar")
            .ifBlank { data.text("avatarUrl") }
            .ifBlank { data.text("logoPic") }
            .ifBlank { data.text("cover") }
        return XimalayaProfile(uid, nickname, normalizeAvatar(avatar))
    }

    private fun normalizeAvatar(raw: String): String {
        if (raw.isBlank()) return ""
        return when {
            raw.startsWith("//") -> "https:$raw"
            raw.startsWith("/") -> "https://www.ximalaya.com$raw"
            else -> raw
        }
    }

    // ---- 请求/解析 ----------------------------------------------------------

    private data class RawResponse(val obj: JsonObject, val cookie: String)

    private suspend fun execute(request: Request, baseCookie: String, fallback: String): RawResponse =
        withContext(Dispatchers.IO) {
            val response = try {
                client.newCall(request).execute()
            } catch (e: IOException) {
                throw XimalayaLoginException("连接喜马拉雅失败：${e.message ?: "请检查网络"}")
            }
            response.use { resp ->
                val body = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                if (!resp.isSuccessful) {
                    val message = obj?.text("msg")?.takeIf { it.isNotBlank() }
                    throw XimalayaLoginException(message ?: "$fallback（HTTP ${resp.code}）", obj?.intValue("ret"))
                }
                if (obj == null) throw XimalayaLoginException("$fallback：喜马拉雅返回格式异常")
                val cookie = mergeCookie(baseCookie, resp.headers("Set-Cookie"))
                RawResponse(obj, cookie)
            }
        }

    private fun ensureOk(obj: JsonObject, fallback: String) {
        val ret = obj.intValue("ret")
        if (ret != 0) {
            throw XimalayaLoginException(obj.text("msg").ifBlank { fallback }, ret)
        }
    }

    private fun mergeCookie(base: String, setCookies: List<String>): String {
        if (setCookies.isEmpty()) return base
        return CookieUtils.merge(base, setCookies)
    }

    private fun webGet(path: String, cookie: String): Request {
        val builder = Request.Builder()
            .url(PASSPORT_BASE + path)
            .header("User-Agent", WEB_UA)
            .header("Accept", "application/json, text/plain, */*")
        if (cookie.isNotBlank()) builder.header("Cookie", cookie)
        return builder.get().build()
    }

    private fun h5Get(path: String, cookie: String): Request {
        val builder = Request.Builder()
            .url(PASSPORT_BASE + path)
            .header("User-Agent", WEB_UA)
            .header("Accept", "application/json, text/plain, */*")
            .header("Origin", "https://passport.ximalaya.com")
            .header("Referer", "https://passport.ximalaya.com/page/m/login")
        if (cookie.isNotBlank()) builder.header("Cookie", cookie)
        return builder.get().build()
    }

    private fun h5Post(path: String, cookie: String, payload: JsonObject): Request {
        val builder = Request.Builder()
            .url(PASSPORT_BASE + path)
            .header("User-Agent", WEB_UA)
            .header("Accept", "application/json, text/plain, */*")
            .header("Origin", "https://passport.ximalaya.com")
            .header("Referer", "https://passport.ximalaya.com/page/m/login")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
        if (cookie.isNotBlank()) builder.header("Cookie", cookie)
        return builder.build()
    }

    private fun apkRequest(
        path: String,
        deviceId: String,
        payload: JsonObject?,
    ): Request {
        val builder = Request.Builder()
            .url(PASSPORT_BASE + path)
            .header("User-Agent", APK_UA)
            .header("Cookie", apkCookie(deviceId))
            .header("Cookie2", "\$version=1")
            .header("Accept", "application/json, text/plain, */*")
        if (payload != null) {
            builder.post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
        }
        return builder.build()
    }

    private fun apkCookie(deviceId: String): String =
        "1&_device=android&$deviceId&9.5.1;channel=and-d10;" +
            "impl=com.ximalaya.ting.android;qimei36=;osversion=31;" +
            "device_model=M2102J2SC;XIM=;net-mode=WIFI;manufacturer=Xiaomi;"

    private fun JsonObject.text(name: String): String =
        (this[name] as? JsonPrimitive)?.let { p -> runCatching { p.content }.getOrNull() }.orEmpty()

    private fun JsonObject.intValue(name: String): Int = text(name).toIntOrNull() ?: -1

    companion object {
        private const val PASSPORT_BASE = "https://passport.ximalaya.com/"
        private const val WEB_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/126.0.0.0 Mobile Safari/537.36"
        private const val APK_UA = "ting_9.5.1(M2102J2SC,Android31)"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}
