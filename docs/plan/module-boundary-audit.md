# MCBot 模块职责与依赖专项排查计划

**交付目标**　找出一条规则需要在多个位置同步维护的原因，给出证据、建议归属与验收方法。首轮只读，交付问题清单和覆盖说明。重构、删代码、改注册和改接口另行安排。

**基线**　样例取自 2026-12-14 的 `main-refactor` 提交 `6d720ac2`。接手时先记当前提交和相关工作区差异。下列路径以仓库根为准，Java 类在各工程的 `src/main/java` 下。行号仅用于定位旧样例，按符号复查新版本。已有修复注明“已消除”或“部分消除”，不要重复派工。

## 给排查 Agent 的任务单

复制下面的任务单，将“分组”替换为下一节中的一行。每组可由一人执行，也可由同一 Agent 依次完成。汇总者最后合并跨组的同一根因。

```text
Goal
判断分组内哪些规则由错误的模块维护、哪些消费者复制了同一语义、哪些依赖形成了回路。
Full Repository Path
<REPO_ROOT>（仓库根目录；其他检出环境填实际根目录）
Scope
分组 = 选择下表的一行。可以只读追踪范围外的生产者、消费者、注册、测试和构建声明。
Read first
- docs/module-structure.md
- .cursor/skills/mcbot-mod-architecture/SKILL.md
- .cursor/skills/mcbot-mod/SKILL.md
- .cursor/skills/mcbot-module-boundaries/SKILL.md
- docs/module-boundaries.md
- docs/plan/module-boundary-audit.md
Constraints
只读。遵循 AGENTS.md。不改文件，不切分支，不启动游戏、开发服务或付费模型，不接触真实存档和密钥。
Acceptance
按本计划的发现卡和覆盖表在回复中交付。对每项给出规则双方、证据、影响、反例、建议最小调整与验证办法。
无发现时列已查入口和未覆盖范围。无法证实时写待核实。
Git
报告分支、起止提交和影响结论的工作区差异。无代码改动，无提交。
```

## 排查分组

分组按**被审查的判断所在位置**划分。先从此前未看的位置开始，最后回查 Agent。以实时的 `settings.gradle` 校正模块清单。此表列出待查问题，未预判各组存在缺陷。

| 组 | 主查范围（相对 mod/） | 首个切口与要回答的问题 |
| --- | --- | --- |
| A　玩法与现场 | `an-behavior`、`an-navigation`、`an-perception`、`aniruf` | 从动作入口跟到结果。地形可达性、身体能力、行为允许的风险、观察事实各由谁决定？预先选路与执行前复查是否使用了不一致的标准，还是基于更新后的现场？ |
| B　协议与能力开放 | `mcp`、`lua`、`platform/console` | 从工具贡献、绑定和别名解析跟到调用。目录与派发是否采用同一授权依据？参数单位、失败码、默认值和玩法规则是否被协议层另行解释？区分工具注册、脚本运行和世界接入。 |
| C　调度与反应 | `task`、`an-motion`、`an-hook`、`an-experience`、`control` | 查提议、仲裁、执行和结果记录。任务运行、当帧获准、原生执行、结果确认有没有混为一谈？是否为了特定玩法在通用调度器里加入优先级或补偿分支？区分定义、注册与实际触发。 |
| D　平台与装配 | `platform/api`、`platform/forge`、`platform/neoforge`、`platform/plugin`、`plugin/ysm/forge`、`patch/mac` | 查事件、身份、端口和装配。原生限制与上层玩法偏好是否分开？加载器组合实现时引用模块通常合理，核查其中是否另写领域决策。 |
| E　共享与展示 | `common`、`log`、`ui`、`platform/ui`、`platform/storage` | 查共享常量、枚举、转换器、日志和 UI。显示层是否重算结论，存储层是否决定玩法，公共层是否只服务某个具体业务？第三方库只看接入边界，不审供应商内部实现。 |
| F　Agent 与历史 | `agent` 全部能力包及资源，先看 `tool`、`session`、`context`、`memory`，再回查 `runtime` | 对比可见性、原始回执、当轮模型输入、公屏发送与下轮历史。哪些规则是对话预算、证据和隐私保护，哪些在重新判定业务？是否存在仅改工具名或标签仍需同步改多处的情形？ |

## 怎样查一条规则

1. **确定版本与入口。** 用 `git rev-parse --short HEAD`、`git status --short` 区分提交与在途改动。按生产配置检查模块和注册表。若只找到测试、未接入实现或历史方案，标明证据边界。
2. **双向追踪。** 从一条实际公开能力，跟到状态读取、决策、执行、回执、展示或存档。再从产生结果的类型或字段反查全部读取者。针对同一个条件找工具名、状态字符串、重复枚举、数值上限、默认值、换算、提示词、Schema 与兼容映射。记录能改变行为的分支。
3. **做变化检验。** 假设领域新增一种合法状态、改单位、改边界或接入第二个消费者。列举需要一同修改的地方与遗漏的具体后果。若只有展示翻译、协议形状或历史兼容要更新，说明它们的独立职责。不要只凭相同数字或文件长度下结论。
4. **检查回边。** 分别建立 Gradle 工程、逻辑能力 B、完整 Java 包和类型的有向边。候选可用强连通分量筛选，报告时至少列一条同粒度闭合路径及各跳的使用证据。分开生产、测试、compileOnly、运行装配。查看签名、全限定名、静态导入和索引注册。单看 import 会漏掉隐式依赖，也会把未使用的 import 当成依赖。
5. **提出最小修复假设。** 指明留下的规则、需要移动的判断、最少应传递的事实和连接实现的位置。先查现有契约。避免把整份枚举复制到公共层，或要求新增一个全局注册中心才能解决局部问题。

