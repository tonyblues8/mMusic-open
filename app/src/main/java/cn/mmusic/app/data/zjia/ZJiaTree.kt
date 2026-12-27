package cn.mmusic.app.data.zjia

/** 目录树节点：path 为 9443 的相对 fdir，children 按接口出现顺序保留。 */
data class ZJiaTreeNode(
    val path: String,
    val name: String,
    val children: List<ZJiaTreeNode>,
    val listed: Boolean,
)

data class ZJiaTreeRow(val node: ZJiaTreeNode, val depth: Int)

/** 扁平 fdir → 0-N 级树；自动补齐接口未单独列出的中间目录。 */
object ZJiaTree {
    fun build(paths: Collection<String>): List<ZJiaTreeNode> {
        val roots = linkedMapOf<String, MutableNode>()
        paths.forEach { raw ->
            val parts = normalize(raw) ?: return@forEach
            var level = roots
            var currentPath = ""
            parts.forEachIndexed { index, part ->
                currentPath = if (currentPath.isBlank()) part else "$currentPath/$part"
                val node = level.getOrPut(part) { MutableNode(currentPath, part) }
                if (index == parts.lastIndex) node.listed = true
                level = node.children
            }
        }
        return roots.values.map { it.freeze() }
    }

    /** 当前展开集合下的可见节点（先序），供 LazyColumn 渲染。 */
    fun visibleRows(roots: List<ZJiaTreeNode>, expanded: Set<String>): List<ZJiaTreeRow> {
        val out = mutableListOf<ZJiaTreeRow>()
        fun visit(node: ZJiaTreeNode, depth: Int) {
            out += ZJiaTreeRow(node, depth)
            if (node.children.isNotEmpty() && node.path in expanded) {
                node.children.forEach { visit(it, depth + 1) }
            }
        }
        roots.forEach { visit(it, 0) }
        return out
    }

    private fun normalize(raw: String): List<String>? {
        val parts = raw.trim().replace('\\', '/').split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return if (parts.isEmpty()) null else parts
    }

    private class MutableNode(val path: String, val name: String) {
        val children = linkedMapOf<String, MutableNode>()
        var listed = false

        fun freeze(): ZJiaTreeNode = ZJiaTreeNode(
            path = path,
            name = name,
            children = children.values.map { it.freeze() },
            listed = listed,
        )
    }
}
