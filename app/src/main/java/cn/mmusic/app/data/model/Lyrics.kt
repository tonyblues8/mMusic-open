package cn.mmusic.app.data.model

import cn.mmusic.app.data.api.apiRunCatching

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 逐字歌词里的一个字 */
data class LyricChar(val startMs: Long, val endMs: Long, val text: String)

/** 一行歌词；chars 非空表示这行有逐字时间轴 */
data class LyricLine(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val chars: List<LyricChar> = emptyList(),
)

/** 把歌词转成标准 LRC 文本（逐行） */
fun Lyrics.toLrcText(): String = lines.joinToString("") { line ->
    val m = line.startMs / 60000
    val sec = (line.startMs % 60000) / 1000
    val cs = (line.startMs % 1000) / 10
    "[%02d:%02d.%02d]%s\n".format(m, sec, cs, line.text)
}

/** 逐字歌词原文（YRC）：[行开始,行时长](字开始,字时长,0)字…；没有逐字数据返回 null */
fun Lyrics.toYrcText(): String? {
    if (!wordByWord || lines.none { it.chars.isNotEmpty() }) return null
    return lines.filter { it.chars.isNotEmpty() }.joinToString("") { line ->
        val dur = (line.endMs - line.startMs).coerceAtLeast(0)
        "[" + line.startMs + "," + dur + "]" + line.chars.joinToString("") { c ->
            "(" + c.startMs + "," + (c.endMs - c.startMs).coerceAtLeast(0) + ",0)" + c.text
        } + "\n"
    }
}

data class Lyrics(
    val lines: List<LyricLine>,
    /** true = 逐字（yrc），false = 整行（lrc） */
    val wordByWord: Boolean,
) {
    fun indexAt(positionMs: Long): Int {
        var index = -1
        for (i in lines.indices) {
            if (lines[i].startMs <= positionMs) index = i else break
        }
        return index
    }
}

@Serializable
private data class MetaLine(val t: Long = 0, val c: List<MetaChunk> = emptyList())

@Serializable
private data class MetaChunk(val tx: String? = null)

object LyricParser {
    private val yrcLine = Regex("""^\[(\d+),(\d+)\](.*)$""")
    private val yrcChar = Regex("""\((\d+),(\d+),\d+\)([^()]*)""")
    private val lrcLine = Regex("""^\[(\d{1,2}):(\d{2})[.:](\d{1,3})\](.*)$""")
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * 解析 /lyric/new 的返回。优先 yrc（逐字），没有就退回 lrc（整行）。
     * 两个字段开头可能有若干 `{"t":..,"c":[{"tx":"作词: "}...]}` 的署名行，一并转成普通歌词行。
     */
    fun parse(yrc: String?, lrc: String?): Lyrics {
        val yrcLines = yrc?.takeIf { it.isNotBlank() }?.let { parseYrc(it) }.orEmpty()
        if (yrcLines.isNotEmpty()) return Lyrics(yrcLines, wordByWord = true)
        return Lyrics(lrc?.takeIf { it.isNotBlank() }?.let { parseLrc(it) }.orEmpty(), wordByWord = false)
    }

    private fun parseYrc(raw: String): List<LyricLine> {
        val result = mutableListOf<LyricLine>()
        raw.split('\n').forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty()) return@forEach
            if (trimmed.startsWith("{")) {
                metaLine(trimmed)?.let { result += it }
                return@forEach
            }
            val match = yrcLine.matchEntire(trimmed) ?: return@forEach
            val start = match.groupValues[1].toLong()
            val duration = match.groupValues[2].toLong()
            val body = match.groupValues[3]
            val chars = yrcChar.findAll(body).map { m ->
                val s = m.groupValues[1].toLong()
                val d = m.groupValues[2].toLong()
                LyricChar(s, s + d, m.groupValues[3])
            }.toList()
            if (chars.isEmpty()) return@forEach
            result += LyricLine(
                startMs = start,
                endMs = start + duration,
                text = chars.joinToString("") { it.text },
                chars = chars,
            )
        }
        return result
    }

    private fun parseLrc(raw: String): List<LyricLine> {
        val result = mutableListOf<LyricLine>()
        raw.split('\n').forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty()) return@forEach
            if (trimmed.startsWith("{")) {
                metaLine(trimmed)?.let { result += it }
                return@forEach
            }
            val match = lrcLine.matchEntire(trimmed) ?: return@forEach
            val minutes = match.groupValues[1].toLong()
            val seconds = match.groupValues[2].toLong()
            val fraction = match.groupValues[3].padEnd(3, '0').take(3).toLong()
            val text = match.groupValues[4]
            if (text.isBlank()) return@forEach
            val start = minutes * 60_000 + seconds * 1_000 + fraction
            result += LyricLine(startMs = start, endMs = start, text = text)
        }
        return result.sortedBy { it.startMs }
    }

    private fun metaLine(raw: String): LyricLine? = apiRunCatching {
        val meta = json.decodeFromString<MetaLine>(raw)
        val text = meta.c.mapNotNull { it.tx }.joinToString("").trim()
        if (text.isEmpty()) null else LyricLine(meta.t, meta.t, text)
    }.getOrNull()
}
