package cn.mmusic.app.data.api

import cn.mmusic.app.data.model.AdResponse
import cn.mmusic.app.data.model.CheckTokenResponse
import cn.mmusic.app.data.model.RightsData
import cn.mmusic.app.data.model.RightsResponse
import cn.mmusic.app.data.model.SimpleCodeResponse
import kotlinx.serialization.json.Json

/**
 * 免费听 VIP 权益。流程来自服务端 public/free_listen.html：
 * ① /register/checktoken/v3 拿 token
 * ② /ad/get 拿 reqId（看广告凭证）
 * ③ /ad/listening/rights/gain 领取
 * ④ /ad/listening/rights 查剩余时长
 */
class FreeListenRepository(private val client: NeteaseClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    suspend fun registerToken(): String? =
        apiRunCatching {
            json.decodeFromString<CheckTokenResponse>(
                client.get("/register/checktoken/v3", mapOf("refresh" to "1")),
            ).token
        }.getOrNull()

    /** 返回 reqId；失败抛异常，消息用服务端原文 */
    suspend fun requestAd(): String {
        val body = client.get("/ad/get", mapOf("type_ids" to "[\"400002_0\"]"))
        val resp = json.decodeFromString<AdResponse>(body)
        val reqId = resp.extra?.reqId
        if (reqId.isNullOrBlank()) {
            error(resp.message ?: "没拿到广告凭证")
        }
        return reqId
    }

    suspend fun gain(): Result<Unit> = apiRunCatching {
        val resp = json.decodeFromString<SimpleCodeResponse>(client.get("/ad/listening/rights/gain"))
        if (resp.code != 200) error(resp.message ?: resp.msg ?: "领取失败(${resp.code})")
    }

    suspend fun rights(): Result<RightsData?> = apiRunCatching {
        val resp = json.decodeFromString<RightsResponse>(client.get("/ad/listening/rights"))
        if (resp.code != 200) error(resp.message ?: "查询失败(${resp.code})")
        resp.data
    }
}
