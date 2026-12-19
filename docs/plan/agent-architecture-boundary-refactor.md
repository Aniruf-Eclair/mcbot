# Agent 架构边界重构

**定位**：在 **M3 Lane A** 已完成、**M4** 开始之前的一轮结构性整理。  
**R0～R3** 已合入 `main-refactor`；原清单、收官与 M3 派工记录细节见 git 历史。  
**基线**：`main-refactor` 上 M3 注入已合入（`17ad3c5bc`、`eb0e376f1`），M3 Query `11349ad9d`；架构审计派工见 [agent-architecture-audit.md](./agent-architecture-audit.md)。

**目标**：`agent` 专注模型推理、上下文管理与记忆管理；所有 MC 能力对接统一经 `agent-integration`。

上下文记忆（M1–M3）契约仍见 [agent-context-memory-contract.md](./agent-context-memory-contract.md)、[agent-context-memory-m3-query.md](./agent-context-memory-m3-query.md)。[查询帧与环境唤醒](agent-query-frame.md)规定 R4、R5 的新编号、预算扩展和验收。R5 包含原 M3 Lane B（词图回忆），之后再排 M4、M5。

---

## 一、目标架构

```text
mod/agent
├── provider          模型供应商
├── runtime           推理与工具循环
├── context           上下文组织、压缩、预算
├── memory            印象、归档、召回
├── protection        工作保护与证据引用
├── session           会话生命周期
└── 通用能力端口
          ▲
          │
mod/agent-integration
├── chat              MC 公屏适配
├── memory            世界记忆线索适配
├── perception        感知与核验适配
├── behavior          行为任务适配
├── protection        工作依赖适配
├── mcp               工具执行适配
├── lua               脚本执行适配
└── lifecycle         世界生命周期适配
          │
          ▼
attention / an-perception / an-behavior / task / lua / mcp
```

以上为职责规划；**已有目录优先复用**，按实际能力创建新子包，避免为对齐示意图大规模搬家。

**依赖方向（编译与运行时）**

- `:agent` **不得** compile 依赖 `:attention`、`:an-perception`、`:an-behavior` 或其他玩法实现模块。
- `:agent-integration` 实现 Agent 定义的**通用端口**（DTO + 接口），向内调用已注册 MCP / 能力 / attention 只读 API。
- 玩法规则留在所属能力模块；integration **不是**第二个业务中心。
- Forge 装配层汇集 JAR；禁止 Agent 反向依赖 integration 源码。

---

## 二、实施阶段

### R0 — 只读架构审计

**目标**：建立完整迁移清单，**不改代码**。

在 [agent-architecture-audit.md](./agent-architecture-audit.md) 与卡 G 报告基础上，补充调查：

| 调查项 |
| --- |
| Agent 内部所有 MC 业务语义（含**无 import 但复制规则**的隐性耦合） |
| `agent-integration` 已实现的适配能力 |
| attention、perception、behavior 已有事实与回执契约 |
| Agent 内重复实现的业务判断 |
| Gradle 依赖、运行时调用、提示词中的隐性耦合 |
| 当前存档格式及迁移兼容性 |

**交付**（R0 产出物已合入，一表一行；原清单见 git 历史）：

| 当前类/方法 | 当前职责 | 正确归属 | 迁移方式 | 兼容风险 |
| --- | --- | --- | --- | --- |

旧卡 A–I、原公屏回归任务见[架构审计](agent-architecture-audit.md) §3。按[查询帧计划](agent-query-frame.md) §5 映射旧 R4 编号，不重复派工。

---

### R1 — 清理 Agent 内部 MC 信息标注

**范围**：`agent` 生产源码与测试。

清理纯 Agent 内部逻辑中的 `@InfoMethod`、`@InfoParam`、`MethodTag`、`ParamTag`。真正由 MC 信息采集消费的标注迁移至 integration 适配入口（见审计 §1）。

**验收**

- Agent 预算、压缩、存储、模型请求路径不再携带无关 MC 信息标注（`rg` 零命中，见 audit R1）。
- MCP 参数 Schema 不变；attention 实际采集行为不变；存档序列化字段不变。

