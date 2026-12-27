# Z家（9443 媒体库）数据接口与字段映射

> 依据 `data/zjia/ZJiaApi.kt`、`ZJiaCommentApi.kt`、`ZJiaDanmakuApi.kt`、`ZJiaModels.kt` 当前实现整理（2026-12-27，1.01.022）。
> 基址：`AppConfig.zjiaBaseUrl`（默认 `https://mv.6deng.cn:9443`）；弹幕可在设置里单独 `zJiaDanmakuBaseUrl`，留空跟随 Z家。客户端请求均挂 mMusic 登录 Cookie（`MaccmsCookieJar`）；VIP 访问/权限由服务端按 mMusic 用户组判定（失败时 status/msg 返回）。

## 1. 端点目录

| 用途 | 请求 | 参数 / 备注 |
|---|---|---|
| 目录树 | `GET /mobile/api/getAllLoaclitem` | 无参；`localdirlist[]` |
| 首页目录 | `GET /mobile/api/getLoaclitem?p=<page>` | **p 从 0 开始**（0=第一屏、1=第二屏）；`albumlist[]`、`roundlist[]`、`pagec` |
| 搜索目录 | `GET /mobile/api/searchalbum?kwd=<keyword>` | OkHttp 自动编码 kwd；`albumlist[]`、`countc`、`pagec` |
| 目录媒体列表 | `GET /mobile/api/getalbumlist?p=<page>&a=<path>` | **p 从 1 开始**；`a`=目录相对路径（`ZJiaAlbum.path` = `fdir.trim('/')`） |
| 评论列表 / 总数 | `GET /mobile/api/zjia_comment_list?media_key=<md5>&page=<1..>&limit=<1..50>` | `media_key` = `directUrl.trim()` 的小写 MD5（`ZJiaCommentKey.of`） |
| 发表评论 / 回复 | `POST /mobile/api/zjia_comment_send` | 表单 `media_key`、`content`；回复加 `comment_pid`（>0 才传） |
| 删除自己的评论 | `POST /mobile/api/zjia_comment_delete` | 表单 `media_key`、`comment_id` |
| 弹幕列表 | `GET /mobile/api/zjia_danmaku_list?media_key=&from_ms=&to_ms=&after_id=&limit=` | 从 `ZJiaUrls.DANMAKU_BASE`；`from_ms/to_ms/after_id` 为 0 省略；`limit` 1..200 |
| 发送弹幕 | `POST /mobile/api/zjia_danmaku_send` | 表单 `media_key`、`time_ms`、`text` |
| 删除自己的弹幕 | `POST /mobile/api/zjia_danmaku_delete` | 表单 `id`（弹幕 id，不是 media_key） |

请求约定：

- 所有接口带 `X-Requested-With: XMLHttpRequest` 和登录 cookie；不发送 client `user_id`（服务端按登录身份判定）。
- 目录分页边界：首页 `p` 可先 0 开始；目录列表 `p=0` 实测 HTTP 500，所以从 1 开始。`albumAll` 会按 p=1..N 循环直到空列表/非成功；同一 path 返回相同项时去重；最多 200 页。
- 首页 `p` 到末页时，站点可能返回 `status=0,msg="失败",albumlist=""`，这是**正常没有下一页**（不是 VIP 门禁）。其它 `status=0`（如「只有VIP用户才能浏览」）仍提示错误。首页成功 `status=1`。
- 目录列表一次常见返回全部媒体；`status`、`msg`、`pagec` 为服务端附带。`ZJiaApi.albumAll()` 对首屏 `status!=1` 抛「该目录暂时没有可播放的文件」。
- `getalbumlist` 的 `a` 不能先按 URL segment 编码整个路径；OkHttp `addQueryParameter` 负责。
- `ZJiaUrls.mediaUrl(raw)`：相对 `furl` 按 `/` 分段 URL encode 后拼 BASE（中文/空格可播）；`http(s)` URL 原样。`img` 也可直接 URL。
- 播放 / 下载地址（`furl`）为目录内实际媒体，不是评论接口的 `media_key`；封面规则：`img` 非空 → `img`；否则 `furl + ".jpg"`；目录默认封面 = furl 所在目录 + `/cover.jpg`。

## 2. 字段映射

### 2.1 `ZJiaAlbum`（`ZJiaApi.kt` 的 `JsonObject.album()`）

| 模型字段 | 响应键 | 用途 |
|---|---|---|
| `fdir` | `fdir` | 目录相对路径（如 `时装秀/ISIS/x`，缺 `/wwwvideos3` 前缀） |
| `count` | `count` | 目录/媒体数（服务端原值） |
| `furl` | `furl` | 目录的完整/相对路径，用于 `folderCoverUrl` |
| `fname` | `fname` | 目录名（缺省用 path 最后一段） |
| `pid` | `pid` | 服务端父目录 id |
| 计算 `path` | — | `fdir.trim('/')`；传给 `getalbumlist?a=` |
| 计算 `title` | — | `fdir` 最后一段；空则 `path` |
| 计算 `coverUrl` | — | `folderCoverUrl(furl)`（目录 + `/cover.jpg`）；回退 `furl + ".jpg"` |

