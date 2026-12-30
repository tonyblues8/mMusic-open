# mMusic 网易云音乐数据接口（NeteaseCloudMusicApiEnhanced）

> 依据 `app/src/main/java/cn/mmusic/app/data/api/**` 与 `player/TrackResolver.kt` 的当前调用整理（2026-12-27，1.01.022）。
> 接口基址是用户/作者自建的 NeteaseCloudMusicApiEnhanced，可由 `ApiConfig` / `config.json` 改；不是网易官方开放平台 API。
> 字段级显示 mapping 见 [`DESIGN-API.md`](DESIGN-API.md) §2.1；本篇补齐**全部 endpoint 目录**。

## 1. 请求约定

- 基址：`ApiConfig.baseUrl`（默认 `https://mv.6deng.cn:21216`）；路径直接拼在基址后；必须 HTTPS。
- `NeteaseClient.get(path, params)`：GET；把 `params` 加为 query；默认附 `timestamp=<毫秒>` 绕过服务端 2 分钟缓存；请求带当前 cookie；
  `/playlist/tracks`、`/playlist/subscribe`、`/album/sub`、`/artist/sub`、`/comment*` 还会从 cookie 的 `__csrf` 加 `csrf_token`。
- 响应多数是 NeteaseCloudMusicApi 的 JSON：`code` + 数据字段；写操作看 `code==200`，评论/歌单读取看 `code==200`，播放地址 `code==200`（未登录可能 `404`/`url:null`）。错误码/语义见 [`API-NOTES.md`](API-NOTES.md)。
- 图片 URL 可能为 `http://…music.126.net/…`；客户端统一 `toHttps()` 后加载；不得绕过（App 全局禁止 cleartext）。
- 所有路径都必须带 `timestamp` 之外的合法参数由调用方提供；下文 `$kind` 为运行期变量。

## 2. 全量 endpoint 目录（源码扫描）

### 登录 / 账号

| Endpoint | 调用函数 |
|---|---|
| `/login/qr/key` | `LoginRepository.requestKey()` |
| `/login/qr/create` | `LoginRepository.createQr()` |
| `/login/qr/check` | `LoginRepository.checkQr()` |
| `/captcha/sent` | `LoginRepository.sendCaptcha()` |
| `/login/cellphone` | `LoginRepository.loginByCaptcha()` |
| `/daily_signin` | `UserRepository.dailySignIn()` |
| `/user/detail` | `UserRepository.detail()` |
| `/user/playlist` | `UserRepository.playlists()` |
| `/login/status` | `UserRepository.currentProfile()` |

### 首页与推荐

| Endpoint | 调用函数 |
|---|---|
| `/homepage/block/page` | `HomeRepository.loadBlocks()` |
| `/banner/v3` | `DiscoverRepository.banners()` |
| `/banner` | `DiscoverRepository.banners()` |
| `/recommend/songs/v1` | `DiscoverRepository.dailySongs()` |
| `/personalized` | `DiscoverRepository.personalized()` |
| `/personal_fm` | `DiscoverRepository.personalFm()` |
| `/personalized/newsong` | `DiscoverRepository.newSongs()` |
| `/top/song` | `RecommendRepository.topSongs()` |
| `/personalized/djprogram` | `RecommendRepository.personalizedDjPrograms()` |
| `/personalized/mv` | `RecommendRepository.personalizedMvs()` |
| `/toplist/artist` | `RecommendRepository.toplistArtists()` |
| `/personalized/djprogram` | `HomeExtrasRepository.difm()` |
| `/dj/category/list` | `HomeExtrasRepository.podcastCategories()` |
| `/dj/catelist` | `HomeExtrasRepository.podcastCategories()` |
| `/album/list/style` | `HomeExtrasRepository.digitalAlbums()` |
| `/video/category/list` | `HomeExtrasRepository.videoCategories()` |
| `/video/group/list` | `HomeExtrasRepository.videoCategories()` |
| `/user/playlist` | `HomeExtrasRepository.radarAndTrendPlaylists()` |
| `/program/recommend` | `HomeExtrasRepository.recommendPrograms()` |
| `/mv/all` | `HomeExtrasRepository.mvAll()` |
| `/video/group` | `HomeExtrasRepository.fetchVideoGroupPage()` |
| `/cloudsearch` | `HomeExtrasRepository.fetchVideoSearchPage()` |
| `/video/timeline/all` | `HomeExtrasRepository.fetchVideoTimelinePage()` |
| `/video/timeline/recommend` | `HomeExtrasRepository.fetchVideoTimelinePage()` |
| `/video/url` | `HomeExtrasRepository.videoUrl()` |
| `/digitalAlbum/detail` | `HomeExtrasRepository.digitalAlbum()` |
| `/album/detail` | `HomeExtrasRepository.digitalAlbum()` |
| `/personalized/privatecontent/list` | `PrivateContentRepository.list()` |
| `/register/checktoken/v3` | `FreeListenRepository.registerToken()` |
| `/ad/get` | `FreeListenRepository.requestAd()` |
| `/ad/listening/rights/gain` | `FreeListenRepository.gain()` |
| `/ad/listening/rights` | `FreeListenRepository.rights()` |

