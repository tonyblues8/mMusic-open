package cn.mmusic.app.data.ximalaya.listen

/**
 * 排行榜 rank/v4/element 需要的 xm-sign 内存缓存。
 *
 * 签名由 App 内隐藏 WebView 执行官方 dws2.0.0.js 得到，格式 `<browserID>&&<sessionID>`；
 * 不落盘、不写日志。签名可能过期或与后端会话绑定，所以只对短时间窗口复用，
 * 出错时调用 [invalidate] 重新生成。
 */
object XimalayaSignCache {
    private const val TTL_MS = 10 * 60_000L

    @Volatile private var sign: String? = null
    @Volatile private var generatedAt = 0L

    fun get(): String? {
        val value = sign ?: return null
        if (System.currentTimeMillis() - generatedAt > TTL_MS) {
            invalidate()
            return null
        }
        return value
    }

    fun put(value: String) {
        if (value.contains("&&")) {
            sign = value
            generatedAt = System.currentTimeMillis()
        }
    }

    fun invalidate() {
        sign = null
        generatedAt = 0L
    }
}
