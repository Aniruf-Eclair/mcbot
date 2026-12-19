# 经验恢复任务卡

[固定契约及确认门](README.md)（主题和样本表见 git 历史）

每份任务单只派一张卡。首批 E01–E04 只做 `catalog` 和 `edge_movement` 内部样板，完成立即停工。E05–E22 与 S01–S19 均冻结，等用户明确批准。后续卡的依赖只表达代码先后，派工前逐项核对 README 的确认门。所有名字均为提案。禁止 E 卡写共享 Gradle、Forge、注册清单、其他模块和真实存档。

## 路径和检查约定

- 相对 `an-experience/src/`，J = `main/java/mcbot/aniruf/experience/`，T = `test/java/mcbot/aniruf/experience/`，R = `main/resources/mcbot/experience/`。Java 类名均隐含 `.java`。每卡除明列文件外只允许写对应的 `T/<B>/<检查名>Test.java`。B 为该卡 J 下第一级包，资源卡统一取 catalog。花括号表示列举。新增 DTO 均放所属 B 的 domain，参数与结果按 README 继承，枚举单独进 enums。
- `验 X` 表示在 `mod/` 执行 `./gradlew :an-experience:test --tests "*XTest"`，把 X 换成指定检查名。`全验` 表示 `./gradlew :an-experience:test`。每卡均须命中测试、断言正反例通过、`git diff --check` 无误，最后按总控模板提交并报路径、命令、结果和短哈希。检查名就是测试类名去掉 Test。
- E05–10 仅写原主题表（git 历史 `experience/inventory.md`）末列含本卡的四个 `R/notes/<topic>.md` 和独立测试。按第三列重写中文，每篇 1–3 句，有条件与复核依据。遵守 E03 大小编码规则。测试按固定四个资源逐篇校验，拒绝空文、旧工具名、脚本和强制发言标签。不得读写生产清单或要求其他批已存在。E11 前合并分支可有未列入的新增资源。
- E12 以后独占某 B 时可在声明范围内增加该 B 的 `constant/` 常量文件。外部权限、读写与事件均用显式注入桩验证，不在卡内偷接运行入口。

## 第一批

### E01 固定查询实体
依赖：S00

写 `J/catalog/domain/{TopicParam,TopicResult}`、`J/catalog/enums/TopicStatus`。实现 README 规定的类型、字段顺序和构造器。验 TopicContract，断言继承、无参实例、全参值与四种枚举，缺省 text 和 timestamp 保持 null。禁止加工具或业务方法。

### E02 首篇与显式清单
依赖：S00

仅写 `R/topics.txt` 和 `R/notes/edge_movement.md`。单行 ID 和 README 示例正文逐字一致，UTF-8 无 BOM。验 EdgeResource，直接取类路径资源，断言索引只有一行、正文匹配且没有脚本标签。不得依赖 E01。后续 E11 负责更新本测试的清单断言。

### E03 只读目录
依赖：E01

写 `J/catalog/{ExperienceCatalog,constant/CatalogLimits}`。落实 README 的 load、read 和资源故障隔离，另提供 `public List<String> topics()` 返回有序不可修改清单，清单失效时返回空列表。验 CatalogLoad，以无父加载器的临时资源构造正常两篇、坏 UTF-8、重复路径、空文、超限、坏清单、越界 ID 案例。正常篇可读，坏篇不可用，非法输入不触发资源请求。禁止依赖 E02 的生产文件。

### E04 模块内验证首例
依赖：E02, E03

仅写 `T/catalog/CatalogSmokeTest`。验 CatalogSmoke 并全验，按 README 四类输入核对真实资源和故障夹具。并发读同一实例、修改一个返回值、另一个 loader 下相同 ID 不同正文，均互不污染。禁止断言生产目录永远只有一篇。按[架构审核清单](../experience-hook.md)提交模块内证据后停止，不接 Forge、不打包。

## 独立内容批次

以下全部冻结，仅供审核后按批准范围派工。

### E05 挖掘与搭建
依赖：E04

按四篇规则写 building_materials、excavation_site、mining_exploration、excavation_obstacles。验 DigNotes，覆盖支撑与进水条件，禁止承诺自动施工。

### E06 日常补给
依赖：E04

按四篇规则写 harvest_and_replant、inventory_tidy、trip_preparation、cooking_food。验 SuppliesNotes，有留种、背包、耐久、燃料依据，无自动转移。

### E07 地形与风险
依赖：E04

按四篇规则写 lush_cave_clues、diamond_mining、ancient_city_sneaking、powder_snow。验 TerrainNotes，核对线索的条件性，禁止保证安全或产量。

### E08 洞穴和探索
依赖：E04

按四篇规则写 cave_lighting、amethyst_harvest、piglin_safety、shipwreck_loot。验 ExploreNotes，区分母岩、蛮兵及沉船完整度，不保留确定掉落承诺。

### E09 容器与工作台
依赖：E04

