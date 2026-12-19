# 游戏实体：entity / player / aniruf

这里说的是 **Minecraft 世界里的对象**，不是 Java bean，也不是 `domain` 里的 `*Param`。

## 三层关系（API 互斥）

在 MC 物理上，操控体仍是「一名玩家实体」；在 **platform 契约**里 **`player` 与 `aniruf` 不交叠**：

```text
entity   任意实体（生物、掉落物、盔甲架、玩家…）
  ├── player   其他玩家（服务器上除当前操控体以外的玩家）
  └── aniruf   当前由 mcbot 操控的那一个实体（伙伴 / bot 身体）
```

| 术语 | 含义 |
| --- | --- |
| **entity** | 世界里 **任意** 实体。 |
| **player** | **entity** 的子集：**其他玩家**（不含当前 bound 的 aniruf）。 |
| **aniruf** | **entity** 的子集：**正在操控** 的那一个身体；**不是** `PlayerRef`。 |

约定：**player ⊂ entity**，**aniruf ⊂ entity**，**player ∩ aniruf = ∅**（绑定期间，操控体 UUID 不得再当作 `PlayerRef` 使用）。

产品里可以仍用口语「伙伴」「bot」；文档与 **platform 契约** 用 **aniruf** 专指操控体。

**Java 包（platform 能力域）**：操控体会话类型在 **`mcbot.platform.api.aniruf`**（与 `mcbot.platform.api.entity`、`block`、`world` **并列**）；Forge 对称实现在 **`mcbot.forge.aniruf`**。`AnirufRef` 仍 **组合** `mcbot.platform.api.entity.EntityRef`，通用身体上采样仍走 `EntityRead`。

## `platform/api` 里怎么用这些词

| 范围 | 典型 API 语义 |
| --- | --- |
| **entity** | 通用读口（`EntityRef` / `EntityRead`）；**含** aniruf 身体上采样。 |
| **player** | **其他玩家**（`PlayerRef` / `PlayerRead`）；禁止把 bound aniruf 包装成 `PlayerRef`。 |
| **aniruf** | 操控句柄与会话（`AnirufRef` / `AnirufSession` / `AnirufTickDriver` / `AnirufTickScheduler`）；`AnirufRef` 组合 `EntityRef`，**不是** `PlayerRef`。 |

**会话 tick** 按以下顺序执行。

1. `AnirufTickScheduler` 触发到期回调。
2. 当前 `AnirufTickDriver` 向 `AnirufTickSink` 提交输入，默认驱动不写入。`control()` 接收移动轴、冲刺和潜行，`activity()` 接收挖掘、使用和近战等持续活动，`pulses()` 接收 LOOK、BODY_TURN 和 JUMP。
3. `ForgeAnirufSessionTickCommit` 调用 `AnirufControlResolver` 取得 `AnirufControlState`，暂存给操控体，在 `doTick()` 前写入原版移动轴。接着接收活动请求、补充姿态、调用 `commitPulses`，最后推进当刻活动。

补充姿态时，`AnirufSessionPulseEnrichment` 委托 `an-motion` 的 `MotionSessionPulseEnrichment`。挖掘时视角以 `GazeProfile.SOCIAL` 转向方块中心。移动时头部和身体以 `GazeProfile.SOFT` 转向移动航向，俯仰角向水平回收。身体从 `EntityView.bodyYaw()` 起算，偏差过大时立即对齐。挖掘和移动同时发生时，视角跟随挖掘，身体仍随移动。视角和转身通过 `MotionActuation.applyLook` 和 `applyBodyTurn` 写入。

新动作使用上述 sink。旧的全帧 `commit` 与 LOCOMOTION、ATTACK_ENTITY、BREAK_BLOCK、USE 帧键仅留作兼容。扩展脉冲键使用 `AnirufActionKeyRegistry.register`。

**行为切片（slice）**：用 `AnirufSliceTimeline` 按 **local slice tick**（从 driver 接管后的第 0 刻起算）编排 `AnirufSliceCell`；`freeze()` 得 `AnirufSlicePlan`，`AnirufSlicePlayers.play(plan)` 得到实现 `AnirufTickDriver` 的播放器，`isFinished()` 在越过 plan 末端后返回 true。玩法模块扩展 `AnirufSliceCell` 即可，**不**用 TickBus 编排主 tick。

**dev 测试**分三层：

