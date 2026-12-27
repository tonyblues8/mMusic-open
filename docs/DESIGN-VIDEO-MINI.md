# 影视视频页 / 悬浮小窗架构（0.9.346 定稿）

> 状态：**已落地并验收**。本文架构自 0.9.346 定稿并保持；本文件设计基线 **0.10.000**（当前发布状态见 `docs/DOC-INDEX.md`：公开 1.00.013）（0.9.416 实现；视频公共层未改；影视 HLS 广告过滤在媒体源/parser 层）；此前 0.9.404。
> 本文是影视播放层与小窗的唯一设计依据；改动前先读第 6 节「失败方案历史」，别重走老路。

## 1. 用户确认的最终需求

1. 视频播放页由两层组成：视频渲染层 + 文字/图片内容层。
2. 全屏只是视频状态，不是独立页面，由视频控件进入/退出。
3. 悬浮小窗：
   - 只有播放/暂停、关闭两个按钮，没有全屏按钮；
   - 点击视频画面恢复播放页（非全屏）；
   - 暂停不关闭；只有关闭才释放播放器。
4. 播放页无返回按钮（0.9.345 起：标题行收藏左侧恢复了返回按钮，见 R-381）。
5. 小窗只在归属模块 tab 显示（普通影视=影视 tab，Z家视频=Z家 tab）；切到其他 tab 隐藏并暂停，回到归属 tab 恢复；R-588 共享策略。
6. 切回归属视频模块恢复：返回栈、当前页面/滚动、全屏状态、悬浮状态、暂停状态；不自动播放、不重新加载。
7. 音频 tab 同样恢复页面；音视频切换先暂停当前模块。
8. （0.9.341+）小窗：贴底部导航顶部居右、可拖动、上甩贴顶右、下甩回默认、皮肤边框、位置跨重启记忆。

## 2. 最终架构

```text
AppRoot (BoxWithConstraints)
  ├─ CoverBackdrop                        背景（普通页面）
  ├─ VideoSurfaceLayer                    zIndex 1：全 App 唯一 TextureView
  ├─ 内容层 Box（Scaffold 内边距）         zIndex 2（小窗时 0）
  │    └─ 固定 5 个 tab 槽位（key(tabRoot)）→ 每个 tab 的返回栈
  ├─ MoviePlayerScreen 层                 zIndex 1.8（小窗/被覆盖时 -1）
  │    └─ 由 AppRoot 的 playerRoute 驱动，**不属于任何 tab 的返回栈**
  └─ MovieMiniOverlay                     zIndex 3：边框/按钮/手势
```

**0.9.348 起的关键模型**：播放器是独立的一层，不是栈里的一个 Route。
- `playerRoute`：当前影视播放器（页面/小窗共用同一个 composition）；
- `playerCoverCount`：播放页之上又压了几层（点「相关演员」等）——>0 时播放器层让位，弹回来自动恢复；
- 列表页返回 / 系统返回只弹 tab 栈，**不会**动 playerRoute；
- 关闭只有两条路：切走影视 tab（隐藏+暂停，回来恢复）或点小窗关闭按钮（释放）。

铁律：

- 一个 ExoPlayer（`VideoSession` 单例 + owner token）；
- 一个视频 Surface（TextureView），页面不创建/持有 PlayerView；
- 小窗/全屏只改 `VideoLayoutState` 的 `mode + bounds`；
- 隐藏页面不留可见/可触摸的原生 Surface。

## 3. 关键实现

### 3.1 VideoLayoutState

```kotlin
data class VideoLayout(
    val mode: VideoLayoutMode,      // HIDDEN / PAGE / MINI / FULLSCREEN
    val bounds: Rect,               // px，Compose 根坐标
    val isPaused: Boolean,
    val suspendedMode: VideoLayoutMode,  // 切 tab 前记住的模式
)
val dragOffset: MutableState<Offset>     // 拖动中的实时位移（绘制阶段读，不触发重组）
```

- 视频页只上报自己的 16:9 占位框（`boundsInRoot()`），Surface 自己移动到该矩形；
- `suspendVideo()` 记住模式并隐藏；`resumeVideo()` 恢复模式（挂在别的 tab 时页面再上报也只会更新 bounds，不会把画面点亮）；
- 小窗 `moveMini()` 只在 MINI 模式下生效。

### 3.2 层与 zIndex

| 层 | zIndex | 作用 |
|---|---|---|
| 背景 CoverBackdrop | 0 | 普通页面氛围底 |
| 内容层（tab 栈） | 2 · MINI 时 0 | 页面内容 |
| VideoSurfaceLayer | PAGE/FULLSCREEN **2.5** · MINI 2 · HIDDEN 0 | 唯一视频画面 |
| 播放器层（playerRoute） | **2.8**（隐藏/小窗时 -1） | 播放页内容与控件 |
| MovieMiniOverlay | 3 | 边框、按钮、手势 |

