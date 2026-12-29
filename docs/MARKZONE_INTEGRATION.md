# 标记区（markzone）接入指南

> 适用基线：VMTools-mod **v5.13.1**（commit `bf23954`）。
> 本模块的代码全部在 `src/client/java/com/venus/tools/markzone/**` 与测试
> `src/test/java/com/venus/tools/markzone/**`，**没有改任何现有文件**。
> 下面给出把这套新模块真正接到 v5.13.1 入口上所需的精确代码片段（全部可选，按序做即可）。

---

## 0. 模块清单（全是新增文件）

| 文件 | 作用 |
|---|---|
| `markzone/MarkZoneScopeMode.java` | `RADIUS` / `BOX` 范围模式枚举 |
| `markzone/MarkZone.java` | 标记区数据模型（单机 + 合作共用；`contains()` 几何判定） |
| `markzone/MarkZoneCoords.java` | `x,y,z` 坐标串解析/格式化（与后端 `_parse_coord` 同口径） |
| `markzone/MarkZoneStore.java` | **单机模式**存储：`config/toolsmod/markzones_single.json`，无个数上限 / 无 4096 截断，异步 + 原子写盘 |
| `markzone/MarkZonePaths.java` | 两个数据文件的路径常量（`config/toolsmod/` 下） |
| `markzone/CoopRoomModels.java` | `/api/coop-rooms` 全部 DTO + `CoopRoomState`（roomId 严格绑定的本地缓存） |
| `markzone/CoopRoomApi.java` | `/api/coop-rooms` HTTP 客户端（java.net.http.HttpClient + Gson，可注入 `Transport`） |
| `markzone/CoopRoomService.java` | 合作房间同步服务：切房清缓存 / 409 version_conflict 重放 / 403 未绑定引导 / 429 Retry-After |
| `markzone/MarkZoneRenderer.java` | 3D 渲染（无深度测试透视管线、BOX 线框+淡填充、RADIUS 圆环、已完成点） |
| `markzone/MarkZoneRuntime.java` | 运行时接线（单机 store + 合作 service + 时装 token 源） |
| `markzone/gui/MarkZoneScreen.java` | 主界面：页首「单机 / 合作」两个 Tab |
| `markzone/gui/MarkZoneZoneEditScreen.java` | 单机标记区新建/编辑 |
| `markzone/gui/MarkZoneCoopZoneEditScreen.java` | 合作范围新建/编辑（仅自己的那一条） |
| `markzone/gui/MarkZoneTextPromptScreen.java` | 通用单行输入弹窗（改房间密码、输入坐标勾选） |

数据文件（全部在 `config/toolsmod/`，互不相干）：

- `markzones_single.json`：单机模式权威数据（`MarkZoneStore` 写）。
- `markzones_coop_cache.json`：合作房间本地缓存（仅缓存，以服务端为准；切房/退房立即清空）。

---

## 1. ToolsClient 的接线（4 处 + 1 处可选）

`src/client/java/com/venus/tools/ToolsClient.java`

### 1.1 顶部 import

```java
import com.venus.tools.markzone.MarkZoneRuntime;
```

### 1.2 `onInitializeClient()`：初始化（放在 `initFashionAndPing();` 之后）

```java
        // ---- 步骤 8.5：标记区（单机存储 + 合作房间服务）----
        MarkZoneRuntime.initialize();
```

### 1.3 `registerKeyActions()`：快捷键动作（放在 `setTechnicalAction(...)` 之后）

```java
        ToolsKeyMappings.setMarkZoneAction(
                () -> com.venus.tools.markzone.gui.MarkZoneScreen.open(null));
```

### 1.4 生命周期事件（`registerLifecycleEvents()`）

`ClientPlayConnectionEvents.JOIN` 的回调里（与其它 `runQuietly(...)` 并排）：

```java
            runQuietly("进服标记区", MarkZoneRuntime::onJoin);
```

`ClientPlayConnectionEvents.DISCONNECT` 的回调里（与其它 `runQuietly(...)` 并排）：

```java
            runQuietly("退服标记区", MarkZoneRuntime::onDisconnect);
```

