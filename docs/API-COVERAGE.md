# 全模块数据接口与 mapping 覆盖审计（2026-12-27，源码 1.01.022）

> 本表回答两个问题：**每个模块的数据接口在哪里、字段 mapping 在哪里**；以及**2026-12-27 的复核结果与仍未验证的边界**。
> 核对依据：`app/src/main/java/cn/mmusic/app/data/**`、`player/TrackResolver.kt` 的当前解析代码；`docs/` 的设计/后端文档；不是只拿旧 README 推断。
> 注意：接口来自第三方 / 自建网页 API，平台可随时改字段；下表证明的是「文档↔当前代码的 mapping」一致，不保证远端接口永久可用。

## 1. 模块 → 接口文档 → mapping

| 模块 / 入口 | 接口文档 | 字段 mapping | 源码主入口 | 状态 |
|---|---|---|---|---|
| 音乐（网易云接口，含账号/歌单/专辑/歌手/排行/搜索/电台/播客/MV/评论/歌词/百科/视频/会员活动） | [`API-NETEASE.md`](API-NETEASE.md)（106 个独立 path + 2 个 player path 的全量目录） | [`DESIGN-API.md`](DESIGN-API.md) §2.1.1–2.1.22；[`API-NOTES.md`](API-NOTES.md) 实测/坑 | `data/api/**`、`player/TrackResolver.kt` | 已补全 / 核对 |
| 听书（喜马拉雅） | [`API-XIMALAYA.md`](API-XIMALAYA.md)：首页/分类/搜索/排行/频道/专辑/播放/评论/登录/签名 | 同左 §2–§5；[`DESIGN-LISTEN.md`](DESIGN-LISTEN.md)、[`DESIGN-XIMALAYA-LOGIN.md`](DESIGN-XIMALAYA-LOGIN.md) | `data/ximalaya/**`、`ui/listen/**` | 已补独立 API 文档 / 核对 |
| 影视（Maccms 列表/详情/搜索/演员/筛选/评论/弹幕） | [`API-MACCMS.md`](API-MACCMS.md) §1 | 同左 §2；[`DESIGN-API.md`](DESIGN-API.md) §9 / 影视首页增补；[`MOVIE-*`](API-MACCMS.md) 后端参考 | `data/movie/**`、`data/maccms/**` | 已补 / 核对 |
| Z家（9443 目录树/分页/搜索/评论/弹幕） | [`API-ZJIA.md`](API-ZJIA.md) §1 | 同左 §2；[`DESIGN-ZJIA.md`](DESIGN-ZJIA.md) | `data/zjia/**` | 已补 / 核对 |
| 全球电台（Radio Browser + mMusic gateway） | [`API-RADIO.md`](API-RADIO.md) §1–§2 | 同左 §1.3（RadioStation）/ §2；[`DESIGN-GLOBAL-RADIO.md`](DESIGN-GLOBAL-RADIO.md)（正文旧设计已被顶部注记纠正） | `data/radio/**`、`data/api/RadioRepository.kt` | 已补 / 核对 |
| 更新 / 皮肤（update.json、GitHub Release 兜底、官方皮肤、社区皮肤、网页投递取件码） | [`API-PLATFORM.md`](API-PLATFORM.md) | 同左 §1.2/§1.3/§2/§3 | `data/update/**`、`data/config/Skin*`、`docs/skinpack-maker.html` | 已补 / 核对 |
| 本地文件 / 标签 | 无网络数据 API（`DESIGN-DATA.md`、本地标签写回） | 本地 `Local*` / `SafTagBackfill`；没有远端 endpoint | `data/local/**` | 无远端接口 |
| 网易登录 / mMusic 登录 / 喜马拉雅登录 | 网易：`API-NETEASE.md` 登录分组 + `DESIGN-API.md` §2.1.18；mMusic：`API-MACCMS.md` §1.2；Ximalaya：`API-XIMALAYA.md` §5 | 对应上述 mapping；登录字段模型在 `data/*Store*` / `data/model/User*` | `data/api/LoginRepository`、`data/maccms/MaccmsAuthApi`、`data/ximalaya/XimalayaApi` | 已核对 |

## 2. 2026-12-27 复核结果

