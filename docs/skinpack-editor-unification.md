# R-447：统一「我的皮肤」编辑器（0.9.384 实施；0.9.385 后续已接入）

> 用户："既然不考虑向下兼容，为何一些旧的功能和文件还需要保留和升级呢？" → 随后确认："ok"。
> 最终决定：**不兼容就不保留、不迁移**；旧单文件自定义皮肤/旧 JSON 导入导出/双编辑器、双新建全部删除；0.9.384 一个版本承载统一编辑器 + P3② 11 个更多图标；不做 0.9.383 兼容/服务器官方包回滚。

## 实施结果

- **一个对象**：`我的皮肤` = `.mmskin` 皮肤包（`files/skinpacks/<id>/`）。内置默认/暖色/深蓝只读。
- **一个编辑器**：`SkinEditorDialog` 统一为标题「编辑我的皮肤/新建我的皮肤」+ 两个页签「颜色 / 版式」「资源（logo/开屏/图标…）」+ 名称；顶部唯一「保存并应用」；取消丢弃全部修改（含资源暂存）。资源选择先进入 `SkinAssetUpdate` 暂存，保存时一次原子写入；校验失败包不变。
- **一个新建**：设置→我的皮肤→「新建我的皮肤」（或内置皮肤「复制为我的皮肤」）打开同一个编辑器；不再有「新建自定义皮肤」「新建资源皮肤包」「转为皮肤包」。
- **一个编辑入口**：皮肤包卡片只保留「编辑」；不再有「编辑颜色/版式」「编辑资源」两个入口。
- **保留（当前模型，不是旧兼容）**：内置默认/暖色/深蓝、`.mmskin` 格式（含包内 `skin.json`）、32 个图标槽位、官方在线列表/官方包、网页制作器、`.mmskin` 导入/导出/模板。
- **删除**：`files/skin.json` 的读取/编辑器/新建/删除/转换、旧 JSON 导入/导出、`SkinStore` 单文件存储/对象、`custom` 保留 id、两套编辑/新建界面；旧主题 `custom` 无包时回退内置默认；旧文件留在磁盘但不读取。
- **官方包**：0.9.384 的 32 槽位官方包与 App 一起上；不为 0.9.383 回滚（内测不兼容）。

## 存储/技术

- `SkinPackStore.createPack(seed, author, description, updates)`：新建包 + 暂存资源一次写；`savePack(id, definition, updates)`：已有包名称/颜色/版式/资源一次保存。两者都用 `SkinPackArchive.validate` + `validateResources` 后经 `importZip` 原子落盘。
- `SkinAssetUpdate(base, name, bytes)`：`name=null` 表示移除该 base 的所有变体。
- `SkinResourcesSection`：资源页签内容（7 类资源 + 32 图标）；`SkinEditorDialog` 负责文件选择/暂存/保存。
- 旧单文件 `SkinStore` 移除；`SkinCodec` 仍用于包内 `skin.json` 与 `SkinDefinition` 校验。

## 0.9.385 后续（R-448 / R-449 / R-450）

- **R-448**：`SkinIcon`/`SkinTextIcon` 的 remember 键加入 mtime+size，`AppCover` logo 和 `CoverBackdrop`/`SkinPackBackdrop` 的 Coil 请求加同样 key；同包替换已有图标/logo/背景保存后立即刷新。新增 `scripts/verify_icon_ux.py` 的“同包替换→导航立即变红”断言。
- **R-449**：资源编辑器不再只收 PNG/WebP；图标/logo/背景/开屏可输入 JPG/JPEG，选中后由 `SkinImageProcessing.kt` 按槽位处理（图标中心裁 96×96 PNG；logo 转 PNG；背景 2560；静态开屏 1920；GIF 保留；JPG 无透明、白底保留）；行内标注格式/大小/尺寸/规则并显示当前/暂存图、亮暗 22dp 实际占位、字体样例；`.mmskin` 图标/背景/开屏支持 jpg/jpeg，网页制作器图标支持 jpg/jpeg；直接包内 logo 0.9.386 起支持 PNG/JPG/JPEG/WebP（编辑器 JPG 仍会转 PNG）；背景 GIF 在 0.9.386 起校验拒绝。
- **R-450**：设置→我的皮肤「本地已安装（N）」「官方在线皮肤包」均可收起/展开，`rememberSaveable`，默认展开；不改下载/删除/编辑。
- **验证（2026-12-17）**：`verify_icon_ux` 0 failed（JPG、自动 96×96、槽位规则、实际占位、同包替换红）；`verify_skin_lists` 0；`verify_pack_edit` 0；`verify_settings` 0；`verify_skinpack` 0；JVM 174。原 `verify_skin_assets` 的功能流程通过，但整轮仍有脚本计数/清理残留（见 `projects/mMusic/TEST_CASES.md` W-06）；新的 `verify_icon_ux` 是 R-448/449 的权威 E2E。详细证据见 `projects/mMusic/TEST_REPORT_2026-12-17.md`。

## 验证（R-447 当时）

- `verify_skin_assets`（统一编辑器 E2E）：新建→资源页签选 logo→一次保存→AppCover 红 logo；编辑同一包改导航图标；移除 logo；取消不落盘；内置复制；清理。
- `verify_pack_edit`：改「编辑」入口/统一编辑器标题/页签；改名/复制/资源保留。
- `verify_settings`：删除旧自定义皮肤段；长者模式禁用「新建我的皮肤」。
- `verify_more_icons`：32 槽位/播放器/小窗/MV；`verify_skinpack`/`verify_online_skins`/`smoke`/`verify_data` 回归。
- JVM：`SkinEditorTest`（my-skin）、`SkinPackArchiveTest`（custom 不再作为保留 id）等。

## 未做/待用户

- P3④ 在线用户上传/商城：已于 0.9.387 发布（见 `DESIGN-COMMUNITY-SKINS.md`）；P3⑤ 网页制作器投递已于 0.9.388 发布（见 `DESIGN-SKIN-WEB-DELIVERY.md`）；这两项不改变统一编辑器。
- 真实片源 live、真机物理项未验。
