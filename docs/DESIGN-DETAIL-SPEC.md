# mMusic 细节规格总表（R-597）

> 状态：**2026-12-23 新建（文档整改，不改行为）**；对应代码/公开：1.01.006 / 495（R-612/R-613/R-614）；上一公开 1.01.002 / 491，再上一公开 1.01.001 / 490。
> 需求：R-597。约束：C-246。决策：D-179。教训：L-187。审计报告：`docs/DOC-DETAIL-AUDIT-2026-12-23.md`。
> **后续（2026-12-23）**：用户答复见审计报告 §7.1；R-599..R-602 已在 1.00.020 / 488 实现（Z家视频章节、我的弹幕整集、删除清本地兜底、社区皮肤限额）；R-604..R-608 待解释/待定。
> 用途：全部 `docs/DESIGN*.md` 的功能设计描述、全部测试文档的要求/约束描述，**必须按本表的判据写**；阈值一律以本表（有代码出处）为准，文档里不得再抄一份没有出处的“约 N”。

## 0. 一句话判据

> 写不出一句「**谁**在**什么条件**下**做什么**、**看到什么**、**数值是多少**、**什么算失败**、**哪条用例验证**」的话，不算设计要求/测试约束，只能算说明或口号。

反例（不合格，本轮已改）：`空/错误/下拉刷新/触底加载使用公共容器。` / `失败时给出明确提示` / `弱网自动降清晰度` / `最多保留 4 层`。
正例：`首页空态文案「暂时没有目录」；HTTP 非 2xx →「Z家服务暂时不可用（HTTP n）」；网络异常 →「Z家暂时无法访问，请检查网络后重试」；触底空页 → hasMore=false。`

## 1. 细节六要素（每条设计描述/测试约束必填）

| # | 要素 | 不合格写法 | 必须写到 |
|---|---|---|---|
| 1 | 主体/入口 | “播放页支持…” | 页面 / `Route.X` / 控件文案或 `contentDescription` / 登录态（未登录/groupId≤2） |
| 2 | 触发 | “点击后…” | 具体动作：点击 / 长按 X ms / 下拉过 Y dp / 定时 Z s / 进入页面 / 切 tab 返回 |
| 3 | 可观察结果 | “显示进度” | 文案**原文**、控件状态、列表顺序/条数、跳转目标、`dumpsys media_session` 字段 |
| 4 | 数值/阈值 | “约 5 秒”“适当” | 精确值 + 比较符 + 容差 + 代码出处 `file:line`（见 §3） |
| 5 | 边界/反例 | “失败要提示” | 空 / 加载 / 错误 / 未登录 / 无权限 / 离线 / 连点 / 切页返回时分别怎样；**禁止**发生什么 |
| 6 | 验证 | “测试通过” | 用例 ID / 脚本断言 / 人工步骤；写明通过阈值与失败条件 |

**硬规则**

1. 一条约束 = 五元组：`判据（布尔表达式+阈值/容差）｜量测（命令+selector）｜通过条件｜失败条件｜证据路径`。缺任一项只能叫“说明”。
2. 枚举必须闭合：`等/其他/全部/所有/多种` 后面必须跟编号清单或明确排除项（如“7 个图标：a,b,c,d,e,f,g”）。
3. 状态矩阵必填：每个入口至少 `初始加载 / 空 / 错误 / 未登录 / 无权限 / 离线 / 切页返回` 七态；不适用的写 `不适用 + 原因`，不得留空。同一帧只显示一种状态（优先级 `空 > 错误 > Loading`，以页面现有实现为准）。
4. 文案逐字：Toast / 空态 / 错误 / 按钮 label / contentDescription 写**原文**并给触发条件；不得用同义转述。
5. 数字必须有出处：`值 + 单位 ± 容差 @file:line`。抄不到出处的数字标 `[待确认]`，不得写成既成事实。
6. 失败三分：`可重试（网络）` / `不可重试（403、格式）` / `需登录`；各自写清用户文案、是否自动重试、重试次数上限、退避间隔。
7. 是否“已实现”只认代码：文档写“支持/自动/已实现”必须能 grep 到实现与验证；未实现写「未实现（预留）」或 `[待确认]`，不得与已实现混排。
8. 快照数字（测试数/守卫数/截图）不得手抄：写“命令 + 日期”，以 README/HANDOFF 为单点（本表 §3 的阈值除外，它们带代码出处）。
9. 已删除的入口（发现页、底部 MV Tab、底部搜索 Tab）不得出现在“当前”正文；只能留在带日期的“历史”段落。
10. 改代码阈值 → **同提交**改本表与对应设计/测试文档。

