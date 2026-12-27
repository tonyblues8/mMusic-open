package cn.mmusic.app.data.telemetry

import android.app.Application
import cn.mmusic.app.BuildConfig
import io.sentry.Sentry
import io.sentry.SentryEvent
import io.sentry.SentryLevel
import io.sentry.SentryOptions
import io.sentry.android.core.SentryAndroid

/**
 * R-574：GlitchTip/Sentry 崩溃上报。
 *
 * 仅在配置了 `MMUSIC_SENTRY_DSN` 时初始化；DSN 不写入源码。
 * 关闭自动采集 PII，并在上报前清空 request/user/breadcrumbs，避免 Cookie、账号、URL 参数进入崩溃平台。
 */
object CrashReporting {
    fun init(app: Application) {
        val dsn = BuildConfig.SENTRY_DSN.trim()
        if (dsn.isEmpty()) return
        SentryAndroid.init(app) { options ->
            options.dsn = dsn
            options.isSendDefaultPii = false
            options.isEnableAutoSessionTracking = false
            options.tracesSampleRate = 0.0
            options.release = BuildConfig.VERSION_NAME
            options.dist = BuildConfig.VERSION_CODE.toString()
            options.environment = if (BuildConfig.DEBUG) "debug" else "release"
            options.beforeSend = SentryOptions.BeforeSendCallback { event, _ -> sanitize(event) }
        }
    }

    /** 是否已配置反馈/上报通道。构建时 DSN 为空则不初始化 Sentry。 */
    fun isConfigured(): Boolean = BuildConfig.SENTRY_DSN.isNotBlank()

    /**
     * R-575：已被 catch 的非致命异常上报。只在关键链路和真正的非预期异常上调用；
     * 常规网络错误仍由业务层处理，不在这里制造噪音。
     */
    fun captureNonFatal(
        throwable: Throwable,
        source: String,
        extras: Map<String, String> = emptyMap(),
    ) {
        if (!isConfigured()) return
        Sentry.withScope { scope ->
            scope.setTag("source", source)
            extras.forEach { (key, value) -> scope.setExtra(key, value) }
            Sentry.captureException(throwable)
        }
    }

    /** R-575：用户在「设置 → 反馈问题」主动提交的文字反馈；走同一 GlitchTip 告警。 */
    fun captureFeedback(message: String, page: String = "", contact: String = "") {
        val text = message.trim()
        if (text.isEmpty() || !isConfigured()) return
        val title = text.lineSequence().firstOrNull().orEmpty().take(120)
        Sentry.withScope { scope ->
            scope.setTag("source", "user_feedback")
            scope.setTag("app_version", BuildConfig.VERSION_NAME)
            scope.setExtra("feedback", text.take(4000))
            if (page.isNotBlank()) scope.setExtra("page", page.trim().take(120))
            if (contact.isNotBlank()) scope.setExtra("contact", contact.trim().take(120))
            Sentry.captureMessage("用户反馈：$title", SentryLevel.WARNING)
        }
    }

    /** 崩溃上报前的最小化 PII 清理；保留堆栈、设备/系统上下文和版本，便于定位。 */
    internal fun sanitize(event: SentryEvent): SentryEvent {
        event.request = null
        event.user = null
        event.serverName = null
        event.breadcrumbs = emptyList()
        return event
    }
}