按四篇规则写 unfamiliar_chest、reuse_crafting_table、chest_facing、temporary_storage。验 ContainerNotes，含归属、复核和回收条件，禁止默认开箱。

### E10 过夜、线索和下降
依赖：E04

按四篇规则写 overnight_shelter、cave_nearby、straight_down_mining、stair_descent。验 DescentNotes，区分可能有洞和已确认入口，不强制提醒玩家。

### E11 合并完整目录
依赖：E05, E06, E07, E08, E09, E10

写 `R/topics.txt`、`T/catalog/EdgeResourceTest` 及本卡测试。把 E02 的单项断言改为仅验证首篇包含一次，清单按 ID 升序。验 CompleteCatalog 并全验，测试从 `src/main/resources/mcbot/experience/notes` 枚举文件与清单、主题表固定 25 项作集合和数量对照，逐项 read 命中，缺篇、重复、孤儿或多余项均失败。生产代码不得扫目录。

## 显式候选与投影

### E12 有序批量读取
依赖：E04

独占 `J/batch/`。`TopicBatch.read(BatchParam) → BatchResult`，构造注入目录。输入 topics，最多处理前 64 项，超出设 truncated。按原 ID 首见去重，逐个调 E03，返回按序的 items（TopicResult 列表），保留失败状态，空输入为空。验 TopicBatch，重复、缺失、null 项、坏篇夹在正常篇中、65 项均有断言。禁止跨请求缓存。

### E13 文字候选
依赖：E11

独占 `J/phrase/`。`PhraseMatcher.match(PhraseParam) → PhraseResult`。输入本次 text，超过 512 个 Unicode 码点或空白则返回空 topics，超限标 truncated。按主题表声明顺序做固定短语包含匹配，采用表中全部首个引号正例，另加“放箱子”同时匹配朝向和临时存放，“找钻石”匹配探索和钻石。“下矿”后紧跟“前”和“猪灵围过来”前紧邻“僵尸”的该处匹配无效。验 PhraseMatcher，22 个正例逐一覆盖，重叠去重、上述排除和三项无文字规则均通过。禁止扫描历史、照搬正则或触发工具。

### E14 结构化事实候选
依赖：E11

独占 `J/signal/`。`SignalMatcher.match(SignalParam) → SignalResult`，输入 kind（SignalKind）及可选 soundId、blockId、blockIds，返回 topics。固定映射如下。

- BAT_SOUND 仅精确环境蝙蝠声 ID 命中 cave_nearby。BLOCK_RECALL 的单项或列表前 64 项含 `minecraft:crafting_table` 命中 reuse_crafting_table。
- BRIDGE、PILLAR、PAVE、CUSHION、DIG_UP、MATERIAL_SHORTAGE → building_materials。ROUTE_DROP、EDGE_SNEAK → edge_movement。
- SURFACE_OVERWORLD_ORE_START → mining_exploration。DIG_OBSTACLE → excavation_obstacles。DESCENT_STOP → stair_descent。FIRST_VERTICAL_DIG_WARNING → straight_down_mining。

验 SignalMatcher，逐种映射、错声源、空召回、null kind 和超范围项。装配者负责在来源、阶段、维度或首次标志确证后才构造 kind，未获得事实不发。不得加载世界、注册监听或从路线计划断言已执行。

### E15 本轮建议
依赖：E12, E13, E14

独占 `J/advice/`。`AdviceProjector.project(AdviceParam) → AdviceResult` 接收本次结构化信号列表（最多取前 8 个）与可选文本。依次调 E14、E13，按事实优先合并进 E12，保留前 3 个 FOUND 的 topic 和 text，标明来源 BUILTIN。总计正文不超过 512 码点，超限整篇跳过并置 truncated，传播上游截断。验 AdviceProjector，相同主题多来源仅出现一次，下一请求仍可命中，空或失败不输出伪建议。禁止维护会话状态、注入提示、发言或执行正文。

## 覆盖与迁移

E16–19 共用约定。每个使用者通过构造参数持有已授权范围的端口实例，调用者不能提交目录或切换范围。端口绑定不可变 scopeId 和允许主题集合，只有授权层能创建。所有读写均在非 Tick 调用方执行。真实适配器需另验取消绑定、普通文件、根路径约束、拒绝符号链接、竞争保护和原子提交。缺一项不得上线。

### E16 分区只读覆盖
依赖：E04

独占 `J/notebook/`。定义 `NoteReader.list()` 返回 ListResult（允许集合与目录交集的有序 topics），`read(NoteParam) → NoteResult` 接收 topic 和可选 expectedRevision。定义只读 `NoteSource.lookup(String topic)`，返回覆盖状态 ABSENT、PRESENT 或 UNAVAILABLE 及 text、版本。空目录视为不可用。仅 ABSENT 可取 E03 内置。版本为范围、主题、来源、正文及存储代次的稳定摘要（各字段 UTF-8 长度前缀后 SHA-256，内置代次固定为 0）。PRESENT 必须有代次和非空合法正文。结果带 status、topic、origin、text、revision。越权 DENIED、版本不符 CONFLICT、损坏 UNAVAILABLE，均不返回正文。

