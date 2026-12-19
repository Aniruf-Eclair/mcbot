# Hook 恢复计划

基线 `a67ddcc2`。本目录是实现任务单，以下 `:an-hook` 类型均为拟新增。历史证据见 git 历史（原 `hook/inventory.md`）；执行[首例与派工规则](tasks.md)，后续按批准范围选择[事实检测](signals.md)或[控制与扩展](extensions.md)。目录和载荷遵循[模块规范](../../module-structure.md)，动作遵循[任务与帧](../../task-scheduling.md)。

## 首例只报告低氧

基线的 `settings.gradle` 未启用 Hook。当前工程名为 `:an-hook`，S00 后在 `an-hook/src/main/java/mcbot/aniruf/hook/` 建 `runtime`、`breath` 两个 B。H01 → H02、H03，H04 可与 H01 并行。H05 汇合后三者，仅完成模块内测试即停工，按[架构审核清单](../experience-hook.md)提交证据。H06–H51、S01–S19 冻结，等待用户明确批准。无公屏、工具贡献、Lua、模型请求、存档写入或自动上浮。低氧只说明气量，不推断潜水原因或是否能脱困。

| 位置 | 接线与验收 |
| --- | --- |
| 冻结的 S01，`ForgePlatformContext` | 构造现有查询对象后，仅创建一次 `new HookRuntime(anirufSession, anirufQueries.getQueue(), anirufQueries.getStatus())`，提供 `ctx.hooks()`。世界关闭先 `hooks.close()`，再关 Behavior 和查询队列。 |
| 冻结的 S01，`ForgePlatformEvents.onServerTick` | END 阶段无论有无绑定，先 `ctx.hooks().tick(event.getServer().getTickCount())`，保留 `behavior().beforeTick() → anirufSession().tick() → getQueue().tick(...)` 原有顺序。单帧唯一查询推进点在原处。 |
| H05，`mcbot.aniruf.hook.runtime.HookRuntime` | 构造参数类型依次为 `AnirufSession, AnirufQueryQueue, StatusQuery`。服务器线程 `void tick(long serverTick)`、`Optional<HookSignalResult> latest()`、幂等 `void close()`。只保留当前绑定最后一次发出的信号，恢复后仍可读。未发、换绑未采样、解绑或关闭返回空。 |
| H01，`runtime.domain.HookSignalResult` | `getHookId()` 为 `low_air`，`getSampleTick()` 为实际采样帧，`getSequence()` 为世界实例内单调序号，从 1 起，重绑不复用。`getDimensionKey()` 来源于绑定。读口返回副本，禁止用读取次数判断事件次数。 |

建议默认值均放常量，独立于历史优先级。每 5 个服务器 tick 至多提交一次 `queue.submit(status, new StatusParam(false))`，共用已有 `AnirufQueryQueue` 的并行预算，最多一条在途。先检查绑定对象身份及维度，再消费已完成的 future，最后尝试提交。异步线程不得访问实体或更新 Hook。超过提交后 10 tick 取消，样本需满足 `submitted ≤ sampleTick ≤ now`、年龄 ≤ 10、严格新于上次接收值。异常、拒绝、取消或超时本轮跳过，下一次最早在失败处理后 5 tick。取空、异常和数据不足不当作恢复。换绑即使 UUID 相同也取消旧请求并清空旧状态，停服不关借用的队列。

以 `airSupply` 和 `maxAirSupply` 为据，缺字段、上限非正或气量大于上限跳过。`5L * air <= max` 进入，含零和负值。`5L * air >= 2L * max` 复位，中间保持。首次有效值已低也发一次。复位不发通知，恢复后再次进入才发。

| 服务器帧（假定队列当帧完成） | 查询或结果 | 下一帧 latest |
| --- | --- | --- |
| 100 | 61/300 | 空 |
| 105 | 60/300 | 序号 1，采样 105 |
| 110、115、120、125 | 0、−2、缺值、119，最大值均 300 | 仍为 1 |
| 130、135 | 120 复位，0 再进入 | 131 仍为 1，136 为 2 |
| 140 提交后更换同 UUID 绑定 | 旧结果即使已完成也丢弃 | 重绑立即空，新绑定首个低值只发序号 3 |

