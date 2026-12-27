package cn.mmusic.app.data.api

import cn.mmusic.app.data.telemetry.CrashReporting
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/**
 * `runCatching` 会把 CancellationException 一起吞掉：
 * 页面一退出协程被取消，结果就走进 failure 分支，弹一句莫名其妙的「操作失败」。
 * 网络/解析这类地方统一用这个，取消就让它继续往上抛。
 */
inline fun <T> apiRunCatching(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        // 非 IO 异常通常是解析/代码逻辑问题；网络失败仍交给业务层正常降级，避免制造噪音。
        if (e !is IOException) CrashReporting.captureNonFatal(e, "api_run_catching")
        Result.failure(e)
    }
