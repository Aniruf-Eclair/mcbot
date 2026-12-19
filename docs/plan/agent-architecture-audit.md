# Agent 架构审计与派工单

**派工顺序**　M3 Lane A 已接线。**总览与红线**见 [agent-architecture-boundary-refactor.md](./agent-architecture-boundary-refactor.md)。顺序：**R0 只读清单** → R1 → R2∥R3 → R4 → R5 → M4。R4、R5 编号及执行顺序见[查询帧计划](agent-query-frame.md) §5。本文以 `main-refactor` 的 `eb0e376f1` 为基线，只整理任务，未改实现。旧卡按下表归入同一队列，不重复派发。

| 任务 | 旧卡 | 交付边界 |
| --- | --- | --- |
| R0 | 新增 | 只读迁移清单（已交付并归档，见 git 历史）；tick/毫秒混算记入清单并在 **R2.2** 修复 |
| R1 | A、G | Agent 标签清零与防回流。卡 G 只读审计已完成，`61547672e` |
| R2 | G 的兼容迁移部分 | 观测来源、时钟、世界有效性归还 MC 侧 |
| R3 | H | 先核对移动重试，再迁移能力判定与说明 |
| R4 | B、C、D、E、F、I | 纳入通用查询帧阶段，保留原玩家路径回归 |
| R5 | 唤醒及 M3 Lane B | 先于 M4 排期，M4 算法应能在未开启适配时使用 |

**依赖方向**　现有 [integration 构建](../../agent-integration/build.gradle) 依赖 Agent、attention、MCP 和 an-perception，an-behavior 目前只在其测试依赖中。Agent 编译依赖 common、mcp、workspace、platform:ui、task。目标仍由 Forge 装配，调用时 Agent → 自有通用端口 → integration 适配 → 已注册能力，结果反向返回。Java 编译时由适配器实现 Agent 端口，玩法模块不引用 Agent 类型。避免让 Agent 反向依赖 integration，或让 MCP 为返回业务结论而引用 Agent。优先复用已有 MCP 结果与注册机制，禁止把规则从 Agent 平移到 integration。

## 1. 信息标签的边界

用户决议是 MC 信息标签只给 MC 相关模块用。`:agent` 处理对话、模型请求、证据、回忆和预算，内部禁止声明、读取或推断 MC 标签。玩家消息提到坐标，也不会让摘要器成为 MC 观测源。保留 EventId、来源、知识属性、核验状态、调用 ID 和模型协议字段，这些承担独立业务语义。

### 核查结果

统计 `src/main/java` 下引用 `mcbot.common.information` 的文件数及两种注解的出现次数。行数采用 `wc -l`。下表统计已合入 M3 的 `eb0e376f1`。

| 范围 | 文件 | `@InfoMethod` | `@InfoParam` |
| --- | ---: | ---: | ---: |
| `:agent` 基线 | 56 | 214 | 433 |
| `:agent-integration` 基线 | 11 | 52 | 71 |

基线 `:agent` 分布为 runtime 17、memory 15、context 14、session 5、tool 3、compat 1、protection 1。`PublicChatSession` 用标签描述预算、集合和摘要，`PublicChatQuery.prepareQueryWindow` 给协议消息和预算打标签。检索未发现本模块直接依赖 attention 类型、消费标签反射或在普通业务表达式里使用 MethodTag / ParamTag。`:agent` 仍通过 [build.gradle](../../agent/build.gradle) 使用 common、mcp 等，移除标签不等于删除这些工程依赖。

从仓库根复核，实施时另对最新工作区重算，识别基线之后的变化。

```sh
for module in agent agent-integration; do
  tree=mod/$module/src/main/java
  git grep -l 'mcbot\.common\.information' eb0e376f1 -- "$tree" | wc -l
  git grep -ohE '@Info(Method|Param)' eb0e376f1 -- "$tree" | sort | uniq -c
done
rg -l 'mcbot\.common\.information' agent/src/main/java | wc -l
rg -o --no-filename '@Info(Method|Param)' agent/src/main/java | sort | uniq -c
```

### 标签在哪里真的影响行为

