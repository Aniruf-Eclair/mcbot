# aniruf

This module wraps operations involving the controlled player. [Platform](../docs/platforms.md) defines the neutral session and game ports. [Motion](../an-motion/README.md) coordinates action offers within each tick. [Task](../docs/task-scheduling.md) manages the lifetime and resources of longer-running work.

| Package | Responsibilities |
| --- | --- |
| `backpack`, `equipment`, `mainhand`, `offhand` | Inventory and equipment operations |
| `vision`, `interact` | Vision queries, block use after a successful pick, player access to the companion menu |
| `ui` | Backpack and menu panels |
| `slice` | Install a driver for a frozen `AnirufSlicePlan`. The caller manages the previous driver |
| `session` | Delegate session pulse enrichment to `an-motion` |

See [Aniruf](../docs/aniruf.md) for the session lifecycle and interaction semantics. The module depends on `:common`, `:an-motion` and `:platform:api`.
