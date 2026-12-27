package cn.mmusic.app.data.model

import kotlinx.serialization.Serializable

@Serializable
data class HomeResponse(val code: Int = 0, val data: HomeData? = null)

@Serializable
data class HomeData(
    val blocks: List<HomeBlock> = emptyList(),
    val cursor: String? = null,
    val hasMore: Boolean = false,
)

@Serializable
data class HomeBlock(
    val blockCode: String = "",
    val showType: String = "",
    val creatives: List<HomeCreative> = emptyList(),
)

@Serializable
data class HomeCreative(
    val creativeType: String? = null,
    val resources: List<HomeResource> = emptyList(),
    val uiElement: UiElement? = null,
)

@Serializable
data class HomeResource(
    val resourceType: String = "",
    val resourceId: Long = 0,
    val uiElement: UiElement? = null,
    val resourceExtInfo: ResourceExtInfo? = null,
)

@Serializable
data class UiElement(
    val mainTitle: TitleText? = null,
    val subTitle: TitleText? = null,
    val image: UiImage? = null,
)

@Serializable
data class TitleText(val title: String? = null)

@Serializable
data class UiImage(val imageUrl: String? = null)

@Serializable
data class ResourceExtInfo(
    val playCount: Long = 0,
    val artists: List<ArtistRef> = emptyList(),
)

@Serializable
data class ArtistRef(
    val name: String? = null,
    @kotlinx.serialization.json.JsonNames("img1v1Url", "picUrl")
    val avatarUrl: String? = null,
)

/** 首页里一块可以渲染的横向卡片（歌单/专辑/歌曲都归一成它） */
data class HomeCard(
    val id: Long,
    val title: String,
    val coverUrl: String?,
    val subtitle: String?,
    val playCount: Long,
    val type: String,
)

fun HomeResource.toCard(): HomeCard? {
    val title = uiElement?.mainTitle?.title ?: return null
    return HomeCard(
        id = resourceId,
        title = title,
        coverUrl = uiElement?.image?.imageUrl?.toHttps(),
        subtitle = resourceExtInfo?.artists?.mapNotNull { it.name }?.joinToString("/")?.ifBlank { null },
        playCount = resourceExtInfo?.playCount ?: 0,
        type = resourceType,
    )
}

/** 网易图片 CDN 部分返回 http://，App 禁止明文流量，这里统一改 https */
fun String.toHttps(): String = when {
    startsWith("http://") -> "https://" + removePrefix("http://")
    else -> this
}

/** 给图片加尺寸参数；URL 自带 query 时不能再拼 `?`，否则整条 URL 失效 */
fun String.imageSized(size: Int): String {
    // R-628：网易接口大量封面仍返回 http://p1.music.126.net/...；R-615 起
    // usesCleartextTraffic=false，必须在这里统一升级 https（带 query 的 URL 也只改 scheme）。
    val u = toHttps()
    return if (!u.startsWith("http", ignoreCase = true)) u
    else if (u.contains('?')) u
    else "$u?param=${size}y$size"
}

fun formatPlayCount(count: Long): String = when {
    count >= 100_000_000 -> String.format(java.util.Locale.ROOT, "%.0f亿", count / 100_000_000.0)
    count >= 10_000 -> String.format(java.util.Locale.ROOT, "%.0f万", count / 10_000.0)
    count > 0 -> count.toString()
    else -> ""
}
