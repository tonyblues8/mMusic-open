# 影视 Maccms 数据接口与字段映射

> 依据当前 `data/movie/MovieRepository.kt`、`DanmakuRepository.kt` 与 `data/maccms/*` 实现整理（2026-12-27，1.01.022）。
> 基址 `AppConfig.movieBaseUrl`（默认 `https://mv.6deng.cn:7443`），可改自建 Maccms10 站点。客户端只读站点公开 JSON / 页面，写操作复用 mMusic 登录 cookie。
> 浏览接口（`MovieRepository`）不挂 CookieJar、无 `X-Requested-With`：每个 GET 仅带移动 UA `Mozilla/5.0 (Linux; Android 13) mMusic` 与 `Accept: */*`。
> 账号写入（`MaccmsAuthApi`）、评论（`MaccmsCommentApi`）和弹幕（`DanmakuRepository`）挂 `MaccmsCookieJar`，并带 `X-Requested-With: XMLHttpRequest`。

## 1. 端点目录

### 1.1 浏览、搜索、演员

| 用途 | 请求 | 调用方 |
|---|---|---|
| 影视列表（首页分类 / 最新） | `GET /index.php/ajax/data?mid=1&limit=20&page=1&tid=<id>` | `MovieRepository.list()`（`mid=1` 固定；`tid=0` 省略） |
| 影视搜索 | `GET /index.php/user/vod_search?wd=<urlencoded>&page=&limit=` | `MovieRepository.search()` |
| 分类筛选 / 月榜 / 首页 | `GET /index.php/user/vod_filter?tid=&page=&limit=&class=&area=&year=&lang=&letter=&level=&by=&order=` | `MovieRepository.filter()` + `movieFilterUrl()` |
| 演员分类 | `GET /index.php/user/actor_types` | `MovieRepository.actorTypes()` |
| 演员列表 | `GET /api.php/provide/actor/?ac=list&pg=<page>[&t=<typeId>]` | `MovieRepository.actors()` |
| 演员查找 | `GET /api.php/provide/actor/?ac=list&wd=<name>` | `actorDetail()` / `actorPic()` |
| 演员详情 | `GET /api.php/provide/actor/?ac=detail&ids=<actorId>` | `actorDetail()` |
| 演员头像自动补全 | `GET /index.php/user/actor_image?name=<name>[&refresh=1]` | `actorPic()` / `actors()` 的旧数据兜底 |
| 演员 HTML 详情兜底 | `GET /index.php/actor/detail/id/<actorId>.html` | `maccmsActorDetailPic()` |
| 演员作品 | `GET /index.php/vod/search/actor/<name>.html`，再 `GET /api.php/provide/vod/?ac=detail&ids=<id1,id2,...>` | `actorWorks()` |
| 搜索热词 | `GET /index.php/vod/search.html` | `hotKeywords()`（解析页面内 `.search-tag`） |
| 影视详情 + 播放源 | `GET /api.php/provide/vod/?ac=detail&ids=<vodId>` | `MovieRepository.detail()` |

参数约定：

- `ajax/data` 的 `limit` 站点只认 10/20/30；首页取 20 再截 16。
- 影视搜索 `wd` 需要 URL encode（空格用 `%20`）。
- `vod_filter` 的 `level` 可选（`9` / `1,5,9` / `5`，服务端 `vod_level IN`）；`by=hits_month` 时站点按 `vod_hits_month DESC, vod_time DESC, vod_id DESC`。`class/area/year/lang/letter` 均为可选文本。
- `by` 默认 `time`，`order` 默认 `desc`；`tid` 为分类 id。
- 演员列表分页参数是 **`pg`**，不是 `page`；`limit` 由站点配置决定；`t` 为演员分类 id（不是影视分类）。
- `provide/vod/?ac=list&t=` 在当前站点会 500；列表必须用 `ajax/data`。
- 影视首页由 `MovieHomeSpec`（`MovieRepository.kt`）用 filter/list 组合：轮播 `level=9` 8 条；最新热播 `level=1,5,9` 取 16 露 12；副标题 `level=5` 6 条；预告 `tid=1` 16；8 个分类主 16（ajax/data 20 取 16）+ 月榜 10；最新全站 16。

