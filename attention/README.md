# Attention 设计讨论稿

伙伴在移动，模型还在等工具回执。此时目标换了位置，下一次该何时再看？已经看到的变化里，哪些值得补给模型？等到下一轮再说还来得及吗？

这三个问题分别决定**采样、展示和唤醒**。Attention 是独立的信息选择算法，长期维护一张稀疏的加权关系图。图记录对象、任务和事件之间的联系，供算法在当前情境下评估信息的重要度。该算法不使用神经网络。

**实现现状。** 按 `main-refactor` 的 `40913eb0e` 核对，生产代码已有信息标签，通用结果附加与 MCP 嵌套展示已接通。[工程清单](../settings.gradle) 还没有 `:attention`，也未见读取这些标签的 Attention 采集器。

**已明确的边界。** 第一期先确定 `capture`、`sampling` 和 `information`，让同一条信息从来源到后果可以追溯。后续由 `focus` 评估关注程度。过滤、排序、补缺与唤醒可以独立组合。Attention 提出唤醒，Agent 决定何时发起请求和实际递交什么。图的具体实现、计算公式、阈值和接线方式留待讨论。

## 先走一遍例子

假设本轮已装配并允许使用感知和移动工具。

1. 模型通过 `perception` 观察附近。感知给一只铁傀儡签发 `reference_id`。MCP 回执与底层查询呈现同一次采样，保留两处来源。若之后又观察到它，那是新的观测，仍可能属于同一段状态。
2. 模型用该引用调用 `move_to`。感知解析引用，行为负责接近目标。此时才有“靠近这只铁傀儡”的证据。若两次独立选择都指向它，期间内部算路十次，仍只记两次选择。仅凭出现过铁傀儡，不能推断模型想靠近或避开它。
3. 目标长时间没动，可以减少重复展示。若它走到另一处，先复查位置和可达性。新方位若已随回执保留在本轮请求中，就无需重述。缺少的变化可以通过 `append` 随下一轮送达。
4. 如果变化可能在下一轮前影响当前任务，Attention 给出唤醒理由和有效期。Agent 可能合并到即将发出的请求，也可能因授权或预算拒绝。移动是否重规划、停下或完成，始终由行为模块判断。

这里的“避开”仅举例说明关系方向。现有 [移动入口](../an-behavior/src/main/java/mcbot/aniruf/behavior/move/mcp/MoveMcpController.java) 支持凭引用接近目标，未提供避让参数。

## 模块索引

按 [A/B 约定](../docs/module-structure.md)，拟以 `attention` 为 A。下表每行列出一个可独立讨论的 B。各 B 的输入输出实体归本能力的 `domain/`。

| 阶段 | 拟议 B | 输入和依赖 | 输出 |
| --- | --- | --- | --- |
| 第一期 | `capture` 采集 | 模型工具选择、调用切面、任务与事件回调 | 可追溯到根调用和执行阶段的记录 |
| 第一期 | `sampling` 采样 | 独立基线、复查需求、查询预算与能力侧读口 | 采样计划、带时间与覆盖范围的快照 |
| 第一期 | `information` 信息整理 | 两路记录、语义标签、对象身份和证据 | 当前关系图、历史与统计 |
| 后续 | `prediction` 预测 | 历次快照、任务目标、可选的平台推演结果 | 有条件、有时限的事件预测 |
| 后续 | `focus` 关注 | 局部关系、变化、预期、任务进展和展示记录 | 重要度及原因、复查建议、原回执可选条目与新增候选的保留建议和顺序 |
| 后续 | `append` 补缺 | 候选事实、本轮视图、剩余预算 | 建议补充的内容及待确认清单 |
| 后续 | `wake` 唤醒 | 重要度、影响时限、预计下次请求机会 | 合并后的唤醒提议、关联事实、理由和有效期 |

## capture 如何追踪一次选择

### 现有接点和采集建议

观察范围覆盖所有涉及 Minecraft 的数据。模型主动选择的 MCP 工具和切面看到的底层调用会重叠。前者交代模型问了什么，后者补充真实参数、内部观察和执行结果。二者通过调用关系关联，避免按工具名或 Java 方法名编写关注规则。

