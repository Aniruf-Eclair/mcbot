# Codex CLI（子代理参考）

本 skill 使用的非交互入口是官方 **`codex exec`**（`codex exec --help`）。与 mcbot `agent/providers/codex-transport.ts` 的 `app-server` 不同：子代理在磁盘上改代码、跑命令，应走 `exec` + sandbox。

## 默认可用参数（本仓库约定）

| 项 | 默认值 |
| --- | --- |
| 模型 | `gpt-6.3-astra` |
| 推理力度 | `-c model_reasoning_effort=high` |
| 工作目录 | `-C` 仓库根（git top-level） |
| 沙箱 | `-s danger-full-access` |

## 本机二进制

1. `CODEX_BIN`（若可执行）
2. `PATH` 中的 `codex`
3. Homebrew、`/usr/local/bin/codex`、旧版 Codex.app
4. ChatGPT 内置：`/Applications/ChatGPT.app/Contents/Resources/codex-cli/CodexCLI.app/Contents/MacOS/codex`

诊断：`codex doctor`。

## 与 WeBot agent 的区别

| 场景 | 机制 |
| --- | --- |
| 前端聊天选「Codex（本机）」 | `codex app-server --listen stdio://`（`CodexTransport`） |
| Cursor **subagent-codex** | `codex exec` + 本 skill 的 `run-codex-job.sh` 与状态文件 |

勿在子代理里混用 `app-server`，除非任务明确要求 RPC 形态。

## 事件输出（可选）

需要机器可读事件时可在脚本外加 `--json`（JSONL 到 stdout）；默认只写 `last-message.txt` 与 `codex.stdout.log`。

## 停止

- 正常：Cursor 停止 Task 子代理 → 前台 `run-codex-job.sh` 收信号 → 转发终止 `codex exec`。
- 兜底：`.cursor/skills/subagent-codex/scripts/stop-codex-job.sh <RUN_DIR>`。
- `run-codex-job.sh --detach` 与 Cursor Stop 不对齐，默认不用。

## status.json 字段

| 字段 | 含义 |
| --- | --- |
| `startedAt` / `completedAt` | UTC ISO 时间 |
| `durationSec` | 墙钟秒数 |
| `tokensUsed` | 自 `codex.stdout.log` 解析 `tokens used`（若有） |
| `phase` | `created`、`running`、`completed`、`needs_input`、`failed` 或 `stopped` |
| `exitCode` | CLI 实际退出码（若已取得）。即使为 0，仍需结合阶段和最终回复判断 |
| `reason` | 停止或异常原因（如有） |

停止脚本只用于仍在运行的任务。不要借它覆盖终态、清锁或判定取消来源。查明旧任务是否仍在运行后，重试使用新目录。

## 非交互运行

`approval_policy=never` 控制工具审批。任务本身的澄清由主会话处理。脚本保留 `prompt.txt` 原文，向 CLI 另行传递执行角色和回复约定。

| 场景 | 前台脚本行为 |
| --- | --- |
| 最终回复以 `CODEX_NEEDS_INPUT:` 开头 | `needs_input`，脚本退出 4。问题在 `last-message.txt`，交给主会话处理 |
| CLI 退出 0 但回复为空或运行中断 | `failed`，脚本退出 1 |
| 无停止请求并退出 137 | `failed`，保留退出码。查日志和已有改动，勿直接认定为用户取消 |

详见 [异常处理与重试](SKILL.md#异常处理与重试)。
