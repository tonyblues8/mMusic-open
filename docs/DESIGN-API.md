# mMusic 数据接口 Mapping（字段级）

> 配套文档：`docs/DESIGN.md`（功能点）、`docs/DESIGN-DATA.md`（本地存储）。
> 基础覆盖版本：0.9.307（影视演员/分类/搜索接口追加；音乐基础不变）；本文件设计基线 **0.10.000**；**2026-12-27 已按 1.01.022 源码复核**，当前版本状态见 `docs/DOC-INDEX.md`。此前 0.9.404。P3④/P3⑤ 社区/网页投递接口见 `DESIGN-COMMUNITY-SKINS.md`、`DESIGN-SKIN-WEB-DELIVERY.md`；其他皮肤/配置接口增量见 `HANDOFF.md` 与皮肤专题文档。
> 本文的目标：**界面上每一个显示值，都能在这里查到「哪个接口 → 哪个响应块 → 哪个键 → 什么类型 → 怎么转换」**，数据核查直接照表比对。
> 听书接口见 `docs/API-XIMALAYA.md`（字段映射 + 全部 endpoint）；设计见 `DESIGN-LISTEN.md`。其他模块接口：影视 `API-MACCMS.md`、Z家 `API-ZJIA.md`、电台 `API-RADIO.md`、更新/皮肤 `API-PLATFORM.md`、网易云音乐全量 endpoint `API-NETEASE.md`。全模块覆盖审计见 `API-COVERAGE.md`。
> 约定：
> - 路径写法 `resp.` 表示 HTTP 响应根对象；`[n]` 表示数组下标；`?.` 表示可能为 null。
> - 「块」列写响应里的对象层级（如 `resp.playlist`）。
> - 接口主机：自建服务 `https://mv.6deng.cn:21216`；所有请求带登录 cookie（若有）。
> - 未登录时：公开内容（首页 section、搜索、详情、评论读）匿名可读（`scripts/verify_guest_modules.py` 15 项 PASS）；写操作（喜欢/收藏/订阅/评论/签到）与个人数据 → 301/400，客户端引导登录且**不得清登录态**（网络异常 ≠ 未登录，L-03）；mapping 以已登录为准。

---

## 2.1 字段级 mapping

### 2.1.1 首页 Banner（F-01）

接口：`GET /banner/v3?clientType=android`（失败回退 `GET /banner?type=0`）

| 呈现位置 | 呈现字段 | 块 | 键 | 类型 | 转换/说明 |
|---|---|---|---|---|---|
| Banner 图片 | 图片 URL | `resp.banners[n]` | `pic`（v3）/ `imageUrl`（v2） | String | v3 的字段名是 `pic`；统一 `http→https` |
| Banner 角标 | 类型文案 | 同上 | `typeTitle` | String? | 空则不显示角标 |
| Banner 点击目标 | 目标 id | 同上 | `targetId` | Long | targetType=1000 时当歌单 id |
| Banner 点击目标 | 目标类型 | 同上 | `targetType` | Int | 1000 歌单 / 1 单曲 / 3000 外链 |
| Banner 外链 | URL | 同上 | `url` | String? | targetType=3000 时打开 WebView |

> 模型：`BannerV3`（`data/model/NewApiModels.kt`）→ 归一成 `BannerItem(imageUrl,typeTitle,url,targetId,targetType)`。

### 2.1.2 首页每日推荐（F-02）

接口：`GET /recommend/songs/v1`

| 呈现位置 | 呈现字段 | 块 | 键 | 类型 | 转换 |
|---|---|---|---|---|---|
| 每日推荐卡 | 是否显示 | `resp.data` | `dailySongs` | List | 空列表 → 隐藏卡片 |
| 队列歌曲 | 歌曲 id | `resp.data.dailySongs[n]` | `id` | Long | — |
| 队列歌曲 | 歌名 | 同上 | `name` | String | — |
| 队列歌曲 | 歌手 | 同上 | `ar[].name` | String | 多歌手用 `/` 连接（`Track.artistsText`） |
| 队列歌曲 | 封面 | 同上 | `al.picUrl` | String? | `http→https`，可加 `?param=200y200` |
| 队列歌曲 | 时长 | 同上 | `dt` | Long(ms) | `dt/1000` → `m:ss` |
| 队列歌曲 | 是否 VIP | 同上 | `fee` | Int | 0 免费 / 1 VIP / 4 付费专辑 |
| 队列歌曲 | 关联 MV | 同上 | `mv` | Long | 0 = 无 MV；>0 播放页显示 MV 图标 |

### 2.1.3 首页免费听卡（F-03）

接口：`GET /register/checktoken/v3?refresh=1`

