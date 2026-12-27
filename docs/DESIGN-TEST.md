# mMusic 测试文档编写要求

> 基础版本：0.9.307；当前测试事实以 `TEST_PLAN.md`、`TEST_COVERAGE.md`、`TEST_CASES.md` 和 2026-12-23 的 R-575..R-596 报告与 1.00.013 Release 报告为准：**当前公开 1.01.006 / 495（R-612/R-613/R-614；用户真机通过）**：1.01.006 的 JVM **376 / 0 failed / 6 skipped / 78 类**、UI 契约 **331/331**、一致性/复用 **102/102**（1.00.013 为 JVM 343/70 类、UI 279/279、一致 99/99）；R-526 矩阵 **103 项（101 已有/0 部分/2 非范围，gap=0）**；0.10.000 完整发布（JVM 260/53、UI 127、仪器化 7/0、smoke 17/0）保留为历史。R-574 Phase 1 已按目标变更收口，原 Uptime/备份验收未执行。R-526 第二档矩阵仍要求覆盖全部已实现功能/数据/状态矩阵；ZJia 已并入 R-526 §1.8（103 项，101 已有/0 部分/2 非范围，gap=0）；更细的第一档矩阵见 `projects/mMusic/TEST_MATRIX-ZJIA.md`。
> 一致性与复用门禁的通用合同见 `~/.dsh/GLOBAL-PLAYBOOK.md` §6.1.1；mMusic 的具体组件、脚本、计数和例外见 `projects/mMusic/CONSISTENCY_CONTRACTS.md`，不得把 mMusic 组件名当作其他项目的通用规则。
> 配套：`docs/DESIGN.md`（功能点）、`docs/DESIGN-API.md`（字段级 mapping）、`docs/DESIGN-DATA.md`（存储结构）。
> 目标：任何一条用例，**换一个人拿着文档就能重放**，并能判断「界面信息是否正确」与「数据是否与接口一致」。
> 现有资产：`projects/mMusic/TEST_PLAN.md`（方案）、`projects/mMusic/TEST_CASES.md`（按版本追加，当前含 0.9.398 LISTEN-60…67、0.9.397 LISTEN-49…59 及历史用例）、`scripts/full_test2.py`（历史执行器）、`scripts/verify_*.py`（当前专项设备 E2E）。

---

## 4.1 文档体系与职责

| 文档 | 职责 | 维护时机 |
|---|---|---|
| `docs/DESIGN*.md` | 功能/接口/数据/架构**事实来源** | 功能或接口变更的同一提交 |
| `projects/mMusic/TEST_PLAN.md` | 测试分层、断言标准、覆盖策略 | 策略变化时 |
| `projects/mMusic/TEST_CASES.md` | **逐控件用例**（本文重点）+ 执行记录 | 每次新增功能/修复、每轮验收 |
| `projects/mMusic/test-report-full/results-batch2.json` | 执行器结果（机器可读） | 每次回归自动追加 |
| `projects/mMusic/test-report-full/checkpoints/` | 失败截图 | 执行器自动保存 |

关系：**功能点（F-xx）→ 用例（xx-nn）→ 执行记录（第 N 节）→ 结果 JSON**。四者必须能互相追溯。

---

## 4.2 用例的强制结构

每条用例是一个表格行，必须有 4 列：

```markdown
| 编号 | 控件/操作 | 操作后界面预期（信息 + 式样） | 数据核对 |
```

### 4.2.1 ① 界面预期（进入时看到什么）

必须写清：

1. **信息**：显示哪些字段（名称、数量、排序、单位）、每项来源（可引用 `DESIGN-API.md` 的行）；
2. **式样**：按 `DESIGN.md` §1.4 的设计令牌写（尺寸/字号/颜色/圆角/位置），不能写「看起来正常」；
3. **状态**：加载态 / 空态 / 错误态 各自显示什么。

反例（不合格）：「进入歌单页，显示歌单信息。」
正例：「页头显示封面（约 500px 源图，`?param=500y500`）、歌单名（`titleLarge`，2 行截断）、创建者昵称 + 头像（24dp 圆形）、播放量（`12.3万`）、曲目数（`50 首`）；列表行高 64dp，封面 44dp 圆角 8dp。」

### 4.2.2 ② 操作后预期（点了之后变成什么）

