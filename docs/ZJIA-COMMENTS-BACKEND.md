# Z家音视频评论后端方案（R-559，9443）

> 状态：**已由用户部署 9443 表/接口；App 已接并发布 0.10.011 / 465（第一档 GitHub 发布，用户真机通过）**。服务端 `zjia_mask_name` 曾因漏 `$this->` 造成 list 500，用户已修；实测视频 list 200、`comment_name` 脱敏，App 评论列表恢复。
> 需求：R-559。评论必须同时覆盖 Z家直链音频（PlayerScreen）与视频（MvScreen），复用公共 `CommentPanel`/`CommentBackend`，不新建评论 UI/播放器。
> 服务端操作只由用户本人执行（C-209）；本文给路径、SQL、接口、备份/回滚/影响，不代改服务器。

## 1. 需要改什么

最少需要三项：

1. 在 9443 当前数据库新建一张 `zjia_comment` 表；
2. 在现有 `/mobile/api` 控制器增加三个方法：`zjia_comment_list`（公开读）、`zjia_comment_send`（登录写/回复）、`zjia_comment_delete`（登录删除本人）；
3. 写接口接入 mMusic 账号登录校验（推荐方案见 §3）。

不改现有 4 个媒体接口（`getAllLoaclitem`/`getLoaclitem`/`searchalbum`/`getalbumlist`）及任何媒体文件；不新建独立库。

## 2. 建议定位服务端文件（由用户执行，先核对）

项目历史记录里 9443 属 ThinkPHP 站点 `zspcms`；先定位实际文件，不要猜路径：

```bash
APP=/home/user/zspcms/afile/opt/lampp/htdocs/tp
grep -R "function getLoaclitem" -n "$APP/app" | head
grep -R "getLoaclitem" -n "$APP/app/mobile/controller" | head
ls "$APP/config"; grep -R "type.*mysql\|database" -n "$APP/config" "$APP/.env" 2>/dev/null | head
```

- 预期：`$APP/app/mobile/controller/Api.php` 拥有 `getLoaclitem`，新增方法可直接加在这里。
- 数据库连接用该 ThinkPHP 项目现有配置/`Db` 对象，不另写连接串。
- 如果 9443 实际不是这个目录，请把 `getLoaclitem` 所在控制器路径发我，我按原文件出补丁。

## 3. 登录身份（推荐方案：复用 mMusic 账号）

App 已有 mMusic 账号登录（`MaccmsAuth`，站点 `https://mv.6deng.cn:7443`，cookie `PHPSESSID`/`gdfshopsession`）。推荐：

- App 的评论请求复用 `MaccmsCookieJar`（同一个 host `mv.6deng.cn`，cookie 会随 9443 请求发送）；
- 9443 评论写接口从请求 Cookie 中取 `PHPSESSID`/`gdfshopsession`，用 `curl` 调 7443 现有：
  `https://mv.6deng.cn:7443/index.php/user/appinfo`
  - `code=1` 且有 `data.user_id` → 取 `user_id`、`user_nick_name`（回退 `user_name`）、`user_portrait`；
  - 否则返回 `code=1003, msg="请先登录 mMusic 账号"`。
- 不在请求里接收 `user_id`；不能信任客户端传的用户身份。
- 读评论不要求登录；发送/回复/删除要求登录；删除仅本人。
- 9443 的 `zspsession` 与该 bridge 无关，不要混用；如果 9443 已直接把 mMusic 账号用户放进自己的 session，也可以改为直接读该 session（需要告诉我实际字段）。

若你决定 **9443 自有账号**，App 需要另加登录流程；若决定 **游客**，则可以做，但我不建议公开写接口无鉴权。

## 4. 建表 SQL（MySQL/MariaDB）

执行前先备份（见 §7）；表名、字符集按 9443 库现状调整：

