# MCP / Lua 工具接入与包结构

先按[职责边界](module-boundaries.md)明确调用者和业务契约。目录、载荷与 `*McpController` 命名见 [A/B 约定](module-structure.md)。

## 从贡献到调用

1. 在能力所属的 `mcp/` 或 `lua/` 添加薄适配，交给同一业务入口执行。检查参数绑定、工具说明、线程和守卫。MCP 的 `@Skill` 说明与 `@Schema` 参数范围应与实际行为一致。
2. 在贡献模块的 `src/main/resources/META-INF/mcbot/tool-contributions.txt` 登记分组、组内序号和类全名。移动类时同步索引，确认成品包含资源和实现。下表列出两条注册路径。需要把 `LUA` 组中的 MCP 工具并入时，在装配处把 `LuaMcpContributions.mcpGroups()` 传给 `McpToolContributions.worldRegistry` 的 `extraGroups`。
3. 核实当前世界能解析出工具实例及所需服务。以 `6d720ac2` 为例，`ForgeConsoleRuntime` 分别装配进程内 Agent 和可选的管理端监听器。管理端的 `tools/list` 不能证明模型可调用。同一模型请求中，检查 `ToolCatalog.modelTools` 与 `McpToolDispatcher.callModel` 使用的快照和策略。验证隐藏参数、别名、过期快照和缺少实例的路径。
4. 分别验证脚本执行与脚本工具。该版本的 `ForgePlatformEvents` 已向 `AgentServerBootstrap` 提供 `QueuedPublicChatLua`，队列默认使用 `RestrictedLuaRunner`。还需单独核实所需的脚本函数和工作区权限。

## 生产依赖和入口

[`:mcp`](../mcp/build.gradle) 和 [`:lua`](../lua/build.gradle) 都以 `api` 依赖 `:common`、`:agent`，以 `implementation` 依赖 `:task`。前者另依赖 `:platform:api`，后者另依赖 `:mcp`。Agent 经自身的目录与执行端口消费工具，保持 `:agent` 对 `:mcp` 无反向依赖。

| Package / 路径 | Role |
| --- | --- |
| `mcbot.common.contrib` | `ToolContributionIndex`（仅加载 `tool-contributions.txt`，不分注册） |
| `mcbot.mcp.annotation` | `@McpTool`、`@Skill`（`mcp/.../mcp/annotation/`） |
| `mcbot.mcp.skill` | `SkillResources`（classpath `mcbot/skills/`） |
| `mcbot`（根 API） | `McpToolContributions` → **`McpToolRegistry`**（`@McpTool`，索引 **不含** `LUA` 行）；`McpBindingProvider` |
| `mcbot.lua.contrib` | `LuaToolContributions` → **`LuaToolRegistry`**（`@LuaTool`）；`LuaMcpContributions` 提供 **`LUA` 行 `@McpTool`** 供装配时并入 MCP |
| `mcbot.lua` | `LuaBindingProvider`（Lua 扩展入参 binding，**不**走 MCP SPI） |
| `mcbot.lua.api.annotation`（**`lua`**） | `@LuaTool` |
| `mcbot.common.tool` | `ToolGuard`、`ToolThread`（`@McpTool` / `@LuaTool` 共享） |
| `mcbot.mcp.http` | **Loopback MCP HTTP**（`McpHttpServer`、`McpHttpHandler`、`BodyMcp`）— 在 **`:mcp`**，**不在** `platform/forge` |
| `mcbot.mcp.*`（其它） | RPC/registry/dispatch/bind/wire（**无** Agent expect、result 管道） |
| `mcbot.mcp.domain` | 协议视图（非玩法 domain） |
| `mcbot.lua.<B>` | Lua 各能力 B；`**<B>/domain/*Param|*Result**` |
| `mcbot.common.aniruf` | MC 业务载荷基类（`AnirufParam`、`AnirufResult`）。游戏术语 entity/player/aniruf 见 [aniruf.md](aniruf.md) |
| `mcbot.agent.tool` | `ToolCapability`（伙伴工具目录标签，非 platform 端口） |

`@Skill` 与 `SkillResources` 在 `mcp`，Agent 产品编排在 `agent`。
