# VMTools-mod 四套生图方块主题与生物阵容设计文档

> 日期：2026-12-26
> 状态：已确认，实施中

## 1. 目标

1. 删除 `UiTheme` 中除橡木风格（`OAK_WOOD`）以外的全部 6 套风格（包括 `MC_VANILLA`、`DARK_GREEN`、`FROST_BLUE`、`AMETHYST`、`GOLD_OBSIDIAN`、`IVORY_LIGHT`）。
2. 新增 3 套采用与橡木风格同样生图方式的方块材质主题：
   - **深板岩风格（`DEEPSLATE`）**：主世界深层，配 **主世界敌对生物**
   - **地狱岩风格（`NETHERRACK`）**：下界，配 **下界生物**
   - **末地石风格（`END_STONE`）**：末地，配 **末地生物**
3. **默认主题改为 `OAK_WOOD`**；历史配置中的旧主题 ID 在 `UiTheme.byId()` 中安全回退为 `OAK_WOOD`。
4. 底层保留贴图缺失/关闭自定义皮肤/单测无资源管理器时的矢量回退，保证不崩溃。
5. 将散落在 11 个文件共 51 处的 `isOakTheme()` 硬编码分支重构为数据驱动的 `BlockThemeAssets` + `BlockThemeRenderer`。

## 2. 材质、角铁与内页配色

| 维度 | 橡木 `OAK_WOOD` | 深板岩 `DEEPSLATE` | 地狱岩 `NETHERRACK` | 末地石 `END_STONE` |
|---|---|---|---|---|
| 底纹（4 张，256×256 RGB） | `planks` / `planks_mid` / `planks_dark` / `parchment`（复用） | 深板岩砖 / 磨制深板岩 / 暗圆石深板岩 / 深石板纸面 | 地狱岩 / 下界砖 / 暗焦下界岩 / 焦褐羊皮纸 | 末地石砖 / 多孔末地石 / 紫珀暗石 / 浅紫米羊皮纸 |
| 角铁饰件 | 金色角铁 + 铆钉 | 精铁/幽匿青角铁 | 下界金/炙熔角铁 | 紫珀金边角铁 |
| 内页文字体系 | 浅底深棕字 `#3B2210` | **深色石板 `#232830` 配浅灰白字 `#E6ECF2` + 幽匿青 `#38BDF8`** | 焦褐纸 `#EAD2BC` 配深褐字 `#33140E` | 浅紫米纸 `#F2EED9` 配深紫褐字 `#2A1C3A` |
| 滑条能量条 | 红石红 | 幽匿青 | 烈焰熔岩橙 | 紫水晶/末影紫 |

## 3. 44 槽零重复生物阵容

| 槽位 | 橡木（友好） | 深板岩（主世界敌对） | 地狱岩（下界） | 末地石（末地） |
|---|---|---|---|---|
| `settingsTopLeft` (方) | 村民 ♻️ | 骷髅 | 猪灵抱金锭 | 潜影贝（开壳探头） |
| `settingsTopRight` (小) | 小白鸡 ♻️ | 蠹虫 | 小岩浆怪 | 小末影人（捧紫颂花） |
| `settingsBottomRight` (大) | 铁傀儡 ♻️ | 监守者 Warden | 凋灵 Wither（Q版） | 末影龙（Q版盘坐） |
| `keymapTopRight` (横) | 橘白小猫 ♻️ | 蜘蛛 | 炽足兽（蜷坐） | 闭壳潜影贝（静卧） |
| `keymapBottomRight` (高) | 坐姿小狼 | 女巫 | 凋灵骷髅（持石剑） | 末影人（抱书）♻️ |
| `waypointGroup1` (方) | 小蜜蜂 | 苦力怕 ♻️ | 烈焰人（迷你） | 潜影贝（漂浮发弹） |
| `waypointGroup2` (横) | 睡着狐狸 ♻️ | 幻翼（俯卧折翅） | 疣猪兽（趴卧） | 末影龙（Q版卧睡） |
| `waypointBottom` (扁) | 粉色美西螈 ♻️ | 史莱姆 | 僵尸疣猪兽 Zoglin | 末影螨（排排爬） |
| `wardrobeRight` (悬浮) | 悦灵 ♻️ | 恼鬼 Vex | 恶魂 Ghast（Q版飘浮） | 末影水晶（悬浮） |
| `tutorialTopLeft` (方) | 小青蛙 | 僵尸 ♻️ | 僵尸猪灵 | 末影人（抱末地石） |
| `tutorialTopRight` (小) | 鹦鹉 ♻️ | 流浪者 Stray | 猪灵蛮兵（挥金斧） | 迷你末影龙（Q版展翅） |

合计：复用 15 张现有 PNG（4 底纹 + 11 精灵），新生成 45 张 PNG（12 底纹 + 33 精灵），共 60 张贴图。

## 4. 架构与验证

- `UiTheme.java`：枚举 4 项（默认 `OAK_WOOD`）。
- `ThemePalette.java`：4 套令牌，含面板、头带、槽位、展示台、内页与按钮/滑条/角铁/文字完整语义色。
- `BlockThemeAssets.java`：每套主题的不可变贴图描述表（路径、原始像素宽高、装饰物品、专属样式参数）。
- `BlockThemeRenderer.java`：数据驱动绘制器，替换 `OakThemeRenderer`。
- 单元测试：`UiThemeTest`（4 主题与旧 ID 回退）+ `BlockThemeAssetsTest`（校验磁盘上 60 张贴图全部存在、PNG 尺寸与代码常量严格一致、无重复路径）。
- 版本与部署：按 `GEMINI.md` 将 `mod_version` 从 `5.13.1` 递增至 `5.14.0`，JDK 25 执行 `.\gradlew.bat test build --console=plain` 并部署到 `D:\pcl2\profiles\RO 26.3\mods`。

## 5. 资产生成进度（2026-12-26）

> 2026-12-26 决策更新：**现阶段只开放橡木（15/15）与深板岩（15/15）两套 100% 满配主题（5.14.3）**；地狱岩与末地石暂缓搁置（配置定义可通过 git 历史 `5.14.2` 直接恢复，`end_stone/end_stone_enderman_book.png` 仍保留在资源目录）。

当前开放主题完成度 **30 / 30**（另保留暂缓的末地石迁入图 1 张）：

- **橡木（15/15）✅ 全满配上线**：底纹 4/4 + 精灵 11/11（新增 `oak_wolf` 144×148、`oak_bee` 132×140、`oak_frog` 156×131）
- **深板岩（15/15）✅ 全满配上线**：
  - ✅ 底纹 4/4：`deepslate_bricks`、`deepslate_mid`、`deepslate_dark`、`deepslate_sheet`
  - ✅ 精灵 11/11：`deepslate_skeleton` (156×160)、`deepslate_silverfish` (148×102)、`deepslate_warden` (166×160)、`deepslate_spider` (159×124)、`deepslate_witch` (107×176)、`deepslate_phantom` (172×92)、`deepslate_slime` (150×116)、`deepslate_vex` (148×111)、`deepslate_creeper` (142×148 迁入)、`deepslate_zombie` (160×137 迁入)、`deepslate_stray` (111×176)
- **地狱岩（搁置）**：待后续补齐 4 底纹 + 11 精灵后恢复
- **末地石（搁置）**：已保留 `end_stone_enderman_book` (130×176)；待后续补齐 4 底纹 + 10 精灵后恢复
