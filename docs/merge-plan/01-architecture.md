# toolsmod 5.0 合并架构设计

> 目标：把 `VMTools-mod`（v4.1.0）、`VMFashion-mod`（v2.0.1）、`VMPing-mod`（v0.1.0，已停更）
> 三个 Fabric 客户端模组合并成单一模组 **Venus Mc Tools 5.0**。
>
> 环境：MC 26.3 / Java 25 / Loom 1.18.4 / Fabric API 0.165.x / Mojang 官方名（不重映射）。
>
> **本文档所有结论都基于对三份源码的实际读取与 diff，不是凭空设计。**
> 每一条"取哪个版本"的裁决后面都附了 diff 证据（差异行数 / 具体差异点 / 调用点计数）。

---

## 0. 结论摘要

| # | 议题 | 结论 |
|---|------|------|
| 1 | 包结构 | 顶层 `com.venus.tools`，下分 `common` / `waypoint` / `escape` / `fashion` / `ping` / `mixin`；12 组同名类中 **8 组取 VMFashion 版改造**（ChatUtil / UIState / ConfirmScreen / SearchField / ToastWidget / VanillaStyle / SettingsScreen / KeyBindings）、**1 组取其一并改造**（FileUtil）、**1 组重新组织**（ModConfig 拆 4 区块）、**1 组零改造**（RetryPolicy）、**1 组新建**（ModMenuIntegration） |
| 2 | 单一入口 | `com.venus.tools.ToolsClient` + `ToolsBootstrap`；初始化 12 步（**数据迁移必须最先**），关闭 12 步 / 4 阶段（沿用 VMFashion 的"先停网络→落盘→关 debounce→释放 GL"顺序，逐步 try/catch 隔离） |
| 3 | 配置体系 | **单一主文件 + 4 个嵌套区块**（`config/toolsmod/config.json`），不是分文件。迁移基于 `JsonObject` 逐字段搬运，新文件存在即跳过，旧文件**永不删除** |
| 4 | 数据目录 | `config/toolsmod/` 为根；**幂等粒度是"每个文件"而非目录**（不用单一标记文件）；`packs/` **只迁用户包不迁服务端包**（后者可重新下载且是体积大头），跨分区退化为逐文件 copy+delete，**全部失败时**才写 `packsDirOverride` 指向旧目录；`session.json` 用 move 迁移 + 重设 POSIX 权限（copy 会留明文残骸） |
| 5 | fabric.mod.json | mod id 取 **`vmtools`**（不是 `toolsmod`）；GeckoLib 进 `depends`（必装）；mixins 合成一份；icon 取 VMTools 的 |
| 6 | 按键分类 | **一个 Category**（`key.category.vmtools.main`）；**翻译键全部保持原样**（否则老玩家的自定义键位全丢） |

**三个最需要拍板的风险**（详见 §7）：
1. GeckoLib 变必装 —— 只想用路径点的玩家被迫多装一个渲染引擎。
2. mod id 从 `vmfashion` 变成 `vmtools` —— 玩家装新 jar 时旧 jar 若未删，两个 mod 会抢同一个 HUD 与中键。
3. `packs/` 目录可能有几百 MB —— 迁移策略必须允许"不迁移"这条路径。

---

## 1. 包结构方案

### 1.1 总体布局

采用 `com.venus.tools` 作根包。命名依据不是"好看"，而是三条硬约束：

1. **Fabric 不要求包名与 mod id 一致**，但 `assets/<modid>/` 目录名必须与 `fabric.mod.json` 的 `id` 一致 —— 所以包名可以自由选。
2. 原三仓库的包名分别是 `com.venus.vmtools` / `com.venus.vmfashion` / `com.venus.vmping`，
   三者的**公共前缀是 `com.venus`**。合并后取 `com.venus.tools`，与三者都不冲突（避免与残留的旧 jar 撞类名）。
3. 子包必须**按功能域**而不是按来源仓库划分，否则半年后又变成"三个模组住在一个 jar 里"。

```text
com.venus.tools
├── ToolsClient.java                    ★ 唯一入口（ClientModInitializer）
├── ToolsBootstrap.java                  初始化/关闭的分步编排（把 ToolsClient 压到 120 行内）
│
├── common/                             ← 三边共用的地基（不含任何业务语义）
│   ├── util/
│   │   ├── ChatUtil.java                 聊天/动作栏/命令发送（取 VMFashion 版改造）
│   │   ├── FileUtil.java                 目录/备份/时间戳文件名（两版一致，取其一）
│   │   ├── HashUtil.java                 sha256（原 VMFashion）
│   │   ├── ConcurrentCooldown.java       冷却（原 VMFashion）
│   │   └── InFlightDeduplicator.java     在飞去重（原 VMFashion）
│   ├── config/
│   │   ├── ToolsConfig.java              ★ 唯一配置类（4 个嵌套区块）
│   │   ├── PingSettings.java             15 项标点配置（原 VMFashion，保持独立类）
│   │   ├── ConfigReloader.java           热更新（原 VMFashion）
│   │   └── ConfigMigrator.java           ★ 旧配置迁移（新增，见 §3.4）
│   ├── path/
│   │   └── ToolsPaths.java               ★ 唯一路径真相源（新增，见 §4.2）
│   ├── migrate/
│   │   ├── DataMigration.java            ★ 数据目录迁移（新增，见 §4.6）
│   │   └── MigrationReport.java          迁移结果（供 UI / 日志 / 诊断）
│   ├── gui/
│   │   ├── VanillaStyle.java             原版容器绘制原语（取 VMFashion 版 + 补转发常量）
│   │   ├── UIState.java                  窗口位置/渲染顺序/衣柜分类（取 VMFashion 版 + 兼容字段）
│   │   ├── ConfirmScreen.java            通用确认框（取 VMFashion 版）
│   │   ├── SettingsScreen.java           ★ 统一设置界面（4 个分区，取 VMFashion 版为壳）
│   │   ├── SettingsLayout.java           流式布局度量（原 VMFashion）
│   │   └── component/
│   │       ├── ToastWidget.java          Toast（取 VMFashion 版）
│   │       ├── SearchField.java          搜索框（取 VMFashion 版）
│   │       ├── ValueSlider.java          滑条（原 VMFashion）
│   │       └── ColorPicker.java          颜色选择器（原 VMTools，泛化掉 WaypointColor 耦合）
│   ├── keybind/
│   │   └── ToolsKeyMappings.java         ★ 唯一按键注册点（合并三份，见 §6.4）
│   ├── command/
│   │   └── ToolsCommand.java             ★ 统一根命令 + 旧命令别名（新增）
│   └── integration/
│       └── ModMenuIntegration.java       取 VMFashion 版，改指向统一 SettingsScreen
│
├── waypoint/                           ← 原 VMTools 的路径点域
│   ├── data/
│   │   ├── Waypoint.java
│   │   ├── WaypointGroup.java
│   │   ├── WaypointColor.java
│   │   ├── WaypointManager.java          CRUD + 备份 + dataVersion
│   │   └── WaypointIO.java               导入导出（含手写 LocalDateTime TypeAdapter）
│   ├── teleport/
│   │   ├── TeleportService.java
│   │   └── FreezeManager.java
│   └── gui/
│       ├── WaypointScreen.java           1467 行
│       ├── EditWaypointScreen.java       621 行
│       ├── EditGroupScreen.java          243 行
│       └── ImportConfirmScreen.java      180 行
│
├── escape/                             ← 原 VMTools 的逃逸域（独立目录，与 waypoint 解耦）
│   ├── AutoEscapeConfig.java
│   ├── AutoEscapeManager.java
│   ├── HealthMonitorConfig.java
│   ├── HealthMonitorManager.java
│   └── AutoEscapeScreen.java             568 行
│
├── fashion/                            ← 原 VMFashion 的时装域（子结构原样保留）
│   ├── cosmetic/   (9 个：PackLoader / CosmeticRegistry / LoadoutStore / …)
│   ├── render/     (9 个 + anim/ 7 个)
│   ├── loadout/    (7 个)
│   ├── sync/       (3 个)
│   ├── net/        (7 个，RetryPolicy 移入 common/)
│   ├── resource/   (2 个)
│   ├── command/    (2 个：FashionCommand / DiagExporter)
│   └── gui/
│       ├── WardrobeScreen.java           1842 行
│       ├── SettingsScreen.java           ★ 废弃，内容并入 common/gui/SettingsScreen
│       ├── PingSettingsScreen.java       保留（标点的二级界面）
│       └── CosmeticIdMatch.java
│
├── ping/                               ← 原 VMPing 的标点域（整体取 VMFashion 的合订版）
│   ├── PingService.java                  生命周期入口
│   ├── core/       (7 个：PingData / PingStore / RoomKey / PollGuard / …)
│   ├── net/        (4 个：PingRelay / PingApi / PingCodec / PingAuthBridge)
│   ├── gui/        (3 个：PingWheelScreen / WheelGeometry / WheelClosePolicy)
│   ├── hud/        (1 个：StatusOverlay)
│   ├── render/     (5 个：PingRenderer / CameraCapture / WorldProjector / EdgeIndicator / EdgeIndicatorMath)
│   ├── command/    (1 个：PingCommand)
│   └── util/       (1 个：SoundPlayer)
│
└── mixin/                              ← 17 个 mixin 全部集中
    ├── LocalPlayerMixin.java            冻结移动包（原 VMTools）
    ├── ping/
    │   ├── GameRendererMixin.java       抓相机矩阵
    │   └── MinecraftPickBlockMixin.java 抑制中键选取方块
    └── fashion/                         13 个渲染 mixin（原 VMFashion 的 mixin/ 根）
        ├── ArmorLayerMixin.java
        ├── AvatarRenderStateMixin.java
        ├── AvatarRendererMixin.java
        ├── CapeLayerMixin.java
        ├── CustomHeadLayerMixin.java
        ├── Deadmau5EarsLayerMixin.java
        ├── FirstPersonArmMixin.java
        ├── ParrotOnShoulderLayerMixin.java
        ├── PlayerItemInHandLayerMixin.java
        ├── PlayerModelMixin.java
        ├── SpinAttackEffectLayerMixin.java
        ├── StuckInBodyLayerMixin.java
        └── WingsLayerMixin.java
```

**为什么 `mixin/` 要按来源分子目录，而不是按被注入的类分？**

因为 mixin 的 `@Unique` 成员前缀必须与子目录解耦。现状是三个仓库各自用 `vmping$` / `vmfashion$` 前缀，合并后如果混在同一层，一眼看不出哪些成员属于哪个功能域，未来删功能时无法安全地定位。分子目录后约定：**`mixin/ping/` 下的 `@Unique` 一律 `ping$` 前缀，`mixin/fashion/` 下 `fashion$`，`mixin/` 根下 `tools$`**。

注意 `mixin/fashion/` 目录**不需要**改现有 13 个类的 `@Unique` 前缀（它们已经是 `vmfashion$`），改前缀要动 30+ 处且无收益。只要求新增代码遵循新约定。

### 1.2 同名类冲突裁决（12 组）

裁决依据是实际 diff。下面逐组给出：

---

#### ① ChatUtil（3 份）

| 版本 | 路径 | 行数 | 关键特征 |
|------|------|-----:|---------|
| Tools | `com.venus.vmtools.util.ChatUtil` | 76 | `public class`；`"[VMTools] "` 硬编码在 `showLocalMessage` 里；只有 String 重载；**全仓库 0 个调用点** |
| Fashion | `com.venus.vmfashion.util.ChatUtil` | 104 | `public class`；`private static final String PREFIX`；有 `prefixed()` + Component 重载；`showLocalMessage` 59 处调用、`prefixed` 2 处 |
| Ping | `com.venus.vmping.util.ChatUtil` | 50 | `public final class` + 私有构造；方法名是 `showMessage()` / `showRaw()`；`showMessage` 16 处、`showRaw` 2 处 |

diff 结论：**Fashion 版是 Tools 版的严格超集**（多了 `prefixed()` 与 Component 重载），Ping 版是 Fashion 版的**旧命名子集**（`showMessage` ≡ `showLocalMessage`，且缺 `sendCommand` / `sendMessage`）。

**裁决：取 Fashion 版并改造。**

```java
package com.venus.tools.common.util;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * 聊天栏 / 动作栏 / 命令发送工具。
 *
 * <p>合并自三份实现：
 * <ul>
 *   <li>VMFashion 版提供 {@link #prefixed(Component)} 与 Component 重载（i18n 规范）；</li>
 *   <li>VMTools 版提供 {@link #sendCommand(String)} / {@link #sendMessage(String)}
 *       —— VMTools 那边这两个方法是死代码，但合并后 {@code TeleportService}
 *       会改用它们，消掉自己手写的一份 sendCommand；</li>
 *   <li>VMPing 版的 {@code showMessage} / {@code showRaw} 保留为别名，
 *       避免改 VMPing 迁移过来的 16 + 2 处调用点。</li>
 * </ul>
 */
public final class ChatUtil {

    /** 聊天栏前缀。合并后统一成 [VMTools]，与 mod 名一致。 */
    private static final String PREFIX = "[VMTools] ";

    private ChatUtil() {
    }

    /** 发送命令到服务器（不显示在聊天栏）。 */
    public static void sendCommand(String command) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.getConnection() == null || command == null) {
            return;
        }
        String finalCommand = command.startsWith("/") ? command.substring(1) : command;
        client.execute(() -> {
            // 二次判空：client.execute 是排队到下一帧，排队期间可能已断线
            if (client.getConnection() != null) {
                client.getConnection().sendCommand(finalCommand);
            }
        });
    }

    /** 发送聊天消息（显示在聊天栏）。 */
    public static void sendMessage(String message) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.getConnection() == null || message == null) {
            return;
        }
        client.execute(() -> {
            if (client.getConnection() != null) {
                client.getConnection().sendChat(message);
            }
        });
    }

    /** 给一条消息加上 {@code [VMTools] } 前缀。 */
    public static Component prefixed(Component message) {
        Component body = message == null ? Component.empty() : message;
        return Component.literal(PREFIX).append(body);
    }

    /** 显示本地提示消息（String 重载，仅用于"内容本身不是文案"的场景）。 */
    public static void showLocalMessage(String message) {
        showLocalMessage(Component.literal(message == null ? "" : message));
    }

    /** 显示本地提示消息（推荐传 {@code Component.translatable(...)}）。 */
    public static void showLocalMessage(Component message) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            return;
        }
        Component line = prefixed(message);
        client.execute(() -> {
            if (client.player != null) {
                client.player.sendSystemMessage(line);
            }
        });
    }

    /** VMPing 迁移过来的旧名字，等价于 {@link #showLocalMessage(Component)}。 */
    public static void showMessage(Component message) {
        showLocalMessage(message);
    }

    /** 调试用：把原始文本（含第三方异常串）打进聊天栏，仅 {@code /vmtools ping debug} 调用。 */
    public static void showRaw(String text) {
        showLocalMessage(Component.literal(text == null ? "" : text));
    }

    /** 显示动作栏消息（String 重载）。 */
    public static void showActionBar(String message) {
        showActionBar(Component.literal(message == null ? "" : message));
    }

    /** 显示动作栏消息（推荐传 {@code Component.translatable(...)}）。 */
    public static void showActionBar(Component message) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            return;
        }
        Component line = message == null ? Component.empty() : message;
        client.execute(() -> {
            if (client.player != null) {
                client.player.sendOverlayMessage(line);
            }
        });
    }
}
```

改动点只有 3 个：包名、`PREFIX` 内容、`showMessage`/`showRaw` 别名。**合并后 313 个翻译键一个都不用改**（见 §6.6 的迁移策略与 §6.3 的论证）。

---

#### ② FileUtil（2 份，代码完全一致）

```text
$ diff -u VMTools-mod/.../util/FileUtil.java VMFashion-mod/.../util/FileUtil.java
@@ 包名
@@ import com.venus.vmtools.VMToolsClient → com.venus.vmfashion.VMFashionClient
@@ CONFIG_DIR: resolve("vmtools") → resolve("vmfashion")
@@ 4 处 LOGGER.error/info
```

**除包名 / LOGGER / 目录名外，逐字节相同。** 且两边的调用点都是 0（`grep -rn "FileUtil" .../src` 只命中自身定义）。

**裁决：取其一并改造（抽到 `common/util/`），零风险。**

改造点：目录常量改为从 `ToolsPaths` 取，消掉"每个功能域各自硬编码目录名"的问题。

```java
package com.venus.tools.common.util;

import com.venus.tools.common.path.ToolsPaths;
import com.venus.tools.ToolsClient;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** 文件工具类（原 VMTools / VMFashion 两份实现逐字节相同，合并后只此一份）。 */
public final class FileUtil {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    private FileUtil() {
    }

    /** 确保配置根目录存在。 */
    public static void ensureConfigDir() {
        try {
            Files.createDirectories(ToolsPaths.ROOT);
        } catch (IOException e) {
            ToolsClient.LOGGER.error("创建配置目录失败", e);
        }
    }

    /** 配置根目录（{@code config/toolsmod}）。 */
    public static Path getConfigDir() {
        ensureConfigDir();
        return ToolsPaths.ROOT;
    }

    /** 导出目录（{@code config/toolsmod/exports}）。 */
    public static Path getExportDir() {
        Path exportDir = ToolsPaths.ROOT.resolve("exports");
        try {
            Files.createDirectories(exportDir);
        } catch (IOException e) {
            ToolsClient.LOGGER.error("创建导出目录失败", e);
        }
        return exportDir;
    }

    /** 生成带时间戳的文件名。 */
    public static String generateTimestampFilename(String prefix, String extension) {
        return String.format("%s_%s.%s", prefix, LocalDateTime.now().format(STAMP), extension);
    }

    /** 备份文件到 {@code backups/<原名>_<时间戳>.json}。 */
    public static boolean backupFile(Path source) {
        if (source == null || !Files.exists(source)) {
            return false;
        }
        try {
            Path backupDir = ToolsPaths.ROOT.resolve("backups");
            Files.createDirectories(backupDir);
            String filename = source.getFileName().toString();
            String stamp = LocalDateTime.now().format(STAMP);
            String backupName = filename.endsWith(".json")
                    ? filename.substring(0, filename.length() - 5) + "_" + stamp + ".json"
                    : filename + "_" + stamp;
            Path backupPath = backupDir.resolve(backupName);
            Files.copy(source, backupPath, StandardCopyOption.REPLACE_EXISTING);
            ToolsClient.LOGGER.info("已备份文件到: {}", backupPath);
            return true;
        } catch (IOException e) {
            ToolsClient.LOGGER.error("备份文件失败", e);
            return false;
        }
    }

    public static boolean isReadable(Path path) {
        return path != null && Files.exists(path) && Files.isReadable(path);
    }

    public static boolean isWritable(Path path) {
        if (path == null) {
            return false;
        }
        if (Files.exists(path)) {
            return Files.isWritable(path);
        }
        Path parent = path.getParent();
        return parent != null && Files.isWritable(parent);
    }
}
```

> 顺带修了原实现的一个小 bug：`filename.replace(".json", ...)` 会把 `a.b.json` 里**所有** `.json` 都替换掉，改用 `endsWith` + `substring`。

---

#### ③ UIState（2 份，字段名不同）

| 版本 | 路径 | 字段 |
|------|------|------|
| Tools | `feature/waypoint/UIState` | `windowStates`, **`groupRenderOrder`** |
| Fashion | `ui/UIState` | `windowStates`, **`renderOrder`**, `wardrobeCategory` |

`WindowState` 内部类两边**逐字段相同**（`x` / `y` / `expanded` / `width = -1` / `maxHeight = -1`）。
Fashion 版额外做了：`save()` 加 `synchronized` + `createTempFile` 唯一临时名 + `ATOMIC_MOVE` 降级。Tools 版是裸 `Files.writeString`。

**关键差异是 Gson 字段名 `groupRenderOrder` vs `renderOrder`** —— 直接换类会让老 VMTools 玩家的分组层级顺序丢失（读出来是 null → 回退默认顺序）。

**裁决：取 Fashion 版 + 加 `@SerializedName` 兼容旧字段。**

```java
package com.venus.tools.common.gui;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.annotations.SerializedName;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.path.ToolsPaths;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * UI 状态持久化 —— 窗口位置 / 展开状态 / 渲染顺序 / 衣柜上次分类。
 *
 * <p>合并自两份实现：
 * <ul>
 *   <li>取 VMFashion 版的 {@code renderOrder} 字段名与原子写盘实现（旧 VMTools 版是裸 writeString，
 *       写一半崩溃会留下截断 JSON）；</li>
 *   <li>用 {@link SerializedName} 的 {@code alternate} 兼容旧 VMTools 数据的 {@code groupRenderOrder}
 *       —— 路径点界面 1467 行里 6 处依赖这份顺序，丢了玩家会看到分组层级被重置；</li>
 *   <li>{@code wardrobeCategory} 是 VMFashion 独有的，保留。</li>
 * </ul>
 */
public final class UIState {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** 窗口状态（key 为窗口标识：分组 id 或衣柜窗口名）。 */
    private Map<String, WindowState> windowStates = new HashMap<>();

    /**
     * 窗口渲染顺序（最后 = 最上层）。
     *
     * <p>{@code alternate = "groupRenderOrder"} 让 Gson 在读到旧 VMTools 数据时
     * 把 {@code groupRenderOrder} 的值灌进这个字段，写回时统一写成 {@code renderOrder}。
     */
    @SerializedName(value = "renderOrder", alternate = {"groupRenderOrder"})
    private List<String> renderOrder = new ArrayList<>();

    /** 衣柜上次选中的分类 key（{@code "all"} 或分类 key）。 */
    private String wardrobeCategory = "all";

    public static class WindowState {
        public int x;
        public int y;
        public boolean expanded;
        public int width = -1;
        public int maxHeight = -1;

        public WindowState() {
        }

        public WindowState(int x, int y, boolean expanded) {
            this.x = x;
            this.y = y;
            this.expanded = expanded;
        }
    }

    /** 从 {@code config/toolsmod/ui_state.json} 加载。 */
    public static UIState load() {
        Path path = ToolsPaths.UI_STATE;
        if (!Files.exists(path)) {
            return new UIState();
        }
        try {
            String json = Files.readString(path);
            UIState state = GSON.fromJson(json, UIState.class);
            if (state == null) {
                return new UIState();
            }
            if (state.windowStates == null) {
                state.windowStates = new HashMap<>();
            }
            if (state.renderOrder == null) {
                state.renderOrder = new ArrayList<>();
            }
            if (state.wardrobeCategory == null || state.wardrobeCategory.isBlank()) {
                state.wardrobeCategory = "all";
            }
            return state;
        } catch (Exception e) {
            ToolsClient.LOGGER.warn("加载 UI 状态失败，使用默认值: {}", e.toString());
            return new UIState();
        }
    }

    /**
     * 保存 UI 状态（临时文件 + 原子替换）。
     *
     * <p>整段 {@code synchronized} 且临时文件用 {@code createTempFile} 取唯一名字：
     * 固定名 {@code ui_state.json.tmp} 在两个线程并发 save 时会互相覆盖，
     * 甚至把半截 JSON move 到目标文件。
     */
    public synchronized void save() {
        Path tmp = null;
        try {
            Path parent = ToolsPaths.UI_STATE.getParent();
            Files.createDirectories(parent);
            tmp = Files.createTempFile(parent, "ui_state-", ".tmp");
            Files.writeString(tmp, GSON.toJson(this));
            try {
                Files.move(tmp, ToolsPaths.UI_STATE, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException notAtomic) {
                // 部分文件系统（网络盘 / 容器 overlay）不支持原子移动：退化成普通替换
                Files.move(tmp, ToolsPaths.UI_STATE, StandardCopyOption.REPLACE_EXISTING);
            }
            tmp = null;
        } catch (IOException e) {
            ToolsClient.LOGGER.error("保存 UI 状态失败", e);
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // 清理临时文件失败无所谓，下次写入会用新的唯一名字
                }
            }
        }
    }

    public WindowState getWindowState(String windowId) {
        return windowStates.get(windowId);
    }

    public void setWindowState(String windowId, int x, int y, boolean expanded, int width, int maxHeight) {
        WindowState ws = new WindowState(x, y, expanded);
        ws.width = width;
        ws.maxHeight = maxHeight;
        windowStates.put(windowId, ws);
    }

    public void removeWindowState(String windowId) {
        windowStates.remove(windowId);
    }

    public Map<String, WindowState> getWindowStates() {
        return windowStates;
    }

    /** 窗口渲染顺序（最后 = 最上层）。 */
    public List<String> getRenderOrder() {
        return renderOrder;
    }

    public void setRenderOrder(List<String> renderOrder) {
        this.renderOrder = renderOrder == null ? new ArrayList<>() : renderOrder;
    }

    /** 路径点界面沿用旧方法名，避免改 WaypointScreen 里的 6 处调用。 */
    public List<String> getGroupRenderOrder() {
        return renderOrder;
    }

    public void setGroupRenderOrder(List<String> groupRenderOrder) {
        setRenderOrder(groupRenderOrder);
    }

    public String getWardrobeCategory() {
        return wardrobeCategory;
    }

    public void setWardrobeCategory(String wardrobeCategory) {
        this.wardrobeCategory = wardrobeCategory == null || wardrobeCategory.isBlank()
                ? "all" : wardrobeCategory.trim();
    }
}
```

---

#### ④ ConfirmScreen（2 份，参数类型不同）

| 版本 | 参数类型 | 配色来源 | 调用点 |
|------|---------|---------|-------|
| Tools | `String title/message/confirmText`，硬编码中文 | `VanillaStyle.*` 常量 | **2 处**（`WaypointScreen:1152` / `:1171`） |
| Fashion | `Component title/message/confirmText`，`Component.translatable` | `ModConfig.UI.*` | **0 处**（只有 `VanillaStyle` 的 javadoc 提到它） |

有意思的反差：**有调用点的是旧版，没调用点的是新版**。Fashion 的 ConfirmScreen 是从 Tools 抄过来后改造的，但改造完没接进衣柜（衣柜的删除确认走的是 Toast + 直接执行）。

**裁决：取 Fashion 版**（Component + i18n + alpha 参数 + 原版双线分隔线），**并给 Tools 的 2 处调用点补 translatable 包装**。理由：合并后所有玩家可见文案都要走 i18n（Fashion 的 267 个键已经这么做了），保留 String 版会变成"半个模组有 i18n、半个没有"。

```java
package com.venus.tools.common.gui;

import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.gui.component.ToastWidget;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * 通用确认对话框（删除 / 覆盖等危险操作的二次确认）。
 *
 * <p>合并自 VMFashion 版：文案走 {@link Component}（i18n），配色走 {@link ToolsConfig.UI}，
 * 面板用原版容器画法（黑外框 + 白高光 + 深灰阴影 + 双线分隔线）。
 * 原 VMTools 版的 {@code String} 构造器已删除，2 处调用点改传 {@code Component.translatable}。
 */
public class ConfirmScreen extends Screen {

    private static final int PANEL_WIDTH = 220;
    private static final int PANEL_HEIGHT = 100;
    private static final int HEADER_HEIGHT = 26;

    private final Screen parent;
    private final Component title;
    private final Component message;
    private final Component confirmText;
    private final Runnable onConfirm;
    private final Runnable onCancel;

    public ConfirmScreen(Screen parent, Component title, Component message, Component confirmText,
                         Runnable onConfirm, Runnable onCancel) {
        super(title);
        this.parent = parent;
        this.title = title;
        this.message = message;
        this.confirmText = confirmText;
        this.onConfirm = onConfirm;
        this.onCancel = onCancel;
    }

    /** 删除确认（文案 key：{@code tools.gui.confirm_delete_*}）。 */
    public static ConfirmScreen createDeleteConfirm(Screen parent, Component itemName, Runnable onConfirm) {
        return new ConfirmScreen(
                parent,
                Component.translatable("tools.gui.confirm_delete_title"),
                Component.translatable("tools.gui.confirm_delete_message", itemName),
                Component.translatable("tools.gui.delete"),
                onConfirm,
                () -> {
                }
        );
    }

    @Override
    protected void init() {
        int centerY = this.height / 2;
        int panelX = this.width / 2 - PANEL_WIDTH / 2;
        int panelY = centerY - PANEL_HEIGHT / 2;

        this.addRenderableWidget(Button.builder(confirmText, button -> {
            if (onConfirm != null) {
                onConfirm.run();
            }
            onClose();
        }).bounds(panelX + 20, panelY + PANEL_HEIGHT - 30, 80, 20).build());

        this.addRenderableWidget(Button.builder(
                Component.translatable("tools.gui.cancel"),
                button -> {
                    if (onCancel != null) {
                        onCancel.run();
                    }
                    onClose();
                }).bounds(panelX + PANEL_WIDTH - 100, panelY + PANEL_HEIGHT - 30, 80, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, ToolsConfig.UI.OVERLAY_COLOR);

        int centerX = this.width / 2;
        int centerY = this.height / 2;
        int panelX = centerX - PANEL_WIDTH / 2;
        int panelY = centerY - PANEL_HEIGHT / 2;

        VanillaStyle.panel(context, panelX, panelY, PANEL_WIDTH, PANEL_HEIGHT, 1.0f);
        VanillaStyle.separator(context, panelX + 1, panelX + PANEL_WIDTH - 1, panelY + HEADER_HEIGHT, 1.0f);

        drawCenteredText(context, title, centerX,
                panelY + (HEADER_HEIGHT - this.font.lineHeight) / 2, ToolsConfig.UI.TEXT_COLOR);
        drawCenteredText(context, message, centerX, panelY + 45, ToolsConfig.UI.DANGER_COLOR);

        super.extractRenderState(context, mouseX, mouseY, delta);
        ToastWidget.render(context);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        // 点击面板外取消（原版行为）
        int panelX = this.width / 2 - PANEL_WIDTH / 2;
        int panelY = this.height / 2 - PANEL_HEIGHT / 2;
        if (event.x() < panelX || event.x() > panelX + PANEL_WIDTH
                || event.y() < panelY || event.y() > panelY + PANEL_HEIGHT) {
            onClose();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /**
     * 居中画一行文案（<b>不带阴影</b>）。
     *
     * <p>不用 {@code context.centeredText}：那个重载固定带阴影，阴影色是"颜色除以 4"，
     * 深灰文字的阴影接近纯黑，压在 {@code #C6C6C6} 浅灰面板上会糊成脏边。
     */
    private void drawCenteredText(GuiGraphicsExtractor context, Component text, int centerX, int y, int color) {
        String plain = text == null ? "" : text.getString();
        context.text(this.font, plain, centerX - this.font.width(plain) / 2, y, color, false);
    }
}
```

Tools 的 2 处调用点改成：

```java
// 原：ConfirmScreen.createDeleteConfirm(this, waypoint.getName(), () -> { … })
ConfirmScreen.createDeleteConfirm(this, Component.literal(waypoint.getName()), () -> { … })
```

---

#### ⑤ SearchField（2 份，只差 hint 文案）

diff 只有两行：`Component.literal("🔍 搜索路径点...")` → `Component.translatable("vmfashion.search.hint")`。

**但更重要的是调用点**：`grep -rn "SearchField"` 显示**只有 `WardrobeScreen` 用**（Tools 的 `WaypointScreen` 用的是原生 `EditBox` 手写搜索逻辑）。所以 Tools 版的 SearchField 是死代码。

**裁决：取 Fashion 版，hint key 改为 `tools.search.hint`。**