| 呈现位置 | 呈现字段 | 块 | 键 | 类型 | 转换 |
|---|---|---|---|---|---|
| 首页卡片标题 | 剩余时长文案 | `resp.data` | `rightsRemainingTime` | Long(秒) | >0 显示「剩余 N 小时」（`/3600` 取整） |
| 首页卡片副标题 | 权益说明 | 同上 | `vipInfoContent` | String? | 空则「看广告领取免费听权益」 |
| 领取页标题 | 权益标题 | 同上 | `title` | String? | 空则「免费听时长剩余」 |
| 领取页按钮 | 按钮文案 | `resp.data.cardContent` | `actionTitle` | String? | 空则「一键领取免费听权益」 |
| 领取页卡片 | 金额/单位 | 同上 | `amount` / `unit` | Int / String? | 展示「N 分钟」 |
| 是否可再领 | 每日上限 | `resp.data` | `rightsUpperLimit` | Boolean | true 表示今日已达上限 |
| 权益截止 | 结束时间 | `resp.data` | `rightsEndTime` | Long(ms) | 展示倒计时 |

### 2.1.4 首页甄选歌单 / 新歌 / 播客（F-05）

| 区块 | 接口 | 块 | 键 | 类型 | 转换 |
|---|---|---|---|---|---|
| 甄选歌单卡 | `GET /personalized` | `resp.result[n]` | `id` | Long | 点卡 → 歌单页 |
| 甄选歌单卡 | 同上 | 同上 | `name` | String | 标题 2 行截断 |
| 甄选歌单卡 | 同上 | 同上 | `picUrl` | String? | 封面，`?param=300y300` |
| 甄选歌单卡 | 同上 | 同上 | `playCount` | Long | 「1.2万」格式 |
| 新歌卡 | `GET /personalized/newsong` | `resp.result[n]` | `name` | String | 点卡 → 起播 |
| 新歌卡 | 同上 | 同上 | `picUrl` | String? | 封面 |
| 新歌卡 | 同上 | 同上 | `song.id` | Long | 播放用 songId |
| 播客卡 | `GET /personalized/djprogram` | `resp.result[n]` | `name` | String | 节目名 |
| 播客卡 | 同上 | 同上 | `mainSong.al.picUrl` | String? | 封面 |
| 播客卡 | 同上 | 同上 | `mainSong.id` | Long | 播放用 songId |

### 2.1.5 视频分类与视频卡（F-15）

主接口 `GET /video/group`（当前部署返回空）→ 兜底 `GET /cloudsearch?type=1014&keywords=<关键词>&limit=20&offset=`

| 呈现位置 | 呈现字段 | 块 | 键 | 类型 | 转换 |
|---|---|---|---|---|---|
| 分类页宫格 | 视频 id | `resp.result.videos[n]` | `vid` | String | 纯数字 = MV id；32 位 hex = 视频 vid |
| 分类页宫格 | 标题 | 同上 | `title` | String | — |
| 分类页宫格 | 封面 | 同上 | `coverUrl` | String? | 空 → 占位图 |
| 分类页宫格 | 播主 | 同上 | `creator.nickname` | String? | — |
| 分类页宫格 | 时长 | 同上 | `durationms` | Long(ms) | `m:ss` |
| 分类页宫格 | 播放量 | 同上 | `playTime` | Long | 「1.2万」 |
| 分类 chips | 分类名 | 本地常量 | — | — | 现场/翻唱/舞蹈/听BGM/MV/生活/游戏/ACG音乐/最佳饭制 → 关键词表 |

> 首页「视频分类」横滑的标题/封面来自同一分类接口的第一页前 N 个（首页预取第一个分类写入磁盘缓存）。

### 2.1.6 视频 / MV 播放页（F-12/F-13/F-14）

| 呈现位置 | 呈现字段 | 接口 | 块 | 键 | 类型 | 转换 |
|---|---|---|---|---|---|---|
| 播放页标题 | MV 名 | `GET /mv/detail?mvid=` | `resp.data` | `name` | String | 视频分类进来时用列表项 title |
| 播放页封面 | 封面 | 同上 | `resp.data` | `cover` | String? | hex 视频用 `/video/detail` 的 `data.coverUrl` |
| 播放页歌手 | 艺人 | 同上 | `resp.data` | `artistName` | String? | 列表已有则直接用 |
| 评论数 | N | `GET /mv/detail/info?mvid=` | `resp` | `commentCount` | Int | 显示在评论图标下 |
| 分享数 | N | 同上 | `resp` | `shareCount` | Int | 分享图标下 |
| 点赞数 | N | 同上 | `resp` | `likedCount` | Int | — |
| 是否已赞 | 红心 | 同上 | `resp` | `liked` | Boolean | true 实心 |
| 收藏态（数字 id） | 已收藏 | `GET /mv/sublist` | `resp.data[]` | `vid` | Long | 与当前 mvid 比对 |
| 收藏态（hex id） | 已收藏 | 本地 `VideoSubStore` | — | `vids` | Set<String> | 32 位 hex vid |
| 收藏操作（数字） | — | `GET /mv/sub?mvid=&t=1|0` | `resp.code` | — | Int | 200 成功 |
| 收藏操作（hex） | — | `GET /video/sub?id=&t=1|0` | `resp.code` | — | Int | 200 成功 |
| 视频播放地址（hex） | url | `GET /video/url?id=<hex>` | `resp.data` | `url` | String | R-640：http→https，保留 query |
| MV 播放地址（数字） | url | `GET /mv/url?id=<mvid>` | `resp.data` | `url` | String | `r` 为清晰度档位；R-640：http→https，保留 query |
| 下载视频 | 直链 | 同上两接口 | `resp.data` | `url` | String | 扩展名取 URL path |

