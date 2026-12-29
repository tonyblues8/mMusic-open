# Z家（复刻 9443 移动媒体站）设计

> 需求：R-552 / R-553 / R-554 / R-556 / R-557 / R-558 / R-559..R-562 / R-564..R-566 / R-578..R-596 / R-599 / R-600 / R-601；约束：C-101 / C-210..C-220 / C-227..C-245；决策：D-138..D-149 / D-160..D-180。
>
> 状态：**已实现并通过模拟器验证；上一公开 1.00.013 / 481 含 R-578..R-589（用户真机通过；GitHub Release v1.00.013）；当前公开 1.01.006 / 495 含 R-609 目录封面、R-610 首页目录序号、R-611 新 getLoaclitem 适配与 R-590..R-607（隐藏播放源行 + 音频/视频本机收藏 + 视频弹幕 + 续播 + 站点配置 + 缓存说明 + 影视继续观看续播 + Z家视频章节入口 R-599 + 弹幕删除清本地兜底 R-600 + 我的弹幕整集 R-601；用户真机通过）；ZJia 已并入 R-526 §1.8（103 项，101 已有/0 部分/2 非范围）；更细的第一档矩阵见 `TEST_MATRIX-ZJIA.md`**。R-566 4K 诊断后用户决定暂缓优化（避免准备更多不同质量片源）。
>
> 目标：`https://mv.6deng.cn:9443/mobile/media` 的目录树、首页音视频目录、搜索、目录媒体播放。
>
> 硬约束：复用公共组件与唯一播放核心，不新建播放器/平行界面组件；媒体数据只用用户给定的 `/mobile/api` 4 个接口，不抓页面 HTML/ajaxgetmore；R-559 评论另加 3 个 9443 接口，服务端由用户部署维护；AI 不代改服务器，只给操作说明（C-209）。

## 1. 需求与范围（功能设计）

- 底部 **Z家** tab 从空占位变为 9443 媒体站入口。
- **首页**：
  - 固定头部：标题「Z家」、播放历史入口、目录树入口、搜索入口；
  - 全部目录区（R-610）：`getLoaclitem.albumlist` 分页大图，公共 `VideoCard` 两列网格；**每张目录卡标题前加 1-based 序号（`1. 目录名`，`itemsIndexed` 的 `index+1`，随分页连续；搜索页不加）**；用户改 `getLoaclitem` 后全部目录（音频+视频）都走 `albumlist`，首页即呈现全部；点击目录卡片进入目录：有 `kind+url` 命中的历史 → 选 `updatedAt` 最新那条并滚到它、从 `resumeMs` 续播（R-593）；无历史 → 自动播第一条非 `UNKNOWN` 扩展名条目；无可用条目 → 不自动播放；
  - 每张目录封面叠音频/视频图标 tag（音频 MusicNote、视频 Movie；混合目录两个都显示）与目录内音视频文件数量 tag；图片/字幕/文本等其他文件不计入。类型/数量来自 `getalbumlist` 实际媒体统计，不直接用目录 count；按可见卡片懒加载并按目录缓存；
  - 不再显示独立「音频」横滑行；`roundlist` 解析保留兼容但不渲染（R-610 起服务端 `getLoaclitem` 全部目录只返回 `albumlist`，`roundlist` 可空）；
  - **R-639 滚动归属**：首页「继续播放 · 音频/视频」卡与「全部目录」`SectionTitle` 是 `LazyVerticalGrid` 的 full-span item（在目录卡之前），随网格一起滚动；顶部「Z家」操作栏保持固定。目录卡外包 16dp 水平 padding。
  - 「继续播放 · 音频/视频」卡（R-638）：取最后播放的一条历史（`updatedAt` 最大），类型不再限视频；`resumeMs=0`（位置≤1s / 视频时长未知 / 距尾≤5s / 音频距尾≤3s）不显示，最新一条不可续播时不用更早条目顶替；音频文案「继续播放 · 音频」「上次听到 mm:ss」，视频「继续播放 · 视频」「上次看到 mm:ss / mm:ss」；进度条仅 `durationMs>0`；标题空→「未命名音频/视频」；点击按同目录队列续播；
  - 空/错误/下拉刷新/触底加载：空态「暂时没有目录」；**R-611 新接口（2026-12-25）空页返回 `status=0,msg=失败,albumlist=""` → 视为正常结束 `hasMore=false`**；其它 status≠1（含 VIP 门禁 msg）→「Z家首页加载失败」（message 优先）；网络异常→「Z家暂时无法访问，请检查网络后重试」；HTTP 非 2xx→「Z家服务暂时不可用（HTTP n）」；刷新走 `PagedListState.refresh`；触底空页 `hasMore=false`；错误保留已有 items 并可重试。
