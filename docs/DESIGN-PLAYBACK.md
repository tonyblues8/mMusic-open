# 播放系统设计：双核心 + 适配器 + 配置/皮肤/插件平台

> 状态（2026-12-22，当前公开 1.01.006 / 495；本文件架构基线 0.10.000）：设计定稿；第 12 节阶段 1–9 已实施（0.9.352–0.9.363，后续迭代到 0.9.388）。皮肤已从“仅 tokens”扩展为 `.mmskin` 整包 + 统一编辑器；当前皮肤格式以 `docs/skinpack-schema.md`、`docs/skinpack-editor-unification.md` 为准，第 8 节的 tokens-only 草案保留为早期设计记录。
> 相关：`DESIGN-COMMENTS.md`（音视频评论 R-559..R-562）、`DESIGN-CHAPTERS.md`（R-558）、`DESIGN-ZJIA.md`（R-564/R-565，含队列时长；R-566 4K 诊断）、`DESIGN-VIDEO-MINI.md`（影视视频层现状）、`DESIGN.md`、`skinpack-schema.md`、`skinpack-editor-unification.md`、`CONVENTIONS.md`、`DECISIONS.md`（D-46~D-50）。
> 决策记录：D-46 两核心+共享底座 / D-47 配置本地 JSON+设置页覆盖 / D-48 皮肤最初只做 tokens（0.9.378 起扩展为 .mmskin）/ D-49 插件先做 SourceAdapter / D-50 对外开源做平台。

## 0. 一页结论

```text
            ┌─ 配置（本地 JSON + 设置页覆盖） ── 搭建者
共享底座 ───┼─ 皮肤包（.mmskin：tokens+资源） ── 二开者
（引擎/会话/  └─ 插件（SourceAdapter → StyleAdapter）── 二开者
 仲裁/存储）
      │
      ├─ AudioCore  ── 数据适配器 ── 式样适配器
      └─ VideoCore  ── 数据适配器 ── 式样适配器
```

- **两个核心**（音频、视频）各自只做该媒体类型的策略；**共享底座**提供引擎封装、会话/仲裁、错误模型、缓存与存储。
- **性能与正确性只由核心保证**；适配器只做「数据映射」和「式样渲染」，拿不到 ExoPlayer / Surface / MediaSession。
- **三类使用者**：普通用户（零配置）、搭建者（改 JSON）、二开者（写适配器/皮肤）。
- 配置：**本地 `config.json` 为底，App 内设置页覆盖**；无配置也能跑（全默认值）。
- 皮肤：最初只做 tokens（颜色/字号/圆角/间距/图标/控件布局预设/小窗样式）；0.9.378 起已扩展为 `.mmskin` 整包（背景/字体/开屏/logo/固定图标），仍不允许写代码。
- 插件：**先做 SourceAdapter**（数据源适配器），StyleAdapter 后续版本再加；**不做动态加载代码**。

## 1. 三类使用者与承诺

| 人群 | 他们要什么 | 我们给什么 | 我们不给什么 |
|---|---|---|---|
| 普通用户 | 打开就看 | 零配置默认、人话提示、自动策略、一致性手势 | 配置项、技术词、错误码 |
| 搭建者（零技术背景） | 改几行就有一套自己的播放系统 | 本地 JSON 配置 + 模板 + 人话校验 + 设置页覆盖 | 写 Kotlin、重新编译 |
| 二开者 | 接自己的源、做自己的皮肤 | 稳定接口、SourceAdapter、tokens 皮肤包、模板工程 | 直接操作播放引擎 |

## 2. 设计原则（可检验）

### 2.1 零技术门槛（普通用户）

1. **默认路径零决策**：点封面即播；源、清晰度、倍速、连播、续播、跳过片头全部有默认值。
2. **自动代替选择**：源失效自动换下一个（最多 2 次）；网络抖动自动重试（`defaults.retry` 默认 2，退避 800/1600/3200ms）。**弱网自动降清晰度当前未实现**：`autoQuality` 只是高级 JSON 预留项、不生效（`PlaybackSettingsScreen.kt:648`），不得写成已有能力。
3. **错误只出现「人话 + 一个动作」**：
   | 内部状态 | 用户看到 |
   |---|---|
   | 加载/缓冲 | 转圈（不显示百分比/码率） |
   | 源失效（403/404） | 「这个片源暂时看不了」+【换源】 |
   | 网络中断 | 「网络不太好」+【重试】 |
   | 未登录 | 「登录后才能看」+【去登录】 |
   **禁止**把 `ERROR_CODE_*`、m3u8、缓冲、码率、源 等词展示给用户。
