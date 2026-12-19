按 sections 查看伙伴周围，默认保持朝向。明确获准转头时可指定 look_at，待实际对齐后再观察。列表未出现不代表世界上不存在。

## 公屏

嘴里说看见了、瞅过了或看过了，同一轮必须已经调用 perception。没调用就还没看见。

## 必填

- **sections** 是数组，请明确选择至少一项。按下表选择，通常一次查一到三个相关分区。背包、群组、地形和事件内容较多，需要时分开查。
- 若 sections 含 **block**，请同时提供方块坐标 **x**、**y**、**z**（数字）。

## 可选

- **radius** 是观察半径（格），省略时默认 **12**，必须满足 `0 < radius ≤ 32`。
- **direction** 筛选 **visible** 和由这次视野得到的余光、近身感觉与威胁，不会转头。单独查询 threats 时不筛选方向。取值 `forward`、`backward`、`left`、`right`，指定 look_at 后相对新视角筛选。
- **look_at** 会真实转头，只读时禁止使用。下列三组只能传一组。
  - `yaw` 和 `pitch` 至少填一个，单位为度，相对于请求时的朝向。yaw 正值向右、负值向左，pitch 正值低头、负值抬头。省略的轴保持原角度。最终俯仰需在 −90° 到 90° 之间。
  - `x`、`y`、`z` 一起给出当前维度内的世界目标点。它们放在 look_at 内，外层坐标仍只用于 block。
  - `reference_id` 使用近期观察实际返回的实体或方块引用。不要猜测引用或玩家身份。

## 各 section 含义

| section | 内容 |
| --- | --- |
| `body` | 维度、位置、朝向、脚下及头顶方块、姿态、速度、碰撞、生命、饥饿、氧气、护甲及最多 8 种效果 |
| `nearby` | 半径内实体及其 **reference_id**（形如 `obs_` 前缀） |
| `visible` | 前方视野和周边抽样摘要 surroundings，受 radius 与可选 direction 限制 |
| `block` | 指定坐标的方块状态、属性、标签、流体、光照。faces 是视野内实际命中的面和位置，未命中时省略 |
| `inventory` | 背包与快捷栏的已占用槽位、物品、数量和可用耐久 |
| `equipment` | 双手与穿戴物品，空槽省略 |
| `drops` | 范围内掉落物及采样时的位置、方位和距离 |
| `groups` | 4 次范围采样得到的群组数量、类型组成、中心和移动趋势。聚类可能漏掉分散的成员 |
| `threats` | 中心视野中明确有敌意或正锁定自己的实体。unknown 统计缺少敌意证据的目标 |
| `climate` | 生物群系、基础温度、露天情况、光照、天气和局部降水 |
| `environment` | 包含 climate，额外抽样前方地面高差、开口、疑似分岔和可见结构，最多 16 格，不能据此确定通行 |
| `events` | 近期声音、受伤、物品和方块变化，以及局部开口和放置结构的历史证据 |
| `recent` | 过去 40 tick 内的目击与最近一次感觉。方位取自当时的视角，不能据此判断当前目标位置 |

nearby 最多返回 8 项，visible_blocks 最多 8 项，与 visible_entities 合计最多 16 项。只能使用本次或近期观察实际返回的 **reference_id**。

## 怎样读 visible

- 前方视野沿当前视角水平 120°、垂直 90°。visible_entities 中只有 VISIBLE 表示看到了实体。visible_blocks 给出视野内地标的代表方块。
- visible_entities 的 direction 是实体相对伙伴的位置。可用时，look 给出实体自身在本次采样中的视线方向，yaw 和 pitch 用度，vector 是世界坐标系单位向量。yaw 为 0 时朝 +Z，90 时朝 -X，pitch 为正时向下。缺少 look 时朝向未知。有 look 也需要独立证据才能确认实体注视的目标。
- `senses.motion` 只补充有运动、锁定或玩家动作证据的中心目标，速度单位是格/tick。用 reference_id 对应本次可见行。
- `senses.peripheral` 是左右外扩至总宽 150° 的无遮挡余光。`senses.intuition` 是约 6 格内任意方向的近身感觉，可能隔着障碍。approaching 表示对方主动使距离缩短。两者均无精确目标引用。
- nearby 是独立范围查询，包含未看见的实体。NOT_OBSERVED 不能当作视觉目击。跨刻观测请以各自 sample_tick 为准。
- surroundings 从眼位向八个方向抽样，抽样本身不转头。指定 direction 时只取对应方向及其相邻的两个方向。sight_distance 里的 level、up、down 分别给出水平、仰角和俯角 20° 的视线距离（格），最远到请求半径。缺项表示未知，unknown_rays 给出未知射线数。视线无遮挡不能证明能走过去。
- landmarks 最多给 6 组地标。sampled_blocks 只计本次采到的相连同类方块。竖直原木上方附近也看见树叶时，likely_tree 表示可能有树。unconfirmed_log 仅能确认原木，foliage 表示看见树叶。
- sample_only 表明只做了有限抽样。没采到不能据此断言不存在。truncated 为 true 时不要猜测省略了哪些内容。
- 视野可跨多个游戏刻分批观察。若移动或转头使视角失效，会丢弃这批观察并限次重采。若仍未能确认，`issues` 中的 `VIEW_CHANGED` 表示视角已变，`SURVEY_BUDGET` 表示整次观察超时。两种情况都不能用空列表判断目标消失。
- `ENTITY_RAY_BUDGET`、`RAY_BUDGET`、`DETAIL_BUDGET` 分别表示实体视线、方块射线、地标细读未完成。仅使用已返回的证据。

## 合法示例

```json
{"sections": ["body", "nearby", "visible"]}
```

```json
{"sections": ["visible"], "radius": 20, "direction": "forward"}
```

```json
{"sections": ["block"], "x": 10, "y": 64, "z": -3}
```

右转 105° 并抬头 15° 后查看前方，或直接对准目标点。

```json
{"sections": ["visible"], "look_at": {"yaw": 105, "pitch": -15}}
```

```json
{"sections": ["visible"], "look_at": {"x": 10.5, "y": 64.5, "z": -2.5}}
```

已有观察引用时，将下例占位内容换成实际值。

```json
{"sections": ["visible"], "look_at": {"reference_id": "<观察返回的引用>"}}
```

## 回执与纠错

- 明确请求转头并对齐后，回执 `look_at.yaw` 和 `look_at.pitch` 是实测世界角度。`turned` 表示实际改变过朝向，原本对齐时为 false。转向成功不保证看到目标，必须检查本轮可见证据。失败或中断时可能已转过一部分，先查当前朝向再决定下一步。

- `applied` 列出实际采用的分区、半径及生效的方向或坐标。`issues` 按 `field` 和 `reason` 列出修正。只依据实际返回的观察内容回答。
- 缺失或空数组会改查 `body`、`nearby`、`visible`，并报告 `MISSING` 或 `EMPTY`。拼写或类型纠正会报告 `CORRECTED`。
- `RADIUS_LIMIT_16` 只表示 environment 的地形抽样半径限制，其他分区仍按各自的范围处理。
- 部分分区无法识别（`UNKNOWN_SECTION`）或 block 坐标不全（`INCOMPLETE_COORDINATES`）时仍查其余可用分区。需要指定方块时，请补齐坐标再查。
- 分区全部无法识别、仅查 block 且坐标不全、半径超出范围或无法解析时，调用返回参数错误。
