package cn.mmusic.app.data.config

import android.content.Context
import cn.mmusic.app.data.config.AppConfig
import cn.mmusic.app.data.maccms.MaccmsCookieJar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

@Serializable
data class SkinCommunityItem(
    val skin_id: Long = 0,
    val manifest_id: String = "",
    val name: String = "",
    val author: String = "",
    val description: String = "",
    val uploader: String = "",
    val version_no: Int = 0,
    val version: Int = 0,
    val file_size: Long = 0,
    val download_count: Int = 0,
    val sha256: String = "",
    val cover_url: String = "",
    val download_url: String = "",
    val is_paid: Int = 0,
    val updated_at: Long = 0,
    val created_at: Long = 0,
)

@Serializable
data class SkinCommunityListData(
    val page: Int = 1,
    val limit: Int = 20,
    val total: Int = 0,
    val items: List<SkinCommunityItem> = emptyList(),
)

@Serializable
data class SkinCommunityMyItem(
    val version_id: Long = 0,
    val skin_id: Long = 0,
    val manifest_id: String = "",
    val name: String = "",
    val author: String = "",
    val description: String = "",
    val version_no: Int = 0,
    val status: Int = 0,
    val review_note: String = "",
    val reviewed_at: Long = 0,
    val created_at: Long = 0,
    val file_size: Long = 0,
    val skin_status: Int = 0,
    val is_current: Boolean = false,
)

@Serializable
data class SkinCommunityMyData(
    val items: List<SkinCommunityMyItem> = emptyList(),
)

@Serializable
data class SkinCommunityUploadData(
    val skin_id: Long = 0,
    val version_id: Long = 0,
    val version_no: Int = 0,
    val status: Int = 0,
)

@Serializable
data class SkinCommunityVersionData(
    val api: Int = 0,
    val payments: Boolean = true,
    val review_required: Boolean = true,
    val max_upload_bytes: Long = 0,
    val license_version: String = "",
)

@Serializable
data class SkinCommunityEnvelope<T>(
    val code: Int = 0,
    val msg: String = "",
    val data: T? = null,
)

@Serializable
data class SkinCommunitySimpleEnvelope(
    val code: Int = 0,
    val msg: String = "",
)

sealed interface SkinCommunityLoad {
    data class Ok(val items: List<SkinCommunityItem>, val total: Int) : SkinCommunityLoad
    data class Error(val message: String) : SkinCommunityLoad
}

sealed interface SkinCommunityMyLoad {
    data class Ok(val items: List<SkinCommunityMyItem>) : SkinCommunityMyLoad
    data class Error(val message: String) : SkinCommunityMyLoad
}

data class SkinCommunityAction(val code: Int, val message: String)

/** 社区皮肤 API（P3④ v1）。复用 Maccms 登录 cookie；写操作带 X-Requested-With。 */
class SkinCommunityApi(context: Context) {
    private val appContext = context.applicationContext
    private val base = AppConfig.movieBaseUrl.trimEnd('/') + "/"
    private val cookieJar = MaccmsCookieJar(appContext)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(300, TimeUnit.SECONDS)
        .build()

    suspend fun loadList(page: Int = 1, limit: Int = 20, query: String = ""): SkinCommunityLoad =
        withContext(Dispatchers.IO) {
            runCatching {
                val q = if (query.isBlank()) "" else "&q=" + java.net.URLEncoder.encode(query, "UTF-8")
                val text = get("index.php/skin/index?page=$page&limit=$limit$q")
                val env = json.decodeFromString(SkinCommunityEnvelope.serializer(SkinCommunityListData.serializer()), text)
                if (env.code != 1 || env.data == null) return@withContext SkinCommunityLoad.Error(env.msg.ifBlank { "加载社区皮肤失败（code=${env.code}）" })
                SkinCommunityLoad.Ok(env.data.items, env.data.total)
            }.getOrElse { SkinCommunityLoad.Error("加载社区皮肤失败：${it.message ?: "网络异常"}") }
        }

