# 影视首页数据定义（按 mxone 模板，2026-12-26）

只读来源（服务器）：`/home/user/zspcms/vfile/opt/maccms10/template/mxone`（未改服务器）。
本地检查副本：`/tmp/mxone-inspect/mxone`。

## 0. 先分手机端 / PC 端

`html/index/index.html:52`：
```
{if condition="HTML5PLUS eq false"}  {include file="index/list"}   <!-- PC -->
{else}                              {include file="index/list1"}  <!-- 手机 / Html5Plus -->
{/if}
```
旧 web2app 的 JS 按 `navigator.userAgent.indexOf("Html5Plus")` 分支 → 对应 **手机端：index/list1.html**。
对比 PC `list.html`：手机 list1 的「月榜」num=10，PC list 的月榜 num=6；其余同（main 16、qzslt=0 等）。
**App 应对齐手机端 list1，不是 PC list。**

## 1. 实际后台配置（mxonest s2）

| key | 值 |
|---|---|
| bigslide / hot / yugao / new | 1 / 1 / 1 / 1 |
| slidetj / slidenum | 9 / 8 |
| hotlevel / hotall / qzslt / hotlevels | `1,5,9` / `all` / `0` / `` |
| listlevel / listphbtj / listphbby / listphbname | `` / `` / `hits_month` / `月榜` |
| logtype | `1,2,3,4,7,8,13,25` |
| yugaoall / yugaoname | `1` / `电影预告` |
| newids | `parent` |

admin「选择推荐」下拉（`application/admin/view/vod/info.html:36`）：0=选择推荐（未设），
**9=推荐9-幻灯片**，1–8=推荐1..8。`vod_level` 就是推荐等级。

## 2. 首页区块 query（手机端）

| 区块 | 模板行 | 实际 query |
|---|---|---|
| 轮播（banner） | `banner.html:3` | `num=slidenum=8, type=all, order=desc, by=time, level=slidetj=9` |
| 最新热播主列表 | `hot.html:36`（qzslt=0 → else 分支） | `num=16, type=hotall(all), order=desc, by=time, level=1,5,9` |
| 最新热播副标题 6 文字链 | `hot.html:7` | `num=6, level=5, order=desc, by=time`（无 type） |
| 电影预告 | `yugao.html:25`（yugaoall=1>0 分支） | `num=16, type=1(电影), order=desc, by=time, flag=vod` |
| 分类主网格（手机 list1） | `list1.html:41`（qzslt=0） | 每个 logtype: `num=16, type=type_id, order=desc, by=time, level=listlevel=''` |
| 分类月榜（手机 list1） | `list1.html:58,79` | 每个 logtype: `num=10, type=type_id, order=desc, by=hits_month, level=listphbtj=''`；**API 并列时** `vod_time desc, vod_id desc`（2026-12-26 按用户指示；模板尚未加第二键） |
| 最新影片（new） | `new.html:23,36` | 全部：`num=16, type=all, order=desc, by=time`；分类型 tab 同 num=16 |
| 分类范围 | list1 | 8 类：1,2,3,4,7,8,13,25（不是 App 现在写死的 4 类） |

注意 `hot` 模板有两组分支：`hotlevels eq levels` / `qzslt eq 1`。当前 `hotlevels=''`、`qzslt=0`、
`hotlevel='1,5,9'`，所以走 `hot.html:36`（num=16，`level`）。不能当成「全站最新」。

## 3. 当前 App 实际取数（错误）

`app/src/main/java/cn/mmusic/app/ui/movie/MovieHomeScreen.kt:79`：
```kotlin
val first = repo.list(0, 1, 12)   // GET ajax/data?mid=1&limit=12&page=1
latest = first
...
MovieHero(latest.take(9))                    // 轮播
PosterGrid(latest.take(12), columns=3, ...)  // 最新热播
```
- `MovieRepository.list` → `/index.php/ajax/data?mid=1&limit=...&page=...`，**无 level 过滤**
  （`application/index/controller/Ajax.php:31` 只认 limit 10/20/30，12 被降成 10；where 只有 vod_status=1 + tid）
- 轮播和最新热播复用同一个 `latest` → 数据根本不同源
- 实测 ajax 前 10 条 `vod_level` 全部 0；首页 HTML 的 16 条最新热播 `vod_level` = 9×6 + 5×5 + 1×5

## 4. 待改

- 轮播、最新热播、副标题按上表分别取数（轮播 8 / 热播 16 / 副标题 6）。
- `ajax/data` 不支持 level 过滤：需新增只读接口（或在现有 `Ajax::data` 加 level 参数），
  由用户部署（AI 不改服务器）。
- 同时核对分类（8 类）、月榜（10 条，hits_month）、电影预告、最新影片等其它区块的定义。

## 5. 月榜呈现（2026-12-26 21:36 按用户反馈修正）

模板 `list1.html` 的月榜是 `module-side` 里的横向 `text-list-item`：背景图 + `text-list-num`（1..10 序号）+ `h3` 片名 + `p.myp` 备注/年份/type_name/地区/演员（qzslt=0 分支；无 blurb）。
App：`MonthlyRank` 改为 `LazyRow` 横向图片卡（`MoviePosterCard`，4 个 tag 为 year / type_name / area / remarks + 片名 + 演员）+ 右上角序号徽标。
`vod_filter` 响应追加 `type_name`（按 `type_id` 从 Type 缓存取）→ `MovieItem.typeName`；`MoviePoster` 标签 类型 改用 `typeName`（回退 `clazz`）。
