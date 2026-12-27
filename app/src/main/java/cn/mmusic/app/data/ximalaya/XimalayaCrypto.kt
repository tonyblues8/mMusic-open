package cn.mmusic.app.data.ximalaya

import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * 喜马拉雅登录用到的标准密码学：SHA-1 签名 + RSA/PKCS#1 v1.5 手机号加密。
 *
 * 协议常量与签名规则来自 docs/DESIGN-XIMALAYA-LOGIN.md（用户 2026-12-18 确认）。
 * 只用 JDK 标准库，不依赖 Android API，方便 JVM 单测直接核对参考向量。
 */
object XimalayaCrypto {
    /** 验证码登录（H5）的 GeeTest captcha_id */
    const val H5_CAPTCHA_ID = "4f9ca589ee31bd384760d8d1cec5c675"

    /** APK 9.5.1.3 登录的 GeeTest captcha_id */
    const val APK_CAPTCHA_ID = "3723312ce42a04b5c0b40e605a882037"

    const val WEB_SALT =
        "WEB-V1-PRODUCT-E7768904917C4154A925FBE1A3848BC3E84E2C7770744E56AFBC9600C267891F"
    const val APK_SALT =
        "PRODUCT-7D74899B338B4F348E2383970CC09991E8E8D8F2BC744EF0BEE94D76D718C089"
    const val APK_SIGN_PREFIX = "MOBILE-V1-"

    private const val RSA_MODULUS_HEX =
        "9585a4773abeecb949701d49762f2dfab9599ba19dfe1e1a2fa200e32e0444f426da528912" +
            "d9ea8669515f6f1014c454e1343b97abf7c10fe49d520a6999c66b230e0730c3f802d136a8" +
            "92501ff2b13d699b5c7ecbbfef428ac36d3d83a5bd627f18746a7fdc774c12a38de2760a3b" +
            "95c653c10d7eb7f84722976251f649556b"
    private const val RSA_EXPONENT = 65537
    private const val RSA_KEY_BYTES = 128
    private val RSA_MODULUS = BigInteger(RSA_MODULUS_HEX, 16)
    private val random = SecureRandom()

    fun sha1Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(text.toByteArray(Charsets.UTF_8))
        return buildString(digest.size * 2) {
            digest.forEach { append("%02x".format(it.toInt() and 0xff)) }
        }
    }

    /**
     * 验证码登录（H5）签名：keys 按首字符排序（与官方 bundle 的 charCodeAt(0) 一致），
     * 拼 `k=v&k=v`，末尾 `&WEB_SALT`，整体大写后取 SHA-1 小写 hex。
     */
    fun webSign(values: Map<String, String>): String {
        val keys = values.keys.sortedBy { it.firstOrNull()?.code ?: 0 }
        val query = keys.joinToString("&") { key ->
            "$key=${requireNonEmpty(values, key)}"
        }
        return sha1Hex((query + "&" + WEB_SALT).uppercase())
    }

    /**
     * APK 9.5.1.3 签名：keys 排序，拼 `k=v&`（带尾 &），整体大写后接
     * `MOBILE-V1-` 和产品盐，取 SHA-1 小写 hex。
     */
    fun apkSign(values: Map<String, String>): String {
        val canonical = buildString {
            values.keys.sorted().forEach { key ->
                append(key).append('=').append(requireNonEmpty(values, key)).append('&')
            }
        }.uppercase()
        return sha1Hex(canonical + APK_SIGN_PREFIX + APK_SALT)
    }

    /** 手机号 RSA 加密（RSA/ECB/PKCS1Padding 等价实现，标准 Base64）。 */
    fun encryptMobile(mobile: String): String {
        require(mobile.isNotEmpty()) { "手机号不能为空" }
        val message = mobile.toByteArray(Charsets.UTF_8)
        require(message.size <= RSA_KEY_BYTES - 11) { "手机号过长" }
        val padding = ByteArray(RSA_KEY_BYTES - 3 - message.size)
        var filled = 0
        val one = ByteArray(1)
        while (filled < padding.size) {
            random.nextBytes(one)
            if (one[0] != 0.toByte()) padding[filled++] = one[0]
        }
        return encryptMobile(mobile, padding)
    }

    /** 仅供单测用固定非零填充核对参考向量；业务代码用随机填充。 */
    internal fun encryptMobile(mobile: String, padding: ByteArray): String {
        val message = mobile.toByteArray(Charsets.UTF_8)
        require(mobile.isNotEmpty()) { "手机号不能为空" }
        require(message.size <= RSA_KEY_BYTES - 11) { "手机号过长" }
        require(padding.size == RSA_KEY_BYTES - 3 - message.size) { "PKCS#1 填充长度不匹配" }
        require(padding.none { it == 0.toByte() }) { "PKCS#1 填充不能包含 0x00" }
        val block = ByteArray(RSA_KEY_BYTES)
        block[0] = 0
        block[1] = 2
        padding.copyInto(block, destinationOffset = 2)
        block[2 + padding.size] = 0
        message.copyInto(block, destinationOffset = 3 + padding.size)
        val encrypted = BigInteger(1, block).modPow(
            BigInteger.valueOf(RSA_EXPONENT.toLong()),
            RSA_MODULUS,
        ).toByteArray()
        val body = if (encrypted.size > RSA_KEY_BYTES) {
            encrypted.copyOfRange(encrypted.size - RSA_KEY_BYTES, encrypted.size)
        } else {
            encrypted
        }
        val out = ByteArray(RSA_KEY_BYTES)
        body.copyInto(out, destinationOffset = RSA_KEY_BYTES - body.size)
        return Base64.getEncoder().encodeToString(out)
    }

    private fun requireNonEmpty(values: Map<String, String>, key: String): String {
        val value = values.getValue(key)
        require(value.isNotEmpty()) { "签名参数 $key 不能为空" }
        return value
    }
}
