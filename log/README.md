# mod/log

Unifies SLF4J output for loggers under the `mcbot` hierarchy into a single rolling file under `logs/mcbot/mcbot.log` (by default under the Minecraft game directory).

## Usage in code

Keep using `LoggerFactory.getLogger(...)` or Lombok `@Slf4j` with names in the `mcbot.*` package namespace. No Spring or custom facades.

## Forge client / server

`MCBot` calls `McbotLogging.install(McbotLogging.resolveLogDirectory(FMLPaths.GAMEDIR.get()))` at mod construction time. Log4j2 core is provided by Forge at runtime; this module compiles against it with `compileOnly`.

## Override log directory

```text
-Dmcbot.log.directory=/absolute/or/relative/path
```

When set, this path is the **directory** that will contain `mcbot.log` (not the file itself). When unset, logs go to `<gameDir>/logs/mcbot/`.

## Relation to `latest.log`

Installation **adds** a `RollingFile` appender on the `mcbot` logger with **additivity enabled**, so messages still flow to the existing console / `latest.log` pipeline. It does not replace Forge global logging.

## Non-Forge tests / tools

Optional standalone configuration:

```text
-Dlog4j2.configurationFile=classpath:log4j2-mcbot.xml
```

Ensure `log4j-core` is on the classpath; the XML uses a relative `logs/mcbot/` path from the working directory.