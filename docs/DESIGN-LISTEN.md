# 听书模块设计（0.9.391–0.9.398 分步实现）
> 本模块设计状态（当前发布状态见 `docs/DOC-INDEX.md`）：0.9.410 分类收费/免费/VIP 已落地；0.10.000 完整发布（0.9.416 实现；影视 HLS 广告过滤不影响听书主链路）。

> 状态：**0.9.398 已发布，0.9.399–0.9.406 未改听书主链路；0.9.407 听书首页顶部新增电台入口（R-515）；0.9.408 听书首页增加下拉刷新和每栏「更多」（R-516）；0.9.409 分类页数据源修复（R-517）**（R-482..R-488：本地 m4a/mp4 补标签、来源分流与写入结果分类、我的页听书/影视收藏入口、音乐首页头部、图标一致性、音乐播放页歌词按钮修复；详见 `DESIGN-LOCAL-TAGS.md`、`DESIGN-ICONS.md`）；**0.9.391 第一步已发布**（接口层 + 分类/搜索/专辑/章节）；**0.9.392 已发布**（排行榜自动抓取、频道组/子频道/频道专辑）；**0.9.393 第二步已发布**（单一音频核心内听书队列、baseInfo+AES、播放页/迷你条；R-463）；**0.9.394 已发布**（本地收藏、历史、续播；R-464）；**0.9.395 已发布**（系统级 UI 统一 + 片头片尾/评论/下载/主播专辑/相关专辑；R-465/R-466/R-467）；**0.9.396 已发布**（听书起始页、顶部图标、APK 评论登录、片头片尾图标、过滤标签滚动隐藏；R-468/R-469/R-470/R-471）；**0.9.397 已发布**（评论分页/删除、听书 mini 收藏/下载、专辑/队列下载全部、本地续播、模块会话；R-472/R-473/R-476/R-477/R-479/R-480/R-481）。
> 用户 2026-12-18 要求：参考旧 web2app（zspcms）的 PHP + JS，界面沿用 mMusic 当前 Compose 设计；**不依赖服务器后端 PHP 接口**。0.9.392 起全部数据原生直连喜马拉雅，排行榜菜单改为自动抓取官方 top 页使用的接口；不再使用 zspcms `/mobile/api`、`/mobile/audio`。
> 关键教训：旧前端很多数据由 JS 动态生成，排行榜、频道、签名都要按 JS 的真实调用链验证；只看 PHP 接口文件会取错数据。

## 1. 数据来源

