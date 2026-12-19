# Minecraft Agent 的职责边界与实施顺序

**实施顺序以 [Java 全量转写方案](agent-java-port-plan.md) 为准。** 本文保留三层语义和第 1 步的完成记录。第 2 步（`PlatformPlugin` / `agent-integration`）降级：不是 agent 本体必做步骤。进程内要路径时用 `Storage` 加 `AgentCatalogMapper(Path)`。已删除的根目录 TS `agent/` 不再长期负责桌面聊天或账号。

**2026-12-13**：优先完善 `agent` 内核；TS 玩法现场（背包/任务/Lua 唤醒等）**不纳入** [转写方案](agent-java-port-plan.md)；不改玩法模块与 MCP 生产代码，除非用户另行点名。

第 1 步已完成。[实例配置](agent-catalog.md) 由 `mcbot.agent.catalog` 管理，Storage 不再依赖 Agent，磁盘文件保持不变。

## 1. 三层语义

| Storage（虚拟文件管理） | Workspace（Agent 沙箱） | Catalog（Agent 实例配置） |
| --- | --- | --- |
| **管理根和相对路径。** 区分实例 `gameDir` 与当前存档。加载器解析根，`Storage.install/clear` 发布和清除路径视图。 | **在授权目录内编辑文件。** Storage 已安装后，Agent 才能取得限定的沙箱根，按普通目录编辑的方式列目录、创建、读写和重命名文件。 | **保存实例数据。** 同一 `gameDir` 下各世界共用供应商槽位、默认供应商和两个 Minecraft 开关。换实例隔离，切换聊天或世界不换表。 |
| **Java** 位于 `platform/storage` 的 `mcbot.platform.storage`。由 `InstanceStorage`、`WorldStorage` 和 `constant/StorageLayout` 定义路径。`StorageLayout.JSON_TABLE_DATA_SEGMENT = "mcbot-data"`。 | **Java** 位于 `agent` 的 `mcbot.agent.workspace`。按当前存档限定文件与命令边界，拒绝访问其它存档、实例配置和世界文件。 | **Java** 位于 `agent` 的 `mcbot.agent.catalog`。用 `common` 的 `json.table`、`AgentCatalogRaw extends JsonTableRaw` 和 `AgentCatalogMapper(Path)` 读写 `{gameDir}/mcbot-data/agent_catalog.json`。全程不经过 Workspace。 |

根目录 TS `agent/`（已删除）只作历史对照。Desk、账号沙箱和附件不 port。Java 不读写账号下的 `desk-sessions`。MC 对话、工具目录、存档沙箱和模型请求按 [转写方案](agent-java-port-plan.md) 进入 `agent`。

**另一个容易混淆的名称是 MCP 工具目录（tool catalog）。** 它来自当前世界的 `McpToolRegistry`，只在内存中发布。早期账号侧 Markdown 对照已废弃。两者都不参与实例配置的读写，工具目录和 guide 也不能包含 `api_key`。

## 2. 现状与偏差

| 位置（仓库相对路径） | 核对结果与处理建议 |
| --- | --- |
| `agent/src/main/java/mcbot/agent/catalog/`、`agent/src/test/java/mcbot/agent/catalog/` | 实例配置的 domain、mapper、codec、合并、文档辅助类、供应商枚举和测试均在 Catalog。 |
| `platform/storage/build.gradle.kts` | 已移除对 `:agent` 的依赖和实例配置包装。校验、合并与展示脱敏由 Catalog 负责，符合 [Storage 职责](../platform/storage/README.md)。 |
| `platform/storage/src/main/java/mcbot/platform/storage/json/JsonTableStores.java` | 保留。它只把通用行类型和目录交给 `JsonTableMappers`，不认识任何 Agent 行类型。无需增加按业务命名的路径或工作区 API。 |
| `platform/forge/src/main/java/mcbot/forge/ForgePlatformEvents.java`、同目录下的 `storage/ForgeStorageRoots.java`、`entity/ForgePlatformContext.java` | `bd0d0f2d` 的错误装配已由 `4dc6748a` 撤回。当前先安装 Storage 和平台上下文，再派发生命周期事件，停服释放上下文后清除 Storage。保留此顺序，不恢复 `WorkspaceForAgent`、`ForgePlatformContext.agentWorkspace` 或 Forge 对 `mcbot.agent.*` 的直接引用。 |
| `platform/forge/build.gradle.kts`、`platform/forge/src/main/java/mcbot/forge/console/ForgeConsoleRuntime.java` | 前者通过 `bundledSourcePaths` 合并含 `:agent` 的输出，后者直接创建 `WorldMcpLoopback`，受控制台开关影响。两处属于现行打包、接入方式。后续抽出世界注册表时，避免让 Forge 再承担 Agent 装配。 |
| [实例配置](agent-catalog.md)、[工作区](agent-workspace.md) | 实例表与会话沙箱各自独立。产品装配由后续集成方负责。 |

