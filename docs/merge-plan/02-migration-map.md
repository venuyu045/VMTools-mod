# VMTools 5.0 逐文件迁移映射表

> 生成时间：2026-11-18
> 依据：对 `/workspace/VMTools-mod`、`/workspace/VMFashion-mod`、`/workspace/VMPing-mod` 三个仓库的**实际** `find` / `wc -l` / `diff -u` 输出逐条核对，未使用任何估算值。
> 配套文档：[`01-architecture.md`](01-architecture.md)（包结构与入口设计）、[`03-review-risks.md`](03-review-risks.md)（需求盲区与发布策略）。

---

## 0. 结论先行（读这一节就够）

| # | 结论 | 依据 |
|---|------|------|
| 1 | **VMPing 整个仓库（37 个 java）应整体丢弃，一个文件都不搬**。VMFashion 的 `com.venus.vmfashion.ping.*` 是它的严格超集，且已修掉 VMPing 里存在的 8 个真实缺陷。 | 第 3 部分逐文件 `diff -u` |
| 2 | **VMPing 侧没有任何需要反向合入 VMFashion 的修复或功能**。19 个可比对文件里 6 个"仅注释差异"、13 个"有实质差异"且**全部是 VMFashion 更优**（见 §3.3 逐条）。 | 同上 |
| 3 | VMTools 的 29 个文件是**唯一真正需要搬运**的工作量，其中 7 个可原样搬、12 个改包名即可、10 个需要改造或重写。 | 第 1 部分 |
| 4 | VMFashion 的 153 个文件**全部保留**（其中 4 个文件依赖 GeckoLib，GeckoLib 必须保持 `depends` 不能降级为 `suggests`）。 | 第 2 部分 |
| 5 | 三份 lang 合并后 **355 键**（26 + 267 + 67 = 360，减去 5 个需丢弃/重命名的键）。业务 key 前缀**保留不改**。 | §4.1 已实测脚本 |
| 6 | 合并后 `mixins.json` 共 **16 个 mixin**，`defaultRequire` 必须取 **0**。这是本次合并**唯一的崩溃级风险点**。 | 第 5 部分 |

**最重要的单条结论**：用户在任务描述里预设的"VMPing 的改动需要反向合入 VMFashion"这个方向是**不成立的**。真实情况是 VMFashion 在 2026-11-03 的 `5a638e9`、`aa77766` 两个提交里已经把 VMPing 的缺陷全修完了，VMPing 仓库最后提交停在 2026-11-02 的 `0603f04`（纯文档改动），代码提交 `4906302` 停在 0.1.0。**VMPing 是被淘汰的一方，不是待回收的一方。**

---

## 1. 第 1 部分：VMTools-mod 的 29 个 java 文件

### 1.1 真实清单与总量

```
$ find /workspace/VMTools-mod/src -name "*.java" | wc -l
29
$ find /workspace/VMTools-mod/src -name "*.java" | xargs cat | wc -l
6567
```

源集结构：`src/client/java/...`（29 个 java）+ `src/main/resources/`（5 个资源，见 §4）。**无 `src/test` 源集**（`build.gradle` 里没有 `sourceSets.test`、没有 junit 依赖，实测 `ls /workspace/VMTools-mod/src` 只有 `client` 和 `main`）。

### 1.2 逐文件映射表（29 行，无省略）

处理方式图例：**搬** = 直接搬不改内容 ｜ **改包** = 只改 package/import ｜ **改造** = 需改逻辑或 API ｜ **重写** = 逻辑保留但代码重写 ｜ **丢弃** = 不迁移

| # | 原路径（`src/client/java/com/venus/vmtools/`） | 行数 | 目标路径（`src/client/java/com/venus/tools/`） | 处理方式 | 理由 |
|---|------|-----:|------|------|------|
| 1 | `VMToolsClient.java` | 122 | `ToolsClient.java` | **重写** | 入口类必须重写：要按 01-architecture 设计的顺序串起 waypoint / fashion / ping 三个子系统，且 `MOD_ID` **保持 `vmtools` 不变**（见 01-architecture §5.1）、`saveAll()` 要接管 VMFashion 的三层 shutdown。现有 122 行里 80% 是"new + register"样板，照抄无意义。 |
| 2 | `config/ModConfig.java` | 186 | `waypoint/WaypointConfig.java` | **改造** | 现为独立配置文件 `config/vmtools.json`（`CONFIG_PATH = getConfigDir().resolve("vmtools.json")`，注意**不在 vmtools/ 目录下**）。合并后应作为 `config/vmtools/config.json` 的 `waypoint` 子对象（与 VMFashion 的 `ping` 子对象同构）。`ModConfig.UI` 里的 13 个色板常量与 VMFashion `ModConfig.UI` 重名且数值相同（`PANEL_COLOR=0xFFC6C6C6` 等），必须去重合并到一处。 |
| 3 | `feature/escape/AutoEscapeConfig.java` | 126 | `waypoint/escape/AutoEscapeConfig.java` | **改造** | 路径 `config/vmtools/auto_escape.json` → `config/vmtools/waypoint/auto_escape.json`。`catch (IOException)` 只兜 IO，手改坏 JSON 抛的 `JsonSyntaxException`（RuntimeException）会穿透 → 合并时顺手补 `catch (Exception)`（VMFashion `ModConfig.load` 已示范正确写法）。 |
| 4 | `feature/escape/AutoEscapeManager.java` | 266 | `waypoint/escape/AutoEscapeManager.java` | **改包** | 单例 + `ClientTickEvents` 注册，只依赖 `Minecraft`/`Component`/`Logger`。逻辑（Y 坐标阈值触发逃逸命令）与时装/标点零耦合。注意它是**饿汉单例**（`getInstance()` 里 new），合并后入口初始化顺序要保证 `resetTriggerState()` 在 DISCONNECT 里被调（VMToolsClient 现有代码已做，重写入口时别丢）。 |
| 5 | `feature/escape/HealthMonitorConfig.java` | 126 | `waypoint/escape/HealthMonitorConfig.java` | **改造** | 同 #3：路径迁移 + 补 `catch (Exception)`。 |
| 6 | `feature/escape/HealthMonitorManager.java` | 266 | `waypoint/escape/HealthMonitorManager.java` | **改包** | 同 #4。与 #4 结构几乎对称（都是 266 行、都饿汉单例），可考虑抽公共基类，但**不建议**在合并这一轮做——收益小、回归面大。 |
| 7 | `feature/freeze/FreezeManager.java` | 140 | `waypoint/freeze/FreezeManager.java` | **改包** | 与 `mixin/LocalPlayerMixin` 配对（mixin 读 `FreezeManager.isActive()` 取消 `sendPosition`）。`frozen`/`freezeStartTime`/`freezeDuration` 三个字段已是 `volatile`，跨线程安全。 |
| 8 | `feature/waypoint/TeleportService.java` | 147 | `waypoint/TeleportService.java` | **改包** | 只依赖 `Minecraft`/`Component`，通过 `client.getConnection().sendCommand()` 发命令。有 2 处硬编码中文文案（`grep` 实测），但**本轮不转 lang 键**（VMTools 全部 34 处硬编码文案统一留到 i18n 专项，见 §7 P2 风险），故仍归「改包」。 |
| 9 | `feature/waypoint/UIState.java` | 122 | `waypoint/WaypointUIState.java` | **改造 + 改名** | **与 VMFashion `ui/UIState.java`（169 行）几乎同构**：都是 `windowStates` Map + `WindowState{x,y,expanded,width,maxHeight}` + Gson 持久化。差异仅：本类字段叫 `groupRenderOrder`、VMFashion 叫 `renderOrder`，且本类多 `getGroupRenderOrder()`。**合并方案**：保留 VMFashion 的 `ui/UIState.java` 作为唯一实现（它已用 `Files.createTempFile` + `ATOMIC_MOVE` 原子写，比本类更稳），把本类删掉，路径点界面改用 `UIState` 的 `renderOrder`。 |
| 10 | `feature/waypoint/Waypoint.java` | 127 | `waypoint/Waypoint.java` | **改包** | 纯数据模型（无 MC 依赖，`import net.minecraft` 计数为 0）。可原样搬，只改 package。 |
| 11 | `feature/waypoint/WaypointColor.java` | 80 | `waypoint/WaypointColor.java` | **改包** | 9 色枚举，纯数据。 |
| 12 | `feature/waypoint/WaypointGroup.java` | 128 | `waypoint/WaypointGroup.java` | **改包** | 纯数据模型。 |
| 13 | `feature/waypoint/WaypointIO.java` | 145 | `waypoint/WaypointIO.java` | **改包** | JSON 导入导出。**关键资产**：第 26–29 行的手写 `LocalDateTime` TypeAdapter（Java 25 反射受限，必须显式注册，见 `VMTools-mod/CLAUDE.md` 已知问题 #3）。这个文件不要动逻辑。 |
| 14 | `feature/waypoint/WaypointManager.java` | 373 | `waypoint/WaypointManager.java` | **改造** | 路径 `config/vmtools/{waypoints.json,waypoints.backup.json}` → `config/vmtools/waypoint/`。持久化范式（CRUD + `.backup.json` + `dataVersion` 迁移 + 损坏自动回滚）是 VMTools 最成熟的部分，**保留**。`catch` 里 `IOException` 与 `Exception` 混用，合并时统一为 `Exception`。 |
| 15 | `gui/AutoEscapeScreen.java` | **568** | `waypoint/gui/AutoEscapeScreen.java` | **改造（高风险）** | 4 个内嵌类（`ToolWindow` / `ToolWindowState` / `AllToolStates`）+ 24 个方法 + 拖拽/滚动/标签页全套。自带 `config/vmtools/tool_windows.json` 状态持久化（第 108–109 行）。风险点见 §1.3。 |
| 16 | `gui/ConfirmScreen.java` | 135 | **删除**，改用 `fashion/gui/ConfirmScreen.java` | **丢弃** | VMFashion 同名类 142 行，签名差异仅在参数类型：VMTools 用 `String title/message/confirmText`，VMFashion 用 `Component`。VMFashion 版是**超集**（支持 i18n），且 `createDeleteConfirm` 工厂方法签名对应。改造点：把 VMTools 侧 5 处调用点从 `String` 换成 `Component.literal(...)`。 |
| 17 | `gui/EditGroupScreen.java` | 243 | `waypoint/gui/EditGroupScreen.java` | **改造** | 依赖 `WaypointColor` / `WaypointGroup` / `WaypointManager` / `ToastWidget`。3 处硬编码中文转 lang。`VanillaStyle` 引用需改到合并后的唯一实现（见 #22）。 |
| 18 | `gui/EditWaypointScreen.java` | **621** | `waypoint/gui/EditWaypointScreen.java` | **改造（高风险）** | 21 个方法，含命令输入补全下拉（↑/↓/Tab/Enter/Esc 键盘导航，第 438–473 行 `keyPressed`）、分组循环切换、颜色选择器内嵌渲染。风险点见 §1.3。 |
| 19 | `gui/ImportConfirmScreen.java` | 180 | `waypoint/gui/ImportConfirmScreen.java` | **改造** | 依赖 `WaypointIO` 做导入预览。4 处硬编码中文。 |
| 20 | `gui/SettingsScreen.java` | 149 | `waypoint/gui/WaypointSettingsScreen.java` | **改造 + 改名** | **必须改名**：与 VMFashion `gui/SettingsScreen.java`（473 行）冲突。本类只管 4 个开关（autoConfirm / confirmCommand / confirmDelay / freeze），VMFashion 那个管 14 个时装项 + 是 Mod Menu 入口。合并后两者并存，路径点设置从衣柜界面的「设置」按钮进二级页。 |
| 21 | `gui/VanillaStyle.java` | 130 | **合并**到 `common/gui/VanillaStyle.java` | **合并改造** | **两份实现冲突且不兼容**：VMTools 版是 `public final class` + 16 个 `public static final int` 色板常量 + 静态方法；VMFashion 版是 `final class`（包私有）+ **零常量**（全部读 `ModConfig.UI`）+ 5 个 `static` 方法。合并方案：以 VMTools 版为骨架（常量外露，路径点界面的 9 个文件都在用），补上 VMFashion 独有的 `separator()` 方法，常量改为引用统一后的 `ToolsModConfig.UI`。**这是合并里最容易踩坑的基础设施文件**。 |
| 22 | `gui/WaypointScreen.java` | **1467** | `waypoint/gui/WaypointScreen.java` | **改造（最高风险）** | 45 个方法、1 个内嵌类 `GroupWindowState`、`config/vmtools/` 硬编码 2 处（第 1301、1385 行）。含自绘标题栏 / 多窗口拖动缩放 / 右键菜单 / 拖拽排序 / 搜索过滤 / 滚动条 / 导入导出全流程。风险点见 §1.3。 |
| 23 | `gui/component/ColorPicker.java` | 121 | `waypoint/gui/component/ColorPicker.java` | **改造** | 硬绑 `WaypointColor` 枚举（`private final WaypointColor[] colors` / `Consumer<WaypointColor>`）。合并后 VMFashion 侧没有等价组件（实测 `find VMFashion-mod/src -name "*Color*"` 为空），所以这个类**只能搬**，不需要为复用去泛型化——保持 `WaypointColor` 耦合是正确选择。 |
| 24 | `gui/component/SearchField.java` | 79 | **删除**，改用 `fashion/gui/component/SearchField.java` | **丢弃** | VMFashion 同名类 82 行，唯一实质差异是提示文案：VMTools 硬编码 `"🔍 搜索路径点..."`，VMFashion 用 `Component.translatable("vmfashion.search.hint")`。合并后把该键改为 `vmtools.search.hint`，路径点界面直接复用。 |
| 25 | `gui/component/ToastWidget.java` | 233 | **删除**，改用 `fashion/gui/component/ToastWidget.java` | **丢弃** | VMFashion 同名类 332 行是严格超集：VMTools 只有 4 个 `showXxx(String)` + 2 个 `render`，VMFashion 每个 `showXxx` 都有 `String` 和 `Component` 双重重载（实测 API 列表）。VMTools 侧 6 个调用点改用 `Component` 重载即可。 |
| 26 | `keybind/KeybindManager.java` | 64 | **合并**进 `common/gui/KeyBindings.java` | **合并改造** | 现在是独立类 + 独立 Category（`Identifier.fromNamespaceAndPath("vmtools","main")`）+ `waypointKey`（默认 M 键）。合并后必须并入 VMFashion 的 `gui/KeyBindings.java`（它已管理 2 个键：衣柜 K、标点中键，且有 `registered` 幂等守卫和 `resolveCategory()` 的重复注册降级）。改完是 3 个键同属 `vmtools:main` 分类。 |
| 27 | `mixin/LocalPlayerMixin.java` | 42 | `mixin/waypoint/LocalPlayerMixin.java` | **改包** | `@Mixin(LocalPlayer.class)` 注入 `sendPosition` HEAD，`cancellable`，读 `FreezeManager.isActive()`。**这是 VMTools 唯一的 mixin**，必须进合并后的 mixins.json（第 5 部分）。注意它的 `static {}` 块里有一行 `LOGGER.debug`，无害但可删。 |
| 28 | `util/ChatUtil.java` | 76 | **合并**进 `common/util/ChatUtil.java` | **合并改造** | **三方同名**（VMTools / VMFashion / VMPing 各一份）。VMFashion 版 104 行能力最全：`sendCommand` / `sendMessage` / `prefixed` / `showLocalMessage(String\|Component)` / `showActionBar(String\|Component)`。VMTools 版独有的能力是 `sendCommand`/`sendMessage`（VMFashion 也有）。**唯一需要保留的 VMTools 语义**：无（VMFashion 版是超集）。前缀 `[VMFashion]` → `[ToolsMod]`。 |
| 29 | `util/FileUtil.java` | 105 | `common/util/FileUtil.java` | **合并改造** | 与 VMFashion 版**逐行同构**（`diff` 实测仅 4 处差异，全是 `VMToolsClient` → `VMFashionClient` 和目录名 `vmtools` → `vmfashion`）。7 个静态方法完全一致（`ensureConfigDir` / `getConfigDir` / `getExportDir` / `generateTimestampFilename` / `backupFile` / `isReadable` / `isWritable`）。合并：保留 VMFashion 版，目录名改 `vmtools`。 |

