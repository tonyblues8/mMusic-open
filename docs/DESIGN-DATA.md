# mMusic 本地存储与数据结构设计

> 基础版本：0.9.307；本文件设计基线 **0.10.000**（当前发布状态见 `docs/DOC-INDEX.md`：公开 1.00.013）（0.9.416 实现；数据层无广告方案变更）；此前 0.9.404。皮肤包存储 `files/skinpacks/<id>/`、配置覆盖项和 0.9.3xx 数据增量见 `HANDOFF.md`、`skinpack-schema.md`；旧独立 `files/skin.json` 已于 0.9.384 删除/不读取。
> 配套：`docs/DESIGN.md`（功能点）、`docs/DESIGN-API.md`（接口字段）。
> 本文写清每份本地数据的**载体（SQLite / SharedPreferences / MediaStore / 文件）、结构、字段语义、生命周期与修复策略**。
> 数据核查时以本文为准（例如「下载管理这一行的大小」= `DownloadItem.sizeBytes`）。

---

## 3.1 SQLite：`mmusic_resume.db`

位置：`/data/data/cn.mmusic.app/databases/mmusic_resume.db`；版本 `3`；由 `PlaylistResume.Helper` 管理。

### 3.1.1 表 `resume`（列表级续播）

```sql
CREATE TABLE IF NOT EXISTS resume (
    key       TEXT PRIMARY KEY,   -- 列表标识：pl:<id> / al:<id> / radio:<id> / artist:<id> / ...
    track_id  INTEGER,            -- 上次播放歌曲 id
    idx       INTEGER,            -- 歌曲在列表中的下标
    position  INTEGER,            -- 播放进度（毫秒）
    updated   INTEGER,            -- 更新时间（epoch ms）
    label     TEXT                -- 本地曲目用标题定位（在线曲目可空）
);
```

| 字段 | 类型 | 语义 | 写入时机 | 读取时机 |
|---|---|---|---|---|
| `key` | TEXT PK | 列表唯一标识（`PlaylistResume.keyPlaylist/keyAlbum/keyRadio/...`） | 播放/拖动/暂停时 | 「播放全部」时查续播 |
| `track_id` | INTEGER | 上次曲目 id | 同上 | 定位续播下标 |
| `idx` | INTEGER | 下标（找不到 track_id 时兜底） | 同上 | 同上 |
| `position` | INTEGER | 进度毫秒 | 拖动结束/暂停 | 继续播放位置 |
| `updated` | INTEGER | 时间戳，用于清理过期 | 每次写 | 过期判断 |
| `label` | TEXT | 本地曲目标题（无 id 时按标题匹配） | 本地队列 | 本地续播 |

- 迁移：v1→v2 `ALTER TABLE ADD COLUMN label`；v2→v3 新增 `snapshot` 表。
- 清理：`resume` 每列表一行，随列表播放覆盖；不做批量清理（量级小）。

### 3.1.2 表 `snapshot`（冷启动播放快照，单行）

```sql
CREATE TABLE IF NOT EXISTS snapshot (
    id          INTEGER PRIMARY KEY CHECK (id = 1),  -- 永远只有一行
    tracks      TEXT NOT NULL,                        -- 队列 JSON（见 3.3.3）
    idx         INTEGER,                              -- 当前下标
    position    INTEGER,                              -- 进度毫秒
    playing     INTEGER,                              -- 1 播放中 / 0 暂停
    repeat_one  INTEGER,                              -- 1 单曲循环
    context_key TEXT,                                 -- 队列来源列表 key（可空）
    title       TEXT,                                 -- 队列标题（如「每日推荐」）
    updated     INTEGER                               -- 更新时间
);
```

| 场景 | 行为 |
|---|---|
| 播放中 | 切歌/暂停/拖动/每 5s 更新 `position`（`updateSnapshot`） |
| 切到本地/视频队列 | `clear()` 清空快照（避免恢复过期在线队列） |
| 冷启动 | **仅 `AppConfig.defaults.continuousPlayback=true` 才恢复**（`Playback.kt:1231-1245`）；恢复队列/曲目/进度/播放模式为**暂停态**（`autoPlay=false`），不自动播放 |
| 损坏 | JSON 解析失败 → `load()` 返回 null，**不删行**（当前实现）；只有显式 `clear()` 才清 |

