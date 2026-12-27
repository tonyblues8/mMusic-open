<?php
namespace app\common\util;

/**
 * P3④ v1：社区皮肤包服务端校验/封面提取。
 * 只接受 .mmskin；格式与 App SkinPackArchive 对齐（0.9.386）。
 * 目录：/data/upload/mMusic_plugs（容器内；必须禁止直接 HTTP 访问）。
 */
class SkinCommunity
{
    const UPLOAD_ROOT = '/data/upload/mMusic_plugs';
    const MAX_ZIP_BYTES = 41943040;
    const MAX_UNCOMPRESSED = 104857600;
    const MAX_FILES = 80;
    const MAX_MANIFEST_BYTES = 65536;
    const MAX_SKIN_BYTES = 131072;
    const MAX_BG_BYTES = 16777216;
    const MAX_FONT_BYTES = 33554432;
    const MAX_SPLASH_BYTES = 25165824;
    const MAX_LOGO_BYTES = 4194304;
    const MAX_ICON_BYTES = 2097152;
    const MAX_IMAGE_DIM = 8192;
    const MAX_NAME = 60;
    const MAX_AUTHOR = 40;
    const MAX_DESC = 300;
    const LICENSE_VERSION = 'skin-community-v1-2026-12-18';

    private static $iconSlots = array(
        'nav-music', 'nav-listen', 'nav-zhome', 'nav-movie', 'nav-mine',
        'player-play', 'player-pause', 'player-prev', 'player-next', 'player-queue',
        'mini-play', 'mini-pause', 'mini-close',
        'movie-danmaku', 'movie-intro', 'movie-play', 'movie-pause', 'movie-fullscreen',
        'movie-exit-fullscreen', 'movie-outro', 'movie-next',
        'player-favorite', 'player-download', 'player-comment', 'player-lyrics', 'player-repeat',
        'mini-favorite', 'mini-download', 'movie-favorite',
        'mv-favorite', 'mv-download', 'mv-comment'
    );

    private static $imageExt = array('png', 'jpg', 'jpeg', 'webp', 'gif');
    private static $bgExt = array('png', 'jpg', 'jpeg', 'webp');
    private static $iconExt = array('png', 'webp', 'jpg', 'jpeg');

    public static function result($ok, $msg = '', $data = array())
    {
        return array('ok' => $ok, 'msg' => $msg, 'data' => $data);
    }

    private static function ext($name)
    {
        $p = strrpos($name, '.');
        return $p === false ? '' : strtolower(substr($name, $p + 1));
    }

    private static function stem($name)
    {
        $p = strrpos($name, '.');
        return $p === false ? $name : substr($name, 0, $p);
    }

    private static function fileLimit($name)
    {
        if ($name === 'manifest.json') return self::MAX_MANIFEST_BYTES;
        if ($name === 'skin.json') return self::MAX_SKIN_BYTES;
        if ($name === 'README.md') return self::MAX_MANIFEST_BYTES;
        if (strpos($name, 'icons/') === 0) return self::MAX_ICON_BYTES;
        $stem = self::stem($name);
        if ($stem === 'bg-light' || $stem === 'bg-dark') return self::MAX_BG_BYTES;
        if ($stem === 'font-body' || $stem === 'font-title') return self::MAX_FONT_BYTES;
        if ($stem === 'splash') return self::MAX_SPLASH_BYTES;
        if ($stem === 'logo' || $stem === 'logo-dark') return self::MAX_LOGO_BYTES;
        return 0;
    }

    private static function allowedName($name)
    {
        if ($name === 'README.md' || $name === 'manifest.json' || $name === 'skin.json') return true;
        $ext = self::ext($name);
        $stem = self::stem($name);
        if (strpos($name, 'icons/') === 0) {
            $rest = substr($name, 6);
            if (strpos($rest, '/') !== false) return false;
            $slot = self::stem($rest);
            return in_array($slot, self::$iconSlots, true) && in_array($ext, self::$iconExt, true);
        }
        if (strpos($stem, '/') !== false) return false;
        if ($stem === 'bg-light' || $stem === 'bg-dark') return in_array($ext, self::$bgExt, true);
        if ($stem === 'splash') return in_array($ext, self::$imageExt, true);
        if ($stem === 'logo' || $stem === 'logo-dark') return in_array($ext, self::$iconExt, true);
        if ($stem === 'font-body' || $stem === 'font-title') return $ext === 'ttf' || $ext === 'otf';
        return false;
    }

    private static function safeName($name)
    {
        if ($name === '' || $name[0] === '/' || strpos($name, "\0") !== false) return false;
        if (strpos($name, '\\') !== false) return false;
        if (preg_match('#(^|/)\.\.(/|$)#', $name)) return false;
        return true;
    }