4. **一致性**：音乐/听书/影视/MV/未来的模块共用同一套手势语言、控件位置、小窗行为；新增模块不得自创交互。
5. **防误触可恢复**：列表返回不关小窗、全屏返回只退全屏、只有明确按钮能关闭；任何关闭都有替代入口（继续观看/历史）。
6. **高级项默认不可见**：清晰度、倍速、源选择、缓存大小、API 地址收在「我的 → 播放设置」；默认值选“最适合大多数人”的那个。
7. **触摸目标 ≥ 48dp**（可保留 24dp 视觉圆，扩大点击热区）。

### 2.2 性能与正确性只由核心保证

适配器/皮肤/插件**不得**：
- 创建第二个 ExoPlayer / 第二个 Surface / 第二个 MediaSession；
- 绕过核心重试、换源、进度、仲裁逻辑；
- 阻塞主线程做 IO / 图片解码；
- 在核心状态机之外维护“影子播放状态”。

核心提供并保证：单实例、单会话、生命周期、缓冲/预加载/缓存策略、重试/换源、进度持久化、无重组的布局级动画、离屏/后台行为。

### 2.3 适配器只做两件事

1. **数据适配器**：把业务数据映射成统一的 `Track` / `Episode`（含能力声明：是否可播、清晰度、需要登录否）。
2. **式样适配器**：把核心状态渲染成 UI（控件布局、迷你条/小窗外观、通知样式、弹幕叠层）。

## 3. 现状（2026-12-14）

| 引擎 | 实例 | 用途 | 会话 | 界面 |
|---|---|---|---|---|
| `player/Playback.kt` | 1 个 ExoPlayer（`PlaybackService` 前台服务） | 音乐、MV、本地音视频、电台、下载 | 1 个 MediaSession（`PlaybackService.kt:52`） | `PlayerScreen`/`MvScreen`/`FullscreenVideoPage`/`MiniPlayer` |
| `ui/movie/VideoSession.kt` | 1 个 ExoPlayer（UI 层） | 仅影视 | 1 个 MediaSession（`MoviePlayerScreen.kt:164`） | `MoviePlayerScreen`/`MovieMiniOverlay`/全局 TextureView |
| `ui/comment/CommentScreen.kt:550` | 临时 ExoPlayer | 评论语音条 | 无 | 评论内播放 |

已有能力（可复用进新结构）：

- 音频：音频焦点、拔耳机暂停（`Playback.kt:556-561`）、失败重试 2 次（`:646-658`）、后台/通知/锁屏、队列、断点续播、本地队列、音质切换；
- 视频：单 Surface、单实例、页面/全屏/小窗/隐藏状态机、切 tab 暂停、切回不重载、下一集、片头片尾跳过、进度保存、自动重试（无）、自动换源（无）；
- 跨模块：`pauseForVideo()`/`stopAudioSessionForVideo()`（`Playback.kt:377/1403`）、`PlaybackService.stopForVideo()`（销毁音乐会话让给视频）。
- **影视后台/锁屏是既有能力**（2026-12-14 在 0.9.351 实测）：播放中按 HOME / 熄屏后会话仍 `PLAYING`、位置继续增长（`634121 → 656936 ms`），
  `Media button session` 仍指向 `movie-*`，锁屏有媒体控制；**但没有前台服务**（音乐是 `PlaybackService`，影视是在 App 进程里的
  `MediaSession`）→ 系统回收进程时后台音频会被杀，这是迁移时要补的可靠性缺口。

主要差距（迁移要解决）：

1. 三套引擎、两套小窗、两套会话、两套手势；
2. 影视/弹幕/登录/更新地址是常量：`MovieRepository.kt:104`、`DanmakuRepository.kt:17`、`MaccmsAuthApi.kt:15`、`VideoSession.kt:29`、`UpdateChecker.kt:41`；
3. 没有配置层、没有皮肤/插件接口；
4. 错误直接展示 `errorCodeName`（`MoviePlayerScreen.kt:372`、`Playback.kt:640`）；
5. 源失效无自动换源；小窗按钮 24dp；
6. 没有统一的重试/换源/预加载策略。

## 4. 目标架构