### 2.1.7 评论（F-16/F-17/F-18）

读取接口按类型：`/comment/music|mv|playlist|album|dj?id=&limit=&offset=&sort=`

| 呈现位置 | 呈现字段 | 块 | 键 | 类型 | 转换 |
|---|---|---|---|---|---|
| 标题「评论 N」 | 总数 | `resp` | `total` | Int | 首次请求 `limit=1` 单独取 total |
| 排序 tab | 排序参数 | 请求参数 | `sort` | Int | 0 推荐 / 1 最热 / 2 最新；sort=1/2 本地按旧接口 **100 条/页** 拉到 `offset≥1000` 或页 <100 或合并 ≥1000，按 `commentId` 合并后排序；回复并入父评论使页长=limit（UI 20，`CommentRepository.kt:55-142`） |
| 评论行 | 评论 id | `resp.comments[n]` | `commentId` | Long | 列表 key |
| 评论行 | 头像 | 同上 | `user.avatarUrl` | String? | 默认头像兜底 |
| 评论行 | 昵称 | 同上 | `user.nickname` | String? | — |
| 评论行 | 正文 | 同上 | `content` | String | 语音评论过滤占位文案 |
| 评论行 | 时间 | 同上 | `time` | Long(ms) | 相对时间「x 分钟前 / x 天前」 |
| 评论行 | 点赞数 | 同上 | `likedCount` | Int | 0 也显示 |
| 回复 | 引用回复 | 同上 | `beReplied[0]` | Object | `user.nickname` + `content` 展示「回复 @xx」 |
| 语音评论 | 语音地址 | 同上 | `contentResource` | Object? | `type`/`data.url` 播放语音 |
| 页外回复合并 | 父评论 | 本地合并 | — | — | `beRepliedCommentId` 匹配父 `commentId` 后并入 |
| 发送 | 成功 | `GET /comment?t=1&type=&id=&content=` | `resp.code` | Int | 200 = 成功 |
| 回复 | 成功 | 同上 + `commentId=` | `resp.code` | Int | — |
| 删除 | 成功 | `GET /comment?t=0&type=&id=&commentId=` | `resp.code` | Int | 仅能删自己的 |

> type 映射：0 歌曲 `/comment/music`、1 MV `/comment/mv`、2 歌单 `/comment/playlist`、3 专辑 `/comment/album`、电台 `/comment/dj`。

### 2.1.8 歌单详情（F-20）

接口：`GET /playlist/detail?id=`，歌曲：`GET /playlist/track/all?id=&limit=&offset=`

| 呈现位置 | 呈现字段 | 块 | 键 | 类型 | 转换 |
|---|---|---|---|---|---|
| 头部标题 | 歌单名 | `resp.playlist` | `name` | String | — |
| 头部封面 | 封面 | 同上 | `coverImgUrl` | String? | `?param=500y500` |
| 头部创建者 | 昵称 | `resp.playlist.creator` | `nickname` | String? | — |
| 头部创建者 | 头像 | 同上 | `avatarUrl` | String? | — |
| 头部统计 | 曲目数 | `resp.playlist` | `trackCount` | Int | 「N 首」 |
| 头部统计 | 播放量 | 同上 | `playCount` | Long | 「1.2万」 |
| 头部统计 | 评论数 | 同上 | `commentCount` | Int | 评论入口角标 |
| 订阅态 | 已收藏 | 同上 | `subscribed` | Boolean | true 实心 |
| 收藏按钮 | 收藏/取消 | `GET /playlist/subscribe?id=&t=` | `code` | Int | t=1 收藏 / t=2 取消；code=200 成功；失败/未登录 Toast 提示（R-265） |
| 简介 | 描述 | 同上 | `description` | String? | 展开/收起 |
| 歌曲行 | 歌名/歌手/专辑/时长 | `resp.songs[n]` | `name` / `ar[].name` / `al.name` / `dt` | — | 同 Track 规则 |

