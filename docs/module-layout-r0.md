# 当前模块分工

本文沿用 R0 文件名。Gradle 工程以 [settings.gradle](../settings.gradle) 为准。判断规则归属和开放能力见[职责边界](module-boundaries.md)，Java 目录和载荷见 [A/B 约定](module-structure.md)。

| 模块 | 职责与主要入口 |
| --- | --- |
| `common` | 跨模块的基础载荷、几何、HTTP 和工具索引。`common/aniruf` 提供 `AnirufParam`、`AnirufResult` |
| `aniruf` | [操控体相关包装](aniruf.md)，包括背包、装备、视觉、交互、界面和切片。依赖 `common`、`platform:api`、`an-motion`、`task` |
| `an-perception` | 场景观测和引用解析，见 `SceneQuery`、`SceneReferenceResolver` |
| `an-navigation` | 地形、通行条件、可达范围、路线搜索和代价计算 |
| `an-behavior` | `BehaviorRuntime` 接收目标并推进任务，`move` 处理移动请求、执行和结果 |
| `an-hook` | `HookRuntime` 采样并分发状态，`LowAirHook` 判断低氧信号 |
| `an-experience` | `ExperienceCatalog` 加载主题清单与笔记，按主题提供查询 |
| `task` | [任务生命周期、队列和资源互斥](task-scheduling.md)。`spec` 声明任务，`scheduler` 管调度 |
| `an-motion` | [同帧动作协调](../an-motion/README.md)。`scheduler` 选择各动作槽的提议，`actuate` 将意图写入 `AnirufTickSink`。依赖 `common`、`platform:api` |
| `agent` | 进程内 Agent，含[实例配置](agent-catalog.md)、工作区、会话记录、工具消费和模型循环 |
| `mcp` | HTTP、RPC、工具注册与调用。`mcbot.mcp.agent` 将 Agent 接入服务端生命周期 |
| `lua` | 工具注册表、串行队列和受限脚本执行，见 [MCP / Lua](mcp-lua-packages.md) |
| `platform:*` | [中性端口和平台装配](platforms.md)，含 `api`、`console`、`storage`、`plugin`、`ui` 及具体加载器工程 |
| `log`、`ui`、`control`、`third_party:blockui`、`plugin:ysm:forge` | 日志、客户端界面、控制面板与编辑器、第三方库和插件适配 |

## 玩法如何接入

从会话装配核实入口。在 `6d720ac2`，`ForgePlatformContext` 创建 `BehaviorRuntime`，`ForgeConsoleRuntime` 提供移动工具实例。跨 tick 的任务和当帧动作分别看[任务调度](task-scheduling.md)和 [Motion](../an-motion/README.md)。工具清单、注册表和模型可见性按 [MCP / Lua 接入步骤](mcp-lua-packages.md) 核对。

Hook 和 Experience 已有独立工程。要确认某个世界能收到信号或查询笔记，还要找到运行时创建、tick 或查询入口及实际消费者。仅凭工程清单、模块测试或工具标签无法确认接通。
