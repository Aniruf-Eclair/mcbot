# 正式截图与高威胁信息交付计划

普通观察采用 `per-head-motion-384x216.png` 的布局。高威胁时，已有授权的模型请求优先收到带来源、时间和缺口的结构化事实。仅当同一次请求中的同帧参考图已经就绪、仍有效且预算有余量时才附图。高威胁分支的等图预算为零。两种模式共用证据和权限校验，分开决定信息如何送达。

本文以 `main-refactor` 的 `baf9600ce` 为核查基线。改动落在现有内部观测、交付和截图路径。MCP/Lua 工具、对外参数、调用权限、游戏动作、部署和触发请求的条件沿用现有行为。按 [A/B 目录](../docs/module-structure.md)、[模块职责](../docs/module-boundaries.md)和[平台边界](../docs/platforms.md)实现。

查询入口与当前请求交付的分界见 [Agent 查询帧与环境唤醒](../docs/plan/agent-query-frame.md) §2。

## 当前生产接线

| 入口 | 已有行为及本次接点 |
| --- | --- |
| Forge 装配 | `ForgePlatformEvents.onServerStarted` 先装配 `ForgePlatformContext`，再把 `agentVision()` 交给 `AgentServerBootstrap.installCurrent`，经 `AgentWorkspace` 绑定模型工具入口。Forge context 的 idle 回调推进查询队列与 `PassiveSenses`。专用服务端没有本地截图 renderer，当前 `AgentVision` 为 `null`。结构化入口因此需要独立于图片对象。 [生命周期](../platform/forge/src/main/java/mcbot/forge/ForgePlatformEvents.java) · [上下文](../platform/forge/src/main/java/mcbot/forge/entity/ForgePlatformContext.java) · [Agent 装配](../agent-integration/src/main/java/mcbot/agent/integration/lifecycle/AgentServerBootstrap.java) · [工作区装配](../agent-integration/src/main/java/mcbot/agent/integration/workspace/AgentWorkspace.java) |
| 主动观测 | `PerceptionMcpController` → `PerceptionSurvey` 按已授权的 `sections` 采样，再经 `McpToolDispatcher.callTrustedModelView`、`AgentToolExecutor.publicView`、`AttentionFocus` 投影模型回执及 `VisualSample`。`AgentToolExecutor.takeImage` 一次性消费与回执字符串对象身份匹配的样本。只读 `visible` 时不会隐式读全包，`inventory` 和 `equipment` 各有实际采样分支。 [感知入口](../an-perception/src/main/java/mcbot/aniruf/perception/mcp/PerceptionMcpController.java) · [采样](../an-perception/src/main/java/mcbot/aniruf/perception/survey/PerceptionSurvey.java) · [派发](../mcp/src/main/java/mcbot/mcp/dispatch/McpToolDispatcher.java) · [图像入口](../agent-integration/src/main/java/mcbot/agent/integration/mcp/AgentToolExecutor.java) · [投影](src/main/java/mcbot/attention/focus/AttentionFocus.java) |
| 被动观测 | `PassiveSenses` 在剩余 tick 时间内查询视野与威胁，发布脱离现场的 `PassiveFrame`，其中有当前评估和历史警觉。`IdleVision` 目前将联系人投影为类型、位置、敌对状态并写入 `SightWindow`，没有保存完整威胁评估，也没有维护已编码 PNG。`AgentVision.passiveImage` 是供首轮已授权请求调用的按需截图，发送成功后才记已展示。 [被动采样](../an-perception/src/main/java/mcbot/aniruf/perception/survey/PassiveSenses.java) · [被动事实](../an-perception/src/main/java/mcbot/aniruf/perception/survey/domain/PassiveFrame.java) · [适配](../agent-integration/src/main/java/mcbot/agent/integration/mcp/IdleVision.java) · [首轮图像](../agent-integration/src/main/java/mcbot/agent/integration/mcp/AgentVision.java) |
| 截图与绘制 | `AgentVision` 现用 512×288 请求，查询 worker 最多等待截图 550 ms、单次服务端校验 150 ms。`AnirufVisionQueries.screenshot` 从 `VisionCapture` 走 Forge 本地 renderer。render 线程离屏画场景并读回颜色与 ID，缺 ID 时可能走深度近似。encoder 对可见引用向 server 线程复查威胁，现有后台等待上限 250 ms。其后执行自定义 `VisualEncoding` 或旧方案并编码 PNG。现有 `ForgeVisionImage` 在 painter 之前受旧编号放置与实体上限限制。 [调用与合帧](../agent-integration/src/main/java/mcbot/agent/integration/mcp/AgentVision.java) · [Aniruf 入口](../aniruf/src/main/java/mcbot/aniruf/vision/AnirufVisionQueries.java) · [采集契约](../platform/api/src/main/java/mcbot/platform/api/entity/vision/VisionCapture.java) · [Forge 队列](../platform/forge/src/main/java/mcbot/forge/entity/vision/ForgeVisionCapture.java) · [读回](../platform/forge/src/main/java/mcbot/forge/entity/vision/ForgeVisionCaptureClient.java) · [威胁复查](../platform/forge/src/main/java/mcbot/forge/entity/vision/ForgeVisionThreats.java) · [编码](../platform/forge/src/main/java/mcbot/forge/entity/vision/ForgeVisionImage.java) |
| 图片替代与预测 | `VisualCoverage.reliable` 现校验像素数量、类型与合帧时钟，`covers` 对已变化和威胁行返回 false。`AgentVision.pair` 还会验证 `reference_id`、对稳定普通项尝试缩短文字，并在历史可用时计算运动趋势，`ForecastOverlay` 绘制固定 4 刻的虚线预测圈。预测圈和实测运动箭头各有用途。 [覆盖](src/main/java/mcbot/attention/visual/VisualCoverage.java) · [绘制](src/main/java/mcbot/attention/visual/encoding/VisualEncoding.java) · [预测算法](src/main/java/mcbot/attention/algorithm/spatial/MotionForecast.java) · [预测绘制](src/main/java/mcbot/attention/visual/ForecastOverlay.java) |
| 模型请求及供应商 | `ToolCallRunner` 会在 `reserve`、`preview`、`refit` 处理回执容量，`QueryLoop` 先形成并校验窗口，再尝试 `takeImage` 或首轮图片。当前不能假设原始事实都撑到取图阶段。`ModelImages` 校验 PNG、caption 和预算。`ChatCompletions` 仍按已解析模型能力剔除图片，summary 不带图。协议分别为 OpenAI 兼容 `image_url`、Google `inlineData`、Claude base64 `source`，沿既有适配发送。 [执行与回执](../agent/src/main/java/mcbot/agent/runtime/ToolCallRunner.java) · [主循环](../agent/src/main/java/mcbot/agent/runtime/QueryLoop.java) · [窗口](../agent/src/main/java/mcbot/agent/context/ConversationWindow.java) · [图片预算](../agent/src/main/java/mcbot/agent/provider/ModelImages.java) · [供应商入口](../agent/src/main/java/mcbot/agent/provider/ChatCompletions.java) · [OpenAI](../agent/src/main/java/mcbot/agent/provider/OpenAiCompatClient.java) · [Google](../agent/src/main/java/mcbot/agent/provider/GoogleHttpClient.java) · [Claude](../agent/src/main/java/mcbot/agent/provider/ClaudeHttpClient.java) |

