# 影视筛选接口（Maccms User.php，0.9.294 已接入）

> 服务器文件由用户部署。目标：给 App 分类页提供 JSON 筛选，不抓 HTML。
> 当前状态：接口已上线；App 0.9.294 已接分类页，服务端 filters 已返回完整值。
> 路径：`/index.php/user/vod_filter`

## 参数

```text
GET /index.php/user/vod_filter
  ?tid=13          分类 id（父/子都可）
  &class=剧情      剧情类型
  &area=大陆       地区
  &year=2026       年份
  &lang=国语       语言
  &letter=A        字母（A-Z / 0-9）
  &order=desc
  &by=time         time|hits|score|hits_month|hits_week
  &page=1
  &limit=30
```

## 返回

```json
{
  "code": 1,
  "total": 12345,
  "page": 1,
  "pagecount": 412,
  "filters": {
    "class": ["剧情", "喜剧"],
    "area": ["大陆", "美国"],
    "year": ["2026", "2025"],
    "lang": ["国语", "英语"]
  },
  "list": [
    {"vod_id": 1, "vod_name": "...", "vod_pic": "...", "vod_year": "2026",
     "vod_area": "大陆", "vod_class": "剧情", "vod_remarks": "更新至第10集",
     "vod_actor": "...", "vod_content": "...", "type_id": 13}
  ]
}
```

## PHP

```php
public function vod_filter()
{
    $tid    = intval(isset($_GET['tid']) ? $_GET['tid'] : 0);
    $class  = trim(strip_tags(isset($_GET['class']) ? $_GET['class'] : ''));
    $area   = trim(strip_tags(isset($_GET['area']) ? $_GET['area'] : ''));
    $year   = trim(strip_tags(isset($_GET['year']) ? $_GET['year'] : ''));
    $lang   = trim(strip_tags(isset($_GET['lang']) ? $_GET['lang'] : ''));
    $letter = strtoupper(trim(strip_tags(isset($_GET['letter']) ? $_GET['letter'] : '')));
    $order  = strtolower(trim(isset($_GET['order']) ? $_GET['order'] : 'desc'));
    $by     = trim(isset($_GET['by']) ? $_GET['by'] : 'time');
    $page   = max(1, intval(isset($_GET['page']) ? $_GET['page'] : 1));
    $limit  = intval(isset($_GET['limit']) ? $_GET['limit'] : 30);
    if ($limit < 1 || $limit > 60) $limit = 30;

    $where = ['vod_status' => 1];

    $type = null;
    $typeList = model('Type')->getCache('type_list');
    if ($tid > 0) {
        $type = $typeList[$tid] ?? null;
        if ($type) {
            if (intval($type['type_pid']) === 0) {
                // 父分类：包含所有子类
                $where['type_id_1'] = $tid;
            } else {
                $where['type_id'] = $tid;
            }
        } else {
            $where['type_id'] = $tid;
        }
    }

    if ($class !== '')  $where['vod_class'] = ['like', '%' . $class . '%'];
    if ($area !== '')   $where['vod_area'] = $area;
    if ($year !== '')   $where['vod_year'] = $year;
    if ($lang !== '')   $where['vod_lang'] = $lang;
    if ($letter !== '') $where['vod_letter'] = $letter;

    $sortField = 'vod_time';
    if (in_array($by, ['time', 'hits', 'score', 'hits_month', 'hits_week'], true)) {
        $sortField = 'vod_' . $by;
    }
    $sortOrder = $order === 'asc' ? 'asc' : 'desc';

    $total = \think\Db::name('vod')->where($where)->count();
    $rows = \think\Db::name('vod')
        ->where($where)
        ->order($sortField . ' ' . $sortOrder)
        ->page($page, $limit)
        ->field('vod_id,vod_name,vod_pic,vod_year,vod_area,vod_class,vod_remarks,vod_actor,vod_content,type_id')
        ->select();

    // 分类筛选项：优先 type_extend JSON，其次取父类
    $filters = ['class' => [], 'area' => [], 'year' => [], 'lang' => []];
    $ext = [];
    $sourceType = $type;
    if ($sourceType && empty($sourceType['type_extend']) && intval($sourceType['type_pid']) > 0) {
        $sourceType = $typeList[$sourceType['type_pid']] ?? $sourceType;
    }
    if ($sourceType && !empty($sourceType['type_extend'])) {
        if (is_array($sourceType['type_extend'])) {
            $ext = $sourceType['type_extend'];
        } else {
            $decoded = json_decode($sourceType['type_extend'], true);
            if (is_array($decoded)) $ext = $decoded;
        }
    }
    foreach (['class', 'area', 'year', 'lang'] as $key) {
        $raw = $ext[$key] ?? '';
        if (is_array($raw)) {
            $filters[$key] = array_values(array_filter(array_map('trim', $raw)));
        } else {
            $filters[$key] = array_values(array_filter(array_map('trim', explode(',', (string)$raw))));
        }
    }

    return json([
        'code' => 1,
        'total' => $total,
        'page' => $page,
        'pagecount' => $limit > 0 ? (int)ceil($total / $limit) : 0,
        'filters' => $filters,
        'list' => $rows ?: [],
    ]);
}
```

## 白名单

`application/index/controller/User.php` 的公开方法白名单加：

```php
'vod_filter'
```

## 测试

```bash
curl -sk 'https://mv.6deng.cn:7443/index.php/user/vod_filter?tid=13&page=1&limit=30'
curl -sk 'https://mv.6deng.cn:7443/index.php/user/vod_filter?tid=13&area=%E5%A4%A7%E9%99%86&year=2026&page=1&limit=30'
curl -sk 'https://mv.6deng.cn:7443/index.php/user/vod_filter?tid=13&class=%E5%8F%A4%E8%A3%85&by=hits&order=desc&page=1&limit=30'
```

## App 接法

1. 新增 `MovieRepository.filter(...)`，解析上面的 `total/filters/list`；
2. 分类页筛选 chips 用 `filters` 填充；
3. 任意 chip 变更：`page=1` 重新请求；
4. 滚动到底：`page+1`；
5. 排序 `by=time|hits|score`；
6. 不再用 `ajax/data` 做筛选，只用于首页/简单分类列表。

## App 现状（0.9.294）

- `MovieRepository.filter(...)` 解析 `total/pagecount/filters/list`；
- 分类页 chips：剧情/类型、地区、年份、语言；排序：时间/人气/评分；
- 年份清洗：1900..今年+1，倒序；
- 地区清洗：中国大陆/内地→大陆，中国香港→香港；
- 语言清洗：汉语普通话/普通话→国语；
- 服务端 filters 为空时用首屏数据兜底。

## 注意

- `type_extend` 是 JSON 字符串；不同模板可能字段结构不同，部署前先打印一条真实 type 记录确认。
- 父分类用 `type_id_1` 包含子类；子分类用 `type_id`。
- `vod_class` 用 `LIKE`，因为一条影片可能多个剧情类型。
- 查询量大时给 `vod_status`、`type_id_1`、`vod_area/year/lang/class` 加索引。