```sql
CREATE TABLE IF NOT EXISTS `zjia_comment` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `media_key` VARCHAR(1024) NOT NULL COMMENT 'App 传入的完整 directUrl 的 MD5 小写；按此聚合评论（R-562）',
  `parent_id` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '0=根评论；非0=所属根评论id（回复统一挂根）',
  `user_id` BIGINT UNSIGNED NOT NULL COMMENT 'mMusic账号 user_id（服务端校验后写入）',
  `user_name` VARCHAR(64) NOT NULL DEFAULT '',
  `avatar_url` VARCHAR(255) NOT NULL DEFAULT '',
  `content` VARCHAR(1000) NOT NULL COMMENT '1..500字，strip_tags后',
  `status` TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '1正常 0已删除',
  `ip` VARCHAR(45) NOT NULL DEFAULT '',
  `created_at` INT UNSIGNED NOT NULL COMMENT 'Unix秒',
  `updated_at` INT UNSIGNED NOT NULL COMMENT 'Unix秒',
  PRIMARY KEY (`id`),
  KEY `idx_media` (`media_key`(191), `status`, `id`),
  KEY `idx_parent` (`parent_id`, `status`, `id`),
  KEY `idx_user` (`user_id`),
  KEY `idx_ip_time` (`ip`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
```

- **列名对照**：数据库列是 `content`，接口 JSON 显示字段是 `comment_content`（SQL 用 `content as comment_content` 别名）；SQL 清理/查询必须用 `content`，不能写 `comment_content`。
- 评论按 `media_key` 聚合；R-562 起 `media_key` = App 完整 `directUrl` 的小写 MD5（32 位 hex）。例如 `https://mv.6deng.cn:9443/wwwvideos3/...m4a` → `7eae11e3561ee21a8cb2ee012934e88c`。不要只取文件名，避免不同目录同名文件串评论。
- 根评论 `parent_id=0`；回复挂到所属根评论。只支持一层回复（与现有 `CommentPanel` 展示一致）；回复回复时服务端把 `parent_id` 归到根。
- 删除只做软删 `status=0`；不物理删除。
- 无点赞字段/不新建点赞表；接口固定 `comment_up=0`。

## 5. 接口契约（JSON，服务端必须按此返回）

基址：`https://mv.6deng.cn:9443`。请求用 form/query；R-562 起 `media_key` 固定为 32 位小写 MD5，无需再 URL 编码。

### 5.1 列表（公开）

```text
GET /mobile/api/zjia_comment_list?media_key=<32位md5>&page=1&limit=20
```

- `page` 从 1，`limit` 1..50，按 `id DESC` 返回根评论（`parent_id=0,status=1`）。
- `total` 是根评论总数，不含回复。
- 返回：
```json
{
  "code": 1,
  "msg": "",
  "total": 1,
  "list": [
    {
      "comment_id": 11,
      "user_id": 123,
      "comment_name": "tony",
      "user_portrait": "https://.../avatar.jpg",
      "comment_content": "不错",
      "comment_time": 1766400000,
      "comment_up": 0,
      "sub": [
        {
          "comment_id": 12,
          "user_id": 456,
          "comment_name": "访客",
          "user_portrait": "",
          "comment_content": "同意",
          "comment_time": 1766400010,
          "comment_up": 0,
          "sub": []
        }
      ]
    }
  ]
}
```

- `comment_time` 用 Unix 秒；App 侧转毫秒。
- `sub` 为回复（`status=1`），按 `id ASC`。
- 不暴露 `ip`、`media_key` 以外的敏感字段；`user_id` 仅用于显示/删除本人判断。
- 空列表 `list=[]`、`total=0`；错误用 `code=0` 和中文 `msg`。

### 5.2 发送/回复（登录）

```text
POST /mobile/api/zjia_comment_send
media_key=<32位md5>&content=<1..500字>&comment_pid=0
```

- `comment_pid=0` 根评论；`>0` 回复。目标必须是同一 `media_key` 且 `status=1`；目标若是回复，归到它的根。
- 内容 `trim` 后 1..500 字，`strip_tags`；空/超长拒绝。
- 服务端校验登录，写入来自 session/appinfo 的 `user_id/name/avatar`；**忽略**请求里的用户字段。
- 建议限流：同一用户/IP 5 秒 1 条、24 小时 50 条；可按站点现状调整。
- 返回：
```json
{"code":1,"msg":"已发送","comment_id":13}
```
- 未登录 `code=1003`；父评论不存在/不属于该媒体 `code=1004`；内容问题 `code=1002`。

