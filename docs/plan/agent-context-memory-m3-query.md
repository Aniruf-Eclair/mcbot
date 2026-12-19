# M3 回忆：只读 Query 结论（候选池 → 注入）

**基线**：`main-refactor` 上 M1/M2/M2.5 已合入（`56546fb65`、`9fe4bed4c`、`ca79c1d89`）。  
**约束**：v1 **本地召回**，**禁止**额外 LLM 调用。  
**北极星**：隔日玩家提到共同经历（昵称、地点、承诺），Agent 在**无全量历史**下自然续聊。  
**权威设计**：[agent-context-memory.md](./agent-context-memory.md)、契约 [agent-context-memory-contract.md](./agent-context-memory-contract.md) §D。

**范围外**：额外 LLM、M4/M5 恢复决策与成本触发、`an-behavior`。

---

## Q1：attention / 词图 / 信息存储 — 真实查询 API、限额与入口

### WordGraphRuntime / WordGraph / WordGraphStore

| 组件 | 职责 | 对 M3 可用的读 API |
| --- | --- | --- |
| `WordGraphRuntime` | 单服词图生命周期；查询读**已提交快照** | `snapshot()` → `WordGraph`；写路径 `add`/`remove`（异步，M3 回忆**不用**） |
| `WordGraph` | 只读拓扑 | `label(WordLabelQueryParam)`、`path(InfoPathKey)`、`outgoing`/`incoming(WordLabelQueryParam)`、`startingWith`/`endingWith(WordPathQueryParam)` |
| `WordGraphStore` | workspace `/attention` JSON | **包内**；`WordGraphRuntime` 经 `openCurrent` / `WorkspaceSession` 打开 |

**限额（代码常量）**

| 常量 | 值 | 文件 |
| --- | --- | --- |
| `MAX_PATHS` | 2048 | `attention/.../constant/WordGraphLimits.java` |
| `MAX_LABELS_PER_PATH` | 32 | 同上 |
| `MAX_PENDING_WRITES` | 32 | 同上（写队列） |
| 路径查询前缀/后缀 | `labels` 非空且 `size ≤ MAX_LABELS_PER_PATH` | `WordGraph.validQuery` |

**Forge 入口**：`ForgePlatformContext` 构造时 `WordGraphRuntime.openCurrent(WordGraphOpenParam(List.of(AnirufWordPaths, BehaviorWordPaths)))`，暴露 `wordGraph()`。  
路径：`platform/forge/src/main/java/mcbot/forge/entity/ForgePlatformContext.java`（约 L212–219）。

**agent / agent-integration**

- **`agent`**：Gradle **无** `:attention` 依赖（符合契约 §D.3：不在 agent 核内 `import` attention 实现）。
- **`agent-integration`**：`implementation project(':attention')`；当前与词图相关的用法是 **`AttentionFocus`**（工具回执投影 / HUD append），**不是** `WordGraphRuntime` 查询。  
  - `AgentToolExecutor`：`new AttentionFocus()` + `focus.project(...)` 包装 MCP 模型视图（`agent-integration/.../AgentToolExecutor.java` L47、L186–194）。
- **M3 推荐边界（与契约 §D.2 一致）**：在 **agent-integration** 增加只读「语言线索」端口（例如把当前玩家句子的 `SegmentIndex.terms` 映射到 `WordGraph.startingWith` / `endingWith`），以 **DTO** 回传 `InfoPathKey` 或标签前缀；**不在** `agent` 新增对 `:attention` 的 compile 依赖。

### InformationStore

| API | 行为 | 限额 |
| --- | --- | --- |
| `merge(ObservationParam)` | 单写者；整批拒绝则不部分提交 | `MAX_ATTRIBUTES = 4096`（标量 + 向量键合计） |
| `latest(InformationKey)` / `latestVector(InformationKey)` | 按键读**最新** `SampleState` | 无单键历史链；旧 sample 被覆盖即丢失 |

路径：`attention/src/main/java/mcbot/attention/information/InformationStore.java`。

**与 Agent 印象的接线（已有，非词图）**：工具/visual 经 `AgentToolExecutor` → `ObservationCues` → `QueryLoop.stageObservations` → `PublicChatSession.stageObservations` → turn 结束时 `ChatJournal.rememberObservations` → `JournalImpressions.observations` 写入 `MemoryImpression`（`evidenceAvailability=IDENTITY_ONLY`，`usageMode=REQUIRES_VERIFICATION`）。**不**直接读 `InformationStore` 进 agent。