---

### R2 — 世界记忆与时间语义解耦（A 路，优先级高）

#### R2.1 通用记忆来源契约

重点审查：

`ObservationInformationKey`、`ObservationSource`、`MemorySource`、`MemoryImpression`、`JournalImpressions`、`ImpressionUsageModes`、`RecallCandidateScorer`

Agent 保留通用语义：来源标识、来源类型、可恢复性、可信度、核验状态、时间及有效性、内容与关联线索。MC 特有的绑定代际、实体 UUID、维度、属性标签转换由 `agent-integration` 负责；**禁止 Agent 镜像 attention 内部结构**。

#### R2.2 时间语义修复

| 时间种类 | 维护方 |
| --- | --- |
| 现实时间 | Agent / 通用时间服务 |
| 游戏 tick | MC 能力侧 |
| 区域模拟时间 | MC 能力侧 |
| 观测有效性 | attention / 感知 |
| 时间语义转换 | agent-integration |
| 通用召回排序 | agent |

**禁止** `epochMillis - serverTick` 等混算。旧档缺单位的记录保守降级为待核验线索。

**已知缺陷（须纳入 R2.2 或 R0 前置热修）**：`observedAt` 写入 tick、`RecallCandidateScorer` 与玩家行 `recordedAt` 做差导致七天衰减误触发——见 audit §3 R0 证据链。

#### R2.3 世界观测适配

```text
attention.VisualSample → agent-integration → 通用记忆线索 → agent.memory
```

Agent 不理解实体可见性、区块、维度等玩法规则。

**验收**

- 新观测不会立即被错误七天衰减降权。
- 换维度、解绑、重绑后旧观测不能成为当前事实。
- 旧 `memory-impressions.json` 可读；不重复构建 attention 信息图。

---

### R3 — MCP 工具与玩法业务规则解耦（B 路）

与 R2 **确认文件边界后可并行**；合并后联合验收。

#### R3.1 移动等业务审查

`PublicActions`、`PublicChatActions`、`MovementFacts`、`MovementReceipts`、`PublicToolReceipts` 等——归属表见用户路线图；实施前只读核查见 audit R3。

#### R3.2 提示词去耦

`minecraft-public-chat.yaml`、`MinecraftPrompts` 中工具参数范围、组合、距离、重试等尽量由能力 Skill 与结构化回执提供。

**验收**：修改某项移动能力业务限制后，Agent 无需同步改相同规则。

---

### R4 — 通用查询帧与会话职责拆分（规划）

R4.0–R4.6 按[查询帧与环境唤醒](agent-query-frame.md) §5 串行实施。保留现有玩家查询行为，分离一次推理和一次玩家交换。先用替身验证纯玩家、混合、纯环境三种输入，暂不接通自主唤醒。旧 R4 仅拆分、不变更行为的要求适用于原公屏回归路径。

R4.0 契约审查决议与 **R4.1 前设计/接口派工**（集成 P0 恢复后方可启动 R4.1 实现）：[agent-query-frame-r4-contract-gap.md](agent-query-frame-r4-contract-gap.md)、[agent-query-frame-r4.1-task-breakdown.md](agent-query-frame-r4.1-task-breakdown.md)。

**验收**沿用 M1–M3 的 138/85/173 Token、半轮恢复、104 条索引跨页、纠正、初始化隔离等回归。新增独立发言、触发保护、双世代、过期与取消测试。

### R5 — attention 唤醒与只读词图适配（规划）

R4 验收后再由 `agent-integration` 分别适配[唤醒提议](../../attention/README.md)和[词图线索](../../attention/word-graph-plan.md)。前者通过授权和串行调度才能进入新查询，后者仅为已有查询提供候选，不额外请求模型。实时 focus 与最新观测不能充当历史库，不复制图。排期与技术依赖分开，M4 的恢复算法在未启用这些适配时也应可用。

---

## 三、推荐派工顺序（R0 审查通过后）

