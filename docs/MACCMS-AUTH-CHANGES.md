# Maccms 侧改动清单（由你执行，我不动服务器）

> 目标：给 mMusic App 提供 3 个 JSON 接口 + `mac_user` 绑定字段。
> 站点：`https://mv.6deng.cn:7443`
> 文件：`/home/user/cms/maccms10/application/index/controller/User.php`
> **先备份，再改；不要整文件替换，只插入/加一行。**

---

## 0. 备份与回滚

```bash
# 1) 备份数据库表
mysqldump -h127.0.0.1 -uroot -p maccms10 mac_user > ~/mac_user_before_netease.sql

# 2) 备份控制器
cp /home/user/cms/maccms10/application/index/controller/User.php \
   /home/user/cms/maccms10/application/index/controller/User.php.bak-$(date +%Y%m%d%H%M)
```

回滚：
```sql
ALTER TABLE mac_user DROP INDEX uk_user_netease_uid;
ALTER TABLE mac_user DROP COLUMN user_netease_uid;
```
再把 `User.php` 的备份覆盖回来。

---

## 1. 数据库字段

```sql
ALTER TABLE `mac_user`
  ADD COLUMN `user_netease_uid` BIGINT UNSIGNED NULL DEFAULT NULL
    COMMENT '绑定的网易云 uid，NULL=未绑定',
  ADD UNIQUE KEY `uk_user_netease_uid` (`user_netease_uid`);
```

说明：
- 网易 uid 是 10 位（如 8544592538），必须 `BIGINT`；
- MyISAM 唯一索引允许多个 NULL；
- 不改 `user_pwd`、`session_id`。

---

## 2. `User.php` 白名单加三个 action

文件顶部 `__construct()` 里找到这一行（你的客户化版本可能略有差异，认 `in_array($ac`）：

```php
if (in_array($ac, ['login', 'logout', 'ajax_login', 'reg', 'ifregedcheck', 'ifregedcheckm', 'findpass', 'findpass_msg', 'findpass_reset', 'reg_msg', 'oauth', 'logincallback','visit'])) {
```

在 `'visit'` 后面追加：

```php
,'appinfo','bind_netease','unbind_netease','change_password'
```

改完这一行类似：

```php
if (in_array($ac, ['login', 'logout', 'ajax_login', 'reg', 'ifregedcheck', 'ifregedcheckm', 'findpass', 'findpass_msg', 'findpass_reset', 'reg_msg', 'oauth', 'logincallback','visit','appinfo','bind_netease','unbind_netease','change_password'])) {
```

> 不加这三个名字，构造函数会先 `$this->error(未登录, url('user/login'))`，App 拿到的是 HTML 跳转，不是 JSON。

---

## 3. 在 `User.php` 里插入三个方法

位置建议：`logout()` 方法之后、`logincallback()` 之前（任意类方法之间均可）。

```php
    /**
     * mMusic App：当前登录用户（白名单字段，不返回 user_pwd/session_id）
     * GET /index.php/user/appinfo
     */
    public function appinfo()
    {
        $user_id = intval($GLOBALS['user']['user_id']);
        if ($user_id < 1) {
            return json(['code' => 1001, 'msg' => '未登录']);
        }
        $row = model('User')->where('user_id', $user_id)->find();
        if (empty($row)) {
            return json(['code' => 1001, 'msg' => '未登录']);
        }
        $info = $row->toArray();
        // 默认密码已统一为 111111（6 位，满足改密最小长度）
        $group_list = model('Group')->getCache('group_list');
        $group = isset($group_list[$info['group_id']]) ? $group_list[$info['group_id']] : [];
        $phone = (string) $info['user_phone'];
        if (strlen($phone) >= 7) {
            $phone = substr($phone, 0, 3) . '****' . substr($phone, -4);
        }
        $netease_uid = null;
        if (isset($info['user_netease_uid']) && $info['user_netease_uid'] !== null && $info['user_netease_uid'] !== '') {
            $netease_uid = (string) $info['user_netease_uid'];
        }
        return json([
            'code' => 1,
            'data' => [
                'user_id'          => (int) $info['user_id'],
                'user_name'        => (string) $info['user_name'],
                'user_nick_name'   => (string) $info['user_nick_name'],
                'user_phone'       => $phone,
                'user_portrait'    => (string) mac_get_user_portrait($info['user_id']),
                'group_id'         => (int) $info['group_id'],
                'group_name'       => isset($group['group_name']) ? (string) $group['group_name'] : '',
                'user_points'      => (int) $info['user_points'],
                'user_end_time'    => (int) $info['user_end_time'],
                'user_netease_uid' => $netease_uid,
                'password_is_default' => ((string) $info['user_pwd'] === md5('111111')),
            ],
        ]);
    }

    /**
     * mMusic App：绑定当前网易云 uid
     * POST /index.php/user/bind_netease  (netease_uid)
     */
    public function bind_netease()
    {
        $user_id = intval($GLOBALS['user']['user_id']);
        if ($user_id < 1) {
            return json(['code' => 1001, 'msg' => '未登录']);
        }
        $uid = trim((string) input('post.netease_uid'));
        if (!preg_match('/^[1-9][0-9]{0,18}$/', $uid)) {
            return json(['code' => 1001, 'msg' => '网易 uid 不合法']);
        }
        $other = model('User')
            ->where('user_netease_uid', $uid)
            ->where('user_id', 'neq', $user_id)
            ->find();
        if (!empty($other)) {
            return json(['code' => 1006, 'msg' => '该网易账号已绑定其他 mMusic 账号']);
        }
        try {
            model('User')->where('user_id', $user_id)->update(['user_netease_uid' => $uid]);
        } catch (\Exception $e) {
            return json(['code' => 1006, 'msg' => '绑定失败：该网易账号可能已被占用']);
        }
        return json(['code' => 1, 'msg' => '绑定成功', 'data' => ['user_netease_uid' => $uid]]);
    }

    /**
     * mMusic App：修改密码（替代网页 user/info 的 HTML 表单）
     * POST /index.php/user/change_password
     * 参数：old_password, new_password, new_password2
     */
    public function change_password()
    {
        $user_id = intval($GLOBALS['user']['user_id']);
        if ($user_id < 1) {
            return json(['code' => 1001, 'msg' => '未登录']);
        }
        $old = trim((string) input('post.old_password'));
        $new = trim((string) input('post.new_password'));
        $new2 = trim((string) input('post.new_password2'));
        if ($old === '' || $new === '' || $new2 === '') {
            return json(['code' => 1001, 'msg' => '请填写旧密码和新密码']);
        }
        if ($new !== $new2) {
            return json(['code' => 1003, 'msg' => '两次输入的新密码不一致']);
        }
        if (strlen($new) < 6) {
            return json(['code' => 1004, 'msg' => '新密码至少 6 位']);
        }
        $row = model('User')->where('user_id', $user_id)->find();
        if (empty($row) || (string) $row['user_pwd'] !== md5($old)) {
            return json(['code' => 1002, 'msg' => '旧密码错误']);
        }
        $res = model('User')->where('user_id', $user_id)->update(['user_pwd' => md5($new)]);
        if ($res === false) {
            return json(['code' => 1005, 'msg' => '修改失败']);
        }
        return json(['code' => 1, 'msg' => '密码已修改']);
    }

    /**
     * mMusic App：解除网易云绑定
     * POST /index.php/user/unbind_netease
     */
    public function unbind_netease()
    {
        $user_id = intval($GLOBALS['user']['user_id']);
        if ($user_id < 1) {
            return json(['code' => 1001, 'msg' => '未登录']);
        }
        try {
            model('User')->where('user_id', $user_id)->update(['user_netease_uid' => null]);
        } catch (\Exception $e) {
            return json(['code' => 1002, 'msg' => '解绑失败']);
        }
        return json(['code' => 1, 'msg' => '已解除绑定']);
    }
```

