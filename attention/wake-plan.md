# Attention 唤醒（@Wake）与自主查询底层通路计划

目标：先搭好「`@Wake` 包装方法 → Attention 提议 → Agent 适配 → Agent 自主查询」的底层通路，再按来源逐个接入。唤醒后的 Agent 不是只读观察者，而是以绑定角色/身体为身份正常行动和说话：沿用与玩家公屏相同的工具目录、权限守卫、任务/动作调度和发言通道，不额外加「只能看不能动」的限制。

本文是实现前的计划书。基线以当前仓库为准：`attention` 尚无 `wake` 能力；`agent` 目前只有玩家公屏入口 `AgentPublicChat.submit(playerName, text, ...)`，`PublicChatLifecycle` 持有串行 `AgentQueryQueue`；`an-perception` 已有 `PassiveSenses` 被动观察结果；`an-hook` 只有 H01–H05（含 `LowAirHook`），`HookRuntime` 尚未接入 Forge。完整的 R4 `QueryFrame` 拆分仍见 [agent-query-frame.md](../docs/plan/agent-query-frame.md)；本计划只先落最小自主查询通路，并与 R4 的触发/世代/独立事件方向兼容。

## 1. 唤醒归属：先只在 `attention`，钩子后续再补

当前唤醒能力**只在 `attention` 模块内**实现与持有，不新增 `common/wake`，也不要求其他玩法模块现在就建 `wake/` 子目录或贡献清单。

`attention` 内部沿用 `/mcp`、`/lua` 的写法：在 `attention` 下开 `wake/` 子目录，要对外暴露的唤醒方法用薄包装类拉过来、包一层，并把 `@Wake` 标在包装方法上；业务核心方法不散落唤醒逻辑。包装方法只把事实转换成 `WakeSignal` 并交给 `WakeSink`。

```text
attention/src/main/java/mcbot/attention/wake/
  annotation/Wake.java          // @Wake 声明
  WakeSink.java                 // 发射端口
  WakeAttention.java            // 提议状态机（去重/冷却/优先级/过期/撤销）
  WakeRuntime.java              // 世界级外壳、有界队列、提交接口
  domain/WakeSignal.java        // 唤醒信号（脱离现场的最小事实）
  domain/WakeProposal.java      // 提议
  constant/WakeLimits.java
  enums/WakePriority.java
  enums/WakeDecision.java
```

后续钩子补唤醒时，再由 `an-hook` 接入（例如在 `an-hook` 增加自己的 `wake/` 包装方法或复用 attention 的 `WakeSink` 契约），到那时再决定依赖方向和装配方式；首版不为此预留跨模块通用目录。`agent-integration` 已经依赖 `attention`，可直接消费 `WakeProposal`；`agent` 仍然零 `attention` import。

`@Wake` 只标记**来源侧**的可唤醒方法和来源元数据，不改变方法本身的行为；真实发射由包装方法体经 `WakeSink` 完成。调用 Agent、判断忙闲的“唤醒桥”不在这里，归 `agent-integration/wake`（见 §1.1）：

```java
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Wake {
    String id();                                // 稳定来源 ID，如 attention.gaze.onset
    WakePriority priority() default WakePriority.NORMAL; // 提示，Attention 可重新排序
    int cooldownTicks() default 0;              // 来源级最小间隔，0 用运行时默认
    int ttlTicks() default 0;                   // 提议默认有效期，0 用运行时默认
}
```

包装方法示例（签名与字段以实施时为准）：

```java
public final class GazeWakeController {
    @Wake(id = "attention.gaze.onset", priority = WakePriority.NORMAL, cooldownTicks = 20, ttlTicks = 12)
    public void gazeOnset(WakeSignal signal) {
        sink.emit(signal);
    }
}
```

`WakeSignal` 只携带脱离现场、最小必要的事实：

| 字段 | 说明 |
| --- | --- |
| `sourceId` | 与 `@Wake.id` 一致 |
| `serverTick` | `MinecraftServer#getTickCount()`，不使用 `worldTime` |
| `dimensionKey` / scope | 由装配或绑定上下文提供，用于世代/维度校验 |
| `subject` / `taskId` | 对象、任务或身体目标引用（可空，不把临时 `reference_id` 当永久身份） |
| `eventId` | 本次发生的稳定标识，重复观测/回调只能沿用同一个 |
| `reason` | 最小原因码，供适配层关联触发材料，不写模型提示正文 |
| `expiresTick` | 提议失效刻，过期不再唤醒 |
| `priority` | 优先级提示 |
| `evidence` | 证据引用（来源、ID、采样刻、版本等），不放完整结果对象 |

