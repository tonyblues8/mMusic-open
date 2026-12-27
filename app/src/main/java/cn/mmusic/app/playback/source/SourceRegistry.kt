package cn.mmusic.app.playback.source

import cn.mmusic.app.data.config.PlaybackConfig
import cn.mmusic.app.data.config.baseParam
import cn.mmusic.app.data.config.movieBase
import cn.mmusic.app.data.config.musicApiBase
import cn.mmusic.app.data.config.sourcePlugins
import cn.mmusic.app.data.telemetry.CrashReporting
import cn.mmusic.app.playback.PlaybackFailure
import cn.mmusic.app.playback.PlaybackFailureKind
import cn.mmusic.app.playback.PlaybackFailures
import kotlinx.coroutines.CancellationException
import java.io.IOException

/**
 * 适配器注册表 + 配置启用/禁用 + 失败隔离（阶段 7）
 *
 * 基址优先级：**启用的插件给的地址** > 内置配置（site.movie.baseUrl / music.apiBase）> 运行时兜底（设置页 ApiConfig）。
 * 插件全部禁用/写错 → 自动回退内置配置，不影响原有功能（不静默破坏默认路径）。
 */
object SourceRegistry {
    const val API_VERSION = 1

    /** 内置适配器（v1）：maccms / netease / mv */
    val builtIn: List<SourceAdapter> = listOf(MaccmsSource, NeteaseSource, MvSource)

    fun adapter(id: String, adapters: List<SourceAdapter> = builtIn): SourceAdapter? =
        adapters.firstOrNull { it.id == id }

    /**
     * 解析某个适配器此刻的 [SourceConfig]：
     * - 有启用的插件 → id/params 用插件，base 用插件给的；
     * - 没插件/插件没给 base → 用内置配置；
     * - 音乐侧内置配置为空时用 [fallbackMusicBase]（App 里传设置页的 ApiConfig 基址）。
     */
    fun sourceConfig(
        config: PlaybackConfig,
        adapterId: String,
        fallbackMusicBase: String = "",
        adapters: List<SourceAdapter> = builtIn,
    ): SourceConfig? {
        adapter(adapterId, adapters) ?: return null
        val plugin = config.sourcePlugins(adapterId).firstOrNull()
        val base = plugin?.baseParam()?.takeIf { it.isNotBlank() }
            ?: when (adapterId) {
                "maccms" -> config.movieBase()
                else -> config.musicApiBase().ifBlank { fallbackMusicBase.trimEnd('/') }
            }
        return SourceConfig(
            id = plugin?.id ?: adapterId,
            adapter = adapterId,
            baseUrl = base,
            params = plugin?.params ?: emptyMap(),
        )
    }

    /**
     * 失败隔离：适配器抛错/超时 → 变成 [SourceLoadResult.Failed]（人话 + 一个动作），不向上抛。
     * 取消协程要原样抛出（不能吞 CancellationException）。
     */
    suspend fun loadSafely(adapter: SourceAdapter, config: SourceConfig): SourceLoadResult {
        if (config.baseUrl.isBlank()) {
            return SourceLoadResult.Failed(
                PlaybackFailure(PlaybackFailureKind.UNKNOWN, retryable = true, userMessage = "这个数据源还没配置地址", actionLabel = "去设置"),
            )
        }
        return try {
            SourceLoadResult.Success(adapter.load(config))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e !is IOException && e !is SourceGoneException) {
                CrashReporting.captureNonFatal(e, "source_registry", mapOf("adapter" to config.adapter))
            }
            SourceLoadResult.Failed(classify(e))
        }
    }

    /** 异常 → 人话失败（C-82：不把 ERROR_CODE/异常类名/URL 展示给普通用户） */
    fun classify(e: Exception): PlaybackFailure = when (e) {
        is SourceGoneException -> PlaybackFailure(
            PlaybackFailureKind.SOURCE_GONE, retryable = false,
            userMessage = "这个数据源暂时用不了", actionLabel = "换源",
        )
        is IOException -> PlaybackFailure(
            PlaybackFailureKind.NETWORK, retryable = true,
            userMessage = PlaybackFailures.MSG_NETWORK, actionLabel = "重试",
        )
        else -> PlaybackFailure(
            PlaybackFailureKind.UNKNOWN, retryable = true,
            userMessage = "这个数据源暂时用不了", actionLabel = "换源",
        )
    }

    /** 按 adapterId 加载（配置解析 + 失败隔离）；找不到适配器 → Failed */
    suspend fun load(
        adapterId: String,
        config: PlaybackConfig,
        fallbackMusicBase: String = "",
        adapters: List<SourceAdapter> = builtIn,
    ): SourceLoadResult {
        val a = adapter(adapterId, adapters) ?: return SourceLoadResult.Failed(
            PlaybackFailure(PlaybackFailureKind.UNKNOWN, retryable = false, userMessage = "这个数据源还没装好", actionLabel = null),
        )
        val cfg = sourceConfig(config, adapterId, fallbackMusicBase, adapters)
            ?: return SourceLoadResult.Failed(
                PlaybackFailure(PlaybackFailureKind.UNKNOWN, retryable = false, userMessage = "这个数据源还没装好", actionLabel = null),
            )
        return loadSafely(a, cfg)
    }
}
