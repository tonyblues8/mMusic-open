# P3④/⑤ 社区皮肤 v1 · Maccms 服务端安装包（由用户执行）

> 本目录只提供要执行的 SQL/PHP/视图/`.htaccess`；**不随 App 发布，也不由我直接改服务器**。
>
> **R-602（1.00.020，2026-12-23）**：`application/index/controller/Skin.php` 的 `upload()` 新增限额：每用户已上架（可列出）皮肤 ≤20（code 1012）、每用户每小时最多 5 个版本（code 1013）。**需用户重新部署该 Skin.php**（先备份、后覆盖、可回滚）；说明见 `projects/mMusic/test-report/TEST_REPORT_2026-12-23-R599-R602.md` §3。
> 对应 App：0.9.387（社区上传/列表/详情/下载/我的上传/举报；付费预留）及 0.9.388（7443 网页制作器独立网页令牌、直传社区、发送取件码）。当前稳定版 0.9.404。
> 目标站点：`https://mv.6deng.cn:7443`（Maccms 10，容器 `zspv`，DocumentRoot `/opt/maccms10`）。
> 已确认的上传根：`/data/upload/mMusic_plugs`（容器 `/opt/maccms10/upload -> /data/upload`）。
> **0.9.388 最新安装清单**：SQL `001/002/003` + 新版 `Skin.php` + `skin-maker.html`；详见第 6 节。

## 1. 重要安全说明（必须做）

`/opt/maccms10/upload` 是指向 `/data/upload` 的软链，DocumentRoot 又是 `/opt/maccms10`。因此你给的
`/data/upload/mMusic_plugs` **如果不禁止直连，是可以通过 `https://mv.6deng.cn:7443/upload/mMusic_plugs/...` 直接下载的**。
这会让待审核/被拒绝的包被绕过审核下载。

安装时必须把本目录的 `.htaccess` 放到 `/data/upload/mMusic_plugs/.htaccess`，并回读验证直连返回 403。
服务器 Apache 已对 `/opt/maccms10` 设置 `AllowOverride All`；如该目录仍能直连，请改用位于 webroot 之外的
`/data/music_skin_uploads`，只改 `SkinCommunity::UPLOAD_ROOT` 指向即可。

## 2. 文件去向（容器内）

```
001_skin_community.sql
  → 在 maccms10 数据库执行（先备份）
002_skin_device.sql
  → 0.9.388 发送到手机临时取件表（maccms10）
003_skin_web_token.sql
  → 0.9.388 网页独立登录令牌表（maccms10）

application/common/util/SkinCommunity.php
  → /opt/maccms10/application/common/util/SkinCommunity.php

application/index/controller/Skin.php
  → /opt/maccms10/application/index/controller/Skin.php（0.9.388 最新版含 web_auth/device_create/device_claim）

application/admin/controller/Skin.php
  → /opt/maccms10/application/admin/controller/Skin.php

application/admin/view/skin/index.html
  → /opt/maccms10/application/admin/view/skin/index.html

application/admin/view/skin/reports.html
  → /opt/maccms10/application/admin/view/skin/reports.html

.htaccess
  → /data/upload/mMusic_plugs/.htaccess

docs/skinpack-maker.html（0.9.388 版）
  → /opt/maccms10/skin-maker.html（7443 同源网页制作器）
```

上传目录需要 PHP 运行用户可写（你已设 777）；子目录由代码创建。不要给该目录执行脚本权限。

## 3. 执行顺序（由你执行）

1. **备份**数据库和上传目录（至少 `mac_skin*` 三张新表；备份 Maccms 数据库）。
2. 执行 `001_skin_community.sql`、`002_skin_device.sql`、`003_skin_web_token.sql`（数据库 `maccms10`）。
3. 把 5 个 PHP/HTML 文件按上表复制到容器/挂载的 `/opt/maccms10`（现在容器是 `zspv`）；`Skin.php` 用 0.9.388 最新版。
4. 把 `.htaccess` 放到 `/data/upload/mMusic_plugs/.htaccess`。
4b. 把 `docs/skinpack-maker.html` 复制到 `/opt/maccms10/skin-maker.html`。
5. 验证：
   - 公开接口：`curl -sS https://mv.6deng.cn:7443/index.php/skin/version`
   - 公开列表：`curl -sS https://mv.6deng.cn:7443/index.php/skin/index`
   - 直接访问上传目录应 403：
     `curl -sSI https://mv.6deng.cn:7443/upload/mMusic_plugs/`
   - 管理员登录后访问：`https://mv.6deng.cn:7443/admin123.php/skin/index`（当前后台入口是 `admin123.php`；审核直接用 Maccms admin 会话）
