# Agent Instructions

## Main session: orchestration only（主会话只调度，不写代码）

**主会话**（与用户直接对话的这一层）的职责 **仅有**：澄清需求、拆任务、写 `Task` 任务单、spawn **直属 subagent**、只读勘察、汇总验收、与用户沟通。  
**禁止**主会话自行 **编写或修改实现代码**——包括但不限于各 Gradle 模块源码（`common/**`、`platform/**`、`agent/**` 等）、测试实现、`build.gradle*` 行为变更、资源与配置等产品改动。

| 主会话 **可以做** | 主会话 **禁止做** |
| --- | --- |
| `Read` / `Grep` / 只读 `git`、回答架构与设计问题 | `Write` / `StrReplace` 等改动 **产品实现** 文件 |
| 撰写并启动 `Task`（query → **composer-2.5-fast**，work → **composer-2.5**） | 在主线对话里「顺手改几行 Java」代替派活 |
| 合并小弟回报、派 follow-up 小弟、worktree 协调 | 为验收自己跑大圈 `./gradlew` / 测试去 **替** 小弟改代码 |
| 用户 **当面点名** 的仓库条文（本文件、`.cursor/rules`、skills）修订 | 未委派即落地功能、修 bug、重构 |

一旦用户要 **落地**（实现、修 bug、接模块、跑 Gradle 验证改动）→ **必须** spawn **work** subagent；追踪入口用 **query** subagent。细则见下文 **Subagent delegation**。  
常驻 Cursor 规则：[.cursor/rules/mcbot-main-session-delegates.mdc](.cursor/rules/mcbot-main-session-delegates.mdc)。**Gradle 模块 work** skills（子代理用 `Read` 打开路径，勿只搜名称）：[mcbot-mod-architecture](.cursor/skills/mcbot-mod-architecture/SKILL.md)（≡ [.agents 权威](.agents/skills/mcbot-mod-architecture/SKILL.md)）、[mcbot-mod](.cursor/skills/mcbot-mod/SKILL.md)、[webot-dev](.cursor/skills/webot-dev/SKILL.md)。任务单固定头：[mod-work-handoff-snippet](.cursor/skills/mod-work-handoff-snippet.md)。

## Development runtime

- Use the workspace's dev entry points and workspace source for all development, including the agent and the Minecraft dev client. Never create or launch a separate source copy.
- Once dev is running, reuse it. Leave its processes running when editing, testing, or reading logs.
- The user operates agent and Minecraft restarts. If a change requires a restart, tell the user which component needs it and let them perform it.
- Delete any temporary `javatest` files or directories immediately after use. Do not leave them in the workspace or commit them.

## Decision models

- Use `decision` for Java decision-model interfaces and inference. Keep model assets, feature mapping, domain rules, and decisions that combine model outputs in the consuming module.

## Subagent delegation (main session only)

Only the main session may spawn subagents. At most two layers: main session → direct subagents; subagents do not spawn further subagents.

### Wake while waiting

When the main session starts a subagent with `run_in_background: true` and will end the turn while that subagent is still running, start one wake script bound to the returned agent id in that same turn, then end the turn. A Task that blocks the current turn does not need the script.

```text
bash .cursor/scripts/wake-subagent.sh <agent-id>
```

Shell: `block_until_ms: 0`. `notify_on_output.pattern`: `^AGENT_LOOP_TICK_subagent_<agent-id>`. `reason`: `subagent still running`. One script per background agent. Do not `AwaitShell` it.

The script prints that sentinel every 180 seconds while the subagent transcript's last line is not `turn_ended`. If the subagent finishes during an interval, the script exits and does not print again. On a tick, or when the script's own exit notifies: if that agent has already finished, read its result and do not start another script; if it is still running, end the turn. Do not spawn a second subagent to check progress.

### Models

| Kind | Use for | Subagent type | Model |
| --- | --- | --- | --- |
| **Query** | Read-only codebase search, tracing entry points, reconnaissance, “where is X?” | `explore` (or `generalPurpose` if explore is a poor fit) | **Cheap / fast** — default `composer-2.5-fast` |
| **Work** | Implementation, tests, Gradle verification, multi-file edits the user requested | `generalPurpose` | **`composer-2.5`** (default for mod Java, Gradle, and tests unless the user names another model) |

Use a stronger model only when the user asks for it or a failed work report shows the task needs it; do not default work subagents to Sol/Opus.

### Handoff: requirements must be explicit

Every `Task` prompt written by the main session must state, in one place:

