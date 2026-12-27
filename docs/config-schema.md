# config.json 配置说明（v1）

> 给「搭建者」用：改这个文件就能把 mMusic 配成你自己的播放系统，不用改代码。
> 生效优先级：**内置默认 < `config.json` < App 内「设置」页的覆盖项**（只覆盖你手动改过的键）。
> 文件位置：App 专属目录 `files/config.json`（在「设置 → 高级配置（JSON 导入/导出）」能看到路径）；
> 也可以从那里「导入配置 / 导出配置」（系统文件选择器）。
> **普通用户不需要改 JSON**：0.9.374 起常用项已有设置页表单（每项显示当前/默认/来源，可单项恢复）；本文件仍保留给批量部署、迁移、数据源插件等高级场景。
> 代码实现：`app/src/main/java/cn/mmusic/app/data/config/PlaybackConfig.kt`、`AppConfig.kt`。

## 最小可用配置（不写也能跑）

```json
{
  "version": 1,
  "site": { "movie": { "baseUrl": "https://your-maccms.example" } },
  "music": { "apiBase": "https://your-netease-api.example" }
}
```

其它键全部有默认值；没有配置文件时用内置默认（当前指向作者的服务地址）。

## 字段

| 键 | 类型 | 默认 | 说明 |
|---|---|---|---|
| `version` | int | `1` | 只支持 1；以后升级会保持向后兼容 |
| `site.movie.baseUrl` | string | 内置 | Maccms 站点根地址（影视/登录/搜索/演员都走它） |
| `site.movie.referer` | bool | `true` | 播放请求是否带 Referer（部分 CDN 防盗链必需）；R-626/R-627 起仅高级配置（展开区表单或 config.json） |
| `site.danmaku.baseUrl` | string | `""` | 弹幕站点；留空 = 跟随影视站点 |
| `site.zjia.baseUrl` | string | `https://mv.6deng.cn:9443` | Z家站点根地址（目录/评论/弹幕/封面/媒体文件都走它）；R-626/R-627 起仅高级配置（展开区表单或 config.json） |
| `site.zjia.danmakuBaseUrl` | string | `""` | Z家弹幕站点；留空 = 跟随 Z家站点；R-626/R-627 起仅高级配置（展开区表单或 config.json） |
| `site.updateUrl` | string | 内置 | **R-625 起忽略**（更新源固定为 update.json 私服优先→GitHub 兜底）；字段保留解析兼容 |
| `music.apiBase` | string | `https://mv.6deng.cn:21216` | 网易云 API 根地址（R-630 内置默认）；旧 ApiConfig（首次引导/高级设置里的音乐 API 服务器按钮）值优先，config.json 的 music.apiBase 兜底（R-627 恢复原优先级）。启用 netease 插件的库浏览路径另有插件优先（高级） |
| `modules` | string[] | `["music","movie"]` | **预留（当前版本只会读入，不改变界面/功能）**；不提供普通表单，仅高级 JSON。不要把它当成立即可用的开关 |
| `defaults.autoSource` | bool | `true` | 源失效自动换下一个；设置页『自动换源』 |
| `defaults.autoQuality` | bool | `true` | **预留（当前版本未消费，不产生行为）**；仅高级 JSON |
| `defaults.continuousPlayback` | bool | `true` | **连续播放**（0.9.365 起唯一开关）：开=音乐队列自动下一首/电台、MV 自动下一支、影视自动下一集、音乐列表续播、影视续播、冷启动恢复；关=播完当前就停、不自动续播（「播放全部/电台/继续观看/历史」仍连续）。设置页「播放 → 连续播放」覆盖它 |
| ~~`defaults.autoNext`~~ / ~~`defaults.resume`~~ | bool | — | **已废弃**：仍可读入并从两者推导 `continuousPlayback`（`autoNext && resume`）；写了新键时以新键为准；导出不再写出 |
| ~~`defaults.skipIntro`~~ | bool | — | **已废弃**：片头片尾改为在播放页设置秒数（按模块存，秒数 > 0 即生效，无全局开关） |
| `defaults.retry` | int 0~5 | `2` | 失败重试次数；设置页『重试次数』 |
| `defaults.speed` | double 0.5~2.0 | `1.0` | 默认倍速；设置页『默认倍速』。只在设备还没保存过倍速时使用，播放页保存过的倍速优先 |
| `theme` | string | `"default"` | 当前皮肤 id：内置 `default`（默认）/ `warm`（暖色）/ `midnight`（深蓝），或 `.mmskin` 皮肤包 id（`files/skinpacks/<id>/`）；找不到包/名字写错自动回退 `default`。不再接受独立 `files/skin.json` 的 id |
| `plugins` | object[] | `[]` | 插件（v1 只做数据源 `type=source`，见下节）；**开发者高级 JSON**，设置页只展示当前插件；坏插件只警告、自动忽略 |
| `cache.enabled` | bool | `true` | 视频磁盘缓存开关；设置页『启用视频缓存』 |
| `cache.maxMb` | int 0~4096 | `128` | 视频缓存上限（MB）；`0` = 不缓存；设置页『缓存上限』（预设 0/64/128/256/512/1024，其他值走高级 JSON）；上限变更在下次启动/缓存重建后生效 |

## 插件（阶段 7；v1 只做 SourceAdapter）