6. App 端联调（上传→我的上传→管理员通过→社区列表→下载→导入→举报→下架）。

## 4. 权限/菜单

- 当前 Maccms admin 只有 `admin_id=1`（admin），`check_auth` 对 id=1 全放行；直接使用该管理员即可审核。
- 如果以后增加非 id=1 的审核员，需要把 `skin/index,skin/download,skin/approve,skin/reject,skin/remove,skin/reports,skin/reportHandle` 加进该管理员的 `admin_auth`。
- 菜单不是必须：可直接收藏 `/admin123.php/skin/index`。如要加左菜单，可在 `application/admin/common/auth.php` 的菜单数组里加一项 `controller=skin, action=index`（以及 reports）。

## 5. v1 说明

- 上传者必须登录 Maccms `mac_user`；采用 Maccms 后台管理员先审后发。
- v1 免费社区分享，付费字段保留但固定 0/未开放；不创建订单表、不提供购买接口。
- 版本号由服务端生成（v1、v2…，不是 `.mmskin` manifest 字段）；新版本待审期间旧通过版仍可下载。
- 封面从包内 `logo.*`（优先）或 `bg-light.*` 抽 512px PNG；服务器 GD 无 WebP 支持时，WebP 封面会跳过，不影响上传/下载。
- 下载走 `/index.php/skin/download?id=...` 并由 PHP 流式返回；不要暴露 `/upload/mMusic_plugs` 的直连。
- 管理员 `admin_id=1` 可直接访问审核页；其他管理员需配置 `admin_auth`。

## 6. 0.9.388 P3⑤：网页制作器直接发送到手机 / 直接上传社区

新增文件：

- `002_skin_device.sql`：临时取件表 `mac_skin_device`
- `003_skin_web_token.sql`：网页制作器独立登录令牌表 `mac_skin_web_token`（避免 Maccms 单会话踢掉手机 App）
- 更新后的 `application/index/controller/Skin.php`：在原社区接口上增加
  - `POST /index.php/skin/web_auth`：校验 Maccms 用户名/密码后签发 64 位独立网页令牌（30 分钟，不创建 Maccms 会话）
  - `POST /index.php/skin/device_create`：网页令牌/Maccms 登录后上传 `.mmskin`，生成 8 位一次性取件码（30 分钟、最多 5 个待取；不进入社区）
  - `POST /index.php/skin/device_claim`：手机 App 用同一 Maccms 账号取件；返回 `.mmskin` 二进制并标记已用
  - 网页直传 `/skin/upload` 同时接受 `X-Skin-Web-Token`
- 新版 `docs/skinpack-maker.html`：放到 `https://mv.6deng.cn:7443/skin-maker.html`（7443 根目录）

用户执行顺序：

1. 执行 `002_skin_device.sql` 和 `003_skin_web_token.sql`（`maccms10` 库）。
2. 用新版 `Skin.php` 覆盖 `/opt/maccms10/application/index/controller/Skin.php`。
3. 把新版 `docs/skinpack-maker.html` 复制到 `/opt/maccms10/skin-maker.html`，需要公网可访问：
   `https://mv.6deng.cn:7443/skin-maker.html`
4. 检查旧社区功能仍正常：`/index.php/skin/version`、`/index.php/skin/index`、`/upload/mMusic_plugs/` 403。
5. 在 7443 制作器用 Maccms **普通用户账号**登录（独立网页令牌，不会踢掉手机 App），测试：
   - 生成 `xxx.mmskin`；
   - 「发送到手机」→ 得到 8 位取件码（同一账号 App 取件，30 分钟、一次性）；
   - 「上传到社区」→ 进入管理员审核队列。
6. 0.9.388 App 的取件入口在「设置 → 皮肤 → 社区皮肤 → 从电脑网页取件」；二维码扫码不在本版（先取件码）。

安全/边界：

- 发送到手机只进私有临时目录 `tmp/<user_id>/`，不公开、不审核、不生成社区记录；过期/已用的文件不会影响社区；`.htaccess` 仍禁止直连。
- 网页直传社区复用现有 `Skin::upload`，仍需 `license_declared=1`，仍由 Maccms 管理员先审后发；v1 免费，不做订单/支付/分成。
- 网页制作器必须在 7443 同源页面登录 Maccms 账号；网页使用独立令牌 `web_auth`，不创建 Maccms 会话，避免手机 App 被单会话踢下线。旧 8443 页面只负责本地生成下载，会提示跳到 7443。
- 8 位取件码绑定 Maccms 账号，手机 App 必须登录同一账号；不提供匿名发送/匿名取件。
