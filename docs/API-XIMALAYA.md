# 喜马拉雅 API 接口文档（听书 / 登录 / 评论）

> 本文依据 mMusic 1.01.022 的 `ListenApi.kt`、`XimalayaApi.kt`、`XimalayaOpenSigner.kt`、`ListenPlayUrl.kt` 与对应设计文档整理（2026-12-27）。
> 这些是手机网页 / App 使用的公开 HTTP 接口，**不是喜马拉雅官方提供的开放平台文档**；接口、字段和风控可能随时变化。项目不绕过付费 / 会员 / 登录权限，不再分发任何内容。

## 1. 基址与公共请求

| 基址 | 用途 |
|---|---|
| `https://m.ximalaya.com` | 移动端首页、分类、榜单部分接口 |
| `https://www.ximalaya.com` | 网页分类、搜索、专辑、频道、评论写接口 |
| `https://api.ximalaya.com` | 评论读接口（带 `sig` 签名） |
| `https://mobile.ximalaya.com` | 播放地址 / 章节元数据的 `baseInfo` |
| `https://passport.ximalaya.com` | 扫码、H5 短信、APK 短信登录 |

- 内容接口默认用移动 UA，部分网页接口需要桌面 UA；换 UA 可能返回不同数据。
- 大多数浏览接口在未登录时可调用；请求会附上已保存的 web cookie（如果用户登录过）。
- `XimalayaStore.webCookie()` 保存网页登录（扫码 / H5 短信）；APK 登录保存 `uid/token/device_id`，是独立身份。
- 评论写接口用 `XimalayaStore.commentCookie()`：优先 web cookie，只有 APK 登录时合成 `1&_token=<uid>&<token>;` 的设备 cookie（是否被网页写接口接受依赖平台，未保证）。
- 通用 `get()`：HTTP 非 2xx 抛错；响应为空抛错。各解析器对 `ret` 的接受值不完全相同（`0` 通常成功；`baseInfo` 同时接受 `0/200`；`getCurrentUserInfo` 接受 `200/0`）。
- 分页的 `pageNum` 从 1 开始；列表渲染前会按 id 去重，避免跨页重复项。

## 2. 听书浏览接口

### 2.1 首页 / 起始页

| 能力 | 请求 | 说明 |
|---|---|---|
| 轮播 | `GET https://m.ximalaya.com/web-config/api/jc/queryAllData?app=web&group=www-revision&key=mbanner` | `data[].data[]`（`longTitle`, `coverPath`, `url`, `iting` 等） |
| 推荐卡片 | `GET https://m.ximalaya.com/revision/explore/v2/getRecommend?useCache=true` | `data.cards[].albumList[]` |
| 分类榜区块 | `GET https://m.ximalaya.com/m-revision/page/index/queryIndexTabContent?moduleKey=tuijian` | `moduleContent.moduleRankDatas[]`，无需 `xm-sign` |
| 新人必听 | `GET https://m.ximalaya.com/revision/category/v2/albums?pageNum=1&pageSize=6&sort=1` | 与分类专辑同一端点，不传 `categoryId` |

### 2.2 分类 / 搜索

| 能力 | 请求 | 说明 |
|---|---|---|
| 新分类树 | `GET https://www.ximalaya.com/revision/category/v2/allCategory` | App 当前主数据源（18 个内容分类） |
| 旧分类树 | `GET https://www.ximalaya.com/revision/category/allCategoryInfo` | 与首页/榜单引用的历史分类合并 |
| 分类筛选元数据 | `GET https://m.ximalaya.com/m-revision/page/category/queryCategoryPage?categoryCode=<code>&pageSize=1&sort=0` | 是否付费 / 会员畅听等分组 |
| 分类分页（带元数据） | `GET https://m.ximalaya.com/m-revision/page/category/queryCategoryAlbumsByPage?categoryCode=<code>&page=<n>&pageSize=<n>&sort=<0-2>[&metas=<meta>]` | `metas` 示例 `132_2721-249_3720`；UI sort 1/2/3 映射服务端 0/1/2（综合/最新/播放最多） |
| 分类专辑（旧端点） | `GET https://m.ximalaya.com/revision/category/v2/albums?pageNum=<n>&pageSize=<n>&sort=<n>&categoryId=<id>` | 仍用于分类 / 新人等 |
| 搜索专辑 | `GET https://www.ximalaya.com/revision/search?core=album&kw=<urlencoded>&page=<n>&rows=<n>` | `kw` 需要 URL encode |

### 2.3 排行榜

| 能力 | 请求 | 鉴权 / 签名 |
|---|---|---|
| 榜单菜单 | `GET https://www.ximalaya.com/revision/rank/v4/rankTabs?sceneId=1` | 无；`data.tabLists` 分组，`tabWraps` 有 rankingId（约 19 组 / 129 项） |
| 榜单专辑 | `GET https://m.ximalaya.com/revision/rank/v4/element?rankingId=<id>` | 需要请求头 **`xm-sign`**；Cookie 可选 |

