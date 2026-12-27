<?php
namespace app\index\controller;

use think\Db;
use app\common\util\SkinCommunity;

/**
 * P3④ v1：社区皮肤公开接口。
 * 上传必须登录 Maccms 用户；审核在 Maccms 后台（admin）完成。
 * 付费只预留字段与能力位，v1 不提供购买/订单。
 */
class Skin extends Base
{
    public function version()
    {
        return json(array(
            'code' => 1,
            'data' => array(
                'api' => 1,
                'payments' => false,
                'review_required' => true,
                'max_upload_bytes' => SkinCommunity::MAX_ZIP_BYTES,
                'license_version' => SkinCommunity::LICENSE_VERSION,
            ),
        ));
    }

    public function index()
    {
        $page = max(1, intval(input('page', 1)));
        $limit = min(50, max(1, intval(input('limit', 20))));
        $q = trim((string)input('q', ''));
        $query = Db::name('skin')->alias('s')
            ->join('mac_skin_version v', 'v.version_id = s.current_version_id', 'INNER')
            ->join('mac_user u', 'u.user_id = s.user_id', 'LEFT')
            ->where('s.status', 0)
            ->where('s.current_version_id', '>', 0)
            ->where('v.status', 1);
        if ($q !== '') {
            $like = '%' . str_replace(array('%', '_'), array('\\%', '\\_'), $q) . '%';
            $query->where('s.skin_name', 'like', $like);
        }
        $total = (clone $query)->count();
        $rows = $query->field('s.skin_id,s.manifest_id,s.skin_name,s.skin_author,s.skin_desc,s.cover_path,s.download_count,s.current_version_id,s.updated_at,s.status,s.is_paid,s.price_points,s.price_amount,s.currency,u.user_name,u.user_nick_name,v.version_no,v.file_size,v.file_sha256,v.created_at as version_created_at')
            ->order('s.updated_at desc,s.skin_id desc')
            ->page($page, $limit)
            ->select();
        $items = array();
        foreach ($rows as $row) {
            $items[] = $this->publicPack($row, true);
        }
        return json(array('code' => 1, 'data' => array('page' => $page, 'limit' => $limit, 'total' => intval($total), 'items' => $items)));
    }

    public function detail()
    {
        $id = intval(input('id', 0));
        $row = $this->findPublic($id);
        if (!$row) return json(array('code' => 1004, 'msg' => '皮肤不存在或未通过审核'));
        return json(array('code' => 1, 'data' => $this->publicPack($row, true)));
    }

    public function cover()
    {
        $id = intval(input('id', 0));
        $row = $this->findPublic($id);
        if (!$row || empty($row['cover_path'])) return $this->notFoundImage();
        $file = $this->safeFile($row['cover_path']);
        if (!$file) return $this->notFoundImage();
        $info = @getimagesize($file);
        $type = $info && isset($info['mime']) ? $info['mime'] : 'image/png';
        header('Content-Type: ' . $type);
        header('Cache-Control: public, max-age=86400');
        readfile($file);
        exit;
    }

    public function download()
    {
        $id = intval(input('id', 0));
        $row = $this->findPublic($id);
        if (!$row) return $this->notFoundText('皮肤不存在或未通过审核');
        $version = Db::name('skin_version')->where('version_id', intval($row['current_version_id']))->where('status', 1)->find();
        if (!$version) return $this->notFoundText('当前版本不可下载');
        $file = $this->safeFile($version['file_path']);
        if (!$file) return $this->notFoundText('文件不存在');
        Db::execute('UPDATE `mac_skin` SET `download_count` = `download_count` + 1 WHERE `skin_id` = ?', array($id));
        $name = preg_replace('/[^a-z0-9._-]+/i', '_', (string)$row['manifest_id']) . '.mmskin';
        header('Content-Type: application/octet-stream');
        header('Content-Length: ' . filesize($file));
        header('Content-Disposition: attachment; filename="' . $name . '"');
        readfile($file);
        exit;
    }

