# 音视频公共评论组件设计（R-559..R-562）

> 状态：**已实现并发布 0.10.011 / 465（第一档 GitHub 发布，用户真机通过）；当前公开 1.01.006 继承**。
> 需求：R-559（Z家音视频评论）、R-560（用户名号码脱敏）、R-561（评论图标角标）、R-562（media_key=directUrl MD5）。
> 约束：C-108 / C-215 / C-216；决策：D-144 / D-145；教训：L-146..L-149。
> 服务端专属说明（9443 表/接口/迁移/操作清单）：`docs/ZJIA-COMMENTS-BACKEND.md`。
> 目标：音频 `PlayerScreen` 与视频 `MvScreen` 共用公共 `CommentPanel/CommentBackend`，不新建评论 UI 或播放器；Z家直链评论走 9443。R-564 起 Z家用全局 VIP 门禁（见 `DESIGN-ZJIA.md` §3.5）。

## 1. 功能设计

- 音频 `PlayerScreen`（Z家直链）：图标行显示评论图标；点击进入 `Route.ZJiaComments` → 公共 `CommentScreen`；返回播放页后显示评论总数角标。
- 视频：Z家直链视频 R-581 起走 `MoviePlayerScreen` → 标题栏「评论」→ `onOpenCommentsFor(当前 directUrl)` → push `Route.ZJiaComments(mediaKey)`（`AppRoot.kt:916`）；播放继续。MV 的 `MvScreen` 页内 `CommentPanel`（`AppRoot.kt:1111`）。
- 评论列表：按最新排序，一层回复；根评论和回复按 `sub` 展示；**每页 20 条**（`CommentScreen.kt:137`）；空态「暂无评论」；发/回复/删除需要 mMusic 账号；删除仅本人；软删除；无点赞。
- 评论按键：读公开，写需登录；服务端从 7443 `appinfo` 校验 mMusic 账号，不信任客户端 `user_id`。
- 用户名脱敏（`ZJiaCommentApi.kt:183-202`）：仅当去空白后为数字/`+`/`-`/空格时脱敏；<7 位或 >15 位原样；`+86`/`86` 的 13 位先去掉国码并保留前缀；7 位→前 2+`***`+后 2；8–15 位→前 3+`(n−7)` 个 `*`+后 4（11 位即 `158****5253`）。根评论、回复、`回复 @` 用同一函数。
- 评论数角标：读取服务端 `zjia_comment_list.total`（根评论数）；0 不显示；发/删/回复后返回播放页或关闭视频评论面板时刷新。
- 媒体键：`media_key = md5(完整 directUrl)` 的小写 32 位 hex；服务端只把它当作不透明聚合键。

## 2. 技术架构

```text
音频 PlayerScreen ──评论按钮──► Route.ZJiaComments ──► CommentScreen ──┐
视频 MvScreen ──评论按钮──► 页内 CommentPanel ──────────────────────────┤
                                                                       ▼
                                                          CommentPanel（唯一 UI）
                                                                       │
                                              CommentBackend（唯一接口）
                                                                       │
                                                   ZJiaCommentBackend
                                                                       │
                                              ZJiaCommentApi（唯一 9443 API 适配）
                                                ├─ MaccmsCookieJar（mMusic 账号）
                                                ├─ list/total/send/delete
                                                └─ media_key = MD5(directUrl)
                                                                       │
                                               ZJiaCommentCountStore（角标保留）
```

- `CommentBackend.supportsSort`：ZJia `false`；`supportsDelete`：`true`；R-472 空首屏重试能力拆为 `retryEmptyWhenTotalPositive`，只让听书开启，避免删除最后一条后保留旧列表。
- `ZJiaCommentBackend` 忽略通用的 Long targetId 作为聚合键，使用构造时的 directUrl 派生 MD5；`CommentPanel` 的 targetId 仍用 stable hash 做 UI 状态。
- 视频评论面板的 targetId 用负的 stable id；`openCommentsInline` 允许非 0。切视频时关闭评论，避免旧 targetId 配新 backend。
- 音频评论页进入时在 PlayerScreen 的 `LaunchedEffect` 中读 `ZJiaCommentApi.total`；`ZJiaCommentCountStore` 在返回播放页后保留/更新角标。视频在 `commentsOpen` 关闭、切页时重新读 total。
- 不新增 ExoPlayer/MediaSession/PlayerView；评论 UI 不写播放器。