### 2.1.9 专辑详情（F-21）

接口：`GET /album?id=`

| 呈现位置 | 呈现字段 | 块 | 键 | 类型 | 转换 |
|---|---|---|---|---|---|
| 头部标题 | 专辑名 | `resp.album` | `name` | String | — |
| 头部封面 | 封面 | 同上 | `picUrl` | String? | `?param=500y500` |
| 头部艺人 | 艺人 | `resp.album.artist` | `name` | String? | — |
| 发行日期 | 日期 | `resp.album` | `publishTime` | Long(ms) | `yyyy-MM-dd` |
| 简介 | 描述 | 同上 | `description` | String? | 空隐藏 |
| 曲目 | 歌曲列表 | `resp.songs[n]` | `name/ar/al/dt` | — | 同 Track |
| 收藏态 | 已收藏 | `GET /album/sublist` | `resp.data[]` | `id` | 比对专辑 id |
| 收藏按钮 | 收藏/取消 | `GET /album/sub?id=&t=` | `code` | Int | t=1 收藏/0 取消；成功/失败/未登录 Toast（R-266） |

### 2.1.10 歌手页（F-22）

| Tab | 接口 | 块 | 键 | 呈现 |
|---|---|---|---|---|
| 头部 | `GET /artist/detail` 或列表自带 | `resp.data.artist` | `name/picUrl/briefDesc` | 名称/头像/简介 |
| 热门歌曲 | `GET /artist/top/song?id=` | `resp.songs[n]` | `name/ar/al/dt` | 歌曲列表 |
| 歌手 MV | `GET /artist/mv?id=&limit=&offset=` | `resp.mvs[n]` | `id/name/imgurl1/playCount` | MV 网格 |
| 歌手专辑 | `GET /artist/album?id=&limit=&offset=` | `resp.hotAlbums[n]` | `id/name/picUrl/publishTime/size` | 专辑网格 |
| 详情 | `GET /artist/desc?id=` | `resp` | `briefDesc` / `introduction[].ti` / `introduction[].txt` | 分段正文 |
| 订阅态 | `GET /artist/sublist` | `resp.data[]` | `id` | 已订阅判断 |
| 关注 | 关注/取关 | `GET /artist/sub?id=&t=` | `code` | t=1 关注/0 取关；成功/失败/未登录 Toast（R-266） |

### 2.1.11 排行榜 / 曲风（F-23/F-24）

| 呈现 | 接口 | 块 | 键 | 转换 |
|---|---|---|---|---|
| 榜单卡 | `GET /toplist` | `resp.list[n]` | `id/name/coverImgUrl/updateFrequency` | 网格卡 |
| 榜单详情 | `GET /top/playlist?id=` | `resp.playlist` | 同 2.1.8 | 复用歌单页 |
| 曲风分组 | `GET /playlist/catlist` | `resp.sub[n]` | `name/category` | chips |
| 曲风歌单 | `GET /top/playlist?cat=&limit=&offset=` | `resp.playlists[n]` | `id/name/coverImgUrl/playCount` | 网格 |

### 2.1.12 电台详情与节目（F-25）

| 呈现 | 接口 | 块 | 键 | 类型 | 转换 |
|---|---|---|---|---|---|
| 头部标题 | 电台名 | `GET /dj/detail?rid=` | `resp.djRadio` | `name` | String |
| 头部封面 | 封面 | 同上 | `resp.djRadio` | `picUrl` | String? → https |
| 头部简介 | 描述 | 同上 | `resp.djRadio` | `desc` | String? |
| 统计 | 节目数/订阅数 | 同上 | `resp.djRadio` | `programCount` / `subCount` | Int / Long |
| 订阅态 | 已订阅 | `GET /dj/sublist` | `resp.djRadios[]` | `id` | 比对 rid（L-73：不要信详情字段） |
| 订阅按钮 | 订阅/取消 | `GET /dj/sub?rid=&t=` | `code` | Int | t=1 订阅/0 取消；成功/失败/未登录 Toast，更新 subCount（R-266） |
| 节目行 | 标题 | `GET /dj/program?rid=&limit=&offset=&asc=` | `resp.programs[n]` | `name` | String |
| 节目行 | 时长 | 同上 | `resp.programs[n]` | `duration` | Long(ms) → m:ss |
| 节目行 | 发布时间 | 同上 | `resp.programs[n]` | `createTime` | Long(ms) → 相对/日期 |
| 节目行 | 所属电台 | 同上 | `resp.programs[n].radio` | `name` | String |
| 节目播放 | 歌曲 | 同上 | `resp.programs[n].mainSong` | Track | 走 `/song/url`（`mainTrackId`） |
| 播放数 | 听众数 | 同上 | `resp.programs[n]` | `listenerCount` | Long |
| 节目榜 | 排名 | `GET /dj/program/toplist` | `resp.programs[n]`（含 `rank/score`） | — | 榜单行 |

