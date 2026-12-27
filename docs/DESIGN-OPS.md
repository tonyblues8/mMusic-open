# mMusic 可观测性与运维实施方案（R-574）

> 状态：R-574 Phase 1 已按用户目标变更收口（D-159，2026-12-22）。当前只保留 App 用户 bug/崩溃/反馈上报与 GlitchTip 邮件告警；Uptime、备份/恢复、日志/SLO、压测、灰度、回滚、事故演练暂停。
> 已完成：App 侧崩溃 SDK 接入（`MmusicApplication`/`CrashReporting`/`CrashReportingTest`，DSN 为空时不启用；当前 1.01.006：JVM 376/0/6（78 类）、UI 331/331、一致 102/102）；服务端部署模板已准备（`deploy/ops/`：GlitchTip/Uptime Kuma/备份脚本/README）。App 侧已发布（当前公开 1.00.013 / 481，用户真机通过）：真实 GlitchTip 崩溃 <5 秒，release/`am crash` 均收到事件；`scrub_ip_addresses=true`；`request/user/breadcrumbs` 已清空。GlitchTip v6.2.6、Uptime Kuma 已部署并验证重启自启（**Uptime Kuma 为早期遗留部署，D-155 后不在验收/P1 范围，不得据此宣称通过本轮验收**）；GlitchTip SMTP 已配置（`smtp+tls`，`alerts@example.com`，AUTH 成功）；项目告警 1 event/1 minute、email 收件人为 team 成员 `maintainer@example.com` 和 `alerts@example.com`；已用 final 1.00.002/1.00.003/1.00.005/1.00.013 触发端到端测试：崩溃 event #5、反馈 event #8、notification `is_sent=true`；用户已确认收到告警/反馈邮件。Uptime Kuma、备份/恢复、日志/SLO、压测、灰度、回滚、事故演练全部暂停（D-155）。R-574 Phase 1 已按目标变更收口（D-159）：App 崩溃/异常/反馈上报完成；原 Uptime 外部告警、停 API 告警、备份恢复未执行，不记为通过。
> 约束：服务器/生产文件/SQL/配置只能由用户执行（C-209）；本文给架构、文件/命令、验收和回滚，不直接改服务器。

## 1. 当前事实（起点）

- 服务器：`192.0.2.5`（Ubuntu；运行 Maccms、9443 媒体/评论、7443、8443 APK 更新和 Radio Browser Docker 容器）。
- App：已接入 Sentry/GlitchTip（`CrashReporting`），真实崩溃/非致命/用户反馈均已上报；DSN 为空不初始化；`beforeSend` 清空 request/user/breadcrumbs；GlitchTip 告警已发邮件。
- CI：GitHub Actions 跑 JVM/静态契约和构建；`.000` tag 由 CI 签名发布，第一档补丁由本地签名 APK 上传。
- 发布：已经是“私有预发 → 用户真机 → GitHub”的人工 canary；更新检查支持 APK 直链和 JSON 清单，但还没有 stable/beta 通道和自动灰度。
- 备份：数据库/配置目前主要靠人工执行 `mysqldump`/文件备份；有 2026-12-19 Radio Browser 防火墙事故的人工恢复记录，但没有自动备份校验和定期恢复演练。
- 风险（Phase 1 之前的起点）：单服务器、无线下监控、无自动告警。**现在的事实**：GlitchTip 崩溃/反馈告警已配置并端到端验证（见上）；整机宕机告警/Uptime 未推进、仍只能靠用户发现。

## 2. 推荐的最小生产栈

