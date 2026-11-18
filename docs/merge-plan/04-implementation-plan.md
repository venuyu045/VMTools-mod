# VMTools 5.0 合并 —— 分步实施计划

> 撰写人：实施负责人（planner）
> 日期：2026-11-18
> 定位：**本文只讲"怎么一步步执行"**。架构裁决看 [`01-architecture.md`](01-architecture.md)，逐文件映射看 [`02-migration-map.md`](02-migration-map.md)，风险清单看 [`03-review-risks.md`](03-review-risks.md)，全局决策看 [`00-总纲.md`](00-总纲.md)。本文不重复它们的内容，只把结论落成**可执行的命令序列**。
>
> **本文所有"实测"标注的结论都来自 2026-11-18 在本容器内的真实执行**，不是估算。实测记录见 §9。

---

## 0. 读法指引与前提

### 0.1 你要先知道的 6 条硬事实

| # | 事实 | 影响 |
|---|---|---|
| 1 | 本容器**原本无 JDK 25、无 `java` 命令**（`/opt/jdk/bin/javac` 是 17.0.21） | 必须先做 §1 环境准备，否则任何 `./gradlew` 都跑不起来 |
| 2 | **内存 1.8G，available 常态 350~560Mi**，swap 6G | `-Xmx2G` 必 OOM。§1.3 给出实测能跑的值 |
| 3 | **Gradle wrapper 从 GitHub releases 下载会卡死**（实测 60s 零字节，`api.adoptium.net` 同样卡死） | 必须走国内镜像，§1.2 给了绕法 |
| 4 | **无法 push**：`ghfast.top` 403、`ssh -T git@github.com` publickey 拒绝 | 计划里**没有 push 步骤**；只能本地提交。见 §8 |
| 5 | VMFashion 有 **49 项未提交改动**（37 M + 12 ??），其中 **4 个新类被现有代码 import** | 不带上就**编译不过**。§2 给明确决策 |
| 6 | 本容器**已实测**：JDK 25 装好 + `./gradlew build` 成功 + VMFashion `./gradlew test` 501 个测试方法全绿 | 本文命令不是纸面推演 |

### 0.2 本文的三条自约束

1. **每步结束必须能编译通过**。任何一步如果做不到"编译绿"，说明拆分粒度错了，要拆得更细。
2. **禁止在同一提交里同时做"机械改名"和"语义改动"**（01-architecture §8 阶段 3 的关键技巧）。混在一起时，一个编译错误你无法判断是包名错还是逻辑错。
3. **回滚点 = 提交点**。每个阶段结束打一个提交，出问题 `git reset --hard <上一阶段>` 就回到干净状态。

### 0.3 阶段总览（先看这张表排期）

| 阶段 | 内容 | 提交数 | 预估工时 | 可回滚粒度 |
|---|---|---:|---:|---|
| **P0** | 环境准备（JDK 25 + Gradle 镜像 + 内存下调） | 0（不改仓库） | 1.0 h | 不涉及 |
| **P1** | 基线清理（VMFashion 49 项改动提交 + VMTools 分支/worktree 治理） | 2 | 1.5 h | 分支级 |
| **P2** | 阶段 0：建 `merge/5.0` 分支 + 构建脚手架 + 空壳入口 → 出空 jar | 1 | 1.5 h | 提交级 |
| **P3** | 阶段 1：搬公共层（common/ 10 类 + ToolsPaths/ToolsConfig 骨架） | 2~3 | 4.0 h | 提交级 |
| **P4** | 阶段 2：搬 waypoint + escape 域（18 类 + 1 mixin） | 2 | 3.0 h | 提交级 |
| **P5** | 阶段 3：搬 fashion 域（67 本体 + 13 mixin + 37 test，GeckoLib 接入） | 3 | 6.0 h | 提交级 |
| **P6** | 阶段 4：搬 ping 域（23 类 + 2 mixin + 11 test） | 1 | 2.5 h | 提交级 |
| **P7** | 阶段 5：入口类串联 + 命令注册 + ModMenu | 2 | 3.0 h | 提交级 |
| **P8** | 阶段 6：数据迁移层（ToolsPaths / DataMigration / ConfigMigrator） | 2 | 4.0 h | 提交级 |
| **P9** | 阶段 7：资源（lang 355 键合并 / icon / official_pack / mixins.json） | 1 | 1.5 h | 提交级 |
| **P10** | 阶段 8：清理（死代码 / VMPing 残留 / 校验脚本） | 1 | 1.5 h | 提交级 |
| **P11** | 验收（全量 build + test + 8 项结构检查） | 1 | 2.0 h | 标签级 |
| | **合计** | **约 18 个提交** | **约 31.5 h（4 人日）** | |

> 与 01-architecture §8 的 6 阶段路线图的对应关系：本文 P2~P9 = 那边阶段 0~5，P10 = 那边阶段 6 的"清理"部分，P11 = 验收。**本文额外增加了 P0（环境）和 P1（基线治理）**，因为 03-review-risks §5 明确说了"当前环境无法编译验证"，不先解决它后面所有"验证通过"都是假的。

---

## 1. 环境准备（P0，必须先做，1.0 h）

**这一步不改任何仓库文件。** 做完之后 `./gradlew build` 能跑通，后面所有阶段的验证才有意义。

### 1.1 装 JDK 25

**先说结论**：Adoptium 官方直链（`api.adoptium.net`）在本容器**实测不可用** —— 返回 307 跳转到 `release-assets.githubusercontent.com`，然后连接超时，60 秒下载 0 字节。**必须用 TUNA 镜像**。

#### 方案 A（推荐，实测可用）：TUNA 镜像直链

```bash
# 1) 建目录
sudo mkdir -p /opt/jdk25        # 无 sudo 时：mkdir -p ~/jdk25

# 2) 下载（实测 141,341,188 字节，耗时 1m47s，均速 1.3 MB/s）
curl -L --retry 3 --connect-timeout 20 \
  -o /tmp/jdk25.tar.gz \
  "https://mirrors.tuna.tsinghua.edu.cn/Adoptium/25/jdk/x64/linux/OpenJDK25U-jdk_x64_linux_hotspot_25.0.5_8.tar.gz"

# 3) 校验（可选但建议：确认文件没被截断）
ls -l /tmp/jdk25.tar.gz     # 应为 141341188 字节

# 4) 解压
sudo tar -xzf /tmp/jdk25.tar.gz -C /opt/jdk25

# 5) 建稳定软链（不要直接依赖带小版本的目录名）
sudo ln -sfn /opt/jdk25/jdk-25.0.5+8 /opt/jdk25/current

# 6) 验证
/opt/jdk25/current/bin/java -version
/opt/jdk25/current/bin/javac -version
```

**实测输出**：

```text
openjdk version "25.0.5" 2026-10-20 LTS
OpenJDK Runtime Environment Temurin-25.0.5+8 (build 25.0.5+8-LTS)
OpenJDK 64-Bit Server VM Temurin-25.0.5+8 (build 25.0.5+8-LTS, mixed mode, sharing)
javac 25.0.5
```

#### 方案 B（备用）：Adoptium 官方直链，仅在网络通畅时用

```bash
curl -L --retry 3 -o /tmp/jdk25.tar.gz \
  "https://api.adoptium.net/v3/binary/latest/25/ga/linux/x64/jdk/hotspot/normal/eclipse"
```

> ⚠️ 本容器实测此链接**卡死**（307 后无响应）。如果它在你环境里也卡，直接换方案 A。
> 镜像目录浏览地址（换版本时用）：<https://mirrors.tuna.tsinghua.edu.cn/Adoptium/25/jdk/x64/linux/>

#### 设置 `JAVA_HOME`（两种方式，二选一）

**方式 1：只对当前 shell 生效（推荐，不污染全局）**

```bash
export JAVA_HOME=/opt/jdk25/current
export PATH="$JAVA_HOME/bin:$PATH"
java -version        # 应显示 25.0.5
```

**方式 2：写进 `~/.bashrc`（持久）**

```bash
cat >> ~/.bashrc <<'EOF'
# JDK 25（VMTools 5.0 构建用）
export JAVA_HOME=/opt/jdk25/current
export PATH="$JAVA_HOME/bin:$PATH"
EOF
source ~/.bashrc
```

> 🔴 **关键**：`/opt/jdk`（JDK 17）**不要动**，其他项目可能在用。所有命令都显式指定 `JAVA_HOME=/opt/jdk25/current`，不要靠 `PATH` 里的 `java` 猜。

### 1.2 Gradle 发行版（绕开 GitHub releases 卡死）

**问题**：`gradle/wrapper/gradle-wrapper.properties` 里是 `distributionUrl=https\://services.gradle.org/distributions/gradle-9.7.1-bin.zip`，它会 307 跳到 `github.com/gradle/gradle-distributions/releases/download/v9.7.1/...`。本容器**实测该跳转目标连接超时**（60s 0 字节）。

**方案：手动把 zip 放进 wrapper 缓存目录，让 wrapper 跳过下载。**

```bash
# 1) 从腾讯云镜像下载（实测可用，151,433,392 字节，耗时 3m04s）
curl -L --retry 3 --connect-timeout 20 \
  -o /tmp/gradle-9.7.1-bin.zip \
  "https://mirrors.cloud.tencent.com/gradle/gradle-9.7.1-bin.zip"

# 2) 建 wrapper 缓存目录并放进 zip
export GRADLE_USER_HOME=/tmp/gradle-home
DIST_DIR="$GRADLE_USER_HOME/wrapper/dists/gradle-9.7.1-bin/1w1c7tv4s851m17nbqdsro2tv"
mkdir -p "$DIST_DIR"
rm -f "$DIST_DIR"/*.part "$DIST_DIR"/*.lck
cp /tmp/gradle-9.7.1-bin.zip "$DIST_DIR/gradle-9.7.1-bin.zip"

# 3) 验证（wrapper 会自己解压，不再联网）
cd /workspace/VMTools-mod
JAVA_HOME=/opt/jdk25/current GRADLE_USER_HOME=/tmp/gradle-home ./gradlew --version
```

> 📌 **`1w1c7tv4s851m17nbqdsro2tv` 这个哈希目录名不是随手编的** —— 它是 Gradle 根据 `distributionUrl` 算出来的。本容器实测就是这个值（`ls /tmp/gradle-home/wrapper/dists/gradle-9.7.1-bin/` 得到）。如果你换了 Gradle 版本，先跑一次 `./gradlew --version` 让它失败并建出目录，再 `ls` 看实际目录名。

**实测输出（关键几行）**：

```text
Gradle 9.7.1
Launcher JVM:  25.0.5 (Eclipse Adoptium 25.0.5+8-LTS)
Daemon JVM:    /opt/jdk25/jdk-25.0.5+8
OS:            Linux 6.1.0-54-amd64 amd64
```

> **为什么不改 `gradle-wrapper.properties` 的 `distributionUrl`**：改了就要进 git，而 CI（GitHub Actions）里 `services.gradle.org` 是通的，改成腾讯镜像会让 CI 依赖国内镜像 —— 是**倒退**。手动塞缓存是一次性本机操作，不动仓库。

### 1.3 内存下调（这是最容易 OOM 的一步）

#### 现状问题

| 项目 | 当前 `org.gradle.jvmargs` | 问题 |
|---|---|---|
| VMTools | `-Xmx2G` | 本机 total 1.8G，**直接不可能分配** |
| VMFashion | `-Xmx1G -XX:MaxMetaspaceSize=384m` | 勉强，但 `org.gradle.parallel=true` 会再起 worker 进程 |
| VMPing | `-Xmx2G` | 不参与合并，忽略 |

#### 实测能跑的值

**VMTools 构建实测（`BUILD SUCCESSFUL in 6m 6s`）用的就是这个配置**：

```properties
org.gradle.jvmargs=-Xmx768m -XX:MaxMetaspaceSize=320m -XX:+UseSerialGC
org.gradle.parallel=false
org.gradle.configuration-cache=false
org.gradle.daemon=true
```

**VMFashion `test` 实测（`BUILD SUCCESSFUL in 3m 31s`，501 个测试方法全绿）** 用的是同一组 JVM 参数（通过命令行覆盖）。

#### 为什么这个值能跑（逐参数解释）

| 参数 | 值 | 为什么是这个值 |
|---|---|---|
| `-Xmx768m` | 768 MB | Gradle daemon 要装下 Loom 插件 + Kotlin DSL 编译器 + 配置阶段的所有 Project 对象。实测峰值常驻约 600~700MB。**低于 512m 会在 Loom 配置阶段 OOM**（Loom 要解压并索引 MC 的 114 个 library）；**高于 1G 会和内核/其他进程抢内存**（本机 available 常态仅 350~560Mi） |
| `-XX:MaxMetaspaceSize=320m` | 320 MB | 不设上限时 Metaspace 会按需涨到几百 MB。Loom + Gradle 9 + Kotlin DSL 的类元数据实测约 200~280MB，320m 留了余量 |
| `-XX:+UseSerialGC` | 串行 GC | 默认 G1 在小堆 + 单次大分配（Loom 解压 MC jar）时容易触发 full GC 抖动。**2 核机器上 SerialGC 反而更快且更省内存**（无并发 GC 线程的额外堆占用） |
| `org.gradle.parallel=false` | 关 | `true` 时 Gradle 会为每个子项目起 worker。本项目单项目，开了只多占内存没有收益 |
| `org.gradle.daemon=true` | 开 | **反直觉但重要**：daemon 虽然常驻占内存，但反复冷启动 Gradle 每次都要重新解析 Loom 插件（约 40s + 峰值内存更高）。**实测开着 daemon 的多次构建总内存更省**。跑完记得 `./gradlew --stop` |
| `org.gradle.configuration-cache=false` | 关 | Loom 1.18.4 与配置缓存兼容性未验证；开了如果出问题报错信息极难读。收益（几秒）不值得风险 |

#### 另外两个必须做的配套动作

**① 测试 JVM 也要限内存**（VMFashion 的 `build.gradle` 已有这行，搬迁时**不要丢**）：

```gradle
tasks.named('test') {
    useJUnitPlatform()
    maxHeapSize = '512m'        // ← 本机内存受限，测试 JVM 不要开太大
}
```

**② 构建前停掉其他 Gradle daemon**：

```bash
./gradlew --stop
free -h    # 确认 available 回到 500Mi 以上再开构建
```

> ⚠️ **不要同时跑两个 Gradle**。VMFashion 的 `tools/dev/gradle.sh` 已经用 `flock /tmp/vmf-gradle.lock` 做了串行化 —— 合并后这个脚本应该保留并指向新仓库。

### 1.4 首次构建的依赖下载量预估

**实测数据**（本容器首次构建后的 `du -sh /tmp/gradle-home`）：

| 项 | 体积 | 说明 |
|---|---:|---|
| Gradle 9.7.1 发行版 | 144 MB | zip 151MB，解压后约 144MB |
| MC 26.3 client jar | **39.6 MB** | 从 `piston-meta.mojang.com` 拉，实测该域名可达 |
| MC 26.3 libraries（114 个） | **111.2 MB** | 同上 |
| Fabric Loader 0.20.1 | 1.9 MB | `maven.fabricmc.net` 可达 |
| Fabric API 0.165.x | 1.8 MB | 同上 |
| Fabric Loom 1.18.4 + 依赖 | 约 60 MB | 含 ASM / tiny-remapper / 各种 gradle plugin |
| GeckoLib 5.5.7 | 约 1.5 MB | 从 `api.modrinth.com/maven` 拉（**307 跳转，本容器实测需要跟随重定向**） |
| JUnit 5.14.4 + platform | 约 3 MB | 仅 VMFashion 侧需要 |
| Mod Menu 21.0.0（compileOnly） | 约 1 MB | `maven.terraformersmc.com` |
| **合计（首次，VMTools 单项目）** | **约 470 MB** | 实测 `du -sh /tmp/gradle-home` = 467M |
| **合计（首次，合并后含 GeckoLib + JUnit）** | **约 540 MB** | 估算：470 + GeckoLib + JUnit + ModMenu |

**下载耗时实测**：本容器首次 VMTools `build` 共 **6 分 6 秒**（含 Loom 配置 + MC 反编译准备 + 编译 + 打包）。合并后首次预估 **8~10 分钟**。

**磁盘**：`/workspace` 剩余 9.1G，`/tmp` 与 `/` 同分区。**够用**，但注意：
- Gradle 缓存 540MB + 三个项目的 `build/` 目录（合并后单项目约 200MB）
- 如果 `GRADLE_USER_HOME` 设在 `/tmp`，重启会丢 —— 建议 `/tmp/gradle-home`（快，可丢）或 `~/.gradle`（持久）。本文用 `/tmp/gradle-home`，因为 `~/.gradle` 里已有 Android 项目的 836MB 缓存，混用会有版本冲突风险。

### 1.5 环境准备的验证命令（P0 完成判据）

**全部可复制执行，任一条失败就不要进入 P1。**

```bash
# ① JDK 版本必须是 25
/opt/jdk25/current/bin/java -version 2>&1 | head -1 | grep -q 'version "25' \
  && echo "[OK] JDK 25" || echo "[FAIL] JDK 版本不对"

# ② Gradle 能在 JDK 25 上启动
cd /workspace/VMTools-mod
JAVA_HOME=/opt/jdk25/current GRADLE_USER_HOME=/tmp/gradle-home ./gradlew --version \
  | grep -q 'Gradle 9.7.1' && echo "[OK] Gradle 9.7.1" || echo "[FAIL] Gradle 启动失败"

# ③ 内存余量够（available 建议 > 500Mi）
free -m | awk '/^Mem:/{print "[INFO] available = " $7 " MiB"}'

# ④ 真跑一次构建（这是 P0 的最终判据）
JAVA_HOME=/opt/jdk25/current GRADLE_USER_HOME=/tmp/gradle-home \
  ./gradlew build -Dorg.gradle.jvmargs="-Xmx768m -XX:MaxMetaspaceSize=320m -XX:+UseSerialGC" \
  && echo "[OK] 构建通过" || echo "[FAIL] 构建失败"

# ⑤ 产物存在
ls -l /workspace/VMTools-mod/build/libs/vmtools-mc26.3-4.1.0.jar

# ⑥ 构建完停 daemon 释放内存
JAVA_HOME=/opt/jdk25/current GRADLE_USER_HOME=/tmp/gradle-home ./gradlew --stop
```

**实测 ④ 的输出**：`BUILD SUCCESSFUL in 6m 6s`，产物 `vmtools-mc26.3-4.1.0.jar`（124,499 字节，42 个 `.class`）。

> ⚠️ **临时覆盖 `org.gradle.jvmargs` 的两种方式**：
> - 命令行 `-Dorg.gradle.jvmargs="..."` —— **优先级最高**，但会另起一个 daemon（参数不同）
> - 直接改 `gradle.properties` —— 会进 git。**P0 阶段建议用命令行**，等 P2 建了 `merge/5.0` 分支再正式写进文件（那时改 `gradle.properties` 是这次合并的正式产出之一）。

---

## 2. 49 项未提交改动的处理决策（P1，1.5 h）

### 2.1 决策：**在 VMFashion 仓库里先单独提交，形成干净基线**

**这是硬决策，不是"建议"。理由按重要性排序：**

| # | 理由 | 证据 |
|---|---|---|
| 1 | **不带上就编译不过** —— 4 个新类已被现有代码 `import` | `PingRelay.java:13 import com.venus.vmfashion.ping.core.PollGuard;`、`PingRelay.java:108 new PollGuard()`；`FashionAuth.java:8 import ...util.InFlightDeduplicator`；`SyncService.java:12 import ...util.ConcurrentCooldown`；`AnimationTrack.java` + `BedrockAnimations.java` 用 `Easing` |
| 2 | 这些改动**已经包含 4 个新测试类**（`PollGuardTest` / `EasingTest` / `ConcurrentCooldownTest` / `InFlightDeduplicatorTest`），说明作者本来就在做"改代码 + 补测试"的完整闭环 | 12 个未跟踪文件里有 4 个是 `*Test.java` |
| 3 | **本容器实测这 49 项改动状态下 `./gradlew test` 全绿**（501 个测试方法，0 失败） | 见 §9 实测记录 |
| 4 | 合并重构会产生几百个文件的移动 + 改包名。基线脏了，**编译失败时无法二分定位**"是搬错了还是那 49 项本身有问题" | 03-review-risks 盲区 4 |