## 1.1 谁拥有什么：来源声明 vs 唤醒桥 vs 消费通道

三个名字都叫“wake”，但归属不同，不能混在一个包：

| 角色 | 归属 | 内容 | 不知道什么 |
| --- | --- | --- | --- |
| 来源声明与信号发射 | `attention/wake`（后续钩子在自己的 `wake/` 或经同一信号契约） | `@Wake`、`WakeSignal`、`WakeSink`，以及包装方法的边沿触发 | 不知道 `agent`、`agent-integration`、忙闲状态 |
| 唤醒判断/提议 | `attention/wake` | 去重、冷却、优先级、过期、撤销，产出 `WakeProposal` | 不知道 `agent` 的查询通道 |
| 唤醒桥/适配入口 | `agent-integration/wake` | 接收 `WakeProposal` → 校验会话/绑定/世代/授权/忙闲 → 转成 `QueryTrigger` → 调用 agent 通道并跟踪三态 | 不决定“什么变化值得唤醒”，那是 attention 规则 |
| 被唤醒与消费通道 | `agent` | 定义 `QueryTrigger` 和通用消费端口，实现串行查询、模型循环、工具、发言、沉默 | 不知道 `attention`、钩子或任何玩法模块 |

**`@Wake` 包装方法不归 `agent-integration`。** 它声明的是“这个能力事实在什么边沿可以成为唤醒来源”，必须跟来源能力走（现在在 `attention`，以后在 `an-hook`）。`agent-integration/wake` 里的是“把已经形成的提议送进 agent 的方法”，包括忙闲挂起、过期重验和拒绝记录；不是 `@Wake` 注解方法本身。

**agent 先拉出通道。** `agent` 只定义并实现自己的通用消费面：

```java
// agent 自有：runtime/domain/QueryTrigger（无 attention/玩法类型）
public final class QueryTrigger { /* triggerId、sourceId、reason、subject/taskId、observedTick、expiresTick、evidence 引用 */ }

// agent 自有：runtime/port/EnvironmentQueryChannel（端口 + AgentPublicChat 内的实现）
public interface EnvironmentQueryChannel {
    long generation();
    boolean busy();
    CompletionStage<TriggerOutcome> submit(QueryTrigger trigger); // 空闲才提交，忙时显式返回 BUSY
    void onSettled(Runnable listener);                            // 当前查询结束通知，供桥重验收起的 pending
}
```

实现落在 `AgentPublicChat`/`PublicChatLifecycle`：`submit` 复用现有 ticket、`AgentQueryQueue` 串行队列和 `PublicChatSession`，与玩家公屏共用同一条查询通道；`QueryLoop` 进入自主查询模式。`agent-integration` 的 `AgentChat` 持有 `AgentPublicChat`，因此天然能把这个 `EnvironmentQueryChannel` 交给桥使用；其他模块不需要、也不允许直接拿 `AgentPublicChat`。

**agent-integration 是外部到 agent 的唯一桥。** `agent-integration/wake` 的 `AgentWakeGateway` 对装配层暴露两个入口：`offer(WakeProposal)` 和查询结束/世代失效通知。它内部维护至多一个 pending 提议，按 `EnvironmentQueryChannel` 的 `busy()`/`onSettled` 决定何时真正提交；Proposal → QueryTrigger 的映射、当前绑定用到的工具策略/自我快照/公屏输出由它装配。Agent 通道本身只做“原子判忙、提交、通知结束”，不做来源合并或优先级判断。

**外部其他模块怎么接：不要反向依赖 `agent-integration`。** `agent-integration` 已经依赖 `an-hook`、`an-perception`、`an-behavior`、`attention`、`agent` 等，若这些模块反过来 import `agent-integration` 会形成 Gradle 环。正确接法：

```text
attention 内部来源 ──@Wake/WakeSink──► attention/wake ──WakeProposal──► agent-integration/wake ──QueryTrigger──► agent/EnvironmentQueryChannel
an-hook 等后续来源 ──(自己的 wake 包装/信号出口)──► 同一 WakeSignal/WakeProposal 契约 ──(Forge 装配连接)──► ↑
```