### 1.2 登录 / 账号（`MaccmsAuthApi`）

| 用途 | 请求 / 参数 |
|---|---|
| 登录 | `POST /index.php/user/login`，表单 `user_name`(手机号)、`user_pwd` |
| 注册 | `POST /index.php/user/reg`，`user_name`、`user_pwd`、`user_pwd2` |
| 当前账号 + 用户组 | `GET /index.php/user/appinfo` → `data.user_id/group_id/...` |
| 改密码 | `POST /index.php/user/change_password`，`old_password`、`new_password`、`new_password2` |
| 绑定网易 | `POST /index.php/user/bind_netease`，`netease_uid` |
| 解绑网易 | `POST /index.php/user/unbind_netease` |
| 退出 | `POST /index.php/user/logout` |

- 客户端用 cookie jar 保存 Maccms 登录态；服务端用 **`code==1`** 表示成功。
- `MaccmsLoginResponse`: `code/msg/se{user_id,user_name,user_nick_name,user_phone,group_id,user_points,user_status,user_netease_uid}`。
- `appinfo`: `code/msg/data{user_id,user_name,user_nick_name,user_phone,user_portrait,group_id,group_name,user_points,user_end_time,user_netease_uid,password_is_default}`。
- 用户组用于 VIP / 完整歌曲解锁等读权限；客户端不得信任前端传入的 user id。
- `user_phone/user_name` 等敏感字段不在界面完整展示；`password_is_default` 只用于提示修改密码。
- `MaccmsAuthApi.DEFAULT_PASSWORD` 是站点首次注册默认密码，客户端会在注册后提示用户自行修改。

### 1.3 影视评论（`MaccmsCommentApi`）

| 用途 | 请求 | 参数 |
|---|---|---|
| 评论列表 / 总数 | `GET /index.php/user/movie_comment_list?vod_id=&page=&limit=&sort=` | `page`≥1，`limit` 1..50，`sort` 0..2；总数用 `page=1&limit=1&sort=2` |
| 发表 / 回复 | `POST /index.php/user/movie_comment_send` | `vod_id`、`content`；回复时 `comment_pid` |
| 删除自己的评论 | `POST /index.php/user/movie_comment_delete` | `vod_id`、`comment_id` |

响应：`{code,msg,total,list:[{comment_id,user_id,comment_name,user_portrait,comment_content,comment_time,comment_up,sub:[...]}]}`；`code==1` 成功。`comment_time` 是秒，客户端 ×1000 显示；`comment_name` 纯数字/手机号形式走 `maskCommentUserName` 脱敏（`158****5253`）。`sub[]` 是内嵌回复，`repliedCommentId` 指向父评论。发送/删除复用 mMusic 登录 cookie，服务端拒绝非本人删除。

### 1.4 影视弹幕（`DanmakuRepository`）

| 用途 | 请求 | 参数 |
|---|---|---|
| 拉取弹幕 | `GET /index.php/user/danmaku_list?vod_id=&episode=&from_ms=&to_ms=&after_id=&limit=` | `from_ms/to_ms/after_id` 为 0 时省略；`limit` 1..200 |
| 发送弹幕 | `POST /index.php/user/danmaku_send` | `vod_id`、`episode`、`time_ms`、`text` |
| 删除自己的弹幕 | `POST /index.php/user/danmaku_delete` | `danmaku_id` |

- 响应：`{code:1, version:<long>, data:[{id,time_ms,text,color,is_mine}]}`；客户端按时间窗口/增量读；失败返回 null，界面回退本地 `DanmakuStore`。
- 发送/删除成功 `code==1`；未登录由服务端拒绝。`color` 缺省 `#FFFFFF`。
- 弹幕与评论不是同一数据表；弹幕没有 `comment_pid`。

## 2. 字段 level mapping

### 2.1 `MovieItem`（`parseItem(JSONObject)`）