### AttentionFocus

- **用途**：当前 tick/查询内的观测排序、视觉投影、`ObservationRecall` append；**非**历史保护集、**非**跨日存档（契约 §D.1）。
- **限额**：`MAX_GAP=200`、`MAX_REFERENCES=128`、`INTENT_FRAMES=2`（`AttentionFocus.java` L43–45）。
- **查询 API**：`order` / `project`（`@InfoMethod ASSESSMENT`），输入为反射 `Method` + 工具结果；返回字段→行索引映射。

**结论（Q1）**：M3 v1 语言线索用 **`WordGraph` 快照只读前缀查询**（integration 侧）；世界状态线索优先 **已落盘的 `MemoryImpression`（OBSERVATION 源）**，而不是在回忆路径里直读 `InformationStore`（避免绑定代际与「最新态冒充历史」）。`AttentionFocus` 保持实时通道，不进入回忆候选池。

---

## Q2：统一 MemoryImpression + SegmentRecall — `RecallCandidate` 与 `RecallSource`

### 现状（两套平行的「找东西」）

| 源 | 入口 | 产物 | 索引/预算 |
| --- | --- | --- | --- |
| 聊天存档 `E` | `ChatJournal.recall(PublicChatLine)` | `List<RecallHit>` | `SegmentRecall`：Bloom 签名 + 最多 `CANDIDATE_PAGES=12` 页读盘；`QUERY_TERMS=48` |
| 印象索引 | `ChatJournal.impressions(generation)` / `PublicChatSession.impressions()` | `List<MemoryImpression>` | `ImpressionIndex.matchingGeneration`；`MAX_IMPRESSIONS=4096` |
| 印象写入 | `JournalImpressions.quotes`（验证后 segment summary）、`observations`（M2.5 cues） | `MemoryImpression` | 与 journal commit 解耦（失败只 warn） |

聊天 recall **未**读取 `ImpressionStore`；印象 **未**参与 `recallBudget` 计量。

### 建议：`RecallCandidate`（M3.1 统一池元素）

放在 **`agent`**（回忆编排属 agent 契约），包建议 `mcbot.agent.memory.domain` 或 `mcbot.agent.context.domain`：

```text
RecallCandidate
  candidateId        // 池内去重键（见下）
  source             // RecallSource 枚举
  score              // M3.2 本地分（可再算 U_i）
  tokenEstimate      // 投影后预估（或 chars→tokens）
  // --- 证据指针（互斥或组合）---
  chatHit            // Optional<RecallHit>     // CHAT_* 源填充
  impression         // Optional<MemoryImpression> // IMPRESSION_* 源填充
  wordPaths          // Optional<List<InfoPathKey>> // WORD_GRAPH 源（integration DTO，agent 内勿 import attention 类型则用 String pathId）
  // --- 去重 / ΔV ---
  dedupeKey          // 稳定键：chat 用 message_id+quote/kind；印象用 impressionId 或 sources 指纹
  sourceEventIds     // 用于 ΔV 与保护集重叠检测（player/assistant uuid）
  usageHint          // fact | clue | requiresVerification（印象可拷 usageMode；聊天 excerpt 默认 clue）
```

### 建议：`RecallSource` 枚举

| 值 | 含义 | 填充字段 |
| --- | --- | --- |
| `CHAT_SEGMENT_ITEM` | 归档页内 `SegmentSummary.Item` 命中 | `chatHit`（item 非 null） |
| `CHAT_RAW_EXCERPT` | 无摘要或 legacy 原文摘录 | `chatHit`（item.kind=excerpt） |
| `CHAT_ACTION_OUTCOME` | 仅动作行匹配 | `chatHit`（item null） |
| `IMPRESSION_CHAT_QUOTE` | 来自 verified segment → `JournalImpressions.quotes` | `impression`，`MemorySourceKind.CHAT` |
| `IMPRESSION_OBSERVATION` | 视觉 identity 印象 | `impression`，`MemorySourceKind.OBSERVATION` |
| `WORD_GRAPH_PATH` | 词图路径线索（地点/行为概念） | `wordPaths` 或 integration 提供的 pathId 列表 |
| `IMPRESSION_ACTION` | 预留：`ActionSource` 落地后 | `impression`，`MemorySourceKind.ACTION` |

