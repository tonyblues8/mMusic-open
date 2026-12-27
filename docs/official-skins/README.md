# mMusic 官方皮肤包（P2；当前 32 图标槽位）

| id | 名称 | 大小 | 内容 |
|---|---|---|---|
| official-eye | 护眼绿 | 73KB | 亮/暗背景、32 图标、logo、开屏、颜色/版式 |
| official-night | 暗夜紫 | 88KB | 亮/暗背景、32 图标、logo、开屏、颜色/版式 |
| official-ink | 纸墨 | 20MB | 亮/暗背景、32 图标、logo、开屏、颜色/版式、Noto Serif CJK 标题字体 |

- 三套官方包均为 32 个图标槽位（0.9.384 起；旧 21 图标说明已过时）。
- 重建：`python3 scripts/build_official_skins.py`
- 部署到现有服务器：`sh scripts/deploy-skins.sh`（`/app/mMusic/skins/`，公网 `https://mv.6deng.cn:8443/app/mMusic/skins/`）
- 网页制作器：`docs/official-skins` 的 8443 官方 maker 仍为 **0.9.386**（logo 支持 PNG/JPG/JPEG/WebP；背景不提供 GIF）。**0.9.388 新版制作器部署在 7443 根目录 `skin-maker.html`**，新增 Maccms 独立网页令牌、直传社区、发送取件码；不要和 8443 官方 maker 混用。
- 图标：Material Icons，Apache License 2.0；标题字体：Noto Serif CJK，SIL OFL 1.1；license 见 `docs/licenses/`。
- 包内不包含代码/布局；颜色/版式遵守 `SkinDefinition`/`SkinLayout` 的有界值；系统启动页/桌面图标不变。
- 当前 App 皮肤模型/资源限制见 `docs/skinpack-schema.md`；旧独立 `files/skin.json` 自 0.9.384 起已删除。
