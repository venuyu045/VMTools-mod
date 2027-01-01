# Venus Mc Tools (VMTools)

> 仓库：`VMTools-mod` ｜ 当前版本 **5.30.1** ｜ 支持 **Minecraft 26.3** ｜ Fabric 纯客户端模组（服务端无需安装）

Minecraft Fabric 客户端**一体化工具箱**：整合 **Game Bar 风格自由排版主页**、**路径点与传送绕过**、**生电辅助与浮空放置**、**方块/仓库透视搜索**、**容器调试标记（支持多端同步）**、**独立标记区与合作房间**、**自动逃逸**、**3D 时装（GeckoLib 5）**、**快捷标点与红石高亮**、**增强 Tab 列表与表情托盘**、**全键盘键位记忆本（兼容 MaLiLib）** 与 **橡木 / 深板岩双方块材质主题**。

> [!NOTE]
> 自 **5.0.0** 起，VMTools 合并了原来的 `VMTools`（4.1.0）、`VMFashion`（2.0.1）与 `VMPing`（0.1.0）。若从旧版升级，请务必先删除 `mods/` 中残留的 `vmfashion-*.jar` 与 `vmping-*.jar`。

---

## ✨ 核心功能

### 1. Game Bar 风格主页与自由小窗（5.27 ~ 5.30.1）
- **顶部悬浮功能栏**：整合主页徽标、实时时钟、12 项常用功能快捷按钮（左侧收藏区带金点标识、右侧普通功能区）、小组件库、编辑模式、位置锁定、主题切换（`橡木` / `深板岩`）与设置入口。
- **自由拖动与缩放浮动小窗**：标题栏拖动、右/下边缘与右下角 1:1 丝滑缩放、折叠/隐藏、滚轮滚动、Z-order 置顶；布局自动保存至 `config/toolsmod/gamebar_layout.json`。
- **路径点收藏分组独立并行小窗**：在经典「路径点」页给分组点星收藏后，主页会自动为每个收藏分组生成独立浮动小窗（按组内数量自适应高度，保留分组真实配色）。
- **编辑模式与默认驾驶舱布局**：提供对齐网格参考线、松手吸附预览、透明度切换、「仅看收藏」一键预设、整齐排布与一键重置；仍可在设置中随时切换回经典多栏路径点界面。

### 2. 路径点管理与快速传送
- **多栏工作台**：分组窗口自由拖拽、原地折叠、组内滚动、拖拽排序（⋮⋮ 手柄）、实时搜索、9 色标记、多级布局撤回（`Ctrl+Z`，最多 10 步）。
- **单分组导出与合并导入**：右键分组「导出此组」（`formatVersion=2`），导入兼容新旧格式并支持 **跳过 / 覆盖 / 新建副本** 重名合并策略。
- **传送移动检测绕过**：对 `/res tp`、`/res tpconfirm`、`/home`、`/back`、`/warp`、`/spawn` 等命令自动冻结移动包（默认 `4000ms`，可调 `2000~10000ms`），落地或跨维度重生瞬间自动提前解冻，并覆盖自动确认倒计时。
- **常用快捷**：末影箱（`/ec` 或自定义命令）、返回（`/back`）、自动确认传送、命令补全、Toast 通知与分组/单项星标收藏。

### 3. 生电辅助与建造工具
- **掉落物 / 船 / 矿车透视高亮**：支持「填充+线框 / 仅线框」双模式、独立子开关与颜色/透明度/距离/数量上限调节。
- **防推动与防减速**：可分别开启 **禁实体推动**、**禁流体推动**、**禁灵魂沙减速**（保留灵魂疾行加速与气泡柱）。
- **浮空放置（Air Place）**：对着空气按住右键在准星前方 `1.0 ~ 6.0` 格（`0.5` 步长）凭空放方块，带 1×1×1 候选预览框与占用变红提示，支持独立快捷键切换。
- **自定义快捷命令**：自动区分 `/` 命令与普通聊天/MCDR 指令，每条命令可绑定独立按键/组合键并支持 `启/停` 与一键试运行。

