# mMusic 技术架构

> 基础版本：0.9.307；本文件设计基线 **0.10.000**（当前发布状态见 `docs/DOC-INDEX.md`：公开 1.00.013）（0.9.416 实现；影视 HLS 播放列表层面剔除广告 segments：MovieAdPlaylistFilter + 过滤 HLS parser + MediaSource 组合；含 0.9.414/0.9.413 已取代的运行时 seek、0.9.412 广告跨片源、0.9.411 广告断点解析、0.9.410 分类收费/免费/VIP 过滤、0.9.409 分类页数据源、0.9.408 听书首页下拉刷新/栏目更多、0.9.407 全球电台/听书顶部入口及 0.9.406 锁屏修复）；此前 0.9.404（0.9.378–0.9.388 的皮肤包、统一编辑器、社区/网页投递已在代码与专题文档；本文分层/链路基线仍有效）。
> 配套：`docs/DESIGN.md`（功能点）、`docs/DESIGN-API.md`（接口字段）、`docs/DESIGN-DATA.md`（存储结构）。
> 本文写清**代码分层、模块边界、关键链路时序、并发与生命周期、错误处理、构建发布**；改代码前先在这里找对应约束。

---

## 3.1 分层与依赖规则

```
┌────────────────────────────────────────────┐
│ ui/  (Compose)                             │
│   AppRoot 路由 / BottomTabs / 各 Screen     │
│   components/ 通用组件                      │
├────────────────────────────────────────────┤
│ player/  Playback / TrackResolver /         │
│          PlaybackService / DownloadService  │
├────────────────────────────────────────────┤
│ data/  api/ Repository + NeteaseClient      │
│        model/ 数据模型                      │
│        Settings / PlayHistory / ... 存储     │
└────────────────────────────────────────────┘
```

| 规则 | 说明 |
|---|---|
| 单向依赖 | `ui → player/data`；`player → data`；`data` 不依赖 `ui/player` |
| 单一播放器 | 全局只有一个 `Playback` 单例持 ExoPlayer；UI 只读 `Playback.state` |
| Repository 边界 | 每个领域一个 Repository；UI 不直接拼 URL / 解析 JSON |
| 错误收敛 | Repository 内 `apiRunCatching{}` 返回 `Result`；**`IOException` 只当失败不 `captureNonFatal`；非 IOException 才走 `captureNonFatal`**；播放失败只报 `UNKNOWN`（R-574，见 §3.14）。UI：有旧 items 时保留并显示重试，空/错误态文案见 `DESIGN.md §1.5` |
| 无全局可变 UI 态 | 页面状态用 `remember/StateFlow`；跨页状态仅 `MvPlaybackState`、`Playback`、存储单例 |

### 3.1.1 包结构

| 包 | 职责 | 代表文件 |
|---|---|---|
| `ui/` | 路由与页面 | `AppRoot.kt`、`Route.kt`、各 `*Screen.kt` |
| `ui/components/` | 复用组件 | `AppTopBar`、`PagedListContainer`、`PagedGridContainer`、`AppCover`、`States`、`MiniPlayer` |
| `ui/{home,player,mv,comment,...}/` | 领域页面 | `HomeScreen`、`PlayerScreen`、`MvScreen`、`CommentScreen` |
| `data/api/` | 接口与解析 | `NeteaseClient`、各 `*Repository`（含 `RecommendRepository`：/top/song、/personalized/mv、/toplist/artist、/personalized/djprogram） |
| `data/model/` | 序列化模型 | `Track`、`AlbumRef`、`CommentItem`、`MvItem` |
| `data/` | 本地存储 | `Settings`、`PlayHistory`、`PlaylistResume`、`DownloadStore`、`SecureStore` |
| `player/` | 播放与下载 | `Playback`、`TrackResolver`、`PlaybackService`、`DownloadService`、`VocalCancelProcessor` |

---

## 3.2 播放链路

### 3.2.1 组件

