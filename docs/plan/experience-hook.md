# Experience 与 Hook 恢复派工入口

本轮只交付计划。实现获批后，首批仅派 **S00、E01–E04、H01–H05** 共十张卡。用模块内测试演示按主题查临边建议和低氧时生成一次只读信号。两例完成立即停工，向用户提交下方架构审核清单。**S01–S19、E05–E22、H06–H51 全部冻结**，等待用户明确批准具体下一步。通过测试、提交代码、合并分支或审核未回复都不解除冻结。

| 从哪里读 | 交给谁 |
| --- | --- |
| [共享卡 S00–S19](experience-hook-shared.md) · [调度复核](hook-motion-review.md) | 负责构建、跨模块接线或验收的单卡实现者 |
| [经验契约](experience/README.md) · [E01–E22](experience/tasks.md) | 内容、目录、候选、笔记及局部适配负责人 |
| [Hook 契约](hook/README.md) · [H01–08](hook/tasks.md) · [H09–33](hook/signals.md) · [H34–51](hook/extensions.md) | 运行时、各事实判定和扩展负责人 |

## 首批仅做内部样板

主会话只读勘察、分派和合并验收。**先确认实现范围**，并行前把准备并行的卡号、路径和互不冲突的原因交给用户确认。计划盘点时的同意不延伸到实现。先核当前分支与基线，相邻接口如有变化先更新任务单。逐卡派直属 `composer-2.5`，只读追踪用 `composer-2.5-fast`。分支与工作树从包含全部直接依赖的已验收提交创建。

| 波次 | 同波可独立执行的任务 | 进入下一步的证据 |
| --- | --- | --- |
| 0 | S00 单人 | 只在 settings 和两个模块构建文件启用独立工程，不动 Forge |
| 1 | E01、E02、H01、H04 | 实体、静态资源、基类、状态取样路径互斥。合并各自前置即可放行，无需整波等齐 |
| 2 | E03 等 E01。H02 和 H03 等 H01 | 加载器隔离，调度与低氧状态机各自测试通过 |
| 3 | E04 等 E02、E03。H05 等 H02、H03、H04 | 查得指定正文且坏篇隔离。低氧 60/300 只发一次，120 复位，再低发第二次，重绑无残留 |
## 架构审核清单

**到此停止。** E04 或 H05 先完成的一路就地停工，不得领取后续卡。两路完成后由主会话汇总已有证据提交给用户，逐项标记通过、未通过或未验，并列出对应提交、文件和测试名。以下是审核模板，尚无实现结论。

