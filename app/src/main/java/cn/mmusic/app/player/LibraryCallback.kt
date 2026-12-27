@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package cn.mmusic.app.player

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import cn.mmusic.app.data.api.ApiConfig
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.MvRepository
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.config.AppConfig
import cn.mmusic.app.data.movie.MovieRepository
import cn.mmusic.app.playback.library.LibraryNode
import cn.mmusic.app.playback.library.LibraryTree
import cn.mmusic.app.playback.source.GenericItem
import cn.mmusic.app.playback.source.SourceLoadResult
import cn.mmusic.app.playback.source.SourceRegistry
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * 车机浏览回调（阶段 9 / D-53）：MediaLibrarySession.Callback
 *
 * - 根 → `node:netease / node:maccms / node:mv`（音频优先）；
 * - 节点 → 由 `SourceRegistry`（阶段 7 的适配器）加载条目，转成 MediaItem；
 * - 搜索 → 影视（MovieRepository.search）+ 音乐（网易云 /search）；
 * - 播放 → `onAddMediaItems` 把条目解析成可播 URI：
 *   音乐走 TrackResolver（/song/url/v1 + match 兜底），影视走详情第一源第一集，MV 走 /mv/url。
 *   解析在后台线程做，失败保留原条目（由播放核心给「人话」错误），不阻塞/不崩车机。
 */
