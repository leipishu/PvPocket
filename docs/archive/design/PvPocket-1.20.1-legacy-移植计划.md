# 1.20.1 legacy 移植计划（独立源码树，fabric + forge）

> 本文是**方案草案**，不是规范。落地过程中的取舍写进 `CHANGELOG.md`，最终行为写进 `docs/zh|en/`。
>
> 版本 2（2026-11-27）：**放弃生成树**。legacy 不再复用 `src/` + `scripts/port/gen.py` + 改名表，
> 改为在 `legacy/1.20.1/src/` 维护一棵**完整、独立、1.20.1 原生**的源码树。本文记录改道后的
> 计划与 Phase 0 的实测结果。

## 0. 结论

1.20.1 是 12 格矩阵的最后两格，也是唯一 API 断代的两格。与第一版计划的根本差别：**不改共享代码**。

| | 第一版（生成树） | 本版（独立树） |
|---|---|---|
| 源码 | `src/` 一份，`gen-src` 由 `gen.py` 生成 | `legacy/1.20.1/src/` 一份，直接编译 |
| 版本差 | `//?` 条件块 + 改名表 | 无。全部写成 1.20.1 的样子 |
| 网络层 | 把 33 个 payload 改成版本中立，**十格都要回归** | 1.20.1 自己写一套 `FriendlyByteBuf` 原生层，**十格零改动** |
| 十格风险 | 中（改的是它们都在用的代码） | **零** |
| 长期成本 | 一份定义喂 12 格 | 两棵树会漂移，需要漂移报告 |

**这个交换是划算的**，理由有三条：

1. 1.20.1 是版本轴的最底端，不会再有比它更老的格子。共享源码的收益只在这两格，而代价是十格
   每次协议/API 改动都要跟着动。
2. 断代点集中在网络层（33 个文件）与配装（2 个文件）。这两块在 1.20.1 上是**另一种写法**，
   不是「同一个东西换个名字」。强行共用只会让 `//?` 长进业务逻辑，而 `AGENTS.md` 明确禁止
   这件事（「`session/`、`rules/` 里出现 `//?` 就该先补一层 compat」）。
3. 独立树里没有 `//?`、没有 `PvCompat` 的两分支、没有 `PvNbt` 的三分支。同样的功能，代码更短、
   跳转更直接、读起来是一个真正的 1.20.1 模组。

代价必须承认：**这是一条分叉，不是一次移植**。此后 `src/` 的任何改动都不会自动流到 1.20.1。
缓解手段是 D4 的漂移报告，而不是假装它不存在。

---

## 1. Phase 0 实测结果（已完成）

以下六项全部通过，工具链不再是未知数。

| 验收项 | 结果 | 备注 |
|---|---|---|
| 两个 cell 在同一个 Gradle 8 进程里配置 | 通过 | Gradle 8.14.3 |
| `:1.20.1-fabric:build` | 通过 | Fabric API 0.92.12+1.20.1，loader 0.16.14 |
| `:1.20.1-forge:build` | 通过 | Forge 47.4.29 userdev 下载 + reobf 成功 |
| 两格产物落到仓库根 `dist/` | 通过 | `pvpocket-{fabric,forge}-1.20.1-0.1.0.jar` |
| `:1.20.1-fabric:runServer` | 通过 | `Done (2.270s)`，入口日志 |
| `:1.20.1-forge:runServer` | 通过 | `Done (2.677s)`，入口日志，Mixin 0.8.5 |

### 1.1 与第一版计划冲突的三件事

**(a) 构建 JVM 是 21，不是 17。** Loom 1.13.6 的插件本身要求 JVM ≥ 21，而一个 Gradle 根只有
一个构建 JVM。所以 `org.gradle.java.home` 钉在 `jdk-21`；FG6 6.0.54 在 21 上配置、编译、reobf
全部正常。**编译目标仍是 17**（toolchain + `options.release`），1.20.1 运行时是 17。

这条推翻了 `legacy/README.md` 里「FG6 要 Gradle 8 + JDK 17 做构建 JVM」的假设，也推翻了本文
第一版。**JDK 17 现在的角色只是 toolchain**，不再有进程跑在它上面。

**(b) toolchain 路径必须显式写。** 不加 `org.gradle.java.installations.paths` 时报
`Cannot find a Java installation … languageVersion=17`——这台机器上 Gradle 的探测找不到 jdk-17，
与主根是同一个问题。

