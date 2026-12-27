package cn.mmusic.app.ui.settings

import cn.mmusic.app.data.model.toHttps
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.config.AppConfig
import cn.mmusic.app.data.config.SkinCommunityApi
import cn.mmusic.app.data.config.SkinCommunityItem
import cn.mmusic.app.data.config.SkinCommunityLoad
import cn.mmusic.app.data.config.SkinCommunityMyItem
import cn.mmusic.app.data.config.SkinCommunityMyLoad
import cn.mmusic.app.data.config.SkinPack
import cn.mmusic.app.data.config.SkinPackStore
import cn.mmusic.app.data.maccms.MaccmsAuth
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun communityStatus(status: Int): String = when (status) {
    0 -> "待审核"
    1 -> "已通过"
    2 -> "已拒绝"
    3 -> "已被新版本替换"
    4 -> "已撤回"
    else -> "未知状态"
}

/**
 * P3④ v1：社区皮肤（用户上传，Maccms 登录，管理员先审后发）。
 * 列表公开；上传、我的上传、举报需要 Maccms 账号。v1 免费，不显示购买。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SkinCommunitySection(
    currentTheme: String,
    elderActive: Boolean,
    uploadPack: SkinPack?,
    onDismissUpload: () -> Unit,
    onNotice: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val auth by MaccmsAuth.state.collectAsState()
    // 登录/退出会变化；换 API 实例让新 cookie jar 重新读取持久化的 Maccms 会话。
    val api = remember(auth.user?.user_id) { SkinCommunityApi(ctx) }
    val packState by SkinPackStore.state.collectAsState()
    val loggedIn = auth.user != null
    var expanded by rememberSaveable { mutableStateOf(true) }
    var listLoad by remember { mutableStateOf<SkinCommunityLoad?>(null) }
    var loading by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var myExpanded by rememberSaveable { mutableStateOf(false) }
    var myLoad by remember { mutableStateOf<SkinCommunityMyLoad?>(null) }
    var myLoading by remember { mutableStateOf(false) }
    var downloadId by remember { mutableStateOf<Long?>(null) }
    var downloadProgress by remember { mutableStateOf(0) }
    var detailItem by remember { mutableStateOf<SkinCommunityItem?>(null) }
    var reportItem by remember { mutableStateOf<SkinCommunityItem?>(null) }
    var reportReason by remember { mutableStateOf("") }
    var reporting by remember { mutableStateOf(false) }
    var myWithdrawing by remember { mutableStateOf<Long?>(null) }
    var pickCode by rememberSaveable { mutableStateOf("") }
    var claiming by remember { mutableStateOf(false) }

    fun reloadList(append: Boolean = false) {
        if (loading) return
        scope.launch {
            loading = true
            val page = if (append) ((listLoad as? SkinCommunityLoad.Ok)?.items?.size?.div(20) ?: 0) + 1 else 1
            val r = api.loadList(page = page, query = query.trim())
            loading = false
            if (r is SkinCommunityLoad.Error) {
                listLoad = r
                onNotice(r.message)
                return@launch
            }
            if (append && listLoad is SkinCommunityLoad.Ok && r is SkinCommunityLoad.Ok) {
                val old = listLoad as SkinCommunityLoad.Ok
                listLoad = SkinCommunityLoad.Ok(old.items + r.items, r.total)
            } else {
                listLoad = r
            }
        }
    }

    fun reloadMy() {
        if (myLoading) return
        if (!loggedIn) {
            onNotice("请先在「我的 → 账号」登录 mMusic 账号")
            return
        }
        scope.launch {
            myLoading = true
            myLoad = api.loadMy()
            myLoading = false
        }
    }

    fun download(item: SkinCommunityItem) {
        if (downloadId != null) return
        downloadId = item.skin_id
        downloadProgress = 0
        scope.launch {
            val r = api.downloadAndImport(item, onProgress = { downloadProgress = it })
            downloadId = null
            if (r.ok) {
                val id = r.packId!!
                AppConfig.setOverrides(AppConfig.state.value.overrides.copy(theme = id))
                onNotice("已下载并启用社区皮肤「${SkinPackStore.pack(id)?.label ?: item.name}」")
            } else {
                onNotice("社区皮肤下载/导入失败：" + r.issues.joinToString("；") { "${it.path}：${it.message}" })
            }
        }
    }

    fun claimFromWeb() {
        if (claiming) return
        if (!loggedIn) {
            onNotice("请先在「我的 → 账号」用同一 Maccms 账号登录，再取件")
            return
        }
        scope.launch {
            claiming = true
            val r = api.claimDevicePack(pickCode)
            claiming = false
            if (r.ok) {
                val id = r.packId!!
                AppConfig.setOverrides(AppConfig.state.value.overrides.copy(theme = id))
                onNotice("已从网页取件并启用「${SkinPackStore.pack(id)?.label ?: id}」")
                pickCode = ""
            } else {
                onNotice("网页取件失败：" + r.issues.joinToString("；") { "${it.path}：${it.message}" })
            }
        }
    }

    LaunchedEffect(Unit) {
        if (listLoad == null) reloadList()
    }
    LaunchedEffect(myExpanded, loggedIn) {
        if (myExpanded && loggedIn && myLoad == null) reloadMy()
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("社区皮肤（用户上传）", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "收起" else "展开") }
    }
    Text(
        "Maccms 账号用户上传，Maccms 后台管理员先审后发；审核通过后才会出现在这里。v1 免费分享（付费未开放）；不要上传无授权的图片、字体、图标或音乐素材。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
    )
    if (!expanded) {
        Text("社区皮肤列表已收起。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
    }
    if (expanded) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("按名称搜索社区皮肤") },
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(enabled = !elderActive && !loading, onClick = { reloadList() }) { Text(if (loading) "搜索中…" else "刷新/搜索") }
            OutlinedButton(enabled = !elderActive, onClick = {
                myExpanded = !myExpanded
                if (myExpanded) reloadMy()
            }) { Text(if (myExpanded) "收起我的上传" else "我的上传") }
        }
        Text("从电脑网页取件（发送到手机）", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
        Text("电脑打开 7443 版网页制作器并登录同一 Maccms 账号 → 生成皮肤 → 发送到手机；取件码 8 位、30 分钟内有效、只能取一次。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = pickCode,
                onValueChange = { v -> pickCode = v.uppercase().filter { it.isLetterOrDigit() }.take(8) },
                singleLine = true,
                label = { Text("8 位取件码") },
                modifier = Modifier.weight(1f),
            )
            Button(enabled = loggedIn && !elderActive && !claiming && pickCode.length == 8, onClick = { claimFromWeb() }) {
                Text(if (claiming) "取件中…" else "取件并导入")
            }
        }
        if (!loggedIn) {
            Text("上传/我的上传/举报需要登录 mMusic 账号（我的 → 账号，Maccms）。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        when (val l = listLoad) {
            is SkinCommunityLoad.Error -> Text(l.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            is SkinCommunityLoad.Ok -> {
                if (l.items.isEmpty()) Text("社区还没有通过审核的皮肤包。", style = MaterialTheme.typography.bodySmall)
                l.items.forEach { item ->
                    val installed = packState.packs.firstOrNull { it.id == item.manifest_id }
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val cover = api.coverUrl(item)
                            if (cover != null) {
                                AsyncImage(
                                    model = cover?.toHttps(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)),
                                )
                            }
                            Column(Modifier.weight(1f).padding(start = if (cover != null) 10.dp else 0.dp)) {
                                Text(item.name.ifBlank { item.manifest_id }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "v${item.version_no} · ${item.author.ifBlank { "未署名" }} · 上传者 ${item.uploader.ifBlank { "未知" }} · ${"%.1f".format(item.file_size / 1024.0 / 1024.0)}MB · 下载 ${item.download_count}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (item.description.isNotBlank()) Text(item.description, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (installed != null) {
                                Button(enabled = !elderActive, onClick = {
                                    AppConfig.setOverrides(AppConfig.state.value.overrides.copy(theme = item.manifest_id))
                                    onNotice("已切换到社区皮肤「${installed.label}」")
                                }) { Text(if (currentTheme == item.manifest_id) "使用中 ✓" else "使用") }
                            }
                            OutlinedButton(
                                enabled = !elderActive && downloadId == null,
                                onClick = { download(item) },
                            ) { Text(if (downloadId == item.skin_id) "下载中 $downloadProgress%" else if (installed != null) "重新下载并导入" else "下载并导入") }
                            OutlinedButton(enabled = !elderActive, onClick = { detailItem = item }) { Text("详情") }
                        }
                    }
                }
                if (l.items.size < l.total) {
                    OutlinedButton(enabled = !loading, onClick = { reloadList(append = true) }) { Text("加载更多") }
                }
            }
            null -> Text("还没有加载社区列表。", style = MaterialTheme.typography.bodySmall)
        }
        if (myExpanded) {
            Text("我的上传", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
            when (val m = myLoad) {
                is SkinCommunityMyLoad.Error -> Text(m.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                is SkinCommunityMyLoad.Ok -> {
                    if (m.items.isEmpty()) Text("你还没有上传过皮肤包。", style = MaterialTheme.typography.bodySmall)
                    m.items.forEach { item ->
                        CommunityMyRow(
                            item = item,
                            enabled = !elderActive && myWithdrawing == null,
                            onWithdraw = {
                                if (myWithdrawing != null) return@CommunityMyRow
                                myWithdrawing = item.version_id
                                scope.launch {
                                    val r = api.withdraw(item.version_id)
                                    myWithdrawing = null
                                    onNotice(if (r.code == 1) "已撤回待审核版本" else "撤回失败：${r.message}")
                                    if (r.code == 1) reloadMy()
                                }
                            },
                        )
                    }
                }
                null -> Text("还没有加载我的上传。", style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    uploadPack?.let { pack ->
        CommunityUploadDialog(
            pack = pack,
            loggedIn = loggedIn,
            api = api,
            onNotice = onNotice,
            onUploaded = {
                onDismissUpload()
                myExpanded = true
                myLoad = null
                reloadMy()
            },
            onDismiss = onDismissUpload,
        )
    }

    detailItem?.let { item ->
        val installed = packState.packs.firstOrNull { it.id == item.manifest_id }
        AlertDialog(
            onDismissRequest = { detailItem = null },
            title = { Text(item.name.ifBlank { item.manifest_id }) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("包 id：${item.manifest_id}")
                    Text("作者：${item.author.ifBlank { "未署名" }}")
                    Text("上传者：${item.uploader.ifBlank { "未知" }}")
                    Text("版本：v${item.version_no} · 大小：${"%.1f".format(item.file_size / 1024.0 / 1024.0)}MB · 下载 ${item.download_count}")
                    if (item.description.isNotBlank()) Text(item.description)
                    Text("v1 免费分享；付费/订单未开放。", style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (installed != null) {
                            Button(enabled = !elderActive, onClick = {
                                AppConfig.setOverrides(AppConfig.state.value.overrides.copy(theme = item.manifest_id))
                                detailItem = null
                                onNotice("已切换到社区皮肤「${installed.label}」")
                            }) { Text(if (currentTheme == item.manifest_id) "使用中 ✓" else "使用") }
                        }
                        OutlinedButton(enabled = !elderActive && downloadId == null, onClick = { download(item) }) { Text(if (downloadId == item.skin_id) "下载中 $downloadProgress%" else "下载并导入") }
                        OutlinedButton(enabled = !elderActive && loggedIn, onClick = {
                            detailItem = null
                            reportItem = item
                            reportReason = ""
                        }) { Text("举报") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { detailItem = null }) { Text("关闭") } },
        )
    }

    reportItem?.let { item ->
        AlertDialog(
            onDismissRequest = { reportItem = null },
            title = { Text("举报「${item.name.ifBlank { item.manifest_id }}」") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("请说明侵权、违规或无法使用的原因；管理员会处理。", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = reportReason,
                        onValueChange = { reportReason = it },
                        placeholder = { Text("举报原因") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = !reporting && reportReason.isNotBlank() && loggedIn, onClick = {
                    reporting = true
                    scope.launch {
                        val r = api.report(item.skin_id, reportReason.trim())
                        reporting = false
                        reportItem = null
                        onNotice(if (r.code == 1) "已提交举报" else "举报失败：${r.message}")
                    }
                }) { Text(if (reporting) "提交中…" else "提交举报") }
            },
            dismissButton = { TextButton(onClick = { reportItem = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun CommunityMyRow(
    item: SkinCommunityMyItem,
    enabled: Boolean,
    onWithdraw: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text("${item.name.ifBlank { item.manifest_id }} · v${item.version_no} · ${communityStatus(item.status)}", style = MaterialTheme.typography.bodySmall)
        if (item.review_note.isNotBlank()) Text("审核意见：${item.review_note}", style = MaterialTheme.typography.labelSmall)
        if (item.status == 0) {
            OutlinedButton(enabled = enabled, onClick = onWithdraw) { Text("撤回待审核版本") }
        }
    }
}

@Composable
private fun CommunityUploadDialog(
    pack: SkinPack,
    loggedIn: Boolean,
    api: SkinCommunityApi,
    onNotice: (String) -> Unit,
    onUploaded: () -> Unit,
    onDismiss: () -> Unit,
) {
    var checked by remember(pack.id) { mutableStateOf(false) }
    var note by remember(pack.id) { mutableStateOf("") }
    var uploading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { if (!uploading) onDismiss() },
        title = { Text("上传到社区") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("即将上传「${pack.label}」（${pack.id}）。管理员先审后发；审核通过后才会公开，v1 免费分享。")
                Text("请确认你拥有包内图片、字体、图标和音乐素材的授权或合法来源：", style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = checked, onCheckedChange = { checked = it }, enabled = loggedIn && !uploading)
                    Text("我确认拥有授权或合法来源")
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { if (it.length <= 255) note = it },
                    label = { Text("授权/来源说明（可选，最多 255 字）") },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = loggedIn && !uploading,
                )
                if (!loggedIn) Text("请先在「我的 → 账号」登录 mMusic（Maccms）账号。", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(enabled = loggedIn && checked && !uploading, onClick = {
                uploading = true
                scope.launch {
                    val bytes = withContext(Dispatchers.IO) { SkinPackStore.exportZip(pack.id) }
                    if (bytes == null) {
                        uploading = false
                        onNotice("导出当前包失败，无法上传")
                        return@launch
                    }
                    val r = api.upload(pack.id, bytes, note.trim())
                    uploading = false
                    if (r.code == 1) {
                        onNotice("已上传，等待管理员审核")
                        onUploaded()
                    } else {
                        onNotice("上传失败：${r.message}")
                    }
                }
            }) { Text(if (uploading) "上传中…" else "上传") }
        },
        dismissButton = { TextButton(enabled = !uploading, onClick = onDismiss) { Text("取消") } },
    )
}
