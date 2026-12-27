# Maccms `vod_filter` 增加 level 过滤（2026-12-26 用户授权后已部署）

> 状态：**用户 2026-12-26 授权后已备份并直接修改**（TS 20261226-211731）；php -l 通过。
> 备份：`User.php.bak-movie-home-level-20261226-211731`（同目录）+ `/root/User.php.bak-movie-home-level-20261226-211731`。
> sha256 before `d9c7027624e9deff0a7affdcaf188fe5b3a0c516818352ae636e4e38ab8cce61` → after `57a2a159ed8ff6bcdab930ac448e4ef10379be7ce67c4ef780515ee4d2f892da`。
> 实测已生效：level=9→8 条全9（=页面轮播 8，顺序一致）；level=1,5,9→16 条（=页面最新热播 16，顺序一致）；level=5→6 条（=页面 6 副标题 link，名字一致）；不带 level/其它筛选行为不变。
>
> 以下为原始补丁说明（已执行）。

> 现有 `User.php::vod_filter()` 支持 tid/class/area/year/lang/letter/by/order/page/limit，但不支持 level；
> `ajax/data` 的 `Ajax::data()` 也不支持 level（只看 mid/limit/page/tid）。
> 只加一个可选参数，不传 level 时行为不变。

文件（服务器）：`/home/user/zspcms/vfile/opt/maccms10/application/index/controller/User.php`
（容器内 `/opt/maccms10/application/index/controller/User.php`，zspv）

## 备份 / 回滚（已执行）

```bash
cd /home/user/zspcms/vfile/opt/maccms10/application/index/controller
cp User.php User.php.bak-movie-home-level-$(date +%Y%m%d-%H%M)
```

回滚：把备份覆盖回 User.php（或删掉新增的 4 处行），不需要数据库改动。

## 改动：`vod_filter()` 里 3 行

1) 取 level（放在 `$letter = ...` 那行之后）：

```php
$level  = trim(strip_tags(isset($_GET['level']) ? $_GET['level'] : ''));
```

2) 在 `$where = ['vod_status' => 1];` 之后 / `$total = ...` 之前插入：

```php
if ($level !== '') {
    $lv = [];
    foreach (explode(',', $level) as $v) {
        $v = intval(trim($v));
        if ($v >= 1 && $v <= 9) $lv[] = $v;
    }
    if (!empty($lv)) $where['vod_level'] = ['in', $lv];
}
```

3) 给列表 field 末尾加 `vod_level`（方便核对；App 不依赖此字段）：

```php
->field('vod_id,vod_name,vod_pic,vod_year,vod_area,vod_class,vod_remarks,vod_actor,vod_content,type_id,vod_level')
```

`by` 目前已允许 `hits_month`（月榜需要），无需改。`limit` 1..60 已够（8/16/6/10）。
**不传 level 时结果与现在完全一致。**

## 部署后验证（只读）

```text
GET /index.php/user/vod_filter?tid=0&by=time&limit=8&level=9
  → list.len=8，全部 vod_level=9
GET /index.php/user/vod_filter?tid=0&by=time&limit=16&level=1,5,9
  → list.len=16，vod_level ∈ {1,5,9}
GET /index.php/user/vod_filter?tid=0&by=time&limit=6&level=5
  → list.len=6，全部 vod_level=5
GET /index.php/user/vod_filter?tid=1&by=time&limit=10
  → （不带 level）与现在一致
```

## 为什么需要它

- `Ajax::data()` 的 where 只有 vod_status=1 (+tid)；没有 level。
- 旧 `ajax/data?mid=1&limit=12` 还会因白名单（10/20/30）被降为 10。
- 首页 template：轮播 `level=9 num=8`；最新热播 `level=1,5,9 num=16`（手机 CSS 隐藏 n+13 → 显示 12）；
  副标题 `level=5 num=6`；分类主网格 `num=16`（2 列）、月榜 `hits_month num=10`；最新影片 `num=16`。
- App 侧改动见 `MovieRepository.filter(level=...)`、`MovieHomeSpec`、`MovieHomeScreen`。

## 2026-12-26 21:52 追加：月榜 hits_month 第二排序键（用户指示）

用户：「所有榜单数据感觉第二排序应该是按发布时间为宜」。

- 已改 `User.php::vod_filter()`：`by=hits_month` 时 `ORDER BY vod_hits_month {dir}, vod_time {dir}, vod_id {dir}`（实际为 desc），其它排序不变。
- 备份：`User.php.bak-movie-month-sort-20261226-215239`（同目录）+ `/root/` 同名；sha before `0f22d264…` → after `0e332fbc…`；php -l OK。
- 模板侧 **未改**：`application/common/model/Vod.php::listCacheData()` 仍 `ORDER BY vod_'.$by.' desc` 无第二键（模板目录需要另行授权）。因此网页月榜与 App API 的并列顺序仍可能不同；要完全一致需在该文件同样加 `vod_time,vod_id`。