验 NoteReader，两个范围同主题隔离，覆盖优先、缺失回退、故障不掩盖、版本错配与未授权禁止访问端口。禁止写入、自动初始化和新增主题。

### E17 版本编辑
依赖：E16

独占 `J/edit/`。定义 `NoteWriter.edit(EditParam) → EditResult` 及 `NoteSink.compareAndSet`。输入 topic、expectedRevision、operation、content、oldText。仅允许写白名单，读取 E16 对比版本，缺版本拒绝。WRITE 整篇替换，APPEND 去掉段间多余换行后以一个空行分隔，沿原换行风格。REPLACE 的非空 oldText 必须恰好出现一次，含重叠匹配也计数，其他操作禁止传 oldText。输入和结果均限制 UTF-8 4096 字节，拒绝空白内容、非法编码及空结果。

端口在同一临界区核实范围、主题、当前有效版本和写权限后提交，更新代次，返回新 revision。内置首次覆盖也须原子验证仍无覆盖。验 NoteWriter，三种成功、并发两写仅一成、CRLF、未找到、多处、过长、空文、失败原文不变。分别返回 UPDATED、CONFLICT、INVALID_EDIT、DENIED 或 UNAVAILABLE，不重试。

### E18 迁移预演
依赖：E16

独占 `J/preview/`。`ImportPreview.plan(PreviewParam) → PreviewResult` 只接经批准的旧资料快照，最多 64 篇，含源范围、topic 和 text。逐项与 E16 核对，已覆盖或同文 SKIP，合法差异且只有内置时 CANDIDATE，重复、损坏、未知、越权或超限 BLOCKED。固定按 ID 排序，输出源目标范围、每项状态、源正文摘要及目标 revision，生成覆盖这些字段的计划摘要，编码沿 E16。不得输出正文、遍历文件或操作旧标记。

验 ImportPreview，输入乱序摘要一致，正文或范围变化摘要不同，已有覆盖不会成为候选，异常项无写入。超总量整批阻断。

### E19 经确认的逐项迁移
依赖：E17, E18

独占 `J/transfer/`。`ImportExecutor.apply(ImportParam) → ImportResult` 仅接已授权快照、批准的计划摘要和明确选中 ID。重新跑 E18，存在 BLOCKED、摘要不一致、选中非候选或备份未确认则整批拒绝。按预演顺序用 E17 WRITE 和快照目标版本逐篇提交。遇冲突或失败即停，报告已提交、失败、未处理 ID。重跑先重新预演和批准，已导入同文跳过。

验 ImportExecutor，部分失败不宣告全成，源变化零写入，并发覆盖不丢失，重复执行旧计划零新增。禁止自动回滚他人修改、删源或写全局成功标记。

## 独立适配器

先由共享任务提供受批准的依赖和可信调用方授权边界。以下只写局部类，禁止 E 卡自行修改贡献索引、运行时、工具分组、Agent 或沙箱。测试均为局部调用，另由共享任务验证真实发现和越权直调。旧工具名和技能示例不作兼容入口。

### E20 内置只读 MCP
依赖：E04

需 `:mcp`。写 `J/catalog/mcp/CatalogMcpController`。参考 `ConsoleCommandMcpController`，类标 `@McpTool.Group`，方法 `@McpTool`，`lookupTopic(TopicParam) → TopicResult` 仅委托 E03。描述明确输入 ID、非实时建议和失败状态。验 CatalogMcp，正例、非法路径和未收录 ID 与 Java 完全一致，反射只有一个读入口。没有编辑、历史和公屏副作用。

### E21 受限笔记 MCP
依赖：E17

需 `:mcp` 和经批准的可信主体校验，不能验证时禁止发布。写 `J/notebook/mcp/NotebookMcpController` 和 `J/edit/mcp/EditMcpController`。检查名归 notebook。分别提供 `listNotes()`、`readNote(NoteParam)` 与 `editNote(EditParam)`，契约直接沿 E16 和 E17。按现行 MCP 注解描述先读版本、明确操作、唯一片段、冲突需人工核对。分开注入按权限构造的实例，写调用禁止进入公屏及观察分组，禁止直接信任模型声称的身份。

验 NotebookMcp，读者只能列读，写者正确版本成功，冲突不覆盖，越权不泄漏正文。禁止注册迁移入口、自动修正版本和跨工具改派。

### E22 显式 Lua 查阅
依赖：E04

需 `:lua`。写 `J/catalog/lua/CatalogLuaTool`。`@LuaTool` 标记 `lookupTopic(TopicParam) → TopicResult`，仅查内置，说明含明确 topic 示例，hookQuery 保持关闭。验 CatalogLua，手读一次返回 E03 同值，重复查询不产生任务，非法 ID 不触发其他调用。没有工作区、脚本绑定和事件分发。若注册层尚不能绑定 DTO，由共享任务适配标准绑定并复验沙箱，禁止自己实现 Lua 执行器。