- **NetEase**：`data/api/*.kt` 的 path 字面量 **106 个 unique**；另 `player/TrackResolver.kt` 的 `/song/url/v1`、`/song/url/match` 2 个；`API-NETEASE.md` 逐文件/函数列出（138 条调用行，含同一 path 多个调用方）。全量 endpoint 没有遗漏。
- **听书**：现有 `DESIGN-LISTEN.md` 的 20 余个接口表 + `API-XIMALAYA.md` 汇总，覆盖首页/分类/排行/频道/专辑/章节/主播/相关专辑/评论/播放/登录全部实现；`XimalayaApi` 的 H5、APK、扫码均列入 `API-XIMALAYA.md` §5。
- **影视 / Maccms**：浏览、搜索、演员、筛选、登录/账号、评论、弹幕的 30+ 请求（含 POST 表单）已列在 `API-MACCMS.md`；字段按 `MovieItem`/`MovieDetail`/`MovieActor*`/`MaccmsCommentRow`/`DanmakuMessage` 的解析点逐项对照。
- **Z家**：目录树、首页（`p` 从 0）、目录媒体（`p` 从 1）、搜索、评论三接口、弹幕三接口，共 10 个入口 + 2 个独立弹幕 host 设定，列入 `API-ZJIA.md`；`media_key = md5(directUrl.trim())` 为评论/弹幕共用键，已写明。
- **电台**：`RadioBrowserClient` 的 8 个 path + token/gateway 2 个协议端点，和 `RadioSearchParams` 全 14 个 query 字段，列入 `API-RADIO.md`；**补正了 DESIGN-GLOBAL-RADIO 的旧 cleartext / direct stream 描述**（见 §3）。
- **更新 / 皮肤**：`update.json`、GitHub latest release（tag/assets/digest）、官方 index、社区皮肤 7 个接口、网页端 web_auth/device_create/device_claim/upload 均已列在 `API-PLATFORM.md`。
- **扫描校验**：对 `app/src/main/java` 中非 local 文件的 path 字面量做全仓扫描，136 条（含模板；按 path 去重）与 `API-*`、`DESIGN-API`、`DESIGN-LISTEN`、`DESIGN-GLOBAL-RADIO` 对照；把 local 文件系统伪 path 排除、把 `<uuid>`/`$kind` 占位归一后，**没有未被覆盖的数据接口 path**。`app/src/main/java/.../data/local/**` 的文件路径不是 API，未混入。
- **测试**：本次仅改文档/校验，不改代码；上一版 1.01.022 的 JVM 391/0/6（81 类）、UI 335/335、doc 21/21 仍生效；未重跑全量设备测试。

## 3. 已纠正的 mapping / 过期描述

1. [`DESIGN-API.md`](DESIGN-API.md) 曾写「音频直链 `*.music.126.net` 是 http，需 `network_security_config` 白名单」；现 `network_security_config` **没有任何明文域名例外**（全局 cleartext=false），`RemoteMediaCheck.cleanUrl()` 会把音频 URL 升 https。已改为当前行为。
2. [`DESIGN-GLOBAL-RADIO.md`](DESIGN-GLOBAL-RADIO.md) 0.9.407 原文写「放开 cleartext」「resolveUrl 直接返回 station.streamUrl」已过时；现所有电台走 `https://...:8444/radio_token.php` → `/radio.php?uuid=&token=`，HLS http 分片用 `sub` 签名；已在文首加「以此为准」并替换该段。
3. `DESIGN-API.md` 的基线旧版本/`DOC-INDEX` 引用已改成「2026-12-27 按 1.01.022 源码复核」；听书/其他模块接口指向新的 API 专文。
4. **之前没有独立喜马拉雅 API 文档**，只有 `DESIGN-LISTEN`/`DESIGN-XIMALAYA-LOGIN` 的分散表格；已新增 `API-XIMALAYA.md`（R-636）。
5. **之前没有独立 Maccms/Z家/电台/更新/skin API 文档**；本轮新增 4 篇 `API-MACCMS` / `API-ZJIA` / `API-RADIO` / `API-PLATFORM`，并新增 `API-COVERAGE`（本文件）。

## 4. 仍未做的验证（不要当已证明）

- 2026-12-27 没有重新请求/凭据登录每一个远端接口（100+ Netease endpoints、Maccms 30+ 等）验证今天的响应；本审计验证的是**当前源码中的 endpoint / parser / 模型字段的对应关系**。
- 第三方接口可能已经变更/下线；`API-NOTES.md` 中是历史实测日期，不是今天的保证。真实账号写操作（评论、弹幕、关注、收藏、删除）需要用本人账号确认。
- 服务端（Maccms / Z家 / 皮肤）后端文档是参考实现；服务器实际部署若被改过，字段以运行响应为准。本文没有执行任何服务器变更。
- 应用内 `UpdateChecker` 的 GitHub 兜底在 1.01.020 及更早仍指向 private 开发库；1.01.022 才指向 public `mMusic-open`，且该版本尚待用户真机。
