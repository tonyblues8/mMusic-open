package cn.mmusic.app.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cn.mmusic.app.data.config.AppConfig
import cn.mmusic.app.data.config.SkinAssetUpdate
import cn.mmusic.app.data.config.SkinAssets
import cn.mmusic.app.data.config.SkinCodec
import cn.mmusic.app.data.config.SkinColors
import cn.mmusic.app.data.config.SkinDefinition
import cn.mmusic.app.data.config.SkinLayout
import cn.mmusic.app.data.config.SkinPackStore
import cn.mmusic.app.data.config.SkinPack
import cn.mmusic.app.ui.theme.LocalSkinLayout
import cn.mmusic.app.ui.theme.MMusicTheme
import cn.mmusic.app.ui.theme.SkinRegistry
import cn.mmusic.app.ui.theme.SkinTokens
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * R-439：自定义皮肤编辑器（颜色 + 版式 tokens + 实时预览）。
 * - 只编辑外置自定义皮肤（单文件 skin.json）；内置 default/warm/midnight 只读，
 *   可以「从内置复制」作为起点；JSON 导入/导出仍保留在设置页皮肤区（高级）。
 * - 保存后自动把主题切到这个自定义皮肤；删除后回到内置默认。
 */

private data class SkinColorRole(
    val label: String,
    val get: (SkinColors) -> String,
    val set: (SkinColors, String) -> SkinColors,
)

/** 顺序与 SkinTokens 的 10 个颜色角色一一对应（用于预览取有效色） */
private val SKIN_COLOR_ROLES: List<SkinColorRole> = listOf(
    SkinColorRole("主色", { it.primary }, { c, v -> c.copy(primary = v) }),
    SkinColorRole("主色上的文字", { it.onPrimary }, { c, v -> c.copy(onPrimary = v) }),
    SkinColorRole("强调色", { it.secondary }, { c, v -> c.copy(secondary = v) }),
    SkinColorRole("强调色上的文字", { it.onSecondary }, { c, v -> c.copy(onSecondary = v) }),
    SkinColorRole("背景", { it.background }, { c, v -> c.copy(background = v) }),
    SkinColorRole("背景上的文字", { it.onBackground }, { c, v -> c.copy(onBackground = v) }),
    SkinColorRole("卡片表面", { it.surface }, { c, v -> c.copy(surface = v) }),
    SkinColorRole("卡片变体", { it.surfaceVariant }, { c, v -> c.copy(surfaceVariant = v) }),
    SkinColorRole("错误色", { it.error }, { c, v -> c.copy(error = v) }),
    SkinColorRole("错误上的文字", { it.onError }, { c, v -> c.copy(onError = v) }),
)

private val SKIN_TOKEN_ROLES: List<(SkinTokens) -> Color> = listOf(
    { it.primary }, { it.onPrimary }, { it.secondary }, { it.onSecondary },
    { it.background }, { it.onBackground }, { it.surface }, { it.surfaceVariant },
    { it.error }, { it.onError },
)

private val COLOR_PRESETS = listOf(
    "#FFFFFF", "#F7F7F7", "#F3F3F3", "#E8E8E8", "#BDBDBD", "#757575", "#424242", "#212121", "#121212", "#000000",
    "#B3261E", "#E53935", "#FF6B6B", "#E86A5A", "#FF9800", "#FFC107", "#FFEB3B",
    "#4CAF50", "#2E7D32", "#00BCD4", "#03A9F4", "#2196F3", "#3F51B5", "#4F7CFF",
    "#673AB7", "#9C27B0", "#E91E63", "#795548", "#A0662E", "#7A4E2D", "#F2E3CF", "#C08A52",
)

private fun hexOf(c: Color): String = "#%06X".format(c.toArgb() and 0xFFFFFF)

private fun parseHexColor(hex: String): Color? {
    val v = hex.trim()
    if (v.length != 7 || !v.startsWith("#")) return null
    return runCatching { Color(("FF" + v.substring(1)).toLong(16)) }.getOrNull()
}

