# 皮肤包（.mmskin）格式 —— R-441 / C 方向第一阶段（0.9.378 起；当前稳定版 0.9.404）

> 皮肤包是**整包资源主题**，与「外观」的亮/暗模式不是同一层：外观决定亮/暗，皮肤包提供颜色/版式 + 背景/字体/开屏/logo/固定图标等资源。
> 0.9.378 核心（颜色+有界版式、亮/暗背景、字体、App 内开屏静态/GIF/WebP、默认 logo/占位图、多包管理、模板）+ 0.9.379 固定图标槽位；0.9.384 统一「我的皮肤」编辑器并删除旧单文件皮肤；0.9.385 资源编辑器增加 JPG/JPEG 输入/自动处理/预览/同包缓存刷新与列表收起展开（图标/背景/开屏包内也支持 jpg/jpeg）；0.9.386 直接包 logo/logo-dark JPG/JPEG 也加载，背景收紧为 PNG/JPG/JPEG/WebP（拒绝 GIF）。
> 内置 default/warm/midnight 只读；长者模式仍是系统预设，盖过所有皮肤包。旧版单文件 `files/skin.json` 自 0.9.384 起已删除/不读取（不兼容）。

## 文件结构（zip，根目录）

```
manifest.json              必填
skin.json                  可选（颜色 + 有界版式；同 SkinDefinition 结构）
bg-light.png|jpg|jpeg|webp 可选（亮色页面背景）
bg-dark.png|jpg|jpeg|webp  可选（暗色页面背景）
font-body.ttf|otf          可选（正文字体）
font-title.ttf|otf         可选（标题字体；ttf/otf/ttc）
splash.png|jpg|jpeg|webp|gif 可选（App 内开屏；gif/webp 可动画）
logo.png|jpg|jpeg|webp     可选（界面内默认 logo / 懒加载占位；JPG 无透明）
logo-dark.png|jpg|jpeg|webp 可选（暗色模式 logo；缺省用 logo；JPG 无透明）
icons/<槽位>.png|jpg|jpeg|webp 可选（固定图标槽位；0.9.379 应用；0.9.385 UI 选 JPG 会自动转 PNG）
README.md                  可选（忽略）
```

**不支持**：任意布局/位置/尺寸/控件显隐/新增控件、代码/脚本/布局 DSL、系统启动页、系统桌面图标、在线商店。布局结构固定；只有 `skin.json` 里的有界 tokens 可调（字号 0.85~1.30、圆角/间距/小窗上限见 `SkinLayout`）。

## manifest.json

```json
{
  "format": 1,
  "id": "my-theme",
  "name": "我的主题",
  "author": "作者名",
  "description": "一段说明"
}
```

- `format` 只支持 `1`；`id` 1~40 位小写字母/数字/`._-`、以字母或数字开头，不能是 `default/warm/midnight/system-elder`（`custom` 自 0.9.384 起不再作为保留 id，可作为普通 id）；`name/author/description` 长度上限 60/40/300。
- 导入**同名 id = 更新**该包；不同 id = 新增。导入会自动切换使用。
- `skin.json` 的 `id/label` 若与 manifest 不一致，以 manifest 为准（非致命提示）。`skin.json` 可省略；省略时用默认颜色/默认版式（资源型包）。

## 资源规则