1. **Goal** — what “done” means for the user.
2. **Why** — the user-facing reason already agreed. **composer-2.5** will invent architecture if this is missing.
3. **Decided approach** — numbered steps the worker **must** follow. If two designs could work, pick one in the prompt; a fork is a failed handoff.
4. **Scope** — paths/modules allowed; what is out of scope.
5. **Constraints** — patterns to extend (`AnirufSession`, `AnirufTickSink`, **A/B paths** per [module-structure.md](docs/module-structure.md), skills, no dev start, etc.).
6. **Do not invent** — extra modules, new state machines, adjacent refactors, “while I’m here,” or a different approach than **Decided approach**.
7. **Acceptance** — tests or checks to run and what to report back.
8. **Git** — if the task will change tracked files: work subagents must `git commit` before reporting back (see **Git (work subagents and main session)** below and [.cursor/rules/mcbot-git-commits.mdc](.cursor/rules/mcbot-git-commits.mdc)); report must include the commit hash. Paste this requirement into every **work** handoff so **composer-2.5** subagents do not skip it.

**Gradle module work** handoffs must also paste the **Read first** block from [.cursor/skills/mod-work-handoff-snippet.md](.cursor/skills/mod-work-handoff-snippet.md) so work subagents **Read** [docs/module-structure.md](docs/module-structure.md) and the two mod skills by path (`mcbot-mod-architecture` is under `.cursor/skills/` as a symlink to `.agents/skills/`; skill name alone is not enough).

Do not assume the subagent saw the user chat. Paste the minimum context (paths, decisions already made, **why** those decisions) into the prompt. Vague handoffs are not allowed.

### One Task, one coherent scope

Each `Task` handoff maps to **one** Goal and **one** Scope. A work subagent should complete **one** lane—implement X **or** document Y **or** run tests for Z—not unrelated jobs in a single prompt (e.g. feature implementation plus broad doc rewrites). Combine only when the union is trivial (a few lines).

When the user wants multiple lanes (implementation + docs, two modules, meta + product), the main session **splits** them into separate Tasks. Independent lanes may run as **parallel** work subagents after user confirmation (**Parallel tasks** below); dependent lanes stay **serial** (query conclusions before implementation, or docs that must reflect landed code after merge).

### Parallel tasks: ask first, then spawn

When the main session can split work into independent subagent tasks:

1. **Ask first.** List the proposed lanes (goal, allowed paths, why they do not conflict). Wait for the user to confirm or pick a subset. Do not infer parallelism and spawn on your own.
2. **Then spawn many.** After confirmation, launch **multiple** work (or query) subagents in **one turn** at the same layer when lanes do not touch the same paths or branches (subagents still must not spawn children). Prefer parallel Tasks over one subagent doing unrelated scopes.
3. Dependent work stays serial: **query** first when entry points or contracts are unknown; then **work** subagents. Do not parallelize query + implementation of the same uncertain surface.
4. Forge/mod parallel **implementation** still uses separate worktrees; see **Parallel lanes** below.

### Git (work subagents and main session)

Subagents do not inherit Cursor user rules; they **do** inherit this file. Work subagents (**`composer-2.5`**, `generalPurpose`) that modify the repo must commit **before** their final report:

- One commit per bug fix or per coherent task chunk; match recent `git log` message style.
- Final report must list **`git rev-parse HEAD`** (short hash) and the commit subject line.
- Leaving uncommitted changes from the assigned task is **not** done; the main session must commit or send a follow-up work subagent if anything was missed.

Query subagents stay read-only; if they changed files, commit or revert before reporting. The main session commits when it lands changes itself (e.g. meta-only edits to `AGENTS.md` or skills) or when consolidating subagent work still sitting in the working tree.

### Parallel lanes: `git worktree`, not branch-hopping

When multiple Forge / mod tasks run in parallel (H-1 hook 裁剪、D-B1、竖切分支等)，**禁止**在 Cursor 主工作区（默认仓库根目录）里反复 `git checkout` 切 feature 分支——会把彼此未提交的改动盖掉，也是「删了半天 hook 还在」的常见原因。

- **主工作区**尽量常驻 **`main`**（或用户指定的一支），只合入已验收的 merge，不在上面做长线 feature 实现。
- **每路并行实现**用**独立物理目录**：`git worktree add <path> <branch>`。任务单里写死 **`Full Repository Path`**（例如 `…/mcbot-hook-prune`），子代理**只**在该目录编辑、编译、commit；收尾由主会话在 `main` 上 `git merge <branch>`（或用户在主目录 pull merge）。
- 已有 worktree 用 `git worktree list` 查看；完工后 `git worktree remove <path>`。
- 这不违背「不要用第二份源码副本跑 dev」：**worktree 仍是同一 git 对象库**，不是复制仓库；Minecraft dev 仍只在用户选定的那个目录起。

## Minecraft mod architecture (work under Gradle modules at repository root only)

