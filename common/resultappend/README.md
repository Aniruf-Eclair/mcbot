# ResultAppend 设计讨论稿

一次调用漏填了必填参数，能力允许补值，最终执行成功。调用方应能单独取得原始结果，也能在结果前看到“漏填了什么、实际用了什么”。**附加一条参数错误，不会把成功的业务结果改成失败。**

拟在 `common/resultappend` 提供通用的结果附加机制。本文中的类型名和策略均为提案。

## 与 BasicResult 的关系

现有 [BasicResult](../src/main/java/mcbot/common/basic/BasicResult.java) 继承 `BasicParam`。[AnirufResult](../src/main/java/mcbot/common/aniruf/AnirufResult.java) 已实现 `BasicResult`，非 Minecraft 数据也有同一契约，例如 [TokenUsage](../../agent/src/main/java/mcbot/agent/runtime/domain/TokenUsage.java)。

建议让任意 `BasicResult` 都能作为主体，也能附到另一个结果上。主体保留原类型和业务含义。附加关系由本次调用持有，无需给每个结果类增加可变列表。

| 拟议类型 | 职责 |
| --- | --- |
| `ResultAppend` | 描述一条附加关系，携带附加结果、来源和排列约束 |
| `ResultAppendContext` | 在参数绑定与纠正前建立，保留本次调用、子调用和各自收集的附加项 |
| `ResultAppendManager` | 在指定上下文中建立关联、去重、检查循环，分别提供原始主体和有序视图 |

异步派发时显式传递上下文，直到完成、失败或取消时结束收集。即使两次并发调用复用同一个结果对象，也要各自关联。单靠 `ThreadLocal` 无法跨线程跟踪，按对象全局存放也会混入其他调用的数据。若绑定失败、业务主体尚未产生，已收集的说明可交给原有失败处理路径。

## 排列规则与包装器

一条关系中的 `result` 是附加的 `BasicResult`。`position` 指定放在直接主体之前或之后，`priority` 决定同一侧的初始次序，同优先级按收集顺序稳定排列。`filterable` 和 `sortable` 分别决定是否允许后续筛除和重排。前置项仍可允许过滤，高优先级也不自动锁定位置。建议重排只在同侧允许移动的条目之间进行，不能越过固定项。

各使用模块通过包装器构造附加结果并给出默认策略。只要现有的关系字段能表达新策略，新增包装器就无需改动通用层。例如要在结果后补充操作提示，所属能力可以独立新增 `TipAppend`，自行决定提示内容和后置规则。

| 包装器暂名 | 默认位置与优先顺序 | 可过滤 | 可重排 |
| --- | --- | --- | --- |
| `ErrorAppend` | 主体前，排在最前 | 否 | 否 |
| `ToleranceAppend` | 主体前，排在最前 | 否 | 否 |
| `WarningAppend` | 主体前，排在置顶项之后 | 可配置 | 是 |
| `AttentionAppend` | 根据当前关注程度动态决定 | 是 | 是 |
| `TipAppend` | 主体后 | 是 | 是 |

附加结果可以继续带附加项。内部保留父子关系和来源，交付时可按各层的前后顺序展开。建议在一次调用内用来源 `source` 和事件标识 `id` 去重。重复上报同一事件只展示一次，同名的两次事件保留各自标识。建立关系时拒绝指回自身或祖先的引用。

[Attention 的内部 append 工具](../../attention/README.md#内部工具-append-怎么工作) 是这套机制的一个消费者。它可以筛选、排列允许调整的条目并补充相关事实，不能删掉或移动固定的纠错说明。协议展示、权限、脱敏、预算和实际投递由消费方负责。置顶只在允许展示的范围内生效，敏感值可用安全摘要代替。

## 必填字段漏填时怎样保留错误

假设某能力要求填写 `radius`，并明确允许漏填时采用补救值 `12`。这里的字段与数值仅用于举例。

1. **声明规则。** 能力分别声明字段必填、允许缺失时补救、可用的补救值。调用方仍能看到该字段必填。
2. **纠正输入。** 绑定或纠正方在当前调用者可用的字段范围内规范化参数。确认 `radius` 确实缺失后，保留原始输入的缺失状态，在执行参数中填入 `12`。Attention 应把它识别为系统补值，避免误学成模型偏好。
3. **记录错误。** 宽容处理方用 `ToleranceAppend` 包装一份错误 `BasicResult`，记录字段路径 `radius`、原因“缺少必填值”、实际替代值 `12` 和纠正状态“已补值”。在当前调用上下文中将它置顶。
4. **严格校验。** 补齐后的完整参数仍要通过当前调用者的输入约束、绑定校验和能力自身的检查。补救值越界、缺乏授权或其他字段不合法时，沿原失败路径返回，不能执行操作。检查通过才继续执行，并将结果与已收集的说明关联。

本例的有序视图先显示“必填参数 radius 缺失，已采用 12”，再显示业务结果。只取主体的调用方得到原始成功结果。可选字段按约定取默认值无需报错。必填项没有获准的补救值时按缺参处理。显式传入的 `0` 或 `false` 都是已提供的值，照常校验。

## 现有校验链与待议点

- [JsonFieldMeta.required](../src/main/java/mcbot/common/http/binding/JsonFieldMeta.java) 仅将不可空且无默认值的字段判为必填。[JsonEntityBinding.bindField](../src/main/java/mcbot/common/http/binding/JsonEntityBinding.java) 在字段缺失且已有默认值时直接解析并返回。仅设置现有的默认值无法同时表达“必填”和“允许补救”。
- [McpToolDispatcher.dispatch](../../mcp/src/main/java/mcbot/mcp/dispatch/McpToolDispatcher.java) 先规范化参数，再经 [ToolArgumentCorrection.accepts](../src/main/java/mcbot/common/compat/ToolArgumentCorrection.java) 校验。[ToolSchemaMatcher](../src/main/java/mcbot/common/compat/ToolSchemaMatcher.java) 会拒绝缺少必填项的输入，此时还未到工具绑定。建议在确定工具和调用者可用字段之后、这次严格校验之前完成获准的补值，绑定时复用纠正记录，避免同一错误追加两次。

待讨论的细节包括补救规则如何独立于普通默认值声明，显式 `null` 和错误类型能否纠正，以及固定说明与必要回执无法同时放进预算时，消费方如何报告这项限制。