### 歌单 / 专辑 / 歌手 / 排行 / 搜索

| Endpoint | 调用函数 |
|---|---|
| `/playlist/detail` | `PlaylistRepository.detail()` |
| `/playlist/track/all` | `PlaylistRepository.tracks()` |
| `/playlist/subscribe` | `PlaylistRepository.subscribeResult()` |
| `/playlist/tracks` | `PlaylistRepository.addTracks()` |
| `/artist/mv` | `AlbumRepository.artistMvs()` |
| `/artist/album` | `AlbumRepository.artistAlbums()` |
| `/album/sublist` | `AlbumRepository.isSubscribed()` |
| `/album/sub` | `AlbumRepository.subscribe()` |
| `/album` | `AlbumRepository.album()` |
| `/artist/list` | `ArtistRepository.artists()` |
| `/artist/detail` | `ArtistRepository.detail()` |
| `/artist/sublist` | `ArtistRepository.isFollowed()` |
| `/artist/sub` | `ArtistRepository.follow()` |
| `/artist/desc` | `ArtistRepository.desc()` |
| `/artist/top/song` | `ArtistRepository.topSongs()` |
| `/playlist/catlist` | `CategoryRepository.catList()` |
| `/top/playlist` | `CategoryRepository.byCategory()` |
| `/top/playlist/highquality` | `CategoryRepository.highQuality()` |
| `/toplist` | `ToplistRepository.toplist()` |
| `/search/song/list/page` | `SearchRepository.search()` |
| `/cloudsearch` | `SearchRepository.cloudSongs()` |
| `/search/lyric` | `SearchRepository.searchByLyric()` |
| `/song/detail` | `SearchRepository.enrich()` |
| `/cloudsearch` | `SearchRepository.searchByType()` |
| `/search` | `SearchRepository.soundSearch()` |
| `/search/hot/detail` | `SearchRepository.hotKeywords()` |
| `/search/suggest/mobile` | `SearchRepository.suggest()` |
| `/mv` | `CollectionRepository.toItem()` |
| `/album` | `CollectionRepository.toItem()` |
| `/artist` | `CollectionRepository.toItem()` |
| `/dj` | `CollectionRepository.toItem()` |
| `/album/sublist` | `CollectionRepository.albums()` |
| `/artist/sublist` | `CollectionRepository.artists()` |
| `/mv/sublist` | `CollectionRepository.mvs()` |
| `/dj/sublist` | `CollectionRepository.radios()` |

### 播放 / 歌词 / 评论 / 喜欢

| Endpoint | 调用函数 |
|---|---|
| `/comment/mv` | `CommentRepository.total()` |
| `/comment/playlist` | `CommentRepository.total()` |
| `/comment/album` | `CommentRepository.total()` |
| `/comment/music` | `CommentRepository.total()` |
| `/comment/mv` | `CommentRepository.oldPath()` |
| `/comment/playlist` | `CommentRepository.oldPath()` |
| `/comment/album` | `CommentRepository.oldPath()` |
| `/comment/music` | `CommentRepository.oldPath()` |
| `/comment` | `CommentRepository.reply()` |
| `/comment` | `CommentRepository.post()` |
| `/comment` | `CommentRepository.delete()` |
| `/lyric/new` | `LyricRepository.load()` |
| `/likelist` | `LikeRepository.likedIds()` |
| `/song/detail` | `LikeRepository.songs()` |
| `/like` | `LikeRepository.like()` |

### 电台 / 播客