## 2. 禁用/改写词表

| 禁用写法 | 为什么不行 | 必须改成 |
|---|---|---|
| 正常 / 正常显示 / 正常工作 | 无判据 | 具体字段、文案、样式、可见节点 |
| 合理 / 适当 / 尽量 / 友好 / 清晰 / 流畅 | 无阈值 | 数值，或“无固定值，按 …取值” |
| 统一处理 / 统一走公共组件 | 没点名 | 唯一组件名 + 全部调用方清单 + 禁止路径（第二个实现） |
| 失败回退 / 自动重试 | 没顺序/次数 | 回退到哪、顺序、最多几次、退避多久、用户看到什么 |
| 必要时 / 按需 / 视情况 | 没触发条件 | 触发条件（哪个值、哪个状态） |
| 等 / 等等 / 其他 / 多种 | 没穷举 | 编号清单或明确排除项 |
| 约 N / 建议 N / N 左右 | 不是阈值 | 精确值 + 比较符 + 出处；无出处标 `[待确认]` |
| 支持多种状态 | 没枚举 | 枚举全部状态名 |
| 同上 / 见上 / 略 | 不可重放 | 重述或给文件:行链接 |
| 已验证 / 应该没问题 | 无证据 | 命令 + 输出数字 / 截图路径 / 用户原话+日期 |

写法对照（本轮实际改过的 8 条）：

| 原句 | 改后（可直接判定的句子） |
|---|---|
| `±30s 窗口加载、10s 增量` | 弹幕窗口 `[pos−30s, pos+60s]`；`|pos−center|>20s` 重拉窗口；`after_id` 增量每 10s；位置采样 160ms（`MoviePlayerScreen.kt:421-422,1653,1660`） |
| `拖动歌词 → 暂停自动滚动 3s 后恢复` | **未实现**（`LyricsPane.kt` 无拖拽/逐行点击）；当前只有点歌词区回封面（`PlayerScreen.kt:421`）。文档不得写成已有功能 |
| `弱网自动降清晰度并给出人话提示` | **未实现**：`autoQuality` 是高级 JSON 预留项、无效果（`PlaybackSettingsScreen.kt:648`）。当前只有网络失败退避重试与换源 |
| `首页 Banner 高度约 160dp，右下角指示点` | 16:9 `aspectRatio`；指示点左下（当前 6dp / 其余 4dp）；`banners.size>1` 每 4000ms 自动前进一项 |
| `长按全屏 3 秒` | 1500ms（R-438；`FULLSCREEN_LONG_PRESS_MS = 1500L`，`MoviePlayerScreen.kt:166`）；C-106/D-61 的 3s 已过期 |
| `控件 2 秒自动隐藏` | 仅当 `controlsVisible && (isPlaying||playWhenReady) && !showDanmakuPanel && !sliderDragging && !seeking && !skipDialogOpen` 时 `delay(2000)` 后隐藏；暂停常驻（`MoviePlayerScreen.kt:1630-1640`） |
| `空/错误/下拉刷新/触底加载使用公共容器` | 空态「暂时没有目录」；失败文案见 §4；触底空页 `hasMore=false`（`ZJiaHomeScreen.kt:123`、`ZJiaApi.kt:114,197,203`） |
| `视频也按尾 3s 归零` | 视频走 `VideoResumePolicy`：≤1s→0、duration≤0→0、≥duration−5000→0；音频才用尾 3s（`VideoResumePolicy.kt:8-31`、`ZJiaHistory.kt:40-48`） |

