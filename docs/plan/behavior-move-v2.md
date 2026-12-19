# `move_to` 解耦、倾向寻路与连续步态实施计划

以 `main-refactor` 的 `0bd45357a` 为分析基线。前序伙伴移动实施计划（P0 至 P4，见 git 历史）已完成诊断回执、目标解析、`walk` 工具切换与同高直角切弯；当前 `move_to` 在长途推进、斜向路线、复杂地形连续步态及跨模块边界上仍存在明显短板。本计划定稿问题根因、模块归位边界、`RoutePreferenceParam` 评分契约、去格心连续运动算法及分阶段派工卡（W1a、W1b、W2、W3），作为后续工作子代理的直接执行依据。

---

## 1. 背景与现状根因诊断

基于 `main-refactor` @ `0bd45357a` 的生产代码追踪，现状问题归结为三类：

### 1.1 分段起停顿挫

1. **长途分段中继（Relay）强制刹停与空帧等待**
   - 单次地形采样半径上限 `NavigationLimits.MAX_RADIUS = 16`（`an-navigation/src/main/java/mcbot/aniruf/navigation/constant/NavigationLimits.java`），`RouteQuery.walkingLeg`（`an-navigation/src/main/java/mcbot/aniruf/navigation/route/RouteQuery.java`）按 `radius - 1` 投射单段中继锚点，每段有效推进仅约 14 至 15 格。
   - `MoveRun.tick`（`an-behavior/src/main/java/mcbot/aniruf/behavior/move/MoveRun.java`）将每段 relay 末端等同于最终终点处理：剩余距离 `< 0.55` 格即提前衰减推力，进入 `ARRIVAL_RADIUS (0.15)` 后强制制动，等待水平速度满足 `settled (v < 0.015)` 且惯性滑行 `coast` 落入容差；完全停死后才调用 `resetRoute()` 发起下一段 `RouteQuery`，并在 `AnirufQueryQueue`（`aniruf/src/main/java/mcbot/aniruf/query/AnirufQueryQueue.java`）分片采样与后台寻路返回前原地空帧等待。
2. **单段内过弯、限速与台阶转头阻塞**
   - `MoveSegment.groundWalk`（`an-behavior/src/main/java/mcbot/aniruf/behavior/move/MoveSegment.java`）对所有中间段一律按 `remaining / MOVE_GROUND_BRAKE_DISTANCE (0.55)` 削减推力（早于过弯交接半径 `CORNER_ENTRY_RADIUS = 0.38`），且一旦实测速度 `> MAX_MOVE_GROUND_SPEED (0.24)` 立即整帧断油刹车。
   - `MoveSegment.canCarry` 仅放行同高 `WALK -> WALK`，并调用 `MoveTerrain.groundSweep`（`an-behavior/src/main/java/mcbot/aniruf/behavior/move/MoveTerrain.java`）以起止包围盒的轴对齐外包矩形（AABB）判碰撞；斜切内弯时极易误触弯内墙角 AABB，退化为 `preciseCorner` 停死过弯。
   - `MoveSegment.needsTurn` 在 `gaze != null`（`GazeProfile.SOCIAL`）时将航向对准容差收紧至 `Math.max(0.001, Math.ulp(view.yaw()))`，导致 `STEP_UP`、`JUMP`、`PARKOUR` 必须原地停步，死等缓动转头收敛到 `0.001°`。

### 1.2 路线偏向格心折线、步态僵硬

1. **格心建图与 8 邻域折线偏置**
   - `SurfaceGrid.centres`（`an-navigation/src/main/java/mcbot/aniruf/navigation/surface/SurfaceGrid.java`）除精确起终点外仅在 `(x + 0.5, box.maxY(), z + 0.5)` 生成节点；`Search`（`an-navigation/src/main/java/mcbot/aniruf/navigation/common/Search.java`）执行 8 邻域标准 A*，在非 0°/45° 航向上必然产出“轴向 + 45°”折线。`RouteQuery.walkingLeg` 中继锚点与 `Search.firstLanding` 探索落点同样锁死格心。