| Endpoint | 调用函数 |
|---|---|
| `/dj/banner` | `RadioRepository.banners()` |
| `/dj/personalize/recommend` | `RadioRepository.personalize()` |
| `/dj/category/list` | `RadioRepository.podcastCategoryTree()` |
| `/dj/catelist` | `RadioRepository.categories()` |
| `/dj/category/recommend` | `RadioRepository.categoryRecommend()` |
| `/dj/recommend` | `RadioRepository.recommend()` |
| `/dj/hot` | `RadioRepository.hot()` |
| `/dj/radio/hot` | `RadioRepository.categoryHot()` |
| `/dj/program/toplist` | `RadioRepository.programToplist()` |
| `/dj/program/toplist/hours` | `RadioRepository.programToplistHours()` |
| `/dj/toplist/$kind` | `RadioRepository.djToplist()` |
| `/dj/toplist` | `RadioRepository.radioToplist()` |
| `/dj/subscriber` | `RadioRepository.subscribers()` |
| `/dj/sub` | `RadioRepository.setSubscribed()` |
| `/dj/sublist` | `RadioRepository.subList()` |
| `/dj/program/detail` | `RadioRepository.programDetail()` |
| `/comment/dj` | `RadioRepository.programComments()` |
| `/program/recommend` | `RadioRepository.recommendPrograms()` |
| `/user/audio` | `RadioRepository.userRadios()` |
| `/dj/today/perfered` | `RadioRepository.todayPreferred()` |
| `/dj/toplist/pay` | `RadioRepository.payGift()` |
| `/dj/detail` | `RadioRepository.detail()` |
| `/dj/program` | `RadioRepository.programs()` |
| `/dj/program` | `RadioRepository.firstSong()` |
| `/program/recommend` | `ProgramRepository.recommend()` |

### MV / 视频

| Endpoint | 调用函数 |
|---|---|
| `/top/mv` | `MvRepository.top()` |
| `/mv/detail/info` | `MvRepository.info()` |
| `/mv/sub` | `MvRepository.sub()` |
| `/video/detail` | `MvRepository.meta()` |
| `/mv/detail` | `MvRepository.meta()` |
| `/video/sub` | `MvRepository.subVideo()` |
| `/mv/sublist` | `MvRepository.sublist()` |
| `/video/url` | `MvRepository.videoUrl()` |
| `/song/detail` | `MvRepository.songMv()` |
| `/mv/url` | `MvRepository.url()` |

> R-640（2026-12-31）：`/mv/url` 与 `/video/url` 可直接返回 `http://` CDN 直链，App 的 `usesCleartextTraffic=false` 会拦截；App 收到后用 `toHttps()` 只改 scheme，保留 `wsSecret`/`wsTime` 查询签名。

### 百科 / 本地补标签

| Endpoint | 调用函数 |
|---|---|
| `/song/wiki/summary` | `WikiRepository.wiki()` |
| `/sheet/list` | `WikiRepository.sheets()` |
| `/sheet/preview` | `WikiRepository.sheetPreview()` |
| `/search` | `LocalFixRepository.searchByName()` |
| `/song/detail` | `LocalFixRepository.nameById()` |

### 其他文件

| Endpoint | 调用函数 |
|---|---|
| `/playlist/tracks` | `NeteaseClient.get()` |
| `/playlist/subscribe` | `NeteaseClient.get()` |
| `/album/sub` | `NeteaseClient.get()` |
| `/artist/sub` | `NeteaseClient.get()` |
| `/comment` | `NeteaseClient.get()` |

### 播放地址（player 层）

| Endpoint | 调用函数 |
|---|---|
| `/song/url/v1` | `TrackResolver.resolve()` |
| `/song/url/match` | `TrackResolver.resolve()` |

另：`player/DownloadService.kt` 复用 `/song/url/v1`、`/song/url/match`、`/video/url`、`/mv/url`；`SafTagBackfill` 复用 `/song/detail`。
`player/TrackResolver.kt` 负责音质降级与兜底；`search` 等调用散见 repository。

## 3. 字段 mapping 的落点

| 页面/模型 | 字段级表 |
|---|---|
| 首页 Banner / 每日推荐 / 免费听 / 歌单/新歌/播客 / 视频卡 / 播放页 / 评论 / 歌单 / 专辑 / 歌手 / 排行 / 电台 / 播客 / 搜索 / 我的 / 下载 / 登录 / 新歌 / 相关推荐 / 排行扩展 / 播放地址 | [`DESIGN-API.md`](DESIGN-API.md) §2.1.1–2.1.22 |
| 通用接口语义、坑、错误码、TLS | [`API-NOTES.md`](API-NOTES.md) |
| 本地存储模型 | [`DESIGN-DATA.md`](DESIGN-DATA.md) |

未在 DESIGN-API 的逐字段表出现的接口（如 `/dj/banner`、`/dj/hot`、`/dj/recommend`、`/mv/all`、`/sheet/list` 等）都在上面的 endpoint 目录；其响应字段按对应 `data/*Models.kt` 的 `@Serializable` 模型解析。

## 4. 核对说明

- 上表扫描自 `data/api/*.kt` 的 path 字面量 + `TrackResolver` 的 2 个 path；全量 108 项（含 `$kind` 模板），按文件/函数列出，未遗漏。
- 字段名以 `data/model/*.kt`、`data/api/*Repository.kt` 的解析调用和实际响应为准；`DESIGN-API.md` 的字段表用于 UI mapping，不重复抄写全部 JSON。
