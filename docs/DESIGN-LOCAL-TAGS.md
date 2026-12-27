# 本地文件标签回写：格式与来源分流（R-482..R-484，0.9.398；R-510/R-511，0.9.405；R-510 补充，0.9.406）
> 本模块设计状态（当前发布状态见 `docs/DOC-INDEX.md`）：0.9.398–0.9.406 落地；0.10.000 完整发布（0.9.416 实现）无改动。

> 背景：音乐下载与听书下载的本地文件共用标签回写链路。听书 `m4a` 之前虽然 `MediaTagger` 支持写入，但调用层的格式白名单和“缺歌词→查网易”的判断导致失败/误报。0.9.398 把格式、来源、错误原因拆开。

## 1. 支持格式

- `LocalTagWriter.SUPPORTED_EXTENSIONS = mp3, flac, m4a, mp4, m4v`。
- `SafTagBackfill` 目录扫描同样接受 `mp3/flac/m4a/mp4/m4v`，结果文案写“MP3/FLAC/M4A/MP4”。
- `MediaTagger` 使用现有实现：MP3/FLAC 写 ID3/Vorbis；M4A/MP4 用 mp4parser 的 `moov/udta/meta/ilst`（`©nam/©ART/©alb/©lyr/covr`），写后修正 chunk offset。
- `LocalTagReader` 对 M4A/MP4/M4V 增加读取 `©lyr`；标题/歌手/专辑/封面仍由 `MediaMetadataRetriever` 读取；`DATA` 路径不可用时用缓存临时文件兜底。MP4 暂不读自定义 ID，来源/ID 仍由文件名 `_xm_<id>` / `_<id>` 解析。

## 2. 来源识别与元数据来源

| 本地文件名 | `source` | 取元数据 | 是否要求歌词 |
|---|---|---|---|
| `*_xm_<trackId>.m4a/mp3/...` | `Track.SOURCE_XIMALAYA`（`ximalaya`） | 喜马拉雅章节 baseInfo：`title`、`nickname`、`albumInfo.title`、`coverLarge/Middle/Small` | 不要求（听书无歌词） |
| `*_<neteaseId>.<ext>`（音频） | `Track.SOURCE_NETEASE`（`netease`） | 网易 `/song/detail` + 歌词 + 封面 | 有 id/歌词即视为已补过 |
| `*.mp4/.m4v` 视频（`*_<mvId>` 或 `*_<hexVid>`） | 视频 | `MvRepository.meta`：数字 `/mv/detail`，hex `/video/detail`；标题/歌手/封面 | 不写歌词；不查 `/song/detail` |
| 无上述后缀 | 按网易 | 网易歌名搜索（SAF 批量补标签） | — |

- `LocalSong`/`LocalTrack` 新增 `source`，播放队列 `Playback.LocalItem.source` 继续传到 `enrichLocalFromTags`；不改变用户可见的本地列表排序/大小。
- 自动播放回写 `Playback.enrichLocalFromTags`：
  - 听书：标题/歌手/专辑/封面任一缺失才请求 `ListenApi.trackMeta(trackId)`；成功后压缩封面写回 `CoverUtil.compress(maxEdge=1200, quality=88)`（JPEG，长边按 inSampleSize 缩到 ≤1200）；不再因“无歌词”查网易。
  - 音乐：标题/歌手/专辑/封面/歌词任一缺失，按网易 id 补全；原有歌词/合集逻辑保留。
- `SafTagBackfill` 逐文件按同一来源分流：听书用 baseInfo，音频用 `/song/detail`，视频用 `/mv/detail` 或 `/video/detail`；听书只要标题/歌手/专辑/封面齐全即跳过；视频不按歌曲搜索（只有 `_<数字>` 或 `_<32hex>` 才查 `MvRepository.meta`；无 id → 不查、不写、计「未匹配」）。断网 → 跳过写回、不改文件、不弹错误；进行中不重复写（`backfillTried`）；SAF 批量每文件独立，单文件失败不中断。
- 喜马拉雅 baseInfo 请求使用播放接口同源的公开 XHR，但 `trackMeta` 先用 `www.ximalaya.com` 毫秒时间戳 URL、失败退回 `mobile.ximalaya.com` 秒级 URL；保留默认现代 UA（实测旧 Chrome 103 UA 会返回 ret=1001）。不调用旧 PHP/Node。

## 3. 写入结果与提示

`LocalTagWriter.WriteResult`：