```java
package com.venus.tools.common.gui.component;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/**
 * 搜索框组件 —— 封装 {@link EditBox} + hint + 变更回调。
 *
 * <p>合并后只此一份（原 VMTools 版无调用点，其路径点界面的搜索是手写 EditBox）。
 * hint 走语言文件 {@code tools.search.hint}，不再硬编码中文。
 */
public class SearchField {

    private final EditBox textField;
    private Consumer<String> onChanged;
    private String lastQuery = "";

    public SearchField(Font font, int x, int y, int width, int height) {
        this.textField = new EditBox(font, x, y, width, height,
                Component.translatable("tools.search.hint"));
        this.textField.setHint(Component.translatable("tools.search.hint")
                .withStyle(s -> s.withColor(0xFF888888)));
        this.textField.setResponder(this::onTextChanged);
    }

    private void onTextChanged(String text) {
        String normalized = text == null ? "" : text.trim();
        if (normalized.equals(lastQuery)) {
            return;
        }
        lastQuery = normalized;
        if (onChanged != null) {
            onChanged.accept(normalized);
        }
    }

    public void setOnChanged(Consumer<String> callback) {
        this.onChanged = callback;
    }

    public String getQuery() {
        return lastQuery;
    }

    public void setQuery(String query) {
        this.textField.setValue(query == null ? "" : query);
    }

    public EditBox editBox() {
        return textField;
    }

    public void render(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        textField.render(context, mouseX, mouseY, delta);
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return textField.mouseClicked(mouseX, mouseY, button);
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return textField.keyPressed(keyCode, scanCode, modifiers);
    }

    public boolean charTyped(char chr, int modifiers) {
        return textField.charTyped(chr, modifiers);
    }
}
```

> ⚠️ 落地时需对照 `WardrobeScreen` 现有的 `searchField.xxx()` 调用点逐个核对方法名与签名，
> 原 `SearchField` 的公开方法集合以 `VMFashion-mod/.../gui/component/SearchField.java` 为准。

---

#### ⑥ ToastWidget（2 份，Fashion 版是超集）

| 维度 | Tools 版（231 行） | Fashion 版（约 340 行） |
|------|------------------|---------------------|
| 列表容器 | `ArrayList` | `CopyOnWriteArrayList`（渲染线程遍历 + 任意线程投递） |
| 文案类型 | 只有 `String` | `Component` + `String` 重载 |
| 配置开关 | 无 | `isToastEnabled()` 读 `ModConfig#isToastEnabled()` |
| 换行 | 每帧重算（O(n²)） | 按宽度缓存（`plain()` / `lines()` / `linesWidth`） |
| 上限 | `size() > 5` 单次 remove | `while (size() > MAX_TOASTS)` 收敛 |
| `render` 重载 | `(context)` + `(context, w, h)` | 同（两参版本保留） |

**裁决：取 Fashion 版**，把 `isToastEnabled()` 的数据源从 `VMFashionClient.getConfig()` 换成 `ToolsClient.getConfig()`，`ModConfig` 换成 `ToolsConfig`。

调用点迁移代价：
- Tools 侧 24 处（`showError` 11 + `showSuccess` 11 + `showInfo` 2），传的是 String → 保留 String 重载即可零改动
- Tools 侧 `render(context, width, height)` 1 处（`WaypointScreen:447`）→ Fashion 版有此重载
- Fashion 侧 8 处（全部已是 Component）

---

#### ⑦ VanillaStyle（2 份，可见性与签名都不同）

| 维度 | Tools 版（130 行） | Fashion 版（约 130 行） |
|------|------------------|----------------------|
| 类可见性 | `public final class` | `final class`（**包私有**） |
| 色板常量 | 自带 17 个 `public static final int` | **全删**，改为读 `ModConfig.UI.*` |
| 方法签名 | `panel(ctx,x,y,w,h)` 无 alpha | `panel(ctx,x,y,w,h,alpha)` 全部带 alpha |
| 独有常量 | `SCROLLBAR_COLOR` / `SCROLLBAR_BG_COLOR` / `DRAG_HANDLE_COLOR` | 无（衣柜不需要滚动条与拖拽手柄） |

**裁决：取 Fashion 版 + 改 `public` + 补回 3 个 Tools 独有的转发常量。**

为什么补转发常量而不是改 60 个调用点：Tools 的 7 个 GUI 里共有 **60 处** `VanillaStyle.XXX` 常量引用（`WaypointScreen` 13 处、`AutoEscapeScreen` 10 处、`EditWaypointScreen` 9 处、`EditGroupScreen` 7 处、`ImportConfirmScreen` 8 处、`ConfirmScreen` 4 处、`SettingsScreen` 4 处、`WaypointScreen` 内部绘制 5 处）。加 17 行转发常量 vs 改 60 处引用 —— 前者是单点改动、且**单一真相源仍指向 `ToolsConfig.UI`**。

```java
package com.venus.tools.common.gui;

import com.venus.tools.common.config.ToolsConfig;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Minecraft <b>原版容器界面</b>的绘制原语（面板 / 物品格 / 凸起凹陷 / 双线分隔）。
 *
 * <p>所有画法都是从客户端 jar 的
 * {@code assets/minecraft/textures/gui/container/inventory.png} 里<b>逐像素量出来</b>的：
 * <ul>
 *   <li>面板底 {@code #C6C6C6}、外框 {@code #000000}、内侧高光 {@code #FFFFFF}、右下阴影 {@code #555555}；</li>
 *   <li>物品格内底 {@code #8B8B8B}、边框 {@code #373737}；</li>
 *   <li>凸起 / 凹陷：原版 GUI 从不靠颜色表示状态，只靠"光从左上打来"。</li>
 * </ul>
 *
 * <p><b>合并说明</b>：取 VMFashion 版（带 {@code alpha} 参数，衣柜打开动画必需），
 * 类可见性从包私有改为 {@code public}（合并后跨包使用），
 * 并把 VMTools 版独有的 3 个常量以"转发到 {@link ToolsConfig.UI}"的形式补回 ——
 * 这样 7 个 GUI 里 60 处 {@code VanillaStyle.XXX} 引用零改动，
 * 而色板的单一真相源仍然是 {@link ToolsConfig.UI}。
 */
public final class VanillaStyle {

    // ---- 色板转发（真相源：ToolsConfig.UI）----
    public static final int PANEL_COLOR = ToolsConfig.UI.PANEL_COLOR;
    public static final int PANEL_BORDER = ToolsConfig.UI.PANEL_BORDER;
    public static final int PANEL_HIGHLIGHT = ToolsConfig.UI.PANEL_HIGHLIGHT;
    public static final int PANEL_SHADOW = ToolsConfig.UI.PANEL_SHADOW;
    public static final int SLOT_COLOR = ToolsConfig.UI.SLOT_COLOR;
    public static final int SLOT_BORDER = ToolsConfig.UI.SLOT_BORDER;
    public static final int TEXT_COLOR = ToolsConfig.UI.TEXT_COLOR;
    public static final int MUTED_COLOR = ToolsConfig.UI.MUTED_COLOR;
    public static final int HOVER_COLOR = ToolsConfig.UI.HOVER_COLOR;
    public static final int ACCENT_COLOR = ToolsConfig.UI.ACCENT_COLOR;
    public static final int SUCCESS_COLOR = ToolsConfig.UI.SUCCESS_COLOR;
    public static final int DANGER_COLOR = ToolsConfig.UI.DANGER_COLOR;
    public static final int OVERLAY_COLOR = ToolsConfig.UI.OVERLAY_COLOR;
    // ---- VMTools 版独有，补回 ----
    public static final int SCROLLBAR_COLOR = ToolsConfig.UI.SCROLLBAR_COLOR;
    public static final int SCROLLBAR_BG_COLOR = ToolsConfig.UI.SCROLLBAR_BG_COLOR;
    public static final int DRAG_HANDLE_COLOR = ToolsConfig.UI.DRAG_HANDLE_COLOR;
    public static final int BADGE_BG_COLOR = ToolsConfig.UI.BADGE_BG_COLOR;

    private VanillaStyle() {
    }

    /** 给颜色乘一个透明度系数（打开动画淡入用）。 */
    public static int withAlpha(int color, float factor) {
        if (factor >= 1.0f) {
            return color;
        }
        int alpha = (int) (((color >>> 24) & 0xFF) * Math.max(0.0f, factor));
        return (alpha << 24) | (color & 0x00FFFFFF);
    }

    /** 原版容器面板。 */
    public static void panel(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        if (w <= 4 || h <= 4) {
            return;
        }
        context.fill(x, y, x + w, y + h, withAlpha(ToolsConfig.UI.PANEL_COLOR, alpha));
        context.fill(x + 1, y + 1, x + w - 1, y + 3, withAlpha(ToolsConfig.UI.PANEL_HIGHLIGHT, alpha));
        context.fill(x + 1, y + 1, x + 3, y + h - 1, withAlpha(ToolsConfig.UI.PANEL_HIGHLIGHT, alpha));
        context.fill(x + 1, y + h - 3, x + w - 1, y + h - 1, withAlpha(ToolsConfig.UI.PANEL_SHADOW, alpha));
        context.fill(x + w - 3, y + 1, x + w - 1, y + h - 1, withAlpha(ToolsConfig.UI.PANEL_SHADOW, alpha));
        int border = withAlpha(ToolsConfig.UI.PANEL_BORDER, alpha);
        context.fill(x + 1, y, x + w - 1, y + 1, border);
        context.fill(x + 1, y + h - 1, x + w - 1, y + h, border);
        context.fill(x, y + 1, x + 1, y + h - 1, border);
        context.fill(x + w - 1, y + 1, x + w, y + h - 1, border);
    }

    /** 兼容旧 VMTools 的 5 参调用（无淡入动画）。 */
    public static void panel(GuiGraphicsExtractor context, int x, int y, int w, int h) {
        panel(context, x, y, w, h, 1.0f);
    }

    /** 原版物品格（凹槽）。 */
    public static void slot(GuiGraphicsExtractor context, int x, int y, int w, int h, float alpha) {
        if (w <= 2 || h <= 2) {
            return;
        }
        context.fill(x, y, x + w, y + h, withAlpha(ToolsConfig.UI.SLOT_BORDER, alpha));
        context.fill(x + 1, y + 1, x + w - 1, y + h - 1, withAlpha(ToolsConfig.UI.SLOT_COLOR, alpha));
        int highlight = withAlpha(ToolsConfig.UI.PANEL_HIGHLIGHT, alpha);
        context.fill(x + w - 2, y + 1, x + w - 1, y + h - 1, highlight);
        context.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, highlight);
    }

    /** 兼容旧 VMTools 的 5 参调用。 */
    public static void slot(GuiGraphicsExtractor context, int x, int y, int w, int h) {
        slot(context, x, y, w, h, 1.0f);
    }

    /** 原版凸起 / 凹陷块。 */
    public static void bevel(GuiGraphicsExtractor context, int x, int y, int w, int h,
                             int fillColor, boolean sunken, float alpha) {
        if (w <= 1 || h <= 1) {
            return;
        }
        context.fill(x, y, x + w, y + h, withAlpha(fillColor, alpha));
        int light = withAlpha(ToolsConfig.UI.PANEL_HIGHLIGHT, alpha);
        int dark = withAlpha(ToolsConfig.UI.PANEL_SHADOW, alpha);
        if (sunken) {
            context.fill(x, y, x + w, y + 1, dark);
            context.fill(x, y, x + 1, y + h, dark);
            context.fill(x, y + h - 1, x + w, y + h, light);
            context.fill(x + w - 1, y, x + w, y + h, light);
        } else {
            context.fill(x, y, x + w, y + 1, light);
            context.fill(x, y, x + 1, y + h, light);
            context.fill(x, y + h - 1, x + w, y + h, dark);
            context.fill(x + w - 1, y, x + w, y + h, dark);
        }
    }

    /** 兼容旧 VMTools 的 7 参调用。 */
    public static void bevel(GuiGraphicsExtractor context, int x, int y, int w, int h,
                             int fillColor, boolean sunken) {
        bevel(context, x, y, w, h, fillColor, sunken, 1.0f);
    }

    /** 原版"凸起分隔线"：1px 深灰 + 1px 白。 */
    public static void separator(GuiGraphicsExtractor context, int x0, int x1, int y, float alpha) {
        context.fill(x0, y, x1, y + 1, withAlpha(ToolsConfig.UI.PANEL_SHADOW, alpha));
        context.fill(x0, y + 1, x1, y + 2, withAlpha(ToolsConfig.UI.PANEL_HIGHLIGHT, alpha));
    }

    /** 兼容旧 VMTools 的 4 参调用。 */
    public static void separator(GuiGraphicsExtractor context, int x0, int x1, int y) {
        separator(context, x0, x1, y, 1.0f);
    }
}
```

**加 4 个"兼容重载"是本方案的核心技巧**：Tools 侧的 `panel` 7 处 / `slot` 1 处 / `bevel` 5 处 / `separator` 1 处调用全部零改动，同时 Fashion 侧的带 alpha 版本原样保留。

---

#### ⑧ SettingsScreen（3 份，行数与范式差异最大）

| 版本 | 行数 | 范式 | 控件 | 缺点 |
|------|-----:|------|------|------|
| Tools | 149 | 自绘面板 + 硬编码中文 + 4 个控件 | `Button` × 2 + `EditBox` × 2 | 文案全硬编码，无 i18n；配置项改了立即写 `config`（无"取消"语义） |
| Fashion | 473 | 两列流式 + 视口滚动 + `SettingsLayout` 度量 + 三按钮 | 全部原版控件 | 只有时装配置，无其它域 |
| Ping | 约 400 | 流式 + 原版控件 + 三按钮 | `Button` / `AbstractSliderButton` / `EditBox` | 只有标点配置 |

**裁决：以 Fashion 版为壳，扩成 4 个分区（通用 / 路径点 / 时装 / 标点），用左侧页签切换。**

理由：
1. Mod Menu 只有一个「配置」按钮 —— 玩家不该被迫进三个不同界面才能改完配置。
2. Fashion 版已经解决了最难的部分：矮窗口（320×180）下按钮钉底 + 内容区滚动 + 只创建完整落在视口内的控件。这套逻辑复用价值最高。
3. Ping 版的 `AbstractSliderButton` 用法要搬进来（Fashion 版的 `ValueSlider` 是自绘滑条，两者各有场景）。

结构（不是完整代码，`init()` 的 4 个分区各自复用现有实现）：

```java
package com.venus.tools.common.gui;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ToolsConfig;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * 统一设置界面（合并后唯一入口，Mod Menu 的「配置」按钮指向这里）。
 *
 * <p>四个分区，左侧页签切换：
 * <ol>
 *   <li><b>通用</b>：UI 缩放 / 动画时长 / Toast 开关；</li>
 *   <li><b>路径点</b>：自动确认传送 / 确认命令 / 延迟 / 绕过移动检测（原 VMTools 的 4 项）；</li>
 *   <li><b>时装</b>：总开关 / 渲染他人 / 渲染距离 / 模型缩放 / 同步 / 衣柜过滤 / 资产下发（原 VMFashion 的 11 项）；</li>
 *   <li><b>标点</b>：入口按钮 → {@code PingSettingsScreen}（15 项太多，保持二级界面）。</li>
 * </ol>
 *
 * <p>交互约定（沿用 VMFashion 版）：
 * <ul>
 *   <li><b>完成</b>：控件值写回 {@link ToolsConfig} → 存盘 → {@code ConfigReloader.reload()} 热生效；</li>
 *   <li><b>取消 / ESC</b>：丢弃本次改动（控件只改本界面内的副本）；</li>
 *   <li><b>恢复默认</b>：控件重置成默认值（仍需点「完成」）。</li>
 * </ul>
 */
public final class SettingsScreen extends Screen {

    /** 分区枚举。 */
    private enum Tab {
        GENERAL("tools.settings.tab.general"),
        WAYPOINT("tools.settings.tab.waypoint"),
        FASHION("tools.settings.tab.fashion"),
        PING("tools.settings.tab.ping");

        private final String translationKey;

        Tab(String translationKey) {
            this.translationKey = translationKey;
        }

        Component label() {
            return Component.translatable(translationKey);
        }
    }

    private final Screen parent;
    private Tab currentTab = Tab.GENERAL;

    // ===== 待保存值（控件改这里，点「完成」才写回配置）=====
    private float uiScale;
    private int animationDuration;
    private boolean toastEnabled;
    private boolean autoConfirmTeleport;
    private String confirmCommand = "";
    private int confirmDelay;
    private boolean freezeEnabled;
    private boolean fashionEnabled;
    private boolean renderOtherPlayers;
    private int renderDistance;
    private float modelScale;
    private boolean syncEnabled;
    private boolean wardrobeFilterEnabled;
    private boolean downloadServerPacks;

    public SettingsScreen(Screen parent) {
        super(Component.translatable("tools.settings.title"));
        this.parent = parent;
        ToolsConfig config = currentConfig();
        if (config != null) {
            loadFrom(config);
        }
    }

    /** Mod Menu / 命令用的工厂方法。 */
    public static Screen createScreen(Screen parent) {
        return new SettingsScreen(parent);
    }

    /** 当前配置；初始化早期可能为 null，调用方按默认值兜底。 */
    private static ToolsConfig currentConfig() {
        ToolsClient client = ToolsClient.getInstance();
        return client == null ? null : client.getConfig();
    }

    /** 从配置读一遍待保存值。 */
    private void loadFrom(ToolsConfig config) {
        this.uiScale = config.getCommon().getUiScale();
        this.animationDuration = config.getCommon().getAnimationDuration();
        this.toastEnabled = config.getCommon().isToastEnabled();
        this.autoConfirmTeleport = config.getWaypoint().isAutoConfirmTeleport();
        this.confirmCommand = config.getWaypoint().getConfirmCommand();
        this.confirmDelay = config.getWaypoint().getConfirmDelay();
        this.freezeEnabled = config.getWaypoint().isFreezeEnabled();
        this.fashionEnabled = config.getFashion().isEnabled();
        this.renderOtherPlayers = config.getFashion().isRenderOtherPlayers();
        this.renderDistance = (int) config.getFashion().getRenderDistance();
        this.modelScale = config.getFashion().getScale();
        this.syncEnabled = config.getFashion().isSyncEnabled();
        this.wardrobeFilterEnabled = config.getFashion().isWardrobeFilterEnabled();
        this.downloadServerPacks = config.getFashion().isDownloadServerPacks();
    }

    @Override
    protected void init() {
        // 分区页签（顶部一行）
        int tabWidth = Math.min(84, (this.width - 20) / Tab.values().length);
        int tabX = this.width / 2 - tabWidth * Tab.values().length / 2;
        for (Tab tab : Tab.values()) {
            Tab captured = tab;
            this.addRenderableWidget(Button.builder(tab.label(), button -> {
                currentTab = captured;
                this.rebuildWidgets();
            }).bounds(tabX, 20, tabWidth - 2, 20).build());
            tabX += tabWidth;
        }

        // 各分区的控件（完整实现复用 VMFashion 的 SettingsLayout 流式布局）
        switch (currentTab) {
            case GENERAL -> initGeneralTab();
            case WAYPOINT -> initWaypointTab();
            case FASHION -> initFashionTab();
            case PING -> initPingTab();
        }

        // 底部三按钮（钉在底部，矮窗口也永远可点）
        int bottomY = this.height - 28;
        int buttonWidth = Math.min(90, (this.width - 24) / 3);
        int buttonX = this.width / 2 - buttonWidth * 3 / 2;
        this.addRenderableWidget(Button.builder(
                Component.translatable("tools.settings.done"),
                button -> applyAndClose()).bounds(buttonX, bottomY, buttonWidth - 2, 20).build());
        this.addRenderableWidget(Button.builder(
                Component.translatable("tools.settings.cancel"),
                button -> onClose()).bounds(buttonX + buttonWidth, bottomY, buttonWidth - 2, 20).build());
        this.addRenderableWidget(Button.builder(
                Component.translatable("tools.settings.reset"),
                button -> {
                    ToolsConfig defaults = new ToolsConfig();
                    loadFrom(defaults);
                    this.rebuildWidgets();
                }).bounds(buttonX + buttonWidth * 2, bottomY, buttonWidth - 2, 20).build());
    }

    private void initGeneralTab() {
        // 具体控件见 VMFashion-mod/.../gui/SettingsScreen.java 的 initGeneral 段（UI 缩放滑条 / 动画时长滑条 / Toast 开关）
    }

    private void initWaypointTab() {
        // 具体控件见 VMTools-mod/.../gui/SettingsScreen.java（自动确认传送开关 / 确认命令 EditBox / 延迟 EditBox / 绕过移动检测开关）
    }

    private void initFashionTab() {
        // 具体控件见 VMFashion-mod/.../gui/SettingsScreen.java 的 initFashion 段（11 项）
    }

    private void initPingTab() {
        int centerX = this.width / 2;
        this.addRenderableWidget(Button.builder(
                Component.translatable("tools.settings.ping.open"),
                button -> {
                    if (this.minecraft != null) {
                        this.minecraft.gui.setScreen(new PingSettingsScreen(this));
                    }
                }).bounds(centerX - 90, this.height / 2 - 10, 180, 20).build());
    }

    /** 「完成」：写回配置 → 存盘 → 热更新。 */
    private void applyAndClose() {
        ToolsConfig config = currentConfig();
        if (config != null) {
            config.getCommon().setUiScale(uiScale);
            config.getCommon().setAnimationDuration(animationDuration);
            config.getCommon().setToastEnabled(toastEnabled);
            config.getWaypoint().setAutoConfirmTeleport(autoConfirmTeleport);
            config.getWaypoint().setConfirmCommand(confirmCommand);
            config.getWaypoint().setConfirmDelay(confirmDelay);
            config.getWaypoint().setFreezeEnabled(freezeEnabled);
            config.getFashion().setEnabled(fashionEnabled);
            config.getFashion().setRenderOtherPlayers(renderOtherPlayers);
            config.getFashion().setRenderDistance(renderDistance);
            config.getFashion().setScale(modelScale);
            config.getFashion().setSyncEnabled(syncEnabled);
            config.getFashion().setWardrobeFilterEnabled(wardrobeFilterEnabled);
            config.getFashion().setDownloadServerPacks(downloadServerPacks);
            config.save();
            // 热更新：重建同步层 + 重扫时装包 + 重启标点中继
            com.venus.tools.common.config.ConfigReloader.reload();
        }
        onClose();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, ToolsConfig.UI.OVERLAY_COLOR);
        super.extractRenderState(context, mouseX, mouseY, delta);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
```

> ⚠️ `initGeneralTab` / `initWaypointTab` / `initFashionTab` 三个方法体在落地时**逐行搬运**现有实现，
> 本文档不重复贴 300 行控件代码 —— 它们不需要改造，只需要换 `config` 的类型与访问路径
> （`config.getUiScale()` → `config.getCommon().getUiScale()`）。

---

#### ⑨ KeyBindings / KeybindManager（3 份）

| 版本 | 类形态 | Category 注册 | 幂等 | 异常兜底 |
|------|--------|--------------|------|---------|
| Tools `KeybindManager` | **实例类**，`register()` 里直接 `KeyMapping.Category.register(...)` | 无降级 | 无 | **无** —— 重复注册抛 `IllegalArgumentException` 会让客户端起不来 |
| Fashion `KeyBindings` | 静态工具类 | `resolveCategory()` catch IAE → `new KeyMapping.Category(id)` | `registered` 标志 | 每个 KeyMapping 单独 try/catch |
| Ping `KeyBindings` | 静态工具类 | 同 Fashion | 同 Fashion | 同 Fashion |

**裁决：取 Fashion 版并扩展**（新增 M 键），Tools 的 `KeybindManager` **整个废弃**。

理由不只是"Fashion 版更健壮"：合并后 `KeyMapping.Category.register` **只能被调用一次**，而 Tools 版的写法没有任何降级 —— 如果初始化顺序被改、或开发环境热重载，就会直接崩。详见 §6。

---

#### ⑩ ModConfig（3 份）→ 抽公共基类 + 分区块

| 版本 | 行数 | 结构 | 迁移能力 |
|------|-----:|------|---------|
| Tools | 186 | 扁平 9 项 + 内部 `UI` 常量类 | 无 `configVersion`，无迁移 |
| Fashion | 420 | 16 项 + `PingSettings ping` 嵌套 + 内部 `UI` | `configVersion = 2`，有 `migrateLegacyDefaults()` |
| Ping | 250 | 扁平 17 项 + 内部 `UI` | `configVersion = 1`，有 `backupBroken()` |

不是"取其一"，是**重新组织**。见 §3。

---

#### ⑪ RetryPolicy（2 份，代码完全一致）

```diff
$ diff -u VMPing-mod/.../net/RetryPolicy.java VMFashion-mod/.../net/RetryPolicy.java
-package com.venus.vmping.net;
+package com.venus.vmfashion.net;
```

**只有 package 行不同。** 裁决：移到 `common/net/RetryPolicy`，零改造。有单测 `RetryPolicyTest`（Fashion 侧）跟着搬。

---

#### ⑫ ModMenuIntegration（2 份）

| 版本 | 目标界面 |
|------|---------|
| Fashion | `WardrobeScreen::createScreen`（直接进衣柜） |
| Ping | `SettingsScreen::createScreen`（进标点设置） |

**裁决：新建，指向统一 `SettingsScreen`。**

```java
package com.venus.tools.common.integration;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import com.venus.tools.common.gui.SettingsScreen;
import net.minecraft.client.gui.screens.Screen;

/**
 * Mod Menu 集成：在 Mod Menu 的模组列表里给本模组一个「配置」按钮。
 *
 * <p>Mod Menu 是 {@code compileOnly} 依赖：玩家不装 Mod Menu 也能正常玩，
 * 只有装了才会按 {@code fabric.mod.json} 的 {@code modmenu} entrypoint 加载本类。
 * 所以这个类<b>只能</b>引用 Mod Menu 的 API 和 Minecraft 的类，不能反向被主入口静态依赖，
 * 否则没装 Mod Menu 的玩家会 {@code NoClassDefFoundError}。
 *
 * <p>合并前：VMFashion 指向衣柜、VMPing 指向标点设置。合并后统一指向
 * {@link SettingsScreen}（含 4 个分区，标点设置在其「标点」分区里二级进入）。
 */
public final class ModMenuIntegration implements ModMenuApi {

    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return (ConfigScreenFactory<Screen>) SettingsScreen::createScreen;
    }
}
```

### 1.3 额外发现的同名类（ping 子系统 19 个 + 2 个 mixin）

任务只点名了 12 组，但实际扫描发现 **VMPing 的 29 个类里有 27 个在 VMFashion 有同名类**（只有 `PingAuth` 与 `VMPingClient` 是 VMPing 独有）。
其中 6 个已在上节裁决（`ChatUtil` / `ModConfig` / `KeyBindings` / `SettingsScreen` / `ModMenuIntegration` / `RetryPolicy`），2 个 mixin 在 §1.4 单独裁决，**剩下 19 个属于 ping 子系统**。逐个做了"归一化包名与类前缀后的代码等价性比较"：

| 类 | 等价性 | 差异性质 | 裁决 |
|----|--------|---------|------|
| `core/PingData` | **代码等价** | — | 取 Fashion 版 |
| `core/PingClock` | **代码等价** | — | 取 Fashion 版 |
| `core/ClientContext` | **代码等价** | — | 取 Fashion 版 |
| `core/RoomKey` | **代码等价** | — | 取 Fashion 版 |
| `net/PingCodec` | **代码等价** | — | 取 Fashion 版 |
| `render/WorldProjector` | **代码等价** | — | 取 Fashion 版 |
| `render/EdgeIndicatorMath` | **代码等价** | — | 取 Fashion 版 |
| `render/CameraCapture` | **代码等价** | — | 取 Fashion 版 |
| `core/PingKind` | 差异 | **语言 key 改名**（`vmping.ping.*` → `vmfashion.ping.kind.*`），协议 id 不变 | 取 Fashion 版 |
| `util/SoundPlayer` | 差异 | LOGGER 引用 + 1 行注释 | 取 Fashion 版 |
| `core/PingStore` | 差异 | 5 行（合订版加了 TTL 边界处理） | 取 Fashion 版 |
| `net/PingApi` | 差异 | **删掉 `challenge` / `verify` 两个认证端点**（14 行），改用 `PackDownloader.isSecureUrl` + 共用 `RetryPolicy` | 取 Fashion 版 |
| `net/PingRelay` | 差异 | 认证走 `PingAuthBridge`（复用时装会话），不再自己 challenge/verify | 取 Fashion 版 |
| `render/PingRenderer` | 差异 | 1 行（语言 key） | 取 Fashion 版 |
| `render/EdgeIndicator` | 差异 | 4 行（语言 key） | 取 Fashion 版 |
| `hud/StatusOverlay` | 差异 | 11 行（语言 key） | 取 Fashion 版 |
| `gui/PingWheelScreen` | 差异 | 38 行（语言 key + `openFromKey` 入口） | 取 Fashion 版 |
| `gui/WheelGeometry` | 差异 | 21 行（合订版加了半径适配） | 取 Fashion 版 |
| `command/PingCommand` | 差异 | 命令根从 `/vmping` 改挂到 `/vmfashion` 的 `ping` 子命令（`parent.then(literal("ping")...)`） | 取 Fashion 版 + 在 §8 阶段 4 保留 `/vmping` 别名 |

**结论：VMPing 仓库的 `ping` 功能确实如任务所述是 VMFashion 内置 ping 的"真子集"** —— 8 个文件逐字节等价、其余差异全部是"合订版适配"（删认证端点、复用会话、语言 key 改名、加半径适配）。**VMPing 仓库整体不参与合并，只作为协议文档参考**（`VMPing-mod/docs/协议-v1.md` 仍有价值）。

### 1.4 两个 ping mixin：是重复还是不同实现？

**这是本次合并里最容易被误判的一处。** 两个 mixin 名字相同，但**不是简单重复**：

#### `GameRendererMixin` —— 同一实现，只有 `@Unique` 前缀不同

diff 只有：
- 包名 `com.venus.vmping.mixin` → `com.venus.vmfashion.mixin.ping`
- `VMPING$PROJECTION` → `PING$PROJECTION`、`VMPING$BOB_STACK` → `PING$BOB_STACK`
- 方法名 `vmping$captureCamera` → `vmfashion$captureCamera`、`vmping$calculateProjectionMatrix` → `vmfashion$calculateProjectionMatrix`
- 注释里删掉了 `docs/可行性调研.md §E.1` 的引用

**注入逻辑逐行相同**：`@Inject` 到 `Gui#extractRenderState` 之前，抓 `CameraRenderState` 的 view/projection 矩阵，复算 bobHurt + 反胃扭曲。

裁决：**取 Fashion 版**（`mixin/ping/GameRendererMixin`），VMPing 版丢弃。

#### `MinecraftPickBlockMixin` —— **不同实现，VMPing 版有真 bug**

```java
// VMPing 版（0.1.0）
@Inject(method = "pickBlockOrEntity", at = @At("HEAD"), cancellable = true)
private void vmping$skipPickBlockWhilePinging(CallbackInfo ci) {
    if (PingWheelScreen.isOpen()) {
        ci.cancel();
    }
}

// VMFashion 版（2.0.1）
@Inject(method = "pickBlockOrEntity", at = @At("HEAD"), cancellable = true)
private void vmfashion$skipPickBlockWhilePinging(CallbackInfo ci) {
    KeyMapping ping = KeyBindings.pingKey();
    if (PingWheelScreen.isOpen() || (ping != null && ping.isDown())) {
        ci.cancel();
    }
}
```