**(c) FG6 的 run 类型靠布尔值，不靠方法。** `RunConfig` 没有无参 `client()`；
`isClient()` 的实现是 `client == null ? name.equals("client") : client`，所以叫 `client2` 的 run
默认被当成**服务端**。必须写 `client true`。另外 `workingDirectory` 是方法不是属性，
`workingDirectory = file` 会去找不存在的 `setWorkingDirectory(File)`。

### 1.2 环境坑

- **资产下载要走直连。** `:1.20.1-forge:downloadAssets` 在继承系统代理时失败
  （`Failed to get asset: minecraft/lang/ar_sa.json`），清 `*_proxy` 后 13 秒通过。与 `AGENTS.md`
  里 NeoFormRuntime 那条同源，只是换成了 FG6。
- **Fabric API 0.92.12 要求 loader ≥ 0.16.10。** 主根钉的 0.16.9 不够，legacy 根用 0.16.14。
  这条只影响 legacy 根，`fabric.mod.json` 的 `fabricloader` 下限同步改成 `>=0.16.10`。
- `new ResourceLocation(ns, path)` 在 1.20.1 官方映射里带 `[removal]` 警告。全项目只有
  `PvPocket.id` 一处，留着。

---

## 2. 目标结构

```
legacy/1.20.1/
├── settings.gradle              # cells: 1.20.1-fabric / 1.20.1-forge；注册 v1_20_1 catalog
├── build.gradle                 # buildAll（只覆盖本根两格），产物同步到 ../../dist/
├── gradle.properties            # org.gradle.java.home = jdk-21；toolchain 路径；mod 身份
├── gradle/
│   ├── libs.versions.toml       # 默认 catalog：Loom / FG / fabric-loader 坐标
│   └── legacy-cells.gradle      # 两格共用的那一半
├── gradlew, gradle/wrapper/     # Gradle 8.14.3
├── src/                         # ★ 完整独立源码树，1.20.1 原生，无 //?、无生成
│   ├── main/{java,resources}
│   ├── client/{java,resources}
│   ├── fabric/{java,resources}
│   ├── forge/{java,resources}
│   ├── client-fabric/{java,resources}
│   └── client-forge/{java,resources}
└── versions/
    ├── 1.20.1-fabric/build.gradle
    └── 1.20.1-forge/build.gradle
```

共享的东西全部通过**目录**指回仓库根，不通过项目依赖：`runs/`、`dist/`、`LICENSE*`、
`scripts/ensure-ops.py` 仍在仓库根。

`gradle/catalogs/1.20.1.toml` 留在主仓库的 catalog 目录里（`minecraft` / `fabricApi` / `forge`），
由 legacy 的 `settings.gradle` 注册成 `v1_20_1`——「一个 MC 版本一个 catalog 文件」的约定不变，
1.20.1 只是把 `neoforge` 换成 `forge`。

---

## 3. 决策

### D1 一个 Gradle 8 根，两个 cell —— 已验证

`legacy/1.20.1` 是一个根，`1.20.1-fabric` 与 `1.20.1-forge` 是它的两个子项目。Phase 0 已证明
FG6 与 Loom 能在同一进程里各占一个项目。

如果将来 FG6 或 Loom 升级打破这条，退路是拆成两个根（`legacy/1.20.1-forge/`、
`legacy/1.20.1-fabric/`），代价是两份 wrapper 与 `buildAll`。**目前不需要。**

### D2 独立树，网络层原生重写

1.20.1 没有 `CustomPacketPayload` / `StreamCodec` / `RegistryFriendlyByteBuf`，也没有
`PayloadTypeRegistry`。legacy 树里的网络层按 1.20.1 的原生形状写：

```java
// 1.20.1 的形状，不是 1.21.1 的降级版
public interface PvPacket {
    ResourceLocation id();
}

public interface PvCodec<T> {
    void encode(T value, FriendlyByteBuf buf);
    T decode(FriendlyByteBuf buf);
}

public interface PvPlatform {
    <T extends PvPacket> void registerPlayToServer(ResourceLocation id, PvCodec<T> codec);
    <T extends PvPacket> void registerPlayToClient(ResourceLocation id, PvCodec<T> codec);
    <T extends PvPacket> void onServerReceive(ResourceLocation id, BiConsumer<ServerPlayer, T> handler);
    boolean canSend(ServerPlayer player, ResourceLocation id);
    void send(ServerPlayer player, PvPacket payload);
    // … 其余与主根同名同义
}
```