[JsonTable 约定](json-table.md) 中的默认目录示例适用于已依赖 Storage 的调用方。`JsonTableStores.mapper(type)` 需要 `:platform:storage`，而显式目录的 `JsonTableMappers.mapper(type, path)` 只需 `:common`。Agent 采用后者，复用现有业务 mapper。

## 3. 推荐目录

按 [A/B 目录约定](module-structure.md) 展开相关部分。标注“拟建”的目录随真实能力创建。

```text
agent/src/main/java/mcbot/agent/
  catalog/
  workspace/
  tool/
  context/
agent/src/test/java/mcbot/agent/
  catalog/
platform/storage/src/main/java/mcbot/platform/storage/
  Storage.java、StorageRoots.java、InstanceStorage.java、WorldStorage.java
  constant/StorageLayout.java
  json/JsonTableStores.java
docs/
  agent-next-steps.md
  agent-catalog.md
  agent-workspace.md
  agent-java-port-plan.md
  json-table.md
```

## 4. 分阶段路线图

下面旧版第 2–6 步的顺序已被 [转写方案](agent-java-port-plan.md) 取代；**不要**按过时步骤开工。第 1 步的完成记录仍然有效。

### 1. 纠正包名，删除 Storage 中的业务包装（已完成）

- **改动** 实例配置源码与测试已迁至 `catalog` 包，Storage 已删除业务包装及对 `:agent` 的依赖。`AgentCatalogMapperTest` 用显式目录验证实例隔离、空值校验和 `AgentCatalogMerge.maskForClient` 脱敏回写。
- **保持** `@JsonTable("agent_catalog")`、单行 JSON 数组、继承列、合并规则和磁盘位置不变。不迁移文件，不改 Forge，不创建沙箱 API。
- **验收** 运行 `./gradlew :common:test :agent:test :platform:storage:test :platform:forge:compileJava` 和第 5 节的依赖检查。

### 2. 产品装配入口（已降级）

不实施「用 `PlatformPlugin` 拉 agent 进服」。**`platform/plugin` 的 `PlatformPlugin` 与 agent 无关**；勿与 **`plugin/`**（如 YSM 产品插件）混淆。

Agent 路径：调用方在需要时自行 `Storage` → `Path` → `AgentCatalogMapper` / `AgentHost.open`（见转写方案第 7 刀 MVP）。Forge 不 `import mcbot.agent.*`，不在 `plugin/` 为 agent 加模块。

后续 MCP 工具目录、玩法 context、Workspace 等按 [转写方案](agent-java-port-plan.md) 各刀验收；统一用 Gradle 测试，不依赖已删除的 TS 运行时。

## 5. Gradle 依赖与验收界线

箭头表示左侧依赖右侧。这里只讨论生产工程依赖，测试依赖、注解处理和成品 JAR 合并输出分开检查。

| 工程 | 允许的方向与限制 |
| --- | --- |
| `:agent → :common` | 保持唯一的生产工程依赖。接收已解析的路径、类型化端口与快照，不反向依赖 MCP、Storage、平台 API、玩法或加载器。 |
| `:platform:storage → :common` | 通用路径和 mapper 工厂都不导入 Agent 类型。`:common` 和 `:platform:api` 也不依赖 Agent。 |
| `:mcp → :agent` | 现有 `api project(':agent')` 用于 `@McpTool` 的 `ToolCapability`。可以实现工具目录消费端口，协议层不承担实例配置。当前 `:lua` 直接声明的 `:agent` 依赖仅用于测试。 |
| 产品集成方 → `:agent`、`:platform:storage`、`:platform:plugin` 及所需能力 | 允许在此汇合依赖并绑定端口。拟建工程名仅用于说明和验收，尚未注册到 Gradle。玩法取数通过 `:platform:api`。 |
| Forge → platform | Agent 相关代码只接触平台根、事件和原生端口。禁止导入 Agent 类型、持有配置对象或通过合并输出绕开依赖边界。现有打包过渡见 [平台说明](platforms.md)。 |

在仓库根目录运行以下检查。前两项的工程依赖都应只见 `:common`（及文档已列明的后续边），最后一项应无匹配（退出码 1）。

```sh
./gradlew :agent:dependencies --configuration compileClasspath
./gradlew :platform:storage:dependencies --configuration runtimeClasspath
git grep -nE 'mcbot\.agent\.|InstanceAgentCatalog|agentWorkspace|WorkspaceForAgent' -- platform/storage/src platform/forge/src
```