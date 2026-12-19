---
name: webot-dev
description: >-
  mcbot 仓库 Gradle 命令与 dev 约定；主会话/Git 见 AGENTS.md 与 rules。
  Use when working in this repo, changing Java/Gradle code, running Gradle checks, or updating agent rules/skills.
---

# mcbot 开发约定（Gradle / mod）

主会话调度、任务 Handoff、Git：[AGENTS.md](../../../AGENTS.md)、[mcbot-main-session-delegates.mdc](../../rules/mcbot-main-session-delegates.mdc)、[mcbot-git-commits.mdc](../../rules/mcbot-git-commits.mdc)、[mod-work-handoff-snippet](../mod-work-handoff-snippet.md)。

涉及 Java Agent（`agent/`）或跨模块能力时，Read [mcbot-mod](../mcbot-mod/SKILL.md) 与 [mcbot-module-boundaries](../mcbot-module-boundaries/SKILL.md)。

## Gradle（仓库根目录）

```bash
export JAVA_HOME="$(/usr/libexec/java_home -v 17)"
./gradlew :platform:forge:compileJava
./gradlew :platform:forge:build
```

模块列表见根目录 [settings.gradle](../../../settings.gradle)。不要由 agent 启动 `runClient`；用户自行起 MC dev。

## Dev：用户自己起

**不要**由 agent 启动 `./gradlew runClient` 或替用户操作游戏内 UI。需要游戏内验证时说明步骤，让用户执行。