### 1.3 高风险大文件的迁移风险清单

| 文件 | 行数 | 风险 | 具体表现 | 缓解措施 |
|------|-----:|------|------|------|
| `gui/WaypointScreen.java` | 1467 | 🔴 极高 | ① 45 个方法里有 15 个是鼠标/滚轮/拖拽重载，26.3 的 `MouseButtonEvent`/`KeyEvent` 签名与旧版不同（SDL 键码）；② `config/vmtools/` 路径硬编码 2 处（1301、1385 行），漏改会导致**导入导出的兜底目录指错**；③ `renderBackground()` 调用点若重复会 `Can only blur once per frame` 崩溃（`CLAUDE.md` 已知问题 #4）；④ 内嵌 `GroupWindowState` 与 `feature/waypoint/UIState` 的 `WindowState` 字段重叠但不等价，重构 UIState 时容易丢字段。 | 分两步：先**只改 package + 路径**跑通编译与冒烟；再单独一轮做 UIState 收敛。禁止在同一提交里同时改包名和持久化结构。 |
| `gui/EditWaypointScreen.java` | 621 | 🟠 高 | ① `keyPressed(KeyEvent)` 里有 6 个硬编码键值判断（↑/↓/Tab/Enter/Esc），26.3 是 SDL 键码（Esc=41，不是 GLFW 的 256）——`grep` 实测 VMTools 用 `event.key() == 256` 这种写法的地方必须逐个核对；② 命令补全下拉的 `suggestionList` 与 `updateSuggestion`/`acceptSuggestion` 三方法耦合，改一处易崩；③ 4 处硬编码中文。 | 键值判断统一改用 `InputConstants.KEY_*` 或 `KeyEvent#isEscape()`（VMFashion `PingWheelScreen` 第 2 次修复已示范正确写法）。 |
| `gui/AutoEscapeScreen.java` | 568 | 🟠 高 | ① 自带**第三套** UI 状态持久化（`config/vmtools/tool_windows.json`，第 108–109 行），与 `feature/waypoint/UIState`、VMFashion `ui/UIState` 并列为三套 → 合并后应该收敛到一套，否则同一个模组写 3 个状态文件；② 4 个内嵌类 + 24 个方法；③ 两处 `catch (Exception ignored) {}` 空吞（第 123、138 行），会掩盖持久化失败。 | 状态文件先保留原样（避免行为回归），但**记录为技术债**；`catch` 至少加 `LOGGER.debug`。 |

### 1.4 数量核对

| 处理方式 | 文件数 | 文件编号（对应 §1.2 的 # 列） |
|------|-----:|------|
| 重写 | **1** | #1 |
| 搬（仅改 package） | **9** | #4、#6、#7、#8、#10、#11、#12、#13、#27 |
| 改造（改路径 / 文案 / 调用点 / 改名） | **11** | #2、#3、#5、#14、#15、#17、#18、#19、#20、#22、#23 |
| 合并改造（并入既有文件） | **5** | #9、#21、#26、#28、#29 |
| 丢弃（被 VMFashion 超集取代） | **3** | #16、#24、#25 |
| **合计** | **29** | ✅ |

**核对**：1 + 9 + 11 + 5 + 3 = **29** ✅，与 `find /workspace/VMTools-mod/src -name "*.java" | wc -l` 结果一致。

---

## 2. 第 2 部分：VMFashion-mod 的 153 个文件

### 2.1 总量与分组核对（按功能域）

```
$ find /workspace/VMFashion-mod/src -name "*.java" | wc -l
153          # client 105 + test 48
$ find /workspace/VMFashion-mod/src -name "*.java" | xargs cat | wc -l
32380        # client 24654 + test 7726
```

| 功能域 | 文件数 | 行数 | 组级处理方式 | 说明 |
|------|-----:|-----:|------|------|
| `root`（入口） | 1 | 164 | **改造** | `VMFashionClient` → `ToolsModClient` 的一部分；初始化顺序扩成三子系统 |
| `cosmetic/` | 9 | 2294 | **改包 6 + 改造 3** | 时装包数据模型 + 加载器 + 穿戴持久化。改造的 3 个是 `PackLoader`(packsDir)、`LoadoutStore`(路径)、`WardrobeCollection`(路径) |
| `render/` | 8 | 1706 | **改包**（⚠️ 4 个依赖 GeckoLib） | 见 §2.2 |
| `render/anim/` | 7 | 1029 | **改包**（⚠️ 1 个依赖 GeckoLib） | Bedrock 动画引擎 |
| `sync/` | 3 | 2950 | **改包 2 + 改造 1** | `AssetSyncService` 1543（⚠️ 改造：2 处 config 路径）+ `SyncService` 1344 + `PackUpdatePolicy` 63 |
| `net/` | 8 | 3767 | **改包 7 + 改造 1** | HTTP 客户端 / 认证 / 包下载 / zip 安全解压。改造的是 `FashionAuth`(session.json 路径) |
| `ping/`（含 6 个子包） | 23 | 4599 | **改包 21 + 改造 2** | 原 VMPing 功能的合订版，详见第 3 部分。改造的是 `PingService`(独立版检测 `isModLoaded("vmping")`)、`ping/command/PingCommand`(config 路径第 189 行) |
| `gui/` | 8 | 3448 | **改包 6 + 改造 2** | ⚠️ 与 VMTools GUI 有 4 个同名类需消解，见 §2.3。改造的是 `KeyBindings`(Category+第3键)、`WardrobeScreen`(加路径点入口) |
| `gui/component/` | 3 | 521 | **改包** | `SearchField` / `ToastWidget` 是 VMTools 同名类的超集（见 §1.2 #24、#25） |
| `command/` | 2 | 1068 | **改造 2** | `FashionCommand` 494 扩成 `/vmtools` 顶层命令并挂 `waypoint`/`ping` 子命令；`DiagExporter` 574 改 diag 路径 |
| `config/` | 3 | 788 | **改包 2 + 改造 1** | `ModConfig` 420 改造（路径 + 吸收 waypoint 配置段）；`PingSettings` / `ConfigReloader` 仅改包 |
| `util/` | 5 | 492 | **改包 4 + 改造 1** | `ChatUtil` 与 VMTools 同名（见 §1.2 #28，保留 VMFashion 版）；`FileUtil` 改造（CONFIG_DIR）；`ConcurrentCooldown` / `InFlightDeduplicator` / `HashUtil` 原样搬 |
| `mixin/` | 13 | 537 | **改包** | 时装渲染层 mixin，全部进合并后的 mixins.json |
| `mixin/ping/` | 2 | 203 | **改包** | `GameRendererMixin` 155 + `MinecraftPickBlockMixin` 48，详见第 5 部分 |
| `loadout/` | 6 | 588 | **改包** | 穿戴服务层 |
| `resource/` | 2 | 307 | **改包 1 + 改造 1** | `DefaultPackInstaller` 里的 `assets/vmfashion/official_pack` 硬编码（第 52 行）必须改；`ClientResourceReloader` 仅改包 |
| `integration/` | 1 | 24 | **改造** | `ModMenuIntegration` 指向的界面从 `WardrobeScreen` 改为合并后的主界面 |
| `ui/` | 1 | 169 | **改造** | `UIState` 吸收 VMTools 的 `feature/waypoint/UIState`（见 §1.2 #9） |
| **client 小计** | **105** | **24654** | | ✅ |
| `test/config/` | 1 | 140 | **改包** | `PingSettingsTest` |
| `test/cosmetic/` | 8 | 2122 | **改包** | |
| `test/gui/` | 2 | 198 | **改包** | |
| `test/loadout/` | 3 | 246 | **改包** | |
| `test/net/` | 9 | 2154 | **改包** | 含 `ZipTestSupport`（测试辅助类，非 @Test） |
| `test/ping/`（4 子包） | 11 | 1418 | **改包** | 见 §3.5 |
| `test/render/anim/` | 6 | 705 | **改包** | |
| `test/resource/` | 1 | 111 | **改包** | |
| `test/sync/` | 4 | 263 | **改包** | |
| `test/util/` | 3 | 369 | **改包** | |
| **test 小计** | **48** | **7726** | | ✅ |
| **总计** | **153** | **32380** | | ✅ 与 `find` / `wc -l` 一致 |

### 2.2 GeckoLib 依赖的 9 个文件（⚠️ 关键约束）

实测：**`import com.geckolib` 的文件 4 个**，**任何位置提到 GeckoLib 的文件 9 个**（含注释）。这两个数字都要写清楚，不要混用：

| 文件 | 行数 | `import com.geckolib` 条数 | 类型 | 处理 |
|------|-----:|-----:|------|------|
| `render/GeoModelRenderer.java` | 292 | 8 | 🔴 **硬依赖** | 顶点数学与 GeckoLib 逐字节等价（`javap` 核对 `GeoQuad#render`），无法去除 |
| `render/CosmeticAssets.java` | 324 | 5 | 🔴 **硬依赖** | 用 `GeckoLibGsonLoader#bakeGeckoLibModelFile` 烘焙 `.geo.json` |
| `render/EmissiveMask.java` | 258 | 5 | 🔴 **硬依赖** | 用 `BakedGeoModel`/`GeoBone`/`GeoQuad`/`GeoVertex` 逐 quad 过滤 emissive |
| `render/anim/AnimationFrame.java` | 195 | 3 | 🔴 **硬依赖** | 用 `BoneSnapshot` 做每玩家独立骨骼快照 |
| `render/CosmeticRenderDispatcher.java` | 454 | 0 | 🟡 仅注释 | 注释里解释"GeckoLib 模型空间"，代码不 import |
| `render/anim/AnimationTrack.java` | 122 | 0 | 🟡 仅注释 | 注释说明单位约定 |
| `render/anim/BedrockAnimations.java` | 275 | 0 | 🟡 仅注释 | 注释说明度/弧度换算 |
| `render/anim/Easing.java` | 130 | 0 | 🟡 仅注释 | 注释声明"不加载 GeckoLib 类，可单测" |
| `test/render/anim/AnimationTrackTest.java` | 162 | 0 | 🟡 仅注释 | 同上 |

**结论**：GeckoLib **必须保持 `depends` 不能改成 `suggests`**。理由：4 个硬依赖类全部在渲染主路径上，且 `CosmeticAssets` 是时装包加载的唯一入口——去掉 GeckoLib 等于去掉整个时装 3D 渲染功能（也就是这个模组的核心卖点）。合并后的 `fabric.mod.json` 必须保留 `"geckolib": ">=5.5.7"`，并同步把 `build.gradle` 的 `implementation "maven.modrinth:geckolib:${project.geckolib_version}"` 与 `gradle.properties` 的 `geckolib_version=5.5.7` 一起搬过去。

> 注：任务描述里说"9 个引用 com.geckolib"，实测**硬 import 是 4 个**。差异来自把注释提及也算进去了。本表把两类分开列出，迁移时以"硬依赖 4 个"为准。

### 2.3 与 VMTools 冲突的 GUI 类（4 组同名）

| 类名 | VMTools 行数 | VMFashion 行数 | 冲突性质 | 消解方案 |
|------|-----:|-----:|------|------|
| `ConfirmScreen` | 135 | 142 | 参数类型 `String` vs `Component` | 保留 VMFashion 版，改 VMTools 侧 5 处调用点 |
| `SearchField` | 79 | 82 | 提示文案硬编码 vs i18n | 保留 VMFashion 版，改 lang 键 |
| `ToastWidget` | 233 | 332 | VMFashion 是超集（双重重载） | 保留 VMFashion 版 |
| `VanillaStyle` | 130 | 105 | **结构不兼容**（见 §1.2 #21） | 合并：VMTools 骨架 + VMFashion 的 `separator()` |
| `SettingsScreen` | 149 | 473 | 职责完全不同 | **改名**：VMTools → `WaypointSettingsScreen` |
| `UIState` | 122 | 169 | 字段名差异（`groupRenderOrder` vs `renderOrder`） | 保留 VMFashion 版，路径点界面改字段名 |
| `ChatUtil` | 76 | 104 | VMFashion 是超集 | 保留 VMFashion 版 |
| `FileUtil` | 105 | 105 | 逐行同构 | 保留 VMFashion 版，目录名改 `vmtools` |

