package cn.mmusic.app.data.local

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

/**
 * R-475：本地播放列表的目录来源。
 * - all：尚未选择目录时保留旧行为，列出设备全部本地音视频；
 * - dir：只列出最近一次“添加本地文件夹”选中的目录（替换旧的播放列表）；
 * - empty：用户点了“删除全部播放列表”后的空列表；不删除设备文件，之后可再选择目录重建。
 */
object LocalPlaylistDirStore {
    const val MODE_ALL = "all"
    const val MODE_DIR = "dir"
    const val MODE_EMPTY = "empty"

    private const val PREFS = "mmusic_local_playlist"
    private const val KEY_MODE = "mode"
    private const val KEY_URI = "dir_uri"
    private const val KEY_PATH = "dir_path"

    data class State(
        val mode: String = MODE_ALL,
        val treeUri: String? = null,
        val path: String? = null,
    )

    fun state(context: Context): State {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return State(
            mode = p.getString(KEY_MODE, MODE_ALL) ?: MODE_ALL,
            treeUri = p.getString(KEY_URI, null),
            path = p.getString(KEY_PATH, null),
        )
    }

    fun setDirectory(context: Context, treeUri: Uri, path: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_MODE, MODE_DIR)
            .putString(KEY_URI, treeUri.toString())
            .putString(KEY_PATH, normalizePath(path))
            .apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_MODE, MODE_EMPTY)
            .remove(KEY_URI)
            .remove(KEY_PATH)
            .apply()
    }

    /** SAF 选中的本地目录 → MediaStore RELATIVE_PATH 前缀；不是本机可映射目录返回 null。 */
    fun relativePathFromTree(treeUri: Uri): String? {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        return relativePathFromTreeDocumentId(treeUri.authority, docId)
    }

    /** 纯函数（便于 JVM 单测）：只支持外置存储提供器和 Downloads 的 raw 目录。 */
    fun relativePathFromTreeDocumentId(authority: String?, docId: String?): String? {
        if (docId.isNullOrBlank()) return null
        return when (authority) {
            "com.android.externalstorage.documents" -> {
                val colon = docId.indexOf(':')
                if (colon < 0) return null
                // primary:Music/mMusic、XXXX-XXXX:Music/mMusic → Music/mMusic；根目录 → ""
                normalizePath(docId.substring(colon + 1))
            }
            "com.android.providers.downloads.documents" -> {
                if (!docId.startsWith("raw:")) return null
                val raw = docId.removePrefix("raw:")
                val marker = "/storage/emulated/0/"
                when {
                    raw == "/storage/emulated/0" -> ""
                    raw.startsWith(marker) -> normalizePath(raw.removePrefix(marker))
                    else -> null
                }
            }
            else -> null
        }
    }

    /** 选中的目录是否包含 MediaStore 的 folder（RELATIVE_PATH）。 */
    fun matchesFolder(folder: String, selectedPath: String): Boolean {
        val p = normalizePath(selectedPath)
        val f = normalizePath(folder)
        return p.isEmpty() || f == p || f.startsWith("$p/")
    }

    private fun normalizePath(raw: String): String =
        raw.trim().trim('/').replace(Regex("/+"), "/")
}
