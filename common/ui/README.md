# `mcbot.common.ui` — 顶级 BlockUI 宿主

**权威说明**：[docs/ui-modules.md](../../docs/ui-modules.md)

- 本目录（B 能力 **`ui/`**）存放 **路由级 / 整屏** `@Ui` 类：`Ui.show(…)` 的直接入口。
- 可嵌入 `ui` 的基础组件标签；**不要**依赖其它玩法模块（`an-behavior`、`an-navigation` 等）的 UI 类。
- 每个顶级宿主在本模块 `CommonUi.registerComponents(UiClientPort)` 中注册（见文档 §4）。

XML：`common/src/main/resources/assets/mcbot/gui/`（与 common 模块资源同 JAR 合入）。