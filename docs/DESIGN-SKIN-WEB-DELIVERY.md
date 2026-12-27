# P3⑤ 网页制作器便捷投递（0.9.388）

> 状态：0.9.388 已发布并部署（CI `50145352874`；sha `50689148…`；code 425）；SQL/PHP/静态文件由用户执行；验证见 `TEST_REPORT_2026-12-18-P3E.md`。

## 目标

用户在电脑网页制作器生成 `.mmskin` 后，不必先下载到电脑再传手机：

1. **发送到手机**：制作器生成一个私有临时包 + 8 位一次性取件码；手机 App 用同一 Maccms 账号取件并导入（30 分钟、只能取一次）。
2. **直接上传社区**：制作器登录 Maccms 后直接上传当前生成的包，进入现有管理员先审后发流程。

v1 免费，不接支付/订单/分成；发送到手机不公开、不审核、不进入社区；社区上传仍先审后发。

## 线上入口（同源）

新版制作器放在 7443 根目录，避免 8443 到 7443 的跨域 cookie 问题：

- `https://mv.6deng.cn:7443/skin-maker.html`
- App 的 `SkinGallery.MAKER_URL` 改为这个地址（0.9.388 起）。
- 8443 旧页仅本地生成/下载；新版会提示到 7443 登录/发送/上传。

## 服务端

| 方法/路径 | 说明 |
|---|---|
| `POST /index.php/skin/web_auth` | 校验 Maccms 用户名/密码，签发 64 位独立网页令牌（30 分钟；**不创建 Maccms 会话**，避免踢掉手机 App） |
| `POST /index.php/skin/device_create` | 网页令牌/mac 登录后 multipart `file`；复用 `SkinCommunity::validatePackage`；存私有 `tmp/<user_id>/<random>.mmskin`；生成 8 位码 = `strtoupper(bin2hex(random_bytes(4)))`（30 分钟 = 1800s、一次性、每用户最多 5 个未用未过期；≥5 → code 1011「待取件的临时包已达上限（5 个）」） |
| `POST /index.php/skin/device_claim` | 登录同一用户后 `code`；返回 `.mmskin` 二进制并标记已用；App 导入 |
| `POST /index.php/skin/upload` | 复用现有社区上传；网页端带 `X-Requested-With`、`X-Skin-Web-Token`、`license_declared=1`；仍由管理员审核 |

表：`mac_skin_device`（`002_skin_device.sql`）、`mac_skin_web_token`（`003_skin_web_token.sql`）。

安全：

- 取件码绑定 Maccms `user_id`；不是匿名取件；只显示给制作者。
- 私有目录继续由 `/data/upload/mMusic_plugs/.htaccess` 禁止直连；临时文件在 `tmp/<user_id>/`。
- 过期/已用记录不作为社区包；不会进入公开列表。
- 网页端必须用 Maccms 账号换取独立网页令牌；直接社区上传仍需要授权声明；不绕过审核。Maccms 是单会话，不能直接用 `/user/login` 给网页登录，否则手机 App 会被踢下线。
- 取件码只用于发送到手机；不会自动上社区；不会自动启用（App 导入后启用）。

## App

- `SkinCommunityApi.claimDevicePack(code)`：POST `/skin/device_claim`；读二进制；`SkinPackStore.importZip` 校验后导入。
- 设置 → 皮肤 → 社区皮肤 → 从电脑网页取件：输入 8 位码（服务端去非字母数字后大写）→ 取件并导入；需要同一 Maccms 登录。
- 取件错误（`Skin.php:356-367`）：`1001`「请先登录 mMusic 账号」；`1002`「取件码应为 8 位」；`1004`「取件码不存在或不属于当前账号」/「取件码已使用」/「取件码已过期，请在电脑重新发送」/「临时文件不存在」；`1007`「请求来源校验失败」。
- 本版先做取件码输入；二维码扫码（需要相机权限/扫码库）未包含在 0.9.388 目标内。

## 部署清单（用户执行）

1. `002_skin_device.sql`、`003_skin_web_token.sql` 在 `maccms10` 库执行。
2. 新版 `application/index/controller/Skin.php` 覆盖。
3. `docs/skinpack-maker.html` 复制到 `/opt/maccms10/skin-maker.html`。
4. 验证 `/index.php/skin/version`、`/skin/index`、`/upload/mMusic_plugs/` 403 仍正常。
5. 在 7443 制作器用 Maccms 普通用户登录，验证发送取件码/直接上传社区；App 0.9.388 验证取件。

## 0.9.398 注记

- 0.9.398 未修改网页制作器/取件码/直传社区方案；本模块设计基线为 0.10.000（当前发布状态见 `docs/DOC-INDEX.md`）（0.9.416 实现；无网页投递改动），本文件仍按 0.9.388 方案生效。