### 4. 方块搜索、仓库查物与容器调试标记
- **通用模糊匹配引擎**：支持精确/前缀/子串、多词 AND、中英文有序子序列与短词拼写容错。
- **方块透视搜索（`/vmtools find`）**：枚举全部已注册方块，支持多选同时透视、高对比度自动配色、分片扫描防卡帧。
- **仓库物品搜索与动态同步（`/vmtools wh`）**：直连 VMTools-Web 公开检索接口，树形展示「物品 → 仓库 → 箱子坐标与距离」，点击箱子即可穿墙呼吸高亮；玩家开箱关闭时自动增量上报箱内快照（默认开启，可关闭）。
- **容器调试标记工作台**：追踪大型机器中未完成/已完成的容器（默认勾选合成器，内置 10 种常用预设并支持搜索任意方块）；支持**半径模式**与**两点选区模式**（`设 Pos1/Pos2` 读取摄像机坐标，原生支持 Freecam / 灵魂出窍）；支持关箱自动标完成与准星手动切换；**支持多端云同步**（`/api/ping/rooms/{roomId}/container-debug`，单机/离线自动降级本地持久化）。

### 5. 独立「标记区」与合作房间
- **单机模式**：无限存储个人区域标记。
- **合作房间模式**：创建或凭房间 ID + 密码加入房间，与成员实时共享标记区（对接 `/api/coop-rooms`），适配橡木/深板岩双主题与独立快捷键。

### 6. 3D 时装（GeckoLib 5）与快捷标点
- **3D 时装与云端衣柜**：支持 Blockbench / Bedrock 几何模型、骨骼动画、发光层与 CPU 软光栅 3D 缩略图（拖拽旋转 + 双击复位）；收藏归属按 `boundUserId` 严格隔离防串号，内置「我的衣柜 / 时装商店 / 去绑定」网站外链与手动刷新按钮。
- **快捷标点与长按预览**：短按零延迟标点，长按 `>= 180ms` 进入实时预览（松手发送、右键/`Esc` 取消）；支持大箱子/床/门/伸出活塞等多方块 `VoxelShape` 合并、红石元件参数分析与穿墙高亮、实体描边、256 格拾取、单玩家屏蔽名单与同服 HTTP 中继（服务器零安装，断网自动降级本地）。

### 7. 增强 Tab、表情、设置中心与键位本
- **增强 Tab 列表**：自动剥离 `[服务器][组织]` 前缀，分组展示「玩家 / 假人」与在线/挂机/BOT 状态徽标；按住 `Tab` 点右键可固定展开交互（再次右键或 `Esc` 关闭），支持一键传送与屏蔽。
- **表情托盘**：预置 8 款气泡表情，支持 `config/toolsmod/emotes/*.png` 自定义静态图与序列帧，以及头顶 3D 弹性气泡同步。
- **统一设置中心 & 颜色自定义 & 多设备设置同步**：跨标签搜索、「仅已改」过滤、行内重置、34 项全量颜色键自定义（标点/边缘箭头/路径点/底衬等）；支持白名单多设备设置同步（严格排除 token/密码/本机路径，含 3 秒防抖与 409 冲突三选一）。
- **全键盘键位记忆本**：绘制 104 键 + 5 键鼠标布局，扫描原版/Fabric/VMTools 与 **MaLiLib 体系模组**热键，支持组合键冲突检测、自定义备忘与一键直接解绑。
- **双方块材质主题 & 16 步新手教程**：完整满配 **橡木（`OAK_WOOD`）** 与 **深板岩（`DEEPSLATE`）** 两套材质底纹与专属生物贴图；内置 16 步聚光灯图文教程（`tutorialVersion=2`），覆盖常用功能、跳转体验与 FAQ。
- **自动更新检查**：进服后静默检查最新版本并拉取跨版本更新差异摘要，聊天栏提供网站与 GitHub 直达链接（可关闭或手动检查）。

---

## 📦 安装与环境要求

### 环境要求

| 项目 | 要求 |
|---|---|
| Minecraft | **26.3**（仅此版本） |
| Java | **25+** |
| Fabric Loader | `>= 0.19.5`（推荐 `0.20.1+`） |
| Fabric API | `>= 0.165.0`（推荐 `0.165.2+26.3`） |
| **GeckoLib** | **`>= 5.5.7`（必需）** |
| Mod Menu | `>= 21.0.0`（可选，用于在模组列表打开配置） |

### 安装步骤

