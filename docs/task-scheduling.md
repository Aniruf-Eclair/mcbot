# 任务调度（`task` 与队列用法）

## 任务运行与当帧动作

Hook 和 Behavior 可以在同一 tick 提交任务，也可以在同一 tick 产生动作意图。任务能否继续运行、当帧哪些动作获选、最终移动输入是什么，分别由以下组件决定。

| 位置 | 判断对象 | 结果 |
| --- | --- | --- |
| `task` 的 `SessionTaskCoordinator` | 同会话内各队列的任务与声明资源 | 控制任务启动、让出资源及后续运行 |
| `an-motion` 的 `AnirufActionScheduler` | 本 tick 各来源提交的 `ActionOffer` | 每个 `ActionLane` 至多选一个提议，胜者向 `AnirufTickSink` 写入动作 |
| `platform/api` 的 `AnirufControlResolver` | `control()` 收到的移动输入 | 过滤失效输入，按输入优先级和来源选取、限幅，生成 `AnirufControlState` |

例如，两个任务占用不同资源，可以同时运行并都提出 `LOOK`。当帧只会选中其中一个转头提议。另一个任务不会因此自动中断，获选的一方也要根据执行结果判断是否完成。任务资源名、动作槽和移动输入来源分别定义，三者没有自动映射。

**接线进度**　调度器和平台 tick 管线已分别实现。当前尚未将 Hook、Behavior 的生产入口与 `SessionTaskCoordinator`、[动作调度驱动](../an-motion/README.md#scheduler)统一装配。以下说明内核能力与接入方式。旧 Body 代码只供理解意图，具体任务、资源和完成条件按新需求设计。

## 内核（`task`）

| 组件 | 职责 |
| --- | --- |
| `mcbot.task.spec` | `TaskSpec`（不可变描述 + `resources()` 资源 id）、`TaskHandler`、`TaskSnapshot`、`TaskStatus` |
| `mcbot.task.scheduler` | `TaskQueue`、`TaskScheduler`、`TaskList`（可自定义存储/排序）、`TaskQueueFactory` |
| `TaskSchedulingPolicy` | 队列级 **并行 vs 串行** 与 **插队** 规则 |
| `mcbot.task.TaskCalls` | MCP worker 上异步链式调用（与游戏队列无关） |

资源 id 为任意 `String`，**无**游戏语义。默认 `TaskSpec#resources()` 为 `TaskResources.EXCLUSIVE`（与任意其它任务冲突）。空 `resources()` 表示不占用资源槽位。

### 调度策略

| 策略 | 同时运行 | `Priority.FIRST` 插队 |
| --- | --- | --- |
| **SERIAL** | 至多一个 `RUNNING` | 抢占**全部**正在运行的任务（`interrupt` 后回 ready 队首） |
| **BY_RESOURCE** | 资源声明**不相交**的可并行 | 仅抢占**资源冲突**的运行任务 |
| **PARALLEL** | 不因资源互斥而阻塞 `start` | 只调整 ready **顺序**；不中断 running（`moveFirst(..., preempt=true)` 除外） |

`TaskQueue` 管理创建、启动、暂停、抢占与恢复。`progress(id, run, completed)` 用运行轮次区分同一任务的不同执行，避免把旧轮次的回报计入新轮次。`TaskScheduler.tick` 在队列所在线程上尝试启动并调用准备、执行回调。玩法侧决定回调如何提交动作、观察结果和推进任务。

## 多队列 + 共享资源仲裁（Hook / Behavior / Query）

`SessionTaskCoordinator` 为每个来源维护独立的 `TaskQueue` 和 `TaskScheduler`，默认使用 **BY_RESOURCE**。下表列出调度内核的默认值。

| 列表 | `TaskOrigin` | 默认 tier（`TaskTierDefaults`） | 典型来源 |
| --- | --- | ---: | --- |
| Hook | `HOOK` | 100 | 游戏钩子 / 被动编排 |
| Behavior（MCP） | `BEHAVIOR` | 50 | 模型发起的动作任务 |
| Query | `QUERY` | 10 | 读世界 / 工具型任务 |

入队元数据：`TaskEnqueueAttributes(origin, urgency)`。**有效优先级** = `tier(origin) + urgency`。是否向调用方提供紧急度参数由具体工具决定。

| 机制 | 作用域 | 说明 |
| --- | --- | --- |
| `TaskQueue.Priority.FIRST` | **单队列内** | 强插队：抢占与本 spec **资源冲突**的 running 任务（BY_RESOURCE） |
| `effectivePriority` + `PrioritizedTaskResourceClaimer` | **跨队列** | `TaskScheduler#tryClaim*` / `start` 前的 `TaskSessionStartGate` 比较 tier+urgency |
| 同优先级并列 | 跨队列 | 依次优先已运行者、完成步数更多者、较小的会话 owner id |

三条队列共享一个 `PrioritizedTaskResourceClaimer`；各任务在协调器侧映射为会话级 `owner` id（避免多队列 task id 碰撞）。抢占回调默认 `yieldRunning` 被挤掉的任务。

可选挂钩（工厂 `create(session, gate, lifecycle)`）：

- `TaskSessionStartGate`：`start` 前咨询 claimer，避免其它 lane 已占同一资源
- `TaskSessionLifecycle`：running 时登记声明资源，结束/interrupt 时 `release`

### MCP 工具与任务来源

支持任务选项的工具可通过 `@McpTaskSubmit` 和 `McpTaskSubmitSupport` 提取 `TaskSubmitOptions`。`task.preempt` 对应本队列 `FIRST` 或 `NORMAL`，`task.urgency` 用于构造 `TaskEnqueueAttributes`。具体工具在创建任务时指定 `TaskOrigin`。Agent 对话使用的 `AgentQueryQueue` 与此处的 `QUERY` 来源分开。

## Lua 脚本队列

`LuaTaskQueues.serial(...)` 组合 `TaskSchedulingPolicy.SERIAL` 与 `LuaProgramTaskHandler`，由 `LuaTaskQueue` 提供提交、抢占和进度查询。Lua 脚本运行时、工作区与玩法 Hook 尚未接成执行链路。

## 会话 tick

使用动作调度驱动时，先提交当帧提议，再由 `AnirufSchedulerTickDriver` 调用 `scheduler.apply(sink)`。移动走 `control()`，持续的挖掘、使用、近战请求走 `activity()`，视角、身体转向与跳跃走 `pulses()`。平台处理这些输入并执行原生操作，详见 [Aniruf 会话](aniruf.md)。

平台也可以驱动切片等其他 `AnirufTickDriver`。队列的创建与挂载需要玩法侧显式接线，Forge 打包这些模块本身不会启动玩法任务。