| 现有位置 | 建议记录的时点 | 只看这个位置会漏掉什么 |
| --- | --- | --- |
| [QueryLoop](../agent/src/main/java/mcbot/agent/runtime/QueryLoop.java)、[AgentToolExecutor](../agent-integration/src/main/java/mcbot/agent/integration/mcp/AgentToolExecutor.java) 与 [McpToolDispatcher](../mcp/src/main/java/mcbot/mcp/dispatch/McpToolDispatcher.java) | 模型选出工具时记根调用。区分被拦截、通过目录与权限检查、实际派发和协议返回。`callModel` 与外部 `call` 分开标来源 | 单看派发会漏掉先被 Agent 拦截的选择。外部 MCP、后台采样和内部重试都不能增加模型选择次数 |
| [AnirufQueryQueue.submit](../aniruf/src/main/java/mcbot/aniruf/query/AnirufQueryQueue.java) | 入口冻结请求，创建并登记查询任务后记受理。跟踪分片采样和 future 的正常、异常或取消终态 | 未绑定、准备失败或队列满可直接返回失败的 future。拿到 future 无法证明已受理。任务清理后再轮询可能错过终态 |
| [BehaviorRuntime](../an-behavior/src/main/java/mcbot/aniruf/behavior/runtime/BehaviorRuntime.java) 与 [MoveTicket](../an-behavior/src/main/java/mcbot/aniruf/behavior/move/domain/MoveTicket.java) | 有任务 ID 表示受理。拒绝时 ID 为空且已有结果。受理后沿 `completion` 取 `MoveResult`。移动入口的 `replyFor` 再投影成 `WalkResult` | 只看方法返回会把票据当终态。把协议视图再算一次会重复记录。派发超时也不能证明身体未动 |
| [ToolCallRunner](../agent/src/main/java/mcbot/agent/runtime/ToolCallRunner.java) 与 [ConversationWindow](../agent/src/main/java/mcbot/agent/context/ConversationWindow.java) | 关联原回执、预览、最终请求和投递结果 | 原结果中有某个字段，不能保证模型请求中仍有这个字段 |

[AnirufResult](../common/src/main/java/mcbot/common/aniruf/AnirufResult.java) 继承 [AnirufParam](../common/src/main/java/mcbot/common/aniruf/AnirufParam.java)，两者共享可空的 `timestamp`。切面应按**方法入口、返回、抛错和异步完成**明确记录阶段。`instanceof AnirufParam` 同样会命中结果，时间戳也没有阶段语义。

建议沿调用传递会话、绑定世代、来源、根调用、当前调用与父调用标识。入队后再关联队列来源、任务 ID 和运行轮次，采样时另记维度、采样 tick 与覆盖范围。跨线程或跨 tick 时由请求、票据与回调携带这些标识。来源由发起侧提供，不能信任工具参数中的自报来源，也不能只靠线程局部变量恢复。同一 UUID 重新绑定也开启新世代，旧结果不能更新新身体。

**显式选择、纠正和默认值分开。** [感知入口](../an-perception/src/main/java/mcbot/aniruf/perception/mcp/PerceptionMcpController.java) 将工具参数组合成 `PerceptionParam`。[参数纠正](../an-perception/src/main/java/mcbot/aniruf/perception/mcp/compat/PerceptionArgumentCompat.java) 可以补上缺失的 `sections`，[PerceptionSurvey](../an-perception/src/main/java/mcbot/aniruf/perception/survey/PerceptionSurvey.java) 可以为未指定的 `radius` 取默认值。结合 [PerceptionResult](../an-perception/src/main/java/mcbot/aniruf/perception/survey/domain/PerceptionResult.java) 中的 `applied`、`issues` 对照原始输入与实际生效的参数。即使最终数值相同，只有模型明示的值能作为其主动选择的证据。

建议工具回执沿用本次查询的事实标识。后续移动中的路线查询另有调用标识，父调用指向发起它的移动，根调用仍指向模型这一次移动选择。

只拦截基类或 MCP 入口仍会漏掉普通参数、嵌套字段、直接调用、[EntitySnapshot](../platform/api/src/main/java/mcbot/platform/api/entity/EntitySnapshot.java) 这类独立视图和平台事件。建议核对涉 MC 的入参、结果、采样及事件出口，在缺口处由所属能力提供脱离现场的事实。无标签的数据也进入采集范围。采集失败只记录缺口，不干扰原调用。Attention 自己发起的复查只补事实，避免触发递归复查。

### 信息标签只补充语义

[common/information](../common/src/main/java/mcbot/common/information) 中的 `MethodTag` 和 `ParamTag` 带中英文名称。生产方法已用 `@InfoMethod` 描述信息的主题与性质，参数、结果及嵌套字段已使用 `@InfoParam`。例如感知返回的引用标为 `REFERENCE`，传给移动入口时又有 `TARGET` 角色。只有结合来源与调用阶段，才能区分模型选定目标和后台查询读到同一引用。

