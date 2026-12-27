# FG-02 本地播放历史（含本地视频）设计

> 需求：R-547。状态：**已完成（已发布；当前 1.00.019）**。范围：本地音频 + 本地视频进入“最近播放/历史”。

## 1. 功能设计

- 本地页播放本地音频或本地视频时，写入同一份最近播放列表（`PlayHistory`），最多 200 条。
- “最近播放”页面行内只显示 `name`、`artistsText`（多歌手 `/` 连接；空则空串，**不显示 source 文本**）、`durationText`；本地音频点击 `playLocalQueue(listOf(LocalItem),0)`；本地视频再 `onOpenPlayer()` → `Route.Player`。
- 本地条目与在线音乐去重：有 `localUri` 时按 URI 去重，不再只按 id（本地负 id 会碰撞）。
- 历史里 `localUri == null` 的记录原样显示、点击 `Playback.playQueue(tracks,index)`（在线路径）——这是**在线歌曲**的正常路径。`localUri` 字段 R-236（0.9.193）起已存在；**R-547 之前本地播放不写历史**（`recordHistory` 只在在线 queue 路径被调），所以不存在「无 localUri 的本地记录」。`localTrack()`/`playLocal()` 在 R-547 起写入的本地记录都带 `localUri`。若外部手改 JSON 造出「无 localUri 的本地记录」：点击会走在线解析 → 失败 `error=拿不到播放地址（无版权或未登录）`，且 `playAt` 会 `pause()+clearMediaItems()`（停掉当前播放）。用户 2026-12-23 决定**不回填**；无此类记录时影响为零。新字段默认值兼容旧 JSON。
- 清空“最近播放”清掉本地和在线历史；不删本地文件。

## 2. 技术架构

- `Track` 增加 `localVideo: Boolean`、`localVideoId: String?`、`localUri` 已有；`LocalItem` 增加 `durationMs`。
- `Playback.playLocalAt` 构造完整本地 `Track`（`localUri`、`localVideo`、`localVideoId`、`duration`、`source`），开始播放时记录；`Playback.recordHistory` 先判断 `localUri`，不让本地条目被听书/电台分支吞掉。
- `PlayHistory.record` 支持本地 URI 去重；存储仍为 `mmusic_history/tracks` JSON。
- `HistoryScreen` 增加 `onOpenPlayer` 回调；本地条目点击构造单个 `LocalItem` 调 `Playback.playLocalQueue`，视频再回调打开 `Route.Player`；在线条目仍 `Playback.playQueue`。
- 不新增后端接口，不改变在线历史/续播/听书历史。

## 3. 数据设计

| 字段 | 来源 | 说明 |
|---|---|---|
| id | 本地 songId 或负索引 | 本地项允许负 id；不要用于跨来源去重 |
| name/ar/al/dt | 本地标题/标签/封面/时长 | 历史展示；本地无封面时 `al` 为空 |
| localUri | 本地文件 URI | 本地判据与点击恢复 |
| localVideo/localVideoId | 本地列表 `isVideo` / 视频文件名 id | 决定是否打开视频页 |
| source | 本地项 source | 保留本地文件来源；不改变听书历史独立存储 |

## 4. 测试

- JVM：旧 JSON 无新字段可反序列化；本地/在线记录不混淆（新增纯逻辑或模型测试）。
- 设备：本地音频播放→最近播放出现→点击播放；本地视频播放→最近播放出现→点击进播放页；杀掉/重启后仍在；清空后为空。
- 回归：在线音乐历史、听书历史、电台历史、音乐续播不变；本地视频锁屏封面不回归。

## 5. 非目标

- 不做独立下载历史页面；
- 本地视频不新增进度续播字段（仍按现有本地播放逻辑）；
- 不改变听书/电台独立历史来源。
