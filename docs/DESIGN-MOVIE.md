# 影视模块设计（Maccms + mMusic）

> 基础版本 0.9.296（影视数据/接口部分仍有效）；本文件设计基线 **0.10.000**（当前发布状态见 `docs/DOC-INDEX.md`：公开 1.00.013）（0.9.416 实现；R-523：HLS 播放列表层面剔除广告 segments，最终方案）；此前 0.9.404。0.9.411–0.9.414 的运行时抓取/提前量/延后量/黑帧方案已全部移除；§9 仅作历史回溯，§10 为当前实现。服务器只读，接口变更由用户执行。皮肤背景/图标槽位等后续增量见 `HANDOFF.md`、`skinpack-schema.md`。
> **视频播放页与悬浮小窗的实现以 `docs/DESIGN-VIDEO-MINI.md` 为准（0.9.346 定稿）**，
> 本文第 4 节关于播放页控件的描述可能落后于 0.9.345（全屏控件放大、快进退提示位置、返回按钮）。

## 1. 范围

- 底部「影视」入口（原搜索 tab），顶部搜索仍走全站搜索；
- 首页 → 播放页主链路；
- 影视首页（2026-12-26 R-612/R-613 按 mxone 手机端模板整改）：轮播 8（level 9）、最新热播 12 宫格（level 1,5,9 取 16 露 12）+6 副标题（level 5）、电影预告 16 横滑、8 个分类主网格 16（2 列）+月榜 10（hits_month）、最新影片 16 横滑；完整取数定义见 `docs/MOVIE-HOME-DATA-DEF.md`。**月榜 10 条为横向滚动图片卡**（`MonthlyRank` LazyRow，含 1–10 序号 + `MoviePosterCard` 的 4 个 tag + 片名 + 演员；对齐模板 text-list-item 的 rank/remarks/year/type_name/area/actor）。
- 播放页：m3u8 HLS、源切换、选集折叠/排序、历史续播、片头/片尾、演员作品、弹幕、防熄屏。

## 2. 数据源

| 用途 | 接口 | 说明 |
|---|---|---|
| 列表 | `index.php/ajax/data?mid=1&limit=&page=&tid=` | 带封面；`provide/vod` 的 `ac=list&t=` 在站点会 500 |
| 详情/播放 | `api.php/provide/vod/?ac=detail&ids=` | `vod_play_from`/`vod_play_url`，`$$$` 多源、`#` 分集、`$` 名称/URL |
| 演员作品 | `index.php/vod/search/actor/{name}.html` + `provide/vod` 批量 | 头像用 `provide/actor?ac=list&wd=` |
| 弹幕 | `index.php/user/danmaku_list` / `danmaku_send` | 窗口 `from_ms/to_ms/after_id/limit`，manifest version |

图片：豆瓣直连 + `Referer: movie.douban.com`；其他外链走站点 `/img.php` 代理；失败用 `MovieCover` 小胶片占位。

## 3. 代码结构

- `data/movie/MovieRepository`：列表/详情/演员/解析
- `data/movie/MovieHistoryStore`：最多 50 条观看历史 + intro/outro 设置
- `data/movie/DanmakuStore`：本地兜底；`DanmakuRepository`：HTTP 窗口/发送
- `ui/movie/MovieHomeScreen`：首页 + 继续观看 + 历史入口
- `ui/movie/MoviePlayerScreen`：播放器、控件、选集排序、片头片尾、历史、演员、弹幕 Sheet
- `ui/movie/MovieHistoryScreen`：观看历史
- `ui/movie/DanmakuOverlay`：4 轨道横向滚动

## 4. 播放页行为