2. **贪心简化受阻于拐角与高差**
   - `RouteQuery.simplify` 采用贪心前向合并：绕墙角拐点只能留在格心 `(x + 0.5, z + 0.5)`，且遇到 `STEP_UP`、`STEP_DOWN` 或前缀包含 `BRIDGE`、`PILLAR` 时即刻打断拉直。
3. **单段死盯转向与全程禁跑**
   - 执行层 `MoveSegment.steer` 移动向量死盯当前单段终点、视线死锁 `step.to - step.from`、横向偏离卡死 `MAX_DEVIATION = 0.4`，未接入 `an-motion` 已具备的 `RouteSteering`（`an-motion/src/main/java/mcbot/aniruf/motion/steer/RouteSteering.java`）。
   - `platform/api` 的 `AnirufControlState.worldWalk`（`platform/api/src/main/java/mcbot/platform/api/aniruf/control/AnirufControlState.java`）硬编码 `sprint = false`，导致普通 `move_to` 全程无法切入疾跑。

### 1.3 `an-behavior` 越界耦合

- `MoveAccess`（`an-behavior/src/main/java/mcbot/aniruf/behavior/move/domain/MoveAccess.java`）直接持有 `EntityDetailRead`、`BlockRead`、`WorldCollisionRead`、`AnirufBackpackAccess`、`PlayerRead` 五个底层平台端口。
- `MoveResources`、`MoveTerrain`、`MoveSegment`、`MoveGoal`、`WalkTargets` 与 `LookTarget` 内混杂操控体姿态与背包原语、重复维护的地形净空/危险方块判定、在线玩家包围盒读取及观察引用现场重验；同时 `mcbot.aniruf.behavior.look.LookTarget` 跨 B 反向引用 `mcbot.aniruf.behavior.move.WalkTargets`。

---

## 2. 概念分层：原子步态与复合目标编排

移动体系按职责拆分为三层，消除双轨入口与隐式状态切换：

| 层级 | 入口 / 单元 | 语义与边界 |
| --- | --- | --- |
| **公开原子直行** | `walk(angle, distance)`（`WalkRun`） | 保持既有原子契约：无寻路、不改地形、锁定受理时世界航向谨慎短距慢走（`WALK` 步态、`0.1` 至 `4` 格、保留自由视角、遇阻或遇险即停、走满回 `COMPLETED`）。 |
| **内部步态与跨越单元** | Locomotion Step + 跨越动作 | 连续地面步态驱动支持 `SNEAK`、`WALK`、`SPRINT` 三档；专项跨越动作单元包含 `jump`、`sprintJump`、`parkour`、`construct`（`BRIDGE` / `PILLAR`）。 |
| **复合目标编排** | `moveTo`（`MoveRun`） | 面向目的地 `To`（精确 `x/y/z`、`reference_id`、`sender`、`explore`、`direction + distance`），结合倾向分数规划混合路线，连续串联走、跑（`SPRINT`）、冲刺跳、台阶/上跳、落差、跑酷与搭块，统筹滚动中继预规划、受阻等待与有限重规划。 |

- **收敛 `BehaviorRuntime.move(MoveParam)`**：取消 `MoveRun(boolean publicRequest)` 双轨隐式分支。内部调用或离线测试需要显式指定 `RoutePolicy` 或抢占标志 `preempt` 时，统一收敛到 `BehaviorRuntime.moveTo` 的内部策略重载或扩展业务参数入口，由同一条编排链路承载。

---

## 3. 职责下沉与模块归位边界

各模块严格遵守单向工程依赖链，禁止新增反向依赖，且禁止把 `aniruf` 膨胀为包揽导航或行为状态机的“万能 Body”：

```text
:common  ←  :platform:api  ←  :an-motion  ←  :aniruf  ←  :an-navigation / :an-perception  ←  :an-behavior
```

### 3.1 下沉 `aniruf`（操控体与现场交互原语）

