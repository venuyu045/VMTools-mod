# MOD-B 集成说明（R11 颜色自定义 / R10 设置同步 / R2 新手指引）

> 分支：`feat/mod-b-color-sync-guide`（based on v5.13.1 `bf23954`） — 工作目录 `/root/workspace/wt-mod-b`
> 本文件给「统筹合并」用：本分支尽量不改共享入口，以下写出精确片段，合并时统一接。

## 0. 本分支文件清单

**新增（编译自洽，无需其它改动即可通过）**

- `common/config/ColorValue.java`（R11 颜色解析纯逻辑）
- `common/config/ColorSettings.java`（R11 v5.13.1 全量颜色配置 + 36 条 `SYNC_KEYS`）
- `common/gui/ColorSettingsScreen.java`（R11 颜色设置界面，7 主题 ThemePalette/ThemedButton）
- `common/sync/SettingsSyncApi.java`
- `common/sync/SettingsSyncDebouncer.java`
- `common/sync/SettingsSyncPolicy.java`
- `common/sync/SettingsSyncService.java`
- `common/sync/SettingsSyncState.java`
- `common/gui/SettingsSyncScreen.java`
- `src/test/java/.../common/config/ColorValueTest.java`
- `src/test/java/.../common/config/ColorSettingsTest.java`
- `src/test/java/.../common/sync/SettingsSyncPolicyTest.java`
- `src/test/java/.../common/sync/SettingsSyncServiceTest.java`
- `docs/COLOR_SETTINGS_INVENTORY.md`、`docs/SETTINGS_SYNC_POLICY.md`、`docs/i18n-mod-b.md`

**本分支已改的共享文件（都是最小、低冲突改动）**

| 文件 | 改了什么 |
|---|---|
| `common/config/ToolsConfig.java` | 加 `ColorSettings colors` 字段 + `getColors()/setColors()` + `sanitize()` 的 `colors.refreshCache()` + 构造器刷缓存（共 24 行） |
| `common/path/ToolsPaths.java` | 加 `settingsSyncState()` → `config/toolsmod/settings_sync.json`（5 行） |
| `common/config/CommonSettings.java` | `CURRENT_TUTORIAL_VERSION` 1 → 2（教程 8→15 步后升版，老玩家会再看一次） |
| `fashion/ping/render/PingRenderer.java` | R11 颜色读 `ColorSettings`（kind/text/backdrop/name/badgeBg/core/muted/preview/edgeText） |
| `fashion/ping/render/EdgeIndicator.java` | R11 颜色读 `ColorSettings.pingEdgeText()/pingEdgeBackdrop()` |
| `fashion/ping/hud/StatusOverlay.java` | R11 颜色读 `ColorSettings.pingStatus*()` |
| `fashion/ping/render/WorldHighlightRenderer.java` | R11 方块透视：kind/redstone 走 ColorSettings；`worldHighlight.line/fill` 覆盖 |
| `fashion/ping/render/PingHighlightTracker.java` | 实体描边类型色走 `ColorSettings.pingKindColor()` |
| `technical/DroppedItemHighlightRenderer.java` | 只补 R11 注释 + `toArgb` 回归红线（代码未改） |
| `waypoint/WaypointColor.java` | `getARGB()` 委托 `ColorSettings.waypointColor(this)`（单点适配所有调用处） |
| `common/gui/TutorialSteps.java` | R2：8 步 → 15 步（补 7 个 v5.13.1 主题） |
| `common/gui/TutorialScreen.java` | R2：新 FocusRegion 的 Spotlight 布局分支（同现有组） |
| `src/test/java/.../common/gui/TutorialStepsTest.java` | R2 单测更新为 15 步 + 主题关键词断言 |

**本分支未改（避免冲突）**：`ToolsClient.java`、`ConfigReloader.java`、`SyncService.java`、`UnifiedConfigScreen.java`、`lang/*.json`。
下面给出这些地方接线用的精确片段。

---

## 1. R11 — `ToolsConfig.java` 的精确改动（本分支已做）

如果合并时只挑最小 3 处（其余可照抄）：

```java
// ① 区块字段（放到 technical 字段后）
private ColorSettings colors = new ColorSettings();
// ② sanitize() 末尾（既在 if (colors == null) colors = new ColorSettings(); 后）
colors.refreshCache();
// ③ 区块访问器（getTechnical() 之后）
public ColorSettings getColors() { if (colors == null) colors = new ColorSettings(); return colors; }
```

本分支实际还加了：`public ToolsConfig() { getColors().refreshCache(); }`、`if (colors == null) colors = new ColorSettings();`、
`setColors(ColorSettings colors)`。`ColorSettings.refreshCache()` 不调用的话，改色/读配置后缓存不会更新（热路径只读 volatile int）。
若与其它任务的 ToolsConfig 改动冲突，保留上面 3 条语义即可合并。

## 2. R11 — `UnifiedConfigScreen` 的单一入口（只改 1 处）

在 `UnifiedConfigScreen.init()` 的「顶部快捷功能入口按钮」块（`if (panelW >= 360) { ... }` 内、加完「路径点」之后）加两行（可并排两个按钮）：

```java
this.addRenderableWidget(ThemedButton.create(Component.literal("颜色"), b ->
        openSubScreen(new ColorSettingsScreen(this)), rightEdge - 38, headerBtnY, 38, 18));
// 同理 R10：rightEdge -= 38 + quickGap; 后加
this.addRenderableWidget(ThemedButton.create(Component.literal("同步"), b ->
        openSubScreen(new SettingsSyncScreen(this)), rightEdge - 38, headerBtnY, 38, 18));
```