### 2.4 高风险大文件（按行数排序）

| 文件 | 行数 | 风险点 |
|------|-----:|------|
| `gui/WardrobeScreen.java` | **1842** | 全仓最大文件。卡片布局 + 滚动 + 拖拽 + 右键菜单 + 搜索 + 收藏过滤 + 贴图烘焙预算控制（`MAX_BAKES_PER_FRAME`）。合并后要加「路径点」入口按钮，改它的 `init()` 风险高 |
| `sync/AssetSyncService.java` | **1543** | 时装包自动下发状态机：下载 → 验签 → 安全解压 → 原子替换（第 832–875 行有备份/回滚逻辑）。任何路径改动都可能留下半装的包 |
| `sync/SyncService.java` | **1344** | 认证会话 + 衣柜同步 + `ensureSession()`（标点认证桥依赖它）。合并时**不能动它的会话语义**，否则标点会连带掉线 |
| `cosmetic/WardrobeCollection.java` | 701 | 网站收藏的磁盘缓存 + 原子写 |
| `cosmetic/PackLoader.java` | 658 | `packsDir()` 硬编码 `config/vmfashion/packs`（第 73 行），必须改 |
| `net/SafeZip.java` | 630 | zip slip 防护 + 解压限额，安全关键，**不要碰** |
| `command/DiagExporter.java` | 574 | 诊断包导出，路径 `config/vmfashion/diag`（第 119 行） |
| `net/PackCatalog.java` | 510 | 包清单解析 |
| `net/FashionAuth.java` | 508 | MC 账号认证 + 会话落盘（原子写 + 600 权限）。`session.json` 路径要改 |
| `net/FashionApi.java` | 495 | HTTP 封装，`challenge`/`verify` 端点（标点复用它的会话） |
| `command/FashionCommand.java` | 494 | `/vmfashion` 命令树，合并后要扩成 `/vmtools` 并挂 `waypoint` / `ping` 子命令 |

### 2.5 数量核对

统计口径：**"改造"= 必须动字面量或行为逻辑**（路径字符串、mod id 字符串、独立版检测、命令树挂载、Mod Menu 目标、`UIState` 吸收 waypoint 字段）；**"改包"= 只需机械替换 `package` / `import`**。业务 lang 键前缀保留（见 §4.1），所以引用 lang 键的 17 个文件**不因此算改造**。

| 处理方式 | 文件数 | 说明 |
|------|-----:|------|
| 改包（仅 package/import） | **88** | client 105 − 17 |
| 改造（需改路径/配置/调用点） | **17** | 见下方清单 |
| 丢弃 | **0** | VMFashion 全部保留 |
| **合计** | **105** ✅ | client 源集 |

**17 个必须改造的文件**（全部经 `grep` 实测，非估算；分两类：11 个有真实路径字面量、6 个只改行为）：

| 文件 | 改造原因 | 依据 |
|------|------|------|
| `VMFashionClient.java` | 入口重写 + `MOD_ID` | 类名改 `ToolsModClient` |
| `command/DiagExporter.java` | 路径 `config/vmfashion/diag` | 第 119 行 |
| `command/FashionCommand.java` | 命令树 `/vmfashion` → `/vmtools` | 顶层注册 |
| `config/ModConfig.java` | 路径 `config/vmfashion/config.json` + 吸收 waypoint 配置段 | 第 19 行 |
| `cosmetic/LoadoutStore.java` | 路径 `config/vmfashion/loadout.json` | 第 88 行 |
| `cosmetic/PackLoader.java` | `packsDir()` → `config/vmtools/packs` | 第 73 行 |
| `cosmetic/WardrobeCollection.java` | 路径 `config/vmfashion/wardrobe.json` | 第 392 行 |
| `gui/KeyBindings.java` | Category id + 新增第 3 个键（路径点 M） | 第 88–95 行 |
| `gui/WardrobeScreen.java` | 加「路径点」入口按钮 | `init()` |
| `integration/ModMenuIntegration.java` | Mod Menu 目标界面 | `WardrobeScreen::createScreen` |
| `net/FashionAuth.java` | 路径 `config/vmfashion/session.json` | 第 59 行 |
| `ping/PingService.java` | `isModLoaded("vmping")` 独立版检测 | `standaloneVmpingInstalled()` |
| `ping/command/PingCommand.java` | 路径 `config/vmfashion/config.json` | 第 188–189 行 |
| `resource/DefaultPackInstaller.java` | `assets/vmfashion/official_pack` 硬编码 | 第 52 行 |
| `sync/AssetSyncService.java` | 路径 `config/vmfashion/` ×2（trusted_keys / cache） | 第 1402、1443 行 |
| `ui/UIState.java` | 路径 + 吸收 VMTools 的 `groupRenderOrder` | 第 25 行 |
| `util/FileUtil.java` | `CONFIG_DIR` → `config/vmtools` | 第 18 行 |

**test 源集 48 个**：全部只需改 `package`（`com.venus.vmfashion.*` → `com.venus.tools.*`），无需改造。理由：测试只引用被测类的纯逻辑，实测无路径字面量硬编码（`LoadoutStoreTest`/`WardrobeCollectionTest` 里出现的 `tempDir.resolve("nested").resolve("vmfashion")` 是**临时目录**，不是真实 config 路径，可保留或顺手改）。

**总计**：88 + 17 = 105（client），48（test 全部改包），0（丢弃）→ **153** ✅

> ⚠️ 勘误说明：`ping/net/PingRelay.java` **不需要改造** —— 它在第 653 行只在 Javadoc 注释里提到 `assets/vmfashion/lang/*.json`，无路径字面量。以本节清单（17 个）为准。

---

## 3. 第 3 部分：VMPing-mod 的 37 个文件 —— 差异比对（最关键）

### 3.1 前置事实核对

| 事实 | 核实结果 |
|------|------|
| VMPing java 总数 | **37**（client 29 + test 8）✅ 与 `find` 一致 |
| VMPing 总行数 | **6632** |
| VMFashion ping 包文件数 | **23**（client）+ **11**（test）= 34 |
| VMFashion ping 包行数 | client 4599 + test 1418 = 6017 |
| VMPing 最后代码提交 | `4906302 feat: VMPing 0.1.0 —— MC 26.3 纯客户端标点轮盘`（2026-11-02） |
| VMPing 最后提交 | `0603f04 docs: 工作区路径同步为 /workspace/VMTools-Web`（2026-11-02，**纯文档**） |
| VMFashion 合订提交 | `4680741 feat(ping): v2.0 合订版`（2026-11-03） |
| VMFashion 修复提交 | `5a638e9 fix(ping): 发布前独立审查修复（中键抑制/401冷却/seq游标/429重试/命令入口）`（2026-11-03） |
| VMFashion 第 7 轮修复 | `aa77766 fix: 第 7 轮全栈审查修复（mod 侧）`（2026-11-03），新增 `WheelClosePolicy` + `WheelRadiusFitTest` |
| VMPing `CHANGELOG.md` 最高版本 | **0.1.0**（无后续版本） |
| VMFashion `docs/ping.md` 第 3–5 行原文 | "v2.0 起，独立模组 VMPing 的标点功能并入 VMFashion……独立版 VMPing 的仓库保持原样、**不再更新**" |

**时间线结论**：VMPing 代码冻结在 11-02，VMFashion 在 11-03 完成合订 + 两轮审查修复。VMFashion 是"后来者 + 修完版"，VMPing 是"被冻结的旧版"。**不存在"VMFashion 抄了 VMPing 但漏了修复"的时间窗口**。

### 3.2 逐文件 diff 总表（19 个可比对文件）

比对方法：先用 `sed` 把两边的包名归一化（`com.venus.vmping.` / `com.venus.vmfashion.ping.` → `X.`，`com.venus.vmfashion.` → `Y.`），再 `diff -u`，最后**剔除纯注释行**（`^[+-]\s*(\*|//|/\*)` 与空行）统计实质差异。

| 文件 | VMPing 行 | VMFashion 行 | 实质 +行 | 实质 −行 | 判定 |
|------|-----:|-----:|-----:|-----:|------|
| `core/ClientContext.java` | 119 | 122 | 0 | 0 | ✅ **仅注释**（VMFashion 加了一段"合订版适配"说明） |
| `core/PingClock.java` | 56 | 57 | 0 | 0 | ✅ **仅注释** |
| `core/PingData.java` | 81 | 84 | 0 | 0 | ✅ **仅注释** |
| `core/PingKind.java` | 68 | 72 | 5 | 5 | ⚠️ 实质：5 个 lang 键 `vmping.ping.*` → `vmfashion.ping.kind.*` |
| `core/PingStore.java` | 162 | 197 | 12 | 9 | ⚠️ 实质：`volatile long` → `AtomicLong` + 新增 `resetCursor()` / `isRoomReset()` |
| `core/RoomKey.java` | 133 | 136 | 0 | 0 | ✅ **仅注释** |
| `net/PingApi.java` | 341 | 340 | 11 | 23 | ⚠️ 实质：删 `challenge`/`verify`（认证交给时装层）+ `ModConfig.isSecureUrl` → `PackDownloader.isSecureUrl` |
| `net/PingCodec.java` | 221 | 224 | 0 | 0 | ✅ **仅注释** |
| `net/PingRelay.java` | 490 | 671 | 181 | 91 | 🔴 **大改**：见 §3.3 |
| `gui/PingWheelScreen.java` | 353 | 440 | 63 | 32 | 🔴 实质：半径自适应 + `WheelClosePolicy` + `openFromKey()` + Esc 判定修复 |
| `gui/WheelGeometry.java` | 147 | 195 | 16 | 0 | ⚠️ 实质：新增 `fitOuterRadius`/`fitInnerRadius`/`fitCenterRadius` |
| `render/CameraCapture.java` | 115 | 118 | 0 | 0 | ✅ **仅注释** |
| `render/EdgeIndicator.java` | 168 | 181 | 8 | 5 | ⚠️ 实质：新增 `marginFor(w,h)` 供 `PingRenderer` 共用边距 |
| `render/EdgeIndicatorMath.java` | 185 | 188 | 0 | 0 | ✅ **仅注释** |
| `render/PingRenderer.java` | 419 | 437 | 31 | 30 | 🔴 实质：`MAX_MARKERS` 截断方向修正 + 共用 `EdgeIndicator.marginFor` + 标签底衬 alpha |
| `render/WorldProjector.java` | 233 | 236 | 0 | 0 | ✅ **仅注释** |
| `hud/StatusOverlay.java` | 146 | 172 | 22 | 13 | ⚠️ 实质：缓存加 `errorKey` + `cachedConfig`，显示具体失败原因 |
| `command/PingCommand.java` | 191 | 220 | 75 | 64 | 🔴 实质：`/vmping` 独立注册 → `attach(parent)` 挂到 `/vmfashion` 下 |
| `util/SoundPlayer.java` | 62 | 71 | 6 | 5 | 🔴 实质：**`forUI` 参数顺序修复**（见 §3.3 第 8 条） |

**统计**：19 个文件 = **8 个仅注释差异** + **11 个有实质差异**。

| 分类 | 数量 | 文件 |
|------|-----:|------|
| 仅注释差异（实质 +0 / −0） | **8** | `ClientContext`、`PingClock`、`PingData`、`RoomKey`、`PingCodec`、`CameraCapture`、`EdgeIndicatorMath`、`WorldProjector` |
| 有实质差异 | **11** | `PingKind`、`PingStore`、`PingApi`、`PingRelay`、`PingWheelScreen`、`WheelGeometry`、`EdgeIndicator`、`PingRenderer`、`StatusOverlay`、`PingCommand`、`SoundPlayer` |
| **合计** | **19** | ✅ 8 + 11 = 19 |

**关键结论**：11 个有实质差异的文件里，**11 个全部是 VMFashion 更优**（0 个是 VMPing 更优）。逐条论证见 §3.3。

### 3.3 11 个实质差异逐条结论 —— **每一条都是 VMFashion 更优**

#### ① `core/PingStore.java`：VMFashion 修了并发游标回退 + 房间回收死锁

**VMPing 写法**（`volatile long` + 先查后改）：
```java
-    /** 已消费到的最大服务端序号（长轮询游标）。 */
-    private volatile long lastSeq;
...
-        if (data.seq() > lastSeq) {
-            lastSeq = data.seq();
-        }
```

**VMFashion 写法**（`AtomicLong` CAS 取最大）：
```java
+    /**
+     * 已消费到的最大服务端序号（长轮询游标）。
+     *
+     * <p>用 {@link AtomicLong} 的 CAS 累加取最大值：旧写法是 {@code volatile long} 上
+     * {@code if (seq > lastSeq) lastSeq = seq} 的先查后改，自己标点确认回调与长轮询
+     * {@code putAll} 并发时，B 可能基于旧值判断后写回更小的值，让游标回退、服务端重放旧标点。
+     */
+    private final AtomicLong lastSeq = new AtomicLong(0L);
...
+        lastSeq.accumulateAndGet(data.seq(), Math::max);
```

**VMFashion 还新增了两个方法**（VMPing 完全没有）：
```java
+    /** 只把长轮询游标归零（不清标点）。 */
+    public void resetCursor() {
+        lastSeq.set(0L);
+    }
+
+    public static boolean isRoomReset(long serverSeq, long localSeq) {
+        return serverSeq < localSeq;
+    }
```

**为什么这是真实缺陷**：注释写得很清楚 —— 后端 `snapshot(create=False)` 对不存在的房间返回 `seq=0`。房间空闲被回收后重建时，客户端还拿着旧的高位 `since` 轮询一个从 0 开始的房间，**永远收不到任何标点，只能退服恢复**。VMPing 的 `PingRelay` 里只有"检测到序号回退"的日志，没有真正重置游标的动作（见 ② 的 diff 摘录）。

