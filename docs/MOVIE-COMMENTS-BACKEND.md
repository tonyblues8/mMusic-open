# 影视评论 JSON 适配接口（Maccms User.php，R-546/FG-01）

> 已部署并验证：`GET /index.php/user/movie_comment_list`、`POST .../movie_comment_send`、`POST .../movie_comment_delete`。
> 线上文件：`/home/user/zspcms/vfile/opt/maccms10/application/index/controller/User.php`
> 备份：同目录 `User.php.bak.20261221-fg01`、`User.php.bak.20261221-fg03`。

## 1. 设计

- 复用 Maccms 自带 `mac_comment`；影视对应 `comment_mid=1`、`comment_rid=vod_id`。
- 评论按影片聚合，所有剧集共享；列表只返回根评论（`comment_pid=0`），回复放 `sub`。
- App 只调用 native JSON；禁止 WebView 嵌入内置评论页（R-546）。
- 当前用户只从 `$GLOBALS['user']`（Maccms session）取；请求里的 `user_id` 一律不使用。
- 游客可读；发送/回复/删除必须登录；删除只能删本人，软删 `comment_status=0`。

## 2. 接口

### 列表（公开）

```text
GET /index.php/user/movie_comment_list?vod_id=99735&page=1&limit=20&sort=2
```

- `sort`：0 推荐（`comment_up`）、1 最热（`comment_reply`+`comment_up`）、2 最新（`comment_time`）。
- 返回 `total`（根评论数）、`list[].comment_id/user_id/comment_name/user_portrait/comment_content/comment_time/comment_up/sub[]`。
- `comment_time` 是 Unix 秒；App 映射为毫秒。头像相对路径由 App 拼 Maccms base。
- `comment_content` 使用 `mac_restore_htmlfilter` 还原；`comment_name` 解码 HTML 实体。

### 发送/回复（登录）

```text
POST /index.php/user/movie_comment_send
vod_id=99735&content=...&comment_pid=0
```

- `comment_pid=0` 为根评论；大于 0 为回复，父评论必须在同一 `vod_id` 且 `comment_status=1`。
- 内容 1–200 字、`strip_tags`、`mac_filter_words`；返回 `code=1/msg` 或 `1001/1003/1004`。

### 删除（登录）

```text
POST /index.php/user/movie_comment_delete
vod_id=99735&comment_id=11
```

- 必须 `comment_mid=1`、同影片、状态 1、`user_id` 等于当前 session 用户；否则拒绝。
- 软删 `comment_status=0`；回复时父评论 `comment_reply` 减 1。
- 未登录返回 `1003`；删除他人返回 `1003 只能删除自己的评论`。

## 3. 白名单

`User.php` 构造器公开方法白名单增加：

```php
'movie_comment_list','movie_comment_send','movie_comment_delete'
```

三个方法各自做登录校验（列表只读，不强制登录）。

## 4. 安全/边界

- 不用 `Comment::saveData()` 的批量赋值路径；显式写用户/字段；防止 `user_id` 伪造（参考 MacCMS 评论模块历史批量赋值风险）。
- 写接口长度/空内容/父评论归属/影片存在性校验；读接口不暴露 `user_id` 之外的敏感字段。
- 不新建表、不改现有评论数据；现有评论（含历史孤儿影片评论）不动。
- 不做后台审核/举报/点赞 UI；`comment_up` 只用于列表显示与排序。

## 5. 验证

```bash
curl -sk 'https://mv.6deng.cn:7443/index.php/user/movie_comment_list?vod_id=99735&page=1&limit=2&sort=2'
curl -sk -X POST 'https://mv.6deng.cn:7443/index.php/user/movie_comment_send' -d 'vod_id=99735&content=x' # 未登录 1003
```

App 设备验证：播放页评论入口 → native 评论页；授权测试评论发送 → 列表出现 → 长按删除 → 无残留；未登录发送被拒。证据见 `projects/mMusic/test-report/TEST_REPORT_2026-12-21-FG01-MOVIE-COMMENTS.md`。