**待议的公共元数据。** 标签可按主题、空间、身份、关系等类别分枚举文件。Java 注解的枚举成员须声明具体类型，可分组声明并映射到稳定标识。标签间的关联度、方向和适用范围可由公共元数据描述。插件可按模组命名空间注册额外标识与映射。后续自动打标要保留来源和依据，不能覆盖明确标注。无法消解的冲突保留分歧，等待复查。

## sampling 在没有调用时也持续观察

[ForgePlatformEvents](../platform/forge/src/main/java/mcbot/forge/ForgePlatformEvents.java) 在服务端 tick 末依次推进行为准备、`AnirufSession.tick` 和查询队列。第一期要在同一会话生命周期安排独立的低成本全局采样，即使模型休眠、没有任务或当前关注点很窄，也保留自身、周边和环境变化的基本覆盖。任务目标变化或观测出现疑点时，在预算内调整局部复查周期。解绑后停止身体采样并清理过期工作。无需接管 tick driver 或向 `AnirufTickSink` 提交动作。

- **读取现场。** 复用 [现有查询装配](../platform/forge/src/main/java/mcbot/forge/aniruf/ForgeAnirufQueries.java)。`aniruf` 提供身体状态，`an-perception` 提供场景与引用，`an-navigation` 提供地形和可达性。能力通过 `platform/api` 访问游戏，绑定身体走 `EntityRead`，其他玩家走 `PlayerRead`。引用有效性由 [SceneReferenceResolver](../an-perception/src/main/java/mcbot/aniruf/perception/scene/SceneReferenceResolver.java) 判断。
- **复用采样。** 优先复用同一绑定、同一 tick、相同有效参数的 [QueryFrame](../aniruf/src/main/java/mcbot/aniruf/query/QueryFrame.java) 不可变采样。合并重复复查，每个分片分别记采样时间和覆盖范围。
- **补足任务上下文。** `capture` 追踪 Hook、预设行为、查询三类任务的生命周期，`sampling` 对照只读快照补充目标、阶段与进度。未接入的来源记未知。[SessionTaskCoordinator](../task/src/main/java/mcbot/task/scheduler/SessionTaskCoordinator.java) 支持三种来源，当前行为和查询各持有自己的协调器。[HookRuntime](../an-hook/src/main/java/mcbot/aniruf/hook/runtime/HookRuntime.java) 有采样和信号分发，当前 Forge 主链未见其统一挂载。信号出现、任务运行、当帧动作获选和操作生效分别记录。

## 计算预算与多核调度

**第一版的首要约束是主线程不等 Attention。** 即使后台完全停顿，游戏、任务和 Agent 的正常回执都要继续。读取方直接取最近发布的只读快照。快照缺失、过期或与当前绑定、任务不匹配时，保留原回执，跳过依赖这份快照的处理。下面是设计目标，尚未实现或压测。

### 每个 tick 只做能限制成本的工作

[QueryLimits](../aniruf/src/main/java/mcbot/aniruf/query/constant/QueryLimits.java) 默认每 tick 共享 2048 个采样单位，每个请求的分片上限为 256 个单位。单位表示估算成本，不能据此推算耗时。例如 [NearbyScan](../an-perception/src/main/java/mcbot/aniruf/perception/nearby/NearbyScan.java) 限制候选数量，但 [ForgeWorldEntitiesRead](../platform/forge/src/main/java/mcbot/forge/world/entities/ForgeWorldEntitiesRead.java) 先调用 `level.getEntities` 取得范围内的候选，再限制返回条数。密集场景下，即使只取十条，前面的扫描也可能很贵。

- **读取前检查预算。** 所有 Attention 来源合计限制每 tick 的新增耗时、记录数和复制字节数。计时只能阻止下一次读取，无法中断已开始的扫描。单次成本无法限制时，复用已有结果、分片续读或跳过并记缺口。保留独立基线额度，不让额外复查挤占正常查询。
- **切面只摘取必要字段。** 预先缓存注解解析结果，优先在批次边界采集。[AnirufQueryQueue](../aniruf/src/main/java/mcbot/aniruf/query/AnirufQueryQueue.java) 在 tick 内调用 `reply.complete(result)`，同步回调也要遵守上述预算。主线程不递归复制结果、不遍历关系图、不做持久化。
- **投递有界且不等待。** 主线程尝试写入有界缓冲区，不能等锁、等空位或在拒绝时接手后台计算。积压时合并连续位置和重复声音，保留趋势，优先留出空间给进入、离开和任务终态。仍然丢失时标记来源与缺失时段，恢复后按预算复查。缺口期间不能推断目标已离开或一直未变。

### 增量计算的时间与空间复杂度