## 3. 已证实数值阈值总表（2026-12-23 逐条对照代码）

| ID | 值 | 语义 | 代码出处 |
|---|---|---|---|
| V-01 | 5 000 ms | 视频距尾 ≤5s 从头；开头 ≤1s 从头 | `app/src/main/java/cn/mmusic/app/data/resume/VideoResumePolicy.kt:11,14-15` |
| V-02 | 1 000 ms | 续播“开头 1 秒内”判定（`<=`） | 同上 `:14`、`ZJiaHistory.kt:41` |
| V-03 | 3 000 ms | Z家**音频**距尾 ≤3s 从头 | `data/zjia/ZJiaHistory.kt:44` |
| V-04 | 33 × 150 ms ≈ 4.95 s | 进度写盘节拍（快照/听书/本地/Z家一次写） | `player/Playback.kt:926-933` |
| V-05 | 100 | 听书历史条数上限；`resumePosition` 要求 pos≥5s 且 <dur−5s | `data/ximalaya/listen/ListenHistoryStore.kt:37,92` |
| V-06 | 200 | 音乐历史 / Z家历史 / Z家收藏 / 影视历史的条数上限 | `PlayHistory.kt:15`、`ZJiaHistory.kt:113`、`ZJiaFavorites.kt:67`、`MovieHistoryStore.kt:28` |
| V-07 | 50 / 100 / 300 / 12 | 影视收藏 / 电台收藏·历史 / 电台最近搜索 | `MovieFavoriteStore.kt:13`、`RadioStores.kt:28,82,137` |
| V-08 | −30 s .. +60 s | 弹幕读取窗口（**不是**对称 ±30s） | `ui/movie/MoviePlayerScreen.kt:421-422` |
| V-09 | 20 s | `|pos−center|>20s` 才重拉弹幕窗口 | 同上 `:1653` |
| V-10 | 10 s | 弹幕增量（`after_id`）轮询间隔 | 同上 `:1660` |
| V-11 | 160 ms | 弹幕位置采样间隔 | 同上 `:1645` |
| V-12 | 2 | 首页目录摘要并发 `Semaphore(2)` | `data/zjia/ZJiaApi.kt:52-53` |
| V-13 | 3 | 直链音频时长解析并发 | `player/MediaDurationStore.kt:15` |
| V-14 | 1 500 ms | 长按视频画面/内容区进入全屏（R-438 由 3s 改） | `ui/movie/MoviePlayerScreen.kt:166` |
| V-15 | 140 dp / 200 dp | 内容区下拉进入小窗阈值 / 最大下拉；视频区下滑 80dp | 同上 `:272-273`；`verify_fixture.py` |
| V-16 | 2 000 ms | 控件自动隐藏延迟（见 §2 的行内条件） | 同上 `:1638` |
| V-17 | 30 000 ms | 暂停 ≥30s 后点播放需重取详情（普通影视；Z家原位恢复） | 同上 `:1049` |
| V-18 | std≥6 且 `|mean−基线|≥15` | smoke 顶部视频区像素差断言（20 次 × 1s，共 20s） | `scripts/smoke.py:68-76` |
| V-19 | 800 ms / 1.5 s ×6 | `wait_growth` 位置增长判据 | `scripts/verify_playback.py:170-177` |
| V-20 | 16×0.8s / 14×0.6s | 等 PLAYING ≈12.8s / 等状态 ≈8.4s | `scripts/verify_playback.py:182-187,266-271` |
| V-21 | 15 s 超时；±15 s 容差 | `verify_movie_current` 等待 / 继续观看 HH:MM ↔ media_session position | `scripts/verify_movie_current.py:18,155` |
| V-22 | 20 × 0.6 s = 12 s | 等 PLAYING 最长时间 | 同上 `:137-141` |
| V-23 | 4000 ms | Banner 自动轮播间隔（`banners.size>1`） | `ui/home/HomeScreen.kt:539-591` |
| V-24 | 600 / 840 dp | 海报网格列数分界：<600→3，<840→4，否则 5 | `ui/theme/Dimens.kt:27-33` |
| V-25 | 1900..2040 | 影视年份筛选项范围 | `ui/movie/MovieCategoryScreen.kt:370` |
| V-26 | 每页 20 / 最多 1000 | 影视评论 UI 每页 20；最新/最热本地扫描上限 1000 | `data/api/CommentRepository.kt:55-142` |
| V-27 | 7..15 位数字 | 评论昵称脱敏仅对 7–15 位数字生效（见 §4 规则） | `data/zjia/ZJiaCommentApi.kt:183-202` |
| V-28 | 64 KB / 32 MB | 章节探测首段 Range / moov 上限 | `data/chapters/ChapterRepository.kt`（DESIGN-CHAPTERS §2.2） |
| V-29 | 16 条 | 章节内存 LRU 条数 | `data/chapters/ChapterRepository.kt`（DESIGN-CHAPTERS §2.2） |
| V-30 | ≤4（当前+4=5） | 根栈保留 composition 的页面数（`stackVisibleIndex−index>4` 才丢） | `ui/AppRoot.kt:1347-1352` |

