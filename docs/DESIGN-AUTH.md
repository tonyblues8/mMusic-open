# mMusic 自有登录模块设计（v0.4，复用 Maccms10）
> 本模块设计状态（当前发布状态见 `docs/DOC-INDEX.md`）：0.9.232+ 已接；0.10.000 完整发布（0.9.416 实现）无改动。

> 状态：**Maccms 侧已部署并 curl 验证；App 0.9.232+ 已接登录/账号/单会话**（2026-12-12）
> 站点：`https://mv.6deng.cn:7443`（Maccms10，PHP/ThinkPHP + MySQL/MariaDB + Apache）
> 铁律：**我不修改你服务器上的任何文件**。需要改的 SQL/PHP 全部写在 `docs/MACCMS-AUTH-CHANGES.md`，由你执行。

## 1. 范围

- mMusic 账号只用于**自有功能**：影视、家庭媒体、专门电台、会员/积分；不替代网易云账号。听书 0.9.391 起原生直连喜马拉雅；0.9.392 排行榜自动抓取/频道；0.9.393 播放、0.9.394 本地收藏/历史/续播、0.9.395 系统级 UI 统一与评论/下载（见 `DESIGN-LISTEN.md`）。
- 复用 Maccms 的 `mac_user` 用户表、手机号+密码登录、PHP session/cookie、用户组/积分。
- mMusic 做**一键登录前端 + 注册 + 改密码 + 账号页 + 绑定网易 uid**；找回密码暂缓。
- 网易云 `MUSIC_U` 与 Maccms 登录态完全隔离。

## 2. 已确认的 Maccms 事实

读源码 `/home/user/cms/maccms10/application/{index/controller/User.php,common/model/User.php}`：

| 项 | 现状 |
|---|---|
| 登录 | `POST /index.php/user/login`，字段 `user_name`（手机号）+ `user_pwd`；返回 JSON `code=1` |
| 验证码 | `login_verify` **未开启**，登录不需要 `verify` |
| 密码 | `md5(明文)`，无盐；本期沿用，不能改否则破坏 Web/Web2App |
| 会话 | 登录写 `mac_user.session_id = session_id()`，并下发 `PHPSESSID` + `user_id/user_name/user_check/...` cookie |
| 单会话 | `checkLogin()` 要求 cookie `PHPSESSID` == 数据库 `session_id`；**新登录会踢掉旧设备**（已确认要保留） |
| 冻结 | `user_status != 1` 报「账户已被冻结」 |
| 单会话与 P3⑤ | 网页制作器不能直接调用 `/user/login`（会踢手机）；0.9.388 用 `/index.php/skin/web_auth` 校验账号密码并签发 30 分钟独立网页令牌（`mac_skin_web_token`），App 取件仍用 Maccms session |
| 注册 | `POST /index.php/user/reg`，`user_name/user_pwd/user_pwd2`；你的客户化版本会同时写 `user_phone=user_name`（已确认） |
| 改密码 | 网页 `POST /index.php/user/info`（旧/新/确认），HTML 响应；App 用新增 JSON 接口 |
| 登出 | `/index.php/user/logout`（Ajax 返回 JSON 需 `X-Requested-With: XMLHttpRequest`） |

## 3. 数据库变更（你执行）

```sql
-- 变更前先备份
-- mysqldump -h127.0.0.1 -uroot -p maccms10 mac_user > mac_user_before_netease.sql

ALTER TABLE `mac_user`
  ADD COLUMN `user_netease_uid` BIGINT UNSIGNED NULL DEFAULT NULL
    COMMENT '绑定的网易云 uid，NULL=未绑定',
  ADD UNIQUE KEY `uk_user_netease_uid` (`user_netease_uid`);
```

- 网易 uid 10 位（如 8544592538），`INT UNSIGNED` 会溢出，必须 `BIGINT`；
- MyISAM 唯一索引允许多个 NULL，未绑定用户不受影响；
- 不改 `user_pwd`、不改 `session_id`、不改现有表引擎。

## 4. Maccms 新增接口（你改 User.php）

完整代码/插入位置见 **`docs/MACCMS-AUTH-CHANGES.md`**，要点：

| 方法 | 路径 | 作用 |
|---|---|---|
| `appinfo()` | `GET /index.php/user/appinfo` | 返回当前登录用户白名单字段 + `user_netease_uid` |
| `bind_netease()` | `POST /index.php/user/bind_netease` | 参数 `netease_uid`，绑定到当前 `user_id` |
| `unbind_netease()` | `POST /index.php/user/unbind_netease` | 清空绑定 |
| `change_password()` | `POST /index.php/user/change_password` | 旧密码 + 新密码 + 确认，md5 校验后更新 |

还要把这四个 action 加进 `User.php::__construct()` 的免登录白名单数组，否则构造函数会先跳登录页。