```text
app/playback/ (共享底座，内部)
  engine/   PlaybackEngineFactory  —— Media3 创建、HTTP 头、LoadControl、缓存、错误分类
  session/  SessionManager + PlaybackArbiter —— 1 个 MediaSession、媒体键归属、音频焦点
  policy/   RetryPolicy / SourceSelector / QualityPolicy / PreloadPolicy
  store/    ProgressStore / ArtworkCache / NetworkMonitor
  api/      PlaybackBus（状态流 + 受控动作）——插件唯一可见面

AudioCore  (服务内，后台存活)          VideoCore  (前台 + 可选后台状态)
  Track 队列 / 焦点 / 通知 / 队列续播      Episode / Surface / 布局状态机 / 小窗
  数据适配器                             数据适配器
  式样适配器                             式样适配器
```

### 4.1 共享底座的原则

- **不产生第三个播放器**：只是引擎封装与策略库，两个核心各持一个引擎实例。
- **仲裁器**：同一时刻只有一个核心在发声；视频开始 → 音频暂停且可恢复；音频开始 → 视频暂停隐藏；媒体键归当前活跃者。
- **会话**：**目标态 = 一个 Session + 归属切换**（D-51）。理由：音频和视频都需要后台/锁屏/媒体键，两个会话会争“媒体按钮会话”，
  且影视当前没有前台服务、后台播放不可靠。过渡期允许「两核心各一会话 + 仲裁」，但对外接口一律走 `SessionManager`，迁移只换实现。
- **后台**：两个核心的后台能力都归共享底座（前台服务 + 通知策略）；**影视后台音频是既有能力，迁移不得回退**。
- **错误模型**：`PlaybackFailure(kind, retryable, userMessage, action)`，`kind` 至少 {NETWORK, SOURCE_GONE, AUTH, DECODE, UNKNOWN}。

## 5. AudioCore 契约（草案）

```kotlin
interface AudioCore {
    fun open(request: AudioRequest)                 // queue + startIndex + startPositionMs
    fun play(); fun pause(); fun seekTo(ms: Long); fun next(); fun previous()
    fun setSpeed(v: Float); fun setQuality(q: Quality); fun stop()
    val state: StateFlow<AudioState>                // playing/track/position/duration/buffering/failure
}
data class AudioRequest(
    val items: List<Track>, val startIndex: Int = 0, val startPositionMs: Long = 0,
    val sourceId: String, val autoNext: Boolean = true,
)
data class Track(
    val id: String, val title: String, val artist: String, val artwork: String?,
    val durationMs: Long, val uris: List<QualityUri>,   // 多清晰度/多源，核心按策略选
    val capabilities: Set<Capability> = emptySet(),      // e.g. 需要登录 / 有 MV
)
```

核心保证：前台服务、通知/锁屏、音频焦点、拔耳机暂停、自动续播、失败重试（默认 2 次，退避 800/1600/3200ms；`defaults.retry` 0..5 可配）、重试后仍失败且 `SOURCE_GONE/DECODE/UNKNOWN` 时最多自动换源 2 次（`defaults.autoSource`）、都不行给 `PlaybackFailure`（`userMessage` + `actionLabel`，5 类文案见 §2.1 表）、进度存储、音质切换。

式样适配器 `AudioStyle`：`MiniPlayer`（底部吸附）、`PlayerScreen`（播放页）、通知/锁屏样式、队列面板。

> **0.9.395 落地（R-465/R-466/R-467）**：听书不再另写播放页/队列/迷你条；音乐与听书共用 `Route.Player` → `PlayerScreen`、`PlayQueueSheet`、`MiniPlayer`，听书按 `PlayerModule.AUDIOBOOK`/`PlayerCapabilities` 显示片头片尾、评论、下载、倍速、队列、续播等；专辑页复用 `DetailHeader`/`SongRow`/`Paged*`，播放控件复用 `PlayPauseButton`/`ThinSeekBar`/`SkipControls`/`PlaybackErrorBar`。禁止再为单一模块复制第二套播放 UI；详见 `DESIGN-LISTEN.md` §6.3、C-144/C-145、D-95。

## 6. VideoCore 契约（草案）

```kotlin
interface VideoCore {
    fun open(request: VideoRequest)                // episodes + start + position
    fun play(); fun pause(); fun seekTo(ms: Long); fun nextEpisode(); fun selectEpisode(i: Int)
    fun selectSource(i: Int); fun close()          // 只有关闭才释放引擎
    val state: StateFlow<VideoState>               // mode(PAGE/FULL/MINI/HIDDEN)/playing/pos/dur/buffering/failure
}
data class VideoRequest(
    val mediaId: String, val title: String, val artwork: String?,
    val episodes: List<Episode>, val startEpisode: Int = 0, val startPositionMs: Long = 0,
    val sources: List<VideoSource>, val headers: Map<String,String> = emptyMap(),
)
data class Episode(val title: String, val uri: String)
data class VideoSource(val name: String, val episodes: List<Episode>, val priority: Int = 0)
```

