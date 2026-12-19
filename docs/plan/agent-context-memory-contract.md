# Agent 上下文记忆 Query 契约（M0.1 → M1/M2 handoff）

本文是 [agent-context-memory.md](./agent-context-memory.md) 中 **Query / 契约** 阶段的交付物：只描述应在 Java 中实现的**数据形状、身份规则与管线挂钩**；不包含实现。与 [module-boundaries.md](../module-boundaries.md) 一致：**Agent** 管投影与预算；玩法能力经 **agent-integration** 报告依赖；**task** 管后台任务句柄与 `TaskStatus`。

**读者**：审查 **`e74508064`** 后 **有条件通过**；本节决议已写入下文。可并行推进 M1（`codex/agent-context-protection`）与 M2（`codex/agent-memory-provenance`）；共享类最终接线留 **M2.5 串行联调**。

### 审查决议摘要（五项待决 + 四条开工前固定）

| 待决项 | 决议 |
| --- | --- |
| `agent-integration` | **正式统一转接模块**（见 §5；[agent-java-port-plan.md](../agent-java-port-plan.md) 禁止新建条目标为**历史决议**） |
| 公屏 `P_tool` | **运行中** `queryId + invocationId`；**落盘后** `outcomeEventId + sequence` |
| 超预算 | **分级 A**，复用 Agent 公屏报错通道；分类 `PROTECTED_CONTEXT_OVERFLOW` |
| `P_recent` | 保留 `protectedTurns` 配置，**运行时展开为 EventId 集**后与其余 `P_*` 合并去重 |
| 世界印象溯源 | `sources[]`（Chat / Action / Observation）；允许无聊天 EventId |

**开工前固定**：(1) 工具运行期身份 vs 持久化身份分离；(2) `sessionGeneration` ≠ `revision`；(3) `inputBudget()` 不再扣输出预留；(4) 观测溯源身份 ≠ 可恢复的原始证据。

---

## 1. Event 身份（公屏 vs QueryLoop）

### 1.1 术语

| 概念 | 契约名称 | 说明 |
| --- | --- | --- |
| 原始事件 `e_i` | **EventId** | 指向 transcript 中一条可回查记录或其公屏结构化视图 |
| 公屏一轮交换 | **PublicChatTurn** | 玩家行 + 助手行（或 silence / actions-only）+ 可选 `PublicChatAction` 列表 |
| 归档页 | **ArchiveId** | 内容寻址 ID，非时序主键 |
| 模型可见 `message_id` | **WireMessageId** | 投影 JSON 字段，须与 EventId 一致 |

### 1.2 公屏（`PublicChatSession` / `PublicChatQuery` / `chat != null` 的 `QueryLoop`）

| 字段 | 存储位置 | 生成点 | 序列化 | 跨归档稳定性 |
| --- | --- | --- | --- | --- |
| 玩家发言 EventId | `TranscriptEntry.uuid` → `PublicChatLine.uuid`（玩家） | `PublicChatSession.begin`：`Message(UUID.randomUUID(), "user", …)` 经 `transcript.appendPublic` | transcript 行 JSON；checkpoint `turns[]`；归档页 `PublicChatTurn.player.uuid` | **稳定**：同一 transcript 字节偏移对应同一 uuid；归档后原文在 `ChatJournal.read(archiveId)` |
| 助手/Silence/Actions EventId | `PublicChatLine.uuid`（助手） | `finish`：`appendPublicOutcome(Message(UUID.randomUUID(), role, …), actions)` | 同上，`PublicChatTurn.assistant.uuid` | **稳定**（同上） |
| WireMessageId | JSON `message_id` | `PublicChatProjection.player` / `historyActions` / `RecallProjection` | 请求投影与 recall 信封 | 等于对应行的 `PublicChatLine.uuid` |
| 工具执行（公屏） | **无**独立 tool-role transcript 行；**运行中尚无 outcome uuid**（`finish` → `appendPublicOutcome` 才生成） | `QueryLoop` 在 `chat != null` 时**不**对 assistant/tool 多轮写入 transcript（见 §A、§1.5） | 结果并入 `PublicChatAction`（`sequence`, `tool`, `status`, `issue`, `movement` — **非**完整参数/正文） | **执行中** `P_tool`：`queryId + invocationId`；**结束后** `outcomeEventId + sequence`。Provider `tool_call_id` 仅运行时配对，**非**跨存档业务主键 |