- Delegate Gradle module **work** to direct subagents on **`composer-2.5`**. The main session consolidates, assigns, coordinates dependencies, and accepts work from reports. Independent tasks may run in parallel only after the user confirms the split (**Parallel tasks** above).
- Direct subagents form the second layer. Each investigates, implements, and verifies as applicable and reports to the main session. If more agents are needed, the subagent reports up; the main session assigns siblings at the same layer.

实现与 Gradle 验证遵守上文 **Main session: orchestration only** 与 [mcbot-main-session-delegates.mdc](.cursor/rules/mcbot-main-session-delegates.mdc)；`agent/` 与 mod 模块同理，Gradle/dev 见 [webot-dev](.cursor/skills/webot-dev/SKILL.md)。模块设计、tick 管线、Aniruf/task/an-motion/MCP 分工以 [mcbot-mod-architecture](.cursor/skills/mcbot-mod-architecture/SKILL.md) 为准（**Read 路径**，见 [mod-work-handoff-snippet](.cursor/skills/mod-work-handoff-snippet.md)）。子代理另 Read [mcbot-mod](.cursor/skills/mcbot-mod/SKILL.md)。

### Rule ownership and capability extensions

For changes spanning modules or capabilities, new tool exposure, receipt handling, or dependency reviews, follow the [module boundary skill](.agents/skills/mcbot-module-boundaries/SKILL.md) and [ownership guidance](docs/module-boundaries.md). Include these paths in the [handoff](.cursor/skills/mod-work-handoff-snippet.md) when applicable.

- Locate the owner of each business decision before choosing a package. Keep gameplay constraints, success criteria and recovery calculations with the owning feature. Consumers retain their own authorization, conversation budgets, evidence checks and presentation.
- Trace registration, discovery, dispatch and actual execution separately. Check both code dependencies and copied rules in data, prompts or adapters. Identify the level of each dependency cycle and cite the edges.
- Use the [audit plan](docs/plan/module-boundary-audit.md) for read-only reviews. Report evidence, uncertainty and a way to verify the proposed boundary. Auditing alone does not authorize implementation.

### Mod directory layout（A / B）

A/B 目录、domain/enum/constant/MCP 命名权威全文：[docs/module-structure.md](docs/module-structure.md)。任务单 **Scope** 写明 `<A>/<B>/` 并粘贴 [mod-work-handoff-snippet](.cursor/skills/mod-work-handoff-snippet.md) 的 Read first。常驻摘要：[.cursor/rules/mcbot-module-structure.mdc](.cursor/rules/mcbot-module-structure.mdc)；当前分工：[module-layout-r0.md](docs/module-layout-r0.md)。

## Platform 与构建边界

契约、延伸模块依赖方向、Forge 装配与构建： [docs/platforms.md](docs/platforms.md) 与 [.cursor/rules/mcbot-platform-boundaries.mdc](.cursor/rules/mcbot-platform-boundaries.mdc)。

## Authority

Do not infer the user's intent and act on that inference.

- Perform only the work the user has explicitly requested.
- If a change is implied, inferred, or appears to be a natural next step, confirm with the user before proceeding.
- Do not expand scope (refactors, extra files, opportunistic cleanup, speculative features, or adjacent fixes) unless the user asked for it.

## Non-interactive Codex Worker

When the repository's `subagent-codex` runner starts a task with `Role: Codex Worker`, the CLI executes the assigned work directly as part of the existing worker. It is not a new main session. Do not spawn agents or invoke the runner again. The parent handles first-contact clarification and passes the agreed scope into the task. Do not repeat confirmation for that scope. If a required decision or authorization is missing, stop and return a single final line `CODEX_NEEDS_INPUT: <specific question>` to the parent. Do not wait for interactive input. Report in the final reply. The outer Cursor worker writes `result.md`.

## Confirmation

When the user first expresses a desired outcome that they have not discussed with you, ask a short, specific question to clarify what they want, even if the outcome seems clear. Wait for the user's clarification or confirmation before starting work toward that outcome, including preparatory steps.

Before acting, confirm with the user when any of the following is true:

- The request is ambiguous or admits more than one interpretation.
- You would choose an approach, architecture, or trade-off on the user's behalf.
- You would modify files, run non-read-only commands, or change behavior beyond what was stated.
- You are about to take a follow-up action that was not requested.

Ask a short, specific confirmation question. Wait for an explicit affirmation or a clarified instruction before proceeding.

## Without confirmation

The following may proceed without asking:

- Read-only exploration required to answer a question the user already asked.
- Execution of a plan the user has already confirmed in this conversation.

## Git

本仓库 commit 策略（覆盖「须用户明确要求才 commit」类规则）：[.cursor/rules/mcbot-git-commits.mdc](.cursor/rules/mcbot-git-commits.mdc)。工作子代理流程见上文 **Git (work subagents and main session)**。