---

## 3.2 SharedPreferences

所有文件均为 `MODE_PRIVATE`，随应用卸载删除。

### 3.2.1 `mmusic_settings`（`Settings`）

| 键 | 类型 | 默认 | 语义 | 影响 |
|---|---|---|---|---|
| `quality_level` | String | `exhigh` | 音质档位：`standard/ higher/ exhigh/ lossless/ hires/ jymaster` | 播放取流 `/song/url/v1?level=` |
| `dark_theme` | Boolean | `true` | 暗色主题 | 全局换色（即时） |
| `vocal_cancel` | Boolean | `false` | 人声消除开关 | `VocalCancelProcessor` |
| `resume_playlist` | Boolean | `true` | 列表续播开关 | 「播放全部」是否从上次位置开始 |

### 3.2.2 `mmusic_api`（`ApiConfig`）

| 键 | 类型 | 语义 |
|---|---|---|
| `api_base` | String | 自建服务地址（含端口），首启配置页写入；修改后重启生效 |

### 3.2.3 `mmusic_cookie`（`CookieStore` + `SecureStore`）

| 键 | 类型 | 语义 |
|---|---|---|
| `cookie` | String | **AES/GCM 加密后**的 cookie 串，格式 `base64(iv):base64(ciphertext)`；密钥在 AndroidKeyStore（别名 `mmusic_cookie_key`） |
| `uid` | Long | 当前登录用户 id（明文，用于接口参数） |

- 解密失败 / 为空 → 视为未登录；**网络异常不得清 cookie**（L-03）。

### 3.2.4 `mmusic_history`（`PlayHistory`）

| 键 | 类型 | 语义 |
|---|---|---|
| `tracks` | String(JSON) | `Track[]` 的 JSON 数组，最新在前，最多 **200** 条 |

### 3.2.5 `mmusic_search`（`SearchHistory`）

| 键 | 类型 | 语义 |
|---|---|---|
| `history` | String | 关键词以 `\n` 分隔，最新在前，最多 **20** 条；重复关键词去重后置顶 |

### 3.2.6 `mmusic_downloads`（`DownloadStore`）

| 键 | 类型 | 语义 |
|---|---|---|
| `items` | String(JSON) | `DownloadItem[]` JSON（结构见 3.3.1）；进程内另用 `StateFlow` 暴露 |

### 3.2.7 `mmusic_video_subs`（`VideoSubStore`）

| 键 | 类型 | 语义 |
|---|---|---|
| `vids` | StringSet | 已收藏的 32 位 hex 视频 vid 集合（数字 MV id 的收藏走服务端 `/mv/sublist`） |

### 3.2.8 `mmusic_signin`（`SignInStore`）

| 键 | 类型 | 语义 |
|---|---|---|
| `<uid>:<yyyy-MM-dd>` | Boolean | 该用户当天是否已签到；次日自然失效 |

### 3.2.9 非 SharedPreferences 的持久状态（0.9.210/0.9.214/0.9.218）

| 状态 | 载体 | 语义/生命周期 |
|---|---|---|
| SAF 目录授权 | 系统 `DocumentsProvider` 持久化授权（`takePersistableUriPermission`） | 不在 App 的 prefs 里存；进程重启仍有效，直到系统回收/用户撤销。`SafTagBackfill` 每次批量仍需用户选目录 |
| 游客态 | 仅内存 `AuthState.Guest` | 不持久化；prefs 里没有 cookie 即启动为 Guest；登录/退出切换 |
| 播放地址 `playingUrl` | 仅内存 `PlayerUiState` | 不落盘；`playAt`/视频解析写入，本地/失败/`stopMv` 清空；仅用于界面显示与复制 |
| 队列窗口 `enqueuedStart/End`、`windowEpoch` | 仅内存 `Playback` | 不落盘；重建窗口时更新，用于索引换算与异步任务校验 |

---

## 3.3 JSON 结构