- 视频固定在顶部，下面滚动内容；
- 控件：深灰小圆、白字/图标；**仅当** `controlsVisible && (isPlaying||playWhenReady) && !showDanmakuPanel && !sliderDragging && !seeking && !skipDialogOpen` 时 `delay(2000)` 后隐藏；暂停常驻；缓冲中按 `playWhenReady` 计时；点击视频切换显隐（`MoviePlayerScreen.kt:1630-1640`）；
- 控件：弹 / 头 / 播放暂停 / 全屏 / 尾 / 下一集；
- 选集：4 列，默认 2 行；>1 集显示升降序；排序改变播放列表顺序，下一集/自动下一集跟随；
- 点击任一控件立即隐藏控件；
- 进度条：细轨道 + 圆点 + 彩虹渐变；
- 片头/片尾：0–300s 拖动条，全局 SharedPreferences；
- 广告过滤（0.10.000 已发布 / 0.9.416 实现，R-523 最终）：在 HLS parser 前删除媒体播放列表中的广告 segments；无运行时 seek/黑帧；默认开、设置页可关；只对有该标记的 HLS 生效；不新增播放器。
- 历史：每 5s/退出保存（`directSaveMark` 5s 节流）；重进同片按源/集/position seek；首页「继续观看」+ 历史列表；**续播规则**：自动恢复用 `VideoResumePolicy.resumeMs`（≤1s→0、duration≤0→0、距尾≤5s→0）；显式入口（继续观看/历史传 `startPositionMs>=0`）用 `explicitResumeMs`（duration 未知也信任入口位置，duration 已知仍保留尾 5s/开头 1s 保护，R-596）；`same` 分支优先用 store 最新位置；
- 防熄屏：`FLAG_KEEP_SCREEN_ON`；
- 弹幕：底部 ModalBottomSheet + imePadding，不覆盖视频；发送成功关闭；窗口加载/增量/version。

## 5. 已知限制

- `ac=list&t=` 500 → 列表仍用 `ajax/data`；
- 部分 CDN 源 403：`SOURCE_GONE`（不可重试，文案「这个片源暂时看不了」，动作「换源」）；`defaults.autoSource=true` 且有下一源 → 自动换源，最多 2 次；重试用完/不可重试且可换源才自动换；网络失败退避 800/1600/3200ms、次数 `defaults.retry`（0..5，默认 2）；`AUTH`→「登录后才能看」（`PlaybackPolicy.kt:8-70`、`PlaybackFailure.kt:19-63`）；
- 演员头像/历史多条/弹幕 Sheet 真机行为仍需逐项验收；
- 弹幕高并发压测未做。

## 6. 0.9.296 继续观看字段补齐

- 历史 Item 只有 id/name/pic/typeId；播放页详情加载后用 `shownItem` 补齐简介/演员/tag；演员优先 `detail.actor`。


## 7. 全局封面规格（0.9.296）

- 组件：`ui/movie/MoviePoster.kt`；
- 10dp 圆角，2:3 竖图 `ContentScale.Crop`；
- 左上角 8dp 内边距，竖排最多 4 个 tag：年份、类型（`type.type_name`，缺省回退 `vod_class`）、地区、备注（更新至第 x 集/HD 中字）；
- tag：黑底 58%、白字 10sp、4dp 圆角、7×3dp 内边距；
- 不叠简介；标题在封面外，13sp SemiBold 单行；标题下一行演员 10sp、单行省略；
- 首页最新热播、分类网格/横滑、演员相关影片统一使用；演员卡仍用头像+全名。

## 8. 演员头像（0.9.296）

- 优先级：Maccms `actor_pic` → Wikidata `wbsearchentities` + P18 → Commons `Special:FilePath?width=400`；
- 无图用 Person 图标；
- Commons 图片授权归原作者，公开分发前需处理署名/许可。


## 9. 分类页（0.9.296）

- 一级：电影(1)/连续剧(2)/综艺(3)/动漫(4)；
- 二级：`MovieCategories.childrenOf(parentId)`，按 mxone 模板 type 树；
- 列表：`user/vod_filter?tid=&page=&limit=30`，3 列 `MoviePosterCard`；
- 筛选：剧情/类型、地区、年份、语言、时间/人气/评分；
- 服务端 filters 返回 type_extend 完整值；App 清洗年份固定 `1900..2040`（`MovieCategoryScreen.kt:370`）、地区/语言别名；
- 首页 section「更多」-> `Route.MovieCategory(categoryId)`；
- 筛选值来自服务端 distinct 兜底；接口见 `docs/MOVIE-FILTER-BACKEND.md`。


