# R4 设计/接口任务单（R4.1～R4.x）

**状态**：规划；**不写 Java、不启动 R4.1 实现**。  
**输入**：[agent-query-frame.md](./agent-query-frame.md)、[R4.0 差距与决议](./agent-query-frame-r4-contract-gap.md)（含 D-R4-1～D-R4-4）、[架构总览](./agent-architecture-boundary-refactor.md) §四红线。  
**阶段编号**：与 [agent-query-frame.md §5](./agent-query-frame.md#5-实施顺序与验收) 一致；本单仅列 **设计冻结 / 接口契约 / 审查验收**，代码派工在门禁通过后另开实现卡。

---

## 启动门禁（实现级 R4.1 之前必须满足）

| 门禁 | 含义 | 对照 |
| --- | --- | --- |
| **G-P0** | **集成测试 P0 恢复**：主线（或合入边界重构的验收树）上 `:agent:test`、`:agent-integration:test` 及架构总览 §四统一验收命令中的 **P0 模块** 全绿，无未解释的 `@Ignore` 掩盖 R0～R3 回归。 | [agent-architecture-boundary-refactor.md §四](./agent-architecture-boundary-refactor.md#四统一架构红线统一验收命令) |
| **G-DOC** | R4.0 四项决议（D-R4-1～4）已写入 gap 文档且与 query-frame 交叉链接。 | [agent-query-frame-r4-contract-gap.md § R4.0 决议](./agent-query-frame-r4-contract-gap.md#r40-契约审查决议已决议) |
| **G-IMPL** | **正式启动 R4.1 Java 实现** 须在 **G-P0 + G-DOC** 同时满足后；此前仅允许本单所列文档/ADR/端口草图与替身测试规格。 | 父会话；R0～R3 已合入 `main-refactor`（见 git 历史） |

Forge 单测失败等待独立 query 卡处理，**不替代** G-P0 对 agent/integration 的要求。

---

## 结构化现场：单链投递（设计约束）

避免重复现场通道；与 gap 文档「结构化现场投递」表一致，设计任务须显式引用：

```text
idleVision / PerceptionResult
  → ObservationFactProjection → structuredFacts (integration)
  → StructuredObservationPackBridge → StructuredObservationPack
  → QueryLoop / StructuredObservationDelivery（tool 侧车 pin）
  → 契约视图 observations[]（O 池，可裁剪）+ 被引用部分 → P_tool
  → turn 结束 stageObservations → 印象（H 候选，非当前请求 must-keep 默认）
```

唤醒提议携带的现场条目 **不得** 新建 parallel pack 类型；应映射为与 tool 链相同的 **结构化载荷 + 来源元数据**，并遵守 [D-R4-1](./agent-query-frame-r4-contract-gap.md#r40-契约审查决议已决议) **同证只计一次**。

---

## 任务清单

每项：**Goal** = 设计交付；**依赖** = 前置任务或门禁；**验收** = 文档/设计评审通过标准（非代码绿）。

### R4.0 · 查询帧契约与替身规格（对应 §5 R4.0）

| ID | Goal | 依赖 | 验收 |
| --- | --- | --- | --- |
| **T-R4.0-1** | 冻结 `QueryFrame` / `QueryTrigger` **Agent 消费契约**（字段语义对齐 §1 表：`queryId`、`trigger`、`playerMessage?`、`observations[]`、`workingContext`、`protection`、`recalledHistory`、`bindingGeneration`、`sessionGeneration`）；纯玩家 / 混合 / 纯环境三种输入的端口级序列图。 | G-DOC | ADR 或 query-frame 附录 PR：**三种输入**各一例 JSON/表格；链回 [§1](./agent-query-frame.md#1-当前约束与目标帧) |
| **T-R4.0-2** | 定义 R4.0 **替身测试规格**（假时钟、假模型、假 `QueryFramePort`）：记录三种输入下禁止出现 `current_message.sender`（无玩家时）、混合帧玩家原文次数 = 1。 | T-R4.0-1 | 测试计划章节：断言列表 + 与 gap §1「验证建议」一一对应；**不要求**此时实现 Java |
| **T-R4.0-3** | `frame.getCurrent()` 调用点 **回归表**（grep 清单）：标注 R4.1 必须改 / 可保留 / 环境路径禁用。 | gap §1 | 表格 ≥ `PublicChatQuery`、`PublicChatSession`、保护/Lua 锚点主要调用点 |

### R4.1 · 生命周期与唤醒消费面（对应 §5 R4.1）

| ID | Goal | 依赖 | 验收 |
| --- | --- | --- | --- |
| **T-R4.1-1** | 冻结 **发言身份 taxonomy**（玩家 / Agent / 环境触发 / 工具结果 / 沉默 / 仅动作）及投影规则；明确环境不得伪造成玩家（含 supplier 封装边界）。 | D-R4-3 | 设计节写入 query-frame 或独立 ADR；链 [§4](./agent-query-frame.md#4-哪些内容进入聊天骨架)；**不写** transcript 编码（属 R4.4） |
| **T-R4.1-2** | 定义 **查询状态机**：组帧前复核提议、组帧后冻结新唤醒、续轮/纠正仍过守卫；每会话单活动查询与 `AgentQueryQueue` 对齐说明。 | T-R4.0-1 | 状态图 + 与 [§2](./agent-query-frame.md#2-谁决定何时冻结) 四条冻结规则逐条映射 |
| **T-R4.1-3** | 冻结 **integration 唤醒适配面**：输入 `WakeProposal`（attention，R5 实装）、输出 Agent `QueryTrigger`；三态反馈（提议已接收 / 请求已发送 / 投递已确认）；忙闲、授权、合并/延后/拒绝表。 | D-R4-2 | 接口草图（Java 包名级，无实现）；**agent 侧零 attention 类型** 的依赖图 |
| **T-R4.1-4** | **假提议源**集成测试规格：挂起首包 HTTP、双次同事件提议 → 单待议；时钟过期 → 不补发（gap §4 验证建议）。 | T-R4.1-2、T-R4.1-3 | Given/When/Then 文档；标注实现前 `@Ignore` 桩位置 |
| **T-R4.1-5** | **Query 单一所有者**释放工具租约与查询结束分账（衔接旧 R4.6 前半）；与 `activeToolQueryId` / `pending` frame 关系说明。 | T-R4.1-2 | 序列：查询结束 → 租约释放 → 再评估候选；链 §5 R4.1 验收行 |
| **T-R4.1-6** | **`structuredFacts` → `observations[]`** 映射说明：与 tool 侧车、`pin`、`wireCopy` 共存规则；唤醒现场条目复用同一契约（见上文单链图）。 | D-R4-1、D-R4-2 | 表：现有类名 → 目标契约字段；声明 **禁止第二条现场管道** |

### R4.2 · 现场与历史预算（对应 §5 R4.2）

| ID | Goal | 依赖 | 验收 |
| --- | --- | --- | --- |
| **T-R4.2-1** | 冻结 **`P_trigger` / `P_work` / `P_tool` / `O` / `H`** 计量与 `P′`、`K′`、`S*` 对照；同证只计一次的去重键规则。 | D-R4-1 | 公式节与 [§3](./agent-query-frame.md#3-现场与历史怎样共用窗口) 一致；与 `ContextBudgetGuard` 差异表 |
| **T-R4.2-2** | 分级 A 兜底顺序与 `PROTECTED_CONTEXT_OVERFLOW` 触发条件（观察剥离步骤相对 `stripRecall`）。 | T-R4.2-1 | 流程图；链记忆契约 §4 |
| **T-R4.2-3** | R4.2 **替身压测规格**：大观察 + 重复回忆；玩家 WORK 仍在；保护超限模型调用数为零；138/85/173 Token 等回归索引。 | T-R4.2-1 | 测试矩阵引用 audit 旧 R4.2/R4.3 验收语义 |

### R4.3 · 发言、沉默、回执与结束（对应 §5 R4.3）

| ID | Goal | 依赖 | 验收 |
| --- | --- | --- | --- |
| **T-R4.3-1** | 工具续轮期间再提议 → **原帧不变** 的接口守卫说明；首批回执保护至查询结束。 | T-R4.1-2 | 与 gap §4「续轮中注入 wake」用例对齐 |
| **T-R4.3-2** | 纠正请求、`correctPublicReply` 与查询冻结的守卫清单；沉默不产生发言。 | T-R4.1-1 | 检查表链 §5 R4.3 验收行 |

### R4.4 · 独立发言持久化（对应 §5 R4.4）

| ID | Goal | 依赖 | 验收 |
| --- | --- | --- | --- |
| **T-R4.4-1** | Transcript **事件类型与锚点**编码；旧档只读、缺半轮 assistant、合法独立发言 vs 损坏交换。 | T-R4.1-1 | 迁移策略节；**不得** contradict D-R4-3 已冻结身份 |
| **T-R4.4-2** | 环境查询 `outcomeEventId + sequence` 与工具 `queryId + invocationId` 统一建模说明。 | gap §2 | 实体关系图；链 §4 工具链段落 |

### R4.5 · M3 召回装配（对应 §5 R4.5）

| ID | Goal | 依赖 | 验收 |
| --- | --- | --- | --- |
| **T-R4.5-1** | 环境帧召回 **禁止借用最近玩家身份**；已保护事件不重复召回 — 与 `RecallOrchestrator` 入参 `current` 脱钩设计。 | T-R4.1-1、T-R4.2-1 | 场景表：同 UUID 改名 / 同名异 UUID / 纯环境帧 |

### R4.6 · 双世代与修订（对应 §5 R4.6）

| ID | Goal | 依赖 | 验收 |
| --- | --- | --- | --- |
| **T-R4.6-1** | 检查站矩阵测试规格：仅改 binding / 仅 `archiveContext` / 仅 bump `revision` 三路；迟到回调拒绝写入。 | D-R4-4 | 矩阵表复制 gap D-R4-4 职责表并增「期望结果」列 |
| **T-R4.6-2** | `QueryFrame` 携带 `bindingGeneration` + `sessionGeneration` 的组帧时赋值规则（互不推导）。 | T-R4.0-1、D-R4-4 | 表：事件类型 → 校验哪几个字段 |

### R5（仅接口占位，不展开实现）

| ID | Goal | 依赖 | 验收 |
| --- | --- | --- | --- |
| **T-R5-0** | 记录 R5 与 R4 边界：**attention 生产 `WakeProposal`** 替换假提议源；词图只读线索不进 `observations[]` 混淆。 | T-R4.1-3 | 一页「R5 接入检查表」；**不写**词图/MCP 实现细节 |

---

## 建议执行顺序

```text
G-DOC（已完成）→ T-R4.0-* → T-R4.1-*（含身份、唤醒面、structuredFacts）
  → 等待 G-P0 → 【实现门禁打开】→ R4.1 实现卡
  → T-R4.2-* ‖ T-R4.6-1（可并行设计）
  → T-R4.3-* → T-R4.4-* → T-R4.5-*
  → T-R5-0（R4 验收后）
```

---

## 参考索引

| 文档 |
| --- |
| [agent-query-frame.md](./agent-query-frame.md) |
| [agent-query-frame-r4-contract-gap.md](./agent-query-frame-r4-contract-gap.md) |
| [agent-architecture-boundary-refactor.md](./agent-architecture-boundary-refactor.md) |
| [agent-context-memory-contract.md](./agent-context-memory-contract.md) |