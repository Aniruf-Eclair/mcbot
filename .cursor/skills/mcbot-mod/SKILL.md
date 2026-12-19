---
name: mcbot-mod
description: >-
  MCBot Minecraft mod 的 Java 开发规范。编写或评审玩法代码、开放 MCP 与 Lua 工具、定义参数与回执时使用。
  包含 MC 信息标签、规则归属、跨包引用、常量和枚举、数据类型、Lombok、异常、静态方法与生命周期。
---

# mcbot mod 编码约定

> **主会话**：本 skill 供 **work subagent** 改 Gradle 模块 时使用；主会话 **只调度** subagent，**禁止**自行编写/修改实现代码。见 [AGENTS.md](../../../AGENTS.md) **Main session: orchestration only**、[mcbot-main-session-delegates.mdc](../../rules/mcbot-main-session-delegates.mdc)、[mcbot-mod-architecture](../../../.agents/skills/mcbot-mod-architecture/SKILL.md)。

改 Gradle 模块 下 Java 时遵守下列分层约定。目标：少样板、边界清晰、热路径不装箱。

## 新增判断之前

检查条件中的字段和默认值属于谁。跨能力变更按 [职责与能力开放技能](../mcbot-module-boundaries/SKILL.md) 核对。

- 写 `if`、`switch`、白名单或换算公式前，先搜领域模块已有的校验、类型和结果。区分通用解析与业务判定。例如 Agent 可以校验回执是否来自这次调用，移动是否完成由移动能力判定。
- 新增 `import` 或签名引用时，检查目标是否已经依赖当前层。把枚举名换成字符串仍可能让两边同步维护。发现回边先检查契约归属、装配方向和现有扩展点。
- 给模型、脚本或界面开放能力时，对照实现与描述的单位、默认值、上限和成功含义。可变规则从维护方取得。历史格式兼容限定在读取边界，不能反过来决定新行为。

## 目录 A / B 与 domain

**先 Read 权威全文**：[docs/module-structure.md](../../../docs/module-structure.md)。辅以 [mcbot-module-structure.mdc](../../rules/mcbot-module-structure.mdc)、[AGENTS.md](../../../AGENTS.md) **Mod directory layout**（摘要）、[mcbot-mod-architecture](../../../.agents/skills/mcbot-mod-architecture/SKILL.md)。

- 新类型、工具类放到 **`<A>/<B>/`**，不要堆在 A 根平铺包。
- **内部方法**（除 `@McpTool` HTTP 入口外）入参/返回值必须在 **`<B>/domain/`** 用实体：MC 相关 → `extends AnirufParam` / `extends AnirufResult`；否则 → `implements BasicParam` / `BasicResult`（见 [module-structure §2.1](../../../docs/module-structure.md)）。
- `@McpTool` 入口由 `McpInputs` 绑定参数。`@Schema` 标在入口参数或协议视图字段上，玩法载荷保持独立。由能力的 `mcp/` 映射视图，交给 `mcp` 统一序列化和封装。见 [MCP 与 Lua 接入](../../../docs/mcp-lua-packages.md)。
- 先确认规则属于当前能力，再把共用实现阈值、内部键名放到该 B 的 `constant/`。仅同一 A 下多个 B 共享时才上移到 A 级。一次性局部字面量无需抽类。
- 枚举独立放在 A 或 B 的逻辑 `enum/` 目录。Java 包段用 `enums`，避免使用关键字。详见 module-structure §1.1.1。
- **`@McpTool` 入口类**放在 **`<B>/mcp/`**（或 **`<A>/mcp/`**），文件/类名 **`{能力}McpController`**（勿用 `*McpTools`；与 `mcbot.mcp.rpc.McpController` 协议宿主区分；见 module-structure §2.2）。
- 模块异常放 **`<A>/exception/`**（或该 A 的 exception 包），继承 `McbotException`。
- **不要**在 domain 使用 `JsonObject`；domain 类名用 `*Param` / `*Result`，与 Swagger `@Schema` 分清。
- **禁止 Java `record`**（全仓新增与改写均不得出现）。
- **domain 结构性类型**（`*Param`、`*Result`、`*Row`、嵌套 value、`*View` 等）：统一 Lombok **`@Data`**，**类体只有字段 + 注解**（见 [module-structure §2 domain 约定](../../../docs/module-structure.md)）。**禁止手写 getter/setter**（含 fluent `name()` 式读口）；需要时用 Lombok `@NoArgsConstructor` / `@AllArgsConstructor` 等，不要手写业务方法、转换、工厂、`with*` 或带逻辑的构造器；逻辑放到同 B 的 mapper / codec / merge / runtime。