| 位置 | 实际用途和处置 |
| --- | --- |
| `common/information/InfoRelations`、`InformationAnnotationsTest` | 前者按传入方法解析关系，后者验证样例的反射语义。检索 mod 的 Gradle 脚本和 Agent 测试未见强制全包扫描。仓库外检查未核实。 |
| `mcp/dispatch/McpToolDispatcher.callModel / projection`、`mcp/wire/ModJson.orderedLists` | 按入口方法是否有 InfoMethod 决定部分模型投影能否执行。对非 trusted 路径，重排列表需 sortable，筛选需有 filterScope 和 filterable。不得清洗 MCP 或玩法结果字段，也不能据此要求每个 Agent DTO 加标。 |
| `attention/focus/AttentionFocus`、`attention/information/TaggedObservation、TaggedFrame、TaggedVision` | 读取方法、参数、字段上的信息，识别观测、列表与单位。保留 MC 生产端。M3 的聊天 term 与印象召回继续独立，禁止把词图标签枚举引入 Agent。 |
| [ObservationCues.from](../../agent-integration/src/main/java/mcbot/agent/integration/memory/ObservationCues.java) → `AgentToolExecutor` → `PublicChatQuery.stageObservations` → `PublicChatSession.finish` → `JournalImpressions.observations` | 观测适配器按绑定、维度和实体过滤视觉样本，将 `ParamTag.VISIBILITY.name()` 写进 `ObservationInformationKey.attribute`。Agent 侧虽无枚举引用，仍镜像了键结构，并将 attribute、role 等用于印象来源标识。删除或重命名字段会改变去重及旧档行为。 |

**与 G 报告的衔接**　沿用 G 第 2–6 节的逐方法分类与旧档测试。G 第 7 节对两种 DTO 字段标注的保留意见由 R1 取代，R1 同步删除两类 DTO 的 MC 注解并保持数据字段和旧键，R2 再迁移结构。`bindingGeneration` 来自随机值，验收检查换绑后变化，不假定单调递增。trusted 投影是否要求入口注解以 `McpToolDispatcher.projection` 的条件为准，不能把非 trusted 路径的门槛套给所有调用。

`.cursor/skills/mcbot-mod/SKILL.md` 的「MC 信息标注」和 `.agents/skills/mcbot-mod-architecture/SKILL.md` 的验收条款按传递 MC 信息判断，容易扩大到所有承载聊天数据的内部方法。派工时显式附上用户决议。修订技能须另获用户点名，本轮不改规则。

## 2. 会话的真实边界

[PublicChatSession](../../agent/src/main/java/mcbot/agent/session/PublicChatSession.java) 基线 963 行。M3 已在 `recall` 中接通候选检索、预算估算、选择、诊断和投影。以下按符号定位。

`QueryLoop.run → PublicChatQuery.begin → PublicChatSession.begin` 载入存档、刷新近期保护、安排压缩、写入本轮玩家行并生成 frame。每次模型请求由 `queryWindow` 选窗、`guardModelRequest` 校验，纠正请求也走这两个关口。回复、沉默、仅动作各有结果语义，最终由 `finish` 校验 frame 身份和 transcript 长度，再发布结果、印象和检查点。

| 决策 | 当前落点 | 建议所有者 |
| --- | --- | --- |
| 会话提交和取消 | begin、finish、stageObservations、remember、echoesPlayer | 保留 Session 对外门面及唯一写入口。它持有 pending、turns、activeBytes、through、revision 和保护对象，按现有顺序落盘，禁止共享可变列表给拆出的组件。 |
| 证据恢复和时序 | conversationSnapshotForProtection、recoverMessagesForEvents、wireEventOrderForProtection、mergeRecoveredWithConversation | session 内的只读证据恢复器负责查找，纯合并函数处理顺序与去重。租约仍由 protection 管理，最终窗口与满足性仍由 context / runtime 校验。 |
| 启动恢复 | restore、restoreBrief、recover、snapshot | 分清加载检查点与超限退役。恢复器给出候选状态，Session 一次应用。ChatJournal 继续持有归档、校验和索引格式。 |
| 后台调度与提交 | scheduleQuietly、commitQuietly、schedule、nextRepair、repairPage、complete、archive | 独立协调器持有任务、重试和补页队列。Session 负责校验当前状态与提交，ChatCompaction 负责预算和选页。保持现有调度器。 |
| 召回 | recall、visibleContextEventIds | memory 评分筛选，session 包的 RecallEnvelopeMeter 与 RecallHistoryProjection 负责估算和渲染。Session 提供本轮快照，R4.5 只提取装配。 |