### 2.2 为什么"stash 掉"是错的

**这是最容易被误选的方案，必须显式排除：**

```
stash 掉的后果：
  1. PingRelay.java 仍然 import PollGuard（PollGuard.java 在 stash 里 → 文件不存在）
     → 编译错误：package com.venus.vmfashion.ping.core does not exist / cannot find symbol PollGuard
  2. FashionAuth.java 仍然 import InFlightDeduplicator → 同样编译错误
  3. SyncService.java 仍然 import ConcurrentCooldown → 同样编译错误
  4. AnimationTrack.java / BedrockAnimations.java 仍然引用 Easing → 同样编译错误
  5. 而且 12 个未跟踪文件（含 4 个测试）会被 stash 一并带走，test 源集也缺类

结论：stash 不是"回到干净基线"，是"回到一个编译不过的基线"。
      git stash 只适合"改了一半、还没被其他代码依赖"的改动。
```

> 📌 补充：`git stash` 默认**不会** stash 未跟踪文件（要 `-u`）。所以即使用 `git stash`，那 4 个新类文件会留在工作区，而 37 个 M 文件被 stash —— 结果是**更糟的半吊子状态**：`PollGuard.java` 在，但 `PingRelay.java` 回退到不 import 它的版本，然后 `PollGuardTest.java` 找不到被测类 → 测试编译失败。

### 2.3 具体命令序列（可直接复制执行）

#### Step 1：先看清单，确认没有意外文件

```bash
cd /workspace/VMFashion-mod

# 完整清单（应输出 49 行）
git status --porcelain | wc -l          # 期望 49
git status --porcelain | grep -c '^ M'  # 期望 37
git status --porcelain | grep -c '^??'  # 期望 12

# 未跟踪文件逐个过一遍（确认都是应该入库的）
git status --porcelain | grep '^??'
```

**预期输出**（实测）：

```text
?? ROADMAP.md
?? docs/known-issues.md
?? docs/release-smoke.md
?? src/client/java/com/venus/vmfashion/ping/core/PollGuard.java
?? src/client/java/com/venus/vmfashion/render/anim/Easing.java
?? src/client/java/com/venus/vmfashion/util/ConcurrentCooldown.java
?? src/client/java/com/venus/vmfashion/util/InFlightDeduplicator.java
?? src/test/java/com/venus/vmfashion/ping/core/PollGuardTest.java
?? src/test/java/com/venus/vmfashion/render/anim/EasingTest.java
?? src/test/java/com/venus/vmfashion/util/ConcurrentCooldownTest.java
?? src/test/java/com/venus/vmfashion/util/InFlightDeduplicatorTest.java
?? tools/dev/check-dead-lang.sh
```

> ⚠️ **注意 `docs/known-issues.md` 与 `docs/release-smoke.md`**：VMFashion 的 `.gitignore` 里有 `/审查报告.md`、`/开发路线图.md`、`/research/`，但**没有**排除 `docs/known-issues.md` 和 `docs/release-smoke.md`。这两个文件含内部实现细节，入库前**必须人工确认是否要公开**。如果不想公开，先加 `.gitignore` 再提交（见 Step 1.5）。

#### Step 1.5（可选）：把不想公开的文档排除

```bash
cd /workspace/VMFashion-mod
# 仅当决定不公开时执行
cat >> .gitignore <<'EOF'

# ---- 内部文档（含实现细节，不公开）----
/docs/known-issues.md
/docs/release-smoke.md
EOF
git status --porcelain | grep -c '^??'   # 应变成 10
```

> 本计划**默认建议公开**（`ROADMAP.md` / `known-issues.md` / `release-smoke.md` 都是对贡献者有用的文档，且已经在仓库的 `docs/` 目录里有同类文件）。如果你判断含敏感信息，用上面的方式排除。

#### Step 2：先跑测试确认全绿（**提交前必须**）

```bash
cd /workspace/VMFashion-mod

export JAVA_HOME=/opt/jdk25/current
export GRADLE_USER_HOME=/tmp/gradle-home

# 先停旧 daemon 腾内存
./gradlew --stop

# 跑测试（实测 3m31s，501 个测试方法全绿）
./gradlew test \
  -Dorg.gradle.jvmargs="-Xmx768m -XX:MaxMetaspaceSize=320m -XX:+UseSerialGC" \
  --no-daemon
```

**判据**：最后一行必须是 `BUILD SUCCESSFUL`。

**如果失败 —— 决策树**：

| 失败原因 | 处理 |
|---|---|
| 编译错误（`cannot find symbol`） | 说明工作区被手动改坏过。先 `git status` 确认 49 项齐全，缺什么从 `git stash list` / IDE 历史找。**不要在缺文件的状态下提交** |
| 测试断言失败（`expected X but was Y`） | 说明这 49 项改动本身有 bug。**必须修到全绿再提交** —— 这正是"先单独提交"的价值：现在定位只需看这 49 项，合并后定位要看 400 个文件 |
| OOM（`java.lang.OutOfMemoryError`） | 确认 `maxHeapSize = '512m'` 在 `build.gradle` 的 `tasks.named('test')` 里；再降 `-Xmx640m` 试 |
| 依赖下载失败 | GeckoLib 从 `api.modrinth.com/maven` 拉，本容器实测需要跟随 307。确认 `--retry` 或先单独 `./gradlew dependencies` 预热 |

**实测通过时的输出片段**（节选）：

```text
ConcurrentCooldownTest > clockRollbackDoesNotFreezeGate() PASSED
InFlightDeduplicatorTest > concurrentCallsShareOneFuture() PASSED
HashUtilTest > hashesKnownVectors() PASSED
...
BUILD SUCCESSFUL in 3m 31s
4 actionable tasks: 4 executed
```

统计脚本（可选，用来记录基线数字）：

```bash
cd /workspace/VMFashion-mod
python3 - <<'PY'
import glob, re
total = failed = 0
for f in glob.glob('build/test-results/test/*.xml'):
    s = open(f).read()
    m = re.search(r'tests="(\d+)"', s)
    if m:
        total += int(m.group(1))
    if re.search(r'failures="[1-9]', s) or re.search(r'errors="[1-9]', s):
        failed += 1
print(f'测试方法总数: {total}，失败文件数: {failed}')
PY
# 实测输出：测试方法总数: 501，失败文件数: 0
```

#### Step 3：分两个提交（把"代码改动"和"文档/工具"分开）

**为什么要拆两个提交**：代码改动（含 4 个新类 + 测试）是**合并基线的核心资产**，必须能被单独 revert 或 cherry-pick；文档和 dev 脚本与合并无关，混在一起会让 `git log` 失去信息量。这也符合 `CLAUDE.md` 的 `feat:` / `fix:` / `refactor:` 前缀约定。

```bash
cd /workspace/VMFashion-mod

# ── 提交 A：代码 + 测试（这是合并基线必须带上的部分）──
git add src/client/java/com/venus/vmfashion/ping/core/PollGuard.java \
        src/client/java/com/venus/vmfashion/render/anim/Easing.java \
        src/client/java/com/venus/vmfashion/util/ConcurrentCooldown.java \
        src/client/java/com/venus/vmfashion/util/InFlightDeduplicator.java \
        src/test/java/com/venus/vmfashion/ping/core/PollGuardTest.java \
        src/test/java/com/venus/vmfashion/render/anim/EasingTest.java \
        src/test/java/com/venus/vmfashion/util/ConcurrentCooldownTest.java \
        src/test/java/com/venus/vmfashion/util/InFlightDeduplicatorTest.java \
        src/client/java/com/venus/vmfashion \
        src/test/java/com/venus/vmfashion \
        src/main/resources \
        gradle.properties

git commit -m "fix: 第 8 轮并发与动画曲线加固（含 4 个新工具类 + 配套单测）

- 新增 PollGuard：修复旧会话迟到回调清掉新会话在飞标志，导致并发长轮询倍增
- 新增 ConcurrentCooldown：修复 401 重认证冷却用 volatile 先查后改的竞态穿透
- 新增 InFlightDeduplicator：把「检查 + 启动 + 登记」做成原子，避免重复发起认证
- 新增 Easing：Bedrock 动画段内缓动曲线，纯 JDK、零分配
- 同步更新 13 个引用方 + 6 个既有测试
- fabric_api 0.165.0 -> 0.165.2，junit 5.11.4 -> 5.14.4
- 单测基线：501 个测试方法全绿（./gradlew test）

注：本提交是 VMTools 5.0 合并前的基线固化，见 docs/merge-plan/04-implementation-plan.md §2"

# ── 提交 B：文档 + dev 脚本 ──
git add ROADMAP.md docs/known-issues.md docs/release-smoke.md \
        docs/ai-modeling.md docs/architecture.md docs/modrinth.md \
        docs/pack-format.md docs/troubleshooting.md docs/ui-preview-tooling.md \
        CHANGELOG.md CONTRIBUTING.md README.md THIRD_PARTY_NOTICES.md \
        .github/workflows/build.yml .github/workflows/release.yml \
        tools/dev/check-jar.sh tools/dev/list-i18n-todo.sh tools/dev/check-dead-lang.sh

git commit -m "docs: 补路线图 / 已知问题 / 发布冒烟清单，CI 增加死 lang key 检查

- 新增 ROADMAP.md、docs/known-issues.md、docs/release-smoke.md
- 新增 tools/dev/check-dead-lang.sh：静态扫描未被引用的 lang key
- CI 增加「死 lang key」与「UI 布局扫描」两个检查步骤
- 同步更新 6 份既有文档"
```

#### Step 4：验证基线干净

```bash
cd /workspace/VMFashion-mod
git status --porcelain          # 期望：无输出（完全干净）
git log --oneline -3            # 期望：最上面两条是刚提交的
git rev-parse HEAD              # 记下这个 SHA，作为合并基线
```

**实测前置状态**：`HEAD = 7f6c520`（`release: v2.0.1（第 7 轮审查修复版）`）。提交后 HEAD 会前进两个提交。

#### Step 5（可选但推荐）：打一个基线 tag

```bash
cd /workspace/VMFashion-mod
git tag -a merge-baseline-2.0.1 -m "VMTools 5.0 合并基线：VMFashion 2.0.1 + 第 8 轮加固"
git tag -l 'merge-baseline*'
```

> 好处：合并过程中如果发现"某个行为是 VMFashion 原来就这样还是我搬错了"，可以 `git diff merge-baseline-2.0.1 -- src/...` 精确对比。

### 2.4 决策速查

| 方案 | 可行性 | 结论 |
|---|---|---|
| **提交成干净基线（本文推荐）** | ✅ 实测测试全绿 | ⭐ **采用** |
| `git stash` | ❌ 4 个新类被 import，stash 后编译不过 | 排除 |
| `git stash -u` | ❌ 更糟：37 个 M 被 stash 而 4 个新类留下 → 测试编译失败 | 排除 |
| `git checkout -- .` 丢弃 | ❌ 丢失 4 个已修 bug 的类 + 4 个测试 | 排除 |
| 带脏工作区直接合并 | ❌ 出问题无法二分定位 | 排除 |
| 先 `git commit --amend` 到 7f6c520 | ❌ 改写已发布的 release 提交，破坏历史 | 排除 |

---

## 3. 分支策略（P1 后半段，含 worktree 清理）

### 3.1 合并分支：**开 `merge/5.0`，不在 `mc-26.3` 上直接做**

**推荐：`git switch -c merge/5.0 mc-26.3`**

| 方案 | 优点 | 缺点 | 结论 |
|---|---|---|---|
| **A. 开 `merge/5.0`（推荐）** | ① `mc-26.3` 保持在 4.1.0 可发布状态，合并失败时玩家仍有可用版本；② 18 个提交的噪音不污染版本分支；③ 可以随时 `git diff mc-26.3...merge/5.0` 看合并全貌；④ 合并成功后 `git switch mc-26.3 && git merge --ff-only merge/5.0` 得到线性历史 | 多一个分支要管理 | ⭐ **采用** |
| B. 直接在 `mc-26.3` 上做 | 省一个分支 | ① 18 个提交后 `mc-26.3` 不再对应 4.1.0，**中途无法发 4.1.1 紧急修复**；② 出问题时回滚要 `git reset --hard` 到 18 个提交之前的某个点，容易误伤 | ❌ |
| C. 在 `main` 上做 | 与"5.0 只做 26.3"的决策冲突 | `main` 是 1.21.11，合并后的代码根本编译不了 | ❌ |

**为什么分支名是 `merge/5.0` 而不是 `feat/5.0`**：`feat/` 暗示"新功能"，而这次是**重构 + 迁移**，`merge/` 明确表达"这是一次合并工作分支，完成后会合回版本分支"。

#### 具体命令

```bash
cd /workspace/VMTools-mod

# 0) 确认当前在 mc-26.3 且干净
git status --porcelain          # 期望只有 ?? docs/merge-plan/（本文档）
git rev-parse --abbrev-ref HEAD # 期望 mc-26.3

# 1) 先把 merge-plan 文档提交掉（它是这次合并的一部分产出，应该在分支上）
git add docs/merge-plan/
git commit -m "docs(merge-plan): VMTools 5.0 合并方案（总纲/架构/迁移映射/风险/实施计划）"

# 2) 从 mc-26.3 开合并分支
git switch -c merge/5.0

# 3) 确认
git branch --show-current        # 期望 merge/5.0
```

### 3.2 5 个旧分支：**冻结，不删除**

用户已确认 5.0 只做 26.3。旧分支处置：

| 分支 | 内容 | 处置 | 理由 |
|---|---|---|---|
| `main` | 1.21.11（v1.x 线） | 🔒 **冻结**（不删） | 历史用户可能还在用 1.21.11；GitHub 上 `main` 是默认分支，删了会破坏所有外部链接 |
| `mc-1.21.6` | 1.21.6 | 🔒 冻结 | 同上 |
| `mc-26.1` | 26.1 | 🔒 冻结 | 同上 |
| `mc-26.2` | 26.2 | 🔒 冻结 | 同上 |
| `mc-26.3` | **26.3（4.1.0，当前活跃）** | ✅ **保留为 4.x 线**，合并成功后 `merge/5.0` 合入它 | 5.0 的版本序列起点 |

**冻结的具体做法**（不是口头约定，要留下痕迹）：

```bash
cd /workspace/VMTools-mod

# 给 4 个冻结分支各打一个"冻结标记" tag（本地，无法 push 见 §8）
for b in main mc-1.21.6 mc-26.1 mc-26.2; do
  git tag -a "frozen/$b-$(date +%Y%m%d)" "$b" -m "5.0 起本分支冻结，不再接受新功能（只接受安全修复）"
done

# 列出确认
git tag -l 'frozen/*'
```

**同时必须更新 `CLAUDE.md` 的"双版本同步"规则**（03-review-risks 盲区 7 已指出这条规则在合并后部分失效）：

```bash
cd /workspace/VMTools-mod
# 在 CLAUDE.md 的「🔴 强制规则 2：双版本同步更新」一节末尾追加说明
```

追加内容建议：

```markdown
> **5.0 起本规则的范围变更（2026-11-18）**：
> 5.0 合并版**只做 MC 26.3**（`merge/5.0` → `mc-26.3`）。
> `main` / `mc-1.21.6` / `mc-26.1` / `mc-26.2` 四个分支已**冻结**，只接受安全修复，不再同步新功能。
> 原因：时装用的 GeckoLib 5.x 与标点用的 `HudElementRegistry` / `GuiGraphicsExtractor` 都是 26.x API，
> 往 1.21.11 移植等于重写。详见 `docs/merge-plan/03-review-risks.md` 盲区 7。
```

### 3.3 4 个 prunable worktree：清理

**现状**（实测 `git worktree list`）：

```text
/workspace/VMTools-mod  8517718 [mc-26.3]
/tmp/wt/main            2c78d3f [main] prunable
/tmp/wt/mc-1.21.6       930f112 [mc-1.21.6] prunable
/tmp/wt/mc-26.1         cd5865a [mc-26.1] prunable
/tmp/wt/mc-26.2         963b6d6 [mc-26.2] prunable
```

`prunable` = `.git/worktrees/<name>/gitdir` 指向的目录已不存在（`/tmp` 被清过）。这些是**元数据残留**，不影响任何代码，但会让 `git worktree list` 噪音很大，且 `git branch` 里带 `+` 前缀。

#### 先 dry-run 确认要删什么

```bash
cd /workspace/VMTools-mod
git worktree prune --dry-run -v
```

**实测输出**：

```text
Removing worktrees/main: gitdir file points to non-existent location
Removing worktrees/mc-26.1: gitdir file points to non-existent location
Removing worktrees/mc-26.2: gitdir file points to non-existent location
Removing worktrees/mc-1.21.6: gitdir file points to non-existent location
```

#### 确认无误后执行

```bash
cd /workspace/VMTools-mod
git worktree prune -v
git worktree list          # 期望只剩 /workspace/VMTools-mod 一行
git branch                 # 期望 5 个分支都不再有 + 前缀
```

> 🔴 **注意**：`git worktree prune` **只删元数据，不删分支**。分支 `main` / `mc-1.21.6` / `mc-26.1` / `mc-26.2` 仍然存在且内容完好 —— 这是符合 §3.2"冻结不删"的。
>
> ⚠️ **不要在 `/tmp/wt/*` 路径下执行任何 `rm -rf`** —— 那些目录本来就不存在。如果它们存在（比如你的环境没被清过），先 `git -C /tmp/wt/main status` 确认没有未提交改动，再删。

### 3.4 VMFashion 仓库：合并完成后的处置

**在合并**过程中**：VMFashion 仓库保持只读参考地位，**不做任何改动**（除了 §2 的基线提交）。

**合并完成、5.0 验收通过后**：

```bash
cd /workspace/VMFashion-mod

# 1) 打归档 tag
git tag -a v2.0.1-final -m "VMFashion 最终版。v2.0.1 的全部功能已并入 VMTools 5.0（mod id: vmtools），本仓库归档。"
git tag -l 'v2.0.1*'

# 2) README 顶部加 deprecation 横幅
#    在 README.md 第 1 行之前插入以下内容：
```

**README 横幅内容**（放在文件最顶部，第一个 `#` 标题之前）：

```markdown
> # ⚠️ 本仓库已归档（Archived）
>
> **VMFashion 2.0.1 的全部功能（时装 + 标点）已并入 [VMTools 5.0](https://github.com/venuyu045/VMTools-mod)。**
>
> - 🎯 **请不要再安装本仓库的 jar**。装 VMTools 5.0 即可获得时装、标点、路径点、自动逃逸全部功能。
> - 🗑️ **升级时请删除** `mods/vmfashion-*.jar`。旧 jar 与新 jar 共存会导致按键重复注册、HUD 画两遍、mixin 注入两次，**大概率启动崩溃**。
> - 📦 **新增前置依赖**：VMTools 5.0 需要 [GeckoLib](https://modrinth.com/mod/geckolib) 5.5.7+（时装渲染引擎）。
> - 🔄 **数据自动迁移**：首次启动会自动把 `config/vmfashion/` 迁移到新位置，旧文件保留在 `config/vmtools/legacy-backup/`，不会丢数据。
>
> 本仓库保持只读，保留历史提交与 Release 下载。
```

```bash
cd /workspace/VMFashion-mod
git add README.md
git commit -m "docs: 归档说明 —— 全部功能已并入 VMTools 5.0"
```

**VMPing 仓库**（已确认归档不参与合并）：

```bash
cd /workspace/VMPing-mod
git tag -a v0.1.0-final -m "VMPing 最终版。标点功能自 VMFashion 2.0 起已并入，现统一到 VMTools 5.0。本仓库归档。"
# README 顶部加同款横幅，指向 VMTools 5.0
git add README.md
git commit -m "docs: 归档说明 —— 标点功能已并入 VMTools 5.0"
```

> ⚠️ **GitHub 仓库的 "Archive" 按钮无法在此环境点击**（无 GitHub 权限，见 §8）。上面的 tag + README 提交是**本地能做的全部**，Archive 动作交给用户。

---

## 4. 分阶段执行计划（P2~P11）

### 4.0 通用约定（每个阶段都适用）

**每个阶段的收尾动作固定为这 5 条**：

