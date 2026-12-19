---
name: cursor-composer
description: >-
  用 Cursor SDK 在本机调用 composer-2.5。其他模块需要本地 Composer、Composer 2.5、
  Agent.prompt、Agent.send 或 Cursor SDK 本地运行时使用。凭证只读 ~/.cursor/sdk/auth.json，
  不读取 Cursor 桌面登录态，也不把 API key 写进仓库。
---

# 本地调用 Composer 2.5

其他模块通过 Cursor SDK 在**调用方机器**上跑 `composer-2.5`。文件和 agent 循环留在本机 `cwd`。模型推理仍走 Cursor 托管。

## 固定约定

- 模型 id：`composer-2.5`。本地运行时必须传模型。
- 运行时：`local`，`cwd` 为被调用模块的工作目录。不要传 `cloud`。
- 凭证顺序：显式 `apiKey`、`CURSOR_API_KEY`、`~/.cursor/sdk/auth.json`。
- 已有本机 SDK 登录时，**不要**再向用户要 key，**不要**把 key 写进代码、日志或 git。
- SDK **不**读取已安装 Cursor 应用的登录态。未登录时跑本技能的登录脚本，让用户在浏览器里完成一次。

登录脚本（会打开浏览器，完成后写入 `~/.cursor/sdk/auth.json`，默认 90 天）：

脚本需要 Node >= 22.13。本机有 nvm 的 Node 22 时会自动改用它。

```bash
node .cursor/skills/cursor-composer/scripts/login.mjs
```

只查看是否已登录：

```bash
node .cursor/skills/cursor-composer/scripts/login.mjs --status
```

## 调用

一次性用 `Agent.prompt`。需要多轮再 `Agent.create` + `send`，并用 `with` / `await using` 释放。跑完必须 `wait()`。`CursorAgentError` 表示没启动（鉴权、配置、网络）；`result.status == "error"` 表示已经跑了但失败。

**TypeScript**（`@cursor/sdk`）：

```typescript
import { Agent } from "@cursor/sdk";

const result = await Agent.prompt(prompt, {
  model: { id: "composer-2.5" },
  local: { cwd },
});
```

**Python**（`cursor-sdk`，import `cursor_sdk`）。由真正发起调用的模块自己声明依赖，勿牵入与本仓库无关的包。

```python
from cursor_sdk import Agent, AgentOptions, LocalAgentOptions

result = Agent.prompt(
    prompt,
    AgentOptions(model="composer-2.5", local=LocalAgentOptions(cwd=cwd)),
)
```

## 不要做

- 不要为了调用 Composer 去启动 Minecraft / dev。
- 不要在主会话里改产品实现；接入某个模块时仍按仓库分工派 work subagent，任务单指向本技能。
