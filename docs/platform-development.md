# Platform 开发架构（api 契约 ↔ loader 实现）

> 多加载器总览见 [platforms.md](platforms.md)。本文规定 **目录对称**、**命名**、**依赖** 与 **样板结构代码**。Agent 细则见 [.agents/skills/mcbot-platform-architecture/SKILL.md](../../.agents/skills/mcbot-platform-architecture/SKILL.md)。

## 1. 两层 Gradle

| 子工程 | 包根 | 谁依赖 |
| --- | --- | --- |
| `:platform:api` | `mcbot.platform.api.*` | 需要触达 MC 的**延伸模块**（`api` / `implementation`） |
| `:platform:forge` | `mcbot.forge.*` | **仅**平台装配与 MC/Forge；延伸模块 **不得** `import mcbot.forge.*` |
| `:platform:ui` | `mcbot.platform.ui` | 客户端 UI **契约**（并列于 api，非 `platform.api` 子树）；BlockUI 实现在 `mcbot.forge.ui` / `mcbot.neoforge.ui` |

`:platform:neoforge` 已有部分实现，包根为 `mcbot.neoforge.*`。Fabric 尚未建工程。新增实现沿用下方的目录对称约定。

## 2. 目录对称（硬约束）

**规则**：`platform/api` 下每个能力域包，在对应 loader 实现里必须有**同形的子目录**；实现类名 = `Forge` + api 类型名（接口）或约定后缀（见 §3）。