| 能力 | 当前使用的接口 | 旧实现参考 |
|---|---|---|
| 分类树 | `GET https://www.ximalaya.com/revision/category/allCategoryInfo` | `getCategoriesList`（旧用 api.ximalaya.com + 签名） |
| 分类专辑 | `GET https://m.ximalaya.com/revision/category/v2/albums?pageNum=&pageSize=&sort=&categoryId=` | `getAlbumsList` |
| 搜索专辑 | `GET https://www.ximalaya.com/revision/search?core=album&kw=&page=&rows=` | `searchAlbums`（旧用 search/main + dws sign） |
| 专辑详情 | `GET https://www.ximalaya.com/revision/album/v1/simple?albumId=` | `ajaxgetsongjj` / `ajaxgetmoresongnew` |
| 章节列表 | `GET https://www.ximalaya.com/revision/album/getTracksList?albumId=&pageNum=&pageSize=&sort=` | `ajaxgetmoresongnew` |
| 排行菜单（自动） | `GET https://www.ximalaya.com/revision/rank/v4/rankTabs?sceneId=1` | 旧 `GetxmlyPaihangbang` 读 `xm_ph`（183 条、手动维护，已过时）；官方 top 页自己也调 rankTabs |
| 排行二级专辑 | `GET https://m.ximalaya.com/revision/rank/v4/element?rankingId=<rankingId>`，请求头带 `xm-sign`；Cookie 可选 | `ajaxgetmorePfnamenew`；JS `getListPFname()` 传 `signstr`，`getSign()` 由 `dws2.0.0.js` 生成 |
| 频道组 | `GET https://www.ximalaya.com/revision/metadata/v2/group/all` | JS `getChannel()` 直接请求；旧 PHP 只是代取 |
| 频道子频道 | `GET https://www.ximalaya.com/revision/metadata/v2/group/channels?groupId=` | JS `getListCBofangren()` → 旧 PHP `ajaxgetmoreCbofangrennew` |
| 频道专辑 | `GET https://www.ximalaya.com/revision/metadata/v2/channel/albums?pageNum=&pageSize=&sort=&metadataValueId=&metadata=%7B%7D` | JS `getListCFname()` → 旧 PHP `ajaxgetmoreCfnamenew` |
| 主播全部专辑（0.9.395） | `GET https://www.ximalaya.com/revision/user/pub?page=&pageSize=&keyWord=&uid=`；`data.albumList` | `Audio.php::getAnchorAlbumsList/fetchAnchorAlbums`；JS `getAnchorAlbumsList` |
| 相关专辑（0.9.395） | `GET /revision/seo/hotWordAlbums?id=&queryType=1`（xgalbums）+ 核心词搜索 `/revision/search`，JS `getRelatedAlbums` 规则（搜索优先、标题匹配、hotWordAlbums 兜底）；当前 `relative_album` 返回空 | PHP `ajaxgetmoresongnew` 的 xgalbums、`getRelativeAlbums` |
| 评论读（0.9.395） | `GET https://api.ximalaya.com/comments/track_comments` + `common.php` 的 `XmlycreateSig/createUrl` 签名；`comments/track_comments`、`total_count`；参考 `getTrackComments`；回复列表先展示列表内嵌 replies | `common.php::XmlycreateSig/createUrl/normalizeComment`、`Audio.php::getTrackComments` |
| 评论写（0.9.395） | `POST https://www.ximalaya.com/revision/comment/v1/create`（表单 `trackId/content/parentId`，Ximalaya web Cookie，Referer/Origin） | `comment_page.html` + `public/bin/server.js` 的 `/api/comment/create`（旧 Node 仅转发到该 web 路径） |
| 播放地址（0.9.393） | `GET https://mobile.ximalaya.com/mobile-playpage/track/v3/baseInfo/{秒}?device=web&trackId=` + Cookie；`playUrlList[].url` AES-ECB（key `aaad3e4fd540b0f79dca95606e72bf93`，URL-safe Base64，PKCS7） | `GetxmlySongurl` + `download.py` |
| 起始页轮播（0.9.396） | `GET https://m.ximalaya.com/web-config/api/jc/queryAllData?app=web&group=www-revision&key=mbanner`；`data[].data[]` | m.ximalaya.com 首页 chunk 的 `mbanner`；详见 `docs/DESIGN-LISTEN-HOME.md` |
| 起始页推荐卡片（0.9.396） | `GET https://m.ximalaya.com/revision/explore/v2/getRecommend?useCache=true`；`data.cards[].albumList[]` | 首页 `getRecommend` 推荐卡片 |
| 起始页分类榜（0.9.396） | `GET https://m.ximalaya.com/m-revision/page/index/queryIndexTabContent?moduleKey=tuijian`；`moduleContent.moduleRankDatas[]`（albumInfo/statCountInfo/anchorInfo 嵌套） | 首页 `queryIndexTabContent`；无需 xm-sign |
| 新人必听（0.9.396） | `GET https://m.ximalaya.com/revision/category/v2/albums?pageNum=1&pageSize=6&sort=1`（不传 categoryId） | 首页 `getHomeLists`；复用分类专辑解析 |
| 下载（0.9.395） | 复用 `ListenApi.trackPlayUrl`（baseInfo+AES）→ 共享 `DownloadService`；听书文件 `_xm_<trackId>.<ext>`，`DownloadItem.source=ximalaya` | `GetxmlySongurl` + `download.py` |
| 本地补标签（R-482..R-484，0.9.398） | 听书本地文件按文件名 `_xm_<trackId>` 识别为 ximalaya；缺 tag/封面时取 `https://www.ximalaya.com/mobile-playpage/track/v3/baseInfo/{毫秒}?device=web&trackId=&trackQualityLevel=1`（失败退回 mobile 秒级），写标题/主播/专辑/封面，**不要求歌词、不查网易**；音乐仍走网易；详见 `docs/DESIGN-LOCAL-TAGS.md` | 旧 `GetxmlySongurl` 元数据来源；本地回写为新补 |

## 2. 排行榜菜单自动抓取（0.9.392）

