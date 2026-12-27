-- P3⑤（0.9.388）网页制作器独立登录令牌：避免 Maccms 单会话踢掉手机 App
SET NAMES utf8mb4;
CREATE TABLE IF NOT EXISTS `mac_skin_web_token` (
  `token` char(64) NOT NULL,
  `user_id` bigint(20) unsigned NOT NULL,
  `expires_at` int(10) unsigned NOT NULL,
  `created_at` int(10) unsigned NOT NULL,
  PRIMARY KEY (`token`),
  KEY `idx_web_token_user` (`user_id`,`expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