    public function upload()
    {
        if (!$this->writeGuard()) return json(array('code' => 1007, 'msg' => '请求来源校验失败'));
        $userId = $this->userId();
        if ($userId < 1) $userId = $this->webUserId();
        if ($userId < 1) return json(array('code' => 1001, 'msg' => '请先登录 mMusic 账号'));
        if (intval(input('post.license_declared', 0)) !== 1) return json(array('code' => 1002, 'msg' => '请确认拥有包内素材的授权或合法来源'));
        $licenseNote = trim((string)input('post.license_note', ''));
        $noteLen = function_exists('mb_strlen') ? mb_strlen($licenseNote, 'UTF-8') : strlen($licenseNote);
        if ($noteLen > 255) {
            return json(array('code' => 1002, 'msg' => '授权说明不超过 255 字'));
        }
        $file = request()->file('file');
        if (!$file) return json(array('code' => 1002, 'msg' => '请选择 .mmskin 文件'));
        $tmp = $file->getPathname();
        if (!is_file($tmp)) return json(array('code' => 1002, 'msg' => '上传临时文件不存在'));
        $checked = SkinCommunity::validatePackage($tmp);
        if (empty($checked['ok'])) return json(array('code' => 1002, 'msg' => $checked['msg']));
        $manifest = $checked['data']['manifest'];
        $manifestId = $manifest['id'];
        $pending = Db::name('skin_version')->alias('v')
            ->join('mac_skin s', 's.skin_id = v.skin_id')
            ->where('s.user_id', $userId)->where('v.status', 0)->count();
        if (intval($pending) >= 3) return json(array('code' => 1003, 'msg' => '待审核版本已达上限（3 个）'));

        $existing = Db::name('skin')->where('manifest_id', $manifestId)->find();
        if ($existing && intval($existing['user_id']) !== $userId) return json(array('code' => 1009, 'msg' => '该皮肤 id 已被其他上传者使用'));
        if ($existing && intval($existing['status']) === 1) return json(array('code' => 1010, 'msg' => '该皮肤已被下架，请联系管理员'));

        $now = time();
        // R-602：防滥用——每用户已上架（可列出=status 0 且 current_version 指向 approved）皮肤 ≤20；
        // 每用户每小时最多上传 5 个版本（含新包与新版本）。
        if (!$existing) {
            $active = Db::name('skin')->alias('s')
                ->join('mac_skin_version v', 'v.version_id = s.current_version_id', 'INNER')
                ->where('s.user_id', $userId)->where('s.status', 0)->where('v.status', 1)->count();
            if (intval($active) >= 20) return json(array('code' => 1012, 'msg' => '已上架皮肤已达上限（20 个）'));
        }
        $hourly = Db::name('skin_version')->alias('v')
            ->join('mac_skin s', 's.skin_id = v.skin_id')
            ->where('s.user_id', $userId)->where('v.created_at', '>=', $now - 3600)->count();
        if (intval($hourly) >= 5) return json(array('code' => 1013, 'msg' => '上传过于频繁，每小时最多 5 个版本'));

        $sha = hash_file('sha256', $tmp);
        $size = intval(filesize($tmp));
        $root = SkinCommunity::root();
        $skinId = $existing ? intval($existing['skin_id']) : 0;
        $versionNo = 0;
        $moved = '';
        $coverRel = '';
        Db::startTrans();
        try {
            if ($skinId < 1) {
                $skinId = Db::name('skin')->insertGetId(array(
                    'user_id' => $userId,
                    'manifest_id' => $manifestId,
                    'skin_name' => $manifest['name'],
                    'skin_author' => $manifest['author'],
                    'skin_desc' => $manifest['description'],
                    'cover_path' => '',
                    'current_version_id' => null,
                    'status' => 0,
                    'download_count' => 0,
                    'price_points' => 0,
                    'price_amount' => 0,
                    'currency' => 'CNY',
                    'is_paid' => 0,
                    'created_at' => $now,
                    'updated_at' => $now,
                ));
            }
            $max = Db::name('skin_version')->where('skin_id', $skinId)->max('version_no');
            $versionNo = intval($max) + 1;
            SkinCommunity::ensureSkinDirs($skinId);
            $rel = 'files/' . $skinId . '/' . bin2hex(random_bytes(16)) . '.mmskin';
            $dest = $root . '/' . $rel;
            if (!@move_uploaded_file($tmp, $dest)) throw new \Exception('保存上传文件失败');
            $moved = $dest;
            $coverRel = SkinCommunity::extractCover($dest, $skinId, $versionNo);
            Db::name('skin_version')->insert(array(
                'skin_id' => $skinId,
                'version_no' => $versionNo,
                'file_path' => $rel,
                'cover_path' => $coverRel,
                'file_sha256' => $sha,
                'file_size' => $size,
                'manifest_json' => json_encode($manifest, JSON_UNESCAPED_UNICODE),
                'license_declared' => 1,
                'license_note' => $licenseNote,
                'license_version' => SkinCommunity::LICENSE_VERSION,
                'status' => 0,
                'reviewed_by' => null,
                'reviewed_at' => null,
                'review_note' => '',
                'created_at' => $now,
            ));
            Db::commit();
        } catch (\Exception $e) {
            Db::rollback();
            if ($moved !== '' && is_file($moved)) @unlink($moved);
            return json(array('code' => 1005, 'msg' => '上传失败：' . $e->getMessage()));
        }
        return json(array('code' => 1, 'msg' => '已上传，等待管理员审核', 'data' => array('skin_id' => $skinId, 'version_id' => Db::name('skin_version')->where('skin_id', $skinId)->where('version_no', $versionNo)->value('version_id'), 'version_no' => $versionNo, 'status' => 0)));
    }