```text
platform/api/src/main/java/mcbot/platform/api/
  entity/
    EntityRef.java
    EntityRead.java
    EntitySnapshot.java
    EntityIdentity.java
    player/
      PlayerRef.java          # final 组合 EntityRef + 委托，无 Forge 类
      PlayerRead.java
      entitySet/
        domain/PlayerEntitySetParam.java
        PlayerEntitySets.java
    blockentity/              # 方块实体（与 EntityRef 分离，无 UUID）
      BlockEntityRef.java
      BlockEntitySnapshot.java
      BlockEntityRead.java
      entitySet/
        domain/BlockEntitySet.java
        domain/BlockEntitySetPartitionResult.java
        domain/BlockEntityEntitySetParam.java
        BlockEntityEntitySets.java
    entitySet/                # 集群视图（连通群 / group-level 分析，共享 domain）
      domain/
        EntitySet.java
        EntitySetPartitionResult.java
      motion/                 # 特殊运动形态（与 EntitySetProfile 分离）
        domain/
          EntitySetMotionKind.java
          EntitySetSpatialFootprint.java
          EntitySetMotionDescriptor.java
        constant/
          EntitySetMotionDefaults.java
        EntitySetMotionHistory.java
        EntitySetMotionAnalyzer.java
    hostile/                  # 对 PlayerRef 的动态敌意目录（非 aniruf）
      HostileEntityCatalog.java
      entitySet/
        domain/HostileEntitySetParam.java
        HostileEntitySets.java
    spatial/                  # loader 无关的实体算法（聚群、连通分量等）
      SpatialClustering.java
      EntityGroupConnectivity.java
      EntitySpatialSamples.java
      entitySet/
        domain/SpatialEntitySetParam.java
        SpatialEntitySets.java
    simulate/                 # NPC 实体 forward 运算（全局开关，非预测/队列）
      EntitySimulation.java
      domain/
        EntitySimulationParam.java   # implements BasicParam
        EntitySimulationResult.java  # implements BasicResult
      exception/
        EntitySimulationException.java
        EntitySimulationDisabledException.java
      constant/
        EntitySimulationLimits.java
      entitySet/
        domain/SimulateEntitySetParam.java
        SimulateEntitySets.java
    vision/                   # 观测者视野：锥体 / 距离 / LOS / 准心 pick
      VisionRead.java
      VisionCone.java
      domain/
        VisionQueryParam.java
        VisionQueryResult.java
        VisionPick.java
        VisionPickKind.java
        VisionEntityHit.java
  aniruf/                      # 操控体会话（与 entity/ 并列；AnirufRef 仍组合 EntityRef）
    AnirufRef.java
    AnirufSession.java
    AnirufTickBus.java              # @Deprecated
    AnirufTickListener.java         # @Deprecated
    frame/
      AnirufActionFrame.java
      AnirufActionKey.java
      AnirufActionKeys.java
      AnirufActionKeyRegistry.java
      AnirufAccessPorts.java
      AnirufAccessPortSource.java
    driver/AnirufTickDriver.java
    driver/AnirufTickDrivers.java
    driver/AnirufTickSink.java
    driver/AnirufTickSinkCollector.java
    control/AnirufControlSink.java
    control/AnirufControlResolver.java
    activity/AnirufActivitySink.java
    slice/AnirufSliceCell.java
    slice/AnirufSliceTimeline.java
    slice/AnirufSlicePlan.java
    slice/AnirufSlicePlayer.java
    slice/AnirufSlicePlayers.java
    AnirufTickScheduler.java
    AnirufScheduledTick.java
    AnirufTickHandle.java
    domain/
      AnirufTickScheduleParam.java
    entitySet/
      domain/AnirufEntitySetParam.java
      AnirufEntitySets.java
    attack/                   # 主攻击键语义：攻击实体 + 推进一步挖方块（非客户端输入）
      AnirufAttackAccess.java
      constant/AnirufAttackDefaults.java
      domain/AnirufAttackEntityParam.java
      domain/AnirufAttackEntityResult.java
      domain/AnirufBreakBlockParam.java
      domain/AnirufBreakBlockResult.java
    interact/                 # 使用键语义：方块 / 实体 / 手持物
      AnirufInteractAccess.java
      domain/AnirufUseParam.java
      domain/AnirufUseResult.java
  interact/                   # 通用行动者 use + 菜单事件（非 aniruf 特例；见 §2.1）
    EntityInteractAccess.java
    InteractEvents.java
    InteractListener.java
    domain/
      EntityUseParam.java
      EntityUseResult.java
    event/
      InteractEvent.java
      MenuOpened.java
      MenuClosed.java
      ContainerSlotsChanged.java
    motion/                   # 移动与朝向：冲刺/蹲/跳跃/本 tick 移动意图/转头/转身
      AnirufMotionAccess.java
      constant/AnirufMotionDefaults.java
      domain/AnirufLocomotionParam.java
      domain/AnirufLocomotionResult.java
      domain/AnirufJumpParam.java
      domain/AnirufJumpResult.java
      domain/AnirufLookParam.java
      domain/AnirufLookResult.java
      domain/AnirufBodyTurnParam.java
      domain/AnirufBodyTurnResult.java
    inventory/                # 背包/主副手/盔甲（非客户端槽位快捷键）
      domain/
        AnirufItemStackView.java
        AnirufInventoryOccupiedSlotView.java
      backpack/
        AnirufBackpackAccess.java
        domain/AnirufReadBackpackResult.java
        domain/AnirufSelectHotbarParam.java
        domain/AnirufSelectHotbarResult.java
      mainhand/
        AnirufMainHandAccess.java
        domain/AnirufReadMainHandResult.java
      offhand/
        AnirufOffhandAccess.java
        domain/AnirufReadOffhandResult.java
      equipment/
        AnirufEquipmentAccess.java
        domain/AnirufReadEquipmentResult.java
  block/                      # 世界方块格（block state；非方块实体、非交互动作，见 §2.1）
    BlockRef.java
    BlockRead.java
    domain/
      BlockSnapshot.java
  world/
    raycast/
      WorldRaycastRead.java
      domain/
        RaycastParam.java
        RaycastResult.java
        RaycastHitKind.java
    entities/
      WorldEntitiesRead.java
      domain/
        WorldEntitiesQueryParam.java
        WorldEntitiesQueryResult.java
        WorldEntityRefEntry.java

platform/forge/src/main/java/mcbot/forge/
  MCBot.java                  # @Mod 入口，安装日志并初始化插件及可选开发测试
  ForgePlatformEvents.java    # 生命周期 / tick，package mcbot.forge
  exception/
    ForgeException.java
  block/
    ForgeBlockRead.java
  world/
    raycast/
      ForgeWorldRaycastRead.java
    entities/
      ForgeWorldEntitiesRead.java
  aniruf/
    ForgeAnirufSession.java
    ForgeAnirufAccessPortSource.java
    ForgeAnirufActionCommit.java
    ForgeAnirufTickBus.java
    ForgeAnirufTickScheduler.java
    attack/ForgeAnirufAttackAccess.java
    interact/ForgeAnirufInteractAccess.java
  interact/
    ForgeEntityInteractAccess.java
    ForgeInteractEvents.java
    motion/ForgeAnirufMotionAccess.java
    inventory/
      ForgeAnirufItemStacks.java
      backpack/ForgeAnirufBackpackAccess.java
      mainhand/ForgeAnirufMainHandAccess.java
      offhand/ForgeAnirufOffhandAccess.java
      equipment/ForgeAnirufEquipmentAccess.java
  entity/
    ForgeEntityRefs.java      # Ref ↔ ServerPlayer/Entity（forge 专用，无 api 接口）
    ForgeEntityRead.java
    ForgePlatformContext.java # 单服装配，原生操作通过 api 端口暴露
    blockentity/
      ForgeBlockEntityRead.java
    hostile/
      ForgeHostileEntityCatalog.java
    player/
      ForgePlayerRead.java
    simulate/
      ForgeEntitySimulation.java
    vision/
      ForgeVisionRead.java
```

