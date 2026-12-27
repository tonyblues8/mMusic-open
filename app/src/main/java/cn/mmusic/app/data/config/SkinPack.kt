package cn.mmusic.app.data.config

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Typeface
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * R-441 / C 方向：整包资源皮肤包（`.mmskin`，zip）第一阶段（0.9.378 起）。
 *
 * 包结构（根目录）：
 *   manifest.json             必填：{format:1,id,name,author,description}
 *   skin.json                 可选：颜色/版式 tokens（兼容 SkinDefinition；id/label 以 manifest 为准）
 *   bg-light.png|jpg|jpeg|webp 可选（静态背景；背景不接受 gif）
 *   bg-dark.png|jpg|jpeg|webp  可选
 *   font-body.ttf|otf         可选（正文字体）
 *   font-title.ttf|otf        可选（标题字体）
 *   splash.png|jpg|jpeg|webp|gif 可选（App 内开屏；gif/webp 可动画）
 *   logo.png|jpg|jpeg|webp     可选（界面内默认 logo / 懒加载占位；JPG 无透明）
 *   logo-dark.png|jpg|jpeg|webp 可选（暗色用 logo；缺省用 logo；JPG 无透明）
 *   icons/<slot>.png|jpg|jpeg|webp 可选（固定槽位图标；0.9.379 起应用；UI 选图后裁成 96×96 PNG）
 *   README.md                 可选（忽略）
 *
 * 安全：只接受白名单文件名；不允许路径穿越/重复项；zip ≤ 40MB、解压总量 ≤ 100MB、文件数 ≤ 80；
 * 图片/字体会做签名与解码校验；不执行任何代码/脚本。布局结构/位置/尺寸不可由包改，仅 skin.json 中的有界 tokens。
 * 导入同名 id = 更新该包；不同 id = 新增。
 */
@Serializable
data class SkinPackManifest(
    val format: Int = 1,
    val id: String,
    val name: String = "",
    val author: String = "",
    val description: String = "",
)

/** 活动皮肤包的资源文件；没有的资源为 null，走回退。 */
data class SkinAssets(
    val backgroundLight: File? = null,
    val backgroundDark: File? = null,
    val bodyFont: File? = null,
    val titleFont: File? = null,
    val splash: File? = null,
    val logo: File? = null,
    val logoDark: File? = null,
    val icons: Map<String, File> = emptyMap(),
) {
    fun background(dark: Boolean): File? =
        if (dark) backgroundDark ?: backgroundLight else backgroundLight ?: backgroundDark

    fun logoFor(dark: Boolean): File? = if (dark) logoDark ?: logo else logo

    fun icon(slot: String): File? = icons[slot]
}

data class SkinPack(
    val id: String,
    val label: String,
    val author: String,
    val description: String,
    val definition: SkinDefinition,
    val assets: SkinAssets,
    val dir: File,
    val manifest: SkinPackManifest,
    val issues: List<ConfigIssue> = emptyList(),
)

data class SkinPacksState(
    val packs: List<SkinPack> = emptyList(),
    val issues: List<ConfigIssue> = emptyList(),
    val dir: String = "",
    val loaded: Boolean = false,
)

data class SkinPackImportResult(
    val packId: String? = null,
    val issues: List<ConfigIssue> = emptyList(),
    val updated: Boolean = false,
) {
    val fatals: List<ConfigIssue> get() = issues.filter { it.fatal }
    val ok: Boolean get() = packId != null && fatals.isEmpty()
}

/** R-447：统一编辑器的一次保存资源变更。name=null 表示移除该 base 的所有变体。 */
data class SkinAssetUpdate(
    val base: String,
    val name: String? = null,
    val bytes: ByteArray? = null,
)

/** 固定图标槽位（0.9.379 应用；包格式从 0.9.378 起即接受这些文件名） */
object SkinIconSlots {
    val all: List<String> = listOf(
        "nav-music", "nav-listen", "nav-zhome", "nav-movie", "nav-mine",
        "player-play", "player-pause", "player-prev", "player-next", "player-queue",
        "mini-play", "mini-pause", "mini-close",
        "movie-danmaku", "movie-intro", "movie-play", "movie-pause", "movie-fullscreen", "movie-exit-fullscreen", "movie-outro", "movie-next",
        // P3②（0.9.384）：播放器/小窗/MV/影视的更多固定图标
        "player-favorite", "player-download", "player-comment", "player-lyrics", "player-repeat",
        "mini-favorite", "mini-download",
        "movie-favorite",
        "mv-favorite", "mv-download", "mv-comment",
    )
}

