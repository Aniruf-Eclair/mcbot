# `:platform:plugin`

Loader-neutral **platform extension / lifecycle plugin SPI** for mcbot.

Like **`:platform:console`** and **`:platform:storage`**, this is a **standalone** Gradle module under `platform/` — **not** part of `platform/api` (MC/loader wrapper contracts).

## Belongs here

- `PlatformPlugin` lifecycle hooks (`onServerStarted`, `onServerStopped`, `onServerTickEnd`).
- `PlatformPlugins` registration and ordered dispatch.

Optional code registers implementations via `PlatformPlugins.register` before the loader fires lifecycle events.

## Does not belong here

- **MC wrapper contracts** (`mcbot.platform.api.*`) — use `:platform:api`.
- **Console** or **storage** products (`:platform:console`, `:platform:storage`).
- **Forge event bus subscribers** — live in **`:platform:forge`** under `mcbot.forge.plugin.*` and call into api ports / facades.

## Loader wiring

Forge `ForgePlatformEvents` installs storage and platform context, then calls `PlatformPlugins.fireServerStarted()` (and matching stop / tick-end hooks). Built-in Forge hooks remain `@Mod.EventBusSubscriber` classes in `mcbot.forge.plugin`, not `PlatformPlugin` implementations, unless explicitly registered.