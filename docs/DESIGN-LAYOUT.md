# mMusic Layout 1.0（2026-12-13；设计基线 0.10.000（当前发布状态见 `docs/DOC-INDEX.md`），0.9.416 实现；此前 0.9.404）

> 目标：功能继续增加前，先固定导航、顶栏、间距、栅格、卡片和状态页规则，避免每页一套样式。
> 当前落地（2026-12-23 grep）：`posterColumns()` 已用于影视 4 页 + 听书 8 页（`ListenAnchorAlbumsScreen/ListenCategoryScreen/ListenChannelAlbumsScreen/ListenChannelHome/ListenLibraryScreen/ListenNewAlbumsScreen/ListenRankScreen/ListenSearchScreen`）；**未接入：音乐歌单/专辑/歌手网格、MV 网格**。

## 1. 用户已确认的决策

1. 底部 **5 个 tab 保留**，为未来模块预留，不再增加第 6 个；
2. 影视首页 **5 个图标保留**，统一缩到 **40dp**，不再增加；
3. 海报网格：手机 **3 列**，平板 **4 列**，大屏 **5 列**。

## 2. 全局壳

```text
状态栏
页面内容
迷你播放条（有播放时）
底部 5 tab
```

- 一级页显示底部 tab；
- 二级页隐藏底部 tab，只保留返回栏；
- 播放页/MV 全屏隐藏 tab 与迷你播放条；
- 键盘弹出隐藏底栏；
- 内容区底部 padding 由壳统一处理，不让页面自己猜。

当前 `AppRoot` 已实现底栏/迷你播放条/键盘隐藏；后续抽 `AppScaffold` 时保持行为不变。

## 2.1 模块隔离

各子模块的界面不能把另一个模块的常驻 UI 带进来。

已确认规则：

- 影视模块（首页/分类/搜索/收藏/演员/历史/播放）**不显示音乐迷你播放条**；
- 音乐播放状态仍在后台继续，回到音乐模块页面（首页/歌单/本地等）再显示迷你播放条；我的主页/账号/设置（MINE）不显示（R-434，用户选 A）；
- 我的模块（我的主页/设置/账号页，`Route.module == MINE`）不显示音乐迷你播放条；我的里的音乐内容页（本地音乐/播放历史/歌单/我喜欢的音乐/下载等，`Route.module == MUSIC`）仍显示；Z家模块只显示直连音频条（`route.module == ZJIA && track.isDirect`）；听书条看 `route.isListenScreen`（页面 module 是 OTHER）；`MOVIE/MINE` 不显示；OTHER 的本体页不显示；
- 页面归属模块统一由 `Route.module`（`AppModule` 穷尽映射）判定，不再用逐页 `isMovieModule` 这类临时排除；
- 影视模块只保留自己的内容 + 底部 5 tab；
- 反向也成立：影视播放控件不进入音乐页面。

代码：`Route.module`（`AppModule.MUSIC/MOVIE/MINE/ZJIA/OTHER`，穷尽 `when`）+ `AppScaffold.kt:44-77` 的 `showAudioMiniHere = when(route.module){ MUSIC->!isDirectTrack; ZJIA->isDirectTrack; else->false }` + `MiniWindowPolicy.showAudioMini/showListenMini`。R-435 另把影视播放页滚动状态按片 id 重置（`remember(item.id) { LazyListState() }`）。

### 音视频切换

- 从音乐/听书/Z家 切到「影视」：先 `Playback.pauseForVideo()` 暂停音乐（0.9.344 起的 tab 命名）；
- 进入影视播放页：再次确保音乐暂停，不抢音频焦点；
- 影视播放页释放音乐 Session/Service/通知，再创建自己的 `MediaSession`；媒体项带电影名/剧集名/海报，锁屏显示影视而不是音乐；
- 退出影视不自动恢复音乐播放，避免后台串音。

## 3. 三种顶栏

### 一级页

```text
页面标题                         最多 5 个图标
```

影视首页固定：

```text
收藏 / 历史 / 全部演员 / 分类 / 搜索
```

每个 IconButton 40dp，不新增图标。

### 二级页

```text
返回   标题                     右侧动作
```