1. **`aniruf/posture/`**
   - 提供操控体快照身份匹配（替代 `WalkTargets.matches`，解除 `behavior.look -> behavior.move` 跨 B 引用）。
   - 基于 `EntityDetailRead` 提供同步精确几何提取（`bodyBox`、`feet`、`eye`、`halfWidth`、`standingHeight`），消除 `BehaviorRuntime` 为读姿态而临时 `new MoveResources(...)`。
   - 结合 `AnirufStatusRead` 提供 `canSprint` 体能前提判定（饱食度 `> 6`、非流体中、无失明、非潜行），只陈述身体可跑事实，不替行为决定何时开跑。
2. **`aniruf/player/`（或并入 `posture/`）**
   - 统一在线其他玩家的存活身份核验、精确包围盒与脚底坐标读取，收拢 `MoveResources.playerBounds`、`playerFeet`、`validPlayer` 与 `LookTarget` 中的重复查询。
3. **`aniruf/backpack/` 与 `aniruf/interact/`**
   - `backpack/` 负责快捷栏合格建块统计与选槽；`interact/` 负责 `AnirufUseParam`（含 `AnirufPlacementParam`）构造、放置后库存扣减核验（迁自 `MoveResources`），以及向 `AnirufTickSink` 提交“对准 + 潜行 + `AnirufUseActivityParam`”的帧放置辅助（迁自 `MoveSegment.place`）。
   - `an-behavior` 仅保留本次移动任务票据级的剩余建块预算，不再直接操作快捷栏槽位与放置报文细节。

### 3.2 扩展 `platform/api` + `platform/forge` 与下沉 `an-motion`

1. **平台控制端口扩展（`platform/api/aniruf/control/` 与 `platform/forge`）**
   - `AnirufControlState` 与 `AnirufControlOffers` 扩展支持携带 `sprint`、`sneak` 意图的世界向移动（保留 `worldWalk` 兼容慢走语义）。
   - `forViewYaw` 将世界移动向量投影到当前有效 `viewYaw` 局部系后，仅当局部前向分量 `forward >= 0.8` 且 `!sneak` 时置 `sprint = true`，保证侧移、后退或大角度偏差时符合原版疾跑物理约束，不产生伪疾跑状态。
2. **运动学换算与路线转向收归 `an-motion`**
   - 世界航向、相对角与水平向量换算统一收归 `mcbot.aniruf.motion.look.MotionMovementBearings`。
   - `mcbot.aniruf.motion.actuate.MotionActuation` 提供 `applyWorldMove` 统一提交三档地面步态意图。
   - 激活并扩展 `mcbot.aniruf.motion.steer.RouteSteering`：统一承担前瞻转角油门（区分 `WALK` 与 `SPRINT` 制动距离）、疾跑门控、弯前视线预瞄 `cornerLookLead` 与上下坡俯仰 `UphillLook` / `downhillPitch`。

### 3.3 归位 `an-navigation/clearance`（统一净空与走廊扫掠）

- 在 `mcbot.aniruf.navigation.clearance` 统一维护危险方块集合 `HAZARDS`、连续支撑判定 `GroundSupport`、**定向走廊扫掠**（按移动切向与法向半宽扫掠，替代 `MoveTerrain.groundSweep` 粗糙的轴对齐外包 AABB）、起跳跑道复核及采样半径上限 `boundedRadius`。
- 删除 `an-behavior` 中的 `MoveTerrain` 规则副本，使规划期与执行期共享同一份地形通行真值。

### 3.4 归位 `an-perception/scene`（观察引用现场复核）

- 在 `mcbot.aniruf.perception.scene`（与 `SceneReferenceResolver` 同 B）提供带现场实体存活/同维核验及方块已加载/类型一致复核的引用解析方法，输出统一的解析结果载荷，消除 `MoveGoal.resolve` 与 `LookTarget.resolve` 的重复核验实现。

---

## 4. 寻路倾向分数（`RoutePreferenceParam`）设计

遵循 [职责边界](../module-boundaries.md) 与 [A/B 目录规范](../module-structure.md)，倾向分数按“先内部契约与算法消费、再 MCP 协议薄适配暴露”的顺序分层落地。

