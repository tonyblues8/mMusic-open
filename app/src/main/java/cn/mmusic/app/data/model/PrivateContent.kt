package cn.mmusic.app.data.model

import kotlinx.serialization.Serializable

/** 独家放送条目（/personalized/privatecontent/list） */
@Serializable
data class PrivateContent(
    val id: Long = 0,
    val url: String = "",
    val picUrl: String = "",
    val sPicUrl: String = "",
    val type: Int = 0,
    val copywriter: String = "",
    val name: String = "",
    val time: Long = 0,
)

@Serializable
data class PrivateContentResponse(
    val code: Int = 0,
    val result: List<PrivateContent> = emptyList(),
    val more: Boolean = false,
    val offset: Int = 0,
)