**生成路径（M3.1，均无 LLM）**

1. `SegmentRecall` 逻辑**保留**；将 `result()` 的每个 `RecallHit` 映射为 `RecallCandidate`（`source` 由 item 形状判定）。
2. 对当前 `PublicChatLine` 做与 `SegmentRecall` 相同的 `terms(text, QUERY_TERMS)`，在 `ImpressionIndex` 上对 `text`/`structured`/`contentKind` 做本地匹配（generation 过滤与 `impressions()` 一致）。
3. （可选 v1.1）经 **agent-integration** `RecallCluePort.queryTerms(Set<String>)` 返回 `WORD_GRAPH_PATH` 候选，**不**写回图。

**统一 recall API 形态（目标）**

```text
RecallOrchestrator.candidates(PublicChatLine current, long sessionGeneration, RecallCluePort clues?)
  → List<RecallCandidate>
```

`ChatJournal.recall` 可演进为薄包装：只产出 chat 子集，或由 orchestrator 内部调用现有 `SegmentRecall` 管线。

---

## Q3：SegmentRecall / RecallHit / RecallProjection / RecallParam — 复用 vs 扩展

### 应复用（不改语义）

| 类型 | 复用方式 |
| --- | --- |
| **`SegmentRecall`** | M3.1 **继续**负责 Bloom 候选页、`accept` 修订链、`RecallHit` 排序；不塞进印象逻辑 |
| **`RecallHit`** | 聊天证据的**规范承载**；`archiveId` + `turn` + `item` + 可选页级 `summary` |
| **`RecallProjection`** | **仅**把「已选中且仍表现为聊天引用」的 hits 转为 JSON 数组；字段契约不变（`message_id` = 被引用行 uuid，assistant 时 `player_message_id`） |
| **`RecallParam`** | `current` + `maxTokens` + `estimate`；`ChatCompaction.recallBudget` 继续算「当前轮 player 信封里还能塞多少 recall」 |

**硬限额（保持）**：`RECALL_ITEMS=4`、`MAX_RECALL_TOKENS=1024`（`ChatLimits`）；`RecallProjection.render` 按 token **与**条数截断。

### 应扩展（M3.2–M3.4）

|  concern | 扩展点 |
| --- | --- |
| 候选池 | 新增 `RecallCandidate`、`RecallOrchestrator`（或 `MemoryRecall`），**不**把印象塞进 `RecallHit` |
| 评分 | 本地 `ScoreFeatures`：`SegmentRecall` 已有词命中分 + 印象侧文本重叠 + `knowledgeAttr`/`usageMode` 权重 + 时间衰减（tick/`observedAt`）；**不算** LLM |
| ΔV / 背包 | 在 `List<RecallCandidate>` 上按 `dedupeKey`、`sourceEventIds` 去重；在 `RecallParam.maxTokens`（及后续 `K′` 剥离后余量）上做贪心；输出拆成 **`List<RecallHit>`（聊天）** + **`List<MemoryImpression>`（印象摘要行）** |
| 印象投影 | **新** `ImpressionRecallProjection`（或扩展 `RecallProjection` 的第二入口）：把选中印象渲染为 **与 `recalled_history` 同数组** 的元素（建议 `kind: "impression"` + `impression_id` + `quote`/`text` + `usage_mode` + `sources` 摘要），避免与 `SegmentSummary.Item` 字段混淆 |
| 保护集 | M1 `ContextBudgetGuard` 剥离顺序已固定：**先 strip recall**；M3 注入物须同一 `recalled_history` 键以便一次剥离 |

### 不应做

- 用 `SegmentSummary.Item.kind` 承载 `knowledgeAttr` / `usageMode`（契约 §3.1）。
- 让 `RecallHit` 直接持有 `MemoryImpression`（破坏「聊天证据 vs 印象」边界）；用 `RecallCandidate` 在上层.union。

---

## Q4：注入点 — `PublicChatSession.recall` → `recalled_history` vs `queryWindow` / `K′` / KV 前缀

### 当前管线（代码顺序）