Fashion 版的注释把原因写清楚了：

> 26.3 的 `Minecraft#tick()` 只在 `gui.screen() == null` 时才调 `handleKeybinds()`，
> 而轮盘是在 tick **末尾**（Fabric END_CLIENT_TICK）才打开的。也就是说按下中键的那一 tick，
> 原版 pickBlock 先执行、轮盘还没打开 —— 只看 `PingWheelScreen.isOpen()` 的话
> **这个 mixin 永远不会生效**，每次标点都会顺带选取方块（创造模式会覆盖手上的物品）。

**裁决：取 Fashion 版**，VMPing 版是已知有缺陷的旧实现。

### 1.5 死代码清单（合并时直接丢弃，不要搬）

通过 `grep -rn` 统计调用点（排除自身定义）：

| 文件 | 仓库 | 调用点 | 处理 |
|------|------|-------:|------|
| `util/ChatUtil.java` | VMTools | **0** | 方法体并入 `common/util/ChatUtil`（`sendCommand`/`sendMessage` 会被 `TeleportService` 用上） |
| `util/FileUtil.java` | VMTools | **0** | 取 Fashion 版（内容相同），Tools 版丢弃 |
| `util/FileUtil.java` | VMFashion | **0** | 同上，两边都是死代码，合并成一份基建 |
| `gui/component/SearchField.java` | VMTools | **0** | 取 Fashion 版，Tools 版丢弃 |
| `gui/ConfirmScreen.java` | VMFashion | **0** | 反过来：Tools 版有 2 处调用，但取 Fashion 版并补 i18n 包装 |
| `config/ModConfig` 的 5 个字段 | VMTools | **0** | **`isConfirmBeforeTeleport` / `getUiScale` / `getAnimationDuration` / `isShowWaypointColors` / `isShowUseCount` 全部零引用** |
| `key.vmtools.quick_teleport` | VMTools | **0** | 翻译键从未被代码引用，可删可留 |

**`ModConfig` 的 5 个死字段是重要发现**：VMTools 的设置界面里只有 4 个控件（自动确认传送 / 确认命令 / 延迟 / 绕过移动检测），而 `ModConfig` 里有 9 个字段 —— 另外 5 个是 3.x 时代遗留、界面删了但字段没删。

合并时**不要**把它们搬进新配置结构（省得玩家在 JSON 里看到永远不生效的开关）：

```java
// 不要搬（零引用，属于历史遗留）：
//   confirmBeforeTeleport  → 已有 autoConfirmTeleport 覆盖同一语义
//   showWaypointColors     → WaypointScreen 无条件画颜色
//   showUseCount           → WaypointScreen 无条件显示次数
// 但 uiScale / animationDuration 要搬 —— 它们不是死配置，
// 而是 VMTools 版从未接线、VMFashion 版真在用（WardrobeScreen:1703 / :1711）。
```

---

## 2. 单一入口类

### 2.1 为什么入口要拆成两个类

现状：`VMToolsClient.onInitializeClient()` 36 行、`VMFashionClient.onInitializeClient()` 64 行。
合并后按功能域叠加会到 110+ 行，再加迁移、统一按键、统一命令、统一 HUD 就会突破 180 行 —— 一个方法超过 150 行就无法在 review 时看清顺序。

**拆法**：

| 类 | 职责 | 目标行数 |
|----|------|---------:|
| `ToolsClient` | `ClientModInitializer` 实现；持有配置/管理器引用；对外 getter；`saveAll()` | ≤ 160 |
| `ToolsBootstrap` | 把"初始化 12 步"拆成命名方法，每步独立 try/catch（关闭路径留在 `ToolsClient.saveAll()`） | ≤ 260 |

`ToolsClient` 只做"编排"，`ToolsBootstrap` 做"每一步的具体动作"。这样顺序调整只改一个类。

### 2.2 初始化顺序（12 步）

顺序不是随意排的，每一步都有**前驱依赖**：

| # | 步骤 | 必须在谁之后 | 为什么 |
|---|------|------------|--------|
| 1 | 读模组版本 | — | 日志第一行要带版本，便于用户报 bug 时对版本 |
| 2 | **数据迁移**（`DataMigration.run()`） | — | 迁移会**移动/改名磁盘文件**，必须在任何 `load()` 之前；否则 `WaypointManager` 会先在新路径创建默认分组，迁移时就分不清"新数据"和"旧数据" |
| 3 | 加载配置（`ToolsConfig.load()`，含旧配置迁移） | 2 | 配置迁移要读旧文件，旧文件可能刚被步骤 2 搬过位置 |
| 4 | 统一按键注册（`ToolsKeyMappings.register()`） | 3 | 按键注册本身不依赖配置，但要尽早 —— Fabric 的 `KeyMappingHelper` 要求在其他 mod 可能读取按键列表之前完成 |
| 5 | 路径点管理器（`new WaypointManager()`） | 2,3 | 构造函数里会 `load()`，读 `waypoints.json` |
| 6 | 冻结管理器（`FreezeManager.register()`） | — | 只注册 tick 监听，无依赖 |
| 7 | 逃逸 / 血量监控（`register()`） | 3 | 构造函数里 `AutoEscapeConfig.load()`，读迁移后的文件 |
| 8 | UI 状态（`UIState.load()` 缓存到 `ToolsClient`） | 2 | 读 `ui_state.json`；提前加载避免第一次开界面时卡顿 |
| 9 | 释放内置时装包 + 扫包（`DefaultPackInstaller.installIfMissing()` → `PackLoader.reload()`） | 2,3 | 写 `packs/` 目录，必须在迁移之后（否则内置包会先落地，迁移时和目标冲突） |
| 10 | 本地穿戴 + 衣柜缓存（`LoadoutStore.loadInto` / `WardrobeCollection.loadFromDisk`） | 9 | 需要包清单来校验 ID 是否还存在 |
| 11 | 同步层（`SyncService.initialize` → `AssetSyncService.initialize` → `PingService.initialize`） | 3,9,10 | `PingService` 复用 `SyncService` 的 `FashionAuth` 会话，必须在其后 |
| 12 | 事件注册 + 命令 + Mod Menu 无关项（JOIN/DISCONNECT/TICK/STOPPING/HUD/命令/资源重载/快捷键） | 全部 | 事件里会引用前面创建的对象 |

**第 2 步（迁移）排在最前是本方案与"先加载配置再迁移"的最大区别。** 反例：如果先 `ToolsConfig.load()`，
而 `load()` 内部又做旧配置迁移并写盘，那么写盘会创建 `config/toolsmod/` 目录 —— 之后 `DataMigration`
看到目标目录已存在，若用"目标存在就跳过整个迁移"的策略，**所有数据文件都不会被搬**。
解决办法在 §4.3（幂等粒度到文件，不是到目录）。

### 2.3 `ToolsClient` 完整代码骨架

```java
package com.venus.tools;

import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.gui.UIState;
import com.venus.tools.escape.AutoEscapeManager;
import com.venus.tools.escape.HealthMonitorManager;
import com.venus.tools.fashion.cosmetic.LoadoutStore;
import com.venus.tools.fashion.cosmetic.WardrobeCollection;
import com.venus.tools.fashion.render.CosmeticAssets;
import com.venus.tools.fashion.sync.AssetSyncService;
import com.venus.tools.fashion.sync.SyncService;
import com.venus.tools.ping.PingService;
import com.venus.tools.waypoint.data.WaypointManager;
import com.venus.tools.waypoint.teleport.FreezeManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Venus Mc Tools 5.0 —— 客户端模组唯一入口。
 *
 * <p>本类只做三件事：<b>持有全局引用</b>、<b>编排初始化/关闭顺序</b>、<b>对外暴露 getter</b>。
 * 每一步的具体动作都在 {@link ToolsBootstrap} 里，顺序调整只需要改那个类。
 *
 * <p>合并来源：
 * <ul>
 *   <li>{@code VMToolsClient}（v4.1.0）：路径点 / 冻结 / 逃逸 / 血量，saveAll 只存配置 + 路径点；</li>
 *   <li>{@code VMFashionClient}（v2.0.1）：时装渲染 / 云端同步 / 标点，saveAll 有精细的关闭顺序；</li>
 *   <li>{@code VMPingClient}（v0.1.0）：功能已被 VMFashion 内置版覆盖，<b>不参与合并</b>。</li>
 * </ul>
 */
public final class ToolsClient implements ClientModInitializer {

    /**
     * 模组 ID。
     *
     * <p><b>为什么是 {@code vmtools} 而不是 {@code toolsmod}</b>：mod id 变更会让
     * <ul>
     *   <li>Mod Menu 里玩家的旧配置入口失效（新 id 是一个"新模组"，需要重新在列表里找）；</li>
     *   <li>Fabric 的 mod 级配置（如果将来用 cloth-config / owo-lib）无法沿用；</li>
     *   <li>但<b>磁盘数据不受影响</b> —— 数据路径由本模组自己决定，不经过 mod id。</li>
     * </ul>
     * 选 {@code vmtools} 的理由：VMTools 是本模组的"主体"（路径点是核心功能，且 5.0 的
     * 版本号语义来自 VMTools 的 4.x），而 vmfashion 用户群的迁移由 §4 的目录迁移覆盖。
     * 详细论证见 §5.1。
     */
    public static final String MOD_ID = "vmtools";
    public static final String MOD_NAME = "Venus Mc Tools";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static ToolsClient instance;
    /** 模组版本（HTTP User-Agent / 诊断用），来自 fabric.mod.json 的版本字段。 */
    private static String cachedVersion = "0.0.0";

    private volatile ToolsConfig config;
    private WaypointManager waypointManager;
    private UIState uiState;

    public static ToolsClient getInstance() {
        return instance;
    }

    /** 模组版本（{@code fabric.mod.json} 里展开后的版本号）。 */
    public static String version() {
        return cachedVersion;
    }

    @Override
    public void onInitializeClient() {
        instance = this;
        cachedVersion = FabricLoader.getInstance().getModContainer(MOD_ID)
                .map(container -> container.getMetadata().getVersion().getFriendlyString())
                .orElse("0.0.0");
        LOGGER.info("[{}] 正在初始化（v{}）...", MOD_NAME, cachedVersion);

        ToolsBootstrap bootstrap = new ToolsBootstrap(this);
        bootstrap.migrateData();      // 步骤 2：必须最先
        bootstrap.loadConfig();       // 步骤 3
        bootstrap.registerKeyMappings(); // 步骤 4
        bootstrap.loadWaypoints();    // 步骤 5
        bootstrap.registerFeatureTick(); // 步骤 6/7
        bootstrap.loadUiState();      // 步骤 8
        bootstrap.loadCosmetics();    // 步骤 9/10
        bootstrap.initSyncLayers();   // 步骤 11
        bootstrap.registerEvents();   // 步骤 12

        LOGGER.info("[{}] 初始化完成！", MOD_NAME);
    }

    /**
     * 保存所有数据 + 释放后台资源（{@code CLIENT_STOPPING}）。
     *
     * <p>顺序沿用 VMFashion 2.0.1 的收尾路径（那个顺序是踩过坑的）：
     * <b>先停掉会继续发请求 / 写盘的后台层 → 落盘 → 关闭 debounce 线程 → 释放 GL 资源</b>。
     *
     * <p>与 VMFashion 原版的差异：
     * <ol>
     *   <li>多了路径点 / 逃逸配置 / UI 状态的落盘（原 VMTools 的 saveAll 只有配置 + 路径点）；</li>
     *   <li>路径点落盘放在<b>后台层停止之后</b>：路径点保存会先备份再写，如果这时同步层还在写
     *       {@code loadout.json}，两个写盘动作抢 IO 会把退出拖到 5 秒以上；</li>
     *   <li>每一步独立 try/catch —— 某一层失败不能阻止其它层收尾。</li>
     * </ol>
     */
    public void saveAll() {
        LOGGER.info("[{}] 正在保存数据...", MOD_NAME);

        // ── 阶段 1：停止后台网络层（会继续发请求、持有 HttpClient 与线程池）──
        // 顺序：标点中继 → 时装同步 → 资产下发。
        // 标点在最前，因为它依赖 SyncService 的 FashionAuth 会话（先关它会拿到已关闭的会话）。
        shutdownQuietly("标点子系统", PingService.getInstance()::shutdown);
        shutdownQuietly("时装同步层", SyncService.getInstance()::shutdown);
        shutdownQuietly("时装包自动下发", AssetSyncService.getInstance()::shutdown);

        // ── 阶段 2：落盘（此时后台线程已停，不会再有并发写同一个文件）──
        saveQuietly("主配置", () -> {
            ToolsConfig current = config;
            if (current != null) {
                current.save();
            }
        });
        saveQuietly("路径点", () -> {
            WaypointManager manager = waypointManager;
            if (manager != null) {
                manager.save();
            }
        });
        saveQuietly("逃逸配置", () -> AutoEscapeManager.getInstance().saveConfig());
        saveQuietly("血量监控配置", () -> HealthMonitorManager.getInstance().saveConfig());
        saveQuietly("UI 状态", () -> {
            UIState state = uiState;
            if (state != null) {
                state.save();
            }
        });
        // LoadoutStore 有 2 秒 debounce：必须在 shutdown() 之前 saveNow，否则会丢掉窗口内的变更
        saveQuietly("本地穿戴", LoadoutStore::saveNow);
        saveQuietly("衣柜收藏", () -> WardrobeCollection.getInstance().saveNow());

        // ── 阶段 3：关闭 debounce 调度线程（必须在 saveNow 之后）──
        shutdownQuietly("穿戴落盘调度器", LoadoutStore::shutdown);

        // ── 阶段 4：释放 GL 资源（DynamicTexture 需要 GL 上下文，必须在主线程）──
        shutdownQuietly("时装渲染缓存", CosmeticAssets::invalidate);

        LOGGER.info("[{}] 数据保存完成", MOD_NAME);
    }

    /** 退出路径上的每个关闭动作互相独立：某一层失败不能阻止其它层收尾。 */
    private static void shutdownQuietly(String name, Runnable action) {
        try {
            action.run();
        } catch (Throwable t) {
            LOGGER.debug("关闭{}失败（忽略）: {}", name, t.toString());
        }
    }

    /** 落盘动作互相独立：某一项失败不能阻止其它项保存。 */
    private static void saveQuietly(String name, Runnable action) {
        try {
            action.run();
        } catch (Throwable t) {
            // 用 warn 而不是 debug：数据丢失比"日志噪音"严重得多，玩家报"数据没了"时要有据可查
            LOGGER.warn("保存{}失败: {}", name, t.toString());
        }
    }

    // ==================== 对外 getter ====================

    /** 当前配置（初始化早期可能为 {@code null}）。 */
    public ToolsConfig getConfig() {
        return config;
    }

    /** 配置热更新时整体替换（{@code /vmtools config reload} 与设置界面保存都会走这里）。 */
    public void replaceConfig(ToolsConfig newConfig) {
        if (newConfig != null) {
            this.config = newConfig;
        }
    }

    public WaypointManager getWaypointManager() {
        return waypointManager;
    }

    public UIState getUiState() {
        return uiState;
    }

    // ==================== 供 ToolsBootstrap 调用的 setter（包私有） ====================

    void setConfig(ToolsConfig config) {
        this.config = config;
    }

    void setWaypointManager(WaypointManager waypointManager) {
        this.waypointManager = waypointManager;
    }

    void setUiState(UIState uiState) {
        this.uiState = uiState;
    }

    /** 冻结管理器（保留旧入口，避免改 WaypointScreen / TeleportService 的调用点）。 */
    public FreezeManager freezeManager() {
        return FreezeManager.getInstance();
    }
}
```

### 2.4 `ToolsBootstrap` 完整代码骨架

```java
package com.venus.tools;

import com.venus.tools.common.command.ToolsCommand;
import com.venus.tools.common.config.ConfigReloader;
import com.venus.tools.common.config.ToolsConfig;
import com.venus.tools.common.gui.UIState;
import com.venus.tools.common.keybind.ToolsKeyMappings;
import com.venus.tools.common.migrate.DataMigration;
import com.venus.tools.common.migrate.MigrationReport;
import com.venus.tools.escape.AutoEscapeManager;
import com.venus.tools.escape.HealthMonitorManager;
import com.venus.tools.fashion.cosmetic.LoadoutStore;
import com.venus.tools.fashion.cosmetic.LocalLoadout;
import com.venus.tools.fashion.cosmetic.PackLoader;
import com.venus.tools.fashion.cosmetic.WardrobeCollection;
import com.venus.tools.fashion.render.CosmeticAssets;
import com.venus.tools.fashion.resource.ClientResourceReloader;
import com.venus.tools.fashion.resource.DefaultPackInstaller;
import com.venus.tools.fashion.sync.AssetSyncService;
import com.venus.tools.fashion.sync.SyncService;
import com.venus.tools.ping.PingService;
import com.venus.tools.waypoint.data.WaypointManager;
import com.venus.tools.waypoint.teleport.FreezeManager;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;

/**
 * 初始化 / 关闭的分步编排。
 *
 * <p>拆出来的原因：合并后 {@code onInitializeClient} 会有 12 步，
 * 全部塞在入口类里就没法在 review 时看清"哪一步依赖哪一步"。
 *
 * <p><b>每一步都独立 try/catch</b>，且<b>失败后继续下一步</b>：
 * 时装包加载失败不该让路径点也用不了。这是从 VMFashion 的
 * {@code shutdownQuietly} 学到的范式，只是这里用在初始化侧。
 */
final class ToolsBootstrap {

    private final ToolsClient client;

    ToolsBootstrap(ToolsClient client) {
        this.client = client;
    }

    /**
     * 步骤 2：数据目录迁移。
     *
     * <p><b>必须是第一步</b>：它会移动 / 改名磁盘文件，必须在任何 {@code load()} 之前完成。
     * 否则 {@code WaypointManager} 会先在 {@code config/toolsmod/waypoints.json} 创建默认分组，
     * 迁移时就分不清"新数据"和"旧数据"了。
     */
    void migrateData() {
        try {
            MigrationReport report = DataMigration.run();
            if (report.hasChanges()) {
                ToolsClient.LOGGER.info("数据迁移完成：{}", report.summary());
                report.warnings().forEach(w -> ToolsClient.LOGGER.warn("数据迁移: {}", w));
            }
        } catch (Throwable t) {
            // 迁移失败不能让客户端起不来：数据还在旧目录，玩家至少能用（只是配置回到默认值）
            ToolsClient.LOGGER.error("数据迁移失败，将使用默认配置（旧数据仍在原目录）", t);
        }
    }

    /** 步骤 3：加载配置（含旧配置文件迁移）。 */
    void loadConfig() {
        try {
            client.setConfig(ToolsConfig.load());
            ToolsClient.LOGGER.info("配置已加载");
        } catch (Throwable t) {
            ToolsClient.LOGGER.error("加载配置失败，使用默认配置", t);
            client.setConfig(new ToolsConfig());
        }
    }

    /** 步骤 4：注册全部快捷键（唯一的 Category 注册点）。 */
    void registerKeyMappings() {
        try {
            ToolsKeyMappings.register();
        } catch (Throwable t) {
            // 注册失败只影响快捷键，命令 / 界面仍然可用
            ToolsClient.LOGGER.warn("注册快捷键失败（命令与界面仍可用）: {}", t.toString());
        }
    }

    /** 步骤 5：路径点管理器（构造函数里会读盘）。 */
    void loadWaypoints() {
        try {
            client.setWaypointManager(new WaypointManager());
        } catch (Throwable t) {
            ToolsClient.LOGGER.error("加载路径点失败", t);
            client.setWaypointManager(new WaypointManager());
        }
    }

    /** 步骤 6/7：冻结 / 逃逸 / 血量监控的 tick 监听。 */
    void registerFeatureTick() {
        try {
            FreezeManager.getInstance().register();
        } catch (Throwable t) {
            ToolsClient.LOGGER.warn("注册冻结管理器失败: {}", t.toString());
        }
        try {
            AutoEscapeManager.getInstance().register();
        } catch (Throwable t) {
            ToolsClient.LOGGER.warn("注册自动逃逸失败: {}", t.toString());
        }
        try {
            HealthMonitorManager.getInstance().register();
        } catch (Throwable t) {
            ToolsClient.LOGGER.warn("注册血量监控失败: {}", t.toString());
        }
    }

    /** 步骤 8：UI 状态（窗口位置 / 渲染顺序 / 衣柜分类）。 */
    void loadUiState() {
        try {
            client.setUiState(UIState.load());
        } catch (Throwable t) {
            ToolsClient.LOGGER.warn("加载 UI 状态失败，使用默认值: {}", t.toString());
            client.setUiState(new UIState());
        }
    }

    /** 步骤 9/10：释放内置包 → 扫包 → 读本地穿戴 → 读衣柜缓存。 */
    void loadCosmetics() {
        try {
            // 释放 jar 里的内置时装包到 config/toolsmod/packs/，并清掉旧版释放的示例包
            DefaultPackInstaller.installIfMissing();
        } catch (Throwable t) {
            ToolsClient.LOGGER.warn("释放内置时装包失败: {}", t.toString());
        }

        try {
            PackLoader.LoadResult loadResult = PackLoader.reload();
            ToolsClient.LOGGER.info("已加载 {} 个时装包，共 {} 件时装",
                    loadResult.packs().size(), loadResult.cosmeticCount());
            for (String warning : loadResult.warnings()) {
                ToolsClient.LOGGER.warn("时装包: {}", warning);
            }
        } catch (Throwable t) {
            ToolsClient.LOGGER.error("扫描时装包失败（衣柜可能为空）", t);
        }

        try {
            // 本地穿戴持久化：先读磁盘（重启不丢），随后进服时若云端有数据会覆盖它
            LoadoutStore.loadInto(LocalLoadout.getInstance());
        } catch (Throwable t) {
            ToolsClient.LOGGER.warn("读取本地穿戴失败: {}", t.toString());
        }

        try {
            // 网站衣柜收藏的磁盘缓存：进服认证成功后同步层会再拉一次最新的
            // （断网 / 后端挂了时这份缓存就是唯一来源）
            WardrobeCollection.getInstance().loadFromDisk();
        } catch (Throwable t) {
            ToolsClient.LOGGER.warn("读取衣柜收藏缓存失败: {}", t.toString());
        }
    }

    /**
     * 步骤 11：同步层。
     *
     * <p>顺序有硬依赖：{@code PingService} 复用 {@code SyncService} 的 {@code FashionAuth} 会话，
     * 必须在它之后初始化，否则标点永远拿不到 token。
     */
    void initSyncLayers() {
        ToolsConfig config = client.getConfig();
        if (config == null) {
            return;
        }
        try {
            CosmeticAssets.invalidate();
            SyncService.getInstance().initialize(config);
        } catch (Throwable t) {
            ToolsClient.LOGGER.error("初始化时装同步层失败", t);
        }
        try {
            AssetSyncService.getInstance().initialize(config);
        } catch (Throwable t) {
            ToolsClient.LOGGER.error("初始化资产下发失败", t);
        }
        try {
            PingService.getInstance().initialize(config);
        } catch (Throwable t) {
            ToolsClient.LOGGER.error("初始化标点子系统失败", t);
        }
    }

    /** 步骤 12：事件 / 命令 / 资源重载 / 关闭钩子。 */
    void registerEvents() {
        // 进服：认证 + 刷新远端缓存 + 启动标点中继
        ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> {
            try {
                SyncService.getInstance().onJoin();
            } catch (Throwable t) {
                ToolsClient.LOGGER.warn("进服同步失败: {}", t.toString());
            }
            try {
                PingService.getInstance().onJoin();
            } catch (Throwable t) {
                ToolsClient.LOGGER.warn("进服启动标点中继失败: {}", t.toString());
            }
        });

        // 离服：清缓存 + 停中继 + 重置逃逸触发状态
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> {
            try {
                SyncService.getInstance().onDisconnect();
            } catch (Throwable t) {
                ToolsClient.LOGGER.debug("离服清理同步层失败（忽略）: {}", t.toString());
            }
            try {
                PingService.getInstance().onDisconnect();
            } catch (Throwable t) {
                ToolsClient.LOGGER.debug("离服停止标点中继失败（忽略）: {}", t.toString());
            }
            // 原 VMTools 的行为：triggered 为 true 时不会再次触发，
            // 若不重置，切换服务器/世界后逃逸功能会一直失效
            try {
                AutoEscapeManager.getInstance().resetTriggerState();
                HealthMonitorManager.getInstance().resetTriggerState();
            } catch (Throwable t) {
                ToolsClient.LOGGER.debug("重置逃逸触发状态失败（忽略）: {}", t.toString());
            }
        });

        // 每 tick：快捷键 → 界面；同步层 / 资产层 / 标点中继维护
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            try {
                ToolsKeyMappings.tick();
            } catch (Throwable t) {
                ToolsClient.LOGGER.warn("快捷键 tick 异常（已忽略）: {}", t.toString());
            }
            try {
                SyncService.getInstance().tick();
            } catch (Throwable t) {
                ToolsClient.LOGGER.warn("同步 tick 异常（已忽略）: {}", t.toString());
            }
            try {
                AssetSyncService.getInstance().tick();
            } catch (Throwable t) {
                ToolsClient.LOGGER.warn("资产下发 tick 异常（已忽略）: {}", t.toString());
            }
            try {
                PingService.getInstance().tick();
            } catch (Throwable t) {
                ToolsClient.LOGGER.warn("标点 tick 异常（已忽略）: {}", t.toString());
            }
        });

        // 命令（含旧命令别名）
        try {
            ToolsCommand.register();
        } catch (Throwable t) {
            ToolsClient.LOGGER.warn("注册客户端命令失败: {}", t.toString());
        }

        // F3+T 资源重载也刷新时装缓存
        try {
            ClientResourceReloader.register();
        } catch (Throwable t) {
            ToolsClient.LOGGER.warn("注册资源重载监听失败: {}", t.toString());
        }

        // 退出游戏：保存 + 释放资源
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> client.saveAll());
    }
}
```

### 2.5 关闭顺序对照表

| 阶段 | 步骤 | 动作 | 若顺序颠倒会怎样 |
|------|------|------|----------------|
| 1 | 1 | `PingService.shutdown()` | 若在 `SyncService.shutdown()` 之后：`relay.stop()` 会关闭一个已被关闭的 `PingApi.HttpClient`，日志刷 `IllegalStateException`（虽然被吞掉，但会掩盖真正的问题） |
| 1 | 2 | `SyncService.shutdown()` | 若在落盘之后：`FashionAuth.close()` 关 `HttpClient` 时若还有在飞请求，`HttpClient` 会阻塞最多 10 秒（`connectTimeout`），退出卡顿 |
| 1 | 3 | `AssetSyncService.shutdown()` | 若在落盘之后：worker 线程可能正在往 `packs/server/` 写半个包，玩家下次启动会看到损坏的包目录 |
| 2 | 4 | `ToolsConfig.save()` | — |
| 2 | 5 | `WaypointManager.save()` | 若在 `FileUtil` 相关操作之前：`save()` 会先 `Files.copy` 主文件到备份，此时若有并发写会备份到半截内容 |
| 2 | 6/7 | `AutoEscapeConfig.save()` / `HealthMonitorConfig.save()` | 原 VMTools 的 `saveAll()` **漏了这两项** —— 设置界面里改了逃逸阈值后直接退出游戏，改动丢失（要等下一次任意配置变更才落盘） |
| 2 | 8 | `UIState.save()` | 原 VMTools 的 `saveAll()` 也**漏了** —— 窗口位置改动只在 `WaypointScreen` 关闭时保存，若玩家开着路径点界面直接关游戏，位置丢失 |
| 2 | 9 | `LoadoutStore.saveNow()` | **必须在 `LoadoutStore.shutdown()` 之前**（源码注释明写："调用方必须先 saveNow 再调本方法，确保未落盘的变更不丢"） |
| 2 | 10 | `WardrobeCollection.saveNow()` | 同 9，它有独立的写锁与临时文件机制 |
| 3 | 11 | `LoadoutStore.shutdown()` | 若在 `saveNow()` 之前：`shutdownNow()` 会中断正在跑的 debounce 任务，2 秒窗口内的变更全丢 |
| 4 | 12 | `CosmeticAssets.invalidate()` | 若在其它步骤之前：`DynamicTexture.release()` 需要 GL 上下文；提前释放会让之后的渲染代码拿到已释放的贴图 ID（在退出路径上不会崩，但会打一堆 GL 警告） |

**原 VMTools 的 `saveAll()` 只有 2 行**（`config.save()` + `waypointManager.save()`），
合并后是 **12 个动作**。这是本次合并里"用户可感知"的最大改进之一：
逃逸配置、血量配置、UI 状态、本地穿戴、衣柜收藏原本都有丢失窗口。

### 2.6 配置热更新路径

`ConfigReloader` 沿用 VMFashion 实现，但要在末尾补上逃逸/血量配置的重新加载：

```java
package com.venus.tools.common.config;

import com.venus.tools.ToolsClient;
import com.venus.tools.escape.AutoEscapeConfig;
import com.venus.tools.escape.AutoEscapeManager;
import com.venus.tools.escape.HealthMonitorConfig;
import com.venus.tools.escape.HealthMonitorManager;
import com.venus.tools.fashion.cosmetic.PackLoader;
import com.venus.tools.fashion.loadout.LoadoutService;
import com.venus.tools.fashion.render.CosmeticAssets;
import com.venus.tools.fashion.sync.AssetSyncService;
import com.venus.tools.fashion.sync.SyncService;
import com.venus.tools.ping.PingService;

/**
 * 配置热更新：不重启游戏就能让 {@code config.json} 的改动生效。
 *
 * <p>执行顺序有讲究（沿用 VMFashion 2.0.1）：
 * <ol>
 *   <li>重新读文件（失败则保留旧配置）；</li>
 *   <li>重建同步层（换地址 / 换开关）；</li>
 *   <li>标点中继依赖同步层的新 FashionAuth 实例，必须在它重建之后重启；</li>
 *   <li>重扫时装包 + 清渲染缓存（包目录可能被用户改过）。</li>
 * </ol>
 *
 * <p>合并后新增第 5 步：逃逸 / 血量监控的配置是<b>独立的两个文件</b>
 * （{@code auto_escape.json} / {@code health_monitor.json}），
 * 它们不受 {@link ToolsConfig} 管理，所以要单独重读。
 *
 * <p>所有调用都在主线程，可以安全触碰 {@link CosmeticAssets}（贴图上传需要 GL 上下文）。
 */
public final class ConfigReloader {

    private ConfigReloader() {
    }

    /**
     * 重新加载配置并应用。
     *
     * @return 时装件数（用于命令输出）
     */
    public static int reload() {
        ToolsClient client = ToolsClient.getInstance();
        if (client == null) {
            return 0;
        }
        ToolsConfig fresh = ToolsConfig.load();
        client.replaceConfig(fresh);

        try {
            SyncService.getInstance().initialize(fresh);
        } catch (Throwable t) {
            ToolsClient.LOGGER.warn("重载同步层失败（保留旧状态）: {}", t.toString());
        }
        try {
            AssetSyncService.getInstance().initialize(fresh);
        } catch (Throwable t) {
            ToolsClient.LOGGER.warn("重载资产下发失败（保留旧状态）: {}", t.toString());
        }
        try {
            PingService.getInstance().applyConfig(fresh);
        } catch (Throwable t) {
            ToolsClient.LOGGER.warn("重载标点配置失败（保留旧中继状态）: {}", t.toString());
        }
        // 合并新增：逃逸 / 血量监控是独立配置文件
        try {
            AutoEscapeManager.getInstance().replaceConfig(AutoEscapeConfig.load());
        } catch (Throwable t) {
            ToolsClient.LOGGER.warn("重载逃逸配置失败: {}", t.toString());
        }
        try {
            HealthMonitorManager.getInstance().replaceConfig(HealthMonitorConfig.load());
        } catch (Throwable t) {
            ToolsClient.LOGGER.warn("重载血量监控配置失败: {}", t.toString());
        }

        int count = 0;
        try {
            PackLoader.LoadResult result = PackLoader.reload();
            count = result.cosmeticCount();
        } catch (Throwable t) {
            ToolsClient.LOGGER.warn("重扫时装包失败: {}", t.toString());
        }
        try {
            LoadoutService.getInstance().invalidate();
            CosmeticAssets.invalidate();
        } catch (Throwable t) {
            ToolsClient.LOGGER.warn("清理渲染缓存失败: {}", t.toString());
        }
        return count;
    }
}
```