**最值得单测的开销**　无缺失事件时快返回。有缺失时先查 frame、活动 turns，再按需读归档。恢复成功后，现有建序逻辑会再读全部归档，即使刚才只从 turns 补回一行。选窗和发送前校验各自调用一次恢复，存在重复 I/O 的可能。这里是代码路径判断，尚无实测耗时。查找优先级与时间顺序不同，建序必须保持「归档最早到最新 → session.turns → frame 补缺」，分页索引原本最新在前，须跨页整体反转。不要用查找顺序替换时间顺序。

### 其他热点抽查

下表按基线列举，行数只用于定位。后续按规则归属与回归风险排序。

| 文件（`mcbot.agent` 下） | 行数 | 证据与取舍 |
| --- | ---: | --- |
| runtime/PublicActions | 506 | `normalizeMovementArgs` 会改写重试距离，按角度记录 walk 请求减进度，按方向记录 move_to 请求值与回执余量的较小值。`an-behavior` 的 `BehaviorRuntime` 已计算到原目标的直线距离，并由 `MoveMcpController` 输出。直线余量、路线和同方向的新目标不可直接等同。优先核查能力侧契约。 |
| runtime/PublicChatQuery | 531 | 同时处理租约、裁剪、回复、回声、续轮与摘要模型调用。优先隔离回复判断，保留单次查询的 queryId、工具序号与 close 生命周期。 |
| runtime/QueryLoop | 397 | `run` 和 `correctPublicReply` 均组装请求并校验，纠正使用不同提示与工具集。先测两条发送路径，避免拆分时绕过守卫。 |
| memory/ChatJournal | 343 | restore、archive、publish、completeSummary、recall 涉及一致性。先隔离只读查询，归档和检查点发布保留同一责任方。 |
| context/ConversationWindow | 377 | 按预算选取关联轮、保护组和普通历史，职责相对集中。保留原算法与测试，本轮不按行数拆。 |

## 3. 可直接派发的任务

复制下列公共头、共同约束和一个编号任务（R4 按查询帧计划 §5 映射旧任务）。以已合入的 M3 为起点，各卡从上一个已验收提交继续，避免把并行修改纳入自己的提交。只读核查与实施分开交付，出现需要改变产品语义的差异先回报。

```text
Read first (repo 根相对路径，缺一不可):
- docs/module-structure.md                      （A/B 目录、domain/enum/constant/mcp 权威全文）
- .cursor/skills/mcbot-mod-architecture/SKILL.md   （链到 .agents 权威正文）
- .cursor/skills/mcbot-mod/SKILL.md

涉及跨模块或跨能力规则、工具开放、回执、依赖审查时加读:
- .cursor/skills/mcbot-module-boundaries/SKILL.md
- docs/module-boundaries.md

可选文档（按 Scope 点名）:
- docs/task-scheduling.md
- docs/module-layout-r0.md
- docs/plan/module-boundary-audit.md            （只读排查任务）
- <A>/README.md
```

**共同约束**　每卡只改允许范围与对应测试，其余只读。下述包均落在对应模块 src/main/java 或 src/test/java。除卡内明确修正外，保持旧档可读、服务端串行时序、模型可见语义、工具调用、保护和预算行为。禁止新增跨模块反向依赖、给 Agent 添加 MC 信息标签、启动游戏、请求真实模型或推送。实现卡从 mod 运行 `./gradlew :agent:test :agent-integration:test --rerun-tasks --no-build-cache`，另跑卡内验收，报告通过、失败、跳过与差异。每卡单独 git commit，只提交本卡文件，回报短 SHA 和标题。只读卡不修改、不提交。

### R0 · 只读迁移清单

**范围**　全仓库只读；交付类/方法级五列表（原 `agent-architecture-boundary-r0-inventory.md` 已归档，见 git 历史）。重点：**无 MC import 但复制玩法规则**的隐性耦合。不修改、不提交产品源码。

**验收**　清单覆盖 Agent memory/runtime/session/tool、integration 各子包、Gradle/YAML/存档格式；每条映射到 R1–R5 阶段编号。由 Query 子代理 commit 文档。

---

### R2.2 实施卡 · 时间比较（可与 R2.1 分批；建议 R0 标 P0 后尽快修）