`ThreatAssessment` 的评估、紧迫度和置信度是相对分值。其 `vigilance` 表示有历史警觉而当前没有威胁评估的重新观测对象。渲染结果的 `VisionCaptureMark.threat` 则来自服务器对目标意图的复查，允许未知。保留这两种信号的来源，尤其避免把后到的复查反写为早先帧中的意图。 [威胁评估](../an-perception/src/main/java/mcbot/aniruf/perception/threat/ThreatAssessment.java) · [风险字段](../an-perception/src/main/java/mcbot/aniruf/perception/threat/domain/ThreatResult.java) · [图像标记](../platform/api/src/main/java/mcbot/platform/api/entity/vision/domain/VisionCaptureMark.java)

## 决策、时序与回退

```mermaid
flowchart TD
    A[已有授权请求或工具结果] --> B[取得已观测且有权限的主动或被动事实]
    B --> C[绑定与时间校验、威胁模式、预测可用性]
    C --> D[在回执预览和窗口截断前保留结构化事实]
    D --> E{本轮模式}
    E -->|高威胁或已有风险线索但关键信息未知| F[只检查同一请求的已就绪同帧参考图]
    E -->|普通| G[预检权限、剩余预算和采集条件，至多一次按需截图]
    F --> H[发送前重验绑定、模式、事实与图像关联]
    G --> H
    H --> I{图像可用且预算有余}
    I -->|是| J[同一模型请求发送事实与一张图]
    I -->|否| K[同一模型请求发送事实]
    J --> L[按现有交付结果记账并释放帧]
    K --> L
```

