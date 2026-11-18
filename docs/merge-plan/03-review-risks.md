# toolsmod 5.0 合并方案 —— 需求审视与风险报告

> 撰写人：技术负责人（Lead）
> 日期：2026-11-18
> 立场：用户明确要求"审视我的需求，发现盲区直接指出，不要盲从"。本文按此执行 —— **先说结论：用户的原始想法方向对，但前提有一处事实错误，且遗漏了三个会导致返工的边界情况。**

---

## 0. 结论先行（TL;DR）

| # | 结论 | 严重程度 |
|---|---|---|
| 1 | **"三合一"的前提不成立**：VMFashion v2.0 已经把 VMPing 整个吃进去了（`com.venus.vmfashion.ping.*`），且实现是独立版的**超集**。实际要做的是**二合一**，VMPing 仓库应当归档而不是参与合并。 | 🔴 阻塞性（影响工作量估算 40%） |
| 2 | **合并会让路径点功能被迫依赖 GeckoLib**。VMTools 目前零外部依赖，合并后只想用路径点的玩家也必须装 GeckoLib 5.5.7，否则整个 mod 加载失败。 | 🔴 高（影响所有玩家） |
| 3 | **mod id 变更 = 一次不兼容升级**。旧 jar 不删会与新 jar 同时存在，导致按键/HUD/mixin 重复注册；旧配置目录不会被识别，玩家数据"看起来丢了"。必须设计升级路径。 | 🔴 高（影响所有存量玩家） |
| 4 | VMFashion 工作区有 **49 项未提交改动**（含 4 个新类）。在这些改动之上合并，等于把未验证代码混进重构，出问题无法二分定位。 | 🟡 中（影响可维护性） |
| 5 | **当前环境无法编译验证**：容器只有 JDK 17，项目要求 `release = 25`，且没有 `java` 命令。方案落地后必须换环境验证，否则"可直接运行"无法保证。 | 🟡 中（影响交付质量） |
| 6 | 版本号 5.0 本身合理，但**不建议把 mod id 改成 `toolsmod`** —— 会同时丢失两个 mod 的身份与 Mod Menu 入口。 | 🟡 中（影响体验） |

**我的推荐**：采用**方案 A'（单 jar 全量合并，GeckoLib 保持 `depends`）**，但**分两阶段走**：先做**阶段一 = Tools + 标点合并（不碰 GeckoLib、不引入任何新依赖）**，验证通过后再做**阶段二 = 并入时装（引入 GeckoLib）**。理由见 §3。

> 📌 我原本推荐"方案 D（GeckoLib 软依赖）"，经实测代码后已**自我推翻** —— 详见盲区 2 与 §3 方案 D 的修正说明。软依赖需要重建整套几何中间表示，成本远超收益。

---

## 1. 需求盲区清单

### 盲区 1：你以为要合三个，其实只剩两个

- **盲区**：你说"把 ping、fashion、tools 三个 mod 合成一个"。但 VMFashion 的 git 历史里有这条提交：
  ```
  4680741 feat(ping): v2.0 合订版 —— VMPing 标点功能并入时装模组
  ```
  并且 `VMFashion-mod/docs/ping.md` 开头明确写：
  > v2.0 起，独立模组 VMPing 的标点功能并入 VMFashion……独立版 VMPing 的仓库保持原样、**不再更新**

- **为什么是坑**：如果你按"三合一"排期，会把 37 个 VMPing 文件当成待迁移资产去处理，实际其中 **全部都是重复劳动**，而且盲目搬运会**把已修复的 bug 搬回来**（见下方证据）。
- **证据（已实测 diff）**：
  - `PingStore`：VMFashion 用 `AtomicLong.accumulateAndGet` 修掉了 VMPing `volatile long` 先查后改的并发缺陷，还新增 `isRoomReset()` 处理"房间被服务端回收后 seq 从 0 重来"导致**永远收不到标点**的 bug。VMPing 版本这两处都没有。
  - `MinecraftPickBlockMixin`：VMFashion 版修了一个真 bug —— 26.3 的 `Minecraft#tick()` 只在 `gui.screen() == null` 时调 `handleKeybinds()`，而轮盘是在 tick **末尾**才打开，所以"只看 `isOpen()`"的守卫**永远不会生效**，每次标点都会顺带选取方块。VMFashion 加了 `pingKey.isDown()` 兜住这一帧。
  - 测试：VMFashion 的 ping 测试比 VMPing 多出 `PollGuardTest`、`WheelClosePolicyTest`、`WheelRadiusFitTest` 三个。
