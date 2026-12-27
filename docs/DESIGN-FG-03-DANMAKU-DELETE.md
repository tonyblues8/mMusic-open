# FG-03 影视弹幕删除/权限最小方案设计

> 需求：R-548（含 R-600/R-601，1.00.020）。状态：**已完成（已发布；当前 1.00.020）**。

## 1. 功能设计

- 播放页弹幕面板新增“我的弹幕”区：**R-601 起 = 整集**里 `isMine=true` 的弹幕（不是 ±30s 窗口内）；`loadMyDanmaku(episode)` 按 `after_id` 翻完 `limit=200` 的页（`nextDanmakuCursor` 终止），`ownDanmakuOf` 筛 `isMine` 去重按 timeMs 排序；打开面板/换集/发送/删除后刷新；列表 `heightIn(max=160dp)`；非空才显示标题；提供“删除”按钮。
- 删除仅本人可操作；游客/未登录只读；不提供管理员后台、举报、编辑、批量删除。
- 删除后从当前 UI `danmakuList/danmakuById` 移除并 Toast「已删除」，服务端 `status=0` 软删并更新 manifest；**R-600 起同时清本地离线兜底**：`DanmakuStore.remove(vodId, episode, id)`（zjia 用 `stableId(zjUrl)`/episode 0，普通影视用 `item.id`/episodeIndex）；离线/重启后不再重现；删除失败保留条目。

## 2. 技术架构

- 服务端：
  - `danmaku_list` 返回增加 `is_mine`（比较当前 session user；不暴露他人 user_id）。
  - 新增 `POST /index.php/user/danmaku_delete`：登录校验、读 `danmaku_id`、校验 `user_id`、软删、原子更新 `danmaku_manifest`。
- App：
  - `DanmakuMessage` 增加 `isMine`；`DanmakuRepository.delete(danmakuId)`；`DanmakuStore` 兼容新字段。
  - `MoviePlayerScreen` 弹幕 sheet 增加“我的弹幕”列表；R-601 `loadMyDanmaku` 整集翻页（`nextDanmakuCursor`），R-600 删除成功后 `DanmakuStore.remove(...)`；失败 Toast。
  - `DanmakuStore` 抽 `write(...)`，新增 `remove(context, vodId, episode, id)`；`DanmakuStore` 只在网络失败且窗口为空时作兜底读取。
  - 纯逻辑 `ownDanmakuOf` / `nextDanmakuCursor` 在 `data/movie/DanmakuStore.kt`，JVM `DanmakuOwnTest` 4 条覆盖。
- 不改数据库结构；沿用已有 `user_id/status` 和 manifest。

## 3. 数据设计

- 已有 `mac_danmaku(user_id, vod_id, episode, status)` 与 `mac_danmaku_manifest`，无需迁移。
- 删除用 `status=0`；`cn`/version 原子更新；历史测试弹幕 `R526-test-danmaku` 可由本人删除。
- `is_mine` 服务端计算；本地 `DanmakuStore` 仅作网络失败兜底，不把本地条目假装成服务端可删条目。

## 4. 测试

- 服务端 curl/DB：本人删除成功；他人删除拒绝；未登录拒绝；manifest 版本/计数变化；重复删除幂等；失败分支 `HTTP n` / 服务端 msg / 空则「删除失败」/ 网络错误，Toast 后条目保留。
- App 设备：我的弹幕出现（含窗口外、整集范围的我的弹幕）；删除后不再显示；离线/重启不重现；失败分支；游客无删除；不回归弹幕发送/时间窗/锁屏。
- JVM：`DanmakuOwnTest` 4 条（isMine 过滤/去重/排序；整页继续、短页停、游标不前进停）。
- 数据清理：删除 `R526-test-danmaku` 并查库确认无残留。

## 5. 非目标

- 不做完整弹幕审核后台、举报/屏蔽、管理员删除 UI；
- 不做弹幕编辑/撤回历史；
- 不改变弹幕列表的公开读取与时间窗协议（只增 `is_mine`）。