`ClientTickEvents.END_CLIENT_TICK` 的回调里：

```java
            runQuietly("标记区 tick", MarkZoneRuntime::tick);
```

`saveAll()` 的「2) 落盘」段里（与 `保存路径点` 并排）：

```java
        runQuietly("保存标记区", MarkZoneRuntime::saveAll);
```

### 1.5 可选：配置热更新后重建（`ConfigReloader#reload()`）

如果 `apiBaseUrl` 被改掉，`MarkZoneRuntime` 还缓存着旧地址的服务：

```java
        com.venus.tools.markzone.MarkZoneRuntime.reset();
```

---

## 2. LevelRendererMixin：把 3D 渲染挂到原管线

`src/client/java/com/venus/tools/fashion/mixin/ping/LevelRendererMixin.java`

现有注入方法体：

```java
    private void vmfashion$submitPingHighlights(LevelRenderState levelRenderState,
                                                SubmitNodeCollector submitNodeCollector,
                                                boolean renderOutline,
                                                CallbackInfo ci) {
        WorldHighlightRenderer.submit(submitNodeCollector, levelRenderState);
    }
```

**在 `WorldHighlightRenderer.submit(...)` 之后加一行**（不用新建 mixin、不用动 mixin json）：

```java
        // 标记区（单机 + 当前合作房间）的 3D 线框 / 半径环 / 已完成点渲染
        com.venus.tools.markzone.MarkZoneRenderer.submit(submitNodeCollector, levelRenderState);
```

> 如果更愿意独立一个 mixin：新建 `com.venus.tools.markzone.mixin.MarkZoneLevelRendererMixin`
> 并把类名加入 `src/main/resources/vmtools.fashion.mixins.json` 的 `client` 数组（package 需匹配）。
> 直接改现有 `LevelRendererMixin` 是最少的改动。

---

## 3. ToolsKeyMappings + KeybindSettings：新快捷键「打开标记区」

### 3.1 `KeybindSettings.java`

`src/client/java/com/venus/tools/common/config/KeybindSettings.java` 加一组字段（照 `openTechnical` 的写法）：

```java
    public static final String DEFAULT_OPEN_MARKZONE = "";

    private String openMarkZone = DEFAULT_OPEN_MARKZONE;
```

`sanitize()` 里加：

```java
        openMarkZone = sanitizeOrDefault(openMarkZone, DEFAULT_OPEN_MARKZONE);
```

getter / setter：

```java
    public String getOpenMarkZone() {
        return openMarkZone == null ? "" : openMarkZone;
    }

    public void setOpenMarkZone(String openMarkZone) {
        this.openMarkZone = ModKeybind.normalize(openMarkZone);
    }
```

### 3.2 `ToolsKeyMappings.java`

`src/client/java/com/venus/tools/common/keybind/ToolsKeyMappings.java` 按 `TECHNICAL_SLOT` 的写法逐处加：

```java
    // 字段区（TECHNICAL_SLOT 下面）
    private static final BindingSlot MARKZONE_SLOT = new BindingSlot("open_markzone", "打开标记区", false);

    // ALL_SLOTS 的列表里，TECHNICAL_SLOT 后面加
            MARKZONE_SLOT,

    // 静态字段区（technicalAction 附近）
    private static Runnable markZoneAction;

    // syncFromConfig(ToolsConfig config) 里，TECHNICAL_SLOT.update(...) 后面
        MARKZONE_SLOT.update(kb.getOpenMarkZone());

    // tick(Minecraft) 的 if (consumeSlot(TECHNICAL_SLOT) ...) 分支后面
        if (consumeSlot(MARKZONE_SLOT) && markZoneAction != null) {
            runSafely("标记区", markZoneAction);
            return;
        }

    // clearPendingNonPing() 里，TECHNICAL_SLOT.pendingClick = false; 后面
        MARKZONE_SLOT.pendingClick = false;

    // setter 区（setTechnicalAction 后面）
    public static void setMarkZoneAction(Runnable action) {
        markZoneAction = action;
    }

    // keyName 区（technicalKeyName() 后面）
    public static String markZoneKeyName() {
        return ModKeybind.formatDisplay(MARKZONE_SLOT.raw);
    }
```