/** 从内置皮肤生成一份可编辑的 SkinDefinition（深/亮两套颜色都显式写出） */
fun builtinSkin(name: String, id: String, label: String): SkinDefinition {
    fun colors(t: SkinTokens): SkinColors = SkinColors(
        primary = hexOf(t.primary), onPrimary = hexOf(t.onPrimary),
        secondary = hexOf(t.secondary), onSecondary = hexOf(t.onSecondary),
        background = hexOf(t.background), onBackground = hexOf(t.onBackground),
        surface = hexOf(t.surface), surfaceVariant = hexOf(t.surfaceVariant),
        error = hexOf(t.error), onError = hexOf(t.onError),
    )
    return SkinDefinition(
        version = 1, id = id, label = label,
        light = colors(SkinRegistry.resolve(name, dark = false)),
        dark = colors(SkinRegistry.resolve(name, dark = true)),
        layout = SkinLayout(),
    )
}

fun newCustomSkin(): SkinDefinition = builtinSkin(SkinRegistry.DEFAULT, "my-skin", "我的皮肤")

private fun rawColor(d: SkinDefinition, dark: Boolean, index: Int): String =
    SKIN_COLOR_ROLES[index].get(if (dark) d.dark else d.light)

private fun effectiveColor(d: SkinDefinition, dark: Boolean, index: Int): String =
    hexOf(SKIN_TOKEN_ROLES[index](SkinRegistry.resolve(d.id, dark, d)))

private fun withColor(d: SkinDefinition, dark: Boolean, index: Int, hex: String): SkinDefinition {
    val before = if (dark) d.dark else d.light
    val after = SKIN_COLOR_ROLES[index].set(before, hex)
    return if (dark) d.copy(dark = after) else d.copy(light = after)
}

