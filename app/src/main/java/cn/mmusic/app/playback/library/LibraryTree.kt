package cn.mmusic.app.playback.library

/** 浏览树根下的一个数据源节点（adapter = SourceRegistry 的适配器 id） */
data class LibraryNode(val adapter: String, val label: String)

/**
 * 车机浏览的树形约定（阶段 9）：纯逻辑、不依赖 Android，方便 JVM 单测。
 *
 * mediaId 约定：
 * - 根：`root`
 * - 数据源节点：`node:<adapter>`（netease / maccms / mv）
 * - 条目：`item:<adapter>:<条目 id>`
 */
object LibraryTree {
    const val ROOT_ID = "root"
    const val NODE_PREFIX = "node:"
    const val ITEM_PREFIX = "item:"

    /**
     * 根下的节点（v1 音频优先：音乐排第一）。
     * 顺序即车机里看到的顺序。
     */
    val nodes: List<LibraryNode> = listOf(
        LibraryNode("netease", "音乐 · 新歌推荐"),
        LibraryNode("maccms", "影视 · 最新热播"),
        LibraryNode("mv", "MV · 热门"),
    )

    fun rootTitle(): String = "mMusic"

    fun nodeId(adapter: String): String = NODE_PREFIX + adapter

    fun itemId(adapter: String, id: String): String = "$ITEM_PREFIX$adapter:$id"

    fun isRoot(mediaId: String): Boolean = mediaId == ROOT_ID

    /** `node:<adapter>` → adapter；不是节点返回 null */
    fun adapterOfNode(mediaId: String): String? =
        if (mediaId.startsWith(NODE_PREFIX)) {
            mediaId.substring(NODE_PREFIX.length).takeIf { it.isNotBlank() }
        } else null

    /** `item:<adapter>:<id>` → (adapter, id)；格式不对返回 null（id 里允许再有冒号，只按第一个切） */
    fun parseItem(mediaId: String): Pair<String, String>? {
        if (!mediaId.startsWith(ITEM_PREFIX)) return null
        val rest = mediaId.substring(ITEM_PREFIX.length)
        val i = rest.indexOf(':')
        if (i <= 0 || i >= rest.length - 1) return null
        return rest.substring(0, i) to rest.substring(i + 1)
    }
}
