# 参与贡献

欢迎提交 Issue 和 Pull Request。

## 开始之前

1. 先读 [`README.md`](README.md) 和 [`docs/DOC-INDEX.md`](docs/DOC-INDEX.md)。
2. 设计文档记录的是各阶段的设计基线，可能有历史编号；实现以 `app/src/main` 源码为准。
3. 请在 Issue 中说明 Android 版本、设备、复现步骤和日志。

## 开发

- 环境：JDK 17+、Android SDK Platform 36、Gradle Wrapper（仓库自带 `gradlew`）。
- 调试构建：`./gradlew :app:assembleDebug`
- 公开仓库当前不包含测试源码；请先验证构建和手动回归，再提交改动。
- 不要把 keystore、`local.properties`、API 密钥、真实账号或服务器配置提交到仓库。

## 代码风格

- Kotlin / Jetpack Compose 现有风格。
- 只做需求必需的最小修改；不要在无关文件中顺手重构。
- 修改网络、存储或播放器行为时，同时更新受影响的公开设计文档。

## License

提交贡献即表示你同意你的贡献按本仓库的 [MIT License](LICENSE) 授权。