| 组件 | 职责 | 关键 API |
|---|---|---|
| `Playback` | 单例；ExoPlayer 生命周期、队列窗口（3 首）、播放模式、`StateFlow` | `playQueue` / `toggle` / `next` / `previous` / `seekTo` / `playLocalQueue` |
| `TrackResolver` | 音质降级链、试听跳过、地址缓存 | `resolve(songId)` |
| `RemoteMediaCheck` | 播放/下载共用的地址清理与远端可用性校验 | `cleanUrl` / `check(url, knownSize, allowMmr)` |
| `PlaybackService` | MediaSessionService：通知、锁屏、耳机按键 | `MediaSession` + `MediaController` |
| `VocalCancelProcessor` | 实时人声消除 | Media3 `AudioProcessor` |
| `PlaybackSnapshot` | 冷启动快照 | `saveQueue` / `load` / `clear` |

### 3.2.2 时序（在线播放）

```
UI 点击歌曲
  → Playback.playQueue(tracks, index, resumeKey?)
  → state = loading；写 PlaybackSnapshot（若为在线队列）
  → 解析当前窗口 3 首（windowEpoch 先 +1，作废旧补队列任务）：
       TrackResolver.resolve(songId)
         → GET /song/url/v1?id&level
         → freeTrialInfo != null：视为试听，零网络跳过，走 /song/url/match
         → 失败：fallbackChain(level) 逐级重试 → 记录降级提示
         → RemoteMediaCheck.check：HEAD → Range → v1.size → MMR
            （HTTP 2xx / content-type 非 HTML·JSON·XML / size≥20KB；不卡时长）
         → match：code!=200 失败；地址同样 cleanUrl+check
         → 成功：缓存 url（内存，key=songId）
  → ExoPlayer.setMediaItems(window) + prepare + play
  → PlaybackService 发通知/锁屏
  → onMediaItemTransition：
       校验 mediaId 与 queue[enqueuedStart+playerIndex]；不一致按 mediaId 校正 UI
       靠近窗口末尾 → appendMore（捕获 epoch/expectedEnd，写前校验）
       PlaylistResume.save(resumeKey, trackId, index, 0)
  → 进度回调（每 500ms）：state.position 更新；每 5s 写快照
```

### 3.2.3 约束

- **不要在主线程解析地址**（网络）；协程在 `Dispatchers.IO`。
- 切歌必须取消上一次解析任务；`windowEpoch` 再兜一层，旧结果不写播放器（R-261）。
- **补队列/插入必须校验窗口**：`appendMore` 同一时间只跑一个任务，写前校验 `epoch/enqueuedEnd/mediaItemCount`；`jumpTo/next/previous` 先 `windowAligned()`（逐条比 mediaId），错位回退 `playAt` 重建。
- 播放失败：先降级重试；仍失败 → 提示；并 `pause+clearMediaItems`，避免「界面新歌、声音旧歌」。
- 视频/MV 复用 `Playback.exoPlayer` 的 video 模式：`videoEpoch` 丢弃过期解析；进视频时作废音频窗口/补队列（`appendMore/insertNext` 在 videoMode 直接返回）。
- 本地歌曲进 MV：记录 `audioResumeWasLocal/localIndex/localPosition/playing`，`stopMv` 回 `playLocalQueue(..., startPositionMs)`；在线仍走 `playAt`。
- 地址显示/复制：`PlayerUiState.playingUrl` 是唯一数据源（音频去参、视频带签名）；复制入口读它，不在 UI 里重新拼。

---

## 3.3 下载链路

### 3.3.1 时序

```
UI 点下载（音频/视频）
  → DownloadService.enqueue(Task(kind, songId|vid|mvId))
  → 前台服务 + 通知
  → 解析直链：
       音频 /song/url/v1?level= → freeTrialInfo 则跳过 → /song/url/match
              → RemoteMediaCheck.check（HTTP/content-type/size，不卡时长）
       视频 /video/url?id=<hex> 或 /mv/url?id=<mvid>
              → RemoteMediaCheck.check(url, 0, allowMmr=false) 预检
  → 推断扩展名：URL path → Content-Type → 兜底 mp4
  → MediaStore 插入（RELATIVE_PATH, DISPLAY_NAME, IS_PENDING=1）
  → 流式写文件（进度回调 → 通知）
  → IS_PENDING=0
  → DownloadStore.add(DownloadItem(key, kind, ext, uri, sizeBytes, ...))
  → 通知「下载完成」
```