核心保证（即现有 `DESIGN-VIDEO-MINI.md` 的全部状态机）：唯一 Surface、单实例、页面/全屏/小窗/隐藏、切 tab 暂停与恢复、不自动播放、关闭才释放、播放位置增长、画面变化、暂停冻结、错误重试（默认 2 次）→ 失败后 `PlaybackFailure`（含「换源」动作）、进度保存、下一集预载（阶段 8）。

式样适配器 `VideoStyle`：播放页控件布局、`MovieMiniOverlay`（圆角/按钮位置/拖拽/甩动）、全屏样式、弹幕叠层（作为式样/内容层，不进核心）。

## 6.5 锁屏 / 媒体控制（v1 契约）

**原则：同一个 Session，锁屏/通知/媒体键永远跟随当前 owner；切 owner 就换元数据与动作，Session 不变。**

| owner | 元数据 | 动作 | 动态更新 |
|---|---|---|---|
| 音频 | title=歌名；artist=**当前歌词行**（无歌词时=歌手）；album=专辑；artwork=封面 | 播放/暂停、上一首/下一首、进度拖动 | **每换一行歌词更新一次 artist**（现有 `Playback.kt:397 updateMediaMetadataLyric` + `syncLyricLine`，真机在用，**迁移不得回退**） |
| 视频 | title=片名；artist=第 N 集；artwork=海报 | 播放/暂停、进度拖动、下一集 | 切集/切源时更新 title/artist |

实现要点：

- 元数据随 owner 切换由 `SessionManager` 刷新；**离开 owner 时清掉它留下的歌词行/进度**，不能出现“视频在播、锁屏还是上一首歌的歌词”。
- 视频的 `MediaItem` 已经带 `title=片名 / artist=第N集 / artwork=海报`（`MoviePlayerScreen.playSource`），会话直接复用。
- **通知**：统一为一个媒体通知（active owner）。音频显示歌名+歌词行；视频显示片名+集数。
  - 这是后台播放可靠性所需（前台服务必须有通知），也与锁屏保持一致；
  - App 内看片时会出现这条通知，属可接受代价；若以后要“视频不发通知”，必须在阶段 6 单独评审（且仍需满足前台服务规则）。
- **后台**：影视后台音频/锁屏控制是既有能力（0.9.351 实测 PLAYING、位置增长、媒体键会话指向 `movie-*`）；
  音乐有前台服务、影视目前**没有** → 阶段 6 统一进服务，后台两方都可靠。

### 车机（Android Auto / 蓝牙 AVRCP / 车机媒体）与锁屏同源

- 车机和锁屏一样，**都读 active MediaSession 的元数据与可执行动作**；单会话设计天然满足：
  播放视频时车机/锁屏控制视频，播放音频时控制音频，歌曲时车机显示歌词（artist 字段）。
- 现状已具备：`PlaybackService` 是 `MediaSessionService`，媒体键/AVRCP/Android Auto 的“正在播放”与播放控制都能对接；
  影视的 `movie-*` 会话在播放时是 `Media button session`，车机控制落点正确（0.9.351 实测）。
- **能力边界**：当前没有 `MediaLibraryService`/`onGetLibraryRoot`，所以车机只能“看到正在播放 + 控制”，
  **不能浏览歌单/影片/选集**。
- **车机浏览已排进计划（D-54，阶段 9）**：把 `PlaybackService` 升级为 `MediaLibraryService` + `MediaLibrarySession`，
  用 SourceAdapter 生成可浏览目录树（音频优先：每日推荐/我喜欢的/最近播放/歌单…；听书接入后再加章节）。
  平台约束：Android Auto 的媒体模板是**音频**；车机自带系统（AAOS）支持驻车视频，是否把影视也放进浏览树，按目标车机再定。
  蓝牙 AVRCP 本身不支持浏览（只有元数据+控制）。
- 迁移要求：车机能力与锁屏同源，**锁屏/车机元数据与控件必须一起保持**；离开 owner 时清掉歌词行/进度，
  不能让车机显示上一方的歌词或进度。

锁屏验收（对应 `TEST_CASES.md` M-26~M-30）：

1. 视频播放中：锁屏显示片名+集数，播放/暂停可用；切集后文字更新；
2. 音频播放中：锁屏显示歌名+当前歌词行，歌词随播放滚动；
3. 切换 owner：锁屏内容跟着换，控件作用在正确的一方；
4. 后台媒体键（keyevent 85）：暂停/恢复作用在当前 owner，不误落到另一方；
5. 通知与锁屏内容一致。

