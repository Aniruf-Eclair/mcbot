---
name: mcbot-mcp-lua
description: >-
  改 mcp、lua，或给能力加 @McpTool、@LuaTool、tool-contributions.txt 时使用。
  注册、HTTP、工具可见性和脚本执行以 mcp-lua-packages.md 为准。:agent 不反向依赖 :mcp。
---

# MCP 与 Lua

改 `mcp` 或 `lua`，或给某个 B 加工具前，Read [mcp-lua-packages.md](../../../docs/mcp-lua-packages.md)。目录与 `*McpController` 命名见 [module-structure.md](../../../docs/module-structure.md)。完成条件与重试归属见 [mcbot-module-boundaries](../mcbot-module-boundaries/SKILL.md)。参数与 domain 见 [mcbot-mod](../../../.cursor/skills/mcbot-mod/SKILL.md)。

## 接入

1. 在所属 B 的 `mcp/` 或 `lua/` 做薄适配，调用同一个业务入口。`@Skill` 说明和 `@Schema` 范围与真实行为一致。
2. 在该模块 `META-INF/mcbot/tool-contributions.txt` 登记分组、组内序号和类全名。移动类时同步索引。
3. 把 `LUA` 组的 MCP 工具并进世界注册表时，装配处把 `LuaMcpContributions.mcpGroups()` 传给 `McpToolContributions.worldRegistry` 的 `extraGroups`。
4. 管理端 `tools/list` 不能证明模型可调用。同一请求里核对 `ToolCatalog.modelTools` 与 `McpToolDispatcher.callModel` 的快照和策略。

## 依赖与包

`:mcp`、`:lua` 都以 `api` 依赖 `:common`、`:agent`，以 `implementation` 依赖 `:task`。`:mcp` 另依赖 `:platform:api`，`:lua` 另依赖 `:mcp`。`:agent` 通过自己的目录和执行端口消费工具，编译期不依赖 `:mcp`。

- `McpToolRegistry` 收 `@McpTool`，索引不含 `LUA` 行。
- `LuaToolRegistry` 收 `@LuaTool`。`@LuaTool` 定义在 `lua`。
- Loopback HTTP（`McpHttpServer`、`BodyMcp`）在 `:mcp`，不在 `platform/forge`。
- `mcbot.mcp.domain` 是协议视图，不是玩法 domain。玩法载荷仍在各 B 的 `domain/`。
- `@Skill` 与 `SkillResources` 在 `mcp`。Agent 编排在 `agent`。

脚本是否执行、工作区能否读到脚本，与工具是否注册是两条链路，分别核实。