好处是**调用点与主根长得一样**：`PvPayloads.register()` 里仍然是
`platform.registerPlayToServer(HomeStatePayload.ID, HomeStatePayload.CODEC)`，只是 `ID` 是
`ResourceLocation`、`CODEC` 是 `PvCodec`。33 个 payload 的字段顺序与主根逐字对应，对照着看即可。

Fabric 1.20.1 用 `ServerPlayNetworking.registerGlobalReceiver(ResourceLocation, PlayChannelHandler)`
+ `PacketByteBuf`；Forge 1.20.1 用 `SimpleChannel`。两者都在各自平台实现里，业务层看不见。

**为什么不 backport 1.20.5 的类型到 `net.minecraft.*`**：与任何做同样事的模组硬冲突，而且
`RegistryFriendlyByteBuf` 的语义无法伪造。

### D3 自定义耐久上限靠 mixin

1.20.1 没有 per-stack `max_damage`：`ItemStack` 上只有 `Damage`（当前损耗），上限来自物品本身。
面板上能调耐久，所以这是玩法参数，不是表现细节。

做法：`ItemStackMixin` 注入 `getMaxDamage()`，按自定义 NBT 键读值；`LoadoutBuilder` 写同一个键。
代价是这个方法在热路径上多一次 `getInt`——它每 tick 只被装备栏调用几次，不是逐方块。

替代方案（接受物品默认耐久）会让「面板写 500 的剑」在 1.20.1 上只有 250，**不采用**。

### D4 漂移策略（独立树的必付成本）

legacy 树是**冻结线**。`src/` 的改动不自动流入，需要人工判断是否值得回移。

- `CHANGELOG.md` 记录 1.20.1 线对应的上游状态（哪个提交之后的改动没跟上）。
- 新增 `scripts/port/legacy-drift.py <base-commit>`：列出 `src/**` 自 base 以来改过的文件，
  标注 legacy 树里有没有对应文件，按「改了但没跟」「只在主根」「只在 legacy」三类输出。
  这是**报告**，不是自动移植——自动移植 41k 行的语义差异没有可靠做法。
- 规则层（`rules/`）与纯数据（`preset/`、`stats/`）是回移成本最低的部分，优先跟。

### D5 资源也复制，但键集要对得上

`assets/pvpocket/lang/*.json`、`data/pvpocket/**` 在 legacy 树里各有一份（这是独立树的定义）。
风险是中英键集或两棵树之间悄悄漂移，所以：

- `check-lang.py` 要能同时扫两棵树（`--root` 参数）。
- 新增一条检查：legacy 与主根的语言键集**完全相等**，差异即失败。语言文件是玩家可见文本，
  两边不一致说明有人只改了一边。

结构文件 `data/pvpocket/structure/*.nbt` 与 `dimension_type/arena.json` 原样复制：
前者唯一在 1.20.1 不存在的方块是 `lobby.nbt` 的 `short_grass`（1.20.3 才改名，1.20.1 读未知
方块→air，视觉上少一撮草）；后者的字段集（含 `effects`）**就是** 1.20.1 的 schema。

---

## 4. 阶段

### Phase 0 — 工具链 spike ✅ 已完成

见 §1。产物：`legacy/1.20.1/` 的 settings / build / gradle.properties / wrapper / 两个 cell 的
`build.gradle` / 最小入口类 / 元数据文件。

### Phase 1 — 播种：把树铺出来（0.5 天）

不是「生成树」，是**一次性播种**：铺完之后这棵树就是普通源码，构建不再碰任何生成器。

- `scripts/port/seed-legacy-1.20.1.py`：把 `src/` 复制到 `legacy/1.20.1/src/`，
  用 `gen.py` 的 `resolve_blocks(text, "1.20.1")` 把每个 `//?` 块解析成 1.20.1 那一支，
  再按 `scripts/port/1.20.1-bootstrap.tsv` 做机械改名（`fromNamespaceAndPath` → 构造器、
  `getDefaultMaxStackSize` → `getMaxStackSize` 等）。
- 脚本拒绝覆盖已存在的树，除非 `--force`；跑完之后**构建不再引用它**，TSV 只作为「当时怎么
  改的」的记录。
- 保留 Phase 0 已写好的 `PvPocket` / 两个入口 / 元数据（播种时跳过已存在的文件）。

验收：`legacy/1.20.1/src/` 有 212 个 Java 文件、零个 `//?`、
`grep -r '//?' legacy/1.20.1/src` 为空。

### Phase 2 — 编译收敛（3–4 天，最大一块）

按错误类型分四批推进，每批编译一次：

