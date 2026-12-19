# `ui` — 基础 UI 组件库（`:ui`）

**权威说明**：[docs/ui-modules.md](../docs/ui-modules.md)

- Gradle 模块 **`:ui`**（`settings.gradle` + forge/neoforge `bundledSourcePaths` / `implementation`）。
- 包名 **`mcbot.ui.*`**：可复用、**无玩法语义** 的 `@Ui` 小块（chip、行、槽位条、页脚等）。
- 仅依赖 **` :platform:ui`**；在 `UiKit.registerComponents(UiClientPort)` 中注册。
- 玩法模块 **不应** 互相引用 UI；`common/ui` 与 `aniruf`、`agent` 的装配层可引用本模块标签。

XML：`src/main/resources/assets/mcbot/gui/`。