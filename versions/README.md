# versions/ —— 一格一个子项目

一个 **cell** = 一个 Minecraft 版本 × 一个加载器。cell 名就是目录名，也是 Gradle 工程路径：

```bash
./gradlew :1.21.1-fabric:runClient
./gradlew :1.21.1-neoforge:build
./gradlew buildAll
```

## 矩阵

| MC | Fabric | NeoForge | Forge | JDK | 状态 |
| --- | --- | --- | --- | --- | --- |
| 1.20.1 | `legacy/1.20.1/versions/1.20.1-fabric` | — | `legacy/1.20.1/versions/1.20.1-forge` | 17 | **已建**，在独立 Gradle 根里；两格起服与客户端进服实测过 |
| 1.21.1 | `1.21.1-fabric` | `1.21.1-neoforge` | — | 21 | **已建** |
| 1.21.11 | `1.21.11-fabric` | `1.21.11-neoforge` | — | 21 | **已建，编译通过**；未连服实测 |
| 26.1 | `26.1-fabric` | `26.1-neoforge` | — | 25 | **已建**，两格都连服实测过 |
| 26.2 | `26.2-fabric` | `26.2-neoforge` | — | 25 | **已建**，两格都连服实测过 |
| 26.3 | `26.3-fabric` | `26.3-neoforge` | — | 25 | **已建**，Fabric 面板实测过；NeoForge 能进服，面板未逐项点过 |

1.20.1 用 Forge 而不是 NeoForge，因为 NeoForge 从 1.20.2 才有。

**1.20.1 的两格不在本根里。** ForgeGradle 6 要 Gradle 8，而本根是 Gradle 9，所以它们住在
`legacy/1.20.1/` 自己的根里，源码也是独立的 `legacy/1.20.1/src`（不走 `gen.py`、没有 `//?`）。
命令是 `cd legacy/1.20.1 && ./gradlew :1.20.1-forge:runServer`，产物同样落到仓库根的 `dist/`。

**26.x 的 JDK 是 25，不是 27。** 编译用 27 也能过（`--release 25`），但 NeoForge 26.1 的运行时
跑不动：它自带的 ASM 9.9.1 在读类层次时拒绝 level 27 的 class 文件，服务端在第一 tick 之前就
`Unsupported class file major version 71` 退出。所以 26.x 的 toolchain 直接钉在 25，编译与运行同一个
JDK。Gradle 守护进程本身仍跑在 27 上，那是 Loom 1.19 的要求。

## 加一格

1. **版本号**：这个 MC 版本还没有 `gradle/catalogs/<mc>.toml` 的话，复制一份现有的改三个版本号
   （`minecraft` / `fabricApi` / `neoforge`）。catalog 名由文件名派生，不用注册，见
   `gradle/catalogs/README.md`。
2. **改名表**：`scripts/port/<mc>.tsv`。这个版本和现有源码写的那个版本差多少，就抄多少行；
   版本区间那两行（`fabric.mod.json` 的 `"minecraft"` 与 `neoforge.mods.toml` 的版本区间）
   也在表里，因为 `//?` 进不了 JSON/TOML。**没有这一步就只建了个空壳**，编译会在
   `src/` 写的那版 API 上直接报错。
3. 建目录 `versions/<mc>-<loader>/`，放一个 `build.gradle`（照抄同名加载器现有的那一份）。
4. 把 cell 名加进 `settings.gradle` 的 `cells` 列表。
5. 跑 `./gradlew :<cell>:compileJava`，剩下的错误逐个进改名表或 `PvCompat`。

顺序不能换：2 在 3 之前，因为 `build.gradle` 里的 `ext.pvpocketPort` 决定生成树用哪张表。

产物名从 cell 名派生，不用写：`1.21.1-fabric` → `pvpocket-fabric-1.21.1-<mod_version>.jar`。
`./gradlew :<cell>:build` 之后它落在仓库根的 `dist/<cell>/`，十格共用这一个出口。

## 为什么加载器是子项目，不是源集

Loom 与 ModDevGradle 都要接管 minecraft 依赖、run 任务与 remap，**一个 project 只能应用其中一个**。
所以「加载器」这一维必然落在 project 边界上。而「版本」这一维不落在 project 边界上——它用
`scripts/port/gen.py` 的 `//? if` 条件块在共享的 `src/` 里表达（语法与 Stonecutter 相同，但没有引入
那个插件，理由见 `scripts/port/README.md`）。一个版本一个子项目只是为了让每个版本有自己的依赖坐标
和 run 目录。

