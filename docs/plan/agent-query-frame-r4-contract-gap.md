# R4.0 查询帧契约差距分析（只读）

**基线**：`main-refactor` @ `80fc411b8`（R0～R3 联合合入后）  
**权威契约**：[agent-query-frame.md](./agent-query-frame.md)  
**范围**：`agent`、`agent-integration`、`attention`、`task`、`common`（只读检索）  
**状态**：R4.0 **契约审查决议已收口**（见下表）；差距条目仍描述基线代码，**不含 Java 实现建议**（M4/M5 保持冻结）。R4.1 设计/接口派工见 [agent-query-frame-r4.1-task-breakdown.md](./agent-query-frame-r4.1-task-breakdown.md)。

---

## R4.0 契约审查决议（已决议）

下列四项自 [不确定性](#不确定性) 收口；实施与测试夹具以本表与 [agent-query-frame.md](./agent-query-frame.md) 对应章节为准。

| ID | 主题 | 决议 | 权威章节 |
| --- | --- | --- | --- |
| **D-R4-1** | 结构化现场与保护分池 | 预算与保护显式拆分 **`P_trigger` / `P_work` / `P_tool` / `O` / `H`**：`P_trigger` 仅含玩家原文（若有）与最小环境触发锚点；`P_work`、`P_tool` 承载工作链与工具链已钉住的必要证据；`O` 为可裁剪现场正文（含经 **同一结构化契约** 投递的观察载荷）；`H` 为可选回忆/摘要。同一逻辑事件（同一 canonical event / association key）在保护集、tool 侧车、现场池、回忆中 **只计一次** 窗口成本；不得因回执 + `structuredFacts` + 印象三通道重复计费。结构化 must-keep **不**整体升级为 `P_trigger`；被工作/工具显式引用的块进入 `P_work`∪`P_tool`，其余默认可入 `O` 并按分级 A 剥离。 | [agent-query-frame.md §3](./agent-query-frame.md#3-现场与历史怎样共用窗口) |
| **D-R4-2** | 唤醒端口与模块边界 | 端到端：**`attention` `WakeProposal`（提议 DTO）→ `agent-integration` 绑定/会话/授权/忙闲校验与适配 → `agent` `QueryTrigger` + `QueryFrame` 消费契约**。`agent` **不得** import attention 类型或持有 attention DTO；R4 仅冻结 **Agent 侧消费面** 与 integration **适配面**（含三态：提议已接收 / 请求已发送 / 投递已确认）。R4 测试用 **假提议源**；R5 再接 attention 生产唤醒。 | [agent-query-frame.md §2](./agent-query-frame.md#2-谁决定何时冻结) |
| **D-R4-3** | 发言身份契约时点 | **独立发言身份分类在 R4.1 设计冻结**：`玩家` / `Agent` / `环境触发` / `工具结果`（及既有 `沉默`、`仅动作` 分账）。投影与授权路径须可区分来源；**环境触发与工具结果不得伪造成玩家**（含 supplier user 角色仅作传输封装、禁止反写玩家事件）。Transcript **持久化编码与旧档兼容** 仍归属 **R4.4**；R4.1 帧与端口须预留身份字段，避免与 R4.4 归档决策冲突。 | [agent-query-frame.md §4](./agent-query-frame.md#4-哪些内容进入聊天骨架) |
| **D-R4-4** | 世代与修订独立 | **`lifecycle.generation`**、**`sessionGeneration`**、**`bindingGeneration`**、存档 **`revision`** 职责独立，**禁止**由其一推导或替代另一。检查点：入队、组帧、发 tool、异步结果提交前分别校验适用世代；`revision` 仅用于快照/后台结果是否仍匹配（`through` / `boundary`），不得充当 generation。职责表见下节。 | [agent-query-frame.md §2「世代与回写」](./agent-query-frame.md#2-谁决定何时冻结) |

### D-R4-4 · 世代与 `revision` 职责表

| 字段 | 维护方 | 失效范围（契约） | 不得 |
| --- | --- | --- | --- |
| **`lifecycle.generation`** | `agent` 会话生命周期（`PublicChatLifecycle` _ticket） | 中止在途 `QueryLoop`、队列 Runnable、未确认的 turn 提交 | 替代 `sessionGeneration` 或清空 unrelated 租约 |
| **`sessionGeneration`** | `agent` `ContextProtection` / 存档轮换 | 旧会话待处理提议、查询、回调；不匹配的保护租约与印象代际 | 假定身体已重绑；不得单独充当身体失效 |
| **`bindingGeneration`** | `agent-integration` 观测来源（`ObservationSource` 等） | 旧绑定下的提议、现场引用、在途身体侧结果 | 清空公屏历史；不得 bump `sessionGeneration` |
| **`revision`** | 存档检查点 / catalog | 判断帧与 transcript **快照**是否陈旧 | 替代任一 generation；取消/停服后不得用 revision 放行迟到模型请求 |

---

## 结构化现场投递（现有通路，供 R5 唤醒复用）

避免 R4/R5 再造「第二条现场管道」时，应延用 **查询内工具/视觉链** 已有事实投影：

| 阶段 | 位置 | 行为 |
| --- | --- | --- |
| 被动 | `AgentToolExecutor.initialImage` | `ObservationFactProjection.fromPassive(idleVision)` → `structuredFacts`，`refreshStructuredPack()` |
| 主动 | `AgentToolExecutor.publicView` | `PerceptionResult` → `fromActive` → `structuredFacts`；`AttentionFocus.project` → `VisualSample` |
| 打包 | `StructuredObservationPackBridge.fromSnapshot` | `Snapshot` + 可选 `VisualSample` + `structuredFirstDelivery` → `StructuredObservationPack` |
| 请求内预算 | `ObservationDeliveryDecisions.structuredFirst` | 决定是否先结构化、后图 |
| Agent 窗口 | `QueryLoop` + `StructuredObservationDelivery` | `pin` 到末条 tool 回执；`wireCopy` 追加 `<structured_observation>…`；`requireMustKeepFits` |
| 印象（非窗口） | `QueryLoop` → `PublicChatQuery.stageObservations` → `PublicChatSession.stageObservations` | turn 结束 `journal.rememberObservations(sessionGeneration, cues)` |

**契约对齐点**（[D-R4-1](#r40-契约审查决议已决议)）：现场正文已通过 **tool 回执侧车**（`structuredFacts` → `StructuredObservationPack`）进入模型视图，而非 `current_message` 信封。R4/R5 **不得再造第二条现场管道**；唤醒与查询内感知 **统一汇入 `observations[]`（`O` 池）** 与同一结构化载荷契约，成本按 **同证只计一次** 归入 `P_tool` 或 `O`，而不是写入玩家行或伪造 `PublicChatInput`。

---

## 1. 查询帧

### 现状

| 证据 | 说明 |
| --- | --- |
| `agent/.../session/domain/PublicChatFrame.java` | `current: PublicChatLine` **非可空**字段；无 `playerMessage?`、`observations[]`、`trigger` |
| `agent/.../session/PublicChatSession.java` `begin` | 必经 `transcript.appendPublic(user, …)` + `new PublicChatFrame(player, …)`；注释写明「Begin persists the exact player line」 |
| `agent/.../context/domain/PublicChatInput.java` | 构造依赖 `stampedLine`；无「仅环境」入口 |
| `agent/.../runtime/PublicChatQuery.java` `begin` | `PublicChatInput(options.getUserText(), …)` → `session.begin`；末条 user 为 `PublicChatProjection.current(frame.getCurrent(), …)` |
| 同上 `reply` L328+ | `PublicChatReplyParser.parse(raw, frame.getCurrent().getSender(), …)`；`frame.getCurrent().getUuid()`（Lua） |
| 同上 `protectToolBatch` L211+ | 保护集注入 `frame.getCurrent().getUuid()` |
| 同上 `conversationIndex` / `guardModelRequest` | 依赖 `frame.getCurrent().getUuid()` 定位/钉住当前句 |
| `agent/.../context/PublicChatProjection.java` | `current_message` JSON 由 `PublicChatLine` 组装；无环境模式字段 |
| `agent/.../runtime/AgentPublicChat.java` `submit` | 仅 `PlayerPublicChat` 经 `AgentChat.accept` 入队；`userText` = 盖章玩家行 |
| `agent-integration/.../chat/AgentChat.java` L76–80 | 无玩家消息则无 `submit` |
| `agent/.../runtime/QueryLoop.java` | 公屏路径 `chat.begin` 假定已有玩家信封；`imageChannel` 与 `options.getPlayerUuid()` 绑定 |

### 契约要求（摘自 agent-query-frame.md）

- 目标 `QueryFrame`：`queryId`、`trigger`、`playerMessage?`、`observations[]`、`workingContext`/`protection`、`recalledHistory`、`bindingGeneration`、`sessionGeneration`。
- 三种输入（纯玩家 / 混合 / 纯环境）；纯环境 **无发送者**，独立触发事件 ID，**不得借用上次玩家行**。
- 混合时玩家 EventId 锚定，现场 **独立字段**，不追加第二条「当前句」user 行。

### 差距

- 帧模型与组帧入口 **1:1 绑定玩家行**；无可空 `playerMessage` 或并行 `observations[]`/`trigger` 槽位。
- 解析、复读、保护、Lua 锚点、工具链保护 **均默认 `current` 存在**；纯环境查询无降级路径。
- 对外入队 **仅公屏玩家消息**；无 integration 侧「环境提议 → 组帧」API。
- `recalledHistory` 嵌在 **同一 `current_message` user 消息**内（`recalled_history` 字段），与契约「观察与回忆分栏」不一致。
- 无运行期 `queryId` 与持久 **触发事件 ID** 的显式分离（仅有 `PublicChatQuery.queryId` UUID，未挂接环境事件）。

### 验证建议

- R4.0 夹具：假端口记录三种输入；断言 **无 `playerMessage` 时** 不得调用 `PublicChatSession.begin` 现有签名且不得出现 `current_message.sender`。
- 静态清单：对 `frame.getCurrent()` / `getSender()` 调用点做 grep 回归表（`PublicChatQuery`、`PublicChatSession.finish`、`RecallOrchestrator` 入参 `current`）。
- 混合帧黄金样例：玩家原文出现次数 = 1；结构化现场仅出现在 tool 侧车或契约规定字段，不在玩家 `text` 内拼接。

---

## 2. 独立事件

### 现状

| 证据 | 说明 |
| --- | --- |
| `agent/.../context/TranscriptStore.java` | 角色常量 `PUBLIC_SILENCE`、`PUBLIC_ACTIONS`；`appendPublicOutcome` |
| `agent/.../session/PublicChatSession.java` `finish` | 沉默/仅动作/发言均要求 `frame == pending` 且 **`PublicChatTurn` 始终带 `frame.getCurrent()` 玩家行** |
| 同上 L285–286 | 无玩家可见回复且无敌作 → **直接 return**，不落库 |
| `agent/.../memory/domain/MemorySource.java` | `chat` / `action` / `observation` 分 kind；`MemoryImpressions` 校验 `action.outcomeEventId` |
| `agent-integration/.../mcp/AgentToolExecutor.java` | 观测 cue 在 **有 `player` 且 modelView** 时写入；查询结束经 `stageObservations` 批量落印象 |
| 无匹配 | 无「环境唤醒 / 触发提议」事件类型、无独立 Agent 发言 without 前置玩家 `begin` |

### 契约要求

- 发言、沉默、工具回执、查询结束 **分账**；沉默不产生空对话；仅动作仍保存真实回执。
- 纯环境查询以 **独立触发事件** 关联工作，不用发言 ID 代替动作证据。
- 环境唤醒后 Agent 发言为 **可溯源独立发言**（自有事件类型与锚点）。
- 提议、观察正文、系统诊断 **不得伪装成聊天**。

### 差距

- 沉默/动作/assistant 落库 **仍挂在同一玩家 turn 对** 上；无法表达「无玩家发问的一轮」。
- 无 **触发提议** 持久化与过期丢弃链路（attention/integration 均未实现；端口形状见 [D-R4-2](#r40-契约审查决议已决议)）。
- 独立 `PUBLIC_SILENCE` / `PUBLIC_ACTIONS` 角色 **不能在没有玩家 `begin` 的情况下单独创建**；发言身份 taxonomy 须在 R4.1 冻结（[D-R4-3](#r40-契约审查决议已决议)），持久化 R4.4。
- 观测线索进 **印象日志**，未作为带版本/有效期的 `observations[]` 事件档案。
- 工具 `queryId` + `runtimeInvocationId` 有保护语义，但与契约中的 `outcomeEventId + sequence` 及环境触发 ID **未统一建模**。

### 验证建议

- 场景：工具执行 + `<silence/>` 后 transcript 角色与 `PublicChatAction` 序列仍可恢复（现有测例扩展 **无 player 帧** 时期望失败并记入差距）。
- 归档只读：旧档 assistant 无配对 player 时恢复行为（契约要求区分合法独立发言 vs 损坏交换）。
- 提议过期：双次提交同一事件仅一条待议 — **当前无被测对象**，R4.1 先以集成测试桩标记 `@Ignore` 并记录期望端口。

---

## 3. 上下文预算

### 现状

| 证据 | 说明 |
| --- | --- |
| `agent-query-frame.md` §3 | `P′ = P ∪ P_trigger`；观察正文 **不自动**进 `P_trigger` |
| `agent/.../protection/ContextBudgetGuard.java` | `K_eff`、`C(P)` 按 **保护 eventId + tool invocation** 计；无 `P_trigger` / `O` 分池 |
| `agent/.../runtime/PublicChatQuery.java` | 超限先 `stripRecall`（剥 `recalled_history`），再 `releaseEndedWork`；钉住 `frame.getCurrent()` |
| `agent/.../runtime/StructuredObservationDelivery.java` | 结构化包 **must-keep** 跟末条 tool 回执；`receiptAllowsTrimming` 区分可裁剪回执 |
| `agent/.../runtime/QueryLoop.java` L106、L265 | `structuredFirst` 时 `requireMustKeepFits`；`pin(structuredObservationPack)` |
| `agent/.../runtime/PublicChatQuery.java` `prepareQueryWindow` | 非保护 tool 回执 **原地截断** `ToolReceiptPreview.plain` |
| 现场 → 印象 | `stageObservations` / `rememberObservations`；**不参与** `ConversationWindow.forQuery` 的 `O` 选取 |
| 被动/主动现场 | 见上文「结构化现场投递」表 |

### 契约要求

- `playerMessage`（若有）与最小环境触发原因进 `P_trigger`；观察正文、截图、对象列表 **可裁剪**。
- `O`（现场）与 `H`（历史/回忆）**共享** `K′`，过期现场剔除；保护与选取 **分级 A** 兜底 `PROTECTED_CONTEXT_OVERFLOW`。
- 同一事件不通过回执、现场、回忆 **三重计费**。

### 差距

- **无显式 `P_trigger` / `P_work` / `P_tool` / `O` / `H` 分池**（决议 [D-R4-1](#r40-契约审查决议已决议)）：当前句整条 `current_message` JSON（含 summary、recalled_history、self）与玩家 event 一并进入保护/窗口，无法只保护「原文」。
- 结构化现场走 **must-keep tool 侧车**，与契约「观察可选、可裁剪」冲突风险（R4.2 设计须按 D-R4-1 将未引用的结构化块划入 `O`）。
- 查询级观测 cue 只写印象，**未进入**请求尾部可裁剪 `observations[]`，混合查询无法按价值排序现场。
- `stripRecall` 优先剥回忆，与契约分级 A 顺序基本一致，但 **未区分**「剥未保护观察」步骤（无观察池）。
- 被动 `initialImage` / 主动 perception 与印象去重 **无 query 级统一 event 键**（`ObservationSourceKeys.canonicalScope` 仅 cue 图）。

### 验证建议

- R4.2 夹具：超大 `StructuredObservationPack` + 正常玩家句；断言保护计量是否将结构化块算进 `C(P)` 与 `P_trigger` 分离后预期。
- 压测：重复印象 + 大 tool 回执；玩家 WORK 仍在，且 **剥观察后** 模型调用次数符合契约。
- 对照 `StructuredObservationDeliveryTest` / `QueryLoopStructuredFirstTest` 扩展「观察在 O 池可剥」断言（当前必 keep）。

---

## 4. 生命周期

### 现状

| 证据 | 说明 |
| --- | --- |
| `agent/.../task/AgentQueryQueue.java` | `TaskSchedulingPolicy.SERIAL`；单 save 单活动 worker |
| `agent/.../session/PublicChatLifecycle.java` | `generation` ticket；`cancelAll` / `resetContext` / `archiveContext` |
| `agent/.../runtime/AgentPublicChat.java` | `aborted: ticket != lifecycle.generation()`；与 `PublicChatLifecycle` 同步 |
| `agent/.../runtime/PublicChatQuery.java` | 单 `queryId`；`protectOpenToolChain` / `releaseToolQuery`；`continuedAt` 续轮 |
| `agent/.../runtime/QueryLoop.java` | 续轮重建 `conversation`；`correctPublicReply` 无 tools；**无查询冻结寄存器** |
| `agent/.../session/PublicChatSession.java` | `activeToolQueryId`；`pending` frame 在查询完成前互斥 |
| 无实现 | 提议合并、过期剔除、组帧后拒绝新唤醒、提议接收/发送/投递确认 **三态** |

### 契约要求

- 每会话 **最多一个活动查询**；组帧前复核提议，组帧后 **冻结** 新唤醒；续轮/纠正仍过守卫。
- 查询结束 **单一所有者** 释放工具租约；再评估候选，过期丢弃。
- integration 区分 **提议已接收 / 请求已发送 / 投递已确认**。

### 差距

- 串行队列只序列化 **Runnable**，无「查询状态机」与 **帧冻结** 语义；in-flight 期间无挂起提议槽。
- 取消依赖 `lifecycle.generation`，与 `ContextProtection.sessionGeneration`、存档 `revision/through` **并列未统一**（见 §5）。
- 工具续轮可改 `conversation`，但 **无显式禁止** 外部 wake 入队的接口层（因 wake 不存在）。
- 纠正路径 `correctPublicReply` 已 `guardModelRequest`，但 **无测试挂钩** 提议在续轮期间到达。
- 过期提议、合并提议 **零代码**；R4.1 验收场景无落点。

### 验证建议

- R4.1：挂起首包 HTTP 期间向 integration 桩 **两次** 提交同事件提议 → 期望单待议（当前应记「未实现」为预期失败）。
- 推进假时钟至提议 TTL 后完成请求 → 期望不补发（桩测）。
- 续轮中注入 wake → 期望帧不变（需 QueryFrame 冻结标志，现有无）。

---

## 5. 双世代

### 现状

| 机制 | 位置 | 失效范围（代码行为） |
| --- | --- | --- |
| **`lifecycle.generation`** | `PublicChatLifecycle.invalidate` | 取消队列/work；`AgentPublicChat` 中止进行中的 QueryLoop；**不** bump `sessionGeneration` |
| **`sessionGeneration`** | `ContextProtection.bumpSessionGeneration` | 清除不匹配租约；`PublicChatLifecycle.archiveContext` 调用；印象过滤 `ImpressionIndex.matchingGeneration` |
| **`bindingGeneration`** | `ObservationCues` + `ObservationMemoryAdapter` | `AnirufRef` 句柄变化 → 新 generation；写入 `ObservationSource` |
| **`through` / `boundary` / `revision`** | `PublicChatSession` + `ChatCheckpoint` | 帧陈旧检测 `frame != pending`、`through != transcript.size()` |
| **身体重绑** | MCP `BINDING_CHANGED`；`QueryToolExecutor.clearObservationAssociation` | 查询结束清 structuredFacts / 视觉关联；cue generation 随 binding 变 |
| **初始化上下文** | `WorkspaceRoot.archiveContext` + `session=null` + bump sessionGeneration | 轮换 CONTEXT 目录；**不**自动清 transcript 中历史聊天 |

### 契约要求

- **`bindingGeneration`** 与 **`sessionGeneration` 互不推导**；入队/组帧/发 tool/异步结果前检查；过期结果不得污染新会话或新身体。
- 身体重绑：旧绑定提议、现场引用、在途身体结果失效；**不得**清空公屏历史或释放 unrelated 工作租约。
- 初始化上下文：旧会话待处理提议、查询、回调失效；**不假定**绑定已变。
- `revision` 只用于快照匹配，**不能替代**任一 generation。

### 差距

- 无 **`QueryFrame` 级双字段**；Agent 运行期仅有 `sessionGeneration` + 外部 ticket generation，绑定代际 **仅见于 ObservationSource**（世代矩阵见 [D-R4-4](#r40-契约审查决议已决议)）。
- `cancelTurns`（generation++）**不等价于** session 初始化，但同样弃用进行中的 `pending` frame；契约要求的检查点矩阵 **未文档化/未测试**。
- 身体重绑 **无**「待处理 environment proposal」清除点（提议未实现）；`clearObservationAssociation` 仅在 `PublicChatQuery.releaseQueryToolLeases`。
- `PublicChatUsage.revision`（catalog）与 session `revision` **命名重叠**、语义不同，易与契约「会话修订」混淆。
- 存档恢复可 **导入** `protectionSessionGeneration` + leases，但 **无 bindingGeneration** 存档字段。

### 验证建议

- R4.6 矩阵测试（契约表）：仅改 binding / 仅 `archiveContext` / 仅 bump `revision` 三路，记录租约、pending、提议桩、异步回调是否被拒绝。
- 重绑同 UUID：`ObservationCuesTest` / `IdleVisionTest` 行为对齐 QueryFrame 契约表述。
- 明确失败用例：`lifecycle.generation` 变更后迟到 `QueryLoop` 结果不得 `finish` 写入 transcript。

---

## 6. 模块边界

### 现状

| 模块 | 已有表面 | 缺失（相对契约） |
| --- | --- | --- |
| **`attention`** | `AttentionFocus`、`ObservationFactProjection`（integration 侧使用）；[README.md](../../attention/README.md) 规划 `wake` B，**无生产 wake API** | 重复提议合并、撤销、过期；「等不及」判定；向 integration 输出 **DTO 提议**（不得 import agent） |
| **`agent-integration`** | `AgentChat` → `AgentPublicChat`；`AgentToolExecutor` + `ObservationCues`；`GameplayCapabilityPorts.install`（移动/感知 **回执形状**） | `perception`/lifecycle **唤醒适配**包；提议接收、绑定/会话校验、忙闲、合并/延后/拒绝；向 agent 提交 **通用 QueryFrame 输入**（非 `PublicChatInput` only） |
| **`agent`** | `QueryToolExecutor`、`PublicChatSession`、`QueryLoop`；`GameplayCapabilityPorts`（玩法语义出口）；**无** `attention` compile 依赖 | 正式 **`QueryFrame` 消费契约**（ports/DTO）；环境模式授权/解析降级；**禁止** MC 阈值解释 |
| **`task`** | `AgentQueryQueue` 串行 | 与「每会话单活动查询」对齐的 **任务 spec**（可选显式 query 占用），非仅 Runnable 队列 |

### 契约要求（agent-query-frame.md §2）

- attention：关注变化、失效、合并、撤销、过期。
- agent-integration：提议 → 授权/忙闲 → Agent 输入；反馈合并/延后/拒绝/结果；三态投递。
- agent：查询、预算、授权、模型、工具、发言、记忆；**不** import attention 类型。
- task：串行调度，每会话最多一活动查询。

### 差距

- **端到端唤醒路径不存在**；当前唯一生产入口是 `PlayerPublicChat`（目标链见 [D-R4-2](#r40-契约审查决议已决议)）。
- Agent 已具备 **结构化现场** 消费（`StructuredObservationPack`），但 **无上游提议/触发 DTO**；integration 把 MC 视觉管线耦在 `AgentToolExecutor` 内，而非可插拔「现场条目」列表。
- `GameplayCapabilityPorts` 覆盖 R3 玩法回执，**不覆盖** R4 查询帧或 attention 唤醒。
- attention 工程已列入 `settings.gradle`，与 README「未见 :attention」**文档漂移**；wake/focus 算法未就绪。
- M3 文档中的 `RecallCluePort`（词图）**尚未落地**；与 R5 相关，R4 需避免与 `observations[]` 混用。

### 验证建议

- 依赖 `:agent` 的 compile 图：**零** `mcbot.attention` import（保持 R0 结论）。
- R4.0 替身：假 `QueryFramePort` 实现于 **agent 测试替身**，integration 提供 **假提议源**；不连真实 attention。
- Gradle 模块表：新增端口时对照 [agent-architecture-boundary-refactor.md](./agent-architecture-boundary-refactor.md) 依赖方向红线。

---

## R4.1 最高风险差距（Top 3）

1. **`PublicChatFrame.current` 硬依赖**：`begin` / `reply` / 保护 / Lua 全链路假定玩家行非空 → 环境查询无法安全接入，易 NPE 或误把现场记成玩家发言。  
2. **无提议/integration 帧层**：生产路径 `AgentChat` → `AgentPublicChat.submit` 仅玩家消息；串行队列无冻结、无过期 → R4.1「挂起 + 双次提议」验收无锚点。  
3. **三世代语义交错**：`lifecycle.generation`、`sessionGeneration`、`ObservationCues` binding generation 检查点不一致 → 迟到回调/重绑可能写脏 transcript 或印象（契约 R4.6 未覆盖测试）。

## 不确定性（剩余）

| 项 | 状态 | 说明 |
| --- | --- | --- |
| 结构化 must-keep 与 `O` 池边界 | **已决议** → [D-R4-1](#r40-契约审查决议已决议) | R4.2 设计任务须写出与 `ContextBudgetGuard`、分级 A 的对照表 |
| attention `WakeProposal` 字段细则 | **已决议** → [D-R4-2](#r40-契约审查决议已决议) | attention 侧 B 包生产形状 R5 前可演进；R4 只冻结 integration→agent 契约 |
| 独立发言 transcript / 旧档 | **部分决议** → [D-R4-3](#r40-契约审查决议已决议) | R4.1 冻结身份与投影；编码与迁移 **仍待 R4.4** |
| 三世代 + revision | **已决议** → [D-R4-4](#r40-契约审查决议已决议) | R4.6 矩阵测试须覆盖职责表各行 |
| integration 编译依赖 attention | **仍开放（边界事实）** | `AgentToolExecutor` → `AttentionFocus` 已存在；**agent 模块**仍须零 attention import；唤醒 DTO 留在 attention，经 integration 适配 |

---

## 参考索引

| 文档 |
| --- |
| [agent-query-frame.md](./agent-query-frame.md) |
| [agent-architecture-boundary-refactor.md](./agent-architecture-boundary-refactor.md)（R0～R3 细节见 git 历史） |
| [attention/vision-delivery-plan.md](../../attention/vision-delivery-plan.md) |
| [agent-query-frame-r4.1-task-breakdown.md](./agent-query-frame-r4.1-task-breakdown.md) |