### 4.1 分层暴露与类型规范

1. **内部领域契约（第一步）**
   - 在 `an-navigation/src/main/java/mcbot/aniruf/navigation/cost/domain/RoutePreferenceParam.java` 定义业务载荷：`@Data`、`extends AnirufParam`，所有分数字段一律使用包装类 `Integer`（有效范围 `0..100`，`null` 表示未指定并在评分边界回退到 `cost/constant/` 默认常量），字段逐一标注 `@InfoParam`。**严禁使用 Java `record`，严禁在玩法 `domain/` 内引入 Swagger `@Schema` 或 `JsonObject`。**
   - 在 `an-behavior/src/main/java/mcbot/aniruf/behavior/move/domain/MoveToParam.java` 增加可选字段 `@Nullable RoutePreferenceParam preferences`，供 `BehaviorRuntime.moveTo` 及 `RouteParam` / `RoutePolicy` / `RouteSelectionParam` 内部消费。
2. **MCP `move_to` 可选参数接入（第二步）**
   - 按 [module-structure.md §2.1](../module-structure.md) 在 `an-behavior/move/mcp/`（如 `move/mcp/domain/MovePreferencesInput.java`）声明协议 DTO，标注字段级 `@Schema(description = ..., minimum = "0", maximum = "100")`。
   - 在 `MoveMcpController.moveTo` 增加 `@Nullable` 可选参数 `preferences`，在入口薄映射为 `RoutePreferenceParam`（缺省或字段为 `null` 时取默认常量，保持既有无 `preferences` 调用 100% 兼容）；同步对齐 `MoveLuaController` 签名或默认重载。
   - 同步核查 `agent`（如 `PublicActions`、`MovementReceipts`）：确保可选 `preferences` 参数在工具派发、同轮重复调用抑制与回执关联中透传兼容，**禁止**在 Agent 侧复刻任何评分权重或路径代价公式。

### 4.2 倾向维度分期表

| 分期 | 字段名 | 默认值 | 规划与执行语义 |
| --- | --- | --- | --- |
| **本期落地** | `speed` | `50` | 规划侧提升水平绕远与慢速攀爬的时间权重；执行侧当 `speed >= 25` 且直道净空、转角与 `canSprint` 满足时自动切入 `SPRINT`（`0` 则全程保持 `WALK`）。 |
| **本期落地** | `preserveTerrain` | `40` | 映射为 `BRIDGE`、`PILLAR` 每放置一格方块的附加代价，替代当前硬编码的 `materialCost = 0`。 |
| **本期落地** | `avoidDamage` | `50` | 对高落差 `DROP`、危险方块邻近边及 `PARKOUR` 跨沟（`gapPenalty`）施加非负风险惩罚，可结合操控体当前低血量放大惩罚系数。 |
| **本期落地** | `sprintJump` | `0` | `> 0` 时允许在头顶净空（`>= 2.5` 格）与落地连续支撑充裕的平直走廊上使用冲刺跳推进。 |
| **本期落地** | `exploreDistance` | `50` | 用于 `explore = true` 范围选点的候选效用评分，平衡路径代价与推进距离/局部开阔度，解决 `Search.firstLanding` 总是停在最近下限的问题。 |
| **二期预留** | `avoidThreats` | `40` | 预留与威胁感知场联动的敌对实体距离风险惩罚（本期无威胁场输入时不伪造数据源）。 |
| **二期预留** | `seekCover` | `25` | 预留掩体与低暴露走廊偏好（待遮蔽采样接入后启用）。 |
| **二期预留** | `avoidWater` | `0` | 预留涉水减速与绕水惩罚（待涉水/游泳通行边扩展后启用）。 |
| **二期预留** | `useMemory` | `0` | 预留历史熟路或记忆路网偏好（待空间记忆索引接入后启用）。 |

> 二期 4 项可在 `RoutePreferenceParam` 中预留契约字段并固定为中性无副作用（或随对应数据源分步接入），本期严禁捏造未接入的世界观测数据参与打分。