- **建议**：**VMPing-mod 仓库归档（Archive），不参与合并**。合并工作的输入只有 VMTools-mod + VMFashion-mod 两个仓库。VMPing 的 37 个文件只作为"差异比对基线"使用，不作为迁移源。

### 盲区 2：合并 = 路径点玩家被迫安装 GeckoLib

- **盲区**：VMTools 当前 `build.gradle` 的 dependencies 只有 minecraft / loader / fabric-api，**零第三方 mod 依赖**。VMFashion 的 `fabric.mod.json` 里有：
  ```json
  "depends": { "geckolib": ">=5.5.7" }
  ```
  合并成单 jar 后，这个 `depends` 必然跟着来 —— 因为 `depends` 是**模组级**的，不是类级别的。
- **为什么是坑**：GeckoLib 是**运行期硬依赖**（不是可选的）。玩家不装 GeckoLib，Fabric Loader 会直接拒绝加载整个合并后的 mod，**连路径点都用不了**。等于把"只想用路径点"的玩家的门槛从"0 个前置"提高到"1 个前置 mod + 一次额外下载"。
- **补充数据**（已实测）：GeckoLib 的直接 import 只有 4 个文件：
  ```
  render/CosmeticAssets.java
  render/EmissiveMask.java
  render/anim/AnimationFrame.java
  render/GeoModelRenderer.java
  ```
  但通过渲染链会扩散到 **14 个类**（含 `WardrobeScreen`、`VMFashionClient`、`FashionCommand`、`AssetSyncService`、`ConfigReloader` 等）。
- **建议**：**接受 GeckoLib 硬依赖（保留 `depends`）**。
  > 🔴 **本节经交叉评审后已修正。** 我最初建议做"软依赖"（`suggests` + 运行时降级），但实测代码后确认成本被严重低估，结论应当推翻：
  >
  > 1. **GeckoLib 类型直接暴露在 public API 上**，不是"包一层就能隔开"的：
  >    - `CosmeticAssets.Entry` 是 `public record Entry(BakedGeoModel model, ...)` —— `BakedGeoModel` 是 GeckoLib 类型，且有 **10 处调用点**（`FirstPersonRenderer`、`CosmeticRenderDispatcher`、`AnimationCache`、`WardrobeScreen`、`FashionCommand`、`DiagExporter`、`EmissiveMask`）；
  >    - `EmissiveMask.isEmissive(GeoQuad quad)` —— 参数是 GeckoLib 类型；
  >    - `GeoModelRenderer.render(BakedGeoModel, PoseStack.Pose, VertexConsumer, ...)` —— 3 个 public 重载全部以 `BakedGeoModel` 为参数。
  > 2. **要做软依赖，必须重建一套"几何中间表示"**（自定义 Bone/Quad/Vertex 结构 + 烘焙后转换）。而 `GeoModelRenderer` 的设计目标明写是"稳态零分配"（复用 scratch 对象、避免每帧 new），中间表示会引入每件时装一份的额外对象分配，**直接破坏渲染性能目标**。
  > 3. 估算改动量 **400~600 行 + 丧失静态类型检查**，且必须用 `Class.forName` 探测而非 `isModLoaded("geckolib")`（后者只证明"有个叫 geckolib 的 mod"，不证明"它的类真能加载"）。
  > 4. **代价对比悬殊**：省下的是玩家一个约 1.5MB 的依赖（GeckoLib 是 Minecraft 生态最普及的渲染库之一，装了任何用 GeckoLib 的模组就已经有了）；付出的是渲染性能 + 数百行高风险重构。
  > 5. `depends` 反而**体验更好**：Fabric Loader 会明确提示"缺少依赖 geckolib >= 5.5.7"，玩家知道该装什么；"静默降级"会让玩家以为时装功能坏了。
  >
  > **修正后的结论**：`fabric.mod.json` 保留 `"geckolib": ">=5.5.7"` 进 `depends`；但**必须在 CHANGELOG 与 Modrinth 页面显著位置写明"5.0 起需要 GeckoLib"**，这是对玩家的必要告知义务。
  >
  > 📌 精确数据更正：GeckoLib **硬 import 只有 4 个文件**（`CosmeticAssets`、`EmissiveMask`、`GeoModelRenderer`、`anim/AnimationFrame`），此前"9 个"的说法把注释提及也算进去了，不准确。