必须写清：跳转目标（哪个页面/弹层）、状态变化（选中态/开关/图标）、列表变化（数量/顺序）、提示（Toast 文案）、以及**不发生变化的部分**（防止误伤）。

反例：「点击播放按钮，开始播放。」
正例：「点『播放全部』→ 打开播放页；首曲 = 列表第 1 首（若开启续播则从上次位置）；播放按钮变暂停；迷你播放条出现，标题与首曲一致。」

### 4.2.3 ③ 数据核对（界面值 = 接口字段）

**这是硬性要求**：每条用例至少写一组「界面值 ↔ 接口/存储字段」，格式：

```
接口 `GET /playlist/detail` → 响应块 `playlist` → 键 `name` = 页面标题
```

要求：

- 写出**接口 + 响应块 + 键**（见 `DESIGN-API.md` 的路径写法）；
- 有转换时写出规则（如 `dt/1000` → `m:ss`，`http→https`，`playCount` 万位格式）；
- 本地数据写 `DESIGN-DATA.md` 的字段（如 `DownloadItem.sizeBytes`）；
- 无法自动核对时（如外部接口变化），标注「需人工对照接口响应」。

示例：

```markdown
| Q-16 | 视频操作栏「收藏」 | 全屏下方显示书签图标；点击变实心 + Toast「已收藏」；重启后仍实心 | 数字 vid → `GET /mv/sub?mvid=&t=1` 返回 code=200；收藏态来自 `GET /mv/sublist.data[].vid`；hex vid 用本地 `VideoSubStore.vids` |
```

### 4.2.4 文件标签/通知断言（R-229/R-250）

- 下载后必须用 `ffprobe` 断言 `title/artist/album/lyrics(NETEASE_ID)/attached_pic`；
- 写标签后必须 `ffmpeg -f null` 解码通过；
- 视频下载后必须确认 ExoPlayer 可播（`state=PLAYING`，无 `player error`）；
- 通知断言：`dumpsys notification` 的 `android.largeIcon` 非空；
- 下载结束断言：Toast 文案（成功/失败/跳过）出现且批量只一条。

### 4.2.5 状态保留断言（R-225）

列表→详情→返回的用例，除三段式外必须补一条「返回后」断言：

- 记录离开时首条可见项/滚动位置；
- 返回后断言停在同一位置、且**不出现加载态**（数据未重新请求）；
- 隐藏层不得响应触摸与返回键（可用多点/返回键验证）。

### 4.2.6 ④ 全流程（涉及多步时必须写）

凡是「点击后还有后续操作」的功能点，用例里要写出完整链路（可放在同一行的「界面预期」中，或单独写一条流程用例）：

```text
播放页点下载 → 通知出现 → 我的→下载管理出现该曲 → 点播放进本地播放 → 删除后行与文件消失
```

覆盖：**前置条件 → 每步操作 → 每步预期 → 终态**。

---

## 4.3 编号与分组

| 前缀 | 范围 |
|---|---|
| `H-*` | 首页 |
| `P-*` | 播放页 |
| `L-*` / `AL-*` / `AR-*` | 歌单 / 专辑 / 歌手 |
| `R-*` | 电台 |
| `V-*` / `Q-*` | 视频列表 / 视频与 MV 播放页 |
| `S-*` | 搜索 |
| `C-*` | 评论 |
| `M-*` / `SET-*` | 我的 / 设置 |
| `LOC-*` / `HIS-*` / `D-*` | 本地 / 历史 / 下载 |
| `T-*` | 标签/地址校验/播放一致性/游客模式/copy 等新专项（19.6–19.15） |
| `ST-*` | 稳定性 |
| `DATA-*` | 数据专项（跨页面的字段核对基准） |

规则：

1. id 全局唯一，**不得复用**；新增功能用新号（如 `C-13`），不修改旧 id 含义；
2. 新功能用例按版本放进对应小节（19.5 0.9.158–0.9.209；19.6–19.15 为 0.9.210–0.9.219 的 `T-*` 专项），新增 id 不复用；
3. 每个版本在「19.4 覆盖矩阵」加一行：版本 → 功能 → 用例 id；
4. 追加后跑校验脚本：id 唯一、矩阵版本不重复、节号升序、内部引用节号存在。

---

## 4.4 用例评审清单（写完自检）