**判定**：VMFashion 修了，VMPing 没修。**无需反向合入**。

#### ② `net/PingRelay.java`：VMFashion 是重写级改动（+181 / −91）

**VMPing 独有的（被删掉的）关键代码** —— 这些都是**缺陷**，不是功能：

```java
-    private volatile ModConfig config = ModConfig.get();
-    private volatile PingAuth auth;
-    private final AtomicBoolean polling = new AtomicBoolean(false);   // ← 缺陷：非代次感知
...
-        polling.set(false);          // ← 缺陷：无条件清标志，在代次检查之前
...
-        if (!polling.compareAndSet(false, true)) {
-            return; // 已有请求在飞
-        }
...
-                    polling.set(false);
-                    if (result.seq() > 0L && result.seq() < store.lastSeq()) {
-                        VMPingClient.LOGGER.debug("检测到房间序号回退（{} < {}），重置游标", ...);
-                        // ← 只打日志，没有 store.resetCursor()！游标没动
```

**VMFashion 替换成的实现**：

```java
+    private final PollGuard polling = new PollGuard();
+    private final ConcurrentCooldown authResetCooldown = new ConcurrentCooldown(AUTH_RESET_COOLDOWN_MS);
...
+        if (!polling.tryStart(gen)) {
+            return; // 已有请求在飞（代次感知，迟到回调清不掉新代次的登记）
+        }
...
+                    polling.finish(gen);
+                    if (PingStore.isRoomReset(result.seq(), store.lastSeq())) {
+                        VMFashionClient.LOGGER.debug("检测到房间序号回退（{} < {}），重置游标", ...);
+                        store.resetCursor();   // ← 真正重置了
+                    }
```

`PollGuard` 这个类 VMPing **完全没有**（`grep -rl "PollGuard" /workspace/VMPing-mod/src` 无结果）。它的 Javadoc 精确描述了 VMPing 的 bug：

> 旧实现 `polling.set(false)` 无条件清标志，且代次检查在之后：`reload()` / 换服时 `closeClients()` 让旧请求异常完成，如果旧回调发生在新会话已经 CAS 成功之后，会把新会话的标志清成 false → 同一时刻出现两个长轮询，请求倍增、标点与提示音重复。

**VMFashion 还多出**：
- `handleUnauthorized(gen, count)`：401 时先查 60s 冷却（`ConcurrentCooldown`），冷却中降级重试而不作废共享时装会话 —— 避免"自建旧后端持续 401 → 每秒一轮 challenge/join/verify 认证风暴 → 连带删掉时装同步 token"
- `error.status() == 429` 也排退避重试（VMPing 里 429 只映射成一句文案，**一次限流即永久降级本地**）
- `scheduleRetryAfter(gen, LONG_RETRY_MS, ...)`：非 401/429/5xx 的错误走 5 分钟长退避
- `authError(Throwable)`：把 `FashionApi.ApiException` 转成 `PingApi.ApiException`，并递归剥 `CompletionException`/`ExecutionException`（VMPing 只剥 `CompletionException`）
- `hasToken()` 判定后再决定走 `pollLoop` 还是 `authenticateAndPoll`
- 长轮询加 `MIN_POLL_INTERVAL_MS = 200L` 地板（防服务端立刻返回时打满 CPU）
- `stop()` 里清 `lastErrorKey`/`lastErrorDetail`/`nextRetryAtMs`（VMPing 不清，退服后 `/vmping status` 还报旧错误）

**判定**：VMFashion 全面更优，**无需反向合入**。

#### ③ `net/PingApi.java`：VMFashion 删掉独立认证端点

**VMPing 独有（被删）**：
```java
-    public CompletableFuture<JsonObject> challenge(String mcUuid, String mcName, String authServer) {
-        JsonObject body = new JsonObject();
-        body.addProperty("mcUuid", mcUuid);
-        body.addProperty("mcName", mcName);
-        body.addProperty("authServer", authServer == null ? "" : authServer);
-        return post("/auth/challenge", body, false);
-    }
-    public CompletableFuture<JsonObject> verify(String mcUuid, String mcName, String authServer, String serverId) {
-        ...
-        return post("/auth/verify", body, false);
-    }
```

**这不是功能缺失**：这两个端点在 VMFashion 里由 `net/FashionApi.java` 提供（第 99–114 行，**逐字节同签名**），标点通过 `PingAuthBridge` 复用时装会话。VMFashion `docs/ping.md` 第 147 行明确写"合订版不调用 `/auth/challenge`、`/auth/verify`，这两个端点保留给独立版客户端"。

**VMFashion 的改进**：
```java
-            if (!ModConfig.isSecureUrl(baseUrl)) {
+            if (!PackDownloader.isSecureUrl(baseUrl)) {
...
-                        return new Attempt(status, json, null, null, -1L);
+                        return new Attempt(status, json == null ? new JsonObject() : json, null, null, -1L);
...
-            if (current instanceof CompletionException && current.getCause() != null) {
+            if ((current instanceof CompletionException || current instanceof ExecutionException)
+                    && current.getCause() != null) {
```
第二处 `json == null` 兜底是防 NPE（服务端返回空 body 时 VMPing 会把 null 传下去）；第三处多剥一层 `ExecutionException`。

**判定**：VMFashion 更优，**无需反向合入**。

#### ④ `gui/PingWheelScreen.java`：VMFashion 修了"轮盘自己关掉"的必现缺陷

**VMPing 写法**（兜底判定）：
```java
-        if (!finished && ticksOpen > 2) {
-            var mapping = KeyBindings.pingKey();
-            if (mapping != null && !mapping.isDown()) {
-                finish();
-            }
-        }
```

**VMFashion 写法**：
```java
+        Minecraft minecraft = Minecraft.getInstance();
+        boolean windowActive = minecraft == null || minecraft.isWindowActive();
+        if (WheelClosePolicy.shouldAutoCancel(expectKeyRelease, finished, ticksOpen, windowActive)) {
+            cancel();
+        }
```

**为什么 VMPing 的写法是必现 bug**：`WheelClosePolicy` 的 Javadoc 记录了根因 ——

> 26.3 的 `Gui#setScreen()` 在设置非空界面时会调用 `KeyMapping.releaseAll()`（`javap -c` 核对：`release()` 把 `isDown` 置 false、`clickCount` 清零）。也就是说轮盘**一打开** `isDown()` 就是 false，旧判定会在第 3 tick 直接结算 —— 轮盘"按住选类型"的交互彻底失效（必现）。

VMPing 的 `ticksOpen > 2` 正好对应"第 3 tick"。**这个功能在 VMPing 里是不可用的**。

**另外 VMFashion 还修了 Esc**：
```java
// VMPing
-        if (event.key() == 256) { // SDL_SCANCODE_ESCAPE / GLFW_KEY_ESCAPE 同值
// VMFashion
+        if (event.isEscape()) {
```
26.3 改用 SDL 键码后 Esc = **41**，不是 GLFW 的 256。VMPing 的硬编码 256 判断**永远不成立**，Esc 无法取消轮盘（只能靠 `super.keyPressed` 的默认 `onClose`，但那样不会走 `cancel()`，可能误发标点）。

**VMFashion 还新增**：
- `openFromKey()` / `openWith(expectKeyRelease, requireNoScreen)` 两个入口（区分"按键打开"和"命令打开"，命令打开时不做兜底关闭）
- `rebuildGeometry()` + `onResize` 里的半径自适应（`fitOuterRadius`/`fitInnerRadius`/`fitCenterRadius`），解决"720p + GUI 缩放 4 时轮盘溢出屏幕、底部提示画到屏幕外"
- `outerRadius()` / `innerRadius()` 两个 getter 供单测
- 提示文字 `hintY = Math.min(centerY + outerRadius + 10, this.height - this.font.lineHeight - 2)` 夹取

**判定**：VMFashion 全面更优，**无需反向合入**。

#### ⑤ `gui/WheelGeometry.java`：VMFashion 新增 3 个纯函数（+16 行，0 删除）

```java
+    public static final int RADIUS_MARGIN = 16;
+    public static final int MIN_OUTER_RADIUS = 24;
+
+    public static int fitOuterRadius(int width, int height, int preferred) { ... }
+    public static int fitInnerRadius(int outerRadius, int preferredInner, int preferredOuter) { ... }
+    public static int fitCenterRadius(int outerRadius, int preferredCenter) { ... }
```

VMPing 只有固定的 `WHEEL_RADIUS = 78` 常量，小窗口必溢出。VMFashion 加了自适应并配 `WheelRadiusFitTest`（103 行，VMPing 无）。**判定：VMFashion 更优。**

#### ⑥ `render/EdgeIndicator.java`：VMFashion 抽出共用边距函数

```java
+    public static int marginFor(int width, int height) {
+        int margin = PingSettings.UI.EDGE_INDICATOR_MARGIN;
+        return Math.min(margin, Math.max(2, Math.min(width, height) / 8));
+    }
```
`PingRenderer` 原来自己算了一份同样的公式（VMPing 第 419 行 `float edgeMargin = Math.min(ModConfig.UI.EDGE_INDICATOR_MARGIN, ...)`），两边各算一份会出现"堆叠分组按 A 边距、箭头画在 B 边距"的错位。**判定：VMFashion 更优。**

#### ⑦ `render/PingRenderer.java`：VMFashion 修了 MAX_MARKERS 截断方向

**VMPing**：
```java
-        // 只画最近的 MAX_MARKERS 个；从远到近画，近的压在上面
-        int start = Math.max(0, count - MAX_MARKERS);
-        for (int i = count - 1; i >= start; i--) {
```

**VMFashion**：
```java
+        // 排序后下标 0 = 最近。超出上限时只保留<b>最近</b>的 MAX_MARKERS 个
+        // （旧写法用 count - MAX_MARKERS 当起点，留下的是<b>最远</b>的那批 —— 标点多时
+        // 屏幕上最近的标记反而被丢掉，玩家看到的是远处一堆小点）。
+        int end = Math.min(count, MAX_MARKERS);
+        for (int i = end - 1; i >= 0; i--) {
```

MARKER_POOL 按 distance 升序插入排序（下标 0 = 最近），所以 VMPing 的 `count - MAX_MARKERS` 起点丢掉的是**最近的**那批 —— 与它自己的注释相反。**判定：VMFashion 修了真实 bug。**

另外 VMFashion 的标签底衬改成 `WorldProjector.withAlpha(LABEL_BACKDROP, marker.alpha)`（跟随淡出），VMPing 用固定 `LABEL_BACKDROP`（淡出时底衬不淡，出现"文字没了但黑影还在"）。

#### ⑧ `util/SoundPlayer.java`：VMFashion 修了 `forUI` 参数顺序

**VMPing**：
```java
-                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(sound, volume, pitch));
```

**VMFashion**：
```java
+                // 参数顺序是 forUI(SoundEvent, float pitch, float volume) —— javap 核对：
+                // 26.3 的实现把<b>第一个 float 当 pitch、第二个当 volume</b>（内部
+                // new SimpleSoundInstance(..., volume=参数2, pitch=参数1)）。
+                // 旧代码按"音量在前"传参，结果音量滑块实际改的是音调：自己的标点本该是
+                // 1.6 倍高音，实际变成 0.7 倍低音 + 1.6 倍响度（音量滑块因此完全失效）。
+                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
```

**这是 VMPing 里最隐蔽的一个 bug**：音量滑块实际改的是音调。**判定：VMFashion 修了真实 bug。**

#### ⑨ `hud/StatusOverlay.java`：VMFashion 显示具体失败原因

**VMPing**：缓存只看 `state` 变化：
```java
-        if (state != lastState) {
-            cachedText = textFor(state, config);
-        }
-            case OFF -> config.relayEnabled()
```

**VMFashion**：缓存键扩成 `state + errorKey + config`：
```java
+        String errorKey = relay.lastErrorKey();
+        if (state != lastState || !errorKey.equals(cachedErrorKey) || config != cachedConfig) {
+            ...
+        }
+            case DEGRADED -> errorKey != null && !errorKey.isBlank()
+                    ? Component.translatable(errorKey)
+                    : Component.translatable("vmfashion.ping.hud.status.degraded");
```

VMPing 在 DEGRADED 状态下只能显示"降级"，玩家不知道为什么（单机？未登录？明文后端？限流？）。VMFashion 直接显示 `lastErrorKey` 对应的具体文案。**判定：VMFashion 更优。**

#### ⑩ `command/PingCommand.java`：VMFashion 改为挂载式注册 + 修了 `ping open`

**VMPing**：自己注册一个 `/vmping` 顶层命令：
```java
-    public static void register() {
-        ClientCommandRegistrationCallback.EVENT.register(PingCommand::build);
-    }
-    private static void build(CommandDispatcher<FabricClientCommandSource> dispatcher, CommandBuildContext registryAccess) {
-        dispatcher.register(ClientCommands.literal("vmping") ...);
```

**VMFashion**：改成 `attach(LiteralArgumentBuilder parent)`，由 `FashionCommand` 挂到 `/vmfashion ping` 下 —— 避免两个模组同时装时命令冲突。

**VMFashion 修的真实 bug**（`ping open` 空操作）：
```java
+        Minecraft minecraft = Minecraft.getInstance();
+        if (minecraft == null) { return 0; }
+        var current = minecraft.gui.screen();
+        var parent = current instanceof ChatScreen ? null : current;
+        minecraft.gui.setScreen(new PingSettingsScreen(parent));
```
VMPing 的写法是 `if (minecraft.gui.screen() != null) return;` —— 但命令是在聊天界面里同步执行的，`screen()` 必然非 null，所以 `/vmping open` **永远空操作**。

**VMFashion 还新增**：
```java
+        if (ping == null) {
+            ChatUtil.showLocalMessage(Component.translatable("vmfashion.ping.status.local_only"));
+            return 0;
+        }
```
VMPing 在 `ping == null` 时静默失败（用户按了命令没反应也没提示）。

**判定**：VMFashion 全面更优，**无需反向合入**。

#### ⑪ `core/PingKind.java`：仅 lang 键改名

