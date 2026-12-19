# Third-party libraries (`third_party`)

Vendored dependencies built as Gradle subprojects. BlockUI is built and distributed as an independent Forge mod jar (`modId` `blockui`, GPL-3.0); it is not merged into the mcbot jar.

## blockui

| | |
| --- | --- |
| **Upstream** | [ldtteam/BlockUI](https://github.com/ldtteam/BlockUI) |
| **Branch** | `version/1.20.1` (Minecraft 1.20.1) |
| **Pinned commit** | `542ff0d43615a638d87410fce00b6c29c2313509` |
| **License** | GPL-3.0 |
| **Gradle module** | `:third_party:blockui` |
| **Package** | `com.ldtteam.blockui` (unchanged vs upstream) |

**Modified by mcbot.** The vendored code is packaged as its own Forge mod jar with a minimal `@Mod("blockui")` entry point (`com.ldtteam.blockui.mod.BlockUIMod`); the upstream dev/test GUIs are not registered. It is not bundled inside the mcbot jar — mcbot declares a mandatory `blockui` dependency in `mods.toml` and uses `compileOnly` for compilation; in dev runs the separate `blockui` mod is loaded from its own source set. License text and NOTICE ship inside the blockui jar under `assets/blockui/legal/`.

### Runtime text bindings (mcbot extension)

GUI XML text attributes support, in order:

1. **i18n** — existing `$(key)` / `${key}` (unchanged).
2. **Context** — `{name}` placeholders filled from a `BindingContext` when opening a window.

**Missing binding key:** replaced with the **empty string** (not the literal `{key}`).

**Example**

```java
import com.ldtteam.blockui.binding.BindingContexts;
import com.ldtteam.blockui.views.BOWindow;
import net.minecraft.resources.ResourceLocation;

// XML: <text text="Hello {name}" />
var ctx = BindingContexts.builder().put("name", "Steve").build();
var window = new BOWindow(new ResourceLocation("mcbot", "gui/my_screen.xml"), ctx);
// After changing context:
window.setBindingContext(BindingContexts.builder().put("name", "Alex").build());
window.refreshBindings();
```

### mcbot UI host (`mcbot.platform.ui`)

Client UI framework (Gradle module `:platform:ui`) so feature code calls `Ui.show(MyScreen.class)` instead of constructing `BOWindow` directly. Screens extend `UiHost`, are annotated with `@Ui` (`mcbot.platform.ui.annotation.Ui`), use `@Bind` on fields (`<input>`) and no-arg methods (`<button>`), and load XML from `assets/mcbot/gui/` (see `mcbot.platform.ui.demo.DevGreetingScreen` / `dev_greeting.xml`). Demo client commands (`/mcbot_ui_demo`, `/mcbot_ui_shell`) are declared in `UiDemoCommands` and wired by Forge and NeoForge `UiClientCommands`; `UiClientSetup` installs the UI port. Details: `docs/ui-host.md`.

Full GPL-3.0 text: `third_party/blockui/src/main/resources/assets/blockui/legal/GPL-3.0.txt` (packaged in the blockui jar as `assets/blockui/legal/GPL-3.0.txt`).