## 7. 数据适配器

```kotlin
interface SourceAdapter {           // v1：随 App 编译的官方适配器
    val id: String                  // "maccms" / "netease" / "local" / ...
    val mediaKind: MediaKind        // AUDIO / VIDEO
    suspend fun load(config: SourceConfig): SourceContent
}
data class SourceContent(val items: List<GenericItem>, val capabilities: Capabilities)
```

已确定的第一批适配器：

| 适配器 | 媒体 | 数据源 |
|---|---|---|
| `MaccmsSource` | VIDEO | `config.movie.baseUrl`（替代 `MovieRepository.BASE`） |
| `NeteaseSource` | AUDIO | `config.music.apiBase`（替代 `ApiConfig` 默认/设置页） |
| `MvSource` | VIDEO | 音乐侧 MV 数据（迁到 VideoCore 后） |
| `LocalSource` | AUDIO/VIDEO | 本地媒体扫描 |
| `DanmakuSource`（特性层） | VIDEO 附加 | `config.danmaku.baseUrl` |

## 8. 皮肤：早期 v1 tokens 草案（当前已扩展为 `.mmskin`）

> **当前实现（0.9.386）**：皮肤 = 内置 default/warm/midnight 或 `.mmskin` 包（`files/skinpacks/<id>/`）；包内可带颜色/版式 tokens（包内 `skin.json`，可选）和背景/字体/开屏/logo/32 图标槽位；设置 → 我的皮肤统一编辑器，资源与颜色/版式一次保存，取消丢弃；同包替换资源带 mtime+size 缓存刷新；JPG/JPEG 选图自动处理并预览；本地/官方列表可收起展开；0.9.386 直接包 logo/logo-dark JPG/JPEG 加载、背景 GIF 校验拒绝。旧独立 `files/skin.json`/`SkinStore` 和旧 JSON 导入导出已在 0.9.384 删除。皮肤仍不能写代码或改行为。格式/资源/限制见 [`skinpack-schema.md`](skinpack-schema.md)，实施见 [`skinpack-editor-unification.md`](skinpack-editor-unification.md)。下面的 `skin/` 目录与 JSON 是 0.9.365 前的早期 tokens 草案，**不是当前格式**。

```text
skin/
  skin.json     tokens + 预设名
  assets/       图片/字体（可选）
```

`skin.json`（草案）：

```json
{
  "name": "dark-red",
  "colors": { "primary": "#E8453C", "background": "#0E0E0E", "surface": "#141414" },
  "radius": { "card": 10, "miniWindow": 12, "button": 24 },
  "typography": { "title": "titleMedium", "body": "bodyMedium" },
  "icons": { "tabHome": "music-note", "tabVideo": "movie" },
  "presets": { "miniWindow": "floating-bottom-right", "controls": "video-default" }
}
```

- 皮肤只能取 tokens 能表达的值；**不能改变行为**（来源、策略、会话）。
- 缺省 token 回落到内置默认；未知 token 忽略并记一条日志（不崩溃）。
- 皮肤选择在当前设置页「我的皮肤」里，配置里也可写 `"theme": "dark-red"`（当前值是皮肤包 id）。

## 9. 配置层（D-47）

### 9.1 取值优先级

```text
内置默认值  <  本地 config.json  <  App 内设置页绑定值（仅覆盖用户手动改过的键）
```

- 设置页只写「覆盖项」到偏好存储（如 `mmusic_overrides`），未覆盖的键继续用文件/默认；
- 「恢复默认」= 清空覆盖项；
- 解析失败 → 不崩溃，用「默认 + 已校验的部分」，并在设置页用**人话**提示（例：「第 12 行 sources.movie.baseUrl 不是网址」）。

### 9.2 `config.json`（v1 草案）

```json
{
  "version": 1,
  "site": { "movie": { "baseUrl": "https://your-maccms.example", "referer": true },
            "danmaku": { "baseUrl": "https://your-maccms.example" },
            "updateUrl": "" },
  "music": { "apiBase": "https://your-netease-api.example" },
  "modules": ["music", "movie"],
  "defaults": { "autoSource": true, "autoQuality": true, "autoNext": true,
                "resume": true, "skipIntro": true, "retry": 2, "speed": 1.0 },
  "theme": "default"
}
```

- 文件位置：App 专属目录 `files/config.json`（路径显示在设置页，可导出/导入）；
- 支持「导入配置」（系统文件选择器）与「导出当前配置」；
- 给模板：`music-only` / `movie-only` / `music+movie` / `audiobook`，每种一张最小配置；
- 校验：未知键警告（不失败）、类型错误报错（人话 + 行号/键路径）、缺失键用默认。