## 5. App 侧设计

### 5.1 两套登录态

- `NeteaseAuthState`：现有 Guest/LoggedIn，不动；
- `MaccmsAuthState`：新增 Anonymous/LoggedIn；
- 「我的」页两张卡：
  - 网易云账号：头像/昵称/退出；
  - mMusic 账号：Maccms 昵称/用户组/积分/绑定网易状态/退出。

### 5.2 一键登录/注册流程（已确认）

1. App 通过**手机号接口**拿到本机手机号（不让用户输入；接口细节待你提供）；
2. 用 `手机号 + 111111` 调 `POST /index.php/user/login`；
3. 若返回 `1011`（用户不存在）→ 调 `POST /index.php/user/reg`：`user_name=手机号&user_pwd=111111&user_pwd2=111111`；注册成功后 Maccms 会自动登录；
4. 若登录返回 `1002`（密码错/已改过密码）→ 不让一键登录，显示「请输入密码」手动登录；
5. 新号/老号登录成功后统一看 `password_is_default`：为 true 就弹「安全提醒：仍在使用默认密码 111111」，「去修改」进改密页，「稍后」关闭；
6. 每次 `appinfo` 若 `password_is_default=true`，账号页顶部提示「仍在使用初始密码，请修改」。

### 5.3 网络

```
data/maccms/
  MaccmsAuthApi.kt          // 独立 OkHttp + 持久化 CookieJar
  MaccmsSessionStore.kt     // EncryptedSharedPreferences 存 cookie + 用户快照
  MaccmsAuthRepository.kt   // login/logout/me/bind/unbind
  MaccmsModels.kt
ui/maccms/
  MaccmsLoginScreen.kt      // 手机号 + 密码（无验证码）
  MaccmsAccountScreen.kt    // 资料/用户组/积分/绑定网易/单会话说明
```

约定：

- Base URL：`https://mv.6deng.cn:7443`；
- 登录：`POST /index.php/user/login`，`Content-Type: application/x-www-form-urlencoded`，字段 `user_name=<手机号>&user_pwd=<密码>`；失败码：`1011` → 调 register(手机号, 默认密码 111111) 成功后 refresh；`1002` →「密码已修改过，请手动输入密码登录」；其他 → `msg` 或「登录失败（code=n）」（`MaccmsAuth.kt:115-134`）；
- 成功判定：HTTP 200 + JSON `code == 1`；保存响应 Set-Cookie（含 `PHPSESSID`）；
- 登录后调 `GET /index.php/user/appinfo` 刷新资料；
- `appinfo` 返回 `1001/1003` → 清空本地 cookie/快照，提示「登录已失效，请重新登录」；
- 登出：`POST /index.php/user/logout`，带 `X-Requested-With: XMLHttpRequest`；无论成功失败清本地；
- 所有请求 HTTPS；cookie 只存加密 prefs；不打印密码/cookie。

### 5.4 改密码

- App 内 `ChangePasswordScreen`：旧密码/新密码/确认；
- 调 `POST /index.php/user/change_password`（`old_password,new_password,new_password2`）；
- 成功 Toast「密码已修改」，清除「初始密码」提醒；
- 也保留「去网页改密码」入口：`https://mv.6deng.cn:7443/index.php/user/info.html`。

### 5.5 单会话

- 保留 Maccms 单会话：App 登录会踢掉 Web/Web2App/另一台手机；反之亦然。
- 账号页固定提示：「同一账号同时只能一台设备在线」。
- 请求返回 1003 时提示「账号已在其他设备登录」，回登录页。

### 5.6 界面

登录页：

- 手机号：只留数字并 `take(11)`；登录按钮 `enabled = !busy && phone.length==11 && password.isNotBlank()`；busy 时输入与按钮禁用（`MaccmsAccountCard.kt:296-333`）；
- 密码：固定 `PasswordVisualTransformation` 掩码，**没有**「可切换明文」按钮；
- 「登录」；「注册/忘记密码」暂不放（见 §6），文案「请到网页端注册/找回」；
- 返回游客界面。

账号页：

- 昵称、头像、用户组、积分、到期时间（如有）；
- 网易绑定状态：
  - 未绑定：「绑定当前网易账号」→ 调 `bind_netease`；
  - 已绑定：显示 uid 后 4 位 + 「解除绑定」；
- 退出 mMusic 账号；
- 单会话说明。

## 6. 暂缓项

- **忘记密码**：以前用短信，当前暂停；App 只显示「请到网页端找回」。
- 图形验证码：`login_verify` 未开启，登录不做；若 `reg_verify` 开着，注册需要验证码（待确认）。
- **手机号**：已实现 `PhoneNumberProvider`（`TelephonyManager.line1Number`，需 READ_PHONE_NUMBERS（R-617 起；minSdk26，已删 READ_PHONE_STATE））；拒绝授权 →「未授权读取本机号码，请手动输入手机号」；无号码 →「SIM 卡未存储号码，请手动输入手机号」；无法取号时回落到手动 11 位输入（`MaccmsAccountCard.kt:247-286`）。不承诺免输入。