    public function my()
    {
        $userId = $this->userId();
        if ($userId < 1) return json(array('code' => 1001, 'msg' => '请先登录 mMusic 账号'));
        $rows = Db::name('skin_version')->alias('v')
            ->join('mac_skin s', 's.skin_id = v.skin_id')
            ->where('s.user_id', $userId)
            ->field('v.version_id,v.skin_id,v.version_no,v.status,v.review_note,v.reviewed_at,v.created_at,v.file_size,s.manifest_id,s.skin_name,s.skin_author,s.skin_desc,s.status as skin_status,s.current_version_id')
            ->order('v.version_id desc')->limit(200)->select();
        $items = array();
        foreach ($rows as $row) {
            $items[] = array(
                'version_id' => intval($row['version_id']),
                'skin_id' => intval($row['skin_id']),
                'manifest_id' => $row['manifest_id'],
                'name' => $row['skin_name'],
                'author' => $row['skin_author'],
                'description' => $row['skin_desc'],
                'version_no' => intval($row['version_no']),
                'status' => intval($row['status']),
                'review_note' => $row['review_note'],
                'reviewed_at' => intval($row['reviewed_at']),
                'created_at' => intval($row['created_at']),
                'file_size' => intval($row['file_size']),
                'skin_status' => intval($row['skin_status']),
                'is_current' => intval($row['current_version_id']) === intval($row['version_id']),
            );
        }
        return json(array('code' => 1, 'data' => array('items' => $items)));
    }

    public function withdraw()
    {
        if (!$this->writeGuard()) return json(array('code' => 1007, 'msg' => '请求来源校验失败'));
        $userId = $this->userId();
        if ($userId < 1) return json(array('code' => 1001, 'msg' => '请先登录 mMusic 账号'));
        $versionId = intval(input('post.version_id', 0));
        $row = Db::name('skin_version')->alias('v')->join('mac_skin s', 's.skin_id = v.skin_id')
            ->where('v.version_id', $versionId)->where('s.user_id', $userId)
            ->field('v.version_id,v.status')->find();
        if (!$row) return json(array('code' => 1004, 'msg' => '版本不存在'));
        if (intval($row['status']) !== 0) return json(array('code' => 1006, 'msg' => '只有待审核版本可以撤回'));
        Db::name('skin_version')->where('version_id', $versionId)->update(array('status' => 4, 'review_note' => '上传者撤回'));
        return json(array('code' => 1, 'msg' => '已撤回'));
    }