| 结果 | 含义 | 播放页提示（逐字，`Playback.kt:1780-1800`，`what` = 封面/歌词/章节信息） |
|---|---|---|
| `OK` | 已覆盖写回 | 不提示 |
| `UNSUPPORTED_FORMAT` | 扩展名不在白名单 | 「已取到{what}，但该格式暂不支持写回标签（支持 MP3/FLAC/M4A/MP4）」 |
| `NO_WRITE_ACCESS` | 系统拒绝 `openOutputStream`（典型：手动拷贝/其他 App 文件） | 「已取到{what}，但该文件不是本应用下载的，系统不允许写入文件」 |
| `TAG_FAILED` | `MediaTagger.tag()` 返回失败 | 「已取到{what}，但标签写入失败（文件格式或标签写入器异常）」 |
| `IO_FAILED` | 复制/读取/流异常 | 「已取到{what}，但写入文件失败（读写异常）」 |

同 key 只弹一次（`backfillToastShown`）；Toast `LENGTH_LONG`。

- 只有 `NO_WRITE_ACCESS` 才显示“不是本应用下载的”，不再把 m4a 格式拒绝或标签异常合并成所有权提示。
- `LocalTagWriter.write` 仍保留 Boolean 兼容包装，返回 `OK` 时为 true。
- M4A 写回使用缓存临时文件 + `openOutputStream("rwt")`；`MediaMetadataRetriever` 能读的封面/标题与 mp4parser 读取的 `©lyr` 都参与成功校验（SAF 另回读标题）。

## 4. 验证（2026-12-18）

- 仪器化 `LocalTagWriterInstrumentedTest`：插入**本应用拥有**的 `m4a` MediaStore 文件，写标题/歌手/专辑/歌词/封面后断言 `WriteResult.OK`，回读字段全部一致；仪器化 **7/0**。
- 模拟器旧听书 m4a：播放 tagged 文件日志 `source=ximalaya ... need=false`，不再出现网易补全/“不是本应用”提示。
- 模拟器听书 m4a 缺 tag/封面（文件名 `_xm_151789812`）：`backfill ximalaya tags ... result=NO_WRITE_ACCESS title=重生之都市狂仙 001 青帝重生`（该测试文件是 adb 推入，非本应用所有；证明来源分流成功，提示准确）。
- 模拟器 SAF 补标签选 `Music/mMusic/audio/audiobook`：目录 2 个文件，写入 1、跳过 1；日志 `source=ximalaya id=151789812 written=true verified=true cover=23093`；ffprobe 回读 `title=重生之都市狂仙 001 青帝重生 / artist=音君而遇文化传媒 / album=重生之都市狂仙（主播：司徒）` 且包含 300×300 MJPEG 封面。
- JVM 221/0/6；新增来源识别、baseInfo 解析、MP4 歌词回读测试。

## 5. 未覆盖

- 极端 MP4 文件（碎片化/超大/异常 ilst）仍可能 `TAG_FAILED`，按准确提示反馈。
- 仅靠文件名后缀识别来源；用户手动改名后无法区分来源，会按网易处理。
- 喜马拉雅 `baseInfo` 是公开接口，可能限流/改字段；失败会保留当前界面并提示，不会写错来源元数据。

## 6. 0.9.405 视频补标签（R-510/R-511）

- `.mp4/.m4v` 文件名后缀 `_<数字>` 是 MV/视频 id，`_<32位hex>` 是 vid；它们不属于歌曲 id 命名空间。
- SAF 补标签对视频走 `MvRepository.meta()`：数字 `/mv/detail`、hex `/video/detail`；只写标题/歌手/封面，不写歌词，不调用 `/song/detail`。
- 无视频 id 时不按歌名搜索、不写猜测标签；保留原文件标签或计为未匹配。
- 本地播放 `Playback.enrichLocalFromTags` 对视频走同一视频元数据；只更新当前会话/封面缓存，不重写大视频文件。
- 已验证 `自由的你_34813617.mp4`：MV id 不再解析成歌曲《鸟の诗》，实际写入 `自由的你 / G.E.M.邓紫棋 + MV 封面`。

## 7. 0.9.406 本地视频封面补充（R-510）

- `Playback.decodeArt` 支持 `file://` 本地封面文件（此前误当成 `HttpURLConnection`，失败后沿用上一首封面）。
- 本地标签/视频补全后刷新 MediaSession legacy metadata；`playLocalQueue` 的 MediaItem 同时写 `artworkUri`；封面缓存键统一为 `LocalCoverStore` 的 `localCoverKey`。
- 验证：先播本地音频《一格格》再播《自由的你_34813617.mp4》，锁屏显示《自由的你》/G.E.M.邓紫棋 MV 封面，不再沿用上一首。
