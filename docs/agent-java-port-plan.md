# TS `agent/` → Java `agent` 全量转写方案

本文记录 Minecraft 内 Agent 的转写范围和分阶段方案。第 5 节是当时的任务拆分，依赖与接线进度以[当前模块](module-layout-r0.md)和源码为准。旧玩法方案仅供理解问题，不作为行为或接口的验收依据。

第 4 刀的全量目录仅描述当时的验收目标。新增工具按 [MCP / Lua 接入](mcp-lua-packages.md)核实可见性和派发，调用方与能力的分工见[职责边界](module-boundaries.md)。

### Agent 优先（用户 2026-12-13）

**先只完善 `agent` 内核**（catalog、workspace、transcript、tool 消费、runtime/provider、查询循环、可选的 `AgentHost`）。**不**在本方案内做 TS `minecraft-runtime` / 背包任务 Lua / 玩法现场唤醒那一类能力，也**不**改 `aniruf` / `task` / `lua` / `mcp` / Forge 玩法代码，除非用户另行点名。

`agent` 已包含[实例配置](agent-catalog.md)、`mcbot.agent.workspace`、工具目录、会话记录、查询循环和 `AgentHost`。Agent 自己的工作区已存在，Lua 尚未与之接通。

根目录 `agent/` 在 Java 运行时验收前保留为 **只读对照**。它不参与 mod 构建，不双写配置或历史。整树删除是全部阶段验收之后的单独决定，不在第 1 刀。

## 1. 目标与剔除清单

**目标态**：进程内 Agent 只用 `agent`。根目录 TS `agent/` 是弃用参考。不保留「TS 管微信 / 账号、Java 管世界」的长期双轨。

**测试**：不保留、不移植已删除根目录 TS 套件。验收只用第 5 节的 Gradle 命令。

**都要做，但分阶段**：存档级 workspace 沙盒（含命令执行）、进程内 MCP / 工具目录、runtime 与 context、已有配置 catalog。Desk / 账号聊天宿主相关能力 **剔除，不 port**。

### 剔除，不 port

| 范围 | 原因 |
| --- | --- |
| 已删 TS 聊天模块 | 收发、群上下文、完成度审查 |
| `agent/session/desk/**` 等 Desk / 本地 HTTP 壳 | Desk / 控制面板 / 本地聊天 HTTP |
| 账号 / 拓扑配置 TS | 账号 home、进程互访、桌面宿主 |
| `agent/run.ts` | 绑定账号、Desk hub、本地聊天端口、拉外部 runtime |
| `agent/tools/attachment-tools.ts`、`document-tools.ts`、`office-convert.ts`、`pdf-pages.ts`、`video-read.ts`、`video-read-worker.ts`、`image-compress.ts`、`vision.ts`、`vision-model.ts` | 微信附件、Office、PDF、视频、看图管线 |
| `agent/skills/video-read/**`、`agent/tools/group-workspace.ts` 的 mention/attachment 技能发现 | 群工作区技能；仓库 `agent/skills` 与账号沙盒技能根 |
| `agent/providers/codex.ts`、`codex-transport.ts`、`codex-status.ts` | 本机 Codex CLI 登录与 transport。Catalog 里的 `codex` 槽位可以留着，不接本机登录 |
| `agent/session/transcript.ts` 的账号落盘、`minecraft-mcp.ts` 写入账号目录的 `minecraft-mcp.md` | 历史改到存档 workspace；工具目录不写账号 Markdown |
| `agent/test/**` | 用户明确测试无价值，不迁移 |
| `docs/group-workspace.md`、`chat_id` / `session_id` Desk 模型 | 不是 Java 契约。一个已加载存档一份 workspace，不用聊天 id 当主键 |

沙盒里的命令仍然可以在禁闭目录内启动本机程序。那不等于把上述 TS 工具包装再实现一遍。

### 参考范围