### 4.3 A* 可采纳性与探针剪枝不变量

- `TravelCost.remaining`（启发函数 $h$）与 `RouteProbe.outsideCost`（探针越界下界）**必须**采用本次请求所允许的最快水平移动方式的单位距离最小耗时（例如允许 `SPRINT` 或 `sprintJump` 时取对应最快水平速度倒数，仅允许 `WALK` 时取步行速度倒数）乘以欧氏水平距离 + 最小垂直耗时下界。
- 所有倾向分数项只能向边代价 $g$ 叠加 **非负惩罚（$\Delta c \ge 0$）**，严禁出现负代价或高估 $h$，确保 A* 最优性下界与 `RouteProbe` 局部剪枝安全性不被破坏。

---

## 5. 去格心寻路与连续滚动执行算法

### 5.1 路线层（`:an-navigation`）

1. **Lazy Theta* 任意角父节点松弛**
   - 在 `Search` 节点扩展时尝试与 `parent(current)` 做视线直连检查（复用 `Clearance.walk` 定向走廊与连续支撑校验）；直连合法且总代价更优时直接继承祖父节点，从搜索源头消除 8 邻域“轴向 + 45°”折线偏置。
2. **跨同向缓坡简化与凸角安全内切（Corner Offset）**
   - `RouteQuery.simplify` 允许合并方向一致、坡度连续且净空合法的连续 `STEP_UP` / `STEP_DOWN` 台阶段，不再遇单级台阶即打断直道（`BRIDGE`、`PILLAR`、`JUMP`、`PARKOUR` 仍作为硬锚点保留）。
   - 对绕行障碍物形成的凸角拐点，不再钉死在格心 `(x + 0.5, z + 0.5)`，而是沿凸角外法向做 **Corner Offset 安全内切偏移**，将航点置于距墙角 `halfWidth + margin`（约 `0.3 + 0.12 = 0.42` 格）的连续坐标处，并经 `Clearance.walk` 复核前后两段走廊无碰撞后生效。
3. **连续中继投射**
   - `RouteQuery.walkingLeg` 投射局部中继目标时保留沿目标方向的连续浮点锚点（在其邻域内选取最近可站立精确落点），不再强制吸附回格心。

### 5.2 执行层（`:an-behavior` + `:an-motion`）

1. **双缓冲滚动预规划（Rolling Horizon）**
   - 当 `MoveRun` 处于分段中继（`relay == true`）、当前已获路线剩余路程 `<= 7.0` 格且无在途后台查询时，提前以路径前瞻锚点作为下一段起点向 `AnirufQueryQueue` 异步提交下一段 `RouteQuery`。
   - 中继段末尾**全面取消**提前减速、`ARRIVAL_RADIUS` 刹停与 `settled` 等待；后台新路线返回后，按伙伴当前实测脚底位置在新折线上做前向最近点投影，无缝拼接剩余轨迹。仅当跑完当前已确认缓冲段而下一段采样/寻路仍未完成时，才平滑降速保护停车。
2. **Pure Pursuit 前瞻胡萝卜点与 `RouteSteering` 连续驱动**
   - 摒弃单段死盯 `step.to` 的转向方式：每帧从伙伴脚底在激活路径折线上投影，沿路径向前推进前瞻距离 $L$（`WALK` 取约 `0.85` 格，`SPRINT` 取约 `1.35` 格；若前瞻区间内遇到最终终点、`BRIDGE`/`PILLAR` 搭块锚点、`JUMP`/`PARKOUR` 起跳锚点或不可切急弯锚点，则将胡萝卜点截断收敛至该硬锚点）。
   - 由 `RouteSteering` 统一输出油门 `magnitude`、疾跑门控与视线引导：油门仅在最终终点、硬停锚点或大转角不可切急弯前平滑衰减；直道满足 `speed >= 25`、净空安全、前瞻航向误差受控与 `canSprint` 时自动切入 `SPRINT`，放开 `0.24` 步行限速阈值以匹配原版疾跑速度；弯前配合 `cornerLookLead` 柔和预瞄入弯方向，坡道配合 `UphillLook` 调整俯仰。
   - 解除过度转头死锁：`STEP_UP` 与安全 `STEP_DOWN` 允许保持全向移动推进而不停步等转头；`JUMP`、`PARKOUR` 起跳对准容差放宽至 `5°` 至 `8°`，彻底废除 `0.001°` 死等逻辑。