> 以上为本地实读代码所得（2026-12-23）；下一轮改动代码阈值时必须同提交更新本表。

## 4. 已证实文案/行为（抽录，示例）

| 场景 | 原文案/行为 | 出处 |
|---|---|---|
| Z家 VIP 门禁 | 「只有VIP用户才能浏览」 | `ui/zjia/ZJiaVipGate.kt:19` |
| Z家首页空 | 「暂时没有目录」 | `ui/zjia/ZJiaHomeScreen.kt:123` |
| Z家首页 status≠1 | 「Z家首页加载失败」（message 优先） | `data/zjia/ZJiaApi.kt:114` |
| Z家网络异常 | 「Z家暂时无法访问，请检查网络后重试」 | 同上 `:197` |
| Z家 HTTP 失败 | 「Z家服务暂时不可用（HTTP n）」 | 同上 `:203` |
| 评论空态 | 「暂无评论」 | `ui/comment/CommentScreen.kt:227` |
| 评论未登录输入框 | disabled，占位「登录后才能评论」 | 同上 `:317` |
| 评论删除 | 成功「已删除」并 `initialLoad()`；失败「删除失败：<msg>」 | 同上 `:248,253` |
| 影视搜索空 | 「没有找到相关影视」；失败「搜索失败」 | `ui/movie/MovieSearchScreen.kt:93,201` |
| 影视评论脱敏 | 数字 7–15 位才脱敏；`+86`/`86` 13 位先去国码；11 位 `158****5253` | `data/zjia/ZJiaCommentApi.kt:183-202` |
| 继续观看卡（R-638） | 「继续播放 · 音频/视频」；「上次听到 / 上次看到 mm:ss / mm:ss」；取最后播放（updatedAt）且 resumeMs>0 的条目，音频/视频皆可；仅 `durationMs>0` 显示进度条 | `ui/zjia/ZJiaHomeScreen.kt:143-204` |

## 5. 设计文档逐份审计台账（26 份，含归档 1 份）

