# R11 全量透视 / 框体颜色盘点表（v5.13.1 实际模块）

> 分支：`feat/mod-b-color-sync-guide`（基于 `bf23954` = release v5.13.1）。
> 扫描范围：`src/client/java`（`grep -rnE "Highlight|ESP|Outline|BoundingBox|Render|Overlay|Indicator|color"` 逐项核对）。
> 结论先说：v5.13.1 **实际存在** 的渲染 / 标注模块见下表；`PingWheelScreen` 已不存在、也没有实体透视 / 矿石透视等虚构模块。

## 一、v5.13.1 实际存在的渲染 / 标注模块

| 模块（类名） | 画什么 | 改造前颜色来源（v5.13.1 源码） | 改造后同步键 |
|---|---|---|---|
| `PingRenderer` · 世界标点（定位针 / 实体徽章） | 屏幕空间定位针（`pin_dot/pin_core/pin_ring` 贴图）+ 实体徽章（`pin_badge_bg/border`） | 类型色 `PingKind.color()`；文字 `0xFFF4F6FA`；胶囊底衬 `0x8C0D1017`；玩家名 `0xFFB8C0CC`；徽章底衬 `0xDC131720`；核心 `0xFFFFFFFF`；预览底衬 `0xB80D1017`；预览提示 `0xFF8C96A6`；次要文字 `0xFF9BA5B4` | `colors.ping.kind.{default,danger,item,go,help}` + `colors.ping.default`；`colors.ping.marker.{text,backdrop,name,badgeBg,core,muted,previewBackdrop,previewHint}` |
| `PingRenderer` · 长按预览 HUD | 准星信息浮窗（方块名 / 距离 / 红石参数） | 同上 + 红石高亮色 `RedstoneBlockAnalyzer.highlightColor(active)` | `colors.ping.marker.previewBackdrop/previewHint/text/muted`、`colors.redstone.*` |
| `EdgeIndicator` · 边缘箭头 + 距离文字 | 屏幕外 / 背后标点的边缘方向箭头（`edge_arrow.png` 贴图）；距离文字 | 箭头 `PingKind.color()`；文字 `0xFFF4F6FA`；文字底衬 `0x800D1017` | `colors.ping.kind.*`、`colors.ping.edge.{text,backdrop}` |
| `StatusOverlay` · 连接状态角标 | 屏幕右下角状态文字 + 底衬（认证中/降级/未连接） | 底衬 `0x66000000`；待认证 `0xFFFFD24D`；警示 `0xFFFF8A65`；灰 `0xFFBBBBBB` | `colors.ping.status.{backdrop,pending,warning,muted}` |
| `WorldHighlightRenderer` · 方块标点 3D 透视（v5.13.1 新增） | 方块标点 `VoxelShape` 轮廓线 + 半透填充；预览方块；实体包围盒兜底线框 | 类型色 `PingKind.color()` / 红石高亮色；线 alpha `0.92×alpha`、填充 `0.18×alpha`（预览 `0.22×pulse`） | **`colors.worldHighlight.line` / `colors.worldHighlight.fill`**（留空=跟随类型/红石色，null 不改变原行为）+ `colors.ping.kind.*` + `colors.redstone.*` |
| `DroppedItemHighlightRenderer` · 掉落物 / 船 / 矿车透视（v5.13.1 新增） | 掉落物 0.38 格居中立方体、船/矿车实体包围盒；半透填充 + 轮廓线 | `TechnicalSettings.droppedItemColorHex` `#FFAA00`、`boatColorHex` `#38BDF8`、`minecartColorHex` `#4ADE80`；`toArgb(rgb, alpha)` 必须 `0xFF000000 \\| rgb` 补 Alpha | `technical.droppedItemColorHex` / `technical.boatColorHex` / `technical.minecartColorHex`（已列入 `ColorSettings.SYNC_KEYS`） |
| `RedstoneBlockAnalyzer` · 红石高亮色 | 红石元件状态分析的高亮色（给标点/透视共用） | `COLOR_ACTIVE 0xFFFF4A3D`、`COLOR_INACTIVE 0xFFD97724` | `colors.redstone.{active,inactive}` |
| `WaypointColor`（枚举，9 色） | 路径点 / 分组颜色选择器色块（`getARGB()` 统一入口） | 枚举硬编码 9 色（`0xFF5555` 等） | `colors.waypoint.{red,orange,yellow,green,cyan,blue,purple,white,gray}` |
| `PingHighlightTracker` · 实体描边 | 被标中实体的发光描边（`EntityRendererMixin` / `MinecraftEntityGlowMixin` 读取它） | `PingKind.color()` | `colors.ping.kind.*`（改走 `ColorSettings.pingKindColor()`） |
| `VanillaStyle` / `ThemePalette` / 其它界面色板 | 7 套主题的 UI 面板 / 按钮 / 槽位共享色板 | 主题设计令牌（非“标注色”） | 未纳入 R11（主题由 `common.uiTheme` 管） |
| `CosmeticRenderDispatcher` / `GeoModelRenderer` / `FirstPersonRenderer` / `CosmeticAssets` | 3D 时装模型（GeckoLib） | 贴图 / 模型资源，无颜色配置 | 无 R11 颜色 |