### 9.3 搭建者路径（文档 + 界面）

1. 复制模板 → 改 `baseUrl`/`apiBase`/`modules` → 导入 App；
2. 首次启动只需填（或扫）一个地址；
3. 设置页显示「当前配置来源：模板 movie-only + 覆盖 2 项」。

## 10. 插件（D-49）

v1：**只做 SourceAdapter**，形态为「随 App 编译的模块 + 配置启用」：

```json
{ "plugins": [ { "id": "my-maccms", "type": "source", "enabled": true,
                 "params": { "baseUrl": "https://my.example" } } ] }
```

- **不做动态下载代码**（安全/崩溃/版本面过大）；后续如做，需单独评审。
- 插件失败隔离：适配器抛错/超时 → 核心给 `PlaybackFailure`（人话），不影响其它源与核心。
- 版本策略：`SourceAdapter` 接口带 `apiVersion`；只增不删；弃用至少保留 2 个 minor 版本。
- v2 再做 `StyleAdapter`（允许自定义播放页/小窗的渲染，但不能拿引擎）。

## 11. 开源与平台化

- License 保持 MIT；仓库对外公开（具体时间由用户决定）；
- 新增：`docs/CONTRIBUTING-PLUGINS.md`、模板工程、`docs/config-schema.md`、示例皮肤；
- 兼容承诺：`SourceAdapter` v1 接口在 1.x 内不破坏；配置 schema 带 `version`，新版本必须能读旧版本；
- 安全：不在配置里放账号密码（cookie 仍走安全存储）；插件不得把用户数据外发（文档写明）。

## 12. 迁移路线与验收