| 层 | 内容 | 命令 |
| --- | --- | --- |
| **A. 单元 / 流程** | platform / aniruf / an-motion / console MCP 绑定与 relay（**无需** `runClient`） | `cd mod && ./gradlew :platform:api:test :aniruf:test :an-motion:test :platform:console:test` |
| **B. 世界实例 dev 冒烟** | 对接**运行中** Forge 开发客户端：轮询 `run/client/mcbot-mcp.json` 与 loopback `/mcp/status`，经 MCP `run_command` 执行 `say mcbot-dev-smoke` | 仓库根目录：`./scripts/dev-minecraft-smoke.sh`（设置 `MCBOT_DEV_SMOKE=1` 后跑对应 pytest） |
| **C. Java dev 世界控制测** | 拉起 `runClient`，在集成服内经 `AnirufTickDriver` + `MotionActuation` 驱动伙伴移动与 dig activity，走 session tick、movement bridge、`ForgeAnirufEmbodimentPhysicsTick`；结果写入 `run/client/logs/aniruf-dev-world-control.result`；**默认不关服**（便于看日志与过程） | 观察模式（推荐）：仓库根 `./scripts/dev-aniruf-world-control-test.sh` 或 `cd mod && ./gradlew devWorldControlTest`；仅开客户端：`cd mod && ./gradlew :platform:forge:runClientDevControlTest` |

**C 层 JVM / Gradle**：

- 系统属性 **`-Dmcbot.devWorldControlTest=true`**（由 Gradle run **`clientDevControlTest`** 注入；无此属性时 harness **不注册**，零开销）。
- **观察模式 vs CI 模式**（`-Dmcbot.devWorldControlTest.autoHalt`）：
  - **观察模式（默认）**：harness 写出 `PASS` / `FAIL:<reason>` 后 **不** 调用 `server.halt`；集成服与客户端保持运行，日志中检索 `Aniruf dev-world control PASS` / `FAIL`。
  - **CI 模式**：Gradle **`-Pmcbot.devWorldControlTest.autoHalt=true`**（向 run 注入 `mcbot.devWorldControlTest.autoHalt=true`）；harness 写结果后在客户端线程 **`Minecraft.stop()`** 退出整个 MC 进程（勿仅 `server.halt`，否则会卡在「连接已丢失」），Gradle `devWorldControlTest` 再 `waitFor()` 子进程。
- **模板存档**（纳入 git）：`platform/forge/dev-world-template/mcbot-dev-control/`。存档**目录名**与 `level.dat` 内 **`LevelName`** 均为 ASCII **`mcbot-dev-control`**（勿提交从「新的世界」等旧档克隆且未改 `LevelName` 的模板）。跑测前 **`syncDevControlTestWorld`** 覆盖同步到 `run/client/saves/mcbot-dev-control/`（**无需**本机事先建好中文名世界）。模板可为超平坦 + 无预置 `region/`（首次进档再生成区块）；**确定性跑道**在集成服启动后由 **`DevWorldControlArenaSetup`** 用控制台 `/fill` 等命令铺设（常量见 **`DevWorldControlArenaLayout`**），harness 在 arena 成功且伙伴 + 主玩家就绪前 **不会** 进入 locomotion。重生成模板：`./scripts/generate-dev-control-world-template.sh`（详见 `dev-world-template/README.md`）。run **`clientDevControlTest`** 与 **`client`** 共用工作目录 `run/client/`（勿用 `run/clientDevControlTest/`，否则 quickPlay 找不到同步存档）。
- 存档名：**`-PmcbotDevWorld=<存档名>`**；未指定时 Forge `client` / `clientDevControlTest` 默认 **`mcbot-dev-control`** 并用 `--quickPlaySingleplayer` 进档。
- 任务 **`devWorldControlTest`**：`syncDevControlTestWorld`（及 `syncFurinaYsmConfigClient`）→ **子进程** `runClientDevControlTest` → **轮询** `aniruf-dev-world-control.result`（超时约 **20 分钟**）。默认 **不** `autoHalt`：Gradle 根据 result 判成败后结束，**Minecraft 可仍在跑**；失败时 build 报错并保留 `FAIL:<reason>` 行。
- 仅本地观察、不需 Gradle 判定时：直接 **`./gradlew :platform:forge:runClientDevControlTest`**（同样默认不关服）；可显式 **`-Dmcbot.devWorldControlTest.autoHalt=false`** 覆盖任何误注入。
- **Harness 阶段**（`AnirufDevWorldControlHarness`）：`WARMUP`（120 server ticks + arena）→ **`LOCOMOTION_OUT`**（朝向 **`COMPANION_YAW`**（-90°，+X），`forward=+1` 冲刺 60 tick）→ **`LOCOMOTION_RETURN`**（先经 `an-motion` **`applyLook` / `applyBodyTurn`** 折向 **`COMPANION_RETURN_YAW`**（+90°，-X），约 6 tick；再 **`forward=+1`** 沿跑道退回 60 tick，**禁止**不转身 `forward=-1`）→ **`DIG`**（20 tick）→ `PASS` / `FAIL`。每段校验 `dx` 方向与 **`|dz| < 1.0`**（相对本段起点）；偏离跑道写 `FAIL:off_runway_*`。日志可 `grep`：`locomotion out ok`、`locomotion return ok`、`Aniruf dev-world control PASS`。
- **YSM 开/关对比（观察模式）**：默认 dev 跑测经 `syncFurinaYsmConfigClient`  bundled 芙宁娜模型，且本机存在 OpenYSM dev JAR 时会加载 **`yes_steve_model.mixins.json`**。**YSM 开**：直接 `./scripts/dev-aniruf-world-control-test.sh` 或 `cd mod && ./gradlew devWorldControlTest`，进档后看伙伴往复跑与 dig。**YSM 关**：在 Mods 列表禁用 **Yes Steve Model** 后重启客户端再跑同一命令；或未放置 OpenYSM dev JAR 时客户端本就不会注入 YSM mixin——对比 `latest.log` 里 shuttle 阶段位移与动画差异即可。CI 仍用 **`-Pmcbot.devWorldControlTest.autoHalt=true`**。
- 模板维护约定见 `platform/forge/dev-world-template/README.md`。
- JUnit **`AnirufDevWorldControlTest`** 默认 `@Ignore`，日常 `./gradlew test` 不启 MC；离线回归可设 **`MCBOT_DEV_WORLD_JAVA_TEST=1`** 并断言已有 result 文件为 `PASS`。

