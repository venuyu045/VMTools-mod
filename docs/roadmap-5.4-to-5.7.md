# VMTools 5.4 ~ 5.7 演进方案与分阶段执行手册

> **制定日期**：2026-12-12  
> **基线版本**：`VMTools-mod` `5.3.5`（MC `26.3` · Fabric Loader `0.20.1` · Fabric API `0.165.2+26.3` · GeckoLib `5.5.7` · Java `25`）  
> **用途**：本文件用于**跨会话分段执行**。每个阶段开一个新会话，直接让 AI 阅读本文对应 Phase 章节即可开始，避免单会话上下文膨胀。

---

## 一、9 项需求总览与已确认决策

### 1.1 需求映射与进度追踪

| 备忘录条目 | 所属阶段 | 目标版本 | 状态 |
| :--- | :--- | :--- | :---: |
| **#1** 统一 `toolsmod` 设置页面，仿 `malilib` 设置 | Phase 1 | `5.4.0` | [x] |
| **#8** 新页面：记忆整个键盘的键位，可自定义描述 | Phase 1 | `5.4.0` | [x] |
| **#9 (Part 1)** `PingRenderer` 与 UI 圆角基础性能优化 + 9-Slice 渲染骨架 | Phase 1 | `5.4.0` | [x] |
| **#2** 标点渲染可针对单玩家屏蔽（含提示音屏蔽） | Phase 2 | `5.5.0` | [x] |
| **#5** 长按标记键高亮描边选择方块（大箱子/床等多方块正确渲染，重点红石类方块） | Phase 2 | `5.5.0` | [x] |
| **#6** 标记实体时高亮描边实体 | Phase 2 | `5.5.0` | [x] |
| **#3** 重构 Tab 列表（对接网站现有玩家/Bot、挂机/在线数据 + 快捷传送） | Phase 3 | `5.6.0` | [x] |
| **#7** 表情托盘功能，发送表情显示在玩家头顶（复用同一后端同步） | Phase 3 | `5.6.0` | [x] |
| **#4** 所有页面 UI 使用生图模型效果图换装 | Phase 4 | `5.7.0` | [ ] |
| **#9 (Part 2)** 终期性能压测与 3D 渲染/Tab/表情缓存收尾 | Phase 4 | `5.7.0` | [x] |

### 1.2 已确认的硬性约束与协作流

1. **后端复用约定**：
   - **Tab 列表（#3）** 的玩家是否为 Bot、是否正在挂机（AFK），直接对接 `vmtools` 网站 / 标点后端（`https://www.venusyu045.cn` 体系，复用 `SyncService` 认证 Token 与 `PingSettings` 后端地址推导）。
   - **头顶表情（#7）** 同样使用该后端进行房间内转发同步（同时保留无后端/离线时本地预览降级能力）。
   - **待 Phase 3 前由用户提供**：网站端查询玩家 Bot/AFK 状态与收发表情的实际接口路径和 JSON 字段结构（若后端尚未增加对应接口，届时同步给出后端契约）。
2. **快捷传送命令约定**：
   - Tab 列表快捷传送默认命令为 **`/tpa {player}`**（通过 `TeleportService.sendCommand(...)` 发送，设置页保留可自定义的命令模板字段）。
3. **生图换 UI（#4）协作顺序**：
   - **先出全页面结构骨架（Phase 1~3），再截图生图，最后统一换肤（Phase 4）**。
   - 原因：只有当统一设置页、键位记忆页、重构 Tab 列表、表情托盘全部成型后，用户才能一次性截齐所有新旧界面的图丢给生图模型，避免截旧页面导致返工。
4. **工程发布铁律（`GEMINI.md`）**：
   - 每个阶段改动完成后、执行构建前，必须递增 `VMTools-mod/gradle.properties` 的 `mod_version` 并更新 `VMTools-mod/CHANGELOG.md`。
   - 必须使用 JDK 25（`C:\Program Files\Eclipse Adoptium\jdk-25.0.3.9-hotspot`）在 `VMTools-mod` 执行 `.\gradlew.bat test build --console=plain`。
   - 构建通过后清理 `D:\pcl2\profiles\RO 26.3\mods\vmtools-*.jar`（含 `.disabled`，禁止复制 `*-sources.jar`），部署唯一主 JAR 并确认目录状态。