- 旧方案用 `https://mv.6deng.cn:8443/mobile/api/GetxmlyPaihangbang`：它读 `xm_ph` 的 183 条手动数据，与现在官方 top 页不一致（当前 top 页是 19 组 / 129 项）。
- 抓取方式：打开 `https://www.ximalaya.com/top/` 的 HTML 只有约 8KB，主体是 React 动态渲染；真正菜单数据来自页面 XHR：
  `GET https://www.ximalaya.com/revision/rank/v4/rankTabs?sceneId=1`。响应 `data.tabLists` 有 19 个分组（全站/小说/相声评书/儿童/…），每组 `tabWraps` 是榜单项（热播/完结/新品/… + rankingId）。目前共 129 个榜单。
- App 不解析 HTML，直接调用页面自身这个公开接口（不用 sign、不需登录），再按分组/榜单项两级展示；数据随官方 top 页自动更新，不再写死 183 条，也不再依赖 zspcms PHP。
- 已实测：`sceneId=1` 无 Cookie 返回 19 组、129 项；`rank/v4/element?rankingId=100168` 返回「小说热播榜总榜」100 张专辑，`100078` 返回「都市小说榜」等。

## 3. 签名与排行二级

- `rank/v4/element` 不签名时返回 `{"ret":400,"msg":"params can not be null, please check the request param!"}`；`xm-sign` 必须由官方 `dws2.0.0.js` 生成，格式 `<browserID>&&<sessionID>`。
- App 用 1dp 隐藏 WebView 加载随包 `assets/ximalaya/sign.html` + `dws2.0.0.js`，由 JS 生成签名回传；`XimalayaSignCache` 只内存缓存 10 分钟，不落盘、不写日志。旧 PHP `ajaxgetmorePfnamenew` 也只是转发客户端传来的 sign，调用它仍需客户端签名，所以直接打 Ximalaya。
- 签名失效/超时/`params` 错误时自动重签（最多 2 次）；页面显示明确错误与重试入口。

## 4. 频道

- 一级 `group/all`（26 组），二级 `group/channels?groupId=` ↔ 子频道，三级 `channel/albums?metadataValueId=` ↔ 专辑。
- 旧 PHP `ajaxgetmoreCbofangrennew` / `ajaxgetmoreCfnamenew` 只是代取，JS 直接调 Ximalaya；App 同样原生直连。
- 频道封面等 HTTP 图片统一升级 HTTPS，避免 App 网络明文策略拦截。

## 5. 页面与流程

- 听书首页（0.9.396 起，当前）：m.ximalaya.com feed 重建 → mbanner / getRecommend / 新人必听 / 分类榜（queryIndexTabContent）/ 继续听；顶部 **6 个图标**：电台、分类、频道、搜索听书、排行榜、收藏；分类进 `ListenCategoryScreen`（分类 tab + 排序 + 专辑网格），频道进 `ListenChannelsScreen`（一级频道组 → 频道卡片 → 频道专辑页）。**旧的「分类 / 频道」模式切换已不在首页**。
- 排行榜页：两级菜单（19 个分组 + 组内榜单项）；标题/副标题来自官方 `rank/v4/element` 响应；点击专辑进专辑详情。
- 专辑页/搜索页沿用 0.9.391 的界面。
- 榜单菜单/频道数据全部自动抓取，不写死列表。
- 0.9.393：章节点击 → 把当前已加载章节转为听书队列 → 打开播放页；0.9.395 起播放页统一为共享 `PlayerScreen`（R-465/R-467）。
- 0.9.396：起始页按 m.ximalaya.com 首页数据重建：顶部一行 6 图标（电台 0.9.407 起 / 分类 / 频道 / 搜索听书 / 排行榜 / 收藏），继续听卡片保留；轮播/推荐卡片/新人必听/分类榜 section；分类、频道分别进入 `ListenCategoryScreen`、`ListenChannelsScreen`；片头/片尾为图标+秒数；评论同时支持 APK 登录；全 App 顶部过滤标签上划隐藏/下划显示（R-468–R-471，详见 §6.4）。
- 0.9.395：系统级 UI 统一：
  - **音频播放页**：所有音频（音乐/听书）共用 `Route.Player` + `PlayerScreen`；听书按 `PlayerModule.AUDIOBOOK`/`PlayerCapabilities` 渲染：保留收藏(专辑)/评论/下载/倍速/队列/片头片尾；隐藏歌词、MV、音质、百科、伴奏、复制地址等音乐专属项；封面点按改为打开章节列表，提示改为“点击看章节”。
  - **播放队列**：共用 `PlayQueueSheet`；听书隐藏“播放历史/编辑”并显示“共 N 集”，仍可点章节、下一首、下载、移除；音乐队列行为不变。
  - **迷你条**：共用 `MiniPlayer`；听书隐藏喜欢/下载，下一首文案变“下一章”；听书模块页面底部不再用独立迷你条。
  - **专辑播放列表**：`ListenAlbumScreen` 的头部改为共享 `DetailHeader`（封面/标题/主播/元信息/简介/播放全部/收藏/底部扩展），章节行仍用 `SongRow`、分页用 `PagedListContainer`；不再维护自定义 `ListenAlbumHeader`。
  - **评论**：播放页评论图标打开共享 `CommentPanel`（`ListenCommentScreen`），听书用 `ListenCommentBackend`：列表/总数走 common.php 签名接口，发表/回复走 web create；仅 Ximalaya web 登录可发帖；隐藏排序/删除等不支持项。
  - **下载**：播放页/章节行的下载按钮共用 `Downloads.enqueue`；`DownloadService` 按 source 解析/落盘/写标签，听书使用 `.m4a/.mp3/.aac` 等真实扩展名。
  - **主播/相关专辑**：专辑页主播名可点击进入主播全部专辑分页页；专辑简介下方显示相关专辑卡片（xgalbums/核心词搜索）；`ListenAnchorAlbumsScreen` 复用 `AppTopBar` + `PagedGridContainer` + `ListenAlbumCard`。

