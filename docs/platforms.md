# Platform 与加载器边界

平台集中处理 Minecraft 和加载器的差异，产品模块共享玩法与策略。替换加载器时，业务代码仍使用同一组中性端口。包名、目录对称和实现样板见 [platform-development.md](platform-development.md)。

## 现有工程

| 工程 | 职责 |
| --- | --- |
| `:platform:api` | `mcbot.platform.api.*` 提供实体和玩家、操控体会话、世界查询、方块、交互、服务端事件等端口。仅依赖 `:common` |
| `:platform:forge` | `mcbot.forge.*` 对接原版和 Forge，管理事件订阅、服务端生命周期、配置、原生操作与客户端实现 |
| `:platform:neoforge` | `mcbot.neoforge.*` 下已有部分适配，能力范围需按实际实现核对 |
| `:platform:storage`、`:platform:plugin`、`:platform:ui`、`:platform:console` | 分别承载存储、插件、客户端界面契约和控制台能力。具体装配由加载器负责 |

当前构建工程以 [settings.gradle](../settings.gradle) 为准。Fabric 尚未建工程。多端 Minecraft 版本是否对齐、是否引入 Architectury 或 `game-common` 仍待决定。

## 依赖与设计

- 产品模块通过中性接口、视图和回调访问游戏。禁止直接使用 `net.minecraft.*`、`net.minecraftforge.*`、`net.neoforged.*`、`net.fabricmc.*` 或 `mcbot.forge.*` 等实现类型。
- `platform/api` 按能力域组织。新增端口先明确原生操作、数据和事件，再按加载器实现。平台保留线程、绑定、原生调用前提等检查。任务类型、目标选择、路线代价、唤醒和重试策略由各能力按[职责边界](module-boundaries.md)维护。旧 Body 系列的类、事件、行为和测试只作思想参考。
- `aniruf` 封装操控体和玩家相关操作，`an-motion` 协调当帧动作。两者依赖 `:platform:api`。`:task` 与 `:lua` 没有直接依赖该工程。`:mcp` 通过 `:platform:api` 接入服务端事件。详见[模块分工](module-layout-r0.md)和[MCP / Lua 注册](mcp-lua-packages.md)。
- 实现包与契约按能力域对应。例如 `mcbot.platform.api.entity` 对应 `mcbot.forge.entity`。加载器工程已在 `platform/forge` 下，Java 包名无需再加 `platform`。

## Forge 装配

`ForgePlatformEvents` 安装 Storage 和 `ForgePlatformContext`，并通过 `AgentServerBootstrap` 等入口接入产品生命周期。`ForgeConsoleRuntime` 装配进程内工具，按配置另启 `WorldMcpLoopback`。MCP HTTP 实现在 `:mcp`，注册与授权见 [MCP / Lua 接入](mcp-lua-packages.md)。

绑定操控体后，`ForgeAnirufSession` 先处理到期回调，再让当前 `AnirufTickDriver` 向 `AnirufTickSink` 写入移动输入、活动请求和脉冲动作。`ForgeAnirufSessionTickCommit` 处理输入、提交脉冲并推进活动。详见[会话与原生操作](aniruf.md)。

Hook 和 Behavior 可以同 tick 发布任务。`task` 管理运行资格与资源互斥，`an-motion` 协调当帧动作。平台只处理收到的输入和原生执行。装配平台会话不会自动启用这些玩法来源，接线进度见[任务调度](task-scheduling.md)。

## 构建和运行

在仓库根目录使用 Java 17。

```sh
./gradlew :platform:forge:build
./gradlew :platform:forge:runClient
```

根工程的 `build` 和 `runClient` 也可用于 Forge。安装包输出到 `platform/forge/build/libs/`。当前 [Forge 构建](../platform/forge/build.gradle.kts) 通过 `bundledSourcePaths` 合并选定工程已编译的输出与 `META-INF` 贡献清单。各工程独立编译，禁止通过 `srcDirs` 将玩法源码并入加载器。

这是当前的合包方式。长期目标是各加载器按自己的依赖图、映射和元数据独立出包。构建上的合包不改变源码依赖方向。
