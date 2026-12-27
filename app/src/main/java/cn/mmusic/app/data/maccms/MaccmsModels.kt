package cn.mmusic.app.data.maccms

import kotlinx.serialization.Serializable

@Serializable
data class MaccmsUser(
    val user_id: Long = 0,
    val user_name: String = "",
    val user_nick_name: String = "",
    val user_phone: String = "",
    val user_portrait: String = "",
    val group_id: Int = 0,
    val group_name: String = "",
    val user_points: Int = 0,
    val user_end_time: Long = 0,
    val user_netease_uid: String? = null,
    val password_is_default: Boolean = false,
) {
    val displayName: String get() = user_nick_name.ifBlank { user_name }
}

@Serializable
data class MaccmsLoginResponse(
    val code: Int = 0,
    val msg: String = "",
    val se: MaccmsLoginUser? = null,
)

@Serializable
data class MaccmsLoginUser(
    val user_id: Long = 0,
    val user_name: String = "",
    val user_nick_name: String = "",
    val user_phone: String = "",
    val group_id: Int = 0,
    val user_points: Int = 0,
    val user_status: Int = 0,
    val user_netease_uid: String? = null,
)

@Serializable
data class MaccmsAppInfoResponse(
    val code: Int = 0,
    val msg: String = "",
    val data: MaccmsUser? = null,
)

@Serializable
data class MaccmsSimpleResponse(
    val code: Int = 0,
    val msg: String = "",
)

class MaccmsException(val code: Int, message: String) : Exception(message)