object SkinPackArchive {
    const val FORMAT = 1
    const val MAX_ZIP_BYTES = 40 * 1024 * 1024
    const val MAX_UNCOMPRESSED = 100 * 1024 * 1024
    const val MAX_FILES = 80
    const val MAX_MANIFEST_BYTES = 64 * 1024
    const val MAX_SKIN_BYTES = 128 * 1024
    const val MAX_BG_BYTES = 16 * 1024 * 1024
    const val MAX_FONT_BYTES = 32 * 1024 * 1024
    const val MAX_SPLASH_BYTES = 24 * 1024 * 1024
    const val MAX_LOGO_BYTES = 4 * 1024 * 1024
    const val MAX_ICON_BYTES = 2 * 1024 * 1024
    const val MAX_IMAGE_DIM = 8192
    private const val MAX_NAME = 60
    private const val MAX_AUTHOR = 40
    private const val MAX_DESC = 300
    private const val RESERVED_CUSTOM = "custom"
    private const val RESERVED_ELDER = "system-elder"
    private val ID_RE = Regex("^[a-z0-9][a-z0-9._-]{0,39}$")
    private val IMAGE_EXT = listOf("png", "jpg", "jpeg", "webp", "gif")
    private val BG_EXT = listOf("png", "jpg", "jpeg", "webp")
    private val ICON_EXT = listOf("png", "webp", "jpg", "jpeg")

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
        prettyPrint = true
    }

    data class Result(
        val manifest: SkinPackManifest? = null,
        val definition: SkinDefinition? = null,
        val files: Map<String, ByteArray> = emptyMap(),
        val issues: List<ConfigIssue> = emptyList(),
    ) {
        val fatals: List<ConfigIssue> get() = issues.filter { it.fatal }
    }

    fun validateId(id: String): String? {
        if (!ID_RE.matches(id)) return "id 只能用小写字母/数字/._-，1~40 位，且以字母或数字开头"
        if (id in SkinCodec.BUILTIN_NAMES) return "id 不能与内置皮肤同名（default/warm/midnight）"
        if (id == RESERVED_ELDER) return "id 不能使用保留名（$RESERVED_ELDER）"
        return null
    }

    fun fileLimit(name: String): Int = when {
        name == "manifest.json" -> MAX_MANIFEST_BYTES
        name == "skin.json" -> MAX_SKIN_BYTES
        name == "README.md" -> MAX_MANIFEST_BYTES
        name.startsWith("bg-") -> MAX_BG_BYTES
        name.startsWith("font-") -> MAX_FONT_BYTES
        name.startsWith("splash.") -> MAX_SPLASH_BYTES
        name.startsWith("logo") -> MAX_LOGO_BYTES
        name.startsWith("icons/") -> MAX_ICON_BYTES
        else -> 0
    }

    private fun isAllowedResource(name: String): Boolean {
        if (name == "README.md") return true
        if (name == "manifest.json" || name == "skin.json") return true
        if (name.startsWith("icons/")) {
            val base = name.removePrefix("icons/")
            val dot = base.lastIndexOf('.')
            if (dot <= 0) return false
            val slot = base.substring(0, dot)
            val ext = base.substring(dot + 1).lowercase()
            return slot in SkinIconSlots.all && ext in ICON_EXT
        }
        val dot = name.lastIndexOf('.')
        if (dot <= 0) return false
        val stem = name.substring(0, dot)
        val ext = name.substring(dot + 1).lowercase()
        return when {
            stem == "bg-light" || stem == "bg-dark" -> ext in BG_EXT
            stem == "font-body" || stem == "font-title" -> ext == "ttf" || ext == "otf"
            stem == "splash" -> ext in IMAGE_EXT
            stem == "logo" || stem == "logo-dark" -> ext in ICON_EXT
            else -> false
        }
    }

    private fun isUnsafeName(name: String): Boolean {
        if (name.isEmpty() || name.startsWith("/") || name.contains("\\")) return true
        val parts = name.split('/')
        return parts.any { it == ".." || it == "." || it.isEmpty() }
    }

    /** 纯 JVM 可测：从 `.mmskin` 字节读取（只读进内存，不落盘、不执行） */
    fun read(bytes: ByteArray): Result {
        if (bytes.size > MAX_ZIP_BYTES) {
            return Result(issues = listOf(ConfigIssue("(包)", "包太大（${bytes.size / 1024 / 1024}MB，上限 ${MAX_ZIP_BYTES / 1024 / 1024}MB）", fatal = true)))
        }
        val raw = LinkedHashMap<String, ByteArray>()
        val issues = ArrayList<ConfigIssue>()
        var total = 0
        var count = 0
        val zip = ZipInputStream(ByteArrayInputStream(bytes))
        try {
            while (true) {
                val e = zip.nextEntry ?: break
                val name = e.name
                if (e.isDirectory) continue
                count++
                if (count > MAX_FILES) {
                    return Result(issues = listOf(ConfigIssue(name, "包内文件超过 $MAX_FILES 个", fatal = true)))
                }
                if (isUnsafeName(name)) {
                    return Result(issues = listOf(ConfigIssue(name, "文件名不安全（不允许绝对路径/..）", fatal = true)))
                }
                if (raw.containsKey(name)) {
                    return Result(issues = listOf(ConfigIssue(name, "包内文件重名", fatal = true)))
                }
                if (!isAllowedResource(name)) {
                    return Result(issues = listOf(ConfigIssue(name, "不在允许的文件白名单内", fatal = true)))
                }
                val limit = fileLimit(name)
                val buf = ByteArrayOutputStream()
                var n = 0
                val chunk = ByteArray(64 * 1024)
                while (true) {
                    val r = zip.read(chunk)
                    if (r <= 0) break
                    n += r
                    total += r
                    if (n > limit) {
                        return Result(issues = listOf(ConfigIssue(name, "文件太大（上限 ${limit / 1024}KB）", fatal = true)))
                    }
                    if (total > MAX_UNCOMPRESSED) {
                        return Result(issues = listOf(ConfigIssue("(包)", "解压后总量超过 ${MAX_UNCOMPRESSED / 1024 / 1024}MB", fatal = true)))
                    }
                    buf.write(chunk, 0, r)
                }
                raw[name] = buf.toByteArray()
                zip.closeEntry()
            }
        } catch (e: Exception) {
            return Result(issues = listOf(ConfigIssue("(zip)", "不是合法 zip：${e.message?.take(60) ?: "解析失败"}", fatal = true)))
        } finally {
            runCatching { zip.close() }
        }
        return validate(raw)
    }

    /** 校验：可同时用于 zip 导入与目录重新加载（raw 含 manifest/skin/资源） */
    fun validate(raw: Map<String, ByteArray>): Result {
        val issues = ArrayList<ConfigIssue>()
        val manifestBytes = raw["manifest.json"]
        if (manifestBytes == null) {
            return Result(issues = listOf(ConfigIssue("manifest.json", "缺少 manifest.json", fatal = true)))
        }
        if (manifestBytes.size > MAX_MANIFEST_BYTES) {
            return Result(issues = listOf(ConfigIssue("manifest.json", "manifest 太大", fatal = true)))
        }
        val manifest = try {
            json.decodeFromString(SkinPackManifest.serializer(), manifestBytes.decodeToString())
        } catch (e: Exception) {
            return Result(issues = listOf(ConfigIssue("manifest.json", "manifest 不是合法 JSON 或字段类型不对：${e.message?.take(60)}", fatal = true)))
        }
        if (manifest.format != FORMAT) {
            return Result(issues = listOf(ConfigIssue("manifest.json", "只支持包格式 format=$FORMAT（当前 ${manifest.format}）", fatal = true)))
        }
        validateId(manifest.id)?.let { return Result(issues = listOf(ConfigIssue("manifest.json", it, fatal = true))) }
        if (manifest.name.length > MAX_NAME) return Result(issues = listOf(ConfigIssue("manifest.json", "name 太长（上限 $MAX_NAME）", fatal = true)))
        if (manifest.author.length > MAX_AUTHOR) return Result(issues = listOf(ConfigIssue("manifest.json", "author 太长（上限 $MAX_AUTHOR）", fatal = true)))
        if (manifest.description.length > MAX_DESC) return Result(issues = listOf(ConfigIssue("manifest.json", "description 太长（上限 $MAX_DESC）", fatal = true)))

        val skinBytes = raw["skin.json"]
        val skin: SkinDefinition
        if (skinBytes != null) {
            if (skinBytes.size > MAX_SKIN_BYTES) return Result(issues = listOf(ConfigIssue("skin.json", "skin.json 太大", fatal = true)))
            val r = SkinCodec.decode(skinBytes.decodeToString())
            if (r.fatals.isNotEmpty() || r.skin == null) {
                return Result(issues = listOf(ConfigIssue("skin.json", "颜色/版式校验失败：" + r.issues.joinToString("；") { "${it.path} ${it.message}" }, fatal = true)))
            }
            issues += r.issues
            if (r.skin.id.trim().lowercase() != manifest.id.trim().lowercase()) {
                issues += ConfigIssue("skin.json", "skin.json 的 id=${r.skin.id} 与 manifest.id=${manifest.id} 不一致（以 manifest 为准）")
            }
            skin = r.skin
        } else {
            skin = SkinDefinition(version = 1, id = manifest.id)
        }
        val label = manifest.name.ifBlank { skin.label.ifBlank { manifest.id } }
        val definition = skin.copy(id = manifest.id, label = label)

        val resources = LinkedHashMap<String, ByteArray>()
        raw.forEach { (name, data) ->
            if (name == "manifest.json" || name == "skin.json" || name == "README.md") return@forEach
            if (!isAllowedResource(name)) {
                return Result(issues = listOf(ConfigIssue(name, "不在允许的文件白名单内", fatal = true)))
            }
            if (data.size > fileLimit(name)) {
                return Result(issues = listOf(ConfigIssue(name, "文件太大", fatal = true)))
            }
            val ext = name.substringAfterLast('.', "").lowercase()
            if (name.startsWith("font-")) {
                if (!hasFontMagic(data)) return Result(issues = listOf(ConfigIssue(name, "不是有效的 ttf/otf 字体文件", fatal = true)))
            } else if (!hasImageMagic(data, ext)) {
                return Result(issues = listOf(ConfigIssue(name, "图片文件签名与扩展名不匹配或已损坏", fatal = true)))
            }
            resources[name] = data
        }
        return Result(manifest = manifest, definition = definition, files = resources, issues = issues)
    }

    private fun hasImageMagic(data: ByteArray, ext: String): Boolean {
        if (data.size < 12) return false
        val png = data[0] == 0x89.toByte() && data[1] == 0x50.toByte() && data[2] == 0x4E.toByte() && data[3] == 0x47.toByte()
        val jpg = data[0] == 0xFF.toByte() && data[1] == 0xD8.toByte()
        val gif = data.copyOfRange(0, 6).decodeToString() == "GIF87a" || data.copyOfRange(0, 6).decodeToString() == "GIF89a"
        val webp = data.copyOfRange(0, 4).decodeToString() == "RIFF" && data.copyOfRange(8, 12).decodeToString() == "WEBP"
        return when (ext) {
            "png" -> png
            "jpg", "jpeg" -> jpg
            "gif" -> gif
            "webp" -> webp
            else -> false
        }
    }

    private fun hasFontMagic(data: ByteArray): Boolean {
        if (data.size < 4) return false
        val a = data[0].toInt() and 0xFF
        val b = data[1].toInt() and 0xFF
        val c = data[2].toInt() and 0xFF
        val d = data[3].toInt() and 0xFF
        val otto = a == 0x4F && b == 0x54 && c == 0x54 && d == 0x4F // OTTO
        val ttf = a == 0x00 && b == 0x01 && c == 0x00 && d == 0x00
        val trueType = a == 0x74 && b == 0x72 && c == 0x75 && d == 0x65 // true
        val ttc = a == 0x74 && b == 0x74 && c == 0x63 && d == 0x66 // ttcf
        return otto || ttf || trueType || ttc
    }

    fun encodeManifest(m: SkinPackManifest): ByteArray = json.encodeToString(m).toByteArray()
}