`ForgePlatformContext#entitySimulation()` 暴露 `EntitySimulation`（api 接口）。条件触发与「关注」队列 **不在** R0 范围，仅显式 `forward` 调用。

**禁止**：

- 在 `mcbot.forge.entity` 根下放本应属于 `player/` 的实现（例如 `ForgePlayerRead` 必须在 `entity/player/`）。
- 在 `mcbot.platform.api` 中出现 `net.minecraft.*` / loader API。
- Gradle 模块路径里再嵌套一层 `platform.forge` 包名（模块已是 `:platform:forge`）。

**术语**（[aniruf.md](aniruf.md)）：`player ⊂ entity`、`aniruf ⊂ entity`、**`player ∩ aniruf = ∅`**；api 包 **`entity/`**、**`entity/player/`** 与 **`aniruf/`**（顶层能力域，与 `entity/`、`block/`、`world/` 并列）与之一致。

### §2.1 术语：`block` / `blockentity` / `interact` / `aniruf/interact`

| api 包 | 含义 | 端口 |
| --- | --- | --- |
| **`block/`** | **世界方块格**：指定 `dimensionKey` + `Coords` 处的 **block state**（空气或非空气方块类型）。 | `BlockRead` → `BlockSnapshot`（`air`、`typeKey`） |
| **`entity/blockentity/`** | **方块实体**（箱子、熔炉等 TileEntity）：与 `EntityRef` 分离，无 UUID；可与 `block/` 共用坐标形状，快照语义不同。 | `BlockEntityRead` → `present`、`typeKey` |
| **`interact/`** | 通用 `EntityRef` 行动者的服务端 use 和菜单生命周期事件。凝视、走近等策略由[玩法层](aniruf.md)决定 | `EntityInteractAccess#use`、`InteractEvents`，Forge 从 `PlayerContainerEvent` 转发 `MenuOpened` / `MenuClosed` |
| **`aniruf/interact/`** | 操控体专用 use 端口，使用 `AnirufRef` 和 `AnirufUseParam` | `AnirufInteractAccess` |

**`entity/spatial/`**（通用实体逻辑，不是 Forge 实现）：在 loader 无关的 `EntitySnapshot` / 采样点上做聚群、连通分量等纯算法；`common/spatial` 只保留 `Vec3d` 等几何原语。延伸模块 `api :platform:api` 后直接用 `SpatialClustering`、`EntitySpatialSamples.fromSnapshot(...)`。

## 3. 命名对照