### 2.1.13 播客（F-26）

| 呈现 | 接口 | 块 | 键 |
|---|---|---|---|
| 推荐节目 | `GET /program/recommend` | `resp.programs[n]` | `id/name/mainSong.coverUrl?/dj.nickname/duration` |
| 播客分类 | `GET /dj/category/list` | `resp.categories[n]` | `id/name` |
| 分类播客 | `GET /dj/radio/hot?cateId=` | `resp.djRadios[n]` | `id/name/picUrl/programCount/subCount` |

### 2.1.14 搜索（F-19）

| 类型 | 接口/参数 | 块 | 键 |
|---|---|---|---|
| 综合 | `/cloudsearch?type=1018` | `resp.result` | 各类混合（歌曲/歌手/歌单） |
| 单曲 | `type=1` | `resp.result.songs[n]` | `id/name/ar[].name/al.picUrl/dt` |
| 专辑 | `type=10` | `resp.result.albums[n]` | `id/name/picUrl/artist.name` |
| 歌手 | `type=100` | `resp.result.artists[n]` | `id/name/picUrl` |
| 歌单 | `type=1000` | `resp.result.playlists[n]` | `id/name/coverImgUrl/playCount/creator.nickname` |
| 用户 | `type=1002` | `resp.result.userprofiles[n]` | `userId/nickname/avatarUrl` |
| MV | `type=1004` | `resp.result.mvs[n]` | `id/name/cover/artistName/playCount/duration` |
| 歌词 | `GET /search/lyric` | `resp.data.resources[n]` | `song.name/song.ar[].name/song.al.picUrl/matchedLyric` |
| 电台 | `type=1009` | `resp.result.djRadios[n]` | `id/name/picUrl/programCount` |
| 视频 | `type=1014` | `resp.result.videos[n]` | `vid/title/coverUrl/creator.nickname/durationms` |
| 声音 | `type=2000` | `resp.result.djprograms[n]` | `id/name/mainSong.al.picUrl/dj.nickname/duration` |
| 建议 | `/search/suggest/mobile` | `resp.data` | `suggests[].keyword` |
| 热搜 | `/search/hot/detail` | `resp.data[n]` | `searchWord/score` |

### 2.1.15 播放页（F-06/F-07/F-10/F-11）

| 呈现 | 接口 | 块 | 键 | 转换 |
|---|---|---|---|---|
| 歌名/歌手/封面/时长 | 列表自带或 `/song/detail?ids=` | `resp.songs[n]` | `name/ar[].name/al.picUrl/dt` | 同 Track |
| 播放地址 | `/song/url/v1?id=&level=` | `resp.data[0]` | `url` / `level` / `size` | 空 url = 无版权 |
| 歌词（逐字） | `/lyric/new?id=` | `resp.yrc` | `lyric` | 解析 `[mm:ss.xxx]字(ms)` |
| 歌词（回退） | 同上 | `resp.lrc` | `lyric` | `[mm:ss.xx]行` |
| 翻译 | 同上 | `resp.tlyric` | `lyric` | 与主歌词按时间对齐 |
| 喜欢态 | `/likelist?uid=` | `resp.ids[]` | — | 是否包含当前 songId |
| 喜欢操作 | `/like?id=&like=` | `resp.code` | — | 200 成功 |
| 音质档位 | 本地 `Settings` | — | `quality_level` | 默认 `exhigh` |

### 2.1.16 我的页 / 收藏（F-31/F-33）

| 呈现 | 接口 | 块 | 键 |
|---|---|---|---|
| 用户昵称/头像 | `/login/status` | `resp.data.profile` | `nickname/avatarUrl/userId/vipType` |
| 用户详情 | `/user/detail?uid=` | `resp.profile` | `nickname/avatarUrl/level` |
| 我创建/收藏歌单 | `/user/playlist?uid=` | `resp.playlist[n]` | `id/name/coverImgUrl/trackCount/creator.userId` |
| 我喜欢的 MV | `/mv/sublist` | `resp.data[n]` | `vid/title/coverUrl` |
| 我喜欢的专辑 | `/album/sublist` | `resp.data[n]` | `id/name/picUrl/artist.name` |
| 我喜欢的歌手 | `/artist/sublist` | `resp.data[n]` | `id/name/picUrl` |
| 我收藏的电台 | `/dj/sublist` | `resp.djRadios[n]` | `id/name/picUrl` |
| 签到态 | 本地 `SignInStore`（`uid:yyyy-MM-dd`） | — | — |
| 签到 | `/daily_signin?type=0` | `resp.code` | — |

### 2.1.17 下载管理（F-29）