### 1.5 公屏 `P_tool` 两阶段身份（审查决议）

| 阶段 | 身份 | 用途 |
| --- | --- | --- |
| Query 进行中 | `queryId` + `invocationId` | 保护当前未闭合调用链（此时 outcome 行不存在） |
| Query `finish` 落盘后 | `outcomeEventId`（助手/outcome 行 uuid）+ `sequence` | 历史引用、归档溯源、与 `PublicChatAction` 对齐 |

```text
Query 开始 → invocation 1..n（运行期保护键）
       → finish → outcome UUID + sequence 1..n（持久期键）
```

**可定位 ≠ 可恢复**：`PublicChatAction` 不保存完整工具参数/返回正文/完整感知结果。M1 保护**运行中**已进入模型上下文的完整消息链；M2 仅对**确实存在**的历史证据建立溯源；缺失信息不得猜测补全。本轮不要求为所有工具新增独立 transcript 行。

证据路径：

- 玩家行持久化：`agent/src/main/java/mcbot/agent/session/PublicChatSession.java`（`begin` 内 `UUID.randomUUID()` + `appendPublic`）
- 助手/outcome 行：`PublicChatSession.finish` → `appendPublicOutcome`
- 行 → `PublicChatLine`：`PublicChatSession.line(TranscriptEntry, text)`
- 投影 `message_id`：`agent/src/main/java/mcbot/agent/context/PublicChatProjection.java`

### 1.3 普通 Query（`QueryLoop` 且 `chat == null`）

| 字段 | 存储位置 | 生成点 | 序列化 | 跨归档稳定性 |
| --- | --- | --- | --- | --- |
| 每条消息的 EventId | `TranscriptEntry.uuid` | `TranscriptHistory.append`：`Message(UUID.randomUUID(), role, …)` | transcript 行；**不**进入公屏 checkpoint `turns` | **稳定**于 transcript；公屏归档/压缩**不包含**这些行（`restore` 游标跳过 `!publicChat` 或 `tool != null`） |
| Provider 工具调用 ID | `TranscriptTool.Call.id` / tool 行 `tool.id` | 模型返回的 `ToolCall.id`；tool 结果行引用 `toolCallId` | transcript `tool` 对象 | **稳定**于 transcript，但与 Message uuid **不同**；M1 `P_tool` 须同时支持「transcript EventId」与「tool call id」关联策略（见 **Uncertainty** §A.3） |

证据路径：

- `agent/src/main/java/mcbot/agent/runtime/QueryLoop.java`（约 208–238 行：`chat == null` 时 `TranscriptHistory.append`）
- `agent/src/main/java/mcbot/agent/context/TranscriptHistory.java`

### 1.4 ArchiveId 与 Segment 索引

| 字段 | 规则 |
| --- | --- |
| **ArchiveId** | `h_` + SHA-256(归档页 JSON 字节)，见 `ChatJournal.archive` |
| **Segment.digest** | 摘要 sidecar 内容哈希（可选）；`SegmentIndex.build(id, digest, turns, summary)` |
| **Checkpoint.boundary** | SHA-256(`transcript.boundary(through)`)，与 `through` 字节偏移绑定 |
| **RecallHit** | `archiveId` + `PublicChatTurn` 引用 + 可选 `SegmentSummary.Item` |

**禁止**将下列量作为契约主键：

- 会话内 **turn 列表下标**（压缩 `removePrefix` 后变化）
- `SegmentRecall.candidates` 返回的 **offset**（仅搜索排序）
- `compactedTurns` 计数（投影语义，非全局 ID）

---

## 2. ProtectedSpan / P_*（与 M1 挂钩）

### 2.1 数学对象（来自 M0.1）

```text
P = P_recent ∪ P_tool ∪ P_work ∪ P_constraint
```

[R4 查询帧扩展](agent-query-frame.md) §1–§4 规定无玩家查询的触发事件、独立发言和有效预算。目标组窗以 `P′ = P ∪ P_trigger` 替换 §4 的 `P`，已有预留不重复扣费。此扩展不要求把现场正文写入旧租约或玩家行。