| api（契约） | forge（实现） | 说明 |
| --- | --- | --- |
| `PlayerRead` | `ForgePlayerRead` | `implements PlayerRead` |
| `EntityRead` | `ForgeEntityRead` | 任意实体读 |
| `AnirufSession` | `ForgeAnirufSession` | 绑定与 tick |
| `AnirufTickScheduler` | `ForgeAnirufTickScheduler` | bound aniruf 上的延迟/周期任务 |
| `AnirufAttackAccess` | `ForgeAnirufAttackAccess` | 左键语义：攻击实体、推进一步破坏方块 |
| `AnirufInteractAccess` | `ForgeAnirufInteractAccess` | 右键语义：`use` 方块/实体/手持物（操控体 `AnirufRef`） |
| `EntityInteractAccess` | `ForgeEntityInteractAccess` | 通用行动者 `EntityRef` 右键 `use`（无 aniruf 玩法特例） |
| `InteractEvents` | `ForgeInteractEvents` | `InteractListener` 注册；Forge 发菜单开/关事件 |
| `AnirufTickDriver` | `ForgeAnirufSession` 调用已安装的驱动 | 每 tick 向 `AnirufTickSink` 提交输入 |
| `AnirufTickSink` | `ForgeAnirufSessionTickCommit` 处理采集结果 | `control()` 收移动输入，`activity()` 收活动，`pulses()` 收脉冲 |
| `AnirufActionFrame` | `ForgeAnirufSessionTickCommit` 调用 `commitPulses` | 会话主路径只提交 LOOK、BODY_TURN、JUMP 脉冲 |
| `AnirufTickBus` | `ForgeAnirufTickBus` | **已弃用**；主 tick 不再 dispatch |
| `PlayerRef` | — | **其他玩家**；`ForgeEntityRefs.playerRef(player, boundAnirufUuid)` 排除操控体 |
| `AnirufRef` | — | **操控体**；`ForgeEntityRefs.anirufRef(ServerPlayer)`，**不**用 `PlayerRef` |
| `EntityRef` | — | api 通用实体句柄（`@Value`，`uuid`/`dimensionKey`）；`ForgeEntityRefs.entityRef(Entity)`；读 aniruf 身体用 `EntityRead` |
| `BlockRead` | `ForgeBlockRead` | 按方块坐标读 **block state**；`BlockRef` = `dimensionKey` + `Coords` |
| `BlockRef` | — | api 世界方块格句柄（与 `BlockEntityRef` 坐标形状相同，语义不同） |
| `BlockEntityRead` | `ForgeBlockEntityRead` | 按方块坐标读方块实体；`BlockEntityRef` 无 UUID |
| `HostileEntityCatalog` | `ForgeHostileEntityCatalog` | `hostileTo(PlayerRef)` 每次动态枚举敌意实体 |
| — | `ForgeEntityRefs` | 解析 `resolve` / `resolvePlayer`；仅 forge 使用 |
| `EntitySimulation` | `ForgeEntitySimulation` | 服务端线程上对单只 **活体 NPC mob** forward N tick，返回前后 `EntitySnapshot` |
| `VisionRead` | `ForgeVisionRead` | `query(VisionQueryParam)`：观测者 FOV/距离/LOS + 可选准心 `VisionPick` |
| `WorldRaycastRead` | `ForgeWorldRaycastRead` | `cast(RaycastParam)`：维度内 segment/ray，方块/实体/流体首击 |
| `WorldEntitiesRead` | `ForgeWorldEntitiesRead` | `query(WorldEntitiesQueryParam)`：维度内 AABB 实体枚举 |
| — | `ForgePlatformContext` | 持有各 `Forge*` 端口，`entities()` / `entityInteract()` / `interactEvents()` / `vision()` / `worldRaycast()` / `worldEntities()` 等返回 **api 接口** |

新增能力域示例（`world/raycast`、`world/entities`）：

```text
api:    mcbot.platform.api.world.raycast.WorldRaycastRead
forge:  mcbot.forge.world.raycast.ForgeWorldRaycastRead
api:    mcbot.platform.api.world.entities.WorldEntitiesRead
forge:  mcbot.forge.world.entities.ForgeWorldEntitiesRead
```

## 4. 结构代码（延伸模块 ↔ api ↔ forge）

### 4.1 契约（`:platform:api`）

```java
// platform/api/.../entity/player/PlayerRead.java
package mcbot.platform.api.entity.player;

import mcbot.platform.api.entity.EntitySnapshot;

public interface PlayerRead {
    EntitySnapshot read(PlayerRef player);
    boolean online(PlayerRef player);
}
```

```java
// platform/api/.../entity/EntityRef.java — @Value + @Accessors(fluent = true)，禁止 Java record
@Value
@Accessors(fluent = true)
@AllArgsConstructor
public final class EntityRef {
    @NonNull UUID uuid;
    @NonNull String dimensionKey;
}

// platform/api/.../entity/player/PlayerRef.java — 组合 EntityRef，委托 uuid / dimensionKey
@Value
@Accessors(fluent = true)
@AllArgsConstructor
public final class PlayerRef {
    @NonNull EntityRef entity;
    public UUID uuid() { return entity.uuid(); }
    public String dimensionKey() { return entity.dimensionKey(); }
}

// platform/api/.../aniruf/AnirufRef.java — 同上
```

`EntityRead.read` 接受 `EntityRef`；`PlayerRef` / `AnirufRef` 调用处传 `ref.entity()`（含操控体身体上采样）。

### 4.2 实现（`:platform:forge`，与 api 子包对称）

```java
// platform/forge/.../entity/player/ForgePlayerRead.java
package mcbot.forge.entity.player;

import mcbot.forge.entity.ForgeEntityRead;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.player.PlayerRead;
import mcbot.platform.api.entity.player.PlayerRef;
import net.minecraft.server.MinecraftServer;

public final class ForgePlayerRead implements PlayerRead {
    // ForgeEntityRead / server 注入；read 内 resolvePlayer + entities.read(player)
}
```

