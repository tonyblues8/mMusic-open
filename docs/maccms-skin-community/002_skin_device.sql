-- P3⑤（0.9.388）：网页制作器“发送到手机”临时取件码
-- 数据库 maccms10；先创建 mac_skin_device，再复制新版 Skin.php。
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `mac_skin_device` (
  `device_id` bigint(20) unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint(20) unsigned NOT NULL,
  `code` char(8) NOT NULL,
  `manifest_id` varchar(40) NOT NULL,
  `skin_name` varchar(60) NOT NULL DEFAULT '',
  `file_path` varchar(255) NOT NULL,
  `file_sha256` char(64) NOT NULL,
  `file_size` int(10) unsigned NOT NULL,
  `expires_at` int(10) unsigned NOT NULL,
  `used_at` int(10) unsigned NOT NULL DEFAULT '0',
  `created_at` int(10) unsigned NOT NULL,
  PRIMARY KEY (`device_id`),
  UNIQUE KEY `uk_device_code` (`code`),
  KEY `idx_device_user` (`user_id`,`expires_at`),
  KEY `idx_device_used` (`used_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
