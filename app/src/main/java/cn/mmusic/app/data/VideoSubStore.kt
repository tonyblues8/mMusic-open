package cn.mmusic.app.data

import android.content.Context
import android.content.SharedPreferences

/**
 * 视频收藏（R-200）。
 *
 * 本部署没有「收藏的视频列表」接口（`/video/sublist` 不存在），服务端也不返回该视频是否已收藏，
 * 所以收藏态在本地按 vid 记录：同一设备/进程内保持一致；换设备或其他客户端收藏不会同步。
 */
object VideoSubStore {
    private const val PREF = "mmusic_video_subs"
    private const val KEY_IDS = "vids"

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        }
    }

    fun ids(): Set<String> = prefs?.getStringSet(KEY_IDS, emptySet())?.toSet() ?: emptySet()

    fun contains(vid: String): Boolean = ids().contains(vid)

    fun set(vid: String, sub: Boolean) {
        val current = ids().toMutableSet()
        if (sub) current.add(vid) else current.remove(vid)
        prefs?.edit()?.putStringSet(KEY_IDS, current)?.apply()
    }
}