---

## 二、现状关键锚点（供各新会话快速定位）

- **主入口与生命周期**：`src/client/java/com/venus/tools/ToolsClient.java`
- **主配置（落盘 `config/toolsmod/config.json`）**：
  - `ToolsConfig.java`（整合 `CommonSettings` / `WaypointSettings` / `FashionSettings` / `PingSettings`）
  - 独立配置：`escape/AutoEscapeConfig.java`、`escape/HealthMonitorConfig.java`
- **当前分散的设置界面**：
  - `common/gui/ToolsSettingsScreen.java`（当前仅为导航页，Mod Menu 配置入口指向这里）
  - `waypoint/gui/WaypointSettingsScreen.java`
  - `fashion/gui/SettingsScreen.java`
  - `fashion/gui/PingSettingsScreen.java`
  - `escape/gui/AutoEscapeScreen.java`（含配置与触发日志）
- **UI 渲染与主题**：`common/gui/ThemePalette.java`、`common/gui/VanillaStyle.java`、`common/gui/component/{ThemedButton,ValueSlider,SearchField,ToastWidget}.java`、`tools/uipreview/`（Java2D 离线 UI 预览工具）
- **快捷键**：`common/keybind/ToolsKeyMappings.java`（注意：`key.vmtools.waypoints`、`key.vmfashion.open_wardrobe`、`key.vmfashion.ping` 这三个翻译键**绝对不可改**，否则玩家 `options.txt` 绑键失效）
- **标点核心**：
  - `fashion/ping/PingService.java`、`core/{PingAction,PingRaycast,PingData,PingStore,ClientContext}.java`
  - `fashion/ping/net/{PingApi,PingRelay,PingCodec,PingAuthBridge}.java`
  - `fashion/ping/render/{PingRenderer,CameraCapture,WorldProjector,EntityIconResolver,EdgeIndicator}.java`
  - `fashion/mixin/ping/{GameRendererMixin,MinecraftPickBlockMixin}.java`（注：`MinecraftPickBlockMixin` 已在 `pingKey.isDown()` 时屏蔽原版中键选方块）
- **MC 26.3 渲染限制**：`fabric-rendering-v1` 已移除 `WorldRenderEvents`，世界空间 3D 描边与头顶渲染需接入 `LevelRenderer` / `EntityRenderer` / `SubmitNodeCollector`（`GameRendererMixin` 注释已记录此点）。

---

## 三、分阶段详细实施方案

---

### Phase 1（目标版本：`5.4.0`）：统一设置页 + 键位记忆页 + 基础性能优化

#### 1.1 目标
1. 完成 **#1 统一 `toolsmod` 设置页面（仿 malilib 风格）**；
2. 完成 **#8 全键盘键位记忆页（可视化键盘 + 自定义描述）**；
3. 完成 **#9 基础性能优化** + **#4 前置底座（9-Slice 贴图渲染器骨架）**。

#### 1.2 具体实施设计