```bash
# ① 编译必须绿（硬要求）
cd /workspace/VMTools-mod
JAVA_HOME=/opt/jdk25/current GRADLE_USER_HOME=/tmp/gradle-home \
  ./gradlew build -Dorg.gradle.jvmargs="-Xmx768m -XX:MaxMetaspaceSize=320m -XX:+UseSerialGC"

# ② 有测试的跑测试
JAVA_HOME=/opt/jdk25/current GRADLE_USER_HOME=/tmp/gradle-home ./gradlew test

# ③ 看 diff 规模是否符合预期（防止误删/误加）
git diff --stat HEAD

# ④ 提交
git add -A && git commit -m "refactor: 阶段完成（消息内容按 §7 的模板填，不要照抄这一行）"

# ⑤ 打阶段 tag（便于回滚）。把 N 换成当前阶段号
N=4
git tag -a "stage-P$N" -m "VMTools 5.0 合并：P$N 完成"
```

**每个阶段的回滚命令固定为**：

```bash
# 回滚到上一阶段（把 P4 换成你要回滚到的阶段号，例如 stage-P3）
PREV=stage-P3
git reset --hard "$PREV"

# 或只回滚最后一个提交
git reset --hard HEAD~1
```

---

### P2 —— 阶段 0：建分支 + 构建脚手架 + 空壳入口（1.5 h，1 个提交）

**目标**：`./gradlew build` 能产出一个**空 jar**，里面有 `fabric.mod.json`、空 mixins.json、一个什么都不做的入口类。

**产出物**：

| 文件 | 动作 | 来源 |
|---|---|---|
| `build.gradle` | **改** | VMFashion 版为基础（它有 GeckoLib + JUnit + test 源集配置），`archivesName` 改 `vmtools-mc26.3`，`mods` 块的 id 改 `vmtools` |
| `gradle.properties` | **改** | 合并 §1.3 的内存参数 + 新版本号 5.0.0 + GeckoLib/JUnit/ModMenu 版本 |
| `settings.gradle` | **改** | VMFashion 版（多了 Modrinth / Terraformers 仓库），`rootProject.name` 改 `vmtools` |
| `gradle/wrapper/*` | 保持 | VMTools 现有（9.7.1），不换 |
| `src/main/resources/fabric.mod.json` | **改** | 按 01-architecture §5.2，**删掉 `accessWidener` 字段** |
| `src/main/resources/vmtools.mixins.json` | **改** | 先只保留 `LocalPlayerMixin`，`defaultRequire: 0` |
| `src/client/java/com/venus/tools/ToolsClient.java` | **新建** | 空壳：`onInitializeClient()` 里只打一行日志 |
| `src/main/java/com/venus/tools/package-info.java` | 新建 | 可选，占位让 `main` 源集不为空 |

**关键决策：包根用 `com.venus.tools`**（01-architecture §1.1 已论证：与三个旧包都不冲突，避免残留旧 jar 撞类名）。

**具体步骤**：

```bash
cd /workspace/VMTools-mod
git switch merge/5.0     # 已在则跳过

# 1) 备份当前 4.1.0 的构建文件（回滚用，也是 diff 参考）
mkdir -p /tmp/vmtools-4.1.0-scaffold
cp build.gradle gradle.properties settings.gradle /tmp/vmtools-4.1.0-scaffold/

# 2) 建新包结构
mkdir -p src/client/java/com/venus/tools
mkdir -p src/test/java/com/venus/tools

# 3) 写新的 gradle.properties（见下方内容）
# 4) 写新的 build.gradle（见下方内容）
# 5) 写新的 settings.gradle
# 6) 写 fabric.mod.json / vmtools.mixins.json / ToolsClient.java
```

**`gradle.properties` 目标内容**（每项都有出处）：

```properties
# ── Gradle 运行参数（本机 1.8G 内存实测可跑，见 04-implementation-plan §1.3）──
org.gradle.jvmargs=-Xmx768m -XX:MaxMetaspaceSize=320m -XX:+UseSerialGC
org.gradle.parallel=false
org.gradle.configuration-cache=false

# ── 版本矩阵（MC 26.3 单一版本，5.0 起不再维护旧版本）──
minecraft_version=26.3
loader_version=0.20.1
loom_version=1.18.4
fabric_api_version=0.165.2+26.3

# ── 模组标识（mod id 沿用 vmtools，见 03-review-risks 盲区 3）──
mod_version=5.0.0
maven_group=com.venus
archives_base_name=vmtools-mc26.3

# ── 第三方依赖 ──
geckolib_version=5.5.7
junit_version=5.14.4
modmenu_version=21.0.0
```

> 📌 `fabric_api_version` 取 **0.165.2**（VMFashion 侧）而不是 VMTools 的 0.165.0 —— 取较高者，避免降级。

**`build.gradle` 目标内容**（以 VMFashion 版为骨架）：

```gradle
plugins {
	id 'net.fabricmc.fabric-loom' version "${loom_version}"
	id 'maven-publish'
}

version = project.mod_version
group = project.maven_group

base {
	archivesName = project.archives_base_name
}

repositories {
	maven {
		name = 'Modrinth'
		url = 'https://api.modrinth.com/maven'
		content {
			includeGroup 'maven.modrinth'
		}
	}
	maven {
		// Mod Menu 的官方 maven（可选依赖，只在编译期用）
		name = 'Terraformers'
		url = 'https://maven.terraformersmc.com/releases/'
	}
}

loom {
	splitEnvironmentSourceSets()

	mods {
		"vmtools" {          // ← mod id 沿用 vmtools
			sourceSet sourceSets.main
			sourceSet sourceSets.client
		}
	}
}

dependencies {
	minecraft "com.mojang:minecraft:${project.minecraft_version}"
	implementation "net.fabricmc:fabric-loader:${project.loader_version}"
	implementation "net.fabricmc.fabric-api:fabric-api:${project.fabric_api_version}"

	// GeckoLib 5 —— Bedrock 几何/动画渲染引擎（MIT）。5.0 起成为必装依赖。
	implementation "maven.modrinth:geckolib:${project.geckolib_version}"

	// Mod Menu —— 可选集成，compileOnly（玩家不装也能玩）
	compileOnly "com.terraformersmc:modmenu:${project.modmenu_version}"

	// 单元测试
	testImplementation platform("org.junit:junit-bom:${project.junit_version}")
	testImplementation "org.junit.jupiter:junit-jupiter"
	testRuntimeOnly "org.junit.platform:junit-platform-launcher"
}

// splitEnvironmentSourceSets 下 test 默认只依赖 main，补上 client 产出
sourceSets {
	test {
		compileClasspath += sourceSets.client.output
		runtimeClasspath += sourceSets.client.output
	}
}

tasks.named('test') {
	useJUnitPlatform()
	// 内存受限环境：测试 JVM 不要开太大（本机 1.8G，见 04-implementation-plan §1.3）
	maxHeapSize = '512m'
	testLogging {
		events 'passed', 'skipped', 'failed'
		exceptionFormat = 'full'
	}
}

processResources {
	inputs.property "version", project.version
	filesMatching("fabric.mod.json") {
		expand "version": project.version
	}
}

tasks.withType(JavaCompile).configureEach {
	it.options.release = 25
}

java {
	withSourcesJar()
	sourceCompatibility = JavaVersion.VERSION_25
	targetCompatibility = JavaVersion.VERSION_25
}

jar {
	from("LICENSE") {
		rename { "${it}_${project.base.archivesName.get()}" }
	}
}

publishing {
	publications {
		create("mavenJava", MavenPublication) {
			artifactId = project.archives_base_name
			from components.java
		}
	}
	repositories {
	}
}
```

> ⚠️ **P2 阶段的坑**：`src/client/java/com/venus/vmtools/` 下的 29 个旧文件**必须先全部移走**，否则会与新包共存但旧包引用旧 `fabric.mod.json` 的入口 → 编译可能过（类都在）但 `fabric.mod.json` 指向的 `com.venus.tools.ToolsClient` 不存在。
>
> **做法**：P2 先把旧代码整体移到 `legacy/`（不进 jar），P3 开始按域搬回来：

```bash
cd /workspace/VMTools-mod
# 把 4.1.0 的旧源码存到 /tmp 做搬迁源（不留在仓库里，避免被 Loom 扫到）
cp -a src/client/java/com/venus/vmtools /tmp/vmtools-4.1.0-src/
rm -rf src/client/java/com/venus/vmtools
```

**`ToolsClient.java` 空壳内容**：

```java
package com.venus.tools;

import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * VMTools 5.0 唯一入口点（空壳，P2 阶段只验证脚手架可编译）。
 *
 * <p>后续阶段逐步接入：P3 公共层 → P4 路径点/逃逸 → P5 时装 → P6 标点 → P7 串联。
 */
public final class ToolsClient implements ClientModInitializer {

    /** 模组 ID。沿用 {@code vmtools}（4.x → 5.0 版本连续性，见 03-review-risks 盲区 3）。 */
    public static final String MOD_ID = "vmtools";

    /** 全局日志器。 */
    public static final Logger LOGGER = LoggerFactory.getLogger("VMTools");

    @Override
    public void onInitializeClient() {
        LOGGER.info("VMTools 5.0 初始化（P2 脚手架阶段）");
    }
}
```

**P2 验证命令**：

```bash
cd /workspace/VMTools-mod
export JAVA_HOME=/opt/jdk25/current GRADLE_USER_HOME=/tmp/gradle-home

# ① 构建
./gradlew build -Dorg.gradle.jvmargs="-Xmx768m -XX:MaxMetaspaceSize=320m -XX:+UseSerialGC"

# ② jar 名必须是 5.0.0
ls -l build/libs/ | grep -v sources
# 期望：vmtools-mc26.3-5.0.0.jar

# ③ jar 里必须有入口类与元数据
unzip -l build/libs/vmtools-mc26.3-5.0.0.jar | grep -E 'ToolsClient.class|fabric.mod.json|vmtools.mixins.json'

# ④ fabric.mod.json 的 id 与 version 正确
unzip -p build/libs/vmtools-mc26.3-5.0.0.jar fabric.mod.json | python3 -c "
import json,sys
d=json.load(sys.stdin)
assert d['id']=='vmtools', d['id']
assert d['version']=='5.0.0', d['version']
assert d['depends']['geckolib']>='', 'GeckoLib 未进 depends'
print('[OK] id=%s version=%s geckolib=%s' % (d['id'], d['version'], d['depends']['geckolib']))
"

# ⑤ 不含旧包残留（P2 应该完全干净）
unzip -l build/libs/vmtools-mc26.3-5.0.0.jar | grep -E 'com/venus/(vmtools|vmfashion|vmping)/' \
  && echo '[FAIL] 有旧包残留' || echo '[OK] 无旧包残留'
```

**P2 提交信息**：

```
build: 5.0 合并脚手架 —— 包根 com.venus.tools + GeckoLib 依赖 + 内存参数下调

- 包根从 com.venus.vmtools 改为 com.venus.tools（与三个旧包都不冲突，避免残留旧 jar 撞类名）
- build.gradle 以 VMFashion 版为骨架：splitEnvironmentSourceSets + test 源集 + GeckoLib + JUnit
- 新增 GeckoLib 5.5.7 依赖（5.0 起必装，见 03-review-risks 盲区 2）
- gradle.properties 内存参数下调为 -Xmx768m（本机 1.8G 实测可跑，见 04-implementation-plan §1.3）
- mod_version 4.1.0 -> 5.0.0，fabric_api 0.165.0 -> 0.165.2
- fabric.mod.json 按 01-architecture §5.2 重写；不引入 accessWidener（现有 mixin 全用 @Shadow/@Inject）
- 空壳入口 ToolsClient（后续阶段逐步接入）

验证：./gradlew build 通过，产出 vmtools-mc26.3-5.0.0.jar
```

---

### P3 —— 阶段 1：搬公共层（4.0 h，2~3 个提交）

**目标**：`common/` 包就位，12 组同名类的裁决落地（01-architecture §1.2 已定，这里只执行）。

**产出物清单**（按搬迁顺序，每搬完一组立刻编译）：

| 顺序 | 目标文件 | 来源 | 动作 | 单独编译判据 |
|--:|---|---|---|---|
| 1 | `common/path/ToolsPaths.java` | 新建 | 唯一路径真相源（01-architecture §4.2） | 编译 |
| 2 | `common/util/FileUtil.java` | VMFashion 版 | 只改包名，目录名 `vmfashion` → `vmtools` | 编译 |
| 3 | `common/util/ChatUtil.java` | VMFashion 版 | 改包名 + 前缀 `[VMFashion]` → `[VMTools]` | 编译 |
| 4 | `common/util/HashUtil.java` | VMFashion 版 | 只改包名 | 编译 |
| 5 | `common/util/ConcurrentCooldown.java` | VMFashion 版（**§2 已提交的新类**） | 只改包名 | 编译 |
| 6 | `common/util/InFlightDeduplicator.java` | VMFashion 版（**§2 已提交的新类**） | 只改包名 | 编译 |
| 7 | `common/gui/VanillaStyle.java` | **合并两版** | 以 VMTools 版为骨架（16 个 public 常量 + 无 alpha 签名）+ 补 Fashion 版 `separator()` + alpha 重载（01-architecture §1.2⑦） | 编译 |
| 8 | `common/gui/component/ToastWidget.java` | VMFashion 版 | 只改包名（Fashion 版有 `String` + `Component` 双重载，是超集） | 编译 |
| 9 | `common/gui/component/SearchField.java` | VMFashion 版 | 只改包名 + lang 键 `vmfashion.search.hint` → `vmtools.search.hint` | 编译 |
| 10 | `common/gui/ConfirmScreen.java` | VMFashion 版 | 只改包名（Component + i18n 版） | 编译 |
| 11 | `common/gui/UIState.java` | VMFashion 版 | 改包名 + 给 `renderOrder` 加 `@SerializedName(value="renderOrder", alternate={"groupRenderOrder"})`（兼容 VMTools 旧字段，01-architecture §1.2③） | 编译 |
| 12 | `common/gui/KeyBindings.java` | VMFashion 版 | 改包名 + 把 VMTools 的 `waypointKey`（M 键）并入，共 3 个键 | 编译 |
| 13 | `common/config/ToolsConfig.java` + 4 区块类 | 新建 | 4 嵌套区块（common / waypoint / fashion / ping），**丢弃 5 个零引用字段**（00-总纲 §二·补 更正 3） | 编译 + 写个临时 main 验证 load/save 往返 |

**关键风险点：`VanillaStyle`（第 7 项）**

这是合并里最容易踩坑的基础设施文件。01-architecture §1.2⑦ 和 00-总纲 更正 2 都强调了：路径点界面有 **9 个文件、约 60 处调用**依赖 VMTools 版的 public 常量与无 alpha 签名。**直接换成 Fashion 版会编译失败上百处**。

**建议拆成两个提交**：

- 提交 A：搬纯机械类（第 1~6 项 + 8~12 项），全部只改包名
- 提交 B：`VanillaStyle` 合并改造（第 7 项）+ `ToolsConfig` 骨架（第 13 项）

**P3 验证命令**：

```bash
cd /workspace/VMTools-mod
export JAVA_HOME=/opt/jdk25/current GRADLE_USER_HOME=/tmp/gradle-home

# ① 编译
./gradlew build -Dorg.gradle.jvmargs="-Xmx768m -XX:MaxMetaspaceSize=320m -XX:+UseSerialGC"

# ② 检查 common 包已进 jar
unzip -l build/libs/vmtools-mc26.3-5.0.0.jar | grep 'com/venus/tools/common/' | wc -l
# 期望 >= 12

# ③ VanillaStyle 的 public 常量必须都在（路径点界面依赖它们）
javap -cp build/classes/java/client com.venus.tools.common.gui.VanillaStyle \
  | grep -c 'public static final int'
# 期望 >= 16

# ④ UIState 的兼容注解必须在（否则旧玩家的分组层级会重置）
javap -v -cp build/classes/java/client com.venus.tools.common.gui.UIState \
  | grep -A2 'renderOrder' | grep -q 'groupRenderOrder' \
  && echo '[OK] UIState 有 groupRenderOrder 兼容别名' \
  || echo '[WARN] 检查 @SerializedName alternate 是否生效（javap 可能看不到注解值）'

# ⑤ ToolsConfig 往返测试（临时脚本，不进仓库）
cat > /tmp/CfgRoundTrip.java <<'JAVA'
import com.venus.tools.common.config.ToolsConfig;
public class CfgRoundTrip {
    public static void main(String[] a) throws Exception {
        ToolsConfig c = new ToolsConfig();
        c.load();       // 空目录应生成默认值
        c.save();
        c.load();       // 再读回来
        System.out.println("[OK] ToolsConfig 往返成功");
    }
}
JAVA
# 注：需要 MC 类路径，建议改为写 JUnit 测试放 src/test/（更规范）
```

**P3 提交信息模板**：

```
refactor(common): 搬入公共层 12 组同名类 + ToolsPaths 唯一路径真相源

按 01-architecture §1.2 的裁决逐组落地：
- ChatUtil / UIState / ConfirmScreen / SearchField / ToastWidget 取 VMFashion 版（均为超集）
- FileUtil 取其一（两版逐行同构，仅改目录名 vmfashion -> vmtools）
- HashUtil / ConcurrentCooldown / InFlightDeduplicator 原样搬（只改包名）
- VanillaStyle 以 VMTools 版为骨架，补 Fashion 版 separator() 与 alpha 重载
  （路径点界面 9 文件约 60 处调用依赖 public 常量与无 alpha 签名，直接换 Fashion 版会编译失败上百处）
- KeyBindings 取 Fashion 版并并入 VMTools 的 waypointKey（M 键），共 3 个键同属 vmtools:main
- UIState 的 renderOrder 加 @SerializedName alternate=groupRenderOrder（兼容旧玩家分组层级）
- 新增 ToolsPaths（唯一路径真相源）与 ToolsConfig（4 嵌套区块，丢弃 5 个零引用字段）

验证：./gradlew build 通过
```

---

### P4 —— 阶段 2：搬 waypoint + escape 域（3.0 h，2 个提交）

**目标**：路径点 + 自动逃逸 + 血量监控 + 冻结，四个子系统编译通过（还没接到入口）。

**产出物清单**（来自 02-migration-map §1.2 的 29 行映射表）：

| 目标路径 | 源 | 动作 | 备注 |
|---|---|---|---|
| `waypoint/Waypoint.java` | VMTools | 改包名 | 纯数据模型，零 MC 依赖 |
| `waypoint/WaypointColor.java` | VMTools | 改包名 | 9 色枚举 |
| `waypoint/WaypointGroup.java` | VMTools | 改包名 | 纯数据模型 |
| `waypoint/WaypointIO.java` | VMTools | 改包名 | **保留 LocalDateTime TypeAdapter**（Java 25 反射受限，不能动） |
| `waypoint/WaypointManager.java` | VMTools | **改造** | 路径改 `ToolsPaths`；`catch IOException` → `catch Exception` |
| `waypoint/TeleportService.java` | VMTools | 改包名 | 2 处硬编码中文本轮不转 lang（02-migration-map 已定） |
| `waypoint/WaypointUIState.java` | **删除** | 丢弃 | 用 `common/gui/UIState`（02-migration-map #9） |
| `waypoint/gui/WaypointScreen.java` | VMTools | **改造（最高风险，1467 行）** | 分两步：先只改 package + 路径，跑通编译；UIState 收敛留到 P10 |
| `waypoint/gui/EditWaypointScreen.java` | VMTools | **改造（621 行）** | 键值判断改 `InputConstants.KEY_*`（26.3 是 SDL 键码，Esc=41 不是 256） |
| `waypoint/gui/EditGroupScreen.java` | VMTools | 改造 | `VanillaStyle` 引用指向 common |
| `waypoint/gui/ImportConfirmScreen.java` | VMTools | 改造 | 依赖 `WaypointIO` |
| `waypoint/gui/WaypointSettingsScreen.java` | VMTools `SettingsScreen` | **改名 + 改造** | 必须改名（与 Fashion 的 SettingsScreen 冲突，02-migration-map #20） |
| `waypoint/gui/AutoEscapeScreen.java` | VMTools | **改造（568 行）** | 三套 UI 状态持久化之一，先保留原样，记为技术债 |
| `waypoint/gui/component/ColorPicker.java` | VMTools | 改造 | 硬绑 `WaypointColor`，保持耦合是正确选择 |
| `waypoint/escape/AutoEscapeConfig.java` | VMTools | 改造 | 路径改 `ToolsPaths`；补 `catch Exception` |
| `waypoint/escape/AutoEscapeManager.java` | VMTools | 改包名 | 饿汉单例 |
| `waypoint/escape/HealthMonitorConfig.java` | VMTools | 改造 | 同 AutoEscapeConfig |
| `waypoint/escape/HealthMonitorManager.java` | VMTools | 改包名 | 与 AutoEscapeManager 结构对称 |
| `waypoint/freeze/FreezeManager.java` | VMTools | 改包名 | 与 `LocalPlayerMixin` 配对 |
| `mixin/waypoint/LocalPlayerMixin.java` | VMTools | 改包名 + `@Inject` 加 `require = 1` | mixins.json 里 `defaultRequire: 0`，但本 mixin 必须严格 |