- **搜索**：复用 `AppTopBar` + `OutlinedTextField`；提交后调用 `searchalbum`；点击结果目录进目录页并自动播放。
- **目录树**：`getAllLoaclitem` 扁平 `fdir` 建 0-N 级树；父目录可折叠；叶子/列出的目录可生成该目录播放列表；右下角浮动「收起全部」按钮清空展开集合并滚回根目录。
- **目录媒体页**：`getalbumlist` 拉全目录；复用 `SongRow` 列表；点击同类型条目时，把该目录同类型文件组成播放队列；进入即自动播放首条。
- **播放**：
  - 音频：`Track(source=direct, directUrl)` → 唯一 `Playback.playQueue` → 公共 `PlayerScreen`；Z家音频播放页复用共享「片头/片尾」设置（R-556）；
  - 播放历史/续播（R-557/R-580）：直链音频/视频记录位置与时长；首页提供「播放历史」入口和「继续播放 · 音频/视频」卡；继续播放必须恢复同目录同类型完整队列（从历史集/进度继续，结束自动下一集）；新历史保存完整目录，旧历史按 folder+url 反查；
  - 视频（R-581）：`ZJiaMovieSeed` 交给影视 `MoviePlayerScreen` 的直链模式（playerRoute + 悬浮窗）；底部选集一行一条；评论走 `ZJiaComments`；历史写 `ZJiaHistory`；Maccms 专属演员/相关/收藏/弹幕隐藏/不请求；
  - Z家直链视频章节入口（R-599，1.00.020）：`MoviePlayerScreen` 仅 `zjia != null` 时按当前集 URL 调共享 `ChapterRepository.load`，有章节时标题栏 + 全屏浮层显示「章节」图标 → 共享 `ChapterSheet` → `exo.seekTo(startMs)`；换集/换源清空重载；普通 Maccms 影视不加载；不新建章节列表组件；
  - 视频播放页不显示「播放源」行（R-590）：Z家直链只有一个内部合成源「Z家」，对用户无意义且易困惑；隐藏该行，普通 Maccms 影视仍保留多源选择；
  - 收藏（R-591，用户确认本机/条目级）：Z家首页顶部「收藏」入口 → `ZJiaFavoritesScreen`（我的收藏，共 N 条）；音频 `PlayerScreen` 与视频 `MoviePlayerScreen` 播放页均显示心形收藏/取消收藏；`ZJiaFavoriteStore` 存本机 `mmusic_zjia_favorites`（kind+url 去重，≤200，addedAt 倒序），字段 kind/url/title/coverUrl/folder/directory/mimeType；点击收藏列表 → `toHistoryEntry()`（position=0）复用 `openZJiaHistoryEntry` 同目录队列；不写网易/影视收藏，无服务器改动；
  - 弹幕（R-592，复用影视弹幕功能）：Z家直链视频播放页显示「弹」→ 复用 `DanmakuOverlay` 与影视弹幕面板（开关/发送/我的弹幕/删除）；窗口 `[pos−30s, pos+60s]`、`|pos−center|>20s` 重拉窗口、`after_id` 增量每 10s、位置采样 160ms、version 失效回退 `DanmakuStore` 离线（`MoviePlayerScreen.kt:421-422,1653,1660`）；媒体键用 `media_key=md5(完整 directUrl)`（同 Z家评论）；9443 新增 `zjia_danmaku_list/send/delete` 与 `zjia_danmaku`/`zjia_danmaku_manifest` 表（用户本人部署，见 docs/ZJIA-DANMAKU-BACKEND.md）；服务端上线前不发布入口；
  - 续播（R-593）：`ZJiaDirectoryResume` 按 updatedAt 选目录内最近播放条目（kind+url 匹配；无历史才第一条可播）；`ZJiaAlbumScreen` autoPlay 选它并滚到该条目，文件点击用同策略 `resumeMs`（视频尾 5s/音频尾 3s/未知视频时长从头）；复用 `ResumeRepository.zJiaHistory`；
  - 站点配置（R-594）：`site.zjia.baseUrl`（默认 9443）+ `site.zjia.danmakuBaseUrl`（留空跟随 Z家站点）；R-626/R-627 起仅高级配置（展开区表单或 config.json）（设置→高级配置）编辑；`ZJiaUrls.BASE/DANMAKU_BASE` 动态跟随；评论/弹幕/媒体/封面全部用新站点；
  - 不新建 ExoPlayer/MediaSession/PlayerView/MediaController/播放页。
