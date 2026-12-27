# mMusic

mMusic 是一个使用 **Kotlin + Jetpack Compose** 编写的 Android 音视频播放器。项目使用 Media3 / ExoPlayer 作为统一播放核心，提供音乐、听书、影视等内容的浏览与播放界面。

> 本仓库是 mMusic 的公开源码仓库。项目不包含媒体资源；音频、视频、图片和第三方接口内容的版权归原权利人所有。默认接口地址可能随时变动或不可用，请优先配置自己的服务。

## 下载

GitHub Releases：https://github.com/tonyblues8/mMusic-open/releases/latest

## 功能概览

- **音乐**：首页、歌单、歌手、榜单、搜索、电台、歌词、评论、MV、播放队列、下载、本地音乐
- **听书**：喜马拉雅公开接口的浏览、搜索、章节播放、收藏、历史与续播
- **影视**：Maccms 影视首页、分类、搜索、详情、选集、评论与弹幕
- **Z家**：可自建媒体库，支持音频 / 视频浏览、播放、收藏、历史、评论与弹幕
- **统一播放**：后台播放、MediaSession 通知与锁屏控制、队列、倍速、片头片尾、人声消除
- **数据源配置**：支持在设置中修改音乐 API、影视 / Z家站点和弹幕接口

## 技术栈

- Kotlin 2.2.10
- Jetpack Compose / Material 3
- Media3 / ExoPlayer 1.5.1 + MediaSessionService
- OkHttp 4.12.0 + kotlinx.serialization
- Coil 2.7.0
- Android Gradle Plugin 9.5.3 / Gradle 9.6.0
- minSdk 26 / compileSdk 36

## 构建

需要 Android SDK Platform 36 和 JDK 17 或更高版本。

```bash
./gradlew :app:assembleDebug
```

调试构建使用本机 Android 调试签名。发布构建：

```bash
./gradlew :app:assembleRelease
```

如需为 release 指定签名，可在 `~/.gradle/gradle.properties`：

```properties
MMUSIC_STORE_FILE=/absolute/path/your-release.jks
MMUSIC_STORE_PASSWORD=******
MMUSIC_KEY_ALIAS=your-alias
MMUSIC_KEY_PASSWORD=******
```

没有配置时不会生成带 release 签名的安装包。

## 配置 / 隐私说明

- 音乐接口、影视 / Z家站点、弹幕接口可在应用设置中配置。
- 登录 cookie 使用 Android Keystore 加密后保存在本机。
- 本仓库不包含测试报告、私有开发账本、部署配置、服务器运维文档或私密配置。
- 代理部署、API 服务维护和使用第三方接口所产生的责任由使用者自行承担。

## 免责声明

本项目为个人开发的第三方客户端，与网易云音乐、喜马拉雅、Maccms 等官方或服务提供方无关。项目不提供内容，也不修改官方数据。请遵守所在地法律及服务条款；因使用本项目产生的任何问题由使用者自行承担。

## License

[MIT License](LICENSE)