### 盲区 3：mod id 变更是一次不兼容升级，不是"改个名字"

- **盲区**：三个 mod 现在的身份是：

  | 仓库 | mod id | 产物文件名 | 配置位置 |
  |---|---|---|---|
  | VMTools-mod | `vmtools` | `vmtools-mc26.3-4.1.0.jar` | `config/vmtools.json` + `config/vmtools/` |
  | VMFashion-mod | `vmfashion` | `vmfashion-mc26.3-2.0.1.jar` | `config/vmfashion/config.json` + `config/vmfashion/` |
  | VMPing-mod | `vmping` | `vmping-mc26.3-0.1.0.jar` | `config/vmping/config.json` + `config/vmping/session.json` |

- **为什么是坑**：如果新 mod 叫 `toolsmod`，会同时踩三个坑：
  1. **旧 jar 不会被自动移除**。玩家把新 jar 丢进 mods 目录，旧的三个 jar 还在 → 按键注册两次（`KeyMapping.Category.register` 对同一 ID 重复调用会抛 `IllegalArgumentException`）、HUD 元素画两遍、mixin 注入两次（`LocalPlayerMixin` 双份、`GameRendererMixin` 双份）。**大概率直接崩在启动阶段**，而且报错信息对普通玩家完全不可读。
  2. **配置目录不认**。新 mod 读 `config/toolsmod/`，而玩家的路径点还在 `config/vmtools/waypoints.json`、时装包还在 `config/vmfashion/packs/`（可能几百 MB）。玩家感知就是"我的路径点全没了"。
  3. **Mod Menu 配置入口消失**。当前只有 VMFashion 有 modmenu entrypoint（VMTools **完全没有** ModMenu 集成 —— 已确认 `VMTools-mod/src/main/resources/fabric.mod.json` 里没有 `modmenu` 段，也没有 `ModMenuIntegration` 类）。
- **建议**：
  - mod id **沿用 `vmtools`**（不是 `toolsmod`）。理由：① 保住 VMTools 的 4.x → 5.0 版本连续性，玩家认知上就是"VMTools 升级"；② 保住路径点数据目录天然被识别；③ `vmtools` 这个名字本来就是"工具箱"语义，时装和标点作为工具箱里的模块完全自洽。
  - 启动时做**旧 mod 残留检测**：用 `FabricLoader.getInstance().isModLoaded("vmfashion")` / `isModLoaded("vmping")` 检测，若存在则在聊天栏打醒目警告 + 引导删除旧 jar。
  - 启动时做**旧目录迁移**：见 `01-architecture.md` 的迁移设计。

### 盲区 4：在 49 项未提交改动之上做合并

- **盲区**：`VMFashion-mod` 工作区当前状态：
  ```
  37 个已修改文件 + 12 个未跟踪文件 = 49 项
  新增类：ping/core/PollGuard.java、render/anim/Easing.java、
          util/ConcurrentCooldown.java、util/InFlightDeduplicator.java
  未跟踪文档：ROADMAP.md、docs/known-issues.md、docs/release-smoke.md
  ```
- **为什么是坑**：合并重构会产生**几百个文件的移动和改包名**。如果基线本身是脏的，一旦编译失败或行为异常，你无法区分"是我搬错了"还是"是那 49 项改动本身有问题"。这会让排错成本翻倍。
- **建议**：**先把这 49 项改动提交或 stash**，在干净基线上开合并分支。这也符合项目 `CLAUDE.md` 的 Git 约定。如果这 49 项改动还没验证过，那更应该先单独验证再合并。

### 盲区 5：当前环境无法编译验证

- **盲区**：本容器 `java -version` → `command not found`；`/opt/jdk/bin/javac -version` → **17.0.21**。而三个项目的 `build.gradle` 都是：
  ```gradle
  tasks.withType(JavaCompile).configureEach { it.options.release = 25 }
  sourceCompatibility = JavaVersion.VERSION_25
  ```
  MC 26.3 本身也要求 Java 25。
- **为什么是坑**：用户要求"确保代码可直接运行"。但**这个环境跑不了构建**，任何"已验证通过"的说法都是假的。
- **建议**：
  - 本方案的产出定位为**设计文档 + 可落地代码骨架**，不宣称"已编译通过"。
  - 落地执行必须在有 **JDK 25** 的环境（项目 `CLAUDE.md` 里记录的是 Windows 路径 `/c/Program Files/Eclipse Adoptium/jdk-25.0.3.9-hotspot`）。
  - 第一阶段验收标准里必须包含"`./gradlew build` 两个版本都 BUILD SUCCESSFUL"。