| 文件 | 作用 | 规则 |
|---|---|---|
| `bg-light.*` / `bg-dark.*` | 全局页面背景（除播放页/MV 等自带背景的页面） | 全屏铺满、不模糊；App 在背景上加 18% 底色遮罩保证可读；某模式下缺文件时用另一模式的文件；都没有则回退当前封面氛围底。支持 PNG/JPG/JPEG/WebP；背景是静态图，GIF 不接受（0.9.386 起校验拒绝） |
| `font-body.*` / `font-title.*` | 正文字体 / 标题字体 | 映射到 Material Typography 的 body/label 与 title/headline；不可逐控件设字号；缺省回退系统字体；字体授权由包作者负责 |
| `splash.*` | App 内开屏 | 冷启动时显示约 1.6s（App 控制，不阻塞启动）；支持静态图（PNG/JPG/JPEG/WebP）+ GIF/WebP 序列帧；系统启动页仍固定；长者模式不显示自定义开屏 |
| `logo.*` / `logo-dark.*` | 界面内默认 logo / 图片懒加载占位/失败回退 | 用于 `AppCover` 占位（当前是桌面图标），不改变系统桌面图标；暗色优先 `logo-dark`，缺省用 `logo`。0.9.386 起直接包内支持 PNG/JPG/JPEG/WebP；JPG 无透明 |
| `icons/<槽位>.*` | 固定槽位图标 | App 决定尺寸/位置；缺省回退 Material 图标；0.9.379 起应用。0.9.385 App 内选图接受 PNG/JPG/WebP，自动裁成 96×96 PNG；JPG 无透明通道；`.mmskin` 也接受 jpg/jpeg |
| `skin.json` | 颜色 20 角色（亮/暗各 10） + 版式 tokens | 与 0.9.375 的 SkinDefinition 相同；越界/错色回退默认并提示 |

**图标槽位**：`nav-music`、`nav-listen`、`nav-zhome`、`nav-movie`、`nav-mine`；`player-play`、`player-pause`、`player-prev`、`player-next`、`player-queue`、`player-favorite`、`player-download`、`player-comment`、`player-lyrics`、`player-repeat`；`mini-play`、`mini-pause`、`mini-close`、`mini-favorite`、`mini-download`；`movie-danmaku`、`movie-intro`、`movie-play`、`movie-pause`、`movie-fullscreen`、`movie-exit-fullscreen`、`movie-outro`、`movie-next`、`movie-favorite`；`mv-favorite`、`mv-download`、`mv-comment`。

## 安全与大小限制

- zip ≤ **40MB**；解压总量 ≤ **100MB**；文件数 ≤ **80**；`manifest.json` ≤ 64KB；`skin.json` ≤ 128KB；背景 ≤ 16MB；字体 ≤ 32MB；开屏 ≤ 24MB；logo ≤ 4MB；图标 ≤ 2MB（App 内选图会先自动处理，输入可大于最终限额，处理后仍按此校验）。
- 只允许上表白名单文件名（含 `icons/<槽位>.png|jpg|jpeg|webp`）；不允许绝对路径/`..`/反斜杠/重名；出现未知文件直接拒绝。
- 图片校验签名 + 尺寸（≤8192px）+ 可解码（动画开屏用 ImageDecoder 读头）；字体校验 ttf/otf/ttc 签名 + 系统可解析；任何资源校验失败则包导入失败（不写坏文件）。
- 不执行任何代码/脚本；包只作为静态资源读取。导入失败不会影响当前包/内置皮肤。
- 包存储在 `files/skinpacks/<id>/`；旧版 `files/skin.json` 已移除/不读取（0.9.384，不兼容）；`custom` 不再作为保留 id。

## 回退

- 某个资源缺失 → 对应资源回退（背景→另一模式背景→封面氛围；字体→系统字体；logo→桌面图标；图标→Material；开屏→不显示）；
- 整个包校验失败/被删除 → 切回内置默认皮肤；当前使用的包被删除时设置页会切回 `default`；
- 未知字段/未知颜色键等按既有规则忽略并给提示；不崩。

## 导入 / 导出 / 模板 / 示例

