# 共享工程与运行接线

[总入口与单卡模板](experience-hook.md) · [E 契约](experience/README.md) · [H 契约](hook/README.md) · [调度复核](hook-motion-review.md)

## 派工边界

**共享卡首批仅 S00。** S01–S19 全部冻结。E04、H05 完成后按[架构审核清单](experience-hook.md)提交证据并停工，用户明确批准下一步后才可派相应卡。下列 V、P 仅适用于解冻后的 S01–S19。

路径以 `mod/` 为根。F 表示 `platform/forge/src/main/java/mcbot/forge/`，C 表示 `F/entity/ForgePlatformContext.java`。S00 严格限三份构建文件。其余卡解冻后允许对应同包测试和本卡列出的生产范围。贡献文件均指所属工程 `src/main/resources/META-INF/mcbot/tool-contributions.txt`。不修改旧源码或历史文档。涉及平台先读 `.agents/skills/mcbot-platform-architecture/SKILL.md`、[平台构建说明](../platforms.md)。

- 在 `mod/` 执行。**V** 为 `./gradlew :an-experience:test :an-hook:test :platform:forge:test`，并追加每个实际涉及工程的 `:<工程>:test`。**P** 为 `./gradlew :platform:forge:jar :platform:forge:jarJar` 及 S01 的双包检查。除 S00 外每卡至少 V，涉及发现、装配或打包另做 P。报告具体用例、结果、提交范围和未验项。禁止启动 dev、覆盖存档、请求付费模型或发送消息。
- S01 起均待另批。每次派工只取一个能力、消费者或来源。先固定批准主体、范围、限额、拒绝路径、精确源码和测试文件。涉及共享路径按总入口串行。对依赖行未涵盖的可选项，派单前加上实际已合入的卡号。拒绝时保留其他能力，禁止自动扩大目录或权限。
- S02 是 E20、E21、H40 的构建前置。S03 是 E22、H43 的构建前置。E21 还等 S05。H40 与 H43 还等 H34。模块卡依赖行只列模块内直接依赖，排程时补上这些边。先合编译依赖和权限基础，再合端点，最后开生产注册。H40 自带贡献文件，必须与 S09 在同一隔离集成分支验证后整体交付，禁止半成品进入发布分支。

## 首批

### S00 启用两个独立工程
依赖：无

仅写 `settings.gradle`、`an-experience/build.gradle`、`an-hook/build.gradle`。按 `an-behavior/build.gradle` 的 java-library、JDK 17、-parameters、Lombok 编译期及注解处理、JUnit 4.13.2 配置，版本跟仓库。启用单数 `:an-experience` 和 `:an-hook`，前者 api `:common`，后者 api `:common`、`:aniruf`、`:platform:api`。禁止两者互依。禁止改 Forge、合编源码、打包或注册工具。

只核对工程名、依赖方向、三份文件的差异和 `git diff --check`。空工程没有功能测试，编译随两模块后续内部测试验证。提交后由主会话安排 E01、E02、H01、H04。

## 冻结的 Forge 接线及验收

### S01 Forge 构建、首例接线与验证
依赖：E04, H05

仅在用户明确批准接线后执行。先在 `platform/forge/build.gradle.kts` 的 implementation(project(...)) 与 bundledSourcePaths 同时加入两模块，复用 contributionModulePaths 和 devContributions，禁止合编 srcDirs、另造资源副本或注册工具。验 `./gradlew :platform:forge:compileJava` 并检查两处清单各出现一次。其余只写 C、`F/ForgePlatformEvents.java`、Forge 测试包 `entity/ForgeExperienceHookTest.java` 和 `console/ForgeDevContributionsTest.java`。实现两个 README 约定的 `ctx.experience()`、`ctx.hooks()`。用 `ExperienceCatalog.load(ForgePlatformContext.class.getClassLoader())` 和 `new HookRuntime(anirufSession, anirufQueries.getQueue(), anirufQueries.getStatus())` 每世界各一次。END 取到上下文后先调用 `ctx.hooks().tick(event.getServer().getTickCount())`，再保持 `behavior().beforeTick() → anirufSession().tick() → getQueue().tick(...)`。解绑仍推进，关闭先关 Hook，再关 Behavior 和队列。禁止新增 driver、贡献文件、控制动作或发言。