## 6. 后续步骤

- **播放（0.9.393，R-463）**：已实现；0.9.395 起 UI 统一到共享 `PlayerScreen`/`PlayQueueSheet`/`MiniPlayer`。
- **收藏/历史/续播（0.9.394，R-464）**：已实现，本地保存（无 PHP）；详情见 §6.2。
- **UI 统一与功能补齐（0.9.395，R-465/R-466/R-467）**：已发布；详情见 §6.3。
- **旧 JS 的「全部子类」**：`allCategoryInfo` 子分类 + `queryCategoryAlbumsByPage` 尚未接入；当前保留顶层分类模式。
- **后续可选**：旧播放器还有定时关闭、评论图片/表情资源、查看全部回复等未在 0.9.395 三项要求中；0.9.396 首页首版未接 web-site/main/page 的限时免费/今日热点与播客推荐（声音级数据），可按参考继续补。

### 6.1 0.9.393 播放实现要点

- **单一核心**：沿用 `Playback` + `PlaybackService` 的单一 ExoPlayer/MediaSession（owner=AUDIO）；没有新建第二个听书播放器/会话。
- **来源标记**：`Track.source`（`netease` 默认 / `ximalaya`）；`ListenTrack.toPlayableTrack()` 只填公共字段并标 `ximalaya`。`Playback` 的 `resolveWithRetry/resolveBatch/playAt/insertNext*` 按 `Track` 分流；网易仍走 `/song/url/v1` + `/song/url/match`，喜马拉雅走 `baseInfo` + AES。
- **baseInfo + AES**：`GET mobile.ximalaya.com/mobile-playpage/track/v3/baseInfo/{秒}?device=web&trackId=`；`trackInfo.playUrlList[].url` 用 AES-ECB/PKCS5 (key `aaad3e4fd540b0f79dca95606e72bf93`) + URL-safe Base64 解密。`ListenPlayUrl` 纯 Kotlin 实现，JVM 可测；ret=927 等错误原样返回给播放页。
- **动态队列**：初始队列 = 当前已加载章节（`ListenAlbumScreen` 的 PagedListState），`Playback` 在排到队尾时异步取专辑下一页并追加；`next()` 在页尾不会回绕，会触发下一页并续播。队列大小/索引实时反映到界面。
- **隔离**：听书章节不写音乐 `PlayHistory`；听书启动时清音乐冷启动快照；`saveResumePoint`/`PlaybackSnapshot`/`enrichCover`/歌词加载按 source guard；音乐列表「正在播放」指示只在网易来源显示。0.9.395 起听书页面使用共享 `PlayerScreen`/`PlayQueueSheet`/`MiniPlayer`，通过 `PlayerModule`/source 控制能力，不再有独立听书播放 UI（听书迷你条由 `MiniWindowPolicy.showListenMini` 判定，只在 `route.isListenScreen` 显示）。
- **区域限制**：本机模拟器出口不在中国时 baseInfo 返回 ret=927；实际 baseInfo/AES/ExoPlayer 播放通过临时 SSH 代理经参考服务器网络验证（0.9.393 测试报告）；生产代码不包含代理。
- **风险**：会员/付费依赖有效喜马拉雅 web cookie；播放 URL 有时效；dws 签名 WebView 依赖 WebGL；R-464 的收藏/历史/续播只做本地，不跨设备。

