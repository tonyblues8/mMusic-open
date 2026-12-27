# P3④ 社区皮肤分享 v1 设计（免费分享，预留付费）

> 状态：**0.9.387 已发布并部署**（CI `50132944637`；sha 51b8b76b…；code 424）；0.9.388 已由其扩展网页制作器直传社区/发送到手机（见 `DESIGN-SKIN-WEB-DELIVERY.md`）。服务端/App/审核/撤回/举报/下架全链路已验；测试包已下架、公开列表为空。
> 目标：复用 Maccms 账号和后台，先做“用户上传 → 管理员先审后发 → 社区列表 → 下载/使用”的免费社区分享；付费购买只预留数据字段和接口版本，不在 v1 开放。
> 锁定（2026-12-18 用户确认）：沿用 Maccms 账号登录上传；v1 免费分享、预留付费接口；先审后发，审核员是 Maccms 管理员账号；SQL/PHP 由用户执行，继续使用 `mv.6deng.cn:7443`。

## 1. v1 范围

做：

- 登录的 Maccms 用户上传 `.mmskin`（v1 从 App 当前选中的“我的皮肤”导出包上传）。
- 上传后进入 pending；只有 Maccms 管理员审核通过的版本出现在社区列表。
- 社区列表/详情/下载/导入；显示上传者、版本、大小、描述、许可证声明、下载次数。
- “我的上传”查看状态、审核意见、撤回未审核/已下架内容。
- 管理员后台：列表、下载检查、通过、拒绝（写原因）、下架；举报队列。
- 官方 3 套包与社区包分开；官方列表保持只读。
- 付费字段：`mac_skin.price_points`、`price_amount`、`currency`、`is_paid` 预留；v1 固定 0/0/CNY/0，不提供购买接口或 UI。

不做（v1）：

- 支付、订单、退款、作者分成、积分扣费、购物车；不创建订单表。
- 用户评论、评分、关注、私信、用户主页。
- 匿名上传、任意 URL 下载、绕过审核、直接改本地已安装包。
- 新皮肤包格式；仍只接收 `.mmskin`，App 和服务器都做校验。

## 2. 账号与权限

- 上传、我的上传、撤回、举报：复用 Maccms 前台 `mac_user` 登录态（手机号/密码、`PHPSESSID`、`checkLogin`）；不新建用户表/登录。
- 审核：复用 Maccms **后台管理员**会话（`mac_admin`），不是普通 `mac_user` 用户组；审核页放在 Maccms 后台。
- 普通用户不能审核、下架或改别人的包；管理员可下载待审包检查、通过/拒绝/下架。
- 上传入参由服务器重新解析 manifest；客户端传来的名称/作者只作展示，不能覆盖包内身份字段。

## 3. 数据模型（SQL 已落地：`docs/maccms-skin-community/001_skin_community.sql`、`002_skin_device.sql`、`003_skin_web_token.sql`；部署由用户执行）

- `mac_skin`：一个包（一个 manifest id）一条。
  - `skin_id`、`user_id`、`manifest_id`（唯一；拒绝内置 id、`system-elder`、`official-` 前缀）、`skin_name`、`skin_author`、`skin_desc`、`cover_path`、`current_version_id`、`status`（0 正常/可列出条件之一；1 已下架）、`download_count`、`price_points`、`price_amount`、`currency`、`is_paid`、`created_at`、`updated_at`。列表要求 `current_version_id` 指向 approved 版本且 status=0。
- `mac_skin_version`：每次上传一个版本，审核针对版本。
  - `version_id`、`skin_id`、`version_no`（服务端生成 v1/v2…）、`file_path`、`cover_path`、`file_sha256`、`file_size`、`manifest_json`、`license_declared`、`license_note`、`license_version`、`status`（0 pending / 1 approved / 2 rejected / 3 superseded / 4 withdrawn）、`reviewed_by`（`mac_admin.admin_id`）、`reviewed_at`、`review_note`、`created_at`。
- `mac_skin_report`：举报。
  - `report_id`、`skin_id`、`user_id`、`reason`、`status`（0 open / 1 resolved / 2 ignored）、`handled_by`、`handled_at`、`created_at`。
