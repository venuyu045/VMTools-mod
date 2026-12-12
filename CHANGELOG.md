# 更新日志

本文件格式遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，
版本号遵循[语义化版本](https://semver.org/lang/zh-CN/)。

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
