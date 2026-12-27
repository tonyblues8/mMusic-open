# 听书起始主界面与 m.ximalaya.com 数据接口（R-470 调研 + 0.9.396 落地，2026-12-18）
> 本模块设计状态（当前发布状态见 `docs/DOC-INDEX.md`）：0.9.396–0.9.410 已落地；0.10.000 完整发布（0.9.416 实现；无听书首页改动，影视广告过滤在影视模块）。

> 调研环境：匿名，移动 UA，出口美国 Ashburn；所有接口 HTTP 200。未调用 zspcms PHP/Node、`/mobile/audio`、`/mobile/api`。
> 结论：`https://m.ximalaya.com/` 是 React SSR 外壳，HTML `__INITIAL_STATE__` 只有 award；首页数据全部由客户端 XHR 拼出。没有单一“整页布局”接口，区块标题是前端硬编码。
> 落地：0.9.396 已发布，采用 mbanner + getRecommend + 分类专辑（无 categoryId）+ queryIndexTabContent；顶部 5 图标，继续听保留；分类/频道拆独立路由；限时免费/今日热点/播客推荐留待后续。0.9.398 保留本页数据/布局，只把顶部“收藏”入口图标统一为心形 FavoriteBorder（R-487）。0.9.408 增加下拉刷新、所有栏目「更多」及分类定位/新人必听更多页（R-516，§4）；0.9.409 修复分类页数据源（R-517，§5）。

## 1. 首页实际请求

- 页面 HTML 只有 `window.__INITIAL_STATE__={"award":{...},"__store__":{},"serverCurrentRouter":"/"}`。
- 首页 chunk `https://s1.xmcdn.com/yx/ximalaya-mobile-resource/last/dist/scripts/352704.js` 的 `getInitialProps`：
  - `queryIndexTabContent?moduleKey=tuijian` + `/revision/category/v2/albums?pageNum=1&pageSize=6&sort=1` + `mbanner`
  - `/web-site/main/page`
  - `/podcast-channel-web/api/v2/feed/getTrackFeed?categoryId=1&ts=<now>`
- 当前页面**不用** `moduleRankDatas`、`focusImages` 为空；区块标题由 JS 硬编码。
- 当前快捷入口也是 JS 硬编码为 排行榜/分类/电台，且会覆盖接口 `tomatoes`；不能作为我们 5 个图标的配置源。

## 2. 可用端点（基址 `https://m.ximalaya.com`，除注明外均 GET、无需登录/签名、需移动 UA）

| 用途 | 端点与参数 | 关键字段 | 备注 |
|---|---|---|---|
| 首页轮播 | `https://m.ximalaya.com/web-config/api/jc/queryAllData?app=web&group=www-revision&key=mbanner` | `data[0].data[]`: `longTitle`,`coverPath`,`url`,`iting` | `url` 有 `/album/`、外链、纯数字 App 链接，无 contentType |
| 推荐卡片 | `/revision/explore/v2/getRecommend?useCache=true` | `data.cards[]`: `title`,`name`,`moreUrl`,`albumList[]` | 卡片内 `albumId`,`albumTitle`,`albumCoverPath`,`albumUserNickName`,`albumPlayCount`,`albumTrackCount`,`isPaid` |
| 新人必听 | `/revision/category/v2/albums?pageNum=1&pageSize=6&sort=1`（不传 categoryId） | `data.albums[]`: 同现有分类专辑 | 与现有 `categoryAlbums()` 同端点；现有方法需支持 categoryId 为空 |
| 分类榜/热门专辑 | `/m-revision/page/index/queryIndexTabContent?moduleKey=tuijian` | `data.moduleContent.moduleRankDatas[]`：`title`,`rankId`,`moreLink`,`rankingContentInfoList.rankModuleInfoList[].albumInfo` | 全量渲染、**不设上限**（8 组/45 张只是 2026-12-18 调研快照，不参与验收；验收=每组渲染条数==响应条数）；`albumInfo` 嵌套 `cover`/`title`/`id`，播放量在 `statCountInfo.playCount`，主播在 `anchorInfo.nickname`；无需 xm-sign |
| 分类 tab 内容 | `/m-revision/page/index/queryIndexTabContent?moduleKey=youshengshu` 等 | 同上 | 可复用作分类页/榜单 |
| 快速入口配置 | 同上响应 `tomatoes[]` | `name`,`img`,`link`,`order` | 仅 3 项，不是 5 个图标；不直接采用 |
| 分类树 | `/m-revision/page/category/queryCategoriesV2` | `title`,`id`,`subCategories`,`metadataValues` | 当前 `/channel` 页用；与现有 `allCategoryInfo` 不同 |
| 空 feed | `/m-revision/page/index/queryCategoryFeed?moduleKey=` | `materials=[]` | 10 个 key 全空，不用 |
| 频道 | `www.ximalaya.com/revision/metadata/v2/group/all?includeChannels=true` 等 | 现有字段 | 现有 `channelGroups` 可加 includeChannels；常规 `group/all` 已够 |
| 搜索热词 | `www.ximalaya.com/revision/hotSearchKey?size=6` | `data.result.list[]` | 可选 |
| 限时免费/今日热点 | `/web-site/main/page`（`code=0`） | `limitedFreeAlbum.limitedTimeFreeAlbums[]` / `hotTrack.hotTracks[]` | 声音级；第二批 |
| 播客推荐 | `/podcast-channel-web/api/v2/feed/getTrackFeed?categoryId=1&ts=<ms>` | `feedList[].trackId/albumId/trackTitle/coverPath/nickname` | `ts` 必填，否则 ret=2；第二批 |