/** 多皮肤包存储：files/skinpacks/<id>/{manifest.json,skin.json,资源...}；旧独立 files/skin.json 已删除/不读取（R-447）。 */
object SkinPackStore {
    private const val DIRECTORY = "skinpacks"
    private var app: Context? = null
    private var loaded = false
    private val _state = MutableStateFlow(SkinPacksState())
    val state: StateFlow<SkinPacksState> = _state

    fun init(context: Context) {
        if (loaded) return
        app = context.applicationContext
        loaded = true
        reload()
    }

    fun reload() {
        val ctx = app ?: return
        val root = File(ctx.filesDir, DIRECTORY)
        root.mkdirs()
        val packs = ArrayList<SkinPack>()
        val stateIssues = ArrayList<ConfigIssue>()
        root.listFiles()?.filter { it.isDirectory }?.sortedBy { it.name }?.forEach { dir ->
            val raw = LinkedHashMap<String, ByteArray>()
            dir.listFiles()?.forEach { f ->
                if (f.isFile) {
                    if (f.length() <= SkinPackArchive.fileLimit(f.name).toLong().coerceAtLeast(1)) {
                        runCatching { raw[f.name] = f.readBytes() }
                    } else {
                        stateIssues += ConfigIssue(f.name, "文件超过大小上限，已忽略")
                    }
                } else if (f.isDirectory && f.name == "icons") {
                    f.listFiles()?.filter { it.isFile }?.forEach { icon ->
                        val name = "icons/${icon.name}"
                        if (icon.length() <= SkinPackArchive.fileLimit(name).toLong().coerceAtLeast(1)) {
                            runCatching { raw[name] = icon.readBytes() }
                        } else {
                            stateIssues += ConfigIssue(name, "图标超过大小上限，已忽略")
                        }
                    }
                }
            }
            val r = SkinPackArchive.validate(raw)
            if (r.fatals.isNotEmpty() || r.manifest == null || r.definition == null) {
                stateIssues += ConfigIssue("皮肤包 ${dir.name}", r.issues.joinToString("；") { "${it.path} ${it.message}" }.ifBlank { "校验失败" })
                return@forEach
            }
            if (r.manifest.id != dir.name) {
                stateIssues += ConfigIssue("皮肤包 ${dir.name}", "目录名与 manifest.id=${r.manifest.id} 不一致，已忽略")
                return@forEach
            }
            val assets = buildAssets(dir, r.files)
            packs += SkinPack(
                id = r.manifest.id, label = r.definition.label, author = r.manifest.author,
                description = r.manifest.description, definition = r.definition, assets = assets,
                dir = dir, manifest = r.manifest, issues = r.issues,
            )
            stateIssues += r.issues
        }
        _state.value = SkinPacksState(packs, stateIssues, root.absolutePath, true)
    }