### 5.3 删除（登录、仅本人）

```text
POST /mobile/api/zjia_comment_delete
media_key=<32位md5>&comment_id=13
```

- 必须同一 `media_key`、`status=1`、`user_id` 等于当前 mMusic 用户；否则拒绝。
- 软删 `status=0`；根评论删除后其回复不再出现在列表（不物理删除）。
- 返回 `{"code":1,"msg":"已删除"}`；未登录 `code=1003`；非本人/不存在 `code=1003`。

## 6. 服务端实现提示（给已有 ThinkPHP 控制器加方法）

- 三个方法加入 `getLoaclitem` 所在控制器，在现有路由 `/mobile/api/<方法名>` 下暴露；若控制器有方法白名单（如 `$noNeedLogin`/`$allow`），把 3 个方法加入。
- 列表可用现有 `Db` 查询：根评论 count/page，然后一次查本页 `parent_id IN (根ids)` 的回复并分组拼 `sub`。
- 写接口先调 `/index.php/user/appinfo` bridge（或不传 `user_id` 的等价登录校验），再写库；使用参数绑定/预处理，不拼 SQL。
- 输出保持 `Content-Type: application/json; charset=utf-8`，与现有 9443 API 一致；错误不返回堆栈/SQL。
- 不在 App 请求里接收 `user_id`；不把 Cookie/密码写入日志。

## 7. 操作、备份、回滚、影响（用户本人执行）

建议顺序：

1. 确认控制器、数据库名、表前缀、7443 appinfo 可达；记录当前文件 sha256。
2. 备份：
```bash
APP=/home/user/zspcms/afile/opt/lampp/htdocs/tp
cp "$APP/app/mobile/controller/Api.php" "$APP/app/mobile/controller/Api.php.bak.$(date +%F-%H%M)"
# 数据库备份（用现有 .env/config 的库名/账号；不把密码写进命令历史可交互输入）
mysqldump -u "$DB_USER" -p --single-transaction "$DB_NAME" > "$HOME/zjia_comment_before_$(date +%F-%H%M).sql"
```
3. 执行 §4 建表 SQL；确认 `SHOW CREATE TABLE zjia_comment;`。
4. 按 §5 加方法；保存后检查 `php -l Api.php`（若装了 PHP CLI）。
5. 用 curl 做 §8 验证；特别验证未登录发送被拒、读接口匿名可看。
6. 服务端通过后告诉我；我实现 App 端并做音频/视频双侧测试、然后再私有预发。

回滚：
- 恢复 `Api.php` 备份文件（`cp ...bak ...`）；
- 如新表没有评论数据，可 `DROP TABLE zjia_comment;`；如已有数据，先恢复上面的 dump，不要直接删表。
- 影响范围：只新增 `/mobile/api/zjia_comment_*` 与 `zjia_comment`；现有 4 个媒体接口、媒体文件、现有评论表不动。发布仍遵循 C-209：AI 不代改服务器。

## 8. 验证样例

```bash
BASE='https://mv.6deng.cn:9443/mobile/api'
KEY='https%3A%2F%2Fmv.6deng.cn%3A9443%2Fwwwvideos3%2F%E6%AD%8C%E6%9B%B2%2F%E5%BC%B5%E6%83%A0%E5%A6%B9%E7%B6%93%E5%85%B8%201%EF%BC%88%E5%86%85%E9%99%84%E6%AD%8C%E8%A9%9E%EF%BC%8901%20%E8%81%BD%E6%B5%B7%20%2002%20%E5%8E%9F%E4%BE%86%E4%BD%A0%E4%BB%80%E9%BA%BC%E9%83%BD%E4%B8%8D%E6%83%B3%E8%A6%81%20%2003%20%E8%97%8D%E5%A4%A9%20%2004%20%E5%8B%87%E6%95%A2%20%5Bn-iBlHIKeGI%5D.mp4'
curl -s "$BASE/zjia_comment_list?media_key=$KEY&page=1&limit=20"
curl -s -X POST "$BASE/zjia_comment_send" -d "media_key=$KEY&content=test&comment_pid=0"
# 未登录应返回 code=1003；登录后需用 App/浏览器 cookie 测试成功路径
```

