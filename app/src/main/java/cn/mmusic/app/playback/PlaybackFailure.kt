package cn.mmusic.app.playback

import androidx.media3.common.PlaybackException

/** 播放失败的分类（共享底座 · 错误模型，阶段 3 / D-46） */
enum class PlaybackFailureKind { NETWORK, SOURCE_GONE, AUTH, DECODE, UNKNOWN }

/**
 * 一次播放失败：内部给分类，UI 只拿 [userMessage]（人话）+ [actionLabel]（一个动作）。
 * 约束见 C-82：禁止把 ERROR_CODE_* / m3u8 / 码率 / 源 等技术词展示给普通用户。
 */
data class PlaybackFailure(
    val kind: PlaybackFailureKind,
    val retryable: Boolean,
    val userMessage: String,
    val actionLabel: String?,
)

object PlaybackFailures {
    const val MSG_NETWORK = "网络不太好"
    const val MSG_SOURCE_GONE = "这个片源暂时看不了"
    const val MSG_AUTH = "登录后才能看"
    const val MSG_DECODE = "这个视频的格式暂时放不了"
    const val MSG_UNKNOWN = "播放出了点问题"

    /** 把 Media3 异常翻成「分类 + 人话 + 动作」 */
    fun classify(error: PlaybackException): PlaybackFailure =
        classify(error.errorCode, chainText(error))

    private fun chainText(error: Throwable): String = buildString {
        append(error.message.orEmpty())
        var c: Throwable? = error.cause
        var n = 0
        while (c != null && n < 5) {
            append(' ').append(c.message.orEmpty())
            c = c.cause
            n++
        }
    }

    /** 纯函数版本（errorCode + 异常链文本）：方便 JVM 单测，不依赖 Media3 的 Android 类 */
    fun classify(code: Int, chain: String): PlaybackFailure {
        val http = Regex("Response code: (\\d{3})").find(chain)?.groupValues?.getOrNull(1)
            ?: Regex("\\b(401|403|404)\\b").find(chain)?.groupValues?.getOrNull(1)
        return when {
            http == "401" ->
                PlaybackFailure(PlaybackFailureKind.AUTH, retryable = false, userMessage = MSG_AUTH, actionLabel = "去登录")
            // 403 多是 CDN 防盗链/源失效（不是没登录）→ 按“片源看不了”处理
            http == "403" || http == "404" ->
                PlaybackFailure(PlaybackFailureKind.SOURCE_GONE, retryable = false, userMessage = MSG_SOURCE_GONE, actionLabel = "换源")
            code in NETWORK_CODES ->
                PlaybackFailure(PlaybackFailureKind.NETWORK, retryable = true, userMessage = MSG_NETWORK, actionLabel = "重试")
            code == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                code == PlaybackException.ERROR_CODE_DECODING_FAILED ||
                code == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
                code == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ->
                PlaybackFailure(PlaybackFailureKind.DECODE, retryable = false, userMessage = MSG_DECODE, actionLabel = null)
            code == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
                code == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ||
                code == PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE ->
                PlaybackFailure(PlaybackFailureKind.SOURCE_GONE, retryable = false, userMessage = MSG_SOURCE_GONE, actionLabel = "换源")
            else ->
                PlaybackFailure(PlaybackFailureKind.UNKNOWN, retryable = false, userMessage = MSG_UNKNOWN, actionLabel = "重试")
        }
    }

    /** 给 UI 用的一行文案（只给用户看的） */
    fun describe(error: PlaybackException): String = classify(error).userMessage

    private val NETWORK_CODES = setOf(
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
    )
}