| 检查项 | 必交证据 |
| --- | --- |
| 目录 | 列出实际改动树。共享仅 `settings.gradle` 与两模块 `build.gradle`。经验仅 `catalog/` 及单项清单与 `edge_movement.md`。Hook 仅 `breath/LowAirHook`、配套参数常量、必要 `runtime/` 与 H01 异常。测试同包，未搭后续空目录。 |
| 继承 | 列出具体参数和结果到 `AnirufParam`、`AnirufResult` 的继承关系，核对 `LowAirHook extends AbstractHook<LowAirParam>`，DTO 无判断逻辑。 |
| 调用链 | 画出测试到 `ExperienceCatalog.load/read` 的路径，以及受控 tick 到 `HookRuntime → StatusSampler → AnirufQueryQueue / StatusQuery`、完成后 `HookDispatcher → LowAirHook → latest()` 的路径。标出谁推进测试队列。无 Hook 互调、模块互依或游戏动作。 |
| 注册 | 只列 `topics.txt` 中的 `edge_movement` 和 HookRuntime 内唯一的 `low_air`。用提交文件清单核实无 Forge 接线、事件订阅、工具贡献、Lua 或 Agent 入口。 |
| 状态生命周期 | 说明目录快照与返回副本隔离、采样和超时、低氧进入和复位、同 UUID 重绑时清旧请求、解绑与重复关闭。核对借用队列仍可服务其他查询。 |
| 测试证据 | 分别提供 `mod/` 下 `./gradlew ... |

本批只运行两模块内部测试。禁止 Forge 构建、打包、启动客户端、外部模块测试、写存档或开放运行入口。未通过项如实列出，不以扩展功能代替审核。下一步由用户明确指定。

## 冻结的后续批次

下面是候选并行组，箭头表示先后。每卡依赖行列代码前置，表中共享前置和确认门同样必须满足。不存在从一行到下一行的默认授权。

| 目标 | 顺序和可并行组 |
| --- | --- |
| 完整主题与候选 | E05–E10 并行 → E11 → E13、E14。获批后 E12 可独立做。三者汇合 E15。S13、S14 分开处理实际来源和模型消费 |
| 持久化 | E16 → E17、E18 → E19。真实读、写、迁移分别 S04、S05、S06 |
| 独立运行能力 | H06、H07、H08、H34、H41 可分开。H34 后 H35、H36、H38。H41 后 H42、H50。真实配置 S16，脚本触发 S17 |
| 检测与候选 | H06 后 H09–H31、H33、H44、H48 可按资源分批。H31 → H32。H33 与 H34 → H37。H36–38 → H39。H44 → H45–47。H09、H11–13 → H49 |
| MCP | S02 先行。E20、E21、H40 各等模块依赖，E21 还须已有可信读写边界 S05。真实接线分别 S07、S08、S09 |
| Lua 手动入口 | S03 先行。E22、H43 各等模块依赖，S10 按已批准子集发现。H42 只产脚本引用，不在此注册 |
| Hook 集成 | S11 按来源补证 → H51 按确认批次串行组装 → S12 接线。H07、H08 下游由 S15 分权。动作仅在 S18 后可用 |
| 发布 | S19 只验已接入的批次及其撤销路径。未批准项不要求实现 |

H51 的完整依赖仅用于全量合并，派单时还要补上 S11。部分上线复制该卡，改为 H06、当批已完成子集和上一批提交。S12、S15、S17、S18、S19 同样注明实际选择与已合并前置。凡共用卡里提到可选能力，派单时**删掉未选项**，不得为补齐全量依赖自行放开权限。S01 虽然只依赖 E04、H05，仍须先通过用户审核并获准接线。

## 路径锁与交接

- S00 仅持有 settings 和两个模块的构建文件。Forge 构建仅归解冻后的 S01，后续 S02、S03、S18 按需串行追加依赖。所有写 `ForgePlatformContext`、`ForgePlatformEvents`、`ForgeConsoleRuntime`、贡献清单、同一测试或同一平台端口的卡按最新提交串行。S11 只写事实端口和映射，S12 才能启用。
- E02 的清单和首篇断言由 E11 后续接管。H05 的 HookRuntime 及测试只允许 H51 后续接管。H34 不写 mcp、lua 子包。H40 独占 Hook 贡献文件的 MCP 条目，S09 只核对和绑定。S10 如需添加 Lua 行，按共享卡移交给同一持有人串行处理。经验贡献文件只由相应共享卡串行更新。
- 同一波先列每张卡真实文件路径，出现交集就串行。禁止在主工作区轮换分支。每张并行卡单独执行 `git worktree add -b <独占分支> <绝对目录> <已验收提交>`。主会话检查报告、`git diff --stat` 和提交范围后逐个合入目标分支，依赖卡从合并结果派。收尾确认干净后移除临时工作树。禁止在临时树启动开发客户端。
- 接口缺失或越过授权时仅停对应卡，记录最小缺口及依赖方。未取得真实验证证据须标明“未验”，禁止用占位成功或待办替代。

## 可复制单卡模板

按仓库[固定头](../../../.cursor/skills/mod-work-handoff-snippet.md)。替换尖括号，粘入**一张**卡及其通用规则，注明对应测试与共享前置。下面用 H04 展示完整派单写法，目录与版本必须换成实际已建工作树和提交。保留模块内测试限制和停工要求。

```text
Read first (repo 根相对路径，缺一不可):
- docs/module-structure.md                      （A/B 目录、domain/enum/constant/mcp 权威全文）
- .cursor/skills/mcbot-mod-architecture/SKILL.md   （链到 .agents 权威正文）
- .cursor/skills/mcbot-mod/SKILL.md

可选文档（按 Scope 点名）:
- docs/task-scheduling.md
- docs/module-layout-r0.md
- <A>/README.md

Task work / composer-2.5 / H04
Full Repository Path <H04 独立工作树绝对路径>
Branch <H04 独占分支>，基线 <S00 已合入的短哈希>
另读 AGENTS.md、.cursor/skills/webot-dev/SKILL.md、docs/plan/hook/{README,tasks}.md。
Goal 只实现 H04，最多一条状态查询在途，换绑取消且不会读到上一绑定的数据。
Scope 仅 an-hook/src/main/java/mcbot/aniruf/hook/runtime/StatusSampler.java 和同目录
constant/StatusSamplingLimits.java，测试只写 an-hook/src/test/java/mcbot/aniruf/hook/runtime/StatusSamplerTest.java。
Constraints 先 cd 指定工作树。按 H04 的 poll/reset 契约和 README 频率、超时、样本水位实现。
借用 AnirufQueryQueue，不阻塞，不调用队列 tick，不注册 Hook，不改其他包，不转派，不启动 dev。
Acceptance 在 mod/ 只执行 ./gradlew :an-hook:test，在根执行 git diff --check。
复核本卡测试实际执行，按架构审核清单附命令、用例名、执行及失败数、报告路径。报告同帧重复、拒绝退避、超时、迟到、旧样本和取消后其他请求继续完成。
Git 只提交本卡，每个完整任务必须 git commit。报告 git rev-parse --short HEAD、标题、路径、测试和未验项。
不得 push、切换分支、合并或删除工作树。提交本卡证据后停止，不接 Forge、不打包、不自行推进下一卡。
```