### 盲区 6：版本号 5.0 的语义不自洽

- **盲区**：VMTools 当前 `4.1.0`，VMFashion 当前 `2.0.1`。合并后叫 `5.0`，从 VMTools 看是"主版本 +1"（重大重构，符合 `CLAUDE.md` 的语义化版本约定）；但从 VMFashion 看是"从 2.0.1 跳到 5.0"。
- **为什么是坑**：如果 mod id 沿用 `vmtools`，玩家看到"VMTools 5.0"会以为是路径点功能的小升级，**不会预期到界面里突然多了衣柜和标点**。而且 VMFashion 的老用户会发现自己的 mod **消失了**（被合并进 VMTools），不知道该装什么。
- **建议**：
  - 版本号用 `5.0.0`（沿用 VMTools 序列，语义化正确）。
  - **发布说明必须写清楚**："VMFashion 2.0.1 和 VMPing 0.1.0 已并入 VMTools 5.0，请删除旧的 `vmfashion-*.jar` 和 `vmping-*.jar`"。
  - 在 VMFashion / VMPing 仓库的 README 顶部加 deprecation 横幅，指向 VMTools。

### 盲区 7："双版本同步"规则在合并后部分失效

- **盲区**：`CLAUDE.md` 强制规定"每次修改必须同时更新 `vmtools/`（1.21.11）和 `vmtools-26.1/`（26.1）"。但实际情况是：
  - VMTools 有 5 个分支：`main`(1.21.11) / `mc-1.21.6` / `mc-26.1` / `mc-26.2` / `mc-26.3`
  - VMFashion **只有 `main` 分支，且就是 26.3**
  - VMPing 只有 `main` 分支（26.3）
- **为什么是坑**：合并后的 mod 要覆盖 5 个 MC 版本，但时装和标点功能**只在 26.3 上存在**。这意味着 1.21.11 分支的合并后 mod 只能有路径点功能 —— 要么放弃多版本，要么维护"功能矩阵不一致的多版本"。
- **建议**：明确决策 —— **合并后的 5.0 只做 26.3**。理由：时装用的 GeckoLib 5.x 和标点用的 `HudElementRegistry`/`GuiGraphicsExtractor` 都是 26.x API，往 1.21.11 移植等于重写。`CLAUDE.md` 的"双版本"规则应该更新为"26.3 单一版本 + 旧版本分支冻结"。

### 盲区 8：单点故障 —— 一个 jar 挂了全挂

- **盲区**：现在三个 jar 互相隔离，时装渲染崩了不影响路径点。合并后，一个 mixin 注入失败、一个静态初始化异常，**整个 mod 加载失败，所有功能全丢**。
- **为什么是坑**：合并后 mixin 从 3 个（vmtools 1 + vmping 2）变成 **16 个**（vmtools 1 + vmfashion 15）。注入点越多，随 MC 小版本更新而失效的概率越高。
- **补充数据**（已实测）：三份 mixins.json 合并去重后 = 16 个 client mixin：
  - `vmtools`：1 个（`LocalPlayerMixin`，`defaultRequire: 1`）
  - `vmfashion`：15 个（含 `ping.GameRendererMixin`、`ping.MinecraftPickBlockMixin`，`defaultRequire: 0`）
  - `vmping`：2 个 —— **已被 vmfashion 的 ping.* 完全覆盖，丢弃**
- **建议**：
  - 合并后 `injectors.defaultRequire` 取 **0**（跟随 VMFashion 的保守设置）。`1` 意味着任一注入点找不到就抛异常，16 个注入点全部 `require=1` 会让启动脆弱性放大 16 倍。
  - 每个子系统的初始化用 `try/catch` 隔离（VMFashion 的 `shutdownQuietly` 已经是这个范式，可以扩展到初始化阶段）。
  - 保留"安全模式"：配置里加 `disabledModules: ["fashion","ping"]`，出问题时玩家能关掉子系统自救。

### 盲区 9：发布渠道与仓库治理没说清