> **配套要求（3 处小改动）**：
> 1. `AutoEscapeManager` / `HealthMonitorManager` 的 `config` 字段从 `private final` 改成 `private volatile`；
> 2. 各加一个 `replaceConfig(AutoEscapeConfig / HealthMonitorConfig)` 方法（null 时忽略，保留旧值）；
> 3. `saveConfig()` **已经存在**（两个 Manager 的第 207 行），`ToolsClient.saveAll()` 直接调用即可，无需新增。
>
> 改动总计约 8 行，但让"改完逃逸阈值不用重启游戏"成立 —— 这是原 VMTools 做不到的
> （它的 `SettingsScreen` 改完配置要等下次任意配置变更才落盘，且 `saveAll()` 根本不存这两份配置）。

对应代码（两个 Manager 各一份，以 `AutoEscapeManager` 为例）：

```java
/** 当前生效的配置（配置热更新时整体替换，所以不能是 final）。 */
private volatile AutoEscapeConfig config;

/**
 * 配置热更新时整体替换。
 *
 * <p>由 {@code ConfigReloader.reload()} 调用 —— 逃逸 / 血量监控的配置是
 * <b>独立的两个文件</b>（{@code auto_escape.json} / {@code health_monitor.json}），
 * 不受 {@code ToolsConfig} 管理，所以要单独重读。
 *
 * @param newConfig 新配置；{@code null} 表示重读失败，保留旧值
 */
public void replaceConfig(AutoEscapeConfig newConfig) {
    if (newConfig != null) {
        this.config = newConfig;
        LOGGER.info("自动逃脱配置已热更新：enabled={}，threshold={}",
                newConfig.isEnabled(), newConfig.getThreshold());
    }
}
```

---

## 3. 配置体系

### 3.1 现状盘点

| 仓库 | 配置文件路径 | 结构 | 字段数 | 迁移能力 |
|------|------------|------|-------:|---------|
| VMTools | `config/vmtools.json`（**在 config 根下，无子目录**） | 扁平 9 字段 + 内部 `UI` 常量类 | 9（**其中 5 个零引用**） | **无** `configVersion`，无迁移 |
| VMFashion | `config/vmfashion/config.json` | 16 字段 + `ping` 嵌套 `PingSettings`(15 字段) + 内部 `UI` | 31 | `configVersion = 2`，`migrateLegacyDefaults()` 把 `apiBaseUrl=""` 迁到官方实例 |
| VMPing | `config/vmping/config.json` | 扁平 17 字段 + 内部 `UI` | 17 | `configVersion = 1`，有 `backupBroken()` |

**注意 VMTools 的配置路径是 `config/vmtools.json`（文件在根），而 VMFashion 是 `config/vmfashion/config.json`（文件在子目录）。** 这个差异会让迁移代码不能假设"旧配置都在子目录里"。

另外 VMTools 还有**两个独立的配置文件**：

| 文件 | 内容 | 字段数 |
|------|------|-------:|
| `config/vmtools/auto_escape.json` | 自动逃逸：enabled / threshold / command / autoConfirm / confirmCommand / confirmDelay | 6 |
| `config/vmtools/health_monitor.json` | 血量监控：同上 6 项 | 6 |

它们不在 `ModConfig` 里，是独立类各自 load/save。合并时要决定：**并入主配置，还是保持独立？**

### 3.2 单一配置文件 vs 分文件：论证

**结论：单一主文件 + 4 个嵌套区块（`common` / `waypoint` / `fashion` / `ping`），但逃逸与血量监控保持独立文件。**

论证按 5 个维度展开：

| 维度 | 单一文件（推荐） | 分文件 | 判定 |
|------|----------------|--------|------|
| **玩家可读性** | 一个 `config.json` 里 4 个 JSON 对象，靠缩进与键名分组。Gson 的 `setPrettyPrinting()` 天然给出清晰层级 | 4 个文件散在目录里，玩家不知道该改哪个 | 单一 ✅ |
| **迁移复杂度** | 一次读旧文件 → 一次写新文件。失败只需回滚一个文件 | 4 个文件各自迁移，任一个失败就进入"半迁移"状态 | 单一 ✅ |
| **写盘原子性** | 一次 `Files.writeString` 覆盖全部配置，不存在"改了一半" | 4 次独立写盘，崩溃可能留下不一致状态 | 单一 ✅ |
| **热更新粒度** | `ConfigReloader.reload()` 读一个文件、重建全部层。简单 | 可以只重载某个域的配置，但现有代码没有这个需求 | 单一 ✅ |
| **文件体积** | 31 + 9 + 17 ≈ 57 个字段，pretty-print 后约 **180 行 / 6KB** | 每个文件 20~40 行 | 单一 ✅ |

**但逃逸 / 血量监控必须保持独立文件**，理由完全不同：

1. 它们由 `AutoEscapeManager` / `HealthMonitorManager` 的**构造函数**读盘，而这两个管理器是**懒加载单例**（`getInstance()` 才构造）。如果并进主配置，就会变成"主配置必须先加载，才能构造管理器"，而主配置加载又在 `ToolsBootstrap.loadConfig()` 里 —— 顺序耦合变复杂。
2. 它们的写盘频率不同：逃逸阈值由玩家在 `AutoEscapeScreen` 里调整，改一次存一次（源码里有 5 处 `config.save()`）。如果并进主配置，每次调阈值都要重写 180 行的整个配置。
3. **迁移成本 vs 收益不成比例**：合并它们要改 10 处 `config.save()` 调用点 + 两个配置类的全部 getter，收益只是"少两个文件"。

**所以最终结构：**

```text
config/toolsmod/
├── config.json            ← 主配置（common + waypoint + fashion + ping 四个区块）
├── auto_escape.json       ← 保持独立（原 config/vmtools/auto_escape.json）
├── health_monitor.json    ← 保持独立（原 config/vmtools/health_monitor.json）
├── waypoints.json
├── waypoints.backup.json
├── ui_state.json
├── loadout.json
├── wardrobe.json
├── session.json
├── trusted_keys.json
├── packs/
├── cache/
├── diag/
├── exports/
└── backups/
```

### 3.3 主配置类结构

```java
package com.venus.tools.common.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.path.ToolsPaths;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * 模组主配置（{@code config/toolsmod/config.json}）。
 *
 * <p><b>为什么是单一文件 + 4 个嵌套区块</b>（而不是 4 个独立文件）：
 * <ul>
 *   <li>迁移只涉及"读一个旧文件 → 写一个新文件"，失败回滚一个文件即可；</li>
 *   <li>写盘是一次原子替换，不存在"4 个文件里 2 个写成功"的不一致状态；</li>
 *   <li>玩家手改时一眼能看出哪些键属于哪个功能域（Gson 的 pretty-print 会保留嵌套缩进）。</li>
 * </ul>
 *
 * <p><b>为什么逃逸 / 血量监控不并进来</b>：它们由各自 Manager 的构造函数读盘，
 * 而 Manager 是懒加载单例 —— 并进来会形成"主配置必须先加载才能构造 Manager"的顺序耦合；
 * 且它们写盘频率高（调一次阈值存一次），不该每次都重写整个配置文件。详见 §3.2。
 *
 * <p><b>字段缺失 = 默认值</b>：Gson 用无参构造创建实例，字段初始值生效，
 * 因此老配置文件可以直接升级（缺的键自动补默认值）。
 */
public final class ToolsConfig {

    /** 当前配置结构版本。改结构时 +1 并在 {@code ConfigMigrator} 里加一条迁移。 */
    public static final int CURRENT_CONFIG_VERSION = 1;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    // ==================== 配置结构版本 ====================
    /**
     * 配置结构版本。
     *
     * <p>迁移自 VMFashion 的 {@code configVersion}：老 vmfashion 文件里是 2，
     * 老 vmtools 文件里没有这个键（Gson 保留默认值 1）。
     * 合并后的 5.0 从 1 重新开始计数 —— 因为结构完全变了，沿用 2 会与旧语义混淆。
     */
    private int configVersion = 1;

    // ==================== 4 个区块 ====================
    private CommonSettings common = new CommonSettings();
    private WaypointSettings waypoint = new WaypointSettings();
    private FashionSettings fashion = new FashionSettings();
    private PingSettings ping = new PingSettings();

    // ==================== 读取 / 保存 ====================

    /**
     * 从 {@code config/toolsmod/config.json} 加载。
     *
     * <p>若新文件不存在但旧文件存在，先走 {@link ConfigMigrator#migrateIfNeeded()}。
     * 迁移由 {@code ToolsBootstrap.migrateData()} 在更早的阶段调用过一次；
     * 这里再调一次是<b>幂等兜底</b>（迁移可能因为权限问题失败，此时至少配置能起来）。
     */
    public static ToolsConfig load() {
        ConfigMigrator.migrateIfNeeded();

        Path path = ToolsPaths.CONFIG;
        if (!Files.exists(path)) {
            ToolsConfig fresh = new ToolsConfig();
            fresh.save();
            return fresh;
        }
        try {
            String json = Files.readString(path, StandardCharsets.UTF_8);
            ToolsConfig config = GSON.fromJson(json, ToolsConfig.class);
            if (config == null) {
                ToolsClient.LOGGER.warn("配置文件内容为空，使用默认配置");
                return new ToolsConfig();
            }
            config.sanitize();
            return config;
        } catch (Exception e) {
            // 手改坏的 JSON 会抛 JsonSyntaxException（RuntimeException），必须一并兜住，
            // 不能让客户端在初始化阶段直接崩溃
            ToolsClient.LOGGER.error("加载配置失败，备份坏文件并使用默认配置", e);
            backupBroken(path);
            return new ToolsConfig();
        }
    }

    /** 把坏文件改名成 {@code config.broken-<时间戳>.json}，保留证据供玩家/开发者排查。 */
    private static void backupBroken(Path path) {
        try {
            Path backup = path.resolveSibling(
                    "config.broken-" + System.currentTimeMillis() + ".json");
            Files.move(path, backup, StandardCopyOption.REPLACE_EXISTING);
            ToolsClient.LOGGER.warn("坏配置已备份到 {}", backup);
        } catch (IOException ignored) {
            // 备份失败不影响主流程
        }
    }

    /**
     * 保存到磁盘（临时文件 + 原子替换）。
     *
     * <p>与旧实现（裸 {@code Files.writeString}）的差异：写一半崩溃 / 断电不会留下截断的 JSON。
     * 这是从 VMPing 的 {@code ModConfig.save()} 与 VMFashion 的 {@code UIState.save()} 学到的。
     */
    public synchronized void save() {
        Path tmp = null;
        try {
            configVersion = CURRENT_CONFIG_VERSION;
            Path parent = ToolsPaths.CONFIG.getParent();
            Files.createDirectories(parent);
            tmp = Files.createTempFile(parent, "config-", ".tmp");
            Files.writeString(tmp, GSON.toJson(this), StandardCharsets.UTF_8);
            try {
                Files.move(tmp, ToolsPaths.CONFIG, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException notAtomic) {
                Files.move(tmp, ToolsPaths.CONFIG, StandardCopyOption.REPLACE_EXISTING);
            }
            tmp = null;
        } catch (IOException e) {
            ToolsClient.LOGGER.error("保存配置失败", e);
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // 清理临时文件失败无所谓，下次写入会用新的唯一名字
                }
            }
        }
    }

    /** 把越界值拉回合法区间（Gson 反序列化会绕过 setter 的 clamp）。 */
    private void sanitize() {
        if (common == null) {
            common = new CommonSettings();
        }
        if (waypoint == null) {
            waypoint = new WaypointSettings();
        }
        if (fashion == null) {
            fashion = new FashionSettings();
        }
        if (ping == null) {
            ping = new PingSettings();
        }
        common.sanitize();
        waypoint.sanitize();
        fashion.sanitize();
        ping.sanitize();
    }

    // ==================== 区块访问器 ====================

    public CommonSettings getCommon() {
        if (common == null) {
            common = new CommonSettings();
        }
        return common;
    }

    public WaypointSettings getWaypoint() {
        if (waypoint == null) {
            waypoint = new WaypointSettings();
        }
        return waypoint;
    }

    public FashionSettings getFashion() {
        if (fashion == null) {
            fashion = new FashionSettings();
        }
        return fashion;
    }

    /** 标点配置（永不返回 {@code null}；老配置文件没有该对象时是默认值）。 */
    public PingSettings getPing() {
        if (ping == null) {
            ping = new PingSettings();
        }
        return ping;
    }

    public void setPing(PingSettings ping) {
        this.ping = ping == null ? new PingSettings() : ping;
    }

    public int getConfigVersion() {
        return configVersion;
    }

    // ==================== UI 常量（不是玩家配置，是代码常量） ====================

    /**
     * 界面配色与尺寸 —— 全部取自 Minecraft 原版容器界面的色板。
     *
     * <p>取色方式不是"看着像"，而是从客户端 jar 的
     * {@code assets/minecraft/textures/gui/container/inventory.png} 里逐像素量出来的。
     *
     * <p>合并说明：这份常量类是 VMTools 与 VMFashion 两份 {@code ModConfig.UI} 的<b>并集</b>
     * （两边同名常量的数值完全一致，逐条核对过），额外补了 VMTools 独有的
     * 3 个（{@code SCROLLBAR_COLOR} / {@code SCROLLBAR_BG_COLOR} / {@code DRAG_HANDLE_COLOR}）
     * 与 VMFashion 独有的 {@code BADGE_BG_COLOR}。
     */
    public static final class UI {
        // 面板尺寸
        public static final int PANEL_WIDTH = 220;
        public static final int PANEL_HEIGHT = 180;
        public static final int BUTTON_HEIGHT = 20;
        public static final int PADDING = 8;

        // 原版色板
        public static final int PANEL_COLOR = 0xFFC6C6C6;
        public static final int PANEL_BORDER = 0xFF000000;
        public static final int PANEL_HIGHLIGHT = 0xFFFFFFFF;
        public static final int PANEL_SHADOW = 0xFF555555;
        public static final int SLOT_COLOR = 0xFF8B8B8B;
        public static final int SLOT_BORDER = 0xFF373737;
        public static final int OVERLAY_COLOR = 0xB0101010;
        public static final int TEXT_COLOR = 0xFF404040;
        public static final int MUTED_COLOR = 0xFF5A5A5A;
        public static final int HOVER_COLOR = 0xFFD6D6D6;
        public static final int ACCENT_COLOR = 0xFF373737;
        public static final int SUCCESS_COLOR = 0xFF2E7D32;
        public static final int DANGER_COLOR = 0xFFB71C1C;
        public static final int BADGE_BG_COLOR = 0xF0100010;

        // 滚动条与拖拽手柄（原 VMTools 的 WaypointScreen 需要）
        public static final int SCROLLBAR_COLOR = 0xFFC0C0C0;
        public static final int SCROLLBAR_BG_COLOR = 0xFF000000;
        public static final int DRAG_HANDLE_COLOR = 0xFF5A5A5A;

        // Toast
        public static final int TOAST_WIDTH = 200;
        public static final int TOAST_HEIGHT = 30;
        public static final int TOAST_MARGIN = 10;
        public static final long TOAST_DURATION = 3000;
        public static final int TOAST_FADE_DURATION = 500;

        private UI() {
        }
    }
}
```

四个区块类各自独立文件（`CommonSettings` / `WaypointSettings` / `FashionSettings`）。`PingSettings` 直接沿用 VMFashion 的现有类（15 字段 + `resolveApiBaseUrl` + `deriveApiBaseUrl`，一行不改，只换包名）。

```java
package com.venus.tools.common.config;

/**
 * 通用配置（{@code config.json} 的 {@code "common"} 区块）。
 *
 * <p>字段来源：
 * <ul>
 *   <li>{@code uiScale} / {@code animationDuration}：两边都有，数值语义一致，
 *       但<b>只有 VMFashion 真正接线</b>（{@code WardrobeScreen:1703} / {@code :1711}）——
 *       VMTools 的 {@code ModConfig} 有这两个字段却零引用。合并后接线到全部界面；</li>
 *   <li>{@code toastEnabled}：VMFashion 独有，控制 Toast 是否显示；</li>
 *   <li><b>不搬</b> VMTools 的 {@code confirmBeforeTeleport} / {@code showWaypointColors} /
 *       {@code showUseCount} —— 三个都是零引用的历史遗留，搬过来只会让玩家在 JSON 里
 *       看到永远不生效的开关（详见 §1.5）。</li>
 * </ul>
 */
public final class CommonSettings {

    /** UI 缩放比例（0.5 ~ 2.0）。 */
    private float uiScale = 1.0f;

    /** 界面打开动画时长（毫秒，0 ~ 1000）。 */
    private int animationDuration = 200;

    /** 是否显示 Toast 通知。 */
    private boolean toastEnabled = true;

    /** 把越界值拉回合法区间。 */
    public void sanitize() {
        if (!Float.isFinite(uiScale)) {
            uiScale = 1.0f;
        } else {
            uiScale = Math.max(0.5f, Math.min(2.0f, uiScale));
        }
        animationDuration = Math.max(0, Math.min(1000, animationDuration));
    }

    public float getUiScale() {
        return uiScale;
    }

    public void setUiScale(float uiScale) {
        this.uiScale = Math.max(0.5f, Math.min(2.0f, uiScale));
    }

    public int getAnimationDuration() {
        return animationDuration;
    }

    public void setAnimationDuration(int animationDuration) {
        this.animationDuration = Math.max(0, Math.min(1000, animationDuration));
    }

    public boolean isToastEnabled() {
        return toastEnabled;
    }

    public void setToastEnabled(boolean toastEnabled) {
        this.toastEnabled = toastEnabled;
    }
}
```

```java
package com.venus.tools.common.config;

/**
 * 路径点配置（{@code config.json} 的 {@code "waypoint"} 区块）。
 *
 * <p>字段来源：VMTools 的 {@code ModConfig} 里<b>实际接线</b>的 4 个
 * （{@code autoConfirmTeleport} 9 处调用 / {@code confirmCommand} 5 处 /
 * {@code confirmDelay} 4 处 / {@code freezeEnabled} 4 处）。
 */
public final class WaypointSettings {

    /** 自动确认传送（传送后自动执行确认命令）。 */
    private boolean autoConfirmTeleport = false;

    /** 确认传送命令（如 {@code res tpconfirm}，不需要带 / 前缀）。 */
    private String confirmCommand = "res tpconfirm";

    /** 确认传送延迟（毫秒，100 ~ 2000）。 */
    private int confirmDelay = 200;

    /** 绕过移动检测（传送时冻结移动包）。 */
    private boolean freezeEnabled = true;

    public void sanitize() {
        confirmCommand = confirmCommand == null ? "" : confirmCommand.trim();
        confirmDelay = Math.max(100, Math.min(2000, confirmDelay));
    }

    public boolean isAutoConfirmTeleport() {
        return autoConfirmTeleport;
    }

    public void setAutoConfirmTeleport(boolean autoConfirmTeleport) {
        this.autoConfirmTeleport = autoConfirmTeleport;
    }

    public String getConfirmCommand() {
        return confirmCommand == null ? "" : confirmCommand;
    }

    public void setConfirmCommand(String confirmCommand) {
        this.confirmCommand = confirmCommand == null ? "" : confirmCommand.trim();
    }

    public int getConfirmDelay() {
        return confirmDelay;
    }

    public void setConfirmDelay(int confirmDelay) {
        this.confirmDelay = Math.max(100, Math.min(2000, confirmDelay));
    }

    public boolean isFreezeEnabled() {
        return freezeEnabled;
    }

    public void setFreezeEnabled(boolean freezeEnabled) {
        this.freezeEnabled = freezeEnabled;
    }
}
```

`FashionSettings` 是 VMFashion 的 16 个字段减去 `ping`（已独立成区块）与 `configVersion`（提到顶层），
即 14 个字段：`enabled` / `renderOtherPlayers` / `renderDistance` / `scale` / `apiBaseUrl` /
`syncEnabled` / `authServer` / `refreshIntervalSeconds` / `wardrobeFilterEnabled` /
`downloadServerPacks` / `maxPackCacheMb` + 已上移到 `CommonSettings` 的 3 个。
**保留 `migrateLegacyDefaults()` 的语义**（`apiBaseUrl` 为空时补官方实例），但要按新版本号判断。

### 3.4 兼容老玩家的迁移代码

迁移要同时处理**两个来源**（VMTools 的 `vmtools.json` 与 VMFashion 的 `vmfashion/config.json`），且：

1. 旧文件存在时读取并写入新结构；
2. **不覆盖玩家已改的值** —— 如果新配置已存在，一个字段都不写；
3. 迁移失败要能回退。

#### 关键设计：用 `JsonObject` 逐字段搬运，而不是"反序列化成旧类再映射"

理由：反序列化需要保留三份旧 `ModConfig` 类（连同它们的 `UI` 常量类），编译期多 3 个类、且旧类的字段语义一旦和现版本漂移就会静默丢数据。用 `JsonObject` 读原始树，按**键名**搬运，可以精确控制"哪些键搬、哪些键丢"，而且**旧文件里的未知键会自然被忽略**。

```java
package com.venus.tools.common.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.path.ToolsPaths;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * 旧配置迁移（VMTools 4.x / VMFashion 2.x → toolsmod 5.0）。
 *
 * <p><b>三条铁律</b>：
 * <ol>
 *   <li><b>新配置已存在 → 一个字段都不写</b>。玩家可能已经在新界面里改过值，
 *       旧文件只是没删干净的残骸，覆盖回去等于"改完重启就还原"；</li>
 *   <li><b>旧文件永不删除</b>。迁移失败 / 玩家降级回 4.x 都需要它；
 *       只在迁移成功后写一个 {@code .migrated} 后缀的标记文件（内容为迁移时间与来源）；</li>
 *   <li><b>迁移失败必须能回退</b>：先在内存里构造好完整的新配置对象，
 *       全部字段搬完 + {@code sanitize()} 通过后才写盘；中途任何异常 → 不写盘、不删旧文件。</li>
 * </ol>
 *
 * <p><b>为什么用 {@link JsonObject} 而不是反序列化成旧 {@code ModConfig} 类</b>：
 * 反序列化需要保留三份旧配置类（连同它们的 {@code UI} 常量内部类），
 * 且旧类字段语义一旦漂移就会静默丢数据。按<b>键名</b>搬运可以精确控制，
 * 旧文件里的未知键自然被忽略，不需要维护旧类的完整定义。
 */
public final class ConfigMigrator {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** 旧 VMTools 配置（注意：在 config 根下，没有子目录）。 */
    private static final Path LEGACY_VMTOOLS = ToolsPaths.CONFIG_ROOT.resolve("vmtools.json");
    /** 旧 VMFashion 配置。 */
    private static final Path LEGACY_VMFASHION = ToolsPaths.CONFIG_ROOT.resolve("vmfashion").resolve("config.json");
    /** 旧 VMPing 配置（功能已并入，只搬 ping 区块）。 */
    private static final Path LEGACY_VMPING = ToolsPaths.CONFIG_ROOT.resolve("vmping").resolve("config.json");

    private ConfigMigrator() {
    }

    /**
     * 若新配置不存在且至少有一份旧配置存在，执行迁移。
     *
     * <p>本方法<b>幂等</b>：重复调用只在第一次真正写盘，之后都直接返回。
     *
     * @return 是否执行了迁移（写过新文件）
     */
    public static synchronized boolean migrateIfNeeded() {
        if (Files.exists(ToolsPaths.CONFIG)) {
            // 铁律 1：新配置已存在，一个字段都不写
            return false;
        }

        List<String> sources = new ArrayList<>();
        ToolsConfig target = new ToolsConfig();
        // 记录每个区块是否被任何来源填充过 —— 用于决定"没被填充的区块"要不要写默认值
        boolean anySource = false;

        // ── 来源 A：VMTools 4.x（waypoint 区块 + common 的部分字段）──
        JsonObject vmtools = readObject(LEGACY_VMTOOLS);
        if (vmtools != null) {
            anySource = true;
            sources.add("vmtools.json");
            migrateFromVmtools(vmtools, target);
        }

        // ── 来源 B：VMFashion 2.x（fashion 区块 + ping 区块 + common 的部分字段）──
        JsonObject vmfashion = readObject(LEGACY_VMFASHION);
        if (vmfashion != null) {
            anySource = true;
            sources.add("vmfashion/config.json");
            migrateFromVmfashion(vmfashion, target);
        }

        // ── 来源 C：VMPing 0.x（只搬 ping 区块，且只在 B 没有 ping 时）──
        // 因为 VMFashion 2.0 已内置 ping，如果玩家同时装过两个模组，
        // VMFashion 的 ping 配置才是"更新的一份"（它有 v2.0 的 15 个字段，VMPing 只有 17 个扁平字段
        // 且缺 showOwnPings 之后的若干项）。VMPing 只在 VMFashion 没有 ping 对象时兜底。
        if (vmfashion == null || !vmfashion.has("ping") || vmfashion.get("ping").isJsonNull()) {
            JsonObject vmping = readObject(LEGACY_VMPING);
            if (vmping != null) {
                anySource = true;
                sources.add("vmping/config.json");
                migrateFromVmping(vmping, target);
            }
        }

        if (!anySource) {
            // 全新玩家：不写文件，让 ToolsConfig.load() 走"不存在 → 保存默认值"的路径
            return false;
        }

        // ── 全部字段搬完，统一收敛越界值，再写盘 ──
        try {
            target.sanitize();
        } catch (Throwable t) {
            ToolsClient.LOGGER.error("配置迁移失败（sanitize 异常），保留旧文件", t);
            return false;
        }

        try {
            target.save();
            markMigrated(sources);
            ToolsClient.LOGGER.info("配置已从 {} 迁移到 {}", sources, ToolsPaths.CONFIG);
            return true;
        } catch (Throwable t) {
            // 写盘失败：不删旧文件、不写标记，下次启动会重试
            ToolsClient.LOGGER.error("配置迁移写盘失败，下次启动将重试", t);
            return false;
        }
    }

    // ==================== 来源 A：VMTools 4.x ====================

    /**
     * 从 VMTools 的扁平配置搬运。
     *
     * <p>VMTools 4.x 的 9 个字段里，只有 4 个是真正接线的
     * （{@code autoConfirmTeleport} / {@code confirmCommand} / {@code confirmDelay} / {@code freezeEnabled}），
     * 另外 5 个（{@code confirmBeforeTeleport} / {@code uiScale} / {@code animationDuration} /
     * {@code showWaypointColors} / {@code showUseCount}）零引用，<b>刻意不搬</b>。
     */
    private static void migrateFromVmtools(JsonObject source, ToolsConfig target) {
        WaypointSettings waypoint = target.getWaypoint();
        if (source.has("autoConfirmTeleport")) {
            waypoint.setAutoConfirmTeleport(optBoolean(source, "autoConfirmTeleport", false));
        }
        if (source.has("confirmCommand")) {
            waypoint.setConfirmCommand(optString(source, "confirmCommand", "res tpconfirm"));
        }
        if (source.has("confirmDelay")) {
            waypoint.setConfirmDelay(optInt(source, "confirmDelay", 200));
        }
        if (source.has("freezeEnabled")) {
            waypoint.setFreezeEnabled(optBoolean(source, "freezeEnabled", true));
        }
        // 注意：VMTools 也有 uiScale / animationDuration 字段，但零引用 ——
        // 说明玩家的旧文件里这两个值是"某个更早版本写进去的默认值"，
        // 不代表玩家改过。合并后这两个字段接的是 VMFashion 的语义，
        // 所以只在来源 B（VMFashion）里搬，来源 A 不搬，避免用旧默认值覆盖。
    }

    // ==================== 来源 B：VMFashion 2.x ====================

    /** 从 VMFashion 的扁平 + 嵌套配置搬运（16 个顶层字段 + ping 对象）。 */
    private static void migrateFromVmfashion(JsonObject source, ToolsConfig target) {
        CommonSettings common = target.getCommon();
        if (source.has("uiScale")) {
            common.setUiScale(optFloat(source, "uiScale", 1.0f));
        }
        if (source.has("animationDuration")) {
            common.setAnimationDuration(optInt(source, "animationDuration", 200));
        }
        if (source.has("toastEnabled")) {
            common.setToastEnabled(optBoolean(source, "toastEnabled", true));
        }

        FashionSettings fashion = target.getFashion();
        if (source.has("enabled")) {
            fashion.setEnabled(optBoolean(source, "enabled", true));
        }
        if (source.has("renderOtherPlayers")) {
            fashion.setRenderOtherPlayers(optBoolean(source, "renderOtherPlayers", true));
        }
        if (source.has("renderDistance")) {
            fashion.setRenderDistance(optDouble(source, "renderDistance", 64.0d));
        }
        if (source.has("scale")) {
            fashion.setScale(optFloat(source, "scale", 1.0f));
        }
        if (source.has("apiBaseUrl")) {
            fashion.setApiBaseUrl(optString(source, "apiBaseUrl", ""));
        }
        if (source.has("syncEnabled")) {
            fashion.setSyncEnabled(optBoolean(source, "syncEnabled", true));
        }
        if (source.has("authServer")) {
            fashion.setAuthServer(optString(source, "authServer", ""));
        }
        if (source.has("refreshIntervalSeconds")) {
            fashion.setRefreshIntervalSeconds(optInt(source, "refreshIntervalSeconds", 45));
        }
        if (source.has("wardrobeFilterEnabled")) {
            fashion.setWardrobeFilterEnabled(optBoolean(source, "wardrobeFilterEnabled", true));
        }
        if (source.has("downloadServerPacks")) {
            fashion.setDownloadServerPacks(optBoolean(source, "downloadServerPacks", true));
        }
        if (source.has("maxPackCacheMb")) {
            fashion.setMaxPackCacheMb(optInt(source, "maxPackCacheMb", 512));
        }

        // ping 区块：VMFashion 2.0 的 15 个字段与 PingSettings 一一对应，直接反序列化即可
        // （PingSettings 的字段名与 vmfashion 完全一致，所以这里可以整体转）
        if (source.has("ping") && source.get("ping").isJsonObject()) {
            try {
                PingSettings ping = GSON.fromJson(source.getAsJsonObject("ping"), PingSettings.class);
                if (ping != null) {
                    ping.sanitize();
                    target.setPing(ping);
                }
            } catch (Exception e) {
                ToolsClient.LOGGER.warn("迁移 vmfashion 的 ping 配置失败，使用默认值: {}", e.toString());
            }
        }

        // 保留 VMFashion 的 migrateLegacyDefaults 语义：
        // v1.2.0 及更早的默认值是"留空 = 纯本地"，而 save() 会把所有字段写进文件，
        // 所以老玩家文件里是显式的 "apiBaseUrl": ""。
        // 只改字段初始值不够 —— 读出来仍是空地址，永远连不上官方后端。
        // 判定依据：老文件有 configVersion 且 < 2，说明它从未迁移过。
        int legacyVersion = optInt(source, "configVersion", 0);
        if (legacyVersion > 0 && legacyVersion < 2 && fashion.getApiBaseUrl().isBlank()) {
            fashion.setApiBaseUrl(FashionSettings.DEFAULT_API_BASE_URL);
            ToolsClient.LOGGER.info("旧时装配置未设置后端地址，已迁移到官方实例 {}",
                    FashionSettings.DEFAULT_API_BASE_URL);
        }
    }

    // ==================== 来源 C：VMPing 0.x ====================

    /**
     * 从 VMPing 的扁平配置搬运 ping 区块。
     *
     * <p>字段名与 {@link PingSettings} 的差异：
     * <ul>
     *   <li>VMPing 有 {@code authServer}（PingSettings 没有，因为合订版复用时装认证）；</li>
     *   <li>VMPing 的 {@code apiBaseUrl} 默认值是 {@code https://www.venusyu045.cn/api/ping}，
     *       而 PingSettings 的默认值是空串（表示"从时装地址推导"）。
     *       所以这里要<b>保留玩家的显式地址</b>，但如果它就是官方默认值，
     *       搬成空串更合理（否则玩家改时装后端后标点还连旧地址）。</li>
     * </ul>
     */
    private static void migrateFromVmping(JsonObject source, ToolsConfig target) {
        PingSettings ping = target.getPing();
        if (source.has("enabled")) {
            ping.setEnabled(optBoolean(source, "enabled", true));
        }
        if (source.has("apiBaseUrl")) {
            String url = optString(source, "apiBaseUrl", "");
            // 官方默认值 → 空串（跟随时装后端），与合订版语义一致
            if (!"https://www.venusyu045.cn/api/ping".equals(url)) {
                ping.setApiBaseUrl(url);
            }
        }
        if (source.has("showOwnPings")) {
            ping.setShowOwnPings(optBoolean(source, "showOwnPings", true));
        }
        if (source.has("showOthersPings")) {
            ping.setShowOthersPings(optBoolean(source, "showOthersPings", true));
        }
        if (source.has("showDistance")) {
            ping.setShowDistance(optBoolean(source, "showDistance", true));
        }
        if (source.has("showPlayerNames")) {
            ping.setShowPlayerNames(optBoolean(source, "showPlayerNames", false));
        }
        if (source.has("playSound")) {
            ping.setPlaySound(optBoolean(source, "playSound", true));
        }
        if (source.has("soundVolume")) {
            ping.setSoundVolume(optFloat(source, "soundVolume", 0.7f));
        }
        if (source.has("maxIconDistance")) {
            ping.setMaxIconDistance(optInt(source, "maxIconDistance", 96));
        }
        if (source.has("pingTtlSeconds")) {
            ping.setPingTtlSeconds(optInt(source, "pingTtlSeconds", 20));
        }
        if (source.has("pollTimeoutSeconds")) {
            ping.setPollTimeoutSeconds(optInt(source, "pollTimeoutSeconds", 20));
        }
        if (source.has("showEdgeIndicator")) {
            ping.setShowEdgeIndicator(optBoolean(source, "showEdgeIndicator", true));
        }
        if (source.has("showStatus")) {
            ping.setShowStatus(optBoolean(source, "showStatus", true));
        }
        if (source.has("degradeToLocal")) {
            ping.setDegradeToLocal(optBoolean(source, "degradeToLocal", true));
        }
        if (source.has("debugLogging")) {
            ping.setDebugLogging(optBoolean(source, "debugLogging", false));
        }
    }

    // ==================== 工具方法 ====================

    /** 读一个 JSON 对象；不存在 / 解析失败 / 内容是 null 都返回 {@code null}。 */
    private static JsonObject readObject(Path path) {
        if (path == null || !Files.exists(path)) {
            return null;
        }
        try {
            String json = Files.readString(path, StandardCharsets.UTF_8);
            JsonObject object = GSON.fromJson(json, JsonObject.class);
            if (object == null) {
                ToolsClient.LOGGER.warn("旧配置 {} 内容为空，跳过迁移", path);
            }
            return object;
        } catch (Exception e) {
            // 旧文件坏了不该阻止启动：跳过该来源，其它来源照常迁移
            ToolsClient.LOGGER.warn("读取旧配置 {} 失败，跳过该来源: {}", path, e.toString());
            return null;
        }
    }

    /**
     * 写迁移标记文件（{@code config/toolsmod/.migrated}）。
     *
     * <p>用途：诊断时能看出"这个玩家的数据是从哪些旧文件迁来的"。
     * 注意这只是<b>日志性</b>标记，不作为幂等依据 —— 幂等由"新配置是否存在"判定。
     */
    private static void markMigrated(List<String> sources) {
        try {
            JsonObject marker = new JsonObject();
            marker.addProperty("migratedAt", java.time.Instant.now().toString());
            marker.add("sources", GSON.toJsonTree(sources));
            Files.writeString(ToolsPaths.ROOT.resolve(".migrated"), GSON.toJson(marker),
                    StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // 标记文件写不了不影响主流程
        }
    }

    // ---- 类型安全的取值（缺失 / 类型不符都退回默认值，绝不抛异常）----

    private static boolean optBoolean(JsonObject object, String key, boolean fallback) {
        try {
            JsonElement element = object.get(key);
            return element == null || element.isJsonNull() ? fallback : element.getAsBoolean();
        } catch (Exception e) {
            return fallback;
        }
    }

    private static int optInt(JsonObject object, String key, int fallback) {
        try {
            JsonElement element = object.get(key);
            return element == null || element.isJsonNull() ? fallback : element.getAsInt();
        } catch (Exception e) {
            return fallback;
        }
    }

    private static float optFloat(JsonObject object, String key, float fallback) {
        try {
            JsonElement element = object.get(key);
            if (element == null || element.isJsonNull()) {
                return fallback;
            }
            float value = element.getAsFloat();
            return Float.isFinite(value) ? value : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    private static double optDouble(JsonObject object, String key, double fallback) {
        try {
            JsonElement element = object.get(key);
            if (element == null || element.isJsonNull()) {
                return fallback;
            }
            double value = element.getAsDouble();
            return Double.isFinite(value) ? value : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    private static String optString(JsonObject object, String key, String fallback) {
        try {
            JsonElement element = object.get(key);
            if (element == null || element.isJsonNull()) {
                return fallback;
            }
            String value = element.getAsString();
            return value == null ? fallback : value;
        } catch (Exception e) {
            return fallback;
        }
    }
}
```