### 3.3 `ToolsConfigModel.java`：把新键位放进统一设置页

`src/client/java/com/venus/tools/common/config/ToolsConfigModel.java`

```java
    // NavigationActions 接口里加一个默认方法（其它 openXxx 旁边）
    default void openMarkZone() {}

    // buildEntries 的 KEYBINDS 区（keybind.open_technical 之后）
    list.add(ConfigEntry.keybindEntry(
            "keybind.open_markzone", ConfigEntry.TabCategory.KEYBINDS,
            "打开标记区",
            "打开标记区界面的快捷键（默认 未绑定；支持单键或组合键）。",
            KeybindSettings.DEFAULT_OPEN_MARKZONE,
            keybinds::getOpenMarkZone, keybinds::setOpenMarkZone));

    // buildEntries 的 GENERAL/TECHNICAL 区，加一个动作链接（示例加到 TECHNICAL 末尾）
    list.add(ConfigEntry.actionLink(
            "markzone.open_panel", ConfigEntry.TabCategory.TECHNICAL,
            "标记区（单机 / 合作）",
            "打开标记区：单机标记区可无限创建；合作房间按 /api/coop-rooms 契约共享进度。",
            "打开标记区…",
            nav::openMarkZone));
```

---

## 4. UnifiedConfigScreen：新入口回调 + 顶部快捷按钮

`src/client/java/com/venus/tools/common/gui/UnifiedConfigScreen.java`

### 4.1 `new ToolsConfigModel.NavigationActions() { ... }` 里加 override

```java
                    @Override
                    public void openMarkZone() {
                        openSubScreen(new com.venus.tools.markzone.gui.MarkZoneScreen(
                                UnifiedConfigScreen.this));
                    }
```

### 4.2 `init()` 里顶部快捷按钮区（「生电」按钮旁边）加一个

```java
            this.addRenderableWidget(ThemedButton.create(Component.literal("标记区"),
                    b -> openSubScreen(new com.venus.tools.markzone.gui.MarkZoneScreen(this)),
                    rightEdge - 56, headerBtnY, 52, 18));
            rightEdge -= 52 + quickGap;
```

> 说明：`MarkZoneScreen(Screen parent)` 的 `parent` 就是 `UnifiedConfigScreen.this` 或 `null`，
> 它的「关闭」会 `minecraft.gui.setScreen(parent)` 原路返回。

---

## 5. lang：可选的本地化键值

当前 `markzone` 的界面文案是中文硬编码（与已有 `TechnicalAssistScreen` 风格一致，零依赖即可用）。
如要接入统一语言文件，在
`src/main/resources/assets/vmtools/lang/zh_cn.json` 与 `en_us.json` 各补下面这些键
（键名已用 `vmtools.markzone.` 前缀，避免与其他模块冲突）：

```json
  "vmtools.markzone.title": "标记区",
  "vmtools.markzone.tab.single": "单机",
  "vmtools.markzone.tab.coop": "合作",
  "vmtools.markzone.single.new": "新建标记区",
  "vmtools.markzone.single.clear_completed": "清空已完成",
  "vmtools.markzone.single.delete": "删除标记区",
  "vmtools.markzone.coop.bind": "去绑定",
  "vmtools.markzone.coop.create": "创建房间",
  "vmtools.markzone.coop.join": "加入房间",
  "vmtools.markzone.coop.leave": "退出房间",
  "vmtools.markzone.coop.password": "改密",
  "vmtools.markzone.coop.dissolve": "解散房间",
  "vmtools.markzone.coop.kick": "踢出",
  "vmtools.markzone.coop.refresh": "刷新进度",
  "vmtools.markzone.coop.mark_crosshair": "勾选准星方块",
  "vmtools.markzone.coop.unmark_crosshair": "取消准星方块",
  "vmtools.markzone.coop.clear_zone": "清空本区",
  "vmtools.markzone.unlinked.hint": "未绑定网站账号：合作房间需要先绑定网站账号（403 account_not_linked）"
```