建议从下面的只读检索起步。替换关键词继续追踪各组自己的概念。

```sh
git grep -nE 'MoveOutcome|NO_SUPPORT|forward_progress|PARTIAL' -- 'mod/*/src/main/*'
git grep -nE '^import (static )?mcbot\.agent\.(tool|runtime|context)\.' -- agent/src/main/java
git grep -nE '(api|implementation|compileOnly|runtimeOnly|testImplementation).*project' -- 'mod/*/build.gradle*'
git ls-files 'mod/*/src/main/resources/*' | grep -E 'tool-contributions|\.ya?ml$'
```

## 用已核对的样例校准

### 同一规则由两边维护

在基线中，`behavior/move/mcp/MoveMcpController.replyFor` 第 61 行从 `MoveOutcome` 形成成功标记。`agent/tool/MovementReceipts` 第 25–35 行另列状态、阶段与原因，第 134–161 行再次判断成功组合。若玩法新增一种合法结果，旧读者可能把正常的回执降为未知。这里的证据是重复维护及其可预见的影响，不能据此声称线上已经发生误判。

检查领域能否提供稳定的完成程度与可展示事实。Agent 依然要核实来源、调用引用、协议形状、大小和存档兼容性。未知结果不能被当成成功。对照 `agent/runtime/PublicActions.trackWalkRemainder` 和 `normalizeMovementArgs`，分开讨论“本轮允许调用几次”和“还能走多远”。只把工具名换成能力枚举无法消除后者的算法耦合。

**后续实证**　用 `git diff 6d720ac2 037cf43c -- agent/src/main/java/mcbot/agent/tool/MovementReceipts.java` 复核。工具识别已转向 `ToolCapability`，但新增 `APPROACHED` 仍涉及该文件的状态集合、成功组合和错误映射。`PublicActions` 也新增了 `trackDirectedRemainder`。这说明目录策略与玩法解释应分别审查。此差异能证明维护位置，不能单凭改动判定线上行为出错。

### 三种不同的依赖证据

- **逻辑能力双向依赖。** `runtime/PublicToolReceipts.java:23` 调用 `tool.MovementReceipts.read`，后者在 `tool/MovementReceipts.java:161` 返回 `runtime.enums.PublicToolIssue`。按 B 归并得到 runtime → tool → runtime。完整包名的最后一跳是 runtime.enums，单凭这条路径无法证明两个具体类型互相引用。
- **完整包双向依赖。** `context/TranscriptHistory.java:30` 调用 `runtime.ConversationWindow.replay`，`runtime/QueryLoop.java:48` 调用 `context.TranscriptHistory.loadConversationMessages`。两个包双向引用，涉及三个类型。还应核查非公屏分支的实际使用情况，不能把它直接写成公屏故障原因。
- **候选方案可能新增工程回路。** 基线存在 `:behavior → :mcp`（compileOnly）和 `:mcp → :agent`（api）。若为复用枚举让 `:agent` 编译依赖 `:behavior`，将产生工程依赖回路风险。这是拟议改动的风险，不是已证实的现有 Gradle 构建故障。

## 交付格式

每条发现使用一个编号。相同根因在多处出现时列多个证据点，避免重复计算。

| 字段 | 填写内容 |
| --- | --- |
| 编号、分组、结论 | 已证实 / 待核实 / 合理分层 / 已消除，标明版本 |
| 规则与证据 | 用一句话写条件与后果。提供维护方与消费方的仓库相对路径、符号、行号、生产入口。若为循环，附粒度与每一跳 |
| 影响与反证 | 用户能观察到什么，什么变化会使两处不一致？是否存在独立的协议、安全、展示或兼容需求？ |
| 归属与建议 | 谁维护判断，调用方保留哪些限制，最少要传什么事实，是否引入新依赖 |
| 验收 | 一项能重现差异的变化，一项必须继续成立的保护条件，建议测试位置。明确哪些仅为推演 |

每组附覆盖表，至少包含“模块或入口 / 已追到哪一层 / 未覆盖范围与原因 / 发现编号”。汇总时优先处理已能证明的错误执行、授权偏差、结果误报或记录丢失，再处理会随业务变化而漂移的重复规则与可证实的回路。仅有关键词命中的线索保留为待核实。最终交接给维护者的是可独立选择的修复项，不自动开工。