新证据、目标改变和复查到期才触发局部计算。衰减在下次访问时按时间差求值，到期检查和清理分批推进。**继续观测与展示分别分配预算。** 例如玩家刚靠近作业区，可以提高复查频率，等确认会影响任务再提醒模型。

| 操作 | 预计复杂度 | 成立条件 |
| --- | --- | --- |
| 主线程摘取和投递 | 单条定长记录尝试投递 `O(1)`，每 tick 合计 `O(H + B)` | `H` 为实际切面命中次数，`B` 为摘取的定长记录数。单次检查成本有界，现场读取成本另计。即使缓冲区已满，逐实体切面仍有命中成本 |
| 局部关系更新 | 平均 `O(D × C)` | 本轮处理 `D` 条变化，每条最多检查 `C` 项。假设哈希索引平均常数时间、每项判断成本有界 |
| 关注传播 | 每轮 `O(L)` | 限定起点数量，最多两跳，所有起点合计检查至多 `L` 条边。按邻接表直接访问，逐边处理成本有界 |
| 选出前 `K` 项 | `O(P log(K + 1))` | 从 `P` 个有界候选中用大小为 `K` 的最小堆选取，`K ≥ 1` |
| 活跃图占用 | 空间 `O(N + E)` | `N` 个活跃节点、`E` 条边，单项大小和索引数有上限。活跃图设容量，历史另存，队列和在途快照分别限量 |

限额从**检查候选时**开始计算。即使五千棵树共享同一标签，也只按空间和任务索引读取有限候选，不能先展开五千项再截断。未查完的范围保留游标和覆盖标记。上述上限按整轮共享，增加工作线程不增加预算。

### 单写入、多核计算

[TerrainSampler](../an-navigation/src/main/java/mcbot/aniruf/navigation/terrain/TerrainSampler.java) 已将部分快照计算交给查询队列，默认有两个查询工作线程。Attention 还要给游戏和现有计算留出 CPU 余量。

1. **分批。** 由一个后台写入者维护活跃图，只把受影响的局部只读快照交给 Attention 内部共享的有界工作线程池。同一 Aniruf 的不同对象也能并行分析变化、查找关联或计算预测。工作线程不持有会话、现场读口或世界对象。
2. **合并。** 工作线程只返回增量。写入者按绑定世代、任务轮次和所依赖的证据版本核对，仍有效的结果可以先合并和发布，无需等最慢的预测。冲突或过期的增量丢弃，仍有需要才重新计算。合并与发布也分批限量，避免每轮复制全图。
3. **调节。** 空闲时线程休眠。tick 耗时上升或积压持续增长时，降低普通复查频率、缩小传播范围、延后历史统计和远期预测，优先保留基线与关键变化。负载恢复后逐步恢复计算额度。

压测起点建议将 Attention 在主线程每 tick 的新增耗时 **P99 控制在 0.2 ms 以内**。计算线程上限可配置，初值取可用逻辑处理器数的四分之一，向下取整且至少为 1。线程数只能限制并行度，实际 CPU 占用和快照延迟需要一起测量。

## information 如何维护动态关系

### 当前图、历史和统计各回答什么

| 逻辑数据 | 要回答的问题 | 保留内容 |
| --- | --- | --- |
| 当前图 | 此刻哪些信息相互关联？ | 活跃的对象、任务和事件节点，有方向、适用范围和有效期的关系 |
| 历史 | 当时知道什么，后来发生了什么？ | 关键时刻的局部快照、带版本的变化增量、采样与展示条件、选择和后果 |
| 统计 | 同样条件下通常怎样？ | 背景频率、持续时间、变化速率、独立选择和任务受影响的记录 |

三者是逻辑分工，存储格式待定。当前图可以淡化或移除过期关系，回放不能依赖今天的图或今天的统计值。

**节点与身份。** 对象保留原生注册表、条目键和动态标签，另记身份与位置。在同一会话和绑定世代内，实体按维度与 UUID 区分，方块位置按维度与坐标区分。短期 `reference_id` 只用于解析，不能当永久身份。任务保留来源、任务 ID 和运行轮次。事件有独立的发生标识，同一次横穿被连续观测多次仍是一个事件。

**属性与变化。** 以同一名玩家为例，位置是属性，在作业区停留是一段状态，进入和离开是各自可追踪的事件。比较属性的变化量、单位时间内的变化率和相对当时预期的偏差。覆盖不足时保留未知，不能把没再看见解释为已离开，也不能把采样空白算入持续稳定时间。