- 上传文件放在 `/data/upload/mMusic_plugs`（容器 `/opt/maccms10/upload -> /data/upload`，**必须用 `.htaccess` 禁止直连**；否则 `/upload/mMusic_plugs/...` 可绕过审核下载）。数据库只存相对路径和 SHA，不把物理路径返回给客户端。
- 封面：v1 不新增“上传封面”UI；服务器 `SkinCommunity::extractCover()`（`application/common/util/SkinCommunity.php:229-270`）按 `logo/logo-dark/bg-light/bg-dark` × `png/jpg/jpeg/webp` 取第一张，长边 `>512` 按 `512/long` 缩放后写 PNG 到 `/data/upload/mMusic_plugs/covers/<skinId>/<versionNo>.png`；GD 不可用或没图返回空（无图 404）。（R-597 曾误标「512px 未见常量」——只搜了 `Skin.php` 没搜 util 文件，R-598 已更正。）

> 已确认目录 `/data/upload/mMusic_plugs`（777；容器 `/data/upload`）；`.htaccess` 必须放入并验证直连 403。

## 4. HTTP 接口（Maccms 前台，基址继续用 `https://mv.6deng.cn:7443`）

| 方法 | 路径（示意） | 权限 | 作用 |
|---|---|---|---|
| GET | `/index.php/skin/index?page=&q=` | 公开 | 审核通过的社区包列表（按名称搜索）；只返回公开字段 |
| GET | `/index.php/skin/detail?id=` | 公开 | 详情、上传者显示名、版本、下载地址 |
| GET | `/index.php/skin/download?id=` | 公开 | 只流式下发当前通过版本；增加下载次数；`Content-Disposition: attachment` |
| GET | `/index.php/skin/cover?id=&v=` | 公开 | 封面（包内 logo/bg-light 抽图）；无图 404 |
| POST | `/index.php/skin/upload` | 登录 | multipart `.mmskin` + `license_declared=1` + 可选 `license_note`；服务器二次校验后写 pending |
| GET | `/index.php/skin/my` | 登录 | 我的包、版本、状态、审核原因 |
| POST | `/index.php/skin/withdraw` | 登录（仅本人） | 撤回 pending/已下架展示；不能绕过管理员下架 |
| POST | `/index.php/skin/report` | 登录 | 举报；写 `mac_skin_report` |
| GET | `/index.php/skin/version` | 公开 | API 版本/能力位（例如 `payments:false`）；给 App 判断 |

- 管理后台：Maccms 后台新增皮肤审核页/控制器，入口为 `/admin123.php/skin/index`（当前 Maccms 后台入口），提供待审/已通过/已下架/举报列表、下载包检查、通过、拒绝（原因）、下架。
- 所有下载/上传都走 PHP 控制器；不返回用户可控文件系统路径，也不允许任意 URL 下载。
- **付费接口仅预留**：v1 不开放 `/skin/buy`、`/skin/order`、`/skin/pay`；未来在接口版本和能力位里增加。

## 5. 审核流程

1. App 登录后上传 `.mmskin` → 服务器校验 → 新 `mac_skin_version` 为 pending；列表不可见。
2. 管理员后台看到待审；可下载/查看包与说明 → 通过或拒绝。
3. 通过：该版本 approved，成为 `current_version_id`；旧通过版本标 superseded；列表可见。
4. 拒绝：写 `review_note`；上传者“我的上传”可见原因；不公开。
5. 管理员下架：列表/下载立即拒绝；已有本地安装不强制删除。
6. 举报：管理员可处理后下架；保留审计记录。
7. 同一个 manifest id 的新版本由同一上传者提交；其他用户不能抢占该 id。

## 6. 安全与限额

- 包校验（服务器端独立做，不信任 App）：`.mmskin` zip；≤40MB；解压≤100MB；≤80 文件；拒绝路径穿越/重复名/未知文件；manifest/skin.json 大小和 JSON 校验；图片签名/解码/尺寸；字体解析；拒绝脚本/可执行扩展名；manifest id 保留规则；SHA256/size 记录。
- 文件落到非公开目录；随机文件名；`mmskin` 不作为 PHP/可执行文件；下载走 PHP 流式 `readfile`/分块；不拼接用户路径。
- 鉴权：前台接口按 Maccms 会话（`checkLogin`）；后台按 Maccms admin 会话；CSRF 采用后台表单令牌，前台登录态接口要求 `X-Requested-With` 并做 Origin/Referer 基础校验。
- 防滥用（已核实；R-602 1.00.020 新增两项，**用户 2026-12-23 已部署新版 `Skin.php`**）：登录要求；单包 ≤40MB；每用户同时 pending ≤3 → code 1003「待审核版本已达上限（3 个）」（`Skin.php:116-119`）。**每用户已上架（可列出：`skin.status=0` 且 `current_version_id` 指向 `status=1` 版本）皮肤 ≤20**，仅新建包时检查 → code 1012「已上架皮肤已达上限（20 个）」；**每用户每小时最多上传 5 个版本**（`skin_version.created_at >= now-3600`，新包与新版本都算）→ code 1013「上传过于频繁，每小时最多 5 个版本」。总存储/月流量由服务器容量定；先审后发是主要闸门。
- DB：`user_id` 外键只存整数；JSON 字段返回时转义；SQL 预处理；管理后台输出转义。
- 版权：上传必须勾选“拥有包内图片/字体/图标/音乐素材的授权或合法来源”；管理员可拒绝；提供举报/下架入口。v1 不提供自动版权识别。
- PHP 配置：`upload_max_filesize`/`post_max_size` ≥64MB（当前容器均为 128M）、`max_file_uploads`、超时、磁盘/临时目录；需要 zip 扩展和图片处理扩展（GD 或 Imagick）；最终以你服务器实际扩展为准。