（`en_us.json` 对应英文即可：`Mark Zones` / `Single` / `Coop` / `New Mark Zone` / …。）

---

## 6. 关键语义速查（评审 / 验收用）

1. **完全隔离**：`MarkZoneStore` 只碰 `markzones_single.json`；`CoopRoomService` 只碰
   `markzones_coop_cache.json`（且内容有 `roomId`，读盘时 roomId 不匹配直接丢弃）。
2. **单机无上限**：`MarkZoneStore` 用 `ArrayList` / `LinkedHashSet`，**没有 4096 截断**；
   JUnit `MarkZoneStoreTest.单机已完成坐标超过4096条不截断…` 用 5000 条验证。
3. **切房立刻清空**：`CoopRoomService.switchToRoom()` 第一行 `clearActiveRoom()`
   → `state.clear()` 同步清空 zones / completed / version / members（在 HTTP 发出前）。
   旧房快照若晚到，`state.applyCompleted()` / `replaceZones()` 的 roomId 守卫也会拒收。
4. **409 version_conflict 安全重试**：`applyOps()` → POST ops 带 `baseVersion=state.version()`；
   409 → GET `completed?since=旧version`（`changed=true` 返回全量）→ `state.applyCompleted`
   更新 `version=latestVersion` → 再用新版本重放原 ops（最多 3 次，透明）。
5. **403 account_not_linked**：`CoopRoomService.accountLinkState()==NOT_LINKED`，
   `bindUrl()` = `CoopRoomApi.bindUrl(fashionApiBaseUrl)`（= `{siteRoot}/fashion/bind`，
   从 `FashionSettings.apiBaseUrl` 动态推导，不写死域名）。
6. **429 join_rate_limited**：`CoopApiException.retryAfterMillis()` 由 `Retry-After` 头换算，
   `CoopRoomApi.describeError()` 生成「请 N 秒后再试」的提示。
7. **渲染**：`MarkZoneRenderer.submit(SubmitNodeCollector, LevelRenderState)` 只画
   当前 `level.dimension().identifier().toString()` 且 enabled 的区域；
   复用 `WorldHighlightRenderer.resolveSeeThroughQuads/Lines`（无深度测试透视管线），
   颜色 `toArgb(rgb, alpha)` 先 `0xFF000000 | rgb`；最多 64 区按距离排序 +
   视距 `min(渲染距离, getMaxDistance())` + 已完成点最多 256 个（`setShowCompletedMarkers(false)` 可关）。
8. **绝不在渲染线程同步发 HTTP**：`CoopRoomApi` 全部 `CompletableFuture`（`HttpClient.sendAsync`）；
   GUI 用 `whenComplete + Minecraft.execute(...)` 回主线程刷新。

---

## 7. 测试

`src/test/java/com/venus/tools/markzone/` 共 4 个测试类（纯 JUnit5，无外网）：

- `MarkZoneStoreTest`：5000 条完成坐标不截断 + 落盘重载；CRUD/启停/改色；维度隔离 &
  BOX/RADIUS 几何；markCompleted/markIncomplete/clearCompleted；JSON 往返；单机/合作隔离。
- `CoopRoomApiTest`：`siteRoot`/`resolveCoopBaseUrl`/`bindUrl` 动态推导；403 account_not_linked /
  429 Retry-After / 409 latestVersion / 413 / zone_already_exists / zone_not_owned 解析；
  15 个端点的 method+path+body；`HttpServer` 本地桩跑真实 HttpClient。
- `CoopRoomServiceTest`：切房瞬间清空（pending future 证明）、旧房数据不串新房、退房清空、
  缓存文件也清、409 latestVersion 拉快照后重放 ops、403 未绑定态 + bindUrl、429 提示、
  `CoopRoomState` 的 roomId 守卫。
- `CoopRoomModelsTest`：房间/成员/Zone/Completed JSON 反序列化；`CoopZone.toMarkZone()`；
  `MarkZoneScopeMode` 枚举解析；`MarkZone.copy`/`setPos1(String)`。

运行（有 Gradle 的机器上）：

```bash
./gradlew test --tests 'com.venus.tools.markzone.*'
```
