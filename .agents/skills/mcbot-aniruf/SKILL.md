---
name: mcbot-aniruf
description: >-
  改 aniruf，或在 platform 契约里区分 entity、player、aniruf 时使用。
  操控体包装、背包、交互、切片与会话 tick 以 aniruf.md 和 aniruf/README.md 为准。
  player 与 aniruf 在 API 层互斥。
---

# aniruf

改 `aniruf` 前 Read [aniruf.md](../../../docs/aniruf.md) 与 [aniruf/README.md](../../../aniruf/README.md)。契约与 Forge 对称实现见 [mcbot-platform-architecture](../mcbot-platform-architecture/SKILL.md)。当帧动作见 [mcbot-an-motion](../mcbot-an-motion/SKILL.md)。

## 术语

`entity` 是任意实体。`player` 是其他玩家。`aniruf` 是当前操控体。二者都是 `entity` 的子集，绑定期间 `player ∩ aniruf = ∅`：操控体 UUID 不得再包成 `PlayerRef`。

`AnirufRef` 组合 `EntityRef`，不是 `PlayerRef`。身体采样走 `EntityRead`。口语可以用「伙伴」，platform 契约写 aniruf。

## 模块

`aniruf` 包装已绑定操控体：背包、装备、主副手、视觉、交互、界面、切片，以及把会话姿态委托给 `an-motion`。依赖 `:common`、`:platform:api`、`:an-motion`、`:task`。禁止 `net.minecraft.*` 与 loader 类型。

## 会话 tick

1. `AnirufTickScheduler` 触发到期回调。
2. 当前 `AnirufTickDriver` 写入 `AnirufTickSink`。`control()` 是移动，`activity()` 是挖掘、使用、近战，`pulses()` 是 LOOK、BODY_TURN、JUMP。默认驱动不写入。
3. `ForgeAnirufSessionTickCommit` 解析控制、暂存移动轴、接收活动、补充姿态、`commitPulses`，再推进当刻活动。

姿态补充在 `aniruf` 的 `AnirufSessionPulseEnrichment`，实现委托 `an-motion`。新动作走上述 sink。

切片用 `AnirufSliceTimeline` 按 local slice tick 编排，`freeze()` 得 `AnirufSlicePlan`。播放器替换当前 driver 前，调用方保存并在结束时恢复。不用 TickBus 编排主 tick。