---

## 4. 改完自测（用你自己的账号，避免测到别人）

### 4.1 登录拿 cookie

```bash
curl -sk -c /tmp/mac.cookies -X POST \
  "https://mv.6deng.cn:7443/index.php/user/login" \
  -H "X-Requested-With: XMLHttpRequest" \
  --data-urlencode "user_name=你的手机号" \
  --data-urlencode "user_pwd=你的密码"
```

期望：`{"code":1,"msg":"登录成功",...}`，`/tmp/mac.cookies` 里有 `PHPSESSID`、`user_id`、`user_check`。

### 4.2 当前用户

```bash
curl -sk -b /tmp/mac.cookies "https://mv.6deng.cn:7443/index.php/user/appinfo"
```

期望：`{"code":1,"data":{... "user_netease_uid":null}}`，且**没有** `user_pwd`/`session_id`。

### 4.3 绑定 / 解绑

```bash
curl -sk -b /tmp/mac.cookies -X POST \
  "https://mv.6deng.cn:7443/index.php/user/bind_netease" \
  -d "netease_uid=8544592538"

curl -sk -b /tmp/mac.cookies "https://mv.6deng.cn:7443/index.php/user/appinfo"

curl -sk -b /tmp/mac.cookies -X POST \
  "https://mv.6deng.cn:7443/index.php/user/unbind_netease"
```

### 4.4 改密码

```bash
curl -sk -b /tmp/mac.cookies -X POST \
  "https://mv.6deng.cn:7443/index.php/user/change_password" \
  --data-urlencode "old_password=1111" \
  --data-urlencode "new_password=新密码" \
  --data-urlencode "new_password2=新密码"
```

成功后重新登录验证；`appinfo` 的 `password_is_default` 应变为 `false`。

### 4.5 单会话

同一账号在网页重新登录后，再调 `appinfo`，期望 `code=1001/1003`（旧 App 会话失效）。

---

## 5. 注意

- 我**没有**改你服务器上的任何文件；以上全部由你执行。
- 如果 `model('User')->update(['user_netease_uid' => null])` 在你这版 ThinkPHP 不写 NULL，改成：
  ```php
  \think\Db::name('user')->where('user_id', $user_id)->update(['user_netease_uid' => null]);
  ```
- 如果 `appinfo` 里 `mac_get_user_portrait()` 报未定义，退回用 `(string)$info['user_portrait']`。
- 你的 `User.php` 是客户化版本，插入前先确认这三段没有同名方法；有同名就合并，不要重复定义。

## P3⑤（0.9.388）网页制作器独立网页令牌

- 不改 Maccms `User.php` 的登录逻辑；继续保留单会话。
- 新增 `application/index/controller/Skin.php` 的 `web_auth`：校验 `mac_user.user_name/user_pwd`（md5）但不调用 `User->login`，返回 30 分钟网页令牌。
- 新表 `mac_skin_web_token`（`003_skin_web_token.sql`）。
- 目的：网页制作器登录不踢手机 App；App 取件仍用 Maccms 会话。安装/接口见 `docs/DESIGN-SKIN-WEB-DELIVERY.md`、`docs/maccms-skin-community/README.md`。
