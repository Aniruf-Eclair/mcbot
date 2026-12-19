---
name: mcbot-mod-architecture
description: 设计、接入或评审 MCBot mod 功能时使用。定位模块与能力、生产入口、依赖方向和实际注册点，处理 MCP、Lua、Aniruf、Hook、Behavior 与任务调度的分工。
---

# 修改 mcbot 的 mod

## 阅读入口

| 用途 | 路径 |
| --- | --- |
| **目录权威全文（先读）** | **`docs/module-structure.md`** |
| Cursor / Task **Read** | `.cursor/skills/mcbot-mod-architecture/SKILL.md` |
| 权威源文件 | `.agents/skills/mcbot-mod-architecture/SKILL.md`（与上行 symlink 同一正文） |
| 跨模块开发、开放能力或排查依赖 | [mcbot-module-boundaries](../mcbot-module-boundaries/SKILL.md) |
| Java 编码 | `.cursor/skills/mcbot-mod/SKILL.md` |
| AGENTS 摘要 | [AGENTS.md](../../../AGENTS.md) **Mod directory layout**（细则不在此重复） |
| 各模块现行说明 | 下表。`.cursor/skills/<name>` 是指向 `.agents/skills/<name>` 的符号链接 |

模块说明在对应技能里触发。改到该模块时 Read 技能，再按技能里的链接读 `docs`。没有技能的模块表示还没有可下沉的现行说明。

| 模块 | 技能 |
| --- | --- |
| `task`、`lua/task` | [mcbot-task](../mcbot-task/SKILL.md) |
| `aniruf`，以及 entity / player / aniruf | [mcbot-aniruf](../mcbot-aniruf/SKILL.md) |
| `an-motion` | [mcbot-an-motion](../mcbot-an-motion/SKILL.md) |
| `mcp`、`lua` | [mcbot-mcp-lua](../mcbot-mcp-lua/SKILL.md) |
| `platform:*` | [mcbot-platform-architecture](../mcbot-platform-architecture/SKILL.md) |
| `ui`、`common/ui`、`:platform:ui` | [mcbot-ui](../mcbot-ui/SKILL.md) |
| `agent`、`agent-integration` | [mcbot-agent](../mcbot-agent/SKILL.md) |
| `workspace` | [mcbot-workspace](../mcbot-workspace/SKILL.md) |
| `attention` | [mcbot-attention](../mcbot-attention/SKILL.md) |
| `log` | [mcbot-log](../mcbot-log/SKILL.md) |
| `common` | [mcbot-common](../mcbot-common/SKILL.md) |

Task 子代理**不会**仅靠 `name: mcbot-mod-architecture` 出现在技能列表里；主会话任务单须 **写死上表路径**。禁止只 `Glob **/mcbot-mod-architecture/**` 碰运气。

## 主会话：只调度，不写代码（强制）

**主会话**不得编辑 Gradle 模块实现（Java、资源、Gradle 行为、测试实现）。只读 + 派 `Task`；写代码的一律 **composer-2.5** work subagent。  
与 [AGENTS.md](../../../AGENTS.md) **Main session: orchestration only**、[.cursor/rules/mcbot-main-session-delegates.mdc](../../../.cursor/rules/mcbot-main-session-delegates.mdc) 三重一致；违反即未按仓库执行。

## 先确定规则归属

从 [模块分工](../../../docs/module-layout-r0.md) 定位维护方。设计时用一句话说明哪一层有权改变这条判断，另一层只需要知道哪些事实。涉及多模块或能力之间的规则，按 [职责边界](../../../docs/module-boundaries.md) 检查。

- 同一动作经 Agent、MCP 和 Lua 发起时，完成条件与可执行范围由所属能力统一解释。各入口仍分别负责身份、权限、参数格式和各自的预算。
- 新增能力时检查实现、注册、装配、授权、结果和历史读回。记录生产依赖方向，包含编译期注解和类型。不要为复用一项判断让调用方反向依赖实现模块。
- 评审时用一次具体变化检验边界。假设玩法只调整移动上限，Agent 的枚举、参数计算或提示词也要跟着改吗？若要同步多处，查明哪一步缺少来自能力方的事实。

## 目录 A / B（强制）

改 Gradle 模块前 **必须 Read** [docs/module-structure.md](../../../docs/module-structure.md) 全文（`enum/`、`*McpController.java`、`domain` 分工、迁移清单等）。本段与 [AGENTS.md](../../../AGENTS.md) **Mod directory layout**、常驻规则 [.cursor/rules/mcbot-module-structure.mdc](../../../.cursor/rules/mcbot-module-structure.mdc) 为摘要或入口，**不替代**该文档。

- **A** 对应 Gradle 工程。模块内部多个 B 共用的实现常量和枚举可分别放到 A 级 `constant/`、`enums/`。横切适配按需放到 `mcp/` 或 `lua/`。
- **B** 对应能力。用 `domain/` 放参数与结果，`constant/` 放该能力共享的实现常量，`enums/` 放独立枚举。该能力的工具适配放在 `B/mcp/` 或 `B/lua/`。`@McpTool` 类命名为 `{能力}McpController.java`（见 module-structure §2.2）。
- 禁止在 A 根建一个 `domain/` 收纳全部业务。玩法 domain 禁用 `JsonObject` 和协议绑定注解。MCP 入口使用 `@Schema`，由 `McpInputs` 绑定。
- 能力的 `B/mcp/` 负责把业务结果映射成协议视图。`mcp` 统一处理 MCP 消息的序列化与封装。
- 参见[当前模块分工](../../../docs/module-layout-r0.md)。

## 组织子任务

