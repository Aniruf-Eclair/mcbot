# Minecraft Agent 实例配置（Catalog）

同一 `gameDir` 的世界共享一份供应商配置和两个 Minecraft 开关。换实例时使用各自的
`{gameDir}/mcbot-data/agent_catalog.json`。`mcbot.agent.catalog` 直接读写实例表，
不读写[存档沙箱](agent-workspace.md)。对话历史不进本表，见 [转写方案](agent-java-port-plan.md)。

## 与 WeBot 的分工

| 真源 | 存储边界 |
| --- | --- |
| [providers/types.ts](../../agent/providers/types.ts) | 对齐 `AgentRuntime.default_provider`、`providers` 和 `AgentProviderSlot`。本机 Codex 登录不移植。 |
| [desk/store.ts](../../agent/session/desk/store.ts) | Desk、微信账号和 `chat_id` 不移植。Java 不读写 `desk-sessions`。存档沙箱不是这张表。 |
| [minecraft-protocol.ts](../../agent/domain/minecraft-protocol.ts) | 当前实例表不按聊天或世界分行。`chat_id` 不是 workspace 主键。 |
| [minecraft-mcp.ts](../../agent/tools/minecraft-mcp.ts) | 工具目录是内存快照，不写入本表，也不写账号目录 Markdown。 |
| [prompts.yaml](../../agent/prompts.yaml)、[config/prompts.ts](../../agent/config/prompts.ts) | 提示词不写入本表。Java 侧资源见转写方案；`@Skill` 仍由 `SkillResources` 解析。 |

## 单表与读写

[AgentCatalogMapper](../agent/src/main/java/mcbot/agent/catalog/mapper/AgentCatalogMapper.java)
接收已解析的 `{gameDir}/mcbot-data` 目录。它通过 `AbstractJsonTableMapper` 使用
[JsonTable](json-table.md) 的 `JsonTableMappers.mapper(AgentCatalogRaw.class, dataDirectory)`（行类型继承 `JsonTableRaw`）。
`agent_catalog.json` 是只有一行的 JSON 数组，主键 `id` 固定为 `minecraft`。
`AgentCatalogCodec.toJson` 生成独立配置对象时去掉 `id`、`created_at` 和 `deleted_flag`。

| 字段 | 含义 |
| --- | --- |
| `default_provider` | 默认值为 `ds`。写入时将 `deepseek` 归一为 `ds`，将 `qwen`、`qw` 归一为 `bailian`。 |
| `providers` | 按 `ds`、`claude`、`google`、`bailian`、`openai`、`codex` 补齐。每项包含 `api_key`、`base_url`、`model`、`supports_thinking`、`supports_thinking_effort`。 |
| `minecraft_thinking_off`、`minecraft_dev_prompt` | Minecraft 的思考禁用和开发提示词开关，默认都为 `false`。 |
| `updated_at` | 最近一次保存的 Unix 秒数，未保存时为 `0`。 |
| `created_at` | 首次写入该行的 Unix 秒数；旧数据缺列时在下次保存时补齐。 |
| `deleted_flag` | 软删标记（默认 `false`）；mapper **不**自动过滤，查询方自行排除。 |

- `load()` 在缺表时返回默认配置，首次写入才创建文件。
- `save(document)` 整体替换配置并刷新时间。表内 `api_key` 为明文，向客户端展示前调用 `AgentCatalogMerge.maskForClient`。
- `mergeAndSave(overlay)` 保留空白密钥、含 `***` 的掩码、空白 URL 和空白模型对应的旧值。未提供的供应商保持原配置。提供的供应商更新能力开关，两个 Minecraft 开关取自 overlay。未知默认供应商保留原选择。
- 坏表读取或合并时报错，保留原文件。旧世界目录 `data/mcbot-agent/` 下的文件不会自动导入或删除。

## 调用边界

`:agent` 与 [`:platform:storage`](../platform/storage/README.md) 各自只依赖 `:common` 这一生产工程。
进程内取目录时，在 Storage 安装后调用 `Storage.instance().jsonTableDirectory()`，把该 `Path` 传给 `AgentCatalogMapper`。不要为此新建装配工程。见 [转写方案](agent-java-port-plan.md)。
只允许受信任的配置管理调用这些同步读写方法，调用方应避开服务器 tick。

读取或合并后的返回值都包含原始密钥。展示时调用
[AgentCatalogMerge.maskForClient](../agent/src/main/java/mcbot/agent/catalog/AgentCatalogMerge.java)，
长度不超过 8 的非空密钥显示为 `***`，更长的仅保留首尾各 4 个字符。回写展示内容时使用
`mergeAndSave`，避免用 `save` 将掩码写成真实密钥。