## 10. 分类入口/搜索（0.9.296）

- 首页头部 `Apps` 图标 -> `Route.MovieCategory(1)`；
- 顶部搜索图标 -> `Route.MovieSearch`（不再走音乐搜索）；
- `MovieRepository.search`：`index.php/user/vod_search?wd=&page=&limit=30`（支持分页，`MovieRepository.kt:143-148`）；
- 搜索结果 3 列 `MoviePosterCard`，点击进播放；
- 搜索页触底分页；空结果「没有找到相关影视」，失败「搜索失败」（`MovieSearchScreen.kt:93,201`）。


## 11. 演员资料页（0.9.307）

- `MovieRepository.actorDetail(name)`：`provide/actor?ac=list&wd=` 找 actor_id，再 `ac=detail&ids=`。
- `MovieActorScreen`：头像、英文名、别名、性别/生日/身高/体重/血型/地区/出生地/学校/IMDb、简介、参演作品。
- 播放页演员区「查看 XX 的资料 ›」-> `Route.MovieActor(name)`。


## 12. 全部演员/收藏/后台资料（0.9.300–0.9.307）

- 首页 Person 图标 -> 全部演员；`provide/actor?ac=list&pg=` 分页，`t=` 地区筛选；
- 演员资料页：头像、英文名、别名、生日/身高/地区/学校/IMDb、简介、参演作品；
- 首页 Star 图标 -> 我的收藏；本机 JSON，最多 100 条，点卡按历史续播；
- 播放页标题栏：片名左、返回/收藏右；标题单行省略；
- 服务端演员资料：Wikidata → TMDB；`actor_types` 真实分类；后台 discover/repair 已冻结继续开发。


## 13. Layout 1.0 落地（0.9.308）

- 首页标题右侧 5 图标固定 40dp：收藏/历史/演员/分类/搜索；
- 分类、搜索、收藏、全部演员统一 `posterColumns()`：手机 3 列 / 平板 4 列 / 大屏 5 列；
- tokens 见 `ui/theme/Dimens.kt`，规范见 `docs/DESIGN-LAYOUT.md`。


## 14. 模块隔离（0.9.309）

- `Route.module` 覆盖影视全部路由（`AppModule.MOVIE`）；不再用 `isMovieModule` 逐页排除；
- 影视模块不显示音乐迷你播放条，避免跨模块串 UI；
- 音乐继续后台播放，回音乐模块页面恢复迷你条；我的主页/设置不显示（R-434，用户选 A：我的里的音乐内容页仍显示）。


## 15. 音视频切换/影视锁屏（0.9.310）

- 进入影视 tab：`Playback.pauseForVideo()`，音乐停，不串声；
- 影视播放页创建独立 `MediaSession`；
- `MediaItem` metadata：电影名、剧集名、海报 URI；锁屏显示影视；
- 退出播放页释放影视 Session，不自动恢复音乐。


## 16. Layout 第二阶段（0.9.311）

- `AppScaffold` 统一底栏、迷你播放条、键盘 insets；
- 影视模块隔离/全屏隐藏逻辑收在壳里；
- `AppStateView` 统一收藏空态、演员错误态。


## 17. 影视锁屏接管（0.9.314）

- 进入影视播放页：暂停音乐，释放音乐 MediaSession，停止音乐 Service/通知；
- 影视 MediaSession 唯一 ID，锁屏/媒体按钮只控制影视；
- 音乐队列保留；回音乐模块播放时 Service 重建。


## 18. Tab 返回栈/锁屏恢复（0.9.315）

- 每个底部 tab 独立返回栈，切换恢复原页面；
- 影视释放音乐 Service 后，音乐暂停恢复前重建 Service；
- 原列表继续播放时锁屏 Session 恢复，不需要换歌单。


## 0.9.398 增量（影视收藏图标与我的页入口）