- [ ] 有 ①界面预期（信息+式样）、②操作后预期、③数据核对 三段；
- [ ] ③ 写出了接口 + 响应块 + 键（或本地存储字段）；
- [ ] 涉及多步的有「全流程」；
- [ ] 写明了加载/空/错误/未登录/离线中至少相关的边界；
- [ ] 没有「正常」「看起来对」「应该」这类不可判定的词；
- [ ] 别人按文档能重放（入口路径、控件文案、可点击区域明确）。

---

## 4.5 执行记录模板

每轮验收在 `TEST_CASES.md` 末尾追加一节：

```markdown
## <序号>. <主题>（<版本>，<日期>）

> 环境：emulator-5554 / Android 16 / versionCode xx / 账号 tonyblies
> 证据：截图 /tmp/mmv/xxx.png；UI dump 见下表；logcat 关键行

| 用例 | 结果 | 实测证据 | 备注 |
|---|---|---|---|
| Q-19 | PASS | EditText bounds `[69,1380][857,1506]`；键盘顶 1518 | 三处一致 |
| H-07 | FAIL | 歌单网格 0 个 | 待复现 |
```

要求：

| 项 | 必须 |
|---|---|
| 环境 | 设备、系统、versionCode/Name、账号（登录态影响结果） |
| 证据 | 控件 bounds（`uiautomator dump`）、`dumpsys media_session` 状态、logcat 关键行、截图/录屏路径 |
| 结论 | PASS/FAIL；FAIL 必须写**根因**（能定位到代码/接口），不能只写「偶现」 |
| 限制 | 环境依赖（如登录态排序差异）显式标注 |
| 清理 | 测试产生的评论/下载/收藏要清理并记录 |

---

## 4.6 证据标准

| 断言类型 | 证据 |
|---|---|
| 界面元素/位置 | `uiautomator dump` 的 `bounds` + 截图 |
| 播放状态 | `dumpsys media_session` 的 `state=` + 通知截图 |
| 数据准确性 | 接口原始响应（curl / 代理）+ 界面值；或 App 内 logcat 打印的解析值 |
| 动画/过渡 | 录屏 + 抽帧（`ffmpeg -vf fps=6`） |
| 下载 | `adb shell ls -l /sdcard/Movies/mMusic/video` + `DownloadStore` 索引 + MediaStore 查询 |
| 存储结构 | `run-as`/导出 SQLite 或 SP 文件（调试包） |

---

## 4.7 回归执行器规范（`scripts/full_test2.py`）

### 4.7.1 用法

```bash
# 全量（M-04 退出登录永久排除）
python3 scripts/full_test2.py --only "$(cat /tmp/mmv/all_minus_m04.txt)"

# 断点续跑
python3 scripts/full_test2.py --only "..." --resume

# 指定用例
python3 scripts/full_test2.py --only H-01,H-07,Q-19

# 列出用例
python3 scripts/full_test2.py --list
```

### 4.7.2 输出与结果

- 控制台逐条：`PASS 用例 说明 | 证据` / `FAIL ...`；
- 结果文件：`projects/mMusic/test-report-full/results-batch2.json`，每条 `{id, desc, pass, detail, sec}`，**每条完成即落盘**；
- 失败截图：`projects/mMusic/test-report-full/checkpoints/fail-<case>.png`。

### 4.7.3 执行约束

| 项 | 要求 |
|---|---|
| 前置 | 安装目标版本、已登录、网络可用、屏幕解锁 |
| 排除 | `M-04`（退出登录）永久排除，会清真实账号 |
| 已知 | H-06 偶发（等待放宽）；H-18 登录态与匿名接口首行不同（预期受阻） |
| 并发 | 执行器独占设备，期间不要手动操作或并行跑其他 adb 命令 |
| 已知基线 | 0.9.175 全量 92/128 通过（用例后来扩到 **345 条**，执行器仍停留在旧导航假设；补跑前需先修 `full_test2.py`） |
| 新增专项 | 0.9.210–0.9.219 的 `T-*`（19.6–19.15）多数为手动验收，已记录在 TEST_CASES§43–§52；不要把旧执行器结果当这些用例的验收 |
| 时长 | 约 50s/条，345 条约 4–5 小时 |

---

### 4.7.4 0.9.209–0.9.219 的测试增量

