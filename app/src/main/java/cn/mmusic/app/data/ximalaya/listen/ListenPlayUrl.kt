package cn.mmusic.app.data.ximalaya.listen

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import java.util.Base64

/**
 * 喜马拉雅 baseInfo 播放地址解析（R-463）。
 *
 * baseInfo 的 `trackInfo.playUrlList[].url` 不是明文，而是 AES-ECB/PKCS7 加密后做
 * URL-safe Base64 的密文；key 与旧 web2app 的 `ss.js` 一致（16 字节 hex）。
 * 这里不依赖 Android API，便于 JVM 单测。
 */
internal object ListenPlayUrl {
    private const val KEY_HEX = "aaad3e4fd540b0f79dca95606e72bf93"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    /** 解析 baseInfo 响应：成功返回第一个可解密且为 http(s) 的播放地址；失败抛 ListenApiException。 */
    fun parse(body: String): String {
        val root = runCatching {
            json.parseToJsonElement(body) as? JsonObject
        }.getOrNull() ?: throw ListenApiException("播放地址响应格式错误")
        val ret = root["ret"]?.toString()?.trim('"')?.toIntOrNull() ?: -1
        val msg = root["msg"]?.toString()?.trim('"').orEmpty()
        if (ret != 0 && ret != 200) {
            throw ListenApiException(msg.ifBlank { "获取播放地址失败（$ret）" })
        }
        val trackInfo = root["trackInfo"] as? JsonObject
            ?: throw ListenApiException("播放地址响应缺少 trackInfo")
        val urls = (trackInfo["playUrlList"] as? JsonArray).orEmpty()
        for (item in urls) {
            val obj = item as? JsonObject ?: continue
            val cipherText = obj["url"]?.asString().orEmpty()
            if (cipherText.isBlank()) continue
            val url = runCatching { decrypt(cipherText) }.getOrNull().orEmpty()
            if (url.startsWith("http://") || url.startsWith("https://")) return url
        }
        throw ListenApiException("未找到可用的播放地址")
    }

    /** AES-ECB + PKCS5/PKCS7，URL-safe Base64（可省略 padding）。 */
    internal fun decrypt(cipherText: String): String {
        val trimmed = cipherText.trim()
        val padded = trimmed + "=".repeat((4 - trimmed.length % 4) % 4)
        val bytes = Base64.getUrlDecoder().decode(padded)
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(hexToBytes(KEY_HEX), "AES"))
        return String(cipher.doFinal(bytes), Charsets.UTF_8)
    }

    private fun hexToBytes(hex: String): ByteArray =
        ByteArray(hex.length / 2) { i ->
            hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }

    private fun JsonElement.asString(): String = when (this) {
        is kotlinx.serialization.json.JsonPrimitive -> content
        else -> ""
    }
}