- 模块只负责产出脱离现场的 `WakeSignal` 或已有的信号回调；不 import `agent`，也不 import `agent-integration`。
- `attention` 产出 `WakeProposal`；`agent-integration` 依赖 `attention`，直接消费它。
- 后续钩子等来源由 `platform/forge`（顶层装配，没人依赖它）把信号接到 `attention/wake` 的运行时或桥的入口；若钩子自己要做唤醒判断/冷却，再立单独任务单明确依赖方向，但进入 agent 的最后一跳仍然只有 `agent-integration/wake`。
- `ForgePlatformContext` 持有 `WakeRuntime`，`AgentServerBootstrap`/`AgentChat` 暴露 `AgentWakeGateway` 给装配，由 Forge 把两者连起来。

## 2. 分层通路

```text
来源侧（现在 attention 内部；后续钩子）
    │ @Wake 包装方法 → WakeSink.emit(WakeSignal)
    ▼
attention/wake（提议层）
    有界接收、来源校验、同事件合并、边沿/冷却、排序、过期/撤销
    → WakeProposal（proposalId、来源、对象/任务、原因、证据引用、expiresTick）
    ▼
agent-integration/wake（唤醒桥）
    当前会话/绑定世代校验、当前世界/工作区校验、忙闲与 pending 管理
    → agent 通用 QueryTrigger（不携带 attention 类型）
    ▼
agent（被唤醒方）
    EnvironmentQueryChannel：原子判忙、复用串行查询通道、查询结束通知
    最小自主查询回合：无玩家原文、独立触发事件、可沉默、完整工具策略
    → QueryLoop 正常调用模型与工具（与玩家公屏共用串行查询通道）
```

### 2.1 `attention/wake`

- 纯状态机 `WakeAttention` + 运行时外壳 `WakeRuntime` + 有界队列，沿用 `attention/gaze` 的分层；`@Wake` 声明、`WakeSignal`、`WakeSink` 也归本包。
- 同一绑定/会话仅单写者维护少量候选；输入 `WakeSignal` 校验来源 ID（对照已声明的 `@Wake` 元数据）、时钟（拒绝旧 tick/未来帧/跨维度）、作用域。
- 去重与合并：同一 `eventId`（缺省时按 `sourceId + subject/taskId + 时间窗` 生成的去重键）只保留一条候选；重复信号更新最新 tick/证据并累计合并次数，不产生第二条唤醒。
- 边沿与限流：来源级 `cooldownTicks`；冷却期间的新事件被抑制并计数；全局/每来源候选数量上限；待处理提议上限。
- 优先级与过期：按优先级、`expiresTick`、采样 tick 排序；`now >= expiresTick` 或绑定/世代失效即丢弃；来源可以撤销（如风险解除）。
- 本层不读世界、不调用 Agent、不写模型提示；所有耗时操作有界。

### 2.2 `agent-integration/wake`

- 新增 `agent-integration/wake` 的 `AgentWakeGateway`（适配器/唤醒桥），接收 `WakeProposal`，转换为 `agent` 的通用触发对象，并通过 `AgentChat` 持有的 `EnvironmentQueryChannel` 提交；对装配层暴露 `offer(WakeProposal)` 和查询结束/世代失效通知。
- 校验当前 AgentHost/工作区是否激活、是否有当前绑定身体、绑定世代/会话世代是否匹配；无效提议直接拒绝并记录原因。
- 忙闲规则：同一会话最多保留一个待处理提议；有查询运行时不打断、不改写当前请求，先挂起等待；查询结束后重新校验提议（仍未过期且匹配）再触发；过期即丢弃；重复事件合并。
- 区分并记录三态：提议已接收、查询请求已提交/已发送、投递已确认（以实际查询结果/成功响应保守确认）；日志带来源 ID、proposal ID、query ID、接收与触发 tick、决定原因。
- 触发材料：提议只带引用；适配层/查询入口在触发时从已有被动快照、结构化观察和绑定信息构造本轮观察，不把完整世界对象塞进信号。

### 2.3 `agent` 最小自主查询