| 版本 | 主题 | 用例小节 | 验收记录 |
|---|---|---|---|
| 0.9.210 | SAF 批量补标签 / `.pending-` 过滤 | 19.6（T-01～T-05） | §43 |
| 0.9.211 | 音频播放页 MV 预览/全屏顶部下载 | 19.7（T-06/T-07） | §44 |
| 0.9.212 | 播放地址校验（试听换全曲、短歌放行） | 19.8（T-08～T-10） | §45 |
| 0.9.213 | 下载复刻远端校验（试听换 match、视频预检） | 19.9（T-11～T-13） | §46 |
| 0.9.214 | 游客模式 + 匿名实测试听→match | 19.10（T-14～T-18） | §47 |
| 0.9.215 | 播放页显示播放地址 | 19.11（T-19～T-21） | §48 |
| 0.9.216 | 复制播放地址图标 | 19.12（T-22/T-23） | §49 |
| 0.9.217 | 连续切歌/列表跳转一致性 | 19.13（T-24～T-27） | §50 |
| 0.9.218 | 视频/语音/MV 索引 + copy 位置 | 19.14（T-28～T-31） | §51 |
| 0.9.219 | 地址行移除 + 图标行自适应 | 19.15（T-32/T-33） | §52 |
| 0.9.220 | 歌单收藏反馈 / t=2 / 游客提示 | 19.16（T-34～T-36） | §53 |
| 0.9.221 | 专辑收藏 / 歌手关注 / 电台订阅反馈 | 19.17（T-37～T-39） | §54 |

## 4.8 版本与变更流程

```
需求（REQUIREMENTS 原文）
  → 设计更新（DESIGN/DESIGN-API/DESIGN-DATA）
  → 实现 + 用例（TEST_CASES 19.5/19.4）
  → 实机验收（执行记录节）
  → 回归（full_test2.py，结果 JSON）
  → 发布（CHANGELOG + HANDOFF）
```

硬性要求：

1. 需求原话进 `REQUIREMENTS.md`（不删，状态更新）；
2. 用例与实现同一版本合入；
3. 执行记录必须对应到具体 versionCode；
4. 失败用例在修复版本中复跑，并记录「修复前后对比」；
5. 测试文档变更后跑校验脚本（见 4.3-4）。

---

## 4.9 缺陷闭环

| 步骤 | 产出 |
|---|---|
| 发现 | 用例 id + 现象 + 证据（bounds/logcat/截图） |
| 定位 | 根因（代码位置/接口字段/数据语义）→ 写入执行记录或 LESSONS |
| 修复 | 需求状态更新；新增/修改用例（回归重点 19.2） |
| 验证 | 修复版本实机复跑（同 API level / 同 fixture）；补自动化断言：用例 id + 断言表达式 + 复跑命令 + 输出；无法自动化的写「人工：步骤/判据」 |
| 沉淀 | 教训写 `LESSONS.md`（场景/原因/做法，可执行） |


---

## 影视/弹幕补充

- 用例节：`TEST_CASES.md` 19.46–19.51；
- 必测：排序后下一集/自动下一集、历史续播、弹幕窗口/发送后关闭、播放源 403 提示、防熄屏；
- 不能把 `full_test2.py` 的音乐结果当影视验收。


## 0.9.398 测试重点（R-482..R-488）

- **新增资产**：`app/src/androidTest/assets/tag_test.m4a`、`tag_test_cover.jpg`；`LocalTagWriterInstrumentedTest` 先用本应用插入 MediaStore，再写/回读 m4a 的标题/歌手/专辑/歌词/封面。
- **JVM 221 / 0 failed / 6 skipped（41 类）**：来源识别（`LocalLibraryTest`）、喜马拉雅 baseInfo（`ListenParsersTest`）、MP4 歌词回读（`MediaTaggerTest`）。
- **仪器化 7 / 0**：新增 app-owned m4a 回写；原 LibraryBrowser/本地/登录/底栏用例回归。
- **设备实测**：听书已带 tag m4a `source=ximalaya need=false`、无网易补全；去 tag m4a SAF `written=true verified=true` + ffprobe；音乐播放页第五个歌词按钮点击显示/关闭歌词；`scripts/smoke.py` 本地 release 与 CI 资产各 17/0。
- **未覆盖**：真实账号写入（评论/删除/付费）、真实外部存储授权、极端 MP4、旧下载迁移；仍按 `TEST_PLAN` 边界标注。
- **文档维护**：新增/删除测试资产必须同步 `TEST_CASES`、`TEST_COVERAGE`、`TEST_PLAN`、本文件与 `DOC-INDEX`；用户要求“全部文档”时，逐份 grep 版本号/测试计数/旧待发布字样。