### 3.3.2 约束

| 约束 | 说明 |
|---|---|
| 幂等 | 同 `key` 已存在 → 跳过（不重复下载） |
| 并发 | 串行队列（避免多任务抢带宽/MediaStore 冲突） |
| 失败 | 删除半成品（pending 行 + 文件），通知失败 |
| 外部删除 | 下载管理打开时同步校验 uri，失效条目清理 |
| 视频封面 | 播放时按 id 查封面（hex → `/video/detail`，数字 → `/mv/detail`），失败用默认图 |
| 试听 | v1 返回 `freeTrialInfo` → 不下载 30 秒片段，走 `/song/url/match`；match 失败则失败并提示原因 |
| 地址校验 | 下载前 `RemoteMediaCheck`（与播放同一套）；视频预检证伪（HTML/JSON/4xx/5xx）即拒，证明不了放行 |

---

## 3.4 列表与分页

### 3.4.1 组件职责

| 组件 | 职责 |
|---|---|
| `PagedListState<T>` | `items/loading/refreshing/loadingMore/error/hasMore`；`initialLoad/refresh/loadMore/maybeLoadMore(last, renderedCount)` |
| `PagedListContainer` | `LazyColumn` + `PullToRefreshBox` + 固定 48dp footer；`snapshotFlow` 触底；`renderedItemCount` 供合并行场景 |
| `PagedGridContainer` | 网格 + `indexScale` 换算（每行 N 个） |
| `PagedLoadMoreEffect` | 自定义列表的触底加载 |

### 3.4.2 规则

- **单一触发源**：容器 index → `maybeLoadMore`；footer 只负责展示，不主动 `loadMore`（L-85）。
- **渲染行数**：合并/过滤条目（如评论回复并入父评论）必须传 `renderedItemCount`，否则触底永不成立。
- **稳定 key**：`items(list, key = { it.id })`，避免追加时行错位。
- **footer 固定高度**：48dp，三态（转圈/加载更多/没有更多了）不改变高度。
- **切换排序/筛选**：复用同一 `PagedListState`，变量在 fetch 调用时读取（L-82）；不要 `remember(排序变量)` 重建。

---

## 3.5 状态、路由与生命周期

### 3.5.1 路由与返回栈分层渲染（R-225）

- `AppRoot` 维护 `backStack: List<Route>`；路由内容抽成 `renderRoute(route)`（局部 `@Composable` lambda）。
- 渲染时**按返回栈逐层渲染**（`backStack.forEachIndexed` + `key(index, route)`），隐藏层 `alpha=0` 但**保持组合**，因此滚动位置、已加载数据、分页状态在返回后原样恢复。
- 隐藏层处理：
  - 触摸：`pointerInput` 在 Initial pass 消费所有事件，避免误触下层；
  - 返回键：通过 `CompositionLocalProvider(LocalOnBackPressedDispatcherOwner provides 独立 dispatcher)` 隔离，隐藏层的 `BackHandler` 不会触发；
  - 结构一致：隐藏层与顶层用同一套 `CompositionLocalProvider + Box` 结构，只改 Modifier/值，避免角色切换时子树重建（否则状态仍会丢）。
- 保留策略：`stackVisibleIndex − index > 4` 才丢弃 → **当前层 + 最近 4 层 = 最多 5 层**；`isImmersiveMvPlayer` 的页面非顶层不保留（避免两个 PlayerView 同时 attach）。
- Tab 切换：固定 5 个 tab 槽位 + `tabBackStacks` 各自保存自己的栈，切 tab **不重建**根页面（`AppRoot.kt:1347-1352`）。

### 3.5.2 路由

- `AppRoot` 持有 `backStack: List<Route>`；`push/pop/switchTab`。
- `Route.isImmersiveMvPlayer`（Mv/MvDetail/VideoPlay/ArtistMv）→ 内容区不套 Scaffold 内边距。
- 返回键处理顺序：全屏 → 评论面板 → 页面返回。

### 3.5.3 全局 UI 状态