- **盲区**：你说"不同工作群里面的三个 mod"，暗示它们是三个独立项目/三个 GitHub 仓库：
  ```
  https://github.com/venuyu045/VMTools-mod
  https://github.com/venuyu045/VMFashion-mod
  https://github.com/venuyu045/VMPing-mod
  ```
- **为什么是坑**：合并后这三个仓库怎么办？如果都继续留着，玩家会困惑"到底装哪个"；如果直接删，历史 issue/Release/下载链接全断。
- **建议**：
  - `VMTools-mod` 作为**唯一活跃仓库**，承载 5.0 及以后。
  - `VMFashion-mod` / `VMPing-mod` 设为 **Archived（只读）**，README 顶部加醒目迁移说明，最后一个 Release 的说明里写"请迁移到 VMTools 5.0"。
  - **不要删仓库**，保留历史与下载。

### 盲区 10：标点功能与时装认证是强耦合的，"独立模块"没那么独立

- **盲区**：可能以为 ping 是独立子系统，随手搬过去就行。实际上 `PingAuthBridge` 的实现是：
  ```java
  public CompletableFuture<FashionAuth.Session> ensureSession() {
      return SyncService.getInstance().ensureSession();
  }
  ```
  `PingRelay` 构造时注入 `PingAuthBridge`，`PingService` 持有它。也就是说**标点复用时装账号体系的 token**，没有时装认证就没有多人标点（只剩本地标点）。
- **为什么是坑**：如果采用"方案 C：只合并 Tools + 标点，时装独立"，那么标点的多人同步能力会**退化成纯本地** —— 因为它依赖 `SyncService.ensureSession()`。这直接违背方案 C 的初衷。
- **建议**：这正是**不能选方案 C** 的硬理由。要么全并（保留认证链），要么三个都不并。

---

## 2. 合并的收益 vs 代价（量化）

### 2.1 现状 vs 合并后

| 维度 | 现状（三个 jar） | 合并后（单 jar） | 变化 |
|---|---|---|---|
| jar 数量 | 3 | 1 | ✅ -2 |
| 外部前置依赖 | GeckoLib（仅时装需要） | GeckoLib（**全部功能需要**） | ❌ 恶化 |
| 配置目录数 | 3（`vmtools/`、`vmfashion/`、`vmping/`） | 1 | ✅ -2 |
| 按键分类数 | 3（`vmtools.main`、`vmfashion.main`、`vmping.main`） | 1 | ✅ 更整洁 |
| 默认键位 | M=路径点、K=衣柜、鼠标中键=标点（**无冲突**） | 不变 | ✅ 无变化 |
| mixin 数量 | 3（1 + 2，其中 2 个与时装重复） | 16 | ❌ 启动脆弱性上升 |
| 客户端代码行数 | 6567 + 24654 + 5576 = **36,797** | 约 30,000（去掉 VMPing 重复 5576） | ✅ -18% |
| 重复代码可去重 | 约 **1,004 行**（8 个同名类的较小者之和） | 0 | ✅ |
| 测试代码行数 | 0 + 7726 + 1056 | 约 8,782（VMPing 测试已被覆盖） | ✅ |
| 玩家安装步骤 | 装 2~3 个 jar + GeckoLib | 装 1 个 jar + GeckoLib | ✅ 简化 |
| 玩家升级成本 | 无（原地升级） | **必须手动删 2 个旧 jar + 迁移配置** | ❌ 一次性成本 |
| 故障影响面 | 隔离（时装崩 ≠ 路径点崩） | **全部功能一起崩** | ❌ 恶化 |
| 发布工作量 | 3 个仓库各自发版 | 1 次发版 | ✅ 简化 |
| 多 MC 版本维护 | VMTools 5 分支 / Fashion 1 分支 | 若只做 26.3 则大幅简化 | ✅（但功能降级） |

### 2.2 必须包含的基线：**不合并**

| 维度 | 不合并（基线） |
|---|---|
| 工作量 | **0 人日** |
| 风险 | 0 |
| 玩家影响 | 0 |
| 可逆性 | 不适用 |
| 遗留问题 | 三个 mod 的配置分散、Mod Menu 三个入口、VMPing 已死但仍在发布页、玩家要装 3 个 jar |

**判断**：合并的**真实收益**是「安装简化 + 配置统一 + 去掉已死的 VMPing」，**真实代价**是「GeckoLib 强制依赖 + 升级摩擦 + 单点故障 + 16 个 mixin」。