日常 `./gradlew test` **不**拉起 MC；C 层 dev-world 控制见上文 **`devWorldControlTest`** / `./scripts/dev-aniruf-world-control-test.sh`。可选 **`MCBOT_DEV_SMOKE=1`** 走端到端冒烟；**`MCBOT_DEV_SMOKE_TIMEOUT_SEC`** 拉长 Gradle + 进世界等待（默认 1200s）。

`AnirufTickBus` / `AnirufTickListener` **已弃用**，不再从 Forge 主 tick 路径 dispatch；仍保留类型与 `ForgeAnirufTickBus` 实现以便过渡。

`aniruf` 封装当前操控体和玩家相关操作。Hook 与 Behavior 可以在同一 tick 提交任务和动作意图，`task` 管任务生命周期与资源互斥，`an-motion` 协调当帧动作，平台执行原生操作。运行中的任务仍可能在本 tick 失去某个动作槽。各层接线进度见[任务调度](task-scheduling.md)。

### 主副手动作端口

在 **`aniruf/attack/`**、**`aniruf/interact/`** 与 **`aniruf/motion/`** 下，platform 暴露服务端「一次逻辑动作」，对应原版默认键位语义（**仅文档说明**，非客户端输入层）：

| 子包 | 默认键位（javadoc） | 语义 |
| --- | --- | --- |
| **`aniruf/attack/`** | **左键** | 攻击实体（`attackEntity`）、对方块推进一步破坏（`breakBlock`；生存需多次调用直至 `destroyed`；中途停止须 `abortBlockDig` 清裂纹） |
| **`aniruf/interact/`** | **右键** | 使用方块 / 交互实体 / 空手使用手持物（`use`） |
| **`aniruf/motion/`** | **WASD / 冲刺 / 蹲 / 空格 / 视角** | 冲刺、跳跃、蹲下、本 tick 移动意图（`applyLocomotion`）、转头（`look`）、转身（`turnBody`） |

Forge 对称实现：`ForgeAnirufAttackAccess`、`ForgeAnirufInteractAccess`、`ForgeAnirufMotionAccess`；经 `ForgePlatformContext#anirufAttack()` / `#anirufInteract()` / `#anirufMotion()` 取得。须在服务端线程，且 `AnirufRef` 与当前 `AnirufSession` 绑定体一致。

`EntityInteractAccess` 为通用 `EntityRef` 提供服务端 use，`AnirufInteractAccess` 接收操控体句柄。两者都提供原生操作，是否需要先凝视、转身或走近由玩法决定。

### 交互策略（玩法层）

`aniruf/interact` 已有两个方向的包装。