1. 安装 [Fabric Loader](https://fabricmc.net/)（`0.20.1+`）。
2. 将 [Fabric API](https://modrinth.com/mod/fabric-api)（`0.165.2+26.3`）与 [GeckoLib](https://modrinth.com/mod/geckolib)（`5.5.7+`）放入 `mods/`。
3. 前往 [Releases](https://github.com/venuyu045/VMTools-mod/releases) 下载最新 `vmtools-mc26.3-5.30.1.jar`（**不要**放 `*-sources.jar`）放入 `mods/`。
4. 若从 4.x / 旧版 `VMFashion` / `VMPing` 升级，**先删除** `mods/` 中旧的 `vmfashion-*.jar` 与 `vmping-*.jar`；首次启动会自动将旧配置迁移至 `config/toolsmod/`（原文件保留作回退）。

---

## ⌨️ 快捷键与常用命令

模组内置快捷键统一在 **「统一设置 → 按键绑定」** 中录制与管理（支持单键、鼠标键、多键组合、`Esc` 清除、右键清空），默认关键入口如下：

| 默认按键 / 命令 | 功能 |
|---|---|
| `M` | 打开默认主页（可在设置切换为「Game Bar 主页」或「经典路径点」） |
| `V + H` / `/vmtools home` | 打开 Game Bar 风格主页 |
| `V + M` / `/vmtools settings` | 打开统一设置中心（`/vmtools`、`/vmtools config` 同效） |
| `K` / `/vmfashion open` | 打开 3D 时装衣柜 |
| `鼠标中键` | 短按快捷标点 / 长按预览高亮（右键或 `Esc` 取消） |
| `G` / `/vmtools emote` | 打开表情托盘 |
| `/vmtools keymap` | 打开全键盘键位记忆本 |
| `/vmtools find [clear\|<词>]` | 方块搜索与透视高亮 |
| `/vmtools wh [clear\|<词>]` | 仓库物品搜索与箱子透视 |
| `/vmtools ping <clear\|mute\|unmute\|muted\|debug>` | 标点管理与单玩家屏蔽 |

> 更多快捷键（如生电辅助、容器调试标记、浮空放置、末影箱、设 Pos1/Pos2、标记区等）默认未绑定，可在「统一设置 → 按键绑定」按需绑定。

---

## 📁 数据文件

自 5.0 起所有数据统一存放于 `.minecraft/config/toolsmod/`：

```text
.minecraft/config/toolsmod/
├── config.json              # 主配置（common / waypoint / fashion / ping / technical 等）
├── gamebar_layout.json      # Game Bar 主页小窗位置、尺寸、收藏与主题布局
├── waypoints.json           # 路径点与分组数据（含 auto_backup）
├── ui_state.json            # 经典路径点窗口状态
├── container_debug.json     # 容器调试标记进度与选区（按世界+维度隔离）
├── auto_escape.json         # 虚空自动逃逸配置
├── health_monitor.json      # 血量监控逃逸配置
├── keymap_notes.json        # 全键盘键位备忘
├── session.json             # 云端认证会话
├── loadout.json             # 当前时装穿戴
├── wardrobe.json            # 衣柜收藏缓存（按用户 ID 隔离）
├── packs/                   # 时装包（official / server）
└── emotes/                  # 自定义表情 PNG / 序列帧
```

---

## 🛠️ 开发与构建

```powershell
# Windows PowerShell（需 JDK 25）
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-25.0.3.9-hotspot"
.\gradlew.bat test build --console=plain
```

构建产物位于 `build/libs/vmtools-mc26.3-<version>.jar`。

### 无头 UI 预览器（`tools/uipreview/`）

无需启动游戏即可将界面渲染为 PNG 并在浏览器中交互：

```bash
bash tools/uipreview/run.sh --all --report
bash tools/uipreview/serve.sh                # http://127.0.0.1:8765/
```

---

## 🔗 相关项目与链接

| 项目 | 说明 |
|---|---|
| [VMTools-Web](https://github.com/venuyu045/VMTools-Web) | Minecraft Bot 三引擎远程管理平台 + 时装/标点/容器调试/合作房间后端 + Android 客户端 |
| [VMFashion-mod](https://github.com/venuyu045/VMFashion-mod) | 旧版独立时装模组（5.0 起已并入 VMTools） |
| [Releases](https://github.com/venuyu045/VMTools-mod/releases) | 版本下载与 SHA-256 校验 |
| [CHANGELOG.md](CHANGELOG.md) | 完整中文变更日志 |

## 许可证

MIT License
