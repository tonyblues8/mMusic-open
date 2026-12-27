package cn.mmusic.app.ui.settings

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.mmusic.app.data.ThemeMode
import cn.mmusic.app.data.telemetry.CrashReporting
import cn.mmusic.app.data.SkipSettings
import cn.mmusic.app.data.config.AppConfig
import cn.mmusic.app.data.config.SkinGallery
import cn.mmusic.app.data.config.SkinGalleryLoad
import cn.mmusic.app.data.config.SkinDefinition
import cn.mmusic.app.data.config.SkinPack
import cn.mmusic.app.data.config.SkinPackStore
import cn.mmusic.app.data.config.sourcePlugins
import cn.mmusic.app.ui.theme.SkinRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 统一「设置」页（R-419 / R-417 / R-418 / R-420 / R-440）：
 * 外观（亮/暗/跟随系统 + 皮肤）、播放（连续播放/自动换源/重试/默认倍速）、
 * 缓存、关于与更新、高级配置（数据源与接口 / JSON 导入导出，默认收起）。
 * R-627：数据源与接口只放在高级配置展开区；普通用户用内置默认。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaybackSettingsScreen(
    onBack: () -> Unit,
    onOpenApiConfig: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val state by AppConfig.state.collectAsState()
    val packState by SkinPackStore.state.collectAsState()
    val speed by cn.mmusic.app.playback.PlaybackSpeed.speed.collectAsState()
    val themeMode by cn.mmusic.app.data.Settings.themeModeFlow.collectAsState()
    val metrics by cn.mmusic.app.playback.PlaybackMetrics.state.collectAsState()
    val scope = rememberCoroutineScope()

    var movieUrl by remember { mutableStateOf(AppConfig.movieBaseUrl) }
    var danmakuUrl by remember { mutableStateOf(AppConfig.danmakuBaseUrl) }
    var zjiaUrl by remember { mutableStateOf(AppConfig.zjiaBaseUrl) }
    var zjiaDanmakuUrl by remember { mutableStateOf(AppConfig.zjiaDanmakuBaseUrl) }
    var notice by remember { mutableStateOf<String?>(null) }
    var movieAdSkip by remember { mutableStateOf(SkipSettings.movieAdSkip(ctx)) }
    var confirmReset by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var packToDelete by remember { mutableStateOf<SkinPack?>(null) }
    var packEditor by remember { mutableStateOf<SkinPack?>(null) }
    var newSkinSeed by remember { mutableStateOf<SkinDefinition?>(null) }
    var exportPackId by remember { mutableStateOf<String?>(null) }
    var uploadPack by remember { mutableStateOf<SkinPack?>(null) }
    var gallery by remember { mutableStateOf<SkinGalleryLoad?>(null) }
    var advancedExpanded by rememberSaveable { mutableStateOf(false) }
    var installedExpanded by rememberSaveable { mutableStateOf(true) }
    var officialExpanded by rememberSaveable { mutableStateOf(true) }
    var galleryLoading by remember { mutableStateOf(false) }
    var downloadPackId by remember { mutableStateOf<String?>(null) }
    var downloadProgress by remember { mutableStateOf(0) }
    val elderActive = themeMode == ThemeMode.ELDER
    val activePack = packState.packs.firstOrNull { it.id == state.resolved.theme }
    val activeDef = activePack?.definition
    val currentBuiltIn = if (state.resolved.theme in SkinRegistry.names) state.resolved.theme else SkinRegistry.DEFAULT
    var showClearAllCache by remember { mutableStateOf(false) }
    var cacheMb by remember {
        mutableStateOf(cn.mmusic.app.playback.PlaybackCache.sizeBytes(ctx) / (1024 * 1024))
    }
    // 在线更新（从「我的」迁入设置）
    var updateInfo by remember { mutableStateOf<cn.mmusic.app.data.update.UpdateInfo?>(null) }
    var updateProgress by remember { mutableStateOf<Int?>(null) }
    var checkingUpdate by remember { mutableStateOf(false) }
    var showFeedbackDialog by remember { mutableStateOf(false) }
    var feedbackText by remember { mutableStateOf("") }
    var feedbackPage by remember { mutableStateOf("") }
    var feedbackContact by remember { mutableStateOf("") }

    // 表单每项都显示「当前 / 默认 / 来源/可恢复」：默认来自内置 PlaybackConfig()，来源只看
    // 设置页覆盖是否存在、config.json 是否改过该字段（插件/高级项会在对应行单独标注）。
    val builtin = remember { cn.mmusic.app.data.config.PlaybackConfig() }

    fun sourceOf(overridden: Boolean, fileDiffers: Boolean): String = when {
        overridden -> "设置页"
        fileDiffers -> "config.json"
        else -> "内置默认"
    }

    fun saveSite() {
        val o = state.overrides.copy(
            movieBaseUrl = AppConfig.normalizeUrl(movieUrl).ifBlank { null },
            danmakuBaseUrl = AppConfig.normalizeUrl(danmakuUrl).ifBlank { null },
            zjiaBaseUrl = AppConfig.normalizeUrl(zjiaUrl).ifBlank { null },
            zjiaDanmakuBaseUrl = AppConfig.normalizeUrl(zjiaDanmakuUrl).ifBlank { null },
        )
        AppConfig.setOverrides(o)
        notice = "已保存（这些项以设置页为准，优先于 config.json）"
    }

    fun checkUpdate() {
        if (checkingUpdate) return
        checkingUpdate = true
        scope.launch {
            val result = cn.mmusic.app.data.update.UpdateChecker.check(ctx, force = true)
            checkingUpdate = false
            when (result) {
                is cn.mmusic.app.data.update.UpdateChecker.Result.Newer -> updateInfo = result.info
                is cn.mmusic.app.data.update.UpdateChecker.Result.UpToDate -> android.widget.Toast.makeText(
                    ctx,
                    "已是最新版本（${cn.mmusic.app.data.update.UpdateChecker.currentVersion(ctx)}）",
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
                is cn.mmusic.app.data.update.UpdateChecker.Result.NotConfigured -> android.widget.Toast.makeText(
                    ctx, "还没有配置更新地址", android.widget.Toast.LENGTH_LONG,
                ).show()
                is cn.mmusic.app.data.update.UpdateChecker.Result.Failed -> android.widget.Toast.makeText(
                    ctx, result.message, android.widget.Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = runCatching { readText(ctx, uri) }.getOrNull()
            if (text == null) {
                notice = "读取文件失败"
            } else {
                val r = AppConfig.importText(text)
                notice = if (r.fatals.isNotEmpty()) {
                    "导入失败：" + r.issues.joinToString("；") { "${it.path}：${it.message}" }
                } else {
                    "已导入 config.json" + if (r.issues.isEmpty()) "" else "（有 ${r.issues.size} 条提示）"
                }
                if (r.fatals.isEmpty()) {
                    movieUrl = AppConfig.movieBaseUrl
                    danmakuUrl = AppConfig.danmakuBaseUrl
                    zjiaUrl = AppConfig.zjiaBaseUrl
                    zjiaDanmakuUrl = AppConfig.zjiaDanmakuBaseUrl
                }
            }
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            runCatching {
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(AppConfig.exportText().toByteArray()) }
            }.onSuccess { notice = "已导出当前配置" }.onFailure { notice = "导出失败：${it.message}" }
        }
    }
    // R-441：.mmskin 皮肤包（zip）导入/导出/模板
    val importPackLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = withContext(Dispatchers.IO) {
                    runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
                }
                if (bytes == null) {
                    notice = "读取皮肤包失败"
                } else {
                    val r = withContext(Dispatchers.IO) { SkinPackStore.importZip(bytes) }
                    if (!r.ok) {
                        notice = "皮肤包导入失败：" + r.issues.joinToString("；") { "${it.path}：${it.message}" }
                    } else {
                        val id = r.packId!!
                        AppConfig.setOverrides(AppConfig.state.value.overrides.copy(theme = id))
                        notice = if (r.updated) "已更新并启用皮肤包「${SkinPackStore.pack(id)?.label ?: id}」" else "已导入并启用皮肤包「${SkinPackStore.pack(id)?.label ?: id}」"
                    }
                }
            }
        }
    }
    val exportPackLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val id = exportPackId
        if (uri != null && id != null) {
            scope.launch {
                val bytes = withContext(Dispatchers.IO) { SkinPackStore.exportZip(id) }
                if (bytes == null) {
                    notice = "皮肤包不存在，无法导出"
                } else {
                    val ok = withContext(Dispatchers.IO) {
                        runCatching { ctx.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } }.isSuccess
                    }
                    notice = if (ok) "已导出皮肤包 $id.mmskin" else "导出失败"
                }
            }
        }
    }
    val exportTemplateLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            val def = activeDef
            scope.launch {
                val bytes = withContext(Dispatchers.IO) { SkinPackStore.templateZip(def) }
                val ok = withContext(Dispatchers.IO) {
                    runCatching { ctx.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } }.isSuccess
                }
                notice = if (ok) "已导出模板包 my-theme.mmskin（解压后加资源）" else "导出失败"
            }
        }
    }

    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("返回") }
            Text("设置", style = MaterialTheme.typography.titleMedium)
        }
        Text(
            "下面改的值优先于 config.json 和内置默认；只保存你手动改过的项，每项都能单独恢复。JSON 导入导出保留在页面底部的高级配置。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
        )
        notice?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }

        // ---------------- 外观 ----------------
        SettingsSection("外观") {
            Text("亮 / 暗色", style = MaterialTheme.typography.bodyMedium)
            SettingsChoiceRow(
                options = listOf(
                    ThemeMode.LIGHT.name to "亮色",
                    ThemeMode.DARK.name to "暗色",
                    ThemeMode.SYSTEM.name to "跟随系统",
                    ThemeMode.ELDER.name to "长者模式",
                ),
                selected = themeMode.name,
                onSelect = {
                    val m = runCatching { ThemeMode.valueOf(it) }.getOrDefault(ThemeMode.SYSTEM)
                    cn.mmusic.app.data.Settings.themeMode = m
                },
            )
            Text("内置皮肤（只读；默认 / 暖色 / 深蓝）", style = MaterialTheme.typography.bodyMedium)
            if (activePack != null) {
                Text(
                    "当前使用皮肤「${activePack.label}」；下方「我的皮肤」区可编辑/管理。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (elderActive) {
                Text(
                    "长者模式已启用系统预设外观；切回亮色/暗色/跟随系统后可编辑皮肤。系统预设：暗色高对比、字号放大、导航/播放/影视关键触控放大。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SkinRegistry.names.forEach { name ->
                    val label = SkinRegistry.label(name)
                    val selected = state.resolved.theme == name
                    if (selected) {
                        Button(onClick = {}, enabled = !elderActive) { Text("$label ✓") }
                    } else {
                        OutlinedButton(enabled = !elderActive, onClick = {
                            AppConfig.setOverrides(state.overrides.copy(theme = name))
                            notice = "皮肤已切换：$label"
                        }) { Text(label) }
                    }
                }
            }
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(enabled = !elderActive, onClick = {
                    newSkinSeed = builtinSkin(currentBuiltIn, "my-skin", "我的皮肤")
                }) { Text("复制为我的皮肤") }
            }
            Text(
                "内置皮肤只读；点「复制为我的皮肤」或下方「新建我的皮肤」进入一个统一编辑器（名称/颜色版式/资源，一次保存）。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            )
            if (elderActive) {
                Text(
                    "当前：长者模式系统预设（暗色高对比、字号放大、关键触控放大；只读，不可与自定义皮肤混用）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                )
            } else {
                val layoutNow = SkinRegistry.resolveLayout(state.resolved.theme, activeDef)
                Text(
                    "版式 tokens：字号 ×${layoutNow.fontScale} · 圆角 ${layoutNow.radiusSmall}/${layoutNow.radiusMedium}/${layoutNow.radiusLarge} · 间距 ${layoutNow.spacingSmall}/${layoutNow.spacingMedium}/${layoutNow.spacingLarge} · 小窗 圆角 ${layoutNow.miniCorner}/按钮 ${layoutNow.miniButton}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                )
            }
        }

        // ---------------- 我的皮肤（整包） ----------------
        SettingsSection("我的皮肤") {
            Text(
                "一个「我的皮肤」= 一个 .mmskin 包：名称、颜色/版式、亮/暗背景、字体、App 内开屏（静态/GIF/WebP）、默认 logo、图标槽位在同一个编辑器里改，保存一次。不改界面布局/位置/尺寸；系统启动页/桌面图标不在此包内。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            )
            if (elderActive) {
                Text(
                    "长者模式由系统预设接管外观，暂不使用皮肤包；切回其它模式后可管理。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "本地已安装（${packState.packs.size}）",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { installedExpanded = !installedExpanded }) {
                    Text(if (installedExpanded) "收起" else "展开")
                }
            }
            if (!installedExpanded) {
                Text("本地已安装列表已收起。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
            }
            if (installedExpanded) {
            packState.packs.forEach { pack ->
                val using = state.resolved.theme == pack.id
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)).padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(pack.label, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "id=${pack.id} · 作者 ${pack.author.ifBlank { "未署名" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                    )
                    if (pack.description.isNotBlank()) {
                        Text(pack.description, style = MaterialTheme.typography.bodySmall)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (using) {
                            Button(onClick = {}, enabled = !elderActive) { Text("使用中 ✓") }
                        } else {
                            OutlinedButton(enabled = !elderActive, onClick = {
                                AppConfig.setOverrides(state.overrides.copy(theme = pack.id))
                                notice = "我的皮肤已切换：${pack.label}"
                            }) { Text("使用") }
                        }
                        OutlinedButton(enabled = !elderActive, onClick = { packEditor = pack }) { Text("编辑") }
                        OutlinedButton(enabled = !elderActive, onClick = {
                            val r = SkinPackStore.duplicatePack(pack.id)
                            if (!r.ok) {
                                notice = "复制失败：" + r.issues.joinToString("；") { "${it.path}：${it.message}" }
                            } else {
                                val newId = r.packId!!
                                AppConfig.setOverrides(AppConfig.state.value.overrides.copy(theme = newId))
                                notice = "已复制为新包并启用：${SkinPackStore.pack(newId)?.label ?: newId}"
                            }
                        }) { Text("复制为新包") }
                        OutlinedButton(enabled = !elderActive, onClick = {
                            exportPackId = pack.id
                            exportPackLauncher.launch("${pack.id}.mmskin")
                        }) { Text("导出") }
                        OutlinedButton(enabled = !elderActive, onClick = { uploadPack = pack }) { Text("上传到社区") }
                        OutlinedButton(enabled = !elderActive, onClick = { packToDelete = pack }) { Text("删除") }
                    }
                }
            }
            if (packState.packs.isEmpty()) {
                Text("还没有导入皮肤包。先用「导出模板包」拿模板，或导入作者的 .mmskin。", style = MaterialTheme.typography.bodySmall)
            }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(enabled = !elderActive, onClick = {
                    newSkinSeed = builtinSkin(currentBuiltIn, "my-skin", "我的皮肤")
                }) { Text("新建我的皮肤") }
                OutlinedButton(enabled = !elderActive, onClick = {
                    importPackLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                }) { Text("导入皮肤包（.mmskin）") }
                OutlinedButton(enabled = !elderActive, onClick = {
                    exportTemplateLauncher.launch("my-theme.mmskin")
                }) { Text("导出模板包") }
            }
            Text(
                "模板使用当前颜色/版式作起点；解压后放 bg-light/bg-dark、font-body/font-title、splash、logo、icons/<槽位>，再 zip。格式与示例见 docs/skinpack-schema.md。导入同名 id 会更新该包。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            )
            SkinCommunitySection(
                currentTheme = state.resolved.theme,
                elderActive = elderActive,
                uploadPack = uploadPack,
                onDismissUpload = { uploadPack = null },
                onNotice = { notice = it },
            )

            // ---- 官方在线皮肤包（现有 mv.6deng.cn 服务器；只信任官方列表同源地址）----
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("官方在线皮肤包", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { officialExpanded = !officialExpanded }) {
                    Text(if (officialExpanded) "收起" else "展开")
                }
            }
            Text(
                "从官方列表下载官方示例包；下载后校验大小/SHA256 再导入。只接受官方列表同源文件，不做用户上传/商城。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(enabled = !elderActive && !galleryLoading, onClick = {
                    scope.launch {
                        galleryLoading = true
                        gallery = SkinGallery.loadIndex()
                        galleryLoading = false
                    }
                }) { Text(if (galleryLoading) "加载中…" else "刷新官方列表") }
                OutlinedButton(enabled = !elderActive, onClick = {
                    runCatching {
                        ctx.startActivity(
                            android.content.Intent(
                                android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse(SkinGallery.MAKER_URL),
                            )
                        )
                    }
                    notice = "已打开网页皮肤包制作器"
                }) { Text("网页制作器") }
            }
            if (!officialExpanded) {
                Text("官方皮肤列表已收起。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
            }
            if (officialExpanded) when (val g = gallery) {
                is SkinGalleryLoad.Error -> Text(g.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                is SkinGalleryLoad.Ok -> {
                    g.entries.forEach { entry ->
                        val installed = packState.packs.firstOrNull { it.id == entry.id }
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)).padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(entry.name.ifBlank { entry.id }, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                Text("官方", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                            Text(
                                "v${entry.version.ifBlank { "?" }} · ${entry.author.ifBlank { "mMusic" }} · ${"%.1f".format(entry.size / 1024.0 / 1024.0)}MB" + if (installed != null) " · 已安装" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                            )
                            if (entry.description.isNotBlank()) Text(entry.description, style = MaterialTheme.typography.bodySmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (installed != null) {
                                    Button(enabled = !elderActive, onClick = {},
                                        ) { Text(if (state.resolved.theme == entry.id) "使用中 ✓" else "使用") }
                                }
                                OutlinedButton(
                                    enabled = !elderActive && downloadPackId == null,
                                    onClick = {
                                        scope.launch {
                                            downloadPackId = entry.id
                                            downloadProgress = 0
                                            val r = SkinGallery.downloadAndImport(entry, onProgress = { downloadProgress = it })
                                            downloadPackId = null
                                            if (r.ok) {
                                                val id = r.packId!!
                                                AppConfig.setOverrides(AppConfig.state.value.overrides.copy(theme = id))
                                                notice = "已下载并启用官方皮肤包「${SkinPackStore.pack(id)?.label ?: entry.name}」"
                                            } else {
                                                notice = "官方包下载/导入失败：" + r.issues.joinToString("；") { "${it.path}：${it.message}" }
                                            }
                                        }
                                    },
                                ) { Text(if (downloadPackId == entry.id) "下载中 $downloadProgress%" else if (installed != null) "重新下载并导入" else "下载并导入") }
                            }
                        }
                    }
                }
                null -> Text("还没有加载官方列表。", style = MaterialTheme.typography.bodySmall)
            }
            packState.issues.forEach { issue ->
                Text(
                    "· ${issue.path}：${issue.message}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (issue.fatal) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                )
            }
        }

        // ---------------- 播放 ----------------
        SettingsSection("播放") {
            SettingsSwitchRow(
                title = "连续播放",
                subtitle = "开：播完自动接下一个，并记住上次位置；关：播完当前就停、不自动续播（「播放全部 / 电台 / 继续观看」仍连续）",
                checked = AppConfig.defaults.continuousPlayback,
                onCheckedChange = { on ->
                    AppConfig.setOverrides(state.overrides.copy(continuousPlayback = on))
                    cn.mmusic.app.player.Playback.refreshContinuousMode()
                    // R-423：立即生效——影视播放器（含悬浮窗）同步 pauseAtEnd，不等重开页面/重启
                    cn.mmusic.app.ui.movie.VideoSession.current()?.let { vp ->
                        runCatching { vp.pauseAtEndOfMediaItems = cn.mmusic.app.playback.ContinuousPolicy.pauseAtEnd(on) }
                    }
                    notice = if (on) "已开启连续播放" else "已关闭连续播放"
                },
            )
            ConfigFieldHint(
                current = if (AppConfig.defaults.continuousPlayback) "开" else "关",
                default = "开",
                source = sourceOf(
                    state.overrides.continuousPlayback != null,
                    state.hasFile && state.file.defaults.continuousPlayback != builtin.defaults.continuousPlayback,
                ),
                overridden = state.overrides.continuousPlayback != null,
            ) {
                AppConfig.setOverrides(state.overrides.copy(continuousPlayback = null))
                cn.mmusic.app.player.Playback.refreshContinuousMode()
                cn.mmusic.app.ui.movie.VideoSession.current()?.let { vp ->
                    runCatching {
                        vp.pauseAtEndOfMediaItems = cn.mmusic.app.playback.ContinuousPolicy.pauseAtEnd(
                            AppConfig.defaults.continuousPlayback,
                        )
                    }
                }
                notice = "已恢复连续播放为配置文件/默认值"
            }

            SettingsSwitchRow(
                title = "自动跳过影视广告",
                subtitle = "识别 HLS 片源里成对的广告断点并自动跳过；只对有广告标记的片源生效",
                checked = movieAdSkip,
                onCheckedChange = { on ->
                    movieAdSkip = on
                    SkipSettings.setMovieAdSkip(ctx, on)
                    notice = if (on) "已开启影视广告跳过" else "已关闭影视广告跳过"
                },
            )

            SettingsSwitchRow(
                title = "自动换源",
                subtitle = "片源失效/解码不支持时自动切下一个源（最多 2 次）",
                checked = AppConfig.defaults.autoSource,
                onCheckedChange = { on ->
                    AppConfig.setOverrides(state.overrides.copy(autoSource = on))
                    notice = if (on) "已开启自动换源" else "已关闭自动换源"
                },
            )
            ConfigFieldHint(
                current = if (AppConfig.defaults.autoSource) "开" else "关",
                default = "开",
                source = sourceOf(
                    state.overrides.autoSource != null,
                    state.hasFile && state.file.defaults.autoSource != builtin.defaults.autoSource,
                ),
                overridden = state.overrides.autoSource != null,
            ) {
                AppConfig.setOverrides(state.overrides.copy(autoSource = null))
                notice = "已恢复自动换源为配置文件/默认值"
            }

            Text("重试次数（0 = 不重试）", style = MaterialTheme.typography.bodyMedium)
            SettingsChoiceFlowRow(
                options = (0..5).map { it.toString() to it.toString() },
                selected = AppConfig.defaults.retry.toString(),
                onSelect = { v ->
                    AppConfig.setOverrides(state.overrides.copy(retry = v.toIntOrNull()))
                    notice = "已保存重试次数：$v"
                },
            )
            ConfigFieldHint(
                current = AppConfig.defaults.retry.toString(),
                default = builtin.defaults.retry.toString(),
                source = sourceOf(
                    state.overrides.retry != null,
                    state.hasFile && state.file.defaults.retry != builtin.defaults.retry,
                ),
                overridden = state.overrides.retry != null,
            ) {
                AppConfig.setOverrides(state.overrides.copy(retry = null))
                notice = "已恢复重试次数为配置文件/默认值"
            }

            Text("默认倍速（仅当前设备还没保存过倍速时使用）", style = MaterialTheme.typography.bodyMedium)
            SettingsChoiceFlowRow(
                options = cn.mmusic.app.playback.PlaybackSpeed.VALUES.map { v ->
                    cn.mmusic.app.playback.PlaybackSpeed.label(v) to v.toString()
                },
                selected = AppConfig.defaults.speed.toString(),
                onSelect = { v ->
                    AppConfig.setOverrides(state.overrides.copy(speed = v.toFloatOrNull()?.toDouble()))
                    notice = "已保存默认倍速：$v（已保存过的播放倍速仍以播放页为准）"
                },
            )
            ConfigFieldHint(
                current = cn.mmusic.app.playback.PlaybackSpeed.label(AppConfig.defaults.speed.toFloat()),
                default = cn.mmusic.app.playback.PlaybackSpeed.label(builtin.defaults.speed.toFloat()),
                source = sourceOf(
                    state.overrides.speed != null,
                    state.hasFile && state.file.defaults.speed != builtin.defaults.speed,
                ),
                overridden = state.overrides.speed != null,
            ) {
                AppConfig.setOverrides(state.overrides.copy(speed = null))
                notice = "已恢复默认倍速为配置文件/默认值"
            }
            Text(
                "当前设备播放倍速：${cn.mmusic.app.playback.PlaybackSpeed.label(speed)}（在播放页调过会记住，优先于这里的默认值）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            )
            Text(
                "自动清晰度（autoQuality）和模块开关（modules）当前版本是预留项、尚未生效；为避免假开关，不在表单里提供，保留在高级 JSON。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            )
        }

        // R-627：数据源与接口移入高级配置（默认收起的展开区）。

        // ---------------- 缓存与诊断 ----------------
        SettingsSection("缓存与诊断") {
            Text(
                "首帧：${metrics.firstFrameMs?.toString() ?: "—"} ms · 重缓冲：${metrics.rebufferCount} 次 / ${metrics.rebufferMs} ms",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            )
            Text(
                "视频缓存：${cacheMb} MB（上限 ${AppConfig.cache.maxMb} MB）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            )
            SettingsSwitchRow(
                title = "启用视频缓存",
                subtitle = "关闭后新播放不再写缓存；已有缓存可点下方清除",
                checked = AppConfig.cache.enabled,
                onCheckedChange = { on ->
                    AppConfig.setOverrides(state.overrides.copy(cacheEnabled = on))
                    notice = if (on) "已开启视频缓存" else "已关闭视频缓存（已有缓存保留，可清除）"
                },
            )
            ConfigFieldHint(
                current = if (AppConfig.cache.enabled) "开" else "关",
                default = "开",
                source = sourceOf(
                    state.overrides.cacheEnabled != null,
                    state.hasFile && state.file.cache.enabled != builtin.cache.enabled,
                ),
                overridden = state.overrides.cacheEnabled != null,
            ) {
                AppConfig.setOverrides(state.overrides.copy(cacheEnabled = null))
                notice = "已恢复视频缓存开关为配置文件/默认值"
            }
            Text("缓存上限（0 = 不缓存；上限变更在下次启动/缓存重建后生效）", style = MaterialTheme.typography.bodyMedium)
            SettingsChoiceFlowRow(
                options = listOf(
                    "0" to "0 MB", "64" to "64 MB", "128" to "128 MB",
                    "256" to "256 MB", "512" to "512 MB", "1024" to "1024 MB",
                ),
                selected = AppConfig.cache.maxMb.toString(),
                onSelect = { v ->
                    AppConfig.setOverrides(state.overrides.copy(cacheMaxMb = v.toIntOrNull()))
                    notice = "已保存缓存上限：$v MB（缓存重建/下次启动后生效）"
                },
            )
            ConfigFieldHint(
                current = "${AppConfig.cache.maxMb} MB",
                default = "${builtin.cache.maxMb} MB",
                source = sourceOf(
                    state.overrides.cacheMaxMb != null,
                    state.hasFile && state.file.cache.maxMb != builtin.cache.maxMb,
                ),
                overridden = state.overrides.cacheMaxMb != null,
            ) {
                AppConfig.setOverrides(state.overrides.copy(cacheMaxMb = null))
                notice = "已恢复缓存上限为配置文件/默认值"
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    if (cn.mmusic.app.ui.movie.VideoSession.current() != null) {
                        notice = "播放中，先关闭播放页再清播放缓存"
                    } else {
                        cn.mmusic.app.playback.PlaybackCache.clear(ctx)
                        cacheMb = cn.mmusic.app.playback.PlaybackCache.sizeBytes(ctx) / (1024 * 1024)
                        notice = "已清除播放缓存"
                    }
                }) { Text("清除播放缓存") }
                OutlinedButton(onClick = { showClearAllCache = true }) { Text("清除缓存") }
            }
            // R-595：两个按钮名字接近，界面明确区别（清除缓存不是播放缓存的超集）。
            Text(
                "区别：\n" +
                    "· 清除播放缓存：只清视频播放的分段缓存（video_cache）；播放中不能清，清完会重新缓冲。\n" +
                    "· 清除缓存：清播放快照、列表续播记录、搜索历史、图片缓存、播放地址缓存；不删下载文件、收藏/喜欢、播放历史、登录状态、设置，也不清视频播放缓存（video_cache）。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        // ---------------- 关于与更新 ----------------
        SettingsSection("关于与更新") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { checkUpdate() },
                    enabled = !checkingUpdate,
                ) { Text(if (checkingUpdate) "检查更新中…" else "检查更新") }
                OutlinedButton(onClick = {
                    android.widget.Toast.makeText(
                        ctx,
                        "mMusic ${cn.mmusic.app.data.update.UpdateChecker.currentVersion(ctx)}" +
                            "（versionCode ${cn.mmusic.app.data.update.UpdateChecker.currentVersionCode(ctx)}）",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }) { Text("关于版本") }
                OutlinedButton(onClick = {
                    val pm = ctx.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
                    if (pm?.isIgnoringBatteryOptimizations(ctx.packageName) == true) {
                        android.widget.Toast.makeText(ctx, "电池优化已关闭", android.widget.Toast.LENGTH_SHORT).show()
                    } else {
                        val ok = runCatching {
                            ctx.startActivity(
                                android.content.Intent(
                                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    android.net.Uri.parse("package:${ctx.packageName}"),
                                ),
                            )
                        }.isSuccess
                        if (!ok) android.widget.Toast.makeText(
                            ctx, "打不开系统设置，请手动到「设置 → 电池」放行 mMusic", android.widget.Toast.LENGTH_LONG,
                        ).show()
                    }
                }) { Text("关闭电池优化") }
            }
        }

        // ---------------- 帮助与反馈 ----------------
        SettingsSection("帮助与反馈") {
            Text(
                "遇到功能 bug、异常情况或使用建议，可以在这里直接提交；反馈会带上 App 版本和机型信息，走同一套 GlitchTip 上报。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { showFeedbackDialog = true }) { Text("反馈问题") }
        }

        // ---------------- 高级配置（JSON 导入/导出） ----------------
        SettingsSection("高级配置（数据源与接口 / JSON 导入导出）") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "仅高级用户：数据源与接口、JSON 导入/导出",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { advancedExpanded = !advancedExpanded }) {
                    Text(if (advancedExpanded) "收起" else "展开")
                }
            }
            if (advancedExpanded) {
            // R-627：数据源与接口的界面（从普通设置整段移到这里）
            SettingsSection("数据源与接口") {
            val maccmsPlugin = state.resolved.sourcePlugins("maccms").firstOrNull()
            OutlinedTextField(movieUrl, { movieUrl = it }, label = { Text("影视站点（Maccms）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (maccmsPlugin != null) {
                Text(
                    "当前影视站点由高级插件「${maccmsPlugin.id}」提供；下面的站点地址会被插件覆盖（插件 baseUrl 在高级 JSON 配置）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            ConfigFieldHint(
                current = AppConfig.movieBaseUrl,
                default = builtin.site.movie.baseUrl,
                source = if (maccmsPlugin != null) "插件 ${maccmsPlugin.id}" else sourceOf(
                    state.overrides.movieBaseUrl != null,
                    state.hasFile && state.file.site.movie.baseUrl != builtin.site.movie.baseUrl,
                ),
                overridden = state.overrides.movieBaseUrl != null,
            ) {
                AppConfig.setOverrides(state.overrides.copy(movieBaseUrl = null))
                movieUrl = AppConfig.movieBaseUrl
                notice = "已恢复影视站点为配置文件/默认值"
            }
            SettingsSwitchRow(
                title = "播放请求带 Referer",
                subtitle = "部分 CDN 防盗链需要；关掉后个别片源可能播不了",
                checked = AppConfig.movieReferer,
                onCheckedChange = { on ->
                    AppConfig.setOverrides(state.overrides.copy(movieReferer = on))
                    notice = if (on) "已开启 Referer" else "已关闭 Referer"
                },
            )
            ConfigFieldHint(
                current = if (AppConfig.movieReferer) "开" else "关",
                default = "开",
                source = sourceOf(
                    state.overrides.movieReferer != null,
                    state.hasFile && state.file.site.movie.referer != builtin.site.movie.referer,
                ),
                overridden = state.overrides.movieReferer != null,
            ) {
                AppConfig.setOverrides(state.overrides.copy(movieReferer = null))
                notice = "已恢复 Referer 为配置文件/默认值"
            }
            OutlinedTextField(danmakuUrl, { danmakuUrl = it }, label = { Text("影视弹幕站点（留空 = 跟随影视站点）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            ConfigFieldHint(
                current = AppConfig.danmakuBaseUrl.ifBlank { "跟随影视站点" },
                default = "跟随影视站点",
                source = sourceOf(
                    state.overrides.danmakuBaseUrl != null,
                    state.hasFile && state.file.site.danmaku.baseUrl != builtin.site.danmaku.baseUrl,
                ),
                overridden = state.overrides.danmakuBaseUrl != null,
            ) {
                AppConfig.setOverrides(state.overrides.copy(danmakuBaseUrl = null))
                danmakuUrl = AppConfig.danmakuBaseUrl
                notice = "已恢复弹幕站点为配置文件/默认值"
            }
            OutlinedTextField(zjiaUrl, { zjiaUrl = it }, label = { Text("Z家站点（9443 媒体站）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            ConfigFieldHint(
                current = AppConfig.zjiaBaseUrl,
                default = builtin.site.zjia.baseUrl,
                source = sourceOf(
                    state.overrides.zjiaBaseUrl != null,
                    state.hasFile && state.file.site.zjia.baseUrl != builtin.site.zjia.baseUrl,
                ),
                overridden = state.overrides.zjiaBaseUrl != null,
            ) {
                AppConfig.setOverrides(state.overrides.copy(zjiaBaseUrl = null))
                zjiaUrl = AppConfig.zjiaBaseUrl
                notice = "已恢复 Z家站点为配置文件/默认值"
            }
            OutlinedTextField(zjiaDanmakuUrl, { zjiaDanmakuUrl = it }, label = { Text("Z家弹幕站点（留空 = 跟随 Z家站点）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            ConfigFieldHint(
                current = AppConfig.zjiaDanmakuBaseUrl.ifBlank { "跟随 Z家站点" },
                default = "跟随 Z家站点",
                source = sourceOf(
                    state.overrides.zjiaDanmakuBaseUrl != null,
                    state.hasFile && state.file.site.zjia.danmakuBaseUrl != builtin.site.zjia.danmakuBaseUrl,
                ),
                overridden = state.overrides.zjiaDanmakuBaseUrl != null,
            ) {
                AppConfig.setOverrides(state.overrides.copy(zjiaDanmakuBaseUrl = null))
                zjiaDanmakuUrl = AppConfig.zjiaDanmakuBaseUrl
                notice = "已恢复 Z家弹幕站点为配置文件/默认值"
            }
            Text(
                "更新源固定为：私服 update.json（带 SHA-256）优先，失败时 GitHub Release 兜底；不再允许在设置里修改更新地址。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { saveSite() }) { Text("保存站点地址") }
                OutlinedButton(onClick = onOpenApiConfig) { Text("音乐 API 服务器") }
            }
            Text(
                "音乐 API：上方「音乐 API 服务器」入口优先；config.json 的 music.apiBase 作为兜底（高级）。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            )
            val plugins = state.resolved.plugins
            Text(
                if (plugins.isEmpty()) "数据源插件（plugins）：未配置；插件属于开发者配置，保留在高级 JSON。"
                else "数据源插件（plugins）：" + plugins.joinToString("、") { "${it.id}（${if (it.enabled) "启用" else "停用"}）" } +
                    "；属于开发者配置，保留在高级 JSON。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            )
            }
            Text(
                "这个入口是给批量部署、迁移、数据源插件等高级场景用的：上面是数据源与接口表单；config.json 里也可配置站点/API/模块/默认/缓存/插件。日常设置请用上面的普通表单，不用碰这些高级项。两处写同一份配置：内置默认 < config.json < 设置页表单。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            )
            Text(
                "仅高级 JSON 可用：plugins（数据源插件，开发者用）、autoQuality、modules（当前版本预留、不生效）。数据源键：site.movie.baseUrl、site.danmaku.baseUrl、site.zjia.baseUrl、site.zjia.danmakuBaseUrl、site.movie.referer、music.apiBase、plugins。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            )
            Text(
                "配置来源：${AppConfig.configuredFrom()}；文件：${state.path}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (state.issues.isNotEmpty()) {
                state.issues.forEach { issue ->
                    Text(
                        "· ${issue.path}：${issue.message}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (issue.fatal) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }) { Text("导入配置") }
                OutlinedButton(onClick = { exportLauncher.launch("mmusic-config.json") }) { Text("导出配置") }
                OutlinedButton(onClick = { AppConfig.reload(); notice = "已重新加载" }) { Text("重新加载") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { confirmReset = true }) { Text("恢复所有表单为默认") }
                OutlinedButton(onClick = { confirmDelete = true }) { Text("删除配置文件") }
            }
            }
        }

        Spacer(Modifier.height(20.dp))
    }

    if (newSkinSeed != null && !elderActive) {
        SkinEditorDialog(
            initial = newSkinSeed!!,
            onClose = { newSkinSeed = null },
        )
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("恢复所有表单为默认？") },
            text = { Text("只清掉在表单里改过的值，config.json 和内置默认保持不动。") },
            confirmButton = {
                TextButton(onClick = {
                    AppConfig.clearOverrides()
                    movieUrl = AppConfig.movieBaseUrl
                    danmakuUrl = AppConfig.danmakuBaseUrl
                    confirmReset = false
                    notice = "已恢复所有表单为配置文件/内置默认"
                }) { Text("恢复") }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("取消") } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除配置文件？") },
            text = { Text("会删除 filesDir/config.json，回到内置默认。设置页覆盖项不受影响。") },
            confirmButton = {
                TextButton(onClick = {
                    AppConfig.deleteConfigFile()
                    confirmDelete = false
                    notice = "已删除配置文件"
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
        )
    }
    packToDelete?.let { pack ->
        AlertDialog(
            onDismissRequest = { packToDelete = null },
            title = { Text("删除皮肤包？") },
            text = { Text("会删除「${pack.label}」（id=${pack.id}）和它的背景/字体/开屏/logo/图标。若正在使用，会切回内置默认。") },
            confirmButton = {
                TextButton(onClick = {
                    val wasActive = state.resolved.theme == pack.id
                    SkinPackStore.delete(pack.id)
                    if (wasActive) AppConfig.setOverrides(AppConfig.state.value.overrides.copy(theme = SkinRegistry.DEFAULT))
                    packToDelete = null
                    notice = "已删除皮肤包「${pack.label}」"
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { packToDelete = null }) { Text("取消") } },
        )
    }
    packEditor?.let { pack ->
        if (!elderActive) {
            SkinEditorDialog(
                initial = pack.definition,
                packId = pack.id,
                pack = pack,
                assets = pack.assets,
                onClose = { packEditor = null },
            )
        }
    }
    if (showFeedbackDialog) {
        AlertDialog(
            onDismissRequest = { showFeedbackDialog = false },
            title = { Text("反馈问题") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "请描述遇到的问题、在哪个页面、怎么复现。提交会带上 App 版本、机型和系统信息。",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedTextField(
                        value = feedbackText,
                        onValueChange = { feedbackText = it.take(2000) },
                        modifier = Modifier.fillMaxWidth().height(140.dp),
                        placeholder = { Text("例如：播放某首歌时闪退 / 某个按钮点了没反应") },
                        maxLines = 8,
                    )
                    OutlinedTextField(
                        value = feedbackPage,
                        onValueChange = { feedbackPage = it.take(120) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("问题页面 / 操作（可选）") },
                        placeholder = { Text("例如：播放页 / 搜索页 / Z家首页") },
                    )
                    OutlinedTextField(
                        value = feedbackContact,
                        onValueChange = { feedbackContact = it.take(120) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("联系方式（可选）") },
                        placeholder = { Text("邮箱 / 微信 / 手机号") },
                    )
                    Text(
                        "联系方式仅用于跟进问题；请勿填写密码、验证码等敏感信息。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = feedbackText.isNotBlank(),
                    onClick = {
                        val text = feedbackText.trim()
                        val page = feedbackPage.trim()
                        val contact = feedbackContact.trim()
                        feedbackText = ""
                        feedbackPage = ""
                        feedbackContact = ""
                        showFeedbackDialog = false
                        if (CrashReporting.isConfigured()) {
                            CrashReporting.captureFeedback(text, page, contact)
                            android.widget.Toast.makeText(ctx, "已提交，感谢反馈", android.widget.Toast.LENGTH_SHORT).show()
                        } else {
                            android.widget.Toast.makeText(ctx, "当前版本未配置反馈通道", android.widget.Toast.LENGTH_LONG).show()
                        }
                    },
                ) { Text("提交") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showFeedbackDialog = false
                    feedbackText = ""
                    feedbackPage = ""
                    feedbackContact = ""
                }) { Text("取消") }
                },
        )
    }
    if (showClearAllCache) {
        AlertDialog(
            onDismissRequest = { showClearAllCache = false },
            title = { Text("清除缓存") },
            text = {
                Text(
                    "将清除：播放快照、列表续播记录、搜索历史、图片缓存、播放地址缓存。\n\n" +
                        "不会删除：下载文件、收藏/喜欢、播放历史、登录状态、设置。\n\n" +
                        "这里不清视频播放缓存（video_cache）；只清视频缓存请用「清除播放缓存」。",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showClearAllCache = false
                    scope.launch {
                        cn.mmusic.app.data.CacheCleaner.clearAll(ctx)
                        android.widget.Toast.makeText(ctx, "缓存已清除", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }) { Text("清除") }
            },
            dismissButton = { TextButton(onClick = { showClearAllCache = false }) { Text("取消") } },
        )
    }

    // 发现新版本：下载进度 + 安装
    updateInfo?.let { info ->
        cn.mmusic.app.ui.update.UpdateDialog(
            info = info,
            progress = updateProgress,
            onDismiss = { updateInfo = null },
            onInstall = {
                val ready = info.localFile
                if (ready != null) {
                    cn.mmusic.app.ui.update.installApk(ctx, ready)
                } else {
                    scope.launch {
                        updateProgress = 0
                        val file = cn.mmusic.app.data.update.UpdateChecker.download(ctx, info.downloadUrl, expectedSha256 = info.sha256, expectedSize = info.size) { p -> updateProgress = p }
                        updateProgress = null
                        if (file != null) {
                            cn.mmusic.app.ui.update.installApk(ctx, file)
                        } else {
                            android.widget.Toast.makeText(ctx, "下载失败，检查网络后重试", android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                }
            },
        )
    }
}

private fun readText(ctx: Context, uri: android.net.Uri): String? =
    ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }

/** 每个配置项的「当前 / 默认 / 来源 / 恢复」提示（R-440：普通用户不用猜 JSON 优先级） */
@Composable
private fun ConfigFieldHint(
    current: String,
    default: String,
    source: String,
    overridden: Boolean,
    onReset: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "当前：$current · 默认：$default · 来源：$source",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (overridden) {
            TextButton(onClick = onReset) { Text("恢复默认", style = MaterialTheme.typography.bodySmall) }
        }
    }
}
