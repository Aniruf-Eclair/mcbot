# 模组开发文档

开发从当前目标、[模块职责与能力开放](module-boundaries.md)和本分支源码开始。旧 Body 系列只在需要理解问题时当作伪代码看。旧行为、接口、优先级、时序和测试都不自动成为需求或验收条件。按现有职责重新设计，旧模块无需整包恢复。

`aniruf` 封装操控体及玩家相关操作。调度设计允许 Hook 和 Behavior 在同一 tick 提交任务与动作意图，实际来源需按会话装配核实。`task` 管任务生命周期和资源互斥，`an-motion` 协调当帧动作，Platform 提供中性端口并执行原生操作。任务获准运行后，动作仍需参与当帧选择。具体接线进度见[任务调度](task-scheduling.md)。

模块的现行说明已下沉到触发技能。改到该模块时读技能，技能再指向本目录里的长文。技能正文在 `.agents/skills/`，`.cursor/skills/` 是符号链接。

| 模块 | 技能 | 长文 |
| --- | --- | --- |
| `task` | `mcbot-task` | [task-scheduling.md](task-scheduling.md) |
| `aniruf` | `mcbot-aniruf` | [aniruf.md](aniruf.md)、[aniruf/README.md](../aniruf/README.md) |
| `an-motion` | `mcbot-an-motion` | [an-motion/README.md](../an-motion/README.md) |
| `mcp`、`lua` | `mcbot-mcp-lua` | [mcp-lua-packages.md](mcp-lua-packages.md) |
| `platform:*` | `mcbot-platform-architecture` | [platforms.md](platforms.md)、[platform-development.md](platform-development.md)、[entity-vision.md](entity-vision.md) |
| `ui` | `mcbot-ui` | [ui-modules.md](ui-modules.md)、[ui-host.md](ui-host.md) |
| `agent`、`agent-integration` | `mcbot-agent` | [agent-catalog.md](agent-catalog.md)、[agent-workspace.md](agent-workspace.md)、[agent-handoff.md](agent-handoff.md) |
| `workspace` | `mcbot-workspace` | [agent-workspace.md](agent-workspace.md) 只覆盖 Agent 存档；`:workspace` 以源码为准 |
| `attention` | `mcbot-attention` | [attention/README.md](../attention/README.md) |
| `log` | `mcbot-log` | [logging.md](logging.md) |
| `common` | `mcbot-common` | [json-table.md](json-table.md) |

`an-perception`、`an-navigation`、`an-behavior`、`an-hook`、`an-experience`、`control` 还没有可下沉的现行说明，不单建技能。Hook、Experience、Behavior 的计划在 [plan/](plan/README.md)。

| 入口 | 用途 |
|------|------|
| [module-boundaries.md](module-boundaries.md) | 规则归属、开放步骤、回执与重试、依赖环检查 |
| [模块职责与依赖专项排查](plan/module-boundary-audit.md) | 只读任务单、分组和证据样例 |
| [module-layout-r0.md](module-layout-r0.md) | 当前工程、主要入口和会话装配 |
| [module-structure.md](module-structure.md) | A/B 与 domain 约定 |
| [mcp-lua-packages.md](mcp-lua-packages.md) | MCP / Lua 包与注册分工 |
| [platforms.md](platforms.md) | 平台与 Gradle 边界 |
| [aniruf.md](aniruf.md) | entity / player / aniruf 术语与 `common/aniruf` 载荷 |
| [task-scheduling.md](task-scheduling.md) | `task` 策略、Lua 串行队列、与 platform/Forge 边界 |
| [Motion](../an-motion/README.md) | 动作提议、调度与 tick 驱动 |
| [agent-handoff.md](agent-handoff.md) | Agent 阶段性交接记录 |
| [MC Agent 上下文、记忆与回忆](plan/agent-context-memory.md) | 设计共识、候选流程与缓存成本模型 |
| [Agent 查询帧与环境唤醒](plan/agent-query-frame.md) | R4 / R5 规划、现场和回忆预算、双世代与验收 |
| [Agent 架构审计与派工单](plan/agent-architecture-audit.md) | MC 信息标签边界、会话职责拆分与回归验收 |
| [agent-java-port-plan.md](agent-java-port-plan.md) | TS `agent/` → `agent` Agent 内核转写方案 |
| [agent-next-steps.md](agent-next-steps.md) | 三层语义与第 1 步完成记录；装配步骤已降级 |
| [agent-catalog.md](agent-catalog.md) | Agent 实例配置、合并规则与密钥脱敏 |
| [agent-workspace.md](agent-workspace.md) | Agent 存档工作区约定 |
