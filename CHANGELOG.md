# 更新日志

本文件格式遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，
版本号遵循[语义化版本](https://semver.org/lang/zh-CN/)。

## [5.30.1] — 2027-01-01

### 修复与优化

- **修复 Game Bar 主页严重对比度事故并优化小窗 UI 质感**：
  - 修复橡木主题下「生电辅助」未开启/跳转行、键位速查、未选中筛选胶囊与组件库条目误用深咖啡色 `sectionCardBg` 搭配羊皮纸深棕字 `sheetText` 导致的**深底深字几乎不可读**问题，改用适配浅羊皮纸/暗石板内页的专用 `sheetCardBg` 与柔化细边框（保留设置页/键位页/自动逃逸页原深色卡片样式不受影响）；
  - 「生电辅助」重构为清爽轻量开关胶囊与筛选芯片：去掉刺眼大面积亮绿框套娃，普通“关”态改为中性灰棕/石板色（不再用红色伪装关闭态，避免误解为报错或删除）；
  - 「浮空放置」改为单行紧凑步进器（`[-]` `3.0格` `[+]` + `开/关`），收紧行高让全部 9 项与底部「打开生电辅助完整设置…」按钮不再被半截裁切；
  - 「快捷指令」最后一行出现单个孤儿按钮时自动拉满整行宽度，消除左侧单独占半边的尴尬留白。

## [5.30.0] — 2027-01-01

### 优化与新增

- **路径点收藏分组改为主页独立并行小窗显示**：
  - 在经典「路径点」页点击分组标题星标收藏多个分组后，回到 Game Bar 主页会**自动为每个收藏分组生成独立的浮动小窗口**（不再挤在一个窗口里），各自使用分组真实颜色标识，支持分别拖动、1:1 丝滑缩放、折叠与宽度自适应多列；
  - 新收藏的分组自动在画布中央留白区智能避让排布，按组内路径点数量自适应初始高度；
  - 在主页取消收藏或点分组小窗 `×` 会同步取消收藏并隐藏该小窗；路径点页删除分组时自动清理残留窗口；
  - 有独立并行分组小窗时自动隐藏旧的单框汇总「路径点总览」（避免重复显示），仍可在「组件」库随时手动开启。

## [5.29.0] — 2027-01-01

### 调整与新增

- **路径点分组收藏迁移至「路径点」管理页，并与 Game Bar 主页实时联动**：
  - 在经典「路径点」页每个分组标题栏右侧新增 **「收藏到主页」星标按钮**（金星 = 已收藏，点击不触发折叠或拖动），右键菜单同步新增 **「收藏到主页 / 取消收藏到主页」**；
  - Game Bar 主页的「路径点」小窗**仅展示在「路径点」页收藏的分组**（未收藏时显示清晰引导及「去路径点页收藏分组」按钮）；
  - 返回主页时自动从磁盘同步最新收藏分组，无需重开游戏；小组件库中的分组列表同步以金星标识收藏状态并支持快捷切换。

## [5.28.0] — 2027-01-01

### 优化与新增

- **Game Bar 主页完整适配「橡木 / 深板岩」双套方块材质主题**：
  - 顶栏、浮动小窗标题栏、窗口内页（羊皮纸 / 暗石板）、按钮与双态宝石开关全面接入 `BlockThemeRenderer` 与 `VanillaStyle.drawSlotText`；
  - 顶栏新增一键主题切换按钮（`橡木` / `深板岩`），可实时切换对比两种视觉风格。
- **彻底修复拖动/缩放小窗口卡顿问题**：
  - 移除拖动过程中的实时 12px 跳格吸附，改为 1:1 丝滑跟随鼠标（旧版配置 `schemaVersion < 2` 自动迁移关闭跳格）；
  - 开启「松手吸附」时拖动中仅绘制吸附虚框预览，松手时轻柔对齐；
  - 顶栏布局改为脏标记 + 分钟变化缓存，消除每帧重复计算与分配。
- **明确「收藏」机制与作用**：
  - 顶栏按竖向分隔线分为左侧「收藏区」（带金点标识）与右侧「普通功能区」；
  - 小组件库分为「已收藏（固定在顶栏左侧）」与「更多功能小组件」两大分区；
  - 编辑坞新增「仅看收藏」一键预设按钮，瞬间隐藏未收藏窗口。
- **路径点支持多选多个分组同显 + 单项星标收藏**：
  - 分组筛选胶囊改为多选开关，可同时勾选多个分组并各自带分组标题条与数量同屏展示；
  - 每条路径点行尾新增星标按钮，可单独收藏常用路径点（持久化至 `gamebar_layout.json`）；
  - 新增「收藏路径点（星标）」独立主页小窗及「星标 N」快速筛选胶囊。
- **生电辅助等小组件随窗口尺寸自动展开**：
  - 拉高「生电辅助」小窗（内区高度 ≥ 168px）后自动展开全部 9 项功能详情卡片（含掉落物/船/矿车子开关、填充/线框切换、浮空放置 `±0.5` 格距离调节、方块透视/容器调试/仓库查物/自定义命令实时状态与快捷入口）；
  - 「自动逃逸」与「容器调试」拉大后同步自动展示命令详情与 Pos1/Pos2 坐标。

## [5.27.0] — 2027-01-01

### 新增

- **全新 Xbox Game Bar 风格模组主页与自由排版小窗口系统**：
  - **顶部悬浮功能栏**：整合「主页」徽标、实时时钟、全部 12 项小功能快捷启动按钮（激活态底部高亮指示条、收藏优先排序）、小组件库抽屉、编辑模式、位置锁定、设置与关闭；
  - **自由拖动与缩放浮动小窗**：主页画布支持像电脑小窗口一样拖动标题栏移动、拖右/下边缘与右下角自由缩放、折叠/隐藏、滚轮滚动与 Z-order 置顶，并持久化至 `config/toolsmod/gamebar_layout.json`；
  - **内置 12 个真实可交互小组件**：路径点（含分组筛选胶囊、一键传送与新建）、快捷指令（末影箱/Back/自定义命令）、生电辅助实时开关、容器调试进度条与设点、自动逃逸开关、方块透视、仓库查物、标记区、时装衣柜、快捷标点、表情托盘与键位速查；
  - **路径点分组独立小窗与收藏管理**：在「组件」抽屉中可为任意功能点星收藏（优先显示在顶栏），也可将任意路径点分组单独固定为主页浮动小窗；
  - **编辑模式与默认驾驶舱布局**：提供对齐网格参考线、网格吸附开关、面板透明度切换、整齐排布、全部展开与一键重置默认排版；首次默认采用左右停靠、中央留白看世界的驾驶舱布局；
  - **便捷入口与兼容**：新增 `V + H`（打开 Game Bar 主页）与 `/vmtools home` 命令；通用设置新增「默认打开 Game Bar 主页」（默认开启，按 `M` 直接体验新版主页，随时可切回或从顶栏/小窗跳转经典多栏路径点界面），经典路径点顶栏同步新增「主页」返回按钮。

## [5.26.0] — 2026-12-31

### 新增

- **同步 Gitee 最新模组更新并与本地 5.25.0 完整合并**：
  - **独立「标记区」模块（R3）**：支持单机模式无限存储，以及合作房间模式（创建/房间 ID+密码加入、成员共享、`/api/coop-rooms` 多端同步、支持绑定独立快捷键与橡木/深板岩双主题）；
  - **时装衣柜串号修复与网站外链（R4/R5）**：`WardrobeCollection` 归属键纳入 `boundUserId` 防止换绑串号，未绑定/未加载/关闭过滤时严格仅显示内置官方演示包；底部新增「我的衣柜 / 时装商店 / 去绑定」外链按钮（按 `apiBaseUrl` 动态推导）；刷新按钮同步重载本地时装包与云端收藏；
  - **路径点单分组导出与重名合并策略（R9）**：支持分组右键「导出此组」（`formatVersion=2`、`sortOrder`、保留 `autoConfirm`/`useCount`/`lastUsedAt`），导入兼容新旧格式并支持「跳过 / 覆盖 / 新建副本」策略；补充分组上下排序与批量移动数据层；
  - **全量透视/框体颜色自定义（R11）**：新增 `ColorValue` / `ColorSettings` 与「颜色设置」界面，覆盖标点类型色、文字底衬、边缘箭头、状态角标、路径点色等 34 项颜色键；
  - **多设备设置白名单同步（R10）**：新增 `SettingsSyncPolicy` / `SettingsSyncService` 与「设置同步」界面，按白名单同步显示偏好与开关（严格排除 token/密码/本机路径），支持 3 秒防抖、首次绑定防覆盖、409 冲突三选一及恢复上次备份；
  - **新手教程合并扩充至 16 步（R2）**：整合账号绑定、标记区、单分组导出、生电辅助与浮空放置、自动逃逸、颜色自定义、多设备设置同步与常见问题排查，完整适配橡木/深板岩双主题与快捷跳转按钮。

### 修复

- 合并冲突文件并统一 `MarkZoneScreen` / `TutorialScreen` / `WardrobeScreen` 至 `BlockThemeRenderer`（支持橡木与深板岩双主题）。
- `WaypointIO` 保留安全 `LocalDateTime` 解析、空名称/命令过滤及单分组导入导出增强。
- `EditWaypointScreen` 保留名称/命令非空、长度与非法字符校验。

## [5.25.0] — 2026-12-27

### 新增

- **容器调试标记升级为「摄像机位置定位（支持灵魂出窍）」+「多端云同步」**：
  - `设 Pos1 / 设 Pos2` 改为直接读取 `CameraCapture` 每帧渲染摄像机坐标并向下取整（相机未就绪时回退脚下坐标），原生支持 Freecam / 灵魂出窍飞到机器角落直接定位；
  - 新增两个可选内置快捷键：`设容器调试 Pos1（摄像机）` 与 `设容器调试 Pos2（摄像机）`（默认未绑定，可在统一设置页绑定，灵魂出窍时无需开界面即可设点）；
  - 新增 `ContainerDebugSyncClient`：复用 `PingAuthBridge`（时装/标点 JWT 与房间键），通过后端持久化接口 `/api/ping/rooms/{roomId}/container-debug` 实时同步选区范围（`scopeMode / Pos1 / Pos2`）与已完成进度，增量 op 提交避免多端互相覆盖；
  - 工作台与统一设置页新增「多端云同步」开关（默认开启，单机/离线自动回退本地持久化），并实时展示同步状态（`已同步 vN` / `同步中…` / `纯本地`）。
  - 补充 `ContainerDebugStateAndStoreTest` 对摄像机坐标取整与远端快照覆盖的单测。

## [5.24.1] — 2026-12-27

### 优化

- **重做「生电辅助」主界面为统一分组滚动大列表**：
  - 移除原先混合的三列窄卡片与底部挤成一排的纯文字按钮，按「透视与定位 / 物理与建造辅助 / 快捷指令」分组呈现为等宽卡片列表（支持滚轮浏览与 `enableScissor` 精准裁剪）；
  - 全部 9 项功能（物品/船/矿车透视、方块透视搜索、容器调试标记、仓库物品搜索、禁实体推动、禁流体推动、禁灵魂沙减速、浮空放置、自定义快捷命令）均配备左侧状态指示条、详细说明、实时状态/参数/快捷键/反作弊提示及右侧开关或直达按钮；
  - 容器调试标记卡片新增行内一键开关，不用进子页面也能快速开启或关闭透视框；放宽「掉落物 / 船·竹筏 / 矿车」子开关宽度解决文字拥挤。

## [5.24.0] — 2026-12-27

### 新增

- **生电辅助新增「容器调试标记」工作台（追踪大型机器中未完成/已完成的容器）**：
  - 在「生电辅助」快捷栏（`方块透视搜索` ｜ `容器调试标记` ｜ `仓库物品搜索`）及「方块透视搜索」工具栏均新增直达入口，支持在统一设置页绑定「打开容器调试标记」与「切换准星容器完成状态」快捷键；
  - 支持两种范围模式：**半径模式**（默认以玩家为中心 32 格，可调 8~128 格）与 **两点选区模式**（`设 Pos1` / `设 Pos2` 精确框选机器区域，世界中渲染天青蓝选区边框与单点角标）；
  - 内置 10 种常用生电调试容器预设芯片（**默认勾选合成器**，含漏斗、发射器、投掷器、箱子、陷阱箱、木桶、熔炉、高炉、烟熏炉），并支持从全部方块目录模糊搜索添加任意方块（含无 GUI 方块如中继器、比较器）；
  - 双模式状态切换：**关箱自动标完成**（默认开启，可一键开关；大箱子双格自动联动）+ **准星快捷键手动切换**（未完成 ↔ 已完成）；
  - 3D 穿墙透视高亮：未完成目标为醒目玫红框（`#F43F5E`），已完成目标为柔和翠绿细框（`#4ADE80`），支持 `全部 / 仅未完成 / 仅已完成` 过滤与 `填充+线框 / 仅线框` 样式切换，颜色与半径均可在统一设置页自定义；
  - 调试进度与选区按「世界 + 维度」隔离并原子持久化至 `config/toolsmod/container_debug.json`（下线重进不丢，单维度上限 4096 条），支持一键全标完成、重置本区与清空本维度记录；
  - 新增 `ContainerDebugStateAndStoreTest` 单元测试。

## [5.23.1] — 2026-12-27

### 修复

- **全量审查修复（仓库 / 时装渲染与资源）**：
  - 修复 `WarehouseContainerReporter` 过期 `pending` 导致的跨容器误报污染仓库数据库问题（缩短 TTL 至 15s、右键非托管方块即清空 `pending`、校验 `menu` 类型与目标方块匹配、`ContainerInteractMixin` 改为 `RETURN` 检查 `consumesAction()`、同种箱子配对校验及 `itemId` 判空）；
  - 修复 `CosmeticAssets` / `EmissiveMask` / `CosmeticThumbnailRenderer` 在 `NativeImage.read` 前未校验 PNG `IHDR` 像素上限导致的潜在堆外 OOM，修复 `load()` 中途失败主贴图孤儿显存泄漏；
  - 修复 `CosmeticRenderDispatcher.applyHideParts` 隐藏头部后 `model.head.visible` 永不恢复的问题，补全 `computeHiddenMask` 空值防护，并在 `CosmeticAssets.invalidate()` 中联动释放 `RenderCache` 与逐项 `try/catch` 释放纹理；
  - 修复 `GeoModelRenderer` 骨骼空数组防护、`frameSnapshot` 还原与 `drawCubes` `try/finally`，修复 `AnimationCache` 首次异常负缓存失效、`AnimationTrack` 超长关键帧循环桥接乱序与 `wrap(Infinity)`、`Easing.apply(NaN)`、`EmissiveMask.anyOpaque` 空顶点/NaN UV、`PackLoader` 原始 ID 大小写定位与深嵌套 JSON 异常捕获、`FirstPersonRenderer` 按需重置手臂姿态；
- **全量审查修复（网络 / 同步 / 标点并发）**：
  - 修复 `FashionAuth` 取消在飞认证后旧回调仍回写过期 token 的竞态（增加 `authEpoch` 与 `sessionLock`）；
  - 修复 `SyncService` 401 重试无冷却风暴、并发 401 穿透冷却返回 `false`、以及切号/换后端/在飞换装覆盖引起的跨账号串号；
  - 修复 `AssetSyncService` 同包并发安装、`clearCache`/`evictIfOverBudget` 互斥与 `cachedBytes` 负数问题、切后端递增 `epoch` 丢弃旧清单，并将 `shutdown()` 的阻塞式 `client.close()` 改为 `shutdownNow()`；
  - 修复 `PingRelay` 房间重置误判（改用请求快照 `since` 与 `hasSeq`）、`start`/`stop` 异步回调竞态、`retryToken` 重复重试、`sendPing` 原子 `replaceIfPresent`、401 清除旧 token 与入库前过滤已屏蔽玩家；
  - 增强 `PingCodec` 字符串长度/控制字符/代理项/条数/坐标范围/`expiresAt` 上限校验，修复 `PingData.local` ID 碰撞、`PingService.onDisconnect` 漏清 `PingRenderer` 缓存、`WorldProjector`/`EdgeIndicator` `NaN` 防护、`WorldHighlightRenderer` 第一人称自身线框与 `PingPreviewState` 失焦/天空去重及右键自取消防护；
  - 修复 `WardrobeScreen` 短 ID 收藏无法触发下载及三连击反切脱下、`WardrobeCollection` 裸文件名保存 NPE、`PackCatalog` 保留设备名校验与 `synchronized clear()`、`FashionCommand` `Locale.ROOT`；
- **全量审查修复（核心 / 路径点 / 表情 / 生电 / Tab / 更新）**：
  - 修复 `TabInteractionState` 单人无计分板“隐形锁鼠”与右键关闭详情死代码，`EnhancedTabOverlay` 裁剪区悬停与挂机文案重复；
  - 修复 `AirPlaceService` 跳过 `isDestroying()` / `isHandsBusy()` / `hitResult == null` 守卫，`BlockSearchService.markDirty()` 中断旧扫描；
  - 修复 `WaypointScreen` 自动确认任务跨实例并发与断连取消、复制命令截断、右键顶部误触发、`color == null` NPE、`openEnderchest` 判空、`WaypointManager` 加载过滤 `null` 与冗余双写、`WaypointIO` 日期解析容错、`ImportConfirmScreen` 与 `EditWaypointScreen` 边界、`FreezeManager` 原子同步、`TeleportService` 可见性与判空、以及路径点与自动逃逸互跳循环 `parent` 栈；
  - 修复 `EmoteRegistry` `stagedAtlas` 无锁并发释放、未知回退贴图重复上传、缩小 PNG 越界，以及 `EmoteWheelScreen` `page` 未夹紧崩溃；
  - 修复 `KeymapMemoryScreen` 解绑/返回不刷新与 VMTools 跨模组冲突签名失效、`ToolsConfig.save()` 原子唯一临时文件与并发锁、`ConfigSession.applyAll()` 两趟校验、`LegacyConfigMerger` 漏迁 `configVersion`、`ModUpdateChecker` 重复 Toast、`VersionComparator` `long` 解析/预发布数字排序/严格截断词/JSON 类型保护，`CommonSettings`/`FashionSettings`/`ConfigEntry` `NaN` 防护、`FuzzyMatcher` 静态正则与代理对安全、`FileUtil`/`ChatUtil`/`ToolsClient`/`TutorialScreen`/`LocalPlayerMixin` 细节。

## [5.23.0] — 2026-12-27

### 新增

- **更新提醒新增跨版本重要更新差异摘要**：
  - `ModUpdateChecker` 检测到新版本后自动拉取网站 `GET /api/community/mod-announcements?mod_id=...`，筛选 `当前版本 < 公告版本 <= 最新版本` 区间的更新公告（新版本在前）；
  - `VersionComparator#extractDiffSummary` 自动过滤「近期重要更新」「前置依赖」等非当期段落并精简每条核心文案（每个版本最多展示 2 条、总计最多 5 条，超出时提示点击网站查看完整公告）；
  - 公告接口请求失败时自动优雅降级为原有更新提醒与网站跳转链接。
  - 补充 `VersionComparatorTest` 跨版本差异摘要解析单测。

## [5.22.0] — 2026-12-27

### 新增

- **新增模组自动更新检查与游戏内网站跳转提示**：
  - 新增 `VersionComparator` 与 `ModUpdateChecker`：进服后后台静默请求网站公开接口 `GET /api/community/mods`（每次游戏启动最多自动检查一次，纯本地离线模式或关闭开关时自动跳过）；
  - 检测到更高版本后，在聊天栏推送含新旧版本号、MC 版本与文件大小的提示，并附带可点击的 `[点击前往网站更新]`（跳转 `https://www.venusyu045.cn/mods`）及 `[GitHub]` 链接与轻量 Toast 通知；
  - 统一设置页「通用与外观」新增「自动检查模组更新」开关（默认开启）与「立即检查更新…」手动检查按钮；
  - 新增 `VersionComparatorTest` 单元测试。

## [5.21.0] — 2026-12-27

### 新增

- **生电辅助新增「禁用灵魂沙减速」（默认关闭）**：
  - 新增 `EntitySoulSandMixin`：拦截 `Entity#getBlockSpeedFactor()` 内两处 `Block#getSpeedFactor()` 调用（覆盖脚部与下方支撑方块），仅在目标方块为 `Blocks.SOUL_SAND` 且实体为本地玩家时返回 `1.0f`；
  - 完整保留灵魂疾行附魔加速（服务端基于真实 `SOUL_SAND` 下发的 `Attributes.MOVEMENT_SPEED` 增益与粒子/音效）与气泡柱功能，不修改碰撞箱高度（14/16），不影响蜂蜜块、蜘蛛网等其他方块；
  - 在 `TechnicalSettings` / `TechnicalAssistService` / 统一设置页（`technical.no_soul_sand_slow`）与 `TechnicalAssistScreen` 同步接入开关；
  - 优化 `TechnicalAssistScreen` 布局：将「禁实体推动 / 禁流体推动 / 禁灵魂沙减速」合并为三列紧凑卡片行，面板高度反而降低 36px，避免低分辨率/大 GUI 缩放下溢出。

## [5.20.2] — 2026-12-27

### 优化

- **全面瘦身 JAR 体积（不损失任何功能、分辨率与崩溃行号堆栈）**：
  - 移除已暂缓且无任何代码引用的旧主题贴图 `assets/vmtools/textures/gui/end_stone/end_stone_enderman_book.png` 及空的 `end_stone/`、`netherrack/` 目录；
  - 对橡木与深板岩主题全部 22 张生物精灵与 `dragon_wings/texture.png` 进行透明像素 RGB 归零、元数据剥离与 256 色 RGBA 调色板量化（保留完整 Alpha 通道与原分辨率，可见 PSNR 35.9~40.9 dB），对 8 张 256×256 无缝底纹进行 16/32 色调色板量化与 zlib 策略优选（PSNR 46.1~52.2 dB），贴图总体积由 1,181.5 KB 降至 353.5 KB（减少约 70%）；
  - 压缩官方时装包 `dragon_wings` 的 `model.geo.json`、`anim.json` 与 `pack.json` 冗余空白字符（语义完全等价）；
  - `JavaCompile` 改为 `-g:source,lines`（保留 `SourceFile` 与 `LineNumberTable` 以保障崩溃定位，剔除运行时无用的 `LocalVariableTable` / `LocalVariableTypeTable`），`jar` 任务关闭空目录条目（`includeEmptyDirs = false`）。

## [5.20.1] — 2026-12-27

### 修复

- **修复传送移动检测绕过（`FreezeManager`）在传送前一瞬间提前失效、导致传送取消的问题**：
  - 将默认冻结安全时长从写死的 `3000ms` 提升至 `4000ms`（统一设置页新增 `waypoint.freeze_duration_ms`，支持 `2000~10000ms` 调节），覆盖 `client.execute` 排队、网络 RTT 与服务端 TPS 抖动；
  - 新增 `FreezeManager.extendAtLeast()`：带自动确认（如 `res tpconfirm`）的路径点传送会将冻结窗口覆盖至 `confirmDelay + freezeDuration`，并在确认命令实际发出时续期，避免在确认倒计时结束前提前解冻；
  - 新增 `ClientPacketListenerTeleportMixin`：监听服务端传送回包（位移 ≥ 2 格）或跨维度重生回包，落地瞬间立即提前解除冻结，避免到达后粘滞；
  - 修复 `WaypointScreen.sendPresetCommand("/back")` 绕过 `TeleportService` 导致不冻结的问题，并扩展 `shouldFreezeCommand` 覆盖 `res tp`、`res tpconfirm`、`residence tp`、`home`、`back`、`warp`、`spawn`（不含需对方接受的 `tpa`）；
  - 新增 `FreezeManagerTest`。

## [5.20.0] — 2026-12-26

### 新增

- **仓库动态增量同步（Plan A 客户端侧，配合后端 Plan B 自动过期重扫）**：
  - 新增 `ContainerInteractMixin`、`ContainerScreenCloseMixin` 与 `WarehouseContainerReporter`：玩家在主世界打开并关闭箱子 / 陷阱箱 / 木桶 / 潜影盒 / 漏斗 / 发射器 / 投掷器 / 熔炉时，自动排除玩家背包槽位、递归展开潜影盒，并将单箱内容快照异步上报至 `POST /api/warehouses/containers/report`（复用 `SyncService` 登录态，仅对已登记仓库范围内生效）；
  - 大箱子坐标按字典序规范化为统一主格并携带 `partner` 坐标，避免双半格重复计数；
  - `WarehouseSearchModels.ContainerLoc` 解析并展示数据时效标签（`刚刚` / `Xm前` / `Xh前` / `Xd前`）；
  - 统一设置页新增 `technical.warehouse_auto_report`（开箱自动同步仓库库存，默认开启）开关。

## [5.19.1] — 2026-12-26

### 修复

- 修复 `BlockSearchScreen`（方块透视搜索）与 `WarehouseSearchScreen`（仓库物品搜索）列表项左键点击无响应、无法勾选方块 / 展开仓库 / 高亮箱子的 Bug：MC 26.3 SDL3 下鼠标左键编号不再是 `0`，统一改为 `InputConstants.MOUSE_BUTTON_LEFT`。

## [5.19.0] — 2026-12-26

### 新增

- **通用模糊匹配引擎（`FuzzyMatcher`）**：支持精确/前缀/子串、多词空格跨字段 AND、中文与英文有序子序列（如「钻块」→「钻石块」、「dore」→「diamond_ore」）及短词单字符拼写容错，统一服务于方块搜索与仓库查物。
- **方块搜索与透视高亮（`com.venus.tools.blocksearch`）**：
  - 枚举客户端全部注册方块，支持中文名 / 英文名 / 注册 ID 模糊搜索与**多选同时透视**；
  - 每个选中方块自动分配高对比度配色，支持一键切换「填充+线框 / 仅线框」、快捷增减扫描半径（16~160 格）、重扫与一键清空；
  - 采用 `LevelChunkSection.maybeHas` 调色板级快速跳过 + 每 tick 2.5ms 时间预算分片扫描，避免卡帧。
- **仓库物品模糊搜索与箱子透视（`com.venus.tools.warehouse`）**：
  - 直连 VMTools 网站公开接口 `/api/warehouses/items/search`（默认自动从时装后端推导，亦可在设置页覆盖 `warehouseApiBaseUrl`）；
  - 当跨字模糊词导致后端连续 `LIKE` 返回空时，自动提取锚点关键词回退请求并在客户端用 `FuzzyMatcher` 过滤排序；
  - 结果按「物品 → 仓库 → 箱子坐标与数量」树形展开，显示距玩家实时距离；**点击任意箱子坐标**即可在世界中穿墙呼吸透视高亮该箱子位置。
- **统一入口、快捷键与命令**：
  - `KeybindSettings` 新增 `keybind.open_block_search` 与 `keybind.open_warehouse_search`（默认未绑定，支持组合键）；
  - 新增聊天命令 `/vmtools find [clear|<关键词>]` 与 `/vmtools wh [clear|<关键词>]`；
  - 在 `TechnicalAssistScreen`（生电辅助面板）、`WaypointScreen` 顶栏（`找块` / `查仓`）及统一设置页补齐快捷入口与参数调节。

### 测试

- 新增 `FuzzyMatcherTest`、`BlockSearchAndWarehouseTest`、`WarehouseSearchModelsTest`，覆盖模糊匹配评分/锚点提取、方块多选配色/参数收敛、仓库响应解析与箱子高亮状态切换。

## [5.18.0] — 2026-12-26

### 新增与改进

- **衣柜与主题体验升级**：
  - `ThemePalette.OAK_WOOD` 主强调色 `accent` 由绿色调整为暖金（`#D99A26`），清晰区分「选中态（暖金）」与「已穿态（翠绿）」；
  - `WardrobeScreen` 顶栏新增 **`↻` 手动刷新**（重载本地时装包并请求最新收藏）与 **`收藏 / 全部`** 快捷切换按钮；右侧 3D 展示窗支持**双击复位视角**。
- **自定义快捷命令（`CustomCommandsScreen`）升级**：
  - 每行新增 **`启 / 停`** 开关与 **`▶`** 一键试运行按钮；
  - 录制快捷键时点击其他按钮自动取消录制（不再误绑左键），按 **`Esc`** 改为非破坏性取消（保留原绑定，右键清空）。
- **自动逃逸监控面板（`AutoEscapeScreen`）升级**：
  - 两张卡片内直接补齐「确认命令」与「确认延迟 (ms)」输入框（仅改内存，保存/离开时统一落盘），无需再跳转统一设置页调节。
- **键位记忆本（`KeymapMemoryScreen`）升级**：
  - 工具栏新增 **`筛:全部 / 冲突 / 备忘 / MaLiLib`** 快捷筛选芯片，快速定位冲突键与模组绑定。
- **Tab 列表与标点边缘指示器**：
  - `EnhancedTabOverlay` 适度加宽双栏模式列宽（交互 254 / 全功能 292），给玩家名留出更充足空间；
  - `EdgeIndicator` 改为沿屏幕真实边框轴堆叠（上下边水平错开、左右边垂直错开），消除 45° 角落被推入屏幕内或夹回原位的问题；
  - `common.custom_skin_enabled` 正名为「方块材质与生物贴图」并更新准确说明。

### 清理

- 移除 7 个经全仓引用核验无活调用的冗余旧类：`ToolsSettingsScreen`、`WaypointSettingsScreen`、`ColorPicker`、`fashion/gui/SettingsScreen`、`fashion/gui/PingSettingsScreen`、`fashion/gui/SettingsLayout`、`fashion/gui/KeyBindings`，并更新 `ModMenuIntegration` 与 `ThemePalette` 过期注释。

## [5.17.0] — 2026-12-26

### 修复与优化

- **核心配置、输入与统一界面**：
  - 修复 `UnifiedConfigScreen` 跳转键位记忆本、生电辅助或自定义命令等子面板后返回时，旧草稿反向覆盖新配置的 Bug（改为按分类同步刷新）；
  - 修复切换标签页双重 `rebuildWidgets` 并抢回搜索框焦点、字符串输入框聚焦态不显示高亮边框、Alt+Tab 失焦残留录制按键的问题；新增 `Ctrl+F` 聚焦搜索、`Ctrl+S` 保存及未保存关闭二次确认；
  - 修复 `VanillaStyle.listRow` 未悬停时隐藏左侧状态指示条的缺陷，并给橡木主题浅色路径点圆标补充细深色描边；
  - 修复 `ToolsKeyMappings` 同键组合冲突连发两帧动作及缺少 `minecraft.gui` 判空；修复 `ToolsClient` 双重 `[VMTools]` 前缀、`ChatUtil` 异步 lambda 断线 NPE、`ToastWidget` 并发裁剪与 `alpha` 越界；
  - 移除 `UnifiedConfigScreen`、`MutedPlayersScreen`、`StringListConfigScreen`、`KeymapMemoryScreen`、`KeymapNoteEditScreen`、`TutorialScreen`、`AutoEscapeScreen` 在小窗口/高 GUI 缩放下强制溢出的硬下限，并给 `BlockThemeRenderer` 外挂装饰精灵补充矮屏/窄屏避让；
  - 修复 `ConfirmScreen` 长消息溢出与 `Esc` 未触发 `onCancel`，支持 `Enter` 确认；`KeymapMemoryScreen` 缓存键位扫描结果避免输入/滚动卡顿并补齐 `Ctrl+F` 与视口悬停裁剪；`KeymapNoteEditScreen` 切换修饰键保留焦点；`MutedPlayersScreen` 移除硬编码 `§a`/`§c`；补齐缺失语言键 `vmtools.config.tab.technical`。
- **路径点与自动逃逸**：
  - 修复 `WaypointScreen` 拖拽浮窗期间每帧触发原子写盘的卡顿 Bug（改为松手/关闭/离散操作时保存）；新增 `Ctrl+Z` 撤回布局、右键菜单「复制命令」，修复搜索时上移/下移跳位、预设命令与自动确认未规范化/未取消旧定时任务，顶栏「逃逸」直达实时监控面板 `AutoEscapeScreen`；补充 `parent` 返回栈与 `pack-catalog.json` / `keymap_notes*.json` 排除；
  - `TeleportService` 异步执行前二次判空、剥离 `/` 后 trim、上限对齐 `64` 字符并读取 `FreezeManager` 配置时长；`FreezeManager` 改为单调时钟 `System.nanoTime()` 并在断开连接时强制解除；
  - `WaypointIO` 捕获畸形 JSON 异常、使用临时文件原子写入、保留 `autoConfirm` 并修复空指针；`WaypointManager` 原子写入与空安全；`ImportConfirmScreen` 展示来源文件名、修复行数重叠并为「替换全部」增加二次确认；`EditWaypointScreen` / `EditGroupScreen` 支持 `commandField` 与小键盘回车直接保存；
  - `AutoEscapeManager` / `HealthMonitorManager` 跳过死亡/创造/旁观状态、加入阈值回差防刷屏并改用共享守护线程池；`AutoEscapeScreen` 修复非法阈值仍提示保存成功、日志框越界与窄屏顶栏重叠，新增「清空日志」按钮与 `Enter` 保存并如实显示启用/触发状态。
- **生电辅助、Tab、在线状态与表情**：
  - `AirPlaceService` 补充旁观/冒险模式、未加载区块及玩家自身碰撞箱重叠检查，主手手持可用非方块物品（食物/弓/烟花/末影珍珠/药水/盾牌等）时不再劫持副手方块，生存模式下距离钳制到交互距离；`CustomCommandBind` 拒绝裸 `/`；`TechnicalAssistService` 改用 `System.nanoTime()` 并清理过期冷却键；
  - `TechnicalAssistScreen` 修复子开关色块与状态宝石重叠，并在浮空放置卡片内新增 `-` / `+` 快捷距离微调按钮；`CustomCommandsScreen` 滚动时取消捕获并支持小键盘回车；
  - `EnhancedTabOverlay` 修复滚动出视口行仍注册可点击热区的严重 Bug、补齐滚动条与底部消息半透明衬底、滚轮步进提升为 2 行；
  - `PresenceService` 加入请求代数防止切服脏数据覆盖，补齐 `onTabViewed` 开关判断与单机跳过；
  - `EmoteWheelScreen` 修复「重载表情」越界与 Toast 未渲染、点击圈外改为取消、空槽数字键不关闭、松手实时重算槽位；`EmoteRelay` 修复已过期表情被强行续命 500ms 的 Bug；`EmoteRegistry` 补充自定义 ID 去重与 `stagedAtlas` 无锁快路径。
- **时装模块**：
  - 修复 `WardrobeScreen` 双击未安装时装导致“先穿又脱”的 Bug、裁剪区外卡片悬停/Tooltip 泄漏、重载包后缩略图与预览不刷新、`keyPressed` 抢占按钮回车焦点；为「全部脱下」增加二次确认，修复 `animationAlpha()` 与 `cardGap` 下限，新增 `Ctrl+F` 搜索；
  - `CosmeticThumbnailRenderer` 补齐主贴图 `2048×2048` 像素上限；`CosmeticAssets.invalidate()` 加锁保护；`ConfigReloader` 移除重复 `AssetSyncService.onJoin()`；`DiagExporter` 补充识别 `vmtools` 日志行。
- **标点系统**：
  - 修复 `/vmtools ping clear` 重置长轮询游标导致标点立刻重现的 Bug（新增 `clearKeepCursor()`）；修复失焦（Alt+Tab）及打开界面期间按住标点键误触发、`AirPlaceMixin` 与 `MinecraftPickBlockMixin` 在 `PENDING_PRESS` 期间的优先级冲突，以及绑定右键时自我取消；
  - `PingPreviewState.refreshInRenderFrame()` 按相机快照代数节流为每帧最多 1 次射线检测；`PingRenderer` 同步边缘箭头的距离上限消除超距可见性反转；`PingHighlightTracker` 在显式 `blockPos` 已破坏时不再吸附邻块；`MultiBlockResolver` 校验床的 `PART`/`FACING` 与区块加载；
  - `PingRelay` 防止异步回包复活已删/已清空标点、使用实时维度并过滤自身回声提示音；`PingApi` 增加 `closed` 标记阻止关闭后继续重试；`PingCommand` 增加类型补全、严格校验未知参数并禁止屏蔽自己；`StatusOverlay` 上移避让原版字幕。

## [5.16.0] — 2026-12-26

### 完善与修复

- **新手指引（TutorialScreen / TutorialSteps）全面完善，教程版本升级至 `v2`**：
  - **扩充至 10 步并修正过时文案**：新增「生电辅助 & 浮空放置」（掉落物/船/矿车透视、防推动、浮空放置候选框、自定义快捷命令）与「自动逃逸与血量监控」（明确提醒现已默认开启及关闭方式）两个核心步骤；修正欢迎页/设置页中“7 套主题”的旧表述为当前 100% 满配的「橡木 / 深板岩」双主题，补全末影箱独立快捷键、多级布局撤回、Tab 右键展开/收起及 MaLiLib 热键识别说明；
  - **修复深板岩主题硬编码暖色残留**：移除 `TutorialScreen` 中对 `isOakTheme()` 的暖色分支硬编码，徽标、计数、键位胶囊、箭头、进度圆点与聚光灯示意窗格全面接入 `BlockThemeRenderer.style()` 与 `ThemePalette` 动态令牌；
  - **新增聚光灯示意图与实时键帽**：新增 `TECHNICAL_ASSIST`、`AUTO_ESCAPE` 两张轻量示意图，`TAB_AND_KEYMAP` 示意区键帽改为实时读取玩家真实快捷键配置；
  - **交互与排版升级**：底部进度圆点支持左键点击直达任意步骤并附带悬停标题 Tooltip；各功能步骤内置「立即体验 →」快捷跳转按钮（首次引导跳转前自动标记完成，重播模式支持返回教程）；新增 `Home` / `End` 键盘直达；正文与小贴士加入自动折行与小窗口重叠保护；
  - **`CommonSettings.CURRENT_TUTORIAL_VERSION` 递增至 `2`**：旧版本玩家升级后进服将自动展示一次新版引导（跳过或完成后不再弹出）；
  - 扩充 `TutorialStepsTest`，覆盖 10 步完整性/唯一性、自定义与未绑定快捷键联动、`keyCapLabels` 动态映射以及 `v1 → v2` 升级重触发逻辑。

## [5.15.1] — 2026-12-26

### 调整

- **自动逃逸与血量监控默认改为开启**：
  - `AutoEscapeConfig` 与 `HealthMonitorConfig` 的 `enabled` 默认值由 `false` 调整为 `true`，并在 `ToolsConfigModel` 中同步更新 `escape.void.enabled` 与 `escape.health.enabled` 的默认值；
  - 避免初次使用或配置文件缺失/损坏回退默认时因开关未开启而漏触发；玩家仍可在「全部设置 → 自动逃逸」或逃逸监控面板中随时手动关闭；
  - 同步更新 `ConfigEntryAndSessionTest` 与 `AutoEscapeLogicTest` 中的相关断言。

## [5.15.0] — 2026-12-26

### 新增

- **生电辅助模块新增「浮空放置」功能（Air Place）**：
  - 开启后，当准星指向空气（未命中方块或实体）时，在视线前方指定距离（默认 **3.0 格**，可在 `1.0 ~ 6.0` 格以 `0.5` 步长调节）渲染 1×1×1 半透明填充 + 亮色边框候选框（目标格可替换时显示自定义颜色，默认天青蓝 `#38BDF8`，被占用时自动变红）；
  - 手持任意方块（主手优先，副手兜底）对着空气点击右键即可凭空放置，保持原版 `rightClickDelay = 4` 连放节奏与挥手预测，并避免影响正常方块/实体交互及标点长按预览取消；
  - 新增独立开关快捷键 **`keybind.toggle_air_place`（切换浮空放置，默认未绑定）**，支持单键或组合键，在「全部设置 → 按键绑定」配置，按压切换即时落盘并在 ActionBar / Toast 提示当前状态与距离；
  - 在 `TechnicalAssistScreen` 生电辅助快捷面板中新增「浮空放置」卡片（含颜色徽标、当前距离与快捷键提示），同步紧凑化面板高度以兼容小尺寸窗口；
  - 扩充 `TechnicalSettingsTest`，覆盖配置默认值/越界收敛、设置模型与快捷键条目及坐标/朝向/命中点纯数学计算。

## [5.14.4] — 2026-12-26

### 修复

- **修复自动逃逸与血量监控多处导致“不生效”或配置丢失的问题**：
  - **统一配置路径并支持旧目录兼容与原子写入**：`AutoEscapeConfig` / `HealthMonitorConfig` 从硬编码旧路径 `config/vmtools/` 迁移至统一的 `ToolsPaths`（`config/toolsmod/`）；新路径不存在时自动回退读取旧文件，写入改为临时文件原子替换，并兜底捕获损坏 JSON 异常与收敛越界数值（非有限阈值、负延迟等）；
  - **修复统一设置页与逃逸监控面板之间的状态覆盖**：从 `UnifiedConfigScreen` 点「查看触发日志…」进入 `AutoEscapeScreen` 前自动校验并同步逃逸分类修改，返回时局部刷新 `ESCAPE` 分类草稿（`ConfigSession.reloadCategory`），避免切回后点「保存并生效」把已开启的逃逸开关覆盖回关闭；
  - **强化命令规范化与触发健壮性**：主逃逸命令与确认命令均自动 `trim()`、剥离前导 `/` 并拦截控制字符；发送前校验 `client.getConnection() != null`，仅在命令实际发送成功时才锁定 `triggered`，防止空/非法命令或瞬时异常导致后续永久不触发，并在进服（`JOIN`）时同步重置触发状态；
  - **改善可观测性与交互细节**：`AutoEscapeScreen` 命令输入上限从 `50` 对齐为 `64` 字符，切换监控开关时弹出 Toast 提示，并在保存配置与触发命令时输出完整状态日志便于排查；
  - 新增 `AutoEscapeLogicTest` 覆盖命令规范化、延迟钳制、触发/重置判定、旧目录回退与损坏 JSON 容错、以及 `ConfigSession` 分类同步逻辑。

## [5.14.3] — 2026-12-26

### 调整

- **现阶段聚焦开放两套 100% 满配生图主题（橡木 + 深板岩）**：
  - 暂缓尚未补齐贴图的地狱岩与末地石主题（从 `UiTheme` 枚举、`ThemePalette`、`BlockThemeAssets` 及中英文语言文件中移出；已迁入的 `end_stone/end_stone_enderman_book.png` 与设计文档仍保留以便后续恢复）；
  - 若历史配置曾写入 `netherrack` / `end_stone` / 其他旧主题 ID，自动平滑回退为 `OAK_WOOD`（橡木风格）；
  - 强化 `BlockThemeAssetsTest`：严格断言两套现行主题的全部 **30 / 30 张贴图（8 底纹 + 22 精灵）均真实存在于磁盘且 PNG 宽高精确匹配**。

## [5.14.2] — 2026-12-26

### 新增

- **橡木（15/15）与深板岩（15/15）双主题全满配**（总进度 **31 / 60** 张真实 PNG，全部回写精确宽高并通过单测校验）：
  - 橡木新补：`oak_wolf.png`（144×148，保留眼白并精准镂空腿间缝隙）、`oak_bee.png`（132×140，保留眼睛高光）、`oak_frog.png`（156×131）；
  - 深板岩收尾：`deepslate_slime.png`（150×116）、`deepslate_vex.png`（148×111）、`deepslate_stray.png`（111×176，精准镂空弓弦内洞）；
- *待补齐：地狱岩（0/15）与末地石（1/15），共剩 29 张贴图。*

## [5.14.1] — 2026-12-26

### 新增

- **落地深板岩主题首批 10 张生图贴图**（含色键内洞穿透与边缘去溢色处理，全部回写精确 PNG 宽高并通过单测校验）：
  - 4 张 `256×256` 无缝底纹：`deepslate_bricks.png`、`deepslate_mid.png`、`deepslate_dark.png`、`deepslate_sheet.png`；
  - 6 张像素风敌对生物精灵：`deepslate_skeleton.png`（156×160）、`deepslate_silverfish.png`（148×102）、`deepslate_warden.png`（166×160）、`deepslate_spider.png`（159×124）、`deepslate_witch.png`（107×176）、`deepslate_phantom.png`（172×92）；
  - 叠加已迁入的 `deepslate_creeper.png` 与 `deepslate_zombie.png`，深板岩主题已完成 **12/15** 张资产。
- *剩余 35 张贴图（深板岩 3 + 橡木 3 + 地狱岩 15 + 末地石 14）待生图模型 `gemini-nano-banana-3` 配额重置（HTTP 429，约 4h45m 后）继续串行补齐。*

## [5.14.0] — 2026-12-26

### 重构与新增

- **主题精简与四套方块材质维度体系**：
  - 删除除 `OAK_WOOD`（橡木风格）以外的其余 6 套主题（含 `MC_VANILLA` / `DARK_GREEN` / `FROST_BLUE` / `AMETHYST` / `GOLD_OBSIDIAN` / `IVORY_LIGHT`），默认主题切换为 `OAK_WOOD`；历史配置中的旧主题 ID 在 `UiTheme.byId()` 中自动平滑回退为 `OAK_WOOD`。
  - 新增 3 套方块材质主题：
    - **深板岩风格（`DEEPSLATE`）**：深色古城石板内页配浅灰白字 + 幽匿青强调，专属 **主世界敌对生物** 阵容；
    - **地狱岩风格（`NETHERRACK`）**：暗红地狱岩 + 焦褐羊皮纸 + 下界金/烈焰橙强调，专属 **下界生物** 阵容；
    - **末地石风格（`END_STONE`）**：淡黄末地石 + 浅紫米羊皮纸 + 紫珀金边/末影紫强调，专属 **末地生物** 阵容。
- **数据驱动材质渲染架构**：
  - 新增 `BlockThemeAssets`（4 套主题 × 4 张底纹 + 11 个槽位精灵 + 装饰物品与完整语义色表）和 `BlockThemeRenderer`，全面取代仅服务橡木的 `OakThemeRenderer`；
  - 统一重构 `VanillaStyle`、`ThemedButton`、`ValueSlider`、`EnhancedTabOverlay`、`UnifiedConfigScreen`、`KeymapMemoryScreen`、`WaypointScreen`、`WardrobeScreen`、`TutorialScreen`、`TechnicalAssistScreen`、`CustomCommandsScreen` 共 11 个类，彻底移除硬编码 `isOakTheme()` 分支；
  - 欢迎页快捷按钮升级为循环切换全部 4 套方块主题；底层保留矢量回退与缺失贴图无感跳过逻辑。
- **资产迁移与校验**：
  - 将现有 `oak_zombie.png`、`oak_creeper.png` 迁入 `deepslate/`，将 `oak_enderman.png` 迁入 `end_stone/end_stone_enderman_book.png`；
  - 更新 `UiThemeTest`、`ConfigEntryAndSessionTest` 并新增 `BlockThemeAssetsTest`（自动校验 60 张贴图描述完整性、唯一性与已落地 PNG 真实宽高匹配）。
  - *说明：45 张新增生图贴图（12 张底纹 + 33 张精灵）因远端生图服务暂时返回 `HTTP 503 No capacity`，待服务恢复后补齐生成并发布下一版本。*

## [5.13.1] — 2026-12-19

### 修复

- **修复添加/编辑自定义命令弹窗在橡木主题下输入框占位提示重影（发黑散光）的问题**：
  - MC 26.3 的 `EditBox` 绘制 `hint` 时固定启用 `dropShadow = true`，在浅色羊皮纸背景上会产生明显黑色阴影重影；
  - 改为在橡木主题下由弹窗无阴影绘制 `PARCHMENT_MUTED` 占位文字（并与左侧「备注：」「命令：」标签垂直对齐），非橡木主题同步指定 `MUTED_COLOR`。

## [5.13.0] — 2026-12-19

### 新增

- **生电辅助新增「自定义快捷命令」**：
  - 新增 `CustomCommandBind` 数据模型与管理界面 `CustomCommandsScreen`（含新增/编辑弹窗）；
  - 自动识别发送方式：以 `/` 开头走 `sendCommand` 执行指令，其余内容（如 MCDR `!!here` / `!!qb` 或普通聊天消息）走 `sendChat` 发送到服务器聊天框；
  - 每条命令可独立录制单键、鼠标键或组合键，即时落盘并热同步至 `ToolsKeyMappings` 与键位记忆本（支持直接解绑与 300ms 冷却防抖）。
- **透视渲染新增「仅线框」模式及切换按钮**：
  - `TechnicalSettings` 新增 `HighlightRenderMode`（`填充+线框` / `仅线框`）；
  - 在 `TechnicalAssistScreen` 首张卡片底部新增模式切换按钮（统一设置页同步支持循环切换）；`仅线框` 模式下只绘制锐利的立方体边框。

### 优化与加固

- **统一设置页按键录制与未保存状态提示加固**：
  - 录制完成按键绑定后立即弹出 Toast 提醒点击「保存并生效」启用；
  - 底部状态栏实时提示 `● 有未保存修改，请点击「保存并生效」保存`，未保存关闭时给出警告；
  - 为末影箱快捷键动作补充触发日志与冷却提示，方便排查按键命中情况。

## [5.12.2] — 2026-12-19

### 修复

- **修复掉落物 / 船 / 矿车透视方块完全透明不可见的严重 Bug**：
  - `TechnicalSettings#resolve*Rgb()` 返回无 Alpha 的 `0x00RRGGBB`，此前直接传入 `WorldProjector.withAlpha(...)` 导致 `0 * alpha = 0`（填充与边框 Alpha 全为 `0x00`）；
  - 现改为在 `DroppedItemHighlightRenderer.toArgb(rgb, alpha)` 中显式补全 `0xFF000000` 再应用透明度，并补充回归单元测试防止再次出现。

## [5.12.1] — 2026-12-19

### 新增与优化

- **生电辅助透视渲染扩展支持船与矿车**：
  - `DroppedItemHighlightRenderer` 现同时支持渲染距离内的**船 / 运输船 / 竹筏**（`AbstractBoat`）与**全部类型矿车**（`AbstractMinecart`：普通、箱子、漏斗、熔炉、TNT、刷怪笼、命令方块）；
  - 载具直接贴合自身实时包围盒并外扩 `0.02` 格避免闪烁，且与掉落物分开限流，防止高密度农场掉落物挤掉载具渲染；
  - `TechnicalSettings` 新增 `highlightDroppedItems`、`highlightBoats`、`highlightMinecarts`（默认均开启，保留原总开关统一控制）与独立颜色 `boatColorHex`（默认 `#38BDF8`）、`minecartColorHex`（默认 `#4ADE80`）；
  - `TechnicalAssistScreen` 首张卡片新增 `[✓ 掉落物]` `[✓ 船/竹筏]` `[✓ 矿车]` 快捷子开关（适配全部 7 套主题状态色），统一设置页同步补充对应选项。

## [5.12.0] — 2026-12-19

### 新增

- **新增「生电辅助」一级功能模块**（与路径点、时装衣柜同级）：
  - 新增 `TechnicalSettings`（持久化于 `config/toolsmod/config.json` 的 `technical` 区块）、`TechnicalAssistService` 与独立快捷工作台 `TechnicalAssistScreen`（自动适配全套主题）；
  - 在统一设置页新增「生电辅助」分类标签页与顶部「生电」快捷入口，并在按键绑定中新增「打开生电辅助」快捷键（默认未绑定）；
  - **掉落物可透视方块渲染**（`DroppedItemHighlightRenderer`）：复用 MC 26.3 无深度测试透视管线，合并批量提交顶点以降低高密度农场场景开销；支持自定义颜色、填充透明度、方块边长（默认 `0.38` 格）、渲染距离上限与最大渲染数量保护（优先渲染最近掉落物），独立于标点系统开关；
  - **禁止被实体推动**（`EntityPushMixin`）：在 `Entity.push(Entity)` 内精准拦截施加给本地玩家的挤压推力分量，保留主动推挤村民/动物/矿车的能力与正常爆炸/受击击退；
  - **禁止被水流 / 岩浆流推动**（`PlayerFluidPushMixin`）：注入 `Player.isPushedByFluid()` 并仅对本地玩家返回 `false`，保留游泳、浮力、氧气、摔落免伤与气泡柱水电梯机制。
- **路径点布局多级撤回**：
  - 新增 `WaypointLayoutHistory`（会话级最多 10 步快照，自动去重，关闭重开路径点界面仍保留）；
  - 在路径点顶栏「重排」旁新增「撤回」按钮，覆盖重排与每次手动拖拽完成前的布局恢复，且仅还原当前仍存在的分组，并适配窄屏顶栏按钮宽度。
- **一键打开末影箱快捷键**：
  - 新增 `keybind.enderchest` 快捷键（默认未绑定）与 `waypoint.enderchest_command` 命令配置项（默认 `enderchest`），按钮与快捷键共用带 300ms 冷却防抖的 `TeleportService.sendEnderchestCommand()`，并接入键位记忆本。

### 优化与修复

- **移除路径点顶栏「发光」按钮（`/glow`）**，释放顶栏搜索框空间，并同步更新新手教程文案。
- **修复新建分组与老分组重叠的 Bug**：`placeWaterfall` 此前忽略已有窗口列表并从左上角重置列底坐标；现改为 `WaypointLayoutHistory.findNonOverlappingPosition` 扫描零重叠空位（支持任意自由拖放的老窗口），视口塞满时自动阶梯错开并夹紧在可视范围内。
- **修复统一设置页新增分类后的窄屏标签折行覆盖隐患**：动态计算 `cols` 与 `tabRowCount = (totalTabs + cols - 1) / cols`，避免第 9 个标签页覆盖搜索工具栏。

## [5.11.0] — 2026-12-19

### 新增与优化

- **五大橡木界面专属 Minecraft 生物阵容（全模组零重复）**：
  - 新增 6 张独立透明像素生物精灵：`oak_villager.png`（村民工匠）、`oak_chicken.png`（小白鸡）、`oak_enderman.png`（抱书末影人）、`oak_cat.png`（橘白小猫）、`oak_creeper.png`（苦力怕）、`oak_axolotl.png`（粉色美西螈）；
  - 按界面主题分配专属生物：
    - **统一设置**（村庄/工匠）：村民工匠 + 小白鸡 + 铁傀儡（举虞美人）；
    - **键位记忆本**（书卷/夜间）：橘白小猫 + 末影人（抱书）；
    - **路径点工作台**（野外探索）：苦力怕 + 睡着的狐狸 + 粉色美西螈；
    - **3D 时装衣柜**（梦幻闪光）：悦灵 Allay（悬浮动画 + 闪烁星光）；
    - **新手分步教程**（欢迎伙伴）：僵尸趴框 + 绯红鹦鹉。

## [5.10.1] — 2026-12-19

### 修复

- **修复新手教程（`TutorialScreen`）在橡木风格下羊皮纸文字重影（散光感）问题**：
  - 将羊皮纸正文、小贴士、路径点示意行与键帽示意图文字从带投影的 `VanillaStyle.drawText` / `drawCenteredText` 改为无投影的 `VanillaStyle.drawSlotText` / `drawSlotCenteredText`；
  - 略微加宽/增高气泡卡片（`320×184`），确保欢迎页底部绿色小贴士完整显示，并微调左上角僵尸精灵位置避免遮挡「欢迎」徽标。

## [5.10.0] — 2026-12-19

### 新增与优化

- **首次进入世界 Spotlight 高亮分步新手教程**：
  - 新增 `TutorialSteps` 与 `TutorialScreen`，玩家首次进入单人存档或多人服务器（约 1 秒后）自动弹出 8 步分步气泡图文引导，包含全屏压暗聚光灯挖孔、脉冲高亮框、功能示意图、指向型气泡卡片与动态读取当前键位的快捷键胶囊；
  - 欢迎页内置「一键体验橡木插图主题」按钮，支持 `上一步 / 下一步 / 跳过教程 / 开始使用` 及方向键 / `Enter` / `Esc` 快捷操作；
  - 在 `CommonSettings` 新增 `tutorialCompleted` 与 `tutorialVersion` 持久化字段，并在「统一设置 → 通用与外观」新增「重播新手教程…」入口。
- **橡木风格（`OAK_WOOD`）贴图与角色插图全面重制**：
  - 新增 `assets/vmtools/textures/gui/oak/` 全套像素风贴图资源：手绘橡木木板（标准 / 深胡桃 / 中暖色）、羊皮纸底纹，以及透明背景独立角色精灵——**僵尸**、**睡着的狐狸**、**悦灵（Allay，带悬浮动画与星光闪烁）**、**铁傀儡（举虞美人）**与全新加入的**绯红鹦鹉**；
  - 重构 `OakThemeRenderer` 支持真实纹理平铺、增强立体金色角铁与铆钉、3D 展示台木质底座与动态星芒，贴图缺失或关闭自定义皮肤时自动无感回退矢量绘制；
  - 全面接入统一设置（`UnifiedConfigScreen`）、键位记忆本（`KeymapMemoryScreen`）、路径点工作台（`WaypointScreen`）、3D 时装衣柜（`WardrobeScreen`）及新手教程界面。

## [5.9.1] — 2026-12-13

### 优化

- **模组按键绑定支持按 `Esc` 设为未绑定**：
  - 在 `UnifiedConfigScreen` 录制按键绑定时，按下 `Esc` 将直接清除该功能的快捷键绑定并显示为「未绑定」（同时仍保留右键快捷清空功能）。

## [5.9.0] — 2026-12-13

### 新增与优化

- **新增「橡木风格（`OAK_WOOD`）」全模组主题**：
  - 新增 `UiTheme.OAK_WOOD`、`ThemePalette.OAK_WOOD` 与 `OakThemeRenderer`，提供温暖橡木木板纹理外框、金色角铁铆钉、羊皮纸列表底槽（深棕墨水高对比文字）、绿宝石/红石双色宝石开关条、红石发光能量滑条与石质立体滑块、羊皮纸高光激活页签及界面左下角装饰性 MC 物品图标；
  - 同步适配统一设置页（`UnifiedConfigScreen`）、全键盘键位记忆本（`KeymapMemoryScreen`）、路径点工作台（`WaypointScreen`）、3D 时装衣柜（`WardrobeScreen`）及全部子界面。
- **Tab 玩家列表橡木化与右键展开固定交互重做**：
  - 为 `EnhancedTabOverlay` 适配橡木风格（橡木木板框 + 金色角铁 + 羊皮纸玩家列表底 + 橡木快捷操作按钮 + 羊皮纸详情卡与悬停提示）；
  - 新增 `HudTabListMixin` 并调整 `TabInteractionState` 与 `EnhancedTabOverlay`：按住 `Tab` 时按鼠标右键展开固定列表后，**无需再长按 `Tab` 保持开启**，再次右键（或按 `Esc`）即可关闭并恢复视角控制；玩家行详情切换改为左键点击（`传送` / `屏蔽` 按钮保持左键优先）。
- **模组内置全快捷键系统（脱离 MC 原版控制设置，打开设置默认 `V + M`）**：
  - 新增 `ModKeybind`、`KeybindSettings` 与 `KeyboardHandlerMixin`，并将全部需要按键绑定的功能（打开模组设置默认 `V + M`、路径点 `M`、衣柜 `K`、快捷标点 `鼠标中键`、表情托盘 `G`、键位记忆本）全部迁入模组设置「按键绑定」标签页内录制与管理，不再注册到 MC 原版「控制 → 按键绑定」；
  - 支持单键、鼠标按键与多键组合（如 `V + M`）实时录制（左键录制、右键清空、`Esc` 取消），并在触发时按组合键长度优先匹配（按 `V + M` 打开设置时自动抑制单键 `M` 触发路径点），同步接入 `KeymapMemoryScreen` 展示与直接解绑。

## [5.8.0] — 2026-12-13

### 新增与优化

- **键位记忆本支持识别 MaLiLib 体系模组热键并支持直接解绑**：
  - 新增 `MalilibKeybindBridge` 反射桥接器（无硬性运行期依赖），自动扫描 `InputEventHandler.getKeybindManager().getKeybindCategories()` 下注册的所有 MaLiLib 前置模组热键（如 Litematica、Tweakeroo、MiniHUD、ItemScroller、TweakerMore、MaLiLib 等），将 SDL3 扫描码与鼠标键码映射至全键盘视图，支持单键与多键组合展示及按模组名/功能名搜索定位；
  - 升级同键冲突判定为基于组合键签名的精准检测，避免 `LCtrl + F` 与 `LCtrl + G` 等不同组合误报为冲突；
  - 在 `KeymapMemoryScreen` 左侧「游戏绑键」列表为每条绑定新增「解绑」按钮，并在栏头新增「全部解绑」（带二次确认弹窗），支持直接解绑原版 / Fabric `KeyMapping`（清空并保存 `options.txt`）与 MaLiLib 热键（调用 `clearKeys()`、`ConfigManager.saveAllConfigs()` 并刷新 `updateUsedKeys()`）。
- **Tab 列表分组文案简化**：
  - 将 `EnhancedTabOverlay` 的玩家分组标题由「真实玩家」与「假人 / Bot」调整为「玩家」与「假人」，详情卡片中的假人状态文案同步简化为「假人」。

## [5.7.0] — 2026-12-12

### 新增与优化

- **增强 Tab 列表前缀解析、双展示模式与高对比度重绘**：
  - 新增 `EnhancedTabOverlay#parseTabDisplayName` 与 `TabPrefixMode`，自动剥离服务器展示名中的 `[服务器][组织]` 前缀（例如 `[main][理想乡]Venus_Yu`），正常模式下仅展示干净玩家名避免截断；
  - 在设置页「Tab 与表情 → 服标与组织标签展示方式」提供两种可切换方案：**右键详情显示全部**（右键解锁交互时展示完整前缀，并可右键玩家行展开详情面板）与**悬停显示服务器与组织**（交互模式下鼠标悬停玩家行弹出服务器与组织卡片）；
  - 重绘增强 Tab 为深色半透高对比 HUD 面板，所有玩家名、状态徽标与延迟统一使用纯白/高对比色并启用文字阴影，解决默认主题下名字过浅看不清的问题。
- **全部设置页面统一重定向与分类增强**：
  - 修复 `/vmtools settings`、`/vmtools keymap`、`/vmtools ping settings`、`/vmfashion open` 等命令因在 `ChatScreen` 关闭前同步 `setScreen` 导致打不开界面的问题，统一通过 `mc.execute(...)` 投递，并补充 `/vmtools`、`/vmtools config`、`/vmfashion settings` 命令入口；
  - 将路径点设置、时装设置、标点设置、逃逸设置等单独入口及 `SettingsScreen.createScreen` / `PingSettingsScreen.createScreen` 统一重定向到 `UnifiedConfigScreen` 对应标签页；
  - 在 `UnifiedConfigScreen` 顶部新增首项「全部」标签页，既提供全模组全部设置项总表，也保留通用、路径点、标点、时装、自动逃逸、Tab 与表情各自单独的分类列表。
- **标点方块可透视渲染、方块命名与丝滑跟随**：
  - 新增 `RenderTypeInvoker` 与无深度测试 `RenderPipeline` / `OitPipelineSet`，使 `WorldHighlightRenderer` 渲染的方块标点轮廓与半透填充支持穿墙透视（兼容普通渲染与改进透明 OIT 模式）；
  - 修复 `PingRenderer` 标记所有方块时未解析方块名称、导致红石元件只显示状态标签（如延迟/模式）而不显示方块本名的问题，现在所有方块标点均显示 `<方块名> · <距离>`（红石参数作为副行展示）；
  - 移除 `PingRenderer` 与 `EdgeIndicator` 中导致视角转动时标点与文字阶梯跳动的 `snapToPhysicalPixel` 离散像素取整，改为全浮点亚像素 GPU 矩阵平移，并移除长按预览 8ms 刷新节流，提升高刷屏幕移动视角时的标点丝滑度。

## [5.6.1] — 2026-12-12

### 修复

- **首次编译与全量单测联调修复（Phase 1~3 合并验证）**：
  - 修复 `TabInteractionState` 误引用不存在的 `org.lwjgl.glfw.GLFW` 导致的编译失败，改用 MC 26.3 的 `InputConstants.MOUSE_BUTTON_RIGHT` / `InputConstants.PRESS`；
  - 同步修正 `EnhancedTabOverlay#handleMouseClick` 与 `EmoteWheelScreen#mouseClicked` 中沿用旧版 GLFW `0`/`1` 键码的隐患，统一改为 SDL3 键码（左键 `InputConstants.MOUSE_BUTTON_LEFT` = 1，右键 `InputConstants.MOUSE_BUTTON_RIGHT` = 3），并加固 `EmoteWheelScreen#tick` 对非键盘绑定的兼容判断；
  - 修复 `UnifiedConfigScreen#queueEntryTooltip` 通配符泛型捕获编译错误（抽离 `formatDefaultValue` 类型辅助方法）；
  - 修复 `EmoteBillboardRenderer` 调用 `FashionRenderState#vmfashion$getUuid()` 方法名拼写偏差；
  - 修复 `EmoteRelay` 调用 `PingClock#sync(serverTime, localTime)` 与 `PingClock#offsetMs()` 签名不匹配；
  - 在 `VanillaStyle` 补齐 `roundedPanel` 组合绘制方法供表情轮盘与增强 Tab 按钮复用；
  - 修复 `EmoteRegistry` 静态字段 `INSTANCE` 早于 `BUILTINS` 初始化导致单元测试及运行时触发 `ExceptionInInitializerError`（`defs` 为 null）的问题。

## [5.6.0] — 2026-12-12

### 新增

- **重构增强 Tab 玩家列表（#3）**：
  - 新增 `PresenceService` 与 `PlayerPresence`，对接网站后端 `GET /api/bluemap/players` 实时拉取在线玩家的 Bot 归属与挂机（AFK）状态（离线或未收录时平滑降级为“未知/在线”）；
  - 新增 `EnhancedTabOverlay`、`TabInteractionState` 与 `PlayerTabOverlayMixin` / `MouseHandlerMixin`，支持在统一设置页「Tab 与表情」开关与配置，将玩家分为「真实玩家」与「假人 / Bot」分组展示，并高亮 `[在线]` / `[挂机]` / `[BOT]` 状态徽标与延迟；
  - 支持按住 `Tab` 时按鼠标右键解锁光标进入交互模式（松开 `Tab` 自动恢复视角），可直接点击玩家行 `[传送]` 按钮发送可自定义模板的 `/tpa {player}` 命令，或点击 `[屏蔽]` / `[已屏蔽]` 实时联动单玩家标点屏蔽名单。
- **表情托盘与头顶 3D 展示（#7）**：
  - 新增默认绑定 `G` 键的表情快捷键（`key.vmtools.emote_wheel`）与 `/vmtools emote` 命令，打开半透明径向表情轮盘 `EmoteWheelScreen`（支持滑选松手即发、点击发送、数字键 `1~8` 快捷发送及滚轮/按钮翻页）；
  - 新增 `EmoteRegistry`（预置 8 款抗锯齿气泡表情，支持 `config/toolsmod/emotes/*.png` 自定义静态图与纵向序列帧动画）、`EmoteStore`、`EmoteRelay`（复用标点认证与 `/api/ping/rooms/{roomId}/emotes` 同步，断网/单机自动降级本地预览）；
  - 新增 `EmoteBillboardRenderer` 并接入 `AvatarRendererMixin#submitNameDisplay`，在玩家头顶名牌上方渲染朝向摄像机且参与深度测试的 3D 表情气泡（含弹出弹性缩放、轻柔上下浮动、末尾淡出与远距离裁剪）。

## [5.5.0] — 2026-12-12

### 新增

- **单玩家标点屏蔽（#2）**：
  - 在 `PingSettings` 新增线程安全的 `mutedPlayers` 屏蔽判定与管理方法（优先匹配规范化 UUID，同时兼容小写玩家名 fallback）；
  - `PingRenderer` 与 `PingService.onRemotePings` 均拦截已屏蔽玩家的屏幕标点、边缘箭头、3D 高亮及标点提示音；
  - 新增 `MutedPlayersScreen`（从统一设置页「标点与高亮 → 单玩家标点屏蔽名单」进入），支持在线玩家一键屏蔽/解封及手工添加/移除条目；新增 `/vmtools ping mute <name>`、`/vmtools ping unmute <name>`、`/vmtools ping muted`（同步挂载 `/vmtools ping ...` 命令入口）。
- **长按标点预览与多方块/红石 3D 高亮（#5）**：
  - 新增 `PingPreviewState` 短按/长按状态机：短按（`< 180ms`）保持零延迟快捷标点；长按（`>= 180ms`）进入高亮预览模式，实时追踪准星所指方块或实体，松手确认发送标点，右键或 `Esc` 立即取消且不触发放方块/打开暂停菜单；
  - 新增 `MultiBlockResolver`：对大箱子/陷阱箱/铜箱子、床、门/双格高方块及伸出活塞联动合并为无中缝 `VoxelShape`；
  - 新增 `RedstoneBlockAnalyzer`：针对红石粉、中继器、比较器、侦测器、活塞、发射/投掷器、漏斗、红石灯、标靶、合成器、铜灯泡、火把、拉杆、按钮、压力板、绊线等提取亮红/琥珀红状态色与实时参数（信号强度、延迟、模式、朝向等），同步展示于长按准星预览 HUD 与标点徽章；
  - 新增 `WorldHighlightRenderer` 与 `LevelRendererMixin`，在 MC 26.3 `submitFeatures` 管线渲染预览方块与 `PingStore` 存活方块标点的精准 `VoxelShape` 轮廓线及柔和半透填充，并按 `(BlockPos, BlockState)` 缓存几何顶点避免每帧重算。
- **标记实体高亮描边（#6）**：
  - 新增 `PingHighlightTracker`、`MinecraftEntityGlowMixin` 与 `EntityRendererMixin`，为长按预览及已标中实体赋予对应 `PingKind` 颜色的原版贴身轮廓光，实体死亡或掉落物被拾取后立即消失；
  - 在 `PingSettings` 与统一设置页新增「实体包围盒线框兜底」开关，支持在 Iris 等光影覆盖原生轮廓缓冲时额外绘制 3D 实体包围盒描边线框。

### 修复

- **修正 `PingRaycast` 红石元件穿透问题**：改用基于 `BlockGetter.traverseBlocks` 的 `OUTLINE` 联合射线与实体射线取最近交点，红石粉、红石火把、拉杆、按钮、压力板、绊线、中继器、门等元件不再穿透到后方墙壁；同时支持按配置跳过纯装饰性可替换花草。

## [5.4.0] — 2026-12-12

### 新增

- **仿 malilib 统一设置中心（`UnifiedConfigScreen`）**：
  - 将 Mod Menu「配置」入口及 `ToolsSettingsScreen.createScreen` 统一接入全新 6 标签页设置界面（通用与外观 / 路径点与传送 / 标点与高亮 / 时装与同步 / 自动逃逸 / Tab 与表情），新增 `/vmtools settings` 命令；
  - 建立声明式 `ConfigEntry<T>` 与 `ConfigSession` 编辑模型，整合全部配置（含虚空逃逸、血量监控及 Phase 2/3 预留项），支持实时跨页搜索、「仅已改」过滤、行内单条 Reset、悬浮详细 Tooltip、列表项管理弹窗与「保存并生效」热重载。
- **全键盘键位记忆本（`KeymapMemoryScreen`）**：
  - 支持从统一设置页顶栏按钮或 `/vmtools keymap` 命令打开，完整绘制 104 键标准分区键盘与右侧 5 键鼠标示意图；
  - 自动扫描 `options.keyMappings` 中的原版与第三方模组绑定，并合并持久化于 `config/toolsmod/keymap_notes.json`（`KeymapNoteStore`，原子写 + 备份）的多修饰键组合自定义备忘；支持按关键词高亮闪烁定位与同键位冲突提示。
- **9-Slice 九宫格贴图渲染骨架（`NineSliceRenderer`）**：
  - 提供不失真 9 宫格切分渲染引擎与 `ClientResourceReloader` 缓存联动，贴图缺失时自动无感回退 `VanillaStyle` 矢量绘制，并在通用设置预留自定义皮肤开关。

### 优化

- **标点快照版本缓存与 4 层渲染归并**：在 `PingStore` 增加单调递增版本号并缓存按维度排序的不可变快照列表，消除每帧重复分配与重排；将 `PingRenderer.drawMarkers` 内每标点多次 `nextStratum()` 归并优化为脉冲底纹、徽章底框、实体图标、文字标签固定 4 个层级。
- **圆角矩形绘制合批优化**：优化 `VanillaStyle.roundedGradient` 与 `roundedOutline`，合并相同缩进条带与零缩进垂直边缘，减少高列表页面滚动时的 `fill()` 提交次数。

## [5.3.5] — 2026-12-06

### 优化与修复

- **启用标点 UI 纹理双线性过滤与边缘钳制**：为 `textures/gui/ping/` 下 6 张 64×64 抗锯齿贴图（定位针、核心、脉冲圈、徽章底衬/边框、边缘箭头）补充 `.png.mcmeta`（`blur: true, clamp: true`），从 `NEAREST` 切换为 `LINEAR + CLAMP_TO_EDGE`，彻底消除缩小或旋转移动时细边缺角与纹素跳采闪烁。
- **消除图标、玩家头像与文字胶囊相对抖动及层序翻转**：在 `PingRenderer` 与 `EdgeIndicator` 中统一将基准锚点与文字胶囊对齐到物理像素网格并通过 `pose` 矩阵整体平移；`EntityIconResolver` 玩家皮肤头像改为浮点矩阵缩放绘制，不再对 `Math.round` 取整跳动；在多标点与实体图标前后接入 `graphics.nextStratum()` 隔离 `GuiRenderState` 层序，防止 MC 26.3 自动重排导致重叠遮挡闪烁；同步修复 10.0 格临界距离缓存键碰撞与实体插值 `partialTick` 冻结一致性。
- **消除相机 90° 侧平面奇点掉帧与超距闪烁漏洞**：`WorldProjector` 在 `w ≈ 0` 时保留裁剪空间齐次方向 `edgeDirectionX/Y` 供边缘箭头连续平滑追踪，避免甩视角时掉帧消失或屏幕坐标钳制导致的 45° 方向畸变；修复屏幕内标点超过 `maxIconDistance` 时误变为边缘箭头在临界距离来回闪跳的问题，改为平滑距离淡出收尾；`GameRendererMixin` 补充未渲染世界/相机未初始化时的快照失效保护并复用扭曲轴向量。

## [5.3.4] — 2026-12-06

### 修复

- **修复标点彻底不渲染（有音效无画面）的严重 Bug**：`EntityIconResolver` 此前在静态常量中直接执行 `new ItemStack(Items.NAME_TAG)`，在游戏启动首次资源重载回调 `ClientResourceReloader.apply` 时，MC 26.3 的物品 DataComponents 尚未完成绑定，导致 `EntityIconResolver.<clinit>` 抛出 `NullPointerException: Components not bound yet` 并引发后续每帧渲染 `NoClassDefFoundError`；现改为运行时懒加载 `fallbackNameTag()`，彻底解除类初始化崩溃隐患。

## [5.3.3] — 2026-12-06

### 修复与排查增强

- **扩大有效射线拾取覆盖面**：将 `PingRaycast.MIN_PICK_DISTANCE` 从 128 格提升到 256 格（覆盖常见 12 区块 192 格视野内的远距离建筑/地形），并在实心与轮廓方块均未命中时补充静态流体表面（`Fluid.SOURCE_ONLY`）拾取，既不阻挡水下生物与宝箱，也可直接对深海/湖面标点，同时依然阻止对着纯天空生成空点。
- **加固发送确认与时钟校准**：`PingRelay#sendPing` 在收到服务端 200 确认后同步使用响应 `serverTime` 校准本地时钟，并校验 `expiresAt > serverTime` 才替换本地过期时间，防止时钟偏移导致的标点秒过期；发送失败改为 `WARN` 级别留痕。
- **消除隐性异常吞没与升级诊断命令**：为 `GameRendererMixin` 相机捕获和 `PingService` HUD 渲染补充限流 `WARN` 异常日志（此前静默吞掉或隐藏在 `DEBUG` 级别），并在 `/vmfashion ping debug` 输出中增加相机快照有效性、`PingAction` 最近触发状态与 `PingRenderer` 渲染阶段状态。

## [5.3.2] — 2026-12-06

### 修复与改进

- **禁止对空气/天空生成无效标点**：移除 `PingRaycast` 对未命中任何目标时沿视线 48 格半空投射默认标点的逻辑；准星对着纯空气/天空时直接返回空结果，不再产生半空中悬空标点。
- **优化射线拾取距离与空点防抖**：将标点射线最大拾取距离与「图标最远距离」解耦（保底至少 128 格，若设置更大则跟随扩大），确保调小图标可见距离时仍可标记远处建筑与生物；快捷键空点未命中时不消耗 220ms 防抖冷却，方便微调准星后立即重新标点；`/vmfashion ping` 命令对空气执行时补充本地提示。

## [5.3.1] — 2026-12-06

### 修复

- **物品拾取 / 实体销毁后标点不消失**：在 `PingRenderer` 新增已见存活实体位置跟踪（`SEEN_LIVE_POS`），当曾见过存活状态的实体在玩家近处已加载区块内突然从客户端移除（`getEntity == null`）时，立即从本地仓库清除对应标点，不再悬空等到 20 秒过期；同时确保远距离未加载实体不会误删。
- **时装与标点设置界面按钮未跟随主题风格**：将 `SettingsScreen` 与 `PingSettingsScreen` 全部按钮从原版 `Button.builder` 替换为多主题自适应的 `ThemedButton`，并为 `ValueSlider` 补全 `ThemePalette` 圆角渐变轨道与滑块绘制逻辑。

### 性能优化

- **消除进服主线程重复同步磁盘扫描**：移除 `ToolsClient` 进服事件对 `AssetSyncService.onJoin()` 的重复调用（此前与 `SyncService.onJoin()` 重复触发两次），并将 `AssetSyncService#rescanDisk()` 移入 `ioExecutor` 后台异步线程执行，避免进服时在客户端主线程阻塞读写磁盘。

## [5.3.0] — 2026-12-06

### 修复

- **修复标点无法命中实体的 Bug**：将原基于 `Entity#pick()`（仅检测方块）的拾取逻辑替换为 `PingRaycast`，使用 `COLLIDER` 遮挡检测穿过草丛花朵并借助 `ProjectileUtil.getEntityHitResult` 精确拾取生物、玩家、掉落物、经验球与载具，并排除自身与正在骑乘的坐骑。

### 改进与新增

- **纯快捷标点交互**：移除标点轮盘，按下标点键立即在准星位置/实体处生成标点（带 220ms 防抖与同实体重复标点去重刷新）；根据命中目标自动着色（敌对生物红、掉落物/经验球/容器金、玩家蓝、普通点翡翠青），新增 `/vmfashion ping clear` 清屏命令。
- **实体实时追踪与小图标**：标中实体后每帧插值跟随移动（实体死亡/拾取后自动清除），并在标点徽章内绘制玩家皮肤头像、掉落物真实物品、怪物头颅或 MC 26.3 专属造型刷怪蛋小图标（含超视距名称反查兜底）。
- **抗锯齿徽章视觉重铸与设置项**：用 64×64 超采样抗锯齿贴图与脉冲弹出动画重铸世界标点与边缘指示箭头，并在标点设置新增「显示实体小图标」「实时追踪移动实体」「标点缩放」配置。

## [5.2.1] — 2026-12-06

### 修复

- **时装动画循环末端瞬移 / 抽搐问题**：在 `BedrockAnimations` 与 `AnimationTrack` 新增循环动画自动无缝闭环检测与修复——针对资源包中固定时长截断烘焙导致首尾姿态不一致（常见 10°~56° 跳变）的 `loop: true` 动画，按最大变化幅度在末尾自动补全 `0.24~0.65s` 的 `easeInOutSine` 最短角平滑归位段并同步对齐整条动画各骨骼周期；本来首尾一致或 `360°` 整数倍连续自转的动画则保持零改动。

### 改进

- **UI 全面像素圆角化与 60-30-10 克制美学重铸**：
  - 在 `VanillaStyle` 中新增像素级平滑圆角矩形、上下半圆角渐层与发丝级圆角描边原语，移除此前厚重生硬的直角双线框。
  - 重做 `ThemePalette`：5 套现代自定义主题（深绿风格、冰川极光、紫晶幻夜、鎏金黑曜、极简云白）统一采用低饱和中性大面基底、发丝微边、无粗黑像素文字阴影与克制小面积焦点高亮，衣柜侧栏改为通透无框导航 + 圆角高亮胶囊，路径点 ClickGUI 浮窗行采用内缩圆角药丸高亮与圆角微滚动条。

## [5.2.0] — 2026-12-06

### 修复

- **时装衣柜 3D 预览不可见 Bug**：修复 `WardrobeScreen` 两处 `GuiGraphicsExtractor#blit` 调用误传 `(u0, v0, u1, v1)` 为 `(0, 0, 1, 1)`，与 MC 26.3 实际 `(u0, u1, v0, v1)` 参数顺序不符导致卡片及右侧展示框仅采样零面积透明角点的问题；同步修正预览器替身参数顺序，并消除 `CosmeticThumbnailRenderer` 注册动态纹理前多余的缺失纹理加载警告。

### 新增与美术重构

- **三层视觉设计令牌与 6 套全局精品 UI 风格**：
  - 新增 `ThemePalette` 设计令牌架构并将 `UiTheme` 扩展为 6 套截然不同的高质感主题：**MC 原版（精工立体版）、深绿风格（翡翠黑曜毛玻璃）、冰川极光、紫晶幻夜、鎏金黑曜、极简云白**。
  - 在设置界面的「界面风格」切换按钮左侧新增双色主题晶石预览标，一键循环切换实时变身。
- **全面重铸全模组 UI 美术细节（保留现有布局与 ClickGUI 交互形态）**：
  - 升级 `VanillaStyle` 与 `ThemedButton`：为窗口增加柔和外投影（drop shadow）、渐层标题头带（`headerBanner`）、顶部受光 1px 高光线、分段微卡片（`sectionCard`）、侧边栏选中强调条（`tabItem`）、渐变陈列展台（`displayWell`）与高可读性列表行原语（`listRow`）。
  - 统一打磨 `WardrobeScreen`、`WaypointScreen`、`ToolsSettingsScreen`、`WaypointSettingsScreen`、`AutoEscapeScreen`、`EditWaypointScreen`、`EditGroupScreen`、`SettingsScreen`、`PingSettingsScreen` 等界面，彻底清理残留静态硬编码色值，提升深浅色模式对比度。

## [5.1.0] — 2026-12-05

### 新增

- **全局双主题外观切换（MC 原版风格 / 深绿风格）**：
  - 在 `ToolsSettingsScreen` 通用设置首页及 `WaypointSettingsScreen` 路径点设置内新增「界面风格」切换按钮，配置持久保存在 `config.json` 的 `common.uiTheme` 中，切换即时生效。
  - 新增 `UiTheme`、`ThemedButton` 与升级双风格感知的 `VanillaStyle`，支持全模组（路径点、衣柜、设置、弹窗、逃逸控制台）一键在经典 MC 原版容器风与半透明翠绿高光「深绿风格」间切换。

### 改进

- **路径点管理重构为 ClickGUI 自由可拖放多栏浮窗**：
  - 每个分组恢复为独立悬浮窗口，首次自动按横向均衡多列瀑布流排布，支持任意拖拽位置、原地展开/收起、组内独立滚动、组内拖拽排序与右键菜单，并提供顶栏「重排」一键归位。
  - 严格引入 4px 拖拽死区与独立位置持久化，彻底避免轻点标题栏引发窗口意外位移。

## [5.0.2] — 2026-12-05

### 修复

- **添加路径点 / 添加分组巨大灰白框**：修复 `EditWaypointScreen` 与 `EditGroupScreen` 将 `context.fill(x0, y0, x1, y1, color)` 误传为 `(x, y, size, size)` 反向矩形的问题。
- **路径点标题点击触发 UI 位移**：去掉自由浮窗拖拽无死区与 `relayoutWindows()` 强制重排，重构为左栏分组导航 + 右栏手风琴原地展开/折叠。
- **MC 26.3 SDL3 左键点击失效**：修正 `EditWaypointScreen` 与 `AutoEscapeScreen` 自绘交互区域 `button == 0` 误判为 `LEFT_BUTTON = 1`。
- **通用设置入口遮挡与重叠**：修复 `ToolsSettingsScreen` 先 `super` 后画实心面板盖死全部入口按钮、底部提示重叠，以及进入 `AutoEscapeScreen` 未传父界面问题。
- **异步延迟确认串服与渲染细节**：`AutoEscapeManager`、`HealthMonitorManager` 及 `WaypointScreen` 延迟确认增加连接实例校验；修复 `WardrobeScreen` 首帧淡入闪黑、`LocalLoadout` 槽位大小写规范化与 `revision()` 维护、`CosmeticAssets.invalidate()` 级联清理、缺失翻译键及豆腐块字符问题。

### 改进

- **MC 原版容器 UI 风格重构**：统一重构 `WardrobeScreen`、`WaypointScreen`、`EditWaypointScreen`、`EditGroupScreen`、`ImportConfirmScreen`、`WaypointSettingsScreen`、`AutoEscapeScreen`、`ToolsSettingsScreen` 与 `ConfirmScreen`。
- **3D 立体时装缩略图与旋转展示**：新增 CPU 软光栅 `CosmeticThumbnailRenderer`，为衣柜卡片与右侧展示槽提供 3D 立体渲染与左键拖拽旋转，并新增「全部脱下」、搜索清空与键盘导航。

## [5.0.1] — 2026-11-28

### 修复

- **5.0.0 启动即崩溃**：`vmtools.mixins.json` 的 `package` 误设为 `com.venus.tools`，
  把整个包声明成了 mixin 包。按 Mixin 规则，落在该前缀下的类不能被直接引用，
  于是入口点 `com.venus.tools.ToolsClient`（client）与
  `com.venus.tools.common.integration.ModMenuIntegration`（modmenu）双双被拒绝加载，
  抛出 `IllegalClassLoadError: ... is in a defined mixin package com.venus.tools.*`，
  游戏在 Initializing game 阶段崩溃。
- 修复方式：把 mixin 配置拆成两个文件，各自只覆盖真正的 mixin 子包：
  - `vmtools.mixins.json` → `package: com.venus.tools.mixin`（`LocalPlayerMixin`）
  - `vmtools.fashion.mixins.json` → `package: com.venus.tools.fashion.mixin`
    （13 个时装 mixin + `ping` 子包下 2 个标点 mixin）
  - `fabric.mod.json` 的 `mixins` 数组同时声明这两个文件。
  未移动任何 `.java` 文件，也未改动任何 `package` 声明。

## [5.0.0] — 2026-11-18

**三合一重大重构**：把 VMTools 4.1.0、VMFashion 2.0.1 与 VMPing 0.1.0 合并为单一模组。

### ⚠️ 破坏性变更（升级必读）

- **需要 GeckoLib 5.5.7+**：5.0 起是**必需依赖**（时装 3D 渲染引擎）。
  不装的话 Fabric Loader 会拒绝加载整个模组 —— 连路径点都用不了。
  这是合并的固有代价：GeckoLib 类型直接暴露在 `CosmeticAssets.Entry` 等 public API 上，
  做软依赖需要重建整套几何中间表示（约 400~600 行），且会破坏渲染层的"稳态零分配"设计。
- **必须删除旧 jar**：`vmfashion-*.jar` 与 `vmping-*.jar`。
  留着会与 5.0 同时注册按键与 HUD，导致启动崩溃或按键失效。
  5.0 启动时会检测并在聊天栏给出提示。
- **mod id 保持 `vmtools`**：不是新 id，所以玩家的 Mod Menu 认知与路径点数据关联都不变。
- **只支持 Minecraft 26.3**：不再提供 1.21.11 / 26.1 / 26.2 版本。
  时装用的 GeckoLib 5.x 与标点用的 `HudElementRegistry` / `GuiGraphicsExtractor`
  都是 26.x API，回移植等于重写。旧版本分支保持冻结，仍可用 4.x。

### 新增

- **3D 时装系统**（原 VMFashion 2.0.1）
  - GeckoLib 5 渲染：Bedrock 几何模型、骨骼动画、emissive 发光层、逐面遮罩
  - 衣柜界面（K 键）：卡片式浏览、分类筛选、搜索、穿戴/卸下
  - 云端同步：MC 账号认证 → Bearer token → 跨设备穿戴同步
  - 时装包：内置官方包（深渊龙翼）+ 服务端下发 + 本地安装，含签名校验与安全解压
- **标点轮盘**（原 VMPing，实际来自 VMFashion 2.0 内置版）
  - 鼠标中键按住弹出 5 扇区轮盘（注意/危险/物品/集合/求助）
  - 同服玩家实时可见（HTTP 中继，延迟 100–250ms），服务器零安装
  - 世界标记渲染：类型图标 + 距离 + 标点者名字；屏幕外画边缘方向箭头
  - 降级可用：中继不可用/单机/局域网/离线账号 → 自动退化为本地标点
  - 认证复用时装会话，只需登录一次
- **统一设置入口**：Mod Menu 的「配置」按钮指向导航页（路径点/时装/衣柜/标点/逃逸）。
  此前 VMTools 完全没有 ModMenu 集成，玩家在模组列表里看不到配置入口。
- **统一命令树**：`/vmtools` 根命令 + `waypoint`/`fashion`/`ping` 子命令。
  **保留 `/vmfashion` 别名** —— 老教程里写的都是它。
- **数据自动迁移**：旧的 `config/vmtools.json`、`config/vmtools/`、`config/vmfashion/`
  首次启动自动搬到 `config/toolsmod/`，旧文件**永不删除**（保留作回退）。

### 变更

- **配置统一**：`config/toolsmod/config.json` 单一文件 + 4 区块
  （`common` / `waypoint` / `fashion` / `ping`）。
  自动逃逸与血量监控保持独立文件 —— 它们的 Manager 在构造函数里读盘，
  并进主配置会形成"主配置必须先加载才能构造 Manager"的顺序耦合。
- **按键分类统一**：三个旧分类（`vmtools.main` / `vmfashion.main` / `vmping.main`）
  合并为一个 `vmtools:main`，值改为 `Venus Mc Tools`。
  **三个按键的翻译键一个都没改**（`key.vmtools.waypoints` / `key.vmfashion.open_wardrobe` /
  `key.vmfashion.ping`）—— Minecraft 把键位存成 `options.txt` 里的 `key_<翻译键>:<键码>`，
  改键名会让玩家的自定义键位全部失效。
- **包结构重构**：`com.venus.tools.{common,waypoint,escape,fashion,mixin}`。
  合并前 8 组同名类（ChatUtil / FileUtil / UIState / ConfirmScreen / SearchField /
  ToastWidget / VanillaStyle / SettingsScreen）逐组 diff 后取并集或抽公共基类。
- **mixin 合并**：16 个（VMTools 1 + VMFashion 13 + ping 2），
  `injectors.defaultRequire` 取 `0` —— 16 个注入点里任一失配不该让整个客户端起不来。
  这是主动改变已发布行为（VMFashion 2.0.1 的 jar 是严格模式 `1`）。
- **原子写配置**：`ToolsConfig.save()` 改用 tmp + `ATOMIC_MOVE`
  （从原 VMPing 抄回的健壮性改进，原 VMFashion 是非原子写）。
- **坏配置备份**：JSON 解析失败时把坏文件改名为 `.broken` 而不是直接丢弃。

### 修复（合并过程中发现并修正）

- **13 处硬编码旧路径**：多个文件仍写死 `config/vmfashion/` 或 `config/vmtools/`，
  不改会导致 session token / 时装包 / 路径点 / UI 状态写回旧目录，
  与迁移逻辑打架。全部改走 `ToolsPaths`。
- **`UIState` 字段名不兼容**：VMTools 版叫 `groupRenderOrder`，VMFashion 版叫 `renderOrder`。
  直接换类会让老玩家的分组层级顺序被重置。用
  `@SerializedName(alternate = "groupRenderOrder")` 同时接受两个名字。
- **`VanillaStyle` 两份结构不兼容**：VMTools 版是 public + 16 个色板常量 + 无 alpha 签名，
  VMFashion 版是包私有 + 零常量 + 带 alpha 参数。路径点界面 9 个文件约 60 处调用依赖前者，
  直接换会编译失败上百处。以 VMTools 版为骨架并补 alpha 重载。
- **`PingStore` 并发游标**：VMPing 版的 `volatile long` 先查后改在并发下会让游标回退；
  VMFashion 版已改 `AtomicLong.accumulateAndGet`，合并保留后者。
- **`MinecraftPickBlockMixin` 守卫失效**：VMPing 版只判 `isOpen()`，但 26.3 的
  `Minecraft#tick()` 只在 `gui.screen() == null` 时调 `handleKeybinds()`，
  而轮盘在 tick 末尾才打开 —— 导致守卫永不成立，每次标点都顺带选取方块。
  VMFashion 版加了 `pingKey.isDown()` 兜住，合并保留后者。

### 移除

- 5 个零引用死配置字段（原 VMTools `ModConfig`）：
  `confirmBeforeTeleport` / `uiScale` / `animationDuration` /
  `showWaypointColors` / `showUseCount`。
  搬过来会让新配置里出现 5 个"改了没反应"的开关。
- 3 个死语言键：`key.vmtools.quick_teleport`（代码零引用）、
  `key.vmping.ping`（被 `key.vmfashion.ping` 取代）、`vmping.name`。
- 重复类：`fashion/util/FileUtil`、`fashion/util/ChatUtil`（零引用，common 版本已取代）。

### 测试

- 新增 `LegacyConfigMergerTest`（9 个用例）：覆盖旧配置字段的分区正确性、
  ping 子对象整块搬运、类型不匹配容错、迁移报告统计。
- 合并后共 136 个 client 源文件、约 32,700 行代码。

### 已知限制

- **无头环境无法验证的部分**：真机渲染、标点多人同步、16 个 mixin 的实际注入、
  数据迁移的真实场景。这些在 CI 里跑不了，需真机冒烟（清单见
  `docs/merge-plan/03-review-risks.md` §5）。
- **时装包签名公钥**仍是 32 字节全零占位值（继承自 VMFashion 2.0.1），
  生产使用前需替换（见 `docs/merge-plan/01-architecture.md`）。

---

## [4.1.0] — 2026-11-12（原 VMTools，已并入 5.0）

界面重做为原版容器风格 + 无头 UI 预览器。

## [4.0.2] — 2026-11（原 VMTools，已并入 5.0）

多版本支持（1.21.11 / 1.21.6 / 26.1 / 26.2 / 26.3）。

## [2.0.1] — 2026-11-10（原 VMFashion，已并入 5.0）

第 7 轮全栈审查修复。含 v2.0 合订版（VMPing 标点功能并入）。

## [0.1.0] — 2026-11-02（原 VMPing，已归档）

首个公开版本：MC 26.3 纯客户端标点轮盘。功能已被 VMFashion 2.0 内置版完全覆盖且更完善，
该仓库保持归档、不再更新。
