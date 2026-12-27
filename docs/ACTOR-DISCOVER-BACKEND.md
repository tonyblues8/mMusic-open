# 演员后台发现 / 补齐（2026-12-13）

> 状态：**已部署，冻结继续开发**。用户决定“能补多少算多少”，不再继续投入演员体系。
> 服务器文件由用户执行；本仓库只记录方案。
> 关联：`docs/ACTOR-IMAGE-BACKEND.md`、`docs/ACTOR-TYPES-BACKEND.md`

## 目标

采集新影视后，从 `mac_vod.vod_actor` 发现新演员，自动补 `mac_actor`，不再依赖用户浏览。

```text
采集 mac_vod
→ actor_discover 扫描最近 vod_actor
→ 排除已有 actor_name / actor_alias
→ 调 actor_image?refresh=1
→ Wikidata → TMDB → 写 mac_actor
```

## 服务端接口

### `actor_discover`

```text
GET /index.php/user/actor_discover?token=<TOKEN>&limit=5&skip=沈亦舟,秦昭翎
```

- `token`：随机长字符串，白名单需包含 `actor_discover`；
- `limit`：1–30，建议 5；
- `skip`：已失败演员，逗号分隔；
- 扫描最近 15 分钟 `mac_vod`（`vod_status=1`）；
- 拆分 `vod_actor`：
  - `/`、`、`、`，`、`,`、`／`；
  - 中文空格串按空格拆；
  - 英文名不按空格拆；
- 同时匹配 `actor_name` 和 `actor_alias`；
- 返回缺失名字。

### `actor_missing`

```text
GET /index.php/user/actor_missing?token=<TOKEN>&limit=10
```

用于旧数据 repair，不是新演员发现。

### `actor_types`

见 `docs/ACTOR-TYPES-BACKEND.md`。

## 脚本

### `/home/user/actor_discover.py`

- 调 `actor_discover`；
- 逐个调 `actor_image?refresh=1`；
- 成功/失败写 `/home/user/actor_discover_fail.json`；
- 失败缓存 7 天，避免反复请求；
- 建议 `limit=5`、每个间隔 5–10 秒、`timeout=90`。

### `/home/user/actor_repair.py`

- 调 `actor_missing`；
- 修已经存在但资料不全的旧演员；
- 建议每天一次，不要和新演员扫描同时高频跑。

## cron

```cron
*/10 * * * * /usr/bin/python3 /home/user/actor_discover.py >> /home/user/actor_discover.log 2>&1
0 3 * * * /usr/bin/python3 /home/user/actor_repair.py >> /home/user/actor_repair.log 2>&1
```

当前用户服务器上曾配置为每天 01:00 / 09:00；以实际 `crontab -l` 为准。演员体系已冻结，不再调整频率。

## Token

- 两个脚本的 token 必须和 `User.php` 中一致；
- 不要把 token 写进 Web 根目录脚本；
- 脚本放 `/home/user/`，权限 700；
- 日志不要输出 token。

## 失败处理

- 404：Wikidata/TMDB 都没有匹配；
- 502：图片下载失败；
- timeout：代理或 Wikidata 慢；
- 429：Wikidata 限流，必须退避；
- 失败名字进缓存，7 天后再试；
- **失败时不要创建空 `mac_actor` 行**，否则 `actor_discover` 会认为已存在，永久卡住。

## 别名

`actor_discover` 必须同时查 `actor_alias`：

```php
$hit = \think\Db::name('actor')
    ->where('actor_name', $n)
    ->whereOr('actor_alias', 'like', '%' . $n . '%')
    ->find();
```

例：

```text
actor_name  = 崔真赫
actor_alias = 崔真赫 / 金泰浩(本名) / 金太昊(本名) / 金泰镐
```

`金泰浩` 不应重复建演员。

## 已验证 / 已知限制

- `scanned=348` 时能发现新演员；
- `麦茜·威廉姆斯` 通过 TMDB 入库；
- `德克斯特·索尔·安塞尔` 通过 TMDB 入库；
- `沈亦舟`、`秦昭翎` 等 Wikidata/TMDB 无条目 → 404；
- 中文音译名无法自动变成英文名；不做全量人工映射表；
- 当前冻结，不再继续扩大数据源。
