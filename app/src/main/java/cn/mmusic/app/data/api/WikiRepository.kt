package cn.mmusic.app.data.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** 相似歌曲 */
data class SimilarSong(
    val id: Long,
    val title: String,
    val artist: String,
    val cover: String?,
)

/** 一组标签（曲风 / 推荐标签 / 语种 / BPM） */
data class WikiTag(val label: String, val values: List<String>)

/** 音乐百科聚合结果 */
data class WikiInfo(
    val description: String? = null,
    /** 简介来源标题，例如"乐评来自 La周" */
    val descriptionSource: String? = null,
    val tags: List<WikiTag> = emptyList(),
    val entertainment: List<String> = emptyList(),
    val similar: List<SimilarSong> = emptyList(),
)

/** 乐谱 */
@Serializable
data class SheetInfo(
    val id: Long = 0,
    val name: String = "",
    val musicKey: String = "",
    val chordName: String = "",
    val playVersion: String = "",
    val coverImageUrl: String? = null,
)

@Serializable
private data class SheetListResp(val code: Int = 0, val data: SheetListData? = null)

@Serializable
private data class SheetListData(val musicSheetSimpleInfoVOS: List<SheetInfo> = emptyList())

@Serializable
private data class SheetPreviewResp(val code: Int = 0, val data: List<SheetPage> = emptyList())

@Serializable
private data class SheetPage(val url: String = "", val pageNumber: Int = 0)

/**
 * 音乐百科 + 乐谱。
 * wiki 接口的 uiElement 有时候是对象、有时候是数组，所以用 JsonElement 手动解析。
 */
