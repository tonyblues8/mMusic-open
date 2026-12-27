# Z家弹幕后端方案（R-592，9443）

> **状态：已由用户部署（2026-12-23），App 已接入并私有预发 1.00.016 / 484（待用户真机）。** App 侧复用影视弹幕 UI/逻辑。
> 需求：R-592「给Z家模块加上弹幕功能。功能和影视模块的弹幕功能一样。」
> **铁律（C-209）**：以下 SQL/PHP/命令只供你本人执行；AI 不登录服务器、不 scp、不写文件/数据库。
> Z家没有 Maccms 的 `vod_id`/集数；沿用 Z家评论（R-559/R-562）的 `media_key = 完整 directUrl 的小写 MD5`，在 9443 新增独立弹幕表/接口，**不改**影视的 `mac_danmaku` 表、4 个 Z家媒体接口和 `zjia_comment` 表。

## 1. 需要你做的三件事

1. 在 9443 当前数据库（`Db::connect('web')` 那个连接）新建 **2 张表**：`zjia_danmaku`、`zjia_danmaku_manifest`；
2. 在已有 `zjia_comment_*` 的同一个控制器（`getLoaclitem` 所在；历史定位 `$APP/app/mobile/controller/Api.php`，以 `grep -R "function zjia_comment_list"` 实际结果为准）加入 3 个方法：`zjia_danmaku_list` / `zjia_danmaku_send` / `zjia_danmaku_delete`；
3. 把 3 个方法加入该控制器的公开路由/白名单（与 `zjia_comment_list/send/delete` 同样的位置）；登录校验在方法内部做。

**不动**：现有 PHP 方法、影视 `mac_danmaku`、媒体文件、`zjia_comment` 表。没有新增独立账号。

## 2. 建表 SQL

```sql
-- 一条弹幕一行；media_key = App 完整 directUrl 的小写 MD5
CREATE TABLE IF NOT EXISTS `zjia_danmaku` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `media_key` CHAR(32) NOT NULL COMMENT '完整 directUrl 的 MD5 小写（与 zjia_comment 一致）',
  `time_ms` INT UNSIGNED NOT NULL DEFAULT 0 COMMENT '播放时间毫秒',
  `content` VARCHAR(80) NOT NULL DEFAULT '',
  `color` VARCHAR(9) NOT NULL DEFAULT '#FFFFFF',
  `user_id` BIGINT UNSIGNED NOT NULL DEFAULT 0,
  `user_name` VARCHAR(64) NOT NULL DEFAULT '',
  `status` TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '1正常 0已删除',
  `created_at` INT UNSIGNED NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  KEY `idx_media_time` (`media_key`,`status`,`time_ms`),
  KEY `idx_media_id` (`media_key`,`status`,`id`),
  KEY `idx_user_time` (`user_id`,`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 每个 media_key 一个轻量版本/计数（不存正文）
