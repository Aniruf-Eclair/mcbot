# Hook 派工规则与首批任务

按[主契约与例子](README.md)执行；历史映射见 git 历史（原 `hook/inventory.md`）。首批只派 H01–H05。S00 建好模块后可分 H01、H04 两路，H01 合入后 H02、H03 独立，H05 模块内验收后立即停工，按[架构审核清单](../experience-hook.md)提交证据。H06–H51 和 S01–S19 全部冻结，等待用户明确批准。H06–H08 和[检测卡](signals.md)、[扩展卡](extensions.md)均为后续计划。依赖行只列代码前置，权限须另核。

## 每卡通用约束

- `M/` = `an-hook/src/main/java/mcbot/aniruf/hook/`，`T/` = `an-hook/src/test/java/mcbot/aniruf/hook/`。下文写 `B/` 即独占 `M/B/` 子树和 `T/B/` 同名测试子树，文件名则限该文件。不会自动获得其他包或构建文件的修改权。后续子树卡只允许实现本卡所述能力及测试。文中示例包名与路径一致。
- 各卡命令 **V** 代表在仓库根执行 `(cd mod && ./gradlew :an-hook:test) && git diff --check`，须新增本卡对应的 JUnit4 正反例，核对测试报告中有该用例且零失败，报告行为证据与提交号。首批只用 V，不接 Forge、不打包、不跑其他模块测试。仅单元测试可以注入假事实。未批准的真实读口、控权、外部调用或跨模块改动交回 S。
- 新增玩法 `*Param extends AnirufParam`、`*Result extends AnirufResult` 在各 B 的 `domain/`，Lombok `@Data` 仅字段，数值包装类，集合防御性复制。常量在 `constant/`，枚举在 `enums/`。不建 record、静态会话、第二套调度、旧 Body、注意力或协议 JSON。业务错误用 H01 的 HookException。检测卡输出先走统一信号，扩展字段仅在批准接口后由消费方依据采样键查同帧快照，不改 H01 DTO。
- H06 以后默认只做离线能力。依赖确认的卡在派工前记录允许来源、字段、阈值、主体和效果。缺任何必要决定就停该卡。跨模块权限不从 H 号继承。共同文件仅在明确串行的 H51 变动。不得向 `platform` 等目录写文件。

### H01 公共契约和唯一基类
依赖：S00

只写 `M/runtime/{AbstractHook.java,domain/HookSignalResult.java}`、`M/exception/HookException.java` 和 `T/runtime/AbstractHookTest.java`。定义 `AbstractHook<P extends AnirufParam>`，构造固定非空稳定 ID、`Class<P>` 与非负冷却帧数。包内 final 求值入口只调用 `protected abstract boolean detect(P input)`，包内 final 清理入口调 `protected abstract void resetState()`。公开只读 ID、输入类型、冷却。信号四字段按 README，`HookException extends McbotException` 带稳定错误码与 cause。V 验证测试子类可执行与重置，空 ID、负冷却拒绝且跨包无公开调度入口。

### H02 冻结注册与确定调度
依赖：H01

只写 `M/runtime/HookDispatcher.java`、`T/runtime/HookDispatcherTest.java`。构造接收实例列表，拒绝重复 ID，按 ID 排序。包内 `dispatch(String dimensionKey, long sampleTick, AnirufParam input, LongSupplier nextSequence)` 返回当次不可变信号列表，按精确输入类型匹配，每 ID 独立水位及冷却，`reset()` 清理。按 README 隔离异常、拒绝重入，日志保留 cause。V 断言逆序注册、重复输入、冷却期间恢复、故障后其他 ID、递归回调、重置均符合契约，未发布不消耗序号。

### H03 低氧状态机
依赖：H01

独占 `breath/`。`LowAirHook extends AbstractHook<LowAirParam>`，`breath/domain/LowAirParam` 两字段为气量与上限，`breath/constant/` 定稳定 ID 和阈值。仅保持进入锁存，返回是否新进入。V 按 README 全序列验证，另测上限 0、空、过量、整数极值及重置。测试可在同包调用 protected 判定，不得新增 public tick 或直接提交查询。

### H04 状态采样器
依赖：S00

只写 `M/runtime/StatusSampler.java`、`M/runtime/constant/StatusSamplingLimits.java`、`T/runtime/StatusSamplerTest.java`。注入 `AnirufQueryQueue, StatusQuery`，包内 `poll(long now, AnirufRef binding)` 返回 `Optional<StatusResult>`，`reset()` 取消在途并清空水位。使用 README 时序，已完成才 `getNow`，判断句柄身份，忽略重复和回退帧。记录拒绝、超时原因，禁止阻塞和自行 tick 队列。V 通过可控 future 或真实队列与计数桩验证连续调用、拒绝后退避、永不完成、换绑晚到、超龄丢弃、取消后队列仍可服务别的查询。此卡不依赖 H01，不另建异常层。

### H05 首例会话验收
依赖：H02, H03, H04

只写 `M/runtime/HookRuntime.java`、`T/runtime/HookRuntimeTest.java`。实现 README 公共 API，唯一装配点注册 `new LowAirHook()`。每帧先核身份再去重，换绑清理并重建调度器，映射状态为 LowAirParam，传稳定维度和 `StatusResult.sampleTick`，序号生成归本实例。`latest()` 每次核身份并复制。关闭只释放本实例资源，重复 close/tick 安全。V 验证 README 表、同 tick 同 UUID 重绑、取回副本后修改不影响内部、无绑定和停服不再提交、其他查询仍完成。报告信号 ID、采样次数和序号轨迹后停止，不接 S01。

## 第二阶段的共用能力（冻结）

### H06 多来源采样配额
依赖：H05

独占 `sampling/`。定义来源 ID、成本上限、间隔、提交与取消接口，输入为已批准来源及当前绑定，输出按来源标识的有界新鲜快照。只用游标轮询到期来源，每帧最多一次新提交，每来源最多一条在途，重复来源合并，失败也移动游标。首例 StatusSampler 作为一个来源由 H51 纳入，禁止再提交第二份状态。V 用三个来源验证满额、慢请求、反复拒绝下其他来源仍能轮到，换绑全部取消。源内扫描预算仍走 QueryFrame。

### H07 结果附加的取用与归还
依赖：H05

独占 `delivery/`。先确认允许的消费者、字段和容量。以绑定代次、信号序号、消费者类别作为键，在有界快照表实现预留、确认和失败归还。区分最新状态与一次性变化，溢出显式计数，不保存协议对象。V 验证并发双取只有一份、失败可再取、二次确认无副作用、旧绑定归还无效。仅返回 domain 载荷，MCP/Lua 负责投递生命周期。

### H08 唤醒候选过滤
依赖：H05

独占 `wake/`。确认允许唤醒的信号、来源、间隔及预算。白名单匹配当前绑定有效信号，按序号去重，输出原因和来源编号，消费者自行决定接收。V 验证获准信号仅产生一次候选，未批准、过期、已消费及冷却中均为空。禁止直接启动 Agent、发消息或触发脚本。