**关系与证据。** 每条关系记录起点与终点、适用情境、来源、证据版本、有效期和强弱。靠近、避开、跟随、保持、保护、需要、排除都有方向和范围。例如“保护这名玩家”不能推导出“跟随所有玩家”。前例中，模型的选择和感知解析出的目标共同支持一条从移动任务指向铁傀儡的“靠近”关系。任务结束后这层关系可以失效，铁傀儡的位置仍按自己的采样时间更新。

可从空间或时间邻近、语义标签、共同变化、模型独立调用、任务引用及相似历史中找出局部候选，只复查可能受影响的关系，避免全体节点两两比较。由此推测的软关联可以随证据增强、减弱或消失。玩家出现本身不足以决定提醒，需要结合他与当前目标的关系。

**事实、估计和关注分开。** 玩家此刻在路旁是观测事实，预测他会横穿路线是一项带置信度的估计，是否值得立即告知模型则取决于任务和时限。关系强弱只是评估关注的一个输入。熟悉且稳定的关系可能很强，却无需反复展示。

### 如何避免系统反复强化自己的判断

分别记录世界事实、系统干预、模型选择与后续影响。系统干预包括抽样条件、原候选、排序、过滤、追加、预算裁剪，以及最终可用信息。无法确认展示情况就记未知。**观测次数、独立事件数、模型主动选择数、实际影响任务次数分别统计。**

| 偏差来源 | 容易误判的例子 | 需要留下的对照 |
| --- | --- | --- |
| 采样 | 当前目标被反复复查，看起来格外常见 | 保留独立基线采样，记录为何采样、覆盖了哪里、哪些时段没采到。只在可比条件下估计背景频率 |
| 展示 | 铁锭被置顶，煤被裁掉，模型随后选择铁锭 | 保留两者原始候选和各自的展示机会。未展示的煤不能记为负例，铁锭被选也不能单独证明长期偏好 |
| 行动 | 伙伴主动靠近铁傀儡后距离缩短 | 联合观察双方位置、已派发动作和执行进展，避免把自身行动造成的变化归因于对方主动接近 |

当前任务可以临时增强相关信息的权重，任务结束后回落。长期倾向要结合相似情境下的背景频率、独立选择机会和真实影响评估。保留预测落空、未触发提醒和未影响任务的对照。玩家说过一句话也不能直接证明模型已理解或获准行动。

## 可回放的历史与后续神经网络

**算法独立、数据共享、架构协同设计。** 后续神经网络可以按需读取 Attention 的观测历史、派生关系、当时的预期和置信度、关注变化，以及采样与展示条件。双方无需在线互调，Attention 运行不依赖网络训练或推理。向量构造、训练、奖励设计留给网络使用方。行为倾向、参数修正、选路仍由相应能力负责。

在关键决策点保存当时可知的局部快照，后接有版本的关系和属性变化，按对象、事件与任务身份关联后续结果。记录单位、缺失原因和证据版本，区分**发生时间、观察时间和可用时间**。例如晚到的观测可以解释之前的情况，却不能写回此前模型已经拿到的输入。历史应能单独恢复当时的局部关系，即使实时图已经遗忘它们。

以两次都成功抵达的任务为例，保留沿途进展才能比较下面两种情形。

| 对照 | 决策时可用的信息 | 此后另行关联的结果 |
| --- | --- | --- |
| 玩家横穿并影响进度 | 玩家正在靠近路线，当时预测可能相交，记录依据与置信度 | 玩家横穿，伙伴一度停下，进度延后，最终抵达 |
| 玩家未影响进度 | 类似位置和运动趋势，同样保留当时预期 | 玩家转向，伙伴持续前进，最终抵达 |

这些是假设的回放用例。不能只凭最终成功抹掉过程差异，也不能用后来是否横穿替换当时的预测。预期是否落空与任务是否受影响要分别核对。

## focus 如何分配关注

对每条信息说明它与当前目标的关系、变化幅度、证据可靠性、错过的影响和可等待的时间。习惯化按具体属性或关系以及持续验证的时长判断。例如持续确认玩家在附近，可以逐渐减少对这一状态的重复提醒。他开始横穿路线时，位置与任务的关系改变，值得重新注意。目标改变、趋势反转、预期落空也可以恢复关注。反复主动查询可以提示需要缩短复查周期，复查频率与展示频率分别决定。

**预测。** [EntitySimulation](../platform/api/src/main/java/mcbot/platform/api/entity/simulate/EntitySimulation.java) 默认关闭，只支持服务端线程上的非玩家活体推演。即使开启，恢复该实体的数据和随机状态也无法撤销世界、其他实体或网络副作用，不宜纳入常驻采样。涉及玩家的事件由 Attention 基于连续快照、目标和运动趋势估计。预测须列出证据、成立条件、有效期和不确定性。缺少证据就标未知，过期或被实测推翻即撤销。

