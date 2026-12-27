@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package cn.mmusic.app.player

import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 实时人声消除（R-164 方案①）：立体声 PCM16 做 L−R 中心相消，把居中的人声削掉，留下接近伴奏的信号。
 * 只在「16bit + 双声道」时生效，其它格式原样透传；开关切换不需要重建播放器。
 *
 * 注意：入参 ByteBuffer 可能和输出缓冲是同一个对象，所以先拷贝成字节数组再处理，避免 self-put。
 */
class VocalCancelProcessor : BaseAudioProcessor() {

    @Volatile
    var enabled: Boolean = false

    /** 已处理的立体声帧数，供日志/自测确认真的在工作 */
    var processedFrames: Long = 0L
        private set

    // 一二阶低通状态：从 mid 里把贝斯/鼓的低频补回来（R-168）
    private var bassLp: Float = 0f
    private var bodyLp: Float = 0f
    private var bassCoef: Float = 0f
    private var bodyCoef: Float = 0f

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        // 一阶低通：a = 1 - exp(-2π fc / fs)，180Hz 给贝斯、700Hz 用来算 180~700Hz 的鼓身
        val fs = inputAudioFormat.sampleRate.toFloat().coerceAtLeast(8000f)
        bassCoef = 1f - kotlin.math.exp(-2f * Math.PI.toFloat() * 180f / fs)
        bodyCoef = 1f - kotlin.math.exp(-2f * Math.PI.toFloat() * 700f / fs)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        // 先整体拷出来，inputBuffer 可能与输出缓冲复用同一个对象
        val bytes = ByteArray(size)
        inputBuffer.get(bytes)

        val out = replaceOutputBuffer(size)
        val supported =
            enabled &&
                inputAudioFormat.channelCount == 2 &&
                inputAudioFormat.encoding == C.ENCODING_PCM_16BIT &&
                size >= 4

        if (supported) {
            val src = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val frames = src.remaining() / 2
            val pcm = ByteArray(frames * 4)
            val dst = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            for (f in 0 until frames) {
                val l = src.get().toFloat()
                val r = src.get().toFloat()
                val mid = (l + r) * 0.5f
                // 低频（贝斯/底鼓）补回来：180Hz 以下几乎全给，180~700Hz 给一部分当鼓身
                bassLp += (mid - bassLp) * bassCoef
                bodyLp += (mid - bodyLp) * bodyCoef
                val body = bodyLp - bassLp
                val side = l - r
                var out = side * 1.15f + bassLp * 1.0f + body * 0.35f
                if (out > 32767f) out = 32767f
                if (out < -32768f) out = -32768f
                val v = out.toInt().toShort()
                dst.put(v)
                dst.put(v)
            }
            out.put(pcm)
            // 不完整的尾巴（理论上不会出现）原样补上
            val consumed = frames * 4
            if (consumed < size) out.put(bytes, consumed, size - consumed)
            processedFrames += frames
            val before = processedFrames - frames
            if (before / 88200 != processedFrames / 88200) {
                Log.d("mMusic", "VocalCancel active, frames=$processedFrames")
            }
        } else {
            out.put(bytes)
        }
        out.flip()
    }

    override fun onFlush() {
        // 跳转播放位置时不重置计数，方便观察
    }

    override fun onReset() {
        processedFrames = 0L
        bassLp = 0f
        bodyLp = 0f
    }
}
