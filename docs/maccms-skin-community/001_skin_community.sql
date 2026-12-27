-- P3④ v1 社区皮肤分享（2026-12-18）
-- 数据库：maccms10；表前缀 mac_；执行前先备份。
-- SQL/PHP 由用户执行；不随 App 发布。
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `mac_skin` (
  `skin_id` bigint(20) unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint(20) unsigned NOT NULL,
  `manifest_id` varchar(40) NOT NULL,
  `skin_name` varchar(60) NOT NULL,
  `skin_author` varchar(40) NOT NULL DEFAULT '',
  `skin_desc` varchar(300) NOT NULL DEFAULT '',
  `cover_path` varchar(255) NOT NULL DEFAULT '',
  `current_version_id` bigint(20) unsigned DEFAULT NULL,
  `status` tinyint(4) NOT NULL DEFAULT '0' COMMENT '0 正常/可列出；1 已下架',
  `download_count` int(10) unsigned NOT NULL DEFAULT '0',
  `price_points` int(10) unsigned NOT NULL DEFAULT '0' COMMENT '预留，v1 固定 0',
  `price_amount` int(10) unsigned NOT NULL DEFAULT '0' COMMENT '预留，单位分，v1 固定 0',
  `currency` varchar(8) NOT NULL DEFAULT 'CNY',
  `is_paid` tinyint(4) NOT NULL DEFAULT '0' COMMENT '预留，v1 固定 0',
  `created_at` int(10) unsigned NOT NULL,
  `updated_at` int(10) unsigned NOT NULL,
  PRIMARY KEY (`skin_id`),
  UNIQUE KEY `uk_skin_manifest_id` (`manifest_id`),
  KEY `idx_skin_user` (`user_id`),
  KEY `idx_skin_status` (`status`,`updated_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS `mac_skin_version` (
  `version_id` bigint(20) unsigned NOT NULL AUTO_INCREMENT,
  `skin_id` bigint(20) unsigned NOT NULL,
  `version_no` int(10) unsigned NOT NULL,
  `file_path` varchar(255) NOT NULL,
  `cover_path` varchar(255) NOT NULL DEFAULT '',
  `file_sha256` char(64) NOT NULL,
  `file_size` int(10) unsigned NOT NULL,
  `manifest_json` text NOT NULL,
  `license_declared` tinyint(4) NOT NULL DEFAULT '0',
  `license_note` varchar(255) NOT NULL DEFAULT '',
  `license_version` varchar(40) NOT NULL DEFAULT '',
  `status` tinyint(4) NOT NULL DEFAULT '0' COMMENT '0 待审核；1 已通过；2 已拒绝；3 被新版本替换；4 上传者撤回',
  `reviewed_by` int(10) unsigned DEFAULT NULL,
  `reviewed_at` int(10) unsigned DEFAULT NULL,
  `review_note` varchar(255) NOT NULL DEFAULT '',
  `created_at` int(10) unsigned NOT NULL,
  PRIMARY KEY (`version_id`),
  UNIQUE KEY `uk_skin_version` (`skin_id`,`version_no`),
  KEY `idx_version_status` (`status`,`version_id`),
  KEY `idx_version_skin` (`skin_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS `mac_skin_report` (
  `report_id` bigint(20) unsigned NOT NULL AUTO_INCREMENT,
  `skin_id` bigint(20) unsigned NOT NULL,
  `user_id` bigint(20) unsigned NOT NULL,
  `reason` varchar(255) NOT NULL,
  `status` tinyint(4) NOT NULL DEFAULT '0' COMMENT '0 待处理；1 已处理；2 已忽略',
  `handled_by` int(10) unsigned DEFAULT NULL,
  `handled_at` int(10) unsigned DEFAULT NULL,
  `created_at` int(10) unsigned NOT NULL,
  PRIMARY KEY (`report_id`),
  KEY `idx_report_skin` (`skin_id`),
  KEY `idx_report_status` (`status`,`report_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