实现上使用 **ProtectionLease**（多份声明可引用同一 EventId）；聚合 `P` 为去重后的保护事件集。

| 字段 | 类型 | 含义 |
| --- | --- | --- |
| `leaseId` | string | 单份保护声明 |
| `subset` | enum | `RECENT` \| `TOOL` \| `WORK` \| `CONSTRAINT` |
| `owner` | string | 声明方（见 §2.3） |
| `reason` | enum (+ 可选短说明) | 回答三问之「为何仍需要」；稳定枚举优先 |
| `eventIds` | `Set<EventId>` | 须原文入 `B` 的聊天/ outcome 证据 |
| `toolRuntimeRefs` | 可选 | 运行中 `queryId + invocationId`（落盘后映射到 outcome+sequence） |
| `sessionGeneration` | long | **会话身份**：初始化上下文 / 切换所属会话时隔离；**禁止**用内容 `revision` 充当租约生命周期 |
| `releaseWhen` | 句柄 / 谓词 | owner 声明的释放条件 |

**区分**：

| 标识 | 职责 |
| --- | --- |
| `sessionGeneration` | 会话代际；切换会话时旧租约与旧印象不得重新注入 |
| `revision` | 内容修订号；**仅**后台快照 / checkpoint / 摘要提交一致性校验 |
| `leaseId` | 单份保护声明 |
| `owner` | 工作、能力或约束注册方 |

```text
protected(e) = ∃ lease : e ∈ lease.eventIds ∧ ¬released(lease)
release(leaseId)  // 仅移除该 lease；同一 e 可被 RECENT + WORK + CONSTRAINT 并存
```

**释放示例**：`RECENT` 到期后 `WORK`/`CONSTRAINT` 仍保护 `e`；全部 lease 解除后 `e` 才可进普通压缩候选。**归档不禁止**对已归档 evidence 重新申请 lease（只读 `E`）。

聚合器（M1，`agent`）在每轮查询前计算 `P = ⋃ lease.eventIds`（及运行期 tool 键），并保证 `∀ i ∈ P : e_i` 原文 ⊆ `B`；预算对 `P` **去重后**只计一次 `s_i`。

### 2.2 四子集语义（契约）

| 子集 | 语义 | eventIds 来源（目标态） | 当前代码近似（仅作基线） |
| --- | --- | --- | --- |
| `P_recent` | 近期原文下界 | `protectedTurns` 配置 → 最近 N 轮完整交换 → **展开为 EventId 集** | `ChatConfigKeys.PROTECTED_TURNS`（配置保留；实现转为 uuid 集 + lease `RECENT`） |
| `P_tool` | 未闭合工具链 | 公屏：运行期 `queryId+invocationId`；落盘 `outcomeEventId+sequence`；私聊：transcript EventId + tool 配对 | **未实现**；见 §1.5 |
| `P_work` | 工作仍依赖的证据 | `agent-integration` 能力上报的 EventId 列表 | **未实现** |
| `P_constraint` | 有效玩家约束 | 承诺/禁止项关联的 EventId | **未实现** |

### 2.3 Owner 与 releaseWhen

| Owner 类型 | 发布方 | releaseWhen 示例 |
| --- | --- | --- |
| `agent:session` | `PublicChatSession` | 轮次结束且 `P_tool` 闭合 |
| `task:<taskId>` | `task` 句柄 + integration | `TaskStatus` ∈ {`COMPLETED`, `CANCELLED`, `BLOCKED`} 且能力确认无未结回执 |
| `capability:<name>` | 各玩法 B + integration | 能力定义的「工作完成/可压缩」条件 |
| `constraint:<key>` | Agent 解析承诺后的注册项 | 玩家明确撤销或 supersede（见 `SegmentSummaries.revises`） |

**TaskStatus（以代码为准）**：`QUEUED`, `RUNNING`, `INTERRUPTED`, `HELD`, `COMPLETED`, `BLOCKED`, `CANCELLED` — **无** `WAITING`。  
证据：`task/src/main/java/mcbot/task/spec/TaskStatus.java`

### 2.4 M1 挂钩点（须尊重 P 的入口）