```text
PublicChatSession.begin
  → firstVisible / 保护 lease 裁剪可见 turns
  → recall(budget, player, carry, visible, visibleCompacted)
       → ChatCompaction.recallBudget(...) → RecallParam | null
       → journal.recall(current) → List<RecallHit>
       → RecallProjection.render → JSON 字符串
  → PublicChatFrame(recalledHistory=...)

PublicChatQuery.begin
  → messages = history(visible turns) + current(..., frame.getRecalledHistory(), self)
  → 若 recalled 非空：recalledPrompt = current 消息（用于后续精确定位剥离）

QueryLoop → queryWindow → ContextBudgetGuard
  → 若 C(P) > K_eff：stripRecall（去掉 current 上 recalled_history，保留 earlier_summary + current_message）
```

**关键文件**

- 注入字符串：`PublicChatSession.recall`（`PublicChatSession.java` L205–218）。
- 嵌入信封：`PublicChatProjection.current(..., recalled)` → JSON 字段 **`recalled_history`**（`PublicChatProjection.java` L152–163）。
- 预算：`ChatCompaction.recallBudget` 用「**无 recall 的 current**」与「带 recall JSON 的 current」差分计量（L223–229），**不是**全窗 `K′`。
- 工具批优先：`PublicChatQuery.reserveWindow` / `fitReceipts` 在空间不足时 **stripRecall**（L255–281）。
- 保护超限：`guardModelRequest` 传入 stripRecall，清空 `recalled_history`（`PublicChatQuery.java` L158–166 + `ContextBudgetGuard` L38–93）。

### 与 `queryWindow` / `K′` 的关系

| 概念 | 实现现状 | M3 注意 |
| --- | --- | --- |
| `K_eff` | `inputBudget - C_fixed`（`ContextBudgetGuard`） | 保护集膨胀时 **先丢 recall** |
| `K′` | `K_eff - C(P)`（契约 §4） | M3 选中的印象/聊天 recall 总量应 configurable 上限，且计入 **同一** `RecallParam.maxTokens` 或后继从 `K′` 分配的 `recallTokenCap` |
| `queryWindow` | `ConversationWindow.forQuery` 裁历史+工具+system | **可见 turns** 已在 `begin` 时确定；recall **不**增加 history 行，只胀 **最后一条 user** |
| KV / 前缀稳定 | system+tools+history 前缀随 turns 变；**当前 user** 含 `recalled_history` | 每轮 recall 内容变 → **仅尾部 user 块**变，利于前缀命中；**不要**把 recall 拆成独立 system 消息（破坏现有 `MinecraftPrompts` 分层） |

### M3.4 推荐注入策略

1. **主注入点不变**：仍在 `PublicChatSession.recall` 之后、`PublicChatFrame` 携带字符串；M3 将 `RecallOrchestrator` 输出经 **聊天** `RecallProjection` + **印象** `ImpressionRecallProjection` 合并为 **单一 JSON 数组**，再交给 `PublicChatProjection.current`。
2. **预算**：先 `recallBudget` 得 `maxTokens`；在 orchestrator 内 knapsack；渲染阶段复用 `RecallParam.estimate` 闭包（已对 `PublicChatProjection.current` 实测）。
3. **剥离一致性**：合并数组仍挂在 `recalled_history`；`recalledPrompt` 比对逻辑（`PublicChatQuery` L511）需识别「仅印象行」变化。
4. **非必要不写 queryWindow**：不要把 recall 改成多轮 history 行，除非 M4「恢复原文前缀」单独立项。

---

## M3 任务分解（M3.1–M3.5）

| 阶段 | 目标 | 主要路径 | 依赖 | 可并行 lane |
| --- | --- | --- | --- | --- |
| **M3.1 候选池** | 统一 `RecallCandidate` + chat/impression（+ 可选 word path）收集 | `agent/.../memory/`（新 orchestrator）、`ChatJournal`、`SegmentRecall`；integration：`agent-integration/.../memory/`（`RecallCluePort`） | M2 印象索引、M2.5 observation 写入 | Lane A：agent 池类型 + chat 映射；Lane B：integration 词图只读端口（worktree） |
| **M3.2 评分** | 本地 `U_i` / 特征分，无 LLM | `agent/.../memory/` 或 `.../context/` scoring 包；常量对齐 `agent-context-memory.md` 附录 | M3.1 | 与 M3.1 串行 |
| **M3.3 去重 + 背包** | `ΔV` 近似（`dedupeKey`、`sourceEventIds`）+ `RecallParam.maxTokens` 贪心 | 同上；单测夹具复用 `SegmentRecallTest`、`ImpressionStoreTest` | M3.2、M1 `K′` 语义（剥离顺序） | 可与 M3.5 诊断字段设计并行 |
| **M3.4 自动注入** | orchestrator → 合并 JSON → 现有 `recalled_history` | `PublicChatSession.recall`、`RecallProjection` / 新 impression 投影、`PublicChatQuery` strip 兼容 | M3.3 | 单 lane（触共享 session 文件） |
| **M3.5 诊断** | 可回放：候选数、去重丢条、选中 source 分布、token 计量、是否被 strip | `agent` logging（脱敏）；可选 counters 挂 `ContextBudgetGuard` / `PublicChatQuery` | M3.4 | 与 M3.4 交错（先接口后实现） |