其中**「去掉已死的 VMPing」这一项收益，其实不做合并也能拿到** —— 只要在 VMPing 仓库发最后一个 Release 说明"已并入 VMFashion"。所以**如果合并的唯一动机是"少装一个 jar"，性价比不高**。

**合并真正值得做的理由**应该是：**三个功能共用一套账号体系、一套设置界面、一套 UI 风格**，合并后体验才连贯。这一点是成立的 —— 因为 ping 已经复用了 fashion 的认证。

---

## 3. 替代方案对比

### 方案 A：全量合并成单 jar（你的原始想法）

| 项 | 评估 |
|---|---|
| 工作量 | **12~18 人日**（含包结构重构、配置迁移、16 个 mixin 合并、约 30,000 行代码改包名、回归测试） |
| 风险 | **高** —— GeckoLib 硬依赖、mod id 变更、16 个 mixin、单点故障 |
| 玩家影响 | 需手动删旧 jar + 配置迁移，一次性摩擦大 |
| 可逆性 | **低** —— 一旦发布，拆分回去成本极高 |
| 结论 | 能做，但**不建议一步到位** |

### 方案 B：保持三个独立 jar，只统一后端与认证

| 项 | 评估 |
|---|---|
| 工作量 | **2~3 人日** |
| 风险 | 低 |
| 玩家影响 | 几乎无感 |
| 可逆性 | 高 |
| 结论 | **收益太小** —— 解决不了"装 3 个 jar"的核心诉求 |

### 方案 C：只合并 Tools + 标点，时装保持独立

| 项 | 评估 |
|---|---|
| 工作量 | 6~8 人日 |
| 风险 | 中 |
| 玩家影响 | 装 2 个 jar |
| 可逆性 | 中 |
| 结论 | ❌ **技术上不成立**（见盲区 10）：标点复用时装 `SyncService` 的认证会话，时装独立后标点退化为纯本地，多人同步能力丢失。除非另外重建一套 ping 独立认证 —— 那是把 VMFashion 2.0 已经做掉的工作再倒回去做一遍。 |

### 方案 D：单 jar + 时装作为可选模块（GeckoLib 软依赖）❌ 已否决

| 项 | 评估 |
|---|---|
| 工作量 | **15~22 人日**（比 A 多 3~4 人日，用于 GeckoLib 隔离层） |
| 风险 | **高** —— 实测确认 GeckoLib 类型暴露在 3 处 public API（`CosmeticAssets.Entry` 的 record 组件、`EmissiveMask.isEmissive(GeoQuad)`、`GeoModelRenderer.render(BakedGeoModel,...)` 3 个重载），且有 10 处调用点 |
| 玩家影响 | 只想用路径点的玩家**不需要装 GeckoLib** |
| 可逆性 | 中（模块化设计天然易拆分） |
| 结论 | ❌ **否决**（经实测推翻）。软依赖需重建"几何中间表示"（自定义 Bone/Quad/Vertex + 烘焙后转换），约 400~600 行改动，且会破坏 `GeoModelRenderer` "稳态零分配"的性能设计目标。为省玩家 1.5MB 而牺牲渲染性能与类型安全，不划算。 |

### 3.1 我推荐的执行路径：分两阶段

**阶段一（先做，3~5 人日）：Tools + 标点 合并**
- 输入：VMTools-mod（29 文件）+ VMFashion 的 `ping` 子包（约 30 文件）
- 不动时装、不动 GeckoLib
- 产出：`vmtools` 5.0.0-alpha1，路径点 + 标点 + 自动逃逸 + 冻结，**零外部依赖**
- 价值：**先拿到 80% 的收益（配置统一、按键统一、去掉 VMPing），风险只有 20%**
- 验证：能在无 GeckoLib 环境跑起来

**阶段二（验证通过后再做，10~15 人日）：并入时装**
- 把 `com.venus.vmfashion.*` 整体搬进 `com.venus.vmtools.fashion.*`
- **引入 GeckoLib（进 `depends`，不做软依赖）**
- 产出：`vmtools` 5.0.0 正式版

**为什么这样切**：
1. 阶段一就能让玩家从"3 个 jar"变成"1 个 jar（+ 时装 1 个）"，体验改善立竿见影；
2. 阶段一的产物**天然是阶段二的基础**（包结构、配置体系、入口点都在阶段一定好）；
3. 如果阶段二因为 GeckoLib 隔离太难而卡住，阶段一的成果**依然有价值、依然可发布**；
4. 风险最高的部分（GeckoLib 隔离 + 时装渲染）被隔离到第二阶段，**不阻塞第一阶段的收益**。