| 字段 | JSON 键 | 转换 |
|---|---|---|
| `id` | `vod_id` | Long |
| `name` | `vod_name` | `clean()` |
| `pic` | `vod_pic` | `img()`：`/img.php?url=` 先 URL decode 再处理；`//`→`https:`；`/`→BASE；无协议→BASE+`/`；含 `doubanio.com`/`douban.com` 原样；其它 http(s) → `BASE/img.php?url=<encoded>` |
| `year` | `vod_year` | String |
| `area` | `vod_area` | String |
| `remarks` | `vod_remarks` | String |
| `actor` | `vod_actor` | 逗号 → ` / ` |
| `clazz` | `vod_class` | String |
| `blurb` | `vod_content`，空则 `vod_blurb` | `clean()` |
| `serial` | `vod_serial` | Int |
| `typeId` | `type_id` | Int |
| `typeName` | `type.type_name`，缺省 `type_name` | trim |

### 2.2 `MovieDetail`（`detail()` / `parseSources()`）

`vod_name/vod_pic/vod_year/vod_area/vod_remarks/vod_actor/vod_director/vod_class/vod_content|vod_blurb/vod_type_id` 与上表同理。
播放源：`vod_play_from` 与 `vod_play_url` 都按 `$$$` 分组成多条源；`vod_play_url` 每条源内按 `#` 分集，单集是 `名称$URL`；只保留 `URL` 以 `http` 开头的集；源名空则「资源N」；`$$$` 下标一直对应同名源。

### 2.3 `MovieFilterPage` / `MovieFilterOptions`

`code` 必须 1；`list[]` 走 `MovieItem`；`total/page/pagecount` 为分页；`filters.class/area/year/lang` 是字符串数组，客户端转成筛选选项。`level` 由服务端过滤 `vod_level` 并返回，全站首页用常量见 `MovieHomeSpec`。

### 2.4 演员

- `actor_types`：`code=1`、`list[]{type_id,type_name,cnt}`；`type_name` 空显示「未分类」。
- `provide/actor ac=list`：`list[]{actor_id,actor_name,actor_pic,actor_area,type_id}`，`total/page/pagecount`；`type_id=42` 或 `area` 空视为旧资料，头像改走 `actor_image?refresh=1`。
- `ac=detail&ids=`：`actor_name,actor_pic,actor_en,actor_alias,actor_sex,actor_birthday,actor_height,actor_weight,actor_blood,actor_area,actor_birtharea,actor_school,actor_imdbno,actor_blurb|actor_content`；`actor_imdbno=="0"` 视为空。
- 演员作品 HTML 链接正则 `/index.php/vod/detail/id/(\d+)\.html` 提 id，去重取前 12 再批量补详情。
- 头像 `actor_image?name=` 是自建站点的补全入口（本地 alias→Wikidata→TMDB）；`refresh=1` 强制重查；不可直接当普通静态图。

## 3. 已知语义 / 兼容

- 列表 / 筛选 / 搜索 / 演员接口 `code` 非 1 要按界面「错误」处理；列表 API `code` 缺失时仍按 `list` 尝试（保持现实现）。
- 影视搜索 0 条与请求失败不同：空结果 normal 显示；网络失败保留旧结果并显示失败。
- 图片 `//` 开头补 `https:`；站内相对路径补 BASE；`http` 图片统一升级 https（R-628 以后封面用 `toHttps`，不得给 Coil 裸 http）。
- 播放 JSON 的 `vod_play_url` 中 `$` 分割不能按第一次出现以外处理；名称中包含 `$` 的异常项会被丢弃（当前实现）。
- 所有写接口（账号/评论/弹幕）依赖 Maccms cookie；没有 cookie 的匿名浏览由站点权限决定，客户端不对未登录错误清空其它模块登录态。

> 服务端字段实现/改造参考：[`MOVIE-COMMENTS-BACKEND.md`](MOVIE-COMMENTS-BACKEND.md)、[`MOVIE-FILTER-BACKEND.md`](MOVIE-FILTER-BACKEND.md)、[`MOVIE-SEARCH-BACKEND.md`](MOVIE-SEARCH-BACKEND.md)、[`DANMAKU-BACKEND.md`](DANMAKU-BACKEND.md)、[`MACCMS-AUTH-CHANGES.md`](MACCMS-AUTH-CHANGES.md)、[`MOVIE-HOME-DATA-DEF.md`](MOVIE-HOME-DATA-DEF.md)。