## 0.9.399 测试重点（R-491–R-495）

- **固定 Header**：音乐首页/影视首页滚动后 header 节点 bounds 不变；Header 不作为 `LazyColumn` item。证据为模拟器滚动前后 UiAutomator 节点 + 截图 `01-music-header-fixed.png` / `02-movie-header-fixed.png`。
- **影视分类标签**：上划后 root/child/类型/地区/年份/语言/时间/人气/评分节点消失，下划恢复；标题“影视分类”始终固定。截图 03/04/05。
- **我的影视收藏**：用真实收藏数据（“功夫2026”）验证 `MoviePosterCard` 显示 Douban 封面（带 headers）；点击打开共享 `MoviePlayerScreen`，可见播放/暂停、返回、收藏、选集、简介。截图 06/07。
- **回归**：`MoviePlayerVisibilityTest` 4 条 JVM 断言（Mine/Movie 可见；Home 不可见；最小化/覆盖隐藏）；静态守卫 `scripts/check_ui_contracts.py` 19 项通过并接入 CI；JVM 225/0/6（42 类）、仪器化 7/0。
- **共享组件回归（R-496）**：公共组件修改必须覆盖全部调用方/入口/状态的功能、数据、场景全流程；未完成全场景全流程回归不得发布。
- **自动化边界**：真实收藏封面依赖网络与 Douban Referer；无网时只能验证 fallback，不把无网结果当封面通过。
- **发布复核**：CI 50377911838；tag v0.9.399 = f6604df；sha ca3ddb2f…；线上 436；CI 资产 smoke 三次（16/1、16/1、17/0），保留首帧抖动风险。
- **R-495**：CI checkout sparse-checkout 已验证（`50386584296`；需包含 docs/official-skins）。

## 0.9.400 测试重点（R-497）

- **可见性状态**：`shouldShowMoviePlayer` 只看 playerOpen/minimized/coverCount，不按 tab；`moviePlayerTabActive` 单独测 MediaSession 归属。
- **静态守卫**：`check_ui_contracts.py` 56 项；新增 ui/movie 禁 AppCover/CoverCard、可见性不依赖 tab 检查。
- **测试结果**：JVM 224/0/6（42 类，`MoviePlayerVisibilityTest` 3 条）、仪器化 7/0、CI 资产 smoke 17/0；报告 `TEST_REPORT_2026-12-19-0.9.400-STRICT-UI.md`。
- **边界**：首帧封面尚未接入影视共享视频层；本次保留 seek 补一帧兜底。0.9.400 不代表“小窗黑屏”已做最终视觉修复。

## 0.9.404 测试重点（R-498/R-499/R-501/R-502/R-503/R-504）

- 真机测试：用户确认全部通过；GitHub Release 资产为用户测试过的同一份本地签名包。
- JVM 224/0/6；静态 UI 契约 72/72；仪器化/smoke 按 R-500 默认未跑。
- 三档发布（R-507）：第一档默认真机包；第二/三档 `.000` tag 由 CI 构建 Release 并同步部署私有服务器。

## 0.9.407 测试重点（R-514 / R-515）

- 听书顶部电台图标可见、可点，且原听书入口不丢失。
- 7 个 Radio Browser 源按 tony 优先探测；tony 不可用时自动回退；设置页显示当前源/默认首选/全部地址；单测断言顺序。
- 搜索、标签筛选、搜索历史、收藏、历史、睡眠定时、分享、详情；`SomaFM` 真实起播；`dumpsys media_session` PLAYING；公共 MiniPlayer 出现并可进详情。
- 组件守卫：电台页面不含 ExoPlayer/MediaSession/PlayerView；页面调用公共组件；99 项静态契约。
- 数据源/cleartext：电台 http 流可播（manifest/config 放开），业务 API 仍 https；真机确认 tony 可达性与后台/锁屏播放。

## 0.9.406 测试重点（R-510 补充 / R-512 / R-513）