## 9. App 端后续（服务端就绪后）

- 新增 `ZJiaCommentApi`（复用 `MaccmsCookieJar`）与 `ZJiaCommentBackend`，实现现有 `CommentBackend`（list/total/post/reply/delete）。
- 评论按 `media_key = md5(完整 directUrl)` 聚合；App 传 `media_key` 与显示用 `targetId`（stable hash），不信任客户端用户身份。
- 视频 `MvScreen` 直链右侧动作栏加「评论」；音频 `PlayerScreen` 直链图标行加「评论」；点击复用 `CommentPanel`，不新建评论 UI/播放器。
- 读评论不要求登录；发送/回复/删除需 mMusic 账号登录；删除仅本人。`CommentPanel` 的 `supportsSort=false`（v1 只按最新），`supportsDelete=true`。
- 双侧真实数据验收通过后再按第一档私有预发；服务端未就绪不发布不可用入口。

## 10. 已确认（2026-12-22）

1. **登录身份**：不用 9443 自有账号，直接复用 mMusic 账号（7443 Maccms 登录态）；9443 写接口通过 7443 `appinfo` 校验。App 评论请求将带 MaccmsCookies。
2. **范围**：只做一层回复；软删除；按最新排序；无点赞。
3. **媒体键**：`media_key` = App 传入的完整 `directUrl` 的小写 MD5（R-562）。
4. **数据库**：无需另给数据库名/表前缀；使用 `Db::connect('web')` 现有连接和 `zjia_comment` 表名。
5. **鉴权**：读评论公开；发送/回复/删除需 mMusic 账号；删除仅本人；服务端不接受客户端 `user_id`。

仍需：把 `getLoaclitem` 所在控制器文件（或确认其路径）发我，以便按实际 import/helper 给精确补丁；其余方案按本文执行。

## 11. 按你贴出的 9443 API 风格的参考实现（ThinkPHP）

你贴出的 `getLoaclitem`/`getalbumlist` 使用 `Db::connect('web')`、`I()`、`json()`；下面按同一风格写参考方法，便于你加到 **`getLoaclitem` 所在控制器**（通常是 `app/mobile/controller/Api.php`，请以 `grep -R "function getLoaclitem"` 的实际结果为准）。方法依赖现有 `Db`、`json()`；若控制器有方法白名单/`noNeedLogin`，`zjia_comment_list` 放公开，`_send`/`_delete` 放需要登录。

> 我这边没有 9443 服务器，无法代执行 PHP 语法检查或 curl；**先不要直接生产粘贴**。把 `Api.php` 原文发我后，我按实际 import/helper/表前缀改好，再让你 `php -l` + curl 验收。