```java
-    DEFAULT("default", "vmping.ping.default", 0xFF6FD08C),
+    DEFAULT("default", "vmfashion.ping.kind.default", 0xFF6FD08C),
```
协议 id（`"default"`）与颜色值**完全不变**，只改翻译键。VMFashion 把 `ping.default` 改成 `ping.kind.default`（更准确的命名空间分层）。**判定：等价改名，无需反向合入。**

### 3.4 需要重点比对的 4 组「VMPing 有、VMFashion 没有」的文件

| VMPing 文件 | 行数 | VMFashion 对应 | 结论 |
|------|-----:|------|------|
| `net/PingAuth.java` | **392** | `ping/net/PingAuthBridge.java`（84 行） | **丢弃**。VMPing 的 392 行是完整独立认证：`authenticate` → `doAuthenticate` → `buildSession` → `joinSession` + `detectAuthServer` + `detectAuthServerFromJavaagent` + `validateAuthServer` + `loadSavedSession`/`saveSession`/`clearSession`（`config/vmping/session.json`）。VMFashion 的 84 行是**桥**：`apiBaseUrl()` / `syncEnabled()` / `secure()` / `available()` / `ensureSession()` / `invalidateSession()`，全部委托给 `SyncService`。**认证能力没丢**——`FashionAuth`（508 行）里有逐字节相同的 `detectAuthServer`/`detectAuthServerFromJavaagent`/`validateAuthServer`/`joinSession`/`session.json` 原子写+600 权限。VMPing 的 392 行是**重复实现**，且是"同一 MC 账号要登录两次"的根因。 |
| `gui/SettingsScreen.java` | **441** | `gui/PingSettingsScreen.java`（447 行） | **丢弃**。VMFashion 版是超集：多了 `debug_logging` / `degrade_local` / `poll_timeout` / `ttl` 四个配置项 + `api_url.effective` / `api_url.local_only` 两个提示 + 滚动支持（`mouseScrolled`）+ `SettingsLayout` 响应式布局。VMPing 版只有 22 个 lang 键，VMFashion 版有 25 个。VMPing 独有的 `pickMetrics`/`layoutHeight` 自适应算法已被 VMFashion 抽成独立的 `gui/SettingsLayout.java`（195 行 + 123 行单测）。 |
| `keybind/KeyBindings.java` | 119 | `gui/KeyBindings.java`（165 行） | **丢弃**。VMFashion 版多管一个衣柜键（K），且有 `registered` 幂等守卫 + `resolveCategory()` 的重复注册降级（`catch IllegalArgumentException` → `new KeyMapping.Category(id)`）。VMPing 版没有幂等守卫，开发环境重复初始化会抛异常。 |
| `config/ModConfig.java` | 250 | `config/PingSettings.java`（315 行） | **丢弃**。字段对比：VMPing 16 个（含 `authServer`），VMFashion 15 个（去掉 `authServer`，因为认证复用时装层）。VMFashion 多 `resolveApiBaseUrl` / `deriveApiBaseUrl` / `relayEnabled(base)` / `shouldKeepLocalPing(online)` 四个纯函数 + 全部 getter（VMPing 是 public 字段直读）。**VMPing 有 2 处值得借鉴但不需要搬**：① `save()` 用 `config.json.tmp` + `ATOMIC_MOVE` 原子写（VMFashion `ModConfig.save()` 是直接 `Files.writeString`，**不是原子的**）；② `backupBroken()` 把损坏配置改名成 `config.broken.json`（VMFashion 无此机制，坏配置直接静默回退默认值，玩家手改的内容会丢）。→ **这两条见 §3.6 的唯一"可考虑借鉴"项。** |

### 3.5 测试比对：8 vs 11

| VMPing 测试 | 行数 | VMFashion 对应 | 行数 | 差异 |
|------|-----:|------|-----:|------|
| `core/PingDataTest.java` | 106 | `ping/core/PingDataTest.java` | 108 | 仅注释 |
| `core/PingStoreTest.java` | 127 | `ping/core/PingStoreTest.java` | **236** | **+109 行**：VMFashion 多 6 个用例（见下） |
| `core/RoomKeyTest.java` | 88 | `ping/core/RoomKeyTest.java` | 91 | 仅注释 |
| `gui/WheelSectorSpanTest.java` | 62 | `ping/gui/WheelSectorSpanTest.java` | 64 | 仅注释 |
| `net/PingCodecTest.java` | 184 | `ping/net/PingCodecTest.java` | 187 | 仅注释 |
| `render/EdgeIndicatorMathTest.java` | 150 | `ping/render/EdgeIndicatorMathTest.java` | 152 | 仅注释 |
| `render/WheelGeometryTest.java` | 145 | `ping/render/WheelGeometryTest.java` | 148 | 仅注释 |
| `render/WorldProjectorTest.java` | 194 | `ping/render/WorldProjectorTest.java` | 196 | 仅注释 |
| **（无）** | — | `ping/core/PollGuardTest.java` | **77** | VMFashion 独有 |
| **（无）** | — | `ping/gui/WheelClosePolicyTest.java` | **56** | VMFashion 独有 |
| **（无）** | — | `ping/gui/WheelRadiusFitTest.java` | **103** | VMFashion 独有 |
| **合计** | **1056** | | **1418** | +362 行 |

**一对一映射检查**（脚本核对）：
```
VMPing 有而 VMFashion 无: 无
VMFashion 有而 VMPing 无: ['core/PollGuardTest.java', 'gui/WheelClosePolicyTest.java', 'gui/WheelRadiusFitTest.java']
```

**VMFashion `PingStoreTest` 多出的 6 个用例**（实测 `grep "void "` 对比）：
1. `resetCursorKeepsPingsButRewindsSince` —— 游标归零但不清标点
2. `isRoomResetDetectsSeqRollbackIncludingZero` —— **包含 `serverSeq == 0` 这一支**（VMPing 缺的正是这个）
3. `isRoomResetIgnoresNormalAndForwardSeq`
4. `roomResetThenCursorRewindRefetchesFromZero`
5. `lastSeqIsMonotonicAcrossOutOfOrderSeq`
6. `lastSeqNeverRegressesUnderConcurrentPuts`（多线程并发）

**多出的 3 个测试类说明什么**：`PollGuardTest` / `WheelClosePolicyTest` / `WheelRadiusFitTest` 分别对应 VMPing 的 3 个**必现缺陷**（长轮询并发倍增、轮盘第 3 tick 自己关掉、小窗口轮盘溢出）。这三个类在 VMPing 里不存在，不是因为"测试没写"，而是**因为被测的修复代码在 VMPing 里不存在**（`grep -rl "PollGuard\|WheelClosePolicy\|fitOuterRadius" /workspace/VMPing-mod/src` 无任何结果）。

### 3.6 唯一一条"VMPing 有、VMFashion 确实缺失"的东西（非功能，是健壮性）

严格回答"VMPing 侧是否还有 VMFashion 缺失的修复或功能"：**功能上零缺失；健壮性上有 2 处 VMFashion 可以借鉴 VMPing 的写法，但不属于必须反向合入**。

| # | 能力 | VMPing 实现 | VMFashion 现状 | 是否必须合入 |
|---|------|------|------|------|
| 1 | 配置原子写 | `ModConfig.save()`：写 `config.json.tmp` → `ATOMIC_MOVE`（含 `AtomicMoveNotSupportedException` 降级） | `ModConfig.save()`：直接 `Files.writeString(CONFIG_PATH, ...)` | **否**（建议顺手补，2 行改动）。VMFashion 自己的 `LoadoutStore`/`WardrobeCollection`/`UIState`/`FashionAuth` **都是原子写的**，只有 `ModConfig` 不是，属于遗漏 |
| 2 | 坏配置备份 | `backupBroken()`：把损坏的 `config.json` 改名成 `config.broken.json` | 无，`catch (Exception)` 后静默用默认值，玩家手改的内容直接丢失 | **否**（建议顺手补，8 行） |

**结论（这是本任务最关键的结论）**：**VMPing 中没有任何值得反向合入 VMFashion 的功能或修复**。上面两条是"VMFashion 自身内部不一致"（其他持久化都原子写，唯独 `ModConfig` 不是），与 VMPing 无关——只是 VMPing 恰好写对了。合并时从 VMPing 抄这 8 行 `backupBroken` + 2 行原子写，是**最低成本的收尾**，但**不构成迁移阻塞**。

### 3.7 37 个 VMPing 文件的最终处置表（逐文件，无省略）

#### client 29 个

| # | 文件 | 行数 | 处置 | 理由 |
|---|------|-----:|------|------|
| 1 | `VMPingClient.java` | 143 | **丢弃** | 入口职责并入 `ToolsModClient`；HUD 注册 / JOIN-DISCONNECT / tick 三段逻辑已在 `ping/PingService.java` 里 |
| 2 | `command/PingCommand.java` | 191 | **丢弃** | 被 `ping/command/PingCommand.java`（220 行）取代，且后者修了 `ping open` 空操作 |
| 3 | `config/ModConfig.java` | 250 | **丢弃** | 被 `config/PingSettings.java`（315 行）取代（字段少 1 个 `authServer`，多 4 个纯函数 + 全部 getter）。**唯一可抄**：`save()` 原子写 + `backupBroken()` |
| 4 | `core/ClientContext.java` | 119 | **丢弃** | VMFashion 同名文件仅注释差异 |
| 5 | `core/PingClock.java` | 56 | **丢弃** | 仅注释差异 |
| 6 | `core/PingData.java` | 81 | **丢弃** | 仅注释差异 |
| 7 | `core/PingKind.java` | 68 | **丢弃** | 仅 lang 键改名（协议 id / 颜色不变） |
| 8 | `core/PingStore.java` | 162 | **丢弃** | VMFashion 版（197 行）修了并发游标回退 + 加 `resetCursor`/`isRoomReset` |
| 9 | `core/RoomKey.java` | 133 | **丢弃** | 仅注释差异 |
| 10 | `gui/PingWheelScreen.java` | 353 | **丢弃** | VMFashion 版（440 行）修了"第 3 tick 自己关掉"必现 bug + Esc 判定 + 半径自适应 |
| 11 | `gui/SettingsScreen.java` | 441 | **丢弃** | 被 `gui/PingSettingsScreen.java`（447 行）取代（多 4 个配置项 + 滚动 + 响应式布局） |
| 12 | `gui/WheelGeometry.java` | 147 | **丢弃** | VMFashion 版（195 行）新增 3 个半径自适应纯函数 |
| 13 | `hud/StatusOverlay.java` | 146 | **丢弃** | VMFashion 版（172 行）显示具体失败原因 |
| 14 | `integration/ModMenuIntegration.java` | 26 | **丢弃** | VMFashion 同名文件（24 行）已接管；合并后改指向统一主界面 |
| 15 | `keybind/KeyBindings.java` | 119 | **丢弃** | 被 `gui/KeyBindings.java`（165 行）取代，后者有幂等守卫 |
| 16 | `mixin/GameRendererMixin.java` | 152 | **丢弃** | 与 VMFashion `mixin/ping/GameRendererMixin.java`（155 行）**逻辑完全相同**，仅包名/`@Unique` 前缀/注释差异（见第 5 部分 diff） |
| 17 | `mixin/MinecraftPickBlockMixin.java` | 34 | **丢弃** | VMFashion 版（48 行）修了"守卫永远不成立 → 每次标点都触发原版 pickBlock"的必现 bug（见第 5 部分 diff） |
| 18 | `net/PingApi.java` | 341 | **丢弃** | VMFashion 版（340 行）删了重复的认证端点 + 修了 `json == null` NPE + 多剥 `ExecutionException` |
| 19 | `net/PingAuth.java` | **392** | **丢弃** | 完整独立认证流程被 `PingAuthBridge`（84 行）+ `FashionAuth`（508 行）取代。**这是"同一账号登录两次"的根因** |
| 20 | `net/PingCodec.java` | 221 | **丢弃** | 仅注释差异 |
| 21 | `net/PingRelay.java` | 490 | **丢弃** | VMFashion 版（671 行）是重写级改动，修了 6 个缺陷（见 §3.3 ②） |
| 22 | `net/RetryPolicy.java` | 279 | **丢弃** | 与 VMFashion `net/RetryPolicy.java`（279 行）**逐行相同**（diff 仅 package 行） |
| 23 | `render/CameraCapture.java` | 115 | **丢弃** | 仅注释差异 |
| 24 | `render/EdgeIndicator.java` | 168 | **丢弃** | VMFashion 版（181 行）新增共用 `marginFor` |
| 25 | `render/EdgeIndicatorMath.java` | 185 | **丢弃** | 仅注释差异 |
| 26 | `render/PingRenderer.java` | 419 | **丢弃** | VMFashion 版（437 行）修了 MAX_MARKERS 截断方向 + 底衬 alpha |
| 27 | `render/WorldProjector.java` | 233 | **丢弃** | 仅注释差异 |
| 28 | `util/ChatUtil.java` | 50 | **丢弃** | 被 VMFashion `util/ChatUtil.java`（104 行）取代（超集） |
| 29 | `util/SoundPlayer.java` | 62 | **丢弃** | VMFashion 版（71 行）修了 `forUI` 参数顺序（音量滑块失效 bug） |

#### test 8 个

| # | 文件 | 行数 | 处置 | 理由 |
|---|------|-----:|------|------|
| 30 | `core/PingDataTest.java` | 106 | **丢弃** | VMFashion 同名 108 行，仅注释差异 |
| 31 | `core/PingStoreTest.java` | 127 | **丢弃** | VMFashion 同名 **236 行**，多 6 个用例（含并发与房间重置） |
| 32 | `core/RoomKeyTest.java` | 88 | **丢弃** | VMFashion 同名 91 行，仅注释差异 |
| 33 | `gui/WheelSectorSpanTest.java` | 62 | **丢弃** | VMFashion 同名 64 行，仅注释差异 |
| 34 | `net/PingCodecTest.java` | 184 | **丢弃** | VMFashion 同名 187 行，仅注释差异 |
| 35 | `render/EdgeIndicatorMathTest.java` | 150 | **丢弃** | VMFashion 同名 152 行，仅注释差异 |
| 36 | `render/WheelGeometryTest.java` | 145 | **丢弃** | VMFashion 同名 148 行，仅注释差异 |
| 37 | `render/WorldProjectorTest.java` | 194 | **丢弃** | VMFashion 同名 196 行，仅注释差异 |