| 层 | 推荐 | 说明 |
|---|---|---|
| 崩溃/错误 | **GlitchTip（Sentry 协议）自建**；若服务器资源不够则 Firebase Crashlytics | GlitchTip 轻量、自建、无 GMS 依赖；Crashlytics 更省运维但数据出境/需要 Google 服务 |
| 外网可用性 | **Uptime Kuma，放在另一台主机或云上** | 同机监控无法发现整机/网络宕机；监控 8443/9443/7443/3443 和 TLS 到期 |
| 指标/SLO | Prometheus + node_exporter + blackbox_exporter + Grafana + Alertmanager | `blackbox_exporter` 从外部探测 HTTP；Prometheus 做错误预算/延迟 |
| 日志 | Loki + Grafana Alloy（或 Promtail），先接 Apache/PHP/MySQL 慢日志 | 统一检索、保留 7/30 天；含 IP/账号的日志限制访问；禁止记录 Cookie/密码 |
| 告警 | Alertmanager + Uptime Kuma 统一发到**一个**渠道（Bark/飞书/企业微信/邮件任选） | 分级：P1 手机推送、P2 群消息、P3 邮件；避免双份重复告警 |
| 备份/DR | `mysqldump --single-transaction` + 配置/证书/APK 打包 + `restic` 加密到异地 | 每日；保留 7/30/90；每月做一次恢复演练；Keystore 离线加密单独保存 |
| 压力/容量 | k6（或 hey）在 staging/离线时段 | JSON API、登录、评论读、更新下载分别测；禁止在生产做破坏性写压测 |
| 灰度 | 先做“通道/人工 canary”，再做比例灰度 | stable/beta APK 或 JSON 清单；补丁/RC 测试从 beta 开始；24–72h 后 promote |
| 回滚 | 服务器配置/DB 备份回滚；App 采用**前向修复** | Android 正式包不允许降级；回滚 APK 需要递增 versionCode 或卸载重装，不能假装一键降级 |

## 3. SLO 初始目标

单台自建服务器的 SLO 不宜直接定 99.99%；先定可测、可达的初始值：

- 核心 JSON API 月可用性：**≥99.5%**（p95 < 2s，p99 < 5s）
- APK 更新检查/下载成功率：**≥99.5%**
- Crash-free sessions：**≥99.0%**（有足够样本后收紧到 99.5%）
- 更新/发布：版本不一致、签名错误、SHA 不符 = 0 容忍
- 备份：**RPO ≤24h，RTO ≤2h**（初始目标；每月演练）
- P1 检测到告警：**≤5min**；P1 恢复：**≤60min**（单人运维的现实目标）

99.9%+ 需要双机/异地冗余、独立监控和更强的值班能力，作为后续目标，不在 Phase 1 承诺。

## 4. 实施阶段

### Phase 0：盘点与决策（0.5 天）

- 记录服务器 CPU/RAM/磁盘、Docker 可用空间、现有 Apache/PHP/MySQL 日志路径和现有 systemd/cron。
- 确定崩溃平台、告警渠道、外部监控主机、数据保留期限。
- 建 `docs/RUNBOOKS/` 骨架和 `docs/SLO.md`（初始值）。

### Phase 1：最小闭环（1–2 天）

- **App**：接入崩溃 SDK；release 使用 `1.00.xxx (versionCode)` 作为 release/dist；开启崩溃、ANR、启动耗时；`beforeSend` 去除 Cookie/Authorization/手机号/媒体 URL 的 query；debug 包加测试崩溃入口。**（已实现；DSN 配置后启用）**
  - `MMUSIC_SENTRY_DSN`（`~/.gradle/gradle.properties` 或 CI secret）提供 DSN；`CrashReporting` 清空 request/user/breadcrumbs；Sentry auto-init 已在 manifest 关闭。
  - Debug 测试崩溃：`adb shell am start -n cn.mmusic.app.debug/cn.mmusic.app.MainActivity --ez sentry_test_crash true`。
- **服务端**：在外部主机部署 Uptime Kuma；监控 9443 的 4 个媒体 API（带 VIP/低组边界）、7443 登录页、8443 更新 APK、3443 电台；5xx/超时/证书到期告警。
- **备份**：每日 `mysqldump` 7443/9443 库 + 配置/证书/上传目录；`restic` 到异地；写恢复命令。
- **验收**：
  - 触发 debug 崩溃，5 分钟内平台看到堆栈、版本、设备；
  - 停一个 API 路由后 5 分钟内收到告警；恢复后告警闭环；
  - 从备份恢复到新的测试库，行数/关键表核对一致；记录 RPO/RTO。

