package cn.mmusic.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * 播放列表续播（R-185）：用一张小 SQLite 表记住每个歌单/专辑/电台最后播放到的条目与进度。
 * 表：resume(key TEXT PRIMARY KEY, track_id INTEGER, idx INTEGER, position INTEGER, updated INTEGER)
 */
object PlaylistResume {
    private const val DB_NAME = "mmusic_resume.db"
    private const val DB_VERSION = 3
    private var helper: Helper? = null

    data class Entry(val trackId: Long, val index: Int, val position: Long, val label: String = "")

    private class Helper(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS resume (" +
                    "key TEXT PRIMARY KEY, track_id INTEGER, idx INTEGER, position INTEGER, updated INTEGER, label TEXT)",
            )
            db.execSQL(CREATE_SNAPSHOT)
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            // v1 -> v2：补 label 列（本地曲目用标题定位）
            runCatching { db.execSQL("ALTER TABLE resume ADD COLUMN label TEXT") }
            // v2 -> v3：新增冷启动播放快照表
            if (oldVersion < 3) runCatching { db.execSQL(CREATE_SNAPSHOT) }
        }
    }

    fun init(context: Context) {
        if (helper == null) helper = Helper(context.applicationContext)
    }

    private fun db(): SQLiteDatabase? = runCatching { helper?.writableDatabase }.getOrNull()

    // ---------- 冷启动播放快照（ST-05，同一 SQLite 库，长期保存） ----------
    data class SnapshotRow(
        val tracksJson: String,
        val index: Int,
        val position: Long,
        val playing: Boolean,
        val repeatOne: Boolean,
        val contextKey: String?,
        val title: String,
        val updatedAt: Long,
    )

    fun saveSnapshot(
        tracksJson: String,
        index: Int,
        position: Long,
        playing: Boolean,
        repeatOne: Boolean,
        contextKey: String?,
        title: String,
    ) {
        val d = db() ?: return
        runCatching {
            d.execSQL(
                "INSERT OR REPLACE INTO snapshot " +
                    "(id, tracks, idx, position, playing, repeat_one, context_key, title, updated) " +
                    "VALUES (1, ?, ?, ?, ?, ?, ?, ?, ?)",
                arrayOf(tracksJson, index, position, if (playing) 1 else 0, if (repeatOne) 1 else 0,
                    contextKey, title, System.currentTimeMillis()),
            )
        }
    }

    fun updateSnapshot(position: Long, playing: Boolean) {
        val d = db() ?: return
        runCatching {
            d.execSQL(
                "UPDATE snapshot SET position=?, playing=?, updated=? WHERE id=1",
                arrayOf(position, if (playing) 1 else 0, System.currentTimeMillis()),
            )
        }
    }

    fun loadSnapshot(): SnapshotRow? {
        val d = db() ?: return null
        return runCatching {
            d.rawQuery("SELECT tracks, idx, position, playing, repeat_one, context_key, title, updated FROM snapshot WHERE id=1", null)
                .use { c ->
                    if (!c.moveToFirst()) return@use null
                    SnapshotRow(
                        tracksJson = c.getString(0) ?: return@use null,
                        index = c.getInt(1),
                        position = c.getLong(2),
                        playing = c.getInt(3) != 0,
                        repeatOne = c.getInt(4) != 0,
                        contextKey = c.getString(5),
                        title = c.getString(6) ?: "",
                        updatedAt = c.getLong(7),
                    )
                }
        }.getOrNull()
    }

    fun clearSnapshot() {
        runCatching { db()?.delete("snapshot", "id=1", null) }
    }

    fun clearAll(context: Context? = null) {
        if (context != null) init(context)
        runCatching { db()?.delete("resume", null, null) }
        clearSnapshot()
    }

    fun keyPlaylist(id: Long) = "playlist:$id"
    fun keyAlbum(id: Long) = "album:$id"
    fun keyRadio(id: Long) = "radio:$id"

    private const val CREATE_SNAPSHOT =
        "CREATE TABLE IF NOT EXISTS snapshot (" +
            "id INTEGER PRIMARY KEY CHECK (id = 1), tracks TEXT NOT NULL, idx INTEGER, position INTEGER, " +
            "playing INTEGER, repeat_one INTEGER, context_key TEXT, title TEXT, updated INTEGER)"

    fun save(key: String, trackId: Long, index: Int, position: Long, label: String = "") {
        val database = db() ?: return
        runCatching {
            val values = ContentValues().apply {
                put("key", key)
                put("track_id", trackId)
                put("idx", index)
                put("position", position.coerceAtLeast(0))
                put("updated", System.currentTimeMillis())
                put("label", label)
            }
            database.insertWithOnConflict("resume", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun get(key: String): Entry? {
        val database = db() ?: return null
        return runCatching {
            database.query("resume", null, "key = ?", arrayOf(key), null, null, null).use { c ->
                if (!c.moveToFirst()) return@use null
                Entry(c.getLong(c.getColumnIndexOrThrow("track_id")),
                    c.getInt(c.getColumnIndexOrThrow("idx")),
                    c.getLong(c.getColumnIndexOrThrow("position")),
                    c.getString(c.getColumnIndexOrThrow("label")) ?: "")
            }
        }.getOrNull()
    }

    fun clear(key: String) {
        runCatching { db()?.delete("resume", "key = ?", arrayOf(key)) }
    }
}