| 组件 | 路径 | 当前是否尊重 P | M1 要求 |
| --- | --- | --- | --- |
| 会话恢复 / 追加 | `PublicChatSession.restore` / `finish` | 仅 turn 数保护 | 压缩/归档不得移除 `P` 内 eventIds |
| 本地/模型压缩 | `ChatCompaction.localPrefix` / `retirementCount` / `page` | `protectedTurns` | 尊重 **lease 并集**；`protectedTurns` 仅作 `P_recent` 展开输入 |
| 后台摘要提交 | `PublicChatSession.complete` | 快照边界校验 | 拒绝压缩进入 `P` 的页 |
| 请求窗口 | `PublicChatQuery.begin` / `fitReceipts` / `reserveWindow` | recall 可剥离 | `P` 内事件不得因预算剥离 |
| 非公屏 transcript | `TranscriptHistory.loadConversationMessages` | 独立通道 | `P_tool` 跨通道合并策略需写明 |
| Checkpoint | `ChatJournal.checkpoint` / `restore` | 恢复 turn 列表 | checkpoint 不丢失 `P` 元数据（M1 新字段或并行存储） |
| 模型降级 | `PublicChatSession.begin` `downgraded` 分支 | 缩小可见窗口，不退役历史 | `P` 仍全文入 B；仅非保护历史可裁 |
| 超预算 | （未实现方案 A） | `overLimit` → `recover` 可能压前缀 | 实现 M0.1 分级 A：**不得**压 `P` |

---

## 3. 印象元数据（M2）

### 3.1 与 `SegmentSummary.Item.kind` 的关系

现有 **SegmentSummary**（`agent/src/main/java/mcbot/agent/context/domain/SegmentSummary.java`）：

- `summary`：页级简短说明
- `items[]`：`messageId`, `source`（`player`|`assistant`）, `kind`, `subject`, `quote`
- **合法 kind**（校验用）：`fact`, `location`, `commitment`, `open`, `correction`, `retraction` — 见 `SegmentSummaries.KINDS`

契约：**不扩展** `SegmentSummary.kind` 承载「知识属性 / 使用方式」。M2 印象使用**并行结构** `MemoryImpression`（名称暂定），可**引用** `SegmentSummary.Item` 作为压缩产物的一种来源，但语义正交。

### 3.2 MemoryImpression 字段（M2 目标形状）

| 字段 | 说明 |
| --- | --- |
| `impressionId` | 印象实例 ID（可重建；非必须永久稳定） |
| `contentKind` | 可与 `SegmentSummary.kind` 对齐：`location`, `commitment`, … |
| `knowledgeAttr` | `historical` \| `worldState` \| `experience` |
| `usageMode` | `fact` \| `clue` \| `requiresVerification` — **优先运行时计算**（§C.2） |
| `sources[]` | 多来源（见 §3.4）；允许无聊天 EventId |
| `evidenceAvailability` | `retrievable` \| `identityOnly` \| `lost` — 溯源 ≠ 可恢复 |
| `provenance` | 生成链 + 快照 `{archiveId, boundary, revision}`（`revision` 仅校验用） |
| `observedAt` / `region` / `lastVerifiedAt` | 时效维度 |
| `text` / `structured` | 可重压正文（**不**替代 `E`） |

### 3.4 来源类型 `sources[]`（审查决议）

```text
MemoryImpression
    └── sources[]
         ├── ChatSource      — 存档/会话范围 + eventId
         ├── ActionSource    — outcomeEventId + sequence
         └── ObservationSource — 存档范围、绑定代际、sampleId、InformationKey、观测时间
```

一条印象可有**多个**来源（例：玩家原话 + Agent 观察 + 实体身份）。`InformationKey` **仅保证单次绑定代际内稳定**，不得单独序列化后当作永久历史身份；`ObservationSource` 须带绑定代际与 sampleId。

若 `InformationStore` 仅保留最新状态、旧 sample 已覆盖：`evidenceAvailability = lost` 或 `identityOnly` — **禁止**冒充已核验的当前事实。M2 先实现数据表达与校验；世界观测接入 **M2.5**，避免提前拉长 `agent` 对 `:attention` 的依赖。

### 3.3 与 SegmentSummary 的衔接