class LibraryCallback(private val appContext: android.content.Context) :
    MediaLibraryService.MediaLibrarySession.Callback {

    private val io = Executors.newSingleThreadExecutor()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
    private val resolver = TrackResolver(json) { runCatching { netease() }.getOrNull() }
    /** 列表/搜索给出过的完整条目（车机回头 onGetItem 时能拿到标题/封面） */
    private val cache = ConcurrentHashMap<String, MediaItem>()

    private fun netease(): NeteaseClient = NeteaseClient(CookieStore(appContext))

    private fun remember(item: MediaItem): MediaItem {
        if (cache.size > 512) cache.clear()
        cache[item.mediaId] = item
        return item
    }

    private fun rootItem(): MediaItem = MediaItem.Builder()
        .setMediaId(LibraryTree.ROOT_ID)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(LibraryTree.rootTitle())
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .build(),
        )
        .build()

    private fun nodeItem(node: LibraryNode): MediaItem = MediaItem.Builder()
        .setMediaId(LibraryTree.nodeId(node.adapter))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(node.label)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .build(),
        )
        .build()

    private fun itemMedia(adapter: String, it: GenericItem): MediaItem {
        val md = MediaMetadata.Builder()
            .setTitle(it.title)
            .setSubtitle(it.subtitle)
            .setIsBrowsable(false)
            .setIsPlayable(true)
        if (it.cover.isNotBlank()) md.setArtworkUri(Uri.parse(it.cover))
        return remember(
            MediaItem.Builder()
                .setMediaId(LibraryTree.itemId(adapter, it.id))
                .setMediaMetadata(md.build())
                .build(),
        )
    }

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> =
        Futures.immediateFuture(LibraryResult.ofItem(rootItem(), params))

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        if (parentId == LibraryTree.ROOT_ID) {
            return Futures.immediateFuture(
                LibraryResult.ofItemList(LibraryTree.nodes.map { nodeItem(it) }, params),
            )
        }
        val adapter = LibraryTree.adapterOfNode(parentId)
            ?: return Futures.immediateFuture(LibraryResult.ofItemList(emptyList(), params))
        return Futures.submit(
            Callable<LibraryResult<ImmutableList<MediaItem>>> {
                val cfg = AppConfig.state.value.resolved
                val result = runBlocking {
                    SourceRegistry.load(adapter, cfg, fallbackMusicBase = ApiConfig.baseUrl)
                }
                when (result) {
                    is SourceLoadResult.Success -> {
                        val all = result.content.items
                        val start = if (page <= 1 || pageSize <= 0) 0 else (page - 1) * pageSize
                        val slice = if (pageSize <= 0) all.drop(start) else all.drop(start).take(pageSize)
                        LibraryResult.ofItemList(slice.map { itemMedia(adapter, it) }, params)
                    }
                    is SourceLoadResult.Failed -> LibraryResult.ofItemList(emptyList(), params)
                }
            },
            io,
        )
    }

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        cache[mediaId]?.let { return Futures.immediateFuture(LibraryResult.ofItem(it, null)) }
        val parsed = LibraryTree.parseItem(mediaId)
            ?: return Futures.immediateFuture(LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE))
        val mi = MediaItem.Builder()
            .setMediaId(mediaId)
            .setMediaMetadata(
                MediaMetadata.Builder().setIsBrowsable(false).setIsPlayable(true).build(),
            )
            .build()
        return Futures.immediateFuture(LibraryResult.ofItem(mi, null))
    }

    override fun onSearch(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> =
        Futures.immediateFuture(LibraryResult.ofVoid())

    override fun onGetSearchResult(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = Futures.submit(
        Callable<LibraryResult<ImmutableList<MediaItem>>> {
            val out = ArrayList<MediaItem>()
            val q = query.trim()
            if (q.isNotEmpty()) {
                runCatching { runBlocking { MovieRepository().search(q, 1, 20) } }.getOrNull()?.items?.forEach { m ->
                    out.add(
                        itemMedia(
                            "maccms",
                            GenericItem(
                                id = m.id.toString(),
                                title = m.name,
                                subtitle = listOf(m.year, m.remarks).filter { it.isNotBlank() }.joinToString(" · "),
                                cover = m.pic,
                            ),
                        ),
                    )
                }
                runCatching {
                    val body = runBlocking { netease().get("/search", mapOf("keywords" to q, "limit" to "20")) }
                    val songs = JSONObject(body).optJSONObject("result")?.optJSONArray("songs") ?: JSONArray()
                    for (i in 0 until songs.length()) {
                        val s = songs.optJSONObject(i) ?: continue
                        val artists = s.optJSONArray("artists")?.let { arr ->
                            (0 until arr.length())
                                .mapNotNull { arr.optJSONObject(it)?.optString("name")?.takeIf(String::isNotBlank) }
                                .joinToString(" / ")
                        }.orEmpty()
                        out.add(
                            itemMedia(
                                "netease",
                                GenericItem(
                                    id = s.optLong("id").toString(),
                                    title = s.optString("name"),
                                    subtitle = artists,
                                    cover = s.optJSONObject("al")?.optString("picUrl").orEmpty(),
                                ),
                            ),
                        )
                    }
                }
            }
            // Media3 要求每页条数 <= pageSize：按页切片（搜索是影视+音乐合并）
            val start = if (page <= 1 || pageSize <= 0) 0 else (page - 1) * pageSize
            val slice = if (pageSize <= 0) out.drop(start) else out.drop(start).take(pageSize)
            LibraryResult.ofItemList(slice, params)
        },
        io,
    )

    /** 把车机给的条目解析成可播地址（音频优先：TrackResolver；影视/MV 用各自解析） */
    override fun onAddMediaItems(
        session: MediaSession,
        browser: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
    ): ListenableFuture<MutableList<MediaItem>> = Futures.submit(
        Callable<MutableList<MediaItem>> {
            mediaItems.map { mi ->
                val p = LibraryTree.parseItem(mi.mediaId) ?: return@map mi
                val id = p.second.toLongOrNull() ?: return@map mi
                val url = runCatching {
                    when (p.first) {
                        "netease" -> runBlocking { resolver.resolve(id) }?.first
                        "maccms" -> runBlocking { MovieRepository().detail(id) }
                            ?.sources?.firstOrNull { it.episodes.isNotEmpty() }
                            ?.episodes?.firstOrNull()?.url
                        "mv" -> runBlocking { MvRepository(netease()).url(id) }
                        else -> null
                    }
                }.getOrNull()
                if (url.isNullOrBlank()) mi else mi.buildUpon().setUri(url).build()
            }.toMutableList()
        },
        io,
    )
}
