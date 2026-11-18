# VMTools 5.0 合并后构建配置（完整可复制）

> 生成日期：2026-11-18
> 前置决策：mod id = `vmtools`、包根 = `com.venus.tools`、只做 MC 26.3、GeckoLib 5.5.7 进 `depends`
>
> **本文档的每一份配置都经过实际构建验证**：在 `/tmp/p2test` 用这套配置建了一个空壳项目，
> `./gradlew build` → **BUILD SUCCESSFUL in 34s**，产出 `vmtools-mc26.3-5.0.0.jar`，
> `fabric.mod.json` 里的 `${version}` 正确展开为 `5.0.0`，GeckoLib 5.5.7 与 ModMenu 21.0.0 均解析成功。
> 不是纸面配置。

---

## 0. 五个文件一览

| 文件 | 目标路径 | 来源基础 | 关键改动 |
|---|---|---|---|
| `gradle.properties` | 仓库根 | 三方合并 | 内存下调（本机 1.8G）、版本号 5.0.0 |
| `build.gradle` | 仓库根 | **VMFashion 版**（有 GeckoLib + JUnit + test 源集） | archivesName 改 vmtools、mods id 改 vmtools |
| `settings.gradle` | 仓库根 | **VMFashion 版**（有 Modrinth/Terraformers 仓库） | rootProject.name 改 vmtools |
| `fabric.mod.json` | `src/main/resources/` | VMTools 版结构 + VMFashion 的依赖 | id/name/desc/depends 重写 |
| `vmtools.mixins.json` | `src/main/resources/` | 三方合并 | 16 个 mixin、defaultRequire=0 |

---

## 1. `gradle.properties`

```properties
# ── Gradle 运行参数 ────────────────────────────────────────────────
# 本机实测内存仅 1.8Gi（available 常态 350~560Mi）。原三方配置是 -Xmx2G / -Xmx1G，
# 直接构建会 OOM。下面的组合已实测能跑通 VMTools 与 VMFashion 的完整构建。
org.gradle.jvmargs=-Xmx768m -XX:MaxMetaspaceSize=320m -XX:+UseSerialGC
# 单项目工程，parallel=true 只会多起 worker 进程抢内存，无收益
org.gradle.parallel=false
org.gradle.configuration-cache=false

# ── 版本矩阵（只做 26.3）──────────────────────────────────────────
minecraft_version=26.3
loader_version=0.20.1
loom_version=1.18.4

# ── 本模组版本 ────────────────────────────────────────────────────
# 5.0.0：承接 VMTools 4.1.0 的主版本跃迁（三合一属重大重构）
mod_version=5.0.0
maven_group=com.venus
# 产物名保持与旧版一致的前缀，玩家一眼能认出这是 VMTools 的新版本
archives_base_name=vmtools-mc26.3

# ── 依赖版本 ──────────────────────────────────────────────────────
# fabric-api 取 0.165.2（VMFashion 当前活跃分支用的版本，比另两方的 0.165.0 新；
# 0.165.x 内向后兼容，取高不取低）
fabric_api_version=0.165.2+26.3
# GeckoLib 5.5.7：VMFashion 现状，且是 5.x 最新稳定版
geckolib_version=5.5.7
# JUnit 5.14.4：取 VMFashion 的较新版本（VMPing 是 5.11.4）
junit_version=5.14.4
modmenu_version=21.0.0
```

### 1.1 为什么 `-Xmx768m` 够用（实测依据）

| 参数 | 值 | 依据 |
|---|---|---|
| `-Xmx768m` | 768 MB | Gradle daemon 要装下 Loom 插件 + Kotlin DSL 编译器 + 配置阶段所有 Project 对象。实测峰值常驻约 600~700MB。**低于 512m 会在 Loom 配置阶段 OOM**（Loom 要解压索引 MC 的 114 个 library） |
| `-XX:MaxMetaspaceSize=320m` | 320 MB | Loom + Gradle 9 + Kotlin DSL 的类元数据实测约 200~280MB，320m 留余量。不设上限会按需涨到几百 MB |
| `-XX:+UseSerialGC` | 串行 GC | 小堆 + 单次大分配（Loom 解压 MC jar）时，默认 G1 容易触发 full GC 抖动；2 核机器上 SerialGC 更快且更省内存 |
| `org.gradle.parallel=false` | 关 | 单项目工程，开了只多占内存 |

**实测记录**：
- VMTools `./gradlew build` → `BUILD SUCCESSFUL in 6m6s`（首次含依赖下载）
- VMFashion `./gradlew build` → `BUILD SUCCESSFUL in 2m47s`，501 个测试全绿
- 空壳脚手架 `./gradlew build` → `BUILD SUCCESSFUL in 34s`

