# 演员头像 / 资料服务端方案（2026-12-13，0.9.307）

> 服务器文件由用户部署；本仓库只记录方案。
> 线上文件：`/home/user/zspcms/vfile/opt/maccms10/application/index/controller/User.php`
> 服务器出站代理：`http://192.0.2.88:6152`（不是旧地址 `.4`）

## 当前状态

```text
App 0.9.307 / code 344
服务端 actor_image 已部署
数据源顺序：本地别名 → Wikidata → TMDB
演员后台采集已冻结，不再继续扩展
```

## 接口

```text
GET /index.php/user/actor_image?name=<演员名>
GET /index.php/user/actor_image?name=<演员名>&refresh=1
GET /index.php/user/actor_image?url=<commons 图片地址>
```

`refresh=1` 会跳过本地图片直接重查，用于修正旧数据。

## 完整流程

1. App 先查 Maccms actor API；
2. 有 `actor_pic` 直接用；
3. 没有则请求 `actor_image?name=`；
4. 服务端先查本地 `actor_name` / `actor_alias`：
   - 别名命中且非 refresh，直接返回本地图；
5. 本地没有则查 Wikidata：
   - `wbsearchentities` 分别用 `zh`、`en`；
   - 候选必须是人类 `P31=Q5`；
   - 有 P18 的候选人优先；演员职业 `P106` 优先；
   - 没有 P18 但有人类资料时也允许入库，只是没有图；
6. 取 `P18` 图片，经服务器代理下载 Commons；
7. 读 `labels/descriptions/aliases/claims`，补：
   - 别名、生日、性别、身高、体重、血型、出生地、国籍、学校、IMDb、简介；
8. 图片落盘 `upload/actor/auto/<md5>.jpg`；
9. 写入/补全 `mac_actor`；
10. 返回图片；后续 Maccms actor API 直接命中。

## Wikidata 的国家映射

分类不能只看 `actor_area` 文本，必须优先用 `P27` 国家 QID：

```text
Q30 美国 / Q145 英国 / Q142 法国 / Q183 德国 / Q38 意大利 / Q29 西班牙
Q159 俄罗斯 / Q16 加拿大 / Q408 澳大利亚 / Q155 巴西 / Q96 墨西哥 → 41 欧美
Q148 中国 → 37
Q8646 香港 / Q865 台湾 → 38
Q17 日本 / Q884 韩国 → 39
Q869 泰国 / Q833 新加坡 / Q29520 马来西亚 / Q668 印度 / Q881 越南 / Q928 菲律宾 / Q252 印尼 → 40
其他 → 42
```

对应 `actorTypeId()` 文本兜底仍在；港台判断必须先于“中国”，避免“中国香港”被分到 37。

## TMDB 兜底

当 Wikidata 无结果或无图时，用 TMDB：

```text
GET https://api.themoviedb.org/3/search/person?query=<中文名>&language=zh-CN&api_key=...
GET https://api.themoviedb.org/3/person/<id>?language=zh-CN&append_to_response=external_ids&api_key=...
```

TMDB 可补：

- `profile_path` → `https://image.tmdb.org/t/p/w400...`；
- `biography`；
- `birthday`；
- `place_of_birth`；
- `also_known_as`；
- `external_ids.imdb_id`。

API Key 放：

```text
/etc/mmusic/tmdb.key
```

权限：`root:www-data 640`。用 v3 API Key，不用 v4 Read Access Token。

## 重要修复记录

- 代理地址从 `192.0.2.4` 改为 `192.0.2.88`；
- cURL 超时 60s，`actor_image` 开始 `set_time_limit(120)`；
- 缓存命中分支也要落盘并回写 `actor_pic`，否则“图片 200 但库里没行”；
- 有图时必须 `actorSaveRow`，即使 `$meta` 为空；
- 没有 P18 的真人（如齐思钧）可以先入库资料，`actor_pic` 为空；
- Wikidata 429 要退避重试，脚本每次只处理少量演员。

## 已验证

```text
GET actor_image?name=德克斯特·索尔·安塞尔 → 200 image/jpeg 41165
mac_actor:
  actor_id 4270
  actor_en Dexter Sol Ansell
  actor_area 英国
  type_id 41
  actor_pic upload/actor/auto/836f7ad4950c3823383b76c4ca6a43ac.jpg
```

```text
GET actor_image?name=布拉德·皮特&refresh=1
→ type_id 41、actor_area 美國、生日 1963-12-18、身高 180cm
```

## 已知限制

- 中文音译名在 Wikidata/TMDB 可能都没有条目；
- 例如“洛雷·阿德乌西”需要英文名 `Lore Adewusi` 才能被 TMDB 命中；
- 不做人工全量映射表；查不到就进失败缓存；
- 服务器需出站代理；代理断时新演员会 502/404；
- 旧数据需要 `refresh=1` 或后台 repair 才会重查。

## 清理错误合并的自动演员行

```sql
-- 先查
SELECT actor_id, actor_name, actor_pic
FROM mac_actor
WHERE actor_pic LIKE 'upload/actor/auto/%'
  AND actor_name REGEXP '^[一-龥·]+[[:space:]]+[一-龥·]+$';

-- 确认后删
DELETE FROM mac_actor
WHERE actor_pic LIKE 'upload/actor/auto/%'
  AND actor_name REGEXP '^[一-龥·]+[[:space:]]+[一-龥·]+$';
```