### 3.3.1 `DownloadItem`（下载索引，`mmusic_downloads.items[]`）

```json
{
  "songId": 1974443814,
  "name": "孤勇者",
  "artist": "陈奕迅",
  "coverUrl": "https://p3.music.126.net/...jpg",
  "quality": "exhigh",
  "uri": "content://media/external/audio/media/12345",
  "sizeBytes": 8912345,
  "createdAt": 1765312345678,
  "kind": "audio",
  "vid": null,
  "mvId": 0,
  "ext": "mp3",
  "key": "a:1974443814"
}
```

| 字段 | 类型 | 语义 | 备注 |
|---|---|---|---|
| `songId` | Long | 音频歌曲 id（视频为 0） | 播放定位用 |
| `name` | String | 显示标题（取自文件名或歌曲名） | 下载时写入 |
| `artist` | String | 歌手/播主 | 视频行显示「视频 · 播主 · 大小」 |
| `coverUrl` | String? | 封面（视频按 id 补） | 离线为空时用默认图 |
| `quality` | String | 音质档位 | 仅音频 |
| `uri` | String | MediaStore content uri | 删除/播放用 |
| `sizeBytes` | Long | 文件大小 | 列表显示 MB |
| `createdAt` | Long | 创建时间（epoch ms） | 排序 |
| `kind` | String | `audio` / `video` | 列表区分副标题 |
| `vid` | String? | 视频 vid（hex 或数字字符串） | 视频 key 组成 |
| `mvId` | Long | MV id（数字） | 0 表示非 MV |
| `ext` | String | 实际扩展名（mp3/mp4/flv…） | 不固定 mp4 |
| `key` | String（计算） | `a:<songId>`（音频）或 `v:<vid|mvId>`（视频） | 去重与删除定位 |

### 3.3.2 `mmusic_history.tracks[]`（`Track` 序列化）

```json
{
  "id": 1974443814,
  "name": "孤勇者",
  "ar": [{"name": "陈奕迅", "avatarUrl": "https://..."}],
  "al": {"id": 123, "name": "孤勇者", "picUrl": "https://..."},
  "dt": 253000,
  "fee": 0,
  "mv": 0
}
```

> 兼容：JSON 里可能用 `artists` / `album` / `duration`（老接口字段），`Track` 通过 `@JsonNames` 兼容。

### 3.3.3 `snapshot.tracks`（`PlaybackSnapshot.Payload`）

```json
{ "tracks": [ { ...Track... }, { ...Track... } ] }
```

- 只存在线队列；最多为当前队列长度（通常 ≤ 数百）。
- `title` 由列表来源决定（如「每日推荐」「我喜欢的音乐」）。

### 3.3.4 视频分类磁盘缓存 `cacheDir/video_group_first_page_v2.json`

```json
{
  "1014": {
    "ts": 1765312345678,
    "items": [
      ["89ADDE33C0AAE8EC14B99F6750DB954D", "标题", "https://cover", "播主", 123000, 4567]
    ]
  }
}
```

| 字段 | 语义 |
|---|---|
| 顶层键 | 分类 id（字符串） |
| `ts` | 写入时间戳（TTL 10 分钟） |
| `items[i]` | 数组：[vid, title, cover, creator, duration(ms), playCount] |
| 保留策略 | 最多 9 个分类（`take(8)` + 本次），按 `ts` 淘汰最旧 |

---

### 3.3.5 `mmusic_update`（升级检查与安装兜底）

| 键 | 类型 | 语义 |
|---|---|---|
| `apk_etag` | String | 上次 APK 直链 ETag/Last-Modified |
| `apk_version` | String | 上次检查/安装目标的 versionName |
| `apk_code` | Long | 上次检查/安装目标的 versionCode；R-577 用它判断目标是否已安装 |
| `install_from_code` | Long | 发起安装前的当前 versionCode；作为目标判断兜底 |

- 不保存反馈文本/联系方式到本地；反馈只随 Sentry 事件发送；`source=user_feedback`、`feedback/page/contact` 在事件 extra/context。
- 升级判断优先目标 `apk_code` 已安装，其次 `install_from_code`；兼容旧版本发起的更新。

