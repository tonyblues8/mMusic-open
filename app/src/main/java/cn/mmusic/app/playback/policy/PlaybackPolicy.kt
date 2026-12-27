package cn.mmusic.app.playback.policy

import cn.mmusic.app.data.config.PlaybackDefaults
import cn.mmusic.app.playback.PlaybackFailure
import cn.mmusic.app.playback.PlaybackFailureKind

/**
 * 重试 / 换源策略（阶段 8）：纯逻辑，不碰引擎，JVM 单测。
 *
 * 顺序（零技术门槛，C-81）：
 * 1) 可重试的失败（网络类）→ 按 `defaults.retry` 自动重试，退避 800/1600/3200ms；
 * 2) 重试用完 / 不可重试但"换源能解决"的失败（片源失效、解码不支持、未知）→ `defaults.autoSource` 且有下一个源 → 自动换源（最多 2 次）；
 * 3) 都不行 → GiveUp，给 `PlaybackFailure` 的人话 + 动作（重试/换源/去登录）。
 */
data class RetryPolicy(
    val maxRetries: Int = 2,
    val autoSource: Boolean = true,
    val maxSourceSwitches: Int = 2,
    val backoffMs: List<Long> = listOf(800L, 1600L, 3200L),
) {
    companion object {
        /** 从 config.json / 设置页的 defaults 生成策略（retry 0~5，autoSource 开关） */
        fun from(defaults: PlaybackDefaults) = RetryPolicy(
            maxRetries = defaults.retry.coerceIn(0, 5),
            autoSource = defaults.autoSource,
        )
    }
}

sealed interface PlaybackDecision {
    /** 重试当前源（第 [attempt] 次），[delayMs] 后执行 */
    data class Retry(val attempt: Int, val delayMs: Long) : PlaybackDecision

    /** 自动换到 [nextSourceIndex] 号源 */
    data class SwitchSource(val nextSourceIndex: Int) : PlaybackDecision

    /** 放弃自动策略，把失败交给人（人话 + 动作） */
    data class GiveUp(val failure: PlaybackFailure) : PlaybackDecision
}

object PlaybackPolicy {
    /** 换源能解决的失败类型（网络类换源没用，重试即可；登录类不换源） */
    val switchableKinds: Set<PlaybackFailureKind> = setOf(
        PlaybackFailureKind.SOURCE_GONE,
        PlaybackFailureKind.DECODE,
        PlaybackFailureKind.UNKNOWN,
    )

    /**
     * 决定下一步动作。
     * @param retriesDone 当前源已经自动重试过几次
     * @param sourceSwitchesDone 已经自动换源几次
     * @param nextSourceIndex 下一个可用源的索引（没有 = null）
     */
    fun decide(
        failure: PlaybackFailure,
        retriesDone: Int,
        sourceSwitchesDone: Int,
        policy: RetryPolicy,
        nextSourceIndex: Int?,
    ): PlaybackDecision {
        if (failure.retryable && retriesDone < policy.maxRetries) {
            val delay = policy.backoffMs.getOrElse(retriesDone) { policy.backoffMs.lastOrNull() ?: 0L }
            return PlaybackDecision.Retry(retriesDone + 1, delay)
        }
        if (policy.autoSource &&
            failure.kind in switchableKinds &&
            nextSourceIndex != null &&
            sourceSwitchesDone < policy.maxSourceSwitches
        ) {
            return PlaybackDecision.SwitchSource(nextSourceIndex)
        }
        return PlaybackDecision.GiveUp(failure)
    }
}