## 7. 绑定网易账号

- 前置：App 已登录网易（`MUSIC_U`）且已登录 mMusic；
- 从网易 `/login/status` 取当前 uid（现有 `CookieStore` 对应账号）；
- 调 `POST /index.php/user/bind_netease`（form `netease_uid`）；
- 服务端校验：数字、未被其他 user 占用；唯一索引兜底；
- 解除绑定：`unbind_netease`；
- 信任边界：本期只校验数字和占用，不把网易 cookie 传给 Maccms；后续要防伪造再由服务端验证。

## 7.1 手机号获取（Android 能力边界）

**Android 没有可靠的「读取本机手机号」系统 API**：

- `TelephonyManager.getLine1Number()` 存在，但需要 `READ_PHONE_STATE`/`READ_PHONE_NUMBERS`，且绝大多数 SIM 不写 MSISDN，常见返回 `null`/空串；双卡、eSIM、运营商未开通都会失败；
- `SubscriptionManager.getPhoneNumber(subId)`（API 33+）同样依赖运营商写入，返回空是常态；
- 不能把 `getLine1Number()` 当主方案，只能作为「有就用」的兜底。

要做「不输入手机号」只能走**运营商号码认证/一键登录 SDK**（移动/联通/电信，阿里云号码认证、极光、Mob、DCloud univerify 等）：

- 需要开通运营商能力、App 包名/签名/备案、SDK appId/key；
- 通常要求**移动数据网络**（WiFi 下失败），返回的是运营商认证后的号码；
- 失败必须回退到手动输入手机号/短信验证码。

如果你们现有 Web2App 已经能取号，它大概率用的是上述 SDK 或「设备→手机号」的后端映射；把它的 SDK/接口信息给我，我接同一个来源。

App 侧用 `PhoneProvider` 隔离实现；拿到号后走「登录→1011→注册 111111→登录」。

## 8. 与四个新模块

| 模块 | 权限 | 登录 |
|---|---|---|
| 影视（Maccms 前端化） | `group_id`/积分/影片权限 | 按影片需要 |
| 喜马拉雅听书 | 0.9.391 起原生直连；0.9.392 排行榜自动抓取/频道；0.9.393 播放、0.9.394 本地收藏/历史/续播、0.9.395 系统级 UI 统一与评论/下载；0.9.396 评论支持 APK 登录 cookie；公开内容游客可浏览，会员/付费依赖喜马拉雅 web cookie | 浏览不要求 Maccms；播放/会员内容后续按喜马拉雅账号 |
| 家庭媒体 | Maccms 用户 + 后续 family_id | 需登录 |
| 专门电台 | Maccms 用户组 | 公开或登录 |

底部 Tab 迁移时，登录只作自有功能门槛，不在每个 Tab 强制；网易内容模块保持游客可用；听书公开浏览不要求登录。

## 9. 联调验收

1. Web/Web2App 登录 → App 登录同账号：Web 请求变未登录（单会话生效）；
2. App 登录 → 杀进程 → 重开仍登录（PHPSESSID 持久化）；
3. App 登录 → Web 重新登录 → App 下一次请求提示「其他设备登录」；
4. `appinfo` 不返回 `user_pwd/user_random/session_id`；
5. 绑定网易 uid → 数据库字段变化 → 解绑恢复 NULL；
6. 重复绑定同一 uid 幂等；绑定别人已占用的 uid 返回 1006；
7. 冻结账号（`user_status=0`）登录返回「账户已被冻结」。

## 10. 待办

- [x] 你执行 SQL + `User.php` **四个方法** + 白名单（按 `MACCMS-AUTH-CHANGES.md`）；
- [x] 你把改动后的接口用 curl 自测（文档里有命令）；
- [x] 手机号：已实现 `PhoneNumberProvider`（见 §6）；
- [x] 我实现 App 侧 CookieJar/登录页/账号页/绑定（`MaccmsAuth.kt`、`MaccmsCookieJar.kt`、`MaccmsAccountCard.kt`、`MaccmsAuthApi.kt`）；
- [x] 联调六条验收；
- [x] 再排影视/听书/家庭媒体/电台的 Tab 与数据接口。


## 0.9.398 注记

- 本次不修改 mMusic/Maccms/网易/喜马拉雅登录与凭据逻辑；本地补标签的喜马拉雅 baseInfo 是公开元数据接口，不要求登录，也不新增 cookie。登录相关的最新验证仍见 `DESIGN-XIMALAYA-LOGIN.md` 与 `HANDOFF.md`。