**丢弃的文件**（不要搬，用 common 版）：

```text
gui/ConfirmScreen.java      → 用 common/gui/ConfirmScreen
gui/component/SearchField.java → 用 common/gui/component/SearchField
gui/component/ToastWidget.java → 用 common/gui/component/ToastWidget
gui/VanillaStyle.java        → 用 common/gui/VanillaStyle
keybind/KeybindManager.java  → 并入 common/gui/KeyBindings
util/ChatUtil.java           → 用 common/util/ChatUtil
util/FileUtil.java           → 用 common/util/FileUtil
feature/waypoint/UIState.java → 用 common/gui/UIState
config/ModConfig.java        → 拆进 ToolsConfig 的 waypoint 区块
VMToolsClient.java           → 由 ToolsClient 取代
```

**P4 关键技巧：先机械改名，再语义改动**

VMTools 的包结构是**扁平混排**（`gui/` 与 `feature/xxx/` 并列），实测 10 个包：

```text
$ grep -rh '^package ' src/client/java/ | sort | uniq -c | sort -rn
      8 package com.venus.vmtools.gui;                  → waypoint.gui
      7 package com.venus.vmtools.feature.waypoint;     → waypoint
      4 package com.venus.vmtools.feature.escape;       → waypoint.escape
      3 package com.venus.vmtools.gui.component;        → waypoint.gui.component
      2 package com.venus.vmtools.util;                 → common.util（丢弃，用 Fashion 版）
      1 package com.venus.vmtools;                      → ToolsClient（重写）
      1 package com.venus.vmtools.mixin;                → mixin.waypoint
      1 package com.venus.vmtools.keybind;              → common.gui.KeyBindings（丢弃，并入）
      1 package com.venus.vmtools.feature.freeze;       → waypoint.freeze
      1 package com.venus.vmtools.config;               → common.config（丢弃，拆进 ToolsConfig）
```

**所以不能一条 sed 搞定**。推荐按目录分批搬，每批搬完立刻编译：

```bash
cd /workspace/VMTools-mod
SRC=/workspace/VMTools-mod/src/client/java/com/venus/vmtools

# ── 批 1：waypoint 域（7 个 feature.waypoint 文件，全部保留）──
mkdir -p src/client/java/com/venus/tools/waypoint
cp $SRC/feature/waypoint/Waypoint.java \
   $SRC/feature/waypoint/WaypointColor.java \
   $SRC/feature/waypoint/WaypointGroup.java \
   $SRC/feature/waypoint/WaypointIO.java \
   $SRC/feature/waypoint/WaypointManager.java \
   $SRC/feature/waypoint/TeleportService.java \
   src/client/java/com/venus/tools/waypoint/
# ⚠️ feature/waypoint/UIState.java 不搬（丢弃，用 common/gui/UIState）

# ── 批 2：escape + freeze（5 个）──
mkdir -p src/client/java/com/venus/tools/waypoint/escape \
         src/client/java/com/venus/tools/waypoint/freeze
cp $SRC/feature/escape/*.java   src/client/java/com/venus/tools/waypoint/escape/
cp $SRC/feature/freeze/*.java   src/client/java/com/venus/tools/waypoint/freeze/

# ── 批 3：waypoint 的 GUI（11 个 gui 文件，丢弃 3 个用 common 版）──
mkdir -p src/client/java/com/venus/tools/waypoint/gui/component
cp $SRC/gui/WaypointScreen.java \
   $SRC/gui/EditWaypointScreen.java \
   $SRC/gui/EditGroupScreen.java \
   $SRC/gui/ImportConfirmScreen.java \
   $SRC/gui/AutoEscapeScreen.java \
   src/client/java/com/venus/tools/waypoint/gui/
cp $SRC/gui/SettingsScreen.java \
   src/client/java/com/venus/tools/waypoint/gui/WaypointSettingsScreen.java   # 改名
cp $SRC/gui/component/ColorPicker.java \
   src/client/java/com/venus/tools/waypoint/gui/component/
# ⚠️ gui/ConfirmScreen.java / gui/VanillaStyle.java / gui/component/{SearchField,ToastWidget}.java
#    不搬（丢弃，用 common 版，见 02-migration-map §1.2 #16/#21/#24/#25）

# ── 批 4：mixin（1 个）──
mkdir -p src/client/java/com/venus/tools/mixin/waypoint
cp $SRC/mixin/LocalPlayerMixin.java src/client/java/com/venus/tools/mixin/waypoint/

# ── 批 5：不搬的（丢弃清单，确认这些文件没被复制过来）──
#   VMToolsClient.java          → ToolsClient 重写
#   config/ModConfig.java       → 拆进 ToolsConfig 的 waypoint 区块
#   util/ChatUtil.java          → 用 common/util/ChatUtil
#   util/FileUtil.java          → 用 common/util/FileUtil
#   keybind/KeybindManager.java → 并入 common/gui/KeyBindings
#   feature/waypoint/UIState.java → 用 common/gui/UIState
#   gui/ConfirmScreen.java      → 用 common/gui/ConfirmScreen
#   gui/VanillaStyle.java       → 用 common/gui/VanillaStyle
#   gui/component/SearchField.java → 用 common/gui/component/SearchField
#   gui/component/ToastWidget.java → 用 common/gui/component/ToastWidget

# ── 批 6：改包名（全局替换，防全限定名漏网）──
# 实测 VMTools 有 1 处全限定名引用：
#   gui/EditWaypointScreen.java:32
#     private static final int COMMAND_MAX_LENGTH =
#         com.venus.vmtools.feature.waypoint.TeleportService.MAX_COMMAND_LENGTH;
find src/client/java/com/venus/tools/waypoint -name '*.java' -exec \
  sed -i 's/com\.venus\.vmtools\.feature\.waypoint/com.venus.tools.waypoint/g;
          s/com\.venus\.vmtools\.feature\.escape/com.venus.tools.waypoint.escape/g;
          s/com\.venus\.vmtools\.feature\.freeze/com.venus.tools.waypoint.freeze/g;
          s/com\.venus\.vmtools\.gui\.component/com.venus.tools.waypoint.gui.component/g;
          s/com\.venus\.vmtools\.gui/com.venus.tools.waypoint.gui/g;
          s/com\.venus\.vmtools\.config/com.venus.tools.common.config/g;
          s/com\.venus\.vmtools\.util/com.venus.tools.common.util/g' {} \;
find src/client/java/com/venus/tools/mixin/waypoint -name '*.java' -exec \
  sed -i 's/com\.venus\.vmtools\.mixin/com.venus.tools.mixin.waypoint/g;
          s/com\.venus\.vmtools\.feature\.freeze/com.venus.tools.waypoint.freeze/g' {} \;

# ── 批 7：把入口类引用换成 ToolsClient（9 处，实测）──
# 这 9 处 import com.venus.vmtools.VMToolsClient 不会匹配上面的任何包名规则
# （因为 com.venus.vmtools 后面直接跟类名，没有子包），必须单独处理。
# 实测位置：WaypointScreen / EditWaypointScreen / EditGroupScreen / ImportConfirmScreen /
#          WaypointSettingsScreen / TeleportService / WaypointManager / WaypointIO / FreezeManager
find src/client/java/com/venus/tools -name '*.java' -exec \
  sed -i 's/com\.venus\.vmtools\.VMToolsClient/com.venus.tools.ToolsClient/g' {} \;

# ── 批 8：验证旧包名清零 ──
grep -rn 'com\.venus\.vmtools' src/client/java/com/venus/tools/ | wc -l   # 期望 0

# ── 批 9：编译 —— 这一步的错误必须全部是"找不到类"，不能是"方法签名不对"──
./gradlew compileClientJava 2>&1 | grep -E 'error:' | head -20
```

> 📌 **`VMToolsClient` → `ToolsClient` 的静态成员映射**（P2 的 `ToolsClient` 只定义了 `MOD_ID` 与 `LOGGER`，P4 需要补全）：
>
> | VMToolsClient 的成员 | 在 ToolsClient 里的对应 |
> |---|---|
> | `VMToolsClient.MOD_ID` | `ToolsClient.MOD_ID`（P2 已建） |
> | `VMToolsClient.LOGGER` | `ToolsClient.LOGGER`（P2 已建） |
> | `VMToolsClient.getConfig()` | `ToolsClient.config()`（P3 建） |
> | `VMToolsClient.getInstance()` | 不需要（改成直接调静态方法） |
>
> 🔴 **P4 会有一批编译错误是"ToolsClient 没有 config() 方法"** —— 这是**预期内**的。处理方式：先在 `ToolsClient` 里补一个 `public static ToolsConfig config()` 返回 P3 建好的配置实例（或返回 `new ToolsConfig()` 的空壳），让 P4 能编译；P7 再接入真实实例。

> 📌 **sed 顺序很重要**：`gui.component` 必须排在 `gui` **之前**，否则先被 `gui` 规则吃掉。上面的写法把更具体的规则放前面。
>
> 📌 **第 2 遍改语义**（编译绿了之后再做）：`ToolsPaths` 引用、`config.getWaypoint()` 访问、`InputConstants` 键码。

**P4 验证命令**：

```bash
cd /workspace/VMTools-mod
export JAVA_HOME=/opt/jdk25/current GRADLE_USER_HOME=/tmp/gradle-home

# ① 编译
./gradlew build -Dorg.gradle.jvmargs="-Xmx768m -XX:MaxMetaspaceSize=320m -XX:+UseSerialGC"

# ② waypoint 包进 jar
unzip -l build/libs/vmtools-mc26.3-5.0.0.jar | grep -c 'com/venus/tools/waypoint/'
# 期望 >= 18

# ③ LocalPlayerMixin 必须在
unzip -l build/libs/vmtools-mc26.3-5.0.0.jar | grep 'LocalPlayerMixin.class'
# 期望：com/venus/tools/mixin/waypoint/LocalPlayerMixin.class

# ④ mixins.json 里登记的类必须都在 jar 里（这是最容易被忽略的检查）
python3 - <<'PY'
import json, subprocess, sys, glob
jar = glob.glob('build/libs/*-5.0.0.jar')[0]
listing = subprocess.run(['unzip','-l',jar], capture_output=True, text=True).stdout
cfg = json.loads(subprocess.run(['unzip','-p',jar,'vmtools.mixins.json'],
                                capture_output=True, text=True).stdout)
pkg = cfg['package'].replace('.', '/')
missing = []
for entry in cfg.get('client', []) + cfg.get('server', []) + cfg.get('mixins', []):
    cls = f"{pkg}/{entry.replace('.', '/')}.class"
    if cls not in listing:
        missing.append(entry)
if missing:
    print('[FAIL] mixins.json 登记但 jar 里不存在:', missing); sys.exit(1)
print(f'[OK] {len(cfg.get("client", []))} 个 client mixin 全部存在')
PY

# ⑤ 硬编码的旧路径不能残留
#    实测 VMTools 4.1.0 里有 2 处：WaypointScreen.java:1301 与 :1385
#    以及 FileUtil.java:18 的 CONFIG_DIR 常量（搬进 common 后应改用 ToolsPaths）
grep -rn 'resolve("vmtools")' src/client/java/com/venus/tools/ \
  && echo '[FAIL] 还有硬编码的 resolve("vmtools")' || echo '[OK] 无硬编码旧路径'
```

**P4 提交信息模板**：

```
refactor(waypoint): 搬入路径点 + 自动逃逸 + 血量监控 + 冻结四个子系统

- 路径点：Waypoint / WaypointColor / WaypointGroup / WaypointIO 原样搬（仅改包名）
  WaypointIO 的手写 LocalDateTime TypeAdapter 保留不动（Java 25 反射受限，必须显式注册）
- WaypointManager 改造：持久化路径统一走 ToolsPaths；catch IOException -> catch Exception
- GUI：WaypointScreen(1467行) / EditWaypointScreen(621行) / AutoEscapeScreen(568行) 改造
  EditWaypointScreen 的键值判断改用 InputConstants.KEY_*（26.3 是 SDL 键码，Esc=41 不是 256）
  SettingsScreen 改名 WaypointSettingsScreen（与时装侧同名类冲突）
- 丢弃 10 个文件，改用 common 层实现（ConfirmScreen/SearchField/ToastWidget/VanillaStyle/
  KeyBindings/ChatUtil/FileUtil/UIState/ModConfig/VMToolsClient），见 02-migration-map §1.2
- 冻结：FreezeManager + LocalPlayerMixin（@Inject 单独标 require=1，不跟随 defaultRequire:0）

验证：./gradlew build 通过；18 个 waypoint 类 + LocalPlayerMixin 均进 jar
```

---

### P5 —— 阶段 3：搬 fashion 域（6.0 h，3 个提交，**最大工作量**）

**目标**：时装本体 67 个 client 类 + 13 个渲染 mixin + 37 个 test 类搬入 `com.venus.tools.fashion.*`，GeckoLib 链路通。

> 📌 **精确的文件划分**（实测 `find`，2026-11-18）：
>
> | 归属 | client 类 | test 类 | 说明 |
> |---|---:|---:|---|
> | **fashion 本体**（P5） | **67** | **37** | `cosmetic/` 9 + `render/` 15 + `gui/` 11 + `net/` 8 + `loadout/` 6 + `util/` 5 + `sync/` 3 + `config/` 3 + `resource/` 2 + `command/` 2 + `ui/` 1 + `integration/` 1 + 根 1 |
> | **渲染 mixin**（P5） | **13** | 0 | `mixin/*.java`（ArmorLayer / CapeLayer / PlayerModel 等） |
> | **ping 域**（P6） | **23** | **11** | 见 P6 |
> | **ping mixin**（P6） | **2** | 0 | `mixin/ping/` |
> | **合计** | **105** | **48** | 与 VMFashion 仓库实测一致 |
>
> ⚠️ 注意 `config/` 下的 `PingSettings.java` 虽然物理上在 fashion 包里，但语义属于 ping —— 它被两侧共同引用，**在 P5 就要搬**（见下方红框说明）。

**为什么拆 3 个提交**：80 个 client 文件（67 本体 + 13 mixin）的机械改名 + 语义改动 + 37 个测试改造混在一个提交里，diff 会有上万行，review 不了，出问题也定位不了。

| 提交 | 内容 | 文件数 |
|---|---|--:|
| A | **机械改名**：`com.venus.vmfashion.*` → `com.venus.tools.fashion.*`（纯 package/import） | 80（67 本体 + 13 mixin） |
| B | **语义改动**：`VMFashionClient` 引用 → `ToolsClient`；`ModConfig` → `ToolsConfig`；资源路径 `assets/vmfashion/` → `assets/vmtools/` | 约 20 |
| C | **测试改造**：37 个 test 的包名 + import | 37 |

**提交 A 的具体做法**：

```bash
cd /workspace/VMTools-mod

# 1) 只复制 fashion 本体 + 13 个渲染 mixin，排除 ping 域与 mixin/ping（P6 再搬）
#    ⚠️ 本容器**没有 rsync**（实测 `which rsync` 无输出），所以用 tar 排除法（已实测 80 文件）
mkdir -p src/client/java/com/venus/tools/fashion
(cd /workspace/VMFashion-mod/src/client/java/com/venus/vmfashion && \
 tar -cf - --exclude='ping' .) | tar -xf - -C src/client/java/com/venus/tools/fashion/

# 1.5) 把 13 个渲染 mixin 移到 mixin/fashion/ 下（与 ping mixin 并列）
mkdir -p src/client/java/com/venus/tools/mixin/fashion
mv src/client/java/com/venus/tools/fashion/mixin/*.java \
   src/client/java/com/venus/tools/mixin/fashion/
rmdir src/client/java/com/venus/tools/fashion/mixin

# 2) 批量改包名
#    🔴 关键：必须用**全局替换**，不能只改行首的 package/import！
#    实测只改行首会漏掉 9 处**全限定名引用**（分布在 5 个文件）：
#      render/CosmeticAssets.java:88,137,198,210,211
#      render/anim/AnimationCache.java / loadout/LoadoutService.java
#      loadout/LoadoutProvider.java / ui/UIState.java
#    典型写法：Map<String, com.venus.vmfashion.render.anim.BedrockAnimation>
#              com.venus.vmfashion.render.anim.AnimationCache.invalidate();
find src/client/java/com/venus/tools/fashion -name '*.java' -exec \
  sed -i 's/com\.venus\.vmfashion/com.venus.tools.fashion/g' {} \;
find src/client/java/com/venus/tools/mixin/fashion -name '*.java' -exec \
  sed -i 's/com\.venus\.vmfashion/com.venus.tools.fashion/g' {} \;
# 注：mixin/fashion 下的包名会变成 com.venus.tools.fashion.mixin，需再单独修正为
#     com.venus.tools.mixin.fashion（见 2.5）
find src/client/java/com/venus/tools/mixin/fashion -name '*.java' -exec \
  sed -i 's/^package com\.venus\.tools\.fashion\.mixin/package com.venus.tools.mixin.fashion/' {} \;

# 3) 验证没有漏网的（必须无输出）
grep -rn 'com\.venus\.vmfashion' src/client/java/com/venus/tools/ | wc -l
# 期望：0

# 3.5) 核对文件数（应为 67 + 13 = 80）
echo -n "fashion 本体: "; find src/client/java/com/venus/tools/fashion -name '*.java' | wc -l   # 期望 67
echo -n "fashion mixin: "; find src/client/java/com/venus/tools/mixin/fashion -name '*.java' | wc -l # 期望 13

# 4) 编译 —— 这一步的错误应该全是"找不到 com.venus.tools.common.* 的类"或
#    "找不到 VMFashionClient"，不应该有别的
./gradlew compileClientJava 2>&1 | grep -E 'error:' | head -30
```

**提交 B 的语义改动清单**（02-migration-map §2 已逐文件列出，这里只列改动类型）：

| 改动类型 | 涉及文件数 | 具体做法 |
|---|--:|---|
| `VMFashionClient.xxx` → `ToolsClient.xxx` | 约 14 | 用 IDE 的 Rename 或 `sed`；注意 `VMFashionClient` 的静态字段（`LOGGER` / `config()` / `MOD_ID`）要逐个对应到 `ToolsClient` 的等价物 |
| `ModConfig.UI` → `ToolsConfig.UI` | 约 8 | 色板常量去重合并（两版数值相同，取一处） |
| `config/vmfashion/` 字符串 → `ToolsPaths` 常量 | 约 6 | **不要留任何硬编码路径** |
| `assets/vmfashion/` 字符串 → `assets/vmtools/` | 3（含 `DefaultPackInstaller`） | 02-migration-map 特别提醒：`pack.json` 的 `author` 保持 `"VMFashion"`（内容归属不改） |
| `PingSettings` 访问路径 | 2 | 改为 `config.getPing()`（P6 才搬 ping，这里先留 TODO 或直接搬 `PingSettings`） |

> 🔴 **`PingSettings` 的处理**：VMFashion 的 `PingSettings` 被 `fashion` 域和 `ping` 域共同引用。建议**在 P5 提交 B 里一起搬 `PingSettings` 到 `common/config/`**，避免 P5 编译不过（否则要等 P6）。

**提交 C：测试改造**

```bash
cd /workspace/VMTools-mod
mkdir -p src/test/java/com/venus/tools/fashion
(cd /workspace/VMFashion-mod/src/test/java/com/venus/vmfashion && \
 tar -cf - --exclude='ping' .) | tar -xf - -C src/test/java/com/venus/tools/fashion/

find src/test/java/com/venus/tools/fashion -name '*.java' -exec \
  sed -i 's/com\.venus\.vmfashion/com.venus.tools.fashion/g' {} \;

# 核对：37 个（48 总 - 11 个 ping 测试），且无旧包名残留
find src/test/java/com/venus/tools/fashion -name '*.java' | wc -l   # 期望 37
grep -rn 'com\.venus\.vmfashion' src/test/java/com/venus/tools/ | wc -l  # 期望 0
```