```java
// platform/forge/.../entity/ForgePlatformContext.java — 以下为游戏现场端口
public final class ForgePlatformContext {
    public EntityRead entities() { … }
    public BlockRead blocks() { … }
    public BlockEntityRead blockEntities() { … }
    public HostileEntityCatalog hostileEntities() { … }
    public PlayerRead players() { … }
    public AnirufSession anirufSession() { … }
    public AnirufTickBus anirufTickBus() { … }
    public AnirufTickScheduler anirufTickScheduler() { … }
    public AnirufAttackAccess anirufAttack() { … }
    public AnirufInteractAccess anirufInteract() { … }
    public AnirufMotionAccess anirufMotion() { … }
    public AnirufAccessPortSource anirufAccessPorts() { … }
    public EntitySimulation entitySimulation() { … }
    public VisionRead vision() { … }
    public WorldRaycastRead worldRaycast() { … }
}
```

### 4.3 延伸模块（通过 api 访问游戏现场）

```java
// <玩法模块>/… — 游戏现场类型来自 mcbot.platform.api.*
public final class CompanionFeature {
    private final PlayerRead players;
    private final AnirufSession aniruf;

    public CompanionFeature(PlayerRead players, AnirufSession aniruf) {
        this.players = players;
        this.aniruf = aniruf;
    }

    public void bindBody(EntityRef body, PlayerRef teammate) {
        aniruf.bind(body);
        players.read(teammate); // teammate 不得是 bound aniruf 的 UUID
    }
}
```

```gradle
// <玩法模块>/build.gradle
dependencies {
    api project(':platform:api')
}
```

### 4.4 装配（仅 forge）

```java
// platform/forge/.../ForgePlatformEvents.java
@SubscribeEvent
static void onServerStarted(ServerStartedEvent event) {
    ForgePlatformContext.install(event.getServer());
    // new CompanionFeature(ctx.players(), ctx.anirufSession()) …
}

@SubscribeEvent
static void onServerTick(TickEvent.ServerTickEvent event) {
    if (event.phase != TickEvent.Phase.END) return;
    var ctx = ForgePlatformContext.getOrNull();
    if (ctx != null) ctx.anirufSession().tick();
}
```

在 **MC 事件边界**：操控体 → `anirufRef` + `AnirufSession.bind(entityRef)`；其他玩家 → `playerRef(serverPlayer, boundAnirufUuid)`。延伸模块不解析 `ServerPlayer`。

## 5. 世界实体采样模型（`entity/`）

**坐标策略**：实体世界坐标统一为 `mcbot.common.domain.VecCoords`（`double`，经 `VecCoords.of` 四舍五入到 0.1）；方块格/网格坐标统一为 `mcbot.common.domain.Coords`（`int`）。字段用基本类型，不用 `Integer`/`Double` 包装类。`EntityPlacement.position` 为前者，`block` 与 `BlockEntityRef.block` 为后者。

任意世界实体（含玩家身体、生物、投掷物等）经 `EntityRead.read(EntityRef)` 得到 **`EntitySnapshot`**，由下列子结构组成（均为 Lombok `@Value`，禁止 Java `record`）：

| 子结构 | 字段要点 |
| --- | --- |
| `EntityIdentity` | `uuid`、`name`、`typeKey`（注册表 id，如 `minecraft:zombie`） |
| `EntityPlacement` | `@NonNull VecCoords position`、`@NonNull Coords block`（`int`/`double` 基本类型字段，无包装类）、`worldGameTime`、`ageTicks` |
| `EntityKinematics` | `@NonNull VecCoords velocity`、`onGround`、`inWater`、`inLava` |
| `EntityView` | `yaw`、`pitch`、`@NonNull VecCoords eyePosition`；`Optional` 包装的 `bodyYaw` / `headYaw`（与实体 yaw 差超过约 0.5° 才非空） |
| `EntityVitals` | `health`、`maxHealth`（仅活体） |
| `EntitySnapshot` | `ref`、`alive`、上述必填子结构 + `Optional<EntityView> view`（无意义朝向时 **`Optional.empty()`**，如掉落物、投掷物等非 `LivingEntity`）+ `Optional<EntityVitals> vitals`（非活体为空） |

`entity/spatial/EntitySpatialSamples.fromSnapshot` 使用 **`snapshot.placement().position()`**，不再在 snapshot 根上放平面 `position`。

**世界方块格**（`block/`）：`BlockRef` = `dimensionKey` + `@NonNull Coords block`；`BlockRead.read` 返回 `BlockSnapshot`（`air`、`typeKey` 为方块注册表 id，如 `minecraft:stone`）。与方块实体、实体句柄分离；详见 §2.1。