`xm-sign` 由官方 `dws2.0.0.js` 生成，格式 `<browserID>&&<sessionID>`。App 用随包的隐藏 WebView 页面 `assets/ximalaya/sign.html` 运行该脚本，取回签名；仅内存缓存 10 分钟，不写磁盘、不写日志。签名失效（`params` 等）时自动重签，最多 2 次。不要尝试写死或伪造该签名。

### 2.4 频道

| 能力 | 请求 |
|---|---|
| 频道组 | `GET https://www.ximalaya.com/revision/metadata/v2/group/all` |
| 子频道 | `GET https://www.ximalaya.com/revision/metadata/v2/group/channels?groupId=<id>` |
| 频道专辑 | `GET https://www.ximalaya.com/revision/metadata/v2/channel/albums?pageNum=<n>&pageSize=<n>&sort=<n>&metadataValueId=<id>&metadata=%7B%7D` |

### 2.5 专辑 / 章节 / 主播 / 相关专辑

| 能力 | 请求 | 说明 |
|---|---|---|
| 专辑详情 | `GET https://www.ximalaya.com/revision/album/v1/simple?albumId=<id>` | 标题、主播、封面、简介等 |
| 章节列表 | `GET https://www.ximalaya.com/revision/album/getTracksList?albumId=<id>&pageNum=<n>&pageSize=<n>&sort=<n>` | 分页；`sort` 由 UI 选择 |
| 主播全部专辑 | `GET https://www.ximalaya.com/revision/user/pub?page=<n>&pageSize=<n>&keyWord=&uid=<uid>` | `data.albumList` |
| 相关专辑（hotWord） | `GET https://www.ximalaya.com/revision/seo/hotWordAlbums?id=<albumId>&queryType=1` | 官方 `relative_album` 可能返回空；核心词搜索作兜底 |
| 相关专辑（搜索兜底） | `GET https://www.ximalaya.com/revision/search?core=album&kw=<coreWords>&page=1&rows=22` | 按标题核心词搜索后与 hotWord 结果合并筛选 |

## 3. 播放地址与章节元数据

| 能力 | 请求 |
|---|---|
| 播放地址（秒级） | `GET https://mobile.ximalaya.com/mobile-playpage/track/v3/baseInfo/<unix_seconds>?device=web&trackId=<trackId>` |
| 章节元数据（毫秒级优先） | `GET https://www.ximalaya.com/mobile-playpage/track/v3/baseInfo/<unix_ms>?device=web&trackId=<trackId>&trackQualityLevel=1` |
| 章节元数据（回退） | `GET https://mobile.ximalaya.com/mobile-playpage/track/v3/baseInfo/<unix_seconds>?device=web&trackId=<trackId>` |

- 播放地址请求会带已登录的 web cookie（可选）；`trackInfo.playUrlList[].url` 是 **AES-ECB / PKCS5-PKCS7 + URL-safe Base64** 的密文。
- 解密 key 是 16 字节 hex 常量，见 `ListenPlayUrl.KEY_HEX`；解密后必须是 http(s) URL，取第一个可用项。密钥来自公开网页脚本，不代表会员授权。
- `ret=0` 或 `200` 视为成功；网络不在允许地区等会返回 `ret=927`，解析器会把 `msg` 交给 UI。
- 本地补标签只取元数据，不取播放地址；旧的桌面 UA 可能得到 `ret=1001`，要用移动 UA。
- 播放 URL 有时效；会员 / 付费内容依赖有效的喜马拉雅登录 cookie。

## 4. 评论接口

### 4.1 读评论（签名）

```
GET https://api.ximalaya.com/comments/track_comments?<signed query>
```

业务参数：`track_id=<id>&page=<n>&count=<n>&sort=desc`。评论总数可传 `page=1&count=1` 后读 `total_count`。

签名查询（`XimalayaOpenSigner.signedQuery`）：

1. 业务参数 + 公共参数：`device_id`、`app_key`、`client_os_type=3`、`device_id_type=OAID`、`server_api_version=1.5.1`、`nonce`（18 位随机串）、`timestamp`（毫秒）。
2. 参数按 key 升序拼 `k=v&...`，取 **标准 Base64**。
3. 对 Base64 字符串做 **HMAC-SHA1**（key = client secret）。
4. 对 HMAC 结果做 **MD5**，转小写 hex，追加 `&sig=<hex>`。
5. 常量和实现见 `XimalayaOpenSigner.kt` / `XimalayaCrypto.kt`。凭据是客户端公开常量，不是用户账号密钥。

评论读接口的翻页大小会随内容变化（可能 20/19/17），超页可能返回 `total_count=0`；客户端要用实际页游标并保留已有总数。

### 4.2 写 / 回复 / 删除（网页 Cookie）

| 能力 | 请求 | 表单 |
|---|---|---|
| 发表 / 回复 | `POST https://www.ximalaya.com/revision/comment/v1/create` | `trackId`, `content`, `parentId`（顶层为 0） |
| 删除自己的评论/回复 | `POST https://www.ximalaya.com/revision/comment/v1/cancel` | `trackId`, `commentId` |

