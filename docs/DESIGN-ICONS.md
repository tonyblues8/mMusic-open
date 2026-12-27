# 图标一致性审计（R-487，0.9.398）
> 本模块设计状态（当前发布状态见 `docs/DOC-INDEX.md`）：0.9.398 落地；0.10.000 完整发布（0.9.416 实现）无改动。

> 目标：同一语义的操作在全 App 用同一图标；不允许音乐/听书/影视/MV 各自选不同形状。
> 本次只统一用户可见的 Material 默认图标；用户皮肤包通过 `SkinIcon` 槽位覆盖的图标仍以皮肤为准。

## 规范

| 语义 | 统一图标 | 说明 |
|---|---|---|
| 喜欢 / 收藏（操作） | `Favorite`（已选）/ `FavoriteBorder`（未选） | 音乐歌曲/专辑/歌单、听书专辑、MV 点赞、MV/视频收藏、影视收藏统一为心形 |
| 我的收藏 / 收藏入口 | `FavoriteBorder` | 影视首页「我的收藏」、听书首页「收藏」均为心形，不再用星标/书签 |
| 下载 | `Download` | 播放页、MiniPlayer、专辑/队列下载全部、MV 下载 |
| 搜索 | `Search` | 音乐/听书/影视/搜索页 |
| 排行榜 | `EmojiEvents` | 音乐首页顶部/快捷入口、听书首页 |
| 歌单（集合） | `QueueMusic` | 音乐顶部与快捷入口；播放队列仍用 `PlaylistPlay` 表示“当前队列” |
| 歌星 | `Mic` | 音乐顶部与快捷入口 |
| 曲风 | `MusicNote` | 音乐顶部与快捷入口 |
| 分类（浏览） | `Category` | 听书首页「分类」与影视首页「分类浏览」统一 |
| 频道（喜马拉雅） | `Podcasts` | 听书专属数据形态，非音乐电台 |
| 电台（网易） | `Radio` | 音乐专属数据形态 |
| 演员 | `Person` | 影视演员浏览/演员 Tab；与「歌星」的 Mic 按业务角色区分 |
| 历史 | `History` | 影视观看历史；音乐“最近”仍由既有入口承载 |
| 播放队列 | `PlaylistPlay` | PlayerScreen 队列按钮；不与「歌单」入口混用 |
| 播放/暂停/上下首 | `PlayArrow`/`Pause`/`SkipNext`/`SkipPrevious` | 已有共享播放控件，不新增近似图标 |
| 播放页歌词 | `Icons.Outlined.Lyrics` | 音乐 `SongInfoRow` 第 5 个动作；点击切同一播放页的 `showLyrics` 面板（不是新页面），`contentDescription`「歌词」/「关闭歌词」，选中 tint=secondary（R-488 已修复回调） |
| 播放页评论/专辑/下载 | `ChatBubbleOutline`/`Album`/`Download` | 评论与下载与全局一致；专辑图标仅在曲目有专辑 id 时出现 |
| 播放页 MV/音乐百科/音质/伴奏/复制地址 | `SmartDisplay`/`MenuBook`/`HighQuality`/`Mic`/`ContentCopy` | 顺序见 `DESIGN-PLAYBACK.md` §17；均为实际动作，不允许空回调 |

### 出现条件 / 状态（R-597 补全；`PlayerScreen.kt:1704-1828`）

| 动作 | 出现条件 | 状态 | contentDescription |
|---|---|---|---|
| 喜欢 | 可喜欢对象存在 | `Favorite` / `FavoriteBorder` | 「喜欢」/「取消喜欢」 |
| 专辑 | `albumId>0` 且非直连 | — | 「专辑」 |
| 下载 | `canDownload` | — | 「下载」 |
| 歌词 | 音乐（非听书、非直连） | `showLyrics` true/false | 「歌词」/「关闭歌词」 |
| 播放 MV | `hasMv` | — | 「播放MV」 |
| 章节 | `hasChapters` | — | 「章节」 |
| 复制地址 | `onCopyUrl != null` | — | 「复制播放地址」 |
| 评论 | — | — | 「评论」 |

## 本次发现与修正

1. **收藏形状不一致（用户指出）**
   - 影视首页「我的收藏」与影视播放页收藏：`Star` → `Favorite`/`FavoriteBorder`。
   - 听书首页「收藏」入口：`BookmarkBorder` → `FavoriteBorder`。
   - MV/视频收藏：`Bookmark`/`BookmarkBorder` → `Favorite`/`FavoriteBorder`。
   - 音乐 Player、MiniPlayer、歌单页、听书 Player/MiniPlayer 原已有心形，保持不变。
2. **音乐首页图标体系混用**
   - 顶部新增的排行榜/歌单/歌星/曲风/搜索使用 Material 图标；下方 8 宫格原使用 emoji（🏆📀🎤🎵…），同一动作两套图标。
   - 8 宫格改为 Material 图标：排行榜 `EmojiEvents`、歌单 `QueueMusic`、歌星 `Mic`、曲风 `MusicNote`、精品 `AutoAwesome`、电台 `Radio`、私人FM `Headphones`、本地 `Folder`；前四个与顶部一致。
3. **分类入口不一致**
   - 影视首页「分类浏览」`Apps` → `Category`，与听书首页「分类」统一。
4. **保留的刻意差异**
   - 「歌星」`Mic` 与「演员」`Person`：分属音乐/影视两种角色，不强行混用。
   - 「歌单」`QueueMusic` 与播放队列 `PlaylistPlay`：前者是内容集合，后者是当前播放队列。
   - 听书「频道」`Podcasts` 与音乐「电台」`Radio`：数据源与业务形态不同。
   - 用户皮肤包若覆盖 `player-favorite`/`mini-favorite`/`movie-favorite`/`mv-favorite` 槽位，以包内图标为准；默认回退图标已统一为心形。

## 涉及文件

- `ui/home/HomeScreen.kt`（顶部图标、8 宫格 Material 图标）
- `ui/movie/MovieHomeScreen.kt`（收藏入口、分类入口）
- `ui/movie/MoviePlayerScreen.kt`（两种收藏按钮）
- `ui/mv/MvScreen.kt`（视频收藏）
- `ui/listen/ListenHomeScreen.kt`（收藏入口）
- 既有心形：`ui/player/PlayerScreen.kt`、`ui/player/MiniPlayer.kt`、`ui/playlist/PlaylistScreen.kt`、`ui/listen/**`
- 音乐首页头部与快捷入口同一套：`HomeScreen.kt` 的 `QuickEntry` 列表与 `HomeTopBar`

## 验证

- 模拟器 0.9.398 debug：音乐首页标题「音乐」+ 排行榜/歌单/歌星/曲风/搜索图标，8 宫格为 Material 图标；听书首页收藏为心形；影视首页收藏为心形、分类为 `Category`。截图：`01-music-header-quick-grid.png`、`02-listen-home-heart.png`、`03-movie-home-heart-category.png`、`04-mine-listen-movie-favorites.png`、`05-music-player-lyrics-button.png`。
- 全 UI 源码检索（可重跑）：`grep -rn "Icons.Default.Star\|Icons.Default.Bookmark\|Icons.Default.BookmarkBorder" app/src/main/java --include=*.kt` 必须 0 行（2026-12-23 实跑 0 行）。
- 相关 R-485 的「我喜欢的评书/影视」入口见 `TEST_REPORT_2026-12-18-0.9.398-...md`。