- **已扩展功能**：R-557 历史/续播、R-558 章节、R-559..R-562 音视频评论/脱敏/角标/MD5；评论服务端见 `docs/ZJIA-COMMENTS-BACKEND.md`，公共设计见 `docs/DESIGN-COMMENTS.md`。
- **非目标**：Z家专属下载（收藏已由 R-591 加入）；9443 媒体接口由 R-570 服务端 VIP 门禁保护；不新建独立账号/门禁页面。R-526 第二档完整测试待 Z家稳定后执行。

## 2. 9443 API 核对（2026-12-21 实测）

基址：`https://mv.6deng.cn:9443`。所有请求为只读 GET。

| 接口 | 用途 | 实测结论 |
|---|---|---|
| `/mobile/api/getAllLoaclitem` | 目录树 | `status/msg/localdirlist`；1619 条扁平 `fdir`，唯一；219 个中间路径，其中 15 个既是列出目录又是父目录，必须同时支持展开和播放。 |
| `/mobile/api/getLoaclitem?p=` | 首页全部目录（**R-611 2026-12-25 用户改**） | **全部目录只返回 `albumlist`**（音频+视频目录都在里面），`roundlist` 固定 `''`；`limit($p*50,50)` → **p 从 0 开始仍有效**（p=0 第一页、p=1 第二页…），`pagec=p×50` 是偏移不是总页数。**翻到末尾 `status=0,msg="失败",albumlist=""` → App 视为正常结束**（`endOfList`）；其它 `status=0`（如 VIP「只有VIP用户才能浏览」）仍抛错显示 msg。`albumlist` 仍兼容 list/`""`/`0`。字段 `fdir,count,furl,fname`（新查询无 pid；ZJiaAlbum.pid 默认 0，未用）。 |
| `/mobile/api/searchalbum?kwd=` | 搜索 | 空格与 `&` 都必须作为**同一个 kwd** 传输：OkHttp 编码为 `%20` / `%26`，不能把 `&` 拆成 query 参数。实测空格查询 `三国 高晓松` 的目录集合 = `三国` 与 `高晓松` 两组结果并集（35 条）；`三国&高晓松` 返回更严格的条件结果 1 条、是目录交集的子集（不是简单目录交集）。空关键词返回 `status=0`。 |
| `/mobile/api/getalbumlist?p=&a=` | 目录内媒体 | **p 从 1 开始**（p=0 实测 HTTP 500）。p=1 返回目录全部媒体（样本 4/13/100/204/245 条），p=2 返回 `status=0/songlist=""`；`albumAll` 仍按 p=1..N 循环到空/非成功页，以兼容未来真正的分页。 |

### 2.1 实测数据修正/约束