**层级铁律（0.9.349 血的教训）**：
- 播放器层必须与内容层**同级**（都是外层 Box 的兄弟），**不能嵌在内容层内部**——容器自身的 zIndex 会整体抬升/压低，子层之间比大小没有意义，会出现「视频盖住播放页、列表内容透出来」；
- 视频层必须在内容层**之上**（否则播放页的透明占位露出的是下面的列表页），但在播放器层**之下**（否则控件被视频盖住、触摸被吞）。

### 3.3 小窗手势（0.9.343 定型）

- **手势层固定不动**：`pointerInput` 挂在当前 `bounds` 上，拖动中不移动；只有里面的视觉层与视频层用 `Modifier.offset` 移动。
  （若手势层自己跟着动，Compose 会把指针位移反向补偿：手指 650px 只量到 231px，窗口必然拖在后面 —— L-154）
- **甩动判定**（纯函数 `decideFling`，有单测）：平均速度 = 总位移 / 手势时长 ≥ 1300px/s、距离 ≥ 屏高 8%、手势 ≤ 500ms，三条同时满足才吸附。
  - 上甩 → 顶部居右（避状态栏）；下甩 → 默认位置（贴底部导航顶部居右）。
- 形状：**圆角矩形 12dp**（`MINI_CORNER`，视频层 `clip(RoundedCornerShape(12.dp))` 与按钮层边框共用同一常量，边才不错位）。
- 按钮：24dp 自绘圆（不能用 `IconButton`，它强制 48dp 最小点击区会把暗色圆撑出小窗）；
  **播放/暂停在左上角、关闭在左下角**（各距边 6dp），其余区域点击=恢复播放页。
- 边框：亮色 `#4A4A4A`、暗色白色 90%，`border(1.5dp, RoundedCornerShape(12.dp))` 画在小窗层上。

### 3.4 位置持久化（0.9.346）

- 记在 `Settings.movieMiniX/Y`，存**容器宽高的 0..1 比例**（不是像素），换分辨率/横竖屏不会跑出屏幕；
- 每次拖动/甩动落定（`finish()`）写入；下次最小化时优先用它，越界自动钳回；
- 未拖动过（-1）→ 用默认右下角。

### 3.5 MediaSession（0.9.346）

- 视频 `MediaSession` **只在归属视频模块（影视 / Z家）激活时存在**：`remember(exo, tabActive)`，非激活返回 null 并 release；
- 切回重建新 session（新 id）；只有音乐 Session 活着时才 `Playback.stopAudioSessionForVideo()`，避免来回切 tab 反复 stop/start 音乐服务；
- 验证：`dumpsys media_session` 在影视 tab 显示 `movie-*` 持有媒体键，切音乐后消失。

### 3.6 播放页控件（0.9.345）

- 圆形控件竖屏 46dp，全屏 64dp（图标 23/32dp，文字 15/21sp，间距 8/14dp）；
- 横滑快进/快退提示上移（竖屏 -62dp / 全屏 -92dp），位于控件行上方；
- 标题行：收藏星标左侧是返回按钮。

## 4. 验收

见 `projects/mMusic/TEST_REPORT_2026-12-14.md` 与 `projects/mMusic/test-report/0.9.340~0.9.346/`：

- 小窗出现/拖动/甩动吸附/恢复/暂停不关闭/关闭释放；
- 切 tab 隐藏并暂停、切回恢复且不自动播放；
- 切皮肤后小窗仍在、边框随皮肤变化；
- 位置跨重启记忆；
- MediaSession 归属正确。

## 5. 已知代价

- 隐藏的播放页永远保留 composition（内存略高，换来切 tab 不重载）；
- 拖动中移动的是**实时画面**（不做静态帧）：拖影只能靠「位移精确」消除，真机若仍有 1 帧级拖影属正常；
- 小窗位置持久化了，但**播放会话不跨进程恢复**（进程被杀后从「继续观看」进入）。

## 6. 失败方案历史（不要再走）

| 版本 | 方案 | 失败现象 | 根因 |
|---|---|---|---|
| 0.9.318 | Compose 透明覆盖层 | 小窗不能播放、拖动只动按钮、触摸穿透、恢复后重载 | Surface 与 Compose 触摸层级不一致；页面仍持有播放器 |
| 0.9.331 | WindowManager `TYPE_APPLICATION_PANEL` | 小窗显示时下层页面触摸被锁、画面黑屏 | 子窗口非模态行为不可靠；切 tab 后会话分离 |
| 0.9.339 | PopupWindow 小窗 + 最小化 pop 路由 | 触摸/按钮/恢复不稳定，用户评价“几乎不可用” | 第二窗口 + 销毁页面组合 |
| 0.9.342 前 | 拖动时用 `graphicsLayer` 平移视频层 | 画面重影、拖在后面 | AndroidView 图层变换滞后 + 指针坐标被自身位移补偿 |
| 0.9.342 | 抓 `TextureView.getBitmap()` 静态帧 / 拖动时暂停 | 黑图 / 黑屏 | 本结构下 getBitmap 恒返回全黑；暂停后纹理不出帧 |
| 0.9.340 | 渲染循环「当前 tab 最后添加」/「按已有栈排序」 | 切 tab 播放页被销毁重建；首次访问新 tab 白屏 | 兄弟顺序变化会销毁 composition（L-148/L-150/L-156） |