样本（截断）：
```json
// getRecommend
{"ret":200,"data":{"cards":[{"categoryId":3,"title":"有声书","name":"youshengshu","moreUrl":"/youshengshu","albumList":[{"albumId":72827103,"albumTitle":"最强强者混都市...","albumCoverPath":"storages/...jpg","albumUserNickName":"林然223","albumPlayCount":9599280,"albumTrackCount":638,"isPaid":false}]}]}}
// queryIndexTabContent?moduleKey=tuijian
{"ret":0,"data":{"moduleContent":{"tomatoes":[{"img":"...","name":"排行榜","link":"/top/","order":1}],"moduleRankDatas":[{"title":"有声书","rankId":48,"moreLink":"/youshengshu/","rankingContentInfoList":{"title":"有声书热播榜","rankModuleInfoList":[{"albumInfo":{"id":47517749,"cover":"storages/...jpeg","title":"大奉打更人..."},"statCountInfo":{"playCount":11402677831,"trackCount":1754},"anchorInfo":{"nickname":"头陀渊讲故事"}}]}}]}}}
```
- 图片多为相对路径：`albumCoverPath`/`cover` 加 `https://imagev2.xmcdn.com/`；`main/page` 已是完整 URL。
- `focusImages` 恒为空，轮播只用 `mbanner`；没有“猜你喜欢”首页接口；`queryCategoryFeed` 已无数据。

## 3. R-470 首版实现（0.9.396 已落地）

1. 新起始页 `ListenHomeScreen`：
   - 顶部：标题 + 一行 **6 个**图标入口：**电台（0.9.407 起）、分类、频道、搜索听书、排行榜、收藏**（点击分别进 `onOpenGlobalRadio`、专用分类页、现有频道页、搜索、排行榜、我的听书）。
   - 继续听卡片保留在起始页顶部（有历史时显示）。
   - 轮播 Banner（`mbanner`）。
   - 推荐卡片（`getRecommend`，每卡片标题 + 横向专辑）。
   - 分类榜/热门专辑（`queryIndexTabContent?moduleKey=tuijian`，8 组）。
   - 新人必听（现有 `categoryAlbums` 不传 categoryId）。
2. 分类不再作为起始页内模式 Tab：新增 `ListenCategoryScreen`（原分类模式的分类 tab + 排序 + 专辑网格），路由从分类图标进入；频道、搜索、排行榜、收藏沿用现有页面。
3. 不采用 `tomatoes` 作为 5 图标配置：其仅 3 项且不含频道/搜索/收藏。
4. 首版暂不接限时免费/今日热点/播客推荐（声音级数据，播放链路需额外构造对象），后续再开。
5. 所有专辑点击复用 `ListenAlbumScreen`；不调用旧 PHP/Node 服务。

## 4. R-516（0.9.408）：听书首页下拉刷新 + 栏目「更多」

