# FG-01 影视评论 native JSON 适配设计

> 需求：R-546。状态：**已完成（已发布；当前 1.00.019）**。禁止 WebView 嵌入 Maccms 评论页；复用现有 `CommentPanel`。

## 1. 功能设计

- 影视播放页标题栏/全屏控件增加“评论”入口，进入独立的影视评论页（native Compose）。
- 评论页复用 `CommentPanel`：每页 20；`sort=0/1/2` = 推荐/最热/最新（`MaccmsCommentApi.kt:55-79`）；`total` 固定用 `sort=2&limit=1` 取；游客可读，`MaccmsAuth.isLoggedIn=false` 时输入禁用（占位「登录后才能评论」）；写失败显示服务端 msg，空 msg 用「评论发送失败 / 评论删除失败」。
- 评论按影片（`vod_id`）聚合，所有剧集共享同一评论串；与 Maccms 内置评论的 `comment_mid=1, comment_rid=vod_id` 对应。
- 删除仅能删自己的评论/回复；服务端校验 `user_id`，客户端不能传 user_id。
- 不做 WebView；不做独立后台审核页；不新增点赞/举报交互（Maccms 原有字段只在列表/排序中使用）。

## 2. 技术架构

- Maccms 前台新增 JSON 接口（`User` controller）：
  - `GET /index.php/user/movie_comment_list?vod_id=&page=&limit=&sort=`
  - `POST /index.php/user/movie_comment_send`（`vod_id`、`content`、`comment_pid`）
  - `POST /index.php/user/movie_comment_delete`（`vod_id`、`comment_id`）
- App 新增 `MaccmsCommentApi`（OkHttp + `MaccmsCookieJar`）、`MaccmsCommentBackend : CommentBackend`；复用现有 `CommentPanel`、`PagedListState`。
- 新增 `Route.MovieComments(vodId)`；`AppRoot` 接入；`MoviePlayerScreen` 增加 `onOpenComments` 回调。
- `MaccmsAuth.isLoggedIn` 决定可写；游客只读；Maccms session 失效时按错误提示处理。
- 服务端从 `$GLOBALS['user']` 取当前用户，字段 allowlist；发送正文去空白后 **1–200 字**、`strip_tags`、`mac_filter_words`；父评论须同 `vod_id` 且 `comment_status=1`；删除用 `comment_status=0` 软删（须 `comment_mid=1`、同影片、本人）；错误码 `1001/1003/1004` 见 `docs/MOVIE-COMMENTS-BACKEND.md:36`。

## 3. 数据设计

| Maccms 字段 | App 字段 | 说明 |
|---|---|---|
| comment_id | commentId | 主键 |
| comment_content | content | `mac_restore_htmlfilter` 还原后显示 |
| user_id / comment_name / user_portrait | CommentUser | 头像相对路径转绝对；名字空时显示匿名 |
| comment_time | time | 秒转毫秒 |
| comment_up | likedCount | 仅显示；影视暂不做点赞写入 |
| comment_pid | inlineReplies | 回复放父评论 `inlineReplies`，`replyId` 支持删除 |
| comment_mid=1, comment_rid | targetId | 影视评论按 vod_id 聚合 |

- `total` 只计根评论（`comment_pid=0, comment_status=1`）；子回复内联，不占分页偏移。
- 排序：推荐=`comment_up desc, comment_time desc`；最热=`comment_reply desc, comment_up desc, comment_time desc`；最新=`comment_time desc`。
- 不新增表；复用 `mac_comment`。
- 历史评论的 `comment_content` 已经是 HTML 实体；服务端返回前还原，App 不二次转义。

## 4. 测试

- 服务端 curl：游客列表；登录发送/回复/删除本人；删除他人拒绝；未登录写拒绝；参数/长度/归属校验。
- App 设备：入口进入；列表分页；发送、回复、删除、失败提示；排序切换；游客只读；重启登录态；不出现 WebView。
- 回归：音乐/听书/MV 评论页仍走各自 backend；`CommentPanel` 公共修改全入口回归；静态 UI 契约。

## 5. 非目标

- 不把影视评论做成每集独立评论；
- 不做评论管理员审核界面；
- 不迁移/导入外部评论；
- 不做评论点赞/举报（仅保留字段显示；后续另立）。