    private static function textLen($s)
    {
        return function_exists('mb_strlen') ? mb_strlen($s, 'UTF-8') : strlen($s);
    }

    /**
     * 校验 .mmskin；返回 ok/data.manifest/names/sha256/size。
     */
    public static function validatePackage($zipFile)
    {
        if (!class_exists('\\ZipArchive')) return self::result(false, '服务器缺少 zip 扩展');
        if (!is_file($zipFile)) return self::result(false, '上传文件不存在');
        $zipSize = @filesize($zipFile);
        if ($zipSize === false || $zipSize <= 0) return self::result(false, '空包');
        if ($zipSize > self::MAX_ZIP_BYTES) return self::result(false, '包超过 40MB');

        $zip = new \ZipArchive();
        $flag = defined('ZipArchive::RDONLY') ? \ZipArchive::RDONLY : 0;
        if ($zip->open($zipFile, $flag) !== true) return self::result(false, '不是合法 zip/.mmskin');
        try {
            $num = $zip->numFiles;
            if ($num < 1 || $num > self::MAX_FILES) return self::result(false, '文件数超限');
            $names = array();
            $manifestBytes = null;
            $skinBytes = null;
            $total = 0;
            for ($i = 0; $i < $num; $i++) {
                $st = $zip->statIndex($i);
                if (!$st || !isset($st['name'])) return self::result(false, 'zip 目录损坏');
                $name = $st['name'];
                if (!self::safeName($name)) return self::result(false, '包内路径不安全');
                if (substr($name, -1) === '/') continue;
                if ($name !== 'README.md' && $name !== strtolower($name)) return self::result(false, '包内文件名必须为小写：' . $name);
                if (!self::allowedName($name)) return self::result(false, '包内含不允许的文件：' . $name);
                if (isset($names[$name])) return self::result(false, '包内文件重名：' . $name);
                $limit = self::fileLimit($name);
                $sz = intval($st['size']);
                if ($limit <= 0 || $sz < 0 || $sz > $limit) return self::result(false, '文件超限：' . $name);
                $total += $sz;
                if ($total > self::MAX_UNCOMPRESSED) return self::result(false, '解压总量超过 100MB');
                if (isset($st['encryption_method']) && intval($st['encryption_method']) !== 0) {
                    return self::result(false, '不接受加密 zip');
                }
                $names[$name] = true;
                if ($name === 'manifest.json') $manifestBytes = $zip->getFromName($name);
                if ($name === 'skin.json') $skinBytes = $zip->getFromName($name);
            }
            if ($manifestBytes === null) return self::result(false, '缺少 manifest.json');
            if (strlen($manifestBytes) > self::MAX_MANIFEST_BYTES) return self::result(false, 'manifest.json 过大');
            $manifest = json_decode($manifestBytes, true);
            if (!is_array($manifest)) return self::result(false, 'manifest.json 不是合法 JSON');
            if (intval(isset($manifest['format']) ? $manifest['format'] : 0) !== 1) return self::result(false, '只支持 manifest format 1');
            $id = isset($manifest['id']) ? (string)$manifest['id'] : '';
            if (!preg_match('/^[a-z0-9][a-z0-9._-]{0,39}$/', $id)) return self::result(false, 'manifest id 不合法');
            if (in_array($id, array('default', 'warm', 'midnight', 'system-elder'), true) || strpos($id, 'official-') === 0) {
                return self::result(false, 'manifest id 是保留名');
            }
            $name = isset($manifest['name']) ? trim((string)$manifest['name']) : '';
            $author = isset($manifest['author']) ? trim((string)$manifest['author']) : '';
            $desc = isset($manifest['description']) ? trim((string)$manifest['description']) : '';
            if ($name === '' || self::textLen($name) > self::MAX_NAME) return self::result(false, '名称必填且不超过 60 字');
            if (self::textLen($author) > self::MAX_AUTHOR) return self::result(false, '作者不超过 40 字');
            if (self::textLen($desc) > self::MAX_DESC) return self::result(false, '描述不超过 300 字');
            if ($skinBytes !== null) {
                if (strlen($skinBytes) > self::MAX_SKIN_BYTES) return self::result(false, 'skin.json 过大');
                $skin = json_decode($skinBytes, true);
                if (!is_array($skin)) return self::result(false, 'skin.json 不是合法 JSON');
            }
            foreach (array_keys($names) as $fname) {
                if ($fname === 'manifest.json' || $fname === 'skin.json') continue;
                $bytes = $zip->getFromName($fname);
                if ($bytes === false) return self::result(false, '无法读取：' . $fname);
                $stem = self::stem($fname);
                $ext = self::ext($fname);
                if (strpos($fname, 'icons/') === 0 || strpos($stem, 'bg-') === 0 || $stem === 'splash' || $stem === 'logo' || $stem === 'logo-dark') {
                    if (strpos($fname, 'icons/') === 0) {
                        $realStem = self::stem(basename($fname));
                    } else {
                        $realStem = $stem;
                    }
                    $info = @getimagesizefromstring($bytes);
                    if ($info === false) return self::result(false, '图片无法解析：' . $fname);
                    if ($info[0] < 1 || $info[1] < 1 || $info[0] > self::MAX_IMAGE_DIM || $info[1] > self::MAX_IMAGE_DIM) {
                        return self::result(false, '图片尺寸超限：' . $fname);
                    }
                    $expect = array('png' => IMAGETYPE_PNG, 'jpg' => IMAGETYPE_JPEG, 'jpeg' => IMAGETYPE_JPEG, 'webp' => IMAGETYPE_WEBP, 'gif' => IMAGETYPE_GIF);
                    if (!isset($expect[$ext]) || intval($info[2]) !== intval($expect[$ext])) {
                        return self::result(false, '图片扩展名与内容不符：' . $fname);
                    }
                } elseif ($stem === 'font-body' || $stem === 'font-title') {
                    if (strlen($bytes) < 4) return self::result(false, '字体过小：' . $fname);
                    $sig = substr($bytes, 0, 4);
                    if (!in_array($sig, array("\x00\x01\x00\x00", 'OTTO', 'true', 'ttcf'), true)) {
                        return self::result(false, '字体签名不合法：' . $fname);
                    }
                }
            }
            return self::result(true, 'OK', array(
                'manifest' => array('id' => $id, 'name' => $name, 'author' => $author, 'description' => $desc),
                'sha256' => hash_file('sha256', $zipFile),
                'size' => intval($zipSize),
            ));
        } finally {
            $zip->close();
        }
    }

