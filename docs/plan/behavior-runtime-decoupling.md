# `BehaviorRuntime` 纯内核解耦与 `MoveBehavior` / `LookBehavior` 归位实施计划

以 `main-refactor` @ `748f544b6` 为分析基线。本计划作为 [`move_to` 解耦、倾向寻路与连续步态实施计划](behavior-move-v2.md) 中 **W3（`move/w3-behavior`）合入 `main-refactor` 之后**立即执行的独立后置阶段（Post-W3 Phase），彻底消除 `mcbot.aniruf.behavior.runtime.BehaviorRuntime` 对具体玩法能力的反向耦合，将其收敛为零玩法语义的纯会话任务与帧动作仲裁内核，并将移动与视线引导分别归位至 `behavior/move/` 与 `behavior/look/`。

---

## 1. 问题诊断：为什么当前 `BehaviorRuntime` 违反模块职责与 A/B 架构

对照 [A/B 目录权威规范](../module-structure.md)、[模块职责与能力开放](../module-boundaries.md) 与 [AGENTS.md](../../../AGENTS.md)，当前 `an-behavior/src/main/java/mcbot/aniruf/behavior/runtime/BehaviorRuntime.java` 存在三项结构性违规：

### 1.1 包级反向依赖与 B 级成环

- **具体符号耦合清单**：`mcbot.aniruf.behavior.runtime.BehaviorRuntime` 直接导入了 **16 个 `behavior.move.*` 类型**（`MoveFacts`、`MoveGoal`、`MoveResources`、`MoveRun`、`MoveTrace`、`MovementRun`、`WalkRun`、`WalkTargets`、`MoveAccess`、`MoveParam`、`MoveResult`、`MoveTicket`、`MoveToParam`、`WalkParam`、`MoveOutcome`、`MoveStopReason`）与 **4 项 `behavior.move.*` 静态导入**（`MoveLimits.*`、`MoveOutcome.*`、`MoveStage.*`、`MoveStopReason.TIMEOUT`），**2 个 `behavior.look.*` 类型**（`LookRun`、`LookTarget`），以及跨工程领域类型 `:an-navigation`（`RouteParam`、`RouteResult`）、`:an-perception`（`LookControl`、`LookAtParam`、`LookAtResult`、`SceneReferenceResolver`）和 `:aniruf`（`AnirufQuery`、`AnirufQueryQueue`）。
- **双向回边成环**：与此同时，`mcbot.aniruf.behavior.move.mcp.MoveMcpController` 反向导入并持有 `BehaviorRuntime` 以调用 `moveTo`、`walk`、`cancel`。在 `an-behavior` 的能力 B 粒度与完整 Java 包链路下，构成 `behavior.move(.mcp) → behavior.runtime → behavior.move` 的循环依赖，违反 [职责边界](../module-boundaries.md#检查依赖方向) 的单向依赖要求。

### 1.2 蜕变为新“万能 Body”的风险

- `BehaviorRuntime` 直接承载了 `move(MoveParam)`、`moveTo(MoveToParam)`、`moveTo(MoveToParam, UUID)`、`walk(WalkParam)`、`lookControl(PlayerRead, Executor)` 与 `observe(...)` 等具体玩法入口，并在运行时类内硬编码了：
  - 移动参数合法性与策略校验、受控体视角读取与相对方向向量换算；
  - `SENDER_REFERENCE` 发言者身份与脚底坐标解析、`MoveGoal`（引用/探索目标）装配；
  - `PARTIAL` 结局的 `originalTarget` / `remainingDistance` 补算，以及公开移动成功时的 `binding` / `sampleTick` 观察时钟盖戳；
  - `LookSpec`、`MoveSpec`、`MoveHandler`、`PendingMove` 四个绑定具体玩法状态的内部类。
- 按此结构演进，后续每新增一项行为能力 B（如 `dig`、`interact`、`combat`、`consume`），都必须在 `BehaviorRuntime` 中继续堆叠构造器端口、业务入口、内部 `TaskSpec` 与完成态拼装逻辑，实质上在 `an-behavior` 内重建了已废弃的“统一万能 Body 控制层”，违背 [AGENTS.md](../../../AGENTS.md) 与开闭原则。

### 1.3 手工状态特判架空通用调度

- `BehaviorRuntime` 并未通过统一的行为作业生命周期管理并发与互斥，而是混用 `SessionTaskCoordinator` 与手写字段 `private LookRun<?> look; private long lookId; private final Map<Long, PendingMove> pending; private MovementRun active;`：
  - 在 `observe` 中手写 `if (look != null || !pending.isEmpty() || session.tickDriver() != AnirufTickDrivers.noOp())` 判忙；
  - 在 `submit(MoveSpec, ...)` 中手写 `if (look != null) look.stop("movement_started")` 打断视线调查；
  - 在 `advance` 中手写 `if (task.spec() instanceof LookSpec)` 分支派发，并在 `drive` 中特判 `if (observing != null && observing == look) observing.afterArbitration()`。
- `:task` 的 `BY_RESOURCE` 资源调度与会话驱动生命周期被玩法特判割裂，新行为能力无法在不修改 `BehaviorRuntime` 源码的前提下复用这套会话驱动与让步机制。

---

## 2. 目标分层与单向依赖契约

重构后，`an-behavior`（A = `:an-behavior`，根包 `mcbot.aniruf.behavior`）内部确立严格的自上而下单向依赖拓扑：

```text
  behavior/move/mcp  ──┐
  behavior/move/lua  ──┴──►  behavior/move  ──┐
                                              ├──►  behavior/runtime
                             behavior/look  ──┤
  behavior/<future-B> (dig/interact/combat) ──┘
```

### 2.1 依赖方向与包归属

| 能力 B / 包 | 职责边界 | 允许依赖的同模块 B |
| --- | --- | --- |
| `behavior/runtime` | 会话绑定跟踪、`AnirufTickDriver` 按需挂载/卸载、`SessionTaskCoordinator(BEHAVIOR)` 队列推进、`AnirufActionScheduler` 单帧仲裁提交、通用作业超时与抢占/让步生命周期回调 | **无**（零同模块业务 B 依赖） |
| `behavior/move` | `MoveBehavior` 编排入口、目标与引用解析、路线查询调度、`MoveRun` / `WalkRun` 执行状态机、`MoveFacts` / `MoveTrace` 与 `MoveTicket` 回执收口；`move/mcp`、`move/lua` 承载协议薄适配 | `behavior/runtime`（及 A 级 `exception/`、`information/`） |
| `behavior/look` | `LookBehavior` 视线引导入口、`LookTarget` 目标对准解算、`LookRun` 缓动转头与切片感知持镜生命周期、`BehaviorException` 错误码映射 | `behavior/runtime`（及 A 级 `exception/`） |
| 未来 `behavior/<B>` | `dig`、`interact`、`combat`、`consume` 等各自封装 `BehaviorJob` 提交至 `BehaviorRuntime` | `behavior/runtime` |

### 2.2 `runtime/` B 硬红线（永久契约）

- `mcbot.aniruf.behavior.runtime`（含其子包 `domain`、`enums`）内**严禁出现任何以下包前缀的 import 或符号引用**：
  - `mcbot.aniruf.behavior.move.*`
  - `mcbot.aniruf.behavior.look.*`
  - `mcbot.aniruf.navigation.*`
  - `mcbot.aniruf.perception.*`
  - `mcbot.aniruf.query.*`
- `behavior/runtime` **仅允许依赖**以下四层基础设施契约：
  1. `:common`（`AnirufParam`、`AnirufResult`、`McbotExceptions`、`@InfoMethod`、`@InfoParam` 等通用基础类型）；
  2. `:platform:api` 的 `aniruf` 会话与驱动端口（`AnirufRef`、`AnirufSession`、`AnirufTickDriver`、`AnirufTickDrivers`、`AnirufTickSink`）；
  3. `:task` 的调度内核（`SessionTaskCoordinator`、`TaskQueue`、`TaskOrigin`、`TaskEnqueueAttributes`、`TaskSpec`、`TaskHandler`、`TaskSnapshot`、`TaskStatus`）；
  4. `:an-motion` 的帧动作仲裁器（`AnirufActionScheduler`、`AnirufSchedulerTickDriver`）。

---

## 3. 三大组件精确职责与契约设计

所有新增或改写类型严格遵守 [module-structure.md §1.1.1、§2、§2.1](../module-structure.md) 与 [mcbot-mod](../../../.cursor/skills/mcbot-mod/SKILL.md)：
- **结构化载荷（`*/domain/`）**：统一使用 Lombok `@Data` 且 `extends AnirufParam` 或 `extends AnirufResult`；类体只保留字段与注解，数值字段使用包装类（`Long`、`Integer`、`Double`），**严禁使用 Java `record`**，严禁在 `domain/` 类中手写 getter/setter、工厂方法、校验构造器或嵌入业务逻辑。
- **闭集枚举（`*/enums/`）**：所有独立 `enum` 源文件必须置于对应 B 的 `enums/` 目录（包段 `...enums`），不得散落在 B 根包或 `domain/`。
- **MC 信息标注**：凡传递操控体绑定、会话时钟、任务优先级、动作意图或结果的方法、参数与载荷字段，必须同步补齐并复核 `@InfoMethod` 与 `@InfoParam`。

### 3.1 `behavior/runtime/`：纯行为运行时内核 `BehaviorRuntime`

1. **精简构造器与会话读口**
   - 仅保留纯粹的会话与动作仲裁依赖，彻底移除 `EntityRead`、`AnirufQueryQueue`、`AnirufQuery`、`MoveAccess`、`SceneReferenceResolver`、`LongSupplier serverTick`、`Consumer<String> diagnostics`：
     - `public BehaviorRuntime(AnirufSession session)`（内部默认 `new AnirufActionScheduler()`）
     - `public BehaviorRuntime(AnirufSession session, AnirufActionScheduler actions)`
   - 提供只读运行时状态辅助方法供上层行为 B 在入队前做原子校验与打点：
     - `refreshAndReadBinding()`（未关闭时同步刷新并返回当前 `AnirufRef`，供提交前校验 `closed` / `unbound` 及准备目标后复核绑定未变）；
     - `isClosed()`、`currentTick()`（本地单调递增帧计数）、`actions()`（共享 `AnirufActionScheduler`）、`ownsControl(AnirufRef expected)`（校验 `!closed && session.bound().orElse(null) == expected && session.tickDriver() == driver`）。

2. **目录与通用行为作业契约**
   - `runtime/enums/BehaviorResidency.java`：定义两类通用驻留模式——`QUEUED`（持久排队型）与 `OPPORTUNISTIC`（机会独占型）。
   - `runtime/enums/BehaviorTickStatus.java`：定义单帧推进返回态——`RUNNING`、`SUCCEEDED`、`BLOCKED`。
   - `runtime/domain/BehaviorSubmitParam.java`（`@Data extends AnirufParam`）：承载跨 B 提交配置，包含 `Set<String> resources`、`TaskQueue.Priority priority`、`BehaviorResidency residency`、`@Nullable Long timeoutTicks`（包装类 `Long`，`null` 表示由作业自行管理限时）。
   - `runtime/domain/BehaviorSubmitResult.java`（`@Data extends AnirufResult`）：承载提交回执，包含 `boolean accepted`、`@Nullable Long taskId`、`@Nullable AnirufRef binding`、`@Nullable Long submittedTick`。
   - `runtime/domain/BehaviorTickParam.java`（`@Data extends AnirufParam`）：承载当帧执行上下文载荷，包含 `Long taskId`、`Long owner`、`Integer run`、`AnirufRef binding`、`Long runtimeTick`、`Long worldTime`。
   - `runtime/BehaviorJob.java`（纯生命周期回调接口）与 `runtime/BehaviorJobHandle.java`（运行期主动完结句柄，支持异步调查完成或外部取消时在服务端线程调用 `complete()` / `fail()` 释放队列槽位）：
     - `BehaviorTickStatus tick(BehaviorTickParam context, AnirufActionScheduler actions)`：当帧获准运行时提交 `ActionOffer` 并推进状态机；
     - `default void afterArbitration(BehaviorTickParam context) {}`：`motion.tick` 完成当帧 `ActionLane` 仲裁与 `AnirufTickSink` 写入后回调（供需确认本帧动作槽获胜后才推进下一步的作业使用）；
     - `default long lastProgressTick() { return 0L; }`：供内核巡检无进展超时；
     - 生命周期终止/让步通知：`onYielded()`（被同资源 `Priority.FIRST` 抢占或外部 `tickDriver` 临时接管让步，保留票据）、`onSuperseded()`（机会型作业被新提交的持久型作业驱逐）、`onControlLost()`（机会型作业失去会话驱动权）、`onTimeout()`、`onCancelled()`、`onUnbound()`、`onBindingChanged()`、`onClosed()`。

3. **两类驻留模式的精确调度语义（零玩法概念还原现有全部单测契约）**
   - **持久排队型（`BehaviorResidency.QUEUED`，供 `MoveBehavior` 等使用）**：
     - 走 `tasks.create(BEHAVIOR, spec, priority, TaskEnqueueAttributes.of(BEHAVIOR))` 入队，声明自定义 `resources`（如 `Set.of("movement")`），支持排队与 `Priority.FIRST` 同资源抢占；
     - 提交成功时，若当前存在在途 `OPPORTUNISTIC` 作业，内核自动将其移除并回调 `onSuperseded()`；
     - 当同队列高优抢占触发 `TaskHandler.interrupt`，或外部第三方 slice 临时占用 `session.tickDriver()` 触发 `beforeTick()` 的 `queue.yieldRunning` 时，回调该作业 `onYielded()` 释放当轮临时状态而不销毁票据；待 `session.tickDriver()` 回到 `AnirufTickDrivers.noOp()` 后自动重新挂载 `driver` 并在新 `run` 恢复执行；
     - 若 `timeoutTicks != null` 且 `tick - Math.max(submittedTick, job.lastProgressTick()) >= timeoutTicks`，在 `beforeTick()` 中将队列任务标为 `CANCELLED` 并删除，回调 `job.onTimeout()`。
   - **机会独占型（`BehaviorResidency.OPPORTUNISTIC`，供 `LookBehavior` 等使用）**：
     - 不排队、不抢占任何已有作业：调用 `submit` 时若运行时已有任何在途作业（含 `QUEUED` 或 `OPPORTUNISTIC`），或 `session.tickDriver()` 已被外部第三方驱动占用（`session.tickDriver() != AnirufTickDrivers.noOp() && session.tickDriver() != driver`），立即返回 `accepted = false` 的 `BehaviorSubmitResult`（不改动现有 `tickDriver`，不打断在途任务）；
     - 受理后注册入 `BEHAVIOR` 队列（如 `resources = Set.of("look")`）；在后续 `beforeTick()` 中，一旦检测到失去会话驱动权——即 `session.tickDriver() != driver && (session.tickDriver() != AnirufTickDrivers.noOp() || queue.running(id).isPresent())`（保留首帧挂载前 `noOp` 尚未启动的宽限，而在启动后被置回 `noOp` 或被第三方驱动顶替时立即检出）——立即清理队列槽位并回调 `onControlLost()`。

4. **每帧驱动流水线（`beforeTick()` + `drive()`）与关闭取消语义**
   - `beforeTick()`：
     1. 若 `closed` 则直接返回；否则 `tick++`；
     2. `refreshBinding()`：对比 `session.bound().orElse(null)` 与 `binding`；若变化，先更新 `binding`、取消并清空队列任务、`detach()`，拷贝快照并清空在途作业表，再依次回调各旧作业的 `onUnbound()`（新绑定为 `null`）或 `onBindingChanged()`（新绑定非 `null`），确保完成回调中重入提交的新作业落在新绑定上且不被误清；
     3. 巡检在途 `QUEUED` 作业的无进展超时（触发 `onTimeout()`）与在途 `OPPORTUNISTIC` 作业的驱动权丢失（触发 `onControlLost()`）；
     4. 若在途作业表为空，调用 `detach()`（仅当 `session.tickDriver() == driver` 时置回 `AnirufTickDrivers.noOp()`）并返回；
     5. 读取 `current = session.tickDriver()`：若 `current == driver` 直接返回；若存在运行中 `QUEUED` 作业则调用 `queue.yieldRunning(task -> true)` 让出当帧运行位；若 `current == AnirufTickDrivers.noOp()` 则 `session.setTickDriver(driver)`。
   - `drive(AnirufRef self, long worldTime, AnirufTickSink sink)`：
     1. 校验 `!closed && self == binding && self == session.bound().orElse(null) && session.tickDriver() == driver`；
     2. `tasks.beginTick()`；
     3. `tasks.scheduler(BEHAVIOR).tick(false, task -> true, snapshot -> ...)`：对每个获准运行的任务构造 `BehaviorTickParam` 调用 `job.tick(param, actions)`，记录本帧参与推进的作业；若返回 `SUCCEEDED` 则 `queue.progress(id, run, 1)` 并清理完结，若返回 `BLOCKED` 则 `queue.end(id, TaskStatus.BLOCKED)` 并清理完结，过程中若发生绑定变更则立即刷新中止当帧后续回调；
     4. `motion.tick(self, worldTime, sink)` 统一执行 `AnirufActionScheduler` 帧内仲裁并输出至 `sink`；
     5. 对本帧执行过 `tick` 且此刻仍在途的作业依次回调 `job.afterArbitration(param)`。
   - `cancel(Long taskId)` 与 `close()`：
     - `cancel(Long taskId)`：定位在途作业，将其从队列 `end(id, TaskStatus.CANCELLED)` + `delete(id)` 并移除登记，空表时 `detach()`，回调 `job.onCancelled()`，返回 `true`（不存在返回 `false`）；
     - `close()`：幂等置 `closed = true; binding = null`，清空队列并 `detach()`，快照并清空所有在途作业后依次回调 `onClosed()`。

### 3.2 `behavior/move/`：独立移动编排入口 `MoveBehavior`

1. **职责边界与依赖注入**
   - 新建 `an-behavior/src/main/java/mcbot/aniruf/behavior/move/MoveBehavior.java`，完整接管原 `BehaviorRuntime` 中的全部移动编排入口与状态：
     - `public MoveTicket moveTo(MoveToParam param)`
     - `public MoveTicket moveTo(MoveToParam param, @Nullable UUID player)`
     - `public MoveTicket walk(WalkParam param)`
     - 内部策略移动入口（与 W3 收敛后的内部 `move` / `moveTo` 策略入口保持一致）
     - `public boolean cancel(@Nullable Long id)`（校验该 `id` 属于 `MoveBehavior` 管理的在途移动票据后委托 `runtime.cancel(id)`）
   - 构造器持有移动专属依赖（提供生产标准构造器与测试自定义 `diagnostics` 日志消费者重载）：
     - `BehaviorRuntime runtime`
     - `EntityRead entities`
     - `AnirufQueryQueue queries` 与 `AnirufQuery<RouteParam, RouteResult> route`（含 W3 的滚动中继预规划查询函数）
     - `@Nullable MoveAccess access`（承接 W3 精简后的操控体与世界访问依赖）
     - `@Nullable SceneReferenceResolver references`（及 W3 归位的 `SceneReferenceLiveCheck`）
     - `@Nullable LongSupplier serverTick`
     - `Consumer<String> diagnostics`（默认 `LoggerFactory.getLogger(MoveTrace.class)::info`）

2. **`MoveJob` 内部封装与回执诚实性保持**
   - 在 `mcbot.aniruf.behavior.move` 包内以包级私有 `BehaviorJob` 实现类封装单个移动任务（`MoveRun` / `WalkRun`、`MoveFacts`、`MoveTrace`、`CompletableFuture<MoveResult> reply`）：
     - 提交参数：`BehaviorResidency.QUEUED`、`resources = Set.of("movement")`、优先级由抢占标志映射为 `FIRST` 或 `NORMAL`、公开请求设置 `timeoutTicks = (long) MOVE_TIMEOUT_TICKS` 且 `lastProgressTick()` 委托 `facts.progressTick()`；
     - `tick(...)`：首次进入新 `run` 时触发 `trace.dispatch(run)`、`facts.stage(START)` 并实例化 `WalkRun` 或 `MoveRun`；每帧读取受控实体快照核验身份匹配、采样 `facts.sampleContact(body, runtimeTick)` 并调用 `active.tick(body)`；返回 `null` 映射为 `BehaviorTickStatus.RUNNING`，成功结局映射为 `SUCCEEDED`（关闭 `active`），非成功结局映射为 `BLOCKED`；
     - `onYielded()`：关闭并清空当前活跃 `MovementRun`（取消过期的在途寻路请求），保留票据等待下一 `run` 重新规划；
     - `onTimeout()` / `onCancelled()`：若当前任务正处于活跃运行且绑定未变，读取受控体最后姿态写入 `facts`，记录 `MoveStopReason.TIMEOUT` 或 `MoveStopReason.CANCELLED`，以 `INTERRUPTED`（或内部调用的 `CANCELLED`）完成票据；
     - `onUnbound()` / `onBindingChanged()` / `onClosed()`：分别以 `UNBOUND`、`BINDING_CHANGED`、`CLOSED` 收尾；
     - 统一收尾 `finish(MoveOutcome)`：输出 `trace.finish(outcome, runtime.currentTick())`，构造 `MoveResult`；当 `outcome == PARTIAL && target != null` 时补齐 `originalTarget` 与 `remainingDistance`；当公开请求成功且 `serverTick != null`、绑定未变时盖上 `binding` 与 `sampleTick`（异常时钟静默忽略，绝不卡死已完成移动）。

3. **MCP / Lua 控制器与信息图谱对齐**
   - `mcbot.aniruf.behavior.move.mcp.MoveMcpController` 将字段 `private final BehaviorRuntime behavior` 替换为 `private final @Nullable MoveBehavior moves`，构造器改为 `public MoveMcpController(@Nullable MoveBehavior moves, Executor serverThread)`。
   - **保留空实例注册兼容**：`ForgeDevContributionsTest` 在无服务器、无队列环境下使用 `new MoveMcpController(null, Runnable::run)` 仅做工具 schema 与可见性校验，构造器不得对 `moves` 做非空断言；实际调用 `moveTo` / `walk` 时正常委托 `moves`。
   - `MoveMcpController` 从此不再 `import mcbot.aniruf.behavior.runtime.BehaviorRuntime`，彻底切断 `move → runtime → move` 回边。

### 3.3 `behavior/look/`：独立视线引导入口 `LookBehavior`

1. **职责边界与依赖注入**
   - 新建 `an-behavior/src/main/java/mcbot/aniruf/behavior/look/LookBehavior.java`，迁入原 `BehaviorRuntime.lookControl(...)` 与 `observe(...)`：
     - 持有 `BehaviorRuntime runtime`、`EntityRead entities`、`@Nullable BlockRead blocks`、`@Nullable SceneReferenceResolver references`（及 W3 接入的引用现场复核能力）、`@Nullable LongSupplier serverTick`；
     - 暴露唯一公开适配入口：`public <R extends AnirufResult> LookControl<R> lookControl(PlayerRead players, Executor server)`。

2. **`LookJob` 封装与 `BehaviorException` 错误码 100% 兼容映射**
   - `observe(LookAtParam target, Function<LookAtResult, CompletableFuture<R>> sample, PlayerRead players, Executor server)` 流程：
     1. 通过 `runtime` 刷新并检查状态：已关闭返回 `failedFuture(new BehaviorException("closed"))`，未绑定返回 `failedFuture(new BehaviorException("unbound"))`；
     2. 构造 `LookTarget` 与 `LookRun`（校验参数与初始视线，期间若绑定发生变更抛 `BehaviorException("binding_changed")`，其它非 `BehaviorException` 异常包装为 `BehaviorException("target_unavailable", error)`）；
     3. 以 `BehaviorResidency.OPPORTUNISTIC`、`resources = Set.of("look")`、`Priority.NORMAL` 向 `runtime` 提交包装 `LookRun` 的 `BehaviorJob`：
        - 若 `submitResult.isAccepted()` 为 `false`（已有在途移动/视线作业，或第三方驱动占用 `session.tickDriver()`），立即返回 `failedFuture(new BehaviorException("busy"))`；
        - 若受理成功，绑定 `BehaviorJobHandle`：当 `LookRun.finish` 触发（包括转头对齐后切片 `survey` 在 `server` 线程异步完成、超时、视线偏离或外部 worker 调用 `reply.cancel` 经 `server.execute` 停止）时，通过句柄通知 `runtime` 撤回 `actions.withdraw(owner)` 并完结释放该任务槽位。
   - 运行时通用生命周期回调与 `BehaviorException` 错误码（`behavior.look.<reason>`）严格一一对应：

| 运行时事件 / 拒绝原因 | 映射的 `LookRun.stop` / `BehaviorException` reason | 最终 `McbotException#getCode()` |
| --- | --- | --- |
| `runtime.isClosed()`（提交前）或 `onClosed()` | `"closed"` | `behavior.look.closed` |
| 当前无绑定（提交前）或 `onUnbound()` | `"unbound"` | `behavior.look.unbound` |
| 准备期绑定变化或 `onBindingChanged()` | `"binding_changed"` | `behavior.look.binding_changed` |
| `OPPORTUNISTIC` 提交被拒（忙或外部 driver 占用） | `"busy"` | `behavior.look.busy` |
| 新 `QUEUED` 作业入队驱逐（`onSuperseded()`） | `"movement_started"` | `behavior.look.movement_started` |
| 会话驱动权丢失（`onControlLost()`）或同帧 `LOOK` 槽落选 | `"control_lost"` | `behavior.look.control_lost` |
| `LookTarget` / `LookRun` 自有校验与超时 | `"invalid_target"` / `"turn_timeout"` / `"survey_timeout"` / `"view_lost"` / `"cancelled"` / `"reference_*"` / `"target_unavailable"` | `behavior.look.<reason>`（原样保留） |

---

## 4. 平台装配与测试迁移点

### 4.1 Forge 平台装配迁移

1. **`ForgePlatformContext`（`platform/forge/src/main/java/mcbot/forge/entity/ForgePlatformContext.java`）**
   - 字段拆分为三项独立组件并暴露对应读口：
     - `private final BehaviorRuntime behavior;` → `public BehaviorRuntime behavior()`
     - `private final MoveBehavior moves;` → `public MoveBehavior moves()`
     - `private final LookBehavior looks;` → `public LookBehavior looks()`
   - 构造器装配顺序：
     ```java
     var behaviorActions = new AnirufActionScheduler();
     this.behavior = new BehaviorRuntime(anirufSession, behaviorActions);
     this.moves = new MoveBehavior(behavior, entityRead, anirufQueries.getQueue(), anirufQueries.getRoute(),
             moveAccess, sceneReferences, server::getTickCount);
     this.looks = new LookBehavior(behavior, entityRead, blockRead, sceneReferences, server::getTickCount);
     ```
     （注：`moveAccess` 与引用复核参数按 W3 合入后的实际精简签名对齐。）
   - `stopAniruf()` 保持 `behavior.close()` 位于 `anirufQueries.getQueue().close()` 之前不变：关闭 `BehaviorRuntime` 会统一触发所有在途 `MoveJob` 与 `LookJob` 的 `onClosed()`，在共享查询队列关闭前干净释放全部在途路线与调查任务。
2. **`ForgePlatformEvents`（`platform/forge/src/main/java/mcbot/forge/ForgePlatformEvents.java`）**
   - `onServerTick` 中 `ctx.behavior().beforeTick()` 与 `publishStopping` 中 `ctx.stopAniruf()` 调用链与时序**零改动**（仅编译核对签名）。
3. **`ForgeConsoleRuntime`（`platform/forge/src/main/java/mcbot/forge/console/ForgeConsoleRuntime.java`）**
   - `PerceptionMcpController` 改传 `context.looks().lookControl(context.players(), server::execute)`；
   - `MoveMcpController` 改传 `new MoveMcpController(context.moves(), server::execute)`。

### 4.2 测试夹具适配与永久边界护栏单测

1. **`an-behavior` 测试夹具（`WalkSession`、`MoveWorld` 及全部行为单测）**
   - `WalkSession` 同时持有 `final BehaviorRuntime behavior`、`final MoveBehavior moves`、`final LookBehavior looks`：
     - `frame()` 继续调用 `behavior.beforeTick()`；`close()` 继续调用 `behavior.close()`；
     - `WalkSession.move(double x)` 及移动测试类（`BehaviorRuntimeTest`、`MoveMcpControllerTest`、`MoveLuaControllerTest`、`WalkTest`、`WalkRouteTest`、`MoveContinuityTest`、`MoveGoalTest`、`MoveHeadingTest`、`MoveRecoveryTest`、`MoveTripTest`、`ActionMoveTest`、`GapMoveTest`、`PlayerApproachTest`、`PublicConstructionTest`）改为通过 `moves` 提交/取消移动、通过 `behavior` 验证会话驱动生命周期与关闭行为；
     - `LookControlTest` 改为通过 `body.looks.lookControl(...)` 获取 `LookControl`，在测试 `"movement_started"` 与 `"busy"` 互斥场景时通过 `body.moves.walk(...)` 触发，验证跨组件经由 `BehaviorRuntime` 协调的完整闭环。
2. **`platform/forge` 集成单测**
   - `ForgeAnirufQueriesTest`：`lookAtWaitsForBodyReadbackThenMakesTheRearStoneAFrontReference` 装配 `BehaviorRuntime` + `LookBehavior`；`walkUsesTheObservationFrameAndReleasesItsRouteBeforeQueueShutdown`、`moveToUsesExactCoordinatesBoundedExplorationAndObservedReferences`、`walkKeepsItsWorldHeadingWhenAnotherActionWinsLook` 装配 `BehaviorRuntime` + `MoveBehavior` 并传入 `MoveMcpController`。
   - `ForgeDevContributionsTest`：在 `devRunsMountBehaviorAndAgentIntegration` 的类加载断言列表中增补 `MoveBehavior.class`、`LookBehavior.class`；保持 `new MoveMcpController(null, Runnable::run)` 工具注册测试绿灯。
3. **新增永久边界护栏测试 `BehaviorRuntimeBoundaryTest`**
   - 新增 `an-behavior/src/test/java/mcbot/aniruf/behavior/runtime/BehaviorRuntimeBoundaryTest.java`：
     - **源码层静态扫描**：遍历 `an-behavior/src/main/java/mcbot/aniruf/behavior/runtime/**` 下所有 `.java` 源文件，断言零出现 `mcbot.aniruf.behavior.move`、`mcbot.aniruf.behavior.look`、`mcbot.aniruf.navigation`、`mcbot.aniruf.perception`、`mcbot.aniruf.query` 引用；
     - **字节码/反射层扫描**：扫描编译输出目录中 `mcbot.aniruf.behavior.runtime`（含 `domain`、`enums`）包下全部 `.class`（含匿名类与内部类）的字段、方法签名、构造器及 `.class` 常量池 UTF-8 符号描述符，断言零引用上述禁用包前缀，防止通过同包通配、泛型擦除或隐式桥接方法绕过源码检查。

---

## 5. 与在途 W3（`move/w3-behavior`）的衔接顺序与独立 `Task` 任务单

### 5.1 执行前置条件与分支隔离纪律

1. **严格串行在 W3 合入之后**：当前在途分支 `move/w3-behavior` 正在修改 `BehaviorRuntime.java`、`MoveMcpController.java`、`MoveAccess.java`、`WalkSession.java`、`MoveWorld.java` 与 `ForgePlatformContext.java`（落地连续走跑、滚动预规划、删除 `MoveTerrain` 及收敛双轨入口）。**在 `move/w3-behavior` 完成验收并合入 `main-refactor` 之前，禁止提前启动本计划的代码修改**，以免产生大面积冲突。
2. **使用独立 `git worktree` 执行**：W3 合入 `main-refactor` 后，主会话从最新 `main-refactor` 创建独立物理目录（例如 `git worktree add <WORKTREE_PATH> -b refactor/behavior-runtime-kernel main-refactor`，目录名可为 `<REPO_ROOT>-behavior-runtime`），将下方任务单派发给直属 **work subagent**（`composer-2.5`）。禁止在主工作区直接切分支施工，亦禁止触碰其他未移除的 worktree。

### 5.2 可直接复制派发的标准 `Task` 提示词

> 派发前将下方代码块中的 `<WORKTREE_PATH>` 替换为基于 W3 合入后最新 `main-refactor` 创建的独立 worktree 绝对路径（如 `<REPO_ROOT>-behavior-runtime`）。

```markdown
Execute the post-W3 `BehaviorRuntime` pure-kernel decoupling plan in `docs/plan/behavior-runtime-decoupling.md`. Do NOT spawn any child subagents.

### Goal
Decouple `mcbot.aniruf.behavior.runtime.BehaviorRuntime` into a capability-agnostic session/task/arbitration runtime kernel with zero references to `move`, `look`, `navigation`, `perception`, or `query`; extract `MoveBehavior` into `mcbot.aniruf.behavior.move` and `LookBehavior` into `mcbot.aniruf.behavior.look`; update `MoveMcpController`, Forge wiring (`ForgePlatformContext`, `ForgeConsoleRuntime`), and all affected tests; add `BehaviorRuntimeBoundaryTest` enforcing the one-way dependency boundary; verify all affected Gradle test suites pass and commit cleanly.

### Full Repository Path
`<WORKTREE_PATH>`

### Read first (repo 根相对路径，缺一不可)
- `AGENTS.md`
- `docs/module-structure.md`
- `.cursor/skills/mcbot-mod-architecture/SKILL.md`
- `.cursor/skills/mcbot-mod/SKILL.md`
- `.cursor/skills/mcbot-module-boundaries/SKILL.md`
- `docs/module-boundaries.md`
- `docs/task-scheduling.md`
- `docs/plan/behavior-runtime-decoupling.md`
- `an-behavior/src/main/java/mcbot/aniruf/behavior/runtime/BehaviorRuntime.java`
- `an-behavior/src/main/java/mcbot/aniruf/behavior/look/LookRun.java`
- `an-behavior/src/main/java/mcbot/aniruf/behavior/look/LookTarget.java`
- `an-behavior/src/main/java/mcbot/aniruf/behavior/move/mcp/MoveMcpController.java`
- `platform/forge/src/main/java/mcbot/forge/entity/ForgePlatformContext.java`
- `platform/forge/src/main/java/mcbot/forge/console/ForgeConsoleRuntime.java`
- `platform/forge/src/main/java/mcbot/forge/ForgePlatformEvents.java`

### Scope
- **Allowed to create/edit**:
  - `an-behavior/src/main/java/mcbot/aniruf/behavior/runtime/**`
  - `an-behavior/src/main/java/mcbot/aniruf/behavior/move/**`
  - `an-behavior/src/main/java/mcbot/aniruf/behavior/look/**`
  - `an-behavior/src/test/java/mcbot/aniruf/behavior/**`
  - `platform/forge/src/main/java/mcbot/forge/entity/ForgePlatformContext.java`
  - `platform/forge/src/main/java/mcbot/forge/console/ForgeConsoleRuntime.java`
  - `platform/forge/src/test/java/mcbot/forge/aniruf/ForgeAnirufQueriesTest.java`
  - `platform/forge/src/test/java/mcbot/forge/console/ForgeDevContributionsTest.java`
- **Out of scope (DO NOT TOUCH)**:
  - `an-navigation/**`, `an-perception/**`, `an-motion/**`, `aniruf/**`, `task/**`, `mcp/**`, `agent/**`, `common/**`, `platform/api/**`
  - `build.gradle*` or `settings.gradle`
  - Any other git worktree outside `<WORKTREE_PATH>`

### Constraints
1. **Strict Zero-Gameplay-Import Kernel**: `mcbot.aniruf.behavior.runtime` (including `runtime/domain` and `runtime/enums`) must have ZERO imports or bytecode references to `mcbot.aniruf.behavior.move.*`, `mcbot.aniruf.behavior.look.*`, `mcbot.aniruf.navigation.*`, `mcbot.aniruf.perception.*`, or `mcbot.aniruf.query.*`.
2. **A/B Directory & Domain Rules (`docs/module-structure.md`)**:
   - Structural payloads in `*/domain/` must use Lombok `@Data` and extend `AnirufParam` or `AnirufResult`, with boxed numeric fields, fields + annotations only (no hand-written getters/setters/factories/logic).
   - Standalone `enum` files must live in `*/enums/` (`...enums` package).
   - Java `record` is strictly forbidden across the entire repository.
   - Complete and audit `@InfoMethod` and `@InfoParam` annotations on all new or modified methods, parameters, and domain fields carrying Minecraft/companion/task semantics.
3. **Behavioral & Error-Code Fidelity**:
   - Preserve 100% of W3 movement behavior (Rolling Horizon relay, `RouteSteering`, `RoutePreferenceParam`, `PARTIAL` remaining distance calculation, successful `sampleTick`/`binding` stamping, `TaskQueue` preemption/yielding when a third-party `AnirufTickDriver` takes over, and re-entrant submission inside binding-change/unbind completion callbacks).
   - Preserve 100% of `LookControl` error codes (`behavior.look.busy`, `movement_started`, `control_lost`, `view_lost`, `turn_timeout`, `survey_timeout`, `unbound`, `binding_changed`, `closed`, `cancelled`, `invalid_target`, `target_unavailable`, `reference_*`) and server-thread cancellation/completion marshaling.
   - Keep `MoveMcpController(@Nullable MoveBehavior moves, Executor serverThread)` null-safe at construction time so `new MoveMcpController(null, Runnable::run)` in `ForgeDevContributionsTest` continues to work without a live server.
4. **Runtime Discipline**: Do NOT start Minecraft client, dedicated server, or Python agent processes. Delete any temporary scratch files before committing.

### Acceptance
1. Add `an-behavior/src/test/java/mcbot/aniruf/behavior/runtime/BehaviorRuntimeBoundaryTest.java` verifying both source files and compiled `.class` bytecode constant-pool/reflection symbols under `mcbot.aniruf.behavior.runtime` (and subpackages) contain zero references to `behavior.move`, `behavior.look`, `aniruf.navigation`, `aniruf.perception`, and `aniruf.query`.
2. Run Gradle verification from `<WORKTREE_PATH>/mod`:
   `./gradlew :an-behavior:test :platform:forge:compileJava :platform:forge:test --tests mcbot.forge.aniruf.ForgeAnirufQueriesTest --tests mcbot.forge.console.ForgeDevContributionsTest`
   All tests and compilation must pass with zero regressions.
3. Report:
   - Summary of extracted classes and dependency edges verified;
   - Exact Gradle commands executed and pass results;
   - `git rev-parse --short HEAD` and commit subject line;
   - `git status --short` confirming a clean working tree.

### Git
- Stage all task changes and create one coherent commit before reporting back (e.g. `refactor(behavior): decouple BehaviorRuntime kernel from move and look`).
- Do NOT push to remote.
- Leaving uncommitted changes is NOT done. Report `git rev-parse --short HEAD` and the commit subject line in your final reply.
```