class WikiRepository(private val client: NeteaseClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    /** 返回音乐百科聚合信息 */
    suspend fun wiki(songId: Long): WikiInfo {
        val raw = apiRunCatching { client.get("/song/wiki/summary", mapOf("id" to songId.toString())) }
            .getOrNull() ?: return WikiInfo()
        val root = apiRunCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
            ?: return WikiInfo()
        val blocks = root["data"]?.jsonObject?.get("blocks")?.jsonArray ?: return WikiInfo()

        val descriptions = mutableListOf<String>()
        var descriptionSource: String? = null
        val tags = mutableListOf<WikiTag>()
        val entertainment = mutableListOf<String>()
        val similar = mutableListOf<SimilarSong>()

        for (block in blocks) {
            val code = block.jsonObject["code"]?.jsonPrimitive?.contentOrNullSafe().orEmpty()
            val creatives = block.jsonObject["creatives"]?.jsonArray ?: continue
            when (code) {
                "SONG_PLAY_ABOUT_SONG_BASIC" -> {
                    creatives.forEach { creative ->
                        val c = creative.jsonObject
                        val type = c["creativeType"]?.jsonPrimitive?.contentOrNullSafe().orEmpty()
                        val title = c["uiElement"]?.let { it.asObjectOrFirst() }
                            ?.get("mainTitle")?.asObjectOrFirst()
                            ?.get("title")?.jsonPrimitive?.contentOrNullSafe().orEmpty()
                        val resources = c["resources"]?.jsonArray

                        when (type) {
                            "songTag", "songBizTag" -> {
                                val values = resources.orEmpty().mapNotNull { r ->
                                    r.jsonObject["uiElement"]?.asObjectOrFirst()
                                        ?.get("mainTitle")?.asObjectOrFirst()
                                        ?.get("title")?.jsonPrimitive?.contentOrNullSafe()
                                        ?.takeIf { it.isNotBlank() }
                                }
                                if (values.isNotEmpty()) tags += WikiTag(title.ifBlank { "标签" }, values)
                            }
                            "language", "bpm" -> {
                                val values = c["uiElement"]?.asObjectOrFirst()
                                    ?.get("textLinks")?.let { tl -> runCatching { tl.jsonArray }.getOrNull() }
                                    .orEmpty()
                                    .mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNullSafe() }
                                    .filter { it.isNotBlank() }
                                if (values.isNotEmpty()) tags += WikiTag(title.ifBlank { type }, values)
                            }
                            "entertainment" -> {
                                resources.orEmpty().forEach { r ->
                                    r.jsonObject["uiElement"]?.asObjectOrFirst()
                                        ?.get("mainTitle")?.asObjectOrFirst()
                                        ?.get("title")?.jsonPrimitive?.contentOrNullSafe()
                                        ?.takeIf { it.isNotBlank() }
                                        ?.let { if (it !in entertainment) entertainment += it }
                                }
                            }
                            "songComment" -> {
                                resources.orEmpty().forEach { res ->
                                    val ui = res.jsonObject["uiElement"]
                                    ui?.uiElements().orEmpty().forEach { d ->
                                        if (d.isNotBlank() && d !in descriptions) {
                                            descriptions += d
                                            if (descriptionSource == null) {
                                                descriptionSource = title.takeIf { it.isNotBlank() }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                "SONG_PLAY_ABOUT_SIMILAR_SONG" -> {
                    creatives.forEach { creative ->
                        val resources = creative.jsonObject["resources"]?.jsonArray ?: return@forEach
                        resources.forEach { res ->
                            val obj = res.jsonObject
                            val id = obj["resourceId"]?.jsonPrimitive?.contentOrNullSafe()?.toLongOrNull() ?: 0
                            val ui = obj["uiElement"] ?: return@forEach
                            val uiObj = ui.asObjectOrFirst()
                            val title = uiObj?.get("mainTitle")?.jsonObject?.get("title")?.jsonPrimitive?.contentOrNullSafe().orEmpty()
                            val artist = uiObj?.get("subTitles")?.jsonArray?.firstOrNull()
                                ?.jsonObject?.get("title")?.jsonPrimitive?.contentOrNullSafe().orEmpty()
                            val cover = uiObj?.get("images")?.jsonArray?.firstOrNull()
                                ?.jsonObject?.get("imageUrl")?.jsonPrimitive?.contentOrNullSafe()
                            if (id > 0 && title.isNotBlank()) {
                                similar += SimilarSong(id, title, artist, cover)
                            }
                        }
                    }
                }
            }
        }
        android.util.Log.d(
            "mMusic",
            "wiki desc=${descriptions.size} tags=${tags.size} ent=${entertainment.size} similar=${similar.size}",
        )
        return WikiInfo(
            description = descriptions.joinToString("\n").takeIf { it.isNotBlank() },
            descriptionSource = descriptionSource,
            tags = tags,
            entertainment = entertainment,
            similar = similar,
        )
    }

    /** 乐谱列表 */
    suspend fun sheets(songId: Long): List<SheetInfo> = apiRunCatching {
        json.decodeFromString<SheetListResp>(
            client.get("/sheet/list", mapOf("id" to songId.toString())),
        ).data?.musicSheetSimpleInfoVOS.orEmpty()
    }.getOrDefault(emptyList())

    /** 某个乐谱的所有页图片 */
    suspend fun sheetPreview(sheetId: Long): List<String> = apiRunCatching {
        json.decodeFromString<SheetPreviewResp>(
            client.get("/sheet/preview", mapOf("id" to sheetId.toString())),
        ).data.sortedBy { it.pageNumber }.map { it.url }.filter { it.isNotBlank() }
    }.getOrDefault(emptyList())
}

private fun kotlinx.serialization.json.JsonPrimitive.contentOrNullSafe(): String? =
    runCatching { content }.getOrNull()?.takeIf { it != "null" }

/** uiElement 可能是对象，也可能是只有一个元素的数组 */
private fun kotlinx.serialization.json.JsonElement.asObjectOrFirst(): JsonObject? = when (this) {
    is JsonObject -> this
    is JsonArray -> firstOrNull()?.let { runCatching { it.jsonObject }.getOrNull() }
    else -> null
}

private fun kotlinx.serialization.json.JsonElement.uiElements(): List<String> {
    val obj = asObjectOrFirst() ?: return emptyList()
    val descs = obj["descriptions"] ?: return emptyList()
    val arr = runCatching { descs.jsonArray }.getOrNull() ?: return emptyList()
    val out = mutableListOf<String>()
    arr.forEach { item ->
        when (item) {
            is JsonObject -> {
                // 先取标准字段
                item["description"]?.let { v ->
                    runCatching { v.jsonPrimitive.contentOrNullSafe() }.getOrNull()
                        ?.takeIf { it.isNotBlank() && it != "null" }
                        ?.let { if (it !in out) out += it }
                }
                // 再兜底：把所有字符串值都收进来（有的返回是 {"任意key": "正文"}）
                item.values.forEach { v ->
                    runCatching { v.jsonPrimitive.contentOrNullSafe() }.getOrNull()
                        ?.takeIf { it.isNotBlank() && it != "null" }
                        ?.let { if (it !in out) out += it }
                }
            }
            else -> runCatching { item.jsonPrimitive.contentOrNullSafe() }.getOrNull()
                ?.takeIf { it.isNotBlank() && it != "null" }
                ?.let { if (it !in out) out += it }
        }
    }
    return out
}