    private static function ensureDir($dir)
    {
        if (!is_dir($dir)) @mkdir($dir, 0777, true);
    }

    public static function root()
    {
        return self::UPLOAD_ROOT;
    }

    public static function ensureSkinDirs($skinId)
    {
        $root = self::UPLOAD_ROOT;
        self::ensureDir($root . '/files/' . intval($skinId));
        self::ensureDir($root . '/covers/' . intval($skinId));
    }

    /**
     * 从包内 logo.* / bg-light.* 取一张封面；WebP 在 GD 不支持时跳过。
     * 返回相对 UPLOAD_ROOT 的路径（covers/...png），失败返回 ''。
     */
    public static function extractCover($zipFile, $skinId, $versionNo)
    {
        if (!function_exists('imagecreatefromstring') || !function_exists('imagepng')) return '';
        $zip = new \ZipArchive();
        if ($zip->open($zipFile, defined('ZipArchive::RDONLY') ? \ZipArchive::RDONLY : 0) !== true) return '';
        try {
            $candidates = array();
            foreach (array('logo', 'logo-dark', 'bg-light', 'bg-dark') as $stem) {
                foreach (array('png', 'jpg', 'jpeg', 'webp') as $ext) {
                    if ($zip->locateName($stem . '.' . $ext) !== false) $candidates[] = $stem . '.' . $ext;
                }
            }
            foreach ($candidates as $fname) {
                $bytes = $zip->getFromName($fname);
                if ($bytes === false) continue;
                $info = @getimagesizefromstring($bytes);
                if ($info === false) continue;
                $im = @imagecreatefromstring($bytes);
                if ($im === false) continue;
                $w = imagesx($im); $h = imagesy($im);
                $long = max($w, $h);
                $scale = $long > 512 ? 512 / $long : 1;
                $nw = max(1, intval(round($w * $scale))); $nh = max(1, intval(round($h * $scale)));
                $dst = imagecreatetruecolor($nw, $nh);
                if ($dst === false) { imagedestroy($im); continue; }
                imagealphablending($dst, false);
                imagesavealpha($dst, true);
                $trans = imagecolorallocatealpha($dst, 0, 0, 0, 127);
                imagefill($dst, 0, 0, $trans);
                imagecopyresampled($dst, $im, 0, 0, 0, 0, $nw, $nh, $w, $h);
                self::ensureSkinDirs($skinId);
                $rel = 'covers/' . intval($skinId) . '/' . intval($versionNo) . '.png';
                $dest = self::UPLOAD_ROOT . '/' . $rel;
                $ok = @imagepng($dst, $dest);
                imagedestroy($dst);
                imagedestroy($im);
                if ($ok) return $rel;
            }
        } finally {
            $zip->close();
        }
        return '';
    }
}
