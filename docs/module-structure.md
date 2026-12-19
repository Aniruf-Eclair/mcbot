# Mod 目录基础结构（A / B 两层）

**本文**为 mod **A/B 目录权威全文**。入口与摘要：[AGENTS.md](../../AGENTS.md) **Mod directory layout**、常驻规则 [.cursor/rules/mcbot-module-structure.mdc](../../.cursor/rules/mcbot-module-structure.mdc)；子代理任务单 **Read first** 须包含本文路径（见 [.cursor/skills/mod-work-handoff-snippet.md](../../.cursor/skills/mod-work-handoff-snippet.md)）。编码与平台边界： [mcbot-mod-architecture/SKILL.md](../../.agents/skills/mcbot-mod-architecture/SKILL.md)、[mcbot-mod/SKILL.md](../../.cursor/skills/mcbot-mod/SKILL.md)。

> **A** = Gradle 子工程 `<A>/`（如 `lua`、`task`、`mcp`、`common`）。  
> **B** = A 内部的一个**能力/子系统**目录（如 `slice`、`scheduler`、`registry`）。
> Java 包名与目录对齐：`mcbot.<a>.<b>.…`，`<a>` 一般与模块名一致（`mcbot.lua.registry…`）。
> `an-<name>` 对应独立的 Gradle 工程 `:an-<name>`，Java 包为 `mcbot.aniruf.<name>.<b>.…`。例如 `an-behavior` 的 `move` 能力位于 `mcbot.aniruf.behavior.move`。

---

先按[职责边界](module-boundaries.md)确定规则的维护方，再按本文选目录。下文 A/B 为逻辑路径，Java 源码位于工程的 `src/main/java` 下。旧 Body 系列仅作伪代码参考。新增能力按当前目标和[模块分工](module-layout-r0.md)设计，历史类名、目录和测试不约束新实现。

## 1. 模块 A 根下有什么

```text
<A>/
  exception/          # 本模块异常（继承 McbotException），可选
  constant/           # 可选：本模块多 B 共用的实现常量（见 §1.1）
  enums/               # 可选：本模块多 B 共用的 Java enum（见 §1.1）
  mcp/                # 可选：对本模块多个 B 做 MCP 侧统一适配（协议视图、schema 补丁）
  lua/                # 可选：对本模块各 B 做 Lua 侧统一适配；无 Lua 面则省略
  common/             # 可选：仅本模块内多 B 共用的代码（不要与 common 混读）
  <B>/                # 若干能力子目录（必须有一个或多个，业务模块禁止把一切堆在 A 根）
  <B2>/
  …
```