**触发证据**　`ObservationCues.from` 将 `VisualSample.getTick()` 写入观测时间。[JournalImpressions.observations](../../agent/src/main/java/mcbot/agent/memory/JournalImpressions.java) 原值写进 `observedAt`，附 `structured.clock=server_tick`。`RecallOrchestrator.impressionCandidates` 以玩家行的 recordedAt 计算 nowMillis。`TranscriptStore` 写的是 ISO-8601，`parseEpochMillis` 只尝试 Long.parseLong，解析失败时取当前系统时间。随后 [RecallCandidateScorer.scoreImpression](../../agent/src/main/java/mcbot/agent/memory/RecallCandidateScorer.java) 在 `observedAt > 0` 且 `nowMillis > observedAt` 时相减，超过 7 天乘 0.85。

- **何时影响公屏**　`PublicChatSession.begin → recall` 在 `recallBudget` 非空时调用 `RecallOrchestrator.candidates → impressionCandidates`。查询词非空且印象词项匹配才进入评分。随后 `RecallEnvelopeMeter.attachTokenEstimates → select → RecallHistoryProjection.render`，还会按可见事件、保护集、预算筛选，发送前也可能剥离召回。此缺陷已在公屏可达，单次是否改变最终入选仍取决于候选和预算。
- **重进与初始化**　`ChatJournal.recallEligibleImpressions()` 取当前索引的 `all()`，与 `impressions(generation)` 不同。正常重进时即使 sessionGeneration 增长仍可召回。手动初始化通过 `PublicChatLifecycle.resetContext` 取消旧工作、清空会话，再由 [WorkspaceRoot.archiveContext](../../agent/src/main/java/mcbot/agent/workspace/WorkspaceRoot.java) 移走当前上下文目录、关闭旧写入句柄并打开新 journal。隔离依靠成功轮换目录，单独 bump 不能视为清空。轮换失败须返回失败，不得宣称旧印象已隔离。R0 保持此语义，G-B4 按实际轮换验收。
- **反例**　刚观测于 tick 12,000，当前纪元时间 1,800,000,000,000 ms。错算年龄为 1,799,999,988,000 ms，远超 604,800,000 ms。匹配 1 个词项、WORLD_STATE、location、待核验的 8 分会降为 6.8。此处影响排序，不能把它与 `lastVerifiedAt` 的事实核验混为一谈。
- **范围**　仅 `:agent/memory` 评分、时间解析及相关测试。接受 ISO Instant 和明确的纪元毫秒。仅在两端已知且同为纪元毫秒时执行原衰减。旧 tick、无标记、未知时钟、无效或未来值保持原证据，跳过年龄降权，不能因此升级 FACT。禁止靠数量级猜时钟、`tick × 50` 冒充纪元或回写旧档。R2 再移走领域来源解释。
- **验收**　固定时间跑评分和候选集，覆盖上述反例、零 tick、无时钟、非法时间、ISO 与毫秒等价、恰好 7 天和多 1 ms。证据为 IDENTITY_ONLY 时仍待核验。用旧索引恢复后验证排序，未命中词与零预算均不注入。不得改 M3 选择算法。

### R1 · Agent 标签清零并阻止回流

- **范围**　只改 `:agent` 中带标注的生产源和对应测试。删除全部 MC 标签与无用导入，包括 `ObservationInformationKey / ObservationSource`。加入边界测试检查生产源码对 `mcbot.common.information` 的直接、静态和全限定名引用。保留 `BasicParam / BasicResult`、JSON 字段和数据值。
- **禁止**　不改 common、玩法、MCP 或 integration。G 标为可移除的 chat、lifecycle、Lua 门面另行按方法核对，不在本卡清洗。禁止改仓库技能、换成字符串标签表或用反射绕行。
- **验收**　在 mod 下 `rg 'mcbot[.]common[.]information|@Info(Method|Param)|MethodTag|ParamTag' agent/src/main/java` 零命中。额外跑 `./gradlew :common:test :mcp:test :attention:test`。边界测试用违规样例证明能拦截，模型工具描述、投影视图和旧档 JSON 对照不变。

### R2 · 将观测来源与世界有效性归还 MC 侧

