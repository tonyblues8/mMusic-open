package cn.mmusic.app.data.radio

import android.util.Log
import cn.mmusic.app.data.api.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Radio Browser 客户端（R-514）。
 *
 * - 数据源严格按 [RadioBrowserProviders.ordered]：tony（priority 0）先探测，失败自动回退；
 * - 当前源在并发探测后按 priority 选最靠前的可用源，避免一个坏源把所有请求卡 15 秒；
 * - 请求失败会再按顺序试其它源，成功源成为 current，并在设置页展示；
 * - 纯 GET、内存 5 分钟缓存，刷新按钮可绕过；
 * - 所有网络调用都在 IO 上，页面只调用 suspend 方法。
 */
object RadioBrowserClient {
    private const val USER_AGENT = "RadioApp/1.0"
    private const val CACHE_TTL_MS = 5 * 60 * 1000L
    private const val PROBE_TIMEOUT_MS = 2500L

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }
    private val radioClient: OkHttpClient by lazy {
        Http.client.newBuilder()
            .callTimeout(12, TimeUnit.SECONDS)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }
    private val probeClient: OkHttpClient by lazy {
        Http.client.newBuilder()
            .callTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .connectTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build()
    }

    private data class CacheEntry(val timestamp: Long, val body: String)

    private val cache = ConcurrentHashMap<String, CacheEntry>()
    private val providerMutex = Mutex()
    @Volatile private var current: RadioProvider? = null
    private val _currentProviderName = MutableStateFlow("")
    val currentProviderName: StateFlow<String> = _currentProviderName

    fun providers(): List<RadioProvider> = RadioBrowserProviders.ordered

    suspend fun ensureProvider(): RadioProvider {
        current?.let { return it }
        return providerMutex.withLock {
            current ?: run {
                val probes = coroutineScope {
                    RadioBrowserProviders.ordered.map { provider ->
                        async { provider to probe(provider) }
                    }.awaitAll()
                }
                val picked = probes.firstOrNull { it.second }?.first
                    ?: RadioBrowserProviders.ordered.first()
                current = picked
                _currentProviderName.value = picked.name
                Log.d("mMusic", "radio provider=${picked.name} ${picked.baseUrl}")
                picked
            }
        }
    }

    /** 重新探测；设置页的「重新检测」用。 */
    suspend fun refreshProvider() {
        providerMutex.withLock {
            current = null
            _currentProviderName.value = ""
        }
        ensureProvider()
    }

    /** 手动切换（设置页可点）；先探测再切，失败保持原状。 */
    suspend fun switchProvider(name: String): Boolean {
        val provider = RadioBrowserProviders.ordered.firstOrNull { it.name == name } ?: return false
        if (!probe(provider)) return false
        current = provider
        _currentProviderName.value = provider.name
        return true
    }

    suspend fun search(params: RadioSearchParams, bypassCache: Boolean = false): List<RadioStation> =
        decodeStations(request("/json/stations/search", params.toQuery(), bypassCache))

    /** 热门/推荐：中文用户取中文音乐 + 中国区混排；其它情况取全球音乐按点击量。 */
    suspend fun topStations(limit: Int = 50, bypassCache: Boolean = false): List<RadioStation> {
        val zhMusic = runCatching {
            search(
                RadioSearchParams(language = "chinese", tag = "music", order = "random", limit = limit),
                bypassCache,
            )
        }.getOrDefault(emptyList())
        val cn = runCatching {
            search(
                RadioSearchParams(countryCode = "CN", order = "random", limit = limit),
                bypassCache,
            )
        }.getOrDefault(emptyList())
        val merged = (zhMusic + cn).distinctBy { it.stationUuid }.shuffled().take(limit)
        if (merged.isNotEmpty()) return merged
        return search(
            RadioSearchParams(tag = "music", order = "clickcount", reverse = true, limit = limit),
            bypassCache,
        )
    }

    suspend fun latestStations(limit: Int = 50, bypassCache: Boolean = false): List<RadioStation> =
        search(
            RadioSearchParams(order = "lastchecktime", reverse = true, limit = limit),
            bypassCache,
        )

    suspend fun randomStations(limit: Int = 50, bypassCache: Boolean = false): List<RadioStation> =
        search(RadioSearchParams(order = "random", limit = limit), bypassCache)

    suspend fun stationByUuid(uuid: String): RadioStation? =
        decodeStations(request("/json/stations/byuuid/${uuid.trim()}", emptyMap())).firstOrNull()

    suspend fun countries(bypassCache: Boolean = false): List<RadioCountry> =
        decode(request("/json/countries", emptyMap(), bypassCache))

    suspend fun languages(bypassCache: Boolean = false): List<RadioLanguage> =
        decode<List<RadioLanguage>>(request("/json/languages", emptyMap(), bypassCache))
            .sortedByDescending { it.stationcount }

    suspend fun tags(bypassCache: Boolean = false): List<RadioTag> =
        decode<List<RadioTag>>(request("/json/tags", emptyMap(), bypassCache))
            .filter { it.stationcount > 10 }
            .sortedByDescending { it.stationcount }
            .take(100)

    /** 记录一次点击（失败不阻塞播放/页面）。 */
    suspend fun recordClick(uuid: String) {
        if (uuid.isBlank()) return
        runCatching { request("/json/url/${uuid.trim()}", emptyMap(), bypassCache = true) }
            .onFailure { Log.d("mMusic", "radio click failed: ${it.message}") }
    }

    private suspend fun probe(provider: RadioProvider): Boolean = withContext(Dispatchers.IO) {
        val url = (provider.baseUrl.trimEnd('/') + "/json/stations/topvote/1").toHttpUrlOrNull()
            ?: return@withContext false
        runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .build()
            probeClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching false
                val body = resp.body?.string().orEmpty()
                body.trimStart().startsWith("[")
            }
        }.getOrDefault(false)
    }

    private suspend fun request(
        path: String,
        params: Map<String, String>,
        bypassCache: Boolean = false,
    ): String = withContext(Dispatchers.IO) {
        val provider = ensureProvider()
        val cacheKey = buildString {
            append(path)
            params.toSortedMap().forEach { (k, v) -> append('&').append(k).append('=').append(v) }
        }
        if (!bypassCache) {
            cache[cacheKey]?.takeIf { System.currentTimeMillis() - it.timestamp <= CACHE_TTL_MS }
                ?.let { return@withContext it.body }
        }

        val order = listOf(provider) + RadioBrowserProviders.ordered.filter { it.name != provider.name }
        var lastError: Throwable? = null
        for (candidate in order) {
            try {
                val body = getText(candidate, path, params)
                if (current?.name != candidate.name) {
                    current = candidate
                    _currentProviderName.value = candidate.name
                    Log.d("mMusic", "radio fallback provider=${candidate.name}")
                }
                if (cache.size > 80) cache.clear()
                cache[cacheKey] = CacheEntry(System.currentTimeMillis(), body)
                return@withContext body
            } catch (e: Throwable) {
                lastError = e
                Log.w("mMusic", "radio provider ${candidate.name} failed: ${e.message}")
            }
        }
        throw lastError ?: IllegalStateException("没有可用的电台数据源")
    }

    private fun getText(provider: RadioProvider, path: String, params: Map<String, String>): String {
        val root = (provider.baseUrl.trimEnd('/') + path).toHttpUrlOrNull()
            ?: error("非法电台接口: $path")
        val url = root.newBuilder().apply {
            params.forEach { (k, v) -> addQueryParameter(k, v) }
        }.build()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept-Charset", "UTF-8")
            .build()
        radioClient.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code} @ $path")
            return resp.body?.string().orEmpty()
        }
    }

    private suspend fun decodeStations(raw: String): List<RadioStation> = decode(raw)

    private inline fun <reified T> decode(raw: String): T = json.decodeFromString(raw)
}
