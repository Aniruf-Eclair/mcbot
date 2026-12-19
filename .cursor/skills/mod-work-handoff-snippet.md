# mod work Task — 粘贴进 prompt 的固定头（主会话）

子代理**看不到** Cursor skill 自动列表里的名称歧义；必须用 **Read 文件路径**，不要 `Glob` 搜 `mcbot-mod-architecture`。

```text
Read first (repo 根相对路径，缺一不可):
- docs/module-structure.md                      （A/B 目录、domain/enum/constant/mcp 权威全文）
- .cursor/skills/mcbot-mod-architecture/SKILL.md   （链到 .agents 权威正文）
- .cursor/skills/mcbot-mod/SKILL.md

涉及跨模块或跨能力规则、工具开放、回执、依赖审查时加读:
- .cursor/skills/mcbot-module-boundaries/SKILL.md
- docs/module-boundaries.md

Scope 落到某模块时，再 Read 对应技能（正文在 .agents/skills，此处用 .cursor 符号链接）:
- .cursor/skills/mcbot-task/SKILL.md                 （task、lua/task）
- .cursor/skills/mcbot-aniruf/SKILL.md
- .cursor/skills/mcbot-an-motion/SKILL.md
- .cursor/skills/mcbot-mcp-lua/SKILL.md              （mcp、lua、新工具）
- .cursor/skills/mcbot-platform-architecture/SKILL.md
- .cursor/skills/mcbot-ui/SKILL.md
- .cursor/skills/mcbot-agent/SKILL.md                （agent、agent-integration）
- .cursor/skills/mcbot-workspace/SKILL.md
- .cursor/skills/mcbot-attention/SKILL.md
- .cursor/skills/mcbot-log/SKILL.md
- .cursor/skills/mcbot-common/SKILL.md

可选文档（按 Scope 点名；模块技能里已链到的长文不必再单列）:
- docs/module-layout-r0.md
- docs/plan/module-boundary-audit.md            （只读排查任务）
```

按仓库路径传递技能。涉及边界的任务在 Scope 中列出本次允许改动的维护方和只读调用方，在 Acceptance 中写出一项可以验证规则归属的变化。只读排查写明禁止修改源码，要求提供实际引用和规则证据。

## Handoff 正文（主会话写 Task 时）

Task 正文须含 [AGENTS.md](../../AGENTS.md) **Handoff: requirements must be explicit** 所列八段（尤其 **Why**、**Decided approach**、**Do not invent**）。不要只靠本文件的 Read first。**composer-2.5** 看不到用户对话；没写进 prompt 的决定等于没做。
