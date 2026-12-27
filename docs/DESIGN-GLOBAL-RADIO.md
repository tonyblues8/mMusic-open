# 全球电台（R-514 / R-515，0.9.407）

> **2026-12-27 后续实现（以此为准）**：本文是 0.9.407 原始设计；§4 的 cleartext 直连与 `resolveUrl=streamUrl` 已被 1.01.012–1.013（R-620–R-623）的 **HTTPS gateway + 登录 token + HLS sub 签名** 取代：`/radio_token.php?uuid=` → `/radio.php?uuid=&token=`；全局 cleartext=false。当前接口/参数/字段以 [`API-RADIO.md`](API-RADIO.md) 为准。
> 本模块设计状态（当前发布状态见 `docs/DOC-INDEX.md`）：0.9.407 已发布；0.10.000 完整发布（0.9.416 实现）无改动。

> 参考：https://github.com/moli-xia/global-radio （Vue 3 + Vite + Capacitor 的 Radio Browser 客户端）。
> 本文是 mMusic 原生复刻的事实来源；界面/播放必须复用 mMusic 公共组件，不复制 Web Audio 播放器。

## 1. 目标与范围

在听书模块顶部增加「电台」入口，进入独立的全球电台模块：

- Radio Browser 数据源：用户指定 7 个地址，`Radio Browser tony` 为 priority 0 默认首选，失败自动回退；
- 首页：热门、为你推荐、随便听听、最新、下拉刷新；
- 搜索：中文/英文电台名、标签快筛（全部/音乐/新闻/脱口秀/体育）、搜索历史、热门搜索、加载更多；
- 收藏、播放历史（按日期分组）、清空/单条删除；
- 电台详情：封面/国家/语言/编码/码率/标签，播放/暂停、收藏、分享、访问官网；
- 设置：睡眠定时、数据源状态/切换/重新检测；
- 播放：沿用唯一 `Playback`（ExoPlayer + MediaSession + 通知/锁屏），底部使用公共 `MiniPlayer`；不创建第二个播放器或媒体会话。

沿用 mMusic 现有中文界面和 App 主题/深浅色设置；不新增独立的电台语言/主题系统。App 音量由系统控制。

## 2. 数据源（用户指定）

priority 越小越先；代码见 `data/radio/RadioBrowserProviders.kt`，单元测试断言 tony 第一。

| priority | name | baseURL |
|---|---|---|
| 0 | Radio Browser tony | https://raapi.6deng.cn:3443 |
| 1 | Radio Browser US1 | https://us1.api.radio-browser.info |
| 1 | Radio Browser DE1 | https://de1.api.radio-browser.info |
| 1 | Radio Browser NL1 | https://nl1.api.radio-browser.info |
| 1 | Radio Browser FR1 | https://fr1.api.radio-browser.info |
| 1 | Radio Browser AT1 | https://at1.api.radio-browser.info |
| 1 | Radio Browser ALL | https://all.api.radio-browser.info |

行为：

1. 首次请求前并行探测各源 `/json/stations/topvote/1`（2.5 秒、User-Agent=`RadioApp/1.0`），按 priority 选最靠前的成功源；tony 成功时必定优先。
2. 当前源请求失败时，按 priority 顺序重试其它源；成功的源成为当前源。
3. 进程内内存缓存：TTL 300s（`CACHE_TTL_MS`），key→(timestamp,data)；`size>80` 时 **整表 `clear()`**（不是淘汰最旧）；`bypassCache=true` 跳过读（刷新/重新检测）；不持久化（`RadioBrowserClient.kt:32,187,201`）。
4. 设置页可手动点选源（先探测再切换）；默认文案显示 tony 为首选，当前实际源另列（例如 tony 超时后回退到 DE1）。

## 3. API 映射（Radio Browser，均 GET）

> 完整参数（含 codec / bitrate / hidebroken 等）、token gateway 和 HLS sub 说明见 [`API-RADIO.md`](API-RADIO.md)。

| 功能 | 路径 | 参数/说明 |
|---|---|---|
| 搜索 | `/json/stations/search` | `name`（支持中文，OkHttp 自动编码）、`tag`、`order=random`、`limit`、`offset`、`hidebroken=true` |
| 热门/推荐 | 搜索组合 | 中文：`language=chinese&tag=music&order=random` + `countrycode=CN&order=random` 合并去重打乱；其它回退 `tag=music&order=clickcount&reverse=true` |
| 最新 | 搜索 | `order=lastchecktime&reverse=true` |
| 随机 | 搜索 | `order=random` |
| 国家/语言/标签 | `/json/countries`、`/json/languages`、`/json/tags` | 语言按 stationcount 降序；标签剔除 <=10、取前 100 |
| 详情（可选） | `/json/stations/byuuid/{uuid}` | 当前详情页直接使用已加载对象，不强制重拉 |
| 点击统计 | `/json/url/{uuid}` | 详情起播时异步记录，失败不影响播放 |

解析模型 `RadioStation` 按 Radio Browser JSON 字段（`stationuuid`/`url_resolved`/`countrycode`/`lastcheckok` 等）用 kotlinx.serialization 解码；未知/null 字段容错。播放 URL 优先 `url_resolved`，没有则回退 `url`。