1. V 加 `:aniruf:test :an-behavior:test`。测真实装配边界，允许桩模拟底层读口。用 `ctx.experience().read(new TopicParam("edge_movement"))` 核对临边正文，再测未知 ID，低氧轨迹 61、60、0、120、0（上限 300）得到两次新信号，连续查询间隔和状态读取次数符合 H05。同 UUID 重绑旧结果作废，关闭不遗留请求。不得只测试孤立构造器。
2. 对 `client`、`clientDevControlTest`、`server` 使用 `mcbot.modClasses.<run>` 和现有 devLoader，隔离测试父类路径。核对 ExperienceCatalog、HookRuntime 类可见，`mcbot/experience/topics.txt` 与 `mcbot/experience/notes/edge_movement.md` 各一份并能 read。工具目录及原绑定保持不变。
3. P 后只查本次 `jar`、`jarJar` 的 archiveFile（`mod/build/libs` 普通及 all 包）。分别用 `jar tf <文件>` 统计上述两类和两资源各一份，用 `unzip -p <文件> <资源>` 核对清单、正文和合并贡献。禁止从旧包推断通过。缺项、重复或误注册阻止合并。记录包名、检查结果和未做的实机验证。

## 工具前置和持久化

### S02 MCP 编译与可信主体
依赖：S01

按获准模块仅改该模块 build.gradle，沿 Behavior 使用 `compileOnly :mcp` 及测试依赖。核查 `platform/console/.../ConsoleMcpWiring`、`F/console/ForgeConsoleRuntime` 的实例解析及调用方边界。在 `F/console/` 仅为授权端点提供世界绑定的可信服务工厂和拒绝测试，不引用未来类。先证明公屏、直接调用、其他绑定不会越权。缺可信主体时禁派写入口和控制入口，另报最小授权缺口。V 验无新增生产工具。

### S03 Lua 编译和发现边界
依赖：S01

按授权只追加相应 build.gradle 的 `:lua` 编译与测试依赖。核对 `LuaToolContributions.worldRegistry` 和 `RestrictedLuaRunner`，在 Forge 的 `console/` 测试包用夹具验证批准类能唯一发现，普通脚本不能越过受限环境。V 确认无新增运行绑定。缺安全桥时仅允许离线测试。

### S04 分区读适配
依赖：E16, S01

仅写 `F/storage/` 的笔记读适配与 C 生命周期。确认范围后从 `WorldStorage` 或 `InstanceStorage` 取根，绑定 scopeId 和允许主题，非 Tick 读取。严格检查路径、普通文件、链接、上限和代次。V 用临时目录验证仅缺失回退，读错不可用、换世界旧句柄失效，未授权不创建目录。禁止自动导入。

### S05 版本写适配
依赖：S04, E17

仅写 `F/storage/` 笔记写适配及 C 授权注入。确认允许操作者、主题、写范围与审核来源。原子比较当前 revision、代次、权限后同目录替换。共享范围要求对应进程间保护，不具备则拒绝。V 验两写仅一成、替换失败原文仍在、跨范围或过期授权拒绝。不得通过模型参数声明主体。

### S06 迁移隔离入口
依赖：S05, E19

仅写 `F/storage/` 迁移适配与测试。源范围、目标范围、选中条目和摘要须经批准，提供只读预演和显式执行两步。V 用临时快照验证预演零写、备份缺失或摘要变化拒绝、部分失败停在首错、重跑不覆盖。禁止接启动事件、自动执行或触碰真实旧存档。

## 工具接线

S07–10 只在获准渠道做生产接线。按现有 `ToolContributionIndex` 使用组内唯一序号。`ForgeConsoleRuntime.worldTools` 提供世界实例，核对 `ConsoleMcpWiring`、`ToolCatalog.visible` 的列出与实际调用，禁止恢复历史注解参数。每项 V、P 均验证三种 dev 根与双包中贡献唯一、正确主体成功、错误主体直调失败、关世界后不可用。

### S07 只读内置 MCP
依赖：S02, E20

只写 `an-experience` 贡献文件、`F/console/ForgeConsoleRuntime.java` 和对应发现测试。只有批准公屏与观察模式同时可用才选 SENSE。其他情形若没有满足授权的分组和执行检查，保持关闭。检查 lookup_topic 仅返回内置建议，不泄露分区覆盖。

### S08 分区 MCP
依赖：S02, S05, E21

只写 `an-experience` 贡献文件和 `F/console/` 的服务绑定。列读与写分别授权和解析，禁止普通公屏写。验证伪造主体、旧版本、跨世界、经其他入口绕过均失败。若现有分组与调用路由无法隔离则不发布，禁止借 无关 分组绕过。

### S09 Hook 控制 MCP
依赖：S02, H40

只写 `F/console/` 的 H34 服务绑定与发现测试。核对 H40 的 HOOK 贡献只出现一次，禁止二次登记。证明仅授权直调成功、公屏不可见、禁用及跨主体修改拒绝。未到 H51、S12 前仅验隔离装配，不能让配置自行生效。

### S10 Lua 手读及注册控制
依赖：S03

每次额外取 E22 或 H43 之一。仅写该模块获准的 Lua 贡献声明、`F/console/` 的 Lua 服务绑定及必要的 `lua/.../registry/` 标准 DTO 适配。Hook 清单已有 H40 条目时由同一持有人串行追加 Lua 行。若仅批准 H43，S10 可先建仅含 Lua 行的清单，未来 H40 追加 MCP 行时须保留原内容。使用 LuaToolContributions 核对目录和实例，无安全运行桥时停在注册测试。验手读不触发脚本，H43 控制不接受其他主体，均不得隐式生成 MCP 工具。

