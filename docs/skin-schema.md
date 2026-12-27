# 包内 `skin.json`（SkinDefinition）字段与版式说明

> **当前只作为 `.mmskin` 包内的 `skin.json` 字段参考**；包结构/资源/校验以 [`skinpack-schema.md`](skinpack-schema.md) 为准。
>
> 旧版的独立文件 `files/skin.json`（单自定义皮肤、设置里「新建/编辑自定义皮肤」、旧 JSON 导入/导出、`SkinStore`、`custom` 保留 id）自 **0.9.384** 起已全部删除、不再读取；不迁移、不兼容。旧文件即使还在磁盘也不会被读取。
>
> 当前 App 内编辑走「设置 → 我的皮肤」统一编辑器（`docs/skinpack-editor-unification.md`）；内置 `default` / `warm` / `midnight` 只读，长者模式 `system-elder` 盖过所有皮肤包。代码：`data/config/SkinConfig.kt`（`SkinCodec` 解析/校验）、`ui/theme/SkinTokens.kt` / `ui/theme/SkinLayoutTokens.kt`（应用）；存储/校验在 `SkinPackStore` / `SkinPackArchive`。

## 字段

| 键 | 类型 | 说明 |
|---|---|---|
| `version` | int | 只支持 `1` |
| `id` | string | 皮肤 id；应与包 `manifest.json` 的 id 一致；不能与内置 `default/warm/midnight` 或保留名 `system-elder` 同名（`custom` 自 0.9.384 起不再作为保留 id，可作为普通 id） |
| `label` | string | 设置页显示名；留空 = id；与 manifest 冲突时以 manifest 为准（非致命提示） |
| `light` / `dark` | object | 亮色/深色两套颜色；每套可只写一部分 |
| `light.primary` 等 | string `#RRGGBB` | 支持角色：`primary` `onPrimary` `secondary` `onSecondary` `background` `onBackground` `surface` `surfaceVariant` `error` `onError` |

## 规则

- 省略/写错某个颜色 → 该角色回退内置 `default` 同色角色的值，并给一条提示；
- 整个 `/包内 skin.json` 坏 / 版本不对 / id 为空或与内置同名 → 该包校验失败/不写入，或省略 `skin.json` 时用默认颜色/默认版式；
- 包内 `skin.json` 可省略（资源型包）；manifest 中 id/name 决定包名和当前 id；
- 语义强调色（0.9.365 起）统一走 `secondary`（默认皮肤 secondary = 原 MMusicRed）；
- 旧独立文件的“导入会覆盖 `files/skin.json`”“删除自定义皮肤回默认”等操作已不存在，不要在文档/脚本里再引用。

## 示例

见 `docs/skin-template.json`（该 JSON 可作为 `.mmskin` 包内 `skin.json` 的起点；包还需要 `manifest.json` 和可选资源文件）。

## 在 App 里编辑（当前统一编辑器）

路径：设置 → 我的皮肤 →「新建我的皮肤」/ 包卡片「编辑」/ 内置皮肤「复制为我的皮肤」。

- **颜色/版式**：亮色/暗色各 10 个颜色角色（主色、主色文字、强调色、强调色文字、背景、背景文字、卡片表面、卡片变体、错误色、错误文字），用调色板 + `#RRGGBB`；版式用滑杆。
- **资源**：同一个编辑器的「资源（logo/开屏/图标…）」页签；logo/暗色 logo/开屏/亮暗背景/正文字体/标题字体/32 个图标槽位；**一次保存统一写入，取消丢弃**，资源先暂存（`SkinAssetUpdate`）。
- **实时预览**：每个槽位显示当前/暂存图；图标显示亮/暗 22dp 实际占位；logo/背景/开屏缩略图；字体显示示例文本；选图后提示自动处理结果。
- **输入格式**：编辑器里图标/logo/背景/开屏可选 PNG/JPG/JPEG/WebP（开屏另支持 GIF）；字体 TTF/OTF。图标自动中心裁 96×96 PNG，logo 转 PNG；JPG 无透明通道、白底保留；透明请用 PNG/WebP。0.9.386 起直接打包的 `.mmskin` 内 logo/logo-dark 也支持 PNG/JPG/JPEG/WebP；背景支持 PNG/JPG/JPEG/WebP（GIF 拒绝；0.9.386 起校验与加载一致）。各槽位大小/尺寸/自动处理规则见资源编辑器行内和 `skinpack-schema.md`。
- **多个我的皮肤**：`.mmskin` 包可多包并存；同一编辑器只改当前包；改名不改 id；复制为我的皮肤会生成新包并启用。

## 版式 tokens（0.9.366 第二步；仍在包内 `skin.json` 的 `layout`）

顶层 `layout` 对象（与明暗无关；全部可省；超范围/写错 → 该字段提示并回退默认）：

| 键 | 类型 | 默认 | 范围 | 作用 |
|---|---|---|---|---|
| `fontScale` | float | `1.0` | 0.85~1.30 | 全局字号缩放（Material Typography 的 fontSize/lineHeight） |
| `radiusExtraSmall` / `radiusSmall` / `radiusMedium` / `radiusLarge` / `radiusExtraLarge` | int(dp) | `4/8/12/16/28` | 0~16/24/32/40/48 | 映射 Material3 `Shapes`（对话框、输入框、按钮等用 shapes 的控件） |
| `spacingSmall` / `spacingMedium` / `spacingLarge` | int(dp) | `8/12/16` | 0~24/32/40 | 共享设置页布局的间距 |
| `miniCorner` | int(dp) | `12` | 0~32 | 悬浮视频小窗的圆角（画面裁切 + 边框） |
| `miniButton` | int(dp) | `24` | 16~40 | 小窗里的播放/暂停、关闭按钮大小（图标按比例缩放） |
| `miniBorderAlpha` | float | `0.9` | 0~1 | 深色下小窗边框的不透明度 |

已知边界：字号缩放只作用于用 `MaterialTheme.typography` 的文本（页面里仍有硬编码 `fontSize` 的文本未迁移）；间距 tokens 目前只被共享设置页组件使用；细节见 HANDOFF。

## 与 .mmskin 的关系

- `manifest.json` 必填（format/id/name/author/description）；`skin.json` 可选。
- 资源（背景/字体/开屏/logo/图标）在包根目录，写入/校验限制见 `docs/skinpack-schema.md`。
- 颜色/版式和其他资源由同一个统一编辑器保存，写入前 `SkinPackArchive.validate` + `validateResources`，失败不落盘。