模型循环、供应商 HTTP 调用、对话策略、工具目录、预算和系统提示词可参考旧设计。旧版事件唤醒、任务、Lua 和感知上下文不在本次转写范围。已删除的 TS 对照文档不再维护；需要时可查 git 历史。

## 2. 模块与包布局

`:agent` 当前生产依赖为 `:common`、`:task` 和 `:platform:ui`。`:mcp` 已依赖 `:agent`，反向引用会成环。按 [A/B 目录约定](module-structure.md) 为实际能力建立目录。下面是初期设计的目录示意。

```text
agent/src/main/java/mcbot/agent/
  exception/          AgentException（已有）
  catalog/            实例配置（已有）：domain / mapper / enums / codec / merge
  workspace/          存档沙盒与上下文文件
    constant/         相对区域根的段名：sandbox、context
    WorkspaceRoot.java        打开区域根，停用后拒绝访问
    WorkspaceFiles.java       沙盒内列目录、读写、重命名
    WorkspaceCommands.java    沙盒内命令（第 2 刀）
  tool/               ToolCapability（已有）
    port/             ToolCatalogSource（第 4 刀；实现放在 mcp，不放在 agent）
    domain/           给模型的类型化工具说明
  runtime/            查询循环、供应商调用、提示词（第 5–6 刀）
    provider/         JDK HttpClient 调 ds / claude / google / bailian / openai / openai-compat
    AgentHost.java    open(catalogDirectory, workspaceRoot)；只收 Path
  context/            对话历史与 transcript（第 3 刀）；runtime 消息模型（第 6 刀）
    port/             背包、任务、Lua、事件等窄读口；实现留在所属模块
    domain/           agent 自己的快照字段，不把 net.minecraft 类型带进 agent
agent/src/test/java/mcbot/agent/
  catalog/            已有
  workspace/          第 1 刀起
  runtime/ context/ tool/   随对应刀增加
```

`AgentHost`、catalog、workspace 的公开入口只接受已经解析好的 `Path`。它们不引用 Forge、`net.minecraft.*`、`net.minecraftforge.*`。

**命名澄清（勿与 agent 装配混淆）**

| 路径 | 是什么 | 与 agent 的关系 |
| --- | --- | --- |
| **`plugin/`**（如 `plugin/ysm/forge`） | 可选**产品插件**（YSM 等），包域 `mcbot.plugin.*` | **无关**；不要为 agent 在这里加模块 |
| **`platform/plugin/`** | 平台 SPI：`PlatformPlugin` / `PlatformPlugins` 生命周期 | **无关**；勿把「agent 进服」写成实现 `PlatformPlugin`。用户口径：此 SPI 容易与 `mod/plugin` 混淆，**agent 方案不依赖它** |

进程内需要目录时：

```java
Path catalogDir = Storage.instance().jsonTableDirectory();
AgentCatalogMapper catalog = new AgentCatalogMapper(catalogDir);
Path workspaceRoot = Storage.world().agentWorkspaceDirectory();
AgentHost host = AgentHost.open(catalogDir, workspaceRoot);
```

调用这两行的类 **不能** 写在 `mcbot.forge`。第 1–6 刀用测试临时目录调用。集成方（将来若需要）在 `Storage.install` 之后自行取 Path 再 `AgentHost.open`，**不必**经过 `PlatformPlugin`。

> **历史决议**：下文「不要新建 `agent-integration`」写于该模块尚未入库时。当前 `settings.gradle` 已包含 `:agent-integration`，Forge 已依赖；上下文记忆与玩法转接以 [agent-context-memory-contract.md](plan/agent-context-memory-contract.md) §5 为准，**扩展**既有 integration，不再视为禁止新建。

Forge 继续只 `Storage.install`、安装平台上下文、派发生命周期。`bundledSourcePaths` 含 `:agent` 只说明类会打进成品 JAR，**不**允许 `ForgePlatformEvents` 或其它 `mcbot.forge` 源码构造 agent、持有 catalog、import `mcbot.agent.*`。