| 呈现 | 数据来源 | 字段 | 说明 |
|---|---|---|---|
| 标题 | `DownloadStore.DownloadItem.name` | String | 下载时写入 |
| 副标题（音频） | `artist` + `quality` | String | 「周杰伦 · 极高」 |
| 副标题（视频） | `kind=video` + `artist` | String | 「视频 · 播主 · 大小」 |
| 大小 | `sizeBytes` | Long | `MB` 一位小数 |
| 封面 | `coverUrl` | String? | 视频为按 id 补的封面 |
| 播放 | `uri` | String | 本地文件 MediaStore uri |

### 2.1.18 登录 / API 配置（F-37）

| 呈现 | 接口 | 块 | 键 |
|---|---|---|---|
| 二维码 | `/login/qr/key` | `resp.data` | `unikey` |
| 二维码图 | `/login/qr/create?key=&qrimg=true` | `resp.data` | `qrurl/qrimg` |
| 扫码状态 | `/login/qr/check?key=` | `resp` | `code`（800 过期/801 待扫/802 待确认/803 成功）、`cookie`、`message` |
| 手机验证码 | `/login/cellphone?phone=&captcha=` | `resp` | `code`、`cookie` |
| 登录态 | `/login/status` | `resp.data.profile` | `nickname/avatarUrl` |
| API 地址 | 本地 `SharedPreferences(mmusic_api)` | key `api_base` | String |

---


### 2.1.19 新歌速递地区（F-38）

接口：`GET /top/song?type=&limit=100`

| 呈现位置 | 呈现字段 | 块 | 键 | 类型 | 转换 |
|---|---|---|---|---|---|
| 地区 chips | type 参数 | 本地常量 | — | — | 全部 0 / 华语 7 / 欧美 96 / 日本 8 / 韩国 16 |
| 列表行 | 歌曲 id | `resp.data[n]` | `id` | Long | — |
| 列表行 | 歌名 | 同上 | `name` | String | — |
| 列表行 | 歌手 | 同上 | `artists[].name` | String | 多歌手 `/` 连接（`Track` 兼容 `artists`） |
| 列表行 | 封面 | 同上 | `album.picUrl` | String? | `http→https` |
| 列表行 | 时长 | 同上 | `duration` | Long(ms) | `m:ss` |
| 标题 | 数量 | `resp.data` | size | Int | 「新歌速递 N」 |

### 2.1.20 相关推荐页（F-39）

| tab | 接口 | 块 | 键 | 呈现 |
|---|---|---|---|---|
| 推荐节目 | `GET /program/recommend?limit&offset` | `resp.programs[n]` | `id/name/mainSong.al.picUrl/dj.nickname` | 行卡片；点条目整类入队 |
| 推荐MV | `GET /personalized/mv` | `resp.result[n]` | `id/name/picUrl/artistName/duration` | 行卡片；点条目整类进播放页 |
| 推荐歌单 | `GET /personalized?limit=30` | `resp.result[n]` | `id/name/picUrl/playCount` | 行卡片；点进歌单 |
| 推荐新音乐 | `GET /personalized/newsong?limit=30` | `resp.result[n]` | `song.id/song.name/song.artists[].name/song.album.picUrl` | 行卡片；点条目整类入队 |
| 推荐电台 | `GET /personalized/djprogram` | `resp.result[n]` | `id/name/picUrl/copywriter/program.mainSong` | 行卡片；点条目整类入队（必须取 `program.mainSong`） |

### 2.1.21 排行榜扩展（F-40/F-41）

| 页面 | 接口 | 块 | 键 | 转换 |
|---|---|---|---|---|
| MV 排行 | `GET /top/mv?area=&limit=&offset=` | `resp.data[n]` | `id/name/cover/artistName/playCount` | area：内地/港台/欧美/日本/韩国，缺省全部 |
| 歌手榜 | `GET /toplist/artist?type=` | `resp.list.artists[n]` | `id/name/picUrl/musicSize/albumSize` | type：1 华语/2 欧美/3 韩国/4 日本 |

### 2.1.22 播放/下载地址解析（F-48）

接口：`GET /song/url/v1?id=&level=`（音质降级链），兜底 `GET /song/url/match?id=`

| 呈现位置 | 呈现字段 | 块 | 键 | 类型 | 转换 |
|---|---|---|---|---|---|
| 播放/下载地址 | 音频直链 | `resp.data[0]` | `url` | String? | 空则换下一档；非空做 `cleanUrl`（去 `?` 参数、http→https） |
| 地址可用性 | 文件大小 | 同上 | `size` | Long | 传给 `RemoteMediaCheck` 兜底；HEAD 拿不到大小才用 |
| 是否试听 | 试听信息 | 同上 | `freeTrialInfo` | Object? | 非空 = 30 秒试听；**跳过**，不下载不校验，走 match |
| 降级档位 | 实际音质 | 同上 | `br` | Long | 仅日志/调试；实际档位由请求的 level 决定 |
| 全曲兜底 | 音频直链 | `resp`（match） | `data` / `proxyUrl` | String? | 优先 data；`code != 200`（失败为 500 + `data:[]`）判失败 |
| 校验结果 | 大小/时长 | 本地 | `RemoteMediaCheck` | — | HEAD→Range→size→MMR；content-type 为 HTML/JSON/XML 或 <20KB 判坏 |