```php
    /* ===== Z家评论（R-559），参考实现 ===== */

    /** 用 App 带来的 mMusic 账号 cookie 调 7443 appinfo，返回用户数组；失败 null。 */
    private function _zjia_comment_user()
    {
        $cookies = [];
        foreach ($_COOKIE as $k => $v) {
            if ($k === 'zspsession' || $v === '') continue;
            $cookies[] = $k . '=' . $v;
        }
        if (!$cookies || !function_exists('curl_init')) return null;

        $ch = curl_init('https://mv.6deng.cn:7443/index.php/user/appinfo');
        curl_setopt_array($ch, [
            CURLOPT_RETURNTRANSFER => true,
            CURLOPT_HTTPHEADER => [
                'Cookie: ' . implode('; ', $cookies),
                'X-Requested-With: XMLHttpRequest',
            ],
            CURLOPT_CONNECTTIMEOUT => 2,
            CURLOPT_TIMEOUT => 5,
        ]);
        $body = curl_exec($ch);
        $http = curl_getinfo($ch, CURLINFO_HTTP_CODE);
        curl_close($ch);
        if ($http !== 200 || !is_string($body)) return null;

        $j = json_decode($body, true);
        if (!is_array($j) || (int)($j['code'] ?? 0) !== 1 || empty($j['data']['user_id'])) return null;
        return $j['data'];
    }

    private function _zjia_comment_row($row)
    {
        return [
            'comment_id' => (int)$row['comment_id'],
            'user_id' => (int)$row['user_id'],
            'comment_name' => (string)$row['comment_name'],
            'user_portrait' => (string)$row['user_portrait'],
            'comment_content' => (string)$row['comment_content'],
            'comment_time' => (int)$row['comment_time'],
            'comment_up' => 0,
            'sub' => [],
        ];
    }

    /** 公开列表：只返回根评论；回复放 sub。 */
    public function zjia_comment_list()
    {
        $mediaKey = trim((string)($_GET['media_key'] ?? ''));
        if ($mediaKey === '' || strlen($mediaKey) > 1024) {
            return json(['code' => 0, 'msg' => 'media_key 参数错误', 'total' => 0, 'list' => []]);
        }
        $page = max(1, (int)($_GET['page'] ?? 1));
        $limit = min(50, max(1, (int)($_GET['limit'] ?? 20)));

        $total = (int)Db::connect('web')->table('zjia_comment')
            ->where('media_key', $mediaKey)
            ->where('parent_id', 0)
            ->where('status', 1)
            ->count();

        $rows = Db::connect('web')->table('zjia_comment')
            ->field('id as comment_id,user_id,user_name as comment_name,avatar_url as user_portrait,content as comment_content,created_at as comment_time')
            ->where('media_key', $mediaKey)
            ->where('parent_id', 0)
            ->where('status', 1)
            ->order('id', 'desc')
            ->limit(($page - 1) * $limit, $limit)
            ->select()->toArray();
        if (!is_array($rows)) $rows = [];

        $list = [];
        $ids = [];
        foreach ($rows as $row) {
            $item = $this->_zjia_comment_row($row);
            $list[] = $item;
            $ids[] = $item['comment_id'];
        }
        if ($ids) {
            $replies = Db::connect('web')->table('zjia_comment')
                ->field('id as comment_id,parent_id,user_id,user_name as comment_name,avatar_url as user_portrait,content as comment_content,created_at as comment_time')
                ->where('media_key', $mediaKey)
                ->where('parent_id', 'in', $ids)
                ->where('status', 1)
                ->order('id', 'asc')
                ->select()->toArray();
            if (!is_array($replies)) $replies = [];
            $byRoot = [];
            foreach ($replies as $reply) {
                $byRoot[(int)$reply['parent_id']][] = $this->_zjia_comment_row($reply);
            }
            foreach ($list as &$item) {
                $item['sub'] = $byRoot[$item['comment_id']] ?? [];
            }
            unset($item);
        }
        return json(['code' => 1, 'msg' => '', 'total' => $total, 'list' => $list]);
    }

    /** 登录发送；comment_pid>0 为回复（目标若是回复，归到其根评论）。 */
    public function zjia_comment_send()
    {
        $user = $this->_zjia_comment_user();
        if (!$user) return json(['code' => 1003, 'msg' => '请先登录 mMusic 账号']);

        $mediaKey = trim((string)($_POST['media_key'] ?? ''));
        $content = trim(strip_tags((string)($_POST['content'] ?? '')));
        $pid = max(0, (int)($_POST['comment_pid'] ?? 0));
        if ($mediaKey === '' || strlen($mediaKey) > 1024) {
            return json(['code' => 1002, 'msg' => 'media_key 参数错误']);
        }
        $len = function_exists('mb_strlen') ? mb_strlen($content, 'UTF-8') : strlen($content);
        if ($content === '' || $len > 500) {
            return json(['code' => 1002, 'msg' => '评论内容需为 1-500 字']);
        }

        $ip = (string)($_SERVER['REMOTE_ADDR'] ?? '');
        $now = time();
        $recent = (int)Db::connect('web')->table('zjia_comment')
            ->where('user_id', (int)$user['user_id'])
            ->where('created_at', '>', $now - 5)
            ->count();
        if ($recent > 0) return json(['code' => 1005, 'msg' => '发送太快，请稍后再试']);

        $parentId = 0;
        if ($pid > 0) {
            $target = Db::connect('web')->table('zjia_comment')
                ->where('id', $pid)
                ->where('media_key', $mediaKey)
                ->where('status', 1)
                ->find();
            if (!$target) return json(['code' => 1004, 'msg' => '要回复的评论不存在']);
            $parentId = ((int)$target['parent_id'] > 0) ? (int)$target['parent_id'] : (int)$target['id'];
        }

        $name = trim((string)($user['user_nick_name'] ?? ''));
        if ($name === '') $name = trim((string)($user['user_name'] ?? ''));
        $avatar = trim((string)($user['user_portrait'] ?? ''));

        $id = Db::connect('web')->table('zjia_comment')->insertGetId([
            'media_key' => $mediaKey,
            'parent_id' => $parentId,
            'user_id' => (int)$user['user_id'],
            'user_name' => $name,
            'avatar_url' => $avatar,
            'content' => $content,
            'status' => 1,
            'ip' => $ip,
            'created_at' => $now,
            'updated_at' => $now,
        ]);
        return json(['code' => 1, 'msg' => '已发送', 'comment_id' => $id]);
    }

    /** 登录删除本人评论（软删）。 */
    public function zjia_comment_delete()
    {
        $user = $this->_zjia_comment_user();
        if (!$user) return json(['code' => 1003, 'msg' => '请先登录 mMusic 账号']);

        $mediaKey = trim((string)($_POST['media_key'] ?? ''));
        $commentId = (int)($_POST['comment_id'] ?? 0);
        if ($mediaKey === '' || $commentId <= 0) {
            return json(['code' => 1002, 'msg' => '参数错误']);
        }

        $row = Db::connect('web')->table('zjia_comment')
            ->where('id', $commentId)
            ->where('media_key', $mediaKey)
            ->where('status', 1)
            ->find();
        if (!$row) return json(['code' => 1003, 'msg' => '评论不存在']);
        if ((int)$row['user_id'] !== (int)$user['user_id']) {
            return json(['code' => 1003, 'msg' => '只能删除自己的评论']);
        }

        Db::connect('web')->table('zjia_comment')
            ->where('id', $commentId)
            ->where('media_key', $mediaKey)
            ->update(['status' => 0, 'updated_at' => time()]);
        return json(['code' => 1, 'msg' => '已删除']);
    }
```

