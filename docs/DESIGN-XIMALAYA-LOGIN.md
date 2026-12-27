# 喜马拉雅登录（0.9.389 已发布；0.9.390 修复已发布）
> 本模块设计状态（当前发布状态见 `docs/DOC-INDEX.md`）：0.9.389/0.9.390 已发布；0.10.000 完整发布（0.9.416 实现）无改动。

> 0.9.391 起的听书内容接口（分类/搜索/榜单/专辑/章节）、0.9.392 排行榜自动抓取/频道、0.9.393 播放、0.9.394 本地收藏/历史/续播、0.9.395 系统级 UI 统一/评论/下载/主播与相关专辑另见 `docs/DESIGN-LISTEN.md`；本文只讲登录。

> 状态：**用户已确认方案（2026-12-18），0.9.389 已发布（真实扫码已验证，短信/APK 待验证）**；用户要求“下一步先点亮喜马拉雅的登录”，参考
> `~/Ximalaya-Downloader-Next-master`，做扫码、验证码、APK 三种登录，界面与网易登录一致。
> 参考仓库为 AGPL-3.0；这里只记录我们需要的协议/常量，不复制其源码。真实扫码已由用户协助验证；短信/APK 登录仍待真实验证，未验证前不冒充已验证。

## 1. 参考仓库实际内容

| 目录 | 内容 | 与 mMusic 的关系 |
|---|---|---|
| `xmly_sms/` | 原扫码弹层 + 新增 H5 短信 Tab；正文是 cookie 登录。**原扫码脚本不在仓库**（HANDOFF 明确：扫码沿用宿主原脚本；仓库只提供 HTML/JS 占位与短信）。H5 短信流程使用 GeeTest 4 + 网页盐/RSA + `/h5/*` 接口，结果保存 cookie。 | “验证码登录”（H5 cookie） |
| `htmllogin/` | APK 9.5.1.3 协议短信登录：GeeTest 4 + APK 盐/RSA + `/mobile/*` 接口，结果保存 `uid/token/device_id`；与网页 cookie 身份隔离。 | “APK 登录” |
| `src/xdl/...` | 桌面下载器业务/后端；APK 下载还需要 XUID/ticket，但**登录本身只需 device_id + 手机号/验证码/签发**。 | 仅参考协议，不接下载 |

实际“三种”：
1. **扫码**：官方 web QR 登录 → cookie；
2. **验证码**：H5 短信 → cookie；
3. **APK**：APK 9.5.1.3 协议短信 → uid/token（不是“扫码”，也不是同一个后端身份）。

## 2. 已核对的协议（不依赖下载器业务）

### 2.1 扫码（官方 passport web）

- `GET https://passport.ximalaya.com/web/qrCode/gen?level=L` → `{ret,msg,qrId,img}`；`img` 是 base64 PNG。
- `GET https://passport.ximalaya.com/web/qrCode/check/{qrId}/{timestamp}` 轮询；`ret=0` 成功，成功响应带 `Set-Cookie`（web 身份）。
- 状态码已确认（用户 2026-12-18 提供 + 官方登录页 JS）：`32000`=等待扫码，`32001`=已过期（实测 msg「二维码已失效」），`0`=成功；没有单独的“已扫码待确认”状态。
- 官方 web 登录页 `https://passport.ximalaya.com/page/m/login` 的 bundle 里确认了这两个端点和上述状态码；QT 参考实现也按 1 秒轮询到 cookie 为止。
- mMusic 可用 OkHttp + Cookie/Set-Cookie 解析实现原生扫码页；**不依赖原宿主扫码脚本**（参考仓库缺它）。

### 2.2 H5 短信（xmly_sms 的“验证码”）

- GeeTest 4 captcha_id `4f9ca589ee31bd384760d8d1cec5c675`；
- 网页盐 `WEB-V1-PRODUCT-E7768904917C4154A925FBE1A3848BC3E84E2C7770744E56AFBC9600C267891F`；
- RSA 公钥与 APK 相同（1024 位、`RSA/ECB/PKCS1Padding`、标准 Base64）；手机号加密；
- 签名：keys 按首字符排序，拼 `k=v&...`，末尾 `&WEB_SALT`，整体大写后 SHA-1 小写 hex；
- 流程：`/h5/nonce/{ms}` → `/h5/sms/forward` → `/h5/sms/v2/verify` → `/h5/login/quick/v2`；
- 结果：web cookie；**不产生 APK uid/token**。
- 发送短信/校验需要 GeeTest `fdsOtp`（captcha_id/lot_number/pass_token/gen_time/captcha_output）。

