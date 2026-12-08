# legacy/ —— 需要另一套 Gradle 的版本

这里放**不能和现代 cell 共用一个 Gradle 进程**的版本。目前只有 1.20.1。

## 为什么分开

1.20.1 只能用 Forge（NeoForge 从 1.20.2 才有），而 ForgeGradle 6 绑 Gradle 8.x；现代 Loom 与
ModDevGradle 要 Gradle 9。一个 Gradle 进程只能跑一个版本，所以它需要自己的 `gradlew`。

## 目录

```
legacy/1.20.1/
├── settings.gradle              cells: 1.20.1-fabric / 1.20.1-forge
├── build.gradle                 buildAll，产物同步到仓库根 dist/
├── gradle.properties            构建 JVM、toolchain 路径、mod 身份
├── gradle/
│   ├── libs.versions.toml       默认 catalog：Loom / FG / fabric-loader
│   └── legacy-cells.gradle      两格共用的那一半
├── gradlew, gradle/wrapper/     Gradle 8.14.3
├── src/                         完整独立源码树，1.20.1 原生
└── versions/
    ├── 1.20.1-fabric/build.gradle
    └── 1.20.1-forge/build.gradle
```

版本号仍然只写在仓库根的 `gradle/catalogs/1.20.1.toml`，由这里的 `settings.gradle` 注册成
`v1_20_1`。

## 源码不共享

**这棵树是独立的，不是 `src/` 的生成副本。** 它没有 `//?` 条件块、没有改名表、没有 `gen-src`：

```bash
grep -r '//?' legacy/1.20.1/src     # 必须是空的
```

理由是断代点（1.20.5 才有的 payload API 与数据组件）在 1.20.1 上是另一种写法，不是换个名字。
强行共用会让条件块长进业务逻辑，并且每次改协议都要回归十个现代格。

代价是它**会漂移**：`src/` 的改动不会自动流过来。漂移报告见
`docs/archive/design/PvPocket-1.20.1-legacy-移植计划.md` 的 D4。

## 构建 JVM 是 21，不是 17

Loom 1.13.6 的插件要求 JVM ≥ 21，而一个 Gradle 根只有一个构建 JVM，所以
`org.gradle.java.home` 钉在 `jdk-21`。ForgeGradle 6 在 21 上配置、编译、reobf 都正常。

**编译目标是 17**（toolchain + `options.release`），1.20.1 的运行时也是 17。JDK 17 只作为
toolchain 存在，没有进程跑在它上面。

`org.gradle.java.installations.paths` 必须显式写：这台机器上 Gradle 的探测找不到 jdk-17。

## 跑

```bash
cd legacy/1.20.1
./gradlew buildAll                                   # 两格，产物进仓库根 dist/
./gradlew :1.20.1-forge:runServer                    # 或 :1.20.1-fabric:runServer
```

Forge 的资产下载会走系统代理并失败（`Failed to get asset: …`），清掉再跑：

```bash
env -u http_proxy -u https_proxy -u HTTP_PROXY -u HTTPS_PROXY ./gradlew :1.20.1-forge:runServer
```

运行目录在仓库根的 `runs/1.20.1-{fabric,forge}/`，与其他格一致。

## 已知的版本约束

- Fabric API 0.92.12 要求 fabric-loader ≥ 0.16.10，所以这里的 loader 是 0.16.14（主根是 0.16.9）。
- Forge 1.20.1 的 mixin 配置靠 jar manifest 的 `MixinConfigs`，没有 `[[mixins]]` 表。