##### A. 仿 malilib 统一设置页（`UnifiedConfigScreen`）
- **入口替换**：`ModMenuIntegration` 与 `ToolsSettingsScreen.createScreen(parent)` 统一打开新的 `UnifiedConfigScreen`（保留旧类名入口工厂以兼容外部调用，旧设置页保留/标记过渡或作为功能子页）。
- **页面布局（仿 malilib `GuiConfigsBase`）**：
  - **顶部横向标签页（Tabs）**：
    1. `通用与外观`（`CommonSettings` + `UiTheme` + 9-Slice 皮肤开关预留）
    2. `路径点与传送`（`WaypointSettings` + 快捷传送默认命令模板设置）
    3. `标点与高亮`（`PingSettings` + 预留单玩家屏蔽列表入口 & 高亮开关）
    4. `时装与同步`（`FashionSettings`）
    5. `自动逃逸`（`AutoEscapeConfig` + `HealthMonitorConfig`，统一纳入配置行模型，同时保留按钮直达 `AutoEscapeScreen` 查看实时触发日志）
    6. `Tab 与表情`（Phase 3 配置项预留槽位或随 Phase 3 自动激活）
  - **顶部工具栏**：
    - 左侧搜索框 `SearchField`（实时按配置名/简介过滤当前页或跨页搜索）；
    - 右侧功能按钮：`仅显示已修改` 过滤切换、`全部恢复默认`（带确认）、快捷打开 `[路径点]` / `[时装衣柜]` / `[键位记忆本]`。
  - **核心双栏配置列表（可滚动 + 裁剪视口）**：
    - 声明式 `ConfigEntry<T>` 描述模型（类型：`BOOLEAN` / `INTEGER_SLIDER` / `FLOAT_SLIDER` / `STRING` / `ENUM_CYCLE` / `STRING_LIST` / `ACTION_LINK`），每个条目带：名称、Tooltip 说明、默认值、读取/写入回调、校验器。
    - 每行布局：`[配置名（悬浮显示详细 Tooltip）] | [统一控件] | [Reset 按钮（仅非默认时激活高亮）]`。
  - **底部操作栏**：`保存并生效`（写回 `ToolsConfig` / 逃逸配置并执行 `ConfigReloader.reload()`）与 `取消 / 返回`。
- **注意保留**：`WardrobeScreen`（3D 时装衣柜）、`WaypointScreen`（ClickGUI 路径点工作台）、`AutoEscapeScreen`（日志查看）仍作为独立**功能界面**保留，通过统一设置页顶栏按钮和快捷键进入。

##### B. 全键盘键位记忆页（`KeymapMemoryScreen`）
- **打开方式**：`UnifiedConfigScreen` 顶栏按钮 `[键位记忆本]` + 可选新增快捷键（或命令 `/vmtools keymap`）。
- **数据结构与持久化**：
  - 新增 `config/toolsmod/keymap_notes.json`（由 `KeymapNoteStore` 管理，原子写+备份）。
  - 条目模型：`KeyBindingNote(String keyId, String modifiers, String customTitle, String description, String categoryTag, int colorHex)`，支持同一个物理按键对应**单键**与不同**修饰键组合（`Ctrl+` / `Alt+` / `Shift+`）**的多条备忘。
- **界面交互**：
  - **上方/主区：全尺寸可视化键盘图 + 鼠标按键区**：
    - 标准分区渲染：功能区（`Esc`, `F1~F12`, `PrtSc/ScrLk/Pause`）、主键盘区（数字行、`QWERTY`、符号、修饰键）、导航编辑区（`Ins/Home/PgUp/Del/End/PgDn` + 方向键）、小键盘区（`NumLock` + 0-9/四则/Enter），以及右侧独立绘制的鼠标区（左/中/右/侧键4/侧键5）。
    - **双源绑定融合展示**：
      1. 启动/打开界面时扫描 `Minecraft.getInstance().options.keyMappings`，汇总每个物理键上绑定的原版与第三方模组快捷键；
      2. 合并 `KeymapNoteStore` 中的自定义备忘；
      3. 键帽状态指示：无绑定（中性灰）、有游戏绑定（主题高亮边）、有自定义备忘（角标点）、**存在同键位冲突**（红色提示边）。
  - **下方/侧边：详情与编辑面板**：
    - 选中任意键帽后显示：该键关联的所有原版/模组 `KeyMapping` 列表（含所属分类名） + 用户自定义备忘列表（可新增/编辑/删除描述、选颜色标签、设修饰键）。
    - 顶部搜索框：输入关键词（如“灵魂出窍”“箱子”“tpa”），匹配的键帽在键盘图上高亮闪烁定位。

##### C. 基础性能优化 & 9-Slice 渲染底座
- **9-Slice 渲染底座**：新增 `common/gui/NineSliceRenderer.java`（读取纹理并按 9 宫格边界绘制不失真面板/按钮/边框；当贴图资源不存在时自动无感回退到 `VanillaStyle` 矢量绘制），为 Phase 4 换装铺路。
- **`PingRenderer` 性能优化**：
  - 在 `PingStore` 增加单调递增的 `version`（每次 `put` / `putAll` / `remove` / `expire` / `clear` 递增），`PingRenderer` 仅在 `(storeVersion, dimension)` 变化或发生过期剔除时重新构建并排序快照列表，消除每帧重复 `new ArrayList` 与插入/归并重排。
  - 将 `drawMarkers` 循环内的 `graphics.nextStratum()` 从每标点切 2~3 次（最高 ~190 次）归并优化为按绘制阶段分组的 4 个层级（脉冲底纹层 → 徽章底框层 → 实体内图标层 → 文字标签层），大幅降低 `GuiRenderState` 重排消耗。
