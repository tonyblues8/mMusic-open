package cn.mmusic.app.data.api

import cn.mmusic.app.data.model.BannerItem
import cn.mmusic.app.data.model.BannerResponse
import cn.mmusic.app.data.model.BannerV3Response
import cn.mmusic.app.data.model.DailySongsResponse
import cn.mmusic.app.data.model.CardItem
import cn.mmusic.app.data.model.NewsongItem
import cn.mmusic.app.data.model.NewsongResponse
import cn.mmusic.app.data.model.PersonalizedResponse
import cn.mmusic.app.data.model.Track
import kotlinx.serialization.json.Json

@kotlinx.serialization.Serializable
private data class FmResponse(val code: Int = 0, val data: List<Track> = emptyList())

class DiscoverRepository(private val client: NeteaseClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    /** 首页轮播：优先新版 /banner/v3（v9.6.13 客户端在用的数据），失败回退旧 /banner */
    suspend fun banners(): List<BannerItem> {
        val v3 = apiRunCatching {
            json.decodeFromString<BannerV3Response>(
                client.get("/banner/v3", mapOf("clientType" to "android")),
            ).banners
        }.getOrDefault(emptyList())
        if (v3.isNotEmpty()) return v3.map { it.toBannerItem() }
        return apiRunCatching {
            json.decodeFromString<BannerResponse>(client.get("/banner", mapOf("type" to "0"))).banners
        }.getOrDefault(emptyList())
    }

    /** 每日推荐（v1，匿名也有内容） */
    suspend fun dailySongs(): List<Track> = apiRunCatching {
        json.decodeFromString<DailySongsResponse>(client.get("/recommend/songs/v1"))
            .data?.dailySongs.orEmpty()
    }.getOrDefault(emptyList())

    suspend fun personalized(limit: Int = 12): List<CardItem> =
        json.decodeFromString<PersonalizedResponse>(
            client.get("/personalized", mapOf("limit" to limit.toString())),
        ).result

    suspend fun personalFm(): List<Track> =
        apiRunCatching {
            json.decodeFromString<FmResponse>(client.get("/personal_fm")).data
        }.getOrDefault(emptyList())

    suspend fun newSongs(limit: Int = 12): List<NewsongItem> =
        json.decodeFromString<NewsongResponse>(
            client.get("/personalized/newsong", mapOf("limit" to limit.toString())),
        ).result
}