统一 `AppTopBar`，不重复写 Row。

### 播放页

```text
视频
片名........................ 返回 收藏
```

标题单行省略；全屏保留右上浮层。

## 4. 间距 tokens

代码：`app/src/main/java/cn/mmusic/app/ui/theme/Dimens.kt`

| Token | 值 | 用途 |
|---|---|---|
| `PageHorizontal` | 16dp | 页面左右边距 |
| `SectionGap` | 24dp | 大区块之间 |
| `CardGap` | 10dp | 横滑卡片间距 |
| `GridGap` | 12dp | 网格横纵间距 |
| `HeaderIcon` | 40dp | 顶栏图标点击区 |
| `PosterRadius` | 10dp | 海报圆角 |
| `CardRadius` | 12dp | 普通卡片圆角 |
| `ContentBottom` | 24dp | 列表底部留白 |

## 5. 响应式栅格

代码：`posterColumns()`

```text
< 600dp   3 列
600–839   4 列
>= 840    5 列
```

已接入（`grep -rl posterColumns app/src/main/java` 13 文件）：

- 影视：分类页、搜索页、我的影视收藏、全部演员；
- 听书：搜索、分类、频道专辑、频道首页、我的听书、新人必听、排行榜、主播专辑（8 页）。

未接入：音乐歌单/专辑/歌手网格、MV 网格。

## 6. 页面模板

只允许 5 种：

1. **Feed**：Hero + 横滑区块 + 3×N 网格 + 榜单；
2. **Grid**：筛选 chips + 网格 + 分页；
3. **Detail**：头图 + 标题/元信息 + 操作 + 内容；
4. **Player**：媒体区 + 标题栏 + 控制 + 内容；
5. **Settings/Form**：分组列表 + 开关/输入/按钮。

新页面先归类，再填模板，不重新发明布局。

## 7. 卡片

```text
PosterCard   2:3  影视/歌单
VideoCard    16:9 MV/视频
PersonCard   1:1  演员
ListRow           歌曲/设置/选集
```

统一规则：

- 标题 1 行省略；
- 副标题 1 行省略；
- tag 最多 3–4 个；
- 不在卡片里放完整简介；
- 点击区域不小于 40dp，优先 48dp。

## 8. 状态页

```text
Loading  骨架/居中进度
Empty    图标 + 一句说明 + 可选操作
Error    原因 + 重试
End      没有更多
```

状态机：首次无数据且请求中 → `Loading`；成功且 0 条 → `Empty`；失败 → `Error`（必有重试，点击 → `Loading` 且只重发失败请求）；有数据且尾页空 → `End`。同一帧只显示一种，优先级 `空 > 错误 > Loading`；各状态文案见 `DESIGN.md §1.5`。证据：mock 空/失败/尾页各一次，断言 4 态互斥。

## 8.1 回归教训

- 新增 MediaSession 必须设置唯一 ID；影视播放页要做点击冒烟。

## 9. 落地进度

- [x] Layout tokens；
- [x] 影视首页图标 40dp；
- [x] 影视分类/搜索/收藏/演员响应式列数；
- [x] 抽 `AppScaffold` 统一底栏 + 迷你播放条 + insets；
- [x] `SectionHeader` / `AppStateView` 基础组件；影视收藏/演员错误态已接；
- [ ] 迁移音乐旧页面；
- [ ] 平板/横屏适配回归。


## 10. Tab 状态保持（0.9.315）

- 每个 tab 保存自己的整条返回栈 `tabBackStacks`；
- 切换 tab 只切换可见栈，非当前 tab 的页面保留 composition（alpha=0）；
- 恢复页面不重新请求/不回到根页；
- 影视释放音乐 Service 后，回音乐继续原列表需 `ensureServiceRunning()` 重建 Session。


## 11. 多 Tab 保留的触摸层级（0.9.316）

- 非当前 tab 的栈先渲染；
- 当前 tab 的栈最后渲染并 `zIndex(1f)`；
- 隐藏栈 `alpha=0` 且 pointerInput 只用于屏蔽自身，不得覆盖当前栈；
- 回归：切换 tab 后必须能滑动/点击，不能只看页面是否显示。


