# 经验模块恢复方案

基线 `a67ddcc2`。这是交给实现者的提案，目录和接口均待创建。[22 张任务卡](tasks.md) · [目录规范](../../module-structure.md)（旧能力与 25 个主题的历史映射见 git 历史）。

## 先验收一个主题

唯一首批为 S00 → E01 与 E02 并行 → E03（只等 E01）→ E04（等 E02 和 E03）。E04 完成即停，按[架构审核清单](../experience-hook.md)交付证据。E05–E22 与 S01–S19 冻结，等用户明确批准。禁止首批装工具、接公屏、写盘、触发脚本或自动加载旧资料。

S00 负责 `:an-experience` 独立工程、JDK 17、`api :common`、Lombok、JUnit 4。首批仅在 `CatalogSmokeTest` 中演示 Java 查询。禁止接 Forge、打包或跑其他模块测试。

```java
import mcbot.aniruf.experience.catalog.ExperienceCatalog;
import mcbot.aniruf.experience.catalog.domain.TopicParam;
import mcbot.aniruf.experience.catalog.domain.TopicResult;
import mcbot.aniruf.experience.catalog.enums.TopicStatus;

// 在 CatalogSmokeTest 中
ExperienceCatalog catalog = ExperienceCatalog.load(CatalogSmokeTest.class.getClassLoader());
TopicResult reply = catalog.read(new TopicParam("edge_movement"));
```

| 输入 topic | getStatus() | getTopic() | getText() |
| --- | --- | --- | --- |
| `edge_movement` | FOUND | edge_movement | 临边移动前，先核对下一步的落脚面和下方落差。支撑情况不明时，先停下观察。 |
| `unlisted_fixture`，目录正常 | NOT_FOUND | unlisted_fixture | null |
| 参数对象或字段为 null、空白、`../a`、`Edge` | INVALID_TOPIC | null | null |
| 清单损坏且输入合法，或该主题列出但资源损坏 | UNAVAILABLE | 原合法 ID | null |

### 固定生产和消费契约

- 包根 `mcbot.aniruf.experience`。`catalog.domain.TopicParam(String topic)`、`TopicResult(TopicStatus status, String topic, String text)` 用 Lombok 生成无参和全参构造。所有 B 的玩法参数和结果分别继承 `mcbot.common.aniruf.AnirufParam` 和 `AnirufResult`，纯字段 `@Data`，保留父类 timestamp 语义，未绑定时为 null。闭集在 B 的 `enums/`，键和限制在 `constant/`。禁止在 domain 写校验、JSON 和业务方法。
- `public static ExperienceCatalog load(ClassLoader loader)` 和 `public TopicResult read(TopicParam param)`。只接受完整 ASCII `[a-z][a-z0-9_]{0,47}`，不改大小写、不 trim、不拼用户路径。先验参，再判断清单健康、成员关系、单篇可用性。快照只保留不可变文本和状态，读取每次创建新结果，改返回值或加载第二个实例不会污染前一个实例。
- 资源根 `mcbot/experience/`。`topics.txt` 每行一个 ID，ASCII 升序，允许末尾换行，禁止空行、重复及非法 ID。1–64 项，最多 4096 字节。按清单加载 `notes/<id>.md`，每篇最多 4096 字节。每个资源通过传入 loader 的 `getResources` 确认唯一后读取至上限加一，严格 UTF-8 解码，关闭流。正文 `strip()` 后不能为空。清单失败使目录不可用，单篇失败只影响该项。初始化报告异常类型和资源 ID，保留原因供内部诊断，不向调用者传路径或正文。不要吞掉 JVM 错误。无静态全局缓存，读时不再做 I/O。
- 每条只写可复用的条件、建议和核对依据。经验不能证明当前位置、物品、目标可达性或动作成功。没有注意力调整、任务提交、唤醒或自动学习。查询只读内存，无世界状态，无需挤入 Tick 或动作队列。需要实况时由对应模块经 `AnirufSession` 和 `platform/api` 查询。Hook 和 Behavior 各用自己的任务队列，Motion 仲裁当帧动作，经验不调度两者。

