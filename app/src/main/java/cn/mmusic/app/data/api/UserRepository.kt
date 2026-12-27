package cn.mmusic.app.data.api

import android.util.Log
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Serializable
data class LoginStatusResponse(val code: Int = 0, val data: LoginStatusData? = null)

@Serializable
data class LoginStatusData(val code: Int = 0, val account: AccountInfo? = null, val profile: Profile? = null)

@Serializable
data class AccountInfo(val id: Long = 0, val anonimousUser: Boolean = true)

@Serializable
data class Profile(
    val userId: Long = 0,
    val nickname: String? = null,
    val avatarUrl: String? = null,
    val backgroundUrl: String? = null,
)

class UserRepository(private val client: NeteaseClient, private val cookies: CookieStore) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    @kotlinx.serialization.Serializable
    data class UserDetail(
        val userId: Long = 0,
        val nickname: String = "",
        val avatarUrl: String? = null,
        val signature: String? = null,
        val playlistCount: Int = 0,
        val followeds: Int = 0,
        val follows: Int = 0,
    )

    private @kotlinx.serialization.Serializable
    data class UserDetailResponse(val code: Int = 0, val profile: UserDetail? = null)

    private @kotlinx.serialization.Serializable
    data class UserPlaylistResponse(val more: Boolean = false, val playlist: List<cn.mmusic.app.data.model.CardItem> = emptyList())

    /** 每日签到（/daily_signin，type=0 安卓端） */
    suspend fun dailySignIn(): Boolean = apiRunCatching {
        val code = json.parseToJsonElement(
            client.get("/daily_signin", mapOf("type" to "0")),
        ).jsonObject["code"]?.jsonPrimitive?.content
        code == "200"
    }.getOrDefault(false)

    suspend fun detail(uid: Long): UserDetail? = apiRunCatching {
        json.decodeFromString<UserDetailResponse>(client.get("/user/detail", mapOf("uid" to uid.toString()))).profile
    }.getOrNull()

    suspend fun playlists(uid: Long, limit: Int = 30, offset: Int = 0): Pair<List<cn.mmusic.app.data.model.CardItem>, Boolean> =
        apiRunCatching {
            val r = json.decodeFromString<UserPlaylistResponse>(
                client.get("/user/playlist", mapOf("uid" to uid.toString(), "limit" to limit.toString(), "offset" to offset.toString())),
            )
            r.playlist to r.more
        }.getOrDefault(emptyList<cn.mmusic.app.data.model.CardItem>() to false)

    /** 用本地 cookie 问服务端"我是谁"。抛异常=网络/解析问题；返回 null=确实未登录 */
    suspend fun currentProfile(): Profile? {
        val body = client.get("/login/status")
        Log.d("mMusic", "login/status: " + body.take(400))
        val resp = json.decodeFromString<LoginStatusResponse>(body)
        return resp.data?.profile
    }

    fun logout() = cookies.clear()
}