### Phase 2：指标、日志、SLO（2–3 天）

- Prometheus + blackbox + node/apache/mysqld exporter + Grafana + Alertmanager。
- Loki + Alloy 接 Apache/PHP/MySQL 慢日志；日志保留策略；PII 过滤。
- 建 SLO 面板：API 可用率/延迟/5xx、更新下载成功、崩溃率、磁盘/内存/DB 连接。
- 把 Uptime Kuma 的外部探测与 Prometheus 指标统一到同一告警渠道。
- 验收：模拟 5xx、延迟、磁盘满、证书临近到期，告警均能到达；SLO 面板能按 30 天窗口计算。

### Phase 3：压测、灰度、回滚、事故响应（2–3 天）

- k6 基线/soak：4 个媒体 API、评论读、登录、APK 更新；记录吞吐、p95、错误率、CPU/内存/DB 连接；在 staging 或经批准的低峰时段执行。
- 灰度：
  - 第一阶段：内部测试机私有包 → 24h → 公开；已有流程固定成脚本；
  - 第二阶段：App 增加 stable/beta 通道（JSON 清单加 versionCode/channel），beta 先收包，24–72h 后 promote；
  - 不做按设备百分比，直到有足够流量和通道能力。
- 回滚：
  - 服务器：Api.php/DB 备份 + 回滚命令；网关/guard 的启停开关；
  - App：记录“Android 不支持降级”，用更高 versionCode 的前向修复包；保留上一版 APK/sha 和 Release；
  - 发布清单含 `versionName/versionCode/sha/commit/previous`。
- 事故响应：定义 P1/P2/P3、告警到人、恢复优先、24h 内复盘；先做一次桌面演练 + 一次真实告警演练。
- 验收：压测报告、至少一次测试通道 promote、至少一次回滚演练、一次 P1 桌面演练。

## 5. 代码与文件落点

- App：`app/src/main/java/.../data/update/UpdateChecker.kt`（通道/versionCode）、新增 crash/analytics 初始化；`AppScope`/`MainActivity` 初始化；`docs/DESIGN.md` 更新。
- 本地/CI：`scripts/`（release manifest、backup/restore 检查、smoke、rollback runbook）；`.github/workflows/` 增加静态/契约检查。
- 服务器侧（用户执行）：`/opt/observability/` 或专用主机上的 Docker Compose；Apache/PHP 日志接入；MySQL 备份用户；告警 webhook。
- 文档：`docs/DESIGN-OPS.md`、`docs/SLO.md`、`docs/RUNBOOKS/*`、事故模板 `INCIDENT_TEMPLATE.md`。

## 6. 待决策（**历史记录**：1/2/4/5 已由 D-154..D-159 决定——GlitchTip 自建 + 邮件告警 + App 上报按 DSN/开关；仅第 3 项 Uptime 是否重启仍暂停，未决）

1. 崩溃平台：GlitchTip 自建（推荐，自托管）还是 Firebase Crashlytics（省运维，数据到 Google）？
2. 告警渠道：Bark / 飞书 / 企业微信 / 邮件？是否有可用的 webhook？
3. 监控主机：是否有第二台常在线主机（或云主机）放 Uptime Kuma？Prometheus/Grafana/GlitchTip 是否允许跑在 `192.0.2.5`？
4. 服务器剩余 RAM/磁盘和 Docker 使用限制；是否接受新增容器网络（要避开 2026-12-19 那类 iptables 快照问题）？
5. App 崩溃上报是否允许默认开启（还是设置中可关闭）？

## 7. 建议的第一刀

先做 **Phase 1 的最小闭环**：崩溃上报 + 外部可用性告警 + 自动备份/一次恢复演练。  
这三件事能最快把“出问题靠用户发现/数据靠人工备份”变成“5 分钟内知道、24 小时内可恢复”。灰度/回滚/完整 SLO 面板在 Phase 2–3 做，不需要一开始就上整套 Prometheus/Grafana。
