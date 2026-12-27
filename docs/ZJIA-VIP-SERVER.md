# Z家 VIP 服务端门禁（R-570，2026-12-22）

> 用户选择：Z家 VIP 门禁 **9443 服务端也强制**。App 侧门禁 R-564 已有；本文件给 9443 补丁与上线顺序。
> 状态：**用户已于 2026-12-22 上线 9443 guard；无 cookie/组2 被拒，1.00.000 RC2 VIP 加载成功。0.10.011 媒体无 cookie 已不兼容，需尽快发 1.00.000。**
> 约束：服务器改动由用户本人执行（C-209）。AI 不登录服务器、不改文件/SQL。

## 1. 现状与关键前提

- App 端：1.00.000 源码已让 `ZJiaApi` 媒体请求复用 `MaccmsCookieJar`；0.10.011 **没有**带 cookie。
- 服务端：9443 四个媒体接口和三个评论接口目前没有 VIP 组校验。
- **上线顺序**：先构建/验证带 cookie 的 1.00.000，再部署本门禁；否则 0.10.011 的 VIP 用户会被拒。
- 本门禁只保护 7 个 JSON API；**9443 静态媒体文件直链、9443 HTML 页面仍公开**。若也要求禁止直链/网页访问，需要另做 Nginx/网页鉴权，不能声称本补丁已保护。

## 2. 9443 补丁（加在 `getLoaclitem` 所在控制器）

先定位：

```sh
grep -R "function getLoaclitem" -n "$APP/app" | head
```

文件通常为 `app/mobile/controller/Api.php`；以实际结果为准。

### 2.1 增加 helper（放在既有 `_zjia_comment_user()` 之后）

```php
    /** R-570：Z家 VIP 门禁。成功返回 null；失败返回状态/代码响应。 */
    private function _zjia_vip_deny($style = 'status')
    {
        $u = $this->_zjia_comment_user();
        if ($u && (int)($u['group_id'] ?? 0) > 2) return null;
        return $style === 'code'
            ? json(['code' => 1003, 'msg' => '只有VIP用户才能浏览'])
            : json(['status' => 0, 'msg' => '只有VIP用户才能浏览']);
    }
```

### 2.2 四个媒体接口顶部各加一行

```php
        if ($resp = $this->_zjia_vip_deny()) return $resp;
```

适用：`getAllLoaclitem`、`getLoaclitem`、`searchalbum`、`getalbumlist`。

### 2.3 三个评论接口顶部各加一行

```php
        if ($resp = $this->_zjia_vip_deny('code')) return $resp;
```

适用：`zjia_comment_list`、`zjia_comment_send`、`zjia_comment_delete`。

> 说明：媒体接口沿用现有 `status` 字段；评论接口沿用 `code` 字段。若你的 `json()` 不是 return Response 而是直接发送，请按原控制器风格改成 `return json(...)` 等；以 `Api.php` 实测为准。不要把 `_zjia_vip_deny` 加到该控制器的其他模块方法。

## 3. 备份、执行与回滚（用户执行）

```sh
# 1) 备份（路径按实际改）
cp app/mobile/controller/Api.php app/mobile/controller/Api.php.bak.20261222-vip
php -l app/mobile/controller/Api.php
# 2) 重启/清缓存按 9443 现网方式执行
# 3) 回滚
cp app/mobile/controller/Api.php.bak.20261222-vip app/mobile/controller/Api.php
php -l app/mobile/controller/Api.php
```

## 4. 验收

### 4.1 无 cookie（应拒绝）

```sh
curl -s 'https://mv.6deng.cn:9443/mobile/api/getLoaclitem?p=0' | head -c 300
# 期望 status=0, msg=只有VIP用户才能浏览
```

### 4.2 组 2 账号（应拒绝）

```sh
curl -sk -c /tmp/zjia-low.cookie -X POST 'https://mv.6deng.cn:7443/index.php/user/login' \
  -H 'X-Requested-With: XMLHttpRequest' --data 'user_name=138****0000&user_pwd=111111' >/dev/null
curl -sk -b /tmp/zjia-low.cookie 'https://mv.6deng.cn:9443/mobile/api/getLoaclitem?p=0' | head -c 300
# 期望 status=0, msg=只有VIP用户才能浏览
```

### 4.3 VIP App

1. 安装 1.00.000 RC/CI 包（带 cookie）；
2. 登录 VIP 账号；
3. 打开 Z家首页/目录/搜索/评论，均应正常；
4. 用无 cookie curl 与组 2 curl 再确认均被拒。

## 5. 与发布的关系

- 1.00.000 发布说明必须写明：Z家媒体请求已带 mMusic cookie；旧版 0.10.011 不带，服务端门禁上线后旧版需升级。
- 服务端门禁与 1.00.000 同一窗口上线；不能先上线门禁再发 App。
- 门禁不是“静态媒体防盗链”；如要求防直链，另立需求做 Nginx 鉴权/签名 URL。