CREATE TABLE IF NOT EXISTS `zjia_danmaku_manifest` (
  `media_key` CHAR(32) NOT NULL,
  `cnt` INT UNSIGNED NOT NULL DEFAULT 0,
  `version` BIGINT UNSIGNED NOT NULL DEFAULT 0,
  `updated_at` INT UNSIGNED NOT NULL DEFAULT 0,
  PRIMARY KEY (`media_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
```

## 3. 接口契约

基址 `https://mv.6deng.cn:9443/mobile/api`。JSON 与现有 9443 接口一致：`code=1` 成功，其余为中文 `msg`。

### 3.1 列表（公开，可选登录态）

```text
GET /mobile/api/zjia_danmaku_list?media_key=<32位md5>&from_ms=60000&to_ms=120000&after_id=0&limit=200
```

- `media_key` 必填，32 位小写 hex；`limit` 1..200（默认 200）。
- 不传 `from_ms/to_ms` 时返回整集（兼容）；`after_id>0` 时只取 `id > after_id` 并仍按 id 升序；否则按 `time_ms` 升序。
- 返回 `version` 来自 `zjia_danmaku_manifest`；`data` 一行一条：

```json
{"code":1,"msg":"","version":12,"data":[
  {"id":101,"time_ms":65000,"text":"前排","color":"#FFFFFF","user_id":123,"is_mine":true}
]}
```

- App 用 `is_mine`，并额外兼容 `user_id == 当前 mMusic 用户`。`user_id` 与 `zjia_comment_list` 一样返回；不返回 IP/其它敏感字段。
- 空列表 `data=[]`、`version=0`；`media_key` 非法 `code=0, msg="media_key 参数错误"`。

### 3.2 发送（登录）

```text
POST /mobile/api/zjia_danmaku_send
media_key=<32位md5>&time_ms=65000&text=<1..80字>
```

- 登录复用 `_zjia_comment_user()`（R-559 已部署：从 App 带来的 mMusic cookie 调 7443 `index.php/user/appinfo`）；user_id/name 只取服务端结果，**忽略客户端用户字段**。
- `text` `trim` + `strip_tags` 后 1..80 字；`time_ms` 限制到 0..86400000；同用户 5 秒 1 条（同影视）。
- 写 `zjia_danmaku` 一行，并使 `zjia_danmaku_manifest.cnt+1 / version+1`。
- 返回 `{"code":1,"msg":"发送成功"}`；未登录 `code=1003,msg="请先登录 mMusic 账号"`；参数 `code=1001`；太快 `code=1004`。

### 3.3 删除（登录，仅本人）

```text
POST /mobile/api/zjia_danmaku_delete
id=101
```

- 只允许 `status=1` 且 `user_id` == 当前 mMusic 用户；软删 `status=0`，并让 manifest `cnt-1 / version+1`。
- 重复删除幂等返回成功；未登录/非本人/不存在 `code=1003`。
- 返回 `{"code":1,"msg":"已删除"}`。

## 4. PHP 参考实现（加到已有控制器，按现有 helper 风格对照）

> 这里复用 R-559 评论已部署的 `_zjia_comment_user()` 与 `json()`/`Db::connect('web')` 写法。
> 先核对控制器里已有 `_zjia_comment_user` 和 `zjia_comment_list`（若无，请把控制器相关片段发我，再按实际改）。
> 先只粘贴，不要直接覆盖整文件。

```php
    /* ===== Z家弹幕（R-592） ===== */

    private function _zjia_danmaku_manifest($key, $delta, $now)
    {
        $db = Db::connect('web');
        $row = $db->table('zjia_danmaku_manifest')->where('media_key', $key)->find();
        if (!$row) {
            $db->table('zjia_danmaku_manifest')->insert([
                'media_key' => $key,
                'cnt' => max(0, $delta),
                'version' => 1,
                'updated_at' => $now,
            ]);
            return;
        }
        $db->table('zjia_danmaku_manifest')->where('media_key', $key)->update([
            'cnt' => max(0, (int)$row['cnt'] + $delta),
            'version' => (int)$row['version'] + 1,
            'updated_at' => $now,
        ]);
    }

    public function zjia_danmaku_list()
    {
        $key = strtolower(trim((string)($_GET['media_key'] ?? '')));
        if (!preg_match('/^[0-9a-f]{32}$/', $key)) {
            return json(['code' => 0, 'msg' => 'media_key 参数错误', 'version' => 0, 'data' => []]);
        }
        $fromMs = max(0, (int)($_GET['from_ms'] ?? 0));
        $toMs = max(0, (int)($_GET['to_ms'] ?? 0));
        $afterId = max(0, (int)($_GET['after_id'] ?? 0));
        $limit = (int)($_GET['limit'] ?? 200);
        if ($limit < 1 || $limit > 200) $limit = 200;

        $q = Db::connect('web')->table('zjia_danmaku')
            ->where('media_key', $key)->where('status', 1);
        if ($fromMs > 0) $q->where('time_ms', '>=', $fromMs);
        if ($toMs > 0) $q->where('time_ms', '<=', $toMs);
        if ($afterId > 0) $q->where('id', '>', $afterId);
        $rows = $q->field('id,time_ms,content as text,color,user_id')
            ->order($afterId > 0 ? 'id asc' : 'time_ms asc')
            ->limit($limit)->select()->toArray();
        if (!is_array($rows)) $rows = [];

        $user = $this->_zjia_comment_user(); // 匿名返回 null，不阻断读
        $myId = is_array($user) && !empty($user['user_id']) ? (int)$user['user_id'] : 0;
        foreach ($rows as &$row) {
            $row['id'] = (int)$row['id'];
            $row['time_ms'] = (int)$row['time_ms'];
            $row['user_id'] = (int)$row['user_id'];
            $row['is_mine'] = $myId > 0 && $row['user_id'] === $myId;
        }
        unset($row);

        $version = (int)Db::connect('web')->table('zjia_danmaku_manifest')
            ->where('media_key', $key)->value('version');
        return json(['code' => 1, 'msg' => '', 'version' => $version, 'data' => $rows]);
    }

    public function zjia_danmaku_send()
    {
        $user = $this->_zjia_comment_user();
        if (empty($user['user_id'])) {
            return json(['code' => 1003, 'msg' => '请先登录 mMusic 账号']);
        }
        $key = strtolower(trim((string)($_POST['media_key'] ?? '')));
        if (!preg_match('/^[0-9a-f]{32}$/', $key)) {
            return json(['code' => 1001, 'msg' => '参数错误']);
        }
        $timeMs = max(0, (int)($_POST['time_ms'] ?? 0));
        if ($timeMs > 86400000) $timeMs = 86400000;
        $text = trim(strip_tags((string)($_POST['text'] ?? '')));
        if ($text === '' || mb_strlen($text, 'UTF-8') > 80) {
            return json(['code' => 1001, 'msg' => '弹幕 1–80 字']);
        }
        $last = Db::connect('web')->table('zjia_danmaku')
            ->where('user_id', (int)$user['user_id'])->order('id', 'desc')->value('created_at');
        if ($last && time() - (int)$last < 5) {
            return json(['code' => 1004, 'msg' => '发送太快，请 5 秒后再试']);
        }
        $now = time();
        Db::connect('web')->table('zjia_danmaku')->insert([
            'media_key' => $key,
            'time_ms' => $timeMs,
            'content' => $text,
            'color' => '#FFFFFF',
            'user_id' => (int)$user['user_id'],
            'user_name' => (string)($user['user_nick_name'] ?? $user['user_name'] ?? ''),
            'status' => 1,
            'created_at' => $now,
        ]);
        $this->_zjia_danmaku_manifest($key, 1, $now);
        return json(['code' => 1, 'msg' => '发送成功']);
    }

    public function zjia_danmaku_delete()
    {
        $user = $this->_zjia_comment_user();
        if (empty($user['user_id'])) {
            return json(['code' => 1003, 'msg' => '请先登录 mMusic 账号']);
        }
        $id = (int)($_POST['id'] ?? 0);
        if ($id <= 0) return json(['code' => 1001, 'msg' => '参数错误']);
        $row = Db::connect('web')->table('zjia_danmaku')->where('id', $id)->find();
        if (!$row) return json(['code' => 1003, 'msg' => '弹幕不存在或无权删除']);
        if ((int)$row['user_id'] !== (int)$user['user_id']) {
            return json(['code' => 1003, 'msg' => '只能删除自己的弹幕']);
        }
        if ((int)$row['status'] !== 1) return json(['code' => 1, 'msg' => '已删除']);
        $now = time();
        Db::connect('web')->table('zjia_danmaku')->where('id', $id)->update(['status' => 0]);
        $this->_zjia_danmaku_manifest((string)$row['media_key'], -1, $now);
        return json(['code' => 1, 'msg' => '已删除']);
    }
```

- 若控制器有方法白名单/登录注解：把 `zjia_danmaku_list` 归公开（跟 `zjia_comment_list` 一样），`_send`/`_delete` 跟 `zjia_comment_send/delete` 一样走方法内 `_zjia_comment_user()` 校验。
- PHP 侧并发很低；如要更严格可改用 `version=version+1` 的原子 UPDATE（以现有 TP 版本能运行的写法为准）。

## 5. 你操作时的备份 / 回滚 / 影响（你本人执行）

```bash
APP=/home/user/zspcms/afile/opt/lampp/htdocs/tp
# 先确认控制器（不要猜路径）
grep -R "function zjia_comment_list" -n "$APP/app" | head
cp "$APP/app/mobile/controller/Api.php" "$APP/app/mobile/controller/Api.php.bak.$(date +%F-%H%M)"
mysqldump -u "$DB_USER" -p --single-transaction "$DB_NAME" > "$HOME/zjia_danmaku_before_$(date +%F-%H%M).sql"
# 执行 §2 SQL → 加 §4 方法 → php -l Api.php → curl 验证
```

- **回滚**：恢复 `Api.php` 备份文件；如新表没有数据可 `DROP TABLE zjia_danmaku_manifest; DROP TABLE zjia_danmaku;`；已有数据先恢复上面的 dump，不要直接删表。
- **影响**：只新增 2 张表和 3 个 `/mobile/api/zjia_danmaku_*`；现有媒体接口、`zjia_comment`、影视 `mac_danmaku`、App 其它模块不动。
- 上线后告诉我「已部署」：我再做真实接口/模拟器双侧验证并升版发布；**在你确认前不发布**。

## 6. 上线验收 curl（匿名可读、未登录写被拒）

```bash
BASE='https://mv.6deng.cn:9443/mobile/api'
KEY=$(printf '%s' 'https://mv.6deng.cn:9443/example/a.mp4' | md5)
curl -s "$BASE/zjia_danmaku_list?media_key=$KEY&from_ms=0&to_ms=60000&limit=200"
# 期望 {"code":1,"version":0,"data":[]}（或已有数据）
curl -s -X POST "$BASE/zjia_danmaku_send" -d "media_key=$KEY&time_ms=5000&text=test"
# 未登录期望 {"code":1003,...}
# 登录后的 App/带 cookie 的 curl：发送→list 里出现 is_mine=true→delete→list 空；重复 delete 仍 code=1。
```

## 7. App 侧（已实现，待服务端）

- `ZJiaDanmakuApi`（9443；`media_key=md5(directUrl)`；cookie=MaccmsCookieJar；list/send/delete）。
- `MoviePlayerScreen` 的 Z家直链模式复用影视的 `DanmakuOverlay`/弹幕面板/窗口加载/10s 增量/我的弹幕删除；不再按 `zjia` 隐藏「弹」按钮。
- 服务端未上线前 UI 加载会失败回退本地（可能为空），**不发布带此入口的 APK**。