**方块实体**（`entity/blockentity/`）：`BlockEntityRef` = `dimensionKey` + `@NonNull Coords block`；`BlockEntityRead` 返回 `present` 与 `typeKey`。与 `EntityRef` **互斥**，不共用 UUID 句柄。

**敌意目录**（`entity/hostile/`）：`HostileEntityCatalog.hostileTo(PlayerRef)` 仅接受 **`PlayerRef`**（`player ∩ aniruf = ∅`），返回 `List<EntityRef>`。每次在**服务端线程**、**玩家所在维度**内按当前 AI 状态**动态重算**（无缓存）；Forge 规则：`Mob#getTarget() == player`，或 `NeutralMob#isAngryAt(player)`（狼、北极熊、蜜蜂、僵尸猪灵等）。不经过 aniruf 端口。

### 5.1 NPC 实体 forward 运算（`entity/simulate/`）

在**玩家不介入**假设下，对指定 `EntityRef` 在**服务端线程**上 forward **`tickCount`** 次（`LivingEntity#tick`，与原版 mob 路径一致），返回运算后的 **`EntitySnapshot`**（`before` / `after` / `ticksApplied`）。入参为 `domain/EntitySimulationParam`（`implements BasicParam`），结果为 `domain/EntitySimulationResult`（`implements BasicResult`）。单次 `tickCount` 上限见 `constant/EntitySimulationLimits.MAX_TICKS`（R0 为 200）。

| 项 | 行为 |
| --- | --- |
| **全局开关** | 默认 **`enabled = false`**；`enabled() == false` 时 `forward` 抛 `EntitySimulationDisabledException`。 |
| **配置** | `serverconfig/mcbot-server.toml` 可选键 **`entitySimulationEnabled = true/false`**；`ServerStarted` 时读取，缺省或解析失败为 `false`，不阻塞开服。运行时仍可用 `setEnabled` 覆盖。 |
| **支持实体** | 活体 **NPC mob**（`LivingEntity` 且非 `Player`，含非 aniruf 玩家/aniruf 操控体排斥）。 |
| **回滚** | 调用前 `saveWithoutId` + 实体 `RandomSource` 内部状态快照；`forward` 结束后 **`load` NBT 并恢复 RNG**，使该实体在 live world 中回到调用前姿态。**不**回滚：维度/世界 RNG、方块刻、其它实体、模拟过程中发出的同步包或对世界产生的副作用。调用方须占用服务端线程且保持调用短小。 |

### 5.2 实体集群（`entity/entitySet/` 与各 B 的 `entitySet/`）

**目的**：在已有 `EntitySnapshot` 采样之上，产出带 **群级摘要** 的 `EntitySet`，供战术分析、批量策略、模拟分组等使用。R0 **默认**用 `SpatialClustering` 把稠密堆叠收成少量代表群（`EntitySetBootstrap`），并用 **`EntitySetTracker`** 做有迟滞、有阻尼的跨 tick 跟踪；**不**默认全量逐 tick 重聚类。

#### `EntitySetProfile`（圆心 / 半径 / 速度倾向）

每个 `EntitySet` 携带 `@NonNull EntitySetProfile profile`（`entity/entitySet/domain/`）：

| 字段 | 含义 |
| --- | --- |
| `center` | 成员位置质心（R0 均匀权），`VecCoords.of` |
| `radius` | 成员到 `center` 的最大距离；单成员时下限 `EntitySetTrackingDefaults.MIN_RADIUS_FLOOR`（0.1） |
| `direction` | `Optional` 单位速度向量：`normalize(Σ 成员速度)`；若 ‖Σv‖ &lt; `velocityMinForDirection` 则为空 |
| `cohesion` | ‖Σv‖ / Σ‖v‖（Σ‖v‖ &gt; 0 时），否则 0；范围 [0, 1] |

观测轮廓由 `EntityClusterMetrics.compute` 从成员快照计算；tracker 输出的是 **平滑后** 的 profile。

#### Bootstrap vs Tracker

| 组件 | 有状态 | 用途 |
| --- | --- | --- |
| **`EntitySetBootstrap`** | 否 | 按维度 `EntitySpatialSamples` → `SpatialClustering.group(AdaptiveLimits)`；每个 `Point` → 一个 `EntitySet`（成员全集 + 代表 + 观测 profile） |
| **`EntitySetTracker`** | 是（每消费者一实例） | `update( EntitySetTrackingParam, snapshots )`：冷启动/孤儿再聚类走 bootstrap；平时用 `epsJoin` / `epsLeave` 迟滞赋边 + `dampingAlpha` 对 center/radius/direction/cohesion 指数平滑 |
| **`SpatialEntitySets.partition`** | 否 | 一次性：委托 `EntitySetBootstrap.bootstrap(SpatialEntitySetParam)` |