## 3. Storage 与 workspace 路径约定

两条数据轨不要混。

| 数据 | 落点 | 机制 | 生命周期 |
| --- | --- | --- | --- |
| 供应商槽位、默认供应商、`minecraft_thinking_off`、`minecraft_dev_prompt` | `{gameDir}/mcbot-data/agent_catalog.json` | `common` 的 json.table，`AgentCatalogMapper(Path)` | 同一实例下各存档共用。换实例换目录。换聊天、换世界不换表 |
| 对话、压缩摘要、游标、沙盒文件、命令 cwd | `{存档根}/mcbot-workspace/` | 普通文件。**不是** JsonTable，**不是** catalog 行 | 跟当前存档。换存档换根。停服后已打开的根失效 |

存档根由加载器经 `LevelResource.ROOT` 解析（`serverconfig/` 的父目录那一层）。第 1 刀在 `StorageLayout` 增加段名 `mcbot-workspace`，在 `WorldStorage` 增加：

- `Path worldDirectory()`
- 默认方法 `agentWorkspaceDirectory()` = `worldDirectory().resolve("mcbot-workspace")`

`ForgeWorldStorage` 只用 `server.getWorldPath(LevelResource.ROOT)` 实现 `worldDirectory()`。这个方法是路径，不是 agent 对象。不要把 workspace 放进 `mcbot-data`，不要把 transcript 写成 json.table，不要恢复已删除的 Storage 侧 catalog 包装。

区域根内部：

```text
{存档根}/mcbot-workspace/
  sandbox/                 命令 cwd 与模型可见的文件工具根
  context/transcript.jsonl 对话历史
  context/summary.txt      压缩摘要（第 6 刀可改名，仍在 context/）
```

文件工具与命令的禁闭根是 `sandbox/`，不是整个区域根，避免命令改写 `context/`。Runtime 自己写 `context/`。两者都属于这个存档的 workspace 区域。

禁闭对齐现有 TS 沙盒语义（`agent/tools/sandbox.ts`、`sandbox-tools.ts` 的 `runSandboxCommand`），不承诺操作系统 chroot：

- 文件工具拒绝绝对路径逃逸、`..`、经符号链接走出 `sandbox/`。
- 命令的 cwd、`HOME`、`TMPDIR` / `TEMP` / `TMP` 固定在 `sandbox/`。超时与输出上限沿用 TS 量级（30 秒、约 1MB），常量放在 `workspace/constant/`。
- 子进程环境不要继承能读到 catalog `api_key` 的变量。`api_key` 不进工具目录、日志、guide、上下文、沙盒文件。
- 沙盒不能访问其它存档的 workspace、`mcbot-data`、世界存档本体、仓库 `.sandbox`、已删除的账号主目录。

Catalog 的读写规则、脱敏与坏表行为不变，见 [agent-catalog.md](agent-catalog.md)。展示仍走 `AgentCatalogMerge.maskForClient`。同步读写避开服务器 tick。

## 4. 能力对照