| 状态 | 位置 | 影响 |
|---|---|---|
| `MvPlaybackState.active` | 进程级 | 隐藏迷你播放条/底栏 |
| `MvPlaybackState.fullscreen` | 进程级 | 隐藏操作栏与系统栏 |
| `MvPlaybackState.commentsOpen` | 进程级 | 隐藏底部 tab（评论面板打开时） |
| `Settings.darkThemeFlow` | StateFlow | 全局主题 |
| `DownloadStore.items` | StateFlow | 下载列表实时刷新 |

### 3.5.4 IME 与窗口

| 项 | 决策 |
|---|---|
| `windowSoftInputMode` | `adjustNothing`（Manifest）：键盘不压缩/不平移窗口 |
| 评论输入框 | `imePadding()`（布局阶段）跟随键盘；面板按 `parentReservesNavBar` 补齐差额 |
| IME 可见时 | 隐藏 Scaffold 底栏（迷你播放条/tab） |

### 3.5.5 并发

| 场景 | 方案 |
|---|---|
| 页面请求 | `rememberCoroutineScope`，离开页面取消；取消不显示错误（L-66） |
| 全局任务 | `AppScope`（Application 级）用于预取/下载 |
| 视频分类预取 | 进程内一次（`prefetchStarted`），结果写磁盘缓存 |
| 下载 | `DownloadService` 前台服务，串行队列 |

---

## 3.6 错误处理

| 层 | 策略 |
|---|---|
| Repository | `apiRunCatching{}` → `Result<T>`；网络异常与业务错误分开 |
| 播放 | 音质降级链；失败提示 + 跳过 |
| 分页 | 错误存 `state.error`，footer 显示重试；不清空已有 items |
| 存储 | 解析失败返回空/默认值，不清空其他键（cookie 解密失败只视为未登录） |
| 全局 | `AppScope` 未捕获异常记录日志，不崩溃 |

---

## 3.7 构建与发布

| 项 | 值 |
|---|---|
| 工具链 | Kotlin 2.2.10 / AGP 9.5.3 / Gradle 9.6.0 / JDK 21 |
| SDK | compileSdk 36 / targetSdk 36 / minSdk 26 |
| 依赖 | Compose BOM 2026.02.01 / Media3 1.5.1 / OkHttp 4.12 / kotlinx.serialization 1.7.3 / Coil 2.7 |
| 签名 | `-PMMUSIC_STORE_FILE/PASSWORD/KEY_ALIAS/KEY_PASSWORD`；缺省 debug 签名 |
| 产物 | `dist/mMusic-<versionName>.apk` |
| 发布（第一档） | 本地签名 APK → `scripts/release-private.sh` → 真机测试 → `scripts/release-github.sh v<ver>` 上传同一份 APK |
| 发布（第二/三档） | `v*.*.000` tag → CI 签名 Release → `scripts/release-deploy.sh v<ver>` 部署同一份 CI 资产 |
| 质量门 | `:app:lintRelease` 0 error；安装启动无崩溃；关键用例回归 |

### 3.7.1 发布检查清单

1. 第一档：`assembleRelease` 成功、`release-private.sh` 更新私有服务器；用户真机确认后 `release-github.sh` 上传同一份 APK；
2. 第二/三档：按档位覆盖范围测试 → `.000` tag → CI 签名 Release → `release-deploy.sh` 同步部署 CI 资产；
3. 安装并验证版本号；
4. 两条 URL 与 APK 内部版本核对；
5. 账本同步：`REQUIREMENTS`、`TEST_CASES`（用例 + 执行记录）、`CHANGELOG`、`HANDOFF`。

---

## 3.8 性能预算

| 指标 | 目标 | 实测基准 |
|---|---|---|
| 冷启动首屏 | ≤ 2s | 首页首屏 1.2–1.6s |
| 视频分类首屏（冷） | ≤ 3s | 2.1–2.4s → 缓存命中约 0.7s |
| 列表翻页 | ≤ 1s | 依赖网络 |
| APK 体积 | ≤ 20MB | 约 17–18MB |
| 内存 | 播放时 ≤ 300MB | 模拟器约 180–220MB |

## 3.9 媒体标签与本地文件（R-229/R-244/R-250）