- **判定点**置于任何排队、读回、等待图片之前。主动观测通过生成已授权 `VisualSample` 的可信回调，同时携带类型化威胁事实，早于 `AttentionFocus` 隐去重复项和 `ToolCallRunner` 预览。首轮取 `IdleVision` 当前已有的授权快照，不能先叫 `initialImage` 再从像素判断。结构化入口独立于 `withImageInput`、`offersImageEvidence` 和供应商图像能力。纯文本模型、专用服务端和图片总开关关闭时仍可交付有授权的高威胁事实。
- **当前确认、未知、残余警觉**分别表示为显式状态。高威胁条件由感知模块给出可复核的当前证据，比如可信锁定、当前攻击证据，或者近身或快速接近且风险评估较高。高威胁阈值先用同一 `ThreatAssessment` 对照样本标定，长期警觉衰减和物种默认敌对各自保留语义。过期、视野覆盖不全、解绑、空结果及冲突都要给出原因。已有可信风险线索而关键信息未知时，结构化优先、零等图并传递 `unknown`。普通请求缺少某个风险字段且没有高威胁或其它可核实的风险线索时，仍可通过普通截图预检。低置信度或历史警觉可保留在结构化注意事项中，禁止标成当前攻击。
- **模式升级**由独立的更新事实触发。在普通分支排队后、请求发送前出现可信高威胁时，立即停止等图，释放或尽力取消未完成的普通采集，旧结果不占新事实预算。已拿到且同一观测编号的参考图可重新做资格判断。只有更晚的图像意图复查命中时，按其实际服务端时钟记作后到升级信号，依据授权决定是否随当前尚未发送的请求呈现。旧视野和更晚状态都不得合成为没有发生过的同帧版本。发送之后收到的事实只能供下一次既有授权请求使用。建议降级要求新的有效观测确认风险解除，连续样本数量待标定。
- **零等图**只非阻塞检查本请求是否合法地持有已就绪参考版本。高威胁分支新增截图数为 0，禁止调用 `AnirufVisionQueries.screenshot`、挂等待 future、调 `AgentVision.render/passiveImage` 的现有等待路径或发后台补图。计数区分进入高威胁前已获授权的普通采集和升级后的新增采集。当前代码没有可直接复用的同帧 PNG，首阶段允许高威胁全走纯结构化。后续若要附图，只能复用本轮已经采集、已经通过参考布局编码且已经就绪的成果。参考版本可在普通采集持有的同一次读回上按预算准备，高威胁分支自己不转码。禁止预取截图、重拍、按上一轮场景补图或拿历史图片当当前参考。
- **失败与预算**按图像资格单独处理。无 renderer、无权限、超时、遮挡、缺 mask、GPU/编码失败、过大 PNG、模型禁图、caption 不合法或选中包已过时均直接用保留的结构化请求。普通按需图只在预算与剩余时限允许时使用，并通过一条统一截止时间避免 550/150/250 ms 分支串联。文本窗口不足时先回收常规重复信息、普通说明和历史，再移除图片。核心事实最小包仍放不进窗口时使用现有预算失败出口，保证不会发送一个被截断却看起来完整的高威胁结果。错误、取消和重试不得触发第二次截图或重做工具动作。
- **生命周期与权限**保留当前 `ToolCatalog`、模型可见性、`callTrustedModelView` 和玩家授权的共同门槛。公屏、直连、Lua、外部 MCP 和供应商 summary 分别沿其既有入口隔离。被动观察可形成事实记录，但不会自主唤醒、创建新模型请求或旁路授权。请求取消、切换工具目录、换人、换维度、死亡、重绑或停服时清空关联槽，不给下一轮重放。 [内部执行端口](../agent/src/main/java/mcbot/agent/runtime/port/QueryToolExecutor.java) · [公屏请求保护](../agent/src/main/java/mcbot/agent/runtime/PublicChatQuery.java)

## 结构化事实先于裁剪

在 Agent 侧消费一个模型供应商无关、有明确上界的内部事实载荷。主动观测用受信任的执行身份及本次带权限的结果生成，首轮用获准读取的最新被动事实。数据字段只从已拥有的证据产生。解析 wire JSON 可否决被删掉或重复的引用行，不能作为信任来源。原结果及发布状态的变更通过内部端口传递，MCP/Lua 的 DTO 和外部工具契约照旧。