**P5 验证命令**：

```bash
cd /workspace/VMTools-mod
export JAVA_HOME=/opt/jdk25/current GRADLE_USER_HOME=/tmp/gradle-home

# ① 编译
./gradlew build -Dorg.gradle.jvmargs="-Xmx768m -XX:MaxMetaspaceSize=320m -XX:+UseSerialGC"

# ② 测试（这是 P5 最重要的判据 —— 37 个测试类必须全绿）
./gradlew test
# 期望：BUILD SUCCESSFUL。注意 P5 阶段只搬了 fashion 的 37 个测试，
#       ping 的 11 个测试类要等 P6，所以此时测试方法数会 < 501 基线

# ③ 测试数量核对
python3 - <<'PY'
import glob, re
total = failed = 0
for f in glob.glob('build/test-results/test/*.xml'):
    s = open(f).read()
    m = re.search(r'tests="(\d+)"', s)
    if m: total += int(m.group(1))
    if re.search(r'failures="[1-9]', s) or re.search(r'errors="[1-9]', s): failed += 1
print(f'测试方法总数: {total}，失败文件数: {failed}')
assert failed == 0, '有测试失败'
PY
# 期望：失败文件数 0。测试方法数在 P5 阶段小于 501（缺 ping 的 11 个类），P6 之后补齐

# ④ fashion 包进 jar（67 个类，编译后 class 数会更多，因为有内部类）
unzip -l build/libs/vmtools-mc26.3-5.0.0.jar | grep -c 'com/venus/tools/fashion/'
# 期望 >= 67

# ④b fashion mixin 进 jar
unzip -l build/libs/vmtools-mc26.3-5.0.0.jar | grep -c 'com/venus/tools/mixin/fashion/'
# 期望 >= 13

# ⑤ GeckoLib 的类型引用必须能解析（4 个硬 import 文件）
unzip -l build/libs/vmtools-mc26.3-5.0.0.jar | grep -E \
  'CosmeticAssets|EmissiveMask|GeoModelRenderer|anim/AnimationFrame'
# 期望 4 行

# ⑥ 旧包名不能残留（这是 02-migration-map 的硬检查项）
unzip -l build/libs/vmtools-mc26.3-5.0.0.jar | grep 'com/venus/vmfashion/' \
  && echo '[FAIL] 有 com/venus/vmfashion 残留' || echo '[OK] 无旧包残留'
```

> ⚠️ **`tools/verify/run.sh` 在 P5 还跑不了** —— 它依赖 `build/classes/java/client` 与 `print-classpath.gradle`，而且里面的 `$MOD_DIR/src/main/resources/vmfashion.mixins.json` 要改。建议 P5 只跑 ①②③④⑤⑥，`tools/verify` 的搬迁放到 P9（资源阶段），实际执行放到 P11（验收）。

**P5 提交信息模板**（3 条）：

```
refactor(fashion): 机械改名 —— com.venus.vmfashion.* -> com.venus.tools.fashion.*

80 个 client 文件（67 个 fashion 本体 + 13 个渲染 mixin）搬入 fashion 域，
本提交只做 package/import 替换，不改任何逻辑。
ping 域（23 类）与 ping mixin（2 个）留给 P6。
（先机械改名、再语义改动，混在一起会分不清编译错误的原因 —— 见 04-implementation-plan §4.0）
```

```
refactor(fashion): 语义改动 —— 入口引用 / 配置访问 / 资源路径

- VMFashionClient 的静态引用（约 14 文件）改为 ToolsClient
- ModConfig.UI -> ToolsConfig.UI（两版色板数值相同，去重到一处）
- 配置路径统一走 ToolsPaths，清除 6 处硬编码 config/vmfashion/
- 资源路径 assets/vmfashion/ -> assets/vmtools/（3 文件，含 DefaultPackInstaller）
  注：official_pack/pack.json 的 author 保持 "VMFashion"（内容归属不改）
- PingSettings 提前搬入 common/config/（被 fashion 与 ping 两侧共同引用）
```

```
test(fashion): 37 个测试类改包名

包名 com.venus.vmfashion.* -> com.venus.tools.fashion.*，断言逻辑不变。
ping 的 11 个测试类留给 P6（此时测试方法数会暂时少于 501 基线，P6 后补齐）。
验证：./gradlew test 零失败
```

---

### P6 —— 阶段 4：搬 ping 域（2.5 h，1 个提交）

**目标**：**23 个类 + 2 个 mixin + 11 个测试类**搬入 `com.venus.tools.ping.*`。

**产出物**（VMFashion 的 `ping/` 子包，**不是** VMPing 仓库。以下为 2026-11-18 实测 `find` 结果）：

| 目录 | 类数 | 类清单 |
|---|--:|---|
| `ping/`（顶层） | 1 | `PingService` |
| `ping/command/` | 1 | `PingCommand` |
| `ping/core/` | 7 | `ClientContext` / `PingClock` / `PingData` / `PingKind` / `PingStore` / `PollGuard`（§2 新类）/ `RoomKey` |
| `ping/gui/` | 3 | `PingWheelScreen` / `WheelClosePolicy` / `WheelGeometry` |
| `ping/hud/` | 1 | `StatusOverlay` |
| `ping/net/` | 4 | `PingApi` / `PingAuthBridge` / `PingCodec` / `PingRelay` |
| `ping/render/` | 5 | `CameraCapture` / `EdgeIndicator` / `EdgeIndicatorMath` / `PingRenderer` / `WorldProjector` |
| `ping/util/` | 1 | `SoundPlayer` |
| `mixin/ping/` | 2 | `GameRendererMixin` / `MinecraftPickBlockMixin` |
| **合计** | **23 + 2** | 另有 `gui/PingSettingsScreen` 与 `config/PingSettings`（P5 已随 fashion 搬，语义归 ping） |

**测试类**（11 个，实测）：

```bash
cd /workspace/VMFashion-mod
find src/test/java/com/venus/vmfashion/ping -name '*.java' | sed 's|.*/vmfashion/||' | sort
```

> 📌 **执行前必须重新 `find` 确认类数**，不要照抄本表：

```bash
find /workspace/VMFashion-mod/src/client/java/com/venus/vmfashion/ping -name '*.java' | wc -l   # 实测 23
ls /workspace/VMFashion-mod/src/client/java/com/venus/vmfashion/mixin/ping/*.java               # 实测 2 个
find /workspace/VMFashion-mod/src/test/java/com/venus/vmfashion/ping -name '*.java' | wc -l     # 实测 11
```

**搬 ping 域的具体命令**：

```bash
cd /workspace/VMTools-mod

# 1) 只搬 ping/ 子包
mkdir -p src/client/java/com/venus/tools/ping
cp -a /workspace/VMFashion-mod/src/client/java/com/venus/vmfashion/ping/. \
      src/client/java/com/venus/tools/ping/

# 2) 搬 2 个 ping mixin
mkdir -p src/client/java/com/venus/tools/mixin/ping
cp -a /workspace/VMFashion-mod/src/client/java/com/venus/vmfashion/mixin/ping/. \
      src/client/java/com/venus/tools/mixin/ping/

# 3) 改包名（同样用全局替换，防全限定名漏网）
#    注意顺序：先改 ping 子包（更具体），再改 mixin.ping，最后收尾其他残留
find src/client/java/com/venus/tools/ping -name '*.java' -exec \
  sed -i 's/com\.venus\.vmfashion\.ping/com.venus.tools.ping/g' {} \;
# ping 域内部对其他 fashion 类的引用（如 SyncService / FashionAuth）
find src/client/java/com/venus/tools/ping -name '*.java' -exec \
  sed -i 's/com\.venus\.vmfashion/com.venus.tools.fashion/g' {} \;

find src/client/java/com/venus/tools/mixin/ping -name '*.java' -exec \
  sed -i 's/com\.venus\.vmfashion\.ping/com.venus.tools.ping/g; s/^package com\.venus\.tools\.mixin\.ping/package com.venus.tools.mixin.ping/' {} \;
find src/client/java/com/venus/tools/mixin/ping -name '*.java' -exec \
  sed -i 's/com\.venus\.vmfashion/com.venus.tools.fashion/g' {} \;

# 4) 搬测试
mkdir -p src/test/java/com/venus/tools/ping
cp -a /workspace/VMFashion-mod/src/test/java/com/venus/vmfashion/ping/. \
      src/test/java/com/venus/tools/ping/
find src/test/java/com/venus/tools/ping -name '*.java' -exec \
  sed -i 's/com\.venus\.vmfashion\.ping/com.venus.tools.ping/g' {} \;
find src/test/java/com/venus/tools/ping -name '*.java' -exec \
  sed -i 's/com\.venus\.vmfashion/com.venus.tools.fashion/g' {} \;

# 5) 核对
echo -n "ping 类: "; find src/client/java/com/venus/tools/ping -name '*.java' | wc -l        # 期望 23
echo -n "ping mixin: "; find src/client/java/com/venus/tools/mixin/ping -name '*.java' | wc -l  # 期望 2
echo -n "ping 测试: "; find src/test/java/com/venus/tools/ping -name '*.java' | wc -l        # 期望 11
echo -n "旧包名残留: "; grep -rn 'com\.venus\.vmfashion' src/ | wc -l                          # 期望 0
```

**关键：两个 ping mixin 必须搬 VMFashion 版，不是 VMPing 版**

01-architecture §1.4 已 diff 证明：
- `GameRendererMixin`：两版逻辑相同，取 Fashion 版
- `MinecraftPickBlockMixin`：**VMPing 版的守卫永远不成立（死代码）**，Fashion 版加了 `pingKey.isDown()` 兜住那一帧

**P6 验证命令**：

```bash
cd /workspace/VMTools-mod
export JAVA_HOME=/opt/jdk25/current GRADLE_USER_HOME=/tmp/gradle-home

# ① 编译 + 测试
./gradlew build test -Dorg.gradle.jvmargs="-Xmx768m -XX:MaxMetaspaceSize=320m -XX:+UseSerialGC"

# ② 测试数必须回到 501 基线（P5 的 37 + P6 的 11 = 48 个测试类）
python3 - <<'PY'
import glob, re
total = failed = 0
for f in glob.glob('build/test-results/test/*.xml'):
    s = open(f).read()
    m = re.search(r'tests="(\d+)"', s)
    if m: total += int(m.group(1))
    if re.search(r'failures="[1-9]', s) or re.search(r'errors="[1-9]', s): failed += 1
print(f'测试方法总数: {total}，失败文件数: {failed}')
assert failed == 0, '有测试失败'
assert total >= 501, f'测试数少于 VMFashion 基线 501，实际 {total}'
PY
# 期望：测试方法总数 >= 501，失败文件数: 0

# ③ ping 包进 jar
unzip -l build/libs/vmtools-mc26.3-5.0.0.jar | grep -c 'com/venus/tools/ping/'
# 期望 >= 23（编译后含内部类会更多）

# ④ 两个 ping mixin 必须在 jar 里
unzip -l build/libs/vmtools-mc26.3-5.0.0.jar | grep -E 'mixin/ping/(GameRenderer|MinecraftPickBlock)Mixin.class'
# 期望 2 行

# ⑤ mixins.json 的 total 必须是 16
unzip -p build/libs/vmtools-mc26.3-5.0.0.jar vmtools.mixins.json | python3 -c "
import json,sys
d=json.load(sys.stdin)
n=len(d.get('client',[]))
print(f'client mixin 数: {n}')
assert n == 16, f'期望 16，实际 {n}'
assert d['injectors']['defaultRequire'] == 0, 'defaultRequire 必须是 0'
print('[OK] 16 个 mixin，defaultRequire=0')
"

# ⑥ VMPing 的痕迹一个都不该有
grep -rn 'com\.venus\.vmping' src/ && echo '[FAIL] 有 VMPing 引用' || echo '[OK] 无 VMPing 引用'
```

**P6 提交信息模板**：

```
refactor(ping): 搬入标点子系统（23 类 + 2 个 mixin + 11 个测试，源自 VMFashion 内置版）

- 整体搬 VMFashion 的 com.venus.vmfashion.ping.*（VMPing 仓库一个文件都不搬，
  它的 29 个类里 27 个在 VMFashion 有同名实现且是超集，见 02-migration-map §3）
- 包结构保留 VMFashion 的子包划分：core(7) / net(4) / gui(3) / render(5) / hud(1) /
  command(1) / util(1) / 顶层 PingService(1)
- 两个 mixin 取 VMFashion 版：MinecraftPickBlockMixin 的 VMPing 版守卫永远不成立（死代码），
  Fashion 版加 pingKey.isDown() 兜住轮盘打开那一帧（01-architecture §1.4）
- PollGuard / ConcurrentCooldown / InFlightDeduplicator 从 common/util 引用（§2 已提交）
- PingSettings 与 PingSettingsScreen 在 P5 已随 fashion 搬入，本提交只改其引用
- 配置访问统一走 ToolsConfig 的 ping 区块

验证：./gradlew build test 通过；测试方法数 >= 501 基线；16 个 mixin 全部登记且存在
```

---

### P7 —— 阶段 5：入口类串联 + 命令注册 + ModMenu（3.0 h，2 个提交）

**目标**：把三个子系统接到 `ToolsClient` + `ToolsBootstrap`，注册统一命令树 + 旧命令别名 + ModMenu。

**产出物**：

| 文件 | 内容 | 依据 |
|---|---|---|
| `ToolsClient.java` | `ClientModInitializer`，持有配置/管理器引用，`saveAll()` 12 步 | 01-architecture §2.3 |
| `ToolsBootstrap.java` | 初始化 12 步 + 关闭 12 步 / 4 阶段，每步独立 try/catch | 01-architecture §2.4 |
| `common/command/ToolsCommand.java` | `/vmtools` 根命令 + `/vmfashion` `/vmping` 别名（**同一棵树挂三个名字**） | 01-architecture §8 阶段 4 |
| `common/integration/ModMenuIntegration.java` | Mod Menu 配置入口 | 01-architecture §1.2⑫ |

**初始化顺序的硬约束**（01-architecture §2.2，12 步）：**第 2 步是数据迁移，必须在任何 `load()` 之前**。

> 📌 P7 时 `DataMigration` 还没写（P8 才写）。做法：P7 的 `ToolsBootstrap.migrateData()` 先留空实现 + TODO，P8 填充。这样 P7 能编译、能跑。

**命令别名的坑**（01-architecture §8 阶段 4 明确警告）：

```java
// ❌ 错误：/vmfashion 下面套完整树 → 玩家要打 /vmfashion fashion wardrobe
dispatcher.register(literal("vmfashion").then(buildVmtoolsTree()));

// ✅ 正确：同一棵树挂三个名字
CommandDispatcher<CommandSourceStack> d = ...;
LiteralArgumentBuilder<CommandSourceStack> root = buildTree();
d.register(root);                                        // /vmtools
d.register(copyOf(root).literal("vmfashion"));            // /vmfashion
d.register(copyOf(root).literal("vmping"));               // /vmping
```

**P7 验证命令**：

```bash
cd /workspace/VMTools-mod
export JAVA_HOME=/opt/jdk25/current GRADLE_USER_HOME=/tmp/gradle-home

# ① 编译 + 测试
./gradlew build test -Dorg.gradle.jvmargs="-Xmx768m -XX:MaxMetaspaceSize=320m -XX:+UseSerialGC"

# ② 入口类必须存在且是 ClientModInitializer
javap -cp build/classes/java/client com.venus.tools.ToolsClient | head -3
# 期望包含：implements net.fabricmc.api.ClientModInitializer

# ③ fabric.mod.json 的 entrypoint 指向的类必须在 jar 里
python3 - <<'PY'
import json, subprocess, glob, sys
jar = glob.glob('build/libs/*-5.0.0.jar')[0]
mod = json.loads(subprocess.run(['unzip','-p',jar,'fabric.mod.json'],
                                capture_output=True, text=True).stdout)
listing = subprocess.run(['unzip','-l',jar], capture_output=True, text=True).stdout
for ep_type, entries in (mod.get('entrypoints') or {}).items():
    for e in entries:
        cls = e.replace('.', '/') + '.class'
        status = '[OK]  ' if cls in listing else '[FAIL]'
        print(f'{status} {ep_type}: {e}')
        if cls not in listing: sys.exit(1)
PY

# ④ 三个命令名都要在（这是老教程兼容的硬要求）
unzip -l build/libs/vmtools-mc26.3-5.0.0.jar | grep -q 'ToolsCommand.class' \
  && echo '[OK] ToolsCommand 存在' || echo '[FAIL] 缺 ToolsCommand'

# ⑤ 旧 jar 残留检测代码必须存在（03-review-risks 盲区 3 的平滑升级路径）
grep -rn 'isModLoaded("vmfashion")\|isModLoaded("vmping")' src/client/java/ \
  && echo '[OK] 有旧 mod 残留检测' || echo '[FAIL] 缺旧 mod 残留检测'

# ⑥ ModMenuIntegration 不能静态引用 ToolsClient（01-architecture §5.3 的硬约束）
grep -n 'ToolsClient' src/client/java/com/venus/tools/common/integration/ModMenuIntegration.java \
  && echo '[FAIL] ModMenuIntegration 引用了 ToolsClient' || echo '[OK] 无静态依赖'
```

**P7 提交信息模板**（2 条）：

```
refactor(bootstrap): 入口类串联 —— ToolsClient + ToolsBootstrap 初始化 12 步

- ToolsClient 拆为「编排」+ ToolsBootstrap「每步具体动作」，避免单方法超 150 行
- 初始化顺序严格按 01-architecture §2.2：第 2 步是数据迁移，必须在任何 load() 之前
  （否则 WaypointManager 会先在新路径建默认分组，迁移时无法区分新旧数据）
- 关闭路径 12 步 / 4 阶段，每步独立 try/catch（沿用 VMFashion 的 shutdownQuietly 范式）
- saveAll() 从原 VMTools 的 2 行扩到 12 步（原版漏存逃逸/血量/UI/穿戴/衣柜 5 项）
- migrateData() 先留空实现，P8 填充

验证：./gradlew build test 通过
```

```
feat(command): 统一命令树 /vmtools + 保留 /vmfashion /vmping 别名 + ModMenu 入口

- 新根命令 /vmtools，子命令按域分：waypoint / fashion / ping / config / diag
- 旧命令 /vmfashion、/vmping 注册为别名，指向同一棵树
  （老玩家与网上教程写的是 /vmfashion wardrobe，命令消失等于所有教程失效）
  注意别名是「同一棵树挂三个名字」，不是「一个根下套另一个根」
- ModMenuIntegration 只 import Mod Menu API + Minecraft 类，不静态引用 ToolsClient
  （Mod Menu 是 compileOnly，主入口静态引用它会在没装 Mod Menu 时 NoClassDefFoundError）
- 启动时检测 isModLoaded("vmfashion")/isModLoaded("vmping")，命中则聊天栏打红字警告

验证：./gradlew build test 通过；entrypoint 类均存在
```

---

### P8 —— 阶段 6：数据迁移层（4.0 h，2 个提交）

**目标**：老玩家的配置与数据自动迁移，**绝不丢数据**。

**产出物**：

| 文件 | 职责 | 依据 |
|---|---|---|
| `common/migrate/MigrationReport.java` | 结构化迁移结果（migrated/skipped/absent/failed） | 01-architecture §4.8 |
| `common/migrate/DataMigration.java` | 数据目录迁移主流程 | 01-architecture §4.9 |
| `common/config/ConfigMigrator.java` | 旧配置 JSON → 新配置（逐字段搬运） | 01-architecture §3.4 |
| 单测：`DataMigrationTest` / `ConfigMigratorTest` | 造临时目录树模拟 3 种旧布局 | 01-architecture §8 阶段 2 |

**三条铁律**（01-architecture 决策速查表 #17）：

1. **新配置存在则不写**
2. **旧文件永不删除**
3. **失败不写盘**

**幂等粒度是"每个文件"而非目录**（决策速查表 #18）：

