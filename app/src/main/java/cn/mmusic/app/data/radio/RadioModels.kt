package cn.mmusic.app.data.radio

import cn.mmusic.app.data.model.AlbumRef
import cn.mmusic.app.data.model.ArtistRef
import cn.mmusic.app.data.model.Track
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Radio Browser 电台（R-514）。
 * 字段名按 radio-browser JSON；缺失/null 值由 Json 的 coerceInputValues 兜底成默认值。
 */
@Serializable
data class RadioStation(
    @SerialName("stationuuid") val stationUuid: String = "",
    val name: String = "",
    val url: String = "",
    @SerialName("url_resolved") val urlResolved: String = "",
    val homepage: String = "",
    val favicon: String = "",
    val tags: String = "",
    val country: String = "",
    val countrycode: String = "",
    val state: String = "",
    val language: String = "",
    val votes: Int = 0,
    val codec: String = "",
    val bitrate: Int = 0,
    val hls: Int = 0,
    @SerialName("lastcheckok") val lastCheckOk: Int = 0,
    @SerialName("clickcount") val clickCount: Int = 0,
) {
    val streamUrl: String get() = urlResolved.takeIf { it.isNotBlank() } ?: url
    val tagList: List<String>
        get() = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    val displayCountry: String
        get() = when {
            country.isNotBlank() && state.isNotBlank() -> "$country · $state"
            country.isNotBlank() -> country
            state.isNotBlank() -> state
            else -> "未知地区"
        }
    val displayMeta: String
        get() = listOfNotNull(
            country.takeIf { it.isNotBlank() },
            language.takeIf { it.isNotBlank() && language != "unknown" },
            codec.takeIf { it.isNotBlank() },
            bitrate.takeIf { it > 0 }?.let { "${it}kbps" },
        ).joinToString(" · ").ifBlank { "电台" }
}

@Serializable
data class RadioCountry(val name: String = "", @SerialName("iso_3166_1") val code: String = "", val stationcount: Int = 0)

@Serializable
data class RadioLanguage(val name: String = "", @SerialName("iso_639") val code: String = "", val stationcount: Int = 0)

@Serializable
data class RadioTag(val name: String = "", val stationcount: Int = 0)

/** 搜索/列表参数，对应 `/json/stations/search` 的 query。 */
data class RadioSearchParams(
    val name: String? = null,
    val country: String? = null,
    val countryCode: String? = null,
    val state: String? = null,
    val language: String? = null,
    val tag: String? = null,
    val codec: String? = null,
    val bitrateMin: Int? = null,
    val bitrateMax: Int? = null,
    val order: String? = null,
    val reverse: Boolean = false,
    val offset: Int? = null,
    val limit: Int? = null,
    val hideBroken: Boolean = true,
) {
    fun toQuery(): Map<String, String> = buildMap {
        fun putIfNotBlank(key: String, value: String?) {
            if (!value.isNullOrBlank()) put(key, value.trim())
        }
        putIfNotBlank("name", name)
        putIfNotBlank("country", country)
        putIfNotBlank("countrycode", countryCode)
        putIfNotBlank("state", state)
        putIfNotBlank("language", language)
        putIfNotBlank("tag", tag)
        putIfNotBlank("codec", codec)
        bitrateMin?.let { put("bitratemin", it.toString()) }
        bitrateMax?.let { put("bitratemax", it.toString()) }
        putIfNotBlank("order", order)
        if (reverse) put("reverse", "true")
        offset?.let { put("offset", it.toString()) }
        limit?.let { put("limit", it.toString()) }
        if (hideBroken) put("hidebroken", "true")
    }
}

/** 全局电台的播放载体：电台 source 与网易/听书隔离，不能拿 uuid 当歌曲 id 去查 /song/detail。 */
fun RadioStation.toTrack(): Track = Track(
    id = stationUuid.hashCode().toLong().let { if (it == 0L) 1L else it },
    name = name.ifBlank { "未知电台" },
    ar = listOf(ArtistRef(name = country.ifBlank { "电台" })),
    al = AlbumRef(
        name = tags.takeIf { it.isNotBlank() },
        picUrl = favicon.takeIf { it.isNotBlank() },
    ),
    source = Track.SOURCE_RADIO,
    radioStation = this,
    // R-620：https 电台也走 /radio.php?uuid=&token= 后 URL 失去 .m3u8 后缀，
    // 必须显式给 HlsMediaSource 的 MIME，否则 Media3 按 progressive 解析 m3u8 会失败。
    mimeType = radioMimeType(streamUrl, hls),
)

/** gateway URL 会遮蔽原后缀；在 toTrack 时从原流地址或 Radio Browser 的 hls 标记留下 HLS MIME。
 *  5000 条抽样里 6 条 hls=1 的 URL 路径不是 .m3u8（如 /proxy/audio?url=...、/hls），只看后缀会漏。 */
internal fun radioMimeType(url: String, hlsFlag: Int = 0): String? =
    if (hlsFlag == 1 || url.substringBefore('?').endsWith(".m3u8", ignoreCase = true)) "application/x-mpegURL"
    else null