| 顺序 | 任务 | 并行 |
| ---: | --- | --- |
| 1 | M3 Lane A + **R0** 清单 | 已完成 |
| 2 | **R2.2** 时间语义修复 | 独立提交，**最先实施** |
| 3 | **R1** 标注清理 | 独立提交 |
| 4 | **R2.1 + R2.3** 世界记忆解耦 | A 路 worktree |
| 4 | **R3** 工具与玩法规则解耦 | B 路 worktree |
| 5 | R2+R3 联合验收 | 串行 |
| 6 | **R4.0～R4.6** 查询帧与会话拆分 | 串行，含原公屏回归任务，尚未启动 |
| 7 | **R5** 唤醒与词图接入 | R4 验收后，尚未启动 |
| 8 | **M4** | **冻结** |
| 9 | M5 缓存经济 | 后续 |

### R0 未决项决议（实施约束）

| ID | 决议 |
| --- | --- |
| **U-R0-1** | 不重算历史印象；**读取时**按域解析时间。支持 ISO 与明确 epoch 毫秒；跨时钟域禁止相减；tick / 未知 / 未来跳过召回降权；禁止 `tick×50` 推纪元；**新鲜度核验**（`ImpressionUsageModes`）与 **价值衰减**（`scoreImpression`）独立。 |
| **U-R0-2** | 旧存档键**保留**；integration 理解 VISIBILITY/维度/UUID/绑定代际；agent 只持不透明来源 ID；读取适配使旧键与新键同一来源、避免重复印象。 |
| **U-R0-3** | `OUTCOMES`/`STAGES` 与 behavior 一致；`STOP_REASONS` Agent 多列地形等 — R3 交还能力侧，Agent 不维护枚举副本。 |

### R2 / R3 并行文件边界

| 模块 | A 路 R2 | B 路 R3 |
| --- | --- | --- |
| `agent/memory` | 世界来源、时间、印象 | 不动 |
| `agent-integration/memory` | 观测适配 | 不动 |
| `agent/tool` | 不动 | 回执、工具语义 |
| `agent/runtime` | 不动 | `PublicActions` 等 |
| `agent-integration` 工具 | 不动 | 结构化回执 |
| `an-behavior` / `an-perception` | 不动 | 业务判定 |
| 公屏 YAML | 不动 | 去重复玩法规则 |

---

## 四、统一架构红线（粘贴进所有实施任务单）

1. `agent` 不直接依赖 attention、an-perception、an-behavior 或其他 MC 玩法实现模块。
2. Agent 定义自身消费的通用契约；`agent-integration` 负责外部能力适配。
3. 玩法规则由所属能力模块维护；integration 不成为第二个业务中心。
4. 禁止通过复制 DTO、枚举、提示词和计算公式绕过模块边界。
5. 禁止将 Agent 内业务耦合简单搬到 `common`。
6. 保持现有存档兼容性、任务保护、工具权限和上下文预算。
7. 每个阶段独立测试、独立提交；不启动游戏、不调用真实模型。

**统一验收命令**（各卡按需加减模块）：

```bash
cd mod

./gradlew \
  :agent:test \
  :agent-integration:test \
  :attention:test \
  :an-perception:test \
  :an-behavior:test \
  :platform:forge:test \
  :platform:forge:build \
  --rerun-tasks --no-build-cache
```

**R0 重点**：列出 Agent 中**未 import MC 模块却已复制 MC 业务规则**的代码——隐性语义耦合是本轮核心。

---

## 五、任务单固定头

```text
Read first (repo 根相对路径):
- docs/plan/agent-architecture-boundary-refactor.md   （本轮红线与顺序）
- docs/plan/agent-architecture-audit.md               （R1–R3、旧 R4 回归）
- docs/plan/agent-query-frame.md                      （R4–R5 派工与验收）
- docs/module-structure.md
- .cursor/skills/mcbot-mod-architecture/SKILL.md
- .cursor/skills/mcbot-mod/SKILL.md
- .cursor/skills/mcbot-module-boundaries/SKILL.md        （跨模块时）

涉及记忆/上下文时加读:
- docs/plan/agent-context-memory-contract.md
```

实施卡须粘贴 **§四 红线** 与卡内 Scope/Acceptance/Git（见 audit §3 共同约束）。