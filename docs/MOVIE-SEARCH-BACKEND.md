# 影视搜索分页接口（Maccms User.php，0.9.296 已接入）

> 已部署并验证；路径：`/index.php/user/vod_search`
> 线上文件：`/home/user/zspcms/vfile/opt/maccms10/application/index/controller/User.php`

## 参数

```text
GET /index.php/user/vod_search?wd=疾风&page=1&limit=30
```

## 返回

```json
{
  "code": 1,
  "total": 19,
  "page": 1,
  "pagecount": 1,
  "list": [
    {
      "vod_id": 1,
      "vod_name": "疾风劲草",
      "vod_pic": "...",
      "vod_year": "2026",
      "vod_area": "大陆",
      "vod_class": "剧情",
      "vod_remarks": "更新至第48集",
      "vod_actor": "郭京飞 / 宋茜",
      "vod_content": "...",
      "type_id": 13
    }
  ]
}
```

## PHP

```php
public function vod_search()
{
    $wd    = trim(strip_tags(isset($_GET['wd']) ? $_GET['wd'] : ''));
    $page  = max(1, intval(isset($_GET['page']) ? $_GET['page'] : 1));
    $limit = intval(isset($_GET['limit']) ? $_GET['limit'] : 30);
    if ($limit < 1 || $limit > 60) $limit = 30;

    if ($wd === '') {
        return json([
            'code' => 1,
            'total' => 0,
            'page' => 1,
            'pagecount' => 0,
            'list' => [],
        ]);
    }

    $where = ['vod_status' => 1];
    $where['vod_name|vod_en|vod_actor|vod_director|vod_sub'] = ['like', '%' . $wd . '%'];

    $total = \think\Db::name('vod')->where($where)->count();

    $rows = \think\Db::name('vod')
        ->where($where)
        ->order('vod_time desc')
        ->page($page, $limit)
        ->field('vod_id,vod_name,vod_pic,vod_year,vod_area,vod_class,vod_remarks,vod_actor,vod_content,type_id')
        ->select();

    return json([
        'code' => 1,
        'total' => $total,
        'page' => $page,
        'pagecount' => (int)ceil($total / $limit),
        'list' => $rows ?: [],
    ]);
}
```

## 白名单

`User.php` 的公开方法白名单加：

```php
'vod_search'
```

## 测试

```bash
curl -sk 'https://mv.6deng.cn:7443/index.php/user/vod_search?wd=%E7%96%BE%E9%A3%8E&page=1&limit=5'
curl -sk 'https://mv.6deng.cn:7443/index.php/user/vod_search?wd=%E7%96%BE%E9%A3%8E&page=2&limit=5'
```

实测「疾风」：`total=24`、`pagecount=5`，第 1/2/4 页 `vod_id` 不同。

## App

部署后 App 改用：

```text
MovieRepository.search(keyword, page, limit)
```

搜索结果页滚动到底加载下一页；不再只显示前 20 条。

## 注意

- `vod_name|vod_en|...` 是 ThinkPHP 的 OR 条件写法；
- 关键词含 `%`/`_` 时可能被当 LIKE 通配符，当前按普通搜索处理；
- 如果搜索字段不够，可加 `vod_blurb`、`vod_tag`。