> 反例：如果先 `ToolsConfig.load()`，而 `load()` 内部又做旧配置迁移并写盘，写盘会创建 `config/vmtools/` 目录 —— 之后 `DataMigration` 看到目标目录已存在，若用"目标存在就跳过整个迁移"的策略，**所有数据文件都不会被搬**。

**`session.json` 用 move 不用 copy**（决策速查表 #20）：copy 会留明文 token 残骸；跨文件系统 move 会丢权限位，所以 move 后要重设 POSIX `rw-------`。

**`packs/` 只迁用户包不迁服务端包**（决策速查表 #19）：用户包无云端备份（必迁），服务端包可重新下载且是体积大头。

**P8 验证命令**：

```bash
cd /workspace/VMTools-mod
export JAVA_HOME=/opt/jdk25/current GRADLE_USER_HOME=/tmp/gradle-home

# ① 编译 + 测试（迁移单测是这一阶段的核心判据）
./gradlew build test -Dorg.gradle.jvmargs="-Xmx768m -XX:MaxMetaspaceSize=320m -XX:+UseSerialGC"

# ② 迁移相关的测试类必须真的跑了
ls build/test-results/test/ | grep -iE 'migrat' 
# 期望：有 DataMigrationTest / ConfigMigratorTest 的 xml

# ③ 幂等性手工验证：造旧目录 → 跑两次 → 第二次应全部 skipped
rm -rf /tmp/migtest && mkdir -p /tmp/migtest/config/vmtools /tmp/migtest/config/vmfashion/packs
echo '{"waypoints":[]}' > /tmp/migtest/config/vmtools/waypoints.json
echo '{"uiScale":1}' > /tmp/migtest/config/vmfashion/config.json
echo '{"token":"x"}' > /tmp/migtest/config/vmfashion/session.json
chmod 600 /tmp/migtest/config/vmfashion/session.json

# 用测试跑迁移（实际执行由 DataMigrationTest 覆盖，这里只演示手工核对方法）
# 若已有 CLI 入口，可：
# java -cp ... com.venus.tools.common.migrate.DataMigration /tmp/migtest/config

# ④ 旧文件必须仍在（铁律 2：旧文件永不删除）
ls /tmp/migtest/config/vmtools/waypoints.json
# 期望：文件仍存在（迁移是复制/移动，不是删除源）

# ⑤ 迁移失败不崩（把目标设成只读再跑一次）
chmod 500 /tmp/migtest/config
# 跑迁移 → 期望：不抛异常到顶层、报告里有 failed 条目、旧数据完好
chmod 700 /tmp/migtest/config
```

**P8 提交信息模板**（2 条）：

```
feat(migrate): 数据目录迁移层 —— ToolsPaths 唯一路径真相源 + DataMigration

- ToolsPaths：全部路径常量的唯一来源，禁止任何硬编码 config/xxx
- DataMigration：把 config/vmtools/ 与 config/vmfashion/ 迁到 config/vmtools/ 新布局
  三条铁律：① 新文件存在则不写 ② 旧文件永不删除 ③ 失败不写盘
  幂等粒度是「每个文件」而非目录（目录已存在就跳过会导致配置先建目录、数据全不搬）
- session.json 用 Files.move + 重设 POSIX rw-------（copy 会留明文残骸；
  跨文件系统 move 会丢权限位，所以 move 后无论成功与否都重设一次）
- packs/ 只迁用户包，不迁服务端包（后者可重新下载且是体积大头）
- MigrationReport：结构化记录 migrated/skipped/absent/failed，供 /vmtools diag 输出
- 单测覆盖：3 种旧布局模拟 + 幂等性（跑两次）+ 只读目录失败路径

验证：./gradlew build test 通过；迁移测试全绿
```

```
feat(config): 旧配置迁移 —— ConfigMigrator 逐字段搬运

- 用 JsonObject 逐字段搬运，不保留旧配置类（未知键自然忽略）
- 新配置存在则不写；旧配置永不删除；失败不写盘
- 5 个零引用字段丢弃：confirmBeforeTeleport / uiScale / animationDuration /
  showWaypointColors / showUseCount（改了没反应的开关会误导玩家，见 00-总纲 更正 3）
- 单测覆盖：缺失字段用默认值、越界值被 clamp、坏 JSON 不崩

验证：./gradlew test 通过
```

---

### P9 —— 阶段 7：资源文件（1.5 h，1 个提交）

**目标**：lang 合并到 355 键、icon、official_pack、mixins.json 终稿、`tools/` 校验脚本搬迁。

**产出物**：

| 文件/目录 | 动作 | 数据 |
|---|---|---|
| `assets/vmtools/lang/zh_cn.json` | **合并** | 26（vmtools）+ 267（vmfashion）+ 67（vmping）− 5 = **355 键** |
| `assets/vmtools/lang/en_us.json` | **合并** | 同上 355 键 |
| `assets/vmtools/icon.png` | 保留 VMTools 现有 | 522 字节（vmtools 的"路径节点"图形，128×128） |
| `assets/vmtools/official_pack/` | **从 vmfashion 搬** | 120 KB，5 个文件（`pack.json` + dragon_wings 的 4 个） |
| `vmtools.mixins.json` | 终稿 | 16 个 mixin，`defaultRequire: 0`，`LocalPlayerMixin` 单独 `require=1` |
| `tools/dev/*.sh` | 从 VMFashion 搬 + 改路径 | `check-lang.sh` / `check-jar.sh` / `check-mod-json.sh` / `check-dead-lang.sh` |
| `tools/verify/` | 从 VMFashion 搬 + 改路径 | 7 步无头渲染自检 |

**lang 合并用 02-migration-map §4.1 的脚本**（已实测跑通，输出 355 键）。执行方式：

```bash
cd /workspace/VMTools-mod

# 把 02-migration-map §4.1 的 merge_lang.py 内容存成临时脚本
# （文档里有完整代码，这里不重复贴）
python3 /tmp/merge_lang.py src/main/resources/assets/vmtools/lang

# 验证键数
python3 - <<'PY'
import json
p = 'src/main/resources/assets/vmtools/lang/'
zh = json.load(open(p + 'zh_cn.json'))
en = json.load(open(p + 'en_us.json'))
print(f'zh_cn: {len(zh)} 键, en_us: {len(en)} 键')
assert len(zh) == 355, f'zh_cn 期望 355，实际 {len(zh)}'
assert len(en) == 355, f'en_us 期望 355，实际 {len(en)}'
assert set(zh) == set(en), f'中英键集不一致：{len(set(zh) ^ set(en))} 个差异'
print('[OK] 355 键，中英一致')
PY
```

**P9 验证命令**：

```bash
cd /workspace/VMTools-mod
export JAVA_HOME=/opt/jdk25/current GRADLE_USER_HOME=/tmp/gradle-home

# ① 构建
./gradlew build -Dorg.gradle.jvmargs="-Xmx768m -XX:MaxMetaspaceSize=320m -XX:+UseSerialGC"

# ② 语言键数一致（355）+ JSON 合法 + 无空值
python3 - <<'PY'
import json, sys
p = 'src/main/resources/assets/vmtools/lang/'
d = {n: json.load(open(f'{p}{n}.json')) for n in ('en_us', 'zh_cn')}
bad = []
for n, t in d.items():
    empty = [k for k, v in t.items() if not str(v).strip()]
    if empty: bad.append(f'{n} 有空值: {empty[:5]}')
if set(d['en_us']) != set(d['zh_cn']):
    bad.append(f'键集不一致: {sorted(set(d["en_us"]) ^ set(d["zh_cn"]))[:5]}')
if bad:
    print('\n'.join(bad)); sys.exit(1)
print(f'[OK] en_us={len(d["en_us"])} zh_cn={len(d["zh_cn"])} 键集一致、无空值')
PY

# ③ jar 里资源齐全
unzip -l build/libs/vmtools-mc26.3-5.0.0.jar | grep -E \
  'assets/vmtools/(icon.png|lang/(en_us|zh_cn).json|official_pack/pack.json)'
# 期望 4 行

# ④ icon 在 jar 里且 fabric.mod.json 的 icon 路径对得上
unzip -p build/libs/vmtools-mc26.3-5.0.0.jar fabric.mod.json \
  | python3 -c "import json,sys; print(json.load(sys.stdin)['icon'])"
# 期望：assets/vmtools/icon.png

# ⑤ official_pack 的 4 个 dragon_wings 文件都在
unzip -l build/libs/vmtools-mc26.3-5.0.0.jar \
  | grep -c 'assets/vmtools/official_pack/cosmetics/dragon_wings/'
# 期望 4

# ⑥ mixins.json 终稿检查
unzip -p build/libs/vmtools-mc26.3-5.0.0.jar vmtools.mixins.json | python3 -c "
import json,sys
d=json.load(sys.stdin)
assert d['package']=='com.venus.tools.mixin', d['package']
assert d['injectors']['defaultRequire']==0
assert len(d['client'])==16, len(d['client'])
print('[OK] package=%s, 16 mixin, defaultRequire=0' % d['package'])
print('    清单:', ', '.join(d['client']))
"

# ⑦ 校验脚本可用（搬过来后路径要对）
bash tools/dev/check-lang.sh
bash tools/dev/check-mod-json.sh
bash tools/dev/check-jar.sh
bash tools/dev/check-dead-lang.sh
```

> ⚠️ **`check-jar.sh` / `check-lang.sh` / `check-mod-json.sh` / `check-dead-lang.sh` 搬过来后必须改 3 处**：
> 1. `vmfashion.mixins.json` → `vmtools.mixins.json`
> 2. `assets/vmfashion/` → `assets/vmtools/`
> 3. `com/venus/vmfashion/` → `com/venus/tools/`（`check-jar.sh` 里的类路径清单）

**P9 提交信息模板**：

```
feat(resources): 语言文件合并 355 键 + official_pack 搬迁 + mixins.json 终稿

- lang 合并：26(vmtools) + 267(vmfashion) + 67(vmping) - 5 = 355 键
  三份 key 交集为 0（实测），无语义冲突
  丢弃 3 个：key.vmtools.quick_teleport / key.vmping.ping / vmping.name
  合并 3 个 key.category.* 为 1 个 key.category.vmtools.main（净减 2）
  按键翻译键一个都不改（options.txt 按翻译键索引，改了玩家自定义键位全失效）
- icon 保留 vmtools 版（522 字节，路径节点语义，128x128 辨识度最高）
- official_pack 从 assets/vmfashion/ 搬到 assets/vmtools/（120KB，5 文件）
  pack.json 的 author 保持 "VMFashion"（内容归属不改）
- mixins.json 终稿：16 个 client mixin，defaultRequire: 0，
  LocalPlayerMixin 单独 require=1（冻结功能静默失效比崩溃更难排查）
- 搬入 tools/dev/ 的 4 个校验脚本与 tools/verify/ 的 7 步无头自检，路径改为 vmtools

验证：./gradlew build 通过；355 键中英一致；4 个校验脚本全部通过
```

---

### P10 —— 阶段 8：清理（1.5 h，1 个提交）

**目标**：删死代码、清 VMPing 痕迹、收敛技术债。

**清理清单**：

| # | 项目 | 判据 | 依据 |
|---|---|---|---|
| 1 | `waypoint/WaypointUIState.java` | 应已在 P4 删除 | 02-migration-map #9 |
| 2 | `AutoEscapeScreen` 的第三套 UI 状态持久化 | **本轮不收敛**，只加 `LOGGER.debug` | 02-migration-map §1.3（行为回归风险大，记技术债） |
| 3 | `ModConfig` 的 5 个零引用字段 | 应已在 P3 丢弃 | 00-总纲 更正 3 |
| 4 | VMPing 相关的一切 | `grep -rn 'vmping' src/` 应为 0（命令别名除外） | — |
| 5 | `accessWidener` 字段 | 应已在 P2 不引入 | 01-architecture §5.2 |
| 6 | 空 `catch (Exception ignored) {}` | 至少加 `LOGGER.debug` | 02-migration-map §1.3 |
| 7 | 死 lang key | `bash tools/dev/check-dead-lang.sh` 通过 | P9 已搬脚本 |
| 8 | `tools/dev/list-i18n-todo.sh` 的硬编码中文待办 | 只统计不修（34 处硬编码文案留到 i18n 专项） | 02-migration-map §1.7 |

**P10 验证命令**：

```bash
cd /workspace/VMTools-mod
export JAVA_HOME=/opt/jdk25/current GRADLE_USER_HOME=/tmp/gradle-home

# ① 编译 + 测试
./gradlew build test -Dorg.gradle.jvmargs="-Xmx768m -XX:MaxMetaspaceSize=320m -XX:+UseSerialGC"

# ② VMPing 痕迹清零（允许的例外：命令别名与注释）
echo "=== vmping 引用（应只有命令别名/注释/兼容检测）==="
grep -rn 'vmping' src/client/java/ | grep -v '^\s*\*' | grep -v '//'
# 期望：只有 isModLoaded("vmping") 与命令别名注册

# ③ 旧包名彻底清零
unzip -l build/libs/vmtools-mc26.3-5.0.0.jar | grep -E 'com/venus/(vmtools|vmfashion|vmping)/' \
  && echo '[FAIL] 有旧包残留' || echo '[OK] 无旧包残留'

# ④ 空 catch 块检查（允许，但要有 debug 日志）
grep -rn 'catch (.*ignored)' src/client/java/ | head
# 期望：每个都在下一行有 LOGGER.debug

# ⑤ 死 lang key 检查
bash tools/dev/check-dead-lang.sh
# 期望：[lang] 无死 key 或仅有白名单内的

# ⑥ 零引用配置字段检查（防止 P3 漏删）
for f in confirmBeforeTeleport uiScale animationDuration showWaypointColors showUseCount; do
  n=$(grep -rn "$f" src/client/java/ | wc -l)
  echo "$f: $n 处引用"
done
# 期望：全部 0（若 >0 说明字段被搬进来了）
```

**P10 提交信息模板**：

```
refactor: 清理死代码与 VMPing 残留

- 删除 WaypointUIState（被 common/gui/UIState 取代，见 02-migration-map #9）
- 丢弃 ModConfig 的 5 个零引用字段（confirmBeforeTeleport / uiScale /
  animationDuration / showWaypointColors / showUseCount）
- VMPing 痕迹清零：仅保留 isModLoaded("vmping") 的旧 jar 残留检测与 /vmping 命令别名
- 空 catch 块补 LOGGER.debug（原 2 处 catch (Exception ignored) {} 会掩盖持久化失败）
- 确认 jar 内无 com/venus/vmtools、com/venus/vmfashion、com/venus/vmping 残留

技术债（本轮不处理，记入 docs/known-issues.md）：
- AutoEscapeScreen 的第三套 UI 状态持久化（tool_windows.json）未收敛到 UIState
- 34 处硬编码中文文案未转 lang key

验证：./gradlew build test 通过；check-dead-lang.sh 通过
```

---

### P11 —— 验收（2.0 h，1 个提交 + 1 个 tag）

**目标**：8 项结构检查全过 + 全量测试 + 打 5.0.0 tag。

**验收清单**（对应 03-review-risks §5.1 的"可在无头环境自动化"部分）：

| # | 项目 | 命令 | 判据 |
|--:|---|---|---|
| 1 | `./gradlew build` | 见下 | `BUILD SUCCESSFUL`，产出 jar |
| 2 | 48 个测试类（fashion 37 + ping 11）+ 新增迁移测试 | `./gradlew test` | 全通过，**零回归**，测试方法数 >= 501 |
| 3 | mixins.json 合法性 | 见 §5.4 | 16 个类都存在、包名匹配 |
| 4 | fabric.mod.json schema | `bash tools/dev/check-mod-json.sh` | 通过 |
| 5 | 语言文件完整性 | `bash tools/dev/check-lang.sh` | 355 键中英一致 |
| 6 | jar 内容检查 | `bash tools/dev/check-jar.sh` | 通过 |
| 7 | 无旧包残留 | 见 §5.4 | 无 `com/venus/vmfashion/` 等 |
| 8 | 死 lang key | `bash tools/dev/check-dead-lang.sh` | 通过 |
| 9 | 无头渲染自检 | `bash tools/verify/run.sh` | 7 步全过 |

**P11 最终验证命令（一次跑完）**：

```bash
cd /workspace/VMTools-mod
export JAVA_HOME=/opt/jdk25/current GRADLE_USER_HOME=/tmp/gradle-home
export GRADLE_OPTS="-Dorg.gradle.jvmargs=-Xmx768m"

set -e   # 任一失败立刻退出

echo "=== 1/9 全量构建 + 测试 ==="
./gradlew clean build test -Dorg.gradle.jvmargs="-Xmx768m -XX:MaxMetaspaceSize=320m -XX:+UseSerialGC"

echo "=== 2/9 测试统计 ==="
python3 - <<'PY'
import glob, re
total = failed = 0
for f in glob.glob('build/test-results/test/*.xml'):
    s = open(f).read()
    m = re.search(r'tests="(\d+)"', s)
    if m: total += int(m.group(1))
    if re.search(r'failures="[1-9]', s) or re.search(r'errors="[1-9]', s): failed += 1
print(f'测试方法: {total}，失败文件: {failed}')
assert failed == 0
assert total >= 501, f'测试数少于 VMFashion 基线 501，实际 {total}'
PY

echo "=== 3/9 语言文件 ==="
bash tools/dev/check-lang.sh

echo "=== 4/9 死 lang key ==="
bash tools/dev/check-dead-lang.sh

echo "=== 5/9 jar 结构 ==="
bash tools/dev/check-jar.sh

echo "=== 6/9 mod 元数据 ==="
bash tools/dev/check-mod-json.sh

echo "=== 7/9 mixin 全部登记且存在 ==="
python3 - <<'PY'
import json, subprocess, glob, sys
jar = glob.glob('build/libs/*-5.0.0.jar')[0]
listing = subprocess.run(['unzip','-l',jar], capture_output=True, text=True).stdout
cfg = json.loads(subprocess.run(['unzip','-p',jar,'vmtools.mixins.json'],
                                capture_output=True, text=True).stdout)
pkg = cfg['package'].replace('.', '/')
missing = [e for e in cfg.get('client', [])
           if f"{pkg}/{e.replace('.', '/')}.class" not in listing]
if missing:
    print('[FAIL] mixin 类缺失:', missing); sys.exit(1)
print(f'[OK] {len(cfg["client"])} 个 client mixin 全部存在，defaultRequire={cfg["injectors"]["defaultRequire"]}')
PY

echo "=== 8/9 无旧包残留 ==="
if unzip -l build/libs/vmtools-mc26.3-5.0.0.jar | grep -qE 'com/venus/(vmtools|vmfashion|vmping)/'; then
  echo '[FAIL] 有旧包残留'; exit 1
fi
echo '[OK] 无旧包残留'

echo "=== 9/9 无头渲染自检 ==="
bash tools/verify/run.sh

echo ""
echo "═══════════════════════════════"
echo "  VMTools 5.0 验收全部通过"
echo "═══════════════════════════════"
```

**P11 收尾**：

```bash
cd /workspace/VMTools-mod

# 打 5.0.0 tag（本地，无法 push 见 §8）
git tag -a v5.0.0 -m "VMTools 5.0.0 —— VMFashion 2.0.1 + VMPing 标点并入

- 路径点 / 自动逃逸 / 血量监控 / 冻结（原 VMTools 4.1.0）
- 3D 时装 / 云端同步 / 衣柜（原 VMFashion 2.0.1）
- 标点轮盘 / 同服同步（原 VMFashion 2.0 内置版）
- 新增必装依赖：GeckoLib 5.5.7+
- 配置统一到 config/vmtools/，旧目录自动迁移、永不删除"

git tag -l 'v5.0.0'
ls -l build/libs/
```

**P11 提交信息模板**：

```
chore(release): 5.0.0 验收通过

无头环境可自动化的 9 项验收全部通过：
- ./gradlew clean build test：BUILD SUCCESSFUL
- 测试方法 501+，零失败（VMFashion 基线零回归）
- 语言文件 355 键，中英一致，无空值
- 死 lang key 检查通过
- jar 结构检查通过（icon / lang / official_pack / 入口类 / 版本占位符展开）
- fabric.mod.json 元数据检查通过
- 16 个 client mixin 全部登记且存在，defaultRequire=0
- 无 com/venus/vmtools、vmfashion、vmping 旧包残留
- 无头渲染自检 7 步全过

未在此环境验证的项（见 docs/merge-plan/04-implementation-plan.md §8）：
真机渲染 / 标点多人同步 / 数据迁移真实场景 / 16 个 mixin 实际注入
```

