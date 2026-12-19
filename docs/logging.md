# Mcbot 文件日志

延伸模块与平台代码继续使用 SLF4J（`LoggerFactory` / `@Slf4j`），logger 名保持在 `mcbot.*` 包命名空间内。

## 默认路径

Forge 启动时，`:log` 模块的 `McbotLogging.install` 在 `MCBot` 构造器最早执行，将 `mcbot` logger 挂到滚动文件：

| 项 | 值 |
| --- | --- |
| 目录（默认） | `<游戏目录>/logs/mcbot/`（`FMLPaths.GAMEDIR` + `logs/mcbot`） |
| 主文件 | `mcbot.log` |
| 滚动 | 约 10 MB × 5 个 `mcbot-%i.log` |

开发客户端常见游戏目录为 `run/client/`，因此默认文件多为：

`run/client/logs/mcbot/mcbot.log`

## JVM 覆盖目录

```text
-Dmcbot.log.directory=/path/to/dir
```

属性名常量见 `mcbot.log.constant.McbotLogProperties#DIRECTORY_PROPERTY`。值为**目录**（内含 `mcbot.log`），不是单文件路径。

## 与 `latest.log` 的关系

实现只在 Log4j2 上为 logger **`mcbot`** 增加 `RollingFile`，**保持 additivity**，不拆卸 Minecraft / Forge 已有 Console 与 `run/client/logs/latest.log` 管线。`mcbot.*` 日志会同时出现在 `latest.log`（经原有根 logger）与 `mcbot.log`。

## Gradle

- 子工程 `:log`（`mod/log`）
- `:platform:forge` 通过 `forgeMain.output.dir(logMain.output)` 合编，与 `:task`、`:aniruf` 相同

更多说明见 [log/README.md](../log/README.md)。