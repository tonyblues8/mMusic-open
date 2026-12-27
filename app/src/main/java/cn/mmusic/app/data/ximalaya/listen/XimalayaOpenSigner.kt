package cn.mmusic.app.data.ximalaya.listen

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * 喜马拉雅开放 API 的签名（参考 web2app `common.php::XmlycreateSig/createUrl`）。
 *
 * 算法：参数按 key 排序 → `k=v&...` → 标准 Base64 → HMAC-SHA1(secret, raw) → MD5 hex；
 * 请求 URL = `https://api.ximalaya.com` + path + 排序后的参数 + `&sig=<hex>`。
 * 只用于评论/相关专辑等仍使用 `api.ximalaya.com` 的公开接口；不调用旧 PHP。
 */
internal object XimalayaOpenSigner {
    const val APP_KEY = "1f8e49332970cf1aa9447de43b1c3af6"
    private const val APP_SECRET = "3d42635342087cbd445fadf1427a7152"
    private const val DEVICE_ID = "e21b28fa-cbdc-4770-9a46-4cc6db9f5dc2"
    private val random = SecureRandom()
    private const val NONCE_CHARS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"

    /** 纯签名，供单测核对 common.php 算法。 */
    fun sign(values: Map<String, String>): String {
        val canonical = values.keys.sorted().joinToString("&") { key ->
            "$key=${values.getValue(key)}"
        }
        val base64 = Base64.getEncoder().encodeToString(canonical.toByteArray(Charsets.UTF_8))
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(APP_SECRET.toByteArray(Charsets.UTF_8), "HmacSHA1"))
        val hmac = mac.doFinal(base64.toByteArray(Charsets.UTF_8))
        return MessageDigest.getInstance("MD5").digest(hmac).joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    /** 生成带默认公共参数与签名的完整 query（不包含前导 `?`）。 */
    fun signedQuery(
        params: Map<String, String>,
        nowMs: Long = System.currentTimeMillis(),
        nonce: String = randomNonce(),
    ): String {
        val all = LinkedHashMap<String, String>()
        all.putAll(params)
        all["device_id"] = DEVICE_ID
        all["app_key"] = APP_KEY
        all["client_os_type"] = "3"
        all["device_id_type"] = "OAID"
        all["server_api_version"] = "1.5.1"
        all["nonce"] = nonce
        all["timestamp"] = nowMs.toString()
        val signature = sign(all)
        // 参数值均为数字、短横线、UUID 或简单英文；与 common.php 相同，不做额外编码。
        return all.keys.sorted().joinToString("&") { key ->
            "$key=${all.getValue(key)}"
        } + "&sig=$signature"
    }

    private fun randomNonce(): String = buildString(18) {
        repeat(18) { append(NONCE_CHARS[random.nextInt(NONCE_CHARS.length)]) }
    }
}