- `albumlist` 当前 229 条中混有 17 个音频目录（`.mp3/.m4a`）；R-578 起首页只保留「全部目录」网格，在卡片上以音频/视频图标与数量区分，不再渲染 `roundlist` 音频横滑行。
- 目录封面（**R-609 更正 2026-12-24**）：主地址 = `furl` 的父目录 + `/cover.jpg`（例 furl=`/wwwvideos3/时装秀/ISIS/x/0001-a.mp4` → `https://mv.6deng.cn:9443/wwwvideos3/时装秀/ISIS/x/cover.jpg`）；失败回退 `furl+".jpg"`（→ `…/0001-a.mp4.jpg`）。**不能拿 `fdir` 直接拼**：fdir 是 `时装秀/ISIS/x`（缺 `/wwwvideos3` 根）会 404——R-597 审计时把这种 404 误当成「cover.jpg 全不存在」，实际是 URL 少了根路径。2026-12-24 实测用户给的这个目录：父目录 cover.jpg → 206 image/jpeg；fdir 拼的旧路径 → 404；furl.jpg → 206。`AppCover` 懒加载失败后自动再试一次，不额外发 50 个 HEAD。
- 路径统一拼 `https://mv.6deng.cn:9443`；相对路径按段 URL 编码（保留 `/`），中文和空格可由 Coil/Media3 请求。
- 目录 `count` 与 p=1 返回数可能不一致（如 119 标注，p=1 返回 100，p=2 为空）；UI 显示「共 100 个文件（目录标注 119）」暴露数据边界，不伪造剩余文件。
- 只用 `/mobile/api/*`，不请求 `/mobile/media/*`、`ajaxgetmore` 或站内 HTML/JS。

## 3. 技术架构

### 3.1 数据层

- `data/zjia/ZJiaModels.kt`：`ZJiaAlbum`、`ZJiaMedia`、`ZJiaHomePage`、`ZJiaAlbumPage`、`ZJiaSearchResult`、`ZJiaMediaType`、`ZJiaDirectorySummary`、`ZJiaUrls`、`ZJiaMediaRules`；到 `Track`/`MvItem` 的映射；`List<ZJiaMedia>.directorySummary()` 只统计音频/视频并排除其他文件。
- `data/zjia/ZJiaContinue.kt`：继续播放读取同目录媒体，恢复视频/音频完整队列；旧历史按 folder+url 反查目录；失败回退单条。
- `data/zjia/ZJiaMovieSeed.kt`：`directory/title/items`，作为影视播放器直链模式的目录队列输入。
- `data/zjia/ZJiaApi.kt`：固定 9443 基址，复用 `Http.client`（超时/IPv4 优先/重试）；只用 4 个接口；解析 `albumlist/roundlist/songlist` 的 list/`""`/`0` 多种形态；`albumAll` 按 p 循环并去重/防重复页死循环；`directorySummary(path)` 复用 `albumAll` 统计音频/视频，失败返回 null。
- `data/zjia/ZJiaTree.kt`：扁平路径建树、展开后的可见行先序展开，纯逻辑。
- `data/zjia/ZJiaCommentApi.kt`：R-559 评论接口适配、MaccmsCookieJar、MD5 key、脱敏映射；`ZJiaCommentCountStore`。
- `player/MediaDurationStore.kt`：R-565 直链音频时长懒解析/缓存；队列/编辑队列通过公共 `rememberTrackDurationText` 显示。

### 3.2 唯一播放核心扩展（不新建播放器）

- `Track` 增 `directUrl`、`mimeType`、`SOURCE_DIRECT`；`MvItem` 增 `directUrl`。
- `Playback.resolveUrl`：`source=direct` 直接返回 `directUrl`；`playVideoAt` 直接使用 `MvItem.directUrl`（不查网易 MV）。
- `Playback`：
  - direct 音频不写网易播放历史/续播点/冷启动快照（只保留现有队列与模块内会话）；
  - `currentAudioModule` 增加 `zjia`；AppRoot 切 tab 时按 `MODULE_ZJIA` 保存/恢复；
  - 直链失败给「文件暂时无法播放」等中文错误，不显示 URL/错误码。