### 6.2 0.9.394 收藏 / 历史 / 续播（R-464）

- **收藏**：按旧 web2app「收藏夹」的专辑粒度；`ListenFavoritesStore` 用 SharedPreferences 保存专辑（id/标题/封面/主播）；专辑页和播放页心形按钮；「我的听书」收藏 Tab。不接 zspcms 或喜马拉雅账号同步。
- **历史**：`ListenHistoryStore` 记录最近 100 个章节（章节序号/标题/专辑/封面/主播/进度/时长/更新时间）；ticker 150ms、`snapshotTicks % 33 == 0`（≈4.95s）写一次，暂停/切歌也写；`resumePosition` 要求 `position≥5s` 且 `position<duration−5s`（`ListenHistoryStore.kt:37,92`）；`ListenHomeScreen` 顶部「继续听」卡片；「我的听书」历史 Tab + 清空。
- **续播**：`ListenHistoryStore.resumePosition`（5 秒内距尾视为听完）；专辑章节点击、历史行、继续听卡片都从上次进度开始；历史行用 `trackIndex` 定位专辑 30 章分页，再复用听书队列 loader。
- **入口/隔离**：听书首页 Bookmark 图标 → `ListenLibraryScreen`；听书页面底部 0.9.395 起复用共享 `MiniPlayer`；收藏/历史/续播 only 写自己的 prefs，不写音乐 `PlayHistory`/`PlaybackSnapshot`；音乐播放器/迷你条仍按 source 隔离。
- **已知限制**：仅本地、不跨设备；收藏是专辑级（不做章节级）；没做服务器/喜马拉雅同步；历史 100 条上限；「清空历史」时正在播放的当前章节约 5 秒后会重新写入。
- **渲染去重（R-536，0.10.004）**：喜马拉雅搜索/分页可能跨页返回重复专辑或章节 id；`ListenLists.uniqueAlbums()`/`uniqueTracks()` 只在渲染前按 id 去重，`PagedListState` 仍保留原始条数计算下一页 offset；搜索/频道/分类/新人/主播/榜单/专辑章节与首页行统一使用，避免 Lazy key 冲突崩溃。


### 6.3 0.9.395 系统级 UI 统一与功能补齐（R-465/R-466/R-467）