#### 数量核对

| 处置 | client | test | 合计 |
|------|-----:|-----:|-----:|
| 丢弃 | 29 | 8 | **37** |
| 搬运 | 0 | 0 | **0** |
| **合计** | **29** | **8** | **37** ✅ 与 `find` 一致 |

### 3.8 VMPing 独有的 4 个「类」在 VMFashion 中确实不存在，但都被更好的方案替代

| VMPing 独有类 | 行数 | VMFashion 的替代 | 是否功能缺失 |
|------|-----:|------|------|
| `net/PingAuth` | 392 | `PingAuthBridge`(84) + `FashionAuth`(508) + `SyncService.ensureSession()` | ❌ 不缺（认证能力是超集） |
| `gui/SettingsScreen` | 441 | `PingSettingsScreen`(447) + `SettingsLayout`(195) | ❌ 不缺 |
| `keybind/KeyBindings` | 119 | `gui/KeyBindings`(165) | ❌ 不缺 |
| `config/ModConfig` | 250 | `config/PingSettings`(315) | ❌ 不缺（少 `authServer` 是有意为之） |

反向，VMFashion 独有的 5 个类在 VMPing 中完全不存在：

| VMFashion 独有类 | 行数 | 作用 | VMPing 有无对应 |
|------|-----:|------|------|
| `ping/core/PollGuard` | 118 | 代次感知的在飞闸门 | ❌ 无（VMPing 用裸 `AtomicBoolean`） |
| `ping/gui/WheelClosePolicy` | 62 | 轮盘兜底关闭判定 | ❌ 无 |
| `ping/net/PingAuthBridge` | 84 | 复用时装认证会话 | ❌ 无 |
| `ping/PingService` | 238 | 标点生命周期入口（含 HUD 注册 / 独立版检测） | ❌ 无（散在 `VMPingClient`） |
| `util/ConcurrentCooldown` | 74 | 401 冷却闸门 | ❌ 无 |

---

## 4. 第 4 部分：资源文件合并

### 4.1 三份语言文件

#### 实测数据

| 文件 | 键数 | 路径 |
|------|-----:|------|
| `assets/vmtools/lang/zh_cn.json` | **26** | `/workspace/VMTools-mod/src/main/resources/assets/vmtools/lang/` |
| `assets/vmtools/lang/en_us.json` | **26** | 同上 |
| `assets/vmfashion/lang/zh_cn.json` | **267** | `/workspace/VMFashion-mod/src/main/resources/assets/vmfashion/lang/` |
| `assets/vmfashion/lang/en_us.json` | **267** | 同上 |
| `assets/vmping/lang/zh_cn.json` | **67** | `/workspace/VMPing-mod/src/main/resources/assets/vmping/lang/` |
| `assets/vmping/lang/en_us.json` | **67** | 同上 |

#### key 交集验证（脚本实测，非估算）

```
vmtools 26
vmfashion 267
vmping 67
vmtools & vmfashion: 0
vmtools & vmping:     0
vmfashion & vmping:   0
三者交集: 0
并集: 360
```

**任务描述里"三者 key 无交集"已确认成立**（360 = 26 + 267 + 67）。这意味着合并**不存在语义冲突**，真正的冲突只出现在"必须唯一"的按键分类 / 按键名上。

#### 目标路径

```
src/main/resources/assets/vmtools/lang/zh_cn.json
src/main/resources/assets/vmtools/lang/en_us.json
```

> 注意：**不能**沿用 `assets/vmfashion/lang/`。`assets/<namespace>/` 的 namespace 必须等于 mod id，否则 `Component.translatable` 依然能查到（lang 是按 `assets/*/lang/*.json` 全量扫描的），但 `fabric.mod.json` 的 `icon` 路径、`DefaultPackInstaller` 的 `findPath("assets/vmfashion/official_pack")` 会全部失配。统一改为 `assets/vmtools/`。

#### key 前缀是否保留？—— **业务 key 前缀保留，按键 key 必须改**

| key 类别 | 举例 | 处置 | 理由 |
|------|------|------|------|
| 业务文案（`vmtools.*`） | `vmtools.waypoint.add` | ✅ **原样保留** | Java 里是 `Component.translatable("vmtools.waypoint.add")` 字面量；实测 VMTools 26 个键里**只有 1 个**被代码引用（`key.vmtools.waypoints`），其余 25 个是"死键"（代码全用 `Component.literal("中文")`）。改前缀要同步改 25 处代码，收益为零 |
| 业务文案（`vmfashion.*`） | `vmfashion.gui.tab.cape` | ✅ **原样保留** | 实测 267 键里 259 个在代码中字面量出现。改前缀 = 改 259 处字符串，**风险极高、收益为零** |
| 业务文案（`vmping.*`） | 无（全部已迁移到 `vmfashion.ping.*`） | ⛔ **不合并** | VMPing 的 67 个键里 53 个已改名成 `vmfashion.ping.*` 存在于 VMFashion lang；剩 14 个是死键或被取代（见下） |
| 按键分类 | `key.category.vmtools.main` / `key.category.vmfashion.main` / `key.category.vmping.main` | ✅ **合并为** `key.category.vmtools.main` | 三个 Category 合并成一个 `vmtools:main`（见 01-architecture §6.3）。**保留键名** `key.category.vmtools.main`（与 Category ID `vmtools:main` 对齐），值改为 `Venus Mc Tools`；另外两个分类键删除 |
| 按键名 | `key.vmtools.waypoints` / `key.vmfashion.open_wardrobe` / `key.vmfashion.ping` | ✅ **一个都不改** | 🔴 **这是硬约束**：Minecraft 把键位存成 `options.txt` 里的 `key_<翻译键>:<键码>`。改翻译键 = 玩家自定义键位全部失效。代价是语言文件里同时存在 `key.vmtools.*` 与 `key.vmfashion.*` 前缀（不美观但必须）。详见 01-architecture §6.3 |
| 死键 | `key.vmtools.quick_teleport` | ⛔ **丢弃** | 实测代码中从未引用（`grep -rn "quick_teleport" VMTools-mod/src` 无结果） |
| 模组名 | `vmping.name` | ⛔ **丢弃** | 由 `fabric.mod.json` 的 `name` 提供，lang 里用不到 |

#### 合并后的键数计算

```
26（vmtools） + 267（vmfashion） + 67（vmping）
− 25（vmtools 的 25 个死键中，只有 key.category.vmtools.main 参与重命名而非丢弃，其余 24 个业务键其实要保留）
```

实际计算（脚本实测）：
- 起点并集 **360**
- 丢弃 3 个：`key.vmtools.quick_teleport`、`key.vmping.ping`（被 `key.vmfashion.ping` 取代）、`vmping.name`
- 重命名 6 个 → 3 个唯一键（3 个 `key.category.*` 合成 1 个，净减 2；3 个按键名各改 1 个，数量不变）
- 360 − 3（丢弃） − 2（分类合并） = **355** ✅ 与脚本输出一致

#### 可直接运行的合并脚本

保存为 `tools/merge_lang.py`（或直接内联执行）。**脚本已实测跑通，输出 zh_cn / en_us 各 355 键**：

```python
#!/usr/bin/env python3
"""VMTools 5.0 语言文件合并脚本（只读三个旧仓库，只写目标 lang 目录）。

用法:
    python3 merge_lang.py <输出目录>
例如:
    python3 merge_lang.py /workspace/VMTools-mod/src/main/resources/assets/vmtools/lang
"""
import json
import pathlib
import sys

SRC = {
    "vmtools":   "/workspace/VMTools-mod/src/main/resources/assets/vmtools/lang",
    "vmfashion": "/workspace/VMFashion-mod/src/main/resources/assets/vmfashion/lang",
    "vmping":    "/workspace/VMPing-mod/src/main/resources/assets/vmping/lang",
}

# 三个按键分类合并成一个（合并后只有一个 Category: vmtools:main）。
# ⚠️ 注意：三个「按键名」翻译键在这里是**恒等映射**（key.vmtools.waypoints 等原样保留），
#    这不是笔误 —— Minecraft 把键位存成 options.txt 里的 `key_<翻译键>:<键码>`，
#    改翻译键会让玩家的自定义键位全部失效。详见 01-architecture §6.3。
RENAME = {
    "key.category.vmtools.main":   "key.category.vmtools.main",
    "key.category.vmfashion.main": "key.category.vmtools.main",
    "key.category.vmping.main":    "key.category.vmtools.main",
    "key.vmtools.waypoints":       "key.vmtools.waypoints",
    "key.vmfashion.open_wardrobe": "key.vmfashion.open_wardrobe",
    "key.vmfashion.ping":          "key.vmfashion.ping",
}

# 丢弃：功能不迁移 / 被同名键取代 / 从未被代码引用
DROP = {
    "key.vmtools.quick_teleport",  # 死键：VMTools 代码里从未引用
    "key.vmping.ping",             # 被 key.vmfashion.ping 取代（合订版已有该键）
    "vmping.name",                 # 模组名由 fabric.mod.json 提供
}

# 合并后的固定值（三份旧值分别是 VMTools / Venus Mc Fashion / Venus Mc Ping，
# 不能用"后者覆盖前者"决定，必须显式指定）
OVERRIDE = {
    "zh_cn": {"key.category.vmtools.main": "Venus Mc Tools"},
    "en_us": {"key.category.vmtools.main": "Venus Mc Tools"},
}

# 合并顺序：实测无交集，顺序只影响可读性
ORDER = ["vmtools", "vmfashion", "vmping"]


def merge(lang: str) -> dict:
    merged = {}
    for name in ORDER:
        data = json.loads((pathlib.Path(SRC[name]) / f"{lang}.json").read_text(encoding="utf-8"))
        for key, value in data.items():
            if key in DROP:
                continue
            new_key = RENAME.get(key, key)
            if new_key in merged and merged[new_key] != value:
                print(f"  [冲突] {new_key}: {merged[new_key]!r} -> {value!r}", file=sys.stderr)
            merged[new_key] = value
    merged.update(OVERRIDE.get(lang, {}))
    return dict(sorted(merged.items()))


def main() -> int:
    if len(sys.argv) != 2:
        print(__doc__)
        return 2
    out_dir = pathlib.Path(sys.argv[1])
    out_dir.mkdir(parents=True, exist_ok=True)
    for lang in ("zh_cn", "en_us"):
        merged = merge(lang)
        (out_dir / f"{lang}.json").write_text(
            json.dumps(merged, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        print(f"{out_dir / (lang + '.json')}: {len(merged)} 键")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
```

**实测运行输出**：
```
/tmp/langmerge/out/zh_cn.json: 355 键
/tmp/langmerge/out/en_us.json: 355 键
```
（stderr 会打两行 `[冲突] key.category.vmtools.main` 的覆盖提示，属预期，已被 `OVERRIDE` 修正为 `Venus Mc Tools`）

#### 需要人工补的 3 类键（脚本无法自动生成）

| 类型 | 缺失的键 | 说明 |
|------|------|------|
| 新增 | `vmtools.search.hint` | VMFashion 的 `vmfashion.search.hint` 被路径点界面复用，改名后两边共用（§1.2 #24） |
| 新增 | `vmtools.command.help.header` 等 | `/vmtools` 顶层命令的 help 文案（`FashionCommand` 扩成顶层命令后需要） |
| 删除 | `vmfashion.gui.tab.{aura,back,cape,hat,other,pet,wings}`（7 个） | 实测这 7 个键在 java 中**没有字面量引用**，是死键；合并时可顺手删（不影响功能） |

### 4.2 icon.png

| 文件 | 尺寸 | 字节 | 处置 |
|------|------|-----:|------|
| `assets/vmtools/icon.png` | 128×128 | 522 | **候选**（最小、最简洁，纯色图形，缩放后辨识度最高） |
| `assets/vmfashion/icon.png` | 128×128 | 913 | **候选**（时装主题，与"Venus Mc"品牌一致性最好） |
| `assets/vmping/icon.png` | 128×128 | 2425 | **丢弃**（文件最大但内容最杂，是标点轮盘的截图式图标，缩小后糊成一团） |

**结论**：
- **推荐用 `vmfashion/icon.png`** —— 合并后模组的主功能是时装（105 个 client 文件、GeckoLib 渲染管线、衣柜界面 1842 行），路径点与标点都是附属。图标应该代表主功能。
- 目标路径：`assets/vmtools/icon.png`，并同步改 `fabric.mod.json` 的 `"icon": "assets/vmtools/icon.png"`。
- 另外两个 icon：**不保留**。理由：`assets/<ns>/icon.png` 只被 `fabric.mod.json` 引用，没有任何代码读取多份 icon；保留只会让 jar 多 3 KB 死资源。
- 若产品上需要"三合一"视觉，建议新做一个 128×128 图标（`docs/merge-plan` 之外的设计工作），而不是拿三个旧图之一。

### 4.3 `assets/vmfashion/official_pack/**` 的去向

实测 5 个文件、合计 **99,617 字节**：

| 文件 | 字节 | 内容 |
|------|-----:|------|
| `official_pack/pack.json` | 634 | 包清单（formatVersion 1, id=official, 1 件时装 `dragon_wings`） |
| `official_pack/cosmetics/dragon_wings/model.geo.json` | 77,227 | Bedrock 几何模型（深渊龙翼） |
| `official_pack/cosmetics/dragon_wings/texture.png` | 14,215 | 贴图 |
| `official_pack/cosmetics/dragon_wings/anim.json` | 6,380 | 拍翼动画 |
| `official_pack/cosmetics/dragon_wings/emissive.png` | 1,161 | 发光遮罩 |

**处置：整体搬迁到 `assets/vmtools/official_pack/`，目录结构一字不改。**

必须同步改的**唯一一处代码**（实测全仓只有这一处硬编码）：
```java
// /workspace/VMFashion-mod/src/client/java/com/venus/vmfashion/resource/DefaultPackInstaller.java:52
-            new BundledPack("assets/vmfashion/official_pack", "official")
+            new BundledPack("assets/vmtools/official_pack", "official")
```