- **伙伴使用方块**。`AnirufGazeThenUse.gazeThenUseBlock` 先检查当前准心射线在给定距离内是否命中目标。未命中时返回 `used=false`，没有自动走近或重试。命中时直接调用视角和使用端口。`used` 表示已调用 use，原生结果要另看 `AnirufUseResult`。这个辅助方法本身没有接入任务队列和动作调度器。
- **玩家查看伙伴**。`AnirufMenuInteraction` 处理查看、配置权限和打开菜单的条件。通用菜单事件可经 `InteractEvents` 订阅，Forge 从 `PlayerContainerEvent` 转发 `MenuOpened` 和 `MenuClosed`。

旧交互构想文档已归档（见 git 历史），仅供理解历史问题；新增能力按本次目标定义完成条件。

### 背包与装备（inventory）

`platform/api` 在 **`aniruf/inventory/`** 下按子域拆分四个 **Access** 端口（loader 无关、`AnirufRef`、共享 `AnirufItemStackView` / `AnirufInventoryOccupiedSlotView`）：

| 子包 | Access | 最小职责 |
| --- | --- | --- |
| **`inventory/backpack/`** | `AnirufBackpackAccess` | `readBackpack`（主栏+快捷栏占用格、`selectedHotbarIndex`、`capacity`）、`selectHotbarSlot` |
| **`inventory/mainhand/`** | `AnirufMainHandAccess` | `readMainHand`（当前主手 stack + 对应快捷栏索引） |
| **`inventory/offhand/`** | `AnirufOffhandAccess` | `readOffhand` |
| **`inventory/equipment/`** | `AnirufEquipmentAccess` | `readEquipment`（head/chest/legs/feet，空槽为 null） |

Forge 对称实现：`ForgeAnirufBackpackAccess`、`ForgeAnirufMainHandAccess`、`ForgeAnirufOffhandAccess`、`ForgeAnirufEquipmentAccess`；经 `ForgePlatformContext#anirufBackpack()`、`#anirufMainHand()`、`#anirufOffhand()`、`#anirufEquipment()` 取得。须在服务端线程，且 `AnirufRef` 与当前绑定体一致（非客户端快捷键层）。

玩法模块 **`aniruf`** 按四个 **B** 薄封装查询（委托上述 Access，不重复 api 视图结构）：

| B | 典型类 |
| --- | --- |
| `aniruf/backpack/` | `AnirufBackpackQueries`（`countItem`、`occupiedSlots`） |
| `aniruf/mainhand/` | `AnirufMainHandQueries`（`isEmpty`、`isLikelyDiggingTool`） |
| `aniruf/offhand/` | `AnirufOffhandQueries` |
| `aniruf/equipment/` | `AnirufEquipmentQueries`（`isFullyArmored`） |

### Ref 组合（非继承）

`EntityRef` 为通用实体句柄（`uuid`、`dimensionKey`）。`PlayerRef` 与 `AnirufRef` 均为 **final** 类型，内含 `@NonNull EntityRef entity`，并通过 `uuid()` / `dimensionKey()` 委托。需要通用实体读口时传 `ref.entity()` 给 `EntityRead.read(EntityRef)`（Forge 的 `PlayerRead.read` 亦委托 `EntityRead`）。

