# `:platform:storage`

Loader-agnostic **path layout** for mcbot files under the Minecraft game (run) directory and world save.

Like **`:platform:console`**, this is a **standalone** Gradle module under `platform/` — **not** part of `platform/api` (which is only the MC/loader wrapper contracts).

## Belongs here

- Relative file and directory names (`StorageLayout`).
- `InstanceStorage` / `WorldStorage` contracts and the `Storage` install facade.
- Defaults such as `gameDirectory/logs/mcbot` and `serverconfig/mcbot-server.toml`.

`WorldStorage` exposes world-relative paths such as `serverconfig/mcbot-server.toml`.

JSON file table CRUD (`@JsonTable`, `JsonTableMappers`) lives in **`:common`** (`mcbot.common.json.table`); this module only supplies path segments. The default instance data directory is `{gameDir}/mcbot-data` via `InstanceStorage.jsonTableDirectory()` and `StorageLayout.JSON_TABLE_DATA_SEGMENT`.

## Does not belong here

- **MC wrapper contracts** (`mcbot.platform.api.*`) — use `:platform:api`.
- **[Agent instance configuration](../../docs/agent-catalog.md)** lives in `mcbot.agent.catalog`. Its mapper accepts a directory path. Storage depends only on `:common` for production code.
- **Agent tool catalog metadata** — `ToolCapability` stays in **`:agent`** (`mcbot.agent.tool`) for `@McpTool#agentCapability`.
- **Console** command/MCP product (`:platform:console`) and forge console runtime.
- **TOML key parsing** or feature flags (`ForgeConsoleServerConfig`, `ForgePublicLogConfig`, `ForgeEntitySimulationConfig`, `PublicLogConfigKeys`, etc.).
- **Log4j** appenders and rolling policy (`mod/log`, `log4j2-mcbot.xml`).

Extension modules that need paths after server start should call `Storage.instance()` / `Storage.world()` (installed by the loader). For compile-time segment names only, depend on `StorageLayout`. See [json-table.md](../../docs/json-table.md) for mapper usage in `:common`.