- `player/MediaTagger`：MP3（ID3v2.4：TIT2/TPE1/TALB/USLT/APIC/TXXX:NETEASE_ID/TXXX:YRC）、FLAC（Vorbis Comment + PICTURE 块）。
- `data/local/LocalTagReader`：MMR 读标题/歌手/专辑/封面；自研解析 ID3 TXXX/USLT、FLAC Vorbis；`content://` 先查 MediaStore DATA 拿真实路径。
- `data/local/LocalTagWriter`：缓存临时文件 → `MediaTagger.tag` → `contentResolver.openOutputStream(uri, "rwt")` 覆盖；支持 **mp3/flac/m4a/mp4/m4v**，返回 typed `WriteResult`；只有 `NO_WRITE_ACCESS` 才提示「不是本应用下载的」。
- `data/local/CoverUtil`：封面统一 JPEG（≤1200px），避免大图/PNG 写不进 APIC。
- `data/local/LocalCoverStore` / `LocalTagCache`：封面磁盘缓存 + 内存 LRU。
- **历史失败**：早期 MP4/M4A 写 `moov/udta/meta/ilst` 后 ExoPlayer 报 `ERROR_CODE_IO_UNSPECIFIED`，D-14 关闭；**R-268/R-482 起已用 mp4parser 重新实现并验收**（见下条），不要再把 D-14 当作当前状态。
- **MP4/M4A（R-268/D-23）**：`org.mp4parser:isoparser:1.9.56` 写 `moov/udta/meta/ilst`（©nam/©ART/©alb/©lyr/covr）；moov 在 mdat 之前时，moov 变大会后移 mdat，需同步 stco/co64 偏移，再原地替换 moov（尾部整体移动）。**Android 必须先预加载** `PropertyBoxParserImpl.BOX_MAP_CACHE`：mp4parser 用 `ClassLoader.getSystemResourceAsStream` 读 `isoparser2-default.properties`，系统类加载器在 APK 里看不到资源，否则 `Properties.load(null)` 抛 NPE。**不能**直接写 MediaStore 的 DATA 路径（部分 ROM 拒绝，实测 tag=false），视频下载要先落 cache 临时文件、写完标签再复制进 MediaStore。
- **权限**：下载/播放/回写本 App 文件都不需要 `MANAGE_EXTERNAL_STORAGE`；视频必须写 `Movies/`（MediaStore.Video 不允许 `Music/` 根目录）。
- **非本应用文件的标签（R-253）**：用 SAF `ACTION_OPEN_DOCUMENT_TREE` + `takePersistableUriPermission(READ|WRITE)`，由 `data/local/SafTagBackfill` 递归扫描目录、按 id/歌名匹配、写标签并回读标题校验；**不要**申请「所有文件访问」（D-17）。

## 3.10 下载服务细节（R-237/R-246/R-249）

- 音频：先落 `cacheDir` 临时文件写标签，再复制进 MediaStore；`existingFile` 忽略 `IS_PENDING=1`。
- 视频：先写 cache 临时文件（MP4/M4A 用 mp4parser 写标签）→ 复制进 MediaStore；`PurgePendingVideo` 清孤儿行；`/mv/url` 多分辨率兜底 + `/video/url` + http→https 重试。
- 失败原因 `lastFailReason` 进通知；队列结束统一 Toast 一次（成功/部分失败/全失败/已存在跳过）；`forceOverwrite` 默认 false（临时覆盖版曾置 true，已回退）。
- **试听/校验（R-257）**：`resolveDownloadUrl` 与播放共用 `SongUrlResponse/isTrialOnly()/RemoteMediaCheck`；视频 `resolveVideoUrl` 后加 `check(url, 0, allowMmr=false)`；`match` 的 `code != 200` 判失败。

## 3.11 通知与媒体会话（R-250/R-251）

- `PlaybackService.postNotification` 自建通知（不是 Media3 默认）：异步加载封面（http 或本地 `file://`）→ 采样 ≤512 → `setLargeIcon` → 缓存并再刷一次。
- MediaItem metadata：本地封面写 `artworkData`；歌词写 `extras`（`cn.mmusic.lyrics.lrc/.yrc`）。
- 锁屏/车机限制：Android Auto/AVRCP 不渲染滚动歌词；系统锁屏只显示当前行。

