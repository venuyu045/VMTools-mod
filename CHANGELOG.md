# 更新日志

本文件格式遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，
版本号遵循[语义化版本](https://semver.org/lang/zh-CN/)。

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