| 场景 | 规则 |
| --- | --- |
| 模型摘要落盘 | `ChatJournal.saveSummary` → `SegmentIndex`；`Item.messageId` **必须**为页内某 **player** `uuid`（`SegmentSummaries.valid`） |
| 召回 | `SegmentRecall` / `RecallHit` 用 `archiveId` + `turn` + `item`；`RecallProjection` 输出 `message_id` = **被引用行** uuid |
| 印象生成 | M2：从 `RecallHit` 或重压作业输出 `MemoryImpression`，`sourceEventIds` = 相关 player/assistant uuid（+ archive 指针） |

---

## 4. 管线挂钩清单（P、K_eff、超预算 A）

**输入预算（审查修正，避免重复扣减）**：`ModelBudget` / `ModelContextWindow.inputCapacity()` 的 `inputBudget()` **已含**模型窗口识别、**输出 token 预留**、部分模型思考预留与实际用量校准。**禁止**在 `K_input` 上再减一次「输出预留」。

```text
K_input = model.inputBudget()
K_eff   = K_input - C_fixed          // 本轮请求中 system、工具定义等固定开销（实测）
K′      = K_eff - C(P)               // C(P) = 去重后保护内容在最终投影中的 token 开销
```

已计入 `C(P)` 或 `C_fixed` 的内容**不得再次扣除**。字符数、消息条数、图片等独立安全限制仍须检查。**最终判断以准备发送的请求实测为准**。

**超预算分级 A（审查决议）**：(1) 剥非必要 recall → (2) 剥非保护摘要/观察 → (3) 释放已结束工作的 lease → (4) 仍 `C(P) > K_eff` 则**拒绝本次模型请求**。错误：**`PROTECTED_CONTEXT_OVERFLOW`**，公屏（受开关）：「当前工作所需的上下文超过模型输入容量，本次请求已暂停。」挂钩：`AgentPublicChat`（约 L189）、`ForgeServerChatOutput`（约 L76）。日志：预算、保护量、各类 lease 计数、原因；**不**记正文。禁止自动清空上下文、自动换模型、自动追加付费请求。

| 阶段 | 组件 | 尊重 P | K_eff / K′ | 超预算分级 A |
| --- | --- | --- | --- | --- |
| 公屏开局 | `PublicChatQuery.begin` | 否（无 P） | `budget - fixed`；`historyChars`/`historyEntries` 来自 `QueryLimits` | 否 |
| 历史投影 | `PublicChatProjection.history` / `current` | 否 | 随 `compactedTurns` 折叠 | 否 |
| 压缩预算 | `ChatCompaction` | 仅 `protectedTurns` 尾护 | `compactionTokens` = 模型窗口 | 否（压前缀） |
| 会话调度 | `PublicChatSession.schedule` / `recover` | 同上 | `pressure` vs `triggerPercent` | 否 |
| 存档 | `ChatJournal.archive` | 不识别 P | N/A | 否 |
| 检查点 | `snapshot` / `restore` | 否 | 持久化 `modelWindow` | 否 |
| Query 多轮 | `QueryLoop` + `fitReceipts` | 否 | `ConversationWindow.measure` vs `budget` | 否 |
| Recall | `journal.recall` → `RecallProjection` | 否（可剥） | `RecallParam.maxTokens` | 否 |
| 模型降级 | `downgraded` in `begin` | 部分（不 schedule 压缩） | 缩小 `firstVisible` | 否 |
| **目标态 M1** | 统一 `ProtectionAggregator` | **是** | `K′` 如上 | **是**（见上） |

---

## 5. agent-integration（正式转接模块）

[settings.gradle](../../settings.gradle) 已注册 `agent-integration`；Forge 装配已依赖。**以本契约为准**；[agent-java-port-plan.md](../agent-java-port-plan.md) 中「不要新建 agent-integration」记为**历史决议**（当时未建模块；现已存在）。

```text
                     agent
                       ▲
                       │
                agent-integration
                 /     │      \
          attention   mcp      lua
              │                 │
          perception          task
```

（职责示意；**编译依赖以 Gradle 为准**。）

| 角色 | 负责 |
| --- | --- |
| **Agent** | 定义所需能力：工作依赖注册/解除、保护事件引用、记忆线索输入、核验请求与结果 |
| **agent-integration** | 适配：任务生命周期→保护生命周期；世界观测→`MemoryCue`；对接既有能力做事实核验 |
| **禁止** | Agent 遍历玩法任务；Agent 直接引用 attention 实体/内部存储；Agent 自维护世界信息图；integration 判断玩法完成；为上下文向 platform 加无原生语义的接口 |