- 请求头：桌面 UA、`Accept: application/json, text/plain, */*`、`Accept-Language: zh-CN,zh;q=0.9,en;q=0.8`、`Referer: https://www.ximalaya.com/sound/<trackId>`、`Origin: https://www.ximalaya.com`、`Cookie: <commentCookie>`。
- 需要喜马拉雅登录；只有 APK 登录时用 `commentCookie()` 合成设备 cookie。APK token 是否被网页写接口接受需真机验证。
- 返回 `ret`/`code` 非 `0`/`200` 或 HTTP 非 2xx 时，客户端显示接口 `msg` 或通用失败提示。

## 5. 登录 / 账号接口

### 5.1 扫码（web cookie）

| 能力 | 请求 |
|---|---|
| 生成二维码 | `GET https://passport.ximalaya.com/web/qrCode/gen?level=L` → `{ret, msg, qrId, img}`，`img` 是 base64 PNG |
| 轮询扫码 | `GET https://passport.ximalaya.com/web/qrCode/check/<qrId>/<timestamp_ms>` |

`ret=0` 成功（响应带 `Set-Cookie` web cookie）；`32000` 等待扫码；`32001` 已过期。客户端 1.5s 轮询、最多等 180s 兜底。成功后把 `Set-Cookie` 与已有 cookie 合并。

### 5.2 H5 短信（web cookie）

流程：`h5/nonce/<ms>` → `h5/sms/forward` → `h5/sms/v2/verify` → `h5/login/quick/v2`（均在 `https://passport.ximalaya.com/`，JSON POST）。

- `mobile` 用 RSA 公钥 PKCS#1 v1.5 加密并 Base64（`XimalayaCrypto.encryptMobile`）。
- 请求带 `nonce`、`sendType=1`、GeeTest `fdsOtp`；`verify` 返回 `bizKey`/`smsKey`；`login` 用该 key。
- 每个请求的 `signature` 由 `XimalayaCrypto.webSign`：参数按 key 首字符排序，`k=v&...` + `&WEB_SALT`，整体大写后 SHA-1 取小写 hex。
- H5 的 captcha_id 与 web salt 见 `XimalayaCrypto` 常量。
- 返回 web cookie（`1&_token=...`），不会产生 APK uid/token。

### 5.3 APK 9.5.1.3 短信（uid/token）

流程：`mobile/nonce/<ms>` → `mobile/sms/v3/send` → `mobile/sms/v2/verify` → `mobile/login/quick/v2`。

- 请求头：固定 APK UA `ting_9.5.1(M2102J2SC,Android31)`，`Cookie: 1&_device=android&<uuid>&9.5.1;...`，JSON 请求。
- `signature`：`XimalayaCrypto.apkSign`：参数 key 排序，`k=v&`（保留尾部 &），整体大写 + `MOBILE-V1-` + APK salt，SHA-1 小写 hex。
- `verify` 返回 `smsKey`（也兼容 `bizKey`）；`login` 返回 `uid/token`。
- 身份与 web cookie 独立：APK 登录不覆盖 web cookie，退出时同时清两类身份但保留 device_id。
- captcha_id / salt / RSA 公钥见 `XimalayaCrypto.kt`；GeeTest 4 由 WebView 挑战，其余请求 Kotlin 原生完成。

### 5.4 当前账号信息

```
GET https://www.ximalaya.com/revision/my/getCurrentUserInfo
```

带已保存的 web cookie（或 APK 合成的 `1&_token` cookie），字段兼容 `currentUserUid / uid / userId / id`、`nickname / nickName / userName / name`、`avatar / avatarUrl / logoPic / cover` 等。`ret` 需要为 200 或 0；失败回退本地保存的 UID/登录方式，不影响登录状态。

## 6. 客户端实现位置

- `app/src/main/java/cn/mmusic/app/data/ximalaya/listen/ListenApi.kt`：听书浏览 / 评论 / 播放地址
- `app/src/main/java/cn/mmusic/app/data/ximalaya/XimalayaApi.kt`：扫码 / H5 短信 / APK 短信 / 当前账号
- `app/src/main/java/cn/mmusic/app/data/ximalaya/listen/XimalayaOpenSigner.kt`：`api.ximalaya.com` 的 HMAC/MD5 签名
- `app/src/main/java/cn/mmusic/app/data/ximalaya/listen/ListenPlayUrl.kt`：baseInfo AES 解密
- `app/src/main/java/cn/mmusic/app/data/ximalaya/XimalayaCrypto.kt`：H5 / APK 登录签名与手机号 RSA
- `app/src/main/assets/ximalaya/sign.html` + `dws2.0.0.js`：`xm-sign` 的官方脚本
- 设计说明：[`DESIGN-LISTEN.md`](DESIGN-LISTEN.md)、[`DESIGN-XIMALAYA-LOGIN.md`](DESIGN-XIMALAYA-LOGIN.md)

> 维护提醒：本文示例取自当前代码；接口返回结构变化时以 `ListenParsers.kt` 的解析字段为准，并同步更新本文。