- 音乐 MV 队列在锁屏期间播完自动切下一支（播放器只有单条 MediaItem，但队列逻辑继续）；锁屏出现上一首/下一首控件并能切换。
- 影视锁屏显示当前剧集海报（豆瓣 Referer/UA 下载后嵌入 artworkData），不显示默认图标；影视连播不受影响。
- 本地视频锁屏封面不再沿用上一首：先播带封面音频，再播本地视频，核对锁屏标题/歌手/封面；`file://` legacy artwork 可解码并刷新。
- 自动化：JVM 225/0/6、静态 UI 契约 72/72；仪器化/smoke 未跑；真机待确认。

## 0.9.405 测试重点（R-509/R-510/R-511）

- R-509：暂停 40 秒+锁屏后点击播放恢复；回前台重 claim 会话、重绑纹理、刷新详情。
- R-510：本地视频锁屏/通知大图显示正确 MV 封面；MediaSession 标题/歌手正确。
- R-511：SAF 补标签对 `.mp4/.m4v` 走 MV/视频元数据，不把 MV id 当歌曲 id；ffprobe 回读正确。
- 自动化：JVM 225/0/6；静态 UI 契约 72/72；仪器化/smoke 未跑。

---

## 4.10 细节密度标准（R-597，强制）

> 依据：用户 2026-12-23「问题总是出在细节上」「大而化之、原则性的点到为止」。全量审计见 `docs/DOC-DETAIL-AUDIT-2026-12-23.md`，规格与阈值总表见 `docs/DESIGN-DETAIL-SPEC.md`。

**判据**：一条测试要求/约束必须写成一个**可判定的句子**：谁（入口/状态）在什么条件下做什么，看到什么，数值多少，怎么量，什么算失败。

| # | 要素 | 不合格 | 合格 |
|---|---|---|---|
| 1 | 主体/入口 | “播放页可以…” | `Route.Player` + 控件 `contentDescription` + 登录态 |
| 2 | 触发 | “操作后…” | 点击 / 长按 1500ms / 下拉 >140dp / 进入页面 / 切 tab 返回 |
| 3 | 可观察结果 | “显示进度” | 文案原文、`dumpsys media_session` state/position、节点 text/bounds |
| 4 | 数值 | “约 5 秒” | 精确值 + 比较符 + 容差 + 代码出处（见 `DESIGN-DETAIL-SPEC §3` V-xx） |
| 5 | 边界 | “至少相关的边界” | 加载/空/错误/未登录/无权限/离线/切页返回 **七态逐格**；不适用写「不适用+原因」 |
| 6 | 验证 | “测试通过” | 用例 ID / 脚本路径 / 断言表达式 / 通过阈值 / 失败条件 |

**禁用词**：`正常`、`合理`、`适当`、`尽量`、`友好`、`清晰`、`流畅`、`必要时`、`按需`、`视情况`、`等`（无编号清单时）、`约 N`（无出处时）、`统一处理`、`失败回退`（无次数/顺序时）、`同上`。
**出现即视为未写完**，按 `DESIGN-DETAIL-SPEC §2` 改写。

**用例强制补充**（在 §4.2 四段结构之上）：

1. 每条用例至少 1 个正例 + 1 个否定分支（空 / 缺字段 / 离线 / 未登录 / 失败），并写归一函数（如 `dt/1000→m:ss`）。
2. 数据核对写成表达式：`UI selector 文本 == normalize(response.path, fn)`；不写「已核对」。
3. 时间类约束三件套：**最大等待 Ns + 轮询间隔 ms + 次数**；超时=FAIL（不是 SKIP），并记录最后一次 `dumpsys media_session`/logcat 原文。
4. `PASS@version` 必须含：命令 / 输出数字 / 截图路径 / 日期。用户确认写：原话 + 日期 + APK sha256 + 逐项范围。
5. 历史证据标 sha 与版本；未重跑不得写「当前」。

## 4.11 测试约束改写对照（本轮实际改的）