    public function report()
    {
        if (!$this->writeGuard()) return json(array('code' => 1007, 'msg' => '请求来源校验失败'));
        $userId = $this->userId();
        if ($userId < 1) return json(array('code' => 1001, 'msg' => '请先登录 mMusic 账号'));
        $skinId = intval(input('post.skin_id', 0));
        $reason = trim((string)input('post.reason', ''));
        if ($skinId < 1 || $reason === '') return json(array('code' => 1002, 'msg' => '请填写举报原因'));
        if ((function_exists('mb_strlen') ? mb_strlen($reason, 'UTF-8') : strlen($reason)) > 255) return json(array('code' => 1002, 'msg' => '举报原因不超过 255 字'));
        $skin = Db::name('skin')->where('skin_id', $skinId)->find();
        if (!$skin) return json(array('code' => 1004, 'msg' => '皮肤不存在'));
        Db::name('skin_report')->insert(array(
            'skin_id' => $skinId,
            'user_id' => $userId,
            'reason' => $reason,
            'status' => 0,
            'handled_by' => null,
            'handled_at' => null,
            'created_at' => time(),
        ));
        return json(array('code' => 1, 'msg' => '已提交举报'));
    }

    /**
     * 网页制作器独立登录：校验 Maccms 用户名/密码，但不创建 Maccms 会话。
     * 返回 64 位一次性网页令牌，避免 Maccms 单会话把手机 App 踢下线。
     */
    public function web_auth()
    {
        if (!$this->writeGuard()) return json(array('code' => 1007, 'msg' => '请求来源校验失败'));
        $userName = trim((string)input('post.user_name', ''));
        $password = trim((string)input('post.user_pwd', ''));
        if ($userName === '' || $password === '') return json(array('code' => 1002, 'msg' => '请输入账号和密码'));
        $user = Db::name('user')->where('user_name', $userName)->find();
        if (!$user || (string)$user['user_pwd'] !== md5($password)) {
            return json(array('code' => 1001, 'msg' => '账号或密码错误'));
        }
        if (intval($user['user_status']) !== 1) return json(array('code' => 1001, 'msg' => '账号已停用'));
        $now = time();
        Db::name('skin_web_token')->where('expires_at', '<', $now)->delete();
        $token = bin2hex(random_bytes(32));
        Db::name('skin_web_token')->insert(array(
            'token' => $token,
            'user_id' => intval($user['user_id']),
            'expires_at' => $now + 1800,
            'created_at' => $now,
        ));
        return json(array('code' => 1, 'msg' => '网页已登录（不会影响手机 App）', 'data' => array(
            'token' => $token,
            'expires_at' => $now + 1800,
            'user_name' => (string)$user['user_name'],
            'user_nick_name' => (string)$user['user_nick_name'],
        )));
    }