## 3.12 游客模式与鉴权（R-258）

- `AuthState`：Loading / LoggedOut（仅 `forceLogin`/debug）/ Offline / Guest / LoggedIn(profile)。
- 启动：API 未配置 → Setup；断网 → Offline；未登录 → **Guest**（不再挡登录页）；登录态失效（profile 明确为空）→ 清 cookie → Guest。
- Guest 与 LoggedIn 共用主界面（`profile = null`）；`MineScreen` 未登录卡 + 登录入口；点登录 `loginRequested=true` 显示 `LoginScreen(onCancel=…)`，返回回 Guest。
- 账号相关入口（我喜欢的音乐/收藏/歌单）在 Guest 下 `loginRequested=true`；`LikedStore`/签到只在 uid>0 时初始化。

## 3.13 界面上的「实际播放地址」（R-259/R-264）

- `PlayerUiState.playingUrl`：`playAt` 解析成功后写；视频 `playVideoQueue/playMvDirect` 写；本地/失败/`stopMv` 清空。
- 音频播放页操作图标行最后 `Icons.Filled.ContentCopy`（`content-desc=复制播放地址`）；MV/视频竖排最后（下载之后）`复制地址`；预览/全屏顶栏也有。
- 复制统一 `ui/components/PlaybackUrl.copyPlayingUrl()`：读 `Playback.state.playingUrl` + `ClipboardManager` + Toast，日志 `copy playing url: …`。
- 图标行：`BoxWithConstraints` 算格子 `((available-gap*(n-1))/n).coerceIn(30.dp,40.dp)` + `SpaceEvenly`；最多 11 个（音乐 6 常驻 + 5 条件项）一排全显；<30dp 才滚动。


---

## 12. 影视模块架构（0.9.245+）

- `data/movie/MovieRepository`：`ajax/data` 列表；`provide/vod` 详情/`vod_play_url`；演员搜索/头像。
- `ui/movie/MovieHomeScreen`：首页/继续观看/历史入口。
- `ui/movie/MoviePlayerScreen`：固定播放器 + LazyColumn；Media3 playlist 按排序构建；`FLAG_KEEP_SCREEN_ON`；历史/片头片尾/弹幕。
- `data/movie/DanmakuRepository`：`danmaku_list` 窗口/`after_id`/`version`；`DanmakuStore` 本地兜底。
- 图片：豆瓣直连 Referer；其他 `/img.php`；失败用 `MovieCover` 小胶片占位。
- 详细：`docs/DESIGN-MOVIE.md`。


## 演员资料/别名（0.9.291）

- App 只请求 `actor_image?name=`；服务器先本地 actor_name/alias，再 Wikidata zh/en 候选、P18、代理 Commons。
- 回写 `mac_actor`：actor_pic/actor_alias/生日/性别/身高/体重/血型/出生地/国籍/学校/Imdb/简介；已有非空不覆盖。


## 影视分类筛选（0.9.294）

- `user/vod_filter`：tid/class/area/year/lang/letter/by/order/page/limit；返回 total/pagecount/filters/list。
- 列表 3 列 `MoviePosterCard`；分类树 `MovieCategories`。
- 年份 1900..2040 固定倒序；地区/语言别名清洗。


## 0.9.398 增量：本地标签回写链路与共享播放动作

- **来源进入播放队列**：`LocalLibrary` 识别 `_xm_`/`_id` → `LocalSong.source` → `LocalMediaScreen.LocalTrack.source` → `Playback.LocalItem.source`；`Playback.enrichLocalFromTags` 按 source 分支。SAF 批量补标签直接按文件名识别。
- **听书元数据**：`ListenApi.trackMeta`（`www` 毫秒 baseInfo，失败退回 `mobile` 秒级）只取标题/主播/专辑/封面，不依赖歌词；旧桌面 UA 会 ret=1001，生产用默认现代 UA。
- **写入器/读取器**：`LocalTagWriter` 支持 mp3/flac/m4a/mp4/m4v，返回 typed `WriteResult`；`LocalTagReader` 对 MP4 读 `©lyr` 并在 DATA 路径缺失时用缓存临时文件；`MediaTagger` 保持 mp3parser/FLAC/mp4parser 三个后端。
- **UI 共享约束**：`SongInfoRow` 动作数 `baseActions`（音乐 6 / 直连 2 / 听书 2）+ 5 个条件项 = 最多 **11** 个；`lyricsOn`/`onToggleLyrics` 是必传参数（R-488 修复漏传导致歌词按钮 no-op）；所有动作都应传实际回调，不能依赖空默认值。
- **数据流/副作用**：标签写入仍只覆盖文件内容；失败 Toast 按 `WriteResult` 分类，只有 `NO_WRITE_ACCESS` 归因所有权；不新增服务器/数据库。