---

## 4. 版本号与发布策略

### 4.1 mod id：**建议沿用 `vmtools`**

| 候选 | 优点 | 缺点 | 结论 |
|---|---|---|---|
| `vmtools` | 保住 4.x→5.0 连续性；路径点目录天然识别；语义是"工具箱" | 老玩家以为只是小升级 | ⭐ **推荐** |
| `toolsmod` | 名字直白 | 丢连续性、丢配置识别、丢 Mod Menu 关联、玩家以为是新 mod | ❌ |
| `vmtools5` | 强调大版本 | 版本号写进 id 是反模式，6.0 怎么办 | ❌ |
| `venustools` | 品牌统一 | 同样丢连续性 | ❌ |

> 注：Fabric 的 mod id 只允许小写字母、数字、下划线、横线。

### 4.2 版本号

- **`5.0.0`** —— 沿用 VMTools 序列。从 `4.1.0` → `5.0.0` 符合 `CLAUDE.md` 的"重大重构：主版本号 +1"。
- 阶段一产物可标 `5.0.0-alpha1` / `5.0.0-beta1`。

### 4.3 平滑升级路径（必须实现）

```
玩家更新到 5.0.0
    ↓
启动检测：FabricLoader.isModLoaded("vmfashion") / isModLoaded("vmping")
    ↓
发现旧 mod → 聊天栏醒目警告（红字）：
    "[VMTools] 检测到旧版 VMFashion/VMPing，它们的功能已并入 VMTools 5.0。
     请删除 mods/ 目录下的 vmfashion-*.jar 与 vmping-*.jar，否则会出现按键重复注册。"
    ↓
配置迁移：检测 config/vmfashion/ 与 config/vmping/ 存在且新目录不存在 → 自动迁移
    ↓
迁移成功 → 聊天栏提示："已迁移路径点/时装/标点配置，旧文件保留在 config/vmtools/legacy-backup/"
迁移失败 → 保留旧目录不动，提示玩家手动处理，绝不删数据
```

### 4.4 发布说明模板（要点）

```markdown
## VMTools 5.0.0 —— 三合一重大更新

### ⚠️ 升级必读
1. **请删除旧 jar**：`vmfashion-*.jar`、`vmping-*.jar`。它们的功能已全部并入本 mod，
   同时存在会导致按键重复注册与崩溃。
2. **需要 GeckoLib 5.5.7+**：这是 5.0 新增的强制依赖（时装渲染引擎），请从 Modrinth 下载。
3. 首次启动会自动迁移配置，旧数据备份在 `config/vmtools/legacy-backup/`。

### 新增
- 时装系统（原 VMFashion 2.0.1）：GeckoLib 3D 时装、云端同步、衣柜界面
- 标点系统（原 VMPing 0.1.0，实际来自 VMFashion 2.0 内置版）：中键轮盘、同服同步

### 变更
- 统一配置到 `config/vmtools/config.json`
- 统一按键分类为 `VMTools`
- 新增 Mod Menu 配置入口（此前 VMTools 没有）
```

### 4.5 旧仓库处置

| 仓库 | 处置 |
|---|---|
| `VMTools-mod` | 保持活跃，承载 5.0+ |
| `VMFashion-mod` | **Archived**，README 顶部加迁移横幅，最后 Release 指向 VMTools 5.0 |
| `VMPing-mod` | **Archived**，同上（它本来就已经停止更新了） |

---

## 5. 验收与回归测试清单

### 5.1 可在无头环境自动化（JUnit / 构建期）

| # | 项目 | 判据 |
|---|---|---|
| 1 | `./gradlew build` | BUILD SUCCESSFUL，产出 jar |
| 2 | 现有 48 个 VMFashion 测试 + 11 个 ping 测试 | 全部通过，**零回归** |
| 3 | 新增 Tools 测试（当前 VMTools **无 test 源集**） | 至少覆盖 `Waypoint`/`WaypointGroup`/`WaypointColor` 的序列化、`WaypointIO` 导入导出、`TeleportService.normalizeCommand` 的命令清洗 |
| 4 | 配置迁移单元测试 | 旧 JSON → 新 JSON 的字段映射、缺失字段用默认值、越界值被 clamp |
| 5 | mixins.json 合法性 | 每个登记的类在源码中存在、包名匹配 |
| 6 | `fabric.mod.json` schema | entrypoint 类存在、depends 的 mod id 拼写正确 |
| 7 | 语言文件完整性 | 中英 key 集合完全一致；代码里 `Component.translatable()` 用到的 key 都存在 |
| 8 | jar 内容检查 | 不含 `com/venus/vmfashion/`、`com/venus/vmping/` 残留包；不含重复的 mixin 类 |