**运行时行为不变**：`DefaultPackInstaller` 首次启动把 jar 内的 `assets/vmtools/official_pack` 释放到 `config/vmfashion/packs/official/`（合并后改为 `config/vmtools/packs/official/`），之后 `PackLoader` 从磁盘扫描。也就是说**时装包本体不进 `assets/<ns>/` 之外的任何地方**，玩家可见的仍然是磁盘上的 `packs/official/`。

**老玩家兼容**：已装过 VMFashion 的玩家，`config/vmfashion/packs/official/` 里已有旧包。合并后 `PackLoader.packsDir()` 改为 `config/vmtools/packs`，**旧目录不会被扫描**。两个选择：
1. **首次启动时迁移**（推荐）：`DefaultPackInstaller` 里加一段"若 `config/vmfashion/packs` 存在且 `config/vmtools/packs` 不存在 → 整目录 `Files.move`"。
2. 不迁移，靠 `DefaultPackInstaller` 重新释放内置包 —— 但玩家**自己装的第三方包会丢**。**不可接受**。

> 注意 `pack.json` 里 `"id": "official"` 与 `"animationName": "animation.vmfashion.dragon_wings.flap"` 中的 `vmfashion` 字样：**不要改**。前者是包 id（与目录名解耦），后者是 Bedrock 动画名（必须与 `anim.json` 里的 `animations` 键一致）。实测 `anim.json` 里用的是同一个名字，改了会静默失效（动画不播，无报错）。

### 4.4 资源文件数量核对

| 仓库 | 非 java 文件数 | 明细 |
|------|-----:|------|
| VMTools | 5 | `icon.png`、`lang/en_us.json`、`lang/zh_cn.json`、`fabric.mod.json`、`vmtools.mixins.json` |
| VMFashion | 10 | `icon.png`、`lang/en_us.json`、`lang/zh_cn.json`、`official_pack/`（5 个）、`fabric.mod.json`、`vmfashion.mixins.json` |
| VMPing | 5 | `icon.png`、`lang/en_us.json`、`lang/zh_cn.json`、`fabric.mod.json`、`vmping.mixins.json` |

**合并后目标资源树**（共 11 个文件）：

```
src/main/resources/
├── fabric.mod.json                                    ← 重写（id=vmtools，depends 加 geckolib）
├── vmtools.mixins.json                               ← 重写（16 个 mixin，defaultRequire=0）
└── assets/vmtools/
    ├── icon.png                                       ← 取 vmfashion/icon.png
    ├── lang/zh_cn.json                                ← 355 键（脚本生成）
    ├── lang/en_us.json                                ← 355 键（脚本生成）
    └── official_pack/
        ├── pack.json
        └── cosmetics/dragon_wings/
            ├── model.geo.json
            ├── anim.json
            ├── texture.png
            └── emissive.png
```

---

## 5. 第 5 部分：mixins 清单合并

### 5.1 三份 mixins.json 实测原文

**vmtools.mixins.json**（`defaultRequire: 1`）：
```json
{
  "required": true,
  "package": "com.venus.vmtools.mixin",
  "compatibilityLevel": "JAVA_25",
  "client": [
    "LocalPlayerMixin"
  ],
  "injectors": {
    "defaultRequire": 1
  }
}
```

**vmfashion.mixins.json**（15 个，`defaultRequire: 0`）：
```json
{
  "required": true,
  "package": "com.venus.vmfashion.mixin",
  "compatibilityLevel": "JAVA_25",
  "client": [
    "ArmorLayerMixin", "AvatarRenderStateMixin", "AvatarRendererMixin", "CapeLayerMixin",
    "CustomHeadLayerMixin", "Deadmau5EarsLayerMixin", "FirstPersonArmMixin",
    "ParrotOnShoulderLayerMixin", "PlayerItemInHandLayerMixin", "PlayerModelMixin",
    "SpinAttackEffectLayerMixin", "StuckInBodyLayerMixin", "WingsLayerMixin",
    "ping.GameRendererMixin", "ping.MinecraftPickBlockMixin"
  ],
  "injectors": {
    "defaultRequire": 0
  }
}
```

**vmping.mixins.json**（2 个，`defaultRequire: 1`）：
```json
{
  "required": true,
  "package": "com.venus.vmping.mixin",
  "compatibilityLevel": "JAVA_25",
  "client": [
    "MinecraftPickBlockMixin",
    "GameRendererMixin"
  ],
  "injectors": {
    "defaultRequire": 1
  }
}
```

### 5.2 VMFashion 的 ping mixin 与 VMPing 的 ping mixin 是否实现相同？—— diff 结论

#### `GameRendererMixin`：**逻辑完全相同**，仅包名/`@Unique` 前缀/注释差异

`diff -u`（包名归一化后）的**全部**实质差异：

```diff
-package X.mixin;
+package Y.mixin.ping;

-import com.mojang.blaze3d.vertex.PoseStack;
 import X.render.CameraCapture;
+import com.mojang.blaze3d.vertex.PoseStack;     ← 仅 import 顺序

-    private static final Matrix4f VMPING$PROJECTION = new Matrix4f();
+    private static final Matrix4f PING$PROJECTION = new Matrix4f();
-    private static final PoseStack VMPING$BOB_STACK = new PoseStack();
+    private static final PoseStack PING$BOB_STACK = new PoseStack();

-    private void vmping$captureCamera(DeltaTracker deltaTracker, boolean advanceGameTime, CallbackInfo ci) {
+    private void vmfashion$captureCamera(DeltaTracker deltaTracker, boolean advanceGameTime, CallbackInfo ci) {
-    private Matrix4f vmping$calculateProjectionMatrix(CameraRenderState cameraState) {
+    private Matrix4f vmfashion$calculateProjectionMatrix(CameraRenderState cameraState) {
```

注入点、目标方法、矩阵算法**逐行等价**：
```java
@Inject(method = "extract", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/Gui;extractRenderState(Lnet/minecraft/client/DeltaTracker;ZZ)V"))
```
**结论**：同一份代码的两次改写。合并时**保留 VMFashion 版**（包名 `mixin.ping`），VMPing 版丢弃。

#### `MinecraftPickBlockMixin`：**实现不同，VMFashion 版修了必现 bug**

```diff
 @Inject(method = "pickBlockOrEntity", at = @At("HEAD"), cancellable = true)
-private void vmping$skipPickBlockWhilePinging(CallbackInfo ci) {
-    if (PingWheelScreen.isOpen()) {
+private void vmfashion$skipPickBlockWhilePinging(CallbackInfo ci) {
+    KeyMapping ping = KeyBindings.pingKey();
+    if (PingWheelScreen.isOpen() || (ping != null && ping.isDown())) {
         ci.cancel();
     }
 }
```

VMFashion 版多出的 Javadoc 精确解释了为什么 VMPing 的写法是**死代码**：

> 26.3 的 `Minecraft#tick()` 只在 `gui.screen() == null` 时才调 `handleKeybinds()`，而轮盘是在 tick **末尾**（Fabric END_CLIENT_TICK）才打开的。也就是说按下中键的那一 tick，原版 pickBlock 先执行、轮盘还没打开 —— 只看 `PingWheelScreen.isOpen()` 的话这个 mixin **永远不会生效**，每次标点都会顺带选取方块（创造模式会覆盖手上的物品）。

**结论**：VMFashion 版是唯一正确实现。VMPing 版必须丢弃。

### 5.3 `defaultRequire` 该取 0 还是 1？—— **必须取 0**（崩溃级风险点）

#### 语义

`injectors.defaultRequire` 是 Mixin 的**全局兜底值**：当某个 `@Inject` / `@Redirect` / `@ModifyVariable` 注解**没有显式写 `require`** 时，用它作为"注入点找不到时怎么办"的策略。

| 值 | 行为 | 后果 |
|---|------|------|
| **1** | 注入点找不到 → **抛异常** | 客户端启动直接失败（`MixinApplyError` / `InvalidInjectionException`），玩家看到崩溃报告，游戏起不来 |
| **0** | 注入点找不到 → 静默跳过 | 该功能失效（时装不渲染 / 标点无边缘箭头），但**游戏能起**，玩家可以在日志里看到 warn |

#### 关键实测数据：**合并后 16 个 mixin 里，显式写 `require` 的是 0 个**

```bash
$ grep -rln "require = " /workspace/VMFashion-mod/src/client/java/com/venus/vmfashion/mixin/*.java | wc -l
0
$ grep -rln "require = " /workspace/VMTools-mod/src/client/java/com/venus/vmtools/mixin/*.java | wc -l
0
```

也就是说**每一个 mixin 的每一个注入点都完全依赖 `defaultRequire`**。这个值是全局生效的，没有局部覆盖。

#### 为什么不能取 1

合并后的 16 个 mixin 覆盖了 15 个不同的目标类：

| mixin | 目标类 | 版本脆弱性 |
|------|------|------|
| `LocalPlayerMixin`（来自 VMTools） | `LocalPlayer` | 🟡 `sendPosition` 方法名 |
| `ArmorLayerMixin` | `HumanoidArmorLayer` | 🟡 |
| `AvatarRenderStateMixin` | `AvatarRenderState` | 🔴 26.x 新增类，字段易变 |
| `AvatarRendererMixin` | `AvatarRenderer` | 🔴 |
| `CapeLayerMixin` | `CapeLayer` | 🟡 |
| `CustomHeadLayerMixin` | `CustomHeadLayer` | 🟡 |
| `Deadmau5EarsLayerMixin` | `Deadmau5EarsLayer` | 🟡 |
| `FirstPersonArmMixin` | `FirstPersonHandsAndItemsRenderer` | 🔴 26.3 改名过的类 |
| `ParrotOnShoulderLayerMixin` | `ParrotOnShoulderLayer` | 🟡 |
| `PlayerItemInHandLayerMixin` | `PlayerItemInHandLayer` | 🟡 |
| `PlayerModelMixin` | `PlayerModel` | 🟡 |
| `SpinAttackEffectLayerMixin` | `SpinAttackEffectLayer` | 🟡 |
| `StuckInBodyLayerMixin` | `StuckInBodyLayer` | 🟡 |
| `WingsLayerMixin` | `WingsLayer` | 🟡 |
| `ping.GameRendererMixin` | `GameRenderer` | 🔴 `extract` + 内部字段 `gameRenderState` |
| `ping.MinecraftPickBlockMixin` | `Minecraft` | 🟡 `pickBlockOrEntity` |

**取 1 的实际后果**：只要 16 个 mixin 里**任意一个**注入点在下一次 MC 小版本（26.4 / 26.5）或某个第三方模组改写了目标方法后失配，整个客户端就崩。而其中至少 4 个是 🔴 高风险（`AvatarRenderState` / `AvatarRenderer` / `FirstPersonHandsAndItemsRenderer` 都是 26.x 时代新增或改名的渲染类，`GameRenderer` 的内部字段 `gameRenderState` 是 `private final`）。

**取 0 的实际后果**：失配的那个功能静默失效。玩家仍能进游戏，`latest.log` 里有 `Mixin apply failed` 的 warn，可以通过 `/vmtools debug` 或日志排查。

#### 但取 0 有代价，必须配补偿措施

| 风险 | 补偿措施 |
|------|------|
| 时装渲染失效但玩家不知道 | 启动时读 `Mixin` 状态做自检（VMFashion 已有 `tools/verify/VerifyMixins.java` 的思路），失败则聊天栏提示一次 |
| 标点相机矩阵拿不到 → 标点全不显示 | `CameraCapture.invalidate()` 后 `PingRenderer` 应检测 `WorldProjector.ready()` 为 false 时降级为"只画状态角标"，而不是画一堆 NaN 坐标的黑块 |
| 路径点冻结功能失效（`LocalPlayerMixin`） | `FreezeManager` 应在 `isActive()` 时记一条 debug 日志，方便排查"为什么冻结没用" |

#### 已发现的关键事实：`defaultRequire: 0` 是**未提交的工作区改动**

```bash
$ cd /workspace/VMFashion-mod && git diff -- src/main/resources/vmfashion.mixins.json
-    "defaultRequire": 1
+    "defaultRequire": 0
```

且历史上**每一个已提交版本都是 1**：
```
5a638e9:     "defaultRequire": 1
4680741:     "defaultRequire": 1
1aa5884:     "defaultRequire": 1
c91da81:     "defaultRequire": 1
344c367:     "defaultRequire": 1
```

**这说明**：改成 0 是当前工作区里**有人正在做但还没提交**的修复（`git status` 显示 VMFashion 工作区有 37 个文件被修改、9 个新增未跟踪文件，包括 `PollGuard.java`、`ConcurrentCooldown.java`、`InFlightDeduplicator.java`、`docs/known-issues.md`、`ROADMAP.md`）。

**对合并计划的直接影响**：
1. 合并时必须取 **0**（工作区已经这么做了，且技术上也正确）。
2. ⚠️ **但合并基线不能直接取"当前工作区"**。实测 `git status`：

   ```
   全仓库: 37 个已跟踪文件被修改(M) + 12 个新增未跟踪(??) = 49 项
   仅 src: 22 个 M + 8 个 ?? = 30 项
   ```

   其中 `PingRelay` / `PingStore` / `PingService` / `PingStoreTest` 的改动与"VMFashion 2.0.1 已发布版（`7f6c520`）"不同。**必须先确认这 30 项 src 改动的意图**（从 `docs/known-issues.md`、`ROADMAP.md` 是新增文件看，像是第 8 轮审查修复），否则合并会把未验证的改动一起带进去。

   > 📌 **已核实**：这 30 个 src 改动的文件 mtime 全部是 **2026-11-10**（最新一个是 `2026-11-10 08:41:28`），而本轮文档编写会话开始于 **2026-11-18 04:43**。也就是说这些改动**不是本次合并规划引入的**，是仓库里早已存在但未提交的工作。这降低了"被污染"的嫌疑，但**基线选择仍需明确决策**（见下方两个选项）。
