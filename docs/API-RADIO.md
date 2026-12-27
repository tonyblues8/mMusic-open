# 全球电台数据接口（Radio Browser + mMusic 网关）

> 依据 `data/radio/RadioBrowserClient.kt`、`RadioBrowserProviders.kt`、`RadioModels.kt`、`RadioGateway.kt`、`RadioTokenApi.kt`、`RadioTokenDataSourceFactory.kt` 及 relay 协议整理（2026-12-27，1.01.022）。
> Radio Browser 是公开的社区电台目录；站点 API 无需登录。mMusic 的播放请求另走自建 HTTPS 网关并需要 mMusic 登录 token。

## 1. Radio Browser 数据源

7 个数据源（`RadioBrowserProviders.ordered`）：`https://raapi.6deng.cn:3443`（priority 0），`us1/de1/nl1/fr1/at1/all.api.radio-browser.info`（priority 1）。
客户端启动时并行探测各源 `GET /json/stations/topvote/1`（2.5s 超时、UA `RadioApp/1.0`），按 priority + 声明顺序选第一个成功源；请求失败自动回退其它源并记住成功源。进程内数据缓存 5 分钟，`bypassCache=true` 跳过；设置页可重新检测/手动切换。
所有 Radio Browser API 均 GET，query 空值不发送（`RadioSearchParams.toQuery`）。

### 1.1 端点

| 用途 | 路径 | 参数 |
|---|---|---|
| 搜索电台 | `/json/stations/search` | 见下表 |
| 热门/推荐 | `/json/stations/search` 组合 | 1) `language=chinese&tag=music&order=random` + 2) `countrycode=CN&order=random`，按 `stationuuid` 去重、随机合并；都空时回退 `tag=music&order=clickcount&reverse=true` |
| 最新 | `/json/stations/search` | `order=lastchecktime&reverse=true` |
| 随机 | `/json/stations/search` | `order=random` |
| 按 uuid 取台 | `/json/stations/byuuid/<stationuuid>` | 无参；取第一条 |
| 国家 | `/json/countries` | 无参 |
| 语言 | `/json/languages` | 无参；客户端按 `stationcount` 降序 |
| 标签 | `/json/tags` | 无参；过滤 `stationcount > 10`，降序取 100 |
| 点击统计 | `/json/url/<stationuuid>` | 启动播放后异步；失败不影响播放 |
| 探测 | `/json/stations/topvote/1` | 仅探测来源是否可用 |

### 1.2 `/json/stations/search` 参数（`RadioSearchParams`）

| 模型字段 | query 键 | 说明 |
|---|---|---|
| `name` | `name` | 名称（OkHttp 编码中文） |
| `country` | `country` | 国家名 |
| `countryCode` | `countrycode` | ISO 国家代码（如 `CN`） |
| `state` | `state` | 州/省 |
| `language` | `language` | 语言名（如 `chinese`） |
| `tag` | `tag` | 标签 |
| `codec` | `codec` | 编码（如 MP3/AAC） |
| `bitrateMin` | `bitratemin` | 最小码率 |
| `bitrateMax` | `bitratemax` | 最大码率 |
| `order` | `order` | `name`/`language`/`country`/`votes`/`clickcount`/`lastchecktime`/`random` 等 |
| `reverse` | `reverse=true` | 仅在 true 时发送 |
| `offset` | `offset` | 偏移 |
| `limit` | `limit` | 条数 |
| `hideBroken` | `hidebroken=true` | 默认 true（只在 true 时发送） |

### 1.3 `RadioStation` 字段映射

`kotlinx.serialization` 的 `@SerialName` 映射；未知/null 默认值容错：

| 模型 | JSON 键 | 用途 |
|---|---|---|
| stationUuid | `stationuuid` | 唯一 id；网关 uuid；缺失则不能走 gateway |
| name | `name` | 台名 |
| url | `url` | 原始流地址；`url_resolved` 空白时的回退 |
| urlResolved | `url_resolved` | 优先流地址（`streamUrl` = urlResolved 非空 ? urlResolved : url） |
| homepage | `homepage` | 官网 |
| favicon | `favicon` | 封面；AppCover 会 toHttps |
| tags | `tags` | 逗号分隔 → `tagList` |
| country | `country` | 国家显示 |
| countrycode | `countrycode` | 国家代码 |
| state | `state` | 省/州 |
| language | `language` | 语言 |
| votes | `votes` | 投票数 |
| codec | `codec` | 编码 |
| bitrate | `bitrate` | 码率 |
| hls | `hls` | 1 表示 HLS（**不能仅看 URL 后缀**） |
| lastCheckOk | `lastcheckok` | 最近检查是否可用 |
| clickCount | `clickcount` | 点击次数 |