    suspend fun loadMy(): SkinCommunityMyLoad = withContext(Dispatchers.IO) {
        runCatching {
            val text = get("index.php/skin/my")
            val env = json.decodeFromString(SkinCommunityEnvelope.serializer(SkinCommunityMyData.serializer()), text)
            if (env.code != 1 || env.data == null) return@withContext SkinCommunityMyLoad.Error(env.msg.ifBlank { "加载我的上传失败（code=${env.code}）" })
            SkinCommunityMyLoad.Ok(env.data.items)
        }.getOrElse { SkinCommunityMyLoad.Error("加载我的上传失败：${it.message ?: "网络异常"}") }
    }

    suspend fun upload(
        packId: String,
        bytes: ByteArray,
        licenseNote: String = "",
    ): SkinCommunityAction = withContext(Dispatchers.IO) {
        runCatching {
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("license_declared", "1")
                .addFormDataPart("license_note", licenseNote)
                .addFormDataPart("file", "$packId.mmskin", bytes.toRequestBody("application/octet-stream".toMediaType()))
                .build()
            val req = Request.Builder()
                .url(base + "index.php/skin/upload")
                .header("X-Requested-With", "XMLHttpRequest")
                .post(body)
                .build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext SkinCommunityAction(resp.code, "上传失败 HTTP ${resp.code}")
                val env = runCatching {
                    json.decodeFromString(SkinCommunitySimpleEnvelope.serializer(), text)
                }.getOrNull()
                SkinCommunityAction(env?.code ?: 0, env?.msg ?: "上传响应格式错误")
            }
        }.getOrElse { SkinCommunityAction(0, "上传失败：${it.message ?: "网络异常"}") }
    }

    suspend fun withdraw(versionId: Long): SkinCommunityAction = withContext(Dispatchers.IO) {
        postSimple("index.php/skin/withdraw", mapOf("version_id" to versionId.toString()))
    }

    suspend fun report(skinId: Long, reason: String): SkinCommunityAction = withContext(Dispatchers.IO) {
        postSimple("index.php/skin/report", mapOf("skin_id" to skinId.toString(), "reason" to reason))
    }

    suspend fun downloadAndImport(
        item: SkinCommunityItem,
        onProgress: (Int) -> Unit = {},
    ): SkinPackImportResult = withContext(Dispatchers.IO) {
        val url = resolveSkinUrl(item.download_url)
            ?: return@withContext SkinPackImportResult(issues = listOf(ConfigIssue("file", "社区下载地址不在 Maccms 皮肤接口下，已拒绝", fatal = true)))
        if (item.sha256.length != 64 || item.file_size <= 0 || item.file_size > SkinPackArchive.MAX_ZIP_BYTES) {
            return@withContext SkinPackImportResult(issues = listOf(ConfigIssue("file", "社区条目的 sha256/size 不合法", fatal = true)))
        }
        runCatching {
            val req = Request.Builder().url(url).header("X-Requested-With", "XMLHttpRequest").get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext SkinPackImportResult(issues = listOf(ConfigIssue("file", "下载失败 HTTP ${resp.code}", fatal = true)))
                }
                val body = resp.body ?: return@withContext SkinPackImportResult(issues = listOf(ConfigIssue("file", "下载内容为空", fatal = true)))
                val total = body.contentLength()
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(64 * 1024)
                var read = 0
                while (true) {
                    val n = body.byteStream().read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    read += n
                    if (read > SkinPackArchive.MAX_ZIP_BYTES) {
                        return@withContext SkinPackImportResult(issues = listOf(ConfigIssue("file", "包超过 40MB，已拒绝", fatal = true)))
                    }
                    if (total > 0) onProgress(((read * 100L) / total).toInt().coerceIn(0, 100))
                }
                val data = out.toByteArray()
                if (data.size.toLong() != item.file_size) {
                    return@withContext SkinPackImportResult(issues = listOf(ConfigIssue("file", "下载大小与社区条目不一致", fatal = true)))
                }
                if (!sha256Hex(data).equals(item.sha256, ignoreCase = true)) {
                    return@withContext SkinPackImportResult(issues = listOf(ConfigIssue("file", "SHA256 校验失败，已拒绝导入", fatal = true)))
                }
                onProgress(100)
                SkinPackStore.importZip(data).let { r ->
                    if (r.ok) r else SkinPackImportResult(issues = r.issues + ConfigIssue("file", "社区包内容校验失败", fatal = true))
                }
            }
        }.getOrElse { SkinPackImportResult(issues = listOf(ConfigIssue("file", "下载/导入失败：${it.message ?: "网络异常"}", fatal = true))) }
    }

    /** 从网页制作器“发送到手机”的 8 位一次性取件码取包；仅当前 Maccms 账号可用。 */
    suspend fun claimDevicePack(rawCode: String, onProgress: (Int) -> Unit = {}): SkinPackImportResult =
        withContext(Dispatchers.IO) {
            val code = rawCode.trim().uppercase().filter { it.isLetterOrDigit() }
            if (code.length != 8) {
                return@withContext SkinPackImportResult(issues = listOf(ConfigIssue("code", "取件码应为 8 位字母/数字", fatal = true)))
            }
            runCatching {
                val form = okhttp3.FormBody.Builder().add("code", code).build()
                val req = Request.Builder()
                    .url(base + "index.php/skin/device_claim")
                    .header("X-Requested-With", "XMLHttpRequest")
                    .post(form)
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext SkinPackImportResult(issues = listOf(ConfigIssue("code", "取件失败 HTTP ${resp.code}", fatal = true)))
                    }
                    val body = resp.body ?: return@withContext SkinPackImportResult(issues = listOf(ConfigIssue("code", "取件响应为空", fatal = true)))
                    val contentType = resp.header("Content-Type").orEmpty()
                    if (contentType.contains("application/json", ignoreCase = true)) {
                        val env = runCatching {
                            json.decodeFromString(SkinCommunitySimpleEnvelope.serializer(), body.string())
                        }.getOrNull()
                        return@withContext SkinPackImportResult(issues = listOf(ConfigIssue("code", env?.msg?.ifBlank { "取件失败" } ?: "取件失败（响应格式错误）", fatal = true)))
                    }
                    val total = body.contentLength()
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(64 * 1024)
                    var read = 0
                    while (true) {
                        val n = body.byteStream().read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        read += n
                        if (read > SkinPackArchive.MAX_ZIP_BYTES) {
                            return@withContext SkinPackImportResult(issues = listOf(ConfigIssue("code", "临时包超过 40MB，已拒绝", fatal = true)))
                        }
                        if (total > 0) onProgress(((read * 100L) / total).toInt().coerceIn(0, 100))
                    }
                    onProgress(100)
                    SkinPackStore.importZip(out.toByteArray()).let { r ->
                        if (r.ok) r else SkinPackImportResult(issues = r.issues + ConfigIssue("code", "网页临时包内容校验失败", fatal = true))
                    }
                }
            }.getOrElse { SkinPackImportResult(issues = listOf(ConfigIssue("code", "取件失败：${it.message ?: "网络异常"}", fatal = true))) }
        }

    fun resolveSkinUrl(path: String): String? {
        val p = path.trim()
        if (p.isEmpty() || p.startsWith("//") || p.contains("://") || !p.startsWith("/")) return null
        return runCatching {
            val b = URI(base)
            val u = b.resolve(p)
            if (u.scheme != "https" || u.host != b.host || u.port != b.port) return null
            if (u.path.isNullOrBlank() || !u.path.startsWith("/index.php/skin/")) return null
            u.toString()
        }.getOrNull()
    }

    fun coverUrl(item: SkinCommunityItem): String? = resolveSkinUrl(item.cover_url)

    private suspend fun postSimple(path: String, params: Map<String, String>): SkinCommunityAction =
        withContext(Dispatchers.IO) {
            runCatching {
                val form = okhttp3.FormBody.Builder().apply { params.forEach { (k, v) -> add(k, v) } }.build()
                val req = Request.Builder().url(base + path).header("X-Requested-With", "XMLHttpRequest").post(form).build()
                client.newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) return@withContext SkinCommunityAction(resp.code, "请求失败 HTTP ${resp.code}")
                    val env = json.decodeFromString(SkinCommunitySimpleEnvelope.serializer(), text)
                    SkinCommunityAction(env.code, env.msg)
                }
            }.getOrElse { SkinCommunityAction(0, it.message ?: "网络异常") }
        }

    private fun get(path: String): String {
        val req = Request.Builder().url(base + path).header("X-Requested-With", "XMLHttpRequest").get().build()
        return client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