    fun pack(id: String): SkinPack? = _state.value.packs.firstOrNull { it.id == id }

    /** 导入 .mmskin 字节（已读入）；返回结果。没有校验通过的文件不会写入。 */
    fun importZip(bytes: ByteArray): SkinPackImportResult {
        val ctx = app ?: return SkinPackImportResult(issues = listOf(ConfigIssue("(包)", "皮肤包存储未初始化", fatal = true)))
        val r = SkinPackArchive.read(bytes)
        if (r.fatals.isNotEmpty() || r.manifest == null || r.definition == null) return SkinPackImportResult(issues = r.issues)
        val id = r.manifest.id
        val resourceIssues = validateResources(r.files)
        if (resourceIssues.any { it.fatal }) return SkinPackImportResult(issues = r.issues + resourceIssues)
        val root = File(ctx.filesDir, DIRECTORY)
        root.mkdirs()
        val target = File(root, id)
        val updated = target.exists()
        val tmp = File(root, ".import-${System.nanoTime()}")
        try {
            if (!tmp.mkdirs()) throw IllegalStateException("无法创建临时目录")
            SkinPackArchive.encodeManifest(r.manifest).let { File(tmp, "manifest.json").writeBytes(it) }
            File(tmp, "skin.json").writeText(SkinCodec.encode(r.definition))
            r.files.forEach { (name, data) ->
                val f = File(tmp, name)
                f.parentFile?.mkdirs()
                f.writeBytes(data)
            }
            if (target.exists()) target.deleteRecursively()
            if (!tmp.renameTo(target)) throw IllegalStateException("无法保存皮肤包")
        } catch (e: Exception) {
            runCatching { tmp.deleteRecursively() }
            return SkinPackImportResult(issues = r.issues + ConfigIssue("(包)", "保存失败：${e.message ?: "IO 错误"}", fatal = true))
        }
        reload()
        return SkinPackImportResult(
            packId = id,
            issues = r.issues + resourceIssues,
            updated = updated,
        )
    }