### 5.1 发布 / 消费

| 端口 | 发布者 | 消费者 | 载荷要点 |
| --- | --- | --- | --- |
| `WorkDependencyRegister` | 玩法能力（经 MCP/Lua 结果或 tick 回调） | `agent-integration` → Agent `P_work` | `taskId?`, `owner`, `eventIds[]`, `releaseWhen` |

### M2.5 接线项（与 M1 并行后的串行联调）

| 挂钩 | 当前状态 | M2.5 目标 |
| --- | --- | --- |
| `ContextProtection.releaseEndedWork(Predicate)` | 已实现谓词释放；**生产路径未接 Task 结束信号** | `agent-integration` 实现 `WorkDependencyRegister`，消费 `TaskLifecycleView` / 能力回执，在 Query 分级 A 第 3 步注入 `endedWork` 谓词 |
| `ContextBudgetGuard.ensureProtectedWithinBudget(..., endedWork)` | Agent 侧已支持可选 `endedWork` | 公屏 `PublicChatQuery.guardModelRequest` 在 M2.5 传入由 integration 提供的谓词（非 M1.3 范围） |
| `TaskLifecycleView` | `task` `TaskSnapshot` | Agent 保护释放 / 方案 A 第 3 步 | `taskId`, `TaskStatus`, `spec` 类型 |
| `MemoryCue`（线索，非授权） | `attention` / `an-perception` | Agent M3 召回候选 | 主题键、`SubjectKey`、样本 tick，**非** EventId 替换 |
| `VerificationRequest` | Agent | 能力 + `platform/api` | 核验现场事实，结果回写 `lastVerifiedAt` |

**禁止**在 integration 内遍历玩法状态机；**禁止**为上下文记忆新建 `platform` MC 端口（除非已有同类端口，如 perception）。

### 5.2 现有 `agent-integration` 可复用边界

当前模块侧重 MCP 视觉、公屏读者、Lua 队列（`AgentChat`, `AgentToolExecutor` 等），**尚无**任务依赖或 EventId 注册 API — M2.5 新增端口，不搬逻辑进 `agent` 核心。

---

## 6. 可溯源三问（字段映射）

| 问题 | 保护集条目 | 印象 / 召回条目 |
| --- | --- | --- |
| **来源于哪里？** | `ProtectedSpan.eventIds` → transcript uuid 或 `archiveId`+行 uuid | `sourceEventIds[]` + 可选 `provenance.archiveId` |
| **为什么现在还需要？** | `subset` + `owner` + **`reason`** + `releaseWhen` 未满足 | `ΔV` 理由码或 lease 重叠；动态 `usageMode` |
| **移出后能否准确找回？** | transcript 未归档：`ChatJournal.read` 否；已归档：`read(archiveId)`；checkpoint `through`+`boundary` 校验 | 同左；印象 `text` 可重压，精确引语**必须**读 `E` |

---

## Query 专节 A：事件身份持久性

### A.1 Transcript 为权威 `E`

- 追加即生成 **EventId** = 行级 `uuid`（`Message` / `TranscriptEntry`）。
- 公屏游标重建 turn：`PublicChatSession.restore` 从 `through` 扫描，**跳过** `tool != null` 与非公屏行。

### A.2 Checkpoint 与归档

| 机制 | 作用 | 证据 |
| --- | --- | --- |
| `through` + `boundary` | 检测 transcript 是否被截断/替换 | `ChatCheckpoint`, `ChatJournal.valid`, `PublicChatSession.complete` |
| `ArchiveId` | 不可变页键 | `ChatJournal.archive`：`id = "h_" + digest(page)` |
| 重压缩 / repair | 同一 `ArchiveId` 页内容不变则 ID 不变；摘要 digest 可补写 | `completeSummary` / `repairPage` |

### A.3 messageId 与 turn 关系