### 同一份重要度，分开做决定

建议在 Agent 做通用长度截断**之前**，由 `focus` 一起评估原观察列表中的可选条目和新候选，给出保留建议与统一顺序。Agent 只调整供模型阅读的视图，保留原始回执、模型明确所问、必要证据和覆盖标识。若位置或顺序本身有业务含义，按能力提供的约束保留。因关注度省略的条目也要标明，避免模型把筛选后的列表当作完整观察。

| 决定 | 可以单独发生的情形 |
| --- | --- |
| 复查 | 目标刚消失在视野外，先增加采样，暂不声称目标已离开 |
| 过滤 | 附近列表很长时，收起与任务无关的重复项，淘汰已过期的补充项 |
| 排序 | 观察列表已有目标时，将它排在前面，其他有效条目仍可保留 |
| 追加 | 有新证据，且等得到正常请求，随该请求补充 |
| 唤醒 | 影响可能早于下一次正常请求，即使事件已进入候选列表也要独立判断。下轮时间未知时显式保留不确定性 |

这些决定可组合。例如目标已经进入作业区，原观察里证据齐全，可以唤醒并将目标排到前面，同时让 `append` 返回空。若只缺少它与当前任务的关系，则仅补这层关系。这些决定都不改变 [任务优先级、资源仲裁和当帧动作](../docs/task-scheduling.md)。紧急变化需要立即由玩法处理时，原有 Hook 和行为逻辑仍可独立响应。

## 内部工具 append 怎么工作

### 已有的结果附加机制

[通用设计稿](../common/resultappend/README.md) 对应的实现位于 [common/result/append](../common/src/main/java/mcbot/common/result/append)。MCP 为每次派发创建 [ResultAppendScope](../common/src/main/java/mcbot/common/result/append/ResultAppendScope.java)，按 `BasicResult` 对象身份关联附加项，在同一目标内按 `source` 和 `id` 去重。派发结束时冻结后交给 [ModJson](../mcp/src/main/java/mcbot/mcp/wire/ModJson.java)，可以在嵌套结果上输出 `append`、`append_2` 等展示字段。

例如 [派发测试](../mcp/src/test/java/mcbot/mcp/dispatch/ResultAppendDispatchTest.java) 中的用法可以概括为 `scope.append(scene.getNearby(), note)`，其中 `note` 是一条附加关系。它只指向本次派发里那个具体的附近结果实例。这个临时对象身份不能用来识别跨 tick 的同一实体或事件。

[ResultAppendManager](../common/src/main/java/mcbot/common/result/append/ResultAppendManager.java) 支持置于主体之前、之后或指定可见字段之前（`BEFORE`、`AFTER`、`AT_FIELD`），同一位置按优先级排列。可选的过滤和重排策略受各项声明约束，不能跨过固定项重排。这个能力已存在，Attention 的选择策略尚未接入。

**MCP 写出后仍可能不可见。** 公屏路径中，[PublicToolReceipts.checked](../agent/src/main/java/mcbot/agent/runtime/PublicToolReceipts.java) 会读取移动回执，再通过 [MovementReceipts.project](../agent/src/main/java/mcbot/agent/tool/MovementReceipts.java) 重建展示内容，只用于展示的额外附加字段会被省略。其他回执也可能在预览和窗口预算裁剪时丢失细节。不能根据 MCP 已经写出字段就记为模型已收到。

### Attention 的补缺提案

拟由 Agent 在准备模型请求时调用内部 `append`，给**本次实际可见的内容**补缺。它不进入 MCP 工具目录，不制造模型调用、玩家发言或工具回执。旧的 `ResultAppender` 和 `ResultAppenders` 已由 `6e6c0c14` 移除，仍可参考其中的失败恢复思路。

