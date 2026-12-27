package cn.mmusic.app.data.maccms

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Maccms10 登录接口（站点 https://mv.6deng.cn:7443） */
class MaccmsAuthApi(context: Context) {
    companion object {
        val BASE: String get() = cn.mmusic.app.data.config.AppConfig.movieBaseUrl
        const val DEFAULT_PASSWORD = "111111"
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    internal val cookieJar = MaccmsCookieJar(context)
    private val client = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    fun hasSession(): Boolean = cookieJar.hasSession()

    fun clearSession() = cookieJar.clear()

    suspend fun login(phone: String, password: String): MaccmsLoginResponse = withContext(Dispatchers.IO) {
        val body = post("/index.php/user/login", mapOf("user_name" to phone, "user_pwd" to password))
        val r = json.decodeFromString(MaccmsLoginResponse.serializer(), body)
        android.util.Log.d("mMusic", "maccms login code=${r.code} msg=${r.msg} session=${cookieJar.hasSession()}")
        r
    }

    suspend fun register(phone: String): MaccmsLoginResponse = withContext(Dispatchers.IO) {
        val body = post(
            "/index.php/user/reg",
            mapOf(
                "user_name" to phone,
                "user_pwd" to DEFAULT_PASSWORD,
                "user_pwd2" to DEFAULT_PASSWORD,
            ),
        )
        json.decodeFromString(MaccmsLoginResponse.serializer(), body)
    }

    suspend fun appinfo(): MaccmsAppInfoResponse = withContext(Dispatchers.IO) {
        val body = get("/index.php/user/appinfo")
        val r = json.decodeFromString(MaccmsAppInfoResponse.serializer(), body)
        android.util.Log.d("mMusic", "maccms appinfo code=${r.code} msg=${r.msg} user=${r.data?.user_id} session=${cookieJar.hasSession()}")
        r
    }

    suspend fun changePassword(old: String, new: String, confirm: String): MaccmsSimpleResponse =
        withContext(Dispatchers.IO) {
            val body = post(
                "/index.php/user/change_password",
                mapOf("old_password" to old, "new_password" to new, "new_password2" to confirm),
            )
            json.decodeFromString(MaccmsSimpleResponse.serializer(), body)
        }

    suspend fun bindNetease(uid: Long): MaccmsSimpleResponse = withContext(Dispatchers.IO) {
        val body = post("/index.php/user/bind_netease", mapOf("netease_uid" to uid.toString()))
        json.decodeFromString(MaccmsSimpleResponse.serializer(), body)
    }

    suspend fun unbindNetease(): MaccmsSimpleResponse = withContext(Dispatchers.IO) {
        val body = post("/index.php/user/unbind_netease", emptyMap())
        json.decodeFromString(MaccmsSimpleResponse.serializer(), body)
    }

    suspend fun logout(): MaccmsSimpleResponse = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(BASE + "/index.php/user/logout")
            .header("X-Requested-With", "XMLHttpRequest")
            .post(FormBody.Builder().build())
            .build()
        val body = client.newCall(req).execute().use { it.body?.string().orEmpty() }
        cookieJar.clear()
        runCatching { json.decodeFromString(MaccmsSimpleResponse.serializer(), body) }
            .getOrDefault(MaccmsSimpleResponse(1, "已退出"))
    }

    private fun post(path: String, params: Map<String, String>): String {
        val form = FormBody.Builder().apply { params.forEach { (k, v) -> add(k, v) } }.build()
        val req = Request.Builder()
            .url(BASE + path)
            .header("X-Requested-With", "XMLHttpRequest")
            .post(form)
            .build()
        return client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw MaccmsException(resp.code, "HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
    }

    private fun get(path: String): String {
        val req = Request.Builder()
            .url(BASE + path)
            .header("X-Requested-With", "XMLHttpRequest")
            .get()
            .build()
        return client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw MaccmsException(resp.code, "HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
    }
}