| 必保字段 | 来源及校验 |
| --- | --- |
| 观察范围、维度、观察时钟和相机 | 每份证据标明来源和自己的时钟域。有同帧 eye、绝对 yaw/pitch 时公开需要的值，单位视向按 Minecraft `(-sin(yaw) cos(pitch), -sin(pitch), cos(yaw) cos(pitch))` 求得。角度转弧度后计算，向量以世界 XYZ 表达。不要把世界视向当作实体速度。 |
| 威胁、风险与可操作引用 | 当前确认、高风险触发依据、未知限制、观察距离与风险评估分值分开。实体坐标、相对位移和实测速度记录各自观测来源、单位、取样刻及数据质量。警觉单列，未知射程或当前未确认的意图保留缺口。图像编号每帧刷新，只作对照。只可转交已有 `SceneReferenceResolver` 签发、本次仍合法且回执行匹配的 `reference_id`，绝不把内部 UUID、雷达点或群号当操作引用。 [引用解析](../an-perception/src/main/java/mcbot/aniruf/perception/scene/SceneReferenceResolver.java) |
| 可用物品、风险与缺口 | 有权限且已采样时，保留与当前处置有关的药品、食物和装备的物品 ID、数量、原生槽号、热栏选中槽及其时钟。可用性来自能力所有方确认的状态。只有通用药水 ID 时不推断具体药效。背包未请求、过期或无权限均显式记录，不把空列表当没有药品。仅授权 `visible` 不触发背包读。 |
| 变化与当前任务 | 保留可信的新威胁、接近、停下、目标变化，以及有授权的已知任务阶段、当前受阻或相关中断证据。量测时间不同就分开标注，并保留来源的原始完成状态。复用经校验的移动回执和能力结果，背包或观察变化不能改写动作回执。 [移动回执校验](../agent/src/main/java/mcbot/agent/tool/MovementReceipts.java) |
| 预测及有效期 | 每次对可用的已采样历史做资格检查。即使没有图片也报告 `unavailable` 或带来源刻、时间范围、有效期和置信依据的预测。当前实测速度不填入未来位置。图或预测删除不影响以上事实。 |

主动回执有两个保留点。`ToolCallRunner.reserve` 在执行工具前，按已授权的工具能力为可能出现的结构化最小包保留空间。工具返回后，从可信回调取得实际事实与风险，再进入 `run/preview`，`refit` 重新拟合时沿用已验证的事实块。现有 `ToolReceiptPreview` 的普通截短逻辑只对可裁剪字段使用。`QueryLoop` 在 `queryWindow` 和 `guardModelRequest` 前后检查必保块的覆盖，核算剩余发送预算后再考虑图片。首轮把同类结构化块放在已授权的当前请求，绝不伪造用户消息、工具调用或工具回执。图片只当附件，`VisualCoverage.covers` 与 `AgentVision.pair` 当前的稳定普通行压缩不得作用于高威胁事实、变化、任务、合法引用和库存。普通观察也保留上述关键数据，允许压缩经验证的普通重复项，测试最终实际发送的请求体。 [预览器](../agent/src/main/java/mcbot/agent/runtime/ToolReceiptPreview.java)

以下示例用 03 帧的实测值展示结构化格式，假定本请求已有一张合格的同帧参考图。`delivery` 是验收用的交付策略例值。样本已记录三只尸壳的 `threat=true`，没有记录 `ThreatAssessment` 的当前分值、任务事实、已签发引用或同帧背包。示例不替正式风险规则定级。无图时省略 `image_id`，用其余观测字段保留事实。图像就绪后仍须通过权限与预算校验，才会进入下方 `attached` 状态。

```json
{
  "delivery": "structured_first",
  "observation": {
    "key": "03-512x288",
    "dimension": null,
    "server_sequence_tick": null,
    "render_client_world_tick": 99854,
    "intent_server_world_tick": 99854,
    "eye_world_xyz": [-2.5, -58.38, -0.5],
    "yaw_deg": 194.0625,
    "pitch_deg": 5.625,
    "view_unit_world_xyz": [0.241810, -0.098017, -0.965360]
  },
  "threats": [
    {"image_id": 1, "type": "minecraft:husk", "intent": "confirmed", "risk_score": null, "distance_blocks": 8.98, "delta_from_eye_world": [-2.8215, -0.645, -8.5], "render_velocity_world_blocks_per_client_tick": [0.060872, 0, 0], "reference_id": null},
    {"image_id": 2, "type": "minecraft:husk", "intent": "confirmed", "risk_score": null, "distance_blocks": 11.96, "delta_from_eye_world": [6.05, -0.645, -10.3], "render_velocity_world_blocks_per_client_tick": [0, 0, 0], "reference_id": null},
    {"image_id": 3, "type": "minecraft:husk", "intent": "confirmed", "risk_score": null, "distance_blocks": 6.21, "delta_from_eye_world": [4.6223, -0.645, -4.1], "render_velocity_world_blocks_per_client_tick": [0.035970, 0, 0], "reference_id": null}
  ],
  "risk_source": "server_intent_check_matched_to_visible_marks",
  "risk_limit": "assessment_fields_not_sampled",
  "change": {"status": "not_available", "reason": "no_aligned_continuous_samples"},
  "task": {"status": "not_sampled"},
  "self_items": {"status": "not_sampled"},
  "prediction": {"status": "unavailable", "reason": "no_aligned_continuous_samples"},
  "image": {"status": "attached", "role": "reference_only", "observation_key": "03-512x288"}
}
```