`RadioCountry{name, iso_3166_1→code, stationcount}`、`RadioLanguage{name, iso_639→code, stationcount}`、`RadioTag{name, stationcount}`。

## 2. mMusic 播放网关（唯一播放路径）

所有带 `stationuuid` 的可解析电台（http/https）都走：

```
GET https://mv.6deng.cn:8444/radio_token.php?uuid=<stationuuid>   # 先取登录 token；带 mMusic cookie
GET https://mv.6deng.cn:8444/radio.php?uuid=<uuid>&token=<token> # ExoPlayer 的实际 URL
```

### 2.1 `/radio_token.php`

- 需要 mMusic web 登录（Maccms cookie）；客户端先检查 `MaccmsAuth.isLoggedIn`，未登录 Toast「请先登录 mMusic 账号后再收听全球电台」。
- 响应 JSON：`{code:1, token:<HMAC token>, exp:<秒级 Unix 时间>}`；401/403 时消息来自 `msg`，其他非 2xx 是凭证请求失败。
- token：`base64url(JSON{u,s,e}) + "." + HMAC-SHA256`，绑定 uid + stationuuid + 900 秒过期；服务器从 cookie 调 7443 appinfo 验证 uid，**不信任客户端 uid**。
- 客户端按 `uid|stationUuid` 内存缓存；默认剩 <30s 重取；`RadioTokenApi.token(..., minValiditySeconds=90)` 用于提前续期。
- **不落盘/不写日志**；Nginx access log 只记 `$uri`，relay 日志把 token/sub 脱敏。

### 2.2 `/radio.php`

- query：`uuid`（必填）、`token`（必填）、`sub`（HLS 的 http 分片/子播放列表子网关，可选）。
- relay 验证 token 签名、uuid 绑定与 exp；过期/缺 token → 401。
- **HLS 判断**：`RadioStation.hls == 1`（App MIME）+ 服务端真实 Content-Type 或 sniff `#EXTM3U`，不靠 URL 后缀（5000 条样本里有 6 条 hls=1 但路径没有 `.m3u8`）。
- HLS m3u8 中相对/子 playlist/URI 属性会改写为上游绝对 URL；上游为 **http** 的分片改写成 `/radio.php?...&token=...&sub=<b64url(upstreamURL)>.<HMAC(sub|uuid|b64)>`，避免 App 全局 cleartext=false 拦截；https 分片仍直连 CDN（公开流，不是 DRM）。
- 上游 URL 仅允许 http/https、公网 IP（DNS pin），并用带证书校验的连接；不得绕过。
- `RadioTokenDataSourceFactory`（Media3 `ResolvingDataSource`）在每个 `/radio.php` 请求 open 前检查 URL token 的 `exp`：剩 ≤90 秒先请求新 token 并重写 URL 再发请求，**不换 MediaItem、不 seek**；正常不会出现 15 分钟到期后的 401 中断。
- 旧的 401 → 清 token 缓存 → 重试链仍保留，仅作 secret 轮换等异常兜底。
- 播放：`RadioStation.toTrack()` 生成 `Track.SOURCE_RADIO`；`Playback` 不做网易 `/song/url`、不查歌词/网易评论、不写音乐历史/快照；播放历史用 `RadioHistoryStore`（独立）。流地址优先 `url_resolved`，空回退 `url`；`hls` 标记在 `toTrack` 时转成 Media3 MIME。
- 本地：`RadioFavoritesStore`/`RadioHistoryStore`/`RadioSearchHistoryStore` 独立于音乐/听书；收藏/历史 ≤300，搜索历史 ≤12；睡眠定时仅进程内。

## 3. 实现位置

- `data/radio/RadioBrowserClient.kt`：探测/切换/请求/缓存/搜索组合
- `data/radio/RadioModels.kt`：`RadioStation`、`RadioSearchParams` 与转换
- `data/radio/RadioGateway.kt`：`playableUrl()`、token exp 解码与 URL 重写
- `data/radio/RadioTokenApi.kt`、`RadioTokenDataSourceFactory.kt`：token 获取/提前续期
- `deploy/radio-relay/radio_relay.py`、`deploy/radio-relay/nginx-radio.conf`：网关/签名/改写（部署参考）

> 设计历史详见 [`DESIGN-GLOBAL-RADIO.md`](DESIGN-GLOBAL-RADIO.md)。该文写于 0.9.407，§4 中「允许 cleartext 直连」的方案已被 1.01.012–1.013 的 **HTTPS 网关 + 登录 token + sub 签名** 取代；以本节和代码为准。