| 处置 | TS | Java 落点 |
| --- | --- | --- |
| 已落地 | `providers/types.ts` 的 `default_provider`、`providers`、`AgentProviderSlot`（不含 `codex` 运行状态） | `mcbot.agent.catalog` |
| 已落地 | `minecraft-mcp.ts` 的 capability 名 | `mcbot.agent.tool.ToolCapability`；`@McpTool.agentCapability` |
| 第 1 刀 | `sandbox.ts` 的路径禁闭 | `mcbot.agent.workspace` 打开区域根并禁闭 `sandbox/` |
| 第 2 刀 | `sandbox-tools.ts` 的 cwd 锁定 shell、列目录、读写、重命名 | `WorkspaceCommands` / `WorkspaceFiles`。不移植 `ensureSandboxPromptInit`、`AGENTS.md`、`user.json`、用文件管理器打开目录、按微信 `sessionId` 分目录 |
| 第 3 刀 | `session/transcript.ts`、`minecraft-context-history.ts` 的历史预算数据 | `context/` 下的 jsonl。内存模型在 `mcbot.agent.context`。不进 catalog |
| 第 4 刀 | `minecraft-mcp.ts` 的 HTTP `initialize` / `tools/list`、五秒缓存、账号 Markdown | 进程内快照。端口 `mcbot.agent.tool.port.ToolCatalogSource`，实现在 `mcp`（与 `McpToolRegistry` / `tools/list` 同一次注册）。Agent 不请求本机 HTTP，不写 `minecraft-mcp.md` |
| 第 5 刀 | `providers/ds.ts`、`claude.ts`、`google.ts`、`bailian.ts`、`openai.ts`、`openai-compat.ts`、`resolve.ts` | `mcbot.agent.runtime.provider`，用 JDK `HttpClient`，密钥只从 catalog 槽位读。不 port `codex*`、`fake.ts`（测试可在 Java 里写假模型，不搬 TS 文件） |
| 第 6 刀 | `query/query.ts`、`tool-orchestration.ts`、`config/prompts.ts` 的 Minecraft 系统提示 | `mcbot.agent.runtime`（查询循环、工具编排、MC 系统提示）。**不** port TS `minecraft-completion-guards.ts`（MC 现场完成发言守卫不在 `agent` 范围，用户 2026-12-13） |
| 剔除 | 第 1 节清单；TS 玩法现场（`session/minecraft*.ts`、`minecraft-events`、`minecraft-context`、背包/任务/Lua 唤醒、`compact/**` 等） | 不 port、不建对应包。现场状态若以后要接，由用户单独立项 |

`minecraft-player-skill.ts`（存档 `sandbox/skills`）不在本方案范围。

工具执行仍然走现有 `mcp` 的注册、绑定、线程派发。Agent 选择工具并调用类型化端口或既有 dispatcher 的进程内入口。**第 4 刀先简**：目录快照 = 注册表全部 `@McpTool`（与 `tools/list` 一致），**不做** `agentVisibility` / internal 过滤；日后若要把控制台工具从模型视图摘掉，再单独一刀加过滤与测试。

## 5. 分阶段实施记录

每刀一个 Goal。Gradle 在仓库根目录执行。每刀验收通过后由执行该刀的人单独 commit。不要把 Desk、已删 Node 测试、Forge 装配混进任何一刀。

第 1–6 刀禁止：

- 修改 `mcbot.forge` 里除第 1 刀 `ForgeWorldStorage` 路径方法以外的类
- `import mcbot.agent` 出现在 `platform/forge/src` 或 `platform/storage/src`
- 再**新建**一层与现有 `:agent-integration` 重复的装配模块；或让 agent 依赖 / 实现 `PlatformPlugin`（与 `mod/plugin` 产品插件无关，本方案也不用）。（**已实现**的 `agent-integration` 按契约扩展，不算违反本刀。）
- `:agent` 依赖 `:mcp`、`:platform:api`、loader
- 把历史或工具快照写入 `agent_catalog.json`
- 移植或运行已删除的 Node 测试套件
- 启动 Minecraft / dev 客户端

### 第 1 刀：存档 workspace 根与文件禁闭

- **Goal** 当前存档有独立的 `mcbot-workspace` 路径；文件工具只能碰其中的 `sandbox/`。还没有命令、没有模型、没有对话循环。Catalog 行为不变。
- **Scope** `StorageLayout`、`WorldStorage` 及 storage 测试；`ForgeWorldStorage` 只实现 `worldDirectory()`；`agent/**/workspace/**` 与其测试。可改 `docs/agent-workspace.md` 里已经写死的段名，不要改产品行为以外的模块。
- **禁止** 上表全部，外加：不执行 shell、不读 catalog、不增加 `:agent` 的 Gradle 依赖、不在 Forge 保存 workspace 对象。
- **Acceptance** `./gradlew :agent:test :platform:storage:test :platform:forge:compileJava`。缺省段名为 `mcbot-workspace`。临时目录上：相对路径读写成功；绝对路径、`..`、符号链接逃逸失败；`context/` 不在文件工具根内。`git grep -nE 'mcbot\.agent\.' -- platform/forge/src platform/storage/src` 无匹配。