---

## 5. 每阶段验证命令速查表

**这一节是"照着抄就能跑"的命令清单**，按用途分组。全部在 `/workspace/VMTools-mod` 下执行。

### 5.0 环境变量前置（每次开新 shell 都要设）

```bash
export JAVA_HOME=/opt/jdk25/current
export GRADLE_USER_HOME=/tmp/gradle-home
cd /workspace/VMTools-mod
```

### 5.1 编译

```bash
# 标准构建（推荐，内存参数显式给，不依赖 gradle.properties）
./gradlew build -Dorg.gradle.jvmargs="-Xmx768m -XX:MaxMetaspaceSize=320m -XX:+UseSerialGC"

# 只编译不打包（快速反馈，约快 30%）
./gradlew compileClientJava

# 从零构建（改了 gradle.properties 或依赖后必须）
./gradlew clean build -Dorg.gradle.jvmargs="-Xmx768m -XX:MaxMetaspaceSize=320m -XX:+UseSerialGC"

# 详细错误栈
./gradlew build --stacktrace

# 停 daemon 释放内存（构建完养成习惯）
./gradlew --stop
```

### 5.2 单测

```bash
# 全量测试
./gradlew test

# 全量测试 + 只看失败
./gradlew test 2>&1 | grep -E 'FAILED|BUILD'

# 单个测试类
./gradlew test --tests 'com.venus.tools.fashion.ping.core.PingStoreTest'

# 单个测试方法
./gradlew test --tests '*.PollGuardTest.staleCallbackDoesNotClearNewSession'

# 强制重跑（Gradle 默认会 UP-TO-DATE 跳过）
./gradlew test --rerun-tasks

# 测试统计（失败数必须为 0）
python3 - <<'PY'
import glob, re
total = failed = 0
for f in glob.glob('build/test-results/test/*.xml'):
    s = open(f).read()
    m = re.search(r'tests="(\d+)"', s)
    if m: total += int(m.group(1))
    if re.search(r'failures="[1-9]', s) or re.search(r'errors="[1-9]', s): failed += 1
print(f'测试方法: {total}，失败文件: {failed}')
PY
```

### 5.3 检查 jar 内容

```bash
# 列出 jar 全部内容
unzip -l build/libs/vmtools-mc26.3-5.0.0.jar

# 只看类数量
unzip -l build/libs/vmtools-mc26.3-5.0.0.jar | grep -c '\.class'

# 检查入口类在
unzip -l build/libs/vmtools-mc26.3-5.0.0.jar | grep 'com/venus/tools/ToolsClient.class'

# 检查四个功能域都有类进 jar
for d in common waypoint fashion ping; do
  n=$(unzip -l build/libs/vmtools-mc26.3-5.0.0.jar | grep -c "com/venus/tools/$d/")
  echo "$d: $n 个 class"
done

# 检查资源齐全
unzip -l build/libs/vmtools-mc26.3-5.0.0.jar | grep -E \
  'assets/vmtools/(icon.png|lang/(en_us|zh_cn).json|official_pack/pack.json)'

# 检查 GeckoLib 的 4 个硬 import 类都在
unzip -l build/libs/vmtools-mc26.3-5.0.0.jar | grep -E \
  'CosmeticAssets|EmissiveMask|GeoModelRenderer|anim/AnimationFrame'

# 检查无旧包残留（必须无输出）
unzip -l build/libs/vmtools-mc26.3-5.0.0.jar | grep -E 'com/venus/(vmtools|vmfashion|vmping)/'

# 检查 fabric.mod.json 版本占位符已展开（必须不是 ${version}）
unzip -p build/libs/vmtools-mc26.3-5.0.0.jar fabric.mod.json | grep version

# 检查 jar 内没有内嵌依赖（META-INF/jars/ 出现说明依赖被打进去了，一般是错）
unzip -l build/libs/vmtools-mc26.3-5.0.0.jar | grep 'META-INF/jars/'

# 用项目自带脚本一次查完（推荐）
bash tools/dev/check-jar.sh
```

### 5.4 检查 mixin 是否全部登记

```bash
# 完整检查：mixins.json 里每个类都在 jar 里存在
python3 - <<'PY'
import json, subprocess, glob, sys
jar = glob.glob('build/libs/*-5.0.0.jar')[0]
listing = subprocess.run(['unzip','-l',jar], capture_output=True, text=True).stdout
cfg = json.loads(subprocess.run(['unzip','-p',jar,'vmtools.mixins.json'],
                                capture_output=True, text=True).stdout)
pkg = cfg['package'].replace('.', '/')
entries = cfg.get('client', []) + cfg.get('server', []) + cfg.get('mixins', [])
missing = [e for e in entries
           if f"{pkg}/{e.replace('.', '/')}.class" not in listing]
print(f'登记 {len(entries)} 个 mixin，defaultRequire={cfg["injectors"]["defaultRequire"]}')
if missing:
    print('[FAIL] jar 里不存在的 mixin 类:', missing); sys.exit(1)
print('[OK] 全部存在')
PY

# 反向检查：jar 里有 mixin 类但 mixins.json 没登记（漏登记 = 静默不生效）
python3 - <<'PY'
import json, subprocess, glob, sys
jar = glob.glob('build/libs/*-5.0.0.jar')[0]
listing = subprocess.run(['unzip','-l',jar], capture_output=True, text=True).stdout
cfg = json.loads(subprocess.run(['unzip','-p',jar,'vmtools.mixins.json'],
                                capture_output=True, text=True).stdout)
pkg = cfg['package'].replace('.', '/') + '/'
registered = {pkg + e.replace('.', '/') + '.class' for e in cfg.get('client', [])}
in_jar = {l.split()[-1] for l in listing.splitlines()
          if l.strip().endswith('.class') and pkg in l and 'Mixin' in l}
unregistered = in_jar - registered
if unregistered:
    print('[WARN] jar 里有 mixin 类但未登记（不会生效）:', unregistered)
else:
    print('[OK] 无漏登记的 mixin')
PY

# 关键 mixin 的 require 必须是 1（冻结功能不能静默失效）
grep -B3 'require = 1' src/client/java/com/venus/tools/mixin/waypoint/LocalPlayerMixin.java

# 无头校验每个 mixin 的目标方法签名存在（需要 MC 类路径，跑 P11 的 tools/verify）
bash tools/verify/run.sh 2>&1 | grep -A2 'mixin 目标方法'
```

### 5.5 检查 lang 中英键数一致

```bash
# 基础检查：键数 + 键集 + 空值
python3 - <<'PY'
import json, sys
p = 'src/main/resources/assets/vmtools/lang/'
d = {n: json.load(open(f'{p}{n}.json')) for n in ('en_us', 'zh_cn')}
print(f"en_us: {len(d['en_us'])} 键, zh_cn: {len(d['zh_cn'])} 键")
bad = []
for n, t in d.items():
    empty = [k for k, v in t.items() if not str(v).strip()]
    if empty: bad.append(f'{n} 空值: {empty[:5]}')
only_en = sorted(set(d['en_us']) - set(d['zh_cn']))
only_zh = sorted(set(d['zh_cn']) - set(d['en_us']))
if only_en: bad.append(f'只在 en_us: {only_en[:5]}')
if only_zh: bad.append(f'只在 zh_cn: {only_zh[:5]}')
if bad:
    print('\n'.join(bad)); sys.exit(1)
print('[OK] 键集一致、无空值')
PY

# 期望 355 键的硬断言（P9 之后）
python3 -c "
import json
n = len(json.load(open('src/main/resources/assets/vmtools/lang/en_us.json')))
assert n == 355, f'期望 355，实际 {n}'
print(f'[OK] 355 键')
"

# 用项目自带脚本（含 JSON 合法性 + 空值 + 键集）
bash tools/dev/check-lang.sh

# 死 key 检查（有 key 但代码没引用）
bash tools/dev/check-dead-lang.sh

# 检查按键翻译键没被改（改了玩家自定义键位全丢）
python3 -c "
import json
d = json.load(open('src/main/resources/assets/vmtools/lang/zh_cn.json'))
keys = [k for k in d if k.startswith('key.')]
print('按键相关 key:')
for k in sorted(keys): print(' ', k)
assert 'key.vmtools.waypoints' in d, 'M 键的翻译键被改了！'
assert 'key.vmfashion.open_wardrobe' in d, 'K 键的翻译键被改了！'
assert 'key.vmfashion.ping' in d, '中键的翻译键被改了！'
print('[OK] 三个按键翻译键保持原样')
"
```

### 5.6 分支/worktree 检查

```bash
# 当前分支
git branch --show-current        # 期望 merge/5.0

# 工作区干净
git status --porcelain           # 期望无输出

# worktree 已清理
git worktree list                # 期望只有 /workspace/VMTools-mod 一行

# 5 个旧分支都还在（冻结不删）
git branch | wc -l               # 期望 >= 6（5 个旧 + merge/5.0）

# 阶段 tag 列表
git tag -l 'stage-P*'

# 合并全貌（从 4.1.0 到当前）
git log --oneline mc-26.3..merge/5.0
git diff --stat mc-26.3...merge/5.0
```

### 5.7 环境自检（P0 用）

```bash
# JDK
/opt/jdk25/current/bin/java -version 2>&1 | head -1

# Gradle
JAVA_HOME=/opt/jdk25/current GRADLE_USER_HOME=/tmp/gradle-home ./gradlew --version | grep Gradle

# 内存
free -m | awk '/^Mem:/{print "available: " $7 " MiB（构建建议 > 500）"}'

# 磁盘
df -h /workspace | tail -1

# Gradle 缓存体积
du -sh /tmp/gradle-home 2>/dev/null

# 停 daemon
JAVA_HOME=/opt/jdk25/current GRADLE_USER_HOME=/tmp/gradle-home ./gradlew --stop
```

---

## 6. 失败回滚方案

### 6.1 分支级回滚（最常用）

```bash
cd /workspace/VMTools-mod

# 看当前在哪个阶段
git tag -l 'stage-P*' | sort
git log --oneline -20

# 回滚到上一阶段（保留后续提交在 reflog 里，可恢复）
git reset --hard stage-P4

# 回滚到合并开始前（4.1.0 的 mc-26.3）
git reset --hard mc-26.3

# 彻底放弃合并分支（回到 mc-26.3，删掉 merge/5.0）
git switch mc-26.3
git branch -D merge/5.0

# 找回被 reset 掉的提交（reset 后 30 天内可用）
git reflog
git reset --hard HEAD@{3}
```

> 🔴 **`git reset --hard` 会丢未提交改动**。执行前先 `git status` 确认，必要时 `git stash -u` 保底。

### 6.2 单阶段回滚（只回退一个提交）

```bash
# 撤销最后一个提交，改动留在工作区（可修完重新提交）
git reset --soft HEAD~1

# 撤销最后一个提交，改动全部丢弃
git reset --hard HEAD~1

# 撤销指定提交（生成反向提交，历史保留 —— 已提交到公共分支时用这个）
# 把 SHA 换成实际提交号，例如 $(git log --format=%h -1)
git revert "$(git log --format=%h -1)"
```

### 6.3 单文件回滚（只想撤一个文件的改动）

```bash
# 从上一阶段恢复某个文件
git checkout stage-P4 -- src/client/java/com/venus/tools/waypoint/WaypointManager.java

# 从 4.1.0 的 mc-26.3 恢复（对比合并前）
git show mc-26.3:src/client/java/com/venus/vmtools/feature/waypoint/WaypointManager.java \
  > /tmp/WaypointManager-4.1.0.java
```

### 6.4 分阶段回滚决策表

| 阶段 | 出问题时的表现 | 回滚到 | 说明 |
|---|---|---|---|
| P0 | `./gradlew` 起不来 | 不涉及 git | 检查 JDK 路径、Gradle 缓存目录、内存 |
| P1 | VMFashion 测试失败 | 不涉及合并分支 | 在 VMFashion 仓库修，**不要**带着失败提交 |
| P2 | 空 jar 编译不过 | `git reset --hard mc-26.3` | 脚手架有问题，重做 |
| P3 | `VanillaStyle` 导致上百处编译错 | `git reset --hard stage-P2` | 说明 VanillaStyle 合并方式错了，回到只搬机械类 |
| P4 | waypoint 编译错 | `git reset --hard stage-P3` | 大概率是 `UIState` 或 `VanillaStyle` 引用没改对 |
| P5 | fashion 编译错 / 测试失败 | `git reset --hard stage-P4` | 80 个 client 文件 + 37 个测试，建议**只回滚提交 B/C**（`git reset --soft`）逐个修 |
| P6 | ping 编译错 | `git reset --hard stage-P5` | ping 依赖 fashion 的 `SyncService`，回滚 P6 不影响 P5 |
| P7 | 入口类初始化顺序错 | `git reset --hard stage-P6` | 只回滚 P7，子系统都在 |
| P8 | 迁移单测失败 | `git reset --hard stage-P7` | 迁移层独立，回滚不影响功能 |
| P9 | lang 键数不对 / 资源缺 | `git reset --hard stage-P8` | 重跑 02-migration-map 的合并脚本 |
| P10 | 清理误删 | `git reset --hard stage-P9` | 清理是"只减不增"，误删容易发现 |
| P11 | 验收失败 | 看具体哪项 | 单项失败回到对应阶段 |

### 6.5 数据迁移失败怎么办（这是**唯一不可逆**的操作）

**核心原则：迁移失败绝不删数据，绝不写半成品。**

| 失败场景 | 表现 | 处理 |
|---|---|---|
| 目标目录只读 | `IOException: Permission denied` | 报告里记 `failed`，**旧数据完好**，玩家手动处理后重启即可 |
| 跨文件系统 move | `AtomicMoveNotSupportedException` | 退化为 copy + delete；若 delete 失败，旧文件保留（多一份副本，无害） |
| `session.json` 权限设置失败 | `UnsupportedOperationException`（Windows） | 忽略，token 仍可用 |
| 迁移中途进程被杀 | 部分文件已搬、部分没搬 | **幂等设计保证可重跑**：每个文件独立判断"目标存在则跳过"，下次启动继续搬 |
| 迁移后发现数据不对 | 玩家反馈"路径点少了" | 旧目录**从未被删除**，玩家可以从 `config/vmtools/legacy-backup/` 或原 `config/vmtools/` 手动拷回 |

**玩家侧的手动恢复步骤**（写进发布说明）：

```text
如果迁移后数据不对：
1. 关闭游戏
2. 打开 .minecraft/config/
3. 你会看到 vmtools/（新）和 vmtools/legacy-backup/（旧备份）
4. 把 legacy-backup/ 里的文件拷回 vmtools/ 覆盖
5. 重新启动游戏
6. 如果还不行，把 vmtools/legacy-backup/ 整个目录打包发给作者
```

**开发侧的调试命令**：

```bash
# 造一个假的旧配置环境，反复测迁移
rm -rf /tmp/migtest && mkdir -p /tmp/migtest/config/{vmtools,vmfashion/packs}
echo '{"version":1,"waypoints":[]}' > /tmp/migtest/config/vmtools/waypoints.json
echo '{"uiScale":1}' > /tmp/migtest/config/vmfashion/config.json
echo '{"token":"fake"}' > /tmp/migtest/config/vmfashion/session.json
chmod 600 /tmp/migtest/config/vmfashion/session.json

# 跑迁移测试（P8 的 DataMigrationTest 应该覆盖这个场景）
./gradlew test --tests '*.DataMigrationTest'

# 手工检查迁移结果
find /tmp/migtest/config -type f | sort
ls -l /tmp/migtest/config/vmtools/session.json 2>/dev/null   # 权限应为 -rw-------
```

---

## 7. 提交信息规范

### 7.1 总约定（遵循 `CLAUDE.md`）

```text
<type>(<scope>): <简短描述，不超过 72 字符>

<正文：为什么改、改了什么、有什么副作用。每行不超过 100 字符>

验证：<怎么验证的，写命令或结论>
```

**`type` 取值**（只用这 5 个，与 `CLAUDE.md` 的 `feat:` / `fix:` / `refactor:` 约定对齐）：

| type | 用途 | 本次合并里的例子 |
|---|---|---|
| `feat` | 新增功能 | 命令树、迁移层、资源 |
| `fix` | 修 bug | VMFashion 基线加固 |
| `refactor` | 重构/搬迁（**不改行为**） | 搬公共层、搬各功能域 |
| `test` | 只改测试 | 37 个测试类改包名（fashion 部分） |
| `build` / `docs` / `chore` | 构建/文档/杂务 | 脚手架、合并方案文档、发布 |

**`scope` 取值**（本次合并定义）：

| scope | 覆盖 |
|---|---|
| `common` | `common/` 公共层 |
| `waypoint` | 路径点 + 逃逸 + 血量 + 冻结 |
| `fashion` | 时装域 |
| `ping` | 标点域 |
| `bootstrap` | 入口类 |
| `command` | 命令树 |
| `migrate` | 迁移层 |
| `config` | 配置体系 |
| `resources` | 资源文件 |
| `merge-plan` | 本目录文档 |
| `release` | 版本发布 |

### 7.2 每阶段的提交信息模板（汇总）

| 阶段 | 提交数 | 提交信息首行 |
|---|--:|---|
| P1（VMFashion 基线） | 2 | `fix: 第 8 轮并发与动画曲线加固（含 4 个新工具类 + 配套单测）`<br>`docs: 补路线图 / 已知问题 / 发布冒烟清单，CI 增加死 lang key 检查` |
| P1（merge-plan 文档） | 1 | `docs(merge-plan): VMTools 5.0 合并方案（总纲/架构/迁移映射/风险/实施计划）` |
| P2 | 1 | `build: 5.0 合并脚手架 —— 包根 com.venus.tools + GeckoLib 依赖 + 内存参数下调` |
| P3 | 2 | `refactor(common): 搬入公共层 12 组同名类 + ToolsPaths 唯一路径真相源`<br>`refactor(common): VanillaStyle 合并改造 + ToolsConfig 四区块骨架` |
| P4 | 2 | `refactor(waypoint): 搬入路径点 + 自动逃逸 + 血量监控 + 冻结四个子系统`<br>`refactor(waypoint): GUI 键码改用 InputConstants + 配置路径走 ToolsPaths` |
| P5 | 3 | `refactor(fashion): 机械改名 —— com.venus.vmfashion.* -> com.venus.tools.fashion.*`<br>`refactor(fashion): 语义改动 —— 入口引用 / 配置访问 / 资源路径`<br>`test(fashion): 37 个测试类改包名` |
| P6 | 1 | `refactor(ping): 搬入标点子系统（23 类 + 2 个 mixin + 11 个测试，源自 VMFashion 内置版）` |
| P7 | 2 | `refactor(bootstrap): 入口类串联 —— ToolsClient + ToolsBootstrap 初始化 12 步`<br>`feat(command): 统一命令树 /vmtools + 保留 /vmfashion /vmping 别名 + ModMenu 入口` |
| P8 | 2 | `feat(migrate): 数据目录迁移层 —— ToolsPaths 唯一路径真相源 + DataMigration`<br>`feat(config): 旧配置迁移 —— ConfigMigrator 逐字段搬运` |
| P9 | 1 | `feat(resources): 语言文件合并 355 键 + official_pack 搬迁 + mixins.json 终稿` |
| P10 | 1 | `refactor: 清理死代码与 VMPing 残留` |
| P11 | 1 | `chore(release): 5.0.0 验收通过` |

**合计 19 个提交**（含 P1 的 3 个）。

### 7.3 提交正文的 4 条硬要求

1. **必须写"为什么"**，不能只写"改了什么"。`refactor: 改包名` 是无用信息；`refactor: 机械改名 —— 先改包名再改语义，混在一起会分不清编译错误的原因` 才有价值。
2. **必须写验证结论**。最后一行固定 `验证：./gradlew build test 通过` 或更具体的命令。
3. **必须标注决策出处**。凡是引用 01/02/03/00 文档裁决的，写 `（见 01-architecture §1.2⑦）`。这样 3 个月后 review 的人能追到依据。
4. **技术债必须在提交正文里显式列出**，不能藏在代码注释里。例：`技术债（本轮不处理）：AutoEscapeScreen 的第三套 UI 状态持久化未收敛`。

### 7.4 反面示例（不要这么写）

