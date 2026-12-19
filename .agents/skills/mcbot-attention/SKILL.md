---
name: mcbot-attention
description: >-
  改 attention，或讨论采样、展示、唤醒、视觉交付、词图时使用。
  设计讨论以 attention/README.md 为准。Attention 提议唤醒，Agent 决定是否发起请求。
---

# Attention

改 `attention` 前 Read [attention/README.md](../../../attention/README.md)。

采样、展示、唤醒分开。Attention 维护对象、任务、事件之间的加权关系，判断什么变化值得交给模型、为什么等不及、何时失效。它不使用神经网络，也不决定移动是否重规划。

Agent 决定何时发起请求、实际递交什么。`:agent` 不 import `mcbot.attention`。提议经 `agent-integration` 适配，见 [mcbot-agent](../mcbot-agent/SKILL.md)。

README 里「工程清单还没有 `:attention`」已与 [settings.gradle](../../../settings.gradle) 不符。有没有采集器和 wake API，以源码为准。

进一步计划（未当作现行契约）：

- [vision-delivery-plan.md](../../../attention/vision-delivery-plan.md)
- [word-graph-plan.md](../../../attention/word-graph-plan.md)
- [idle-gaze-plan.md](../../../attention/idle-gaze-plan.md)