1. **网络层（33 个文件）**：`ID` → `ResourceLocation`、`CODEC` → `PvCodec`、
   `implements PvPacket`。编解码只用 `BOOL`/`VAR_INT`/`STRING_UTF8`/`FLOAT`/一个 UUID，
   与 `FriendlyByteBuf` 的 `writeBoolean`/`writeVarInt`/`writeUtf`/`writeFloat`/`writeUUID`
   一一对应；4 个 `ofMember` 的现成 lambda 直接搬，2 个 `unit` 的写成空写。
2. **配装（2 个文件 + `PvCompat` 收窄）**：`DataComponents` → `getOrCreateTag()`、
   `ItemAttributeModifiers` → NBT `AttributeModifiers` 列表、`ItemEnchantments` → `stack.enchant`、
   `AttributeModifier(ResourceLocation,…)` → `AttributeModifier(UUID, String, double, Op)`、
   `EquipmentSlotGroup` → `EquipmentSlot` + 槽位字符串、`Fireworks`/`PotionContents` → NBT。
3. **mixin（25 个类 / 54 个注入点）**：1.20.1 的目标名与 1.21.1 不同。`compatibilityLevel`
   改 `JAVA_17`；`ItemRendererMixin` 的注入点是 `ItemRenderer.render(...)` 里施加
   `ItemTransform` 的那一句（不是 26.1 的 `BlockModelWrapper.applyToLayer`）。
4. **渲染与界面**：1.20.1 的 `GuiGraphics` 有 `drawString(Font,…)` / `renderItem(ItemStack,x,y)` /
   `fill`，与 1.21.1 一致；`PvRaster` 走 `fill`，不受 `blit` 签名变化影响。世界渲染走
   `WorldRenderEvents`（1.20.1 Fabric）/ `RenderLevelStageEvent`（1.20.1 Forge）。

验收：两格 `compileJava` / `compileClientJava` 到 0；`python scripts/check-boundary.py` 对新树
同样干净。

### Phase 3 — 加载器接线（2–3 天）

Forge 侧是新写：

| 文件 | 内容 |
|---|---|
| `src/forge/java/.../platform/forge/ForgePlatform.java` | `SimpleChannel` + `MinecraftForge.EVENT_BUS`；`LivingHurtEvent` / `BlockEvent.BreakEvent` / `ServerChatEvent` / `PlayerInteractEvent.RightClickItem` / `TickEvent.ServerTickEvent.Post` / `PlayerEvent.*` / `ServerStartedEvent` |
| `src/client-forge/java/.../client/platform/forge/ForgeClientPlatform.java` | `ClientTickEvent`、`ScreenEvent.Init`、`RegisterKeyMappingsEvent`、`RenderGuiOverlayEvent` / `RenderLevelStageEvent` |

Fabric 侧是把 1.21.1 的实现改成 1.20.1 的事件名（`PayloadTypeRegistry` → 裸 channel、
`KeyMappingHelper` → `KeyBindingHelper`、`HudElementRegistry` → `HudRenderCallback`、
`LevelRenderEvents` → `WorldRenderEvents`）。

**必须在本阶段解决的一个问题**：Forge 1.20.1 的 mixin 配置靠 jar manifest 的
`MixinConfigs`，而 dev run 跑的是 `build/classes` + `build/resources`，没有 manifest。
Phase 0 的 spike 没带 mixin，所以这条没被验证。落地时要先加一个空注入的探针 mixin，确认
dev 环境里注入真的生效；不生效就把配置改成 run 的 JVM 参数（`-Dmixin.config=…`）或加一个
`MixinConfigPlugin`。**这个不确认就往下写，后面所有战斗逻辑都是假的。**

验收：两格 `runServer` + 客户端进服 + 主面板打开 + `/pvpocket status` 有输出。

### Phase 4 — 数据与内容（1 天）

- `data/pvpocket/**` 与 `assets/pvpocket/**` 复制到 legacy 树。
- `scripts/content-manifest.tsv`：`check-content.py 1.20.1-fabric` 已经通过（正确排除了
  mace / wind_charge / spear），拿到 jar 后跑 `--verify-jar` 把 `declared` 消成 `verified`。
- `dimension_type/arena.json` 与六份结构文件原样用（见 D5）。

### Phase 5 — 工程面（1–2 天）

这一阶段没有业务代码，但决定「跑起来」和「能日常用」的差距。