### 第 2 刀：沙盒命令

- **Goal** 在 `sandbox/` 里执行一条命令。cwd 与临时目录被钉死，超时与输出有上限，环境里没有 catalog 密钥。
- **Scope** `agent/**/workspace/**` 与 workspace 测试。
- **禁止** 第 1–6 刀的共同禁止项。不把命令入口做成 MCP `run_command`，不调用控制台命令。
- **Acceptance** `./gradlew :agent:test --tests 'mcbot.agent.workspace.*'`。命令能在沙盒内创建文件；超时被掐断；环境中看不到测试注入的假 `api_key`。

### 第 3 刀：上下文文件落在 workspace

- **Goal** 对话追加到该存档的 `context/transcript.jsonl`。换一个存档根即另一份历史。Catalog 文件字节不变。
- **Scope** `agent/**/workspace/**`（写文件）、`agent/**/context/**`（消息序列）及测试。
- **禁止** 新 JsonTable、新 `@JsonTable`、按 `chat_id` 分文件。
- **Acceptance** `./gradlew :agent:test --tests 'mcbot.agent.workspace.*' --tests 'mcbot.agent.context.*'`。同一区域根重开能读回；另一区域根为空；catalog 测试仍通过（`./gradlew :agent:test --tests 'mcbot.agent.catalog.*'`）。

### 第 4 刀：进程内工具目录

- **Goal** Agent 经 `ToolCatalogSource` 拿到与 `tools/list` **同一套已注册 `@McpTool`** 的名称、描述与参数 schema（第一版 **全部对模型可见**，不按 `agentVisibility` 过滤）。可选附带 effect / capability 元数据；不做账号 Markdown、不走 HTTP 自连。
- **Scope** `agent/**/tool/**` 的端口与 domain；`mcp/**` 的注册表与实现类；对应测试。Agent 端口用普通 Java 类型，不引用 MCP wire 的 Gson 树作为对外契约。
- **禁止** `:agent` 依赖 `:mcp`。不让 Forge 组装目录。不写工具快照到 JsonTable 或账号文件。第一版 **不要** 控制台 internal、审核曝光、`agentExclude` 剪 schema、epoch/TTL 等多套失效语义（可后补）。
- **Acceptance** `./gradlew :agent:test :mcp:test :platform:console:test :platform:forge:compileJava`。JVM 快照与 `tools/list` 的 **工具名集合**（及基本描述/schema）一致；重复贡献仍按注册表既有规则失败即可。

### 第 5 刀：供应商调用

- **Goal** 用 catalog 当前默认槽位发一次对话补全。`deepseek→ds`、`qwen/qw→bailian` 的归一与现 catalog 一致。槽位缺密钥、URL 或模型时明确失败，不假装成功。
- **Scope** `agent/**/runtime/provider/**` 与 runtime 测试。读 catalog 只用 `AgentCatalogMapper(Path)`。
- **禁止** Codex CLI、本机登录文件、外部桌面进程配置、`endpoints.json`。日志打印密钥。
- **Acceptance** `./gradlew :agent:test --tests 'mcbot.agent.runtime.*' --tests 'mcbot.agent.catalog.*'`。用本地假 HTTP（Java 测试里的桩）验证选槽、归一和缺钥失败。不访问外网。

### 第 6 刀：查询循环与 MC 提示词