## 7. App 改造范围

- “我的皮肤”新增社区入口：**社区皮肤**列表（与官方“官方在线皮肤包”分开）；搜索/分页（v1 不做分类筛选）。
- 我的皮肤卡片新增“上传到社区”；登录 Maccms 后可上传当前包（用现有 `SkinPackStore.exportZip`）；未登录先提示登录。
- v1 从当前包导出上传，不支持任意 .mmskin 文件选择（后续再加）；上传前显示名称/作者/版本/大小/许可证声明。
- “我的上传”：状态 0 待审 / 1 通过 / 2 拒绝 / 3 已被新版本替代 / 4 已撤回；拒绝显示 review_note；仅状态 0 显示「撤回待审核版本」；撤回失败 Toast「撤回失败：{msg}」（`SkinCommunitySection.kt`）。
- 社区详情 → 下载 → 复用现有 `.mmskin` 导入与校验；服务器下发 SHA/大小，App 导入前再核对。
- 举报入口；管理员操作全部在 Maccms 后台，不在 App。
- 付费 UI/购买入口 v1 不出现；代码/数据模型不把免费包当商品。

## 8. v1 默认项（如无异议按此实现）

- 上传来源：当前“我的皮肤”包导出上传。
- 封面：服务器从包内 logo/bg-light 自动取一张（512px PNG；GD 不支持 WebP 时跳过）；无图则纯文字。
- 审核：Maccms 后台管理员先审后发。
- 付费：字段预留，v1 固定免费，不创建订单、不开放购买 API。
- 配额：单包≤40MB；每用户 pending≤3、active≤20（可按服务器容量调）。
- 存储：已确认 `/data/upload/mMusic_plugs`（容器内；`/opt/maccms10/upload` 指向 `/data/upload`）；**必须放 `.htaccess` 禁止直连**；用户执行 SQL/PHP/部署说明。

## 9. 需要用户确认/执行的事项

1. 确认 Maccms **后台管理员**就是审核员，并同意审核页放在 Maccms 后台。
2. 已给出上传目录 `/data/upload/mMusic_plugs`；仍需把本包 `.htaccess` 放入并验证直连 403；设置备份。
3. 配置 PHP：`upload_max_filesize`、`post_max_size` ≥64MB；zip/GD/Imagick 等扩展；确认 PHP 版本。
4. 确认 v1 默认项（尤其上传来源、自动封面、配额）。
5. 提供/确认内容规则与上传者授权声明文本（可先用草稿）。
6. 我提供 SQL/PHP/后台页面（已放入 `docs/maccms-skin-community/`）后由你执行；确认数据库连接/备份方式。

## 10. 实施顺序（确认后）

1. 设计文档/账本（本文 + R-452/C-135/D-86）。
2. SQL 建表 + PHP 前台/后台接口 + 上传目录/配置说明（你执行）。
3. App：社区列表、上传、我的上传、详情/下载/导入、举报；登录门禁。
4. 服务端/设备测试：上传→审核→列表→下载→导入→撤回/下架/举报；越权/大包/坏包/路径/CSRF。
5. 付费只保留字段与能力位，不在本批开放。

## 0.9.398 注记

- 0.9.398 未修改社区皮肤/审核/付费预留方案；本模块设计基线为 0.10.000（当前发布状态见 `docs/DOC-INDEX.md`）（0.9.416 实现；无社区皮肤改动），本文件仍按 0.9.387/0.9.388 方案生效。