| 目录 | 含义 |
| --- | --- |
| **exception/** | 模块自有 `*Exception`，不放到玩法 `domain`。 |
| **constant/**（A 级） | **横切**：仅本模块内多个 B 共用的 `static final`、内部键名、引擎默认阈值等；**不是** `domain/*Param`；**不放** Java `enum`（见 **enums/**）。 |
| **enums/**（A 级） | **横切**：仅本模块内多个 B 共用的 **`enum`** 类型（lane、phase、内部状态机等）；包名 `mcbot.<a>.enums` 或与 B 对齐时在 **`<B>/enums/`**。 |
| **mcp/**（A 级） | 多个 B 共用的协议映射与 schema 补丁。单一能力的工具放在 `B/mcp/`。 |
| **lua/**（A 级） | **横切**：同上，Lua 宿主/wire；`lua` 通常**不需要**再建 `A/lua/`（模块本身就是 Lua 产品）。 |
| **common/**（A 级） | 仅供本模块多个 B 共用。跨模块通过所属能力的契约协作，`common` 只收无具体玩法语义的基础设施。 |

**特例 `mcp`（整个 A 就是 MCP 产品）**

- **不要**在 A 根再建一层同名 `mcp/`。
- A 根：`McpToolContributions`、`McpBindingProvider` 等；若干 **B**：`mcp/annotation/`（`@McpTool`）、`http/`、`rpc/`、`registry/`、`wire/`、`bind/`（薄 `McpInputs`、`SchemaFieldMeta` 将 `@Schema` 适配到 common 绑定）、`dispatch/`…

**特例 `common`（全局内核）**

- B 示例：`aniruf/`、`basic/`、`spatial/`、`http/`（含 `BasicJsonCodec`、`JsonArgumentValues`、`ReflectiveTool`、`http/binding/` 下 `JsonEntityBinding`、`JsonFieldMeta` 等通用 JSON 反射绑定与 schema 生成）、`compat/`（含 `StructuredArguments`、`JsonArgumentNormalizer`、`DefaultJsonNameMatcher` 等**可扩展**模糊容错，各模块在自有 `*/compat/` 子类或委托）、`exception/`（`McbotException` 基类）。
- Agent 目录元数据：`mcbot.agent.tool.ToolCapability`（`@McpTool#agentCapability`）。**不**放在 `platform/api`。
- 会话 tick 纪律（平台实现用）：`mcbot.common.concurrent.SessionTickThread`。
- MC/loader **统一端口**只在 **`platform/api`** 定义、由 `platform/{forge,neoforge,…}` 实现；`mcp` 通过 `platform/api` 接入服务端事件。`lua` 和 `task` 没有直接依赖该工程。
- MCP/Lua 入参与 Skill 返回字段说明：`io.swagger.v3.oas.annotations.media.Schema`（`mcp` **api** 依赖 `swagger-annotations`）。
- 一般**没有** A 级 `mcp/`、`lua/`。

### 1.1 `constant/` 与 `domain/` 分工