### 3.5 迁移失败的回退路径

| 失败点 | 表现 | 回退行为 | 玩家感知 |
|--------|------|---------|---------|
| 旧文件不存在 | `readObject` 返回 `null` | 所有来源都 null → 不写新文件 → `ToolsConfig.load()` 走"不存在 → 保存默认值" | 全新玩家，无感知 |
| 旧文件 JSON 损坏 | `readObject` catch 异常 → 返回 `null` | 跳过该来源，其它来源照常迁移 | 该来源的配置回到默认值，其余保留 |
| 旧文件权限不可读 | `Files.readString` 抛 `IOException` → 同上 | 同上 | 同上 |
| `sanitize()` 抛异常 | 捕获 → 不写盘、不写标记 | 下次启动重试；旧文件完好 | 配置回到默认值，但**数据文件（路径点等）不受影响** |
| 写盘失败（磁盘满 / 只读） | `target.save()` catch | 不写标记 → 下次启动重试 | 配置回到默认值，旧文件仍在 |
| 玩家已在新界面改过值 | `Files.exists(ToolsPaths.CONFIG)` 为真 | **直接返回，一个字段都不写** | 改动被保留（这是铁律 1） |

**一个容易漏的场景**：玩家先装 5.0 跑了一次（生成默认 `config.json`），然后**手动把旧 `vmfashion/config.json` 拷回来**想"恢复配置"。此时铁律 1 会拒绝迁移 —— 这是正确的，因为玩家可能已经在新界面里改过。要给这类玩家一个出口：`/vmtools config import <旧文件路径>` 命令（§5 之外的后续工作，本文档不展开）。

### 3.6 与 `PingSettings` 的关系

`PingSettings` 是唯一"原样搬"的配置类。它已经是一个成熟的独立类：

- 15 个字段 + `sanitize()` 收敛
- `resolveApiBaseUrl(String fashionApiBaseUrl)` 从时装地址推导 `/api/ping`
- `deriveApiBaseUrl()` 是**纯静态函数**，有单测 `PingSettingsTest`
- 内部 `UI` 常量类（轮盘半径 / 配色 / 边缘箭头尺寸）

合并后只需改 2 处：
1. `package` 行：`com.venus.vmfashion.config` → `com.venus.tools.common.config`
2. 删除对 `VMFashionClient` 的引用（如果有）—— 实际检查发现 `PingSettings` **零外部依赖**（只 import 自己的 `ModConfig` 的 javadoc 引用），所以只改 package 行即可。

`PingSettingsTest` 跟着搬，测试包名同步改。

---

## 4. 数据目录迁移

### 4.1 旧目录完整清单（实际扫描结果）

三个旧目录里的文件全部来自 `grep -rn "getConfigDir()"`，逐个核对过：

#### `config/vmtools/`（VMTools 4.1.0）

| 文件/目录 | 来源类 | 内容 | 大小量级 | 重要性 |
|----------|--------|------|---------|-------|
| `waypoints.json` | `WaypointManager:45` | 分组 + 路径点，含 `dataVersion` / `lastSaved` / `groups` | KB 级 | ★★★ 玩家核心数据 |
| `waypoints.backup.json` | `WaypointManager:46` | 上一次保存前的副本 | KB 级 | ★★★ 损坏时的唯一救命稻草 |
| `ui_state.json` | `feature/waypoint/UIState:23` | 分组窗口位置 / 展开 / 宽高 / `groupRenderOrder` | KB 级 | ★★ 体验相关 |
| `auto_escape.json` | `AutoEscapeConfig:21` | 6 字段逃逸配置 | < 1KB | ★★ |
| `health_monitor.json` | `HealthMonitorConfig:21` | 6 字段血量配置 | < 1KB | ★★ |
| `tool_windows.json` | `AutoEscapeScreen:109` | 逃逸界面里两个子窗口的展开状态 | < 1KB | ★ 纯外观 |
| `exports/` | `FileUtil:43` | 玩家导出的路径点 JSON | KB~MB | ★★ 玩家可能还在用 |
| `backups/` | `FileUtil:69` | `FileUtil.backupFile()` 产生的时间戳备份 | KB~MB | ★ |

**另外注意**：`config/vmtools.json`（**文件，在 config 根下，不是目录**）是 VMTools 的主配置。
迁移时这个文件和 `config/vmtools/` **目录同名但不同物**，容易在实现时混淆。

#### `config/vmfashion/`（VMFashion 2.0.1）

| 文件/目录 | 来源类 | 内容 | 大小量级 | 重要性 |
|----------|--------|------|---------|-------|
| `config.json` | `config/ModConfig:19` | 16 字段 + `ping` 嵌套（15 字段） | ~4KB | ★★★ |
| `ui_state.json` | `ui/UIState:25` | 窗口状态 + `renderOrder` + `wardrobeCategory` | KB 级 | ★★ |
| `loadout.json` | `cosmetic/LoadoutStore:88` | 本地穿戴（分类 → 时装 ID） | < 1KB | ★★★ |
| `wardrobe.json` | `cosmetic/WardrobeCollection:392` | 网站衣柜收藏的本地镜像 + owner | KB 级 | ★★ |
| `session.json` | `net/FashionAuth:59` | **认证 token**（`rw-------` 权限） | < 1KB | ★★★ 敏感 |
| `trusted_keys.json` | `PackSignature.TRUST_FILE_NAME` | 时装包验签的信任公钥 | < 1KB | ★★★ 安全相关 |
| `packs/` | `cosmetic/PackLoader:73` | 已下载的时装包（**可能几百 MB**） | **MB~GB** | ★★★ |
| `packs/server/` | `PackLoader.serverPacksDir()` | 服务端自动下发的包（LRU 淘汰对象） | MB 级 | ★★ 可重新下载 |
| `cache/pack-catalog.json` | `AssetSyncService:1444` | 包清单缓存 | KB 级 | ★ 可重建 |
| `diag/` | `command/DiagExporter:119` | 诊断包导出 | KB~MB | ★ |
| `exports/` | `util/FileUtil:43` | 导出目录（实际零调用点） | — | — |
| `backups/` | `util/FileUtil:69` | 备份目录（实际零调用点） | — | — |

#### `config/vmping/`（VMPing 0.1.0）

| 文件/目录 | 来源类 | 内容 | 重要性 |
|----------|--------|------|-------|
| `config.json` | `config/ModConfig:36` | 17 字段扁平配置 | ★★ 由 §3.4 来源 C 处理 |
| `session.json` | `net/PingAuth:53` | **VMPing 独立的认证 token**（`rw-------`） | ☆ **不迁移**（见 §4.5） |

### 4.2 `ToolsPaths`：唯一路径真相源

现状是**每个类各自 `FabricLoader.getInstance().getConfigDir().resolve("xxx")`**，全仓库共 14 处硬编码（VMTools 9 处 + VMFashion 5 处 + 各自 FileUtil）。这是合并后最容易出错的地方：改目录名要改 14 个地方，漏一个就会出现"配置在新目录、数据在旧目录"。

**方案：所有路径集中到一个类，其他类一律从这里取。**

```java
package com.venus.tools.common.path;

import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Path;

/**
 * 所有磁盘路径的<b>唯一真相源</b>。
 *
 * <p><b>为什么必须集中</b>：合并前三个仓库共 14 处硬编码
 * {@code FabricLoader.getInstance().getConfigDir().resolve("xxx")}
 * （VMTools 9 处 + VMFashion 5 处）。改目录名要改 14 个地方，
 * 漏一个就会出现"配置写在新目录、数据读在旧目录"的幽灵 bug。
 *
 * <p><b>为什么用静态 final 常量而不是方法</b>：{@code FabricLoader#getConfigDir()}
 * 在客户端初始化期间才可用；本类的所有常量都是 <b>Path 对象</b>（不做 IO），
 * 第一次访问时求值即可。真正的目录创建由调用方负责（{@code FileUtil.ensureConfigDir()}）。
 *
 * <p><b>目录名为什么是 {@code toolsmod} 而不是 {@code vmtools}</b>：
 * 新目录名必须与两个旧目录都不同 —— 否则迁移代码无法区分
 * "这是迁移过来的新数据"还是"这是还没迁移的旧数据"。
 * 详见 §4.3 的幂等设计。
 */
public final class ToolsPaths {

    /** Minecraft {@code config} 根目录。 */
    public static final Path CONFIG_ROOT = FabricLoader.getInstance().getConfigDir();

    /** 本模组的配置根目录：{@code config/toolsmod}。 */
    public static final Path ROOT = CONFIG_ROOT.resolve("toolsmod");

    // ==================== 主配置文件 ====================
    /** 主配置：{@code config/toolsmod/config.json}。 */
    public static final Path CONFIG = ROOT.resolve("config.json");
    /** 迁移标记（诊断用，不是幂等依据）：{@code config/toolsmod/.migrated}。 */
    public static final Path MIGRATION_MARKER = ROOT.resolve(".migrated");

    // ==================== 路径点域 ====================
    /** 路径点数据：{@code config/toolsmod/waypoints.json}。 */
    public static final Path WAYPOINTS = ROOT.resolve("waypoints.json");
    /** 路径点备份：{@code config/toolsmod/waypoints.backup.json}。 */
    public static final Path WAYPOINTS_BACKUP = ROOT.resolve("waypoints.backup.json");

    // ==================== 逃逸域 ====================
    /** 自动逃逸配置：{@code config/toolsmod/auto_escape.json}。 */
    public static final Path AUTO_ESCAPE = ROOT.resolve("auto_escape.json");
    /** 血量监控配置：{@code config/toolsmod/health_monitor.json}。 */
    public static final Path HEALTH_MONITOR = ROOT.resolve("health_monitor.json");
    /** 逃逸界面子窗口状态：{@code config/toolsmod/tool_windows.json}。 */
    public static final Path TOOL_WINDOWS = ROOT.resolve("tool_windows.json");

    // ==================== 通用 UI ====================
    /** UI 状态：{@code config/toolsmod/ui_state.json}。 */
    public static final Path UI_STATE = ROOT.resolve("ui_state.json");

    // ==================== 时装域 ====================
    /** 本地穿戴：{@code config/toolsmod/loadout.json}。 */
    public static final Path LOADOUT = ROOT.resolve("loadout.json");
    /** 衣柜收藏缓存：{@code config/toolsmod/wardrobe.json}。 */
    public static final Path WARDROBE = ROOT.resolve("wardrobe.json");
    /** 时装包目录：{@code config/toolsmod/packs}。 */
    public static final Path PACKS = ROOT.resolve("packs");
    /** 服务端下发包目录：{@code config/toolsmod/packs/server}。 */
    public static final Path SERVER_PACKS = PACKS.resolve("server");
    /** 缓存目录：{@code config/toolsmod/cache}。 */
    public static final Path CACHE = ROOT.resolve("cache");
    /** 包清单缓存：{@code config/toolsmod/cache/pack-catalog.json}。 */
    public static final Path PACK_CATALOG = CACHE.resolve("pack-catalog.json");
    /** 验签信任公钥：{@code config/toolsmod/trusted_keys.json}。 */
    public static final Path TRUSTED_KEYS = ROOT.resolve("trusted_keys.json");

    // ==================== 认证 ====================
    /**
     * 时装会话 token：{@code config/toolsmod/session.json}（POSIX 权限 {@code rw-------}）。
     *
     * <p>合并后<b>只有一份</b>：标点不再有自己的 session，它通过
     * {@code PingAuthBridge} 复用时装会话（这是 VMFashion 2.0 合订版的设计，
     * 也是本次合并保留该设计的关键理由 —— 玩家只需登录一次）。
     */
    public static final Path SESSION = ROOT.resolve("session.json");

    // ==================== 杂项 ====================
    /** 诊断包导出：{@code config/toolsmod/diag}。 */
    public static final Path DIAG = ROOT.resolve("diag");
    /** 玩家导出目录：{@code config/toolsmod/exports}。 */
    public static final Path EXPORTS = ROOT.resolve("exports");
    /** 时间戳备份目录：{@code config/toolsmod/backups}。 */
    public static final Path BACKUPS = ROOT.resolve("backups");

    private ToolsPaths() {
    }
}
```

### 4.3 迁移顺序与幂等设计

#### 核心问题：幂等粒度

三种候选策略：

| 策略 | 实现 | 问题 |
|------|------|------|
| A. 单一标记文件 | 迁移开始前检查 `.migrated`，不存在就跑全部，跑完写标记 | **部分失败后无法重试**：如果 `packs/` 迁移到一半失败，标记没写，下次重跑会把已迁移的文件再搬一次（若用 `move` 会失败；若用 `copy` 会重复占空间） |
| B. 目标存在则跳过整个迁移 | `if (Files.exists(ToolsPaths.ROOT)) return;` | **致命**：`ToolsConfig.load()` 在迁移之后会创建 `config/toolsmod/`，只要顺序稍有偏差（或玩家手动建过目录），所有数据都不搬 |
| C. **每个文件独立判"目标是否存在"** ✅ | 每个文件单独 `if (Files.exists(target)) skip;` | 没有明显缺点；部分失败后下次只补做失败的那几项 |

**选 C。** 配合 §2.2 的"迁移必须第一步"，即使 `config/toolsmod/` 目录存在也不影响 —— 判断粒度是**文件**，不是目录。

#### 迁移顺序（9 步）

顺序原则：**先搬"只读一次的小文件"（失败影响小），再搬"可能很大的目录"（可能耗时/失败），最后搬敏感文件**。

| # | 动作 | 源 | 目标 | 方式 | 失败影响 |
|---|------|-----|------|------|---------|
| 1 | 主配置迁移 | `config/vmtools.json` + `config/vmfashion/config.json` + `config/vmping/config.json` | `config/toolsmod/config.json` | **由 `ConfigMigrator` 处理**（见 §3.4），本步骤只调用它 | 配置回默认值，数据不受影响 |
| 2 | 路径点 | `config/vmtools/waypoints.json` | `config/toolsmod/waypoints.json` | `Files.copy` + 校验（不 move，见下） | 路径点丢失 → 但旧文件还在，可手动恢复 |
| 3 | 路径点备份 | `config/vmtools/waypoints.backup.json` | `config/toolsmod/waypoints.backup.json` | `Files.copy` | 无备份，但主文件正常 |
| 4 | 逃逸 / 血量 / 窗口状态 | `config/vmtools/{auto_escape,health_monitor,tool_windows}.json` | 同名到新根 | `Files.move` | 三项回默认值 |
| 5 | UI 状态合并 | `config/vmtools/ui_state.json` + `config/vmfashion/ui_state.json` | `config/toolsmod/ui_state.json` | **合并**（见 §4.4） | 窗口位置回默认 |
| 6 | 穿戴 / 衣柜 / 信任公钥 | `config/vmfashion/{loadout,wardrobe,trusted_keys}.json` | 同名到新根 | `Files.move` | 穿戴回空（云端会重新拉）；信任公钥丢失会让服务端包验签失败 |
| 7 | 认证 token | `config/vmfashion/session.json` | `config/toolsmod/session.json` | **改名迁移**（见 §4.5） | 需重新登录（不是灾难） |
| 8 | **时装包目录** | `config/vmfashion/packs/` | `config/toolsmod/packs/` | **条件迁移**（见 §4.6） | 玩家需重新下载（几百 MB 流量） |
| 9 | 缓存 / 诊断 / 导出 / 备份 | `config/vmfashion/{cache,diag,exports,backups}/` + `config/vmtools/{exports,backups}/` | 对应新目录 | **不迁移**（可重建 / 玩家自取） | 无 |

**为什么第 2 步用 `copy` 而第 4 步用 `move`？**

- `waypoints.json` 是玩家最核心的数据，**保留旧副本**的成本只有几 KB，收益是"迁移出问题时能手动捞回来"。
- `auto_escape.json` 等三个文件是配置，玩家重设成本极低（点几个开关），`move` 更干净。

这个不对称是**刻意的**：迁移策略应该按"数据重建成本"分级，而不是一刀切。

### 4.4 UI 状态的特殊处理：两个来源合并

`config/vmtools/ui_state.json` 与 `config/vmfashion/ui_state.json` **都有**，且键空间不冲突：

- VMTools 的 `windowStates` 的 key 是**分组 ID**（8 位 UUID 前缀，如 `"a1b2c3d4"`）
- VMFashion 的 `windowStates` 的 key 是**窗口标识**（衣柜用的是固定字符串）

所以可以安全合并：

```java
/**
 * 合并两个来源的 UI 状态。
 *
 * <p>键空间不冲突：VMTools 的 windowStates key 是分组 ID（8 位十六进制），
 * VMFashion 的是固定窗口名。所以直接 union 即可。
 *
 * <p>冲突处理（理论上不会发生，但要有兜底）：<b>VMFashion 优先</b> ——
 * 因为它的 {@code save()} 有原子写盘保证，数据更可信；且它的
 * {@code renderOrder} 是新字段名。
 */
private static void migrateUiState(MigrationReport.Builder report) {
    Path legacyTools = ToolsPaths.CONFIG_ROOT.resolve("vmtools").resolve("ui_state.json");
    Path legacyFashion = ToolsPaths.CONFIG_ROOT.resolve("vmfashion").resolve("ui_state.json");
    Path target = ToolsPaths.UI_STATE;

    if (Files.exists(target)) {
        report.skipped("ui_state.json（目标已存在）");
        return;
    }
    if (!Files.exists(legacyTools) && !Files.exists(legacyFashion)) {
        return;
    }

    try {
        JsonObject merged = new JsonObject();
        JsonObject mergedWindows = new JsonObject();
        List<String> mergedOrder = new ArrayList<>();
        String wardrobeCategory = "all";

        // 先放 VMTools 的（优先级低）
        JsonObject tools = readObject(legacyTools);
        if (tools != null) {
            copyWindowsInto(tools, mergedWindows);
            mergedOrder.addAll(readOrder(tools, "groupRenderOrder"));
        }
        // 再放 VMFashion 的（优先级高：覆盖同名 key）
        JsonObject fashion = readObject(legacyFashion);
        if (fashion != null) {
            copyWindowsInto(fashion, mergedWindows);
            for (String key : readOrder(fashion, "renderOrder")) {
                if (!mergedOrder.contains(key)) {
                    mergedOrder.add(key);
                }
            }
            wardrobeCategory = optString(fashion, "wardrobeCategory", "all");
        }

        merged.add("windowStates", mergedWindows);
        merged.add("renderOrder", GSON.toJsonTree(mergedOrder));
        merged.addProperty("wardrobeCategory", wardrobeCategory);

        Files.createDirectories(target.getParent());
        Files.writeString(target, GSON.toJson(merged), StandardCharsets.UTF_8);
        report.migrated("ui_state.json（合并 2 个来源）");
    } catch (Exception e) {
        report.failed("ui_state.json", e);
    }
}
```

### 4.5 `session.json`：改名迁移，不是复制

`session.json` 里是 Minecraft accessToken 换来的后端 token。它有两个约束：

1. **`FashionAuth.restoreSession()` 会校验 `apiBaseUrl` 必须与当前配置一致**：
   ```java
   if (stored.apiBaseUrl() == null || !stored.apiBaseUrl().equalsIgnoreCase(api.baseUrl())) {
       // token 只属于签发它的后端；换后端地址后绝不能复用
       deleteSessionFile();
       return null;
   }
```
   所以**只要后端地址不变，迁移后 token 仍然有效**，玩家无需重新登录。这是迁移的价值。

2. **POSIX 权限必须是 `rw-------`**（`Files.setPosixFilePermissions`）。直接 `Files.copy` 在部分平台会**丢失权限位**，导致 token 变成 `rw-r--r--`（同机其他用户可读）。

**方案：`Files.move` + 迁移后重设权限。**

```java
/**
 * 迁移认证 token。
 *
 * <p><b>为什么用 move 而不是 copy</b>：
 * <ul>
 *   <li>copy 会在旧位置留下一份明文 token —— 玩家以为已经迁移完了，
 *       实际上敏感文件还散落在 {@code config/vmfashion/} 里；</li>
 *   <li>move 天然幂等：源不存在时是 no-op，目标已存在时跳过。</li>
 * </ul>
 *
 * <p><b>为什么迁移后要重设 POSIX 权限</b>：{@code Files.move} 在同一文件系统内
 * 是 rename 语义，权限位会保留；但跨文件系统（config 目录被挂载到不同分区、
 * 或玩家把 config 放在符号链接指向的网络盘）时，JDK 会退化成"复制 + 删除"，
 * 权限位丢失 → token 变成 {@code rw-r--r--}。
 * 所以无论 move 成功与否，都重设一次权限。
 *
 * <p><b>为什么 VMPing 的 session.json 不迁移</b>：它是 VMPing 独立认证体系签发的 token，
 * 签发后端是 {@code /api/ping}（VMPing 自己的 challenge/verify）。
 * 合并后标点复用时装会话（{@code PingAuthBridge}），后端地址与 token 语义都变了 ——
 * 那份 token 对新后端无效，迁过去只会在 {@code restoreSession()} 里被判定"地址不匹配"并删除。
 * 留着它反而是安全隐患（一份永远不会被用的明文凭据）。
 */
private static void migrateSession(MigrationReport.Builder report) {
    Path legacy = ToolsPaths.CONFIG_ROOT.resolve("vmfashion").resolve("session.json");
    Path target = ToolsPaths.SESSION;

    if (Files.exists(target)) {
        report.skipped("session.json（目标已存在）");
        return;
    }
    if (!Files.isRegularFile(legacy)) {
        return;
    }
    try {
        Files.createDirectories(target.getParent());
        try {
            Files.move(legacy, target, StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException | IOException crossDevice) {
            // 跨文件系统：退化成 copy + delete
            Files.copy(legacy, target, StandardCopyOption.REPLACE_EXISTING);
            Files.deleteIfExists(legacy);
        }
        // 无论走哪条路径，都重设一次权限（跨文件系统时 move 会丢权限位）
        try {
            Files.setPosixFilePermissions(target,
                    java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException | IOException ignored) {
            // Windows / 非 POSIX 文件系统没有权限位
        }
        report.migrated("session.json（认证 token，已收紧权限）");
    } catch (IOException e) {
        report.failed("session.json", e);
    }
}
```

### 4.6 `packs/` 大文件目录：迁还是不迁？

这是本节最需要判断的决策。先量化：

| 场景 | `packs/` 体积 | 迁移耗时（估算） | 失败代价 |
|------|-------------|----------------|---------|
| 只用官方内置包 | ~200KB（1 个包） | < 50ms | 无（jar 里会重新释放） |
| 玩家自己做了几个包 | 5~20MB | < 200ms | 需玩家重新放包（**有损**，玩家自建包可能没有备份） |
| 下载了几十个服务端包 | 100~500MB | 1~5 秒（机械盘更慢） | 可重新下载（**无损**，但要流量） |
| 极端：包缓存打满（`maxPackCacheMb = 512`） | 512MB | 5~15 秒 | 可重新下载 |

**决策矩阵：**

| 维度 | 迁移 | 不迁移 |
|------|------|--------|
| 启动耗时 | +50ms ~ +15s（一次性） | 0 |
| 玩家自建包 | **保住** | **丢失**（但旧目录还在，可手动拷） |
| 服务端包 | 保住，省流量 | 重新下载 |
| 失败风险 | 磁盘满 / 权限 → 部分迁移，留下半个目录树 | 无 |
| 实现复杂度 | 需要递归 move + 冲突处理 + 回滚 | 只需配置 override |

**结论：分三档处理，且默认"迁移用户包、不迁移服务端包"。**

理由：
1. **用户包**（`packs/<packId>/`，不含 `server/` 子目录）是玩家自己放进来的，**没有云端备份** —— 丢了就是丢了。必须迁。
2. **服务端包**（`packs/server/<packId>/`）全部可以重新下载（`AssetSyncService` 进服时 `requestMissing` 会自动补），迁它的唯一收益是省流量。而它恰好是体积大头。**不迁**。
3. **`packs/` 整体迁移失败时**（磁盘满 / 权限），走"配置 override"路径：把 `ToolsConfig` 的 `packsDirOverride` 指向旧目录，玩家照常能用。