方块实体（`entity/blockentity/`，坐标句柄、无 UUID）与敌意目录（`HostileEntityCatalog.hostileTo(PlayerRef)`）与上述 Ref 树**并列**，详见 [platform-development.md §5](platform-development.md#5-世界实体采样模型entity)。

Java 骨架：`EntityRef` / `EntityRead`；子类句柄 `PlayerRef` / `PlayerRead` 与 `AnirufRef` / `AnirufSession` / `AnirufTickDriver` / `AnirufActionFrame` / `AnirufSlicePlan` / `AnirufTickScheduler`。

绑身体：`AnirufSession.bind(EntityRef)`。Forge 在造句柄时：操控体 → `ForgeEntityRefs.anirufRef`；其他人 → `ForgeEntityRefs.playerRef(..., boundAnirufUuid)`。

### Embodiment（身体存在）与 Session（操控绑定）

| 契约 | 职责 |
| --- | --- |
| **`AnirufEmbodiment`**（`platform/api/aniruf/embodiment`） | 伙伴 **ServerPlayer** 的创建/解析/拆除：`resolvedBody()` 只查在线实体；`ensurePresent(AnirufEmbodimentParam)` 在服务端线程造人或返回已有身体；若在线身体已死亡/濒死或仍残留倒地姿态（`deathTime`、非 `STANDING`），Forge 会在返回前复活或重置状态，以便读档后无需新档即可恢复。`respawn()` 在伙伴死亡/濒死时在服务端线程执行平台复活（Forge 为 `PlayerList#respawn`）；`release()` 在关服时卸下玩家并释放连接。**不**调用 `bind`。复活成功后若实体实例可能变化，调用方应再执行 `AnirufSession#bind(body)`。 |
| **`AnirufSession`** | 将已存在的身体标为当前 **aniruf** 操控体并驱动 tick；`clear()` 只清会话状态，不负责从世界移除实体。 |

推荐顺序：`ensurePresent` → 成功则 `AnirufSession#bind(entityRef)` → 运行期 tick；关服时 `AnirufEmbodiment#release()` 与 `AnirufSession#clear()`（Forge 在 `ForgePlatformContext#shutdown` 一并执行）。

Forge `ensurePresent`：若 `world/playerdata/<profileUuid>.dat` 已存在则 `placeNewPlayer` 按原版恢复位置与维度；**仅**无存档（首次进服/新世界）且另有玩家在线时，才在锚点玩家旁生成。

稳定档案 UUID / 显示名：`AnirufEmbodimentIdentity`（`a17a09cf-7fe6-4759-bbd0-f197433e1f24` / **`Aniruf`**；历史 profile 名 `MCBot`）。Forge 在 `ServerStarted` 安装 `ForgePlatformContext` 后默认执行 embodiment + bind；伙伴死亡后 `ForgeAnirufEmbodimentLifecycle` 自动 `respawn` 并重新 `bind`；设 JVM **`-Dmcbot.anirufEmbodiment=false`** 可跳过自动绑定。

无真实客户端的伙伴 **ServerPlayer** 不会走真实客户端移动包；原版 `ServerPlayer.tick()` / Forge `PlayerTickEvent` 在服务端对该实体通常 **不触发**（物理在 `ServerGamePacketListenerImpl#tick()` → `doTick()` 路径）。Forge 在 **`ServerTickEvent` END**（连接 tick 之后，`ForgePlatformEvents` 调 `ForgeAnirufEmbodimentPhysicsTick#onServerTickEnd`）对 `EMBODIMENT_UUID` 补服务端物理：记录 tick 起始位置 → `ForgeEmbodimentConnection#applyKnockback` 击退 → `ServerPlayer#doTick()`（存活且非旁观者）→ `ServerGamePacketListenerImpl#resetPosition()` 同步 `firstGood*`，避免下一连接 tick 把位移打回 → `doCheckFallDamage` 与 `chunkSource.move` 更新区块跟踪。

## `mcbot.common.aniruf`（Java 包，另一层含义）

与 **Minecraft 业务方法** 的入参/出参结构有关，和上面的 **游戏术语 aniruf** 同名但分工不同：

- **`AnirufParam` / `AnirufResult`**：操控体相关操作的入参与返回值基类。
- 具体字段在各 `<A>/<B>/domain/*Param`、`*Result`；本包只有 `timestamp` 等标记，无玩法字段。

多数玩法载荷描述的是 **aniruf 会话上下文中** 的动作，但类型基类名保留 **Aniruf**，不表示「只有 aniruf 实体才能用 JSON 绑定」。

## 类型层次（domain / Basic）

```text
BasicParam
  BasicResult
AnirufParam extends BasicParam (abstract @Data bean; shared timestamp)
  <B>/domain/*Param extends AnirufParam
  AnirufResult extends AnirufParam implements BasicResult
    <B>/domain/*Result extends AnirufResult
```

| Layer | Responsibility |
| --- | --- |
| `BasicParam` | Root marker; types are Lombok beans like `McpClientInfo`. |
| `BasicResult` | `extends BasicParam`; views/outcomes such as `McpStatusView`. |
| `AnirufParam` | MC inputs — `<B>/domain/*Param extends AnirufParam`. |
| `AnirufResult` | Gameplay `<B>/domain/*Result extends AnirufResult`. |

## When to use which base (internal APIs)

除 **MCP HTTP 工具入口**（`@McpTool`）外，内部方法应用 `<A>/<B>/domain/` 独立类型：

| Payload | Input | Output |
| --- | --- | --- |
| MC / gameplay / companion / world | `*Param extends AnirufParam` | `*Result extends AnirufResult` |
| Non-gameplay (protocol views, codecs) | `implements BasicParam` | `implements BasicResult` |

见 [module-structure.md §2.1](module-structure.md)。