### 2.3 APK 短信（htmllogin 的“APK”）

- GeeTest 4 captcha_id `3723312ce42a04b5c0b40e605a882037`；
- UA 固定 `ting_9.5.1(M2102J2SC,Android31)`；cookie `1&_device=android&<uuid>&9.5.1;...`；
- 盐 `PRODUCT-7D74899B338B4F348E2383970CC09991E8E8D8F2BC744EF0BEE94D76D718C089`；
- 签名：keys 排序，拼 `k=v&`（有尾部 &），整体大写 + `MOBILE-V1-` + 盐，SHA-1 小写 hex；
- 流程：`/mobile/nonce/{ms}` → `/mobile/sms/v3/send` → `/mobile/sms/v2/verify` → `/mobile/login/quick/v2`，JSON 请求；
- 结果：uid/token + device_id；**不修改 web cookie 身份**。
- 登录不需要 XUID/ticket（XUID/ticket 是后续下载/内容接口用）；APK 登录与 web 登录是两套身份。

## 3. mMusic 接入方案（用户已确认）

- 新增 `data/ximalaya/XimalayaAuth`/`XimalayaStore`：
  - 保存 web cookie（扫码/H5 短信）与 APK `uid/token/device_id`，互不覆盖；
  - `StateFlow` 供“我的”页喜马拉雅图标点亮；
  - 退出登录（已实现）：同时清 web cookie 与 APK `uid/token`，保留 `device_id`；网易登录不受影响（0.9.390 起不再 `reload++`）。
- 新登录页 `XimalayaLoginScreen`（全屏，与网易登录页同一视觉语言）：三个 Tab「扫码登录 / 验证码登录 / APK登录」，可返回；成功后回“我的”并点亮图标。
  - 扫码 Tab：二维码 240dp；每 1500ms 轮询一次（`QR_POLL_INTERVAL_MS=1500L`），客户端兜底 TTL=180s（`QR_TTL_SECONDS=180`）；`ret=32000` 等待，`32001`/含「过期/失效」→已过期并给刷新，`0` 成功；没有「已扫码待确认」状态（`XimalayaLoginScreen.kt:61-64,154-185`）；
  - H5/APK Tab：手机号、验证码、获取验证码、倒计时、登录；
- **GeeTest 4**（§4 已确认按此实现）：不引入未提供的 Android SDK；在 App 内用 WebView 只承载 GeeTest challenge，拿到 `fdsOtp` 后其余接口/加密在 Kotlin 原生完成。
- 回归：二维码接口/图片、H5/APK 请求签名、GeeTest 回调、三套凭据持久化、退出、图标状态；真实短信/扫码必须由用户用自己账号验证，不能伪造。
- 本次只做登录与账号状态，不接喜马拉雅内容/下载 API（除非用户另有要求）。

## 4. 用户确认（2026-12-18）

用户回复“确认按这个来”：

1. 扫码用官方 `web/qrCode` 端点原生实现；不等/不用缺失的原扫码脚本。
2. “APK登录”= `htmllogin` 的 APK 9.5.1.3 协议短信（uid/token，独立于网页 cookie）。
3. 验证码/APK 的 GeeTest 4 由 App 内 WebView 只承载 challenge，其余 Kotlin 原生。
4. 本次只做登录、图标、凭据保存、退出；不接喜马拉雅内容 API。
5. 界面与网易登录页一致；三个 Tab：扫码 / 验证码 / APK。

实现交接待新会话：`projects/mMusic/HANDOFF-0.9.389-XIMALAYA-LOGIN.md`。

## 5. 未验证

- 真实短信/APK 登录（需要用户手机号、短信验证码与 GeeTest）；
- 喜马拉雅平台后续可能改协议/常量。
- 真实扫码成功已由用户 2026-12-18 协助验证（含 force-stop 重启后仍登录）。


## 6. 0.9.389 实现状态（2026-12-18）