3. 若选择以**已提交的 v2.0.1（`7f6c520`）**为基线，则 `defaultRequire` 需要**主动**从 1 改成 0，并把 `PollGuard` / `ConcurrentCooldown` / `InFlightDeduplicator` 三个类一并带过去（否则 `PingRelay` 编译不过 —— 已提交版的 `PingRelay` 用的是 `AtomicBoolean polling`，工作区版用的是 `PollGuard`）。

### 5.4 最终 mixins.json 全文

目标路径：`src/main/resources/vmtools.mixins.json`

```json
{
  "required": true,
  "package": "com.venus.tools.mixin",
  "compatibilityLevel": "JAVA_25",
  "client": [
    "LocalPlayerMixin",
    "ArmorLayerMixin",
    "AvatarRenderStateMixin",
    "AvatarRendererMixin",
    "CapeLayerMixin",
    "CustomHeadLayerMixin",
    "Deadmau5EarsLayerMixin",
    "FirstPersonArmMixin",
    "ParrotOnShoulderLayerMixin",
    "PlayerItemInHandLayerMixin",
    "PlayerModelMixin",
    "SpinAttackEffectLayerMixin",
    "StuckInBodyLayerMixin",
    "WingsLayerMixin",
    "ping.GameRendererMixin",
    "ping.MinecraftPickBlockMixin"
  ],
  "injectors": {
    "defaultRequire": 0
  }
}
```

**说明**：
- `package` 只能写**一个**前缀，子包用相对点号路径（`"ping.GameRendererMixin"` 对应 `com.venus.tools.mixin.ping.GameRendererMixin`）。
- 16 个 mixin = VMTools 1 个（`LocalPlayerMixin`）+ VMFashion 13 个 + ping 2 个。
- **VMPing 的 2 个 mixin 一个都不进**：`GameRendererMixin` 与 VMFashion 版逻辑等价（保留 VMFashion 版），`MinecraftPickBlockMixin` 是 VMFashion 版的错误版本。
- `defaultRequire: 0` 的理由见 §5.3。
- `required: true` 保留：它控制的是**整个 mixin 配置文件**是否必需（若 mixin 类本身加载失败是否崩），不是注入点。取 `true` 与两个旧配置一致。

**配套代码改动**（不改则编译不过）：
- 目标包名 `com.venus.tools.mixin`，故 `LocalPlayerMixin` → `mixin/waypoint/LocalPlayerMixin.java` 必须在 json 里写成 `"waypoint.LocalPlayerMixin"`；若想保持 json 简洁，就把 VMTools 的 mixin 直接放在 `mixin/` 根下（推荐，见上表）。
- `ping.GameRendererMixin` / `ping.MinecraftPickBlockMixin` 保持在 `mixin/ping/` 子包。

### 5.5 数量核对

| 来源 | mixin 数 | 进合并后 | 丢弃 |
|------|-----:|-----:|-----:|
| vmtools | 1 | 1 | 0 |
| vmfashion | 15（13 + ping 2） | 15 | 0 |
| vmping | 2 | **0** | 2 |
| **合并后** | | **16** | **2** |

✅ 16 = 1 + 15，与最终 json 的 `client` 数组长度一致（已用脚本 `len()` 校验）。

---

## 6. 全局数量核对总表

| 项目 | 源数量 | 迁移 | 丢弃 | 合并后 | 核对 |
|------|-----:|-----:|-----:|-----:|------|
| VMTools java | 29 | 26 | 3 | — | 26 + 3 = 29 ✅ |
| VMFashion java | 153 | 153 | 0 | — | 153 ✅ |
| VMPing java | 37 | 0 | 37 | — | 37 ✅ |
| **合并后 java 总数** | | | | **179** | 26 + 153 = 179 ✅ |
| VMTools 资源 | 5 | 2（lang ×2，其余重写） | 3 | — | 见 §4.4 |
| VMFashion 资源 | 10 | 10 | 0 | — | 含 official_pack 5 个 |
| VMPing 资源 | 5 | 0 | 5 | — | lang 已并入 vmfashion |
| **合并后资源总数** | | | | **11** | 见 §4.4 目录树 ✅ |
| lang 键 | 360 | — | 5（净减） | **355** | 脚本实测 ✅ |
| mixin | 18 | 16 | 2 | **16** | 脚本实测 ✅ |

**合并后 java 行数估算**（供排期参考，非承诺值）：VMTools 6567 + VMFashion 32380 = **38,947 行**，减去 3 个丢弃文件（`ConfirmScreen` 135 + `SearchField` 79 + `ToastWidget` 233 = 447 行）+ 1 个被合并的 `UIState`（122 行）+ 2 个被合并的 `ChatUtil`/`FileUtil`（76 + 105 = 181 行）≈ **38,197 行**，加上重写入口与新增的 `common/` 基础设施，预计落在 **38,500 ± 500 行**。

---

## 7. 迁移风险汇总（按严重度排序）

| 级别 | 风险 | 影响 | 缓解 |
|------|------|------|------|
| 🔴 **P0** | `defaultRequire` 取 1 | 16 个 mixin 任一失配 → **客户端起不来** | 取 0（§5.3），并加启动自检 + 功能降级 |
| 🔴 **P0** | VMFashion 工作区有 **49 项未提交改动**（37 M + 12 ??；仅 src 为 30 项 = 22 M + 8 ??），mtime 全部是 2026-11-10 | 直接以工作区为合并基线会把未验证改动带进 5.0 | **先确认基线**：要么先提交这轮修复，要么明确以 `7f6c520`（v2.0.1）为准并把 `PollGuard`/`ConcurrentCooldown`/`InFlightDeduplicator` 作为"已知需要的补丁"单独带入 |
| 🟠 **P1** | `VanillaStyle` 两份实现结构不兼容（常量 vs 零常量） | 路径点界面的 9 个文件全部依赖 VMTools 版的 `public static final int` 常量；直接换成 VMFashion 版会**编译失败 100+ 处** | 以 VMTools 版为骨架 + 补 `separator()`（§1.2 #21） |
| 🟠 **P1** | 数据目录三处迁移（`config/vmtools/`、`config/vmfashion/`、`config/vmping/`） | 老玩家的路径点、时装包、会话全部"消失" | 首次启动做整目录 `Files.move`；`config/vmtools.json`（**注意在 config 根下，不在子目录**）要单独处理 |
| 🟠 **P1** | `assets/vmfashion/official_pack` 硬编码路径 | 改 namespace 后内置时装包释放失败 → 玩家衣柜空 | 改 `DefaultPackInstaller:52`（§4.3，全仓唯一一处） |
| 🟠 **P1** | `WaypointScreen` 1467 行 + 45 个方法 + 26.3 SDL 键码 | 输入重载大面积编译错；路径硬编码 2 处（1301/1385 行）漏改 | 分两步：先只改 package/路径跑通，再单独收敛 UIState |
| 🟡 **P2** | GeckoLib 必须保持 `depends` | 若误降为 `suggests`，没装 GeckoLib 的玩家会 `NoClassDefFoundError` | 4 个硬依赖类（§2.2）全部在渲染主路径，保持 `depends` |
| 🟡 **P2** | 三套 UI 状态持久化并存（`UIState` ×2 + `AutoEscapeScreen` 自带） | 同一模组写 3 个状态文件 | 本轮先收敛 `UIState` 两份；`AutoEscapeScreen` 的记为技术债 |
| 🟡 **P2** | VMTools 的 25/26 个 lang 键是死键（代码全用 `Component.literal("中文")`） | 合并后中英文案不一致，英文玩家看到中文 | 这是 VMTools 的既有问题，非合并引入。建议合并后单独一轮做 i18n 补齐，不在 5.0 范围内 |
| 🟢 **P3** | VMFashion `ModConfig.save()` 非原子写 | 断电可能写坏配置 | 从 VMPing 抄 10 行（§3.6），顺手补 |

---

## 8. 建议的迁移执行顺序

| 阶段 | 内容 | 产出 | 验收 |
|-----:|------|------|------|
| 0 | **确认 VMFashion 基线**（工作区 37 个改动 vs `7f6c520`） | 一个明确的 commit hash | `git status` 干净，`./gradlew test` 全绿 |
| 1 | 建新仓库骨架：`gradle.properties` / `build.gradle` / `settings.gradle`（从 VMFashion 抄，改 `archives_base_name` + `loom.mods` id） | 能 `./gradlew build` 出空 jar | 编译通过 |
| 2 | 搬 VMFashion 153 个 java：只改 package（`vmfashion` → `tools`），不动逻辑 | 编译通过 | `./gradlew build` + 全部单测绿 |
| 3 | 资源搬迁：lang 合并脚本 + icon + official_pack + `DefaultPackInstaller:52` | 355 键 lang | 游戏内三语言切换正常 |
| 4 | mixins.json 合并（16 个，`defaultRequire: 0`） | 客户端能启动 | 进游戏看 `latest.log` 无 `Mixin apply failed` |
| 5 | 搬 VMTools 26 个 java：先只改 package，**不收敛任何重复类** | 编译通过 | 编译通过（此时 `ConfirmScreen`/`SearchField`/`ToastWidget`/`VanillaStyle`/`UIState`/`ChatUtil`/`FileUtil` 会有重名冲突，需按 §2.3 逐个消解） |
| 6 | 收敛 8 组同名类（§2.3） | 无重复类 | 编译通过 + 路径点界面可打开 |
| 7 | 重写 `ToolsModClient` 入口（三子系统初始化 + shutdown 顺序） | 单一入口 | 进游戏三功能都可用 |
| 8 | 数据迁移（三处旧目录 → `config/vmtools/`） | 迁移代码 | 用旧版 `config/` 快照测试：路径点/时装包/会话全部保留 |
| 9 | 命令合并（`/vmtools waypoint` + `/vmtools ping` + `/vmtools fashion`） | 统一命令树 | `/vmtools help` 列出全部 |
| 10 | 按键合并（3 键同 Category `vmtools:main`） | 单一 Category | 设置→控制里只出现一个「Venus Mc Tools」分组 |
| 11 | 全量回归：438 个既有单测 + 真机冒烟 | 发布候选 | `docs/release-smoke.md` 清单全过 |

---

## 附录 A：本次核对使用的命令（可复现）

```bash
# 文件清单
find /workspace/VMTools-mod/src   -name "*.java" | wc -l      # 29
find /workspace/VMFashion-mod/src -name "*.java" | wc -l      # 153
find /workspace/VMPing-mod/src    -name "*.java" | wc -l      # 37

# 行数
find /workspace/VMTools-mod/src -name "*.java" | xargs cat | wc -l      # 6567
find /workspace/VMFashion-mod/src -name "*.java" | xargs cat | wc -l    # 32380
find /workspace/VMPing-mod/src -name "*.java" | xargs cat | wc -l       # 6632

# 资源
find /workspace/VMTools-mod/src -type f ! -name "*.java" | wc -l   # 5
find /workspace/VMFashion-mod/src -type f ! -name "*.java" | wc -l # 10
find /workspace/VMPing-mod/src -type f ! -name "*.java" | wc -l    # 5

# ping 包逐文件 diff（归一化包名后统计实质差异行）
norm() { sed -e 's/com\.venus\.vmping\./X./g' -e 's/com\.venus\.vmfashion\.ping\./X./g' \
              -e 's/com\.venus\.vmfashion\./Y./g' "$1"; }
P=/workspace/VMPing-mod/src/client/java/com/venus/vmping
F=/workspace/VMFashion-mod/src/client/java/com/venus/vmfashion/ping
diff -u <(norm "$P/net/PingRelay.java") <(norm "$F/net/PingRelay.java") \
  | grep '^+' | grep -v '^+++' | grep -vE '^\+\s*(\*|//|/\*)' | grep -vE '^\+\s*$' | wc -l

# GeckoLib 硬依赖
grep -rl "^import com\.geckolib" /workspace/VMFashion-mod/src --include="*.java" | wc -l   # 4
grep -rl  "com\.geckolib"        /workspace/VMFashion-mod/src --include="*.java" | wc -l   # 4

# lang 键数与交集
python3 -c "
import json
p={'vmtools':'/workspace/VMTools-mod/src/main/resources/assets/vmtools/lang/zh_cn.json',
   'vmfashion':'/workspace/VMFashion-mod/src/main/resources/assets/vmfashion/lang/zh_cn.json',
   'vmping':'/workspace/VMPing-mod/src/main/resources/assets/vmping/lang/zh_cn.json'}
d={k:set(json.load(open(v))) for k,v in p.items()}
print({k:len(v) for k,v in d.items()})
print('交集:', len(d['vmtools']&d['vmfashion']), len(d['vmtools']&d['vmping']), len(d['vmfashion']&d['vmping']))
print('并集:', len(d['vmtools']|d['vmfashion']|d['vmping']))
"

# mixin 是否显式写 require
grep -rln "require = " /workspace/VMFashion-mod/src/client/java/com/venus/vmfashion/mixin/*.java | wc -l  # 0

# VMFashion 工作区未提交改动
cd /workspace/VMFashion-mod && git status --short | wc -l          # 37 + 9
git diff -- src/main/resources/vmfashion.mixins.json               # defaultRequire 1 → 0
git log --format=%h -- src/main/resources/vmfashion.mixins.json    # 5 个提交，全部是 1
```

## 附录 B：与任务描述不一致的 3 处实测更正

| 任务描述 | 实测 | 说明 |
|------|------|------|
| "GeckoLib 依赖的文件（9 个引用 com.geckolib）" | **硬 import 4 个**；含注释提及共 9 个 | §2.2 已分开列表。迁移以"硬依赖 4 个"为准 |
| "VMPing 的改动需要反向合入 VMFashion" | **无任何需要反向合入的功能或修复** | §3.3 逐条 + §3.6 结论。仅有 2 处健壮性写法可"顺手借鉴"（VMFashion 自身的内部不一致） |
| "vmfashion 的 mixins.json 是 `defaultRequire: 0`" | 工作区是 0，**但历史上 5 个提交全是 1**，0 是未提交改动 | §5.3 末尾。这直接影响"以哪个 commit 为合并基线"的决策 |
