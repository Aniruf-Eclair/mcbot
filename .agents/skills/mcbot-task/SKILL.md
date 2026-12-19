---
name: mcbot-task
description: >-
  改 task、会话任务队列、资源互斥、插队、TaskOrigin 或 lua/task 脚本队列时使用。
  先读 task-scheduling.md。Task 管任务运行与资源，不选当帧动作，也不碰 Forge。
---

# 任务调度

改 `task` 或 `lua/task` 前 Read [task-scheduling.md](../../../docs/task-scheduling.md)。当帧动作见 [mcbot-an-motion](../mcbot-an-motion/SKILL.md)。

## 分工

- `SessionTaskCoordinator` 决定任务能否启动、让出资源、继续运行。
- `an-motion` 的 `AnirufActionScheduler` 决定本 tick 哪个 `ActionOffer` 写入 `AnirufTickSink`。
- `AnirufControlResolver` 决定 `control()` 里哪路移动输入生效。
- 资源名、动作槽、移动输入来源没有自动映射。任务运行中可以整帧拿不到动作槽，这不取消任务。

## 内核

- 资源 id 是无游戏语义的 `String`。默认 `TaskSpec#resources()` 为 `EXCLUSIVE`。空 `resources()` 不占资源槽。
- `SERIAL`：同时至多一个 `RUNNING`，`Priority.FIRST` 抢占全部运行中任务。
- `BY_RESOURCE`：资源不相交可并行，`FIRST` 只抢占资源冲突的任务。`SessionTaskCoordinator` 默认此策略。
- `PARALLEL`：不因资源阻塞 `start`；`FIRST` 只调整 ready 顺序，不中断 running（`moveFirst(..., preempt=true)` 除外）。
- `progress(id, run, completed)` 用运行轮次区分同一次任务的前后执行。

## 多队列

| 来源 | `TaskOrigin` | 默认 tier |
| --- | --- | ---: |
| Hook | `HOOK` | 100 |
| Behavior（MCP） | `BEHAVIOR` | 50 |
| Query | `QUERY` | 10 |

有效优先级 = tier + urgency。跨队列由 `TaskSessionStartGate` 比较该值。同优先级依次偏向已运行者、完成步数更多者、较小的会话 owner id。

`@McpTaskSubmit` 的 `task.preempt` 只影响本队列。Agent 的 `AgentQueryQueue` 与这里的 `QUERY` 来源分开。

Lua 脚本队列用 `LuaTaskQueues.serial`（`SERIAL`）。脚本运行时与玩法 Hook 的执行链路要单独核实，不要从队列类存在推断已经接通。

队列插队和让步在 `TaskQueue` 内完成，不依赖 Forge。已删除的 `task-core`、`TaskChannel`、`body` 控制面不作为依据。