- **用户纠正**：不能只统一单一音频核心，还要统一“专辑的播放列表界面、音频的播放界面以及音视频的播放组件”；参考的片头片尾/评论/下载/主播专辑/相关专辑不能丢，公共函数要参考 `common.php`。
- **统一实现**：删除 `ListenPlayerScreen` 与 `ListenMiniPlayer`（连同听书专属 `Route.ListenPlayer`），音频播放页统一走 `Route.Player` → `PlayerScreen`；队列统一 `PlayQueueSheet`；迷你条统一 `MiniPlayer`；专辑页头部统一 `DetailHeader`；章节行统一 `SongRow`；分页统一 `PagedListContainer`/`PagedGridContainer`；进度条统一 `ThinSeekBar`；时间格式统一 `ui/components/TimeText.kt`。
- **播放器按能力渲染**：`PlayerModule.AUDIOBOOK` + `PlayerCapabilities`；听书保留收藏(专辑)/评论/下载/倍速/队列/片头片尾；隐藏歌词/音质/MV/百科/伴奏/复制 URL 等音乐专属功能；音乐路径保持原有按钮。片头片尾使用共享 `SkipControls`/`SkipPolicy`/`SkipSettings.AUDIOBOOK`，播放器按 1 秒节拍自动跳过。
- **评论**：读接口见上表；`ListenCommentBackend` 接入共享 `CommentPanel`；`CommentItem.inlineReplies` 承载喜马拉雅内嵌回复；页面支持列表、发表、回复，未登录 web 时只读（禁用输入）；网易评论继续走原 `NeteaseCommentBackend`。
- **下载**：`DownloadQueue.Task`/`DownloadItem` 增加 `source/album`；`Downloads.enqueue` 按来源；`DownloadService` 听书地址走 baseInfo+AES、扩展名按 URL/Content-Type（m4a/mp3/aac/flac…），文件名 `_xm_<id>`，key `ax:<id>` 与音乐 `a:<id>` 隔离；听书结束提示显示“集”。`AudioDownloads.sync` 识别 `_xm_` 并补回索引。
- **主播/相关专辑**：`ListenApi.anchorAlbums` 用 `/revision/user/pub` 分页；主播页展示全部专辑；`ListenApi.relatedAlbums` 取 hotWordAlbums + 核心词搜索，`ListenRelated` 移植 zplayer 核心词/标题匹配并保留旧 xgalbums 兜底；专辑页主播名可点、相关专辑图片显示在简介下方/章节列表上方。
- **公共函数**：`XimalayaOpenSigner` 移植 `common.php::XmlycreateSig/createUrl`（HMAC-SHA1+Base64+MD5，app_key/secret/device_id/nonce/timestamp）；`ListenParsers` 移植 `normalizeComment` 的图片 HTTPS/时间/replies/主播回复/HTML 实体；评论写路径来自 `comment_page.html` + `public/bin/server.js`。
- **限制**：相关专辑接口当前官方 `relative_album` 返回空，采用 hotWordAlbums/搜索兜底；0.9.395 时评论发帖/回复仅支持 web 登录，未用真实账号发公开评论做线上测试；0.9.396 已增加 APK 登录合成 cookie，真实 APK 发帖仍待验证；评论图片/表情和“查看全部回复”未做；定时关闭等旧播放器附加功能未在本轮三项内。

### 6.4 0.9.396 起始页 / 图标 / 评论登录 / 过滤标签（R-468–R-471）

- **R-468 片头片尾图标**：`SkipControls` 增加可选 `icon`；听书传入 Timer 图标，标签显示当前秒数（`片头 0秒`/`片尾 0秒`）；点击仍打开共享 `SkipDialog`，音乐/MV 能力不变。
- **R-469 评论 APK 登录**：用户确认当前是 APK 账号登录。`XimalayaStore.commentCookie()`：web token 优先，只有 APK 登录时合成 `1&_device=android&...;1&_token=<uid>&<token>;`（与 `fetchApkProfile` 一致）；`ListenCommentBackend.isLoggedIn` 与 `ListenApi.createTrackComment` 统一使用；评论失败增加 Toast。评论读仍走 common.php 签名 API；写仍走 `revision/comment/v1/create`。
- **R-470 起始页**：`ListenHomeScreen` 改为 m.ximalaya.com 首页 feed：mbanner、getRecommend、queryIndexTabContent?moduleKey=tuijian、分类专辑（无 categoryId 的新人必听）。顶部固定 5 图标；分类/频道拆到独立路由；继续听卡片保留在 LazyColumn 顶部。旧分类模式 Tab/频道模式从首页移除；`ListenCategoryScreen` 复用原分类 tab/sort/grid，`ListenChannelsScreen` 复用 `ListenChannelHome`。调研与字段见 `docs/DESIGN-LISTEN-HOME.md`。
- **R-471 过滤标签滚动隐藏**：共享 `ui/components/ScrollHide.kt`（`FilterBarScrollState` + `HideOnScrollFilterBar`）；列表 `Modifier.nestedScroll` 监听滚动；Compose 手指上划 consumed.y 为负 → 隐藏，下划为正 → 显示；覆盖音乐/听书/搜索/榜单/频道/播客/电台/评论排序等顶部过滤标签。标题栏不隐藏；在 `ListenCategoryScreen` 实测上划隐藏/下划恢复。
- **未做/风险**：APK token 对 www 评论 create 接口是否接受需真实账号验证；0.9.396 未接首页 main/page 限时免费/热点、播客推荐；定时关闭/评论图片/全部回复仍未做。

### 6.5 0.9.397 评论分页/删除、mini 条与下载全部（R-472/R-473/R-477/R-479/R-480）

