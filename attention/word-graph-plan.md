# Attention 词图实施计划

词图记录玩法模块显式声明的有向标签路径。第一期交付标签与路径声明、可增删和双向查询的图、Forge 启动装配，以及同一 Minecraft 实例跨存档复用的私有持久化。路径允许只到概念前缀，例如“挖矿 → 工具”，路径节点无需有观测载荷。

## 标签与声明

在 `common/information` 的 `mcbot.common.information` 添加 `InfoPathProvider` 和标签标识映射。`domain/` 定义标签标识及声明实体，实体包含来源、来源内稳定的路径 ID 和有序标签列表。现有 `MethodTag`、`ParamTag` 分别映射到稳定的 `method:*`、`param:*` 标识，标识采用枚举标识的固定写法，与展示语言和枚举序号无关。玩法模块可在自己的命名空间声明额外的概念标签，保留中英文展示名所需的映射。各提供方只管理自己的声明，新增玩法标签无需扩展公共枚举。

现有 [InfoRelations](../common/src/main/java/mcbot/common/information/InfoRelations.java) 通过 [`@InfoMethod.relations`](../common/src/main/java/mcbot/common/information/annotation/InfoMethod.java) 绑定方法签名和结果字段路径，在实际调用完成后用条件核实确定性关系。词图接收独立的显式声明，没有方法签名、参数对象、反射扫描或调用条件，也不使用现有 `RelationKind`。方法和字段标签提供词汇，注解中的标签排列不会自动生成路径。

首批内置声明由掌握语义的模块在自身 `information/` 提供。

| 维护方 | 路径 | 依据 |
| --- | --- | --- |
| `aniruf/information` 下的 `AnirufWordPaths` | `aniruf:mining → aniruf:digging_tool`，另声明 `aniruf:digging_tool → method:equipment` | [AnirufMainHandQueries](../aniruf/src/main/java/mcbot/aniruf/mainhand/AnirufMainHandQueries.java) 的 `isLikelyDiggingTool` 属于装备语义。前缀表明挖矿可关联工具，适用镐种、装备事实和采掘条件由已有能力判断。 |
| `an-behavior/information` 下的 `BehaviorWordPaths` | `method:movement → param:destination → param:position` | [BehaviorRuntime](../an-behavior/src/main/java/mcbot/aniruf/behavior/runtime/BehaviorRuntime.java) 的 `moveTo` 标注了移动意图，[MoveToParam](../an-behavior/src/main/java/mcbot/aniruf/behavior/move/domain/MoveToParam.java) 的坐标带有目标位置标签。声明到位置的概念层级。 |

## 图与查询

- 在 `attention/algorithm` 的 `mcbot.attention.algorithm` 实现 `WordGraph`。图按完整标签标识索引，每个标识只有一个节点。每对有序端点共用一条边，入边和出边索引引用同一条边。每条声明保有 `(来源, 路径 ID)` 和完整的节点顺序，边反向引用所有使用它的路径。两个来源可以各自声明同一条路径。
- 查询支持按 ID 读取原声明、查直接前驱和后继、按有序前缀或后缀查询声明。候选来自路径索引，按声明中的连续有序标签验证匹配，并返回原声明的 ID 和来源。`挖矿 → 工具` 和 `工具 → 装备` 都可查询。两者在图上相邻时，`挖矿 → 工具 → 装备` 仍需第三条显式声明才会作为完整路径返回。
- 添加时校验命名空间、标签、路径 ID 和有序标签列表。同键同内容重复提交幂等，同键内容冲突时拒绝。内部删除以来源和路径 ID 为单位，移除对应的边引用。只有最后一条路径删除后才移除共享边，孤立且没有其它引用的节点随后清理。先完整验证候选状态，再一次发布，避免读到部分增删。
- 拒绝同一条路径中的重复节点和超长路径。不同声明可以共同形成环，例如分别声明 `A → B` 和 `B → A`。本期查询以存量边或有限的声明序列为边界。未来若增加跨边遍历，按访问状态去重并限制深度和访问量。
- 保留稳定节点标识、边端点标识和完整路径键，供未来按节点、边或路径关联权重与信息。本期查询返回拓扑和声明，信息载荷可空。`AttentionFocus`、空闲视角、回执补充、排序、裁剪、唤醒和视觉数据继续使用已有入口。

## INSTANCE 私有存储与生命周期

在 `attention/algorithm` 放置 `WordGraphStore`，负责将有版本的声明快照编解码为 UTF-8 JSON，底层访问由 `workspace` 提供。Forge 使用 `WorkspaceOptions` 注册 `MountSpec("/attention", WorkspaceScope.INSTANCE, "attention", "attention", Map.of())`，从 `WorkspaceSession.openCurrent(options)` 取得 `moduleFiles("attention")`。物理目录是 `<实例根>/mcbot-workspace/attention/`。[`MountTable`](../workspace/src/main/java/mcbot/workspace/mount/MountTable.java) 只为 `OVERLAY` 创建 `/world` 和 `/instance` 路由别名，并在只具世界根的会话移除 `INSTANCE` 路由。对此挂载只使用 `/attention`；缺少实例层时报告不可持久化。