- **已实现**：`data/ximalaya/XimalayaCrypto.kt`（H5/APK 签名、RSA/PKCS#1 v1.5、SHA-1）、`XimalayaApi.kt`（QR/H5/APK passport 接口）、`XimalayaStore.kt`（web cookie 与 APK uid/token/device_id 加密分开存，StateFlow）、`ui/login/XimalayaLoginScreen.kt`（扫码/验证码/APK 三 Tab）、`GeeTestWebViewDialog.kt`（WebView 只承载 GeeTest 4 challenge，回传 fdsOtp）、`ui/mine/XimalayaAccountIcon.kt`（灰/亮图标 + 账号弹窗 + 退出）。
- **身份隔离**：扫码/H5 成功保存 web cookie（`1&_token=`）；APK 成功保存 `uid/token`，不覆盖 web cookie；退出清除两者、保留 device_id。
- **未接（本文登录范围）**：喜马拉雅内容/下载/付费 API；后续听书模块 0.9.391–0.9.395 已原生接入分类/章节/播放/评论/下载，详见 `DESIGN-LISTEN.md`。
- **已验证**：JVM 183 / 0 failed / 6 skipped（含 H5/APK 签名参考向量、RSA 向量）；模拟器 API 37 三 Tab、真实 QR 生成、H5/APK GeeTest challenge 加载、图标点亮/账号弹窗/退出（UiAutomator）；临时只读探针验 h5/apk nonce 与 QR check；**真实账号扫码登录成功，force-stop 重启后仍显示已登录**。
- **未验证**：真实验证码/APK 短信登录成功与成功后 uid/token 持久化（需用户手机）；真实 32001 过期路径（UI 已支持）；平台后续协议变化。**不存在**「扫码扫描中」状态码（32000 持续等待），不得列为待验证。
- **发布**：已发布 0.9.389 / code 426（tag `v0.9.389`；CI `50161091291`；线上 sha `c6247c18…`）。
- **证据**：`projects/mMusic/TEST_REPORT_2026-12-18-XIMALAYA.md`；截图 `projects/mMusic/test-report/0.9.389/`（含真实扫码成功 06 / 重启持久化 07）。

## 7. 0.9.390 修复（2026-12-18）

- **网易登录不被清**：喜马拉雅登录成功不再执行 AppRoot 的 `reload++`（旧行为会重跑网易 auth；`/login/status` 空 profile 时 `cookies.clear()`）。网易登录/退出代码未改。
- **账号信息**：账号弹窗打开时调 `GET https://www.ximalaya.com/revision/my/getCurrentUserInfo`（非内容 API；Cookie 为已保存 web cookie；`ret=200`），字段 `currentUserUid / userName / cover` → 昵称/UID/头像，写入 `XimalayaStore` 加密持久化；失败回退登录方式/UID，不影响登录。APK 用 `1&_token=<uid>&<token>` 调同一接口，失败回退 UID。
- **灰色图标**：未登录不用主题色 tint 不透明的彩色 logo（暗色主题会变纯白），改用去饱和 `ColorMatrix.setToSaturation(0f)` + `alpha(0.55f)`；登录后全彩。
- **Mine Hero**：统计行增加「喜马拉雅 已登录/未登录」，与网易并列。
- **QR 状态**：32000=等待扫码、32001=已过期（UI 显示已过期并允许刷新）；保留 180 秒本兜底。
- **发布**：0.9.390 已发布（tag `v0.9.390`；CI `50172045064`；线上 sha `1cbfbbed…`，code 427）。
- **证据**：`projects/mMusic/TEST_REPORT_2026-12-18-0.9.390.md`；截图 `projects/mMusic/test-report/0.9.390/`。

## 评论/写接口的 APK 登录（R-469，0.9.396）

- 用户确认当前使用 APK 账号登录（uid/token，无 web cookie）。评论读仍使用 common.php 签名；评论发表/回复需要 www 的 `1&_token` 鉴权。
- `XimalayaStore.commentCookie()`：有 web token 用 web cookie；否则使用设备 cookie + `1&_token=<uid>&<token>;`（与 `XimalayaApi.fetchApkProfile` 一致）。
- 输入启用与 `ListenApi.createTrackComment` 统一用该 cookie；APK token 对评论 create 接口的实际接受度仍需真实账号验证（代码路径已加仪器化检查）。


## 0.9.398 增量：本地补标签复用 baseInfo（非登录）

- 听书本地文件缺 tag/封面时，`ListenApi.trackMeta` 使用公开 `mobile-playpage/track/v3/baseInfo` 取标题/主播/专辑/封面，不取播放地址，不需要登录；旧桌面 UA 会 ret=1001，使用默认现代 UA。
- 评论鉴权/APK cookie 逻辑不变；本地补标签不新增 cookie，不把喜马拉雅 id 发给网易。
- 实现与验证见 `DESIGN-LOCAL-TAGS.md`；本文件仍以登录协议为主。