### 帧身份、坐标与预测

- 服务端 tick 序号、维度 `gameTime`、客户端渲染 `gameTime`、威胁或背包采样的服务端世界刻及 `nanoTime` 耗时各自标注。服务器与客户端当刻观测按现有有效性检查核对同世界、维度、观察者、姿态、采样序列及帧 ID。重用同 UUID 仍要识别换绑世代。允许的时钟偏差只给有明确来源与可验证映射的数据，不能替代同一个观测编号。`VisualCoverage` 当前的 ±4 刻是覆盖条件，不能将两个不同观测改称同帧。明确 ROI、裁剪缩放和左上像素坐标，眼到目标中心为显示距离，玩法攻击距离仍由感知或战斗能力定义。
- `AgentVision` 现有 `MotionForecast.estimate` 需要同绑同对象、类型一致、前后 4–6 刻采样间隔、姿态和当前样本的有限度对齐。相对位移预测至少依赖连续三份合格观测和一致的速度，并明确 `HORIZON=4`。新流程从已经获得的有限历史尝试资格检查，沿同算法给出输出或失败原因。缺渲染独立对照时允许报告未验证，不补造 `renderedOrigin` 或用另一时钟的速度冒充。 [历史窗口](src/main/java/mcbot/attention/observation/SightWindow.java)
- 实施第一阶段以固定 4 游戏刻的预测能力为上界。同帧实测箭头每次都从测量速度产生，两个显示模式都不会叠第二套方向箭头；已可用的预测进入结构化信息，旧 `ForecastOverlay` 虚线圈留给既有或单独确认的表现路径。置信依据区分历史连续、高一致和局部可见，除非已做校准不要展示概率。遇遮挡、速度突变、目标换绑、长缺口、异常加速度等降级失效。延迟补偿是独立后续工单，需要采样到实际发送的延迟分布、世界时钟推进与掉帧数据再设计，不能把 4 刻扩展为请求完成时的位置。任何分支均不等历史、不延长采样、不跑实体模拟补证据。

## 画面与真实自身物品

### 普通观察定稿

最终视觉依据是 `per-head-motion-384x216.png`，以该尺寸做默认验收。保留整幅同帧实景。顶部单行无底写 tick 与世界坐标单位视向，示例为 `T99854  世界视向 XYZ (+0.242,−0.098,−0.965)`。逐字形取原图亮度做浅亮文字反差，亮区只加细暗边。主体没有位置向量面板、矩形底色或长引线。最近至多三只当前可见威胁优先单标，按证据从已有 Attention 选择其它必要高关注项，在同一画面总预算内去重。通过所有权与布局校验的每个单标对象在头部上方显示一行编号、可信中文种名与格数，如 `1 尸壳 9格`。逐只标签只用于威胁和已有证据支持的高关注对象。友善生物默认无标签、距离和描边。实体名称用可信类型本地化，未知字形退回短编号，不能把自定义实体名作为系统事实。