| 文件 | 写入时机及内容 |
| --- | --- |
| `builtin-paths.json` | 启动时从代码提供方生成可读快照，首启即有具体路径。内容变化时由宿主刷新。启动图以代码声明为准，快照不充当可编辑配置。 |
| `custom-paths.json` | 保留可信 Java 调用添加的声明，按来源和路径 ID 删除。只有显式动态增删才写入。内置声明的维护入口是玩法模块的提供方。 |

文件内容仅包含版本、来源、路径 ID 和有序概念标签 ID。读取动态声明时校验 ID 属于公共或已注册的玩法词汇。实体 UUID、坐标、维度、方块实例、实时观测和任意载荷均无存档字段。图的节点和邻接索引从声明重建。命名空间、路径 ID 长度、路径数、路径长度和文件字节数设上限，保存采用稳定顺序。

持久层经 `PrivateWorkspaceFiles` 有界读取并校验 UTF-8、版本及全部声明，用 `WorkspaceFiles.write(WriteParam)` 提交完整快照。[DiskFileSystem.write](../workspace/src/main/java/mcbot/workspace/filesystem/DiskFileSystem.java) 已实现临时文件写入、强制刷盘和原子替换。缺文件按空动态清单处理，其他读错、格式损坏、未知版本或声明冲突保留原文件，记录诊断，并以可查询的内置图运行，禁止该会话覆盖动态文件。写入失败保留已发布的上一个图和上一次成功的快照。内置快照是派生文件，可以从有效的提供方声明重建。

生产入口沿 [`ForgePlatformEvents.onServerStarted`](../platform/forge/src/main/java/mcbot/forge/ForgePlatformEvents.java) 安装 `Storage` 后创建 [`ForgePlatformContext`](../platform/forge/src/main/java/mcbot/forge/entity/ForgePlatformContext.java) 的顺序接入。Forge 显式传入两个玩法提供方并持有该服务及其 Workspace 会话。首次加载只在启动阶段发生，服务端 tick、空闲采样和绑定变更只可读内存快照。动态写经单一串行的非 tick 写入入口，落盘成功后才发布新快照。停服或换服沿上下文既有停止入口幂等地撤销读写并关闭句柄与会话，新上下文加载前旧写入入口已关闭。`WorkspaceSession.openCurrent` 的 `Storage.Binding` 也会令旧句柄失效。同实例换世界重新使用同一个实例目录，不同实例分别使用自己的根目录。

[`AgentWorkspace.openCurrent`](../agent-integration/src/main/java/mcbot/agent/integration/workspace/AgentWorkspace.java) 另有 Agent 生命周期及挂载选项。词图的宿主独立于它，模型和 Lua 仍只接入 [`WorkspaceBindings`](../agent-integration/src/main/java/mcbot/agent/integration/workspace/WorkspaceBindings.java) 的 `MODEL`、`LUA` 授权句柄。空授权的 `attention` 挂载仅接受模块持有者访问。Java 图接口和工作区句柄均留在内部。

## 工程依赖与接入范围

`common/information` 只定义公共声明。`:aniruf` 和 `:an-behavior` 已依赖 `:common`，继续各自维护 `information/` 中的种子路径。`:attention` 已依赖 `:common`，新增 `implementation project(':workspace')` 供存储适配使用，图核心只依赖公共声明。`:workspace` 现有生产依赖为 `:platform:storage` 和 MCP/Lua 的编译期适配，未引用 Attention。Forge 已装配并打包这些模块，直接把提供方交给图宿主，沿用现有工程清单和打包路径。无新增玩法到 Forge 的反向依赖、服务发现资源或工具注册表项。

## 实现验收

- **公共声明与种子。** 验证稳定标签标识、不同命名空间中的同名概念、原有枚举映射和两个玩法提供方。直接正向查到挖矿的工具标签，反向查到工具的挖矿来源。`InfoRelationsTest` 继续覆盖原有声明与调用语义。
- **图。** 验证路径的正向前缀、反向后缀、同标签只占一个节点，以及多路径及多来源共享边。删去一个来源后其它声明和共享边仍可查，最后一个引用删除后边被清理。覆盖无载荷、重复添加、键冲突、跨声明循环及无法命中未声明拼接路径。
- **持久化。** 用临时 `StorageRoots` 打开真实 `WorkspaceSession`，检查首次启动写出内置快照。加、删动态路径后重开并核对查询。同实例用两个世界根复用，另一实例隔离。世界目录中同名文件不能被读为回退，`openWorld` 不提供图的持久化挂载。测试旧句柄撤销、`MODEL` 和 `LUA` 拒绝列举和直查挂载、损坏或未知版本保留原始文件、失败写入保留上次状态，并检查序列化仅含声明字段。
- **Forge。** 用装配测试确认生产入口安装两个提供方、重复启动只保留一套句柄、停服/换服关闭旧宿主。核对 tick 和采样路径没有新增磁盘操作。运行既有 Attention 和 Forge 空闲视角测试，保持原有行为。

实现后从 `mod/` 运行 `./gradlew :common:test :aniruf:test :an-behavior:test :workspace:test :attention:test :platform:forge:test`。计划提交阶段只做静态核对。