- 影视首页“我的收藏”和播放页收藏（全屏/普通）图标从星标统一为心形 `Favorite`/`FavoriteBorder`；与音乐、听书、MV 收藏一致，详见 `DESIGN-ICONS.md`。
- 影视收藏流新增内存 `favorites: StateFlow`（底层仍 `mmusic_movie_favorites`）；「我的」页“我喜欢的影视”入口用同一收藏数据渲染 3×2 宫格，卡片按续播记录打开影视播放，更多进入 `MovieFavorites`。
- 影视接口、播放页结构、悬浮小窗架构不变；本文原协议/页面说明仍有效。

## 0.9.399 增量（影视首页固定 Header、分类标签滚动隐藏、我的影视收藏共享封面/播放页）

- **影视首页 Header 固定**：`MovieHomeScreen` 的“影视”标题 + 收藏/历史/演员/分类/搜索图标行移出 `LazyColumn`，固定在顶部（R-491）；内容滚动不影响该行。
- **影视分类标签**：`MovieCategoryScreen` 的 root/child/类型/地区/年份/语言/排序标签接入共享 `HideOnScrollFilterBar`；上划隐藏、下划显示（R-492），标题栏“影视分类”不隐藏；网格通过 `nestedScroll` 驱动。
- **我的影视收藏**：`MineScreen` 的“我喜欢的影视”改走 `MoviePosterCard`/`MovieCover`，使用影视模块的 Douban Referer/UA，不再复用通用 `AppCover` 回退 App logo；仍保持 3 列 6 宫格 + 更多 + 空态（R-493）。
- **共享播放页**：Mine 收藏卡片/更多页点击走 `openMoviePlayer`，仍使用唯一 `MoviePlayerScreen`；`shouldShowMoviePlayer` 允许 Movie tab 与 Mine 收藏入口，播放器层不再因根 tab 是 Mine 被隐藏；禁止另建播放器。详见 `DESIGN-LAYOUT` §15、`DESIGN-VIDEO-MINI`。

## 0.9.401–0.9.404 增量（影视分类筛选弹层、标签列固定、年份 2040）

- 分类页不再把类型/地区/年份/语言/排序全部内联；子分类行右侧筛选图标打开弹层，选择或滚动后关闭。
- 筛选弹层标签列固定 40dp，选项区独立横滑；年份范围 1900..2040，客户端补足今年后到 2040。
- 首帧/头部动画与共享层详见 `DESIGN-VIDEO-MINI.md`、`DESIGN-LAYOUT.md` §15.2。


## 9b. HLS 广告断点自动跳过（0.9.411 / R-519）— 历史方案，已被 §10b 取代

- 需求原话：「影视模块，播放视频时能否智能跳过视频中的广告时段？」；用户补充《好好生活》第20261128期 28:17–28:34 为澳门新葡京广告，且每个视频时间不同。
- 实测：第20261128期 m3u8 的 `#EXT-X-DISCONTINUITY` 时间为 0、5:59.60、6:19.23、28:17.23、28:34.60、1:00:33.52、1:00:53.15；28:17.23–28:34.60 之间的 TS 为澳门新葡京/麻将胡了广告；首尾两段（0–5:59 等）是正片排除。
- 检测：`MovieAdBreakDetector.parseAdBreaks` 累计 `#EXTINF`，把相邻 discontinuity 间隔 1–60s 的区间作为广告；`firstVariantUrl` 支持 master → 第一条变体；`MovieAdBreakRepository.fetch` 按当前集 URL 请求并缓存。
- 0.9.412：playlist 抓取必须使用 Media3 `DefaultHttpDataSource`（与播放器 UA/Referer 一致），不能另用 OkHttp；去掉 media transition 中与抓取并发的 `adBreaks` 清空。实测《牺牲2025》host `setup.ffzy-ting.com` 0.9.411 抓取卡住，0.9.412 恢复正常。
- 播放：`MoviePlayerScreen` 在当前集 URL 变化时加载广告段；进度循环 `pos ∈ [start,end)` 时 `seekTo(end)`；不硬编码集/时间/TS 名。首段 TS 文件名每集不同，但内容 MD5 一致，因此不能按文件名过滤。
- 设置：`SkipSettings.movieAdSkip` 默认开，设置页「自动跳过影视广告」可关；不新增播放器/媒体会话。
- 0.9.413：`MovieAdSkipPolicy` 预判窗口 1 秒，100ms 广告循环提前 seek；主 1 秒循环保留进度/片头/片尾。代价是广告前约 1 秒正片被切；录屏验证无广告画面。
- 0.9.414：预判 1.5 秒，目标改为广告结束 +500ms（原 endMs 1714.596 在正片关键帧 1714.600 前约 4ms，seek 会吸到广告尾关键帧）；代价广告前后约 2 秒正片被切。
- 证据：`TEST_REPORT_2026-12-20-0.9.411-MOVIE-ADS.md`；JVM 237/44 类，静态 126/126；release 28:18.97→28:35.05。