| | **`B/domain/*Param`、`*Result`** | **`constant/`（A 或 B 级）** |
| --- | --- | --- |
| 用途 | 调用/实体**结构**（字段、Aniruf 载荷） | 实现里的**字面量集群**（阈值、比例、内部 reason、NBT/schema 键名） |
| 典型形态 | Lombok `@Data` 实体或视图，数值字段用包装类 | `final` 类 + `static final` 字段 |
| 与 MCP | 载荷由能力入口按需映射 | `@Schema` 和实现共用默认值或阈值时，引用能力的同一常量 |
| 通常不放 | — | 纯数学不变量、`@Order`、Java **`enum`**（见 **enums/**）、一次性局部字面量 |

阈值、默认值和键名跟随规则的维护方。同一 A 内多个 B 共用时才放在 A 级。一次性局部字面量不必抽类。

### 1.1.1 `enums/` 与 `domain/` / `constant/` 分工

设计讨论中的 `enum/` 指枚举分类。`enum` 是 Java 关键字，实际目录和包段写作 `enums`，例如 `mcbot.agent.catalog.enums`。

| | **`enums/`（A 或 B 级）** | **`domain/`** | **`constant/`** |
| --- | --- | --- | --- |
| 用途 | 具名**闭集**类型（调度 lane、活动 phase、策略枚举等） | 结构化载荷 `*Param`、`*Result` | 字面量、键名、阈值 |
| 典型形态 | `public enum Xxx { … }` | Lombok `@Data` 实体 | `static final` 字段 |
| 包名 | `mcbot.<a>.enums` 或 `mcbot.<a>.<b>.enums` | `mcbot.<a>.<b>.domain` | `mcbot.<a>.constant` 或 `mcbot.<a>.<b>.constant` |
| MCP 适配 | 在工具参数中引用枚举，或映射为协议视图 | `*Param` 的字段类型可为枚举 | — |

- **专门放枚举文件**：凡 **独立 `enum` 源文件** 放在 **`enums/`**，不要放在 `domain/`、`constant/` 或 B 根目录（如 `scheduler/ActionLane.java` 属于历史布局，新代码应收进 **`scheduler/enums/ActionLane.java`**）。
- 协议独有的闭集由协议侧维护，独立枚举文件同样放 `enums/`。玩法枚举由所属 B 维护。对外需要稳定分类时，在能力边界映射，避免每个消费者重抄内部状态全集。

### 1.2 MCP 协议边界

`mcp` 负责 **annotation / registry / rpc / http / bind / dispatch / wire**（自研 loopback HTTP + Gson；协议面：`initialize`、`tools/list`、`tools/call`），含 **`@Skill`**（`mcbot.mcp.annotation`）与 **`SkillResources`**（`mcbot.mcp.skill`，classpath `mcbot/skills/`），**不含** Agent 产品编排、延迟 `expect`、result 管道，也**不做**调用方来源（`source`）注入或跟踪；日志标签若需要，由 HTTP/RPC 上层传入，不通过工具方法参数或 registry 上下文对象。

能力的 `mcp/` 可将业务载荷映射为协议视图，必要时处理 JSON 字段。MCP 结果序列化和协议封装统一由 `mcp` 的 `dispatch`、`wire` 与 `rpc` 完成。Lua 的签名与回执映射放在能力的 `lua/`。注册、装配和调用检查见 [MCP / Lua 接入](mcp-lua-packages.md)。

---

## 2. 能力 B 内部结构

```text
<A>/<B>/
  domain/             # 入参 / 出参结构（业务实体，无 Gson、无 JsonObject）
    *Param.java       # extends AnirufParam（原 AnirufArgs 已改名）
    *Result.java      # extends AnirufResult
    …                 # 其他只服务本 B 的结构化视图
  constant/           # 可选：仅本 B 的实现常量（*Keys、*Limits、*Defaults）
  enums/               # 可选：仅本 B 的 Java enum（*Lane、*Phase…）
  mcp/                # 可选：本 B 的 @McpTool、MCP 专用适配
  lua/                # 可选：本 B 的 @LuaTool、Lua 签名/回执适配
  …                   # 本 B 自己的实现目录（service、runtime、scheduler…）
```

### domain 约定

| 文件角色 | 说明 |
| --- | --- |
| **`*Param.java`** | Lombok `@Data` 实体类，`implements BasicParam`（或玩法侧 `extends AnirufParam`）。新增和改写的类型禁用 Java `record`。 |
| **`*Result.java`** | Lombok `@Data`，玩法侧 `extends AnirufResult`；非玩法可 `implements BasicResult`。 |
| **`*Raw.java`（JsonTable）** | 同上；**必须** `extends JsonTableRaw`（共享 `id`、`updated_at`、`created_at`、`deleted_flag`）；子类加 `@JsonTable`；主键 `@JsonId` 在基类上。类名以 **`Raw`** 结尾（勿用 `*Row`）。`delete*` 为**物理删行**（见 [json-table.md](json-table.md)）。 |
| **其它结构性类型** | 嵌套 value、`*View`、`*Spec` 等只承载字段的 DTO，与上表同一形态。 |
| 玩法 domain 禁用 | MCP `JsonObject`、HTTP 专用字段和 Swagger `@Schema`。协议注解的放置见 §2.1。 |

`domain/` 中的结构性类型只放字段和允许的注解。使用 Lombok `@Data` 生成读写方法、`equals` 和 `hashCode`，按需加 `@NoArgsConstructor` 或 `@AllArgsConstructor`。禁止手写 getter、setter、fluent 读口、业务方法、转换、工厂、`with*` 及带校验或归一化逻辑的构造器。校验、合并、持久化映射放在同一 B 的 `mapper/`、`*Codec`、`*Merge`、runtime 等协作类型中。JsonTable 沿用[原有约定](json-table.md)，不单建 `service/`。

**命名**：domain 里玩法入参基类为 **`AnirufParam`**；具体类型用 **`LuaSubmitParam`**、**`TaskControlParam`**（与 Swagger `@Schema` 无关）。

### 2.1 内部方法与 MCP 工具入口的入参和返回值

**定义（全 mod 默认）**：

| 方法类别 | 入参 | 返回值 |
| --- | --- | --- |
| **MCP 工具入口** | `@McpTool` 方法由 `McpInputs` 绑定 JSON，支持枚举、`JsonElement`、`JsonObject` 等。简单参数可以展开，复杂子结构用嵌套实体。 | 优先 `*Result` / `*View`，也可用 `ModJson` 可序列化的 `JsonObject` 或基本类型。 |
| **其余内部方法**（服务、调度、loader 适配、B 内协作） | **必须**使用独立实体类型，放在 **`<A>/<B>/domain/`**（或 `mcp/.../domain/` 的协议视图）。 | **必须**同上。 |

**继承规则**（domain 类型；entity/player/aniruf 见 [aniruf.md](aniruf.md)）：

- 与 **Minecraft / 伙伴 / 世界状态 / 玩法语义** 相关 → **`*Param extends AnirufParam`**、**`*Result extends AnirufResult`**（见 [aniruf.md](aniruf.md)）。
- 纯协议、无玩法语义（如 MCP 状态视图、编解码中间体）→ **`implements BasicParam`** / **`implements BasicResult`**（或 `extends` 已有 Basic 子类型）。
- **禁止**在内部方法签名上长期暴露「散字段」：多参数 primitives、`Map<String, Object>` 代替实体（测试/mock 除外）。

算法热路径内部仍可用基本类型局部变量；**跨越模块或 B 边界**的调用遵守上表。

**MCP 工具扩展入参**优先在工具方法参数上标 `@Schema`。无需协议注解的嵌套数据可直接复用 `B/domain/*Param`。需要字段级 `@Schema` 时，在能力的 `mcp/` 适配包或 `mcp` 自有协议视图中声明协议 DTO，再映射到业务参数。按需用 `InputRecords.bindParam` / `paramSchema` 绑定并生成 schema，扩展绑定通过 `McpBindingProvider` → `McpToolRegistry.Bindings` 注册。

### B 级 `mcp/` / `lua/`

- 只放**该能力**对外的工具方法与薄适配。

### 2.2 MCP 工具类文件命名（`mcp/`）

延伸模块（`aniruf`、`lua`、`platform/console` 等）里承载 **`@McpTool`** 的入口类：

| 项 | 约定 |
| --- | --- |
| **目录** | **`<A>/<B>/mcp/`**（或该 A 无独立 B 时用 **`<A>/mcp/`**） |
| **文件名** | **`{能力}McpController.java`**（能力前缀用 PascalCase，与 B 或工具域一致） |
| **类名** | 与文件名一致，如 `ConsoleCommandMcpController` |
| **结构** | 类上 `@McpTool.Group` 声明 guard / thread 等默认值。各工具为带 `@McpTool` 的实例方法，`agentCapability` 声明在方法注解中 |

**不要**用 `*McpTools`、`*Tools` 作为新文件的类名后缀（历史类可在触碰时重命名为 `*McpController`）。

**与 `mcp` 产品的区分**：`mcbot.mcp.rpc.McpController` 是 **JSON-RPC 宿主**（`tools/list`、`tools/call`），留在 **`mcp`** 的 `rpc/` B；玩法/平台延伸模块的 **`…mcp.*McpController`** 是 **工具贡献类**，登记进 `McpToolContributions` / `META-INF/mcbot/tool-contributions.txt`，二者全限定名不同，不得混在同一包。

```text
platform/console/mcp/ConsoleCommandMcpController.java   # 延伸模块工具
mcp/rpc/McpController.java                              # 协议宿主（非 @McpTool 类）
```

---

## 3. Aniruf 与目录的关系（common）

词义见 [aniruf.md](aniruf.md)：**entity**（任意实体）⊃ **player**、**aniruf**（mcbot 操控的玩家身体）。`platform/api/.../entity` 包域管通用实体读口；操控句柄与会话在并列的 **`platform/api/.../aniruf`**。下文 domain 的 `*Param`/`*Result` 是 Java 载荷，不是游戏实体本身。

`common` 的 **`aniruf/`** 是 MC 业务方法的结构基类，共享 `timestamp`，无玩法字段：

| 类型 | 作用 |
| --- | --- |
| `AnirufParam` | 抽象 `@Data` 类，`implements BasicParam`，含 `timestamp`；各 **`<A>/<B>/domain/*Param`** 继承 |
| `AnirufResult` | 抽象类，`extends AnirufParam implements BasicResult`；玩法 **`<A>/<B>/domain/*Result`** 为 `extends AnirufResult` |

`BasicParam` / `BasicResult` 在 **`mcbot.common.basic`**。具体业务类型位于各 B 的 `domain/`，MCP 映射与序列化按 §1.2 分工。

---

## 4. 示例映射

### `lua`（A = lua）

```text
lua/
  exception/
  api/                    # @LuaTool、LuaLibraryProvider
  contrib/、registry/
  task/                   # B：LuaTaskQueue（SERIAL，委托 task）
    domain/               # LuaProgramTaskSpec 等
```

脚本调度复用 `lua/task` 中的串行队列，见[任务调度](task-scheduling.md)。

### `task`（A = task）

```text
task/
  TaskException.java、TaskCalls.java
  spec/                   # TaskSpec、TaskHandler、TaskSnapshot、TaskResources…
  scheduler/              # TaskQueue、TaskSchedulingPolicy、TaskScheduler、TaskList…
```

详见 [task-scheduling.md](task-scheduling.md)。

### `mcp`（A = mcp）

```text
mcp/
  exception/
  annotation/             # @McpTool（registry 只扫 @McpTool；LUA 行由 lua 并入）
  wire/                   # B：ModJson、协议错误等
  registry/               # B：McpToolRegistry
  dispatch/               # B：McpToolDispatcher
  http/                   # B
  rpc/                    # B：initialize / tools/list / tools/call
  bind/                   # B：薄 McpInputs、SchemaFieldMeta（@Schema → common http/binding）
  compat/                 # B：参数名/精度兼容，算法在 common/compat
  domain/                 # 仅协议视图 B，如 status/McpStatusView
```

### `platform/api`（子工程 `:platform:api`）

- **职责**：**唯一**的 MC/loader 统一接口树；各 build 由 `platform/forge`、`platform/neoforge` 等实现（见 [platforms.md](platforms.md)）。
- **依赖**：仅 `api(:common)`；**禁止** FGDev、玩法模块源码。
- **现有包域**包括 `entity`、`world`、`block`、`interact`、`aniruf`、`server`。
- `aniruf`、`an-motion`、`mcp` 按需依赖 `:platform:api`。
- **Loader 实现**：落在 `platform/forge` 的 `mcbot.forge.*`，**不**回流到 api。

---

## 5. 迁移时检查清单

- [ ] 是否还存在 **A 根单点 `domain/`** 塞多种 B 的实体？→ 拆到 **`<B>/domain/`**。
- [ ] 玩法 `domain/` 是否混入协议细节？按 §1.2 与 §2.1 区分入口映射、协议视图和统一序列化。
- [ ] domain **`*Param`** 与 **`AnirufParam`** 层次是否清晰？→ `*Param` 类名 + `extends AnirufParam`。
- [ ] 重复数值或字符串是否代表同一规则？先核实归属，再按 §1.1 选择常量位置。
- [ ] 是否在 `domain/` 或 B 根放了 `enum` 源文件？→ 移到 **`<B>/enums/`**（或 A 级 `enums/`）。
- [ ] 新 `@McpTool` 类是否仍命名 `*McpTools` / `*Tools`？→ 改为 **`*McpController.java`**（见 §2.2）。

各模块职责见 [module-layout-r0.md](module-layout-r0.md)。
