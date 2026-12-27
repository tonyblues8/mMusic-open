package cn.mmusic.app.ui.free

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import cn.mmusic.app.ui.components.AppTopBar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.api.CookieStore
import cn.mmusic.app.data.api.FreeListenRepository
import cn.mmusic.app.data.api.NeteaseClient
import cn.mmusic.app.data.model.RightsData
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class StepState(val title: String, val status: String = "未开始", val detail: String? = null, val ok: Boolean = false)

@Composable
fun FreeListenScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val cookies = remember { CookieStore(context) }
    val repo = remember { FreeListenRepository(NeteaseClient(cookies)) }
    val scope = rememberCoroutineScope()

    var rights by remember { mutableStateOf<RightsData?>(null) }
    var rightsError by remember { mutableStateOf<String?>(null) }
    var running by remember { mutableStateOf(false) }
    var steps by remember {
        mutableStateOf(
            listOf(
                StepState("① 注册设备 token"),
                StepState("② 获取广告凭证"),
                StepState("③ 领取权益"),
            ),
        )
    }

    suspend fun refreshRights() {
        repo.rights()
            .onSuccess {
                rights = it
                rightsError = null
            }
            .onFailure { rightsError = it.message }
    }

    LaunchedEffect(Unit) { refreshRights() }

    fun updateStep(index: Int, state: StepState) {
        steps = steps.toMutableList().also { it[index] = state }
    }

    fun claimNow() {
                scope.launch {
                    running = true
                    steps = steps.map { it.copy(status = "未开始", detail = null, ok = false) }

                    updateStep(0, steps[0].copy(status = "进行中…"))
                    val token = repo.registerToken()
                    updateStep(
                        0,
                        if (token != null) steps[0].copy(status = "已注册", ok = true)
                        else steps[0].copy(status = "失败", detail = "服务端没返回 token"),
                    )

                    updateStep(1, steps[1].copy(status = "进行中…"))
                    val reqId = runCatching { repo.requestAd() }
                    updateStep(
                        1,
                        reqId.fold(
                            onSuccess = { steps[1].copy(status = "已获取", ok = true, detail = "reqId=${it.take(12)}…") },
                            onFailure = { steps[1].copy(status = "失败", detail = it.message) },
                        ),
                    )

                    if (reqId.isSuccess) {
                        updateStep(2, steps[2].copy(status = "进行中…"))
                        val gain = repo.gain()
                        updateStep(
                            2,
                            gain.fold(
                                onSuccess = { steps[2].copy(status = "已领取", ok = true) },
                                onFailure = { steps[2].copy(status = "失败", detail = it.message) },
                            ),
                        )
                        refreshRights()
                    } else {
                        updateStep(2, steps[2].copy(status = "跳过", detail = "上一步没拿到凭证"))
                    }
                    running = false
                }
    }

    Column(Modifier.fillMaxSize().padding(bottom = 16.dp)) {
        AppTopBar(title = "免费听 VIP", onBack = onBack)

        Box(
            Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .background(
                    brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
                        listOf(Color(0xFF7A1F1F), Color(0xFF2A1414)),
                    ),
                    shape = RoundedCornerShape(14.dp),
                )
                .padding(16.dp),
        ) {
            Column {
                Text(
                    rights?.title ?: "免费听时长剩余",
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(6.dp))
                val remain = rights?.rightsRemainingTime ?: 0L
                val h = remain / 3_600_000
                val m = (remain % 3_600_000) / 60_000
                Text(
                    if (remain > 0) "${h} 小时 ${m} 分钟" else "尚未领取",
                    color = Color(0xFFFFD5D5),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                rights?.rightsEndTime?.takeIf { it > 0 }?.let {
                    Text(
                        "到期：" + SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(it)),
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                rightsError?.let {
                    Text(it, color = Color(0xFFFFB4B4), style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        steps.forEach { step ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(step.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text(
                    step.status,
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        step.ok -> Color(0xFF63C98B)
                        step.status == "进行中…" -> Color(0xFFE0B44C)
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            step.detail?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        Button(
            enabled = !running && cookies.isLoggedIn,
            onClick = { claimNow() },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f)),
            shape = RoundedCornerShape(24.dp),
        ) {
            if (running) {
                CircularProgressIndicator(Modifier.height(18.dp).width(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onBackground)
                Spacer(Modifier.width(8.dp))
                Text("领取中…")
            } else {
                Text(if (cookies.isLoggedIn) "一键领取免费听权益" else "请先登录")
            }
        }

        // 参照 free_listen.html：领完还能再领，按钮文案用服务端 cardContent.actionTitle
        val actionTitle = rights?.cardContent?.actionTitle
            ?: rights?.cardContent?.amount?.let { "再领 $it ${rights?.cardContent?.unit ?: "分钟"}" }
            ?: "领取 30 分钟"
        if (cookies.isLoggedIn) {
            Spacer(Modifier.height(10.dp))
            Button(
                enabled = !running,
                onClick = { claimNow() },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2A2A2A)),
                shape = RoundedCornerShape(24.dp),
            ) { Text(actionTitle, color = Color(0xFFFF6B6B)) }
            if (rights?.rightsUpperLimit == true) {
                Text(
                    "今日已达领取上限",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFFF6B6B),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
        }
    }
}