## 3.4 MediaStore

### 3.4.1 目录与命名

| 类型 | `RELATIVE_PATH` | 文件名 | `MIME_TYPE` |
|---|---|---|---|
| 音频 | `Music/mMusic/audio` | `<安全名称>_<songId>.<ext>` | 按 ext 推断（mp3/flac/m4a…） |
| 视频 | `Movies/mMusic/video` | `<安全名称>_<id>.<ext>` | 按 ext 推断（mp4/flv/webm…） |

- 插入流程：`IS_PENDING=1` → 写入 → `IS_PENDING=0`；pending 期间其他应用不可见。
- 安全名称：替换 `/ \ : * ? " < > |` 为 `_`，截断到 60 字符。
- 扩展名白名单：mp4/flv/mkv/webm/mov/m4v/avi/ts/3gp（视频），音频按直链/Content-Type。

### 3.4.2 使用的列

| 列 | 用途 |
|---|---|
| `DISPLAY_NAME` | 文件名（补录索引时解析 `<名称>_<id>`） |
| `RELATIVE_PATH` | 定位目录 |
| `SIZE` | 列表显示大小 |
| `DATE_ADDED` | 排序 |
| `IS_PENDING` | 写入中标记 |
| `MIME_TYPE` | 类型判断 |

### 3.4.2.1 `.pending-` 残留过滤（R-254）

- MediaStore 写入中断会留下 `.pending-<timestamp>-<name>.ext`（隐藏名）。
- `LocalLibrary.queryLocalSongs` 在音频/视频 MediaStore 查询、同目录补扫、整盘兜底四处统一 `isPendingName()` 过滤，不进入本地列表。
- 系统侧 pending 行对非本 App 不可见（也无法删除），这里只保证界面不显示；单测 `LocalLibraryTest.pendingFilesAreSkipped` 覆盖纯函数。

### 3.4.3 同步与修复（`VideoDownloads.sync`）

- 启动「下载管理」时扫描 `Movies/mMusic/video`：按 `DISPLAY_NAME` 解析 `_<id>.<ext>`，跳过已在 `DownloadStore` 的 key，补录缺失条目。
- 反向：`DownloadStore` 中的 uri 打不开 → 删除该条索引（文件被外部删除）。
- 已知限制：卸载重装后 MediaStore 记录仍在，但 `IS_PENDING=1` 的残留文件扫描不到（需重新下载或手动清理）。

---


## 3.5 内存态数据结构（非持久化）

| 对象 | 结构 | 生命周期 |
|---|---|---|
| `Playback.state` | `StateFlow<State>(track, queue, index, playing, loading, error, isVideo, …)` | 进程级 |
| `MvPlaybackState` | `active / fullscreen / commentsOpen` | 进程级（MvScreen 进入/退出维护） |
| 路由返回栈图层 | `backStack` + 每层 composition（滚动位置/列表数据/请求结果） | 进程级；`stackVisibleIndex−index>4` 才丢 = 最多 5 层（当前+4），MV/视频页非顶层不保留 |
| `DownloadStore.items` | `StateFlow<List<DownloadItem>>` | 进程级，启动时从 SP 加载 |
| `CommentPanel` 分页 | `PagedListState<CommentItem>`（20/页） | 页面级 |
| 视频分类内存缓存 | `Map<分类id, (items, hasMore)>` | 进程级（有磁盘兜底） |

---

## 3.6 数据一致性约定

| 约定 | 说明 |
|---|---|
| 单一写入口 | 每个存储对象只有一个 `save/load` 实现；UI 不直接写 SharedPreferences |
| 去重键 | 下载用 `key`；续播用列表 `key`；快照单行 |
| 版本化 | SQLite `DB_VERSION` 递增 + `onUpgrade` 兼容旧库 |
| 失败不破坏 | 解析失败返回空/默认值，不清空其他数据；cookie 解密失败只视为未登录 |
| 观测 | 需要 UI 响应的存储用 `StateFlow`（下载列表）；一次性读取用 `load()` |
| 页面状态 | 返回栈中的页面保留 composition（R-225）；不做磁盘持久化，进程被杀后从接口重建 |