## 7. 不可再犯

- 不用 PopupWindow / WindowManager 子窗口 / 第二个播放器做应用内小窗；
- 不靠透明 Compose 全屏层做小窗；
- 不让页面创建/释放 ExoPlayer；
- 最小化不销毁播放页 composition；
- 拖动类手势，**接手势的节点和移动的内容必须是两个节点**；
- 新系统镜像上先跑一条最小仪器化用例（API 37 的 Espresso 已崩，L-158）。

## 0.9.399 增量（我的影视收藏调用的入口）

- 影视播放页仍由共享 `MoviePlayerScreen` 承担页面层、共享 `VideoSurfaceLayer` 承担唯一画面层；不新增播放器/PlayerView。
- “我的→我喜欢的影视”以及 Mine 更多页同样调用 `openMoviePlayer`；`playerShown` 在 0.9.399 通过 `shouldShowMoviePlayer` 允许影视 tab 与 Mine 收藏入口（R-493），0.9.400 起进一步去掉 tab 依赖、只按打开/最小化/遮挡状态显示。画面由共享 Surface 层渲染，控件/选集/简介在共享 `MoviePlayerScreen` 内。
- 旧规则“小窗只在归属模块 tab”不因本入口改变；本次只解决从 Mine 进入的完整播放页共享，不新增小窗入口。

## 0.9.401–0.9.404 增量：首帧封面 + 旋转加载

- 共享 `VideoSurfaceLayer` 在 `onRenderedFirstFrame` 前显示当前 `MediaItem` 的 artwork 封面，并叠加 34dp `CircularProgressIndicator`；首帧回调后两者一起隐藏。
- `onMediaItemTransition` 时重置 `firstFrameReady` 并更新 `artworkUrl`；切集/换源重新显示封面。
- 封面/加载层必须位于共享 TextureView 之上、控件层之下；`VideoSurfaceHost` 的暂停重贴纹理 `seekTo` 只作为兜底，不再作为首帧主方案。
- 0.9.404 已由用户真机测试确认；后续实现调整必须保留“首帧前封面+加载、首帧后隐藏、seek 仅兜底”。

## 0.9.405 增量：暂停久置/锁屏后的会话与首帧恢复（R-509）

- `MoviePlayerScreen` 在 `ON_RESUME` 重新 `claimVideo`，避免 `PlaybackService` 被系统回收后无 MediaSession。
- `VideoSurfaceHost` 在回前台时重绑 `TextureView`；暂停状态下把 `firstFrameReady` 置回 false 并 `seekTo(currentPosition)`，先显示封面/加载再由新首帧撤掉，避免黑屏。
- 播放按钮：若 `playbackState=IDLE` 先 `prepare()`；若 `playWhenReady=true` 但仍未 playing，先 `pause()` 再重绑纹理并 `play()`。
- 暂停 ≥30s（`elapsedRealtime` 差 `>=30000L`）后点击播放：**普通 Maccms** 重新取影视详情、同 `sourceIndex`（越界取首源）、episode clamp、`playSource(…, resumePos)`；刷新失败则原位 prepare/seek/play。**Z家直链** 不取详情，直接原位恢复（`MoviePlayerScreen.kt:1049-1095`）。

## 0.9.406 增量：锁屏下一首 / 影视锁屏海报 / 本地视频锁屏封面（R-510 补充、R-512、R-513）

- **音乐 MV/视频队列（R-512）**：`Playback` 的 `MediaSession` 播放器改用 `ForwardingPlayer`，始终暴露 `SEEK_TO_NEXT/PREVIOUS` 等命令并转给 `Playback.next()/previous()`；ExoPlayer 仍只挂当前一个 MV item，队列推进继续由 `Playback` 在 `STATE_ENDED` 解析下一支。videoMode 下 `pauseAtEndOfMediaItems=false`，关闭连续播放时由 listener 停止。锁屏因此出现下一首并可在锁屏切换。
- **影视锁屏海报（R-513，R-584 已改）**：`MoviePlayerScreen` 按豆瓣 Referer/UA 下载 `shownItem.pic`，**只写当前集**的 `MediaItem.artworkData`（R-584/D-166 禁止给整队列每集都写；切集/换源后对当前集重放）；`PlaybackService` 对影视 owner 优先使用 `artworkData`，系统锁屏不再因防盗链海报 URI 显示默认图标。
- **本地视频锁屏封面（R-510 补充）**：`Playback.decodeArt` 支持 `file://`，本地标签补全后主动刷新 legacy metadata；本地队列 `MediaItem` 同时写 `artworkUri`；缓存键与列表一致，避免上一首 `lastArtBitmap` 残留。