1. **脚本认第二个根**：`gen-all.sh` 与 legacy 无关（legacy 不生成源码），但
   `check-run-configs.py` 要额外读 `legacy/1.20.1/settings.gradle` 才能核对 `.run/`；
   `dev-duel.sh` / `dev-clients.sh` / `check-ui.sh` 按 cell 名判定用哪个 `gradlew` 与哪个
   `versions/<cell>`（`1.20.1-*` → `legacy/1.20.1/`）；`check-logic.sh` 增加 `FORGE_CELL`。
2. **`check-*` 覆盖第二棵树**：`check-boundary.py` / `check-comments.py` / `check-lang.py` /
   `check-rules.py` 加 `--root`，本地与 CI 各跑两遍。
3. **`.run/` 补 1.20.1 两格**：5 条单跑 + 联调 + 三人联调 + 界面审计，每版本 1 条自检
   （自检条目同时带 `FABRIC_CELL` 与 `FORGE_CELL`）。
4. `runs/1.20.1-{fabric,forge}/` 已存在；`python scripts/ensure-ops.py --cell 1.20.1-forge`。
5. `dist/1.20.1-*/` 已确认落在仓库根。
6. **一致性检查**：`legacy-cells.gradle` 里的 `Dev1..Dev4` / 窗口尺寸 / 堆上限必须与主根
   `pvpocket-cells.gradle` 逐字相同。两个文件都写了一份，这是 D1 的代价，用检查兜住。

### Phase 6 — 验证与文档（1–2 天）

| 项 | 命令 |
|---|---|
| 编译与产物 | `legacy/1.20.1/gradlew buildAll` |
| 分层 | `python scripts/check-boundary.py --root legacy/1.20.1` |
| 语言键 | `python scripts/check-lang.py --root legacy/1.20.1` |
| 注释 | `python scripts/check-comments.py --root legacy/1.20.1` |
| mixin 目标 | `FABRIC_CELL=1.20.1-fabric FORGE_CELL=1.20.1-forge bash scripts/check-logic.sh` |
| 内容 | `python scripts/check-content.py 1.20.1-forge --verify-jar dist/1.20.1-forge/*.jar` |
| 界面 | `CELL=1.20.1-forge scripts/check-ui.sh` |
| 连服 | `CELL=1.20.1-forge scripts/dev-duel.sh`，跑一局：协商 → 配装 → 开打 → 结算 → 还原 |

文档：`AGENTS.md`（12 格、legacy 根的运行方式、构建 JVM 是 21 这条）、`versions/README.md`
矩阵、`legacy/README.md`（从「还没建」改成实际布局 + 为什么独立树）、`README.md` 运行要求、
`CONTRIBUTING.md` 结构树、`CHANGELOG.md`、`docs/zh|en`（若涉及版本要求，两篇同步）。

---

## 5. 风险

| 风险 | 概率 | 影响 | 缓解 |
|---|---|---|---|
| Forge dev run 里 mixin 不生效 | 中 | **高**（战斗逻辑全是 mixin） | Phase 3 开头用探针 mixin 先验，再往下写 |
| 54 个注入点在 1.20.1 目标名不同 | 高 | 中 | `MixinTargetCheck` 逐格核；`defaultRequire: 1` 会立刻崩 |
| 网络层重写引入收发错位 | 中 | 高（面板全空） | 逐 payload 对照主根的字段顺序；跑一局面板即暴露 |
| 两棵树漂移 | **必然** | 中 | D4 漂移报告 + `CHANGELOG` 记录冻结点 |
| 配装 NBT 与组件语义不完全等价 | 中 | 中 | 逐项对照 `docs/zh/02-rules.md` 的数值；面板显示与实际一致才算过 |
| 脚本假定单根 | 高 | 中 | Phase 5；先跑通再补，不阻塞 Phase 3 |
| `downloadAssets` 撞代理 | 高 | 低 | 所有 legacy 的 Gradle 调用前置 `env -u *_proxy` |

---

## 6. 与既有文档的关系

- `docs/archive/design/PvPocket-多版本移植方案.md` §6.2 提议过 `PvBuf`/`PvCodec` 的**共享**方案，
  本文的 D2 用的是同名类型但**不共享**：全面 Mojmap 之后 `FriendlyByteBuf` 直接可用，`PvBuf`
  那层抽象多余；而独立树不需要把 33 个 payload 的定义抽到公共层。
- 那份方案的 §2.4 把「1.20.1 不共享源码」列为**最后退路**。本次按决定直接采用它，
  理由是它换掉了「十格回归」这个真实风险。
- 落地后本文的结论并入 `AGENTS.md` 与 `versions/README.md`，本文留在 `archive/design` 作为
  「为什么这么选」的记录。