    /**
     * 网页制作器“发送到手机”：生成私有临时包 + 8 位一次性取件码（同一 Maccms 用户）。
     * 不进入社区、不审核、不公开；30 分钟有效。
     */
    public function device_create()
    {
        if (!$this->writeGuard()) return json(array('code' => 1007, 'msg' => '请求来源校验失败'));
        $userId = $this->userId();
        if ($userId < 1) $userId = $this->webUserId();
        if ($userId < 1) return json(array('code' => 1001, 'msg' => '请先登录 mMusic 账号'));
        $file = request()->file('file');
        if (!$file) return json(array('code' => 1002, 'msg' => '请选择 .mmskin 文件'));
        $tmp = $file->getPathname();
        if (!is_file($tmp)) return json(array('code' => 1002, 'msg' => '上传临时文件不存在'));
        $checked = SkinCommunity::validatePackage($tmp);
        if (empty($checked['ok'])) return json(array('code' => 1002, 'msg' => $checked['msg']));
        $manifest = $checked['data']['manifest'];
        $root = SkinCommunity::root();
        $dir = $root . '/tmp/' . $userId;
        if (!is_dir($dir) && !@mkdir($dir, 0777, true) && !is_dir($dir)) {
            return json(array('code' => 1005, 'msg' => '临时目录创建失败'));
        }
        $now = time();
        $old = Db::name('skin_device')->where('user_id', $userId)->where('expires_at', '<', $now)->select();
        foreach ($old as $row) {
            $oldFile = $root . '/' . str_replace('\\', '/', (string)$row['file_path']);
            if (strpos($oldFile, $root . '/tmp/') === 0 && is_file($oldFile)) @unlink($oldFile);
            Db::name('skin_device')->where('device_id', intval($row['device_id']))->delete();
        }
        $active = Db::name('skin_device')->where('user_id', $userId)->where('used_at', 0)->where('expires_at', '>=', $now)->count();
        if (intval($active) >= 5) return json(array('code' => 1011, 'msg' => '待取件的临时包已达上限（5 个）'));
        do {
            $code = strtoupper(bin2hex(random_bytes(4)));
            $exists = Db::name('skin_device')->where('code', $code)->find();
        } while ($exists);
        $rel = 'tmp/' . $userId . '/' . bin2hex(random_bytes(16)) . '.mmskin';
        $dest = $root . '/' . $rel;
        if (!@move_uploaded_file($tmp, $dest)) return json(array('code' => 1005, 'msg' => '保存临时文件失败'));
        try {
            Db::name('skin_device')->insert(array(
                'user_id' => $userId,
                'code' => $code,
                'manifest_id' => $manifest['id'],
                'skin_name' => $manifest['name'],
                'file_path' => $rel,
                'file_sha256' => $checked['data']['sha256'],
                'file_size' => intval($checked['data']['size']),
                'expires_at' => $now + 1800,
                'used_at' => 0,
                'created_at' => $now,
            ));
        } catch (\Exception $e) {
            if (is_file($dest)) @unlink($dest);
            return json(array('code' => 1005, 'msg' => '保存取件记录失败：' . $e->getMessage()));
        }
        return json(array('code' => 1, 'msg' => '已生成取件码（30 分钟内有效）', 'data' => array(
            'code' => $code,
            'expires_at' => $now + 1800,
            'name' => $manifest['name'],
            'manifest_id' => $manifest['id'],
            'file_size' => intval($checked['data']['size']),
        )));
    }

    /** 手机 App 取件：必须登录同一 Maccms 用户；一次性、过期作废；返回 .mmskin 二进制。 */
    public function device_claim()
    {
        if (!$this->writeGuard()) return json(array('code' => 1007, 'msg' => '请求来源校验失败'));
        $userId = $this->userId();
        if ($userId < 1) return json(array('code' => 1001, 'msg' => '请先登录 mMusic 账号'));
        $code = strtoupper(preg_replace('/[^A-Za-z0-9]/', '', (string)input('post.code', '')));
        if (strlen($code) !== 8) return json(array('code' => 1002, 'msg' => '取件码应为 8 位'));
        $row = Db::name('skin_device')->where('code', $code)->where('user_id', $userId)->find();
        if (!$row) return json(array('code' => 1004, 'msg' => '取件码不存在或不属于当前账号'));
        if (intval($row['used_at']) > 0) return json(array('code' => 1004, 'msg' => '取件码已使用'));
        if (intval($row['expires_at']) < time()) return json(array('code' => 1004, 'msg' => '取件码已过期，请在电脑重新发送'));
        $file = $this->safeFile($row['file_path']);
        if (!$file) return json(array('code' => 1004, 'msg' => '临时文件不存在'));
        Db::name('skin_device')->where('device_id', intval($row['device_id']))->update(array('used_at' => time()));
        $name = preg_replace('/[^a-z0-9._-]+/i', '_', (string)$row['manifest_id']) . '.mmskin';
        header('Content-Type: application/octet-stream');
        header('Content-Length: ' . filesize($file));
        header('Content-Disposition: attachment; filename="' . $name . '"');
        readfile($file);
        exit;
    }

    private function webUserId()
    {
        $token = isset($_SERVER['HTTP_X_SKIN_WEB_TOKEN']) ? trim((string)$_SERVER['HTTP_X_SKIN_WEB_TOKEN']) : '';
        if ($token === '' || !preg_match('/^[a-f0-9]{64}$/', $token)) return 0;
        $row = Db::name('skin_web_token')->where('token', $token)->find();
        if (!$row || intval($row['expires_at']) < time()) return 0;
        return intval($row['user_id']);
    }