```text
❌ 改了一些文件
❌ refactor: 合并
❌ fix: 修好了
❌ feat: 5.0
```

---

## 8. 无法在此环境完成的事项

**这一节是诚实清单。** 下面每一项都**无法在当前容器内完成**，必须交给人工在特定环境执行。不列出来的话，就等于假装"已验证"。

### 8.1 无法 push（🔴 阻塞发布，必须人工做）

**实测证据**：

```text
$ git remote -v
origin  https://ghfast.top/https://github.com/venuyu045/VMTools-mod.git (fetch)
origin  ssh://git@github.com/venuyu045/VMTools-mod.git (push)

$ curl -sI https://ghfast.top/... → HTTP 403
$ ssh -T git@github.com          → Permission denied (publickey)
```

**结论**：本次合并的所有提交**只能留在本地**。19 个提交 + 4 个 tag（`merge-baseline-2.0.1` / `stage-P2`~`stage-P11` / `v5.0.0`）都在本机 `.git` 里。

**交给谁 / 什么环境**：

| 动作 | 谁做 | 环境要求 |
|---|---|---|
| 把 `merge/5.0` 推到 GitHub | 用户（venuyu045） | 有仓库写权限的机器，配置好 SSH key 或 PAT |
| 推 `v5.0.0` 与 `stage-P*` tag | 用户 | `git push origin --tags` |
| 把 `VMFashion-mod` / `VMPing-mod` 设为 Archived | 用户 | GitHub 网页 → Settings → Archive this repository |
| 创建 GitHub Release + 上传 jar | 用户 | GitHub 网页或 `gh release create` |

**用户侧命令**（在有权限的机器上）：

```bash
# 从本机导出（本容器）
cd /workspace/VMTools-mod
git bundle create /tmp/vmtools-5.0-merge.bundle merge/5.0 --tags
# 把 bundle 拷到有权限的机器，然后：
git clone /path/to/vmtools-5.0-merge.bundle VMTools-mod-5.0
cd VMTools-mod-5.0
git remote add origin git@github.com:venuyu045/VMTools-mod.git
git push origin merge/5.0
git push origin --tags
```

### 8.2 无法真机验证（🔴 交付质量的核心缺口）

**当前环境无 GPU、无显示器、无 Minecraft 客户端运行时。** 下列 17 项（03-review-risks §5.2）**一项都没验证**：

| # | 项目 | 为什么无头环境做不到 | 交给谁 / 什么环境 |
|--:|---|---|---|
| 1 | 路径点 CRUD（增删改查/分组/颜色/搜索/排序） | 需要 GUI 交互 | 用户，Windows + MC 26.3 |
| 2 | 路径点导入导出 + `dataVersion` 兼容 | 需要文件选择对话框 | 用户 |
| 3 | 传送 + 冻结（`FreezeManager` 拦截移动包） | 需要真实服务器 | 用户 + 测试服（有 `/res tp` 或 `/home`） |
| 4 | 自动逃逸 / 血量监控 | 需要真实伤害/血量变化 | 用户 + 测试服 |
| 5 | 时装穿戴 + 渲染（第三人称/第一人称手臂） | **需要 GL 上下文** | 用户 |
| 6 | 时装动画（Bedrock 骨骼变换 + emissive） | 需要 GL | 用户 |
| 7 | 时装包下载 + 验签 | 需要真实后端 | 用户 + 后端可用环境 |
| 8 | 标点轮盘（中键按住/5 扇区/Esc 取消） | 需要鼠标交互 | 用户 |
| 9 | 标点中继同步（两客户端同服） | **需要两个客户端 + 一个服务器** | 用户 + 另一名玩家 |
| 10 | 标点降级（未登录/后端不可达 → 本地标点） | 需要网络环境切换 | 用户 |
| 11 | 配置读写 + 迁移（真实 4.1.0 / 2.0.1 数据） | 需要真实老玩家数据 | 用户（用自己存档测） |
| 12 | 按键无冲突（M / K / 中键） | 需要真实键位设置界面 | 用户 |
| 13 | **16 个 mixin 实际注入成功** | 需要启动游戏看日志 | 用户（看 `logs/latest.log` 有无 `Mixin apply failed`） |
| 14 | 退出不丢数据（12 步 saveAll 顺序） | 需要真实退出 | 用户 |
| 15 | Mod Menu 配置入口 | 需要装 Mod Menu | 用户 |
| 16 | 旧 jar 共存检测（保留 `vmfashion-*.jar` 启动） | 需要真实 mods 目录 | 用户 |
| 17 | 缺依赖提示（不装 GeckoLib 启动） | 需要真实 Loader | 用户 |

**部分可缓解的项**：

| 项目 | 缓解办法 | 局限 |
|---|---|---|
| 渲染链路（#5 #6） | `bash tools/verify/run.sh` 的 7 步自检（烘焙/顶点/坐标/缩放/emissive/动画/兜底） | 只验几何数据与矩阵，**不验着色器/光照/渲染顺序** |
| mixin 目标方法（#13） | `VerifyMixins.java` 用 ASM 检查目标类存在对应 `name + descriptor` 的方法 | 只验"目标存在"，**不验运行时注入成功** |
| 配置迁移（#11） | P8 的 `DataMigrationTest` 造临时目录树 | 只验逻辑，**不验真实玩家数据的边界情况** |

**给用户的验证清单**（建议做成 `docs/release-smoke.md` 的 5.0 版）：

```markdown
## VMTools 5.0 发布前真机冒烟（约 30 分钟）

### 准备
- [ ] 全新 MC 26.3 实例，装 Fabric Loader 0.20.1+
- [ ] 装 Fabric API 0.165.2+ 与 GeckoLib 5.5.7+
- [ ] 把旧 jar（vmfashion-*.jar / vmping-*.jar）留在 mods/ 里先测一次共存警告
- [ ] 拷贝真实 4.1.0 的 config/vmtools* 与 2.0.1 的 config/vmfashion/ 到实例

### 启动
- [ ] 游戏能进主菜单，无崩溃
- [ ] logs/latest.log 无 `Mixin apply failed`
- [ ] 聊天栏出现旧 jar 残留警告（如果留了旧 jar）
- [ ] 聊天栏出现"配置迁移完成"提示
- [ ] 删除旧 jar 后重启，警告消失

### 路径点（M 键）
- [ ] 打开界面，老路径点与分组都在
- [ ] 新建 / 编辑 / 删除 / 换色 / 搜索
- [ ] 导入导出 JSON
- [ ] 传送后 3 秒内移动被冻结（`FreezeManager`）

### 时装（K 键）
- [ ] 打开衣柜，包列表正常
- [ ] 穿戴龙翼，第三人称可见
- [ ] 第一人称手臂正常
- [ ] 动画播放流畅、无闪烁
- [ ] emissive 发光层正常

### 标点（鼠标中键）
- [ ] 按住中键出轮盘，5 个扇区
- [ ] 松开标点，本地可见
- [ ] **标点时没有顺带选取方块**（已修的 bug，必须回归）
- [ ] Esc 取消轮盘
- [ ] 两客户端同服：A 标点 B 能看到

### 退出
- [ ] 正常退出，日志有"数据保存完成"
- [ ] 重启后路径点 / 穿戴 / 衣柜收藏 / 标点设置全部保留

### 异常路径
- [ ] 不装 GeckoLib 启动 → 应给出可读的"缺少依赖 geckolib >= 5.5.7"
- [ ] 把 config/vmtools/ 设成只读 → 启动不崩、旧数据完好
```

### 8.3 无法验证多版本（用户已确认只做 26.3，但要知道代价）

**5.0 只做 MC 26.3**（用户决策 3）。这意味着：

- `main`（1.21.11）/ `mc-1.21.6` / `mc-26.1` / `mc-26.2` 四个分支**不会**有 5.0 的功能
- 1.21.11 的玩家继续用 4.1.0，**永远拿不到时装和标点**
- 如果将来要回移植，时装（GeckoLib 5.x）和标点（`HudElementRegistry` / `GuiGraphicsExtractor`）都要重写

**这不是"待办"，是已接受的取舍。** 但必须在发布说明里写清楚，否则 1.21.11 玩家会一直问"为什么我的 VMTools 没有时装"。

### 8.4 无法验证的第三方依赖行为

| 依赖 | 无法验证什么 | 风险 |
|---|---|---|
| GeckoLib 5.5.7 | 与 MC 26.3 的实际兼容性（只验证了能编译） | 如果 GeckoLib 本身在 26.3 上有 bug，会表现为"时装不显示"而不是编译错误 |
| Mod Menu 21.0.0 | `compileOnly` 下 `ConfigScreenFactory` 的实际调用 | 只有装了 Mod Menu 的玩家才会触发；不装不影响 |
| Fabric API 0.165.2+26.3 | `HudElementRegistry` / `KeyMappingHelper` 的运行时行为 | 已在 VMFashion 2.0.1 上验证过，但合并后注册顺序变了 |

### 8.5 无法完成的其他项

| 项目 | 原因 | 交给谁 |
|---|---|---|
| GitHub Release 创建 + jar 上传 | 无 push 权限 | 用户 |
| Modrinth / CurseForge 上架 | 需要账号与审核 | 用户 |
| VMFashion / VMPing 仓库设 Archived | 需要 GitHub 网页操作 | 用户 |
| `CLAUDE.md` 的"双版本同步"规则更新 | **可以做**，但需用户确认措辞 | 用户确认后本文 §3.2 已给建议内容 |
| 图标重做（含三元素） | 需要设计 | 产品（01-architecture §11 待办 #1，5.1 再做） |
| 34 处硬编码中文转 lang key | 工作量与风险大，本轮不做 | 后续 i18n 专项（02-migration-map §1.7） |
| `AutoEscapeScreen` 的第三套 UI 状态收敛 | 行为回归风险大 | 后续技术债（02-migration-map §1.3） |

### 8.6 本文档自身的局限

**本文所有"实测"结论都基于 2026-11-18 这一次执行**。如果环境变了（JDK 小版本、Gradle 版本、镜像可用性），需要重新验证的项：

| 结论 | 依赖什么 | 变化时怎么办 |
|---|---|---|
| JDK 25 从 TUNA 下载可用 | 镜像站存活 | 换镜像或改回 Adoptium 直链 |
| Gradle wrapper 缓存目录哈希 `1w1c7tv4s851m17nbqdsro2tv` | `distributionUrl` 字符串 | 改 URL 后重新算，或先跑一次让它建目录再 `ls` |
| `-Xmx768m` 能跑 | MC 26.3 + Loom 1.18.4 的内存占用 | Loom 升级后可能要调回 1G |
| 首次构建 6 分 6 秒 | 网络 + 磁盘 | 仅供参考 |
| 501 个测试方法 | VMFashion 基线 | 合并后应该 >= 501（新增迁移测试） |

---

## 9. 实测记录（本文档的数据来源）

**这一节记录本文所有"实测"标注对应的真实执行**，供复核。

| # | 验证项 | 命令 | 实测结果 |
|--:|---|---|---|
| 1 | 原始 JDK 版本 | `/opt/jdk/bin/javac -version` | `javac 17.0.21`；`which java` 无输出 |
| 2 | Adoptium 直链可用性 | `curl -sIL api.adoptium.net/v3/binary/latest/25/...` | 307 → `release-assets.githubusercontent.com`，60s 下载 **0 字节**，超时 |
| 3 | TUNA 镜像可用性 | `curl -r 0-3000000 <TUNA URL>` | HTTP 206，3MB / 1.9s |
| 4 | JDK 25 下载 | `curl -L -o /tmp/jdk25.tar.gz <TUNA URL>` | 141,341,188 字节，**1m47s**，均速 1.3 MB/s |
| 5 | JDK 25 安装 | `tar -xzf` + `ln -sfn` + `java -version` | `openjdk version "25.0.5" 2026-10-20 LTS`（Temurin-25.0.5+8） |
| 6 | Gradle 发行版镜像 | `curl -sI mirrors.cloud.tencent.com/gradle/gradle-9.7.1-bin.zip` | HTTP 200，151,433,392 字节 |
| 7 | Gradle 发行版下载 | `curl -L -o /tmp/gradle-9.7.1-bin.zip <腾讯 URL>` | 151,433,392 字节，**3m04s** |
| 8 | wrapper 缓存目录哈希 | `ls /tmp/gradle-home/wrapper/dists/gradle-9.7.1-bin/` | `1w1c7tv4s851m17nbqdsro2tv` |
| 9 | Gradle 在 JDK 25 启动 | `./gradlew --version`（塞入缓存后） | `Gradle 9.7.1`，`Launcher JVM: 25.0.5` |
| 10 | **低内存构建** | `./gradlew build -Dorg.gradle.jvmargs="-Xmx768m -XX:MaxMetaspaceSize=320m -XX:+UseSerialGC"` | **BUILD SUCCESSFUL in 6m 6s**，产物 `vmtools-mc26.3-4.1.0.jar`（124,499 字节，42 个 class） |
| 11 | Gradle 缓存体积 | `du -sh /tmp/gradle-home` | **467M** |
| 12 | MC 26.3 客户端体积 | 解析 `piston-meta` 的 `26.3.json` | client jar 39.6 MB，114 个 library 共 111.2 MB，`javaVersion.majorVersion = 25` |
| 13 | **VMFashion 单测基线** | `./gradlew test -Dorg.gradle.jvmargs="-Xmx768m ..."` | **BUILD SUCCESSFUL in 3m 31s**，47 个测试类，**501 个测试方法，0 失败** |
| 14 | 49 项改动构成 | `git status --porcelain` | 49 行 = 37 `M` + 12 `??`；其中 `src/` 下 30 项 |
| 15 | 4 个新类被 import | `grep -rn 'PollGuard\|ConcurrentCooldown\|InFlightDeduplicator\|Easing'` | `PingRelay:13` import PollGuard；`FashionAuth:8` import InFlightDeduplicator；`SyncService:12` import ConcurrentCooldown；`AnimationTrack`/`BedrockAnimations` 用 Easing |
| 16 | worktree prunable | `git worktree list` | 4 个 prunable（`/tmp/wt/main` 等，目录已不存在） |
| 17 | worktree prune dry-run | `git worktree prune --dry-run -v` | 输出 4 行 `Removing worktrees/xxx: gitdir file points to non-existent location` |
| 18 | VMTools 分支与 tag | `git branch` / `git tag` | 5 个本地分支 + 10 个 tag（最新 v4.1.0） |
| 19 | VMFashion HEAD | `git log --oneline -1` | `7f6c520 release: v2.0.1（第 7 轮审查修复版）` |
| 20 | lang 键数 | `python3 -c "json.load(...)"` | VMTools 26/26；VMFashion 267/267；VMPing 67/67 |
| 21 | mixins 现状 | `cat */mixins.json` | vmtools 1 个（`defaultRequire: 1`）；vmfashion 15 个（工作区 `0`）；vmping 2 个 |
| 22 | 磁盘 | `df -h /workspace` | 40G 总量，**9.1G 可用**（76% 已用） |
| 23 | 内存 | `free -h` | total 1.8Gi，available **350~560Mi**，swap 6.0Gi（已用约 240Mi） |
| 24 | 基础工具 | `which unzip python3 git curl tar sha256sum jq` | 全部可用 |

**测试方法数统计脚本**（复现 #13 的 501）：

```bash
cd /workspace/VMFashion-mod
python3 - <<'PY'
import glob, re
total = failed = 0
for f in glob.glob('build/test-results/test/*.xml'):
    s = open(f).read()
    m = re.search(r'tests="(\d+)"', s)
    if m: total += int(m.group(1))
    if re.search(r'failures="[1-9]', s) or re.search(r'errors="[1-9]', s): failed += 1
print(f'测试方法总数: {total}，失败文件数: {failed}')
PY
```

---

## 10. 一页速查（打印贴墙版）

```bash
# ═══════ P0 环境（一次性，约 5 分钟下载）═══════
curl -L -o /tmp/jdk25.tar.gz \
  "https://mirrors.tuna.tsinghua.edu.cn/Adoptium/25/jdk/x64/linux/OpenJDK25U-jdk_x64_linux_hotspot_25.0.5_8.tar.gz"
sudo mkdir -p /opt/jdk25 && sudo tar -xzf /tmp/jdk25.tar.gz -C /opt/jdk25
sudo ln -sfn /opt/jdk25/jdk-25.0.5+8 /opt/jdk25/current
/opt/jdk25/current/bin/java -version    # 必须是 25

curl -L -o /tmp/gradle.zip "https://mirrors.cloud.tencent.com/gradle/gradle-9.7.1-bin.zip"
export GRADLE_USER_HOME=/tmp/gradle-home
D="$GRADLE_USER_HOME/wrapper/dists/gradle-9.7.1-bin/1w1c7tv4s851m17nbqdsro2tv"
mkdir -p "$D" && cp /tmp/gradle.zip "$D/gradle-9.7.1-bin.zip"

export JAVA_HOME=/opt/jdk25/current
cd /workspace/VMTools-mod
./gradlew build -Dorg.gradle.jvmargs="-Xmx768m -XX:MaxMetaspaceSize=320m -XX:+UseSerialGC"
./gradlew --stop

# ═══════ P1 基线（VMFashion 仓库）═══════
cd /workspace/VMFashion-mod
./gradlew test -Dorg.gradle.jvmargs="-Xmx768m -XX:MaxMetaspaceSize=320m -XX:+UseSerialGC" --no-daemon
# 必须 BUILD SUCCESSFUL 才能提交
git add -A && git commit -m "fix: 第 8 轮并发与动画曲线加固（含 4 个新工具类 + 配套单测）"
git tag -a merge-baseline-2.0.1 -m "VMTools 5.0 合并基线"

# ═══════ P1 分支治理（VMTools 仓库）═══════
cd /workspace/VMTools-mod
git add docs/merge-plan/ && git commit -m "docs(merge-plan): VMTools 5.0 合并方案"
git switch -c merge/5.0
git worktree prune -v
for b in main mc-1.21.6 mc-26.1 mc-26.2; do
  git tag -a "frozen/$b-$(date +%Y%m%d)" "$b" -m "5.0 起冻结"
done

# ═══════ P2~P11 每个阶段的收尾动作（固定 5 条）═══════
./gradlew build -Dorg.gradle.jvmargs="-Xmx768m -XX:MaxMetaspaceSize=320m -XX:+UseSerialGC"
./gradlew test
git diff --stat HEAD
git add -A && git commit -m "<按 §7 模板>"
N=4   # 换成当前阶段号
 git tag -a "stage-P$N" -m "P$N 完成"

# ═══════ 每阶段回滚 ═══════
git reset --hard stage-P3      # 换成你要回滚到的阶段号
git reflog                     # 找回被 reset 的提交
```

---

## 11. 与其它文档的交叉索引

| 你想知道 | 看哪里 |
|---|---|
| 为什么要合并 / 合并范围多大 | [`00-总纲.md`](00-总纲.md) §一、§二 |
| 包结构怎么分 / 12 组同名类取哪个 | [`01-architecture.md`](01-architecture.md) §1 |
| 入口类代码长什么样 | [`01-architecture.md`](01-architecture.md) §2.3、§2.4 |
| 配置体系怎么设计 | [`01-architecture.md`](01-architecture.md) §3 |
| 数据迁移的完整代码 | [`01-architecture.md`](01-architecture.md) §4 |
| `fabric.mod.json` 逐字段论证 | [`01-architecture.md`](01-architecture.md) §5 |
| mixins.json 怎么合并 / `defaultRequire` 为什么是 0 | [`01-architecture.md`](01-architecture.md) §5.4 |
| 每个文件搬到哪 | [`02-migration-map.md`](02-migration-map.md) 全篇 |
| lang 合并脚本 | [`02-migration-map.md`](02-migration-map.md) §4.1 |
| 有哪些坑 / 哪些需求盲区 | [`03-review-risks.md`](03-review-risks.md) §1 |
| 必须真机验证的 17 项 | [`03-review-risks.md`](03-review-risks.md) §5.2 |
| **怎么一步步执行 / 命令是什么** | **本文** |
| **失败怎么回滚** | 本文 §6 |
| **提交信息怎么写** | 本文 §7 |
| **哪些做不了** | 本文 §8 |

---

*本文档基于 2026-11-18 在本容器内的真实执行编写。所有标注"实测"的数据都有 §9 的记录可复核。*