| 文档 | 本轮结论 | 本轮改动要点 | 遗留 `[待确认]` |
|---|---|---|---|
| DESIGN.md | 功能设计 F-01..F-49；14 处与代码不符 + 状态矩阵缺 3 列 | Banner 16:9/轮播、每日推荐行卡、Banner 卡片 targetType 分派、播放页图标 6+5=11、删除“更多”菜单、歌词手势、栈保留 5 层、状态矩阵补列、删除发现/底部 MV·搜索 Tab 入口 | 无 |
| DESIGN-LAYOUT.md | 模块枚举缺 ZJIA、迷你条判定、状态机、守卫数 19→307 | 按 `(route.module, track.source)` 画迷你条规则；状态机四态与优先级；守卫写“跑命令”不写死数 | 无 |
| DESIGN-ICONS.md | 图标语义表缺状态列 | 补 `contentDescription`/选中态/出现条件；歌词是 `showLyrics` 不是新页 | 无 |
| DESIGN-LISTEN.md | §5 首页描述是旧版（分类/频道 tab）；5→6 图标；数字过期 | 首页改 feed+6 图标；写清 4.95s 写盘/100 条/5s；删固定测试数 | 无 |
| DESIGN-LISTEN-HOME.md | 5 图标（少电台）；“约 45 张”；刷新失败行为模糊 | 6 图标；把“8 组/约 45 张”标为调研快照、验数据的“条数=接口”，不设上限 | 空结果刷新文案 |
| DESIGN-LOCAL-TAGS.md | 结果码与提示是散文；压缩参数缺 | 逐字写 5 种 WriteResult 文案；`CoverUtil.compress(1200,88)`；断网跳过 | 无 |
| DESIGN-AUTH.md | 待办与“已接”矛盾；密码明文可切换（假）；手机号接口待提供（已实现） | 待办改 `[x]`+文件；密码框固定掩码；PhoneNumberProvider 说明 | 无 |
| DESIGN-XIMALAYA-LOGIN.md | “退出语义需明确/建议”“需确认方案”已是既成事实 | 改「已确认」；补退出语义与二维码三状态码/1500ms 轮询 | 短信/GeeTest 真实成功未验 |
| DESIGN-COMMUNITY-SKINS.md | “建议表名”已落 SQL；`active≤20`/频率限制未实现 | 改实际 SQL 文件；只写已实现的 `pending≤3`，其余标「未实现」 | 无（512px 在 `SkinCommunity.php:250`；R-602 限额已实现） |
| DESIGN-SKIN-WEB-DELIVERY.md | 只有 happy path | 补 8 位码规则/30 分钟/一次性/上限 5 与 5 个错误文案 | 无 |
| DESIGN-ZJIA.md | 私发状态停在 1.00.018；目录“自动播首条”（R-593 已改）；±30s；视频尾 3s | 状态改 1.00.019；autoPlay 走 `ZJiaDirectoryResume.pick`；弹幕窗口 −30/+60、|Δ|>20s；音频 3s/视频 5s 分列；状态矩阵 | 目录 count 与返回数不一致（服务端） |
| DESIGN-MOVIE.md | 年份 1900..今年+1 vs 2040；搜索 API 旧；两个 §9；控件显隐无条件；选区策略 | 年份 1900..2040；搜索 `user/vod_search?wd&page&limit=30`；HLS 章节改 §10；补暂停常驻/30s 重取/续播两入口 | 无 |
| DESIGN-VIDEO-MINI.md | 逐集播 artworkData（R-584 已禁）；30s 条款未分 Z家 | 改为只当前集、切集重放；30s 分支写普通/Z家两种 | 无 |
| DESIGN-PLAYBACK.md | 承诺弱网自动降清晰度（未实现）；重试无数值；“约 5 秒” | 标未实现（autoQuality 预留）；写退避 800/1600/3200 与重试 2 次；写 33×150ms | 无 |
| DESIGN-CHAPTERS.md | Z家视频走 MoviePlayerScreen 后无章节接入；点击章节不改播放状态 | 改现状（R-597）；**R-599（1.00.020）已补 Z家视频章节入口**；seek 不改 play/pause | 无（R-599 已实现） |
| DESIGN-COMMENTS.md | 脱敏只写 11 位；无每页/空态/未登录 | 按代码写 7–15 位规则 + +86；每页 20；空态/未登录文案 | 是否要在窗口外删“我的弹幕” |
| DESIGN-GLOBAL-RADIO.md | 睡眠定时无时长/上限；缓存 80 条其实是整表清空；热门搜索本地常量 | 补 15..120+1..480 分钟；TTL 300s、>80 全清；热门搜索本地常量 | 无 |
| DESIGN-FG-01-MOVIE-COMMENTS.md | 每页数/排序值/游客行为缺 | 写每页 20、sort 0/1/2、未登录禁用输入、`total` 取法 | 错误码文档定义 |
| DESIGN-FG-02-LOCAL-HISTORY.md | “来源”展示（代码不展示）；旧记录点击行为 | 写实际行字段；旧无 localUri 记录走在线 `playQueue` | 旧记录是否回查本地 |
| DESIGN-FG-03-DANMAKU-DELETE.md | “我的弹幕”是“当前窗口内”；删除不去本地缓存 | 写清当时窗口范围 + 160dp；**R-600/R-601（1.00.020）已改整集 + `DanmakuStore.remove`** | 无（R-600/R-601 已实现） |
| DESIGN-OPS.md | “无自动告警”与已配 GlitchTip 冲突；待决策已定 | 标历史起点；迁到已决 D-154..D-159 | 无 |
| DESIGN-TECH.md | 栈 4 层、切 tab 重建、仅 MP3/FLAC、错误收敛笼统 | 5 层/切 tab 保留；MP3/FLAC/M4A/MP4/M4V；错误表（IO 不上报、非 IO captureNonFatal） | 无 |
| DESIGN-DATA.md | 冷启动无条件、损坏“清空”、MP4/M4A 不写、history 缺 durationMs | 补 `continuousPlayback=true` 门控；解析失败 return null 不删行；加 `durationMs`；改 m4a/mp4 可写 | 是否要清坏快照 |
| DESIGN-API.md | 匿名“部分接口”无表；URL 缓存“不要跨太久”无阈值；评论排序无页大小 | 匿名可读/需登录表；URL map 无 TTL（写清）→ 标待确认；排序扫描 1000/页 100 | 评论 sort 分页上限 |
| DESIGN-v0.2.md | 归档旧版 | 不在现行范围（文件头已标归档）；不逐条修 | — |
| DESIGN-TEST.md | 见 §6 测试约束 | 新增 §4.10–4.13 细节密度标准/阈值/审计 | 见审计报告 |