1. **确定候选。** Attention 给出与会话和绑定匹配的事实、证据、版本、有效期及推荐顺序。状态按对象和属性取最新有效版本，例如同一实体的当前位置。事件按来源和发生标识区分，例如同一玩家先后两次进入作业区。多个视图引用同一事件只保留一次，同名事件不能直接合并。
2. **先排好原请求。** Agent 做授权、脱敏和回执校验，按 `focus` 的建议整理可选条目，再做通用预算裁剪。保留模型主动请求的答案、调用与回执配对、任务终态和必要限制。传给 `append` 的是当前请求中已有的事实标识、版本和可用空间，不能把原始大结果当作模型视图。
3. **比较差异。** 建议在回执投影、预览和窗口裁剪时跟踪保留下来的字段。若本轮只剩铁傀儡的类型，仍可补充最新方位。若方位已在最终窗口中，就省掉相同信息。上轮送达过的状态本轮仍可能已被裁掉，可按当前需要再次补入。已确认的同一次事件避免重复提醒。
4. **按预算试放。** Agent 将候选作为带来源的独立补充信息放进待发请求，复核实际长度、授权、绑定、时效和覆盖。窗口重算后重新比对，空间不足就缩减或放弃补充项。不得挤掉原有证据、恢复受限字段、用预测替代实测或改写已发出的请求。
5. **按实际投递结算。** 以请求标识记录最终保留的事实版本和事件标识，包含本就由回执传达的部分。只有获得对应请求的成功证据才确认送达。生成候选、放入草稿、写入历史均不算。确认只表示该请求携带这些信息，无法证明模型理解了它们。

**两种截断要分开。** 现在 `PerceptionSurvey` 用 `truncated` 表示采样或结果列表受限，[ToolReceiptPreview.fit](../agent/src/main/java/mcbot/agent/runtime/ToolReceiptPreview.java) 在超出预算时也会生成带 `truncated` 的摘要。仅凭摘要无法还原原始覆盖范围。建议感知记录实际观测范围，Agent 另记预览和窗口删掉了什么。用一份完整长回执和一份采样受限的短回执对照验证，二者都不能据此断言某个目标不存在。

**投递失败如何处理。** 现有 `QueryLoop` 在 `ConversationWindow.forQuery` 后调用 [QueryModelClient.complete](../agent/src/main/java/mcbot/agent/provider/port/QueryModelClient.java)，尚无逐条投递确认。可讨论先以匹配请求的成功响应作为保守证据。明确未发出或投递失败时释放占用，下次只重试仍有效的补充项。超时且结果不明时单列为待核实，用相同事件标识防重。迟到的确认只结算对应版本，不能清掉更新的状态。整个过程不重放原工具或任务。

## 谁接收唤醒，怎样隔离依赖

唤醒实体及其字段由 `attention/wake` 维护，说明会话与绑定、受影响的对象或任务、触发证据、为何等不及、何时失效。同一原因反复出现时合并，风险解除时撤销。Agent 的专用适配负责检查当前会话、玩家授权、正在进行的请求和剩余预算，返回合并、另起请求、延后或拒绝及原因。请求发出后才观察到的变化只能进入后续请求。接收唤醒、实际发出和确认投递分别记账。

**当前工程依赖。** [agent](../agent/build.gradle) 以 `api` 引用 `:mcp`，[mcp](../mcp/build.gradle) 不再反向依赖 `:agent`。[an-perception](../an-perception/build.gradle) 以 `compileOnly` 引用 `:mcp`。[agent-integration](../agent-integration/build.gradle) 依赖 Agent 和 MCP，负责将 `AgentToolExecutor` 等适配器接入会话。原先设想的经 MCP 返回 Agent 的工程依赖链已不成立。

**拟议分工。** Attention 通过有界快照和明确的来源记录接收事实，输出排序、保留、补缺或唤醒建议。采样实现留在能力侧，Agent 管请求，装配层连接两端。通用层保留元数据与结果附加机制，关系图与关注判断归 Attention。暂不确定接线位置和 Gradle 依赖，不引入神经网络依赖。

## 下一步讨论与验证

优先讨论两个问题。其一，`information` 如何限定局部候选、随证据更新或遗忘关系，并用在线增量统计估计背景频率。其二，`focus` 如何综合关联、变化、预期偏差和任务时限，怎样确定习惯化时间、复查周期与预测校准方式。具体算法、采样预算、历史格式、投递确认和唤醒授权仍待定。

下面是待验证的场景，尚未进行回放或游戏实测。

