# Agent Java 转写 — 交接文档

> **写给下一班**：2026-12-13 主会话整理。分支 **`main-refactor`**（交接时未核对是否已 push）。本文记录当时的进度和决议。Agent 转写范围见 [agent-java-port-plan.md](agent-java-port-plan.md)，玩法接入以[当前分工](module-layout-r0.md)为准。

> 下文“全部已注册工具可见”是转写阶段的约定。当前模型可见性和派发见 [MCP / Lua 接入](mcp-lua-packages.md)，回执、重试和历史处理见[职责边界](module-boundaries.md)。

## 1. 目标（一句话）

进程内 Minecraft Agent **只用 `agent`（Java）**；根目录 TS **`agent/` 只读对照**，不双写配置/历史，**不 port 微信/Desk/账号**。玩法现场（`minecraft-runtime`、背包任务 Lua 唤醒、changes 轮询等）**不在当前范围**。

## 2. 用户已定口径（必须遵守）

|  topic | 决定 |
| --- | --- |
| **范围** | 先完善 **agent 内核**；不改 `aniruf` / `task` / `lua` 玩法业务；MCP 仅已有职责 + 装配 |
| **第 7 刀（旧）** | TS 玩法现场端口 **整刀删除**；曾做的 `BackpackForContext` 已 **revert**（`cb90d100`），勿再做 |
| **工具可见性** | 第 4 刀：**全部已注册 `@McpTool` 对模型可见**，不按 `agentVisibility` 过滤（`fd2d214c`） |
| **挖矿守卫** | `MiningCompletionGuard` **已移除**（`c61fd488`）；MC 完成_claim 不属于 agent |
| **PlatformPlugin** | **不要**把 agent 和 `platform/plugin` 的 `PlatformPlugin` 或 **`plugin/`**（YSM 等）绑在一起；agent 装配走 **`ServerEvents` + `mcp` bootstrap** |
| **Catalog / Workspace** | **实例** `{gameDir}/mcbot-data`（catalog）；**存档** `{世界}/mcbot-workspace`（transcript、sandbox） |
| **AgentHost** | Path 门面；**保活/沉默**见下文 §5 |
| **派工** | 用户未明确说「做/继续」前，**不要**擅自加 7.x 玩法端口或新模块 |

## 3. 数据与目录（三层别混）

| 层 | 路径 | 机制 | Java 入口 |
| --- | --- | --- | --- |
| 实例配置 | `{gameDir}/mcbot-data/agent_catalog.json` | json.table | `mcbot.agent.catalog.mapper.AgentCatalogMapper` |
| 存档沙箱+历史 | `{存档}/mcbot-workspace/` | 普通文件 | `WorkspaceRoot`、`sandbox/`、`context/transcript.jsonl` |
| 工具目录 | 内存，与世界 MCP 注册表同源 | 非文件 | `ToolCatalogSource`（**实现在 `mcp`**） |

`:agent` 当前生产依赖为 `:common`、`:task` 和 `:platform:ui`。`:platform:storage` **不**依赖 `:agent`。Forge **`mcbot.forge` 源码不 `import mcbot.agent.*`**（装配通过 `mcbot.mcp.agent.*`）。

## 4. 已落地能力（按模块）

### `agent`（内核）

| 能力 | 关键类型 / 说明 |
| --- | --- |
| Catalog | `AgentCatalogMapper`、`AgentCatalogMerge`、脱敏、提供商 `AgentProvider` |
| Workspace | `WorkspaceRoot`、`WorkspaceFiles`、`WorkspaceCommands`（沙盒命令 30s/1MiB） |
| Transcript | `TranscriptStore` → `context/transcript.jsonl` |
| Tool 消费 | `ToolCatalog`、`ToolCatalogSource`（端口）；**禁止** `:agent → :mcp` |
| Provider | `ChatCompletions`、`ProviderResolver`（JDK HttpClient，槽位缺配则失败） |
| Query | `QueryLoop`、`MinecraftPrompts`；**工具 definitions 进 HTTP**（`bc373129`）；**启动时载入 capped transcript**（`b0b67e84`） |
| Host | `mcbot.agent.AgentHost` — `open`/`activate`/`silence`（`74c680f8`） |

### `mcp`

| 能力 | 说明 |
| --- | --- |
| 工具目录实现 | `McpToolDispatcher` 实现 `ToolCatalogSource`；与 `tools/list` 同源 |
| Agent 生命周期 | `mcbot.mcp.agent.AgentServerBootstrap` — 订阅 `ServerEvents`（`fc161d48`） |
| 依赖 | 已加 `implementation :platform:api`（为 `ServerEvents`） |

### `platform/api`

