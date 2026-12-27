# 更新 / 皮肤 / 平台数据接口与字段映射

> 依据 `data/update/UpdateChecker.kt`、`data/config/SkinGallery.kt`、`SkinCommunityApi.kt`、`docs/skinpack-maker.html` 与 `maccms-skin-community` 当前实现整理（2026-12-27，1.01.022）。
> 游戏/内容接口之外，客户端还访问以下平台级接口；它们不是内容数据源，但属于完整数据接口清单。

## 1. 应用更新

### 1.1 固定流程

1. `UpdateChecker.UPDATE_URL` = 编译期常量 `https://mv.6deng.cn:8443/app/mMusic/update.json`（**不接受设置/配置覆盖**）。
2. 读取该 JSON 清单；仅当清单失败（网络/HTTP/JSON/校验失败）才回退 GitHub 公开 Release。
3. manifest 来源成功（即使 UpToDate）不再读 GitHub。更新地址、下载地址必须 HTTPS；安装前下载由系统包安装器处理。

### 1.2 `update.json`（`Manifest`）

| 字段 | 类型 | 必填 / 校验 | 用途 |
|---|---|---|---|
| `version` | String | 去掉前缀 `v`；与当前版本做点分数字比较 | 新版本名 |
| `versionCode` | Long | 用于「同 versionName 但 code 更高」判断（`isNewerInstall`） | 安装版本码 |
| `url` | String | 必须 HTTPS | APK 下载地址 |
| `size` | Long | 必须 >0 | 大小（显示/校验） |
| `sha256` | String | 必须 64 hex（大小写兼容） | 下载/安装前必须校验的摘要 |
| `notes` | String | 可选 | 更新说明 |

当前默认值示例：`/app/mMusic/update.json`（private server）；下载地址在同目录 `mMusic.apk`。客户端 `isNewer` 仅按 `.` 分段数字比较；`isNewerInstall` 允许同 versionName 时 versionCode 增大。

### 1.3 GitHub Release 兜底

- `GET https://api.github.com/repos/tonyblues8/mMusic-open/releases/latest`
  - headers：`User-Agent: mMusic-Android`，`Accept: application/vnd.github+json`；匿名可读（public 仓库）。
- 使用字段：`tag_name`（去 `v` 后与当前版本比较）、`body`、`assets[]`：
  - `name` 结尾 `.apk` 的资产；`browser_download_url` 必须 https；`size`；`digest`（如 `sha256:<64hex>`）。
  - 若 APK 的 `digest` 缺失，再读同名 `+ ".sha256"` 资产（`assets[].browser_download_url`）提取 64 hex。
- 缺少 APK 或 sha → 更新失败；GitHub fallback 只比较 versionName，**不比较 versionCode**（已知限制）。
- 1.01.020 及更早 fallback 指向 private 开发库；1.01.022 起指向 public `mMusic-open`。

## 2. 官方皮肤目录（SkinGallery）

- `GET https://mv.6deng.cn:8443/app/mMusic/skins/index.json`（`SkinGallery.INDEX_URL`；固定官方源）
- 结构：`{format:1, updated:String, packs:[{id,name,author,version,description,file,size,sha256}]}`；`format` 非 1 / 包列表空会失败。
- `file` 必须是同一 host/port 下相对文件名（不能绝对 URL、`..`、子目录）；下载后必须 `size` 匹配、`sha256` 匹配、`SkinPackStore.importZip` 内容校验通过；包大小上限 40MB。
- 网页皮肤制作器：`https://mv.6deng.cn:7443/skin-maker.html`（`SkinGallery.MAKER_URL`，固定入口；与官方 index 不同端口）。

## 3. 社区皮肤（`SkinCommunityApi`；基址 = `movieBaseUrl` + `/`）

| 用途 | 请求 | 参数 / 响应 |
|---|---|---|
| 列表 | `GET index.php/skin/index?page=&limit=&q=` | `q` URL encoded；envelope `{code,msg,data:{page,limit,total,items[]}}`；成功 `code==1` |
| 我的上传 | `GET index.php/skin/my` | `data.items[]`，`code==1` |
| 上传 | `POST index.php/skin/upload` | multipart：`license_declared=1`、`license_note`、`file=<packId>.mmskin`（application/octet-stream）；`X-Requested-With`；登录 cookie |
| 撤回版本 | `POST index.php/skin/withdraw` | 表单 `version_id` |
| 举报 | `POST index.php/skin/report` | 表单 `skin_id`、`reason` |
| 取件码导入 | `POST index.php/skin/device_claim` | 表单 `code`（8 位字母数字，大小写归一）；成功返回 mmskin 二进制，否则 JSON 错误 envelope |
| 下载皮肤 | `GET <download_url>` | 只接受 `movieBaseUrl` 同源、path 以 `/index.php/skin/` 开头的 URL；下载后校验 `sha256`/`size` |

字段（`SkinCommunityItem`）：`skin_id, manifest_id, name, author, description, uploader, version_no, version, file_size, download_count, sha256, cover_url, download_url, is_paid, updated_at, created_at`。
`SkinCommunityMyItem`：`version_id, skin_id, manifest_id, name, author, description, version_no, status, review_note, reviewed_at, created_at, file_size, skin_status, is_current`。
所有写请求：`X-Requested-With: XMLHttpRequest`，Cookie 为 Maccms 登录；服务端限制已上架 ≤20、每小时 ≤5 版本（code 1012/1013）；管理员审核。
`SkinCommunityItem.cover_url`/`download_url` 是服务器返回值，必须经 `resolveSkinUrl` 同源校验；不是客户端拼接任意地址。

### 3.1 社区皮肤网页端 / 网页制作器额外接口

| 用途 | 请求 | 说明 |
|---|---|---|
| 网页独立登录 | `POST /index.php/skin/web_auth` | 用户名/密码校验，返回 64 位独立 web token（30 分钟）；不建 Maccms 会话 |
| 网页制作器推送取件码 | `POST /index.php/skin/device_create` | multipart `file`；需 `X-Skin-Web-Token`；生成 8 位一次性码（30 分钟、≤5 个未用）；返回 code/msg/data |
| 网页端上传 | `POST /index.php/skin/upload` | 与 App 上传同一端点；`X-Skin-Web-Token` + `X-Requested-With`；仍需管理员审核 |

网页制作器请求 `credentials: same-origin`；`X-Skin-Web-Token` 存 `sessionStorage`，不写服务端会话；`device_claim` 是 App 登录后取临时包的唯一入口。

## 4. 其它平台状态 / 校验（非数据接口）

- `AppConfig`：音乐 API、影视/Z家站点、弹幕接口可在高级配置 / config.json 修改；媒体 URL 必须 HTTPS。
- 应用启动的 GeeTest 4 是 WebView challenge（喜马拉雅登录），见 [`API-XIMALAYA.md`](API-XIMALAYA.md) §5。
- 应用更新检查失败只显示错误，不清除登录/设置；更新信息不写日志中的 cookie/token。

> 相关设计：[`DESIGN-COMMUNITY-SKINS.md`](DESIGN-COMMUNITY-SKINS.md)、[`DESIGN-SKIN-WEB-DELIVERY.md`](DESIGN-SKIN-WEB-DELIVERY.md)、[`skinpack-schema.md`](skinpack-schema.md)、[`skin-schema.md`](skin-schema.md)。