- **像素与方向**仅给有可信威胁且 ID mask 拥有的可见边缘绘细红轮廓。背景和遮挡部分保留。先确定同帧标记再画，不依赖默认 `ForgeVisionLabels` 的排位，绘制失败不额外开第二次读回。`VisionCaptureMark` 当前只有渲染原点、中心和速度，缺目标眼位。可用同帧可见头部掩码保守估计眼高，箭尾必须取样确认属于该实体。渲染捕获能给出同帧可信眼位时才优先用它，仍须验证 owner。无可靠头部、缺 mask、速度未知、静止或箭头图上太短时省略。箭身连续离开头部，细浅蓝线和小箭头，长度随真实速度适度钳制。速度沿同帧投影在实体点求屏幕切向，透视除法后取方向，姿态方向和未来位置不作为替代。03 帧验收对照为 1、3 有箭头，2 静止无箭头。 [标记](../platform/api/src/main/java/mcbot/platform/api/entity/vision/domain/VisionCaptureMark.java) · [掩码](../platform/forge/src/main/java/mcbot/forge/entity/vision/ForgeVisionMask.java)
- **远群**使用已有 `EntitySet`/`GroupQuery` 聚类语义。`ContactView.Group` 只有规模、计数、圆心等汇总，不能反推出成员。若已有可信且同帧的成员映射，先取本帧可见并有授权的子集，再用现有聚类逻辑或既有分组对该子集求圆心和数目。成员映射缺失则在验证可见、去掉单标后的集合上复用同一个聚类入口。排除单标目标和重复跨群成员，离群个体不凑组。只画投影有效的群圆心与可见数量，不让附近查询的遮挡成员、群方向或未经验证的历史改变图上分组与结构化结果。 [分组投影](../an-perception/src/main/java/mcbot/aniruf/perception/survey/ContactSurvey.java) · [公开分组字段](../an-perception/src/main/java/mcbot/aniruf/perception/survey/domain/ContactView.java) · [聚类入口](../platform/api/src/main/java/mcbot/platform/api/entity/entitySet/EntitySetBootstrap.java)
- **雷达**在眼位与绝对朝向基底下将同帧已验证的世界相对 XZ 映射到以观察者正前方为上的平面。保护视野中心，按 owner 像素、威胁高权重、标签与箭头边界评分选位置，预留相机短行和底部槽栏。不够空间先缩小，再省略雷达。验收要求在 03 帧画面遮盖零威胁及零标注像素，并用换位或合成掩码证实位置能变化。同一帧的雷达点号只作观察，不能赋引用。

### 高威胁参考图

`per-reference-256x144.png` 只用于早期参考图的密度和尺寸对照。正式样式的顶部统一改用世界单位视向，实体方向统一采用普通版的从头部发出的细浅蓝实测箭头，去掉旧 yaw/pitch 角度行和旧的粗箭头。保留同帧实景、必要威胁编号和可信可见边缘，省去雷达、热栏、物品栏、坐标面板和预测圈。尺寸只是候选，受逻辑画布、PNG 字节、文字可读性和模型预算约束。图与高威胁事实采用相同 observation ID 和编号，没有对齐时纯文字。图说明清楚标成参考，一张图不能占用额外轮次。

### 热栏和背包只用绑定伙伴

原型底部的九格裁片和测试背包是展示布局。正式图按绑定 `AnirufRef` 的授权快照绘制原生布局轮廓，热栏槽号 `0–8`、主背包原生槽号 `9–35`，保留已知选中槽、关联图标、名称和数量。Forge 当前 `renderLevel` 的离屏场景没有伙伴热栏，不能从本地真人 `game.player`、其他玩家、截屏目录、原型 PNG 或测试清单抽取。经 `AnirufBackpackAccess` 与 `AnirufBackpackQueries` 复用平台读取，重用 `PerceptionSurvey` 在已请求 `inventory` 时投影的 `LoadoutView.Inventory`。附加 HUD 不产生读权限或额外读取。若需要以 `equipment`、热栏与 `inventory` 各有不同授权边界的快照，先核对现有端口，不能以读全包代替。 [背包契约](../platform/api/src/main/java/mcbot/platform/api/aniruf/inventory/backpack/AnirufBackpackAccess.java) · [查询](../aniruf/src/main/java/mcbot/aniruf/backpack/AnirufBackpackQueries.java) · [Forge 读口](../platform/forge/src/main/java/mcbot/forge/aniruf/inventory/backpack/ForgeAnirufBackpackAccess.java) · [对外投影](../an-perception/src/main/java/mcbot/aniruf/perception/survey/domain/LoadoutView.java)

应对项与恢复项按可信物品事实筛选，规则归使用物品的能力维护。侧栏最多每侧 4–5 格，优先补有当前处置价值的项目。槽号是原始槽号，不能为了布局重编号。图标由 Forge 在安全线程从真实 MC 资源生成或取得预先准备的只读缓存，renderer 背景线程只消费分离的像素。资源重载时清理缓存，缺图标用文字，背包未授权或不可验证时省略该区，受保护的结构化缺口仍明确。保持技能、服务器和用户既有权限，公开图片和 JSON 只带需求和授权所及的物品，隐藏 NBT、书名、其他私有栈数据。使用物品及换槽仍需已有动作权限和当前状态核实。

## 实施工单