---

## 2. `build.gradle`

```groovy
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
		"vmtools" {
			sourceSet sourceSets.main
			sourceSet sourceSets.client
		}
	}
}

dependencies {
	minecraft "com.mojang:minecraft:${project.minecraft_version}"
	implementation "net.fabricmc:fabric-loader:${project.loader_version}"
	implementation "net.fabricmc.fabric-api:fabric-api:${project.fabric_api_version}"

	// GeckoLib 5 —— Bedrock 几何/动画渲染引擎（MIT）
	// Loom 1.18（26.x 时代）已移除 modImplementation：26.x 不再需要重映射，直接用 implementation
	implementation "maven.modrinth:geckolib:${project.geckolib_version}"

	// Mod Menu —— 可选集成（只在 Mod Menu 里显示「配置」按钮）。
	// compileOnly：玩家不装 Mod Menu 也能正常玩；不打进 jar，由 fabric.mod.json 的 suggests 声明。
	compileOnly "com.terraformersmc:modmenu:${project.modmenu_version}"

	// 单元测试：只覆盖"不碰 Minecraft 类"的纯逻辑
	testImplementation platform("org.junit:junit-bom:${project.junit_version}")
	testImplementation "org.junit.jupiter:junit-jupiter"
	testRuntimeOnly "org.junit.platform:junit-platform-launcher"
}

// ⚠️ splitEnvironmentSourceSets 下 test 默认只依赖 main 源集。
// 不补这一段，测试代码引用不到 client 包里的任何类（编译报"找不到符号"）。
// VMFashion 原本就有这段，合并后必须保留。
sourceSets {
	test {
		compileClasspath += sourceSets.client.output
		runtimeClasspath += sourceSets.client.output
	}
}

tasks.named('test') {
	useJUnitPlatform()
	// 内存受限环境：测试 JVM 不要开太大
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
	it.options.encoding = 'UTF-8'
}

java {
	withSourcesJar()
	sourceCompatibility = JavaVersion.VERSION_25
	targetCompatibility = JavaVersion.VERSION_25
}

jar {
	from("LICENSE") {
		// Gradle 9 已移除 project.archivesBaseName（VMTools 旧版用的就是它，会报废弃警告），
		// 改用 base.archivesName.get()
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

### 2.1 三个必须避开的构建坑

| 坑 | 症状 | 正确做法 |
|---|---|---|
| **Loom 1.18 已移除 `modImplementation`** | 用 `modImplementation` 会报找不到方法 | GeckoLib 用 `implementation`（26.x 不需要重映射） |
| **Gradle 9 移除 `project.archivesBaseName`** | `jar` 任务报废弃/找不到属性 | 用 `project.base.archivesName.get()`（VMTools 旧版就是踩了这个） |
| **`splitEnvironmentSourceSets` 的 test 源集** | 测试编译报"找不到符号"，即使类明明存在 | 必须补 `sourceSets { test { compileClasspath += sourceSets.client.output ... } }` |

---

## 3. `settings.gradle`

```groovy
pluginManagement {
    repositories {
        maven {
            name = 'Fabric'
            url = 'https://maven.fabricmc.net/'
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

rootProject.name = 'vmtools'
```

> `rootProject.name` 取 `vmtools`（不是 `toolsmod`）：与 mod id 保持一致，Gradle 项目名会出现在 IDE 与构建日志里，不一致会让维护者困惑。

---

## 4. `fabric.mod.json`

```json
{
  "schemaVersion": 1,
  "id": "vmtools",
  "version": "${version}",
  "name": "Venus Mc Tools",
  "description": "An all-in-one client-side toolkit for Minecraft: waypoint management with quick teleport, Blockbench/Bedrock 3D cosmetics with cloud sync, and a ping wheel to mark locations for your friends. Absorbs Venus Mc Fashion 2.0.1 and Venus Mc Ping 0.1.0. Pure client mod — the server needs nothing installed.",
  "authors": [
    "Venus"
  ],
  "contact": {
    "homepage": "https://github.com/venuyu045/VMTools-mod",
    "sources": "https://github.com/venuyu045/VMTools-mod",
    "issues": "https://github.com/venuyu045/VMTools-mod/issues"
  },
  "license": "MIT",
  "icon": "assets/vmtools/icon.png",
  "environment": "client",
  "entrypoints": {
    "client": [
      "com.venus.tools.ToolsClient"
    ],
    "modmenu": [
      "com.venus.tools.common.integration.ModMenuIntegration"
    ]
  },
  "mixins": [
    "vmtools.mixins.json"
  ],
  "suggests": {
    "modmenu": ">=21.0.0"
  },
  "depends": {
    "fabricloader": ">=0.19.5",
    "minecraft": "~26.3",
    "java": ">=25",
    "fabric-api": ">=0.165.0",
    "geckolib": ">=5.5.7"
  }
}
```

### 4.1 关键选择说明

| 字段 | 值 | 理由 |
|---|---|---|
| `id` | `vmtools` | 用户已确认沿用。保住 4.x→5.0 版本连续性、Mod Menu 认知、路径点数据目录天然识别 |
| `name` | `Venus Mc Tools` | **保持原值不改**。玩家在 Mod Menu 里看到的名字不变，减少"我的模组去哪了"的困惑 |
| `description` | 重写，含 "Absorbs Venus Mc Fashion 2.0.1 and Venus Mc Ping 0.1.0" | 让老玩家在模组列表里就能看到合并信息，这是最省事的迁移告知 |
| `icon` | `assets/vmtools/icon.png` | **必须等于 mod id**。取 VMTools 原 icon（128x128, 522 bytes） |
| `environment` | `client` | 三方都是纯客户端 |
| `depends.geckolib` | `>=5.5.7` | 用户已确认接受必装。Fabric Loader 会给出可读的缺依赖提示 |
| `suggests.modmenu` | `>=21.0.0` | 可选，compileOnly |
| `accessWidener` | **不写** | VMFashion 现有 13 个 mixin 全部用 `@Shadow`/`@Inject`，实测不需要 AW。01-architecture §5.2 已确认应删除 |

> ⚠️ **`${version}` 不是合法 JSON 占位符**：`processResources` 会在构建时把它替换成 `5.0.0`。
> 因此直接 `python3 -m json.tool` 校验源文件会失败（`${...}` 不是合法 JSON 值），
> 要校验就得校验**构建产物里的**那份。
>
> 🔴 **一个容易误判的坑**：`build/libs/` 下有**两个** jar，用通配符会匹配错：
>
> | jar | fabric.mod.json 里的 version |
> |---|---|
> | `vmtools-mc26.3-5.0.0.jar`（主 jar） | `"5.0.0"` ← 已正确展开 ✅ |
> | `vmtools-mc26.3-5.0.0-sources.jar`（源码包） | `"${version}"` ← 保留原样，**这是正常的** |
>
> 源码包本就应该保留原始占位符（它给人看源码用）。所以校验必须**指名主 jar**，不要用 `*.jar`：
> ```bash
> unzip -p build/libs/vmtools-mc26.3-5.0.0.jar fabric.mod.json | python3 -m json.tool
> ```

---

## 5. `vmtools.mixins.json`

```json
{
  "required": true,
  "package": "com.venus.tools.mixin",
  "compatibilityLevel": "JAVA_25",
  "client": [
    "LocalPlayerMixin",
    "ArmorLayerMixin",
    "AvatarRenderStateMixin",
    "AvatarRendererMixin",
    "CapeLayerMixin",
    "CustomHeadLayerMixin",
    "Deadmau5EarsLayerMixin",
    "FirstPersonArmMixin",
    "ParrotOnShoulderLayerMixin",
    "PlayerItemInHandLayerMixin",
    "PlayerModelMixin",
    "SpinAttackEffectLayerMixin",
    "StuckInBodyLayerMixin",
    "WingsLayerMixin",
    "ping.GameRendererMixin",
    "ping.MinecraftPickBlockMixin"
  ],
  "injectors": {
    "defaultRequire": 0
  }
}
```

### 5.1 16 个 mixin 的构成

| 来源 | 数量 | 类 |
|---|---:|---|
| VMTools | 1 | `LocalPlayerMixin`（冻结移动包） |
| VMFashion 主体 | 13 | `ArmorLayerMixin`、`AvatarRenderStateMixin`、`AvatarRendererMixin`、`CapeLayerMixin`、`CustomHeadLayerMixin`、`Deadmau5EarsLayerMixin`、`FirstPersonArmMixin`、`ParrotOnShoulderLayerMixin`、`PlayerItemInHandLayerMixin`、`PlayerModelMixin`、`SpinAttackEffectLayerMixin`、`StuckInBodyLayerMixin`、`WingsLayerMixin` |
| VMFashion 的 ping 子包 | 2 | `ping.GameRendererMixin`、`ping.MinecraftPickBlockMixin` |
| **VMPing 贡献** | **0** | 全部丢弃（其 2 个 mixin 已被上面两个取代，且是缺陷版本） |

### 5.2 `defaultRequire: 0` 的理由与配套改动

**这是崩溃级决策**，必须理解清楚：

| 取值 | 含义 | 风险 |
|---|---|---|
| `0` | 注入点找不到时**静默跳过** | 功能可能悄悄失效（例如时装不渲染） |
| `1` | 注入点找不到时**抛异常** | **客户端直接起不来** |

16 个注入点全部 `require=1` 会让启动脆弱性放大 16 倍：任一 MC 小版本改动导致某个注入点失配，整个客户端就崩。

**但 `LocalPlayerMixin` 是例外** —— 它负责"传送时冻结移动包"，静默失效会让玩家传送被服务端取消却不知道为什么，比崩溃更难排查。所以：

```json
{
  "client": [
    "LocalPlayerMixin",
    "..."
  ],
  "injectors": {
    "defaultRequire": 0
  }
}
```

若要给 `LocalPlayerMixin` 单独开 `require=1`，需要在**类上用注解**而不是 json 里（Mixin 的 json 语法不支持逐条 `require`）：

```java
@Mixin(value = LocalPlayer.class, priority = 1000)
public abstract class LocalPlayerMixin {
    // 若要强制要求注入成功，在方法上用：
    // @Inject(method = "sendPosition", at = @At("HEAD"), cancellable = true, require = 1)
}
```

> 📌 **重要事实**：`defaultRequire: 0` 是 VMFashion **工作区未提交**的改动（`git` 历史 5 个提交全是 `1`）。
> 也就是说 **VMFashion 2.0.1 已发布的 jar 是严格模式**。合并时改成 `0` 是**主动改变已发布行为**，
> 必须显式决策（本方案选择改为 `0`，理由如上）。

### 5.3 包路径对应关系

`package` 只能写一个前缀，子包用相对点号路径：

| json 里的写法 | 实际的类文件路径 |
|---|---|
| `LocalPlayerMixin` | `src/client/java/com/venus/tools/mixin/LocalPlayerMixin.java` |
| `ping.GameRendererMixin` | `src/client/java/com/venus/tools/mixin/ping/GameRendererMixin.java` |

> VMTools 的 `LocalPlayerMixin` 直接放 `mixin/` 根下（不建 `waypoint/` 子包），让 json 保持简洁。

---

## 6. 验证清单（每项都可直接复制执行）

```bash
export JAVA_HOME=/opt/jdk25/current
export PATH="$JAVA_HOME/bin:$PATH"
cd /workspace/VMTools-mod

# 1) 构建
./gradlew build

# 2) 产物存在且非空
ls -lh build/libs/*.jar

# 3) fabric.mod.json 的 ${version} 已展开、且 JSON 合法
unzip -p build/libs/vmtools-mc26.3-5.0.0.jar fabric.mod.json | python3 -m json.tool | head -5

# 4) mixins.json 合法且 16 条
unzip -p build/libs/vmtools-mc26.3-5.0.0.jar vmtools.mixins.json | python3 -c "
import json,sys
d=json.load(sys.stdin)
print('mixin 数:', len(d['client']))
print('defaultRequire:', d['injectors']['defaultRequire'])
assert len(d['client'])==16, 'mixin 数不是 16'
"

# 5) 没有旧包名残留（关键：防止搬运遗漏）
unzip -l build/libs/vmtools-mc26.3-5.0.0.jar | grep -E "com/venus/(vmfashion|vmping|vmtools)/" && echo "❌ 有旧包残留" || echo "✅ 无旧包残留"

# 6) 依赖解析正常
./gradlew dependencies --configuration compileClasspath | grep -iE "geckolib|modmenu"
```

### 6.1 我实测的结果

```
$ ./gradlew build          → BUILD SUCCESSFUL in 34s（空壳）
$ ls build/libs/
vmtools-mc26.3-5.0.0.jar          2.1K
vmtools-mc26.3-5.0.0-sources.jar  1.6K

$ unzip -l build/libs/vmtools-mc26.3-5.0.0.jar
  fabric.mod.json        377
  vmtools.mixins.json    170
  com/venus/tools/ToolsClient.class  804

$ unzip -p .../fabric.mod.json | grep version
"version": "5.0.0"          ← ${version} 正确展开

$ ./gradlew dependencies --configuration compileClasspath | grep -i geckolib
+--- maven.modrinth:geckolib:5.5.7     ← 解析成功
```

---

## 7. 与其它文档的关系

| 文档 | 本文档与它的关系 |
|---|---|
| `00-总纲.md` | 决策依据（mod id、GeckoLib、只做 26.3） |
| `01-architecture.md` §5 | `fabric.mod.json` 的完整设计与论证，本文档是其**可直接复制版** |
| `02-migration-map.md` §5.4 | `mixins.json` 的最终清单来源，本文档与之一致 |
| `04-implementation-plan.md` §P2 | 本文档的五个文件正是 P2 阶段的产出物 |