- **Goal** 模型回合 → 工具调用 → 结果写回上下文，直到结束、中止或达到回合上限。系统提示使用 catalog 的 `minecraft_dev_prompt` 与 MC 角色文本。**不含** MC 现场完成发言守卫（见第 4 节第 6 刀对照）。
- **Scope** `agent/**/runtime/**`、`agent/**/context/**` 及测试。提示词正文放 agent 资源或 Java 常量，不读 TS `prompts.yaml` 的运行时路径。
- **禁止** 依赖已删 TS 完成度审查器。不在本刀接真实世界事件。
- **Acceptance** `./gradlew :agent:test --tests 'mcbot.agent.runtime.*' --tests 'mcbot.agent.context.*'`。固定假模型与假工具下，回合、中止、上限均有断言。历史仍写在第 3 刀的 transcript 文件。

### 第 7 刀：`AgentHost`（Path 门面，可后做）

- **Goal** `AgentHost.open(catalogDirectory, workspaceRoot)` 绑定 **实例级** catalog（`mcbot-data`）与 **存档级** workspace（`mcbot-workspace`）。换存档换 workspace 根；catalog 目录可复用。`close` 丢弃句柄，磁盘上的 `agent_catalog.json` 与 `transcript.jsonl` 保留。
- **Scope** 仅 `agent`：`AgentHost.java` + 测试（临时目录模拟双 Path）。**第一版不接进服**；不实现 `PlatformPlugin`，不增 `:platform:plugin` 依赖。若测试需要对照真实路径形状，可 `testImplementation` storage 常量。
- **禁止** Forge 源码 `import mcbot.agent.*`。不在 `plugin/**` 为 agent 加产品插件。不把进服自动 `open` 写进本刀（将来由集成方在 Storage 已安装处显式调用，方案另议）。
- **Acceptance** `./gradlew :agent:test --tests 'mcbot.agent.*Host*'`（或等价测试类）。同一 catalog 目录 + 两个 workspace 根：配置共享、transcript 隔离；`close` 后旧 `WorkspaceRoot` 拒绝读写。

第 1–6 刀不依赖第 7 刀。没有进服接线时，用测试 Path 即算完成。

## 6. 风险与依赖

| 风险 | 处理 |
| --- | --- |
| `:mcp → :agent` 已存在，为了 `ToolCapability` | 工具目录端口定义在 `mcbot.agent.tool`，实现放在 `mcp`。不要让 agent 去调 `McpToolRegistry` |
| 把 `PlatformPlugin` / `mod/plugin` 当成 agent 启动前提 | Agent 不用该 SPI。`AgentHost` 可后做；缺 Host 时仍用分散 API + Path 测试 |
| Forge 合编 `:agent` 后顺手在事件里 new agent | 合编不等于装配。`mcbot.forge` 继续不 import agent |
| 历史写进 `agent_catalog.json` 或新建 json.table | 历史只在 `{存档}/mcbot-workspace/context/` |
| 命令沙盒不是容器 | 与 TS 一样靠 cwd、HOME、TMP 和文件工具禁闭。文档与提示词要求命令留在沙盒内；不要在本方案里做 chroot 或网络策略的额外产品 |
| `WorldStorage` 增方法会改 Forge 实现 | 只加路径方法。不要在适配器里打开文件或调用 catalog |
| 供应商密钥进日志或子进程环境 | 展示用 `maskForClient`；命令环境显式构造，不复制 `System.getenv()` |
| 空的 `skill/`、`annotation/` | 不要填。Skill 资源仍由 `mcbot.mcp.skill.SkillResources` 解析，agent 只消费已经生成的说明文本 |
| TS 与 Java 同时写同一份历史 | Java 不读不写账号目录。TS 进程不再是 MC agent 的运行时 |

依赖方向（生产代码，箭头表示左侧依赖右侧）：

```text
:agent            → :common
                    → :platform:storage 等  仅当 Host/集成方显式读 Storage 时；本方案第 7 刀 MVP 可仍只靠 Path，无新增生产依赖
:platform:storage → :common
:mcp              → :agent, :common, :task
:platform:forge   → 平台模块；源码不依赖 agent 类型
```

`:common`、`:platform:api`、`:platform:storage` 都不依赖 `:agent`。
