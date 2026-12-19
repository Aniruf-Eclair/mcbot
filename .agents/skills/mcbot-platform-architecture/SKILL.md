---
name: mcbot-platform-architecture
description: >-
  在本仓库开发或审查 platform/api 契约与 platform/forge（及日后 neoforge/fabric）实现时使用。
  规定 api 与 loader 实现的目录对称、Forge* 命名、延伸模块只依赖 api、装配只在 forge。
  改 platform 下 Java 或补契约时必读；与 mod 玩法 A/B 正交，见 mcbot-mod-architecture。
---

# Platform 开发架构

> **主会话**：只委派 subagent 改 `platform/api`、`platform/forge`；**禁止**主会话自己动实现文件。见 [AGENTS.md](../../../AGENTS.md) **Main session: orchestration only**、[mcbot-main-session-delegates.mdc](../../../.cursor/rules/mcbot-main-session-delegates.mdc)。

权威文档：[platform-development.md](../../../docs/platform-development.md)、[platforms.md](../../../docs/platforms.md)、[aniruf.md](../../../docs/aniruf.md)（player 与 aniruf 在 api 层互斥）、[entity-vision.md](../../../docs/entity-vision.md)（`VisionRead`）。术语细则见 [mcbot-aniruf](../mcbot-aniruf/SKILL.md)。

## 何时启用

- 新增或修改 `platform/api/**`、`platform/forge/**` 或 `platform/neoforge/**`。
- 延伸模块要触达 entity/player/aniruf/世界/交互，需先在这里定契约再写 `Forge*`。
- 评审是否违反「延伸不 import forge / MC」。

## 新增端口前先分清职责

结合 [模块职责与能力开放](../mcbot-module-boundaries/SKILL.md) 检查依赖方向。平台提供可观察的事实、原生操作和底层约束。玩法方负责如何利用这些事实，调用方负责如何呈现执行结果。

例如平台能报告某次检查的支撑面和碰撞，移动能力据此判断是否制动或重规划。公屏是否继续追问由 Agent 决定。保持平台契约独立于路径评分、具体工具名和聊天文案。核对加载器对产品模块的引用是在装配实现，还是在替玩法做决定。

## 目录对称（必须）

`mcbot.platform.api.<域>/…` 与 `mcbot.forge.<域>/…` **子包一一对应**。

当前工程示例

```text
api     entity/          forge     entity/ForgeEntityRead, ForgeEntityRefs, ForgePlatformContext
api     entity/player/   forge     entity/player/ForgePlayerRead
api     aniruf/          forge     aniruf/ForgeAniruf*
api     entity/spatial/  —         仅 api：聚群/连通分量（无 Forge 镜像类）
```

`world/` 与 `interact/` 已有对应实现。新增域先在 api 定义端口，再在同名 Forge 子包实现。`ForgePlayerRead` 放在 `entity/player/`。

## 命名

- 接口与中性视图位于 api 包，签名保持 loader 无关。新类型按 [Java 约定](../../../.cursor/skills/mcbot-mod/SKILL.md) 编写。
- 实现类：`Forge` + 接口名（`PlayerRead` → `ForgePlayerRead`）。
- Ref 工厂与解析：`ForgeEntityRefs`（仅 forge）；`PlayerRef` / `EntityRef` 留在 api。

## 三层代码职责（结构模板）

| 层 | 允许 | 禁止 |
| --- | --- | --- |
| **api** | 接口、中性视图、回调，依赖 `common` | `net.minecraft.*`、loader API、玩法策略 |
| **forge** | `Forge*` 实现、事件、`ForgePlatformContext`、MC 类型 | 玩法业务、延伸模块 DTO |
| **延伸模块** | 构造注入 `PlayerRead` 等 api 类型 | `import mcbot.forge.*` |

装配模板（仅 forge）：

```java
ForgePlatformContext.install(server);
var ctx = ForgePlatformContext.get();
var f = new MyFeature(ctx.players(), ctx.anirufSession());
```

需要访问游戏现场的延伸模块依赖 `:platform:api`。`aniruf`、`an-motion` 当前使用 `implementation`。客户端 UI 契约位于 `:platform:ui`。

## Forge 生命周期与动作执行

- `MCBot` 构造时初始化日志、YSM 桥接和可选开发测试入口。`ForgePlatformEvents` 在服务端启动时安装存储与 `ForgePlatformContext`，经 `AgentServerBootstrap` 接入 Agent。停服时通知订阅方并释放上下文和存储引用。
- `ServerTickEvent` END 调用 `anirufSession().tick()`。当前 driver 通过 `AnirufTickSink` 提交输入、脉冲和活动。平台解析移动输入并执行原生操作。
- `aniruf` 封装操控体能力。Hook 和 Behavior 可以同时提交任务，`task` 管任务运行与资源，`an-motion` 协调当帧动作。具体来源和 driver 是否接入以会话装配为准。旧 Body 代码仅作设计参考。

## 子任务与 Git

- 主会话委派 **composer-2.5** 改 platform Java；查询用 **composer-2.5-fast**。
- 验收后工作小弟 **必须** `git commit`（见 AGENTS.md Git）；回报含 hash。
- 文档与契约同阶段可单独 commit。

## 验证

```bash
cd mod && JAVA_HOME=<jdk17> ./gradlew :platform:api:compileJava :platform:forge:compileJava
```

## 与 mcbot-mod-architecture 的分工

- **本 skill**：platform 边界、对称目录、api↔forge。
- **mcbot-mod-architecture**：玩法模块 A/B、domain、任务通道；触 MC 时 **只** 通过本 skill 的 api 契约。