- **评论分页**：喜马拉雅评论接口页大小会随内容变化（实测 20/19/17 条，超页返回 total_count=0）。`ListenCommentBackend` 维护实际页游标，不再用 `offset/limit+1` 反推页码；超页 0 总数不覆盖已有总数。`PagedListState` 首屏/刷新/加载更多共用 Mutex；`CommentPanel` 渲染前按 `commentId` 去重；听书首屏空但已有总数时重试一次，仍失败保留旧评论（R-472/R-477）。
- **删除**：`ListenApi.deleteTrackComment` POST `/revision/comment/v1/cancel`（表单 trackId/commentId，`commentCookie`）；解析顶级评论 uid 与内联回复 replyId；`supportsDelete=true`，长按删除自己的评论/回复；无登录前置拒绝（R-473）。
- **MiniPlayer**：共享 `MiniPlayer` 对听书不再隐藏收藏/下载；收藏调用 `ListenFavoritesStore`（专辑级），下载调用共享 `DownloadService`（章节级）（R-479）。
- **下载全部**：听书专辑页 AppTopBar 提供下载全部（当前已加载章节），共享 `PlayQueueSheet` 保持下载全部；音乐队列编辑态切到听书队列时清空编辑态（R-480）。
- **验证/限制**：评论页 6443 条连续快速下滑无崩溃；真实登录的发帖后刷新与删除仍需用户真机验证；评论超页空 total 已保护；评论图片/全部回复仍未做。

### 6.6 本地文件补标签/来源分流（0.9.398 / R-482..R-484）

- 本地文件 `_xm_<trackId>` 判定喜马拉雅来源；`<id>` 音乐文件判定网易来源；`LocalSong`/`LocalTrack`/`Playback.LocalItem` 带 `source` 到播放器。
- 听书无歌词，自动回写和 SAF 批量补标签都不因“缺歌词”触发网易查询；听书缺标题/歌手/专辑/封面才取 baseInfo。
- SAF 扫描扩展名：mp3/flac/m4a/mp4/m4v；写入结果区分 OK/格式不支持/无写权限/标签失败/IO 失败，只有系统拒绝写入才提示“不是本应用下载的”。
- 验证：JVM 221/0/6；仪器化 7/0（含 app-owned m4a 回写测试）；模拟器 SAF 写听书 m4a、ffprobe 回读；细节/未覆盖见 `docs/DESIGN-LOCAL-TAGS.md`。

## 7. 非目标

- 不调用旧 `/mobile/audio/*` PHP 内容路由，不使用 `/mobile/api/GetxmlyPaihangbang`，不要求 Maccms 登录，不新增服务器接口。
- 不复制旧前端 HTML/CSS；仅为 rank/v4 签名随包携带官方 `dws2.0.0.js`。
- 不绕过付费/会员/登录授权；不伪造会员权限。
- 0.9.396 不做「全部子类」、章节级收藏、跨设备/喜马拉雅账号同步、听书后台常驻；不新增独立听书播放器/队列/迷你条 UI；不调用旧 PHP/Node 服务；评论 App 登录（web 或 APK）可按；不绕过会员/付费；不隐藏标题栏/底部导航。

## 8. 测试

- JVM：本模块设计基线时 **260 条（6 skipped，53 类，0 failed；0.10.000 发布时 239/44）**、静态 UI 契约 **127 项**；当前 1.01.001 全量 **368 条 / 77 类**、UI 325/325、一致 102/102（见 `TEST_COVERAGE.md`，不在此手抄旧值）；0.9.398 新增本地来源识别、baseInfo 解析、MP4 歌词回读；0.9.399 听书无改动，新增 `MoviePlayerVisibilityTest` 4 条；0.9.400 调整为 3 条，0.9.401–0.9.404 无新增听书测试；0.9.405 新增视频文件名/视频 id 解析测试；0.9.416 影视 HLS 播放列表广告过滤不改变听书测试。历史：0.9.395 为 209 条，0.9.396 为 214 条；覆盖原有解析/baseInfo/AES/迷你策略 + 签名/相关专辑/评论解析/下载/首页解析/过滤方向/APK cookie。
- 模拟器：真实接口验证分类→专辑→章节、频道→子频道→频道专辑、排行榜 19 组/129 项；0.9.393 播放；0.9.394 收藏/历史/续播；0.9.395 统一播放页、共享队列/迷你条、片头跳过自动生效、评论读取、主播分页/相关专辑、下载成功（临时代理，生产代码无代理）；0.9.398 本地 m4a 补标签/来源分流/歌词按钮。当前仪器化 **7 条/5 类**通过；smoke 17/0（本地 release 与 CI 资产）；0.9.398 发布 CI `50345688925`、线上版本 435、sha `fe83b47e…`。
- 0.9.393 证据见 `projects/mMusic/test-report/TEST_REPORT_2026-12-18-0.9.393-LISTEN-PLAYBACK.md` 与 `test-report/0.9.393/`。
- 0.9.394：收藏→我的听书/重启保持；章节历史/进度/继续听；专辑点章、历史行、重启继续听三种续播路径；证据 `TEST_REPORT_2026-12-18-0.9.394-LISTEN-LIBRARY.md`、`test-report/0.9.394/`。
- 0.9.395：统一 UI 与功能回归；证据 `TEST_REPORT_2026-12-18-0.9.395-LISTEN-UNIFIED.md`、`test-report/0.9.395/`。
- 0.9.396：起始页/顶部图标/评论 APK 登录/片头片尾图标/过滤标签滚动隐藏；证据 `TEST_REPORT_2026-12-18-0.9.396-LISTEN-HOME-SCROLL.md`、`test-report/0.9.396/`。
- 0.9.398：本地标签来源/图标统一/歌词按钮；证据 `TEST_REPORT_2026-12-18-0.9.398-LOCAL-TAGS-ICONS.md`、`test-report/0.9.398/`。

