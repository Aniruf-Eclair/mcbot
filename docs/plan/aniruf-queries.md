# 伙伴查询、感知与导航实施计划

以 `main-refactor` 的 `e088f507` 为起点。P1 至 P4 已完成，文末记录离线验收结果。实际模块和接线以 [Gradle 工程清单](../../settings.gradle)和生产调用链为准。

目标是让调用方同时询问伙伴自身状态、周围有什么、从哪里可以过去。第一版交付只读 Java 查询。感知描述观察结果，导航返回可达范围和路线。两者均不转头、不移动、不触发交互。

## P1　先验收 Aniruf 和共享队列

### 自身能力与通用端口

各模块通过 [平台契约](../platform-development.md)读取现场。只有涉及[当前绑定伙伴](../aniruf.md)的组合逻辑放入 `aniruf`。读伙伴使用 `AnirufRef` 和 `EntityRead`，`PlayerRead` 留给其他玩家。

| Aniruf 能力 | 封装内容 | 其他模块可直接使用 |
| --- | --- | --- |
| `status`、`posture` | 自身生理状态、位置、速度、姿态、效果、精确身体尺寸 | `EntityRead`、`EntityDetailRead` 查询实体，含装备和掉落物 |
| `collision` | 按自身体积、姿态和实体上下文查净空及脚下支撑 | `WorldCollisionRead` 查任意形状、碰撞和支撑 |
| `reach`、`vision` | 从伙伴眼位查询准心、目标可见面和给定距离内的触及情况 | `VisionRead`、`WorldRaycastRead` 查询指定观察点或任意射线 |
| 无需额外包装 | 复用已有背包、主副手和装备能力 | `BlockRead`、`WorldTerrainRead`、`WorldEntitiesRead` 和实体聚群算法 |

### 查询契约与线程

- 在 `aniruf/query` 定义统一的类型化查询契约。所有新增玩法查询的 `*Param extends AnirufParam`、`*Result extends AnirufResult`，用泛型约束输入与输出。沿用 [A/B 约定](../module-structure.md)，各 B 的 `domain` 用 Lombok 数据类，校验和算法放在外部，枚举和常量各归其位。禁止用散字段、无类型 Map、协议 JSON 或原生 MC 对象跨模块传递业务数据。
- 复用 [task](../task-scheduling.md) 的队列与生命周期。每会话只有一条 `TaskOrigin.QUERY` 通路，明确使用 `TaskSchedulingPolicy.PARALLEL` 和空资源集合。基线的 `SessionTaskCoordinator` 统一使用 `BY_RESOURCE`，接入时须消除重复查询队列，保持 Hook 与 Behavior 的调度规则。组合查询直接调用内部采样或计算能力，禁止嵌套入队后等待。
- 服务端线程按 tick 预算采集。相同绑定、维度、tick 和采样参数复用一次读取，大范围采集分批推进，记录采样时点。轻量查询就地完成，重计算只接收脱离现场的快照，交给有界工作线程池。服务端不等待工作线程，工作线程不回读现场。查询不占用动作槽，不替换会话 driver。
- 限制待处理请求和结果保留量。过载、取消、超时均需明确返回并释放资源。结果交付前核对绑定代次、维度和任务轮次。即使 UUID 相同，重绑也让旧请求失效。跨维、解绑和关闭后清除相关缓存，忽略迟到结果，关闭会话时回收工作线程。

**P1 验收**　用可控的慢查询占住一个工作线程，验证另一条轻量查询仍能先完成。相同采样同 tick 只读一次，下一 tick 能读到新值。覆盖满队列、取消、超时、同 UUID 重绑、跨维和关闭，断言无重复完成、无旧结果交付、无动作写入。

## P2、P3　两条平级开发线

P1 验收后分别在独立工作树实现 `an-perception` 和 `an-navigation`。两者各自独立编译，依赖 `:aniruf` 与 `:platform:api`，互不依赖。先统一登记工程，再由各路维护本模块的构建文件、源码与测试。Forge 装配留到 P4。

### 感知