## 3.7 文件内标签与缓存（R-229/R-244/R-250）

| 位置 | 内容 | 说明 |
|---|---|---|
| 音频文件内 | MP3：`TIT2/TPE1/TALB/USLT/APIC/TXXX:NETEASE_ID/TXXX:YRC`；FLAC：Vorbis `TITLE/ARTIST/ALBUM/LYRICS/NETEASE_ID/YRC` + `PICTURE`；MP4/M4A：`©nam/©ART/©alb/©lyr/covr`（mp4parser，R-268/R-482） | 其他播放器可读 |
| `cacheDir/local_covers/` | 从文件抽出的封面 JPEG（`<key>_<size>.jpg`） | 列表/队列/通知用 file:// |
| `LocalTagCache` | 内存 LruCache(48) | 列表滚动避免重复读盘 |
| MediaMetadata.extras | `cn.mmusic.lyrics.lrc` / `.yrc` | 车机/控制端读取歌词；不落盘 |


---

## 9. 影视/弹幕本地存储（0.9.245+）

- `SharedPreferences("mmusic_movie_history")`：
  - `history_v1`：最多 50 条 JSON（vodId/name/pic/year/area/remarks/actor/clazz/blurb/serial/typeId/sourceIndex/episodeIndex/positionMs/**durationMs**/updatedAt）；旧 JSON 缺 `durationMs` 时默认 0；显式恢复走 `VideoResumePolicy.explicitResumeMs`
  - `intro_skip` / `outro_skip`：0–300 秒
  - 旧单条字段兼容迁移
- `SharedPreferences("mmusic_danmaku")`：本地兜底弹幕，键 `v{vodId}_e{episode}`，最多 500 条
- 服务端：`mac_danmaku`（一行一条）+ `mac_danmaku_manifest`（每集 version/cnt），见 `docs/DANMAKU-BACKEND.md`。


## 演员资料/别名（0.9.291）

- App 只请求 `actor_image?name=`；服务器先本地 actor_name/alias，再 Wikidata zh/en 候选、P18、代理 Commons。
- 回写 `mac_actor`：actor_pic/actor_alias/生日/性别/身高/体重/血型/出生地/国籍/学校/Imdb/简介；已有非空不覆盖。


## 影视分类筛选（0.9.294）

- `user/vod_filter`：tid/class/area/year/lang/letter/by/order/page/limit；返回 total/pagecount/filters/list。
- 列表 3 列 `MoviePosterCard`；分类树 `MovieCategories`。
- 年份 1900..2040 固定倒序；地区/语言别名清洗。


## 0.9.398 增量：本地来源、收藏状态与标签结果（R-482..R-488）

- **没有新增数据库表/SQLite 迁移**；标签回写仍是覆盖原文件内嵌标签，不建侧车数据库。
- **本地来源不持久化**：`LocalSong`/`LocalTrack`/`Playback.LocalItem` 的 `source` 由文件名 `_xm_<trackId>` 推导为 `ximalaya`，否则为 `netease`；改名会丢失来源判定，这是已知边界。
- **标签缓存**：继续用 `LocalTagCache`（文件标签读取缓存）与 `LocalCoverStore`（本地封面文件）；SAF 批量写入后清空 `LocalTagCache`，自动回写成功后更新缓存。
- **收藏流**：`MovieFavoriteStore` 新增内存 `favorites: StateFlow<List<MovieItem>>`，底层仍存 SharedPreferences `mmusic_movie_favorites`，不改结构与上限（100 条）；`ListenFavoritesStore.albums` 同为 StateFlow，底层不变。
- **写入结果**：`LocalTagWriter.WriteResult` 只用于即时错误分类，不持久化；可能值 `OK/UNSUPPORTED_FORMAT/NO_WRITE_ACCESS/TAG_FAILED/IO_FAILED`。
- **测试资产**：`app/src/androidTest/assets/tag_test.m4a`（约 9KB）与 `tag_test_cover.jpg`（64×64），仅用于 `LocalTagWriterInstrumentedTest`。
