---
name: mcbot-agent
description: >-
  改 agent 或 mod/agent-integration 时使用。实例配置、存档工作区、会话和工具消费先读
  agent-catalog.md、agent-workspace.md。MC 能力对接走 agent-integration，:agent 不编译依赖玩法模块。
---

# Agent

改 `agent` 前 Read：

- [agent-catalog.md](../../../docs/agent-catalog.md) — 实例供应商配置与密钥脱敏
- [agent-workspace.md](../../../docs/agent-workspace.md) — 存档工作区
- [agent-handoff.md](../../../docs/agent-handoff.md) — 阶段性交接
- [module-layout-r0.md](../../../docs/module-layout-r0.md) — 当前工程入口

查询帧、架构边界、记忆契约在 `docs/plan/`。那些文件是计划和收官记录。改生产代码时以当前源码和上列现行说明为准，计划里的旧编号不自动成为验收条件。

## 边界

- `:agent` 做模型循环、上下文、记忆、预算、授权和工具消费。不解释 MC 玩法阈值。
- MC 能力对接在 `agent-integration`。`:agent` 不编译依赖 `:attention`、`:an-perception`、`:an-behavior` 或其他玩法实现。
- 实例表是 `{gameDir}/mcbot-data/agent_catalog.json`，经 `JsonTable` 读写。对话历史不进这张表。
- 存档目录与实例配置分开。`agent-workspace.md` 文首「工程清单还没有 `:workspace`」已与 [settings.gradle](../../../settings.gradle) 不符。改 `workspace` 用 [mcbot-workspace](../mcbot-workspace/SKILL.md)，不要把该文的拟议段当成 `:workspace` 的现行契约。

公屏工具列表是否为空、文件助手是否对玩家开放，以当前 `QueryLoop` 装配为准，不要从助手类存在推断玩家能调用。