1. **P2 基础观察**　`visible` 返回可见实体、方块、面和距离。`nearby` 返回空间范围内的实体。`block` 检查指定方块。`drop` 查询掉落物类型、数量和位置。先筛空间范围、距离和视角，再按需做遮挡检查和详细读取。
2. **P3 组合观察**　`group` 复用已有实体聚群和运动分析。`environment` 整理脚下、头顶、光照和流体。`scene` 按请求组合子结果，按实体身份和方块位置去重，区分附近存在、实际可见、采样不足和未知。保留[视觉采样](../../platform/api/src/main/java/mcbot/platform/api/entity/vision/VisionRead.java)的精度限制。
3. **验收**　遮挡后的实体仍可出现在附近列表。未加载格不当作空气。只查掉落物时，地形扫描和装备读取次数均为零。组合查询与独立查询在同一快照下结果一致。

### 导航

1. **P2 几何与通行**　`terrain` 按平台限额分批采集地形和真实碰撞形状。`surface` 提取多高度支撑面，`clearance` 按伙伴体积检查净空。`traversal` 生成行走、上下台阶、对角移动、跳上一格和有限下落的通行边。检查移动沿途空间，保留通行方式及受阻原因。
2. **P3 搜索与探索**　`cost` 统一非负代价。`route` 用 A* 搜索单目标，以不高估剩余代价的启发式保持最优性。`reachable` 用一次 Dijkstra 计算范围或多个候选目标。`explore` 用 BFS 分析连通性。复用落脚面和通行边，热路径使用基本类型。直线验证和路线简化沿用相同的碰撞及通行约束。
3. **验收**　覆盖半砖、楼梯、地毯、栅栏、低顶、斜角夹缝、跳落边界与未知区块。小地图上比较 A* 与 Dijkstra 的最优代价，逐段重新验证简化路线。区分已到达、已证实不可达、数据不足和预算耗尽。未知区域不允许通行。

## P4　统一装配和验证

Forge 在会话创建时注入平台读口、共享队列及两路查询服务，绑定变化和关闭时回收。检查两个工程的编译输出都进入 Forge 成品。遵循[平台构建边界](../platforms.md)，禁止合编玩法源码。

- 在仓库根目录使用 JDK 17 运行 `./gradlew :task:test :aniruf:test :an-perception:test :an-navigation:test :platform:api:test :an-motion:test :platform:forge:test :platform:forge:jar`，记录通过、跳过和失败项。游戏实测单独记录。
- 在固定地形和相同查询集下对比独立与并发运行。记录地图规模、重复次数、每 tick 实际采样量、重复读取次数、搜索扩展节点数、耗时中位数及 P95。检查采样与节点数未超过设置的预算，慢任务不会阻止其他查询推进。

本期不恢复旧 Body、注意力、主动凝视、声音、长期记忆、预测、行为执行、挖掘搭建、跑酷或游泳。MCP 与 Lua 入口留待有明确需求时按能力接入。

### P4 验收记录

代码版本 `2995c723`。通过 [`ForgePlatformContext.anirufQueries()`](../../platform/forge/src/main/java/mcbot/forge/entity/ForgePlatformContext.java) 获取会话共享队列、自身查询、感知和导航服务。Forge JAR 已包含感知全部 41 个类和导航全部 31 个类。

JDK 17 离线测试共 199 项，197 项通过，0 项失败。`AnirufDevWorldControlTest` 的 2 项测试分别需要开发世界和已有实测结果，本次均跳过。未启动游戏。

[ForgeAnirufQueriesTest](../../platform/forge/src/test/java/mcbot/forge/aniruf/ForgeAnirufQueriesTest.java) 在 7×7 平地上查询，含外圈共采样 891 格。预热 5 轮后计时 20 轮。两种方式下 A*、Dijkstra、BFS 分别扩展 3、49、49 个节点。

| 每批三项查询 | 采样 tick 数 | 地形与形状各读取次数 | 每类跨查询重复读取次数 | 整批耗时中位数 | P95 |
| --- | ---: | ---: | ---: | ---: | ---: |
| 顺序 | 24 | 2,673 | 1,782 | 2.710 ms | 5.808 ms |
| 并发 | 8 | 891 | 0 | 1.232 ms | 2.744 ms |

并发采样的前 7 个 tick 每种读口各读 121 格，最后一个 tick 各读 44 格。同一 tick 内无重复读取，采样和搜索均未超预算。计时使用模拟平台和模拟 tick，包含结果轮询开销，游戏内帧耗时尚未实测。