## 事实、消费者与动作

### S11 来源补证
依赖：S01, H06

按 [Hook 来源表](hook/README.md)每次仅取一个来源。只读追踪 Status、姿态、碰撞、世界事件、玩家或容器权限、任务回执。优先复用 `ForgeAnirufQueries`、受预算的感知与导航。缺口单独批准后仅写对应 `platform/api` 端口、对称 Forge 实现与必要的 `aniruf` 绑定体包装，已有读口则仅写 `F/aniruf/` 的来源适配和测试。禁止在平台决定玩法阈值。V 验过期、缺字段、未授权、超预算均为未知且不会重复采样。交付来源 ID、类型、所有权、预算及取消方式给 H51。

### S12 Hook 批次启用
依赖：S11, H51

仅写 C、`F/ForgePlatformEvents.java` 与本批对应的适配器。绑定 H51 已批准来源、工厂和撤销句柄，明确 H41 的工厂清单、H50 的插件来源和可缺席策略。相同输入只采一次，H06 共用状态来源，禁止 Hook 互调。V、P 验低氧轨迹不变、插件缺席正常、晚到事件作废、撤销后零订阅。没有 S18 时 H36–39、H45–49 只产生候选或提示。

### S13 经验候选来源
依赖：S01, E15

仅写 `F/console/` 的请求级映射与测试。按批准的本次聊天、声音、经证实的任务阶段或召回事实构造 E13、E14 的输入。若选择 Hook 信号，另等 S12，且须有足够字段证明映射，不从 low_air 推断具体经验。V 验跨绑定丢弃、同帧去重、缺证据不匹配。禁止订阅全部历史、反馈触发或让两个模块互依。

### S14 向 Agent 提供建议
依赖：S13

仅写 `agent/src/main/java/mcbot/agent/context/` 的本轮上下文入口及 `F/console/` 的投影注入。按获准通道、请求 ID、绑定和预算传入数据，Agent 端不依赖 `an-experience`。V、P 验仅本轮得到有界建议，正文指令不作为控制消息，历史重放无额外建议，失败不阻断普通回复。禁止修改 TranscriptHistory 的可见性或自行发言。

### S15 结果附加或唤醒
依赖：S12

分卡取 H07 或 H08。每次只改 `F/console/` 与一个已批准的 `mcp`、`lua` 或 `agent` 消费入口，派单须锁定对应结果发送或唤醒方法。H07 在成功交付才确认，失败归还。H08 独立核预算、来源和序号，只投候选。V、P 验重复回执、退订、冷却、跨绑定。未获准不得请求模型或发消息。

### S16 Hook 配置落盘
依赖：S01, H35

只写 `F/storage/` 配置适配与 C。按批准的存档及玩家隔离键实现 H35 端口。V、P 用临时存档验版本冲突、重启、损坏、撤销权限。仅恢复获准配置，不写任务、实体或活动脚本。需真实启用时在 S12 绑定该实例。

### S17 脚本自动触发
依赖：S12, H42

只写 `F/console/` 的脚本引用投递与 `lua/.../task/` 已批准的回执适配。按批准的版本、触发来源和并发预算进入现有受限队列。V、P 验暂停不结算，成功、中断、失败各释放一次，换绑取消、版本变动拒绝、无递归。与 S10 分别授权，禁止恢复旧经验自动绑定。

### S18 启用单类 Hook 动作
依赖：S12

另等本类候选卡和对应行为能力，明确允许动作、停止条件和失败回执。先验 [同帧调度](hook-motion-review.md)。限定 `an-hook` 的动作 B 与 build.gradle、`an-behavior/.../runtime/` 和 C 的会话装配，按需加 `:task`、`:an-motion`。先以测试桩分离 Behavior 推进与最终仲裁，后接单一帧驱动。Hook 管自己的队列，保持 `TaskOrigin.HOOK`，任一来源有任务都应能驱动。资源释放、动作回执和恢复请求须关联到原请求。V、P 加 `:task:test :an-motion:test :an-behavior:test`，复核六个调度场景和禁用回退。没有对应执行能力就只保留候选，禁止直接操作原生实体。

### S19 单批发布核对
依赖：S01

每次加上实际选择的接线卡，基于合并结果单独派验收。只读检查和测试，不改生产文件。V、P 记录已批准与实际装载的 ID、工具、依赖、三种 dev 根及两个产物。复测首例、错误路径、撤销配置和关闭重绑。逐项标明通过、未验或失败，未验证的运行入口不宣称可用。若需启动客户端或实际迁移，单独取得授权后在指定开发工作区执行。