@Composable
fun SkinEditorDialog(
    initial: SkinDefinition,
    onClose: () -> Unit,
    packId: String? = null,
    pack: SkinPack? = null,
    assets: SkinAssets = SkinAssets(),
) {
    var draft by remember(initial) { mutableStateOf(initial) }
    var darkMode by remember { mutableStateOf(true) }
    var pick by remember { mutableStateOf<Pair<Boolean, Int>?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var tab by remember { mutableIntStateOf(0) }
    val staged = remember { mutableStateMapOf<String, SkinAssetUpdate>() }
    var pendingSlot by remember { mutableStateOf<AssetSlot?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current

    fun saveAndApply() {
        val r = if (packId != null) {
            SkinPackStore.savePack(packId, draft, staged.values.toList())
        } else {
            SkinPackStore.createPack(draft, updates = staged.values.toList())
        }
        if (r.fatals.isNotEmpty() || r.packId == null) {
            notice = "保存失败：" + r.issues.joinToString("；") { "${it.path}：${it.message}" }
            return
        }
        AppConfig.setOverrides(AppConfig.state.value.overrides.copy(theme = r.packId))
        onClose()
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val slot = pendingSlot ?: return@rememberLauncherForActivityResult
        pendingSlot = null
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val name = displayName(ctx, uri)
                    val ext = extFor(ctx, uri, name)
                        ?: return@withContext "无法识别文件类型（支持 ${slot.allowedExt.joinToString("/")}）"
                    if (ext !in slot.allowedExt) {
                        return@withContext "「${slot.label}」只支持 ${slot.allowedExt.joinToString("/")}，选到的是 .$ext"
                    }
                    val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: return@withContext "无法读取文件"
                    val processed = if (slot.isFont) null else processSkinImage(slot, ext, bytes)
                    if (!slot.isFont && processed == null) {
                        return@withContext "图片无法解码，请换一张 PNG/JPG/WebP"
                    }
                    val finalBytes = processed?.bytes ?: bytes
                    val finalExt = processed?.ext ?: ext
                    val finalName = "${slot.base}.$finalExt"
                    staged[slot.base] = SkinAssetUpdate(slot.base, finalName, finalBytes)
                    if (processed != null) {
                        "已选择「${slot.label}」：$name；${processed.note}；保存后生效"
                    } else {
                        "已选择「${slot.label}」：$name，保存后生效"
                    }
                }.getOrElse { "读取失败：${it.message ?: "IO 错误"}" }
            }
            notice = result
            busy = false
        }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.fillMaxSize().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (packId != null) "编辑我的皮肤" else "新建我的皮肤",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onClose) { Text("取消") }
                    Button(onClick = { saveAndApply() }) { Text("保存并应用") }
                }
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                Text(
                    "一个编辑器：名称、颜色/版式、资源（logo/开屏/背景/字体/32 个图标槽位）。资源在保存时统一写入，取消则不生效；校验失败不落盘。内置皮肤只读。系统启动页/桌面图标不变，布局/位置/尺寸不变。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                )
                notice?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                OutlinedTextField(
                    value = draft.label,
                    onValueChange = { draft = draft.copy(label = it) },
                    label = { Text("皮肤名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                TabRow(selectedTabIndex = tab) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("颜色 / 版式") })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("资源（logo/开屏/图标…）") })
                }
                if (tab == 0) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("实时预览", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        if (darkMode) Button(onClick = { darkMode = true }) { Text("暗色") } else OutlinedButton(onClick = { darkMode = true }) { Text("暗色") }
                        Spacer(Modifier.width(6.dp))
                        if (!darkMode) Button(onClick = { darkMode = false }) { Text("亮色") } else OutlinedButton(onClick = { darkMode = false }) { Text("亮色") }
                    }
                    SkinPreview(draft, darkMode, assets)

                    Text("从内置复制（作为起点，不修改内置皮肤）", style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("default" to "默认", "warm" to "暖色", "midnight" to "深蓝").forEach { (name, label) ->
                            OutlinedButton(onClick = {
                                val copied = builtinSkin(name, draft.id, draft.label)
                                draft = draft.copy(light = copied.light, dark = copied.dark, layout = copied.layout)
                            }) { Text("从${label}复制") }
                        }
                    }

                    Text("颜色（${if (darkMode) "暗色" else "亮色"}）", style = MaterialTheme.typography.bodyMedium)
                    SKIN_COLOR_ROLES.forEachIndexed { index, role ->
                        val effective = effectiveColor(draft, darkMode, index)
                        val raw = rawColor(draft, darkMode, index)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(30.dp).clip(CircleShape)
                                    .background(parseHexColor(effective) ?: Color.Gray)
                                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                    .clickable { pick = darkMode to index },
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(role.label, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    if (raw.isBlank()) "跟随默认（点击色块修改）" else raw,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                )
                            }
                            Text(effective, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                        }
                    }

                    Text("版式 tokens", style = MaterialTheme.typography.bodyMedium)
                    LayoutSlider("字号缩放", draft.layout.fontScale, 0.85f..1.30f, "%.2f") {
                        draft = draft.copy(layout = draft.layout.copy(fontScale = it))
                    }
                    LayoutIntSlider("圆角 · 超小", draft.layout.radiusExtraSmall, 0..16) {
                        draft = draft.copy(layout = draft.layout.copy(radiusExtraSmall = it))
                    }
                    LayoutIntSlider("圆角 · 小", draft.layout.radiusSmall, 0..24) {
                        draft = draft.copy(layout = draft.layout.copy(radiusSmall = it))
                    }
                    LayoutIntSlider("圆角 · 中", draft.layout.radiusMedium, 0..32) {
                        draft = draft.copy(layout = draft.layout.copy(radiusMedium = it))
                    }
                    LayoutIntSlider("圆角 · 大", draft.layout.radiusLarge, 0..40) {
                        draft = draft.copy(layout = draft.layout.copy(radiusLarge = it))
                    }
                    LayoutIntSlider("圆角 · 超大", draft.layout.radiusExtraLarge, 0..48) {
                        draft = draft.copy(layout = draft.layout.copy(radiusExtraLarge = it))
                    }
                    LayoutIntSlider("间距 · 小", draft.layout.spacingSmall, 0..24) {
                        draft = draft.copy(layout = draft.layout.copy(spacingSmall = it))
                    }
                    LayoutIntSlider("间距 · 中", draft.layout.spacingMedium, 0..32) {
                        draft = draft.copy(layout = draft.layout.copy(spacingMedium = it))
                    }
                    LayoutIntSlider("间距 · 大", draft.layout.spacingLarge, 0..40) {
                        draft = draft.copy(layout = draft.layout.copy(spacingLarge = it))
                    }
                    LayoutIntSlider("小窗圆角", draft.layout.miniCorner, 0..32) {
                        draft = draft.copy(layout = draft.layout.copy(miniCorner = it))
                    }
                    LayoutIntSlider("小窗按钮大小", draft.layout.miniButton, 16..40) {
                        draft = draft.copy(layout = draft.layout.copy(miniButton = it))
                    }
                    LayoutSlider("小窗边框透明度", draft.layout.miniBorderAlpha, 0f..1f, "%.2f") {
                        draft = draft.copy(layout = draft.layout.copy(miniBorderAlpha = it))
                    }
                } else {
                    SkinResourcesSection(
                        pack = pack,
                        staged = staged,
                        busy = busy,
                        onPick = { slot ->
                            pendingSlot = slot
                            filePicker.launch(arrayOf("*/*"))
                        },
                        onRemove = { slot -> staged[slot.base] = SkinAssetUpdate(slot.base, null, null) },
                        onUndo = { slot -> staged.remove(slot.base) },
                    )
                }
                Text(
                    "保存后启用该皮肤；取消丢弃本次全部修改（包括资源选择）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                )
                }
            }
        }
    }

    pick?.let { (dark, index) ->
        ColorPickerDialog(
            roleLabel = SKIN_COLOR_ROLES[index].label,
            modeLabel = if (dark) "暗色" else "亮色",
            initial = rawColor(draft, dark, index).ifBlank { effectiveColor(draft, dark, index) },
            onDismiss = { pick = null },
            onPick = { hex ->
                draft = withColor(draft, dark, index, hex)
                pick = null
            },
        )
    }
}