### 5.2 必须真机验证（无头环境做不到）

| # | 项目 | 关键验证点 |
|---|---|---|
| 1 | **路径点 CRUD** | 增删改查、分组、颜色、搜索、排序全部正常 |
| 2 | **路径点导入导出** | JSON 导入导出、导入确认框、`dataVersion` 兼容 |
| 3 | **传送 + 冻结** | `/res tp` 时 `FreezeManager` 激活，3 秒内移动包被拦截，传送不被服务端取消 |
| 4 | **自动逃逸 / 血量监控** | 阈值触发、命令发送、确认命令延迟、切服后 `resetTriggerState` 生效 |
| 5 | **时装穿戴 + 渲染** | 衣柜界面、装备/卸下、第三人称可见、第一人称手臂 |
| 6 | **时装动画** | Bedrock 动画播放、骨骼变换、emissive 发光层 |
| 7 | **时装包下载 + 验签** | 包列表拉取、zip 安全解压、签名校验（注意：当前公钥仍是 32 字节全零占位，需确认这是否是有意为之） |
| 8 | **标点轮盘** | 中键按住出轮盘、5 扇区选择、松开标点、Esc 取消、**标点时不顺带选取方块**（这是已修的 bug，必须回归） |
| 9 | **标点中继同步** | 两个客户端同服，A 标点 B 可见，延迟 100~250ms；房间回收后仍能收到标点（`isRoomReset` 回归） |
| 10 | **标点降级** | 未登录/后端不可达/单机/局域网 → 自动降级为本地标点，不报错刷屏 |
| 11 | **配置读写 + 迁移** | 首次启动迁移成功、迁移后数据完整、`/vmtools config reload` 热重载生效 |
| 12 | **按键无冲突** | M / K / 中键三个键位互不干扰，且都不与原版冲突；`KeyMapping.Category` 只注册一次 |
| 13 | **16 个 mixin 全部注入成功** | 看启动日志无 `Mixin apply failed`；重点验 `LocalPlayerMixin`、`ping.GameRendererMixin`、`ping.MinecraftPickBlockMixin` |
| 14 | **退出不丢数据** | `CLIENT_STOPPING` 时按正确顺序落盘：路径点、时装穿戴、衣柜收藏、配置、标点游标 |
| 15 | **Mod Menu 配置入口** | 装了 Mod Menu 时能看到「配置」按钮并打开统一设置界面；不装时不崩 |
| 16 | **旧 jar 共存检测** | 故意保留 `vmfashion-*.jar` 启动，应给出可读警告而不是崩溃 |
| 17 | **缺依赖提示验证** | **不装 GeckoLib** 启动，Fabric Loader 应给出可读的"缺少依赖 geckolib >= 5.5.7"提示（而不是崩溃或静默失效） |

---

## 6. 给用户的直接建议（行动项）

按优先级排序：

1. **确认前提**：你已知 VMFashion 2.0 已内置 VMPing 了吗？如果是，合并范围应缩减为两个仓库，VMPing 归档。（**这一条会改变整个工作量估算**）
2. **先清理工作区**：`VMFashion-mod` 的 49 项未提交改动，先提交或 stash。
3. **接受 GeckoLib 成为必装依赖**：这是合并的固有代价，实测无法优雅规避（详见盲区 2）。请在发布说明中明确告知玩家。
4. **确认 MC 版本范围**：5.0 只做 26.3 吗？（时装和标点的 API 都是 26.x，回移植等于重写）
5. **确认 mod id**：我建议沿用 `vmtools`，而不是 `toolsmod`。
6. **准备构建环境**：JDK 25，当前容器只有 JDK 17 且无 `java` 命令，**无法在此验证构建**。
7. **接受分阶段**：先阶段一（Tools + 标点），再阶段二（时装）。不要一步到位。

---

*本文档基于 2026-11-18 对三个仓库的实际代码勘察，所有文件数、行数、diff 结论均来自实测。*
