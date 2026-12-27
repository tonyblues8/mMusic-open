package cn.mmusic.app.playback

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 共享播放倍速（R-430）：音乐/MV/影视共用一套倍速状态与持久化。
 * - 默认取 config 的 `defaults.speed`；在播放页调过就记住（prefs），下次继续用；
 * - 音乐/MV 通过 [register] 应用到 `Playback` 的播放器；影视播放页在自己的 LaunchedEffect 里应用。
 */
object PlaybackSpeed {
    val VALUES: List<Float> = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
    private const val PREFS = "mmusic_playback_speed"
    private const val KEY = "speed"
    private val _speed = MutableStateFlow(1f)
    val speed: StateFlow<Float> = _speed
    private var prefs: SharedPreferences? = null
    private val appliers = mutableListOf<(Float) -> Unit>()

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        val stored = p.getFloat(KEY, Float.NaN)
        val initial = (if (stored.isNaN()) cn.mmusic.app.data.config.AppConfig.defaults.speed.toFloat() else stored).coerceIn(0.5f, 2f)
        _speed.value = initial
        appliers.forEach { it(initial) }
    }

    /** 设置倍速：对齐到最近的预设档位、持久化、通知所有播放器 */
    fun set(value: Float) {
        val v = nearest(value)
        prefs?.edit()?.putFloat(KEY, v)?.apply()
        _speed.value = v
        appliers.forEach { it(v) }
    }

    private fun nearest(value: Float): Float = VALUES.minByOrNull { kotlin.math.abs(it - value) } ?: 1f

    /** 播放器就绪时注册应用器（注册时立刻应用当前倍速） */
    fun register(applier: (Float) -> Unit) {
        appliers += applier
        applier(_speed.value)
    }

    /** 0.5 → "0.5×"、1.25 → "1.25×"、2.0 → "2.0×"（固定 Locale，测试可断言） */
    fun label(value: Float): String {
        val text = String.format(java.util.Locale.US, "%.2f", value.coerceIn(0.5f, 2f))
        val trimmed = text.trimEnd('0').trimEnd('.')
        return (if (trimmed.contains('.')) trimmed else "$trimmed.0") + "×"
    }
}