- 方法名大小写按你现有控制器风格；如果 9443 的控制器方法有统一 `noNeedLogin` 白名单，请把 `zjia_comment_list` 放入公开，send/delete 不放。
- 建议写接口额外要求 `X-Requested-With: XMLHttpRequest`（App 会带），降低跨站表单风险。
- 需要把 `media_key` 的 `CREATE TABLE` 建在 `Db::connect('web')` 指向的库；若 9443 实际不是这个 controller，以你确认的路径为准。

## 12. App 端接入与验证（2026-12-22）

已接入并发布 `0.10.011 / 465`（第一档 GitHub 发布，用户真机通过）：

- 新增 `data/zjia/ZJiaCommentApi`：调用 9443 `zjia_comment_list/send/delete`，复用 `MaccmsCookieJar` 发送 mMusic 账号 cookie；头像相对路径按 7443 基址补全；`media_key` 统一为 `md5(完整 directUrl)`（R-562）。
- 新增 `ui/comment/ZJiaCommentBackend`：实现公共 `CommentBackend`；`supportsSort=false`、`supportsDelete=true`、`isLoggedIn=MaccmsAuth.isLoggedIn`。
- 音频：`PlayerScreen` 直链图标行新增「评论」按钮 → `Route.ZJiaComments` → 公共 `CommentScreen/CommentPanel`；返回后角标读取 `ZJiaCommentCountStore`。
- 视频：`MvScreen` 直链右侧动作栏新增「评论」→ 复用页内 `CommentPanel`（视频继续播放）；切换视频关闭评论；关闭面板后刷新角标。
- **R-560**：根评论、回复、回复 @ 名称的号码统一脱敏（`158****5253`）。
- **R-561**：音频/视频评论图标显示当前根评论数角标；0 不显示；删除/新增返回后刷新。
- **R-562**：`media_key` 改为 MD5；App 与服务端已按 `7eae11e3561ee21a8cb2ee012934e88c` 实测能取到同一评论。
- **服务端联调**：`zjia_comment_list` 的 `select()` 返回 `Collection`，参考代码的 `is_array` 判断曾丢弃根列表；用户改为 `select()->toArray()` 后，根评论/sub、发送、删除均恢复。
- **测试**：JVM **326 / 320 passed / 0 failed / 6 skipped / 67 类**；UI **249/249**；一致性/复用 **99/99**；设备验证音频根评论/回复/删除、视频内嵌评论、脱敏、角标、MD5、视频播放不中断；服务端 mask 修复后视频评论列表 200、`158****5253`，`r563-server-mask-test` 已删除。
- **当前公开 release**：`dist/mMusic-1.00.003.apk`（sha `6fe2deccefb750972a365fedefef7263a636c5dc3d916a33be50a43745ec50f5`）；当前公开 1.00.013；0.10.011 为历史发布。
- **2026-12-22 已处理**：用户已 `TRUNCATE zjia_comment` 清空表；旧 URL 迁移与测试行清理无需再做。服务端 mask 已修，视频 list 实测 200；App 列表与脱敏已回归。
- 测试报告：`projects/mMusic/test-report/TEST_REPORT_2026-12-22-R559-ZJIA-COMMENTS.md`。

