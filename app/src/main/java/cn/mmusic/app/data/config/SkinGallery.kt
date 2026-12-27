package cn.mmusic.app.data.config

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * R-441 P2：官方在线皮肤包。只信任固定官方列表（现有 mv.6deng.cn 服务器），
 * 列表里的下载地址必须是同一源（https + 同 host/port）的相对路径；下载后必须校验 SHA256 与大小才导入。
 * 不做任意 URL 下载、不做用户上传/审核。
 */
@Serializable
data class SkinGalleryIndex(
    val format: Int = 1,
    val updated: String = "",
    val packs: List<SkinGalleryEntry> = emptyList(),
)

@Serializable
data class SkinGalleryEntry(
    val id: String,
    val name: String = "",
    val author: String = "",
    val version: String = "",
    val description: String = "",
    val file: String = "",
    val size: Long = 0,
    val sha256: String = "",
)

sealed interface SkinGalleryLoad {
    data class Ok(val entries: List<SkinGalleryEntry>, val updated: String) : SkinGalleryLoad
    data class Error(val message: String) : SkinGalleryLoad
}

object SkinGallery {
    const val INDEX_URL = "https://mv.6deng.cn:8443/app/mMusic/skins/index.json"
    const val MAKER_URL = "https://mv.6deng.cn:7443/skin-maker.html"
    const val MAX_PACK_BYTES = SkinPackArchive.MAX_ZIP_BYTES

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(300, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** 只允许官方列表源（INDEX_URL 的 https/host/port）下的相对文件名；绝对 URL、其他域名都拒绝。 */
    fun resolvePackUrl(entry: SkinGalleryEntry, indexUrl: String = INDEX_URL): String? {
        val f = entry.file.trim()
        if (f.isEmpty() || f.startsWith("//") || f.contains("://") || f.startsWith("/")) return null
        return runCatching {
            val base = URI(indexUrl)
            val resolved = base.resolve(f)
            if (resolved.scheme != "https" || resolved.host != base.host || resolved.port != base.port) return null
            val path = resolved.path
            val baseDir = base.path.substringBeforeLast('/') + "/"
            if (path.isNullOrBlank() || path.contains("..") || !path.startsWith(baseDir)) return null
            resolved.toString()
        }.getOrNull()
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    suspend fun loadIndex(indexUrl: String = INDEX_URL): SkinGalleryLoad = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(indexUrl).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext SkinGalleryLoad.Error("官方列表 HTTP ${resp.code}")
                val body = resp.body?.bytes() ?: return@withContext SkinGalleryLoad.Error("官方列表为空")
                if (body.size > 512 * 1024) return@withContext SkinGalleryLoad.Error("官方列表异常大")
                val idx = json.decodeFromString(SkinGalleryIndex.serializer(), body.decodeToString())
                if (idx.format != 1) return@withContext SkinGalleryLoad.Error("官方列表格式不支持（${idx.format}）")
                if (idx.packs.isEmpty()) return@withContext SkinGalleryLoad.Error("官方列表暂无皮肤包")
                SkinGalleryLoad.Ok(idx.packs, idx.updated)
            }
        }.getOrElse { SkinGalleryLoad.Error("加载官方列表失败：${it.message ?: "网络异常"}") }
    }

    suspend fun downloadAndImport(
        entry: SkinGalleryEntry,
        onProgress: (Int) -> Unit = {},
        indexUrl: String = INDEX_URL,
    ): SkinPackImportResult = withContext(Dispatchers.IO) {
        val url = resolvePackUrl(entry, indexUrl)
            ?: return@withContext SkinPackImportResult(issues = listOf(ConfigIssue("file", "下载地址不在官方源下，已拒绝", fatal = true)))
        if (entry.sha256.length != 64 || entry.size <= 0 || entry.size > MAX_PACK_BYTES) {
            return@withContext SkinPackImportResult(issues = listOf(ConfigIssue("file", "官方条目的 sha256/size 不合法", fatal = true)))
        }
        runCatching {
            val req = Request.Builder().url(url).get().build()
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
                    if (read > MAX_PACK_BYTES) {
                        return@withContext SkinPackImportResult(issues = listOf(ConfigIssue("file", "包超过 40MB，已拒绝", fatal = true)))
                    }
                    if (total > 0) onProgress(((read * 100L) / total).toInt().coerceIn(0, 100))
                }
                val bytes = out.toByteArray()
                if (bytes.size.toLong() != entry.size) {
                    return@withContext SkinPackImportResult(issues = listOf(ConfigIssue("file", "下载大小与官方列表不一致", fatal = true)))
                }
                val sha = sha256Hex(bytes)
                if (!sha.equals(entry.sha256, ignoreCase = true)) {
                    return@withContext SkinPackImportResult(issues = listOf(ConfigIssue("file", "SHA256 校验失败，已拒绝导入", fatal = true)))
                }
                onProgress(100)
                SkinPackStore.importZip(bytes).let { r ->
                    if (r.ok) r else SkinPackImportResult(issues = r.issues + ConfigIssue("file", "官方包内容校验失败", fatal = true))
                }
            }
        }.getOrElse { SkinPackImportResult(issues = listOf(ConfigIssue("file", "下载/导入失败：${it.message ?: "网络异常"}", fatal = true))) }
    }
}
