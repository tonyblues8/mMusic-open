# 演员分类接口（从 mac_actor 真实统计）

> 状态：**已部署**。路径：`/index.php/user/actor_types`
> 线上文件：`/home/user/zspcms/vfile/opt/maccms10/application/index/controller/User.php`

## 为什么

`mac_type` 是后台维护的分类；前台自动补演员时如果 `type_id` 固定成 41，分类会不准。
分类应以 `mac_actor` 实际数据统计。

## PHP

```php
public function actor_types()
{
    $prefix = config('database.prefix');
    $rows = \think\Db::query(
        "SELECT a.type_id,
                COALESCE(t.type_name, '未分类') AS type_name,
                COUNT(*) AS cnt
         FROM {$prefix}actor a
         LEFT JOIN {$prefix}type t ON a.type_id = t.type_id
         WHERE a.actor_status = 1
         GROUP BY a.type_id, t.type_name
         ORDER BY cnt DESC"
    );

    return json([
        'code' => 1,
        'list' => $rows ?: [],
    ]);
}
```

白名单加：

```php
'actor_types'
```

## 测试

```bash
curl -sk 'https://mv.6deng.cn:7443/index.php/user/actor_types'
```

返回示例：

```json
{
  "code": 1,
  "list": [
    {"type_id": 37, "type_name": "内地明星", "cnt": 1941},
    {"type_id": 39, "type_name": "日韩明星", "cnt": 1019},
    {"type_id": 38, "type_name": "港台明星", "cnt": 941}
  ]
}
```

## 分类映射

```text
37 内地 / 38 港台 / 39 日韩 / 40 东南亚 / 41 欧美 / 42 其他
```

国家 QID 优先于 `actor_area` 文本：

```text
P27=Q30 美国 → 41
P27=Q148 中国 → 37
P27=Q8646 香港 / Q865 台湾 → 38
P27=Q17 日本 / Q884 韩国 → 39
```

`actorTypeId()` 保留文本兜底；港台必须先于“中国”判断。

## 前台补演员

- `actorSaveRow` 插入/更新时设置 `type_id`、`type_id_1=36`；
- 自动演员允许修正 `type_id`，后台维护演员不覆盖；
- 旧数据用 `actor_image?refresh=1` 或 `actor_repair.py` 重查；
- 自动入库不能统一写 41。

## App

- `MovieRepository.actorTypes()` 请求该接口；
- 全部演员页动态显示分类 + 人数；
- 接口失败回退静态分类；
- 演员列表分页用 `?ac=list&pg=`，不是 `page`。