## 10b. HLS 播放列表层面剔除广告 segments（0.10.000 已发布 / 0.9.416 实现 / R-523，最终方案）

> 本节是当前实现，§9b 的运行时 seek 方案已删除；仅保留作决策/教训回溯。

- 用户指出运行时预判/延后 seek 不是根本方案；改为在 ExoPlayer 解析播放列表前过滤。
- `MovieAdPlaylistFilter`：累计 `#EXTINF`；相邻 `#EXT-X-DISCONTINUITY` 间隔 1–60s；删除广告 segments 的 `#EXTINF`+URI，删除广告开始 discontinuity，保留广告结束 discontinuity；主播放列表原样返回。
- `MovieAdHlsPlaylistParserFactory`：包装官方 `HlsPlaylistParser`，先读设置 `SkipSettings.movieAdSkip`，开启时在解析前过滤。
- `MovieMediaSourceFactory`：`.m3u8` 使用带过滤 parser 的 `HlsMediaSource`，其他用 `DefaultMediaSourceFactory`。
- `PlaybackEngines.buildVideo` 接入；`buildVideo` 仅影视使用，MV/本地视频走音频引擎。
- 移除之前所有运行时方案：`MovieAdSkipPolicy`/`MovieAdBreakRepository`/预判 100ms 循环/blackout；广告段不进入 ExoPlayer，无闪现、无黑帧、不切正片。
- 验证：JVM 239/0/6，静态 127/127；release 第20261129期时间轴 363.5s 是正片，录屏 14s 无广告；0.10.000 完整发布另加仪器化 7/0、smoke 17/0、升级回归与 CI 资产复测；证据 `TEST_REPORT_2026-12-20-0.9.416-HLS-FILTER.md`、`TEST_REPORT_2026-12-20-0.10.000-FULL.md`。
- 限制：只处理有 1–60s 成对 discontinuity 的 HLS 广告；未标记广告/预卷/其他 host 自定义标记不处理；非 HLS 不走过滤；关闭开关/仪器化/smoke 未单独验证。


## 11b. 影视海报队列性能（R-584，1.00.013）

- 普通 Maccms 影视与 Z家直链共用 `MoviePlayerScreen`；1.00.007 的 ANR 栈为 `replaceMediaItem` 遍历全部剧集导致 MediaSession 队列重复更新。
- 统一约束：`playSource` 不写逐集 artworkData；海报只应用当前集；队列重建/换集后按当前集重应用；禁止 `for (i in 0 until exo.mediaItemCount)` 式 replaceMediaItem。
- 审计 `Playback.kt` 的 replaceMediaItem 均为当前索引，无同类隐患。
- 证据：GlitchTip `MMUSIC-ANDROID-8`；`TEST_REPORT_2026-12-22-R584-MOVIE-ARTWORK.md`。

## 12b. 竖屏视频页面比例（R-585，1.00.013）

- 影视页固定 16:9 播放框对 1080x1920 竖屏视频只剩很小一条；改为读取 `VideoSize`，竖屏按比例放大播放区，高度封顶 78% 屏高；横屏仍 16:9。
- 全屏仍按共享层等比内切；悬浮窗仍为 16:9。

## 13b. 普通影视共享续播与模块归属（R-588/R-589，1.00.013）