@Composable
private fun SkinPreview(draft: SkinDefinition, dark: Boolean, assets: SkinAssets = SkinAssets()) {
    MMusicTheme(dark = dark, skin = draft.id, externalSkin = draft, assets = assets) {
        val layout = LocalSkinLayout.current
        Column(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.background).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("示例文字", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = {}) { Text("主按钮") }
                OutlinedButton(onClick = {}) { Text("次按钮") }
                Text("强调", color = MaterialTheme.colorScheme.secondary)
            }
            Surface(color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium) {
                Column(Modifier.fillMaxWidth().padding(10.dp)) {
                    Text("卡片表面", color = MaterialTheme.colorScheme.onSurface)
                    Text("卡片变体", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("错误提示", color = MaterialTheme.colorScheme.error)
                }
            }
            Box(
                Modifier.width(170.dp).height(96.dp)
                    .clip(RoundedCornerShape(layout.miniCorner.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = layout.miniBorderAlpha.coerceIn(0f, 1f)),
                        RoundedCornerShape(layout.miniCorner.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(layout.miniButton.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("▶", color = MaterialTheme.colorScheme.onPrimary)
                }
            }
            Text(
                "预览用当前值：miniCorner ${layout.miniCorner} / miniButton ${layout.miniButton} / 边框 ${"%.2f".format(layout.miniBorderAlpha)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
            )
        }
    }
}

@Composable
private fun LayoutSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, format: String, onChange: (Float) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(128.dp))
        Slider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.weight(1f))
        Text(format.format(value), style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(44.dp))
    }
}

@Composable
private fun LayoutIntSlider(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(128.dp))
        Slider(
            value = value.toFloat(), onValueChange = { onChange(it.roundToInt().coerceIn(range.first, range.last)) },
            valueRange = range.first.toFloat()..range.last.toFloat(), modifier = Modifier.weight(1f),
        )
        Text("$value", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(44.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorPickerDialog(
    roleLabel: String,
    modeLabel: String,
    initial: String,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    var input by remember(roleLabel, modeLabel, initial) { mutableStateOf(initial) }
    val valid = input.isBlank() || SkinCodec.isValidColor(input)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择颜色 · $roleLabel（$modeLabel）") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    COLOR_PRESETS.forEach { hex ->
                        val c = parseHexColor(hex) ?: Color.Gray
                        Box(
                            Modifier.size(32.dp).clip(CircleShape).background(c)
                                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                .clickable { input = hex },
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier.size(36.dp).clip(CircleShape)
                            .background(parseHexColor(input) ?: Color.Gray)
                            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                    )
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        label = { Text("颜色值（#RRGGBB）") },
                        singleLine = true,
                        isError = !valid,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (!valid) {
                    Text("格式应为 #RRGGBB（6 位十六进制）", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Text("点色块或输入颜色值；「跟随默认」= 用内置默认皮肤的该角色色。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    val v = input.trim()
                    onPick(if (v.isBlank()) "" else if (v.startsWith("#")) v.uppercase() else "#" + v.uppercase())
                },
            ) { Text("确定") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onPick("") }) { Text("跟随默认") }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        },
    )
}