## 2.2 接口语义与坑（字段之外）

| 主题 | 规则/原因 |
|---|---|
| 视频 id 两套 | 纯数字 = MV id（`/mv/*`）；32 位 hex = 视频 vid（`/video/*`）。混用会「参数错误」或评论数 0（L-81/L-86） |
| `/video/group` 失效 | 当前部署 `datas:null`；客户端用 `/cloudsearch?type=1014` 兜底，关键词表：现场→现场、翻唱→cover、舞蹈→舞蹈版、听BGM→BGM、MV→MV、生活→生活、游戏→game music、ACG音乐→二次元、最佳饭制→粉丝自制 |
| 评论最热/最新 | 扫描最新 1000 条后本地排序分页；页长恒等于 limit，回复并入父评论避免 offset 漂移 |
| 电台订阅态 | 详情接口的 `subscribed` 不可靠，统一用 `/dj/sublist` 判定（L-73） |
| 电台节目排序 | `asc=false` 最新在前；`asc=true` 最老在前；分页参数 `limit/offset` |
| 歌词的 yrc | `/lyric/new` 的 `yrc.lyric` 是逐字时间轴；写入文件时存自定义标签 `YRC`，标准字段仍写 `lrc` |
| 推荐电台必须取 program.mainSong | `/personalized/djprogram` 的条目主歌在 `program.mainSong` 里，只取顶层 `id` 会导致点击无音频可播 |
| MV 排行 area | `/top/mv` 的 `area` 传中文（内地/港台/欧美/日本/韩国），不传为全部 |
| 新歌速递 type | `/top/song?type=` 0/7/96/8/16；与 `/personalized/newsong` 不是同一数据源 |
| 音频直链 | `*.music.126.net` 可能返回 http；`RemoteMediaCheck.cleanUrl()` 统一升为 https（网络配置已全局 cleartext=false，不再有任何明文域名白名单）；`/song/url/v1` 失败按音质降级链重试 |
| 30 秒试听 | `freeTrialInfo` 非空 = 只给试听片段（start/end，常见 0–30）。试听没有意义：跳过该档位，走 `/song/url/match` 换全曲（R-256） |
| match 失败形态 | `/song/url/match` 失败返回 `code:500`、`data:[]`；成功 `code:200` + `data` 字符串。仅 200 才可用（R-257） |
| 地址有效期 | CDN 地址约 20 分钟过期（v1 `expi=1200`）；过期后 403 `auth failed - expired url`、body 238B。**R-605（1.00.020）**：`TrackUrlCache.TTL_MS = 15 分钟`（留 5 分钟余量）；`TrackResolver.resolve` 读取前检查 TTL，过期返回 null 重新解析；`Playback.onPlayerError` 重试前 `resolver.invalidate(songId)`（仅 `isNetease`）→ 403/过期错误可自愈（重试 2 次、间隔 2s）；切音质 / 清除缓存 仍 `clear()` |
| 去参可用性 | 剥掉 `?` 后的 Netease（m7/m8/m701/m801）与 Kuwo 地址实测仍 200，且大小一致；视频必须保留 `wsSecret/wsTime` 签名 |
| 服务端缓存 | 相同 URL 缓存 2 分钟；刷新请求加 `&timestamp=<ms>` 绕过 |
| 图片尺寸 | 任意图片 URL 加 `?param=200y200` 控制尺寸；统一 `http→https` |
| 未登录 | 需登录接口返回 301/400；客户端区分「网络异常」与「明确未登录」（L-03） |
| 空 vs 失败 | 搜索空结果返回 `code=200` + 空列表 → UI「没有找到相关影视」；`result==null` →「搜索失败」并保留旧结果；`code≠200` 有 message 用 message，空则「搜索失败」（`MovieSearchScreen.kt:88-111,199-211`）；不得共用同一文案 |


---

## 9. 影视 / 弹幕接口（0.9.245+）

