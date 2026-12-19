自动寻路，可消耗快捷栏方块搭桥、垫高。仅公屏直接调用时用 {"reference_id":"sender"} 接近发言者一次。指定坐标用 x、y、z。

输入组合互斥。优先步行或跳过短沟，只用快捷栏中无额外标签的白名单材料。落脚点、放置权限或材料不足时可能停下。放置会改变世界并消耗物品，任务取消或移动未完成时已经放下的方块仍会保留。

## 组合 A：精确脚底坐标

同时提供 **x**、**y**、**z**（数字）。不得同时出现 explore、reference_id、radius、direction、distance。

- 距离远或累计高差大时分段寻路，每段只走已确认安全的路径。
- 成功到达目标脚底时 **outcome** 为 **ARRIVED**。

```json
{"x": 10.5, "y": 64, "z": 0.5}
```

## 组合 B：相对方向 + 距离

同时提供 **direction** 与 **distance**；沿**收到请求时**伙伴视角方向寻路。不得出现 x/y/z、explore、reference_id、radius。

- **direction**：`forward`、`backward`、`left`、`right`。
- **distance** 是以格为单位的有限数值，须 **大于 4**。

```json
{"direction": "forward", "distance": 16}
```

## 组合 C：引用

要你到本次发言者那里时，直接调用 `{"reference_id":"sender"}`，不附其他参数，不要抄消息或自身坐标。只接近一次，不持续跟踪。伙伴安全站稳、与发言者水平距离不超过 1.5 格、高差不超过 1 格且没隔墙，才回报 **APPROACHED**（已接近）。指定坐标仍用组合 A。Lua 和外部调用不能使用 sender。

公屏里说这就去、过去、动身、走开或走起时，同一轮必须调用 move_to。玩家要你到他那里（过来、上来、到我这、跟着我）时，同一步可以写 <message>来了。</message>，并调用 {"reference_id":"sender"}。不要只写「走起！往你那边去了。」却不调用。

### 观察引用

提供非空 **reference_id**（由现场观察返回，形如 `obs_…`）。不得出现 x/y/z、explore、direction、distance。

- 可选 **radius**（格）：省略时默认 **2**；须 `1 ≤ radius ≤ 16`。
- 单次搜索参考行程半径 **12** 格（`REFERENCE_TRAVEL_RADIUS`）。
- 进入引用目标附近但未踩到精确点 → **outcome** **APPROACHED**；精确就位 → **ARRIVED**。

```json
{"reference_id": "obs_AbCdEfGhIjKlMnOp"}
```

```json
{"reference_id": "obs_AbCdEfGhIjKlMnOp", "radius": 3}
```

## 组合 D：探索落脚点

**explore** 为 **true**。不得出现 x/y/z、reference_id、distance。

- 可选 **direction**（同上）；省略则由引擎按当前朝向选方向。
- 可选 **radius**（格）：省略默认 **3**；须 `1 ≤ radius ≤ 16`。
- 选中可落脚落点 → **outcome** **ARRIVED**。

```json
{"explore": true}
```

```json
{"explore": true, "direction": "left", "radius": 8}
```

## 回执要点

- **success** 为 true 时 outcome 可能为 **ARRIVED** 或 **APPROACHED**（引用接近）。
- 坐标或方向距离寻路中，已靠近但未到达原目标时，**outcome** 为 **PARTIAL**，**success** 为 false。**original_target** 是原目标，**final_feet** 是实际停下的位置，**remaining_distance** 是两者的三维直线距离（格）。请结合 **stop_reason** 判断停止原因，剩余距离不代表还有安全路径。
- 参数混合多种组合、或必填缺失 → **outcome** **INVALID_TARGET**（非 MCP 层 INVALID_ARGUMENTS）。
