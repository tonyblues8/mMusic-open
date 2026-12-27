# API 实测笔记（mMusic 客户端契约）

> 服务端：自建 NeteaseCloudMusicApiEnhanced，`https://mv.6deng.cn:21216`
> 本文只记**实测过**的行为，未验证的一律标注「未验证」。

## 通用规则

| 项 | 规则 |
|---|---|
| 登录凭证 | 登录成功返回 `cookie`；之后 GET 带 `?cookie=MUSIC_U%3Dxxx`（需 encodeURIComponent），POST 放 body |
| 缓存 | 相同 URL 服务端缓存 **2 分钟**；刷新类请求加 `&timestamp=<毫秒>` 绕开 |
| 海外/风控 | 报文含 `460 cheating` 时加 `realIP=<国内IP>` 或 `randomCNIP=true` |
| 图片 | 任意图片 URL 加 `?param=200y200` 控制尺寸 |
| 未登录 | 需登录的接口返回 301 或 400 |

## 已验证接口（2026-12-05）

| 接口 | 用途 | 关键返回 | 实测 |
|---|---|---|---|
| `GET /login/qr/key` | 二维码 key | `data.unikey` | 200 |
| `GET /login/qr/create?key=&qrimg=true` | 生成二维码 | `data.qrurl` + `data.qrimg`（`data:image/png;base64,` 前缀，约 2.6KB） | 200 |
| `GET /login/qr/check?key=` | 轮询状态 | `code` 800 过期 / 801 待扫码 / 802 待确认 / **803 成功（带 cookie）** | 801 |
| `GET /login/status` | 登录态 | `data.account.profile`；匿名时 `account.anonimousUser=true`、`profile=null` | 200 |
| `GET /homepage/block/page` | 首页 | `data.blocks[]`，block 数会变（同一天测得 3 个和 15 个两种）；按 `blockCode` 遍历渲染，禁止写死序号 | 200 |
| `GET /playlist/detail?id=` | 歌单详情 | `playlist.tracks` **最多 1000**，`trackCount` 才是真实总数（实测 1277 vs 1000） | 200 |
| `GET /playlist/track/all?id=&limit=&offset=` | 歌单全部歌曲 | 每页最多 **1000**；`limit=1500` → `{"msg":"参数错误","code":400}` | 200 |
| `GET /search?keywords=&limit=&offset=` | 搜索 | `result.songs[]`、`result.hasMore`、`result.songCount` | 200 |
| `GET /song/detail?ids=` | 歌曲详情 | `songs[]` | 200 |
| `GET /song/url/v1?id=&level=` | 播放地址 | `data[].url`；未登录恒为 `null` + `code:404` + `cannotListenReason:1` | 200 |
| `GET /lyric?id=` | 歌词 | `lrc.lyric`（LRC 文本） | 200 |
| `GET /lyric/new?id=` | 逐字歌词 | `yrc.lyric`（`[开始,时长](字开始,字时长,0)字`） | 未验证 |
| `GET /check/music?id=` | 版权检查 | `{"success":false,"message":"亲爱的,暂无版权"}` | 200 |
| `GET /song/url/match?id=` | 解灰兜底 | 返回 `outer/url`，启动就闪，耗时 **约 11s** | 200 |

## 大坑：Song 有两种字段形状

| 出现场景 | 歌手 | 专辑 | 时长 | MV |
|---|---|---|---|---|
| `/search` | `artists[].name` | `album.name` | `duration` | `mvid` |
| `/playlist/detail` · `/playlist/track/all` · `/song/detail` | `ar[].name` | `al.name` / `al.picUrl` | `dt` | `mv` |

→ 模型层必须两种都兼容，否则搜索结果会全部解析成空。

## 错误语义

| 码 | 含义 | 处理 |
|---|---|---|
| 301 | 未登录（也可能是 2 分钟缓存留存的旧结果） | 加 `timestamp` 重试；仍 301 则跳登录 |
| 400 | 参数错误（如 `limit` > 1000） | 客户端分页上限 1000 |
| 404 | 无版权 / 无法获取播放地址 | 提示"暂无版权"，可走 `/song/url/match` 兜底 |
| 503 | 登录接口调用过频 | 退避重试，禁止轮询登录接口 |

## TLS（已修复）

2026-12-05：服务端此前只下发 leaf，Android 会握手失败。容器 `zspm2` 内 `/app/certs/fullchain.cer` 补为 4 张后重启 Node，线上链长 4，`Verification: OK`。
注意 `fs.readFileSync` 只在启动时读一次 —— **换证书后必须重启进程**，热更无效。

## TLS 历史问题

服务端只下发 leaf 证书，缺 Let's Encrypt `YE2` 中间证书。curl（macOS AIA 补链）能过，OpenSSL/Python 失败。
Android 走系统信任库，**大概率握手失败**。开工前须在服务端配 `fullchain.pem`（见 CONVENTIONS C-30）。

## 视频分类与节目排序（2026-12-10，0.9.159–0.9.175 实测）

| 接口 | 用途 | 实测结果 |
|---|---|---|
| `GET /video/group` | 视频分类分组 | 登录态仍返回 `{"code":200,"hasmore":false,"datas":null}`，分类数据为空 → 客户端按分类关键词走 `/cloudsearch?type=1014` 兜底 |
| `GET /video/detail?id=<vid>` | 视频详情/封面 | 只接受 32 位 hex vid；数字 id 返回「参数错误」 |
| `GET /mv/detail?mvid=` | MV 详情/封面 | 数字 id 可用；视频分类搜索结果的 `vid` 实际是 MV id |
| `GET /video/sub?id=&t=` | 视频收藏 | 仅 hex vid；数字 id 走 `/mv/sub?mvid=&t=` |
| `GET /comment/mv?id=` | MV/视频评论 | 数字 mvid 可用（`/comment/video` 需要 hex vid） |
| `GET /dj/program?rid=&limit=&offset=&asc=` | 电台节目 | `asc=false` 最新在前、`asc=true` 最老在前，均支持分页 |

补充：`/api/videotimeline/*` 两个旧接口在当前部署已失效或忽略 groupId，不再使用。

## 演员接口（2026-12-13）

| 接口 | 用途 | 关键点 |
|---|---|---|
| `GET /index.php/user/actor_image?name=` | 演员头像/资料 | 本地 alias → Wikidata → TMDB；`refresh=1` 强制重查 |
| `GET /index.php/user/actor_types` | 演员分类统计 | 从 `mac_actor` group by `type_id` count |
| `GET /index.php/user/actor_discover?token=&limit=&skip=` | 采集后新演员发现 | 扫描最近 15 分钟 `mac_vod.vod_actor`；排除 actor_name/alias |
| `GET /index.php/user/actor_missing?token=&limit=` | 旧演员资料补齐 | 查询资料不完整自动演员 |

- Actor API 列表分页参数是 `pg`，不是 `page`；`limit` 由站点配置决定。
- TMDB 无中文音译时会匹配失败；不做全量人工映射。
- 后台脚本与 cron 见 `docs/ACTOR-DISCOVER-BACKEND.md`。