| 用途 | 接口 | 关键字段 |
|---|---|---|
| 影视列表 | `GET /index.php/ajax/data?mid=1&limit=&page=&tid=` | `list[].vod_id/name/pic/year/area/remarks/actor/class/blurb` |
| 影视详情/播放 | `GET /api.php/provide/vod/?ac=detail&ids=` | `vod_play_from`/`vod_play_url`；`$$$` 多源、`#` 分集、`$` 名称/URL |
| 演员作品 | `GET /index.php/vod/search/actor/{name}.html` + `provide/vod` | 作品 id/标题/海报 |
| 弹幕列表 | `GET /index.php/user/danmaku_list?vod_id=&episode=&from_ms=&to_ms=&after_id=&limit=` | `version`、`data[].id/time_ms/text` |
| 弹幕发送 | `POST /index.php/user/danmaku_send` | `vod_id/episode/time_ms/text`；需 mMusic 登录 |

`ac=list&t=` 站点返回 500，影视列表不要用它。


## 演员资料/别名（0.9.291–0.9.307）

- App 只请求 `actor_image?name=`；服务器先本地 actor_name/alias，再 Wikidata zh/en 候选、P18、代理 Commons。
- Wikidata 无结果/无图时 TMDB 兜底：头像、简介、生日、出生地、别名、IMDb。
- 回写 `mac_actor`：actor_pic/actor_alias/生日/性别/身高/体重/血型/出生地/国籍/学校/Imdb/简介。
- 分类优先用 Wikidata `P27` 国家 QID，`actor_area` 文本只做兜底；港台先于中国判断。
- `actor_types` 从 `mac_actor` 真实统计；`actor_discover`/`actor_missing` 供后台脚本使用；失败不建空演员。


## 影视分类筛选（0.9.294）

- `user/vod_filter`：tid/class/area/year/lang/letter/by/order/page/limit；返回 total/pagecount/filters/list。
- 列表 3 列 `MoviePosterCard`；分类树 `MovieCategories`。
- 年份 1900..2040 固定倒序；地区/语言别名清洗。


### 影视首页 2026-12-26 增补（R-612/R-613/R-614，1.01.006）

- `user/vod_filter` 增可选 `level`（如 `9` / `1,5,9` / `5`，数字 1..9 → `vod_level IN`；不传行为不变）；响应 `list[].type_name`（服务端按 type_id 从 Type 缓存补）并保留 `vod_level`。
- `by=hits_month`：`ORDER BY vod_hits_month DESC, vod_time DESC, vod_id DESC`（第二/第三键）；并加 `vod_pic LIKE '%doubanio%'`（月榜只取可用豆瓣图）。其它 by 不加这两条约束。
- 首页 `MovieHomeSpec`（`MovieRepository.kt`）：轮播 `level=9` 8 条；最新热播 `level=1,5,9` 取 16 露 12；副标题 `level=5` 6 条；电影预告 `tid=1` 16；8 个分类主 16（ajax/data limit=20→take16）+ 月榜 10（`by=hits_month`）；最新影片全站 16；`MovieItem.typeName` 取 `type.type_name`（缺省 `type_name`），标签使用 typeName。
- 实测依据：`docs/MOVIE-HOME-DATA-DEF.md`、`docs/MACCMS-MOVIE-HOME-LEVEL-FILTER.md`。


## 0.9.398 增量：本地补标签与播放页接口边界

- **本地听书回写**：`ListenApi.trackMeta(trackId)` 用公开 XHR 取章节元数据，不取播放地址：
  - 首选 `GET https://www.ximalaya.com/mobile-playpage/track/v3/baseInfo/<毫秒时间戳>?device=web&trackId=<id>&trackQualityLevel=1`
  - 首选失败退回 `GET https://mobile.ximalaya.com/mobile-playpage/track/v3/baseInfo/<秒级时间戳>?device=web&trackId=<id>`
  - 解析 `ret=0`、`trackInfo.title`、`trackInfo.nickname`、`trackInfo.coverLarge|Middle|Small`、`albumInfo.title`、`albumInfo.albumId`、`albumInfo.coverLarge`；封面统一补 `https://imagev2.xmcdn.com`。
  - **UA 约束**：使用默认现代移动 UA；实测旧 `Chrome/103` 桌面 UA 会返回 `ret=1001`。该请求带 `Referer=https://www.ximalaya.com/sound/<id>`，不依赖旧 PHP、不发送 cookie 给旧服务。
- **本地音乐回写**：仍使用既有网易 `/song/detail`、歌词与封面接口；按 `_<neteaseId>` 找歌，不改变字段 mapping。
- **播放页歌词按钮**：第五个动作是 `Icons.Outlined.Lyrics`，切换 `showLyrics`；文案 `歌词/关闭歌词`，不新增接口。
- **本地文件格式**：SAF/MediaStore 支持 mp3/flac/m4a/mp4/m4v；MP4/M4A 的 `©lyr` 读取与写入走 mp4parser，不新增网络接口。
- 本文其余音乐/影视字段基线不变；听书完整接口映射见 `DESIGN-LISTEN.md`。
