# UI host (BlockUI client)

Minimal Vue-style layer over vendored BlockUI.

**mod 内组件放哪、谁引用谁、注册链**：见 [ui-modules.md](ui-modules.md)（`common/ui` 顶级屏、`ui` 基础块、`aniruf` / `agent` 装配）。

| Layer | Package / module | Role |
| --- | --- | --- |
| **Contract** | `mcbot.platform.ui` (`:platform:ui`) | `@Ui`, `@Bind`, `UiHost`, `Ui.show`, `UiClientPort`, `UiDemoCommands`, `UiCommandRegistration`, pure helpers — **no** BlockUI / MC / loader types |
| **Forge** | `mcbot.forge.ui` | `ForgeUiClient`, BlockUI runtime, `UiClientSetup`, thin `UiClientCommands` |
| **NeoForge** | `mcbot.neoforge.ui` | `NeoForgeUiClient`, mirrored runtime, `UiClientSetup`, thin `UiClientCommands` |

Feature and demo code import **only** `mcbot.platform.ui`. The loader installs `UiPlatforms.install(…)` on client setup.

## Open a screen

```java
Ui.show(DevGreetingScreen.class);
Ui.show(DevGreetingScreen.class, host -> host.name = "Steve");
```

Uses `Minecraft.getInstance().submit` and `setScreen` inside the loader client — do not call `BOWindow.open()` from feature code.

## Host class

- Annotate with `@Ui` (`mcbot.platform.ui.annotation.Ui`): optional `value()` XML stem, `pause` / `lightbox` (applied before XML load).
- Extend `UiHost`; provide a public no-arg constructor.
- **Templates:** public `String` / `int` / `Integer` fields → `{fieldName}` in XML text.
- **`@Bind` on field:** `<input id="…">` for `String`, `int`, `Integer`; updates field on keystroke and calls `refreshTemplates()`.
- **`@Bind` on method:** `<button id="…">`; `void` no-arg; empty `value()` uses method name as id.

XML path: `mcbot:gui/<name>.xml` — from `@Ui.value()` or class simple name minus trailing `Screen`/`View`, PascalCase → snake_case.

## Demo

- Class: `mcbot.platform.ui.demo.DevGreetingScreen`
- XML: `assets/mcbot/gui/dev_greeting.xml`
- Commands (integrated client, Forge and NeoForge): `/mcbot_ui_demo`, `/mcbot_ui_shell` — names and actions defined in `mcbot.platform.ui.demo.UiDemoCommands`; each loader’s `UiClientCommands` registers them via `UiCommandRegistration`.
- Parent + embedded component: `AgentShellScreen` + `assets/mcbot/gui/agent_shell.xml` — `/mcbot_ui_shell`

## Child components in XML

Register `@Ui` host classes on the client (`UiClientPort#registerComponent`, demos via `UiDemo.registerComponents()`); BlockUI `Loader` maps **XML tag = Java simple name** (e.g. `<DevGreetingScreen …/>`).

- Embed tag attributes (except layout attrs `pos` / `size` / `id` / …) map to the child host’s **public** `String` / `int` / `Integer` fields (same parsing as bound inputs).
- Child XML is `mcbot:gui/…` from the child’s `@Ui` / class name; `@Bind` and `{template}` fields are scoped to the embedded subtree.
- `{parentField}` attribute values read from the **parent** host’s public template fields when embedding.
- Parent `refreshTemplates()` refreshes parent-owned text only, then re-refreshes each embedded child with **its** `BindingContext`; after you mutate a child’s public template fields in code, still call that child’s `refreshTemplates()`.
- `close()` / `onClose()` on the root host propagate to embedded child hosts.

## BlockUI `Loader` and resource reload

BlockUI reads GUI XML through `com.ldtteam.blockui.Loader.INSTANCE`. That listener must be on the client resource manager or `Loader.createFromXMLFile` fails with **Gui was not found** (`xmlCache` empty).

Forge and NeoForge register it in `UiClientSetup` on `RegisterClientReloadListenersEvent`:

```java
event.registerReloadListener(Loader.INSTANCE);
```

After registration, `/reload` and pack changes refresh the XML cache like vanilla reload listeners.