## 与现结构的分界

以下入口以 `mod/` 为根，Java 路径省略 `src/main/java/mcbot/`。旧实现用途的历史盘点见 git 历史（原 `experience/inventory.md`）。

| 当前代码 | 后续边界 |
| --- | --- |
| 基线的 `settings.gradle` 未启用经验模块，当前工程名为 `:an-experience`。`platform/forge/build.gradle.kts` 的 `bundledSourcePaths`、`devContributions` 分别涉及模块输出和贡献资源 | 冻结的 S01 验证开发类路径、成品 JAR 各有且仅有一份清单和正文。贡献清单合并不能替代普通资源打包。启动冒烟须看实际 read 结果，异常不得冒充 NOT_FOUND。 |
| `agent/agent/context/TranscriptHistory.loadConversationMessages` 从 `TranscriptStore` 回放，区分公屏和其他历史 | E15 只产本轮有限建议。经独立批准才由装配层关联请求。禁止遍历历史提炼笔记、改写历史、跨会话注入、把正文拼成系统指令。 |
| `platform/storage/platform/storage/{InstanceStorage,WorldStorage,Storage}` 分离实例与存档，`Storage.require()` 依赖安装生命周期 | E16–19 只有注入式端口和内存桩。真实存储由共享任务绑定生命周期、范围、锁和持久化。实例目录不自动获得跨档授权，禁止复用 Agent 工作区或静态记录上一存档。 |
| `common/common/contrib/ToolContributionIndex`、`an-perception/aniruf/perception/scene/mcp/SceneMcpController`、`agent/agent/tool/ToolCatalog.visible` | E20–21 按能力拆控制器。`SENSE` 会向普通公屏及纯观察开放，直接调用策略更宽。注解和分组无法担任写授权。贡献文件、解析实例、可见性与执行检查由共享任务负责。 |
| `lua/lua/registry/LuaToolRegistry` 扫描贡献类，`lua/lua/runtime/RestrictedLuaRunner` 是受限执行入口 | E22 只规划只读显式查询。注册表存在不代表脚本已有桥接。禁止绕过沙箱、恢复旧回调或让查阅触发脚本。 |

## 冻结项，仅在架构审核后按用户明确批准的范围派工

1. E05–11 扩内容。E12–15 只在模块内以显式传参运行。要监听聊天、实体或任务，另定来源、会话和频率。装配层把已发生的事实单向投给 E14，缺字段跳过。禁止 `an-experience` 与 `an-hook` 相互依赖、直接调用或持有对方对象。
2. 上下文注入须单独确认哪些频道、何时注入及字数上限。消费者要区分数据与指令、按请求去重，错会话和旧回执丢弃。只批准监听不等于可发言、可注入、可自动触发 Lua。
3. E16 先确认存档、实例或显式共享范围及可读主体。E17 再确认写权限、验证责任、允许主题和版本冲突处理。E18 只在另批许可的快照上预演。E19 另需批准源、目标、预演摘要、备份和恢复策略。权限缺失整项关闭，禁止默认复制或覆盖。
4. E20、E21、E22 独立确认可见渠道和操作，尤其是公屏、直调、写入与 Lua。共享任务先加所需依赖和可信调用上下文，后接注册、执行校验和端到端测试。E 卡不得自行写共享文件。自动绑定脚本、模型自主编辑和跨实例同步仍暂缓。

## 验收交接

E04 在 `mod/` 下跑 `./gradlew :an-experience:test`。交付真实资源读值、缺失、损坏、并发隔离证据。与 H05 证据一起交用户审核后等待，禁止自动继续。冻结的 S01 才涉及 `ForgePlatformContext` 加载和 `ctx.experience().read(...)` 验收。