## 6. 测试文档「要求与约束」的细节标准（与 DESIGN-TEST.md §4.10 同文）

1. **一条约束 = 五元组**：`判据（布尔表达式+阈值/容差）｜量测（可直接复制执行的命令+selector）｜通过条件｜失败条件｜证据路径`。
2. 数字带单位、容差、出处：`值 + 单位 ± 容差 @file:line`。
3. **状态矩阵定义**：`已有` 必须带 `script+args+最后运行 git sha+stdout 计数`；`部分` 必须点出缺哪个入口/状态/字段；“可复现”=同命令 exit 0 且数字一致。
4. **数据核对写成表达式**：`UI selector 的文本 == normalize(response.path, fn)`；每条用例至少 1 个正例 + 1 个否定分支（空/缺字段/离线/未登录/失败），并写归一函数（`dt/1000 → m:ss`）。
5. **时间类约束三件套**：最大等待 Ns + 轮询间隔 ms + 次数；超时 → FAIL（不是 SKIP），并记录最后 `dumpsys media_session`/logcat 原文；`SKIP` 只限有字段说明的环境前置。
6. `PASS@version` 必须含输出片段/截图路径/确认日期；“用户确认”要原话 + 日期 + APK sha + 逐项范围；历史证据标 sha，未重跑不得写“当前”。
7. 文档一致性由程序守门：`python3 scripts/check_doc_detail.py`（当前 `docs/DESIGN*.md`/`docs/TEST*` 关键条目/计数）——详见该脚本。
