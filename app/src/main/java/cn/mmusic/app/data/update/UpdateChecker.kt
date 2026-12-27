package cn.mmusic.app.data.update

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

@Serializable
private data class Manifest(
    val version: String = "",
    val versionCode: Long = 0,
    val url: String = "",
    val size: Long = 0,
    val sha256: String = "",
    val notes: String = "",
)

@Serializable
private data class GitHubRelease(
    @SerialName("tag_name") val tagName: String = "",
    val body: String = "",
    val assets: List<GitHubAsset> = emptyList(),
)

@Serializable
private data class GitHubAsset(
    val name: String = "",
    @SerialName("browser_download_url") val downloadUrl: String = "",
    val size: Long = 0,
    val digest: String? = null,
)

data class UpdateInfo(
    val version: String,
    /** 安装包里真实的 versionCode，用于和系统的覆盖安装规则对齐（R-132） */
    val versionCode: Long = 0,
    val downloadUrl: String = "",
    val notes: String = "",
    val size: Long = 0,
    /** JSON 清单里的 SHA-256（64 hex，清单模式必填）；APK 直链模式为空（靠 Android 签名+TLS） */
    val sha256: String = "",
    /** 已经下载好的安装包（APK 直链模式下检查时就下载了） */
    val localFile: File? = null,
)

/**
 * 在线升级。
 *
 * `UPDATE_URL` 支持两种形式：
 * 1. **APK 直链**（默认）：下载后读该 APK 的 versionName 跟当前版本比。
 *    例如 `https://mv.6deng.cn:8443/app/mMusic.apk`
 * 2. **JSON 清单**（以 .json 结尾）：字段 version / url / size / sha256 / notes。
 */