- R-589：`MovieHistory` 增加 `durationMs`（保存/加载/合并）；普通影视与 Z家视频共用 `VideoResumePolicy`（开头 1s、时长未知、尾 5s 从头）；影视/Z家历史存储仍独立，不互写。
- R-596：显式续播（首页「继续观看」/观看历史传 `startPositionMs>=0`）走共享 `VideoResumePolicy.explicitResumeMs`：duration 未知也信任入口位置（旧影视历史 durationMs=0 不再从 0 开始）；duration 已知仍保留尾 5s/开头 1s 保护。普通影视与 Z家 共用该 policy，`ZJiaHistoryEntry.resumeMs` 的原有调用语义不变。
- R-588：影视视频小窗只在影视 tab 显示、Z家视频小窗只在 Z家 tab 显示；离开归属 tab 隐藏并暂停，回来恢复；共享 `MoviePlayerVisibility` 的 origin/suspend/resume 策略，不再只看 `Route.Movie`。

## 14. 影视首页数据与呈现（2026-12-26 R-612/R-613/R-614，1.01.006）

- 取数定义：**mxone 手机端模板**（`html/index/index.html:52` `HTML5PLUS` 分支 → `list1.html`，不是 PC `list.html`）。
  实际 `mxonest s2`：`slidenum=8, slidetj=9, hotlevel=1,5,9, hotall=all, qzslt=0, listphb=1, listphbby=hits_month, listphbname=月榜, logtype=1,2,3,4,7,8,13,25, yugaoall=1, newids=parent`。
- 轮播：`level=9` 最新 8（`MovieHomeSpec.SLIDE_*`）。最新热播：`level=1,5,9` 取 16，按手机 CSS `.module-lines-list .module-item:nth-child(n+13){display:none}` 显示 **12 宫格**；副标题 `level=5` 6 条（`HotLinks`）；电影预告 `tid=1` 16 横滑；8 个分类主网格 16（2 列）+ `hits_month` 月榜 10；最新影片 16 横滑；移除原「榜单」/每类「X预告」。
- **月榜呈现**：`MonthlyRank` = `LazyRow` 横向图片卡（不是文字列表），`MoviePosterCard` + 1–10 序号徽标；字段=片名、备注、年份、type_name、地区、演员。`MoviePoster` 4 个左上角 tag = `year / typeName / area / remarks`（`typeName` 为空回退 `vod_class`）。`MovieItem.typeName` 来自 `type.type_name` 或顶层 `type_name`。
- **排序**：`hits_month` 后按 `vod_time DESC, vod_id DESC`（用户要求第二排序按发布时间）；`vod_time` 是更新时间，不是 `vod_year`。
- **月榜图**：仅 `vod_pic LIKE '%doubanio%'`（用户定；80/80 为 douban 图）。此前 69/80 是已挂 `pic.feifeixiang.com`，img.php 代理返 200 空 body。App `img()` 对非豆瓣外链转 `/img.php?url=`，豆瓣直连。
- 代码：`MovieRepository.kt`（`MovieHomeSpec`、`movieFilterUrl`、`filter(level=)`、`typeName`）、`MovieHomeScreen.kt`（`MovieHomeData`、`MovieHomeScreen` 并发取数、`HotLinks`、`MonthlyRank`）、`MoviePoster.kt`。
- 服务端：`User.php::vod_filter`（已授权、备份、php -l）：level 过滤、type_name、**hits_month 第二排序 + douban 过滤**。
- 证据：服务端实测（level9 8 条=页面轮播 name 顺序一致；1,5,9 16 条=页面 hot id 顺序一致；level5 6 条=6 副标题链接一致；8 类月榜 80/80 douban；电影月榜 top10 与页面一致）见 `docs/MOVIE-HOME-DATA-DEF.md`；JVM 376/0/6（78 类），`MovieHomeSpecTest` 4 条。
- 截图（1.01.006，模拟器 1080×2400）：`docs/screenshots/showcase/movie_home.webp`（轮播/最新热播/6副标题）、`docs/screenshots/showcase/movie_month.webp`（电影·月榜横向图片卡+1–10序号）。