| 原句 | 改后（可判定） |
|---|---|
| `隐藏层不得响应触摸与返回键（可用多点/返回键验证）` | 在隐藏层 bounds 中心 `input tap` 一次 + `input keyevent 4` 一次；断言前台 Activity 与可见节点集合与操作前**完全相同**、返回只退 1 层；重复 3 次 |
| `追加后跑校验脚本：id 唯一、矩阵版本不重复、节号升序、内部引用节号存在` | 原句提到的校验脚本不存在 → 本轮新增 `python3 scripts/check_doc_detail.py`（退出码 0 且 `doc_detail: N checks passed`，见 §4.13）；`check_test_docs.py` 的补写计划列在 `DOC-DETAIL-AUDIT §7` |
| `失败必须写根因（能定位到代码/接口）` | FAIL 行必填 `root_cause: <file>:<line>` 或 `http <status>+<field>`、`type: app|script|env`、1 条可复现命令；缺字段不算 FAIL 记录 |
| `测试产生的评论/下载/收藏要清理并记录` | 清理前/后各跑同一计数命令，报告 `before=N after=M`，列出临时 id；`after==before` 才算清理 |
| `uiautomator dump 的 bounds + 截图` | 写 `before=[x1,y1][x2,y2] → after=[…]`，同节点容差 ±2px；截图路径入表 |
| `H-06 偶发（等待放宽）` | H-06 连跑 3 次，单次轮询上限 25s；`3/3 PASS` 才通过；2/3 或超时记 FAIL |
| `失败用例在修复版本中复跑，并记录修复前后对比` | 固定列 `case_id | FAIL@ver | 失败断言 | evidence | PASS@ver | 复跑命令`；同 API level/fixture |
| `阻塞：环境不可用，需记录并跳过` | 必填 `block_reason: no_network|no_permission|no_fixture|login_state` + 命令证据 + `retry_after`；重试 1 次仍不可用才 BLOCK；不得把功能失败写 BLOCK |
| `用户确认全部通过` | 原话 + 日期 + APK sha256 + 逐项 scope；缺任一不算 |
| `CI 资产 smoke 三次（16/1、16/1、17/0）` | 17 项须**连续 3 次 17/0**；单次 FAIL 允许 1 次重试，仍非 17/0 即 FAIL 开缺陷 |

## 4.12 阈值引用（不抄第二份，不再出现无出处的数）

验证用阈值一律从 `docs/DESIGN-DETAIL-SPEC.md §3` 引用（`V-01..V-30`，每条带 `file:line`）。最高频的几条：

| 用途 | 值 | 出处 |
|---|---|---|
| 视频续播边界 | 开头 ≤1s / 尾 ≤5s / duration≤0 从头 | V-01/V-02 |
| 显式续播容差 | `HH:MM` ↔ `media_session.position` ±15s | V-21 |
| 进度写盘 | 33×150ms ≈4.95s | V-04 |
| 弹幕窗口 | −30s..+60s；`|Δ|>20s` 重拉；10s 增量 | V-08/V-09/V-10 |
| 长按全屏 | 1500ms | V-14 |
| 控件自动隐藏 | 2000ms（行内条件见 V-16） | V-16 |
| 内容区下拉小窗 | 140dp（最大 200dp） | V-15 |
| smoke 像素差 | std≥6 且 `|mean−基线|≥15` | V-18 |
| 等 PLAYING / 位置增长 | 20×0.6s=12s / 800ms 每 1.5s×6 | V-20/V-19 |
| 海报网格列数 | <600→3、<840→4、否则 5 | V-24 |

## 4.13 文档细节守门（`scripts/check_doc_detail.py`）

- 运行：`python3 scripts/check_doc_detail.py`；通过输出 `doc_detail: N checks passed`（当前 21 项）；失败 exit 1。
- 检查：spec 四段存在；26 份 `docs/DESIGN*.md` 全部在「逐文档台账」里；阈值表 ≥20 行且 `file` 引用可解析；`DESIGN-TEST §4.10` / `TEST_PLAN §0.1` 存在；R-597/C-246/D-179/L-187 已记账；设计文档（除 spec 与归档 v0.2）无 §4.10 所列禁用词；HANDOFF 有 360/75、323/323、102/102。
- 时机：发版前手动跑；**本轮不接入 `testDebugUnitTest` dependsOn**（避免改动 1.00.019 已构建的构建基线；下一版接入）。
- 补充：`scripts/check_test_docs.py`（id 唯一、节号升序、引用存在）**本轮未写**——原 §4.3 提到的“校验脚本”此前不存在，本轮只新增文档细节检查；补写计划列于 `DOC-DETAIL-AUDIT §7`。