**Gradle / 模块**

- 回忆编排：**`:agent`**。
- 词图/InformationStore 只读：**`:agent-integration`**（已有 `:attention`）。
- **禁止** `:agent` → `:attention`（契约 U-D1；用端口 + DTO）。

---

## MVP 切片（北极星最小闭环）

**场景**：玩家次日公屏说「还记得火柴盒基地吗？」/「我们上次说的营地改址」——窗口内**无**完整旧 turn，但有 segment 摘要 + 印象索引。

**MVP 必做**

1. M3.1：`SegmentRecall` 命中 → `RecallCandidate`（已有 E2E 行为，`SegmentRecallTest` 类场景）。
2. M3.1：对 player 句 **`terms` 匹配** `MemoryImpression`（`IMPRESSION_CHAT_QUOTE` + 含 `location`/`commitment` 的 `contentKind`）。
3. M3.2–M3.3：简单分（词重叠 + `own/personal` 规则延续）+ 同源去重 + `RECALL_ITEMS`/`MAX_RECALL_TOKENS` 背包。
4. M3.4：合并进 **`recalled_history`**；玩家看到 Agent 回复承接地点/承诺，**不要求**恢复全原文。

**MVP 不做**

- `WordGraph` 路径召回（可 M3.1 Lane B 跟进）。
- `InformationStore.latest` 直出「当前事实」。
- 印象行之外的新 user 消息或 system 注入。
- 任何摘要/回忆 LLM。

**验收建议**：扩展 `SegmentJournalTest` / `PublicChatSessionTest` 模式——预植归档+印象索引，隔代 `sessionGeneration`，断言 `frame.getRecalledHistory()` 含预期 `message_id` 或 `impression_id` 且 reply 测试钩可接 location 关键词。

---

## 不确定性（≤3）

| ID | 问题 | 建议验证 |
| --- | --- | --- |
| **U-M3-1** | 印象行并入 `recalled_history` 后，现有模型提示是否把它们当「可执行 instruction」 | 回放 + 约束 copy；必要时 JSON `kind: impression` + system 说明（仍无新 LLM） |
| **U-M3-2** | `recallBudget` 仅度量 **current 信封**，未扣 `C(P)`；保护集极大时 recall 先被 strip，是否与「优先线索」产品预期一致 | 用 `ContextBudgetGuard` 集成测试测 strip 后北极星是否仍满足 |
| **U-M3-3** | `WORD_GRAPH_PATH` 与 `SegmentRecall` 词项如何对齐（中文 bigram vs `InfoLabel` id） | integration spike：`terms` → `startingWith` 命中率辞典 |

---

## 证据索引（实现锚点）

| 主题 | 路径 |
| --- | --- |
| 词图运行时 | `attention/src/main/java/mcbot/attention/algorithm/WordGraphRuntime.java` |
| 词图查询 | `attention/src/main/java/mcbot/attention/algorithm/WordGraph.java` |
| 信息存储 | `attention/src/main/java/mcbot/attention/information/InformationStore.java` |
| 关注投影 | `attention/src/main/java/mcbot/attention/focus/AttentionFocus.java` |
| Forge 词图 | `platform/forge/src/main/java/mcbot/forge/entity/ForgePlatformContext.java` |
| 聊天 recall | `agent/.../memory/ChatJournal.java` `recall`；`SegmentRecall.java` |
| 印象 | `ImpressionStore.java`、`JournalImpressions.java`、`MemoryImpression.java` |
| 注入 | `PublicChatSession.java` `recall`；`PublicChatProjection.java` `recalled_history` |
| 预算/剥离 | `ChatCompaction.java` `recallBudget`；`PublicChatQuery.java`；`ContextBudgetGuard.java` |
| 契约 §D | `docs/plan/agent-context-memory-contract.md` |