- **`VanillaStyle` 圆角绘制优化**：
  - 减少 `roundedGradient` 与 `roundedOutline` 的细碎 `fill()` 提交次数，复用纯色圆角水平条带逻辑，提升高列表页面滚动帧率。

#### 1.3 Phase 1 验收标准
- `UnifiedConfigScreen` 覆盖原有全部设置项并支持搜索、Reset、热重载保存生效。
- `KeymapMemoryScreen` 完整显示全键盘 + 鼠标键，能列出原版/模组绑键并持久化保存自定义描述。
- 新增纯逻辑单元测试（`ConfigEntry` / `KeymapNoteStore` / `PingStore` 版本化快照等），`.\gradlew.bat test build` 通过并自动部署 `vmtools-mc26.3-5.4.0.jar`。

---

### Phase 2（目标版本：`5.5.0`）：单玩家标点屏蔽 + 长按高亮描边方块（多方块 & 红石）+ 标记实体描边

#### 2.1 目标
1. 完成 **#2 标点渲染针对单玩家屏蔽**；
2. 完成 **#5 长按标记键高亮描边选择方块（大箱子/床等多方块正确渲染，重点红石类方块）**；
3. 完成 **#6 标记实体时高亮描边实体**。

#### 2.2 具体实施设计

##### A. 单玩家标点屏蔽（#2）
- `PingSettings` 新增 `Map<String, String> mutedPlayers`（Key 为规范化 UUID 字符串或小写名 fallback，Value 为展示玩家名）。
- **过滤拦截**：
  - `PingRenderer.render`：跳过 `mutedPlayers` 命中玩家的屏幕标点与边缘指示箭头。
  - `PingService.onRemotePings`：过滤掉被屏蔽玩家的标点，不播放其标点提示音。
- **管理入口**：
  - `UnifiedConfigScreen` -> `标点与高亮` / `屏蔽名单`：可列出当前服务器在线玩家一键屏蔽/解封，或手工移除历史屏蔽条目。
  - 客户端命令：`/vmtools ping mute <name>`、`/vmtools ping unmute <name>`、`/vmtools ping muted`。

##### B. 修正 `PingRaycast` 红石元件穿透问题（#5 前置核心修复）
- **现状问题**：当前 `PingRaycast.pick()` 先测 `ClipContext.Block.COLLIDER` 并在命中后直接跳过 `OUTLINE`，导致红石粉、红石火把、拉杆、按钮、压力板、绊线等无碰撞箱方块后面如果有墙，射线会直接穿透打中墙壁。
- **修复策略**：
  - 同时探测实体射线 + 完整方块 `OUTLINE` 射线（并可配置跳过纯装饰草/花 `BlockTags.REPLACEABLE` 或仅当非红石/交互方块时穿透花草），取距离最近的有效命中点；对于红石类/交互类方块（`RedStoneWireBlock`, `DiodeBlock`, `RedstoneTorchBlock`, `ButtonBlock`, `LeverBlock`, `BasePressurePlateBlock`, `TripWireBlock`, `DoorBlock` 等）绝不穿透。

##### C. 长按标点交互 + 多方块 & 红石方块 3D 高亮（#5）
- **短按 vs 长按状态机**（在 `ToolsKeyMappings` 与 `PingAction` 实现，`MinecraftPickBlockMixin` 已负责按下期间拦截原版选方块）：
  - 按下标点键瞬间记录 `pressStartMs`；
  - **短按（`< 180ms` 松开）**：立即按当前准星触发快捷标点（保持现有极速体验）；
  - **长按（`>= 180ms` 仍按住）**：进入 `PingPreviewState`（瞄准高亮预览模式），实时追踪准星所指方块/实体并在世界中渲染高亮描边；松开按键时确认发送该目标的标点；按鼠标右键或 `Esc` 可取消本次标点。