迟滞：已归属 track 的实体在距 **平滑圆心** ≤ `epsLeave` 内保持；否则尝试距 ≤ `epsJoin` 的最近 track；仍失败标为 orphan。每 `reclusterIntervalTicks`，若孤儿数 ≥ `MIN_MEMBERS_NEW_CLUSTER`，对孤儿子集再 bootstrap 并分配新 track id。

方向阻尼：`observed.direction` 存在时对单位向量 lerp 再归一化；缺失时以 `alpha * 0.5` 向零衰减旧方向（足够小则置空）。

`EntityGroupConnectivity` 仍保留于 `entity/spatial/`，供方块实体分区等 **辅助** 场景；**实体** `entitySet` 默认分区 **不** 再调用它。

#### R0 默认（`entity/entitySet/constant/EntitySetTrackingDefaults`）

| 常量 | 值 | 说明 |
| --- | --- | --- |
| `MAX_POINTS_PER_GROUP` | 6 | `SpatialClustering.AdaptiveLimits` |
| `MIN_GROUP_GAP` | 3.0 | 组间最小空隙 |
| `MIN_GROUP_GAIN` | 8.0 | 分组增益阈值 |
| `MIN_POINT_GAIN` | 2.0 | 点分裂增益阈值 |
| `EPS_JOIN` | 3.0 | 加入最近 track |
| `EPS_LEAVE` | 5.0 | 保持归属（须 &gt; `EPS_JOIN`） |
| `DAMPING_ALPHA` | 0.25 | 轮廓平滑 |
| `VELOCITY_MIN_FOR_DIRECTION` | 0.05 | 方向有效下限 |
| `RECLUSTER_INTERVAL_TICKS` | 20 | 孤儿再聚类周期 |
| `MIN_MEMBERS_NEW_CLUSTER` | 3 | 触发孤儿 bootstrap 的最少孤儿数 |

`EntitySetTrackingParam`（`implements BasicParam`）承载运行时可调副本；`SpatialEntitySetParam` 可对聚类上限做可选覆盖（未设且 `maxGap &gt; 0` 时，`maxGap` 可替代 `minGroupGap`）。

| 位置 | 类型 | 说明 |
| --- | --- | --- |
| `entity/entitySet/domain/` | `EntitySet`、`EntitySetProfile`、`EntitySetPartitionResult`、`EntitySetTrackingParam` | 群：`index`（tracker 为稳定 track id）、`members`、`memberCount`（`members.size()` 反规范化）、`representative`、`profile` |
| `entity/entitySet/motion/` | `EntitySetMotionAnalyzer`、`EntitySetMotionHistory`、`domain/*`、`constant/EntitySetMotionDefaults` | 特殊运动分析（**不**写入 `EntitySet` / `EntitySetProfile`）；见 §5.3 |
| `entity/entitySet/` | `EntityClusterMetrics`、`EntitySetBootstrap`、`EntitySetTracker` | 轮廓度量、无状态聚类、有状态跟踪 |
| `entity/spatial/entitySet/` | `SpatialEntitySets.partition` | 委托 bootstrap |
| `entity/hostile/entitySet/` | `HostileEntitySets` | `hostileTo` → `EntityRead` → `SpatialEntitySets` |
| `entity/player/entitySet/` | `PlayerEntitySets` | 在线玩家快照 → spatial |
| `aniruf/entitySet/` | `AnirufEntitySets` | 操控体快照 → spatial |
| `entity/blockentity/entitySet/` | `BlockEntityEntitySets` | 仍用 `BlockEntitySet` + **连通分量**（`EntityGroupConnectivity`）；**未来**可引入 `BlockEntitySetProfile` 与实体侧对齐 |
| `entity/simulate/entitySet/` | `SimulateEntitySets` | R0 每候选单例成组；中性 `profile` 占位（原点在 0，半径 0）；有快照时应优先 `EntitySetTracker` |

**Forge**：上述 builder/tracker 均为 **纯 api**，R0 **无需** 新增 `Forge*` 镜像类（`EntitySetTracker` 由消费方 `new`，非 forge 单例）。

### 5.3 Special motion analysis（`entity/entitySet/motion/`）