按顺序交给实施者，每单一项可独立验收的目标，按仓库约定完成代码单独提交。开始前读取 [handoff 固定头](../../.cursor/skills/mod-work-handoff-snippet.md)及本计划引用规范。生产依赖仍按 `Forge → agent-integration → agent/attention/aniruf/an-perception`、`玩法 → platform/api`。`:attention` 现有生产依赖为 `:common` 和 `:workspace`，以分离的事实/图像布局入参接收数据，由装配层桥接，避免为了聚类、背包或授权引进反向工程依赖。`:agent` 维持协议无关的结构化载荷，避免 import Forge、Attention 算法或玩法实现类型。跨模块载荷按所在 B 的 `domain/` 和信息注解规范定义，需要更改公共契约时先提交最小签名方案及调用者影响供确认。

| 工单 | 维护方与允许改动面 | 依赖及验收 |
| --- | --- | --- |
| 1. 可独立交付的观测与模式 | `an-perception/survey`、`threat` 维护同一份当前评估与警觉状态，`attention/information` 或 `focus` 保持受保护的来源，`agent-integration/mcp` 投影授权中的主动及被动事实。先接已存在的采样。 | 无截图依赖。当前、旧警觉、未知、后到复查四类分别可测。含覆盖限制与来源刻。`visible` 请求确认背包读次数为 0。专用服务端或无图能力能取得合法结构化事实。新最小载荷或新风险阈值需先和用户核对。 |
| 2. 查询优先级和供应商交付 | `agent/runtime` 的 `ToolCallRunner`、`QueryLoop`、其内部端口与 `agent/context` 固定最低事实预算。`agent-integration/mcp` 校验同请求/同帧引用和可用参考图。`agent/provider` 只增加必要的最终载荷校验和测试。 | 依赖工单 1。高威胁分支在采集延迟或失败的测试中，新增采集调用数、等待时间、额外模型请求均为 0。模拟普通截图已在途后再升级，严格分别计数。窗口收缩后核对必保字段。外部 MCP/Lua/summary 入口无串图。 |
| 3. 快照与画面 | `attention/visual`、`visual/encoding` 实施普通画面和参考画面。`platform/forge` 的 `entity/vision` 改造被旧标签丢掉的可见资料，保护真实 mask 和恢复渲染状态。`agent-integration/mcp` 负责给编码器注入同帧分离数据，Forge 装配保护停服换绑。 | 依赖工单 1、2。本地固定原帧、合成掩码和部件测试达到下方画面验收。独立核对默认截图、缺 mask、无 renderer、帧上限、资源重载。真实插件路径的兼容证据不足时不得替换外部工具输出。 |
| 4. 自身物品 | `aniruf/backpack`、`an-perception/survey` 复用已有物品载荷。`platform/forge/aniruf/inventory` 和视觉资源侧提供可信素材，`agent-integration/mcp` 把授权快照交给编码和结构化投影。 | 依赖工单 1–3。验证拥有和缺少授权、过期、选中槽变化、药效未知及未采样。图像关闭也能交付真实且已授权的相关物品事实。 |
| 5. 预测可用性 | `attention/algorithm/spatial` 负责趋势资格和失效，`agent-integration/mcp` 关联已有样本并向 Agent 提供可用性及来源。 | 依赖工单 1–3，按顺序执行。验证同绑连续历史、短断档、长断档、冻结和突然转向，以及没有截图的纯结构化分支。采样和等待计数证明没有为预测增加取样。 |
| 6. 总体验收和回滚 | Forge 装配与 Agent 请求链维护方共同核对端到端假供应商记录、测试日志与安装包。实现者沿现有开关或最小内部配置保留回退入口，配置细节需确认。 | 依赖前五项。回退普通图时仍守高威胁零等图与事实保留。若整体需停用新交付，保留既有纯文本路径。由用户控制游戏重启，计划不包含部署或在线请求。 |

### 线程、预算与观测