## 12. 过滤标签滚动隐藏（0.9.396 / R-471）

- 顶部过滤标签（FilterChip 行、分类/榜单 Tab、评论排序等）在内容上划时隐藏、下划时显示；标题栏与底部导航不隐藏。
- 共享实现：`ui/components/ScrollHide.kt` 的 `FilterBarScrollState` / `HideOnScrollFilterBar`；滚动容器加 `Modifier.nestedScroll(state.nestedScrollConnection)`，过滤行用 `AnimatedVisibility` 收缩高度。
- Compose `onPostScroll` 的 `consumed.y`：手指上划（内容向下滚动）为负，下划为正；隐藏/显示方向以此为准（L-48、`FilterBarScrollStateTest`）。
- 覆盖：音乐推荐/新歌/全部MV/歌单分类/歌手榜/歌手列表/扩展栏目/搜索、听书分类/频道/频道专辑/榜单/我的听书、播客分类、电台榜单、评论排序。各页不得自行复制手势逻辑。

## 13. 本地播放列表目录与删除全部（0.9.397 / R-475）

- “补全标签”是 SAF 目录授权写音频内嵌标签（R-253），**不是**本地播放列表目录；二者入口必须分开。
- 本地音乐页顶部新增独立“添加本地文件夹”：选择目录后按 MediaStore `RELATIVE_PATH` 递归筛选并**替换**本地播放列表；新增“删除全部播放列表”：只清空目录选择，不删除设备文件，清空本地续播；删除后可重新选目录重建。
- 目录来源状态（all/dir/empty）持久化在 `LocalPlaylistDirStore`；首次未操作时保持旧行为 all，删除后为 empty，可选本机存储/Downloads raw 目录；暂不支持云盘 provider。
- 顶部同时保留“补全标签”；5 个图标在 1080px 宽设备可完整显示，仪器化断言三个入口节点存在。


## 14. 音乐首页头部、我的页收藏入口与图标统一（0.9.398 / R-485–R-488）

- **音乐首页头部**：与听书顶部同构——`headlineSmall` 标题“音乐”在左，右侧 40dp `IconButton` 依次为排行榜 `EmojiEvents`、歌单 `QueueMusic`、歌星 `Mic`、曲风 `MusicNote`、搜索 `Search`；移除昵称问候和副标题。头部 padding 与听书顶栏一致（start 18dp/end 2dp/top 10dp/bottom 4dp）。
- **音乐 8 宫格**：保留 8 个入口，但全部改 Material 图标（排行榜/歌单/歌星/曲风/精品 `AutoAwesome`/电台 `Radio`/私人FM `Headphones`/本地 `Folder`），前四项与顶部一致，禁止再混用 emoji。
- **我的页收藏入口**：在“我收藏的电台”之后追加“我喜欢的评书”“我喜欢的影视”，沿用 `SectionHeader + 3 列 6 宫格 + 更多 + 空态`；分别来自 `ListenFavoritesStore.albums` 与 `MovieFavoriteStore.favorites`，卡片点击进专辑/影视，更多进我的听书/影视收藏。
- **图标语义统一**：喜欢/收藏操作与入口一律心形 `Favorite/FavoriteBorder`；分类浏览 `Category`（听书/影视）；保留歌星 Mic/演员 Person、歌单 QueueMusic/播放队列 PlaylistPlay、听书频道 Podcasts/音乐电台 Radio 的业务区分。默认 UI 不再出现 Star/Bookmark 收藏图标；皮肤槽位仍可覆盖。
- **播放页歌词按钮**：音乐 `SongInfoRow` 第五个图标是 `Lyrics`；点击切 `showLyrics` 并显示“关闭歌词”，是 0.9.398 修复 (R-488)，不改变布局 tokens。动作顺序/条件见 `DESIGN-PLAYBACK.md` §17。

## 15. 固定 Header、分类过滤与我的影视共享组件（0.9.399 / R-491–R-494 / 执行闸门）