### 2.2 首页 / 搜索响应

- 首页：`{status, msg, albumlist[], roundlist[], pagec}`。`albumlist` → 目录列表；`roundlist` → 音频专辑（`audioAlbums`）；`page` 用请求值；`pagec` = 服务端总页数（客户端用它判断何时停止）。
- 搜索：`{status, msg, albumlist[], countc, pagec}`；`countc` → `ZJiaSearchResult.total`（不是 `total`）。
- `parseTree` / `parseHome` / `parseSearch` 在 `status != 1` 时抛 `ZJiaApiException(msg)`；首页末页 `msg=="失败" && albumlist empty` 例外，算空页。`parseAlbumPage` 不直接抛，返回 `status`/`message`；`albumAll` 在首屏 `status != 1` 时才抛「该目录暂时没有可播放的文件」。
- 目录树：`{status,msg,localdirlist[]}` → `ZJiaAlbum` 列表。

### 2.3 `ZJiaMedia`（目录内媒体）

| 模型字段 | 响应键 | 说明 |
|---|---|---|
| `pid` | `pid` | 服务端 id |
| `furl` | `furl` | 相对/绝对媒体路径；`networkUrl = mediaUrl(furl)` |
| `fdir` | `fdir` | 相对目录（非全路径） |
| `fname` | `fname` | 文件原始名（含扩展名） |
| `img` | `img` | 可选封面路径/URL |

`mediaType` 由 `fname`（空则 `furl`）扩展名判断：音频 `mp3/m4a/aac/flac/wav/ape/ogg/opus/wma`；视频 `mp4/mkv/webm/mov/m4v/avi/wmv/flv/ts/mpg/mpeg`；其它类型不计入目录音视频数。显示名去掉最后一个 `.` 后缀。

### 2.4 评论（`ZJiaCommentApi`）

响应：`{code,msg,total,list:[ZJiaCommentRow]}`，`code==1` 成功；写响应 `{code,msg}` 也要求 1。

| 响应键 | 模型 | 转换 |
|---|---|---|
| `comment_id` | commentId | 评论/回复 id |
| `user_id` | user.userId | 用户 id |
| `comment_name` | user.nickname | 纯数字/手机号经 `maskCommentUserName` 脱敏；空 → 「匿名」 |
| `user_portrait` | user.avatarUrl | 绝对 URL 原样；否则拼 `AppConfig.movieBaseUrl` |
| `comment_content` | content | 文本 |
| `comment_time` | time | **秒 → ×1000 毫秒** |
| `comment_up` | likedCount | 点赞（只读，客户端不调赞接口） |
| `sub[]` | inlineReplies | 同结构子回复；`replyId = sub.comment_id`；`beRepliedCommentId` 指向父 `comment_id` |

`media_key = md5(directUrl.trim())`（小写 hex）是评论/弹幕共用键；`total` 写入 `ZJiaCommentCountStore` 供跨页角标；`more = page*limit < total`。分页 limit 被限制 1..50。当前没有评论点赞/举报端点。

### 2.5 弹幕（`ZJiaDanmakuApi`）

响应：`{code:1, version, data:[{id,time_ms,text,color,is_mine,user_id}]}`；`code!=1` / 坏 JSON 视为 null，调用方回退本地 `DanmakuStore`。

| 响应键 | 模型 | 说明 |
|---|---|---|
| `id` | DanmakuMessage.id | 删除时用 `id` |
| `time_ms` | timeMs | 毫秒 |
| `text` | text | 文本 |
| `color` | color | 缺省 `#FFFFFF` |
| `is_mine` | isMine | 服务端标记；另兼容 `user_id == 当前 mMusic user_id` → true |
| `version` | DanmakuPage.version | 版本号（用于增量） |
| — | vodId/episode | ZJia 弹幕无这两个值（保持 0） |

ZJia 评论与弹幕复用 mMusic 账号 cookie；`send`/`delete` 的失败信息来自响应 `msg` 或通用提示（成功为 `null`）。

> 设计/后端实现参考：[`DESIGN-ZJIA.md`](DESIGN-ZJIA.md)、[`ZJIA-COMMENTS-BACKEND.md`](ZJIA-COMMENTS-BACKEND.md)、[`ZJIA-DANMAKU-BACKEND.md`](ZJIA-DANMAKU-BACKEND.md)、[`ZJIA-VIP-SERVER.md`](ZJIA-VIP-SERVER.md)。