| 阶段 | 内容 | 风险 | 验收 |
|---|---|---|---|
| 0 | 本文档定稿 | 无 | 用户确认 |
| 1 | ✅ **配置层**（0.9.352；0.9.365 起 `defaults.continuousPlayback` 统一 autoNext/resume/skipIntro）：抽出硬编码 BASE/Referer/UPDATE_URL 到 `AppConfig`（文件+设置页覆盖）；schema/校验/模板/导入导出 | 低 | 配置校验单测 11 条；导入非法配置→不写入+人话提示；导入无效 baseUrl→影视首页请求改走新地址（实测空白）；删除文件→回内置默认；无配置仍可跑 |
| 2 | ✅ **评论语音并入音频核心**（0.9.353）：新增 `player/VoicePreview`（音频核心内的懒加载预览通道），UI 不再创建 ExoPlayer | 低 | 实测：点语音→音乐 PAUSED、UI 显示「暂停语音/语音 0:02」；再点→音乐 PLAYING；离开评论页→自动恢复；换语音保留恢复标记 |
| 3 | ✅ **共享底座（第一批）**（0.9.354）+ 第二批公共抽象（0.9.365 / 0.9.369）：`playback/PlaybackEngines` + `PlaybackFailure`；R-429 统一续播接口 `data/resume/ResumeStore`+`ResumeRepository`；R-430 共享 `PlaybackErrorBar` / `PlaybackSpeed`+`SpeedDialog` / `PlayPauseButton` / `ThinSeekBar` / `PlayerCapabilities` 能力表 | 中 | 实测 403 源显示「这个片源暂时看不了」+「重试」；点重试回到 BUFFERING；冒烟 15/15、verify_data 0 失败、JVM 44 条；Session/Policy/Store 分别并入阶段 6/8 |
| 4 | ✅ **已完成**：4a（0.9.355）`VideoOwner` + `Playback.playerFlow` + 归属选引擎 + `hide(owner)`；4b-1（0.9.356）`FullscreenVideoPage` 改用共享画面层 + `MusicVideoOverlay`；4b-2（0.9.357）`MvScreen` 竖滑改用共享画面层：**音乐侧画面层放到内容层之下**（黑底 1.8/视频 1.9/内容 2），MV 控件留在内容层不用搬家；`zoom` 模式（竖屏裁切、横屏内切）；按路由 `Mv/ArtistMv/VideoPlay/Player(全屏)` 显示 | 中 | 实测：MV 视频出画面、控件可见可点、点画面暂停/播放、竖滑换支、MV 全屏进出、返回首页无残留、无 FATAL；冒烟 15/15 |
| 5 | ✅ **统一小窗框架**（0.9.358）：`playback/mini/`（`MiniWindowPolicy` + 甩动/钳制几何 + `FloatingMiniWindow` 手势宿主 + 通用位置持久化）；**DOCKED**（音频 `MiniPlayer`，贴底栏）与 **FLOATING**（影视 `MovieMiniOverlay`，拖拽/甩动/吸附/记忆）两种式样共用策略与几何 | 中 | 实测：影视小窗拖动/上甩吸附到顶/点画面恢复/关闭；音乐小播放条在列表页正常；小窗矩阵 M-05~M-11 逻辑未变；冒烟 15/15、JVM 58 条 |
| 6 | ✅ **单会话 + 归属切换**（0.9.360）：`PlaybackService` 是唯一会话宿主（id=`mmusic`）；`PlaybackOwnership`（AUDIO/VIDEO）+ `MediaSession.setPlayer` 切换；影视不再销毁音乐会话（只暂停）；通知/锁屏/媒体键跟随 owner；歌词元数据只在音频 owner 刷新；6a 的 `VideoPlaybackService` 移除 | 高 | 6b 已验证：无音乐时影视=单会话 PLAYING + 前景通知（片名+集数）+ 关闭后会话释放；有音乐时切到影视→会话仍 `mmusic`、退出后回到音频 owner（PAUSED，通知回到歌曲）。**待真机验证**：锁屏/蓝牙/车机/切模块时媒体键归属；`smoke` 15/15 |
| 7 | ✅ **SourceAdapter 插件 + 皮肤 tokens**（0.9.361，皮肤第一步 0.9.365）：插件/适配器同前；第一步皮肤：外置 `files/skin.json`（颜色 tokens，导入/导出/删除）+ 内置三套 + 设置统一入口；第二步（0.9.366）：版式 tokens（字号缩放/圆角/间距/小窗样式）+ `LocalSkinLayout` + 缩放 Typography + Shapes；**后续 R-441（0.9.378–0.9.381）扩展为 .mmskin 整包/官方包/制作器，R-447（0.9.384）统一编辑器并删除旧单文件，R-448/449/450（0.9.385）缓存/JPG/预览/列表收起，0.9.386 直包 logo JPG 加载/背景 GIF 拒绝** | 中 | 实测：插件覆盖/禁用回退；皮肤切换；0.9.365 自定义颜色→删除回默认；0.9.366 版式 tokens 解析/回退/缩放/圆角映射单测；0.9.385 见 TEST_REPORT_2026-12-17；旧单文件皮肤已不兼容 |
| 8 | ✅ **重试/换源/预载/缓存/指标**（0.9.362）：`PlaybackPolicy`（纯策略：网络重试退避→换源→放弃）、影视播放页接入（自动重试/换源+提示、resume 开关）、ExoPlayer 下一集预载（20s）、`PlaybackCache`（SimpleCache LRU，`cache.maxMb`）、`PlaybackMetrics`（首帧/重缓冲，设置页展示）、`CacheDataSource` 缓存失败退回直连 | 中 | 实测：飞行模式断网 → 自动重试后「网络不太好 + 重试」；恢复网络点重试 → PLAYING；设置页首帧 5872ms / 缓存 21MB → 清除 0MB；单测 98 条；403/重试/换源与首帧/重缓冲指标已验证；**弱网自动降清晰度未实现**（`autoQuality` 预留） |
| 9 | ✅ **车机浏览**（0.9.363，修复 0.9.364）：`PlaybackService` → `MediaLibraryService` + `MediaLibrarySession`（仍是唯一会话 `mmusic`）；`LibraryTree`（root→`node:netease/maccms/mv`，音频优先）+ `LibraryCallback`（children 由 SourceRegistry、搜索=maccms+网易云、`onAddMediaItems` 解析 URL：TrackResolver/影视第一集/MV）；`automotive_app_desc` 声明 | 中高 | 仪器化测试通过：`MediaBrowser` 连服务 → root children=`[node:netease, node:maccms, node:mv]`；音乐节点 10 条；选歌 → 解析出真实 mp3 URL → STATE_READY。**车机实机（Android Auto/AAOS）仍需人工验收** |

## 13. 测试策略（承接已有教训）

- 核心：JVM 单测（状态机、重试/换源/仲裁策略、错误分类）；
- 适配器：**数据映射**测试（界面值 = API 字段，沿用 `verify_data.py` 思路）；
- 界面：场景矩阵（状态×动作×入口，见 `TEST_CASES.md`「影视播放器场景矩阵」）+ 多轮 + 时间维度 + 像素断言（`verify_playback.py`）；
- 配置：优先级（默认<文件<覆盖）、非法值人话提示、模板可解析；
- 皮肤：缺 token 回退默认；`.mmskin` 资源/图标/背景/字体/开屏校验与设备 E2E 见 `projects/mMusic/TEST_CASES.md` 的 0.9.378–0.9.388；旧单文件皮肤已在 0.9.384 删除；
- 插件：失败隔离、禁用后回退官方源；
- 零技术门槛验收：错误文案无技术词、触摸目标 ≥48dp、默认路径无必需选择。

