package cn.mmusic.app.data.api

/** 把服务端返回的 cookie 串整理成可回传的 `k=v; k=v` 形式 */
object CookieUtils {
    private val DROP_KEYS = setOf(
        "path", "domain", "expires", "max-age", "samesite", "secure", "httponly", "version", "priority",
    )

    fun normalize(raw: String): String {
        return raw.split(';')
            .map { it.trim() }
            .filter { it.contains('=') }
            .mapNotNull { pair ->
                val key = pair.substringBefore('=').trim()
                val value = pair.substringAfter('=').trim()
                if (key.isEmpty() || value.isEmpty()) return@mapNotNull null
                if (key.lowercase() in DROP_KEYS) return@mapNotNull null
                "$key=$value"
            }
            .joinToString("; ")
    }

    fun hasMusicU(cookie: String): Boolean = cookie.split(';').any {
        it.trim().startsWith("MUSIC_U=")
    }

    /** 把响应里的 Set-Cookie 合并进已有 cookie 串（登录后 MUSIC_U 就来自这里） */
    fun merge(base: String, setCookies: List<String>): String {
        val pairs = LinkedHashMap<String, String>()
        (base.split(';') + setCookies.flatMap { it.split(';') })
            .map { it.trim() }
            .filter { it.contains('=') }
            .forEach { pair ->
                val key = pair.substringBefore('=').trim()
                val value = pair.substringAfter('=').trim()
                if (key.isEmpty() || value.isEmpty()) return@forEach
                if (key.lowercase() in DROP_KEYS) return@forEach
                pairs[key] = value
            }
        return pairs.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }
}