不想改 Unified 也可直接用静态入口：`ColorSettingsScreen.open(parent)` / `SettingsSyncScreen.open(parent)`（内部 `minecraft.gui.setScreen`）。
按钮的 `rightEdge` 递减要按现有四个按钮的写法跟着 `-= w + quickGap`（现有 `keymapBtnW/techBtnW/wardrobeBtnW/waypointBtnW` 后面）。
这是唯一需要改 UnifiedConfigScreen 的一处（若与别任务冲突可整块让掉，颜色/同步仍可由快捷键/命令进：可加命令映射 `ColorSettingsScreen.open`）。

## 3. R10 — `ToolsClient.java` 接线（三处，逐字可贴）

### 3.1 `initFashionAndPing()`，紧跟 `PingService.getInstance().initialize(config);` 之后（+5 行）

```java
// R10 设置同步：复用时装 token（SyncService.getInstance().auth().session()）；tick 里 3 秒防抖自动上传
com.venus.tools.common.sync.SettingsSyncService.getInstance().initialize(config);
com.venus.tools.common.sync.SettingsSyncService.getInstance().setTokenSupplier(() -> {
    var auth = SyncService.getInstance().auth();
    var session = auth == null ? null : auth.session();
    return session == null || session.expired() ? "" : session.token();
});
```

### 3.2 `registerLifecycleEvents()` 的 `ClientTickEvents.END_CLIENT_TICK` 里，「标点 tick」那行之后（1 行）

```java
runQuietly("设置同步 tick", () -> com.venus.tools.common.sync.SettingsSyncService.getInstance().tick());
```

### 3.3 `saveAll()` 的「关闭时装包自动下发」之后（1 行）

```java
runQuietly("关闭设置同步", () -> com.venus.tools.common.sync.SettingsSyncService.getInstance().shutdown());
```

## 4. R10 — `ConfigReloader.reload()` 接线（1 行）

在 `PingService.getInstance().applyConfig(fresh);` 之后（reference 原位置的等价处）：

```java
// R10 设置同步：重读 apiBaseUrl / 状态（tokenSupplier 初始化时已设，保持不变）
com.venus.tools.common.sync.SettingsSyncService.getInstance().initialize(fresh);
```

## 5. R10 — `SyncService` 绑定完成后触发 `onBindCompletedAsync`（**精确 2 行**）

`SyncService.pollDeviceStatus(...)` 的 `if ("approved".equals(status)) { ... }` 分支里，
在 `refreshWardrobe(false);` 之后加下面两行（全限定名，无需 import）：

```java
// R10 设置同步：绑定完成 → 首次绑定判定（云端有设置 + 本地默认 → PULL_CLOUD，绝不自动上传本地）
com.venus.tools.common.sync.SettingsSyncService.getInstance().onBindCompletedAsync();
```

`onBindCompletedAsync()` 是 `SettingsSyncService` 已提供的公开静态实例方法：内部 `if (!initialized || token.isBlank()) return NO_ACTION`，不会抛异常；
它会 `GET /api/mod/settings` 后走 `decideOnFirstBind`：云端有设置+本地默认→拉取云端；云端空+本地改→上传本地；两边都改→标 `conflictPending` 等玩家三选一；一致→NO_ACTION。
（可选：`SyncService` 登录/认证成功路径同样可以调这一句——不调不影响绑定场景。）

## 6. R10 — `UnifiedConfigScreen` 设置同步入口

见 §2 的「同步」按钮（`SettingsSyncScreen` 也需要一个入口，否则只能代码调用）。
`SettingsSyncScreen` 的界面元素：立即上传 / 立即拉取 / 恢复上次备份 / 自动同步开关 / 409 三选一（拉取云端 / 上传本地 / 字段合并）。

## 7. R2 — 新手指引不需要接线

- 只改 `TutorialSteps.java`（15 步）与 `TutorialScreen.java` 的 `FocusRegion` 分支，原有
  `TutorialScreen.openFirstTime()`（首次进入）、`UnifiedConfigScreen` 的 `replayTutorial -> new TutorialScreen(this, false)`（重播）、
  `TutorialScreen.finishTutorial(skipped)` 的 `common.markTutorialCompleted()`（不再提示）都原样可用；
  进度本地持久化仍是 `config/toolsmod/config.json` 的 `common.tutorialCompleted` / `common.tutorialVersion`（不在同步白名单）。
- `CommonSettings.CURRENT_TUTORIAL_VERSION` 已从 1 → 2（本分支已改），旧玩家会再看一次补全版；不想强制重看就改回 1。
- 新 FocusRegion：`ACCOUNT_BINDING / MARK_ZONE / WAYPOINT_EXPORT / COLOR_SETTINGS / TECHNICAL / SETTINGS_SYNC / FAQ`，
  `TutorialScreen.computeLayout` 已并入现有布局组（不新增几何代码）。

## 8. 合并检查（谁合并谁打勾）

- [ ] `ToolsConfig` 有 `colors` 字段且 `sanitize()` 调 `refreshCache()`；否则 `ColorSettings` 永远默认色
- [ ] `ToolsClient` 调 `SettingsSyncService.initialize(config)` + `setTokenSupplier(...)` + `tick()` + `shutdown()`
- [ ] `ConfigReloader` 调 `SettingsSyncService.initialize(fresh)`
- [ ] `SyncService.pollDeviceStatus` approved 分支调 `onBindCompletedAsync()`（2 行）
- [ ] `UnifiedConfigScreen` 有「颜色」「同步」入口（或静态 `open()` 可由别处调用）
- [ ] `docs/i18n-mod-b.md` 的 lang 片段合入（本分支未改 lang/*.json）
- [ ] `docs/SETTINGS_SYNC_POLICY.md` / `docs/COLOR_SETTINGS_INVENTORY.md` 与合入后实际一致