**目的**：在已有 `EntitySet` / `EntitySetProfile` 之外，单独识别 **循环、往复、方块格束缚、成员航向分歧** 等特殊运动形态。R0 **不**把 motion 字段塞进 `EntitySet` 或 `EntitySetProfile`；消费方在 `EntitySetTracker.update` 或 `EntitySetBootstrap` 之后自行调用分析器。

| 类型 / 组件 | 说明 |
| --- | --- |
| `EntitySetMotionKind` | `NONE`、`CYCLIC`、`OSCILLATING`、`CONFINED_SINGLE_BLOCK`、`CONFINED_MULTI_BLOCK`、`HETEROGENEOUS_HEADING`（`EnumSet` 可组合） |
| `EntitySetSpatialFootprint` | 当前成员 `placement().block()` 去重后的方块列表与数量 |
| `EntitySetMotionDescriptor` | `implements BasicResult`：`kinds`、`footprint`、`headingDispersion` [0,1]、`dominantAxis`（`X`/`Y`/`Z`/`NONE`）、`notes`（循环/往复时提示 `profile.direction` 可能误导） |
| `EntitySetMotionHistory` | 每消费方一实例；按 **track id**（`EntitySet.index`）维护最近 `HISTORY_WINDOW_TICKS` 个 **观测质心** 环形缓冲 |
| `EntitySetMotionAnalyzer.describe` | 入参：成员快照列表、`trackId`、`EntitySetMotionHistory`、可选 `EntitySetProfile`；每次调用 **追加质心** 并返回描述符 |

**R0 启发式（阈值见 `constant/EntitySetMotionDefaults`）**：

| 形态 | 条件 |
| --- | --- |
| **束缚方块** | 仅当前快照：全体（或少数）固定 `Coords` 方块；单格 → `CONFINED_SINGLE_BLOCK`，去重格数 ≤ `MAX_BLOCKS_CONFINED_MULTI` → `CONFINED_MULTI_BLOCK` |
| **航向分歧** | 成员速度单位向量圆形离散度 ≥ `HEADING_DISPERSION_THRESHOLD`（近零速成员跳过）→ `HETEROGENEOUS_HEADING` |
| **循环** | 历史质心路径弧长 / 净位移 ≥ `PATH_TO_NET_RATIO_CYCLIC_MIN`；历史样本 &lt; `MIN_HISTORY_SAMPLES` 时 **不判定** |
| **往复** | 历史样本足够时：质心方差沿主轴占比 ≥ `OSCILLATION_VARIANCE_DOMINANCE_MIN`，且主轴上质心增量符号翻转次数 ≥ `OSCILLATION_VELOCITY_SIGN_FLIP_MIN` → `OSCILLATING` |

**集成（R0 仅文档）**：在服务端采样线程、`tracker.update(...)` 或冷启动分区之后，对每个 `EntitySet` 用**同一批**成员快照调用 `EntitySetMotionAnalyzer.describe(members, set.index(), motionHistory, Optional.of(set.profile()))`。**不要**在 R0 接入 Forge tick 或修改 tracker 返回值；战术/策略层按需读取 `EntitySetMotionDescriptor`。

## 6. 平台依赖方向

```text
延伸模块  →  platform/api  →  common
platform/forge  →  platform/api  +  MC + Forge + 装配所需的产品模块
延伸模块  ⊬  platform/forge
```

## 7. 日常命令

```bash
cd mod
JAVA_HOME=<jdk17> ./gradlew :platform:api:compileJava :platform:forge:compileJava
```

## 7.1 Mcbot 文件日志

`:log` 在 Forge 构造期安装 `McbotLogging`（见 [logging.md](logging.md)）：默认 `logs/mcbot/mcbot.log`，可用 `-Dmcbot.log.directory=…` 覆盖目录；不替换 `latest.log`。

## 8. 检查清单（PR / 子任务）

- [ ] 新增 api 接口时，是否在 **同路径形** 的 `mcbot.forge.<域>/` 下添加 `Forge*` 实现？
- [ ] 玩法侧是否只经中性端口访问游戏？加载器装配代码可以连接产品实例，选点、恢复和完成判断按[职责边界](module-boundaries.md)留在所属能力。
- [ ] 原生操作的线程、绑定和失效条件是否有检查？调用方能否区分原生拒绝、已提交与实际完成？
- [ ] 延伸模块 diff 是否无 `mcbot.forge`、`net.minecraft`、`net.minecraftforge`？
- [ ] `PlayerRead` / `EntityRead` 等是否在 **server tick 线程**调用（与 `ForgePlatformEvents` 一致）？