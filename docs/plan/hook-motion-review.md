# Hook 与 Behavior 同帧调度复核

[回到派工入口](experience-hook.md) · [现行任务机制](../task-scheduling.md)

**结论**　保持模块各管队列。当前只有 Behavior 在这条路径提交动作，没有发现必须立刻修的队列冲突。低氧首例只在模块内部测试，禁止修改驱动和接线。S01 及后续调度工作均冻结，等待用户明确批准。下述共用帧入口和 owner 隔离是未来 Hook 也能提交动作时的验收条件。无需让两者共享 `SessionTaskCoordinator`。

## 现有执行链

以下源码相对 `mod/`，省略各工程的 `src/main/java/mcbot/`。

1. `platform/forge → forge/ForgePlatformEvents.onServerTick` 在 END 推进。`an-behavior → aniruf/behavior/runtime/BehaviorRuntime.beforeTick` 刷新绑定与超时。`pending` 空时 `detach()` 仅卸下自己的 driver。外部 slice 占用时让出运行位、保留票据，只有 noOp 可被替换。
2. `BehaviorRuntime.drive` 校验绑定和 driver，调用 `tasks.beginTick()` 和 `tasks.scheduler(BEHAVIOR).tick(...)`，最后 `motion.tick(...)`。任务生存期、排队和抢占由 `:task` 规则管理。`task → task/scheduler/SessionTaskCoordinator` 的 `nextOwner` 每实例从 1 起分配，`ownerFor(origin,taskId)` 返回本实例的映射。两个独立实例可能都返回 1。
3. `an-motion → aniruf/motion/scheduler/AnirufSchedulerTickDriver.tick` 调 `AnirufActionScheduler.apply(sink)`。它按帧分配动作通道，联合申请须全部获选才执行一次。`withdraw(owner)` 按数字移除该 owner 的待选项和同分偏好，不看模块。两个独立队列若直接把各自的 1 投到同一仲裁器，撤销可能误伤。单帧没有获选不产生任务中断。
4. `platform/forge → forge/aniruf/ForgeAnirufSession.tick` 通过一个 driver 收集 `AnirufTickSink` 输出。`ForgeAnirufSessionTickCommit.commit` 再由 `AnirufControlResolver.resolve` 解析控制、暂存移动、接收活动、提交脉冲、推进活动。玩法不能直接操作原生玩家或再次提交。

## 启用动作前的测试

[共享卡](experience-hook-shared.md)中的动作接线要用同一绑定的假时钟、两个独立来源、可计数 sink 验证下表。仅在获准动作范围内推进，各来源保有自己的任务状态。可在会话装配边界分配仲裁 ID，将来源、队列实例和本地 owner 映射为同一仲裁范围内稳定且唯一的值。提交、撤回和释放使用同一映射。

| 场景 | 可观测通过条件 |
| --- | --- |
| 只有 Hook 有动作 | Behavior 空闲卸载不阻断 Hook。有效帧仍有一次驱动和一次仲裁。两边空闲不抢占外部 driver。 |
| 同帧同通道竞争 | 两个队列各推进一次后只 apply 一次，只有获选回调执行。落选任务未取消、未报成功，下一帧仍能参选。 |
| 异通道与联合申请 | 不冲突时可共同生效，联合申请缺一个通道则零回调，释放的通道可重新竞选。 |
| 两个本地 owner 都为 1 | 先撤 Hook，再交换来源复测。另一方待选项、同分偏好和队列均保留。 |
| slice 接管后交还 | 不覆盖外部 driver，不重复提交，不沿用上一帧动作，交还后仅恢复仍有效的票据。 |
| 解绑、同 UUID 重绑、关闭 | 撤销本绑定全部待选、映射和订阅，迟到回执无效，重复关闭安全，新绑定不继承偏好。 |

如果当前装配只能在 Behavior 有任务时调用 apply，保持 Hook 只输出候选。先将两方的推进与最终仲裁分开并完成上述测试，再开放真实动作。禁止复制两个各自对同一帧 apply 的 driver。