```java
/**
 * 迁移时装包目录。
 *
 * <p><b>策略：只迁用户包，不迁服务端下发的包。</b>
 * <ul>
 *   <li>{@code packs/<packId>/} 是玩家自己放进来的，<b>没有云端备份</b>，丢了就是丢了 → 必须迁；</li>
 *   <li>{@code packs/server/<packId>/} 全部可以重新下载（{@code AssetSyncService.onJoin()}
 *       会调 {@code requestMissing} 自动补），且它是体积大头（可能几百 MB）→ 不迁；</li>
 *   <li>若用户包迁移失败（磁盘满 / 权限），退化成"配置 override 指向旧目录"——
 *       玩家照常能用，只是目录不在新位置。</li>
 * </ul>
 *
 * <p><b>为什么不整体 move {@code packs/}</b>：
 * <ol>
 *   <li>整体 move 会把服务端包一起搬，几百 MB 的 rename 在机械盘上要好几秒，
 *       而这部分数据完全可以重新下载；</li>
 *   <li>整体 move 失败时没有退路 —— 而分开处理时，用户包失败可以 override，
 *       服务端包失败无所谓（下次进服自动补）。</li>
 * </ol>
 */
private static void migratePacks(MigrationReport.Builder report) {
    Path legacyRoot = ToolsPaths.CONFIG_ROOT.resolve("vmfashion").resolve("packs");
    Path targetRoot = ToolsPaths.PACKS;

    if (!Files.isDirectory(legacyRoot)) {
        return;
    }
    if (Files.isDirectory(targetRoot) && hasAnyPackDirectory(targetRoot)) {
        report.skipped("packs/（目标已有包）");
        return;
    }

    // 只遍历第一层目录（用户包），跳过 server/ 子目录
    List<Path> userPacks = new ArrayList<>();
    try (DirectoryStream<Path> stream = Files.newDirectoryStream(legacyRoot)) {
        for (Path entry : stream) {
            if (!Files.isDirectory(entry)) {
                continue;
            }
            if ("server".equals(entry.getFileName().toString())) {
                continue;   // 服务端包不迁
            }
            userPacks.add(entry);
        }
    } catch (IOException e) {
        report.failed("packs/（枚举失败）", e);
        return;
    }

    if (userPacks.isEmpty()) {
        report.skipped("packs/（无用户包）");
        return;
    }

    long moved = 0;
    long totalBytes = 0;
    for (Path pack : userPacks) {
        Path destination = targetRoot.resolve(pack.getFileName().toString());
        if (Files.exists(destination)) {
            // 目标已有同名包：不覆盖（可能是玩家在新位置又装了一份更新的）
            continue;
        }
        try {
            Files.createDirectories(targetRoot);
            totalBytes += directorySize(pack);
            moveDirectory(pack, destination);
            moved++;
        } catch (IOException e) {
            // 单个包失败不影响其它包；全部失败时走下面的 override 兜底
            report.failed("packs/" + pack.getFileName(), e);
        }
    }

    if (moved > 0) {
        report.migrated(String.format("packs/（%d 个用户包，%.1f MB；服务端包未迁移，将自动重新下载）",
                moved, totalBytes / 1024.0 / 1024.0));
    }

    // 全部失败 → 配置 override 指向旧目录（玩家照常能用）
    if (moved == 0 && !userPacks.isEmpty()) {
        report.warn("用户包迁移全部失败，已切换为「使用旧目录」模式（config.json 的 packsDirOverride）");
        PENDING_PACKS_OVERRIDE = legacyRoot.toAbsolutePath().toString();
    }
}

/** 递归移动目录（优先 ATOMIC_MOVE，跨文件系统退化成 copy + delete）。 */
private static void moveDirectory(Path source, Path destination) throws IOException {
    try {
        Files.move(source, destination, StandardCopyOption.ATOMIC_MOVE);
        return;
    } catch (AtomicMoveNotSupportedException | IOException atomicFailed) {
        // 跨文件系统 / 目标已存在：逐文件复制
    }
    try (Stream<Path> walk = Files.walk(source)) {
        for (Path path : walk.toList()) {
            Path relative = source.relativize(path);
            Path target = destination.resolve(relative);
            if (Files.isDirectory(path)) {
                Files.createDirectories(target);
            } else {
                Files.createDirectories(target.getParent());
                Files.copy(path, target, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }
    // 复制成功后再删源（顺序不能反：先删就丢了唯一副本）
    deleteRecursively(source);
}

/** 目录总大小（估算用，失败返回 0）。 */
private static long directorySize(Path directory) {
    try (Stream<Path> walk = Files.walk(directory)) {
        return walk.filter(Files::isRegularFile).mapToLong(path -> {
            try {
                return Files.size(path);
            } catch (IOException e) {
                return 0L;
            }
        }).sum();
    } catch (IOException e) {
        return 0L;
    }
}
```

对应地在 `FashionSettings` 加一个字段（**内部字段，不进设置界面**）：

```java
/**
 * 时装包目录覆盖（迁移失败时的兜底）。
 *
 * <p>留空 = 用默认的 {@code config/toolsmod/packs}。
 * 非空时 {@code PackLoader.packsDir()} 返回这个路径。
 *
 * <p><b>为什么不暴露到设置界面</b>：这是迁移兜底用的，正常玩家永远不该改。
 * 放在 JSON 里是为了让高级玩家/技术支持能手动救急。
 */
private String packsDirOverride = "";

public String getPacksDirOverride() {
    return packsDirOverride == null ? "" : packsDirOverride.trim();
}

public void setPacksDirOverride(String packsDirOverride) {
    this.packsDirOverride = packsDirOverride == null ? "" : packsDirOverride.trim();
}
```

`PackLoader.packsDir()` 改成：

```java
/** 时装包根目录（支持迁移兜底 override）。 */
public static Path packsDir() {
    ToolsConfig config = ToolsClient.getInstance() == null ? null : ToolsClient.getInstance().getConfig();
    if (config != null) {
        String override = config.getFashion().getPacksDirOverride();
        if (!override.isBlank()) {
            try {
                return Path.of(override);
            } catch (Exception ignored) {
                // 路径非法（含非法字符）：退回默认目录
            }
        }
    }
    return ToolsPaths.PACKS;
}
```

### 4.7 迁移失败回滚策略

| 失败场景 | 已完成的步骤 | 回滚动作 | 玩家状态 |
|---------|------------|---------|---------|
| 步骤 1（配置）失败 | 无 | 无（旧文件未动） | 配置回默认值，其余数据完好 |
| 步骤 2（路径点）失败 | 1 | **不删旧 `waypoints.json`**（用 copy 而非 move 的原因） | 新目录无路径点，但旧文件可手动拷 |
| 步骤 4~6（`move` 类）中途失败 | 1~3 | 已 move 的文件**不回滚**（回滚要再 move 一次，二次失败风险更高） | 部分文件在新目录、部分在旧目录 —— 都能用，因为每个域只读自己的文件 |
| 步骤 7（session）失败 | 1~6 | 不删旧文件（`move` 失败时源还在） | 需重新登录 |
| 步骤 8（packs）部分失败 | 1~7 | 单包失败跳过，全部失败走 `packsDirOverride` | 部分包可用 |
| **整个 `DataMigration.run()` 抛异常** | 不定 | 什么都不做（异常向上抛到 `ToolsBootstrap.migrateData()` 的 catch） | 数据全在旧目录，模组用默认配置运行 |

**为什么"已 move 的文件不回滚"？**

回滚意味着把文件再 move 回旧位置。如果第一次 move 成功、第二次 move 失败，就会**留下两份不完整的数据**，比"文件分散在两个目录"更糟。而且每个功能域只读自己那一个路径（路径点只读 `waypoints.json`、时装只读 `loadout.json`），文件分散不影响功能。

这个"不回滚"的决策要写进日志，让技术支持能判断玩家的状态：

```java
if (report.hasFailures()) {
    ToolsClient.LOGGER.warn("数据迁移有 {} 项失败（不回滚，已迁移的文件保持在新目录）: {}",
            report.failureCount(), report.failureSummary());
    ToolsClient.LOGGER.warn("旧数据仍在 config/vmtools 与 config/vmfashion，可手动拷贝");
}
```

### 4.8 `MigrationReport`：让迁移过程可观测

```java
package com.venus.tools.common.migrate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 数据迁移结果（供日志 / 诊断命令 / 首次进服提示使用）。
 *
 * <p><b>为什么需要这个类</b>：迁移是"一次性、不可重放、玩家无感"的操作。
 * 如果失败了只打一行 error，技术支持无法判断玩家到底缺了什么数据。
 * 有了结构化报告，{@code /vmtools diag} 能直接输出"哪些迁成功、哪些跳过、哪些失败"。
 */
public final class MigrationReport {

    /** 单条迁移记录。 */
    public record Entry(String item, Outcome outcome, String detail) {
    }

    /** 迁移结果类型。 */
    public enum Outcome {
        /** 成功迁移。 */
        MIGRATED,
        /** 目标已存在，跳过。 */
        SKIPPED,
        /** 源不存在，无需迁移。 */
        ABSENT,
        /** 迁移失败。 */
        FAILED
    }

    private final List<Entry> entries = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();

    public void migrated(String item) {
        entries.add(new Entry(item, Outcome.MIGRATED, ""));
    }

    public void migrated(String item, String detail) {
        entries.add(new Entry(item, Outcome.MIGRATED, detail));
    }

    public void skipped(String item) {
        entries.add(new Entry(item, Outcome.SKIPPED, ""));
    }

    public void absent(String item) {
        entries.add(new Entry(item, Outcome.ABSENT, ""));
    }

    public void failed(String item, Throwable error) {
        String detail = error == null ? "" : error.toString();
        entries.add(new Entry(item, Outcome.FAILED, detail));
    }

    public void warn(String message) {
        warnings.add(message);
    }

    public List<Entry> entries() {
        return Collections.unmodifiableList(entries);
    }

    public List<String> warnings() {
        return Collections.unmodifiableList(warnings);
    }

    public boolean hasChanges() {
        return entries.stream().anyMatch(e -> e.outcome() == Outcome.MIGRATED);
    }

    public boolean hasFailures() {
        return entries.stream().anyMatch(e -> e.outcome() == Outcome.FAILED);
    }

    public long failureCount() {
        return entries.stream().filter(e -> e.outcome() == Outcome.FAILED).count();
    }

    public String failureSummary() {
        return entries.stream()
                .filter(e -> e.outcome() == Outcome.FAILED)
                .map(Entry::item)
                .reduce((a, b) -> a + ", " + b)
                .orElse("");
    }

    /** 一行摘要（日志用）。 */
    public String summary() {
        long migrated = entries.stream().filter(e -> e.outcome() == Outcome.MIGRATED).count();
        long skipped = entries.stream().filter(e -> e.outcome() == Outcome.SKIPPED).count();
        long failed = entries.stream().filter(e -> e.outcome() == Outcome.FAILED).count();
        return String.format("迁移 %d 项 / 跳过 %d 项 / 失败 %d 项", migrated, skipped, failed);
    }

    /** 多行详情（诊断命令用）。 */
    public String describe() {
        StringBuilder builder = new StringBuilder();
        for (Entry entry : entries) {
            if (entry.outcome() == Outcome.ABSENT) {
                continue;
            }
            builder.append('[').append(entry.outcome()).append("] ").append(entry.item());
            if (!entry.detail().isBlank()) {
                builder.append(" —— ").append(entry.detail());
            }
            builder.append('\n');
        }
        for (String warning : warnings) {
            builder.append("[WARN] ").append(warning).append('\n');
        }
        return builder.toString();
    }
}
```

### 4.9 `DataMigration.run()` 主流程

```java
package com.venus.tools.common.migrate;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.ConfigMigrator;
import com.venus.tools.common.path.ToolsPaths;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * 数据目录迁移：{@code config/{vmtools,vmfashion,vmping}} → {@code config/toolsmod}。
 *
 * <p><b>幂等粒度是"每个文件"，不是"整个目录"</b>：每项单独判断目标是否存在。
 * 这样部分失败后下次启动只补做失败的那几项，而不会重搬已完成的。
 *
 * <p><b>必须在任何 {@code load()} 之前运行</b>（见 {@code ToolsBootstrap.migrateData()}）：
 * 否则 {@code WaypointManager} 会先在新路径创建默认分组，
 * 迁移时就分不清"新数据"和"旧数据"。
 */
public final class DataMigration {

    /** 用户包迁移全部失败时的兜底路径（由 {@code migratePacks} 设置，之后写入配置）。 */
    private static volatile String pendingPacksOverride;

    private DataMigration() {
    }

    /**
     * 执行全部迁移。本方法幂等，重复调用只在第一次真正搬文件。
     *
     * @return 迁移报告（永不为 {@code null}）
     */
    public static synchronized MigrationReport run() {
        MigrationReport.Builder report = new MigrationReport.Builder();

        // ── 步骤 1：配置（交给 ConfigMigrator，它有自己的三条铁律）──
        try {
            if (ConfigMigrator.migrateIfNeeded()) {
                report.migrated("config.json（从旧配置迁移）");
            } else {
                report.skipped("config.json");
            }
        } catch (Throwable t) {
            report.failed("config.json", t);
        }

        // ── 步骤 2/3：路径点（copy，保留旧副本）──
        copyFile(ToolsPaths.CONFIG_ROOT.resolve("vmtools").resolve("waypoints.json"),
                ToolsPaths.WAYPOINTS, "waypoints.json", report);
        copyFile(ToolsPaths.CONFIG_ROOT.resolve("vmtools").resolve("waypoints.backup.json"),
                ToolsPaths.WAYPOINTS_BACKUP, "waypoints.backup.json", report);

        // ── 步骤 4：逃逸 / 血量 / 窗口状态（move，重建成本低）──
        moveFile(ToolsPaths.CONFIG_ROOT.resolve("vmtools").resolve("auto_escape.json"),
                ToolsPaths.AUTO_ESCAPE, "auto_escape.json", report);
        moveFile(ToolsPaths.CONFIG_ROOT.resolve("vmtools").resolve("health_monitor.json"),
                ToolsPaths.HEALTH_MONITOR, "health_monitor.json", report);
        moveFile(ToolsPaths.CONFIG_ROOT.resolve("vmtools").resolve("tool_windows.json"),
                ToolsPaths.TOOL_WINDOWS, "tool_windows.json", report);

        // ── 步骤 5：UI 状态（两个来源合并）──
        migrateUiState(report);

        // ── 步骤 6：穿戴 / 衣柜 / 信任公钥 ──
        moveFile(ToolsPaths.CONFIG_ROOT.resolve("vmfashion").resolve("loadout.json"),
                ToolsPaths.LOADOUT, "loadout.json", report);
        moveFile(ToolsPaths.CONFIG_ROOT.resolve("vmfashion").resolve("wardrobe.json"),
                ToolsPaths.WARDROBE, "wardrobe.json", report);
        moveFile(ToolsPaths.CONFIG_ROOT.resolve("vmfashion").resolve("trusted_keys.json"),
                ToolsPaths.TRUSTED_KEYS, "trusted_keys.json", report);

        // ── 步骤 7：认证 token（move + 收紧权限）──
        migrateSession(report);

        // ── 步骤 8：时装包（只迁用户包）──
        migratePacks(report);

        // ── 步骤 9：不迁移（缓存 / 诊断 / 导出 / 备份，可重建或玩家自取）──
        report.absent("cache/ diag/ exports/ backups/（不迁移：可重建或玩家自取）");

        // 兜底：用户包迁移失败时，把 override 写进配置（配置此时已可读）
        if (pendingPacksOverride != null) {
            try {
                com.venus.tools.common.config.ToolsConfig config =
                        com.venus.tools.common.config.ToolsConfig.load();
                config.getFashion().setPacksDirOverride(pendingPacksOverride);
                config.save();
                report.warn("已把 packsDirOverride 写入配置：" + pendingPacksOverride);
            } catch (Throwable t) {
                report.failed("写入 packsDirOverride", t);
            }
            pendingPacksOverride = null;
        }

        return report.build();
    }

    // ==================== 通用搬运 ====================

    /**
     * 复制文件（保留源文件）。
     *
     * <p>用于玩家核心数据：复制成本只有几 KB，但"源还在"意味着迁移出问题时能手动捞回。
     */
    private static void copyFile(Path source, Path target, String label,
                                 MigrationReport.Builder report) {
        if (!Files.isRegularFile(source)) {
            report.absent(label);
            return;
        }
        if (Files.exists(target)) {
            report.skipped(label + "（目标已存在）");
            return;
        }
        try {
            Files.createDirectories(target.getParent());
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
            report.migrated(label);
        } catch (IOException e) {
            report.failed(label, e);
        }
    }

    /**
     * 移动文件（删除源）。
     *
     * <p>用于重建成本低的配置：move 更干净，不会在旧目录留残骸。
     */
    private static void moveFile(Path source, Path target, String label,
                                 MigrationReport.Builder report) {
        if (!Files.isRegularFile(source)) {
            report.absent(label);
            return;
        }
        if (Files.exists(target)) {
            report.skipped(label + "（目标已存在）");
            return;
        }
        try {
            Files.createDirectories(target.getParent());
            try {
                Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicFailed) {
                // 跨文件系统：退化成 copy + delete
                Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
                Files.deleteIfExists(source);
            }
            report.migrated(label);
        } catch (IOException e) {
            report.failed(label, e);
        }
    }

    // ==================== 具体迁移方法 ====================
    // migrateUiState / migrateSession / migratePacks / moveDirectory / directorySize
    // 的实现见 §4.4 / §4.5 / §4.6（此处不重复）。
}
```

> `MigrationReport.Builder` 是内部构造器（`report.build()`），提供 `migrated/skipped/absent/failed/warn`
> 五个方法并累积到 `MigrationReport`。为篇幅计不重复贴出，实现与 `MigrationReport` 的公开方法一一对应。

### 4.10 迁移的可观测性：`/vmtools diag`

迁移报告要能被玩家/技术支持取出来。在 `ToolsCommand` 里加一个子命令：

```java
/**
 * {@code /vmtools diag} —— 输出诊断信息（配置路径、数据文件、迁移报告、同步状态）。
 *
 * <p>玩家报"数据丢了"时，让他跑这个命令把聊天栏截图发过来，
 * 就能看出是"迁移失败"还是"文件真的不存在"。
 */
private static int diag(CommandContext<FabricClientCommandSource> context) {
    var source = context.getSource();
    source.sendFeedback(Component.literal("—— Venus Mc Tools 诊断 ——"));

    // 路径
    source.sendFeedback(Component.literal("配置根: " + ToolsPaths.ROOT));
    source.sendFeedback(Component.literal("配置版本: " + currentConfigVersion()));
    source.sendFeedback(Component.literal("模组版本: " + ToolsClient.version()));

    // 数据文件存在性
    for (var entry : dataFileStatus()) {
        source.sendFeedback(Component.literal(entry));
    }

    // 迁移标记
    Path marker = ToolsPaths.MIGRATION_MARKER;
    if (Files.exists(marker)) {
        try {
            source.sendFeedback(Component.literal("迁移标记: " + Files.readString(marker)));
        } catch (IOException e) {
            source.sendFeedback(Component.literal("迁移标记: 读取失败 " + e));
        }
    } else {
        source.sendFeedback(Component.literal("迁移标记: 无（未发生过迁移）"));
    }
    return 1;
}
```

---

## 5. fabric.mod.json

### 5.1 mod id 取什么

候选 4 个：

| 候选 | 优点 | 缺点 | 判定 |
|------|------|------|------|
| `vmtools` | 与"Venus Mc Tools"名一致；VMTools 是主体（5.0 的版本号语义来自 4.x）；老 vmtools 玩家的 Mod Menu 配置入口不失效 | 老 vmfashion 玩家会看到"vmfashion 消失了、多了个 vmtools" | **✅ 采用** |
| `vmfashion` | 代码量占比最大（client 105 类 vs VMTools 的 29 类）；老 vmfashion 玩家无感 | 名字与"Tools"不符；路径点玩家看到"Fashion" | ❌ |
| `toolsmod` | 与产品名最直白对应 | **两边玩家都无感** —— 是一个全新 id，Mod Menu 里旧模组的配置入口全部失效 | ❌ |
| `venus_tools` | 命名空间更"官方" | 同 `toolsmod` | ❌ |

**为什么 mod id 变更的影响没有想象中大（这是本题的关键判断）：**

任务描述里担心"mod id 变更会丢失 Mod Menu 配置入口和旧数据关联"。逐条核实：

| 担心 | 实际情况 | 影响 |
|------|---------|------|
| Mod Menu 配置入口丢失 | Mod Menu 的"配置"按钮来自 `fabric.mod.json` 的 `modmenu` entrypoint，**按 mod id 索引**。改 id 后新 id 有自己的 entrypoint，按钮正常显示 | **无影响** —— 玩家只是要在列表里找新名字 |
| 旧数据关联丢失 | 三份代码里**没有任何一处**用 mod id 拼磁盘路径。所有路径都是 `FabricLoader.getConfigDir().resolve("<字面量>")`，字面量是 `"vmtools"` / `"vmfashion"` / `"vmping"` | **无影响** —— 数据关联由 §4 的目录迁移解决 |
| Fabric 的 mod 级配置（cloth-config 等） | 本项目**没用**任何 config lib（自己写 Gson） | **无影响** |
| 玩家的 `options.txt` 键位绑定 | 键位绑定按**翻译键**（`key.vmtools.waypoints` 等）索引，不按 mod id | **无影响**（见 §6.3） |
| 服务端 mod 列表 | 纯客户端模组（`environment: "client"`），不进服务端 | **无影响** |
| 其它模组的 `isModLoaded("vmfashion")` 判断 | **有影响**：`PingService.standaloneVmpingInstalled()` 用 `isModLoaded("vmping")` 检测独立版；如果有第三方模组检测 `vmfashion`，会失效 | 小概率，需在 CHANGELOG 说明 |

**结论：mod id 变更的真实成本只有"玩家要在 Mod Menu 里找新名字"和"第三方模组兼容判断"。** 这远低于任务描述里担心的程度。

> 📌 **命名决策已定案（三份文档已统一）**
>
> | 维度 | 定案值 | 说明 |
> |---|---|---|
> | mod id | **`vmtools`** | 版本号语义（5.0 承接 4.1.0）+ 保住老玩家认知 |
> | 包根 | **`com.venus.tools`** | 与三个旧包名都不冲突 |
> | `assets/` 命名空间 | **`assets/vmtools/`** | **必须等于 mod id** |
> | mixins 文件名 | **`vmtools.mixins.json`** | 跟随 mod id |
> | 配置目录 | **`config/toolsmod/`** | 见下方说明 |
> | 按键翻译键 | **保持原样不改** | `key.vmtools.waypoints` 等，见 §6.3 |
>
> ⚠️ **配置目录 `config/toolsmod/` 与 mod id `vmtools` 不同名，这是刻意的**：
> 旧的配置目录是 `config/vmtools/`。如果新目录也叫 `config/vmtools/`，那么"迁移"就变成
> "把文件从一个位置搬到它自己"，无法用"目标是否存在"做幂等判断，也无法在失败时保留旧数据。
> 用 `config/toolsmod/` 做新根，旧 `config/vmtools/` 原样留作迁移源与回退点，语义清晰。
>
> ~~本文档曾建议按 2:1 优先级统一 02 文档的 `com.venus.tools` / `toolsmod` 命名 —— 该工作已完成。~~

选 `vmtools` 而不是 `toolsmod` 的真正理由是**版本号语义**：5.0 的"5"来自 VMTools 的 4.1.0 之后（VMFashion 才 2.0.1，VMPing 0.1.0）。如果叫 `toolsmod`，玩家会问"我的 vmtools 4.1 去哪了、这个 toolsmod 5.0 是什么"。

### 5.2 完整 `fabric.mod.json`

```json
{
  "schemaVersion": 1,
  "id": "vmtools",
  "version": "${version}",
  "name": "Venus Mc Tools",
  "description": "一站式客户端工具箱：路径点管理与快速传送、自动逃逸、血量监控、3D 时装渲染与云端同步、标点轮盘。全部纯客户端运行，服务器不需要装任何东西。",
  "authors": [
    "Venus"
  ],
  "contributors": [],
  "contact": {
    "homepage": "https://github.com/venuyu045/VMTools-mod",
    "sources": "https://github.com/venuyu045/VMTools-mod",
    "issues": "https://github.com/venuyu045/VMTools-mod/issues"
  },
  "license": "MIT",
  "icon": "assets/vmtools/icon.png",
  "environment": "client",
  "entrypoints": {
    "client": [
      "com.venus.tools.ToolsClient"
    ],
    "modmenu": [
      "com.venus.tools.common.integration.ModMenuIntegration"
    ]
  },
  "mixins": [
    "vmtools.mixins.json"
  ],
  "accessWidener": "vmtools.accesswidener",
  "suggests": {
    "modmenu": ">=21.0.0"
  },
  "depends": {
    "fabricloader": ">=0.20.1",
    "minecraft": "~26.3",
    "java": ">=25",
    "fabric-api": ">=0.165.0",
    "geckolib": ">=5.5.7"
  }
}
```

逐字段论证：

| 字段 | 取值 | 论证 |
|------|------|------|
| `id` | `vmtools` | §5.1 |
| `version` | `${version}` | Loom 的 `processResources` 展开 `gradle.properties` 的 `mod_version`（三份 `build.gradle` 都这么配） |
| `name` | `Venus Mc Tools` | 与原 VMTools 一致；**不加 "5.0"** —— 版本号由 `version` 字段承载，塞进 name 会让 Mod Menu 里显示 "Venus Mc Tools 5.0 5.0.0" |
| `description` | 重写 | 原 VMTools 的 description 只提路径点；合并后要覆盖 4 个功能域。**这是玩家在 Mod Menu 里唯一能看到的说明** |
| `icon` | `assets/vmtools/icon.png` | §5.5 |
| `environment` | `client` | 三份都是 client |
| `entrypoints.client` | 一个 | §2 |
| `entrypoints.modmenu` | 一个 | §1.2 ⑫ |
| `mixins` | `vmtools.mixins.json`（单份） | §5.4 |
| `accessWidener` | `vmtools.accesswidener` | **新增**：Fashion 的 mixin 里对 `AvatarRenderState` 加了 `@Unique` 字段，若需要直接访问原版私有字段就得 AW。落地时若不需要可删（现有 13 个 mixin 全部用 `@Shadow`/`@Inject`，检查后确认**不需要 AW**，此项应删除） |
| `suggests` | `modmenu >= 21.0.0` | 沿用 VMFashion / VMPing 的写法 |
| `depends.geckolib` | `>= 5.5.7` | §5.6 —— 这是**最大的破坏性变更** |

> ⚠️ **落地时删掉 `accessWidener` 字段**：核对现有 15 个 mixin 全部使用 `@Shadow` / `@Inject` / `@Unique`，
> 没有需要直接访问原版私有成员的地方。这里保留是为了提醒"如果新 mixin 需要 AW，字段名约定是 `vmtools.accesswidener`"。

### 5.3 entrypoints 的依赖隔离要求

`modmenu` entrypoint 的类**只能**引用 Mod Menu API + Minecraft 类。这是硬约束，因为：

- Mod Menu 是 `compileOnly` 依赖，不打进 jar；
- 玩家没装 Mod Menu 时，Fabric 不会加载 `modmenu` entrypoint 指向的类 —— 但如果**主入口静态引用**了那个类，JVM 在加载主入口时就会尝试解析它 → `NoClassDefFoundError`。

现有两份实现都遵守了这个约束（`ModMenuIntegration` 只 import `ConfigScreenFactory` / `ModMenuApi` / `Screen` / `SettingsScreen`）。
合并后要保持：`ModMenuIntegration` 的 import 列表里**不能出现** `ToolsClient`（虽然 `ToolsClient` 在 jar 里，但这是个"坏味道"信号 —— 一旦有人加了 `ToolsClient.LOGGER` 就会引入对主入口的静态依赖）。

### 5.4 mixins 清单合并

三份 mixins.json 现状（**注意工作区与 git HEAD 不一致，见下方警告**）：

| 文件 | `injectors.defaultRequire`（工作区） | `defaultRequire`（git HEAD） | mixin 数 | 清单 |
|------|-----------------------------------|---------------------------|---------:|------|
| `vmtools.mixins.json` | **1** | 1（一致） | 1 | `LocalPlayerMixin` |
| `vmfashion.mixins.json` | **0** | **1**（⚠️ 不一致） | 15 | 13 个渲染 + `ping.GameRendererMixin` + `ping.MinecraftPickBlockMixin` |
| `vmping.mixins.json` | **1** | 1（一致） | 2 | `MinecraftPickBlockMixin` + `GameRendererMixin`（**被 vmfashion 完全覆盖**） |

> ⚠️ **实测更正（影响裁决依据）**：`vmfashion.mixins.json` 工作区里的 `"defaultRequire": 0` 是**未提交的本地改动**。
> 复现：
> ```text
> $ git -C VMFashion-mod log --oneline -- src/main/resources/vmfashion.mixins.json
> 5a638e9 fix(ping): 发布前独立审查修复（…）
> 4680741 feat(ping): v2.0 合订版 —— VMPing 标点功能并入时装模组
> …
> $ for c in 5a638e9 4680741 1aa5884 c91da81 344c367; do
>     git -C VMFashion-mod show $c:src/main/resources/vmfashion.mixins.json | grep -o '"defaultRequire": *[0-9]'
>   done
> "defaultRequire": 1   ← 全部 5 个历史提交都是 1
> $ git -C VMFashion-mod diff HEAD -- src/main/resources/vmfashion.mixins.json
> -    "defaultRequire": 1
> +    "defaultRequire": 0
> ```
> **含义**：VMFashion 发布出去的 2.0.1 jar 里 `defaultRequire` 是 **1**（严格），
> 工作区改成 0 是某次本地实验/调试。合并基线必须明确取哪个 —— 见 §5.4.1。

**关键差异：`defaultRequire` 是 1 还是 0。**

- `1` = 每个 `@Inject` 必须至少命中一次，否则**启动崩溃**（"Mixin apply failed"）。
- `0` = 允许不命中（静默跳过）。

**裁决：`defaultRequire: 0`，但在每个"关键" mixin 上单独写 `require = 1`。**

这样兼顾：
- 渲染类 mixin（13 个）不命中时只是"时装不显示"，不该崩；
- `LocalPlayerMixin`（冻结移动包，功能正确性依赖它）不命中时必须崩 —— 因为静默失效会让玩家"传送被取消但不知道为什么"；
- `ping/GameRendererMixin` 不命中时标点不显示，属于降级，不该崩（但它一旦失效玩家会明显感知）；
- `ping/MinecraftPickBlockMixin` 不命中时只是"标点顺带选取方块"，不该崩。

#### 5.4.1 与历史行为的分歧必须显式决策

VMFashion 2.0.1 **实际发布**的 jar 用 `defaultRequire: 1`（严格）。改成 `0` 是本地未提交改动，
所以合并时不是"继承现状"，而是**改变已发布行为**。三个选项：

| 选项 | 后果 | 建议 |
|------|------|------|
| A. 保持 `1`（与已发布一致） | MC 小版本更新导致任一渲染 mixin 不命中 → 玩家**直接起不来**。13 个渲染 mixin 的目标方法（`ArmorLayer#submit` / `CapeLayer#submit` / `PlayerModelMixin` 等）在 26.x 每次小版本都可能变 | ❌ 不推荐 |
| B. 改 `0` + 关键 mixin 单独 `require=1` | 时装渲染失效时降级为"不显示时装"，路径点/标点/逃逸照常工作 | **✅ 推荐** |
| C. 全部保持 `1` 但给每个 `@Inject` 加 `require = 0` | 等价于 B，但改动点分散在 16 个文件 | ❌ 不如 B 集中 |

**选 B，理由**：合并后模组承载 4 个功能域，让"时装渲染 mixin 失效"拖垮整个客户端（连路径点都用不了）是不可接受的。
而"时装不显示"是可接受的降级 —— 玩家会报 bug，但游戏能玩。