- 新增通用 `QueryTrigger`（`agent` 自有 `runtime/domain`）与 `EnvironmentQueryChannel`（`agent` 自有 `runtime/port`）：触发 ID、来源、原因码、对象/任务引用、观察 tick、证据引用、有效期；端口提供 `generation()`、`busy()`、`submit(trigger)`（忙时显式返回 BUSY，不排队不语）和 `onSettled(...)`。字段命名与 R4 `trigger` 方向一致，但 `agent` 仍零 `attention` import。
- `AgentPublicChat`/`PublicChatLifecycle` 实现上述端口（如 `submitAwakening`）：复用 ticket 与串行 `AgentQueryQueue`，与玩家查询共享同一 session、workspace 和世代检查；`onSettled` 在查询结束/取消后通知桥重新验收起的 pending。
- `QueryLoop` 增加自主查询模式（`QueryOptions` 增加 trigger/environment 信息）：
  - 当前消息由独立触发块 + 已有结构化观察构成，**不构造玩家行**，不把提醒伪装成玩家发言；不使用玩家原文做复读/称呼/本人召回等玩家专属逻辑。
  - 独立事件锚点：触发事件、Agent 自发发言、工具动作、回执各有事件 ID；可沉默（不产生空玩家消息），可发言（走伙伴发言通道，按现有节奏输出），可调用工具。
  - 工具策略与玩家公屏完全一致：使用 `ToolCatalog.PUBLIC_CHAT`（不设 `observationOnly`），可见工具、`ToolGuard`（`ALIVE`、`BODY_CONTROL` 等）、Lua/本地工具授权沿用现有机制；唤醒不是新的权限来源，但也**不新增**只读/禁止动作限制。
  - 发言/输出格式在现有公屏协议上增加自主模式的说明块与独立解析上下文；不把自主发言写回成玩家事件。首版可先支持「沉默 / 发言 / 工具动作」三态，并保存触发与动作记录。
  - 完整 R4 的预算保护/双世代矩阵/压缩归档兼容不在首版强制完成；首版至少保留 lifecycle generation 校验、中止检查与不可伪装玩家行的记录边界，后续与 R4 合并扩展。

## 3. Forge 装配与生命周期

- `ForgePlatformContext` 持有每个世界/会话的 `WakeRuntime` 和 `WakeSink`；`AgentServerBootstrap`/`AgentChat` 暴露 `AgentWakeGateway`；Forge 在现有会话、感知、行为、Agent 工作区装配之后把两者连起来，失败不影响原调用。其他玩法模块不 import `agent-integration`，只产出信号，由 Forge 装配连接。
- 接收：服务器线程上的事件直接入有界队列；异步回调只投递已脱离现场的 `WakeSignal` 并携带世代。`WakeRuntime` 只在服务器线程推进（如 `ForgePlatformEvents.onServerTick` END 阶段现有查询/感知推进之后，或现有 idle 窗口），不等待后台、不读世界。
- 适配层只在服务器线程领取提议，再把查询提交给 Agent 串行 worker；模型请求和工具执行仍在原有线程/队列中。
- 生命周期：换绑（含同 UUID 重绑）、跨维度、会话 `clear`/`resetContext`、`stopAniruf`、停服/宿主替换时清空待处理提议与挂起项，关闭幂等；迟到异步信号按世代/维度丢弃。
- 触发源接入：首版只在 `attention` 内部已有观测链（gaze/visual/passive observation）挂包装方法；后续 `an-hook` 补唤醒时再接到 `WakeSink` 或自己的 `wake/`。唤醒不接入任务优先级、动作仲裁或当帧 tick，不直接产生动作。

## 4. 唤醒来源接入顺序（逐个加）

每个来源独立工单/提交；首版来源只在 `attention` 模块内，后续钩子类来源由 `an-hook` 补。每项测试至少覆盖边沿一次、重复不重发、冷却、过期/换绑丢弃。

| 顺序 | 来源 ID 示例 | 维护模块 | 触发事实与接线 | 备注 |
| --- | --- | --- | --- | --- |
| 0 | `test.smoke`（仅测试） | 测试夹具 | 假时钟/假事件直接发信号 | 只用于打通各层验收，不进入生产清单 |
| 1 | `attention.gaze.onset` | `attention` | `IdleGazeAttention`/onset gaze 的当前状态变化边沿 | 首个真实来源；复用已有结果，不额外查询 |
| 2 | `attention.passive_focus` | `attention` | `PassiveVisualAttention`/`SightWindow` 的新焦点或显著接触 | 后续在同层补，按实际需要取子集 |
| 3 | Hook 来源（如 `aniruf.hook.low_air`） | `an-hook` | `HookRuntime` 的边沿信号；待 Hook S01 接入 Forge 后挂到唤醒出口 | 按 [hook/signals.md](../docs/plan/hook/signals.md) 逐个加；依赖方式届时确定 |
| 4 | 其他能力来源（后续再议） | 待定 | 行为/任务终态、感知/环境变化、生活脉冲等 | 当前不新增其他模块的 `wake/` 目录，需用户另行批准 |

## 5. 自循环、去重与预算