- `PlayerCapabilities` 增加 `DIRECT_AUDIO`：有播放/倍速/队列，没有歌词、音质、续播等网易能力；Z家评论由独立 `ZJiaCommentBackend` 接入（R-559），不走网易评论。
- `PlayerScreen`：`DIRECT_AUDIO` 隐藏网易专属收藏/歌词/百科/音质/伴奏/MV/下载；保留播放、上一首/下一首、队列、倍速、复制地址；R-559 增加 Z家评论入口，R-558 增加章节入口；队列弹层直链模式隐藏下载/历史/编辑。
- R-556：`SkipModule` 增加 `ZJIA("zjia","Z家音频")`，与听书的 `AUDIOBOOK` 秒数分开；`DIRECT_AUDIO` 的 `skip=true`；`PlayerScreen` 按当前音轨来源选择 `SkipModule`，复用 `SkipIntroButton/SkipOutroButton/SkipSettings/SkipPolicy`。片头到秒数自动 seek；片尾按连续播放进下一首，直链队列最后一首不回绕；音乐/MV 仍按 C-101 不显示。
- R-557：`data/zjia/ZJiaHistory.kt`（`ZJiaHistoryEntry`/`ZJiaHistoryStore`）经 `ResumeRepository.zJiaHistory/saveZJiaHistory/zJiaHistoryRevision` 统一读写；`Playback` 在起播、约每 5 秒、暂停、切换音频/视频、退出视频时保存直链进度；`Route.MvDetail`/`MvPagerScreen`/`MvScreen` 增加 `startPositionMs`，由 `Playback.playVideoQueue` 在 prepare 后定位；`ZJiaHomeScreen` 显示历史入口和未看完视频的继续卡，`ZJiaHistoryScreen` 复用 `SongRow` 展示音频/视频历史。音乐/听书历史不受影响，不新建播放器。
- `MiniPlayer`：直链隐藏收藏/下载，只保留播放/暂停/下一首。
- `MvScreen`：直链视频隐藏网易收藏/分享/下载；R-558 增加章节，R-559 增加 Z家评论（复用页内 `CommentPanel`，播放不中断），仍走现有竖向视频页与共享视频层。
- `PlayQueueSheet` 增加 `isDirect/showDownload` 可选参数（默认保持旧行为）。

### 3.3 路由、模块和公共组件

- 新增 `Route.ZJiaAlbum/ZJiaSearch/ZJiaTree/ZJiaHistory/ZJiaComments`；`Route.Discover` 即 Z家首页；`AppModule` 增加 `ZJIA`；`Route.module` 穷尽归类。
- `AppRoot`：底部 Z家 tab 可切换；路由接入 4 个 Z家页面；音频回调调用 `Playback.playQueue`，视频的 `MvDetail` 走现有视频页。
- `AppScaffold`：Z家模块只显示 Z家直链音频的共享 MiniPlayer；音乐模块仍只显示网易音乐条；影视/其它模块不串条（C-116/C-210）。
- 复用组件：`AppScaffold`、`AppTopBar`、`SectionTitle`、`CoverCard`、`VideoCard`、`PagedGridContainer`、`PagedListState`、`RefreshContainer`、`SongRow`、`AppCover`、`PlayerScreen`、`PlayQueueSheet`、`MiniPlayer`、`MvPagerScreen`、`MvScreen`、`Playback`。
- 公共组件仅做向后兼容扩展：
  - `AppCover` 增 `fallbackUrl`（失败自动重试第二地址）；
  - `CoverCard`/`VideoCard` 增可选 `fallbackCoverUrl`；
  - `PlayQueueSheet`/`MiniPlayer`/`MvScreen`/`PlayerScreen` 增加直链来源分支。
- 静态守卫：`check_ui_contracts.py` 增加 Z家复用与禁止自建播放器检查；`check_consistency_contracts.py` 增加 Z家唯一播放核心检查。Z家页面禁止 `ExoPlayer/MediaSession/PlayerView/MediaController`。

### 3.4 唯一组件/禁止路径

- 唯一音频核心：`Playback` + `PlaybackService` + `PlayerScreen`；唯一视频页：`MvPagerScreen/MvScreen` + 共享 `VideoSurfaceLayer`。
- 禁止：Z家页面 new `ExoPlayer.Builder`/`MediaSession.Builder`/`PlayerView`/`MediaController`；禁止另写一套列表/卡片/播放器组件；禁止直接调用 `/mobile/media` 页面接口。

### 3.5 访问门禁与队列时长（R-564/R-565）