object UpdateChecker {
    /** R-625：更新地址不再由设置/config 改；私服清单优先，失败回退 GitHub Release。 */
    val UPDATE_URL: String get() = cn.mmusic.app.data.config.UPDATE_MANIFEST_URL
    const val GITHUB_RELEASES_LATEST = "https://api.github.com/repos/tonyblues8/mMusic-releases/releases/latest"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(180, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    sealed interface Result {
        data class Newer(val info: UpdateInfo) : Result
        data object UpToDate : Result
        data object NotConfigured : Result
        data class Failed(val message: String) : Result
    }

    fun currentVersion(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"
    }.getOrDefault("0")

    fun currentVersionCode(context: Context): Long = runCatching {
        val pi = context.packageManager.getPackageInfo(context.packageName, 0)
        if (android.os.Build.VERSION.SDK_INT >= 28) pi.longVersionCode
        else @Suppress("DEPRECATION") pi.versionCode.toLong()
    }.getOrDefault(0L)

    private fun archiveVersionCode(pi: android.content.pm.PackageInfo): Long =
        if (android.os.Build.VERSION.SDK_INT >= 28) pi.longVersionCode
        else @Suppress("DEPRECATION") pi.versionCode.toLong()

    /** a 是否比 b 新（按点分数字比较） */
    fun isNewer(a: String, b: String): Boolean {
        val pa = a.split('.').mapNotNull { it.toIntOrNull() }
        val pb = b.split('.').mapNotNull { it.toIntOrNull() }
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val x = pa.getOrElse(i) { 0 }
            val y = pb.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /**
     * APK 模式可升级判断：versionName 更高，或 versionName 相同但 versionCode 更高。
     * 兼容 RC→final 同 versionName、仅 versionCode +1 的包（R-573）。
     */
    fun isNewerInstall(
        latestVersion: String,
        latestCode: Long,
        currentVersion: String,
        currentCode: Long,
    ): Boolean =
        isNewer(latestVersion, currentVersion) ||
            (latestVersion == currentVersion && latestCode > currentCode)

    suspend fun check(
        context: Context,
        onProgress: (Int) -> Unit = {},
        force: Boolean = false,
    ): Result =
        withContext(Dispatchers.IO) {
            if (UPDATE_URL.isBlank()) return@withContext Result.NotConfigured
            if (!UPDATE_URL.startsWith("https://", ignoreCase = true)) {
                return@withContext Result.Failed("更新地址必须使用 https://")
            }
            val primary = if (UPDATE_URL.endsWith(".json", ignoreCase = true)) {
                checkManifest(context, onProgress)
            } else {
                checkApk(context, onProgress, force)
            }
            // R-625：默认私服清单失败时才回退 GitHub；成功后不再查第二个源。
            if (primary is Result.Failed) checkGitHub(context, onProgress) else primary
        }

    /** GitHub Release API 兜底；要求仓库可匿名访问（当前 private 时 API 404，会返回失败）。 */
    private suspend fun checkGitHub(context: Context, onProgress: (Int) -> Unit): Result = runCatching {
        val request = Request.Builder().url(GITHUB_RELEASES_LATEST)
            .header("User-Agent", "mMusic-Android")
            .header("Accept", "application/vnd.github+json")
            .build()
        val body = client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) error("GitHub HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
        onProgress(100)
        val rel = json.decodeFromString<GitHubRelease>(body)
        val latest = rel.tagName.removePrefix("v").trim()
        if (latest.isBlank() || !isNewer(latest, currentVersion(context))) return Result.UpToDate
        val apk = rel.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
            ?: return Result.Failed("GitHub Release 没有 APK 资产")
        if (!apk.downloadUrl.startsWith("https://", ignoreCase = true)) {
            return Result.Failed("GitHub 下载地址必须使用 https://")
        }
        val digestSha = shaFromDigest(apk.digest)
        val expectedSha = digestSha ?: rel.assets
            .firstOrNull { it.name == apk.name + ".sha256" }
            ?.let { asset ->
                Regex("(?i)[0-9a-f]{64}").find(httpGet(asset.downloadUrl))?.value?.lowercase()
            }
            ?: return Result.Failed("GitHub Release APK 缺少 sha256 摘要")
        Result.Newer(
            UpdateInfo(
                version = latest,
                downloadUrl = apk.downloadUrl,
                notes = rel.body,
                size = apk.size,
                sha256 = expectedSha,
            ),
        )
    }.getOrElse { Result.Failed(it.message ?: "GitHub 更新检查失败") }

    /** GitHub release asset digest 形如 "sha256:<64hex>"；没有则 null。 */
    internal fun shaFromDigest(digest: String?): String? {
        val sha = digest?.trim()?.removePrefix("sha256:")?.trim().orEmpty()
        return sha.lowercase().takeIf { Regex("^[0-9a-f]{64}$").matches(it) }
    }

    /** JSON 清单模式 */
    private suspend fun checkManifest(context: Context, onProgress: (Int) -> Unit): Result = runCatching {
        val body = httpGet(UPDATE_URL).also { onProgress(100) }
        val manifest = json.decodeFromString<Manifest>(body)
        val latest = manifest.version.removePrefix("v").trim()
        if (latest.isBlank() ||
            !isNewerInstall(latest, manifest.versionCode, currentVersion(context), currentVersionCode(context))
        ) return Result.UpToDate
        if (manifest.url.isBlank()) return Result.Failed("清单里没有下载地址")
        if (!manifest.url.startsWith("https://", ignoreCase = true)) {
            return Result.Failed("清单下载地址必须使用 https://")
        }
        val expectedSha = manifest.sha256.trim()
        if (!Regex("^[0-9a-fA-F]{64}$").matches(expectedSha)) {
            return Result.Failed("清单缺少 sha256 或格式不正确（需要 64 位 hex）")
        }
        if (manifest.size <= 0) return Result.Failed("清单缺少安装包大小 size")
        Result.Newer(
            UpdateInfo(
                version = latest,
                versionCode = manifest.versionCode,
                downloadUrl = manifest.url,
                notes = manifest.notes,
                size = manifest.size,
                sha256 = expectedSha,
            ),
        )
    }.getOrElse { Result.Failed(it.message ?: "检查更新失败") }

    /**
     * APK 直链模式：先 HEAD 比 etag，没变化就直接判定"已最新"（省 16MB 流量），
     * 有变化才下载并读包里的 versionName。
     */
    private suspend fun checkApk(context: Context, onProgress: (Int) -> Unit, force: Boolean): Result = runCatching {
        val prefs = context.getSharedPreferences("mmusic_update", Context.MODE_PRIVATE)
        val installedName = currentVersion(context)
        val installedCode = currentVersionCode(context)
        val etag = runCatching { headEtag(UPDATE_URL) }.getOrNull()
        android.util.Log.d("mMusic", "update: head etag=$etag current=$installedName code=$installedCode")
        if (!force && etag != null) {
            val cached = prefs.getString("apk_etag", null)
            // 已装版本（versionName + versionCode）和上次检查时一致，且服务器文件没变 → 直接认为最新
            if (cached == etag && cached.isNotBlank()) {
                val lastVersion = prefs.getString("apk_version", "") ?: ""
                val lastCode = prefs.getLong("apk_code", -1L)
                if (lastVersion == installedName && lastCode == installedCode) return Result.UpToDate
            }
        }
        val dir = File(context.getExternalFilesDir("update") ?: context.cacheDir, "").also { it.mkdirs() }
        // R-132：每次下载用唯一文件名并清掉旧包。之前固定用 mMusic-latest.apk + 固定 content:// URI，
        // 有些系统安装器会按路径复用上次的副本，导致「弹窗说 0.9.34、装进去的却是旧包」。
        dir.listFiles()?.forEach { f -> if (f.name.endsWith(".apk", true)) runCatching { f.delete() } }
        val raw = download(context, UPDATE_URL, "mMusic-${System.currentTimeMillis()}.apk", onProgress = onProgress)
            ?: return Result.Failed("下载安装包失败")
        val info = context.packageManager.getPackageArchiveInfo(raw.absolutePath, 0)
            ?: run {
                runCatching { raw.delete() }
                return Result.Failed("安装包解析失败（可能下载不完整），请重试")
            }
        val latest = info.versionName ?: "0"
        val latestCode = archiveVersionCode(info)
        // 解析出真实版本号后改成可辨识的名字，便于在安装器/日志里确认装的是哪个包
        val named = File(dir, "mMusic-$latest-$latestCode.apk")
        runCatching { if (raw.name != named.name) { named.delete(); raw.renameTo(named) } }
        val file = if (named.exists()) named else raw
        android.util.Log.d(
            "mMusic",
            "update: downloaded ${file.length()}B file=${file.name}, apk=$latest code=$latestCode, installed=$installedName code=$installedCode",
        )
        if (!isNewerInstall(latest, latestCode, installedName, installedCode)) {
            // 缓存「当前版本 + 服务器 ETag」，下次启动只发 HEAD，不再重复下载整包
            etag?.let {
                prefs.edit()
                    .putString("apk_etag", it)
                    .putString("apk_version", installedName)
                    .putLong("apk_code", installedCode)
                    .apply()
            }
            runCatching { file.delete() }
            return Result.UpToDate
        }
        // 版本名更新但 versionCode 没涨：系统安装器会判「已安装相同版本」而拒绝覆盖（R-132）
        if (latestCode <= installedCode && installedCode > 0) {
            runCatching { file.delete() }
            return Result.Failed(
                "服务器包的 versionCode=$latestCode 不高于已装版本（$installedCode），系统会拒绝安装。" +
                    "需要服务器换成更高的 versionCode，或手动卸载后重装",
            )
        }
        etag?.let {
            prefs.edit()
                .putString("apk_etag", it)
                .putString("apk_version", latest)
                .putLong("apk_code", latestCode)
                .apply()
        }
        Result.Newer(
            UpdateInfo(
                version = latest,
                versionCode = latestCode,
                downloadUrl = UPDATE_URL,
                notes = "最新版本 $latest（versionCode $latestCode）",
                size = file.length(),
                localFile = file,
            ),
        )
    }.getOrElse { Result.Failed(it.message ?: "检查更新失败") }

    /** 取 ETag 或 Last-Modified + 长度，用于判断服务器上的包有没有变 */
    private fun headEtag(url: String): String? {
        val request = Request.Builder().url(url).head().header("User-Agent", "mMusic-Android").build()
        return client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) null
            else resp.header("ETag") ?: resp.header("Last-Modified")
        }
    }