---

## 6. 分阶段可执行派工卡（W1a / W1b / W2 / W3）

主会话按 [AGENTS.md](../../../AGENTS.md) 调度直属 **work subagent**（`composer-2.5`）。**W1a** 与 **W1b** 修改路径完全正交，经用户确认后可在独立 `git worktree` 并行执行；**W2** 在 **W1b** 合入后执行；**W3** 在 **W1a + W1b + W2** 合入后收口。

所有卡片共同遵守以下硬约束（派工时须连同 `.cursor/skills/mod-work-handoff-snippet.md` 的 **Read first** 一并粘贴）：
- **目录与载荷**：严格遵守 [docs/module-structure.md](../module-structure.md)。新增或改写的业务参数/结果必须位于 `<A>/<B>/domain/`，使用 Lombok `@Data` 且 `extends AnirufParam` 或 `extends AnirufResult`；数值字段在 `domain/` 用包装类，在寻路/几何热路径用基本类型；**全仓禁用 Java `record`**；玩法 `domain/` 内禁用 Swagger `@Schema` 与 `JsonObject`；独立枚举放 `enums/`。
- **MC 信息标注（必做）**：所有新增或修改的传递 MC 现场/意图/结果的方法、参数与载荷字段，必须同步补齐并复核 `@InfoMethod` 与 `@InfoParam`。
- **运行与提交纪律**：禁止启动 Minecraft 客户端或 Agent 进程；每张卡验收通过后必须在各自 worktree 内独立 `git commit`，回报短 hash（`git rev-parse --short HEAD`）与提交标题。

### W1a　平台三档步态控制、`an-motion` 转向激活与 `aniruf` 原语下沉

- **Goal**：打通 `platform` → `an-motion` 的 `SNEAK`/`WALK`/`SPRINT` 世界向控制链路，激活并扩展 `RouteSteering`，并将操控体姿态身份、在线玩家包围盒及快捷栏建块放置原语下沉至 `aniruf`。
- **Scope**：
  - 允许修改：`platform/api/src/main/java/mcbot/platform/api/aniruf/control/**`、`platform/forge/src/main/java/mcbot/forge/aniruf/control/**`（及对应测试）、`an-motion/src/**`、`aniruf/src/main/java/mcbot/aniruf/{posture,player,backpack,interact}/**`（及对应测试）。
  - 禁止触碰：`an-navigation/**`、`an-perception/**`、`an-behavior/**`、`agent/**`。
- **Key Deliverables**：
  1. `AnirufControlState` / `AnirufControlOffers` 支持 `sprint` 与 `sneak` 世界向移动，`forViewYaw` 仅在局部 `forward >= 0.8 && !sneak` 时置 `sprint = true`，兼容既有 `worldWalk`。
  2. `MotionMovementBearings` 收拢世界航向与向量换算；`MotionActuation` 提供 `applyWorldMove`；`RouteSteering` 补齐步行/疾跑分档弯前减速与疾跑门控辅助。
  3. `aniruf` 落地操控体身份匹配、同步精确包围盒/脚底/眼高提取、`canSprint` 判定、在线玩家存活包围盒读取，以及快捷栏合格建块统计/选槽/放置帧辅助与扣减核验。
- **Acceptance**：
  - 执行 `./gradlew :platform:api:test :an-motion:test :aniruf:test :platform:forge:compileJava` 全部通过。
  - 单元测试覆盖 `forViewYaw` 在前向、斜向（`< 0.8`）、侧移、倒退与 `sneak` 组合下的 `sprint` 门控真值表，以及 `canSprint` 饥饿/流体/失明边界与建块选槽扣减核验。