- **SegmentSummary.Item.messageId** 在契约上恒为 **player EventId**（非 assistant uuid）。
- Assistant 引语在 item 中用 `source=assistant`，校验引用 `turn.getAssistant().getText()`（`SegmentSummaries.valid`）。
- `RecallProjection` 对外暴露的 `message_id` 为 **被引用行**（player 或 assistant）的 uuid；并带 `player_message_id` 当引用助手话术时。

### A.4 公屏 vs QueryLoop 工具持久化差异

| 模式 | Assistant+tool_calls | Tool 结果行 |
| --- | --- | --- |
| 公屏 `chat != null` | 不写 transcript | 不写；进 `PublicChatAction` |
| 私聊 `chat == null` | `TranscriptHistory.append` | 同上 |

证据：`QueryLoop.java` 212–238 行。

### A.5 Uncertainty

| 项 | 说明 | 建议验证 |
| --- | --- | --- |
| **U-A1** | 运行期 `invocationId` 与 `PublicChatAction.sequence` 对齐规则 | M1 实现时固定编号；回放多工具回合 |
| **U-A2** | 私聊 `tool_call_id` 与 Message uuid 双轨 | 契约测试：从 transcript 解析闭合链 |
| **U-A3** | Legacy 无 uuid 玩家行 | `PublicChatLine` javadoc「unstamped legacy」— 迁移策略 |

---

## Query 专节 B：保护集释放（引用计数 / 多 owner）

### B.1 需求

同一 `EventId` 可被多项 work/constraint 引用；释放一项不得影响其他引用。

### B.2 ProtectionLease（审查通过，见 §2.1）

`revision` **不得**用于 lease 过期；内容压缩导致 `revision++` 时 **WORK** lease 仍有效。

### B.3 现有结构可复用性

| 模块 | 结构 | 复用方式 |
| --- | --- | --- |
| `task` | `TaskQueue` HELD / `blockedResourcesWhileHeld` | **任务级**资源，非 EventId；可作 `releaseWhen` 信号源 |
| `SessionTaskCoordinator` | 任务快照 | 查询 `TaskStatus`，不存 event 列表 |
| Agent | `revision` | 作 `generation` 比对后台摘要 |

**结论**：**无**现成 EventId 引用计数；M1 在 `agent` 新增 lease 表，integration 只提交 lease 声明。

### B.4 Uncertainty

| 项 | 说明 | 建议验证 |
| --- | --- | --- |
| **U-B1** | `P_recent` 与 lease 重叠时是否双计 token | 单元测试：重叠 event 只计一次 `s_i` |
| **U-B2** | 归档后 event 是否仍允许新 lease | 策略：允许（只读 `E`） |

---

## Query 专节 C：印象 vs 原文生命周期

### C.1 分工

| 层 | 可变 | 规则 |
| --- | --- | --- |
| **E（原文）** | 否（仅追加；归档页不可变） | 精确引语必须读 `E` |
| **印象** | 可重压、可淘汰 | 从 `E` + 当前 `Q` 重算；禁止摘要链 dominator（M0.1 C4） |
| **B（请求投影）** | 每轮重建 | `π(E, P, Q)` |

### C.2 usageMode 动态计算

**契约**：持久化可缓存 `usageMode`，但 **M2 逻辑以运行时函数为准**：

```text
usageMode = f(knowledgeAttr, provenance, Q_i(t), lastVerifiedAt, τ_i^state)
```

- `Q_i(t) < τ_i^state` ⇒ 不得作 `fact`，应倾向 `clue` / `requiresVerification`（见 M0.1 状态模式阈值）。
- 缓存失效：核验完成、同 `sourceEventIds` 的 correction/retraction（`SegmentSummaries.revises`）、`generation` 变化。

### C.3 SegmentSummary 在生命周期中的位置

- 属于 **可丢弃的压缩视图**；验证失败不写入（`SegmentSummaries.parse` / `valid`）。
- **不是**权威印象存储；M2 `MemoryImpression` 独立索引。

---

## Query 专节 D：现有能力复用（attention / perception）

### D.1 模块分工（避免重复关联图）