    /** 下载 APK 到应用私有目录 */
    suspend fun download(
        context: Context,
        url: String,
        fileName: String = "mMusic-update.apk",
        expectedSha256: String = "",
        expectedSize: Long = 0L,
        onProgress: (Int) -> Unit = {},
    ): File? = withContext(Dispatchers.IO) {
        runCatching {
            require(url.startsWith("https://", ignoreCase = true)) { "更新地址必须使用 https://" }
            val dir = File(context.getExternalFilesDir("update") ?: context.cacheDir, "")
            dir.mkdirs()
            val target = File(dir, fileName)
            if (target.exists()) target.delete()
            val request = Request.Builder().url(url).header("User-Agent", "mMusic-Android").build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val total = resp.body?.contentLength() ?: 0L
                resp.body?.byteStream()?.use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var read: Int
                        var written = 0L
                        while (input.read(buffer).also { read = it } > 0) {
                            output.write(buffer, 0, read)
                            written += read
                            if (total > 0) onProgress(((written * 100) / total).toInt())
                        }
                    }
                }
                if (total > 0 && target.length() != total) {
                    target.delete()
                    error("下载不完整：$total 字节的包只收到 ${target.length()} 字节")
                }
                if (expectedSize > 0 && target.length() != expectedSize) {
                    target.delete()
                    error("安装包大小不符：期望 $expectedSize，实际 ${target.length()}")
                }
            }
            if (expectedSha256.isNotBlank()) {
                val actual = sha256Hex(target)
                if (!actual.equals(expectedSha256.trim(), ignoreCase = true)) {
                    target.delete()
                    error("安装包 SHA-256 校验失败")
                }
            }
            onProgress(100)
            target.takeIf { it.exists() && it.length() > 0 }
        }.getOrNull()
    }

    private fun httpGet(url: String): String {
        require(url.startsWith("https://", ignoreCase = true)) { "更新地址必须使用 https://" }
        val request = Request.Builder().url(url).header("User-Agent", "mMusic-Android").build()
        return client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
    }

    /** R-617 SEC-105：SHA-256（测试可调用） */
    internal fun sha256Hex(data: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }

    private fun sha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(8192)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                if (n > 0) md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
