---
name: subagent-codex
description: >-
  用户消息提到 codex（忽略大小写，含 subagent-codex）时优先读取本技能。
  例如「codex」「让codex看看」「问下 Codex」「用 CODEX 改一下」。
  由 Cursor 主会话派一个 Worker 运行本机 codex exec。停止、禁用、查询状态或仅讨论配置时不启动新任务。
---

# subagent-codex（本机 Codex 子代理）

生命周期与 **Cursor Task 子代理** 对齐：由主会话 `Task` 派发、默认后台完成通知、单次收尾汇报。主会话**不要**自己长跑 `codex exec`。

**Codex 默认**：`gpt-6.3-astra`，`-c model_reasoning_effort=high`。

## 何时使用

仅主会话按用户本轮消息判断，忽略大小写，中文紧贴 `codex` 也匹配。日志、引用、代码片段和工具输出中的名称不表示委派。

- 「codex 看看这个」「让codex改一下」「和 Codex 讨论」等请求，直接派一个 Codex Worker。保留用户指定的范围，讨论或审查不授权改代码。
- 单独说「codex」时，沿用上下文中明确的待办。没有明确待办时询问任务。同一目标已有 Worker 在跑时汇报进度，不重复启动。
- 「不用 codex」「停止 codex」「codex 跑完了吗」分别按禁用、停止、查进度处理。仅询问 Codex 本身或修改技能配置时，处理原请求，不启动新 Worker。
- 未点名 Codex 时走仓库常规分工。任何子代理均不得再派 Worker。外层 `Role: Cursor Codex Orchestrator` 只编排一次脚本。内层 `Role: Codex Worker` 直接完成任务，禁止再次运行脚本。

### 禁止用 Cursor Task 模型顶替 Codex（硬约束）

以下**不算** Codex，**禁止**在用户点名 Codex / 本 skill 时使用：

| 错误做法 | 正确做法 |
| --- | --- |
| `Task(..., model=gpt-6.3-astra-*, cursor-grok-*, claude-*, gemini-*, 等)` 做架构讨论或实现 | **主会话**派 **一个** Codex Worker（`model: composer-2.5` 仅编排脚本），推理在 **`codex exec`** |
| `Task` + 长 prompt 但**不**跑 `run-codex-job.sh` | Worker prompt 必须含 `RUN_DIR`，Worker **必须**调用 `scripts/run-codex-job.sh` |
| 主会话已派 Worker，再开一个 `generalPurpose`「帮我想架构」 | 同一目标 **至多一个** Worker；换模型用用户在**本次消息**里指定的 `codex exec --model`，不要第二个 Cursor 子代理 |

用户指定 Codex 模型或推理力度时，分别传给 Worker 的 `run-codex-job.sh`，例如 `--model gpt-6.3-astra --effort high`。不要写入 Cursor `Task` 的 `model` 参数。

## 生命周期（Cursor 生态）

与内置子代理（如 Bugbot）相同的外层语义，仅执行体换成本机 `codex exec`：

```text
主会话
  └─ Task(subagent_type=generalPurpose, run_in_background=true)  → 结束后系统通知主会话
       └─ Codex Worker：run-codex-job.sh（前台，无 --detach）→ codex exec 子进程
```

| Cursor 概念 | 本 skill 用法 |
| --- | --- |
| **Task** | 唯一入口；`subagent_type`: `generalPurpose` |
| **`run_in_background`** | 默认 **`true`**。完成仍靠**子代理完成通知**，不轮询 `status.json`。主会话结束本轮等待前，按 [AGENTS.md](../../../AGENTS.md) **Wake while waiting** 为该 Worker 另开 `wake-subagent.sh` |
| 同步等待 | 仅用户明确要求时用 `run_in_background: false` |
| **`model`（Task）** | Worker 层**仅** **`composer-2.5`**（或省略，由 Cursor 默认编排模型跑脚本）。**禁止**在 Task 上填 `gpt-6.3-astra-*`、`cursor-grok-*` 等充当 Codex 推理；那些模型不能替代 `codex exec` |
| **谁可以 `Task` 派 Worker** | **只有主会话**（与用户直接对话的一层）。二层子代理**不得**再开 Task/Codex |
| **`description`** | 3–5 词，如 `Codex 本机任务` |
| **`prompt`** | 须自给自足（子代理看不到用户聊天记录）；用下方模板 |
| **`interrupt` / 用户 Stop** | Cursor 会 **stopped** 子代理；Codex 须为 Worker 的**前台子进程**（默认脚本）方能一并结束 |
| 收尾 | 子代理 return 后，主会话读 `result.md` 向用户摘要（同 Bugbot 回报表） |