- **多方块结构解析器 `MultiBlockResolver`**：
  - **大箱子 / 陷阱箱 / 铜箱子**：检测 `ChestBlock.TYPE`（`LEFT`/`RIGHT`）与 `FACING`，计算相邻半块坐标并合并为单个无中缝 `AABB`/轮廓。
  - **床**：检测 `BedBlock.PART`（`HEAD`/`FOOT`）与 `FACING`，合并两格矩形。
  - **门 / 双格高方块**：检测 `DoubleBlockHalf.UPPER`/`LOWER`，合并上下两格。
  - **扩展活塞**：检测 `PistonBaseBlock` 的 `EXTENDED=true` 及 `FACING`，联动合并前方 `PistonHeadBlock`。
- **重点红石类方块专项渲染**：
  - 不使用死板的 1×1×1 方盒，而是提取 `BlockState.getShape(level, pos).toAabbs()`（对多方块则取合并后 `AABB` 或多部分精准 `VoxelShape` 轮廓）绘制贴合的轮廓线 + 柔和半透填充。
  - **红石信息增强**：命中或标中红石类方块（红石粉、中继器、比较器、侦测器、活塞、发射/投掷器、漏斗、红石灯、标靶、合成器、铜灯泡等）时：
    - 使用高辨识度红石主题高亮色（激活/充能状态亮红/橙红，未激活暗红/琥珀）；
    - 在准星旁预览 HUD / 标点徽章显示关键红石参数（如：`信号强度 15`、`延迟 4t`、`比较/减法模式`、`朝向`）。
- **MC 26.3 世界 3D 渲染接入**：
  - 通过 Mixin 注入 `LevelRenderer` 渲染管线提取/提交阶段，渲染两类 3D 方块轮廓：
    1. 长按预览中的当前方块（实时跟随准星）；
    2. `PingStore` 中存活的方块标点（`PingData` 扩展可选 `BlockPos` 或由坐标+维度定位，渲染对应颜色呼吸高亮轮廓直至过期）。
  - 缓存当前 `(BlockPos, BlockState)` 的轮廓线段，准星未移开时不每帧重算 `VoxelShape`。

##### D. 标记实体高亮描边（#6）
- **覆盖范围**：
  1. 长按标点键预览指向实体时；
  2. `PingStore` 中所有指向存活实体的有效标点（`targetUuid != null`）。
- **实现机制**：
  - **主路径（原生实体描边）**：Mixin 注入 `Minecraft#shouldEntityAppearGlowing` 与实体渲染状态 `outlineColor` 提取，为被标记实体赋予对应 `PingKind` 颜色（敌对红、玩家蓝、掉落物/容器金、普通翡翠青）的贴身轮廓光。
  - **光影兜底路径（可配置开关）**：针对 Iris 等部分光影可能覆盖原生轮廓缓冲的场景，提供可选「3D 实体包围盒描边线框」叠加/兜底渲染，保证任何环境下高亮均清晰可见。

#### 2.3 Phase 2 验收标准
- 单玩家屏蔽后，该玩家的屏幕标点、边缘箭头、提示音均彻底静默。
- 短按中键保持零延迟标点；长按中键可流畅高亮预览大箱子/床/活塞/红石元件并松手标点；红石粉/按钮/中继器等不再穿透到后墙。
- 标中怪物/玩家/掉落物后实体自身出现对应颜色高亮描边，死亡或拾取后立即消失。
- 更新版本 `5.5.0`、单测构建并自动部署。

---

### Phase 3（目标版本：`5.6.0`）：重构 Tab 列表 + 表情托盘与头顶展示

> ⚠️ **前置条件**：开始本阶段前，请用户提供 `venusyu045.cn` 网站/标点后端关于 **玩家 Bot/AFK 状态接口** 与 **表情收发接口** 的路径及字段格式（或后端仓库地址）。

#### 3.1 目标
1. 完成 **#3 重构 Tab 列表（玩家/Bot 显示、挂机/在线显示、`/tpa <玩家名>` 快捷传送、屏蔽标点联动）**；
2. 完成 **#7 表情托盘功能（径向轮盘发送 + 玩家头顶 3D 展示 + 后端同步）**。