    /** P1：App 内编辑皮肤包的颜色/版式/名称；只写 skin.json + manifest.name，资源文件原样保留。 */
    fun updatePack(id: String, definition: SkinDefinition): SkinPackImportResult {
        val p = pack(id) ?: return SkinPackImportResult(issues = listOf(ConfigIssue("(包)", "皮肤包不存在：$id", fatal = true)))
        val label = definition.label.trim().ifBlank { p.label }.take(60)
        val def = definition.copy(id = id, label = label)
        val r = SkinCodec.decode(SkinCodec.encode(def))
        if (r.fatals.isNotEmpty() || r.skin == null) return SkinPackImportResult(issues = r.issues)
        val manifest = p.manifest.copy(name = label)
        val ok = runCatching {
            File(p.dir, "manifest.json").writeBytes(SkinPackArchive.encodeManifest(manifest))
            File(p.dir, "skin.json").writeText(SkinCodec.encode(r.skin))
        }.isSuccess
        if (!ok) return SkinPackImportResult(issues = r.issues + ConfigIssue("(包)", "保存失败", fatal = true))
        reload()
        return SkinPackImportResult(packId = id, issues = r.issues, updated = true)
    }

    /** P1：复制当前包（含全部资源与颜色/版式）为新 id/新名称；自动生成不冲突的 id。 */
    fun duplicatePack(id: String): SkinPackImportResult {
        val ctx = app ?: return SkinPackImportResult(issues = listOf(ConfigIssue("(包)", "皮肤包存储未初始化", fatal = true)))
        val p = pack(id) ?: return SkinPackImportResult(issues = listOf(ConfigIssue("(包)", "皮肤包不存在：$id", fatal = true)))
        val root = File(ctx.filesDir, DIRECTORY)
        var n = 1
        var newId: String
        while (true) {
            val suffix = if (n == 1) "-copy" else "-copy$n"
            newId = (id + suffix).take(40)
            if (!File(root, newId).exists() && SkinPackArchive.validateId(newId) == null) break
            n++
            if (n > 99) return SkinPackImportResult(issues = listOf(ConfigIssue("(包)", "无法生成新包 id", fatal = true)))
        }
        val newLabel = (p.label + " 副本").take(60)
        val target = File(root, newId)
        val ok = runCatching {
            p.dir.copyRecursively(target, overwrite = true)
            val manifest = p.manifest.copy(id = newId, name = newLabel)
            File(target, "manifest.json").writeBytes(SkinPackArchive.encodeManifest(manifest))
            val def = p.definition.copy(id = newId, label = newLabel)
            File(target, "skin.json").writeText(SkinCodec.encode(def))
        }.isSuccess
        if (!ok) {
            runCatching { target.deleteRecursively() }
            return SkinPackImportResult(issues = listOf(ConfigIssue("(包)", "复制失败", fatal = true)))
        }
        reload()
        return SkinPackImportResult(packId = newId, updated = false)
    }

