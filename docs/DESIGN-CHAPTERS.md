# 音视频章节播放设计（R-558）

> 状态：**已实现并通过模拟器验证；0.10.011 / 465 已按第一档发布 GitHub（用户真机通过）；当前公开 1.01.006 继承**（APK sha `bac6abc0eba36aa91badcf661f3c5d6f6a07294f9a72cb7f15fb04117471d1d8`）。
>
> 需求：R-558（用户 2026-12-22；补充"音频文件和视频文件都要支持章节播放，别只升级一种"）。
> 约束：C-101 / C-108 / C-210 / C-212 / C-214；决策：D-142 / D-143；教训：L-146。
> 目标：音、视频公共播放组件自动发现文件内嵌章节；有章节时显示图标，点击打开章节列表，点击章节立即 seek。

## 1. 功能设计

### 1.1 用户行为

1. 播放带内嵌章节的音频/视频时，播放界面在章节检测完成后出现「章节」图标按钮；无章节、检测失败或未完成时不出现。
2. 点击图标弹出章节列表：显示总章节数、序号、标题、章节开始时间；`currentIndex = chapters.indexOfLast { it.startMs <= currentPositionMs.coerceAtLeast(0) }`（早于第一章→-1，无高亮）；到 `startMs` 当刻即算新章（`ChapterSheet.kt:47-48`）。
3. 点击任一章节：唯一 `Playback.seekTo(chapter.startMs)`，关闭列表；**不改变播放/暂停状态**（播放中继续，暂停中仍暂停，不自动 `play()`）。
4. 切歌/上下滑视频后关闭章节列表，避免下一首自动弹出。
5. 音频（`PlayerScreen`）与视频（`MvScreen`）都必须有上述入口、列表与 seek；不得只做一种。
6. **Z家直链视频的章节入口（R-599，1.00.020）**：R-581 后 Z家视频走 `MoviePlayerScreen`，1.00.019 及之前该页没有章节入口（R-597 审计标为缺口）；R-599 已在 `MoviePlayerScreen` 接入：仅 `zjia != null` 时按当前集 URL 调 `ChapterRepository.load(currentChapterUrl)`；有章节时标题栏与全屏浮层各有一个「章节」图标（contentDescription「章节」），点开共享 `ChapterSheet`，点章节 `exo.seekTo(chapter.startMs)` 并关闭；换集/换源清空重载并关闭列表。普通 Maccms 影视不加载（HLS，无 chpl）。

### 1.2 现有共享组件与入口（改前清单）

- 音频：`ui/player/PlayerScreen.kt`，音乐/听书/Z家直链音频共用；图标行由同文件 `SongInfoRow` 统一生成。
- 视频：`ui/mv/MvScreen.kt`，MV / `MvPagerScreen` / 歌手 MV 共用；右侧动作栏和底部操作由本页生成。Z家直链视频（R-581 起）走 `MoviePlayerScreen`；R-599 起该页已接章节（`ChapterSheet` + `ChapterRepository.load`，见 §2.2）。
- 唯一播放核心：`player/Playback.kt`（`Playback.state`、`PlayerUiState`），音频/视频均经它播放与 seek。
- 公共 UI：`ui/components/`；已有 `AppTopBar`、`SongRow`、`BadgedActionIcon` 等。
- 不接入：普通 Maccms 影视（HLS 流，无本次 MP4/M4A 章节盒）；不新建播放器/媒体会话。R-599 只给 `MoviePlayerScreen` 的 Z家直链模式接入了章节。
- 唯一组件/禁止路径：章节列表只允许 `ui/components/ChapterSheet.kt` 一份；音频/视频只传 `Playback.state.chapters`；禁止页面自建 ExoPlayer/MediaSession/PlayerView。

### 1.3 非目标

- 不识别 MP3 的 ID3v2 CHAP/CTOC、MP4 QuickTime 章节轨（本轮测试文件内嵌的是 `chpl` 章节盒；后续有样本再扩展）。
- 不扫描网易音乐/听书/电台等非 Z家直链流，避免每个流媒体播放增加探测请求。
- 不改变播放列表、歌词、跳过片头片尾、历史/续播、下载、评论、MV 操作。
- 不改服务器代码/配置/SQL。

## 2. 技术架构

### 2.1 数据流

```text
直链 Track/MvItem ──播放核心 Playback 的 syncChapters()──► ChapterRepository.load(url)
   │                                                      │
   │                                                      └─ HTTP Range → MP4 top-level boxes → moov
   │                                                                       → moov/udta/chpl → chapters
   ▼
PlayerUiState.chapters ──collectAsState──► PlayerScreen / MvScreen
   │                                          │
   │                                          ├─ 有章节：显示「章节」图标
   │                                          └─ 点击：ChapterSheet → 点击章节 → Playback.seekTo(startMs)
```

### 2.2 检测