## 4. 播放核心（复用，不新增）

- `Track.SOURCE_RADIO = "radio"`，`Track.radioStation: RadioStation?`；`RadioStation.toTrack()` 生成仅含当前台的单条队列。
- `Playback.playRadioStation(station)` 调用现有 `playQueue` → `playAt` → ExoPlayer；
  - 1.01.012 起 `resolveUrl` 对 radio 先取 mMusic 登录 token，再用 `RadioGateway.playableUrl(station, token)` 生成 gateway URL；不调用网易 `/song/url`（本文早先写的直接 `station.streamUrl` 已过时）；
  - 不查歌词、不查网易评论、不补封面详情、不写网易历史/快照/续播；
  - `PlayHistory` 不记录，写入独立的 `RadioHistoryStore`；`currentAudioModule()` 返回 `MODULE_RADIO`，不覆盖音乐/听书 tab 会话；
  - `PlaybackService` 的同一个 MediaSession/通知/锁屏照常显示电台标题、国家/地区、封面；下一首/上一首命令即使存在也对单台队列无操作。
- 公共 `MiniPlayer`：电台显示收藏电台、暂停/播放，隐藏下载、下一首、进度条；收藏使用 `RadioFavoritesStore`，不要求登录；点击小播放条由 `AppRoot` 进入电台详情。
- 公共 `PlayerScreen` 不作为电台入口；参考项目本身也只有播放条+详情，没有独立全屏播放页。
- **历史（已被 R-620/R-623 取代）**：0.9.407 曾放开 cleartext 直连 http 流；现在 `AndroidManifest` 全局 `usesCleartextTraffic=false`，所有电台走 8444 HTTPS gateway 的 `uuid+token`（见 API-RADIO.md），不再有明文域名白名单。D-122/C-185 的旧取舍不再生效。

## 5. 界面与公共组件映射

| 页面 | 文件 | 复用组件 |
|---|---|---|
| 听书入口 | `ui/listen/ListenHomeScreen.kt` | ListenHomeTopBar（新增 Radio 图标） |
| 电台首页 | `ui/radio/global/GlobalRadioHomeScreen.kt` | AppTopBar、RadioStationRow→CoverCard、SectionTitle、RefreshContainer、Loading/Error/EmptyBox |
| 搜索 | `GlobalRadioSearchScreen.kt` | AppTopBar、OutlinedTextField、FilterChip、RadioStationSongRow→SongRow、Empty/Loading/ErrorBox |
| 收藏/历史 | `GlobalRadioLibraryScreens.kt` | AppTopBar、RadioStationSongRow→SongRow、EmptyBox、AlertDialog |
| 详情 | `GlobalRadioStationScreen.kt` | AppTopBar、DetailHeader、AppCover（内部） |
| 设置 | `GlobalRadioLibraryScreens.kt` | AppTopBar、SettingsSection、SettingsChoiceFlowRow、OutlinedTextField、RadioButton |
| 播放 | 全局 `MiniPlayer`/`Playback` | 不新增 |

`RadioStationRow`/`RadioStationSongRow` 只是「公共组件组合」，不是新播放器/新页面框架；静态守卫 `scripts/check_ui_contracts.py` 断言电台页面不含 `ExoPlayer`/`MediaSession`/`PlayerView`，且首页/搜索/详情/设置分别调用公共组件。

## 6. 本地数据

- `mmusic_radio_favorites`：`List<RadioStation>`，最多 300，`RadioFavoritesStore.toggle/isFavorite/clear`。
- `mmusic_radio_history`：`List<RadioHistoryEntry(station,timestamp)>`，最多 300；5 分钟内同台只更新时间戳；`RadioHistoryStore.record/remove/clear`。
- `mmusic_radio_search_history`：最多 12 个搜索词；热门搜索为本地常量 `RADIO_POPULAR_SEARCHES`（不发网络请求）。
- 睡眠定时 `RadioSleepTimer`：可选 15/30/45/60/90/120 分钟 + 自定义 1..480 分钟（越界提示「请输入 1-480 分钟」）；显示剩余时间与「取消定时」；到 0 调 `Playback.pauseForTabSwitch()`，不创建新播放器；状态只在进程内，杀进程/重启失效。
- 收藏/历史/搜索历史都独立于网易喜欢、听书收藏、影视收藏。

## 7. 测试与验收

- 0.9.407 当时 JVM 230 / 0 failed / 6 skipped（新增 5 条：数据源顺序、搜索参数中文/空值、RadioStation 序列化、url 回退、RadioStation→Track）；当前 1.01.001 全量 JVM 368/77 类。
- 静态 UI 契约：当前 325/325，一致 102/102（0.9.407 当时 99/99）。
- 模拟器：首页加载、搜索 SomaFM、起播、收藏、历史、睡眠定时、设置数据源、Audio mini；证据见 `projects/mMusic/test-report/0.9.407/` 与测试报告。
- 数据源：2026-12-19 19:34 已修复服务器旧防火墙快照导致的 tony 源 504；`/json/stats` HTTP 200，App 重新检测数据源已选 tony；见 `projects/mMusic/INCIDENT_2026-12-19-RADIOBROWSER-FIREWALL.md`。
- 仪器化/smoke 未跑；真机待确认。
