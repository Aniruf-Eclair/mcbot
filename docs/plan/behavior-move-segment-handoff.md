# 地面段交接不停顿（简化折线段顶点）

**状态：已约定，代码未改。**

寻路算法本身不是这次要改的点。同向 `WALK` 已由 `RouteQuery.simplify` 合成长段。玩家看到的「到一个节点停一下」发生在简化后仍然留下的顶点（转弯、上下台阶、跳、下落）。执行走 `MoveRun` 使用的 simplified 折线，再进 `MoveSegment`。

下文针对的是 `an-behavior/move` 运行时里 `MoveSegment` 的执行语义；`RouteQuery`、路线简化与 `an-motion` 的 `RouteSteering` 主路径接入均不在本篇改动范围内。

## 现状：停顿从哪来（均在 `MoveSegment`）

### `advance`

落地且进入顶点附近时，`canCarry` 成功则交接；否则距离小于等于 `CORNER_RADIUS`（0.10）时，地面段也会 `brake`，直到 `settled`（水平速度低于 `SETTLED_SPEED` 0.075）才切下一段。

### `canCarry`

只有距离顶点不超过 `CORNER_ENTRY_RADIUS`（0.38）、水平速度大于 `MOVE_STOP_SPEED`（0.015）且不超过 `MAX_MOVE_GROUND_SPEED`（0.24）、速度仍沿进入边、下一段也是地面移动且出口扫描为空时才交接。冲刺速度高于 0.24，所以正在冲刺时不能走这条路。

### `wantSprint`

离本段终点不到 `PURSUIT_LOOKAHEAD_WALK`（0.85）或冲刺刹车距离 `RouteSteerLimits.SPRINT_GROUND_BRAKE_DISTANCE`（1.0）就关掉冲刺。

### `groundWalk`

不冲刺时瞄准当前顶点（`remaining`），油门是到本段终点的距离除以走路刹车距离 `RouteSteerLimits.WALK_GROUND_BRAKE_DISTANCE`（0.55）。冲刺一关且速度仍高于 0.24，每 tick 调用 `brake()`，位移幅度为 0。

## 决速点（沿用 `MoveRoutePursuit`，不新写一套）

`carrot` 与 `straightAtCorner`。进入边与离开边的水平方向点积大于 0.92（约 23° 以内）时前瞻点可以越过顶点；更急的弯，以及搭桥、柱、跳、跑酷、下落，前瞻点停在顶点上。

## 约定改法

只改 `MoveSegment` 的执行；寻路与简化不动；`an-motion` 的 `RouteSteering` 不接入为主路径。

后面还有地面段时，走路和冲刺都朝前瞻点给方向，不再朝当前顶点。油门按到减速点的距离算。减速点是终点、硬锚点，或点积低于 0.92 的急弯。长直道和缓弯上油门保持满，过顶点时幅度不掉到零。

`wantSprint` 的关闭条件改成「离减速点不到冲刺刹车距离」。缓弯保持冲刺。速度高于 0.24 就 `brake` 的逻辑留着，但只在冲刺已按这条规则关掉之后生效。

地面段交地面段时，删掉「进到顶点 0.10 格内且速度低于 0.075 才切段」。`canCarry` 不再因为速度高于 0.24 拒绝。人已进入顶点附近、横向偏差在 `MAX_LATERAL_OFFSET`（0.18）内、下一段出口扫描为空，就切段并带上 rolling。急弯只把油门按剩余距离降下来，以便转过 `MAX_DEVIATION`（0.4），不等到几乎停住。

## 仍然收成零的地方

- `MoveRun` 最后一段：停稳，并且按惯性再滑 `MOVE_COAST_TICKS`（3）tick 仍落在到达半径 `ARRIVAL_RADIUS`（0.15）里。
- 下一段是跳、跑酷、搭桥或柱子时，仍先停稳再发力。
- 下落只保留现在约 18° 以内的顺势接入（`DROP_CARRY_MIN_COS` 0.95）。直角下落走廊继续先刹车再转向。
- 偏离路线、地面扫描和卡住判定不放宽。

## 验收意向（本计划不附带测试实现）

缓弯和长直道过顶点时世界位移幅度保持非零；直角下落仍会刹车。测试位置在 `an-behavior` 的移动运行时。

---

本篇只覆盖简化折线上的段交接；与 [`behavior-move-v2.md`](behavior-move-v2.md) 的中继、格心、趋势评分无关。