<?php
namespace app\admin\controller;

use think\Db;
use app\common\util\SkinCommunity;

/**
 * P3④ v1 社区皮肤审核（Maccms 后台管理员）。
 * 入口示例：/admin123.php/skin/index
 */
class Skin extends Base
{
    public function index()
    {
        $status = input('status', '');
        $query = Db::name('skin_version')->alias('v')
            ->join('mac_skin s', 's.skin_id = v.skin_id', 'INNER')
            ->join('mac_user u', 'u.user_id = s.user_id', 'LEFT');
        if ($status !== '' && in_array(intval($status), array(0, 1, 2, 3, 4), true)) {
            $query->where('v.status', intval($status));
        }
        $list = $query->field('v.version_id,v.skin_id,v.version_no,v.status,v.file_size,v.file_sha256,v.license_declared,v.license_version,v.review_note,v.created_at,v.reviewed_at,s.manifest_id,s.skin_name,s.skin_author,s.skin_desc,s.status as skin_status,s.current_version_id,u.user_name,u.user_nick_name')
            ->order('v.status asc,v.version_id desc')->limit(300)->select();
        $this->assign('list', $list);
        $this->assign('status', $status);
        $this->assign('title', '社区皮肤审核');
        return $this->fetch('admin@skin/index');
    }

    public function reports()
    {
        $list = Db::name('skin_report')->alias('r')
            ->join('mac_skin s', 's.skin_id = r.skin_id', 'LEFT')
            ->join('mac_user u', 'u.user_id = r.user_id', 'LEFT')
            ->field('r.report_id,r.skin_id,r.reason,r.status,r.created_at,r.handled_at,s.manifest_id,s.skin_name,u.user_name,u.user_nick_name')
            ->order('r.status asc,r.report_id desc')->limit(300)->select();
        $this->assign('list', $list);
        $this->assign('title', '社区皮肤举报');
        return $this->fetch('admin@skin/reports');
    }

    public function download()
    {
        $id = intval(input('id', 0));
        $version = Db::name('skin_version')->where('version_id', $id)->find();
        if (!$version) return $this->error('版本不存在');
        $rel = str_replace('\\', '/', (string)$version['file_path']);
        if ($rel === '' || strpos($rel, '..') !== false || $rel[0] === '/') return $this->error('文件路径非法');
        $root = realpath(SkinCommunity::root());
        if (!$root) return $this->error('上传目录不存在');
        $file = realpath($root . '/' . $rel);
        if (!$file || strpos($file, $root . DIRECTORY_SEPARATOR) !== 0 || !is_file($file)) return $this->error('文件不存在');
        header('Content-Type: application/octet-stream');
        header('Content-Length: ' . filesize($file));
        header('Content-Disposition: attachment; filename="version-' . $id . '.mmskin"');
        readfile($file);
        exit;
    }

    public function approve()
    {
        $this->checkPostToken();
        $id = intval(input('post.version_id', 0));
        $note = trim((string)input('post.review_note', ''));
        $version = Db::name('skin_version')->where('version_id', $id)->find();
        if (!$version) return $this->error('版本不存在');
        if (intval($version['status']) !== 0) return $this->error('只有待审核版本可以通过');
        $skin = Db::name('skin')->where('skin_id', intval($version['skin_id']))->find();
        if (!$skin) return $this->error('皮肤记录不存在');
        $manifest = json_decode((string)$version['manifest_json'], true);
        if (!is_array($manifest)) $manifest = array('name' => $skin['skin_name'], 'author' => $skin['skin_author'], 'description' => $skin['skin_desc']);
        $adminId = intval($this->_admin['admin_id']);
        Db::startTrans();
        try {
            Db::name('skin_version')->where('skin_id', intval($version['skin_id']))->where('status', 1)->update(array('status' => 3));
            Db::name('skin_version')->where('version_id', $id)->update(array(
                'status' => 1,
                'reviewed_by' => $adminId,
                'reviewed_at' => time(),
                'review_note' => $note,
            ));
            Db::name('skin')->where('skin_id', intval($version['skin_id']))->update(array(
                'skin_name' => isset($manifest['name']) ? (string)$manifest['name'] : $skin['skin_name'],
                'skin_author' => isset($manifest['author']) ? (string)$manifest['author'] : $skin['skin_author'],
                'skin_desc' => isset($manifest['description']) ? (string)$manifest['description'] : $skin['skin_desc'],
                'cover_path' => (string)$version['cover_path'],
                'current_version_id' => $id,
                'status' => 0,
                'updated_at' => time(),
            ));
            Db::commit();
        } catch (\Exception $e) {
            Db::rollback();
            return $this->error('审核失败：' . $e->getMessage());
        }
        return $this->success('已通过并上线', 'skin/index');
    }

    public function reject()
    {
        $this->checkPostToken();
        $id = intval(input('post.version_id', 0));
        $note = trim((string)input('post.review_note', ''));
        $version = Db::name('skin_version')->where('version_id', $id)->find();
        if (!$version) return $this->error('版本不存在');
        if (intval($version['status']) !== 0) return $this->error('只有待审核版本可以拒绝');
        Db::name('skin_version')->where('version_id', $id)->update(array(
            'status' => 2,
            'reviewed_by' => intval($this->_admin['admin_id']),
            'reviewed_at' => time(),
            'review_note' => $note,
        ));
        return $this->success('已拒绝', 'skin/index');
    }

    public function remove()
    {
        $this->checkPostToken();
        $skinId = intval(input('post.skin_id', 0));
        $skin = Db::name('skin')->where('skin_id', $skinId)->find();
        if (!$skin) return $this->error('皮肤不存在');
        Db::name('skin')->where('skin_id', $skinId)->update(array('status' => 1, 'updated_at' => time()));
        return $this->success('已下架', 'skin/index');
    }

    public function reportHandle()
    {
        $this->checkPostToken();
        $reportId = intval(input('post.report_id', 0));
        $action = trim((string)input('post.action', ''));
        $row = Db::name('skin_report')->where('report_id', $reportId)->find();
        if (!$row) return $this->error('举报不存在');
        if (!in_array($action, array('resolve', 'ignore'), true)) return $this->error('无效操作');
        Db::name('skin_report')->where('report_id', $reportId)->update(array(
            'status' => $action === 'resolve' ? 1 : 2,
            'handled_by' => intval($this->_admin['admin_id']),
            'handled_at' => time(),
        ));
        return $this->success('已处理', 'skin/reports');
    }

    private function checkPostToken()
    {
        if (!request()->isPost()) {
            $this->error('非法请求');
            exit;
        }
        $param = input();
        $validate = \think\Loader::validate('Token');
        if (!$validate->check($param)) {
            $this->error($validate->getError());
            exit;
        }
    }
}