| 能力 | 说明 |
| --- | --- |
| Server 生命周期 | `mcbot.platform.api.server` — `ServerReady`、`ServerStopping`、`PlayerJoined`、`PlayerLeft`（`d04f780b`） |
| 交互（已有） | `InteractEvents` — 仅菜单开闭，与 agent 无关 |

### `platform/forge`

- `ForgePlatformEvents`：`Storage.install` → `ForgePlatformContext.install` → `AgentServerBootstrap.install(...)` → `publishServerReadyOnce()` → …
- **只 import** `mcbot.mcp.agent.AgentServerBootstrap`，不 import agent。

## 5. 当前运行时：保活 / 沉默（粗粒度旧 TS 骨架）

```text
ServerReady     → 记录 catalog + workspace Path，仍沉默
PlayerJoined    → AgentHost.activate()（人类玩家；companion UUID 已过滤）
ServerStopping  → AgentHost.silence() / close，句柄失效；磁盘 catalog/transcript 保留
```

**尚未做**：`listenMinecraft` 式事件轮询、自动 `QueryLoop`、模型唤醒策略。下一班若接「能对话」，在 **`AgentHost.isActive()`** 上挂查询入口即可。

## 6. 方案阶段对照（现行 7 步）

| 阶段 | 状态 |
| --- | --- |
| 1–2 Workspace 禁闭 + 沙盒命令 | ✅ |
| 3 Transcript jsonl | ✅ |
| 4 进程内工具目录（全可见） | ✅ |
| 5 Provider 单次补全 | ✅ |
| 6 QueryLoop + MC 提示词（无挖矿守卫） | ✅ |
| 7 **AgentHost** + 进服装配（Path + bootstrap） | ✅ **MVP**（无自动 query） |
| ~~旧 7 玩法现场端口~~ | ❌ **剔除** |

工具目录和 transcript 已接入查询流程。本文记录交接时的状态，后续开发请核对当前源码和[模块分工](module-layout-r0.md)。

## 7. 重要 Git 提交（近序）

```text
fc161d48  mcp: AgentServerBootstrap + Forge 接线
74c680f8  agent: AgentHost
d04f780b  platform/api: ServerEvents
b0b67e84  agent: transcript seed QueryLoop
bc373129  agent: tools in chat completions body
c61fd488  agent: remove mining guard
52fed557  docs: 删除旧第7刀玩法 + 评审文
4c0ddb1e…7d9c8cf6  agent 1–6 刀主线
```

已删除/勿恢复：`f3dd6840` 背包 context 端口（`cb90d100` revert）、`agent-knife7-architecture-review.md`。

## 8. 验收命令（仓库根目录）

```bash
JAVA_HOME=$(/usr/libexec/java_home -v 17) ./gradlew \
  :agent:test \
  :mcp:test \
  :platform:api:test \
  :platform:storage:test \
  :platform:forge:compileJava
```

不启动 Minecraft / dev 客户端（除非人工进游戏验证 Host 保活）。验收以 Gradle 测试为准。

## 9. 下一班建议优先级

1. **文档 hygiene**：更新 `agent-java-port-plan.md` 文首「已完成/缺口」与第 7 刀描述（Host + bootstrap 已存在）。
2. **对话入口**：在 Host active 时提供显式 API（例如 `runQuery(userText)`），内部 `QueryLoop` + 注入的 `QueryToolExecutor`（仍可不绑真实 MCP）。
3. **真实工具执行**：装配层把 `McpToolDispatcher.callModel` 适配为 executor（**不在 agent 模块**引 registry，保持无 `:agent→:mcp`）。
4. **换档**：若多存档同进程，明确 `PlayerJoined` 是否重开 workspace Path（当前按 `Storage.world()` 单世界根）。
5. **不要**：恢复玩法 context 端口、PlatformPlugin 拉 agent、`mod/plugin` 塞 agent、挖矿守卫，除非用户改口。

## 10. 参考文档索引

| 文档 | 用途 |
| --- | --- |
| [agent-java-port-plan.md](agent-java-port-plan.md) | Agent 转写范围及阶段记录 |
| [agent-catalog.md](agent-catalog.md) | 实例表 |
| [agent-workspace.md](agent-workspace.md) | 存档路径 |
| [agent-next-steps.md](agent-next-steps.md) | 三层语义 + 降级说明 |
| [platform-development.md](platform-development.md) | api ↔ forge 对称 |
| [README.md](README.md) | docs 总索引 |

## 11. 工作区注意

交接时 `git status` 可能有 **`mod/tools/entity-set-cluster-viz/output/*.json`** 脏文件，与 agent 无关，勿误提交。

---

主会话规则：**主会话只调度不写产品代码**；实现派 **composer-2.5** work 子代理；改 Gradle 模块后按 [AGENTS.md](../../AGENTS.md) **阶段 commit**（勿等用户说「提交」）。