#### 3.2 具体实施设计

##### A. 后端状态与表情协议接入
- **玩家在线/Bot/挂机数据客户端（`PresenceService`）**：
  - 复用 `PingAuthBridge` / `SyncService` 的会话 Token 与后端基址。
  - 定时/按需向网站后端查询当前房间/服务器玩家状态表：`uuid -> {isBot, isAfk, afkSince, label}`，内存缓存在客户端（离线或未返回该玩家时平滑回退为“未知/在线”）。
- **表情中继协议（`EmoteRelay`）**：
  - 发送表情：携带 `roomId`、`dimension`、`emoteId`、`durationMs` 提交至后端。
  - 拉取表情：接入长轮询或后端对应端点，写入 `EmoteStore`（`Map<UUID, ActiveEmote>`，带过期时间与弹出时间戳）。
  - 网络不可用时自动降级为纯本地自发自显。

##### B. 重构 Tab 列表（#3）
- **注入点**：Mixin 注入原版 `PlayerTabOverlay`（`UnifiedConfigScreen` 可开关切换「VMTools 增强 Tab」）。
- **视觉与分组**：
  - 按 `真实玩家` 与 `假人 / Bot` 分区（或独立高亮 `[BOT]` / `[玩家]` 徽章），支持延迟毫秒数颜色条与玩家头像。
  - 每行清晰展示状态徽标：`[在线]`（翠绿点） / `[挂机]`（琥珀/灰标） / `[BOT]`（紫/青标）。
- **交互与快捷传送**：
  - **光标交互解锁**：按住 `Tab` 时按右键（或可配置快捷键）进入「Tab 交互模式」（解锁鼠标且保持 Tab 打开，松开 `Tab` 自动收起恢复视角）。
  - 点击玩家行操作按钮：
    - **`[传送]`**：调用 `TeleportService.sendCommand("/tpa " + playerName)`（命令模板可在设置中修改）；
    - **`[屏蔽标点]` / `[解除屏蔽]`**：直接读写 Phase 2 的 `PingSettings.mutedPlayers`，实时联动标点显隐。

##### C. 表情托盘与头顶展示（#7）
- **径向表情托盘（`EmoteWheelScreen` / HUD Overlay）**：
  - 新增绑定按键（如默认 `G`），按下打开不遮挡视野的半透明径向表情轮盘（8~12 个槽位，支持滚轮/按钮翻页），鼠标划向扇区松手即发（或点击发送）。
  - 预置一套基础表情资源（支持 PNG 静态/精灵图序列帧），并支持读取 `config/toolsmod/emotes/` 下的用户自定义表情。
- **头顶 3D Billboard 渲染**：
  - 接入玩家渲染管线（`AvatarRenderer` / `EntityRenderer` 同级提交），在玩家头顶名牌上方渲染朝向摄像机的表情气泡：
    - 弹出弹性缩放 + 轻微上下浮动动画 + 末尾平滑淡出；
    - 正常参与深度测试（隔墙不乱透视），远距离做距离缩放与剔除。

#### 3.3 Phase 3 验收标准
- Tab 列表能正确展示后端返回的 Bot 与挂机状态，右键激活鼠标后点击玩家可直接发送 `/tpa <玩家名>`，并可一键屏蔽标点。
- 按下表情快捷键呼出托盘发送表情，自己第三人称与同房间队友均可在玩家头顶看到动画表情。
- **阶段里程碑**：至此全部新旧页面布局已定型，用户可一次性截取全套页面图交由生图模型生成 UI 概念图。
- 更新版本 `5.6.0`、单测构建并自动部署。

---

### Phase 4（目标版本：`5.7.0`）：GPT 生图全页面 UI 换装 + 终期性能优化

> ⚠️ **前置条件**：开始本阶段前，由用户提供各界面截图经生图模型生成后的参考效果图。

#### 4.1 目标
1. 完成 **#4 给所有页面 UI 使用生图模型效果换装**；
2. 完成 **#9 终期全量性能优化与收尾**。

#### 4.2 具体实施设计

