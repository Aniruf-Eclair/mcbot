---
name: mcbot-an-motion
description: >-
  改 an-motion、ActionOffer、动作槽仲裁、转向或移动意图塑形时使用。
  同帧每个 ActionLane 至多一个胜者，提议只对当前 tick 有效。不依赖任务队列、Forge 或 aniruf。
---

# an-motion

改 `an-motion` 前 Read [an-motion/README.md](../../../an-motion/README.md)。任务寿命与资源见 [mcbot-task](../mcbot-task/SKILL.md)。

包根是 `mcbot.aniruf.motion`。依赖 `:common` 与 `:platform:api`。禁止 loader 类型，也不依赖 `aniruf`。

## 仲裁

每个会话一个 `AnirufActionScheduler`，用 `AnirufSchedulerTickDriver` 经 `session.setTickDriver` 安装。在会话 tick 线程、driver 运行前提交 `ActionOffer`。一次提交只参与这一 tick；要持续动作就下一 tick 再交。`withdraw(owner)` 清掉该 owner 的待选提议。

`MOVEMENT`、`LOOK`、`JUMP`、`ATTACK`、`INTERACT` 各出一个胜者，可以同一帧并存。`effectivePriority` 高者胜。平局先保留上一 tick 的胜者（若它再次提议），否则取较小 owner id。同一 owner、同一槽、同一优先级，后提交的赢。

胜者写入 sink：移动走 `control()`，视角、转身、跳跃走 `pulses()`，挖掘、使用、近战走 `activity()`。调度器不依赖任务队列。没安装 driver 就没有这条链路。

`aniruf` 的切片播放会换掉当前 driver。启动前保存 `session.tickDriver()`，暂停提议并 `withdraw`。结束后 `setTickDriver` 恢复。

## 塑形

- `actuate/`：`MotionActuation` 把移动、视角、转身意图写成 sink。
- `look/`：每个实体保持一个 `LookTurnMotionShaper`，每 tick 先 `beginIncrementalStep`。`MotionLookIntent` 是目标角，`MotionLookStepState` 是当前头姿。
- `locomotion/`：意图到 `AnirufLocomotionParam`；默认可直通。
- `session/`：Forge tick commit 经 aniruf 委托 `MotionSessionPulseEnrichment`。延伸模块不要直接 `collector.pulses().put` 写运动脉冲。
- `steer/`：路线辅助，尚未接到运动塑形主路径时不要当成已接通。