## 3. 数据设计

### 3.1 App 数据模型

- 9443 列表行 → `CommentItem`：`comment_id`、`comment_name`、`user_portrait`、`comment_content`、`comment_time`（秒→毫秒）、`comment_up`；`sub` → `inlineReplies`（`replyId=sub.comment_id`，`beRepliedCommentId=根评论 id`）。
- `user_portrait` 为相对路径时按 7443 账号站基址补全（`AppConfig.movieBaseUrl`）。
- 用户名映射时执行 `maskCommentUserName`；脱敏后的值用于 UI 和回复 @ 文案。
- 角标：`ZJiaCommentCountStore.counts: StateFlow<Map<mediaKey, Int>>`；`ZJiaCommentApi.list` 写回 total。

### 3.2 服务端表/接口

- 表 `zjia_comment`：`media_key`（MD5）、`parent_id`、`user_id`、`user_name`、`avatar_url`、`content`、`status`、`ip`、`created_at`、`updated_at`。
- 接口：`GET /mobile/api/zjia_comment_list`、`POST /mobile/api/zjia_comment_send`、`POST /mobile/api/zjia_comment_delete`。
- 服务端 reference method 的 `select()` 在本项目 ThinkPHP 版本返回 `Collection`，必须 `->select()->toArray()`；否则 total 有值但 list 为空（L-147）。
- 服务端操作/迁移/回滚见 `docs/ZJIA-COMMENTS-BACKEND.md`。

## 4. 失败/兼容/性能

- 未登录：列表可读，输入框不可用；发送/回复/删除返回 `code=1003`；不冒充成功。
- 删除最后一条根评论：列表刷新到空，角标归 0；不能因为“空首屏重试”逻辑保留旧数据。R-559 修复为按后端能力隔离重试。
- 列表/发送失败：保留已有列表/显示失败提示；不修改当前播放；不写入假评论。
- 媒体键问题：MD5 由 App 计算，服务端无需解析 URL；旧完整 URL 活跃评论需迁移（SQL 见服务端文档 §13）。
- 视频评论：播放不中断；媒体会话位置持续增长；关闭/切页后刷新角标。
- 性能：评论列表/计数只在进入、返回、切页、关闭面板时请求；不在每帧/每 5 秒请求。
- 不改变网易/听书评论的后端与排序逻辑；新增 `retryEmptyWhenTotalPositive` 默认 false，听书显式 true 保持 R-472 行为。

## 5. 公开组件与门禁

| 项 | 唯一实现/路径 | 门禁 |
|---|---|---|
| 评论 UI | `ui/comment/CommentScreen.kt` / `CommentPanel` | 复用，不新建页面 |
| 评论后端接口 | `ui/comment/CommentBackend.kt` | 所有后端实现；`retryEmptyWhenTotalPositive` 默认 false |
| Z家评论数据源 | `ui/comment/ZJiaCommentBackend.kt` | 仅走 `ZJiaCommentApi` + `MaccmsAuth` |
| Z家评论 API | `data/zjia/ZJiaCommentApi.kt` | 9443 接口；`ZJiaCommentKey` MD5；`maskCommentUserName`；`ZJiaCommentCountStore` |
| 音频角标 | `PlayerScreen` + public `BadgedSkinIcon` | 评论数来自服务端 total |
| 视频角标 | `MvScreen` `ActionIcon.badgeCount` | 评论数来自服务端 total |
| 视频评论 | `MvScreen` 页内 `CommentPanel` | 不中断播放；切换关闭 |

## 6. 测试与验收

- 自动：JVM **372 / 0 failed / 6 skipped / 77 类**；UI **331/331**；一致性/复用 **102/102**；ZJia API **17/0**（公开 1.00.013 为 343/70、279、99）。
- 设备：音频根评论/回复/删除/脱敏/角标；视频内嵌评论/脱敏/角标/删除；视频播放持续；media_key MD5 查询；未登录输入禁用。
- 报告：`projects/mMusic/test-report/TEST_REPORT_2026-12-22-R559-ZJIA-COMMENTS.md`；矩阵：`TEST_MATRIX-ZJIA.md`；截图 `projects/mMusic/test-report/comments-2026-12-22/`。
- 未覆盖：第二账号删除他人、真机长稳、第二档矩阵；服务端旧 URL 迁移/测试行清理需用户在 9443 执行。