- 设置 → **我的皮肤**：新建我的皮肤、单个「编辑」（统一编辑器）、导入 `.mmskin`、导出、删除；可同时存在多个包；长者模式下禁用。
- 「导出模板包」：用当前颜色/版式生成 `my-theme.mmskin`（没有资源），解压加资源再 zip。
- 模板目录：[`docs/skinpack-template/`](skinpack-template/)；示例包：[`docs/skinpack-sample.mmskin`](skinpack-sample.mmskin)（绿色亮/暗背景 + 开屏 GIF + 紫色 logo + 导航图标；无字体）。
- 生成脚本：`scripts/make_skinpack_sample.py [输出.mmskin] [--font 字体] [--id id] [--name 名称] [--no-font]`。
- **官方包**（0.9.381；0.9.384 起 32 图标）：`docs/official-skins/` 的护眼绿/暗夜紫/纸墨；`index.json` 列出官方列表；`scripts/build_official_skins.py` 重建；`scripts/deploy-skins.sh` 部署到现有服务器 `https://mv.6deng.cn:8443/app/mMusic/skins/`。
- **网页制作器**（0.9.381）：`docs/skinpack-maker.html`（单文件本地，无外部依赖；选颜色/版式/背景/字体/开屏/logo/图标生成 `.mmskin`）；线上副本 `.../skins/maker.html`。
- **在线官方列表**（0.9.381）：设置 → 我的皮肤 →「官方在线皮肤包」刷新/下载；只接受官方 index 同源相对文件；下载校验大小 + SHA256 后导入；不做任意 URL 下载/用户上传/审核。
- **0.9.384 统一编辑器**：设置 → 我的皮肤 → 新建/编辑 → 名称 + 颜色/版式 + 资源（32 槽位）两个页签；资源暂存，保存一次原子写，取消丢弃；内置默认/暖色/深蓝只读可复制；旧单文件 `files/skin.json`/旧 JSON 导入导出/`SkinStore` 已删除（不兼容、不迁移）；`custom` 不再作为保留 id（可作为普通包 id）。
- **0.9.385 体验**：同包替换已有图标/logo/背景后保存立即刷新（缓存 key 含 mtime+size）；资源编辑器里图标/logo/背景/开屏可选 JPG/JPEG 并在 App 内自动处理（图标/logo 转 PNG，JPG 无透明）；资源编辑器逐槽位标注规则并显示当前/暂存图与实际占位预览；「本地已安装（N）」和「官方在线皮肤包」列表均可收起/展开（默认展开，不改变下载/编辑/删除逻辑）。
- **0.9.386 修复**：直接打包 `.mmskin` 的 logo/logo-dark JPG/JPEG 改为真正加载（0.9.385 只校验通过但读取忽略）；背景校验收紧为 PNG/JPG/JPEG/WebP，GIF 背景拒绝，与 UI/加载一致。JVM `SkinPackArchiveTest` 覆盖 `logo.jpg` 加载与 `bg-light.gif` 拒绝。

## 已知限制（0.9.386）

- 固定图标槽位已应用（0.9.384 起共 32 个，含播放器红心/下载/评论/歌词/重复、小窗、影视收藏、MV 红心/下载/评论）；未列出的图标仍 Material。
- 0.9.386 已解决直接包 logo/logo-dark JPG/JPEG 与背景 GIF 的校验/加载不一致；背景只接受 PNG/JPG/JPEG/WebP，logo/logo-dark 直接包支持 PNG/JPG/JPEG/WebP。
- 皮肤包内颜色/版式 token 可在 App 内编辑（0.9.380 P1）；0.9.385 起资源（logo/暗色 logo/开屏/亮暗背景/字体/32 个图标槽位）在统一编辑器「资源」页签选图/移除；每槽位行内标注格式/大小/自动处理规则，并显示当前/暂存图、实际占位（图标 22dp 亮/暗）、字体样例等实时预览。
- 背景作用于全局页面背景 + 音乐播放页/MV（音乐侧视频，0.9.383）；影视播放页仍黑底（保留 R-394）；不支持逐页/逐组件背景。
- 默认 logo 已接 AppCover（本地无封面条目已验证显示包 logo）；系统桌面图标不变。
- 不支持动画背景（开屏支持 GIF/WebP 动画）；系统启动页/桌面图标不可由包改。
- 官方在线列表仍仅 3 套官方包（同源 + SHA/大小校验）；0.9.387 起另有社区列表（Maccms 登录、管理员先审后发，v1 免费）；0.9.388 起 7443 网页制作器可直传社区/发送 8 位取件码到 App，网页用独立令牌避免踢掉手机；官方 maker 仍由 8443 提供。