**代价与补偿**：`defaultRequire: 0` 意味着静默失效。补偿见下方"`defaultRequire: 0` 的风险与补偿"。

```json
{
  "required": true,
  "package": "com.venus.tools.mixin",
  "compatibilityLevel": "JAVA_25",
  "client": [
    "LocalPlayerMixin",
    "fashion.ArmorLayerMixin",
    "fashion.AvatarRenderStateMixin",
    "fashion.AvatarRendererMixin",
    "fashion.CapeLayerMixin",
    "fashion.CustomHeadLayerMixin",
    "fashion.Deadmau5EarsLayerMixin",
    "fashion.FirstPersonArmMixin",
    "fashion.ParrotOnShoulderLayerMixin",
    "fashion.PlayerItemInHandLayerMixin",
    "fashion.PlayerModelMixin",
    "fashion.SpinAttackEffectLayerMixin",
    "fashion.StuckInBodyLayerMixin",
    "fashion.WingsLayerMixin",
    "ping.GameRendererMixin",
    "ping.MinecraftPickBlockMixin"
  ],
  "injectors": {
    "defaultRequire": 0
  }
}
```

**`defaultRequire: 0` 的风险与补偿**：静默失效意味着"功能坏了但没人知道"。补偿措施是在每个 mixin 的静态初始化块里打一条 debug 日志（VMTools 的 `LocalPlayerMixin` 已经这么做了）：

```java
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {

    private static final Logger LOGGER = LoggerFactory.getLogger("VMTools/Freeze");

    /**
     * 类加载时打印验证信息，确认 Mixin 被 Fabric Loader 注入。
     *
     * <p><b>为什么需要这条日志</b>：本 mixin 用 {@code require = 1}（见 mixins.json），
     * 但整个文件的 {@code defaultRequire} 是 0。如果将来有人把它挪到别的包 / 改了方法签名，
     * 静默失效会让"冻结移动包"完全不工作，而玩家只会看到"传送被取消了"。
     */
    static {
        LOGGER.debug("LocalPlayerMixin loaded - freeze movement system active");
    }

    @Inject(method = "sendPosition", at = @At("HEAD"), cancellable = true, require = 1)
    private void tools$onSendPosition(CallbackInfo ci) {
        if (FreezeManager.isActive()) {
            ci.cancel();
        }
    }
}
```

**mixin 数从 1+15+2=18 降到 16**：VMPing 的 2 个被 VMFashion 的 `ping.*` 完全覆盖（§1.4 已 diff 证明 —— `GameRendererMixin` 逻辑相同、`MinecraftPickBlockMixin` Fashion 版更正确）。

### 5.5 icon 取哪个

三份 icon 都是 128×128 PNG：

| 来源 | 字节数 | 视觉 |
|------|-------:|------|
| `vmtools/icon.png` | 522 | 深紫底 + 顶部紫色横条 + 三个灰色路径节点（两点一线）+ 底部灰色横条 —— **"路径/节点"语义明确** |
| `vmfashion/icon.png` | 913 | 深紫底 + 紫色三角山形 + 绿点 —— "时装/翅膀"语义 |
| `vmping/icon.png` | 2425 | （未被采用） |

**裁决：用 `assets/vmtools/icon.png`。**

理由：
1. 与 mod id `vmtools` 一致（`icon` 路径必须与 id 命名空间对齐）。
2. 三个节点 + 连线的图形在 128px 下辨识度最高（另外两个是纯色块）。
3. 522 字节是最小的，PNG 压缩率最高说明色块简单 —— 小尺寸下不会糊。

**代价**：图标只表达"路径点"，不表达"时装"和"标点"。5.0 的理想方案是重做一个含三元素的新图标，但那需要美术资源。本文档的建议：**5.0 先用 vmtools 的，5.1 换新图标**（图标改动不影响任何数据，风险为零）。

### 5.6 GeckoLib 变必装：影响分析与缓解

**这是整个合并里最需要拍板的决策。**

#### 事实

| 事实 | 证据 |
|------|------|
| GeckoLib 只在 4 个文件里被引用 | `grep -rln "com.geckolib"` → `CosmeticAssets` / `EmissiveMask` / `AnimationFrame` / `GeoModelRenderer` |
| 但引用点**暴露在 public API 上** | `CosmeticAssets.Entry` 是 `public record Entry(BakedGeoModel model, ...)` —— `BakedGeoModel` 是 GeckoLib 类型 |
| 调用面覆盖整个渲染层 | `CosmeticRenderDispatcher` / `FirstPersonRenderer` / `EmissiveMask` / `AnimationCache` / `WardrobeScreen` / `FashionCommand` / `DiagExporter` 共 12 处 `CosmeticAssets.Entry` 用法 |
| GeckoLib 版本 | `5.5.7`（`gradle.properties` 的 `geckolib_version`） |
| 引入方式 | `implementation "maven.modrinth:geckolib:5.5.7"`（Modrinth Maven） |

#### 三个选项

| 选项 | 做法 | 工作量 | 玩家影响 | 判定 |
|------|------|-------:|---------|------|
| A. GeckoLib 进 `depends` | 保持现状，声明硬依赖 | **0** | 只想用路径点的玩家被迫多装一个渲染引擎（GeckoLib 5.5.7 jar 约 1.5MB） | **✅ 采用** |
| B. GeckoLib 进 `suggests` + 运行时降级 | 把 4 个类的所有 GeckoLib 类型抽象成接口，运行时用 `Class.forName` 探测 | **大**：要重构 `CosmeticAssets.Entry` 的 record 组件类型、`EmissiveMask` 的 `Set<GeoQuad>`、`GeoModelRenderer` 的 8 处骨骼遍历 —— 约 400~600 行改动 + 无法静态类型检查 | 不装 GeckoLib 时"时装功能不可用"，但衣柜界面还在（空列表） | ❌ |
| C. 拆成两个 jar（tools-core / tools-fashion） | 一个仓库出两个 jar | **中** | 玩家要装两个 jar；与"合并成单一模组"的目标矛盾 | ❌ |

**选 A**，理由：

1. **选项 B 的成本被低估了**。`BakedGeoModel` 不是"一个可以包一层的类型"，它是 GeckoLib 的烘焙产物，`GeoModelRenderer` 需要遍历 `GeoBone[]` → `CuboidGeoBone.cubes` → `GeoQuad[]` 并读每个 quad 的顶点。抽象它意味着要定义一套并行的"几何中间表示"并在每次烘焙后转换 —— 这会带来每件时装一份的额外对象分配，而渲染层的设计目标是"稳态零分配"（源码注释明写）。**为了省玩家 1.5MB 而破坏渲染性能，不值。**
2. **GeckoLib 是 Minecraft 客户端 mod 生态里最普及的依赖之一**（大量模组用它渲染实体）。一个玩家如果装了任何使用 GeckoLib 的模组，就已经有了这个依赖。
3. **`depends` 会在启动时给出清晰的错误提示**：Fabric Loader 会显示"缺少依赖 geckolib >= 5.5.7"，玩家知道该装什么。而选项 B 的"静默降级"会让玩家以为"时装功能是坏的"。

#### 缓解措施（必须做）

1. **CHANGELOG 显著位置说明**："5.0 起需要 GeckoLib 5.5.7+，请从 Modrinth 下载"。
2. **README 加"依赖"章节**，附 Modrinth 链接。
3. **首次启动检测**：虽然 `depends` 会在加载阶段拦截，但如果玩家用某些启动器绕过（如手动改 jar），在 `ToolsClient.onInitializeClient()` 里加一道软检测：

```java
/**
 * 检查 GeckoLib 是否可用。
 *
 * <p><b>为什么 {@code depends} 已经声明了还要检查</b>：
 * <ul>
 *   <li>部分启动器（尤其是一些整合包管理器）会"自动补依赖"或"忽略缺失依赖"，
 *       导致本模组在缺少 GeckoLib 的情况下被加载，然后在第一次渲染时
 *       抛 {@code NoClassDefFoundError}（那个堆栈玩家完全看不懂）；</li>
 *   <li>给出可操作的提示，比让玩家看 NoClassDefFoundError 好得多。</li>
 * </ul>
 *
 * <p>检测方式：{@code Class.forName} 而不是 {@code isModLoaded("geckolib")} ——
 * 后者只能证明"有个叫 geckolib 的模组"，不能证明"它的类真的能加载"（版本不匹配时类名可能变）。
 */
private static boolean geckolibAvailable() {
    try {
        Class.forName("com.geckolib.cache.model.BakedGeoModel", false,
                ToolsClient.class.getClassLoader());
        return true;
    } catch (Throwable t) {
        return false;
    }
}
```

在 `ToolsBootstrap.loadCosmetics()` 开头调用，不可用时：

```java
if (!geckolibAvailable()) {
    ToolsClient.LOGGER.error("未检测到 GeckoLib —— 时装功能将不可用。请安装 GeckoLib 5.5.7+");
    // 只跳过时装加载，路径点 / 标点 / 逃逸照常工作
    return;
}
```

> ⚠️ 注意：`Class.forName(..., false, ...)` 只加载类不初始化。如果 GeckoLib 真的缺失，
> `CosmeticAssets` 这个类在被首次引用时才会抛 `NoClassDefFoundError`，
> 所以**所有时装相关的调用点都要包 try/catch** —— 这在 `ToolsBootstrap` 里已经做了。

### 5.7 `suggests` 的完整清单

| 依赖 | 版本 | 声明位置 | 理由 |
|------|------|---------|------|
| `modmenu` | `>=21.0.0` | `suggests` | 只影响"有没有配置按钮"，不装也能玩 |
| `geckolib` | `>=5.5.7` | **`depends`** | 见 §5.6 |

**要不要 `suggests` 原来的 `vmping` / `vmfashion`？** 不要。因为：

1. `suggests` 的语义是"装了更好"，而装旧版 VMPing **会让功能坏掉**（重复注册 HUD 与中键，见 `PingService.standaloneVmpingInstalled()` 的警告）。
2. Fabric 有 `breaks` 字段可以声明"与某模组冲突"：

```json
"breaks": {
  "vmping": "*",
  "vmfashion": "*"
}
```

**但这个字段也不该用**，理由：
- `breaks` 会让 Fabric Loader **直接拒绝启动**，而玩家的实际情况可能是"忘了删旧 jar"—— 直接崩游戏比"提示移除"更糟。
- 现有 `PingService` 已经有更温和的处理：检测到独立 VMPing 时在聊天栏提示"建议移除"，功能仍然可用（只是 HUD 重复）。

**建议**：保持现状（不声明 `breaks`），依赖 `PingService` 的运行时检测 + CHANGELOG 说明"升级前请删除 vmfashion / vmping 的旧 jar"。

### 5.8 需要同步修改的其它资源

| 资源 | 改动 | 原因 |
|------|------|------|
| `assets/vmtools/lang/zh_cn.json` | 26 键 → 约 **313 键**（26 + 267 + 新增约 20；vmping 的 67 键全部丢弃） | 见 §6.6 的迁移策略与 §6.3 的"翻译键保持原样"原则 |
| `assets/vmtools/lang/en_us.json` | 同上 | — |
| `assets/vmtools/icon.png` | 沿用 | §5.5 |
| `assets/vmtools/official_pack/` | **新增**（从 `assets/vmfashion/official_pack/` 整体搬） | 内置时装包；`DefaultPackInstaller` 的 `BUNDLED` 常量要改路径 |
| `assets/vmtools/` 下的时装贴图/模型 | 无需改 | 时装包通过文件系统读，不走资源命名空间 |
| `vmtools.mixins.json` | 重写 | §5.4 |

`DefaultPackInstaller` 的改动：

```java
// 原：new BundledPack("assets/vmfashion/official_pack", "official")
// 改：
private static final List<BundledPack> BUNDLED = List.of(
        new BundledPack("assets/vmtools/official_pack", "official")
);
```

> 注意：内置包释放到 `packs/official/` 时，`pack.json` 里的作者字段是 `"VMFashion"`，
> 而 `DefaultPackInstaller` 用 `LEGACY_SAMPLE_AUTHOR = "VMFashion"` 来判断"这份是我们释放的"。
> **这个字段不能改成 "VMTools"** —— 否则老玩家本地已有的 `packs/official/` 会被判定成"玩家自建包"，
> 升级逻辑就失效了（`isBundledNewer` 不会覆盖它，官方包永远拿不到更新）。
> 建议：保留 `pack.json` 里的 `"VMFashion"`，只改资源路径。

---

## 6. 按键分类统一

### 6.1 现状

| 仓库 | Category ID | 翻译键 | 注册方式 | 默认键位 | 幂等 | 降级 |
|------|------------|--------|---------|---------|------|------|
| VMTools | `vmtools:main` | `key.category.vmtools.main` | `KeyMapping.Category.register(...)` **无 try/catch** | `M` 键 → 路径点 | 无 | **无** |
| VMFashion | `vmfashion:main` | `key.category.vmfashion.main` | `resolveCategory()` catch IAE → `new KeyMapping.Category(id)` | `K` 键 → 衣柜；**鼠标中键** → 标点轮盘 | `registered` 标志 | 有 |
| VMPing | `vmping:main` | `key.category.vmping.main` | 同 VMFashion | 鼠标中键 → 标点轮盘 | `registered` 标志 | 有 |

**默认键位无冲突**：M（键盘）vs K（键盘）vs 中键（鼠标）—— 三个互不重叠。这是好消息，合并后不需要改任何默认值。

**但 VMTools 的 `KeybindManager.register()` 有一个真隐患**：

```java
// VMTools 现状：无任何保护
public void register() {
    KeyMapping.Category vmtoolsCategory = KeyMapping.Category.register(
            Identifier.fromNamespaceAndPath("vmtools", "main"));   // ← 重复调用直接抛 IAE
    waypointKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(...));
    ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
}
```

`KeyMapping.Category.register(id)` 对同一 ID 重复调用会抛 `IllegalArgumentException`。触发场景：
1. 开发环境热重载（`onInitializeClient` 被调用两次）；
2. 未来如果有人在别处也调了 `Category.register("vmtools:main")`；
3. **合并后最现实的风险**：如果 §2 的初始化顺序被调整，或 `ToolsBootstrap` 被调用两次。

而 `onInitializeClient` 抛异常 = **客户端起不来**。Fashion/Ping 版的降级处理正是为此：

```java
private static KeyMapping.Category resolveCategory() {
    Identifier id = Identifier.fromNamespaceAndPath(VMFashionClient.MOD_ID, CATEGORY_PATH);
    try {
        return KeyMapping.Category.register(id);
    } catch (IllegalArgumentException alreadyRegistered) {
        return new KeyMapping.Category(id);
    }
}
```

**这段降级逻辑必须在合并后保留。**

### 6.2 一个 Category 还是多个？

三个候选：

| 方案 | 按键列表显示 | 优点 | 缺点 |
|------|------------|------|------|
| A. **一个 Category**（`key.category.vmtools.main` = "Venus Mc Tools"） | 3 个按键全在同一个分组下 | 玩家一眼看到全部快捷键；与"单一模组"的定位一致 | 分组内按键变多（3 个，还好） |
| B. 两个 Category（`main` + `fashion`） | 路径点在 main、时装+标点在 fashion | 分组更细 | **两个 Category 都要注册，重复注册风险翻倍**；玩家要找两次 |
| C. 三个 Category（保持现状） | 三个分组 | 零改动 | 与"合并成单一模组"矛盾；玩家在按键列表里看到三个"Venus"分组 |

**裁决：A，一个 Category。**

理由不只是"简单"：

1. **按键总数只有 3 个**。分组的意义是"当某个模组有 20 个按键时帮你找到它们"。3 个按键放一个分组完全不需要再分。
2. **每多一个 Category 就多一次 `Category.register` 调用** —— 而这是唯一会抛 IAE 的调用。方案 B/C 把"启动崩溃风险点"从 1 个变成 2/3 个。
3. **合并后 Category ID 用 `vmtools:main`**（不是 `toolsmod:main`）—— 与 §5.1 的 mod id 决策一致。这样 `Identifier.fromNamespaceAndPath(ToolsClient.MOD_ID, "main")` 得到的就是 `vmtools:main`。

**副作用**：老 vmfashion 玩家在按键列表里会发现"Venus Mc Fashion"分组消失了、按键跑到"Venus Mc Tools"下。**但键位绑定本身不会丢**（见 §6.3）。

### 6.3 翻译键必须保持原样（关键决策）

这是一个容易做错的点。**三个按键的翻译键一个都不能改**：

| 按键 | 原翻译键 | 合并后 | 改了吗 |
|------|---------|--------|-------|
| 路径点 | `key.vmtools.waypoints` | `key.vmtools.waypoints` | ❌ 不改 |
| 衣柜 | `key.vmfashion.open_wardrobe` | `key.vmfashion.open_wardrobe` | ❌ 不改 |
| 标点 | `key.vmfashion.ping` | `key.vmfashion.ping` | ❌ 不改 |

**为什么**：Minecraft 的键位绑定存在 `options.txt` 里，格式是：

```ini
key_key.vmtools.waypoints:77
key_key.vmfashion.open_wardrobe:75
key_key.vmfashion.ping:-98
```

**键是"`key_` + 翻译键"，值是 GLFW 键码。** 如果改了翻译键，玩家的自定义键位**全部失效**，回到默认值 —— 而玩家完全不会理解为什么"我的快捷键被重置了"。

代价是：合并后语言文件里会**同时**有 `key.vmtools.*` 和 `key.vmfashion.*` 前缀的键。这不美观，但：
- 语言文件是给人看代码的，玩家看不到键名；
- 美观 vs 玩家键位丢失，显然选前者。

**唯一要改的是 Category 的翻译键**：

| 项 | 原 | 合并后 |
|----|-----|--------|
| Category 翻译键 | `key.category.vmtools.main` = "VMTools"<br>`key.category.vmfashion.main` = "Venus Mc Fashion"<br>`key.category.vmping.main` = "Venus Mc Ping" | **保留 `key.category.vmtools.main`**，值改为 `"Venus Mc Tools"` |

**为什么 Category 的翻译键可以改值但不能改键名**：
- Category 在 `options.txt` 里**不存任何东西**（它只是排序/分组用的元数据），所以改值零风险。
- 保留键名 `key.category.vmtools.main` 是为了与 Category ID `vmtools:main` 对齐 —— 原版的约定是 `key.category.<namespace>.<path>`。如果键名是 `key.category.vmtools.main` 而 ID 是 `vmtools:main`，正好对上。

而 `key.category.vmfashion.main` / `key.category.vmping.main` 两个键**从语言文件里删掉**（它们不再被任何代码引用）。

### 6.4 `ToolsKeyMappings` 完整代码

```java
package com.venus.tools.common.keybind;

import com.mojang.blaze3d.platform.InputConstants;
import com.venus.tools.ToolsClient;
import com.venus.tools.common.gui.WardrobeScreen;
import com.venus.tools.ping.gui.PingWheelScreen;
import com.venus.tools.waypoint.gui.WaypointScreen;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * 全部快捷键的<b>唯一注册点</b>（合并后只此一份）。
 *
 * <p>合并自三份实现：
 * <ul>
 *   <li>{@code VMTools.keybind.KeybindManager}（实例类，M 键 → 路径点）——
 *       无幂等保护、无异常兜底，<b>整个类废弃</b>；</li>
 *   <li>{@code VMFashion.gui.KeyBindings}（静态类，K 键 → 衣柜 + 中键 → 标点）——
 *       有 {@code registered} 幂等标志 + {@code resolveCategory()} 的 IAE 降级，<b>取它作骨架</b>；</li>
 *   <li>{@code VMPing.keybind.KeyBindings} —— 功能被 VMFashion 完全覆盖，<b>不参与合并</b>。</li>
 * </ul>
 *
 * <p><b>只有一个 Category</b>（{@code vmtools:main}）：合并后总共 3 个按键，
 * 分组的意义是"当某模组有 20 个按键时帮你找到它们"，3 个按键放一个分组足够；
 * 而且每多一个 Category 就多一次 {@code Category.register} —— 那是唯一会抛
 * {@link IllegalArgumentException} 的调用，把"启动崩溃风险点"从 1 个变成 2/3 个不划算。
 *
 * <p><b>三个按键的翻译键一个都不改</b>（{@code key.vmtools.waypoints} /
 * {@code key.vmfashion.open_wardrobe} / {@code key.vmfashion.ping}）：
 * Minecraft 的键位绑定存在 {@code options.txt} 里，格式是
 * {@code key_<翻译键>:<GLFW 键码>}。改翻译键会让玩家的自定义键位<b>全部失效</b>，
 * 而玩家完全不会理解为什么"我的快捷键被重置了"。
 *
 * <p>26.3 的 API 与旧版本不同（已用官方 jar 的 {@code javap} 核对）：
 * <ul>
 *   <li>{@code KeyMapping(String, InputConstants.Type, int, KeyMapping.Category)}；</li>
 *   <li>分类从枚举变成 {@code KeyMapping.Category}（record，按 {@link Identifier} 注册）；</li>
 *   <li>Fabric 侧注册入口是 {@code KeyMappingHelper#registerKeyMapping}
 *       （旧文档里的 {@code KeyBindingHelper} 已改名）；不经过它注册的按键不会出现在「按键绑定」里。</li>
 * </ul>
 *
 * <p><b>中键冲突</b>：原版中键是"选取方块"（{@code keyPickItem}）。按住标点键期间用
 * {@code mixin/ping/MinecraftPickBlockMixin} 抑制 {@code Minecraft#pickBlockOrEntity}，
 * 避免"标点顺便把方块复制到手上"；其它时候中键仍是原版行为。
 */
public final class ToolsKeyMappings {

    /** 按键分类路径；语言文件里的 key 是 {@code key.category.vmtools.main}。 */
    private static final String CATEGORY_PATH = "main";

    /** 路径点按键（翻译键保持原样，否则玩家自定义键位丢失）。 */
    private static final String WAYPOINT_KEY_NAME = "key.vmtools.waypoints";
    /** 衣柜按键（翻译键保持原样）。 */
    private static final String WARDROBE_KEY_NAME = "key.vmfashion.open_wardrobe";
    /** 标点按键（翻译键保持原样）。 */
    private static final String PING_KEY_NAME = "key.vmfashion.ping";

    /** 路径点默认键：M（原 VMTools 的值，不改）。 */
    private static final int DEFAULT_WAYPOINT = InputConstants.KEY_M;
    /** 衣柜默认键：K（原 VMFashion 的值，不改）。 */
    private static final int DEFAULT_WARDROBE = InputConstants.KEY_K;
    /** 标点默认键：鼠标中键（原 VMFashion 的值，不改）。 */
    private static final int DEFAULT_PING = InputConstants.MOUSE_BUTTON_MIDDLE;

    private static KeyMapping waypointKey;
    private static KeyMapping wardrobeKey;
    private static KeyMapping pingKey;
    private static boolean registered;

    private ToolsKeyMappings() {
    }

    /**
     * 注册全部按键（只在客户端初始化时调用一次）。
     *
     * <p>幂等：重复调用直接返回。这是从 VMFashion / VMPing 两份实现继承的保护 ——
     * 开发环境热重载、或未来有人在别处也调了本方法时，不会重复注册。
     */
    public static void register() {
        if (registered) {
            return;
        }
        registered = true;

        // 三个按键各自独立 try/catch：一个失败不影响其它两个。
        // 注册失败只影响快捷键，命令 / 界面仍然可用，绝不能让客户端起不来。
        waypointKey = registerOne(WAYPOINT_KEY_NAME, InputConstants.Type.KEYBOARD,
                DEFAULT_WAYPOINT, "路径点");
        wardrobeKey = registerOne(WARDROBE_KEY_NAME, InputConstants.Type.KEYBOARD,
                DEFAULT_WARDROBE, "衣柜");
        pingKey = registerOne(PING_KEY_NAME, InputConstants.Type.MOUSE,
                DEFAULT_PING, "标点");

        // Tick 事件只注册一次（放在这里而不是各功能域，避免三份重复注册）
        ClientTickEvents.END_CLIENT_TICK.register(ToolsKeyMappings::tick);

        ToolsClient.LOGGER.info("快捷键注册完成：路径点={}，衣柜={}，标点={}",
                readableName(waypointKey, "M"),
                readableName(wardrobeKey, "K"),
                readableName(pingKey, "Mouse Middle"));
    }

    /** 注册单个按键，失败返回 {@code null}。 */
    private static KeyMapping registerOne(String translationKey, InputConstants.Type type,
                                          int defaultCode, String label) {
        try {
            return KeyMappingHelper.registerKeyMapping(new KeyMapping(
                    translationKey, type, defaultCode, resolveCategory()));
        } catch (Throwable t) {
            ToolsClient.LOGGER.warn("注册{}快捷键失败（界面与命令仍可用）: {}", label, t.toString());
            return null;
        }
    }

    /**
     * 拿到（或创建）本模组的按键分类。
     *
     * <p>{@code KeyMapping.Category.register} 对同一 ID 重复调用会抛
     * {@link IllegalArgumentException}，所以这里降级成直接构造 ——
     * 分类只是排序用的，构造出来的对象一样能显示在按键列表里。
     *
     * <p><b>这段降级逻辑是必须的</b>：原 VMTools 的 {@code KeybindManager} 没有它，
     * 重复注册会让 {@code onInitializeClient} 抛异常 = 客户端起不来。
     */
    private static KeyMapping.Category resolveCategory() {
        Identifier id = Identifier.fromNamespaceAndPath(ToolsClient.MOD_ID, CATEGORY_PATH);
        try {
            return KeyMapping.Category.register(id);
        } catch (IllegalArgumentException alreadyRegistered) {
            return new KeyMapping.Category(id);
        }
    }

    /** 每客户端 tick 调用；有按键按下就打开对应界面。 */
    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null) {
            return;
        }

        // 路径点：M 键
        if (consumeAll(waypointKey)) {
            // 已经有界面开着（聊天 / 其它模组界面）时不抢占焦点
            if (minecraft.gui.screen() == null && minecraft.player != null) {
                minecraft.gui.setScreen(new WaypointScreen());
            }
            return;
        }

        // 衣柜：K 键
        if (consumeAll(wardrobeKey)) {
            if (minecraft.gui.screen() == null && minecraft.player != null) {
                WardrobeScreen.open();
            }
            return;
        }

        // 标点：鼠标中键
        if (consumeAll(pingKey) && minecraft.gui.screen() == null && minecraft.player != null) {
            var settings = currentPingSettings();
            if (settings.isEnabled()) {
                PingWheelScreen.openFromKey();
            }
        }
    }

    /** 当前标点配置（配置还没加载时返回默认值，不返回 null）。 */
    private static com.venus.tools.common.config.PingSettings currentPingSettings() {
        ToolsClient client = ToolsClient.getInstance();
        if (client == null || client.getConfig() == null) {
            return new com.venus.tools.common.config.PingSettings();
        }
        return client.getConfig().getPing();
    }

    /**
     * 一次性把积压的点击消费掉：按住 M / K / 中键不应该排队打开 N 次界面。
     *
     * @return 这一 tick 是否有按下
     */
    private static boolean consumeAll(KeyMapping mapping) {
        if (mapping == null) {
            return false;
        }
        boolean clicked = false;
        while (mapping.consumeClick()) {
            clicked = true;
        }
        return clicked;
    }

    // ==================== 对外查询（命令提示 / 文档 / mixin 用） ====================

    /** 路径点绑定键的可读名称。 */
    public static String waypointKeyName() {
        return readableName(waypointKey, "M");
    }

    /** 衣柜绑定键的可读名称。 */
    public static String wardrobeKeyName() {
        return readableName(wardrobeKey, "K");
    }

    /** 标点绑定键的可读名称。 */
    public static String pingKeyName() {
        return readableName(pingKey, "Mouse Middle");
    }

    /**
     * 标点键（轮盘界面 / 命中判断 / {@code MinecraftPickBlockMixin} 用）。
     *
     * <p>返回 {@code null} 表示未注册成功 —— 调用方必须判空。
     */
    public static KeyMapping pingKey() {
        return pingKey;
    }

    /** 路径点键（未注册时返回 {@code null}）。 */
    public static KeyMapping waypointKey() {
        return waypointKey;
    }

    /** 衣柜键（未注册时返回 {@code null}）。 */
    public static KeyMapping wardrobeKey() {
        return wardrobeKey;
    }

    private static String readableName(KeyMapping mapping, String fallback) {
        if (mapping == null) {
            return fallback;
        }
        try {
            Component name = mapping.getTranslatedKeyMessage();
            String text = name == null ? "" : name.getString();
            return text.isBlank() ? fallback : text;
        } catch (Throwable t) {
            return fallback;
        }
    }
}
```

### 6.5 需要同步修改的引用点

| 文件 | 原引用 | 改成 |
|------|--------|------|
| `mixin/ping/MinecraftPickBlockMixin` | `com.venus.vmfashion.gui.KeyBindings.pingKey()` | `com.venus.tools.common.keybind.ToolsKeyMappings.pingKey()` |
| `ping/gui/PingWheelScreen` | `KeyBindings.pingKey()`（若有） | 同上 |
| `ping/command/PingCommand` | `KeyBindings.pingKeyName()` | `ToolsKeyMappings.pingKeyName()` |
| `fashion/command/FashionCommand` | `KeyBindings.keyName()` | `ToolsKeyMappings.wardrobeKeyName()` |
| `common/command/ToolsCommand` | — | 新增，用三个 `*KeyName()` |

**`MinecraftPickBlockMixin` 的改法**（保持 §1.4 的"Fashion 版更正确"结论）：

```java
package com.venus.tools.mixin.ping;

import com.venus.tools.common.keybind.ToolsKeyMappings;
import com.venus.tools.ping.gui.PingWheelScreen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 抑制"选取方块" —— 标点轮盘打开时，鼠标中键不应该顺便触发原版的 {@code pickBlock}。
 *
 * <p><b>为什么守卫是"标点键正被按住"而不是只判断轮盘是否打开</b>：
 * 26.3 的 {@code Minecraft#tick()} 只在 {@code gui.screen() == null} 时才调
 * {@code handleKeybinds()}，而轮盘是在 tick <b>末尾</b>（Fabric END_CLIENT_TICK）才打开的。
 * 也就是说按下中键的那一 tick，原版 pickBlock 先执行、轮盘还没打开 ——
 * 只看 {@link PingWheelScreen#isOpen()} 的话这个 mixin 永远不会生效，
 * 每次标点都会顺带选取方块（创造模式会覆盖手上的物品）。
 * 中键按下的这段时间里 {@code pingKey.isDown()} 为 true，据此取消才是对的。
 *
 * <p><b>这个修正是合并时选择 VMFashion 版而非 VMPing 版的唯一理由</b>
 * （VMPing 0.1.0 只判断 {@code isOpen()}，是有缺陷的旧实现）。
 */
@Mixin(Minecraft.class)
public class MinecraftPickBlockMixin {

    @Inject(method = "pickBlockOrEntity", at = @At("HEAD"), cancellable = true)
    private void tools$skipPickBlockWhilePinging(CallbackInfo ci) {
        KeyMapping ping = ToolsKeyMappings.pingKey();
        if (PingWheelScreen.isOpen() || (ping != null && ping.isDown())) {
            ci.cancel();
        }
    }
}
```

### 6.6 语言文件的 Category 部分

`assets/vmtools/lang/zh_cn.json` 开头：

