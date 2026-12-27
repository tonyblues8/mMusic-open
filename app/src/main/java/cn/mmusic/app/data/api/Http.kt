package cn.mmusic.app.data.api

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * 全 App 共用一个 OkHttpClient。
 * 之前每个 Repository 都 new 一个，28 个客户端 = 28 套线程池和连接池，纯浪费。
 */
object Http {
    /**
     * IPv4 优先解析（R-134）。
     * 自建服务常同时有 A 与 AAAA，而 AAAA 往往是家宽路由器的 SLAAC 地址、入站被防火墙挡住；
     * 安卓在移动网下会优先走 IPv6，于是一直连不上（WiFi 侧通常没有 IPv6，所以正常）。
     * 这里把 IPv4 排到前面；IPv4 连不通时 OkHttp 仍会回落到 IPv6。
     */
    private val ipv4FirstDns = object : okhttp3.Dns {
        override fun lookup(hostname: String): List<java.net.InetAddress> =
            okhttp3.Dns.SYSTEM.lookup(hostname).sortedBy { if (it is java.net.Inet4Address) 0 else 1 }
    }

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .dns(ipv4FirstDns)
            .build()
    }

    /**
     * 短超时客户端：批量任务（本地文件改名匹配等）用它，
     * 单次请求最多 8 秒，服务端慢的时候快速失败，不让整批卡死。
     */
    val quick: OkHttpClient by lazy {
        client.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}