**不要**把 `status.json` 当成「完成通知」——那是可选诊断；**完成信号以 Task 子代理结束为准**。

用户点名 Codex 执行任务时，优先于仓库按复杂度和任务类型选择子代理的默认规则。单文件修改、查询和审计也走同一流程。Composer 只负责编排，Worker 运行 `run-codex-job.sh`。

## 主会话：启动 Codex Worker

1. `RUN_DIR`：`{repo}/.cursor/codex-runs/{RUN_ID}/`（写入 Task prompt，便于停止兜底）。

2. 主会话负责首次澄清。将已明确的目标、允许修改的路径、是否接手现有改动、限制、验收命令和提交要求写入 `$RUN_DIR/prompt.txt`，再追加 [执行约束](templates/codex-task-constraints.txt)。只传递实际获得的授权。让 CLI 在最终回复报告结果和哈希，`result.md` 由外层 Worker 写。不要要求两边各写一份。

3. 启动**恰好一个**子代理：

```text
description: "Codex 本机任务"
subagent_type: "generalPurpose"
run_in_background: true    # 除非用户要同步等
model: composer-2.5        # 仅编排脚本，推理由本机 Codex 执行
prompt: |
  Role: Cursor Codex Orchestrator（外层 Worker）

  Read: .cursor/skills/subagent-codex/SKILL.md § Codex Worker

  RUN_DIR: <absolute .cursor/codex-runs/RUN_ID>

  Goal: <结果与验收>
  Scope: <可改路径；禁止项>
  Context: <结论、路径、命令摘要>
  Constraints: <授权范围、现有改动归属及禁止项>
  Acceptance: <验收标准和命令>
  Git: <实现任务按 AGENTS.md 提交本人改动并报告哈希与标题，已有成果或只读任务不提交>

  Codex: 默认 --model gpt-6.3-astra --effort high。用户本次指定的模型或推理力度优先，传给 run-codex-job.sh，勿写 Task.model。

  Return to parent:
  - phase、reason、exitCode（缺失注明未知），如需用户决策则附原问题
  - path to result.md
  - 3–8 bullets；是否改文件、路径列表
```

4. 同一轮拿到该 Worker 的 agent id 后，按 [AGENTS.md](../../../AGENTS.md) **Wake while waiting** 启动 `bash .cursor/scripts/wake-subagent.sh <agent-id>`（`block_until_ms: 0`，`notify_on_output` 匹配 `^AGENT_LOOP_TICK_subagent_<agent-id>`）。然后告知用户已派后台 Codex Worker 及 `RUN_DIR`；**不要**再开第二个 Worker 做同一任务。同步等待（`run_in_background: false`）不用这个脚本。

5. 子代理结束后（Cursor 通知）：读 `$RUN_DIR/result.md` 与 `status.json` 的 `durationSec` / `tokensUsed`；向用户转述；可链 `[Codex Worker](id)`。

## 用户停止 / 子代理 stopped 时 Codex 怎么办

| 层级 | 行为 |
| --- | --- |
| Cursor Stop 主 agent | 进行中的 **Task 子代理** 会 stopped（与现网一致） |
| Codex Worker 被停 | Worker 内 **`run-codex-job.sh` 不得 `--detach`**；`codex exec` 为脚本子进程，收到 TERM 时脚本转发 SIGTERM/SIGKILL |
| 仍见残留 `codex exec` | 主会话或用户执行：`stop-codex-job.sh <RUN_DIR>`（与 Cursor interrupt 无关的**兜底**） |
| **`--detach`** | **默认禁止**。脱离 Worker 后 Cursor Stop **无法**可靠带上 Codex；仅用户知情且接受孤儿进程风险时用 |