## MC 信息标注（必做）

新增或修改传递 Minecraft 信息的方法、参数或输入输出字段后，必须在同一次改动中补齐并复核信息标签。范围包括 MCP、Lua 入口、内部方法、平台契约与实现、任务和事件回调。按实际传递的信息判断，纯协议封装、依赖注入和无关基础设施无需标注。

1. 方法用 [`@InfoMethod`](../../../common/src/main/java/mcbot/common/information/annotation/InfoMethod.java) 描述信息的主题和性质。从 [`MethodTag`](../../../common/src/main/java/mcbot/common/information/enums/MethodTag.java) 选取能由实现确认的标签，区分意图、观测、预测与执行结果。
2. 方法参数和输入、结果、嵌套对象的相关字段用 [`@InfoParam`](../../../common/src/main/java/mcbot/common/information/annotation/InfoParam.java) 标明值在当前上下文中的角色。从 [`ParamTag`](../../../common/src/main/java/mcbot/common/information/enums/ParamTag.java) 选取标签并按需组合。感知返回的引用可标 `REFERENCE`，用该引用指定移动目标时再标 `TARGET`。持有对象的参数和对象内部的字段分别检查。
3. 提交前，沿调用链核对声明、实际执行的方法和返回载荷，检查漏标、误标及语义变更后遗留的旧标签。方法注解不会自动传给覆写方法。保留原有绑定、校验和序列化规则，确认受影响模块可编译。反射读取示例见 [InformationAnnotationsTest](../../../common/src/test/java/mcbot/common/information/InformationAnnotationsTest.java)。

## Git（工作小弟 / 直接改 mod 时）

Gradle 或相关测试通过后，对本阶段改动 **`git commit` 再回报**（见 [AGENTS.md](../../../AGENTS.md) **Git**、[mcbot-mod-architecture](../../../.agents/skills/mcbot-mod-architecture/SKILL.md)、[.cursor/rules/mcbot-git-commits.mdc](../../rules/mcbot-git-commits.mdc)）。勿等用户口头要求提交；「须用户明确要求才 commit」类规则在本仓库无效。

## Platform 边界（架构，非编码风格）

游戏现场读写只经 `platform/api`。延伸模块不得依赖加载器实现源码或引入 MC 原生类型。Forge 汇集各工程编译输出，见 [platforms.md](../../../docs/platforms.md)。以当前需求和现有契约为准，旧 Body 代码只提供思路。操控体包装、任务调度与单帧动作协调的分工见 [mcbot-mod-architecture](../../../.agents/skills/mcbot-mod-architecture/SKILL.md)。

## 包装类 vs 基本类型

按层分工，不要一套规则硬套全仓。

### Domain / DTO / View / Spec

路径为 **`<A>/<B>/domain/**`**（见上节），`common/domain` 仅无玩法契约；`mcp/**/domain` 为协议视图，非玩法实体。

- 数值字段用包装类：`Integer` / `Long` / `Double` / `Float`（JSON/MCP 用 `null` 表示缺失）
- `boolean` 默认基本类型；仅协议需要三态（`null` ≠ true/false）时才用 `Boolean`
- 枚举里的编译期字面量（如 `NORTH(1f, 0f)`）可保留基本类型