    /**
     * R-445：新建一个可挂资源的自定义皮肤包（从当前轻量皮肤 tokens 起步；无资源）。
     * id 自动生成 my-skin/my-skin2...；返回包 id，由界面设为当前皮肤。
     */
    fun createPack(
        seed: SkinDefinition,
        author: String = "",
        description: String = "",
        updates: List<SkinAssetUpdate> = emptyList(),
    ): SkinPackImportResult {
        val ctx = app ?: return SkinPackImportResult(issues = listOf(ConfigIssue("(包)", "皮肤包存储未初始化", fatal = true)))
        val root = File(ctx.filesDir, DIRECTORY)
        root.mkdirs()
        var n = 1
        var newId: String
        while (true) {
            newId = if (n == 1) "my-skin" else "my-skin$n"
            if (!File(root, newId).exists() && SkinPackArchive.validateId(newId) == null) break
            n++
            if (n > 99) return SkinPackImportResult(issues = listOf(ConfigIssue("(包)", "无法生成新包 id", fatal = true)))
        }
        val label = seed.label.trim().ifBlank { "我的皮肤" }.take(60)
        val def = seed.copy(id = newId, label = label)
        val manifest = SkinPackManifest(id = newId, name = label, author = author.take(40), description = description.take(300))
        val raw = LinkedHashMap<String, ByteArray>()
        raw["manifest.json"] = SkinPackArchive.encodeManifest(manifest)
        raw["skin.json"] = SkinCodec.encode(def).toByteArray()
        applyUpdates(raw, updates)
        return importZip(zipOf(raw))
    }

    /** R-447：统一编辑器一次保存（名称/颜色/版式 + 资源变更；校验失败不落盘）。 */
    fun savePack(id: String, definition: SkinDefinition, updates: List<SkinAssetUpdate>): SkinPackImportResult {
        val p = pack(id) ?: return SkinPackImportResult(issues = listOf(ConfigIssue("(包)", "皮肤包不存在：$id", fatal = true)))
        val label = definition.label.trim().ifBlank { p.label }.take(60)
        val def = definition.copy(id = id, label = label)
        val r = SkinCodec.decode(SkinCodec.encode(def))
        if (r.fatals.isNotEmpty() || r.skin == null) return SkinPackImportResult(issues = r.issues)
        val raw = readPackFiles(p)
        raw["manifest.json"] = SkinPackArchive.encodeManifest(p.manifest.copy(name = label))
        raw["skin.json"] = SkinCodec.encode(r.skin).toByteArray()
        applyUpdates(raw, updates)
        return importZip(zipOf(raw))
    }

