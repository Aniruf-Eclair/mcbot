---
name: mcbot-ui
description: >-
  改 ui、common/ui、platform/ui，或 Forge/NeoForge 的客户端界面装配时使用。
  分层、引用方向和注册以 ui-modules.md 为准，宿主注解与打开屏幕以 ui-host.md 为准。
  玩法代码只依赖 mcbot.platform.ui。
---

# UI

改界面模块前 Read [ui-modules.md](../../../docs/ui-modules.md) 与 [ui-host.md](../../../docs/ui-host.md)。

| 层 | 路径 | 角色 |
| --- | --- | --- |
| 契约 | `:platform:ui`，`mcbot.platform.ui` | `@Ui`、`@Bind`、`UiHost`、`Ui.show`、`UiClientPort`。无 BlockUI、无 MC、无 loader |
| 基础组件 | `:ui`，`ui`，`mcbot.ui.*` | 可复用小块，只依赖 `:platform:ui` |
| 顶级屏幕 | `common` 的 `ui/` B，`mcbot.common.ui.*` | `Ui.show` 的整屏宿主 |
| 装配 | `:aniruf`、`:agent` 按需 `…/ui/` | 少数可以在父 XML 里组合多模块标签的地方 |
| 运行时 | `mcbot.forge.ui`、`mcbot.neoforge.ui` | 安装 `UiPlatforms`，注册命令。玩法不调用 `BOWindow.open()` |

玩法模块不要互相引用 UI。打开屏幕只用 `Ui.show`。宿主类公开无参构造，模板字段是 public `String` / `int` / `Integer`。XML 在 `assets/mcbot/gui/`。

`common/ui/README.md` 指向本文分层，不另立规则。
