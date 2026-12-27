package cn.mmusic.app.playback.source

import cn.mmusic.app.playback.PlaybackFailure
import kotlinx.coroutines.CancellationException

/**
 * 数据源适配器（阶段 7 / D-49，v1）：**随 App 编译的模块 + 配置启用**，不做动态下载代码。
 *
 * 适配器只负责「把某个数据源映射成通用条目」；一个源失败只影响它自己（[SourceRegistry.loadSafely]），
 * 不碰引擎 / 会话 / Surface（C-02）。
 */
enum class MediaKind { AUDIO, VIDEO }

/** 适配器拿到的配置：id（插件 id 或内置 id）+ adapter + 解析好的 baseUrl + 原始 params */
data class SourceConfig(
    val id: String,
    val adapter: String,
    val baseUrl: String,
    val params: Map<String, String> = emptyMap(),
)

/** 通用条目（v1 只带展示需要的字段；车机浏览/搜索在阶段 9 再扩展） */
data class GenericItem(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val cover: String = "",
    val extra: Map<String, String> = emptyMap(),
)

data class SourceCapabilities(
    val browse: Boolean = true,
    val search: Boolean = false,
    val play: Boolean = false,
)

data class SourceContent(
    val items: List<GenericItem> = emptyList(),
    val capabilities: SourceCapabilities = SourceCapabilities(),
)

interface SourceAdapter {
    /** 适配器 id：maccms / netease / mv（与配置 plugins[].params.adapter 对应） */
    val id: String
    /** 接口版本（只增不删；弃用至少保留 2 个 minor，见设计 §10） */
    val apiVersion: Int
    val mediaKind: MediaKind
    val label: String
    suspend fun load(config: SourceConfig): SourceContent
}

/** 一次加载的结果：成功给内容，失败给「人话 + 动作」（PlaybackFailure），调用方绝不崩 */
sealed interface SourceLoadResult {
    data class Success(val content: SourceContent) : SourceLoadResult
    data class Failed(val failure: PlaybackFailure) : SourceLoadResult
}

/** 适配器可抛出的「源不可用」（404/403/源下线） */
class SourceGoneException(message: String = "source gone") : Exception(message)
