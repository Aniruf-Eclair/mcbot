---
name: mcbot-workspace
description: >-
  改 workspace、挂载、虚拟路径、工作区文件或 shell 时使用。
  agent-workspace.md 的拟议段不是本模块现行契约；工程已在 settings.gradle。目录按 module-structure.md。
---

# workspace

`:workspace` 已在 [settings.gradle](../../../settings.gradle)。改 `workspace` 前 Read [module-structure.md](../../../docs/module-structure.md)。

[agent-workspace.md](../../../docs/agent-workspace.md) 写的是 `agent` 存档沙箱，以及一份当时尚未落地的独立工程设想。文中的类型名、作用域和「还没有 `:workspace`」不要当成 `workspace` 的现行契约。Agent 侧沙箱规则仍以该文的「当前实现」和 `agent` 源码为准，见 [mcbot-agent](../mcbot-agent/SKILL.md)。

本模块的包在 `mcbot.workspace`。文件、shell、挂载各自放在对应 B。枚举在 `enums` 包段。玩法载荷进 `domain/`。MCP / Lua 只做薄适配。
