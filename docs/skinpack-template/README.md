# 我的主题（.mmskin 模板）

1. 把资源放到本目录（全部可选）：`bg-light.png`/`bg-light.jpg`/`bg-light.webp`、`bg-dark.*`、`font-body.ttf`/`font-title.ttf`、`splash.png|jpg|jpeg|webp|gif`、`logo.png|jpg|jpeg|webp`、`logo-dark.png|jpg|jpeg|webp`、`icons/<槽位>.png|jpg|jpeg|webp`。
2. 改 `manifest.json` 的 id/name/author/description；id 只能用小写字母/数字/`._-`、以字母或数字开头、1~40 位，不能是 `default/warm/midnight/system-elder`（`custom` 自 0.9.384 起已不作为保留名，可作为普通 id；旧独立 `files/skin.json` 不再读取）。
3. 需要改颜色/版式就填 `skin.json`（颜色保持 `#RRGGBB`，版式在 SkinLayout 范围内；字段见 `docs/skinpack-schema.md` 与 `docs/skin-schema.md`）。
4. 在**本目录内**重新 zip（根目录就是 manifest.json，不要多一层文件夹）：
   `zip -r ../my-theme.mmskin . -x '.*'`
5. 设置 → 我的皮肤 → 导入皮肤包（.mmskin）。图标/背景/开屏的 JPG/JPEG 由 App 在选择后自动处理（图标目标 96×96 PNG，JPG 无透明、白底保留）；编辑器选 logo 的 JPG/JPEG 会转 PNG。0.9.386 起直接打包的 logo/logo-dark 也支持 JPG/JPEG（App 编辑器选择时仍会先转 PNG）；图标直接放 jpg/jpeg 可导入。