    private fun applyUpdates(raw: LinkedHashMap<String, ByteArray>, updates: List<SkinAssetUpdate>) {
        updates.forEach { u ->
            raw.keys.filter { it != "manifest.json" && it != "skin.json" && it != "README.md" && assetBase(it) == u.base }
                .forEach { raw.remove(it) }
            if (u.name != null && u.bytes != null) raw[u.name] = u.bytes
        }
    }

    /**
     * R-445：只替换一个资源（logo/logo-dark/splash/bg-light/bg-dark/font-body/font-title/icons/<slot>.<ext>）。
     * 旧变体（同 base 的其他扩展名）一并移除；保留 manifest/skin/其他资源；校验失败不落盘。
     */
    fun updateAsset(id: String, name: String, data: ByteArray): SkinPackImportResult {
        val p = pack(id) ?: return SkinPackImportResult(issues = listOf(ConfigIssue("(包)", "皮肤包不存在：$id", fatal = true)))
        if (name == "manifest.json" || name == "skin.json" || name == "README.md") {
            return SkinPackImportResult(issues = listOf(ConfigIssue(name, "不能作为资源写入", fatal = true)))
        }
        if (data.size > SkinPackArchive.fileLimit(name)) {
            return SkinPackImportResult(issues = listOf(ConfigIssue(name, "文件太大", fatal = true)))
        }
        val base = assetBase(name)
        val raw = readPackFiles(p)
        raw.keys.filter { it != "manifest.json" && it != "skin.json" && it != "README.md" && assetBase(it) == base }
            .forEach { raw.remove(it) }
        raw[name] = data
        return importZip(zipOf(raw))
    }

    /** R-445：恢复默认（移除某个资源槽位的所有变体）。base 例：logo / splash / icons/nav-music。 */
    fun removeAsset(id: String, base: String): SkinPackImportResult {
        val p = pack(id) ?: return SkinPackImportResult(issues = listOf(ConfigIssue("(包)", "皮肤包不存在：$id", fatal = true)))
        val raw = readPackFiles(p)
        val remove = raw.keys.filter { it != "manifest.json" && it != "skin.json" && it != "README.md" && assetBase(it) == base }
        if (remove.isEmpty()) return SkinPackImportResult(packId = id, issues = emptyList(), updated = true)
        remove.forEach { raw.remove(it) }
        return importZip(zipOf(raw))
    }

    private fun assetBase(name: String): String =
        if (name.startsWith("icons/")) "icons/" + name.removePrefix("icons/").substringBeforeLast('.')
        else name.substringBeforeLast('.')

    private fun readPackFiles(p: SkinPack): LinkedHashMap<String, ByteArray> {
        val raw = LinkedHashMap<String, ByteArray>()
        p.dir.listFiles()?.forEach { f ->
            if (f.isFile) raw[f.name] = f.readBytes()
            else if (f.isDirectory && f.name == "icons") {
                f.listFiles()?.filter { it.isFile }?.forEach { icon -> raw["icons/${icon.name}"] = icon.readBytes() }
            }
        }
        return raw
    }