## 二、v5.13.1 已移除 / 明确不存在的模块（不编造）

- **`PingWheelScreen` 在 v5.13.1 不存在**：v5.13.1 的 `PingAction` 是「按下即发」的纯标点触发器（注释明确写“不弹出任何拦截视角的轮盘界面”），全仓库无 `PingWheelScreen` / `WheelGeometry` 类；`PingSettings.UI.WHEEL_*` 也只是无调用方的旧常量。→ 因此**不迁移** `colors.ping.wheel.*` 死键，也不建不存在的类。
- 实体透视（Entity ESP）、物品透视（Item ESP）、矿石透视（Ore ESP）、容器框、标记区框、区块框、调试框 —— `src/client/java` **没有任何实现**（无类名、无调用点、无配置键）；不要编造类名。

## 三、`ColorSettings.SYNC_KEYS`（36 条，设置同步白名单逐项对应）

- `colors.ping.default` + `colors.ping.kind.{default,danger,item,go,help}` — 5 种标点类型色 + 总色回退
- `colors.ping.marker.{text,backdrop,name,badgeBg,core,muted,previewBackdrop,previewHint}` — PingRenderer 标签 / 徽章 / 预览
- `colors.ping.edge.{text,backdrop}` — EdgeIndicator
- `colors.ping.status.{backdrop,pending,warning,muted}` — StatusOverlay
- `colors.worldHighlight.{line,fill}` — WorldHighlightRenderer 方块标点透视色（留空=跟随类型色）
- `colors.redstone.{active,inactive}` — RedstoneBlockAnalyzer 高亮色
- `colors.waypoint.{red,orange,yellow,green,cyan,blue,purple,white,gray}` — WaypointColor 9 色
- `technical.{droppedItemColorHex,boatColorHex,minecartColorHex}` — v5.13.1 TechnicalSettings 掉落物/船/矿车透视色

## 四、GUI 入口（v5.13.1 主题适配）

- `ColorSettingsScreen`（`common/gui`）：常用 13 行 EditBox（`#RRGGBB` / `#AARRGGBB`，留空=默认色）+「恢复全部默认色」+「完成」；
  全部按钮用 `ThemedButton`，面板/文字用 `VanillaStyle.palette()`（`ThemePalette`），**7 套主题（含橡木 OAK_WOOD）自动适配**。
- 入口由统一设置页加一个 `ThemedButton` 调 `ColorSettingsScreen.open(this)`（精确片段见 `docs/INTEGRATION_MOD_B.md` §3，尽量不直接改 UnifiedConfigScreen）。
- `ToolsConfig.getColors()` / `setColors()` / `sanitize()` 内 `colors.refreshCache()`；`ColorSettings.refreshCache()` 把字符串解析为 `static volatile int` 缓存，渲染每帧只调用 getter，**不做 parse**。
- `ColorValue` 是纯逻辑工具（`#RRGGBB` / `#AARRGGBB` / 可无 `#` / 非法返回 `INVALID`）；`ColorValue.multiplyAlpha` 与旧 `WorldProjector.withAlpha` 同语义（乘 alpha）。
- 编辑器热路径全程 `ColorSettings.pingKindColor(kind)` / `pingMarkerText()` 等 static volatile 缓存；`resetAllOverrides()` 清 override 并立刻刷新。
