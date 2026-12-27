# mMusic

mMusic 是一个使用 **Kotlin + Jetpack Compose** 的 Android 音视频播放器，覆盖音乐、听书、影视和 Z家媒体库。播放核心基于 Media3 / ExoPlayer，支持后台播放、MediaSession、歌词、评论、弹幕、下载、本地文件和个性化皮肤。

- [下载最新版本](https://github.com/tonyblues8/mMusic-open/releases/latest)
- [完整文档索引](docs/DOC-INDEX.md)
- [参与贡献](CONTRIBUTING.md)
- [MIT License](LICENSE)

> 本仓库是 mMusic 的公开开源源码仓库，从通过测试的开发快照清理生成。项目**不包含媒体资源**，也不运营内容服务；音视频、图片、接口和第三方数据的权利归原权利人。
> 默认接口地址可能随时变动或不可用，建议配置自己的后端。本仓库不包含开发账本、测试报告、运维/事故记录和服务器配置。

## 文档

- [文档索引](docs/DOC-INDEX.md)（先看这个）
- **[全模块 API 接口与数据 mapping 审计](docs/API-COVERAGE.md)**（NETEASE / 听书 / Maccms / Z家 / 电台 / 更新皮肤）
- [技术架构](docs/DESIGN-TECH.md) / [接口字段 Mapping](docs/DESIGN-API.md) / [喜马拉雅 API 文档](docs/API-XIMALAYA.md) / [本地数据](docs/DESIGN-DATA.md) / [播放系统](docs/DESIGN-PLAYBACK.md)
- [配置说明 config.json](docs/config-schema.md) / [配置模板](docs/config-templates/)
- [皮肤包格式](docs/skinpack-schema.md) / [皮肤制作器](docs/skinpack-maker.html)
- [服务端接入参考](docs/DOC-INDEX.md#接口与自建服务参考)（Maccms、弹幕、Z家评论等）
- [参与贡献](CONTRIBUTING.md)

## 界面

以下为项目界面示例（截图来自 **1.01.006 / 495** 的模拟器截图，当前界面大致相同）。

### 模块首页 / 全局

| 音乐首页 | 听书首页 | Z家首页 |
|:---:|:---:|:---:|
| ![音乐首页](docs/screenshots/showcase/music_home.webp) | ![听书首页](docs/screenshots/showcase/listen_home.webp) | ![Z家首页](docs/screenshots/showcase/zjia_home.webp) |

| 影视首页 | 我的 | 设置 |
|:---:|:---:|:---:|
| ![影视首页](docs/screenshots/showcase/movie_home.webp) | ![我的](docs/screenshots/showcase/mine.webp) | ![设置](docs/screenshots/showcase/settings.webp) |

### 音乐

| 播放页 | 逐字歌词 | 播放队列 |
|:---:|:---:|:---:|
| ![播放页](docs/screenshots/showcase/player.webp) | ![歌词](docs/screenshots/showcase/lyrics.webp) | ![队列](docs/screenshots/showcase/queue.webp) |

| 音质选择 | 评论 | 竖屏 MV |
|:---:|:---:|:---:|
| ![音质](docs/screenshots/showcase/quality.webp) | ![评论](docs/screenshots/showcase/comments.webp) | ![MV](docs/screenshots/showcase/mv.webp) |

| 歌手 | 歌手专辑 | 歌手详情 |
|:---:|:---:|:---:|
| ![歌手](docs/screenshots/showcase/artist.webp) | ![歌手专辑](docs/screenshots/showcase/artist_album.webp) | ![歌手详情](docs/screenshots/showcase/artist_detail.webp) |

| 独家放送 | 电台首页 | 电台详情 |
|:---:|:---:|:---:|
| ![独家放送](docs/screenshots/showcase/privatecontent.webp) | ![电台](docs/screenshots/showcase/radio.webp) | ![电台详情](docs/screenshots/showcase/radio_detail.webp) |

| 音乐排行榜 | 本地音乐 | 播客 |
|:---:|:---:|:---:|
| ![音乐排行榜](docs/screenshots/showcase/music_rank.webp) | ![本地](docs/screenshots/showcase/local.webp) | ![播客](docs/screenshots/showcase/podcast.webp) |

### 听书

| 听书专辑 | 听书播放 | 听书排行榜 |
|:---:|:---:|:---:|
| ![听书专辑](docs/screenshots/showcase/listen_album.webp) | ![听书播放](docs/screenshots/showcase/listen_player.webp) | ![听书排行](docs/screenshots/showcase/listen_rank.webp) |

### Z家

| 目录 · 选集 | 音频播放 | 视频播放 |
|:---:|:---:|:---:|
| ![Z家目录](docs/screenshots/showcase/zjia_directory.webp) | ![Z家音频](docs/screenshots/showcase/zjia_audio.webp) | ![Z家视频](docs/screenshots/showcase/zjia_video.webp) |

| 章节跳转 | 目录树 | 播放历史 |
|:---:|:---:|:---:|
| ![Z家章节](docs/screenshots/showcase/zjia_chapters.webp) | ![Z家目录树](docs/screenshots/showcase/zjia_tree.webp) | ![Z家历史](docs/screenshots/showcase/zjia_history.webp) |

### 影视

| 电影月榜 | 分类筛选 | 影视播放 |
|:---:|:---:|:---:|
| ![影视月榜](docs/screenshots/showcase/movie_month.webp) | ![影视分类](docs/screenshots/showcase/movie_category.webp) | ![影视播放](docs/screenshots/showcase/movie_player.webp) |

| 我的收藏 | 全部演员 | 观看历史 |
|:---:|:---:|:---:|
| ![影视收藏](docs/screenshots/showcase/movie_favorites.webp) | ![影视演员](docs/screenshots/showcase/movie_actors.webp) | ![影视历史](docs/screenshots/showcase/movie_history.webp) |

## 功能

- **音乐**：首页、每日推荐、排行榜、歌单、歌手、曲风、搜索、电台、独家放送、歌词、评论、MV、音质切换、下载、本地音乐。
- **听书**：喜马拉雅公开接口的首页、榜单、分类/频道、搜索、专辑、章节、播放、评论、下载、收藏、历史与续播。
- **影视**：Maccms 首页轮播/热播/分类/月榜、搜索、详情、选集、播放、评论、弹幕、收藏、历史、继续观看。
- **Z家**：自建媒体库的目录树、搜索、音视频播放、收藏、历史、续播、章节、评论和弹幕。
- **统一播放**：单个 ExoPlayer 音频核心 + 视频核心，支持后台播放、MediaSession 通知/锁屏控制、队列、倍速、跳过片头片尾、人声消除/伴奏、小窗。
- **个性化**：Material 3 深/浅主题、皮肤包、图标/布局配置、本地标签识别。
- **数据源**：音乐 API、影视/Z家站点、弹幕服务均可在设置或 `config.json` 中配置。接口字段见 [DESIGN-API](docs/DESIGN-API.md)，配置见 [config-schema](docs/config-schema.md)。

更细的设计、接口和自建后端说明见 [docs/DOC-INDEX.md](docs/DOC-INDEX.md)。

## 技术栈

| 层 | 选型 |
|---|---|
| 语言 | Kotlin 2.2.10 |
| UI | Jetpack Compose + Material 3 |
| 播放 | Media3 / ExoPlayer 1.5.1 + MediaSessionService |
| 网络 | OkHttp 4.12.0 + kotlinx.serialization 1.7.3 |
| 图片 | Coil 2.7.0 |
| 异步 | Kotlin Coroutines 1.9.0 |
| 本地存储 | SharedPreferences、SQLite、Android Keystore |
| 构建 | AGP 9.5.3 / Gradle 9.6.0 / JDK 17+ / compileSdk 36 / minSdk 26 |

## 目录结构

```
app/src/main/java/cn/mmusic/app/
├── data/        # API、配置、模型、设置、收藏/历史/下载、登录
├── player/      # Playback、TrackResolver、PlaybackService、DownloadService
├── playback/    # 播放引擎/缓存/视频核心与共享策略
└── ui/          # AppRoot、主题、组件和各业务页面

docs/            # 设计文档、接口笔记、配置/皮肤说明、许可证
app/src/main/res/ # 图标、主题、布局资源
```

## 构建

需要 Android SDK Platform 36 和 JDK 17 或更高版本。

```bash
./gradlew :app:assembleDebug
```

调试构建使用本机 Android 调试签名。发布构建：

```bash
./gradlew :app:assembleRelease
```

如需为 release 指定签名，在 `~/.gradle/gradle.properties` 中提供：

```properties
MMUSIC_STORE_FILE=/absolute/path/your-release.jks
MMUSIC_STORE_PASSWORD=******
MMUSIC_KEY_ALIAS=your-alias
MMUSIC_KEY_PASSWORD=******
```

没有这些属性时，release 构建不会使用私有签名。

## 配置与隐私

- 打开应用的「高级配置（数据源与接口）」即可修改音乐 API、影视/Z家站点、弹幕接口。
- 登录 cookie 使用 Android Keystore 加密保存在本机。
- 本仓库不包含测试源码/报告、开发账本、部署脚本、服务器运维文档或任何私密配置。
- 应用只负责访问用户配置的接口；第三方接口的可用性、权限和内容合规性由使用者自行确认。

## 参与开发

- 先读 [文档索引](docs/DOC-INDEX.md) 和 [CONTRIBUTING](CONTRIBUTING.md)。
- 当前公开仓库不包含自动化测试源码；提交前请至少执行 `./gradlew :app:assembleDebug` 并做对应手工回归。
- 报告问题时请附 Android 版本、设备、复现步骤。

## 免责声明

本项目为个人开发的第三方客户端，与网易云音乐、喜马拉雅、Maccms 等官方或服务提供方无关。项目不提供内容，也不修改官方数据。请遵守所在地法律及服务条款；因使用本项目产生的任何问题由使用者自行承担。

## License

[MIT License](LICENSE)
