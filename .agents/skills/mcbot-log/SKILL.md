---
name: mcbot-log
description: >-
  改 log、McbotLogging，或 mcbot.* 日志落盘路径时使用。
  延伸模块继续用 SLF4J，不自建门面。安装点与滚动文件见 logging.md。
---

# 日志

改 `log` 或日志安装前 Read [logging.md](../../../docs/logging.md) 与 [log/README.md](../../../log/README.md)。

延伸模块和平台继续用 `LoggerFactory` 或 Lombok `@Slf4j`，logger 名留在 `mcbot.*`。不引入 Spring 或另一套门面。

`MCBot` 构造时调用 `McbotLogging.install`。默认目录是游戏目录下 `logs/mcbot/`，主文件 `mcbot.log`。`-Dmcbot.log.directory` 覆盖的是目录，不是文件路径。Log4j2 core 由 Forge 在运行时提供，本模块 `compileOnly`。
