# Venus Mc Tools (VMTools) 5.0

> 仓库：`VMTools-mod` ｜ 当前版本 **5.0.0** ｜ 支持 **Minecraft 26.3**

Minecraft Fabric 客户端模组的**一体化工具箱**：路径点管理与快速传送、传送移动检测绕过、
逃逸小工具、3D 时装（GeckoLib）、云端衣柜同步、标点轮盘。

## ⚠️ 5.0 是一次三合一重构（升级必读）

5.0 把原来三个独立模组合并成了一个：

| 原模组 | 原版本 | 现在 |
|---|---|---|
| **VMTools**（路径点 / 传送 / 逃逸） | 4.1.0 | 并入本模组，功能不变 |
| **VMFashion**（3D 时装 / 衣柜 / 云端同步） | 2.0.1 | 并入本模组 |
| **VMPing**（标点轮盘） | 0.1.0 | 早已被 VMFashion 2.0 内置，现随之一并 |

### 升级步骤

1. **删除旧 jar**：`mods/` 下的 `vmfashion-*.jar` 与 `vmping-*.jar` 必须删掉。
   留着会与 5.0 同时注册按键与 HUD，导致启动崩溃或按键失效。
   （5.0 启动时若检测到它们会在聊天栏提示）
2. **安装 GeckoLib**：5.0 起是**必需依赖**（时装 3D 渲染引擎），
   从 [Modrinth](https://modrinth.com/mod/geckolib) 下载 5.5.7+。
3. **首次启动自动迁移数据**：旧的 `config/vmtools.json`、`config/vmtools/`、
   `config/vmfashion/` 会被搬到 `config/toolsmod/`。
   **旧文件不会被删除**（保留作回退），迁移结果会在进世界时提示。

> **只做 26.3**：5.0 不再提供 1.21.11 / 26.1 / 26.2 版本。时装用的 GeckoLib 5.x 与
> 标点用的 `HudElementRegistry` / `GuiGraphicsExtractor` 都是 26.x API，回移植等于重写。
> 旧版本分支保持冻结，仍可继续使用 4.x。

## 功能特性

### 路径点管理
- **M 键打开**管理界面，分组窗口式布局，可拖拽/缩放/折叠
- **左键点击路径点直接传送**，右键弹出编辑/复制/删除菜单
- **拖拽排序**（⋮⋮ 手柄），**搜索过滤**（实时匹配名称和命令）
- **9 色标记**，**导入/导出** JSON，**Toast 通知**

### 绕过移动检测 v3.1 新增
- 对 `/res tp` 和 `/home` 路径点传送时自动冻结移动包 3 秒
- 服务端看不到位置变化 → 延迟传送插件的 `PlayerMoveEvent` 不会触发 → 传送不被取消
- 设置页面可开关

### Back 返回
- 点击顶部 **Back** 快捷按钮 → `/back` → 回到上一个位置

### 自动确认传送
- 全局开关 + 每个路径点独立开关
- 传送后延迟自动发送确认命令（如 `/res tpconfirm`）

### 逃逸小工具
- **虚空逃逸**：Y 坐标低于阈值自动执行命令（默认 /ehomes home）
- **血量监控**：血量低于阈值自动执行命令（默认 /home）
- 各自独立配置、触发日志、可拖动窗口

### 命令补全
- 编辑路径点时命令输入框自动建议（res tp / warp / home / tpa / ehome）
- 键盘 ↑/↓ 选择，`Tab` / `Enter` 接受，`Esc` 关闭

### 顶部快捷按钮
- **末影箱** `/ec`、**发光** `/cglow`、**Back** `/back`
- 底部「逃逸」按钮进入逃逸小工具

### 3D 时装（5.0 新增，原 VMFashion）
- **K 键打开衣柜**，穿 Blockbench / Bedrock 几何模型的时装（披风、翅膀、帽子、背饰、宠物）
- **GeckoLib 5 渲染**：骨骼动画、emissive 发光层、逐面遮罩
- **云端同步**：登录一次后穿戴状态跨设备同步；网站衣柜收藏可作为筛选来源
- **时装包**：内置官方包（深渊龙翼），也支持从服务端下发或本地安装

### 标点轮盘（5.0 新增，原 VMPing / VMFashion 2.0 内置版）
- **按住鼠标中键**弹出 5 扇区轮盘（注意 / 危险 / 物品 / 集合 / 求助），松开标点
- **同服玩家实时可见**（HTTP 中继，典型延迟 100–250ms），**服务器零安装**
- **世界标记渲染**：类型图标 + 距离 + 标点者名字；屏幕外时画边缘方向箭头
- **降级可用**：中继不可用 / 单机 / 局域网 / 离线账号 → 自动退化为本地标点
- **认证复用**：与时装共用同一套 MC 账号会话，只需登录一次

## 安装

1. 安装 [Fabric Loader](https://fabricmc.net/) 0.20.1+
2. 下载 [Fabric API](https://modrinth.com/mod/fabric-api) 0.165.0+ 放入 `mods`
3. 下载 [GeckoLib](https://modrinth.com/mod/geckolib) **5.5.7+** 放入 `mods`（5.0 起必需）
4. 下载 `vmtools-mc26.3-5.0.0.jar` 放入 `mods`
5. 启动游戏

### 环境要求

| 项目 | 要求 |
|---|---|
| Minecraft | **26.3**（仅此版本） |
| Java | 25+ |
| Fabric Loader | 0.19.5+ |
| Fabric API | 0.165.0+ |
| **GeckoLib** | **5.5.7+（必需）** |
| Mod Menu | 21.0.0+（可选，装了才有「配置」按钮） |

> 界面自 4.1.0 起为**原版容器风格**，并附带无头 UI 预览器（见「开发」章节）。

## 快捷键

| 按键 | 功能 | 翻译键（**请勿改**） |
|---|---|---|
| `M` | 打开路径点管理界面 | `key.vmtools.waypoints` |
| `K` | 打开时装衣柜 | `key.vmfashion.open_wardrobe` |
| 鼠标中键 | 按住打开标点轮盘 | `key.vmfashion.ping` |

可在游戏设置 → 控制 → **Venus Mc Tools** 中修改。

> 三个键同属一个分类 `vmtools:main`。翻译键保留合并前的原名（`key.vmtools.*` /
> `key.vmfashion.*` 混用）是刻意的 —— Minecraft 把键位存成 `options.txt` 里的
> `key_<翻译键>:<键码>`，改键名会让玩家的自定义键位全部失效。

## 使用方法

### 路径点传送
1. 按 `M` 打开界面
2. 点「+ 路径点」或「+ 分组」创建
3. 左键点路径点名称 → 传送（自动冻结移动包）
4. 右键路径点 → 编辑/复制/删除

### 设置
点击底部「设置」按钮：
- **自动确认传送**：开启后可配置确认命令和延迟
- **绕过移动检测**：传送时冻结移动包

## 命令示例

| 插件 | 格式 | 示例 |
|------|------|------|
| Residence | `/res tp <名称>` | `/res tp main_city` |
| EssentialsX | `/home <名称>` | `/home base` |
| MyWarp | `/warp <名称>` | `/warp shop` |
| eHomes | `/ehomes home` | `/ehomes home` |

## 数据文件

5.0 起所有数据统一在 `config/toolsmod/` 下：

```
.minecraft/config/toolsmod/
├── config.json              # 主配置（4 区块：common / waypoint / fashion / ping）
├── waypoints.json           # 路径点
├── waypoints.backup.json    # 路径点自动备份
├── ui_state.json            # 窗口位置 / 展开状态 / 渲染顺序
├── auto_escape.json         # 自动逃逸配置（独立文件）
├── health_monitor.json      # 血量监控配置（独立文件）
├── tool_windows.json        # 工具窗口位置
├── session.json             # 认证会话（权限 600）
├── loadout.json             # 当前穿戴
├── wardrobe.json            # 网站衣柜收藏缓存
├── trusted_keys.json        # 时装包签名公钥
├── packs/                   # 时装包
│   ├── official/            # 内置官方包
│   └── server/              # 服务端下发（可重新下载）
├── cache/                   # 下载缓存
├── exports/                 # 路径点导出
├── backups/                 # 文件备份
├── diag/                    # 诊断导出
└── legacy-backup/           # 迁移时的旧数据备份
```

### 旧目录（迁移源，5.0 不会删除）

| 旧路径 | 状态 |
|---|---|
| `config/vmtools.json` | 首次启动自动迁移，**原文件保留** |
| `config/vmtools/` | 首次启动自动迁移，**原目录保留** |
| `config/vmfashion/` | 首次启动自动迁移，**原目录保留** |
| `config/vmping/` | 不迁移（配置已被 vmfashion 的 ping 子对象覆盖） |

## 技术信息

| | 1.21.11 | 26.1 | 26.2 | 26.3 |
|--|---------|------|------|------|
| Mappings | Yarn | Mojang | Mojang | Mojang |
| Loom | 1.16.2 | 1.16.3 | 1.17.7 | 1.18.4 |
| Gradle | 9.4.0 | 9.4.0 | 9.5.1 | 9.7.1 |
| Loader | 0.16.14 | 0.19.2 | 0.19.3 | 0.20.1 |
| 输入层 | GLFW | GLFW | GLFW | SDL |
| Mixin | 0.8.7 | 0.8.7 | 0.8.7 | 0.8.7 |

## 界面风格

界面统一用 **Minecraft 原版容器风格**（物品栏 / 箱子那种）：浅灰面板 `#C6C6C6` +
黑外框 + 白高光 + 深灰阴影 + 像素圆角，列表区是凹陷的物品格，按钮和输入框直接用原版
`widget/button.png` / `widget/text_field.png` 九宫格精灵图。

配色不是"看着像"，是从客户端 jar 的 `assets/minecraft/textures/gui/container/inventory.png`
里**逐像素量出来**的（见 `gui/VanillaStyle.java` 的注释）。浅色底上的文字一律不带阴影 ——
原版阴影色是"颜色除以 4"，深灰字的阴影接近纯黑，压在浅灰面板上会糊成脏边。

## 开发

### UI 预览器（`tools/uipreview/`）

不用启动游戏、不用显卡就能把界面渲染成 PNG，并且能在浏览器里**真的点**：

```bash
bash tools/uipreview/run.sh --all --report   # 所有场景出图 + 布局自检
bash tools/uipreview/serve.sh                # http://127.0.0.1:8765/ 交互
```

原理：MC 26.x 是提取式渲染（`extractRenderState` 只往渲染状态写命令、不碰 GL），
把 `GuiGraphicsExtractor` 换成录制器，产出命令列表后用 Java2D 重放成图。
**生产代码一行不用改**，布局和绘制全部由界面自己算，所以预览图上的坐标就是游戏里的坐标。

改界面时：改一行 → 重跑 `run.sh` → 看图。比开游戏快两个数量级。

移植到别的项目见 [`tools/uipreview/PORTING.md`](tools/uipreview/PORTING.md)。

## 许可证

MIT License

## 相关项目

Venus 的 Minecraft 模组/平台（同一套命名与工程规范）：

| 项目 | 说明 |
|---|---|
| [VMFashion-mod](https://github.com/venuyu045/VMFashion-mod) | 纯客户端时装模组（Bedrock 3D 时装 / 云端衣柜） |
| [VMPing-mod](https://github.com/venuyu045/VMPing-mod) | 纯客户端标点轮盘（中键标点，服务器零安装） |
| [VMTools-Web](https://github.com/venuyu045/VMTools-Web) | Minecraft Bot 远程管理平台 + 时装/标点中继后端 |

## 链接

- [GitHub](https://github.com/venuyu045/VMTools-mod)
- [Releases](https://github.com/venuyu045/VMTools-mod/releases)