## 0.9.407 听书顶部运营入口（R-515）

- `ListenHomeTopBar` 在「听书」标题右侧新增 `Radio` 图标（contentDescription=电台），点击进入 `Route.GlobalRadio`；原分类/频道/搜索听书/排行榜/收藏按钮顺序保留。
- 电台模块不在 Listen 页面内嵌渲染，而是独立路由；返回回到听书首页。播放仍走唯一 `Playback`，听书队列不受影响。
- 详见 `DESIGN-GLOBAL-RADIO.md`。


## 0.9.408 听书首页下拉刷新 / 栏目更多（R-516）

- `ListenHomeScreen` 使用公共 `RefreshContainer` 包 `LazyColumn`，下拉重新加载首页 feed；刷新失败保留现有内容。
- 推荐卡片、新人必听、分类榜标题统一改用公共 `SectionTitle`，右侧「更多」。
- 推荐卡片以 `categoryId/name`、分类榜以 `categoryCode` 定位 `ListenCategoryScreen`；新增 `Route.ListenCategoryAt`；新人必听进入新增 `ListenNewAlbumsScreen` 分页。
- 仍复用 `AppTopBar`、`PagedGridContainer`、`ListenAlbumCard`；不新增播放器/媒体会话。详见 `DESIGN-LISTEN-HOME.md` §4。
- 证据：`projects/mMusic/test-report/TEST_REPORT_2026-12-20-0.9.408-LISTEN-HOME.md`、`test-report/0.9.408/`；JVM 230/0/6（43 类）、静态 UI 契约 108/108。


## 0.9.409 分类页数据源修复（R-517）

- 分类页改当前分类树；首页/榜单仍引用的旧分类（头条/人文/情感生活/IT科技）合并保留，旧分类用 `indexModuleKey` 取 `queryIndexTabContent` 内容；不再显示总数为 0 的旧空分类。
- `ListenCategory` 新增 `order/indexModuleKey`；分类页默认顺序按首页卡片→当前分类树→榜单旧分类；旧分类隐藏排序筛选。详见 `DESIGN-LISTEN-HOME.md` §5。
- 验证：JVM 231/0/6（43 类）；静态 114/114；模拟器 0.9.409 头条 tab 有 45 张，旧空分类消失，首页头条/榜单人文「更多」均能定位。证据 `TEST_REPORT_2026-12-20-0.9.409-CATEGORY-SOURCE.md`。


## 0.9.410 分类页收费/免费/VIP 过滤（R-518）

- 分类页元数据组 132「是否付费」/249「会员畅听」驱动过滤行；选择后走 `queryCategoryAlbumsByPage` 的 `metas` 参数；无元数据分类隐藏，分类切换重置。
- VIP 按官方 5 类成员畅听子类型展示，不新增聚合假筛选。详见 `DESIGN-LISTEN-HOME.md` §6。
- 验证：JVM 233/0/6（43 类）；静态 120/120；release 0.9.410 模拟器免费/VIP/收费筛选与分类切换通过。证据 `TEST_REPORT_2026-12-20-0.9.410-CATEGORY-FILTERS.md`。
