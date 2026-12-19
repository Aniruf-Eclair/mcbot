# 实施计划与历史决议

- [模块职责与依赖专项排查](module-boundary-audit.md)提供只读任务单、排查分组、证据样例和交付格式。
- [伙伴查询、感知与导航实施计划](aniruf-queries.md)给出 P1 至 P4 的任务边界和验收条件。
- [`move_to` 解耦、倾向寻路与连续步态实施计划](behavior-move-v2.md)定稿分段顿挫与越界耦合根因、职责归位、`RoutePreferenceParam` 评分、去格心滚动执行及 W1a–W3 派工卡（前序 P0–P4 移动诊断与 `walk` 切换已落地，见 git 历史）。
- [地面段交接不停顿（简化折线段顶点）](behavior-move-segment-handoff.md)记录 `MoveSegment` 段顶点 rolling 交接的已约定改法，寻路与 `behavior-move-v2` 范围无关。
- [`BehaviorRuntime` 纯内核解耦与 `MoveBehavior` / `LookBehavior` 归位实施计划](behavior-runtime-decoupling.md)定义 W3 合入后的纯会话调度内核契约、单向依赖红线、Forge 装配迁移及独立派工卡。
- [经验和 Hook 恢复派工入口](experience-hook.md)以两个内部样板为首批，架构审核前冻结 Forge 和后续能力。附[共享接线卡](experience-hook-shared.md)及[同帧调度复核](hook-motion-review.md)。

## 历史决议与构想

约 Dec 11–16 的裁切、交互构想与已落地 P0–P4 移动计划等历史派工已从本目录移除；细节见 `main-refactor` 分支 git 历史。当前开发请从[模组文档](../README.md)进入。