## 共享组件优先与发布门槛（R-496，2026-12-19 用户约束）

- 有可用公共组件时优先复用，不在单个页面/模块另写一套同类实现。
- 同类公共组件不能满足需求时，先向下完善、扩展公共组件（能力/参数/适配器），不要在调用点复制或打补丁。
- 扩展公共组件时保持旧调用方兼容；如需单点偏离，先向用户说明原因/替代方案并获得确认、登记决策。
- 公共组件修改后必须列全所有调用方、入口、状态、平台/数据变体，完成功能/数据/场景全流程回归后才能发布；不能只测本次新入口、空态或单页。
- 相关执行：C-166、`docs/DESIGN-LAYOUT.md` §15、全局手册 §4.5；未完成全调用方回归按未完成处理。

## 0.9.407 全球电台接入

- 新增 `data/radio`：`RadioStation`（kotlinx.serialization）、`RadioBrowserProviders`（7 源，tony priority 0）、`RadioBrowserClient`（并行探测/回退/5 分钟缓存/设置切换）、收藏/历史/搜索历史/睡眠定时 store。
- 新增 `ui/radio/global`：首页/搜索/收藏/历史/详情/设置，全部使用公共页面组件；`AppRoot` 新增 Route 并用公共 MiniPlayer 打开电台详情。
- 播放：`Track.SOURCE_RADIO` + `radioStation`；`Playback.playRadioStation` 复用现有 ExoPlayer/MediaSession/PlaybackService；不查网易歌词/评论/歌曲详情/快照/播放历史；`currentAudioModule` 返回 `radio`；历史独立。
- 网络：Radio Browser 大量 http 流，按 C-185/D-122 放开 cleartext；业务 API 仍 https。
- 详情见 `DESIGN-GLOBAL-RADIO.md`。

## 3.14 崩溃/反馈上报与升级重启（R-574/R-575/R-576/R-577）

- **初始化**：`MmusicApplication.onCreate` 调 `CrashReporting.init`；Sentry auto-init 在 manifest 关闭；DSN 仅由构建属性 `MMUSIC_SENTRY_DSN` 注入，空值直接不初始化。
- **事件清理**：`isSendDefaultPii=false`、关闭自动 session、traces=0；`beforeSend` 清空 request/user/serverName/breadcrumbs；项目 `scrub_ip_addresses=true`。
- **非致命**：`apiRunCatching` 仅对非 `IOException` 异常调用 `captureNonFatal`；`SourceRegistry` 对未知非 IO/源失效异常；`Playback` 与 `MoviePlayerScreen` 只对 `UNKNOWN` 播放失败。普通网络/鉴权/源失效不报。
- **用户反馈**：`CrashReporting.captureFeedback(message, page, contact)` 以 `SentryLevel.WARNING` 发送 message；`source=user_feedback`，`app_version`，`feedback/page/contact` 放 extra；每条反馈独立 issue；界面提示敏感信息。
- **升级启动**：`UpdateChecker` 在下载前记录 `apk_code`；`installApk` 记录 `install_from_code`；`InstallResultReceiver` 若 `STATUS_SUCCESS` 或目标 `versionCode` 已安装（`apk_code` / `install_from_code`）则按成功，不取消自动打开、不弹“已取消”；仅目标未安装的 ABORTED 才按取消。
- **兜底**：`PackageReplacedReceiver` / 安装结果回调统一 `openAfterUpdate`（高优先级通知 + 尝试启动）；`MainActivity` 打开后撤销 90 秒 Alarm。