- `ZJiaAccessPolicy`：仅 `isLoggedIn && groupId > 2` 可浏览；未登录按 0 组。
- `AppRoot` 收集 `MaccmsAuth.state`，在 `Route.module == AppModule.ZJIA` 的**全部路由**渲染前拦截；未登录/组 <=2 只显示 `ZJiaVipGateScreen`（公共 `EmptyBox`，文案「只有VIP用户才能浏览」）；登录态加载中先 `LoadingBox`。冷启动统一刷新 `MaccmsAuth`，组变化/退出会重算。
- `ZJiaHomeScreen` 的媒体首屏/目录/搜索/历史/评论都不在未授权时组合，避免先请求再拦。
- 9443 媒体接口仍是公开只读；App 门禁不替代服务端鉴权。
- 队列时长：9443 `getalbumlist` 无 duration；`Track.dt=0` 时队列/编辑队列使用 `MediaDurationStore`（MediaMetadataRetriever、最多 3 并发、缓存）懒解析，未知显示 `…`；当前播放核心已知时长回填缓存；历史转 Track 带 durationMs；不新建播放器。

## 4. 数据设计

### 4.1 模型

- `ZJiaAlbum`：`fdir/count/furl/fname/pid`；`path = fdir.trim('/')`，`title = 最后一段`。
- `ZJiaMedia`：`pid/furl/fdir/fname/img`；`networkUrl` 统一 9443；`displayName` 去掉扩展名；`mediaType` 按扩展名。
- `ZJiaDirectorySummary`：`audioCount/videoCount`，`mediaCount` 为两者之和；`hasAudio/hasVideo` 用于类型图标。
- `ZJiaTreeNode(path,name,children,listed)`；`listed` 表示该路径本身在 `localdirlist` 中，可独立播放。
- 映射：
  - `ZJiaMedia → Track`：`source=direct`，`directUrl=networkUrl`，`mimeType` 由扩展名映射，`id=stableId(url)`（FNV-1a 负数），`ar=目录最后一段`，`al.picUrl=img 优先 / furl+".jpg"`。
  - `ZJiaMedia → MvItem`：同样负 id、`directUrl`、`directDirectory`、`isVideo=true`、`artistName=目录名`；`Track` 同样带 `directDirectory`。
- `ZJiaMovieSeed`：`directory/title/items`，用于影视播放器直链模式；`ZJiaContinue` 生成的队列直接交给它。
  - 稳定 id 只用于队列/MediaItem 对齐，绝不传给网易/喜马拉雅接口。
- R-557/R-580 历史记录（`ZJiaHistoryEntry`）：`kind(AUDIO/VIDEO)`、`url`、`title`、`coverUrl`、`folder`、`directory`、`mimeType`、`positionMs`、`durationMs`、`updatedAt`；按 `kind+url` 去重、最新在前、最多 200 条；`resumeMs`：**音频** `position≤1s` 或 `position≥duration−3s` 归零；**视频** 走共享 `VideoResumePolicy.resumeMs`（≤1s→0、duration≤0→0、距尾≤5s→0）；显式续播入口另用 `explicitResumeMs`（duration 未知仍信任入口位置）。存储键 `mmusic_zjia_history/entries_v1`，与网易音乐历史、听书历史独立。

### 4.2 分页与缓存

- 首页：`PagedListState<ZJiaAlbum>(pageSize=50)`，`offset/limit = p`，从 0 开始；空页 `hasMore=false`；`roundlist` 仅解析兼容，不再作为音频行。
- 首页目录类型/数量：每张可见卡片触发一次 `ZJiaApi.directorySummary(path)`，按 `fdir` 在页面内缓存；R-582 限制 2 并发；R-586 首页可见（含悬浮窗）恢复摘要、仅全屏播放器遮挡时暂停；失败不展示数字，重进重试；不持久化、不新增服务器接口。
- 目录：`ZJiaApi.albumAll` 从 p=1 循环到空/非成功页，按 `furl` 去重，最多 200 页；同一页无新增时终止。
- 搜索：`searchalbum` 当前一次返回全部结果，`countc` 即总数；搜索页不伪造分页。
- 持久化：Z家历史（含 `directory`）写 `mmusic_zjia_history`；不写网易音乐历史/影视历史/播放队列快照。Z家音频/视频会话仍在唯一播放核心，切 tab 时随模块会话保存/恢复。

## 5. 错误与兼容