- **范围**　`:agent/memory` 的观测 DTO、JournalImpressions、MemoryImpressions、ImpressionUsageModes、ChatJournal 与来源编解码，以及 `runtime / session` 的传递点。`:agent-integration/memory、mcp` 只映射。`:attention/information` 与具体能力拥有绑定、时钟、采样和事实有效性，原生读取仍走平台 API。依赖 R0、R1，先做兼容夹具再迁移。
- **目标**　以不透明来源 ID、可取回性、通用时间及核验结论取代 Agent 内镜像的维度、实体、attribute、role 和 tick 解释。由 MC 侧生成稳定引用、判定世界变化、提供可展示线索。Agent 留下来源关联、会话隔离、预算与保守证据校验。禁止 Agent 自行解释 VISIBILITY 或凭时间认定实体仍在。
- **兼容**　旧 `memory-impressions.json` 经读取边界转换，保留原 ID、观察时钟、未知来源和来源定位能力。旧 scope 按 `bindingGeneration:dimension:identity:attribute:role` 生成摘要，不能遗失 `VISIBILITY` 或 null 的原编码。样本 ID 与 tick 不参与该去重。禁止重写聊天原文、按载入时间伪造新观测、把重绑当会话重置。
- **验收**　执行 G 第 6 节的去重、换绑、重置及投影场景。旧档恢复后重复观测不重复入库，不同属性及重新绑定可区分。跨维度、过期、不可取回或重启前缓存的状态不得直接报当前事实。补跑 `./gradlew :attention:test :an-perception:test`。用非 MC 来源替身跑相同的印象写入和召回，验证无维度、UUID、tick 也能工作。

### R3 · 由能力提供行动结论与工具说明

- **先只读核查**　沿 `:agent/runtime/PublicToolReceipts、PublicActions、MinecraftPrompts`、`tool/MovementReceipts、tool/domain/MovementFacts`、`:agent-integration/mcp` 追到 `:an-behavior/runtime、move` 和 `:an-perception`。对照同目标重试、同方向新目标、绕路部分进展的原始参数、改写值与回执。前述路径及对应测试为后续实施范围，另含能力 Skill 与 Agent 公屏 YAML 中对应规则。先锁定现有测试和差异。
- **归属**　移动能力定义成功、进度、余量和重试约束。感知能力定义观测有效性与结果结构，迁出 `PublicToolReceipts.readPerceptionField` 对 nearby、visibleEntities、body 等字段的猜测。由能力随已授权工具提供说明，移出 `MinecraftPrompts` 按 walk、move_to、approach_sender 拼接的业务条件。integration 只传递通用结论和展示内容，Agent 保留授权、预算、调用身份、证据对应、发言与结束策略。
- **禁止**　不得把 MovementFacts 换成同义 Map 再由 Agent 解码，不在 integration 重新计算距离。不得放宽权限、重新限制合法重复调用、改变工具名和 Skill 按需投递、凭模型文字判成功。
- **验收**　`PublicActionsTest / PublicChatToolsTest / PublicChatActionsTest / QuerySkillsTest` 及 `./gradlew :an-behavior:test :an-perception:test :mcp:test`。覆盖零位移、部分进展、未知回执、空感知、错配调用、缺少授权。能力替身改变结果字段或成功判定，Agent 无业务分支改动仍按权威结论呈现。

### R4 原公屏回归任务（保留旧编号）

新阶段和旧卡映射以[查询帧计划](agent-query-frame.md) §5 为准。本节仅记录玩家路径的回归要求，以下 R4.x 均为旧编号。以下每项独立交接、提交和回归，不同时改同一会话类。不得建立全量可变 SessionState 或让协作者绕回门面写入。

#### 旧 R4.1 · 稳住拆分前的测试

- **范围**　仅 `:agent` 的 session、runtime 测试。将 `PublicChatQueryProtectionM14Test` 至 `M18Test` 对 `turns / loaded / journal / frame` 的分散反射归拢到测试夹具，优先走现有会话 API。
- **禁止**　不为测试扩大生产可见性，不弱化 overflow 和顺序断言。
- **验收**　覆盖跨批重复 provider ID、第三轮保留首批回执、缺半轮只补一次、138 / 85 Token 边界、173 Token 无孤立助手、无法恢复时拒绝。保留纠正请求校验。

#### 旧 R4.2 · 提取证据恢复与排序