- 唤醒可以触发工具和游戏动作，动作/任务完成又可能产生新唤醒，因此必须有界：
  - 当前查询内产生的工具结果只随当前回执交给模型；已经随本轮工具回执送达的事件不再为同一 `eventId` 单独唤醒。
  - 同一会话同时最多一个活动查询、一个待处理提议；查询中不抢占、不插入第二查询。
  - 每来源冷却 + 全局/来源级预算（如时间窗内最大唤醒数、连续链上限），默认值可配置且以不阻塞正常生活为目标；先防自触发风暴，阈值由测试和实际运行调整。
  - 生活脉冲与定时唤醒（若后续引入）也占预算；过期/失效信号不消耗模型额度。
- 唤醒本身不授予额外工具权限，也不绕过工具守卫、身体绑定、任务/资源仲裁或当帧动作调度；紧急玩法仍由 Hook/行为逻辑独立响应，不等模型。

## 6. 后续生活化前提（不阻塞首版）

当前 `AgentChat` 在第一个玩家加入时 `activate()`，玩家全部离开时 `silence()`，且宿主/工作区激活依赖该生命周期。要让角色以游戏内人物为身体自主生活，后续需要：

- 把 AgentHost/AgentWorkspace 的激活与「在线玩家非空」解耦（例如角色绑定/世界启动即激活，停服才关闭）；玩家发言仍走原公屏路径，唤醒与生活脉冲不依赖玩家在线。
- 无玩家时公开发言没有受众但动作仍可执行；发言输出与动作回执的记录边界不因无人在线而丢失。
- 与 R4 的独立发言、会话归档、双世代及保护集完整对齐；首版环境查询先按本计划最小实现，后续不重写已落地的唤醒层。

## 7. 实施工单

| 工单 | 允许改动面 | 内容与验收 |
| --- | --- | --- |
| W1 `attention/wake` 契约与元数据 | `attention/wake` + 测试 | 定义 `@Wake`、`WakeSignal`、`WakeSink`、`WakePriority`、`WakeProposal`；声明读取与校验（空/重复来源 ID 拒绝），单元测试覆盖声明读取和信号字段。 |
| W2 Attention 提议层 | `attention/wake` + 测试 | 实现 `WakeAttention` 状态机/`WakeRuntime` 有界队列：来源校验、同事件合并、冷却、优先级、过期、撤销接口、数量/预算上限、reset；假时钟验证重复信号不重复产出、冷却抑制、过期丢弃、跨世代清空、有界不阻塞。 |
| W3 Agent 最小自主查询与通道 | `agent`（runtime/session/context 与提示词）+ 测试 | 增加 `QueryTrigger`、`EnvironmentQueryChannel` 端口及 `AgentPublicChat` 实现，复用串行查询通道；自主回合无玩家行、独立触发事件、可沉默/发言/完整 PUBLIC_CHAT 工具、generation 中止；假模型/假工具测试断言通道忙时返回 BUSY、`onSettled` 触发、工具可见性与玩家公屏一致、不产生玩家身份事件、无注意力类型 import。 |
| W4 唤醒桥与 Forge 装配 | `agent-integration/wake`、`platform/forge`（上下文/事件/生命周期）+ 测试 | `AgentWakeGateway` 把提议转 `QueryTrigger` 经通道提交，校验激活/绑定/世代，忙闲挂起与查询结束后重验，三态日志；Forge 装配持有 `WakeRuntime`/`WakeSink` 并连接网关，tick 推进、绑定/停服清空；假提议源验证不打断当前查询、停服/换绑后迟到信号无效。 |
| W5 首个真实来源（attention 内） | `attention/wake` + `attention/gaze` 最小接线/测试 | 接入 `attention.gaze.onset`：只在 gaze onset 状态边沿发一次，重复帧不重发，冷却/过期生效；不新增截图或世界读取。 |
| W6 钩子补唤醒 | `an-hook`（后续，待 Hook S01 接 Forge 后另立任务单） | 把 Hook 信号出口接到唤醒通路：钩子只产出信号，由 Forge 装配连接到 `attention/wake` 或桥，不反向依赖 `agent-integration`/`agent`；方式届时定（`an-hook` 自己的 `wake/` 或接入同一 `WakeSignal` 契约），首个用低氧，之后按 [hook/signals.md](../docs/plan/hook/signals.md) 逐个加。 |
| W7 生活化激活（后续） | `agent-integration`/`platform/forge` 生命周期 + 测试 | Agent 激活与在线玩家解耦；玩家公屏回归不变，无人在线时唤醒/生活脉冲可运行并正确落盘；停服/换服关闭。 |

验证命令（从仓库根执行，具体按本机 Gradle/JDK 配置调整）：

```sh
./gradlew --offline --continue --max-workers=2 \
  :attention:test :agent:test :agent-integration:test \
  :platform:forge:test
git diff --check
```