### W1b　`an-perception` 引用现场复核与 `an-navigation` 定向走廊净空归位

- **Goal**：将观察引用现场重验归位到 `an-perception/scene`，并将危险方块、连续支撑与定向走廊扫掠统一归位到 `an-navigation/clearance`。
- **Scope**：
  - 允许修改：`an-perception/src/main/java/mcbot/aniruf/perception/scene/**`（及对应测试）、`an-navigation/src/main/java/mcbot/aniruf/navigation/clearance/**`（及必要的 `constant/` 共享上限与对应测试）。
  - 禁止触碰：`platform/**`、`an-motion/**`、`aniruf/**`、`an-behavior/**`、`agent/**`。
- **Key Deliverables**：
  1. `mcbot.aniruf.perception.scene` 提供统一的引用现场复核入口（绑定代次、同维度、时效、实体存活与实时位置、静态方块已加载与类型一致性），返回结构化 `AnirufResult`。
  2. `mcbot.aniruf.navigation.clearance` 统一 `HAZARDS`、`GroundSupport`、起跳跑道净空复核、`boundedRadius` 以及沿移动切向/法向半宽检测的**定向走廊扫掠**（消除轴对齐外包矩形在斜向切弯时误报内墙角碰撞的问题）。
- **Acceptance**：
  - 执行 `./gradlew :an-perception:test :an-navigation:test` 全部通过。
  - 新增单测对比斜向 45° 擦过内墙角安全距离（`> halfWidth + margin`）与真实侵入墙角两类夹具，证明定向走廊扫掠放行安全切弯且不漏判真实碰撞；覆盖跨维、过期、实体消失与方块变更的引用复核单测。

### W2　`RoutePreferenceParam` 内部评分、Lazy Theta* 与去格心拐角内切

- **Goal**：在 `an-navigation` 落地 `RoutePreferenceParam` 内部契约与 5 项一期评分、Lazy Theta* 任意角松弛、同向缓坡合并、Corner Offset 安全内切与连续中继锚点。
- **Scope**：
  - 允许修改：`an-navigation/src/main/java/mcbot/aniruf/navigation/{cost,common,route,explore,surface}/**`（及对应测试）。
  - 禁止触碰：`an-behavior/**`、`mcp/**`、`agent/**`。
- **Key Deliverables**：
  1. `an-navigation/cost/domain/RoutePreferenceParam`（`@Data extends AnirufParam`，含一期 5 项与二期 4 项预留 `Integer` 字段及默认常量），接入 `RouteParam`、`RoutePolicy`、`RouteSelectionParam`、`TravelCost` 与 `ExploreQuery` / `RouteSelection`。
  2. 严格维护 `TravelCost.remaining` 与 `RouteProbe.outsideCost` 按当次允许最快水平步态取可采纳下界，全部倾向项仅叠加非负惩罚。
  3. `Search` 支持 Lazy Theta* 父节点视线直连松弛；`RouteQuery.simplify` 支持连续同向 `STEP_UP`/`STEP_DOWN` 合并与障碍凸角 `halfWidth + margin`（约 `0.42` 格）连续坐标内切；`walkingLeg` 保留连续方向中继点。
- **Acceptance**：
  - 执行 `./gradlew :an-navigation:test` 全部通过。
  - 单测验证：① 开阔平地非 0°/45° 目标（如 `(10, 0, 4)`）产出单段直连路径而非轴向+45° 折线；② 绕单柱/墙角路径拐点落在距墙角 `~0.42` 格安全连续坐标而非 `(x+0.5, z+0.5)`；③ `preserveTerrain` 调高后优先绕行而非搭桥，`avoidDamage` 调高后避开高落差/跨沟，`exploreDistance` 调高后不再停在最近下限；④ `RouteProbe` 剪枝在开启 `speed` / `sprintJump` 时不误剪最优解。

### W3　`an-behavior` 解耦收口、连续滚动执行与 MCP `preferences` 可选接入