## 13. R-562 媒体键改 MD5 的迁移说明

- App 0.10.010 之后每个评论请求的 `media_key` 都是 `md5(完整 directUrl)`（32 位小写 hex）；服务端现有 `zjia_comment_list/send/delete` 代码不用改，只按传入值存取。
- 新评论直接存 hash；**旧评论**如果在 `status=1` 且 `media_key` 还是完整 URL，需要迁移，否则新 App 看不到旧评论。
- 先备份，再检查：
```sql
SELECT COUNT(*) AS old_active
FROM zjia_comment
WHERE status = 1 AND media_key NOT REGEXP '^[0-9a-f]{32}$';
```
- 有旧数据时（先确保备份可回滚）：
```sql
UPDATE zjia_comment
SET media_key = LOWER(MD5(media_key))
WHERE media_key NOT REGEXP '^[0-9a-f]{32}$';
```
- 迁移后可选择收窄字段（可选；先确认已无旧值）：
```sql
ALTER TABLE zjia_comment MODIFY media_key CHAR(32) NOT NULL;
```
- 本次测试产生的测试软删行清理（只删测试文案；先 `SELECT id,status,content` 确认）：
```sql
SELECT id, status, content FROM zjia_comment
WHERE content LIKE 'r559-%' OR content LIKE 'r562-%'
   OR content LIKE 'r563-%' OR content LIKE 'r567-%';

DELETE FROM zjia_comment
WHERE status = 0 AND (content LIKE 'r559-%' OR content LIKE 'r562-%'
   OR content LIKE 'r563-%' OR content LIKE 'r567-%');
```


## 14. 用户名脱敏（R-560）

App 已在 `ZJiaCommentRow.toCommentItem` 统一脱敏（`138****0000` → `158****5253`；根评论、回复、回复 @ 名称都生效）。

用户 2026-12-22 已把服务端脱敏加到 `_zjia_comment_row`（`zjia_mask_name`，同样前 3 后 4）。首次部署时因 `zjia_comment_list` 把类方法当全局函数调用返回 HTTP 500；用户已修为 `$this->zjia_mask_name(...)`，回归视频 list 200、`comment_name` 返回 `158****5253`。修复方式：

- 类内改为 `$this->zjia_mask_name($row['comment_name'])`；或
- 把 `zjia_mask_name` 定义成类外全局函数（去掉 `public`/class 内定义）。

回归已做：空列表（无行）200、有根评论/回复 200、App 显示 `158****5253`、未登录写 1003、本人删除；测试评论 `r563-server-mask-test` 已通过 App 删除。

```php
// 服务端当前已改为（同控制器内）：
'comment_name' => (string)$this->zjia_mask_name($row['comment_name']),
```

- App 的脱敏逻辑对服务端已返回的 `****` 结果保持原样，不会二次处理。
- 旧评论如仍存完整号码，可在输出层脱敏；服务端需先备份再改。
