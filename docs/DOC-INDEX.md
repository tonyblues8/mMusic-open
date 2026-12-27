# mMusic 文档索引

> 本索引只覆盖公开仓库中有意发布的文档。开发期的测试报告、需求账本、运维/事故记录、发布流程日志不在此仓库。
> 这些设计文档按开发时间线保留，正文里可能出现 `R-xxx` 编号、历史版本号和旧设计；**当前行为以 `app/src/main` 源码为准**。
> 截图示例位于 `docs/screenshots/showcase/`。

## 先读

- [项目 README](../README.md)
- [喜马拉雅 API 接口文档](API-XIMALAYA.md)
- [技术架构](DESIGN-TECH.md)
- [接口字段 Mapping](DESIGN-API.md)
- [本地数据与存储](DESIGN-DATA.md)
- [播放系统设计](DESIGN-PLAYBACK.md)
- [配置说明 config.json](config-schema.md)

## API 文档与数据 mapping（2026-12-27 全模块核对）

- **[全模块 API 覆盖审计](API-COVERAGE.md)（先看）**
- [网易云音乐 API 全目录](API-NETEASE.md) + [字段 Mapping](DESIGN-API.md) + [实测笔记](API-NOTES.md)
- [喜马拉雅 / 听书 API](API-XIMALAYA.md)
- [影视 Maccms API](API-MACCMS.md)
- [Z家 API](API-ZJIA.md)
- [全球电台 API（Radio Browser + token gateway）](API-RADIO.md)
- [更新 / 官方皮肤 / 社区皮肤 API](API-PLATFORM.md)

## 模块与功能设计

- [全局设计文档（历史总览）](DESIGN.md)
- [早期功能草案](DESIGN-v0.2.md)
- [登录模块](DESIGN-AUTH.md)
- [喜马拉雅登录](DESIGN-XIMALAYA-LOGIN.md)
- [听书模块](DESIGN-LISTEN.md) / [听书首页](DESIGN-LISTEN-HOME.md)
- [影视模块](DESIGN-MOVIE.md) / [影视首页数据定义](MOVIE-HOME-DATA-DEF.md)
- [Z家](DESIGN-ZJIA.md)
- [全球电台](DESIGN-GLOBAL-RADIO.md)
- [章节播放](DESIGN-CHAPTERS.md)
- [音视频评论组件](DESIGN-COMMENTS.md) / [影视评论适配](DESIGN-FG-01-MOVIE-COMMENTS.md)
- [本地播放历史](DESIGN-FG-02-LOCAL-HISTORY.md) / [弹幕删除](DESIGN-FG-03-DANMAKU-DELETE.md)
- [影视视频页与小窗](DESIGN-VIDEO-MINI.md)
- [本地文件标签与来源分流](DESIGN-LOCAL-TAGS.md)
- [布局规范](DESIGN-LAYOUT.md) / [图标一致性](DESIGN-ICONS.md)
- [社区皮肤](DESIGN-COMMUNITY-SKINS.md) / [皮肤网页投递](DESIGN-SKIN-WEB-DELIVERY.md)
- [文档细节规格](DESIGN-DETAIL-SPEC.md) / [测试文档要求](DESIGN-TEST.md)
- [可观测性与运维参考](DESIGN-OPS.md)

## 接口与自建服务参考

- **[喜马拉雅 API 接口文档](API-XIMALAYA.md)**：听书浏览、播放地址、评论、登录、`xm-sign` / HMAC / AES 说明
- [API 实测笔记（客户端契约）](API-NOTES.md)
- [影视评论接口](MOVIE-COMMENTS-BACKEND.md) / [影视筛选接口](MOVIE-FILTER-BACKEND.md) / [影视搜索分页](MOVIE-SEARCH-BACKEND.md)
- [Maccms 首页 level 过滤](MACCMS-MOVIE-HOME-LEVEL-FILTER.md) / [Maccms 登录/注册改动清单](MACCMS-AUTH-CHANGES.md)
- [演员分类](ACTOR-TYPES-BACKEND.md) / [演员头像](ACTOR-IMAGE-BACKEND.md) / [演员发现](ACTOR-DISCOVER-BACKEND.md)
- [弹幕后端](DANMAKU-BACKEND.md)
- [Z家评论后端](ZJIA-COMMENTS-BACKEND.md) / [Z家弹幕后端](ZJIA-DANMAKU-BACKEND.md) / [Z家 VIP 门禁](ZJIA-VIP-SERVER.md)
- [示例 update.json](update/example-update.json)

这些服务端文档是**参考实现/改动说明**：里面的路径、IP、域名和示例参数可能被替换成通用地址，请按自己的环境修改。客户端的默认接口指向作者自建服务，可随时不可用，建议配置自己的后端。

## 配置与皮肤

- [config.json 配置说明](config-schema.md) / [配置模板](config-templates/)
- [config 模板：最小](config-templates/minimal.json) / [音乐](config-templates/music-only.json) / [影视](config-templates/movie-only.json) / [音乐+影视](config-templates/music-movie.json) / [插件](config-templates/plugins.json)
- [皮肤包格式 .mmskin](skinpack-schema.md) / [skin.json 字段](skin-schema.md) / [皮肤编辑器统一](skinpack-editor-unification.md)
- [网页皮肤制作器](skinpack-maker.html) / [皮肤模板](skinpack-template/)
- [官方皮肤包](official-skins/) / [社区皮肤后端](maccms-skin-community/)

## 许可证与素材

- [MIT License](../LICENSE)
- [Material Icons 许可](licenses/MaterialIcons-LICENSE.txt)
- [Noto Serif CJK 许可](licenses/NotoSerifCJK-LICENSE.txt)
- [界面截图（showcase）](screenshots/showcase/)

## 公开范围

本仓库不包含：测试源码与测试报告、开发需求/交接账本、内部审计记录、服务器密码/配置、部署脚本、应用签名 keystore、构建产物。发布质量由 GitHub Releases 的 APK 与 SHA-256 校验文件提供。