- **Goal**：清理 `an-behavior` 越界原语与 `MoveTerrain` 副本，收敛 `BehaviorRuntime` 双轨入口，落地 Rolling Horizon 双缓冲中继、Pure Pursuit + `RouteSteering` 连续走跑执行，并将 `preferences` 作为可选参数接入 `MoveMcpController.moveTo` 及核验 `agent` 兼容。
- **Scope**：
  - 允许修改：`an-behavior/src/**`、`agent/src/main/java/mcbot/agent/{runtime,tool}/**`（仅限可选 `preferences` 透传、去重与回执关联兼容核查及测试）、`platform/forge` 中受 `BehaviorRuntime` / `MoveAccess` 构造参数精简影响的装配点。
- **Key Deliverables**：
  1. 精简 `MoveAccess` 底层端口，改为消费 W1a/W1b 下沉后的 `aniruf`、`an-perception/scene`、`an-navigation/clearance` 与 `an-motion` 能力；删除 `MoveTerrain` 重复规则与 `look -> move` 跨 B 引用；收敛 `BehaviorRuntime.move(MoveParam)` 双轨分支。
  2. `MoveToParam` 增加 `@Nullable RoutePreferenceParam preferences`；`an-behavior/move/mcp/` 增加带 `@Schema` 的协议入参 DTO，接入 `MoveMcpController.moveTo`（同步对齐 `MoveLuaController`），保持无 `preferences` 调用完全兼容。
  3. `MoveRun` 落地剩余 `<= 7.0` 格后台滚动预规划（Rolling Horizon）与中继零刹停前向投影拼接；`MoveSegment` 切换为 Pure Pursuit 前瞻胡萝卜点 + `RouteSteering` 驱动，支持直道自动 `SPRINT`、冲刺跳、`STEP_UP`/`STEP_DOWN` 不停步及 `JUMP`/`PARKOUR` `5°~8°` 对准容差。
  4. 保留并回归 P0 至 P4 全部回执诚实性语义（`ARRIVED`、`APPROACHED`、`PARTIAL`、`COMPLETED`、`horizontal_contact`、单帧丢槽不误判停滞、受阻有界等待与重规划）。
- **Acceptance**：
  - 离线全链路回归：`./gradlew :common:test :platform:api:test :an-motion:test :aniruf:test :an-perception:test :an-navigation:test :an-behavior:test :mcp:test :agent:test :platform:forge:compileJava` 全部通过。

---

## 7. 真机与端到端验收标准

在离线套件全部通过后，由用户在工作区开发环境启动 Minecraft 与 Agent，按下列指标完成真机验收：

1. **长途连续中继零刹停**：平地或缓坡长距离 `move_to`（`> 40` 格，跨越至少 3 段采样半径），全程无周期性 15 格停顿与空帧原地等待，中继交接处水平速度连续不跌破步行稳态下限。
2. **斜向任意角直连**：开阔平地向偏角方向（如 22°、30°）发起 `move_to`，实际轨迹沿直线推进，不再走出“先直走再 45° 斜切”的格心折线。
3. **绕墙角连续内切与防撞**：L 形墙角与窄门走廊下，安全拐角贴距墙角约 `0.42` 格平顺弧线切过且 `horizontal_contact` 不误触；视线受阻或不可切急弯处按 `RouteSteering` 弯前平顺降速，不切入方块碰撞箱。
4. **直道疾跑、台阶顺畅与入弯降速**：默认 `speed = 50` 在直道自动进入 `SPRINT`，入急弯或接近最终终点前平顺降速精准停入 `ARRIVAL_RADIUS`；连续一格台阶（`STEP_UP` / `STEP_DOWN`）全速或常速顺畅通过，无 `0.001°` 原地卡死等转头现象；传 `preferences: {"speed": 0}` 时全程严格保持 `WALK`。
5. **结果诚实性与边界不退化**：精确不可达目标不降级吸附、途中动态封路有界等待与单次重规划、单帧动作丢槽恢复、旧历史记录读取及无 `preferences` 的既有 MCP / Lua / 公屏调用全部保持既有正确行为。