## 版本号放哪

三层，各管一段：

| 位置 | 内容 | 谁读 |
| --- | --- | --- |
| `gradle/catalogs/<mc>.toml` | `minecraft` / `fabricApi` / `neoforge` | 同版本的两个 cell |
| `gradle/libs.versions.toml` | `fabric-loader` / `fabricLoom` / `neoforgeModdev` | 全部 cell |
| `gradle.properties` | `mod_id` / `mod_name` / `mod_version` / `maven_group` | 全部 cell，所有格必须一致 |

cell 的 `build.gradle` 不直接读这些文件：`gradle/pvpocket-cells.gradle` 按 cell 名派生 catalog 名
（`1.21.1-fabric` → `v1_21_1`），取出来挂成 `project.minecraft_version` 这类属性。所以
`build.gradle` 里看不到 catalog 名字，复制格子也不会漏改版本号。

**加第二个 MC 版本之前要做的只有一件事：建那个 `.toml`。** 早期把版本号放在 `gradle.properties`
的做法已经废掉了——那里的键全局唯一，两个版本同时存在必然打架，而打架的表现是「编译过了但类属于
另一版」，构建期不报错。

## 运行目录

`runs/<cell>/{server,client1..4}`。**不同版本的存档格式不兼容，绝不能共用 runs 目录**；同一个版本
的两个加载器也不共用，因为 mod 注册表与 options.txt 不同。

## 共享的那一半

`gradle/pvpocket-cells.gradle`：产物名、Java 级别、编码、许可文件、dev 客户端清单（用户名、窗口
尺寸、自动进服、堆上限、`-P` 开关）、`statsCheck`、`writeCompileClasspath`。

**用户名与窗口尺寸只写在那里一处。** 两个 cell 各写一遍的下场是联调脚本按 `Dev1..Dev4` 找人，
另一边叫 `NeoDev1`，永远对不上——这正是把 `fabric-1.21.1/` 拆成平行 cell 的理由之一。

## IDE 里看哪份代码

每个 cell 的**源根是 `versions/<cell>/gen-src/`**，不是仓库根的 `src/`。`src/` 里那 211 个
`//?` 标记是给 `scripts/port/gen.py` 看的，去掉注释之后两个分支的代码会同时存在，直接编译不过：

```bash
# 拿 1.21.1 的类路径直接编 src/，26 个错误，全是条件块两支并存造成的
javac -classpath "$(cat versions/1.21.1-fabric/build/compile-classpath.txt)" \
      $(find src/main/java src/fabric/java -name '*.java')
```

所以 `src/` 在 IDE 里只是**手写源**，`gen-src` 才是**被编译的源**。两者的分工：

| 想做的事 | 打开哪份 |
| --- | --- |
| 读代码、跳转、看某个版本实际长什么样 | `gen-src`（1.21.1 那份等于 `src/` 剔掉条件块，改名 0 条） |
| 改代码 | `src/`，改完跑一次构建，`gen-src` 自动重建 |

`gen-src` 在 `.gitignore` 里，IDEA 会给它灰绿色底，但源根图标与跳转都正常。它由
`generatePortSources` 写出，`clean` 会一并删掉，**不要手改**——下次构建就没了。

## 在某个版本上跑

所有脚本都用 `CELL=` 选格子，默认是 1.21.1，所以 1.21.11 不需要另一套脚本：

```bash
CELL=1.21.11-neoforge scripts/dev-duel.sh        # 服务端 + 两个客户端，一键联调
CELL=1.21.11-fabric  scripts/check-ui.sh         # 82 个界面的遮挡检查
CELL=1.21.11-fabric  scripts/dev-clients.sh     # 只起客户端，服务端自己开
```

`scripts/check-logic.sh` 要两个变量，因为它一次核两格（Fabric 与 NeoForge 的 mixin 目标可能不同）：

```bash
FABRIC_CELL=1.21.11-fabric NEOFORGE_CELL=1.21.11-neoforge bash scripts/check-logic.sh
```

run 目录自动是 `runs/<cell>/`，两个版本、两个加载器都不共用——存档格式与 `options.txt` 都不兼容。
`./gradlew :1.21.11-neoforge:runClient` 这类任务也可以直接从 IDEA 的 Gradle 面板点。