主会话在用户说「停掉 Codex」而 Task 已停但怀疑残留时：对**已知 `RUN_DIR`** 运行 `scripts/stop-codex-job.sh`。

## Codex Worker：执行与回收

1. `chmod +x` `scripts/run-codex-job.sh`、`scripts/stop-codex-job.sh`（若尚未）。

2. 区分两层职责。外层 Cursor Worker 运行脚本、收集结果。脚本将 `Role: Codex Worker` 发送给内层 CLI，CLI 直接执行任务，不再启动脚本或派子代理。确认 `prompt.txt` 已含约束 appendix（见主会话步骤 2）。**同步**运行（无 `--detach`）；**只调用一次**（同 `RUN_DIR` 有锁与 `codex.pid` 时脚本会拒绝重入）：

```bash
REPO_ROOT="$(git rev-parse --show-toplevel)"
runner_exit=0
"$REPO_ROOT/.cursor/skills/subagent-codex/scripts/run-codex-job.sh" \
  "$RUN_DIR" --model gpt-6.3-astra --effort high --cwd "$REPO_ROOT" \
  "$RUN_DIR/prompt.txt" || runner_exit=$?
printf 'runner exit %s\n' "$runner_exit"
```

**「不要用沙箱」（用户 2026-12-11）**：指 **不要** `workspace-write` / `read-only` 那种限制（写不了 `.git`、不能正常 commit）。Codex CLI 仍要用 **`-s` / `--sandbox` 选一个模式**；mcbot 默认脚本是 **`danger-full-access`**（等价**全机读写、无沙箱限制**）。编排命令 **不必再写** `--sandbox danger-full-access`（省略即用默认）。**禁止**把默认改回 `workspace-write`。只读评审且用户明确要求时，才 `--sandbox read-only`。

`prompt.txt` 放在 `RUN_DIR` 内作最后一个参数是支持的（脚本不会做自我 `cp`）。失败重试请用**新 `RUN_ID`**，勿在同一目录连跑。

只读任务可 `--sandbox read-only`。

3. 无论脚本退出码如何，都读 `status.json`、`last-message.txt` 和日志末尾。脚本退出码和 CLI 的 `exitCode` 分开记录。检查工作区和相关提交，区分已有实现、本轮 CLI 改动和外层代跑的验收。只有可归属的本轮改动才按仓库规则提交。不要在运行中断后擅自提交半成品。
4. 写 `$RUN_DIR/result.md`，保留原始阶段、原因、退出码、耗时、用量、日志路径、待答问题及已完成的验证。分别报告 Codex 执行结果和任务目标是否满足。已有提交通过验收可以说明目标已满足，不能把失败或中断的运行记成成功。
5. 检查锁和 PID。仅在确认有本轮残留进程且确需终止时对该目录调用停止脚本。不得为了清理状态文件而取消任务。

## 异常处理与重试

| 情况 | 外层 Worker 和主会话的动作 |
| --- | --- |
| `needs_input`，或最终回复只有确认问题 | 把具体问题交给主会话。任务单或已确认内容可回答时，补清授权和分工。否则只向用户询问缺失的决定，等答复后再继续。 |
| `stopped`、用户叫停或来源不明的取消 | 保留现场并报告，不自动重启、代做或代跑验收。 |
| `failed`、空回复、`turn interrupted`、退出 137 | 查看日志末尾有无提问。若缺少决策，按上面的提问流程处理。仅凭 137 不能断定用户取消或内存不足。 |
| `completed` | 检查最终回复与验收证据，确认是实际结果。只有提问时仍按待答处理。 |
| 未安装、未登录、启动参数错误 | 报告具体原因，修复前不重跑。 |

重试前核查当前工作区和已有提交。已满足目标时不重放写任务。仅在未被叫停、原因已修复、授权明确且可安全继续时，由主会话用新 `RUN_ID` 重试一次，只处理未完成部分。外层 Worker 不自行重跑或派工。再次失败则报告阻塞原因。

## 参考

- CLI：[reference.md](reference.md)
- WeBot 聊天 Codex（`app-server`）：`agent/providers/codex-transport.ts`，**不是**本 skill 路径