| 能力 | 模块 | 契约用法 |
| --- | --- | --- |
| 词图 / 概念路径 | `attention` `WordGraphRuntime`, `WordGraph`, `WordGraphStore` | M3 **语言线索**扩展：与 `SegmentRecall` 词项互补，不复制图存储 |
| 结构化观测事实 | `InformationStore.merge` + `TaggedObservation.read` | 世界状态印象的 `knowledgeAttr=worldState`；键为 `InformationKey` |
| 视觉/威胁短期记忆 | `ObservationRecall` | HUD/append 通道；**不**写入 Agent `E` |
| 关注引用 | `AttentionFocus` / `FocusReference` | 当前注意力，非历史保护集 |
| 感知事件流 | `an-perception` `PerceptionMemory` 等 | 经 integration 转为 `MemoryCue` + 可选核验，不直接进聊天 transcript |

### D.2 推荐 API 边界（M2/M3）

1. **聊天回忆**：继续 `ChatJournal.recall` → `RecallHit` → `RecallProjection`；M3 加 `ΔV` 在 Agent 内对 hits 去重。
2. **世界/经验回忆**：`InformationStore.latest` / `latestVector` 取样本；`WordGraphRuntime` 查询标签路径（只读快照）。
3. **不写回**：attention 图不因 Agent 印象自动改边；若需学习，走显式 workspace 写路径（`WordGraphStore` 已有 writer 队列）。

### D.3 观测入口

- Forge 侧 `ForgePlatformContext.wordGraph()` 已装配词图（`platform/forge/.../ForgePlatformContext.java`）。
- Agent 侧应经 **agent-integration** 或 MCP 已存在的 perception/vision 工具拿事实，不在 `agent` 内 `import` attention 实现类（Gradle 方向审查时再加依赖）。

### D.4 Uncertainty

| 项 | 说明 | 建议验证 |
| --- | --- | --- |
| **U-D1** | Agent 模块是否新增对 `:attention` 的 compile 依赖 | 边界审查：优先 integration DTO |
| **U-D2** | （已决议） | 使用 `ObservationSource` + `evidenceAvailability`；M2.5 接入 |

---

## 附录：关键类型速查

| 类型 | 路径 |
| --- | --- |
| `TaskStatus` | `task/src/main/java/mcbot/task/spec/TaskStatus.java` |
| `QueryLoop` 公屏/私聊持久化 | `agent/src/main/java/mcbot/agent/runtime/QueryLoop.java` |
| `SegmentSummary` | `agent/src/main/java/mcbot/agent/context/domain/SegmentSummary.java` |
| `SegmentRecall` / `RecallHit` | `agent/src/main/java/mcbot/agent/memory/SegmentRecall.java`, `.../RecallHit.java` |
| `ChatJournal` | `agent/src/main/java/mcbot/agent/memory/ChatJournal.java` |
| `PublicChatSession` | `agent/src/main/java/mcbot/agent/session/PublicChatSession.java` |
| `ChatCompaction` | `agent/src/main/java/mcbot/agent/context/ChatCompaction.java` |
| `PublicChatQuery` | `agent/src/main/java/mcbot/agent/runtime/PublicChatQuery.java` |

---

## M1 / M2 分工与验收（审查决议）

| | M1 `codex/agent-context-protection` | M2 `codex/agent-memory-provenance` |
| --- | --- | --- |
| 核心 | 当前工作保护 | 可溯源印象 |
| 负责 | Lease、`P_*`、预算、`K′`、最终请求检查 | 印象类型、`sources[]`、校验、独立存储 |
| 不负责 | 世界状态推断、记忆生成策略 | 压缩触发、预算决策、任务调度 |

**共享文件**（`ChatJournal`、`PublicChatSession`、`SegmentSummary`）：M2 优先独立印象组件；**共享类接线 → M2.5 串行**。

### 最低验收场景

| 场景 | 预期 |
| --- | --- |
| 闲聊中建房任务仍进行 | 建房依赖不丢；无关历史可压 |
| 同一事件三份 lease | 释两份仍保护；预算只计一次 |
| 后台压缩 `revision++` | 不解除 WORK lease |
| 降级小窗口 | 不静默裁保护证据 |
| 工具未返回 | 未闭合链完整保留（运行期键） |
| 已归档 event 再引用 | 可从 `E` 恢复 |
| 观测 sample 已覆盖 | 可作线索；不冒充当前事实 |
| 初始化/切换上下文 | 旧租约与旧印象不注入 |
| `C(P) > K_eff` | 分级 A；无额外模型请求 |