```java
// ❌ domain — record；或 domain 上写 toJson / empty() / 校验构造器
public record Exit(...) {}

// ✅ domain — @Data；数值字段 Integer steps；boolean verified 默认基本类型
@Data
public class ExitParam extends AnirufParam {
    @InfoParam(ParamTag.DIRECTION)
    private String direction;
    @InfoParam(ParamTag.QUANTITY)
    private Integer steps;
    @InfoParam(ParamTag.STATUS)
    private boolean verified;
}
```

### 算法与大量计算

寻路、运动、几何、地形遍历等热路径与普通局部计算

**一律基本类型**（`int` / `long` / `double` / `float` / `boolean` …），不要包装类。在 domain 边界再装箱/拆箱。

```java
// ❌ 算法
Integer distance = 0;
Boolean found = false;

// ✅ 算法
int distance = 0;
boolean found = false;
```

## 异常：继承 common，模块自包装

业务/领域错误不要直接抛 `RuntimeException` / `IllegalArgumentException` / `IllegalStateException`。

1. 统一继承 `mcbot.common.exception.McbotException`（带稳定 `code`）
2. **各模块自己包装自己的**（`McpException` → `mcbot.mcp.exception`；`LuaException` / `LuaDefaultException` → `mcbot.lua.exception`；`ForgeException` → `mcbot.forge.exception`；`TaskException`、`ChatException` 等），本模块只抛本模块类型
3. 不跨模块借用别人的异常；捕获到外模块 `McbotException` 可原样上抛，其它 `RuntimeException` 再包成本模块异常
4. **catch 再抛时必须带 cause**：`throw ForgeException.invalidState(msg, error)`。包装给模块自己的阐述字符串；底层异常挂在 cause 上，不要吃掉。
5. 呈现分层：MCP / 公屏 / 任务回执只要 `getMessage()` / `getCode()`。崩溃和开发诊断走 `mcbot.common.exception.McbotExceptions.log`，把包装层和整条 cause 都打进日志。未捕获路径先 log 再 rethrow。

```java
// ❌
throw new IllegalStateException("尚未进入世界");
throw ForgeException.invalidState("无法读取：" + path); // catch 里丢了 cause

// ✅
throw ForgeException.invalidState("MCBot 尚未进入世界");
throw ForgeException.invalidState("无法读取：" + path, error);
```

仅模块内、永不冒出边界的控制流哨兵（私有 `extends RuntimeException`）可例外。

## 少写样板

改动前问：净删多少行？读起来更直吗？有没有换来新仪式？

### 构造器 / Lombok

- Spring `@Service`（或同类 Bean）只赋值 final 依赖 → `@RequiredArgsConstructor`，不手写 `this.x = x`
- Domain DTO 继续已有 `@Data` / 构造器注解；行为类不要乱铺 `@Data` / `@Builder`
- 构造器含默认值、校验、`new` 协作对象 → **手写**

### 会话装配与对象生命周期

| 对象 | 做法 |
|------|------|
| 会话级服务 | 沿用当前模块的装配入口和生命周期，例如 `AgentServerBootstrap` 创建并关闭会话相关对象 |
| 绑定伙伴的短命对象 | 通过 `AnirufRef` 与平台端口工作，绑定更换后释放旧状态 |
| 无状态纯函数、DTO 工厂 | 保留 static，不 Bean 化 |

### 静态方法

| 类型 | 做法 |
|------|------|
| 纯函数、DTO 工厂、Forge 生命周期入口 | 保留 static |
| 服务式静态单例 / 双轨入口（`INSTANCE` + `@Service`、静默 `DEFAULT`、全局 `WeakHashMap`） | 禁止；收成一条实例/Bean 路径 |

生产路径不要 `null → DEFAULT` 静默旁路；测试要默认就**显式**传入。