- mod 委派最多两层。第一层是当前与用户对话的主会话，只有它可以创建子 agent。主会话统筹用户要求和各方信息，下发任务，按实际改动和检查结果汇总验收。
- **主会话禁止自行改 Gradle 模块 实现代码**（见根目录 [AGENTS.md](../../../AGENTS.md) 中 *Mod implementation: main session delegates*）。用户要落地功能、修 bug、加模块时，主会话 spawn 直属子 agent；自己只做只读勘察和汇报。
- **模型**（见 [AGENTS.md](../../../AGENTS.md) *Subagent delegation*）：**查询** → **composer-2.5-fast**；**工作** → **composer-2.5**。
- **任务单必须写清楚**：目标、**用户已定理由（Why）**、**已定步骤（Decided approach）**、可改路径/模块、必须沿用的入口与模式、**禁止自创的架构/顺手改动**、验收命令与回报格式。两种设计都能走时主会话先选定再派 **composer-2.5**，不要把分叉留给小弟。细则：[mod-work-handoff-snippet](../../.cursor/skills/mod-work-handoff-snippet.md)、[AGENTS.md](../../../AGENTS.md) **Handoff**。
- **一个 Task 只承载一个连贯范围**；可拆则拆；并行 spawn 前须用户确认。
- **Git（工作小弟）**：验收通过后 `git commit`；回报含短 hash。见 [AGENTS.md](../../../AGENTS.md) **Git**。
- 第二层子 agent 禁止再 spawn。有依赖则串行（先 query 再 work）。Forge/mod 并行实现用 worktree。

## Platform 边界与依赖箭头

权威：[platforms.md](../../../docs/platforms.md)、[platform-development.md](../../../docs/platform-development.md)、[mcbot-platform-architecture](../mcbot-platform-architecture/SKILL.md)。

| 层 | 职责 | 边界 |
| --- | --- | --- |
| `platform/api` | loader 无关的实体、玩家、操控体和世界端口 | 玩法通过 API 访问游戏现场 |
| `platform/forge` | Forge 实现与成品 JAR 打包 | 汇集各模块的编译输出，旧玩法源码合编已移除 |
| `aniruf` | 封装操控体的实体、背包、交互等能力 | 通过平台端口读取或操作绑定的伙伴 |
| `an-motion` | 同帧动作协调、移动和视角调整 | 按动作槽选择提议，向 `AnirufTickSink` 输出 |
| `task`、`lua`、`mcp`、`agent` | 调度、脚本、协议与 Agent 产品职责 | 产品模块禁止 `import net.minecraft.*` |

以当前需求、[Gradle 模块清单](../../../settings.gradle) 和生产调用链为准。旧 Body 代码与计划只按伪代码取思路，默认无需翻查。旧实现的 API、行为、时序和优先级不自动成为验收条件。按当前职责设计，避免重新建立统一的 Body 控制层。

## 任务调度（`task` + `lua/task`）

Read [mcbot-task](../mcbot-task/SKILL.md) 与 [task-scheduling.md](../../../docs/task-scheduling.md)。Task 管运行、让步和抢占，Motion 管本帧动作。任务可以在某一帧落选动作槽后继续运行。已安装的调度器不等于 Hook 或 Behavior 已经接上。

## 先找到已有实现

从当前分支最接近需求的生产入口查起。先区分“已定义端口”“已注册实现”和“已接入游戏会话”。

| 涉及的改动 | 先到哪里找 |
| --- | --- |
| 行为 domain、工具 | 所属 **`<A>/<B>/domain/`**、**`mcp/`** 或 **`lua/`** B |
| 队列与抢占 | [mcbot-task](../mcbot-task/SKILL.md)、`task/src/.../scheduler/`、`lua/task/` |
| 平台契约与 Forge 实现 | [mcbot-platform-architecture](../mcbot-platform-architecture/SKILL.md)、`platform/forge` |
| Gradle / 打包 | [settings.gradle](../../../settings.gradle)、[forge/build.gradle.kts](../../../platform/forge/build.gradle.kts) |

## 接入 Minecraft 现场读写和原生事件

1. 从 `platform/api` 的 entity、world、aniruf 契约查已有读口与动作端口。
2. 缺少能力时在 **api** 补最小 loader 无关签名；Forge 在 `mcbot.forge.*` 对称实现。
3. 加载器事件经 API 回调交给产品模块。`AnirufSession` 调用当前 driver，移动走 control，转头、转身、跳跃走 pulses，挖掘和使用等活动走 activity。平台负责提交，独立 driver 无需依赖任务队列。
4. 采样时点与线程语义保持与 javadoc 一致。

## 给已有功能开放 MCP 或 Lua

Read [mcbot-mcp-lua](../mcbot-mcp-lua/SKILL.md)。能力归属、可见性与可执行性仍按 [mcbot-module-boundaries](../mcbot-module-boundaries/SKILL.md)。参数与 domain 见 [mcbot-mod](../../../.cursor/skills/mcbot-mod/SKILL.md)。

## 按改动验收

- 新增或修改传递 Minecraft 信息的方法、参数或载荷字段后，必须完成 [MC 信息标注](../../../.cursor/skills/mcbot-mod/SKILL.md#mc-信息标注必做)，沿入口、内部调用与嵌套结果核对 `@InfoMethod` 和 `@InfoParam`。
- 平台契约：沿 api → forge 实现路径验证。
- Gradle 按涉及模块选择，例如 `./gradlew :task:test :an-motion:test :aniruf:test :platform:api:test`。
- Java 约定：[mcbot-mod](../../../.cursor/skills/mcbot-mod/SKILL.md)
