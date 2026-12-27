package cn.mmusic.app.data.api

import cn.mmusic.app.data.model.SimpleCodeResponse
import cn.mmusic.app.data.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class LikeListResponse(val code: Int = 0, val ids: List<Long> = emptyList())

@Serializable
private data class SongsResponse(val code: Int = 0, val songs: List<Track> = emptyList())

class LikeRepository(private val client: NeteaseClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    suspend fun likedIds(uid: Long): Set<Long> = apiRunCatching {
        json.decodeFromString<LikeListResponse>(
            client.get("/likelist", mapOf("uid" to uid.toString())),
        ).ids.toSet()
    }.getOrDefault(emptySet())

    suspend fun songs(ids: List<Long>): List<Track> {
        if (ids.isEmpty()) return emptyList()
        return ids.chunked(200).flatMap { chunk ->
            apiRunCatching {
                json.decodeFromString<SongsResponse>(
                    client.get("/song/detail", mapOf("ids" to chunk.joinToString(","))),
                ).songs
            }.getOrDefault(emptyList())
        }
    }

    /** 喜欢 / 取消喜欢 */
    suspend fun like(songId: Long, like: Boolean): Result<Unit> = apiRunCatching {
        val resp = json.decodeFromString<SimpleCodeResponse>(
            client.get("/like", mapOf("id" to songId.toString(), "like" to like.toString())),
        )
        if (resp.code != 200) error(resp.message ?: resp.msg ?: "操作失败(${resp.code})")
    }
}

/** 全局"我喜欢的音乐"状态，红心各处共用 */
object LikedStore {
    private val repo by lazy { LikeRepository(NeteaseClient(CookieStoreHolder.cookies)) }

    private val _ids = MutableStateFlow<Set<Long>>(emptySet())
    val ids: StateFlow<Set<Long>> = _ids

    private var uid: Long = 0

    fun init(uid: Long) {
        if (uid > 0 && uid != this.uid) {
            this.uid = uid
        }
    }

    fun isLiked(songId: Long): Boolean = _ids.value.contains(songId)

    suspend fun refresh() {
        if (uid <= 0) return
        _ids.value = repo.likedIds(uid)
    }

    suspend fun toggle(songId: Long): Result<Boolean> {
        val target = !isLiked(songId)
        return repo.like(songId, target).map {
            _ids.value = if (target) _ids.value + songId else _ids.value - songId
            target
        }
    }

    suspend fun songs(): List<Track> = repo.songs(_ids.value.toList())
}

/** 让 LikedStore 能拿到 cookie 存储（由 AppRoot 初始化时注入） */
object CookieStoreHolder {
    lateinit var cookies: CookieStore
    fun init(store: CookieStore) {
        cookies = store
    }
}
