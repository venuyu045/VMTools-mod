# 更新日志

本文件格式遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，
版本号遵循[语义化版本](https://semver.org/lang/zh-CN/)。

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