- 触发：`Playback` 150ms ticker 调用 `syncChapters()`；只对当前 `Track.isDirect`（音频）或 `MvItem.isDirect`（视频）的 `directUrl` 触发。
- key：当前直链 URL；同一 URL 只加载一次；切换媒体先清空 `chapters` 并取消旧任务。
- 不阻塞播放：章节请求在 IO 执行，结果仅在 `chapterKey` 仍对应当前 URL 时写回 `PlayerUiState`。
- R-599：`MoviePlayerScreen` 不走 `Playback.state.chapters`（该页用独立 `VideoSession` exo），自己在 `LaunchedEffect(currentChapterUrl, zjia != null)` 里 `runCatching { ChapterRepository.load(currentChapterUrl) }.getOrDefault(emptyList())`；换集时 `showChapters=false`、`chapters=emptyList()`。
- 缓存：`ChapterRepository` 以 URL 为 key 的内存 LRU（16 条）；没有章节/网络失败的结果也缓存。
- `ChapterRepository.load` 只处理扩展名为 `mp4 / m4a / m4v / mov / m4b` 的文件；其他扩展直接返回空。
- 读取：先 `Range: bytes=0-65535` 读取 64KB 并解析 top-level box 链找到 `moov`，再只取 `moov`（上限 32MB），不下载音视频正片；支持 moov 在文件开头或 mdat 之后。
- 解析：递归查找 `moov/udta/chpl`（也递归 `meta`）；`chpl` 版本/保留位/条数按实际 MP4 数据格式解析。

### 2.3 UI

- 音频：`SongInfoRow` 增加 `hasChapters` / `onOpenChapters`；图标行计数加 1，`BadgedActionIcon` 用 `Icons.Default.FormatListNumbered`，描述「章节」。条件仅 `state.chapters.isNotEmpty()`。
- 视频：`MvScreen` 右侧动作栏在「全屏」后加章节 `ActionIcon`，条件仅 `playerState.chapters.isNotEmpty()`；全屏/评论面板打开时随动作栏一起隐藏。
- 公共列表：`ChapterSheet` 用 `ModalBottomSheet` + `LazyColumn`，复用 `formatPlayerTime`；点击回调交给调用方 `Playback.seekTo` 后关闭。
- R-599：`MoviePlayerScreen` 标题栏（非全屏）与全屏浮层各有 `IconButton`，`Icons.Default.FormatListNumbered`、`contentDescription="章节"`，仅 `chapters.isNotEmpty()` 时出现；`ChapterSheet(... currentPositionMs = positionMs ...)`，`onSeek { exo.seekTo(it.startMs); showChapters=false }`。
- 关闭时机：切歌切页 `LaunchedEffect` 关闭；标题过长省略；列表最多 430dp 可滚动。

## 3. 数据架构与数据设计

### 3.1 `MediaChapter`

| 字段 | 类型 | 说明 |
|---|---|---|
| `title` | String | 章节标题；空标题回退「第N章」 |
| `startMs` | Long | 章节起点（毫秒） |
| `endMs` | Long? | 下一章起点；最后一章为 null |

### 3.2 MP4/M4A `chpl` 数据

- `chpl` 是 FullBox：box header 8B + version/flags 4B + 保留 4B + 1B chapter_count；每条为 8B start_time（100ns 单位）+ 1B title 长度 + UTF-8 标题。
- 解析后 `startMs = start_time / 10000`；按 start 排序；`endMs` 取下一章 start，最后一章 null。
- 示例实测：`歌曲/張惠妹…mp4` 4 章、`歌曲/【无损音乐】每一个音符…mp4` 6 章、`有声书/LucyFm/双城记/0001…m4a` 30 章。
- 与播放器的关系：章节时间只用于 seek，不参与播放解析、历史进度、歌词或跳过片头片尾计算。

## 4. 失败路径/兼容/性能

- 无 `chpl`、chpl 为 0 章、malformed、网络失败、非支持扩展：返回空列表，不显示章节图标，不影响播放。
- 章节检测失败/请求被取消：页面保持空章节状态；下一个媒体 URL 会重新尝试。
- 无章节的直链音频/视频、正常网易音乐：图标行/动作栏保持原有按钮，不出现「章节」。
- 切歌时旧请求返回：`chapterKey` 校验丢弃，避免旧章节显示到新歌。
- 性能边界：只取 64KB + moov；M4A 测试文件 moov 约 5.86MB，通过 Range 读取；不下载完整媒体。
- 不新增权限、不新增依赖、不新增播放器/媒体会话。

## 5. 测试与验收

- 功能：音频 `PlayerScreen` 与视频 `MvScreen` 双侧章节图标；点击打开列表；点击章节 seek；无章节不显示。
- 数据：真实 MP4/M4A 的 `chpl` 解析（4/6/30 章）与 JVM fixture（6/30 章）；章节时间与 ffprobe 一致。
- 场景：有章节→无章节切换（图标消失）；正常音乐→无章节；切歌/切页关闭列表；当前章节高亮。
- 测试门禁：当前 1.01.006 全量 JVM 376（0 failed/6 skipped，78 类）、UI 契约 331/331、一致性/复用 102/102（公开 1.00.013 为 343/70、279、99）；R-558 当时模拟器音频 seek 472000ms、视频 seek 318000ms；截图见 `projects/mMusic/test-report/chapters-2026-12-22/`。
- 完整报告：`projects/mMusic/test-report/TEST_REPORT_2026-12-22-R558-CHAPTERS.md`。