H05 在 `HookRuntimeTest` 内借用真实队列、桩读口和可控 tick 验证上述序列，由测试夹具推进队列。只执行 `./gradlew :an-hook:test`，报告序号与状态读次数，不接 Forge、不跑外部测试、不打包。

## 唯一入口与调用规则

1. `runtime.AbstractHook<P extends AnirufParam>` 是所有具体 Hook 的唯一抽象基类。`HookDispatcher` 独占注册、求值与重置权限。具体类仅实现本地判定和状态清理，禁止互相持有、调用、构造、注册、查询其他 Hook 的状态，禁止自行订阅事件、发动作、开线程或回调调度器。共享算法只能接收快照，不能持有 Hook 实例。插件和脚本通过同一基类适配。
2. 每个绑定新建实例，注册表初始化后冻结，稳定 ID 唯一。先采输入，再按 ID 升序求值，最后一次性发布。重入拒绝，故障隔离到单个 ID。相同来源、绑定、采样帧只判一次。一个来源同帧多条事件应在上游合成带事件 ID 的有界批次。输出不得反馈为输入。独立信号需要组合时，交给只读当帧结果的消费方。动作回执作为下一帧的新事实，带请求标识去重。
3. 边沿状态归具体实例。冷却只限制发布，冷却内仍处理恢复，不补发旧信号。默认 0，后续按已批准的业务策略设定。采样和冷却都用服务器帧，不用墙钟或 DTO 的 timestamp。单项失败记录 ID、采样帧及 cause，清空并隔离出错实例到下一绑定，避免损坏状态导致重复动作。其他项正常推进。
4. 后续动作由 Hook 自己维护 `TaskOrigin.HOOK` 队列，Behavior 保有自己的队列。现有 `BehaviorRuntime.beforeTick` 空闲时可卸载自身 driver，当前只有 BEHAVIOR 推进。启用动作前，S 统一世界级单一 driver，协调两个来源独立推进后调用一次 `AnirufSchedulerTickDriver.tick → AnirufActionScheduler.apply`，通过 `AnirufTickSink` 提交。offer 的 owner 在同作用域唯一，含来源与实例身份。验证仅 Hook 有任务也能提交，同帧两方可运行，单帧落选不取消任务，撤销只释放自身。无需共享任务协调器或改 `:task`。
5. `:an-hook` 不依赖 `:an-experience`。组装层只向获准消费者映射明确的信号副本，经验不反向触发 Hook。永久存储、世界读写、Lua 调度、MCP wire、模型唤醒各归原模块。没有读口时标未知，不把未读到的事实当否定证据。

## 后续集成清单（冻结）

各卡先用脱离游戏现场的快照验收。下表列的生产接线归总控 S，按能力确认后再派。未授权项保持关闭。H51 仅组装获准的模块内实例。

| 卡 | 事实来源或独立确认项 | 接入方 |
| --- | --- | --- |
| H06、H09–H15 | Status、姿态、主手、碰撞、地形和流体。缺环境或活动字段需 API 补证 | aniruf / an-perception / platform |
| H16–H24 | 光照、声音、天气、维度、传送、视野、路线与目标。结构线索需可见证据 | platform 回调和受预算的 an-perception / an-navigation |
| H25–H30、H48 | 放置回执、成就、姿态、可见玩家手势、移动进度 | platform、an-behavior 回执，玩家数据单独授权 |
| H31–H33 | 容器打开关闭、槽位变化、掉落及拾取归属 | platform 受权事件，禁止推断私有库存 |
| H07、H08、H50 | 结果附加、唤醒、插件来源分开授权 | MCP / Lua / Agent 各自决定何时接收，插件可缺席 |
| H34–H39 | 控制主体、配置、存档读写、在线玩家、掉落及受预算路线 | S 确认持久化范围和自动移动权，再接 Motion |
| H40–H43 | MCP 目录可见性、Java 贡献者、Lua 控制及自动执行分别确认 | S 提供所需模块依赖与注册生命周期 |
| H44–H47、H49 | 敌对证据、风险、回执、恢复策略，按类别另批权限 | platform、an-navigation、行为动作桥与 Motion。只批准观察时禁止动作 |
| H51 | 批准 ID 清单、输入适配、撤销路径和测试证据 | S 负责真实世界实例、依赖、联调及打包 |