    private fun zipOf(raw: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            raw.forEach { (name, data) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    fun delete(id: String): Boolean {
        val ctx = app ?: return false
        val dir = File(File(ctx.filesDir, DIRECTORY), id)
        val ok = dir.exists() && dir.deleteRecursively()
        reload()
        return ok
    }

    /** 导出作者模板包（当前颜色/版式作为起点；无资源文件；作者解压后加图/字体/开屏/logo/图标） */
    fun templateZip(seed: SkinDefinition? = null): ByteArray {
        val id = "my-theme"
        val label = "我的主题"
        val def = (seed ?: SkinDefinition(id = id)).copy(id = id, label = label)
        val manifest = SkinPackManifest(id = id, name = label, author = "", description = "mMusic 皮肤包模板：解压后替换 bg-*/font-*/splash/logo/icons，再 zip 成 .mmskin 导入。")
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun put(name: String, data: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
            put("manifest.json", SkinPackArchive.encodeManifest(manifest))
            put("skin.json", SkinCodec.encode(def).toByteArray())
        }
        return out.toByteArray()
    }

    /** 导出该包的当前内容为 .mmskin 字节（含当前颜色/版式）；不存在返回 null */
    fun exportZip(id: String): ByteArray? {
        val p = pack(id) ?: return null
        return runCatching {
            val out = ByteArrayOutputStream()
            ZipOutputStream(out).use { zip ->
                fun put(name: String, data: ByteArray) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(data)
                    zip.closeEntry()
                }
                put("manifest.json", SkinPackArchive.encodeManifest(p.manifest))
                put("skin.json", SkinCodec.encode(p.definition).toByteArray())
                p.dir.listFiles()?.filter { it.isFile && it.name != "manifest.json" && it.name != "skin.json" }?.forEach {
                    put(it.name, it.readBytes())
                }
                (p.dir.listFiles()?.firstOrNull { it.name == "icons" }?.listFiles() ?: emptyArray()).forEach { f ->
                    if (f.isFile) put("icons/${f.name}", f.readBytes())
                }
            }
            out.toByteArray()
        }.getOrNull()
    }

    private fun buildAssets(dir: File, files: Map<String, ByteArray>): SkinAssets {
        fun file(name: String): File? = files[name]?.let { File(dir, name) }
        val icons = LinkedHashMap<String, File>()
        files.keys.filter { it.startsWith("icons/") }.forEach { name ->
            val slot = name.removePrefix("icons/").substringBeforeLast('.')
            if (slot in SkinIconSlots.all) file(name)?.let { icons[slot] = it }
        }
        return SkinAssets(
            backgroundLight = file("bg-light.png") ?: file("bg-light.webp") ?: file("bg-light.jpg") ?: file("bg-light.jpeg"),
            backgroundDark = file("bg-dark.png") ?: file("bg-dark.webp") ?: file("bg-dark.jpg") ?: file("bg-dark.jpeg"),
            bodyFont = file("font-body.ttf") ?: file("font-body.otf"),
            titleFont = file("font-title.ttf") ?: file("font-title.otf"),
            splash = file("splash.png") ?: file("splash.webp") ?: file("splash.jpg") ?: file("splash.jpeg") ?: file("splash.gif"),
            logo = file("logo.png") ?: file("logo.webp") ?: file("logo.jpg") ?: file("logo.jpeg"),
            logoDark = file("logo-dark.png") ?: file("logo-dark.webp") ?: file("logo-dark.jpg") ?: file("logo-dark.jpeg"),
            icons = icons,
        )
    }

    private fun validateResources(files: Map<String, ByteArray>): List<ConfigIssue> {
        val issues = ArrayList<ConfigIssue>()
        files.forEach { (name, data) ->
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext == "ttf" || ext == "otf") {
                // 纯签名已在 archive 校验；这里用 Typeface 再确认能被系统解析（写到临时文件）
                val tmp = File.createTempFile("skin-font-", ".$ext")
                try {
                    tmp.writeBytes(data)
                    val tf = runCatching { Typeface.createFromFile(tmp) }.getOrNull()
                    if (tf == null) issues += ConfigIssue(name, "字体无法解析", fatal = true)
                } catch (e: Exception) {
                    issues += ConfigIssue(name, "字体无法解析", fatal = true)
                } finally {
                    runCatching { tmp.delete() }
                }
            } else {
                val ext2 = name.substringAfterLast('.', "").lowercase()
                val animatedSplash = name.startsWith("splash.") && (ext2 == "gif" || ext2 == "webp")
                if (animatedSplash && Build.VERSION.SDK_INT >= 28) {
                    // 动画图：ImageDecoder 读头部并只解 1x1，确认可解码且尺寸不超限
                    runCatching {
                        val source = ImageDecoder.createSource(ByteBuffer.wrap(data))
                        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                            if (info.size.width <= 0 || info.size.height <= 0 ||
                                info.size.width > SkinPackArchive.MAX_IMAGE_DIM || info.size.height > SkinPackArchive.MAX_IMAGE_DIM) {
                                throw IllegalStateException("尺寸无效或超过 ${SkinPackArchive.MAX_IMAGE_DIM}px")
                            }
                            decoder.setTargetSize(1, 1)
                        }
                    }.onFailure { issues += ConfigIssue(name, "动画图无法解码：${it.message?.take(40) ?: "解码失败"}", fatal = true) }
                } else {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    runCatching { BitmapFactory.decodeByteArray(data, 0, data.size, opts) }
                    if (opts.outWidth <= 0 || opts.outHeight <= 0 || opts.outWidth > SkinPackArchive.MAX_IMAGE_DIM || opts.outHeight > SkinPackArchive.MAX_IMAGE_DIM) {
                        issues += ConfigIssue(name, "图片无法解码或尺寸超过 ${SkinPackArchive.MAX_IMAGE_DIM}px", fatal = true)
                    }
                }
            }
        }
        return issues
    }
}
