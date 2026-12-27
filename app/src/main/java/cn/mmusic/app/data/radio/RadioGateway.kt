package cn.mmusic.app.data.radio

import java.net.URLEncoder
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * R-616：全球电台 https 网关。
 *
 * Radio Browser 的 http:// 电台流不能直接在关闭 cleartext 的 App 上播放；
 * 宿主机 Nginx 8444 + 本地 uuid 白名单 relay 提供:
 *   https://mv.6deng.cn:8444/radio.php?uuid=<stationuuid>
 *
 * R-620 起 http:// 与 https:// 电台都改写到 uuid+token 网关（https 目标由 relay
 * 的 DNS-pinned TLS 连接获取）；不登录 mMusic 就无法拿到 token。客户端不发送
 * 原始 url；stationuuid 为空时维持原地址（避免错误改写成无效请求）。
 */
object RadioGateway {
    const val BASE = "https://mv.6deng.cn:8444/radio.php?uuid="
    /** R-630：在当前 token 到期前 90 秒就换新，避免 HLS 刷新撞 401 造成 25–30 秒空窗。 */
    const val TOKEN_REFRESH_MARGIN_SECONDS = 90L

    // R-620：不只是 http 台。https 台也走同一个 uuid+token 网关，否则服务端无法控制
    // 「未登录 mMusic 账号不得听全球电台」。https 目标由 relay 的 _request_pinned 直接连。
    fun needsGateway(station: RadioStation): Boolean =
        (station.streamUrl.startsWith("http://", ignoreCase = true) ||
            station.streamUrl.startsWith("https://", ignoreCase = true)) &&
            station.stationUuid.isNotBlank()

    /** R-620：电台要在 uuid 后再带短期 HMAC token（http/https 都一样）。 */
    fun playableUrl(station: RadioStation, token: String = ""): String {
        val raw = station.streamUrl
        if (!raw.startsWith("http://", ignoreCase = true) &&
            !raw.startsWith("https://", ignoreCase = true)
        ) return raw
        val uuid = station.stationUuid.trim()
        if (uuid.isEmpty()) return raw
        return BASE + URLEncoder.encode(uuid, "UTF-8") +
            "&token=" + URLEncoder.encode(token, "UTF-8")
    }

    private val tokenJson = Json { isLenient = true; ignoreUnknownKeys = true }
    private val tokenParam = Regex("([?&]token=)([^&]*)")

    /** token = base64url(JSON{u,s,e}) + "." + hex；e 是秒级 Unix 时间。坏 token/无 token 返回 null。 */
    internal fun tokenExpirySeconds(token: String?): Long? {
        val payload = token?.substringBefore('.', "")?.takeIf { it.isNotBlank() } ?: return null
        return runCatching {
            val bytes = Base64.getUrlDecoder().decode(payload)
            tokenJson.parseToJsonElement(bytes.decodeToString())
                .jsonObject["e"]?.jsonPrimitive?.longOrNull
        }.getOrNull()
    }

    internal fun tokenNeedsRefresh(token: String?, nowSeconds: Long): Boolean {
        val exp = tokenExpirySeconds(token) ?: return true
        return exp - nowSeconds <= TOKEN_REFRESH_MARGIN_SECONDS
    }

    /** 只替换 URL 的 token 查询参数；保留 uuid、sub、其他 query 和顺序。无则追加。 */
    internal fun withToken(url: String, token: String): String {
        val encoded = URLEncoder.encode(token, "UTF-8")
        val match = tokenParam.find(url)
        if (match != null) {
            return url.substring(0, match.range.first) + match.groupValues[1] + encoded +
                url.substring(match.range.last + 1)
        }
        return url + (if (url.contains('?')) "&" else "?") + "token=" + encoded
    }
}