##### A. 全页面 UI 贴图替换与布局适配（#4）
- **贴图切分与入库**：
  - 对照用户提供的各界面生图模型效果图，提取/规范化生成一套高精度 9-Slice UI 贴图集，存放于 `assets/vmtools/textures/gui/skin/`（含 `.png.mcmeta` 九宫格边界与线性/邻近过滤参数）。
  - 覆盖范围：`UnifiedConfigScreen`、`WaypointScreen`（含右键菜单/编辑弹窗）、`WardrobeScreen`、`AutoEscapeScreen`、`KeymapMemoryScreen`、`TabOverlay`、`EmoteWheel`、`ConfirmScreen`、`ToastWidget`。
- **主题接入**：
  - 在 `UiTheme` 新增（或设为默认）生图定制皮肤主题，通过 Phase 1 搭建的 `NineSliceRenderer` 渲染面板底图、标题栏、按钮四态、标签页、输入框、槽位、键帽、轮盘底座与滚动条；
  - 保留原有 6 套程序化主题供用户随时切换，并确保任何缺失纹理有安全回退。
- **离线快速预览**：利用 `tools/uipreview` 辅助检查各分辨率/缩放下的九宫格接缝与文字对比度。

##### B. 终期性能压测与内存优化（#9 收尾）
- 检查并优化 Phase 2~4 新增路径的热点分配：
  - Tab 列表玩家状态条目与格式化 `Component` 按 `UUID` 缓存（仅状态/列表变更时重建）；
  - 表情图集纹理预加载与统一采样，避免运行时主线程图片解码卡顿；
  - 3D 方块/实体描边确认零每帧集合分配与远距离裁剪。

#### 4.3 Phase 4 验收标准
- 全模组所有界面完成生图质感换装，高/矮窗口下九宫格无拉伸变形，文字清晰可读。
- 9/9 备忘录待办全部关闭，更新版本 `5.7.0`、全量单元测试通过、构建并部署到游戏 `mods` 目录。

---

## 四、新会话快速启动提示词（直接复制使用）

每次开启新会话执行下一阶段时，直接复制对应提示词发送即可：

- **启动 Phase 1（`5.4.0`）**：
  > 请先阅读 `VMTools-mod/docs/roadmap-5.4-to-5.7.md`（以及根目录 `GEMINI.md` 规范），然后严格按文档执行 **Phase 1（5.4.0）**：实现仿 malilib 统一设置页（#1）、全键盘键位记忆页（#8）、9-Slice 渲染骨架及 `PingRenderer`/`VanillaStyle` 基础性能优化（#9 Part 1），完成后跑通单测、递增版本号更新日志并自动构建部署。

- **启动 Phase 2（`5.5.0`）**：
  > 请先阅读 `VMTools-mod/docs/roadmap-5.4-to-5.7.md`（以及根目录 `GEMINI.md` 规范），然后严格按文档执行 **Phase 2（5.5.0）**：实现单玩家标点屏蔽（#2）、修正 `PingRaycast` 并实现长按标点键高亮描边方块含大箱子/床/红石专项渲染（#5）、以及标记实体高亮描边（#6），完成后跑通单测、递增版本号更新日志并自动构建部署。

- **启动 Phase 3（`5.6.0`）**：
  > 请先阅读 `VMTools-mod/docs/roadmap-5.4-to-5.7.md`（以及根目录 `GEMINI.md` 规范），以下是网站后端关于「玩家 Bot/挂机状态」和「表情转发」的接口信息：[在此贴入接口路径与返回示例]。请严格按文档执行 **Phase 3（5.6.0）**：实现重构 Tab 列表含 `/tpa <玩家名>` 快捷传送（#3）与表情托盘及头顶渲染（#7），完成后跑通单测、递增版本号更新日志并自动构建部署。

- **启动 Phase 4（`5.7.0`）**：
  > 请先阅读 `VMTools-mod/docs/roadmap-5.4-to-5.7.md`（以及根目录 `GEMINI.md` 规范），以下是我用生图模型生成的各界面参考效果图：[在此附上图片]。请严格按文档执行 **Phase 4（5.7.0）**：完成全页面 UI 贴图替换换装（#4）与终期性能优化（#9 Part 2），完成后跑通单测、递增版本号更新日志并自动构建部署。