## 14. 未决问题

1. ~~会话最终是「两核心各一会话 + 仲裁」还是「单会话 + 归属切换」~~ → **已定：单会话 + 归属切换**（D-51，2026-12-14；因影视也要后台/锁屏）。
   过渡期可先按「两会话 + 仲裁」实现，但必须经 `SessionManager` 抽象；
2. 配置是否需要远端 URL（便于发布模板）——先不做，只本地文件；
3. ~~皮肤是否允许放字体/图片资源~~ → **已定并实施**：0.9.378 起允许 `.mmskin` 的字体/图片资源，0.9.384 统一编辑器；当前格式见 `skinpack-schema.md`；
4. 对外开源的仓库切换时间（当前 repository 私有）。

## 15. 模块会话与 tab 切换（0.9.397 / R-478/R-481）

- **统一入口**：`AppRoot.switchTab` 是所有底部 tab 的唯一入口；目标与当前根不一致时先暂停当前模块；进入/离开影视仍由 `pauseForVideo`/`VideoSession` 负责暂停与 suspend；同一 tab 点击不重复暂停。
- **模块会话**：`Playback` 保留最近一次音频会话（`music`/`listen`），包含在线队列或本地队列、当前条目、毫秒进度、`resumeContextKey`、显式连续/重复模式，以及听书下一页 loader。切换音频模块时先 `saveCurrentModuleSession()` 再 `restoreModuleSession(target)`；恢复为暂停态，不自动出声，不新建 ExoPlayer/MediaSession。
- **边界**：会话只在当前进程内存中保留；影视切换、MV 的视频模式不参与音频会话；`listenLoadMore` 闭包随听书会话一起保存以继续按页追加。

## 16. 本地续播（0.9.397 / R-476）

- `playLocalQueue` 设置 `resumeContextKey`；ticker 150ms、`snapshotTicks % 33 == 0`（≈4.95s）时，以及暂停、切歌、seek 时，通过 `saveLocalResumePosition()` 写 `ResumeRepository`（条目+毫秒进度）；本地列表按保存标题匹配条目，并把 `startPositionMs` 传入 `playLocalQueue`。
- 本地与在线列表共用 `ResumeRepository`；换目录/删除全部播放列表时清掉旧续播；列表已变化（找不到标题）时从 0 开始。`playLocalQueue` 初始保存也使用起始位置而不是 0。


## 17. 本地标签回写与播放页动作行（0.9.398 / R-482..R-488）

- **本地来源**：`_xm_<id>` 为听书、`<id>` 为音乐；`source` 随 LocalItem 到播放器。听书缺失 tag/封面时只查喜马拉雅 `baseInfo`，不因缺少歌词查网易；音乐才查网易。SAF 批量补标签用同一分流。
- **格式与结果**：`LocalTagWriter` 支持 mp3/flac/m4a/mp4/m4v；结果枚举 `OK/UNSUPPORTED_FORMAT/NO_WRITE_ACCESS/TAG_FAILED/IO_FAILED`。只有系统拒绝写入才提示“不是本应用下载的”；写入器参数不再只有布尔值。MP4 写后修正 chunk offsets，读 `©lyr`。
- **自动补齐条件**：听书缺标题/歌手/专辑/封面；音乐缺标题/歌手/专辑/封面/歌词。新增字段判断必须同时体现在 SAF 的 already 条件，不能只补标题/封面。
- **动作行**：`SongInfoRow` 顺序（按条件出现）为 专辑（有专辑 id）、喜欢、下载、评论、歌词、播放 MV（有 MV）、音乐百科、音质、伴奏模式、复制播放地址（在线有地址）。听书只保留收藏(专辑)/评论/下载/专辑入口。
- **R-488 约束**：`lyricsOn` 与 `onToggleLyrics` 必须由调用方传；调用点用 `lyricsOn = showLyrics`、`onToggleLyrics = { showLyrics = !showLyrics }`。参数已从默认空回调改为必传，重构共享播放页后禁止再出现 no-op 动作。
- **验证边界**：播放页动作行的回调/显示可通过 UiAutomator 节点描述与截图确认；歌词内容仍依赖网易接口/本地内嵌歌词。公开给皮肤包的 `player-lyrics` 槽位只替换图标，不改变回调语义。
