package cn.mmusic.app.data.radio

import android.content.Context
import android.net.Uri
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import kotlinx.coroutines.runBlocking
import java.io.IOException

/**
 * R-630：播放器每次真正发请求前检查电台 URL 里的 token；距到期 ≤90 秒就先同步换一个新 token 并重写
 * 请求 URL，避免 HLS 每段刷新 / 断网重连撞 401 后还要等 ExoPlayer 重试 25–30 秒。
 *
 * 只处理本站的 /radio.php；未登录/取 token 失败 → IOException（播放器照常走错误处理）。
 */
class RadioTokenDataSourceFactory(
    context: Context,
    private val upstream: DataSource.Factory,
) : DataSource.Factory {
    private val appContext = context.applicationContext
    private val resolver = object : ResolvingDataSource.Resolver {
        override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
            val uri = dataSpec.uri
            if (uri.host != "mv.6deng.cn" || uri.path != "/radio.php") return dataSpec
            val uuid = uri.getQueryParameter("uuid").orEmpty()
            if (uuid.isBlank()) return dataSpec
            val token = uri.getQueryParameter("token")
            if (!RadioGateway.tokenNeedsRefresh(token, System.currentTimeMillis() / 1000)) return dataSpec
            val fresh = try {
                runBlocking { RadioTokenApi.token(appContext, uuid, RadioGateway.TOKEN_REFRESH_MARGIN_SECONDS) }
            } catch (e: Exception) {
                throw IOException("radio token refresh failed", e)
            }
            return dataSpec.withUri(Uri.parse(RadioGateway.withToken(uri.toString(), fresh)))
        }
    }

    override fun createDataSource(): DataSource =
        ResolvingDataSource(upstream.createDataSource(), resolver)
}