- 网络/HTTP 错误：抛 `ZJiaApiException`，文案为「Z家暂时无法访问，请检查网络后重试」/「Z家服务暂时不可用（HTTP n）」；空态/错误态走公共 `LoadingBox/EmptyBox/ErrorBox` 并带重试。
- API 空值/异常形态：`albumlist/roundlist/songlist` 兼容 list、`""`、`0`；`status != 1` 一般是业务失败（按 message）；**唯 R-611 空页（albumlist 空 + msg=失败）视为正常结束**。
- 未知扩展名：目录列表显示「不支持」，点击提示，不进入播放；音频/视频映射只接受已知扩展。
- 兼容：`Track`/`MvItem` 新字段有默认值，旧快照/历史 JSON 反序列化不受影响；旧调用方不传新参数保持原行为；音乐/听书/电台/影视/本地播放继续走原分支；仅新增 `AppModule.ZJIA`。
- 失败路径：无网络/接口失败、空目录、空搜索、封面缺失、不支持格式、直链播放失败均有 UI 反馈；详见测试报告。
- 服务端：媒体 4 个只读接口未改；R-559 评论由用户在 9443 增加表/接口（用户已部署并修 `select()->toArray()`）；后续如再改只提供文件/命令/备份/回滚/影响，由用户亲自执行（C-209）。

## 6. 测试与证据

- JVM：`ZJiaTest` 17 条 + `ZJiaHistoryTest` 8 条 + `ChapterRepositoryTest` 5 条 + `ZJiaCommentApiTest` 5 条 + `ZJiaAccessPolicyTest` 4 条 + `MoviePlayerVisibilityTest` 5 条 + `PlayerCapabilitiesTest` 直链/跳过能力 + `RouteModuleTest` Z家模块 + `SkipPolicyTest`；当前 1.00.019 全量 **360 条 / 0 failed / 6 skipped / 75 类**（公开 1.00.013 为 343/70 类）。
- 静态：UI 契约 **331/331**（含 R-590..R-595 + R-609/R-610 守卫），一致性/复用 **102/102**；Z家页面禁止自建播放器、Z家音频复用跳过组件、播放历史走 `ResumeRepository`、章节检测走公共 `ChapterRepository`、评论/门禁/队列时长守卫通过。
- 真实接口：`python3 scripts/verify_zjia_api.py`，**17 passed / 0 failed**（首页 p 起始与终止、1619 条目录树、搜索空格/`&` 语义、搜索编码、目录 p=1/p=2、直链 Range、首封面）。
- 模拟器（Android 17，1.00.013 release）：首页单网格/类型数量 tag、目录树收起全部；继续播放旧历史 `queue=4`、播放后 `dir=歌曲`；视频进入影视播放器（播放源/选集一行一条/评论/悬浮窗）；目录卡进入影视播放器；返回首页继续卡更新；竖屏放大/首帧加载圈、返回首页 tag、短视频 starts at 0、Z家小窗切 tab 隐藏与恢复均验证。截图在 `projects/mMusic/test-report/zjia-r578-2026-12-22/`、`...r580-r581.../`、`zjia-r585-r586-2026-12-23/`。
- 已通过用户真机确认（1.00.013；GitHub Release v1.00.013）。
- 未在本次范围：下拉刷新内容变化、锁屏/后台/车机/全屏长稳；第三档/完整发布；R-526 TEST_MATRIX 第二档全量测试（第一档见 `TEST_MATRIX-ZJIA.md`）。评论服务端由用户部署维护。

## 7. 开放项（用户确认后再做）

- 当前公开 1.01.006 已发布 GitHub（R-578..R-589；用户真机通过；同一份 APK/证书）；无待真机项。
- 目录 count 与 p=1 条数不一致（服务端限制）；首页数量 tag 反映 `getalbumlist` 实际返回的音频/视频数，可能小于目录 count；如需补齐要么服务端改，要么另做补全策略。
- R-526 第二档/完整矩阵待 Z家稳定后再并入；ZJia 第一档矩阵见 `TEST_MATRIX-ZJIA.md`。
- R-566 4K 卡顿：`2025年山西照片.mp4` 111.5Mbps/6.72GB vs 实测 ~14Mbps；同目录 720p 1.1Mbps。用户 2026-12-22 决定**暂缓优化**（避免维护更多质量片源），当前不改自动降级/清晰度/缓冲硬解。