- **范围**　`:agent/session` 的 PublicChatSession 与新增包内恢复器。保留门面签名。只使用已有只读归档 API。
- **禁止**　不同时优化 I/O，不改保护释放、预算和分页上限。
- **验收**　R4.1 全过。104 条索引跨 100 条分页，最旧证据可恢复。session 为 A、B 且 frame 只有 B，窗口仍为 A、B、当前消息。无 wireEventIds 的工具行保持原序，重复 EventId 不重复计费。

#### 旧 R4.3 · 单独验证并减少重复归档读取

- **范围**　R4.2 的恢复器、`:agent/runtime/PublicChatQuery` 和对应测试。先用读取计数夹具记录基线，再将同一次恢复的查找与建序共用一次归档遍历。跨 guard 复用仅限输入与保护集合可证明一致的情况。
- **禁止**　不得跨查询缓存整份原文。保留发送前结束工作检查和校验，注意 `prepareQueryWindow` 会原地修改部分回执，纠正路径的输入也可能变化。
- **验收**　无缺失零归档读取。同次恢复每个归档正文至多读取一次，报告多页场景前后次数。租约变更、重置、模型纠正不复用过期状态，R4.2 的窗口内容与拒绝行为不变。

#### 旧 R4.4 · 隔离恢复与后台压缩

- **范围**　`:agent/session`，先提取检查点恢复计算，再独立提交后台调度拆分。每步跑回归。Session 保留唯一状态提交点。
- **禁止**　不改变 ChatJournal 发布协议、校验次序或 `task` 调度。sessionGeneration 与 revision 分开使用。
- **验收**　`PublicChatSessionTest / ContextProtectionSessionTest / LocalChatCompactionTest / BackgroundChatCompactionTest / SegmentJournalTest`。验证旧回调不得覆盖新会话，through、boundary、revision 变化拒绝提交。保护范围缩小时丢弃不匹配的整页摘要，写失败保留活动轮，成功后只移除实际归档前缀。

#### 旧 R4.5 · 收口 M3 召回装配

- **范围**　`:agent/session` 内提取召回请求装配及结果处理。复用已合入的 memory 和 context 接口。
- **禁止**　不改评分、词图、提示词、候选预算与来源语义，不另建召回算法。
- **验收**　`RecallOrchestratorTest / SegmentRecallTest` 及 `PublicChatRecallInjectionTest / PublicChatRecallStripTest / SegmentJournalTest`。可见及受保护事件不重复召回，召回只附于最后一条 user，预算不足先剥召回，上下文重置后旧档不可召回，普通重进仍可召回。补一条只含上一代印象的样例，断言重进后旧 impression_id 入选，成功初始化后相同输入不再召回。

#### 旧 R4.6 · 收口单次查询

- **范围**　`:agent/runtime/PublicChatQuery、QueryLoop` 及其测试。先画主请求、纠正、续轮、取消和结束路径，逐条标明输入预算、实际工具集、守卫和租约释放点。再提取独立回复判断与请求准备逻辑。
- **禁止**　不把 queryId、工具序号和释放责任交给多个对象，不把纠正请求套上主请求的工具集，不变更请求次数。
- **验收**　主请求和纠正均经过预算及保护校验，主动续轮上限、沉默、动作回执、取消与异常清理均与基线一致。复跑 R4.1 的保护测试。

### R5 · 唤醒与词图只读适配，暂不实施

唤醒的接收、授权、过期与独立发言见[查询帧计划](agent-query-frame.md)。以下为词图适配的附加约束。

仅在 M3 基线和 R0–R4 稳定、另获授权后，允许 `:agent-integration` 通过只读 attention 词图快照向通用候选接口提供语言线索。不得复制图、写 attention、把 InfoLabel 或原生图节点泄入 Agent，也不将实时 focus 当历史。先确认接口缺口和预算，测试空图、无命中、限额、重置、候选去重与关闭后回退。无此适配时 M4 必须能独立推进。

**M4 前总验收**　用假工具、假时钟、非 MC 观测源替换游戏接线。无需 MC、Forge 实例或真实模型即可运行会话、压缩、恢复和召回。替换能力的字段、世界有效性或行动规则只需改生产者和必要映射，`:agent` 不跟改。复核 Gradle 依赖、Java 导入、YAML 和实际发送样例，再交付各卡提交、测试结果及剩余差异。

相关依据见 [模块职责](../module-boundaries.md)、[上下文保护契约](agent-context-memory-contract.md) 与 [M3 调查](agent-context-memory-m3-query.md)。