- 服务端线程仅做已有预算内的现场取样、校验和轻量发布。client render 线程仅操作原生画面和小规模读回，资源访问在其既有允许边界完成。构图、聚类、轨迹分析及 PNG 编码用有界后台执行，不能携带游戏世界对象到 worker。沿用 Forge 单请求在途约束。拥塞时丢掉可选图像并释放临时 buffer，服务端 tick、不参与工作的渲染帧和高威胁请求均不得阻塞。切换策略不重入原生渲染，也不自动把独立服务端迁到本地 renderer。
- 普通模式候选预算以 `384×216` 作为画面基线、参考以 `256×144` 作为可读性基线，用现有 `ModelImages` 和供应商预检核算。当前按 512 像素分块的 token 估计意味着较小 PNG 不一定降低 token 预留。普通模式可用剩余延迟、PNG 及 base64 请求体大小和窗口作为可选附图门槛。建议把普通整段等待的 `250 ms` 作为一个测试点，以实际 P95 和成功率决定上限。高威胁路径不在图片准入处调用 `get/join` 或等待新校验，异步校验结果未就绪即无图。开始时保护一条请求内的结构化最小包，再使用剩余预算考虑图片。编码前后记录耗时和有限状态，最终供应商请求用模拟客户端检查。
- 日志字段使用请求关联标识、模式及原因、帧编号、时钟差、预算舍弃项、采集及编码耗时、服务端验证耗时、PNG 字节、丢帧原因、候选雷达重叠得分、结构化事实计数及实际附图结果。示例和运行日志都不输出 PNG 原始数据、Auth token、原始玩家/实体 UUID 或整包物品。验收比对 p50/p95/p99、队列水位和 tick 开销。启动便高威胁时，截图总调用数为 0；从普通升级时，升级后的新增采集和等图时间为 0。

### 验收和复跑

1. 从 03 帧查实际 owner 归属、截图变换与编号。普通图仅出可信三威胁，1/3 浅蓝箭尾属于自己头部，2 静止不画。新输入用有群、孤立、重复成员、前景遮挡、头部不可见、未知意图和亮暗字形验证。高威胁参考用相同视向和运动标法，无旧角度、额外箭头、热栏和雷达。图片、结构化值与权威观测必须对应。比对候选动雷达覆盖计数，测试位置可重选。
2. 打桩调用链记录 `preflight → reserve → send`，对截图 future 永不完成、高风险分数波动、警觉残留、升档迟到、工具错误、模型校准缩窗、没有渲染、供应商禁图、只读 `visible`、取消/换绑做验证。三家协议的捕获请求体分别证明事实完整、未授权图不出站、没有额外请求，不接受以“日志说已附图”替代 payload 断言。额外断言连续轮次、summary、历史持久化与工具输出不复用图片或当期引用。
3. 模拟两个时钟偏差、长断档和相同 UUID 重绑，测普通图降级与高威胁继续交付。对固定 4 刻可用预测检查估计时钟和失效刻。`ThreatAssessmentTest`、`MotionForecastTest`、`IdleVisionTest`、`QueryLoopTest`、`ForgeVisionCaptureTest` 及现有 provider、窗口、感知、背包、引用回归只使用 mock 或测试夹具。后续实现者从 `mod/` 执行下列命令，Gradle 运行 JDK 与工程 Java 17 toolchain 按本机配置确认。 [平台开发约定](../docs/platform-development.md)

```sh
./gradlew --offline --continue --max-workers=2 \
  :common:test :platform:api:test :aniruf:test :an-perception:test \
  :attention:test :agent:test :agent-integration:test :platform:forge:build
git diff --check
```

程序原型交付目录包含 `RenderPerFrame.java`、`render-per-frame.sh`、`test-backpack-motion.json` 和构图参照 PNG。将样本目录置于本机且显式传到脚本。`03-512x288-raw.png`、`03-512x288-owners.png`、`03-512x288-truth.json` 取自 `run/vision-20261215-181912/encoding-zh/`，需能读取 16 位 mask。参考复跑只用这三项输入，普通原型还需指定另一场截图库的九格截图与本地 1.20.1 资源 JAR。它们只用于布局复验。提供 JDK 17+ 与 Gson 2.10 缓存，必要时从 `PER_GSON_JAR` 指定 JAR。

```sh
cd "$VISUAL_PROTOTYPE_DIR"
frame="$REPO_ROOT/run/vision-20261215-181912/encoding-zh/03-512x288"
PER_HOTBAR_SCREENSHOT="$REPO_ROOT/run/client/screenshots/2026-12-16_08.43.51.png" \
PER_MINECRAFT_JAR="$MC_CLIENT_JAR" \
  ./render-per-frame.sh "$frame" per-head-motion-384x216.png head-motion
PER_REFERENCE_JSON=per-reference.json \
  ./render-per-frame.sh "$frame" per-reference-256x144.png reference
./render-per-frame.sh --verify-radar
./render-per-frame.sh --verify-clusters
```

本期确认的交付是采用普通观察定稿以及高威胁结构化优先。风险阈值及降级样本数、普通图等待上限、实拍参考的最终像素/字节上限、增强物品分类、需新增的内部载荷字段，实施时先以测试和生产路径对照确定，交给维护方确认。只有固定 4 刻的现有预测语义和同帧方向的可核验实现属于本计划，延迟补偿、外部接口、新工具、发版和部署另行确认。