| 场景 | 应当观察到的结果 |
| --- | --- |
| 未打标的查询被拒绝，另一次受理后取消 | 两次都有记录，拒绝者没有运行阶段，取消者无成功结果 |
| 同一目标两次独立选择，内部算路十次，期间重绑同一 UUID | 计两次选择，保存子调用证据，旧世代结果不会唤醒新身体 |
| 将同一段采样记录重复回放十倍，时间和覆盖不变 | 不凭空增加独立事件、主动选择、影响任务次数、关注或唤醒机会。后续训练权重也应保持不变 |
| 交换铁锭和煤的展示顺序，另做只显示一项的对照 | 可追溯各自的排序与展示机会。不能把排序造成的差异直接累计为长期偏好，未展示项不作负例 |
| 不启动 Attention，按历史还原玩家横穿前的局部关系，再删去未来记录重新还原 | 两次所得的当时输入相同，仍能解释当时的证据与预期。保留后续记录的版本可另行对比进度 |
| 模型空闲，模拟开关关闭，采样预算紧张 | 基线采样继续，高开销查询可延后，覆盖不足保持未知，后台不读世界 |
| 暂停后台直至缓冲区满，再恢复 | tick 与正常回执不等待，队列保持有界，丢失可追溯，恢复后不一次性补算全部积压 |
| 在相同高密度场景下对照关闭、单线程和多线程 | 核对每轮候选与边的实际访问数，记录主线程新增耗时 P99、整体 tick 耗时、CPU 占用、积压与快照年龄，验证并行收益和降级时机 |
| 同一身体分两批计算，旧预测在新一轮任务开始后返回 | 新观测可先发布，旧结果不能覆盖新证据、修改新任务或触发过期提醒 |
| 同一回执先完整保留，再因预算裁剪，补充请求失败后重试 | 完整时不重复，裁剪后按缺失字段补充，失败不记送达，重试不重做动作 |
| 熟悉的玩家进入作业区，Agent 正在请求或没有授权 | 重要度随关系变化恢复，唤醒有明确理由。请求不被改写，拒绝有记录，不越权发送 |

## 历史检查记录

以下记录来自 `main-refactor` 的 `cfc42a4b` 及当时的在途改动。按[职责边界](../docs/module-boundaries.md)静态核对了感知、行为、Agent 回执与历史消费链。链接指向当前文件，结论以当时的基线为限。

**1. 感知对同一位置使用了不同的采样帧。** [PerceptionSurvey](../an-perception/src/main/java/mcbot/aniruf/perception/survey/PerceptionSurvey.java) 的 `sample` 可在视觉与附近采样之间让出一帧。`project` 的附近列表用附近帧计算方向和引用，视觉列表中的 `NOT_OBSERVED` 项却用附近位置配视觉帧。[SceneObservation.summarize](../an-perception/src/main/java/mcbot/aniruf/perception/scene/SceneObservation.java) 对后者采用附近帧。引用过期又取决于签发帧。跨 tick 转头时，方向和信息新鲜度可能分歧。建议由感知统一位置和引用的帧归属，单独标明视线未命中的时刻。以分帧转头和同帧不转头对照，检查方向与引用过期时刻。

**2. Agent 重复维护移动结果的业务含义。** 移动入口 `replyFor` 已映射成功状态。`MovementReceipts.valid` 另列结果、阶段和停止原因并重新判断成功组合。`PublicToolReceipts.checked` 会将无法识别的移动回执降为未知，[PublicChatActions](../agent/src/main/java/mcbot/agent/context/PublicChatActions.java) 读历史也依赖同一判断。建议由移动能力给出稳定的完成程度和可展示证据，Agent 保留来源、结构、矛盾及历史兼容检查。验证新增合法原因能保留部分进展，伪造成功仍被拒绝。

检查时的在途改动提供了一个静态反例。[MoveRun](../an-behavior/src/main/java/mcbot/aniruf/behavior/move/MoveRun.java) 将 `TRIP_LIMIT` 与 `PARTIAL` 一起返回，经 `MoveFacts.result` 和 `replyFor` 传出。该原因当时未在 Agent 的两个允许集合中，若进入已识别移动的公屏校验路径会降为 `UNKNOWN`。这项推演不代表已发生线上故障。

**3. Agent 计算剩余行程并改写派发参数。** [PublicActions](../agent/src/main/java/mcbot/agent/runtime/PublicActions.java) 的 `trackWalkRemainder` 和 `trackDirectedRemainder` 用请求距离扣除进展，正向进展缺失或非正时改用总位移。`ToolCallRunner.execute` 再调用 `normalizeMovementArgs` 限制下一次距离。建议由移动能力给出可继续的范围，Agent 保留调用预算和防重。Attention 需将原始选择与实际参数关联成同一次意图。用部分前进和仅有横向位移的回执对照，验证不会凭位移推断可安全续走，调用上限仍生效。

**装配差异已消除。** 当时的[工具贡献清单](../an-perception/src/main/resources/META-INF/mcbot/tool-contributions.txt) 登记 `PerceptionMcpController`，[ForgeConsoleRuntime](../platform/forge/src/main/java/mcbot/forge/console/ForgeConsoleRuntime.java) 提供 `SceneMcpController`。到 `40913eb0e` 已改为提供 `PerceptionMcpController`。运行时仍须区分实例装配、模型可见目录、派发授权和实际执行。