- 页面：`ListenHomeScreen` 顶部标题栏固定；`LazyColumn` 外包公共 `RefreshContainer`；`onRefresh` 在非加载态设置 `refreshing=true` 并 `reloadKey++`，重新并发请求 mbanner/getRecommend/新人必听/分类榜；刷新结束 `refreshing=false`。
- 失败保护（`ListenHomeScreen.kt:113-172`）：`onRefresh` 仅在 `!loading` 时 `refreshing=true; reloadKey++`；4 个请求并行，全部失败才置 `error`（取第一个异常 message，空则「听书首页加载失败」）；4 区全空且无 error → `error="暂无听书推荐内容"`；刷新失败/空结果 `existingHome != null` 时**保留旧 home**，只有首次加载失败（`existingHome==null`）才 `home=null` 显示错误框；结束 `loading=false; refreshing=false`。
- 栏目标题：推荐卡片、新人必听、分类榜统一使用公共 `SectionTitle`，右侧固定「更多」，不再自写标题 Text。
- 「更多」目标：
  - getRecommend 卡片：`categoryId` + `name`（fallback `moreUrl`）→ `Route.ListenCategoryAt` → `ListenCategoryScreen(initialCategoryId, initialCategoryCode)` 定位对应分类。
  - 分类榜：`rankingContentInfoList.categoryCode`（fallback `moreLink`）→ 同一分类路由；`ListenCategory` 解析新增 `pinyin/code`。
  - 新人必听：`Route.ListenNewAlbums` → 新增 `ListenNewAlbumsScreen`，复用 AppTopBar/PagedGridContainer，调用 `newAlbums(page,limit,sort=1)` 分页。
- 保留：顶部电台/分类/频道/搜索/排行/收藏入口；继续听卡片；原专辑点击链路；分类页原有 tab/排序/分页。新页面不新增播放器/媒体会话。
- 证据：`projects/mMusic/test-report/0.9.408/`（下拉刷新指示、栏目「更多」、分类定位、新人必听列表）；JVM 230/0/6（43 类）、静态 UI 契约 108/108。


## 5. R-517（0.9.409）：分类页数据源修复

- 分类页不再使用旧 `allCategoryInfo`（28 个分类中 18 个 `category/v2/albums` total=0）；改用当前 `/revision/category/v2/allCategory`（18 个分类全部有专辑）。
- 首页 getRecommend 仍返回旧分类（头条 id1 等）和旧榜单（人文/情感/IT科技）；分类页合并首页卡片和榜单引用的旧分类，旧分类无 category albums 时用 `indexModuleKey` 走 `queryIndexTabContent` 模块取 45 张。
- 合并顺序：首页卡片（有声书、相声评书、儿童、头条、娱乐）→ 当前分类树其余按 orderNum → 榜单旧分类；旧分类隐藏不适合的排序筛选；18 个完全无数据的旧分类不再展示。
- 结果 22 个 tab 全部有内容；首页头条「更多」、榜单人文/情感/IT科技「更多」可定位。无新增播放器/媒体会话。
- 证据：`projects/mMusic/test-report/TEST_REPORT_2026-12-20-0.9.409-CATEGORY-SOURCE.md`、`test-report/0.9.409/`；JVM 231/0/6（43 类）、静态 114/114。


## 6. R-518（0.9.410）：分类页收费/免费/VIP 过滤

- 分类页通过 `queryCategoryPage` 读取 `categoryMetaDatas`：132「是否付费」（2721 付费/2722 免费）、249「会员畅听」（5 个会员子类型）。
- UI 在排序条下新增「收费：全部/收费/免费」和「VIP：全部/会员有声书/会员有声小说/会员畅销书/会员专栏/会员广播剧」；没有对应元数据的分类不显示。
- 任一过滤生效后改用 `queryCategoryAlbumsByPage?categoryCode=...&metas=<rowId>_<valueId>` 分页（无过滤仍走原 category/v2/albums）；sort 1/2/3 映射为新端点 0/1/2；分类切换重置过滤。
- VIP 没有单一聚合参数，按官方 5 类展示，不做客户端假过滤/当前页过滤。
- 证据：`projects/mMusic/test-report/TEST_REPORT_2026-12-20-0.9.410-CATEGORY-FILTERS.md`、`test-report/0.9.410/`；JVM 233/0/6（43 类）、静态 120/120。
