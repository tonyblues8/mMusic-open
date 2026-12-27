# 弹幕后台（按时间窗口 + manifest 版本优化）

> 铁律：以下 SQL/PHP 由你部署，我没有改服务器。App 侧等接口上线后切窗口加载。

## 1. SQL

```sql
-- 弹幕正文：一条弹幕一行
CREATE TABLE IF NOT EXISTS `mac_danmaku` (
  `danmaku_id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `vod_id` int unsigned NOT NULL DEFAULT 0,
  `episode` int unsigned NOT NULL DEFAULT 0,
  `time_ms` int unsigned NOT NULL DEFAULT 0,
  `content` varchar(80) NOT NULL DEFAULT '',
  `color` varchar(9) NOT NULL DEFAULT '#FFFFFF',
  `user_id` int unsigned NOT NULL DEFAULT 0,
  `user_name` varchar(64) NOT NULL DEFAULT '',
  `status` tinyint NOT NULL DEFAULT 1,
  `created_at` int unsigned NOT NULL DEFAULT 0,
  PRIMARY KEY (`danmaku_id`),
  KEY `vod_episode_time` (`vod_id`,`episode`,`status`,`time_ms`),
  KEY `user_time` (`user_id`,`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 每集一个轻量版本/计数，不存正文
CREATE TABLE IF NOT EXISTS `mac_danmaku_manifest` (
  `vod_id` int unsigned NOT NULL DEFAULT 0,
  `episode` int unsigned NOT NULL DEFAULT 0,
  `cnt` int unsigned NOT NULL DEFAULT 0,
  `version` bigint unsigned NOT NULL DEFAULT 0,
  `updated_at` int unsigned NOT NULL DEFAULT 0,
  PRIMARY KEY (`vod_id`,`episode`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
```

旧库补索引/补 manifest：

```sql
ALTER TABLE `mac_danmaku`
  ADD KEY `vod_episode_time` (`vod_id`,`episode`,`status`,`time_ms`);

INSERT INTO `mac_danmaku_manifest` (`vod_id`,`episode`,`cnt`,`version`,`updated_at`)
SELECT `vod_id`,`episode`,COUNT(*),1,MAX(`created_at`)
FROM `mac_danmaku` WHERE `status`=1
GROUP BY `vod_id`,`episode`
ON DUPLICATE KEY UPDATE
  `cnt`=VALUES(`cnt`),
  `updated_at`=VALUES(`updated_at`);
```

## 2. `danmaku_list`（窗口 + 增量）

请求：

```text
GET /index.php/user/danmaku_list
  ?vod_id=147&episode=0
  &from_ms=60000&to_ms=120000
  &after_id=0
  &limit=200
```

返回：

```json
{"code":1,"msg":"ok","version":12,"data":[...]}
```

- `from_ms`/`to_ms` 可选；不传则整集（兼容旧版）；
- `after_id` > 0 时只取更新的弹幕，用于实时轮询；
- `limit` 最大 200，默认 200；
- 返回 `version` 来自 manifest。

```php
public function danmaku_list()
{
    $vodId = intval(input('vod_id/d'));
    $episode = intval(input('episode/d'));
    $fromMs = max(0, intval(input('from_ms/d')));
    $toMs = max(0, intval(input('to_ms/d')));
    $afterId = max(0, intval(input('after_id/d')));
    $limit = intval(input('limit/d'));
    if ($limit < 1 || $limit > 200) $limit = 200;

    if ($vodId <= 0 || $episode < 0) {
        return json(['code' => 1001, 'msg' => '参数错误']);
    }

    $q = \think\Db::name('danmaku')
        ->where('vod_id', $vodId)
        ->where('episode', $episode)
        ->where('status', 1);

    if ($fromMs > 0) $q->where('time_ms', '>=', $fromMs);
    if ($toMs > 0) $q->where('time_ms', '<=', $toMs);
    if ($afterId > 0) $q->where('danmaku_id', '>', $afterId);

    $rows = $q->order($afterId > 0 ? 'danmaku_id asc' : 'time_ms asc')
        ->limit($limit)
        ->field('danmaku_id as id,time_ms,content as text,color,user_name')
        ->select();

    $version = \think\Db::name('danmaku_manifest')
        ->where('vod_id', $vodId)->where('episode', $episode)
        ->value('version');

    return json([
        'code' => 1,
        'msg' => 'ok',
        'version' => intval($version ?: 0),
        'data' => $rows ?: [],
    ]);
}
```

## 3. `danmaku_send`（写正文 + 原子更新 manifest）

```php
public function danmaku_send()
{
    $user = $GLOBALS['user'];
    if (empty($user['user_id'])) {
        return json(['code' => 1002, 'msg' => '请先登录']);
    }

    $vodId = intval(input('vod_id/d'));
    $episode = intval(input('episode/d'));
    $timeMs = intval(input('time_ms/d'));
    $text = trim(input('text', '', 'strip_tags'));
    $color = trim(input('color', '#FFFFFF'));

    if ($vodId <= 0 || $episode < 0 || $timeMs < 0) {
        return json(['code' => 1001, 'msg' => '参数错误']);
    }
    if ($text === '' || mb_strlen($text, 'UTF-8') > 80) {
        return json(['code' => 1003, 'msg' => '弹幕 1–80 字']);
    }
    if (!preg_match('/^#[0-9a-fA-F]{6}$/', $color)) {
        $color = '#FFFFFF';
    }

    $last = \think\Db::name('danmaku')
        ->where('user_id', intval($user['user_id']))
        ->order('danmaku_id desc')
        ->value('created_at');
    if ($last && time() - intval($last) < 5) {
        return json(['code' => 1004, 'msg' => '发送太快，请 5 秒后再试']);
    }

    \think\Db::name('danmaku')->insert([
        'vod_id' => $vodId,
        'episode' => $episode,
        'time_ms' => min($timeMs, 24 * 3600 * 1000),
        'content' => $text,
        'color' => $color,
        'user_id' => intval($user['user_id']),
        'user_name' => (string)$user['user_name'],
        'status' => 1,
        'created_at' => time(),
    ]);

    $prefix = config('database.prefix');
    $table = $prefix . 'danmaku_manifest';
    \think\Db::execute(
        "INSERT INTO `{$table}` (`vod_id`,`episode`,`cnt`,`version`,`updated_at`)
         VALUES (?,?,1,1,?)
         ON DUPLICATE KEY UPDATE `cnt`=`cnt`+1, `version`=`version`+1, `updated_at`=VALUES(`updated_at`)",
        [$vodId, $episode, time()]
    );

    return json(['code' => 1, 'msg' => '发送成功']);
}
```

## 4. 白名单

```php
if (in_array($ac, [
    'login','logout','ajax_login','reg','ifregedcheck','ifregedcheckm',
    'findpass','findpass_msg','findpass_reset','reg_msg','oauth',
    'logincallback','visit','danmaku_list','danmaku_send'
])) {
```

## 5. App 侧接下来做什么

1. 播放页按 `当前集 + 当前播放位置 ±30s` 请求；
2. 缓存已加载窗口，滑到边界时预取下一段；
3. 用 `version` 判断整集缓存是否失效；
4. 实时轮询 `after_id`（比如 10s 一次），只拉新增；
5. 本地 `DanmakuStore` 保留离线兜底。

你部署完 SQL/PHP 后告诉我，我发 0.9.274，把这些窗口/缓存逻辑接上。

## 6. FG-03 删除/权限最小方案（R-548）

- `danmaku_list` 返回增加 `is_mine`（当前 session 用户的弹幕为 true）；不再返回 `user_id`。
- 新接口 `POST /index.php/user/danmaku_delete`，参数 `danmaku_id`：
  - mMusic 登录校验；
  - 只允许 `user_id` 等于当前用户；
  - 软删 `status=0`，并原子更新 `danmaku_manifest` 的 `cnt`/`version`；
  - 重复删除幂等返回成功；未登录 1002、他人 1003。
- App：`DanmakuMessage.isMine` + `DanmakuRepository.delete`；播放页弹幕面板显示“我的弹幕”，删除后本地移除并刷新。
- 白名单增加 `danmaku_delete`。
- 服务端文件同样在 `User.php`；备份 `User.php.bak.20261221-fg03`。