```json
{
  "key.category.vmtools.main": "Venus Mc Tools",

  "key.vmtools.waypoints": "打开路径点管理",
  "key.vmfashion.open_wardrobe": "打开衣柜",
  "key.vmfashion.ping": "标点（按住选中类型，松开标点）",

  "tools.settings.title": "Venus Mc Tools 设置",
  "tools.settings.tab.general": "通用",
  "tools.settings.tab.waypoint": "路径点",
  "tools.settings.tab.fashion": "时装",
  "tools.settings.tab.ping": "标点",
  "tools.settings.done": "完成",
  "tools.settings.cancel": "取消",
  "tools.settings.reset": "恢复默认",
  "tools.gui.cancel": "取消",
  "tools.gui.delete": "删除",
  "tools.gui.confirm_delete_title": "确认删除",
  "tools.gui.confirm_delete_message": "确定要删除 %s 吗？",
  "tools.search.hint": "🔍 搜索..."
}
```

`assets/vmtools/lang/en_us.json` 对应：

```json
{
  "key.category.vmtools.main": "Venus Mc Tools",

  "key.vmtools.waypoints": "Open Waypoints",
  "key.vmfashion.open_wardrobe": "Open Wardrobe",
  "key.vmfashion.ping": "Ping (hold to choose, release to mark)",

  "tools.settings.title": "Venus Mc Tools Settings",
  "tools.settings.tab.general": "General",
  "tools.settings.tab.waypoint": "Waypoints",
  "tools.settings.tab.fashion": "Fashion",
  "tools.settings.tab.ping": "Ping",
  "tools.settings.done": "Done",
  "tools.settings.cancel": "Cancel",
  "tools.settings.reset": "Reset to Defaults",
  "tools.gui.cancel": "Cancel",
  "tools.gui.delete": "Delete",
  "tools.gui.confirm_delete_title": "Confirm Deletion",
  "tools.gui.confirm_delete_message": "Are you sure you want to delete %s?",
  "tools.search.hint": "🔍 Search..."
}
```

**语言文件的完整迁移策略**（不是本文档重点，但要交代清楚，否则实现时会漏键）：

| 来源 | 键数 | 处理 |
|------|-----:|------|
| `vmtools/lang/*.json` | 26 | **全部保留**（键名不改，路径点界面的硬编码中文除外 —— 那些键本来就是死键，见 §1.5） |
| `vmfashion/lang/*.json` | 267 | **全部保留**（`vmfashion.*` 前缀的键不改；只有 `key.category.vmfashion.main` 删除） |
| `vmping/lang/*.json` | 67 | **丢弃** —— VMFashion 2.0 已有等价的 `vmfashion.ping.*` 键（`PingKind` 的 key 已改名，见 §1.3） |
| 新增 | ~20 | `tools.settings.*` / `tools.gui.*` / `tools.search.hint` |

**合计 26 + 267 + 20 = 313 键**（vmping 的 67 键全部丢弃，因为 VMFashion 2.0 已有等价的 `vmfashion.ping.*` 键）。

> **注意**：`PingKind` 的翻译键在 VMFashion 版里已经从 `vmping.ping.*` 改成了 `vmfashion.ping.kind.*`。
> 所以 vmping 的语言文件**确实一条都不需要**。这也侧面印证了 §1.3 的结论：
> VMPing 仓库是 VMFashion 内置 ping 的真子集。

### 6.7 Category 注册的时序约束

`KeyMapping.Category.register` 必须在**客户端初始化阶段**调用，且：
- 必须在 `KeyMappingHelper.registerKeyMapping` 之前（后者需要 Category 实例）；
- 必须在 Minecraft 的按键列表初始化之前完成（否则新 Category 不会出现在「按键绑定」界面）。

`ToolsBootstrap.registerKeyMappings()` 是初始化第 4 步，此时 `ClientModInitializer` 刚被 Fabric 调用、Minecraft 的 `Options` 还没加载 —— 时机正确。

**一个反例（不要这样做）**：把 `ToolsKeyMappings.register()` 放到 `ClientPlayConnectionEvents.JOIN` 里（"进服才注册"）。这样：
1. 玩家在主菜单的「按键绑定」里看不到本模组的按键；
2. 每次进服都会触发一次注册，`registered` 标志能防重复，但第一次进服前的按键绑定界面是空的。

---

## 7. 架构风险清单

按"影响 × 概率"排序。每条都给出**可操作的缓解措施**，不是空泛提醒。

### R1 🔴 高：GeckoLib 变必装，路径点玩家被迫多装渲染引擎

| 项 | 内容 |
|----|------|
| 影响 | 只想用路径点/传送的玩家，升级到 5.0 后必须额外下载 GeckoLib 5.5.7+（Modrinth 约 1.5MB）。**如果启动器不自动装，游戏会直接起不来**（`depends` 不满足） |
| 概率 | 100%（所有玩家） |
| 现有缓解 | `depends` 会让 Fabric Loader 给出清晰的"缺少依赖 geckolib"提示 |
| 建议措施 | ① CHANGELOG 首行写明；② README 加"依赖"章节 + Modrinth 链接；③ `ToolsBootstrap.loadCosmetics()` 里加 `geckolibAvailable()` 软检测（§5.6），在 `depends` 被绕过时给出可操作提示而非 `NoClassDefFoundError` |
| 长期方案 | 5.1 考虑把时装功能做成可选（需重构 `CosmeticAssets.Entry` 的 record 组件类型，工作量 400~600 行，见 §5.6 选项 B 的成本分析） |

### R2 🔴 高：旧 jar 未删导致双份 HUD / 双份按键 / 数据写两份

| 项 | 内容 |
|----|------|
| 影响 | 玩家升级时若只删了 `vmtools-4.1.0.jar` 而留着 `vmfashion-2.0.1.jar`：<br>① 两个 mod 都注册 `HudElementRegistry.addLast` → 标点画两遍；<br>② 两个 mod 都绑中键 → 一次按键触发两次轮盘；<br>③ `vmfashion` 继续写 `config/vmfashion/`，5.0 写 `config/toolsmod/` → **数据分叉，玩家改了 A 看不到** |
| 概率 | 中高（玩家常忘记删旧 jar） |
| 现有缓解 | `PingService.standaloneVmpingInstalled()` 检测 `isModLoaded("vmping")` 并在聊天栏提示 —— **但它不检测 `vmfashion`**（因为 vmfashion 是它自己的 id） |
| 建议措施 | ① 在 `ToolsClient.onInitializeClient()` 加双份检测：<br>`FabricLoader.getInstance().isModLoaded("vmfashion")` 或 `isModLoaded("vmping")` 为真时，用 `ChatUtil.showLocalMessage` 提示"检测到旧版模组，请删除 vmfashion-*.jar / vmping-*.jar，否则数据会分叉"；<br>② 提示**只发一次**（用 `boolean` 标志），避免刷屏；<br>③ CHANGELOG 用醒目格式写"升级前必须删除旧 jar" |
| 不建议 | 用 `breaks` 字段声明冲突 —— 那会让 Fabric 直接拒绝启动，比"提示后继续"更糟（§5.7） |

具体代码：

```java
/**
 * 检测旧版模组是否还在。
 *
 * <p><b>为什么必须检测</b>：玩家升级时最常犯的错是"只删了 vmtools 的旧 jar"。
 * 留着 vmfashion / vmping 会造成三个问题：
 * <ol>
 *   <li>两个 mod 都注册 HUD → 标点画两遍；</li>
 *   <li>两个 mod 都绑中键 → 一次按键触发两次轮盘；</li>
 *   <li>旧 mod 继续写 {@code config/vmfashion/}，本模组写 {@code config/toolsmod/}
 *       → 数据分叉，玩家改了 A 看不到 B。</li>
 * </ol>
 *
 * <p>不用 {@code breaks} 声明冲突：那会让 Fabric 直接拒绝启动，
 * 而玩家可能只是"忘了删"，直接崩游戏比"提示后继续"更糟。
 */
private void warnLegacyModsInstalled() {
    List<String> legacy = new ArrayList<>();
    if (FabricLoader.getInstance().isModLoaded("vmfashion")) {
        legacy.add("vmfashion");
    }
    if (FabricLoader.getInstance().isModLoaded("vmping")) {
        legacy.add("vmping");
    }
    if (legacy.isEmpty() || legacyWarningSent) {
        return;
    }
    // 主菜单没有聊天栏可发：这里不能先置位，否则提示会被主菜单的第一 tick 悄悄消耗掉
    Minecraft minecraft = Minecraft.getInstance();
    if (minecraft == null || minecraft.player == null) {
        return;
    }
    legacyWarningSent = true;
    ToolsClient.LOGGER.warn("检测到旧版模组 {}：会与本模组重复注册 HUD / 快捷键，且数据会写到不同目录，建议删除",
            legacy);
    ChatUtil.showLocalMessage(Component.translatable("tools.warning.legacy_mod", String.join(" / ", legacy)));
}
```

### R3 🟡 中：`packs/` 迁移失败导致玩家自建时装包丢失

| 项 | 内容 |
|----|------|
| 影响 | 玩家自己做的时装包（`config/vmfashion/packs/<packId>/`）**没有云端备份**。若迁移因磁盘满 / 权限失败，且旧目录被玩家清理，包就永久丢失 |
| 概率 | 低（大多数玩家只有官方内置包 + 服务端下发的包，两者都可重建） |
| 现有缓解 | §4.6 的设计：用户包用 `move`（失败不删源），全部失败时写 `packsDirOverride` 指向旧目录 |
| 建议措施 | ① 迁移前先算 `directorySize`，若剩余空间不足则**不迁移**并直接写 override（避免"搬到一半磁盘满"）；② `MigrationReport` 里明确记录"哪些包没迁成"；③ `/vmtools diag` 输出 override 状态 |
| 待补实现 | §4.6 的 `migratePacks` 目前是"逐个试，失败记报告"。建议加一步前置检查：<br>`if (Files.getFileStore(targetRoot).getUsableSpace() < totalBytes * 2) { 跳过迁移，写 override }` |

### R4 🟡 中：`defaultRequire` 从 1 改 0 是改变已发布行为（不是继承现状）

| 项 | 内容 |
|----|------|
| 影响 | ① **VMFashion 2.0.1 实际发布的 jar 用 `defaultRequire: 1`**（工作区的 `0` 是未提交本地改动，git 历史 5 个提交全是 1）。合并时改成 0 是**主动改变已发布行为**，必须显式决策而非"继承现状"。<br>② 改 0 的副作用是静默失效：若 `LocalPlayerMixin`（冻结移动包）不命中，玩家只会看到"传送被取消了"，完全不知道原因 |
| 概率 | ① 100%（必然发生的决策点）；② 中（MC 小版本更新后） |
| 建议措施 | ① 按 §5.4.1 明确选方案 B（`defaultRequire: 0` + 关键 mixin 单独 `require=1`），并在 CHANGELOG 说明"渲染 mixin 失效时降级为不显示时装，不再导致启动失败"；② `LocalPlayerMixin` 单独写 `require = 1`（§5.4 已给代码）；③ 每个 mixin 的静态初始化块打 debug 日志；④ `/vmtools diag` 里输出"哪些 mixin 实际生效"（可通过给每个 mixin 加静态 `boolean applied` 字段 + 在注入方法里置位实现，5.1 再考虑） |
| 附带决策 | 合并基线要明确：取 **git HEAD**（`defaultRequire: 1`）还是**工作区**（`0`）。建议以工作区为准（它反映了"作者希望放宽"的意图），但要在 commit message 里写明这是有意的行为变更 |

### R5 🟡 中：`saveAll()` 从 2 行变 12 步，退出路径变慢

| 项 | 内容 |
|----|------|
| 影响 | 原 VMTools 的 `saveAll()` 只做 2 件事（存配置 + 存路径点），毫秒级。合并后是 12 个动作，其中 `AssetSyncService.shutdown()` 要 `shutdownNow()` 4 个 worker、`SyncService.shutdown()` 要关 2 个 `HttpClient`。若某个 `HttpClient` 还有在飞请求，`close()` 可能阻塞 |
| 概率 | 中 |
| 现有缓解 | 每一步独立 try/catch；`FashionAuth.close()` 用的是 `http.shutdownNow()`（不等待在飞请求） |
| 建议措施 | ① 在 `saveAll()` 开头记 `long start = System.nanoTime()`，结尾打日志"保存耗时 Xms"——超过 2000ms 时升到 warn，便于玩家报"退出卡顿"时定位；② 确认 `AssetSyncService.shutdown()` 的 `executor.shutdownNow()` 之后**不要 awaitTermination**（现有代码没有 await，正确） |

```java
public void saveAll() {
    long start = System.nanoTime();
    LOGGER.info("[{}] 正在保存数据...", MOD_NAME);
    // ... 12 步 ...
    long elapsedMs = (System.nanoTime() - start) / 1_000_000L;
    if (elapsedMs > 2000L) {
        LOGGER.warn("[{}] 数据保存耗时 {}ms（超过 2 秒，可能是网络层未及时关闭）", MOD_NAME, elapsedMs);
    } else {
        LOGGER.info("[{}] 数据保存完成（{}ms）", MOD_NAME, elapsedMs);
    }
}
```

### R6 🟢 低：`Options.txt` 键位迁移的边界情况

| 项 | 内容 |
|----|------|
| 影响 | 键位绑定按翻译键存在 `options.txt`。§6.3 已决定"翻译键一个都不改"，所以键位不丢。但 **Category 变了**：老 vmfashion 玩家的 K 键和中键从"Venus Mc Fashion"分组移到"Venus Mc Tools"分组 —— 键位本身保留，只是位置变了 |
| 概率 | 100%（但影响可忽略） |
| 建议措施 | CHANGELOG 一句话说明"快捷键不变，只是分组名变成 Venus Mc Tools" |

### R7 🟢 低：`settings.gradle` / `build.gradle` 的 mod id 与 archives 名

| 项 | 内容 |
|----|------|
| 影响 | 三份 `build.gradle` 里的 `loom { mods { "vmtools" {...} } }` 和 `archives_base_name` 都要改。若 `loom.mods` 的 key 与 `fabric.mod.json` 的 id 不一致，Loom 会在构建时警告、运行时可能找不到 mod |
| 建议措施 | `gradle.properties` 统一成：<br>`mod_version=5.0.0`<br>`archives_base_name=vmtools-mc26.3`（沿用 VMTools 的命名）<br>`maven_group=com.venus`<br>`fabric_api_version=0.165.2+26.3`（取三份里最高的）<br>`loader_version=0.20.1`<br>`geckolib_version=5.5.7`<br>`modmenu_version=21.0.0`<br>`junit_version=5.14.4`<br>`build.gradle` 的 `loom { mods { "vmtools" { ... } } }` |

### R8 🟢 低：单元测试全部要改包名

| 项 | 内容 |
|----|------|
| 影响 | VMFashion 有 **48 个测试文件**（`src/test/java/com/venus/vmfashion/**`）。包名从 `com.venus.vmfashion.*` 改成 `com.venus.tools.*` 后，所有 `import` 都要改。测试里还有硬编码路径 `Path.of("src/main/resources/assets/vmfashion")`（`PackLoaderTest:470`） |
| 建议措施 | ① 用 IDE 的 "Move" 重构而不是手改 import；② `PackLoaderTest` 的硬编码路径改成 `assets/vmtools`；③ 搬完后 `./gradlew test` 必须全绿才继续 |

### R9 🟢 低：`fabric.mod.json` 的 `description` 与 `contact` 需要重写

| 项 | 内容 |
|----|------|
| 影响 | 原三份的 `description` / `contact.homepage` 各自指向不同仓库。合并后 `homepage` 应该指向哪个？ |
| 建议措施 | `homepage` / `sources` / `issues` 全部指向 `VMTools-mod`（§5.2 已给）；`description` 重写成覆盖 4 个功能域的一段话（§5.2 已给）。**VMFashion / VMPing 的仓库应该在 README 里标注"已归档，功能并入 VMTools 5.0"** |

---

## 8. 实施路线图

按依赖顺序分 6 个阶段。每个阶段都以"能编译 + 能启动"为完成标准。

### 阶段 0：脚手架（0.5 天）

| 任务 | 产出 | 验证 |
|------|------|------|
| 建新目录 `toolsmod-5.0/`（或直接在 `VMTools-mod` 上开分支） | `build.gradle` / `settings.gradle` / `gradle.properties` / `gradle/wrapper` | `./gradlew build` 出一个空 jar |
| 定 `gradle.properties` | 见 R7 | jar 名 `vmtools-mc26.3-5.0.0.jar` |
| 写 `fabric.mod.json` | §5.2 | `./gradlew runClient` 能进主菜单 |

### 阶段 1：公共层（1.5 天）

搬 §1.2 的 12 组同名类 + `ToolsPaths` + `ToolsConfig` + 四个区块类。

| 顺序 | 文件 | 验证 |
|-----:|------|------|
| 1 | `common/path/ToolsPaths` | 编译 |
| 2 | `common/config/{ToolsConfig,CommonSettings,WaypointSettings,FashionSettings,PingSettings}` | 编译；写个临时 `main` 验证 `load/save` 往返 |
| 3 | `common/util/{ChatUtil,FileUtil}` | 编译 |
| 4 | `common/gui/VanillaStyle` + `common/gui/component/{ToastWidget,SearchField}` | 编译；用现有 `tools/uipreview` 无头预览器出图对比 |
| 5 | `common/gui/{UIState,ConfirmScreen,SettingsScreen,SettingsLayout}` | 编译 |
| 6 | `common/keybind/ToolsKeyMappings` | `runClient` 看「按键绑定」里有 3 个键、分组名正确 |
| 7 | `common/config/ConfigMigrator` | 写单测：造 3 份假旧配置 → 验证合并结果 |

### 阶段 2：迁移层（1 天）

| 顺序 | 文件 | 验证 |
|-----:|------|------|
| 1 | `common/migrate/MigrationReport` | 单测 |
| 2 | `common/migrate/DataMigration` | 单测：造临时目录树模拟 3 种旧布局 → 跑 `run()` → 断言结果 |
| 3 | 集成到 `ToolsBootstrap.migrateData()` | 手工：把真实旧目录拷进 `run/config/` → 启动 → 检查新目录 |

**这一步的单测最关键** —— 迁移是"一次性、不可重放"的操作，靠手工测试无法覆盖所有组合。

### 阶段 3：业务域搬运（2 天）

按域独立搬运，每域搬完立刻编译：

| 域 | 文件数 | 改动 |
|----|-------:|------|
| `waypoint/` | 10 | 只改 package + 配置访问路径（`config.getWaypoint().xxx()`） |
| `escape/` | 5 | 同上 + `AutoEscapeConfig`/`HealthMonitorConfig` 的路径改成 `ToolsPaths` |
| `fashion/` | 约 100 | 只改 package（`com.venus.vmfashion.*` → `com.venus.tools.fashion.*`）+ `VMFashionClient` 引用换成 `ToolsClient` |
| `ping/` | 22 | 同上 + `PingSettings` 的访问路径改成 `config.getPing()` |
| `mixin/` | 16 | 只改 package + `@Unique` 前缀（新增的用新前缀，已有的不动） |

**关键技巧**：先做"机械改名"（IDE 的 Move + Rename），再做"语义改动"（配置访问路径）。混在一起做会分不清编译错误是哪个原因。

### 阶段 4：入口与命令（1 天）

| 任务 | 产出 |
|------|------|
| `ToolsClient` + `ToolsBootstrap` | §2 的代码 |
| `ToolsCommand`（统一根命令 + 旧命令别名） | `/vmtools waypoint` / `/vmtools fashion` / `/vmtools ping`，并把 `/vmfashion` / `/vmping` 注册成别名（指向同一棵命令树） |
| `ModMenuIntegration` | §1.2 ⑫ |

**命令别名是这次合并里容易被忽略的兼容点**：老玩家/教程里写的是 `/vmfashion wardrobe`、`/vmping status`。合并后这些命令应该继续能用（转发到新命令树），否则所有教程失效。

```java
/**
 * 注册客户端命令：新根命令 + 旧命令别名。
 *
 * <p><b>为什么保留旧别名</b>：老玩家和网上教程里写的是
 * {@code /vmfashion wardrobe}、{@code /vmping status}。
 * 合并后如果这些命令直接消失，所有教程失效、玩家以为功能没了。
 * 别名指向同一棵命令树，行为完全一致（只是多了一个入口）。
 */
public static void register() {
    ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
        dispatcher.register(buildRoot("vmtools"));
        // 旧命令别名：/vmfashion 与 /vmping 都指向同一棵树
        dispatcher.register(buildRoot("vmfashion"));
        dispatcher.register(buildRoot("vmping"));
    });
}
```

> ⚠️ 注意：`/vmfashion` 作为别名注册时，**根命令的子命令结构要完全一致**。
> 如果直接在 `/vmfashion` 下挂 `/vmtools` 的完整树，玩家会发现 `/vmfashion wardrobe` 变成了
> `/vmfashion fashion wardrobe` —— 所以别名要做成"同一棵树挂三个名字"，
> 而不是"一个根下面套另一个根"。

### 阶段 5：资源与语言（0.5 天）

| 任务 | 产出 |
|------|------|
| 语言文件合并 | §6.6：约 313 键 × 2 语言 |
| icon | 沿用 `vmtools/icon.png` |
| `official_pack` | 从 `assets/vmfashion/` 搬到 `assets/vmtools/`；`DefaultPackInstaller.BUNDLED` 改路径；**`pack.json` 的 `author` 保持 `"VMFashion"`**（§5.8 的注意） |
| `vmtools.mixins.json` | §5.4 |

### 阶段 6：验收（1 天）

| 验收项 | 方法 |
|--------|------|
| 全新玩家启动 | 空 `config/` 目录 → `runClient` → 检查生成的目录树与默认配置 |
| VMTools 老玩家升级 | 拷贝真实 4.1.0 的 `config/vmtools*` → 启动 → 路径点/分组/UI 状态全部在 |
| VMFashion 老玩家升级 | 拷贝真实 2.0.1 的 `config/vmfashion/` → 启动 → 穿戴/衣柜收藏/时装包全部在、**不用重新登录** |
| 双份旧 mod 残留 | 同时放 `vmfashion-2.0.1.jar` → 启动 → 看到警告提示 |
| 迁移失败 | 把 `config/toolsmod` 设成只读 → 启动 → 不崩、旧数据完好 |
| 单测 | `./gradlew test` 全绿（48 个测试 + 新增迁移测试） |
| 退出 | 正常退出 → 日志显示"数据保存完成（Xms）"，X < 500 |

---

## 9. 附：完整目录树对照

### 合并前

```text
/workspace/
├── VMTools-mod/     29 java（无测试）+ 5 资源  mod id vmtools   包 com.venus.vmtools
├── VMFashion-mod/  153 java（含 48 测试）+ 10 资源  mod id vmfashion 包 com.venus.vmfashion
└── VMPing-mod/      37 java（含 8 测试）+ 5 资源  mod id vmping    包 com.venus.vmping
```

### 合并后

```text
toolsmod-5.0/
├── build.gradle
├── gradle.properties
├── settings.gradle
├── gradle/wrapper/
└── src/
    ├── client/java/com/venus/tools/         约 139 java（client 代码）
    │   ├── ToolsClient.java
    │   ├── ToolsBootstrap.java
    │   ├── common/          (24 类)
    │   ├── waypoint/        (10 类)
    │   ├── escape/          ( 5 类)
    │   ├── fashion/         (约 100 类)
    │   ├── ping/            (22 类)
    │   └── mixin/           (16 类)
    ├── main/resources/
    │   ├── fabric.mod.json
    │   ├── vmtools.mixins.json
    │   └── assets/vmtools/
    │       ├── icon.png
    │       ├── lang/{zh_cn,en_us}.json
    │       └── official_pack/     ← 从 vmfashion 搬
    └── test/java/com/venus/tools/    48 + 新增约 4 个迁移测试
        ├── common/migrate/           ← 新增
        ├── fashion/…
        └── ping/…
```

### 类数量核算

| 来源 | 类数 | 合并后 | 说明 |
|------|-----:|-------:|------|
| VMTools | 29 | 约 28 | 删 `KeybindManager`（并入 `ToolsKeyMappings`）；`ChatUtil`/`FileUtil`/`SearchField` 进 common |
| VMFashion | 105（client） | 约 101 | 删 `KeyBindings`（并入）、`SettingsScreen`（并入）、`ModMenuIntegration`（进 common）、`ConfirmScreen`（进 common） |
| VMPing | 29（client） | 0 | 27/29 个类在 VMFashion 有同名实现且逐一 diff 过（§1.3 / §1.4）；剩余 `PingAuth` 被 `PingAuthBridge` 取代、`VMPingClient` 被 `ToolsClient` 取代 |
| 新增 | — | 约 10 | `ToolsClient` / `ToolsBootstrap` / `ToolsPaths` / `ToolsConfig` + 4 区块 / `ConfigMigrator` / `DataMigration` / `MigrationReport` / `ToolsKeyMappings` / `ToolsCommand` |
| **合计** | **163（client）** | **约 139** | 减少 24 类 |

---

## 10. 关键决策速查表

| # | 决策 | 一句话理由 | 章节 |
|---|------|-----------|------|
| 1 | 包根 `com.venus.tools` | 与三个旧包都不冲突（避免残留旧 jar 撞类名） | §1.1 |
| 2 | `ChatUtil` 取 Fashion 版 + 补 VMPing 别名 | Fashion 版是 Tools 版的严格超集；`showMessage` 别名保住 VMPing 的 18 处调用点 | §1.2① |
| 3 | `FileUtil` 取其一 | 两份逐字节相同，且两边都是死代码 | §1.2② |
| 4 | `UIState` 取 Fashion 版 + `@SerializedName(alternate=...)` | 兼容旧 `groupRenderOrder` 字段名，否则路径点分组层级重置 | §1.2③ |
| 5 | `ConfirmScreen` 取 Fashion 版 | Component + i18n；有调用点的是旧版但旧版无 i18n | §1.2④ |
| 6 | `SearchField` 取 Fashion 版 | Tools 版零调用点 | §1.2⑤ |
| 7 | `ToastWidget` 取 Fashion 版 | COW 列表（跨线程投递）+ 换行缓存 + 配置开关 | §1.2⑥ |
| 8 | `VanillaStyle` 取 Fashion 版 + 补转发常量 + 兼容重载 | 60 处调用点零改动；色板真相源统一到 `ToolsConfig.UI` | §1.2⑦ |
| 9 | `SettingsScreen` 以 Fashion 版为壳扩成 4 分区 | Mod Menu 只有一个配置按钮；Fashion 版已解决矮窗口滚动 | §1.2⑧ |
| 10 | `KeybindManager` 废弃，取 Fashion 版 `KeyBindings` | Tools 版无幂等、无异常兜底，重复注册会让客户端起不来 | §1.2⑨ |
| 11 | `ModConfig` 重新组织成 4 区块 | 不是"取其一"，三份结构都不同 | §3.3 |
| 12 | `RetryPolicy` 取其一（零改造） | 两份只差 package 行 | §1.2⑪ |
| 13 | VMPing 仓库**整体不参与合并** | 29 个类里 27 个在 VMFashion 有同名实现（8 个逐字节等价），剩余 2 个已被架构替代 | §1.3 |
| 14 | `MinecraftPickBlockMixin` 取 Fashion 版 | VMPing 版只判 `isOpen()`，永远不生效（已知缺陷） | §1.4 |
| 15 | 配置：单一主文件 + 4 区块；逃逸/血量保持独立 | 迁移/原子性/可读性全面胜出；逃逸配置写盘频率高 | §3.2 |
| 16 | 迁移用 `JsonObject` 逐字段搬运 | 不保留旧配置类；未知键自然忽略 | §3.4 |
| 17 | 迁移三条铁律 | ①新配置存在则不写；②旧文件永不删；③失败不写盘 | §3.4 |
| 18 | 迁移幂等粒度是"每个文件" | "目标目录存在就跳过"会因配置先创建目录而导致数据全不搬 | §4.3 |
| 19 | `packs/` 只迁用户包，不迁服务端包 | 用户包无云端备份（必迁）；服务端包可重新下载且是体积大头 | §4.6 |
| 20 | `session.json` 用 `move` + 重设 POSIX 权限 | copy 会留明文残骸；跨文件系统 move 会丢权限位 | §4.5 |
| 21 | mod id 取 `vmtools` | 版本号语义来自 4.x；mod id 变更的真实成本远低于预期 | §5.1 |
| 22 | GeckoLib 进 `depends` | 抽象它要改 400~600 行且破坏"稳态零分配"渲染设计 | §5.6 |
| 23 | mixins `defaultRequire: 0` + 关键 mixin 单独 `require=1` | 渲染 mixin 不命中不该崩；冻结 mixin 不命中必须崩。**注意已发布的 vmfashion 2.0.1 用的是 1，这是有意变更** | §5.4 / §5.4.1 |
| 24 | icon 用 `vmtools/icon.png` | 与 mod id 一致；节点图形在 128px 下辨识度最高；字节最小 | §5.5 |
| 25 | 一个 Category（`vmtools:main`） | 3 个按键不需要分组；每多一个 Category 多一个 IAE 风险点 | §6.2 |
| 26 | 三个按键的翻译键一个都不改 | 改翻译键会让玩家自定义键位全部失效（`options.txt` 按翻译键索引） | §6.3 |
| 27 | `saveAll()` 12 步，每步独立 try/catch | 原 VMTools 的 2 行版漏存了 5 项（逃逸/血量/UI/穿戴/衣柜） | §2.3 |
| 28 | 初始化第 2 步是数据迁移 | 必须在任何 `load()` 之前，否则分不清新数据与旧数据 | §2.2 |
| 29 | 保留 `/vmfashion` `/vmping` 命令别名 | 否则所有老教程失效 | §8 阶段 4 |

---

## 11. 待办与开放问题

以下问题本文档给出了方向但没有完全定案，需要在实施阶段决策：

| # | 问题 | 本文档的倾向 | 需要谁决定 |
|---|------|------------|-----------|
| 1 | 5.0 是否要重做 icon（含三元素） | 5.0 沿用 vmtools 的，5.1 换新 | 产品 |
| 2 | 时装功能是否值得做成"可选依赖"（去掉 GeckoLib 硬依赖） | 不值得（成本 400~600 行 + 破坏渲染设计） | 架构 |
| 3 | `waypoints.json` 的 `dataVersion` 要不要升到 2（因为目录变了） | **不升** —— 目录变化不是数据结构变化，`dataVersion` 应只表示数据格式版本 | 架构 |
| 4 | 迁移是否要支持"从备份目录恢复"（`config/vmtools/backups/`） | 不自动迁移；由玩家手动拷（避免把旧备份误当成当前数据） | 产品 |
| 5 | `/vmfashion` 别名是否要打 deprecation 提示 | 建议打一次（"该命令已迁移到 /vmtools"），但不阻塞执行 | 产品 |
| 6 | `AutoEscapeConfig` / `HealthMonitorConfig` 是否要长期独立 | 独立（理由见 §3.2） | 架构 |
| 7 | 是否把 `DiagExporter` 扩展成"一键导出全部诊断（含迁移报告）" | 是（5.1） | 产品 |

---

> **文档版本**：v1.0 ｜ 基于三仓库实际源码（VMTools 4.1.0 / VMFashion 2.0.1 / VMPing 0.1.0）读取与 diff 编写。
> 所有 diff 结论可用文中给出的命令复现。