```json
{
  "plugins": [
    { "id": "my-maccms", "type": "source", "enabled": true,
      "params": { "adapter": "maccms", "baseUrl": "https://my-maccms.example" } },
    { "id": "my-netease", "type": "source", "enabled": true,
      "params": { "adapter": "netease", "apiBase": "https://my-netease-api.example" } }
  ]
}
```

| 键 | 说明 |
|---|---|
| `id` | 唯一名字（重复时只保留第一个，并给警告） |
| `type` | 目前只支持 `source`（数据源适配器）；其它类型警告并忽略 |
| `enabled` | `false` = 停用该适配器（回退内置站点/API 配置） |
| `params.adapter` | 内置适配器 id：`maccms`（影视）/ `netease`（音乐）/ `mv`（音乐侧 MV） |
| `params.baseUrl` | 该适配器的根地址（`api` 类接口也可写 `apiBase`）；必须是 https（R-615；http 校验失败） |

规则（都是可验证的）：

- **插件地址优先**：启用的 `maccms` 插件给了 `baseUrl` → 影视站点用它；否则用 `site.movie.baseUrl`；
  音乐同理：启用的 `netease` 插件给了地址 → 优先，其次 `music.apiBase`，再其次 App 内设置页填的 API 地址。
- **失败隔离**：适配器抛错/超时/地址未配置 → 变成「人话 + 一个动作」的失败（网络不好/这个数据源暂时用不了），不崩、不影响其它适配器与播放核心。
- **不做动态加载代码**：适配器随 App 编译，配置只能启用/停用/改地址。
- 该适配器以后用于「车机浏览」的数据来源（阶段 9）。

## 校验规则（不崩、给人话）

- JSON 语法错误 → 整份配置不生效，用内置默认；界面提示「不是合法 JSON（第 N 行附近）」。
- 类型错误（如 `retry` 写成文字）→ 整份回落默认，提示「配置项类型不对」。
- 值非法（URL 不是 https://、`retry` 超范围、未知模块）→ 该字段回落默认，提示字段路径。旧 http 根地址运行时自动升为 https，不降级。
- 插件问题（未知 adapter、type 不是 source、id 重复、地址不合法、未知键）→ **只警告**，坏插件被忽略，不影响内置路径。
- **未知键**：只警告、不阻止加载（方便以后升级配置）。
- 校验通过前不会写入文件：导入失败时原配置保持不变。

## 模板

`docs/config-templates/`：

| 文件 | 场景 |
|---|---|
| `minimal.json` | 只改两个地址的最小配置 |
| `music-only.json` | 只要音乐 |
| `movie-only.json` | 只要影视 |
| `music-movie.json` | 音乐 + 影视（默认形态） |
| `plugins.json` | 用插件给影视/音乐换源（阶段 7 示例） |

用法：改 `baseUrl` / `apiBase` → 在「设置 → 配置文件 → 导入配置」选中该文件。

## 设置页表单（0.9.374 / R-440，普通用户默认入口）

- 「设置」页由上到下：外观、播放（连续播放 / 自动换源 / 重试次数 / 默认倍速）、缓存与诊断、关于与更新、**高级配置（JSON 导入/导出）**（默认收起，点「展开」）。R-627 起「数据源与接口」整段移入「高级配置（数据源与接口 / JSON 导入导出）」展开区（默认收起），普通设置不展示；site.* / music.apiBase / plugins 也可在 config.json 编辑。
- 每项显示「当前：… · 默认：… · 来源：…」（来源=内置默认 / config.json / 设置页 / 插件），改过的项可单独「恢复默认」（只清设置页覆盖，config.json 与内置默认不动）。
- 「配置文件（config.json）」已改名为「高级配置（JSON 导入/导出）」，并写明用途：批量部署、迁移、数据源插件等高级场景；日常设置不用碰 JSON。
- 插件 `plugins` 与预留项 `autoQuality` / `modules` 不提供普通表单（避免假开关）；`defaults.autoQuality`、`modules` 目前只读入、不产生行为。

## 覆盖项（设置页）

设置页只写你改过的值（存 `mmusic_overrides`），可一键「清除设置页覆盖」回到 `config.json` / 内置默认；
「删除配置文件」会删掉 `files/config.json`。导出的配置是**当前生效值**（含覆盖项）。

## 皮肤（`.mmskin` 皮肤包，0.9.378 起；0.9.388 当前）

皮肤不再写在 `files/skin.json`。当前模型：

- 内置 `default` / `warm` / `midnight` 只读；长者模式 `system-elder` 是系统预设，盖过所有皮肤包。
- 我的皮肤是 `.mmskin` 包，存放在 `files/skinpacks/<id>/`，可多包并存；`config.json` 的 `theme` 和设置页只保存当前包的 **id**。
- 包内可带 `skin.json`（颜色 20 角色 + 版式 tokens）以及 logo/开屏/亮暗背景/字体/32 图标槽位；格式、校验和限制见 `docs/skinpack-schema.md`。
- 在 App 内走「设置 → 我的皮肤」统一编辑器新建/编辑；内置皮肤可复制为我的皮肤；同 id 导入更新，当前包被删/找不到时回退 `default`。
- **0.9.384 已删除**旧独立 `files/skin.json` 的读取/编辑/新建/删除/转换、旧 JSON 导入导出、`SkinStore` 和 `custom` 保留 id 的规则；旧文件留在磁盘但不再读取，不迁移、不兼容。
- 旧字段说明仅作包内 `skin.json` 参考：`docs/skin-schema.md`；早期单文件操作已不存在。