- **根页固定 Header**：音乐首页、影视首页、听书首页的标题/动作行固定在滚动容器外（`Column` 骨架）；不得作为 `LazyColumn` 普通 item 跟内容滚走。Mine 是用户明确例外（继续原页内 header）。Mine 的“我喜欢的影视”点击进共享影视播放页，不改 Mine header。
- **影视分类过滤条**：`MovieCategoryScreen` 的分类 root、子类、类型/地区/年份/语言、排序行统一包在 `HideOnScrollFilterBar`；`LazyVerticalGrid` 接 `nestedScroll(filterBar.nestedScrollConnection)`。上划隐藏、下划显示，标题“影视分类”和数据条/网格继续可操作。新增筛选行必须沿用同一组件。
- **我的影视收藏封面**：`MineScreen` 的“我喜欢的影视”必须用 `MoviePosterCard`/`MovieCover`（带 Douban `Referer`/`User-Agent`），不能走通用 `AppCover`/`CoverCard`（Douban 无 Referer 返回 418，会误回退 App logo）；3 列 6 宫格。
- **影视播放页共享**：Mine 收藏、Mine 更多页与影视各入口统一调用 `openMoviePlayer` → 唯一 `MoviePlayerScreen`。`playerShown` 使用 `shouldShowMoviePlayer(playerOpen, minimized, coverCount)`（0.9.400 起不再看 tab）；`MoviePlayerScreen.tabActive` 继续用 `moviePlayerTabActive` 独立管 MediaSession。不得在 Mine/收藏页另建 PlayerView/ExoPlayer，也不能只让共享 `VideoSurfaceLayer` 透出画面而隐藏控件页面。
- **执行闸门（R-494）**：同类“固定/统一/共用组件”需求必须同时交付：①组件契约（唯一组件/禁止路径）②所有入口矩阵 ③真实数据/滚动/控件验收；`python3 scripts/check_ui_contracts.py` 退出码 0（2026-12-25 实跑 331 项），新增组件变更必须同步更新该守卫（文档不写死项数）。
- **0.9.399 验收**：音乐/影视滚动后 header 节点位置不变；影视分类上划只保留固定标题栏、下划恢复标签；真实收藏数据封面显示；Mine 点击收藏进带播放/暂停、返回、收藏、选集、简介的共享影视播放页；JVM 新增 `MoviePlayerVisibilityTest`。

### 15.1 七项执行合同（R-494/R-496）

| 项 | 必须做到 |
|---|---|
| 组件契约 | 根页 header 只能由固定页面骨架提供且在滚动容器外；影视播放入口只走 `openMoviePlayer`/`MoviePlayerScreen`；影视封面只走 `MovieCover`/`MoviePosterCard`；过滤标签只走 `HideOnScrollFilterBar` |
| 入口矩阵 | Movie tab、Mine 收藏、更多页等全部入口都必须列出并复用同一播放页；`shouldShowMoviePlayer` 只按打开/最小化/遮挡状态收口可见性（0.9.404），入口不得各自决定 |
| 覆盖规则 | 禁止为单页复制 Header/播放器/封面/过滤条；无法满足时先扩展共享组件，不单点再写 |
| 验收规则 | 每条 UI 要求必须有真机/模拟器截图、UiAutomator/Z 轴/节点或等价断言；固定 header 要滚动后核对；真实收藏要真实数据；播放页要见控件 |
| 改代码前检查表 | 需求 → 现有共享组件 → 所有入口 → 所有状态 → 必要真实数据测试 |
| 完成定义 | 编译、单测、入口节点出现都不够；滚动/真实数据/控件/其他模块回归至少各一条证据 |
| 正确路径默认 | 共享页面骨架、统一播放页策略、MovieCover、共享过滤条成为唯一路径；例外须先说明原因、登记决策 |

## 15.2 0.9.404：影视分类筛选弹层与头部动画

- 子分类行右侧筛选图标弹出筛选弹层，包含类型/地区/年份/语言/排序；选择或影片网格再次滚动自动关闭；子分类行继续上划隐藏/下划显示。
- 筛选四行的标签列固定 40dp，选项区独立横向滚动；年份上限 2040，客户端补足未来年份，不再截断 16 个。
- 所有模块共享的 `HideOnScrollFilterBar` 统一用 `expandVertically/shrinkVertically + fade`，高度、内容与背景同步收起/展开。