    private function writeGuard()
    {
        if (!request()->isPost()) return false;
        $h = isset($_SERVER['HTTP_X_REQUESTED_WITH']) ? strtolower((string)$_SERVER['HTTP_X_REQUESTED_WITH']) : '';
        return $h === 'xmlhttprequest';
    }

    private function userId()
    {
        $id = intval(isset($GLOBALS['user']['user_id']) ? $GLOBALS['user']['user_id'] : 0);
        if ($id > 0) return $id;
        try {
            $res = model('User')->checkLogin();
            if (isset($res['code']) && intval($res['code']) === 1 && !empty($res['info']['user_id'])) {
                return intval($res['info']['user_id']);
            }
        } catch (\Exception $e) {
        }
        return 0;
    }

    private function findPublic($id)
    {
        if ($id < 1) return null;
        return Db::name('skin')->alias('s')
            ->join('mac_skin_version v', 'v.version_id = s.current_version_id', 'INNER')
            ->join('mac_user u', 'u.user_id = s.user_id', 'LEFT')
            ->where('s.skin_id', $id)->where('s.status', 0)->where('s.current_version_id', '>', 0)->where('v.status', 1)
            ->field('s.skin_id,s.manifest_id,s.skin_name,s.skin_author,s.skin_desc,s.cover_path,s.download_count,s.current_version_id,s.updated_at,s.status,s.is_paid,s.price_points,s.price_amount,s.currency,u.user_name,u.user_nick_name,v.version_no,v.file_size,v.file_sha256,v.created_at as version_created_at')
            ->find();
    }

    private function publicPack($row, $withUrls = true)
    {
        $uploader = trim((string)($row['user_nick_name'] ?? ''));
        if ($uploader === '') $uploader = trim((string)($row['user_name'] ?? ''));
        if (preg_match('/^1\d{10}$/', $uploader)) $uploader = substr($uploader, 0, 3) . '****' . substr($uploader, -4);
        $cover = '';
        if (!empty($row['cover_path'])) $cover = '/index.php/skin/cover?id=' . intval($row['skin_id']) . '&v=' . intval($row['current_version_id']);
        $data = array(
            'skin_id' => intval($row['skin_id']),
            'manifest_id' => $row['manifest_id'],
            'name' => $row['skin_name'],
            'author' => $row['skin_author'],
            'description' => $row['skin_desc'],
            'uploader' => $uploader,
            'version' => intval($row['version_no']),
            'version_no' => intval($row['version_no']),
            'file_size' => intval($row['file_size']),
            'sha256' => (string)$row['file_sha256'],
            'download_count' => intval($row['download_count']),
            'updated_at' => intval($row['updated_at']),
            'created_at' => intval($row['version_created_at']),
            'cover_url' => $cover,
            'download_url' => $withUrls ? ('/index.php/skin/download?id=' . intval($row['skin_id'])) : '',
            'is_paid' => intval($row['is_paid']),
            'price_points' => intval($row['price_points']),
            'price_amount' => intval($row['price_amount']),
            'currency' => $row['currency'],
        );
        return $data;
    }

    private function safeFile($rel)
    {
        $rel = str_replace('\\', '/', (string)$rel);
        if ($rel === '' || strpos($rel, '..') !== false || $rel[0] === '/') return '';
        $root = realpath(SkinCommunity::root());
        if (!$root) return '';
        $file = realpath($root . '/' . $rel);
        if (!$file || strpos($file, $root . DIRECTORY_SEPARATOR) !== 0) return '';
        if (!is_file($file)) return '';
        return $file;
    }

    private function notFoundText($msg)
    {
        http_response_code(404);
        header('Content-Type: application/json; charset=utf-8');
        echo json_encode(array('code' => 1004, 'msg' => $msg), JSON_UNESCAPED_UNICODE);
        exit;
    }

    private function notFoundImage()
    {
        http_response_code(404);
        header('Content-Type: image/png');
        exit;
    }
}
