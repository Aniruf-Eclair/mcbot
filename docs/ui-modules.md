# UI 模块分层（Vue 式目录与依赖）

与 BlockUI 运行时、注解契约见 [ui-host.md](ui-host.md)。本文约定 **mod 下玩法 UI 放哪、谁可以引用谁、注册进客户端的位置**。

---

## 1. 四层对照（Vue 心智模型）

| 层级 | Gradle / 路径 | Java 包（目标） | 角色 |
| --- | --- | --- | --- |
| **运行时契约** | `:platform:ui` | `mcbot.platform.ui` | `@Ui`、`@Bind`、`UiHost`、`Ui.show`、`UiClientPort`；**无** BlockUI / MC / loader |
| **基础组件库** | `:ui` → `ui/` | `mcbot.ui.*` | 已包装好的**可复用**小块（chip、hint、槽位条等）；只依赖 `platform:ui` |
| **顶级界面** | `common` 下的 **`ui/` B** | `mcbot.common.ui.*` | **整屏 / 路由级**宿主（打开即 `Ui.show(Root.class)`）；可嵌入 `mcbot.ui` 与 `common.ui` 子树 |
| **装配层** | `:aniruf`、`:agent` | 各模块 `…/ui/`（按需） | **少数**允许组合多模块 UI 的地方：父 XML 里写多个子标签、接业务状态 |

Loader 实现仍在 `platform/forge`、`platform/neoforge`（`ForgeUiClient` / `registerComponent` → BlockUI `Loader` 标签工厂）。

---

## 2. 依赖规则（硬）

```text
platform:ui          ← 所有人只依赖这一层契约（+ 各自资源 JAR 合入客户端）

mod/ui               → implementation(platform:ui)

common (ui B)    → implementation(platform:ui, :ui)   # 顶级屏可用基础组件

aniruf, mod/agent → implementation(platform:ui, :ui, common 的 ui 包路径)

其它 <玩法 A>     → 默认 **禁止** 依赖任何模块的 `UiHost` / XML 组件类
                         玩法数据走 Aniruf / MCP / platform/api；界面只在 common/ui 或 aniruf/agent 暴露
```

- **不要** `an-behavior` ↔ `an-navigation` 等玩法模块互相 `import` 对方的 `*Screen` / `*Panel`。
- **不要** 玩法模块直接 `import mcbot.forge.ui` / BlockUI。
- 子组件在父 XML 里用 **类名标签**（如 `<DemoStatsChip …/>`），不靠 Java 交叉引用组装树（与 Vue 单文件 + 模板一致）。

---

## 3. 目录约定（每个可复用 UI 一块）

与 Vue「组件 + 模板」一一对应：

```text
<模块>/<可选 B>/ui/
  <ComponentName>.java      # extends UiHost, @Ui, public 模板字段, @Bind
  …
src/main/resources/assets/mcbot/gui/
  <component_name>.xml        # @Ui 推导名或 value=；嵌入时标签 = Java 简单类名
```

**`common/ui/`**（`mcbot.common.ui`）

- 放 **顶级** `@Ui` 宿主：用户或 Agent 直接 `Ui.show(…)` 的入口屏。
- 例（规划）：`CommonBackpackScreen`、`SettingsRootScreen`。
- XML 仍在对应模块的 `assets/mcbot/gui/`，资源随模块 JAR 合并。

**`ui/`**（Gradle 模块 `:ui`，已接入 `settings.gradle` 与 forge/neoforge `bundledSourcePaths`）

- 放 **无玩法语义** 的基础块：`UiDialog`、`UiPopover`、`UiSlotGrid`、`UiLabeledRow` 等。
- 可被 `common.ui`、demo、`aniruf`/`agent` 的父 XML 引用。
- 当前 demo 中的 `DemoStatsChip` / `DemoHintPanel` **迁移目标**是 `ui`（`platform.ui.demo` 仅保留框架演示与 dev 命令）。

### 基础组件：Dialog / Popover

| 组件 | Vue 类比 | 模态 | 典型用途 |
| --- | --- | --- | --- |
| **`UiDialog`** | `<dialog>` / `Modal` | 内容区像对话框；是否全屏遮罩由**父** `<window pause lightbox>` 决定 | 确认、警告、短表单 |
| **`UiPopover`** | `Popover` / 锚定浮层 | 否（`@Ui(pause=false, lightbox=false)`） | 提示、上下文说明、轻操作 |

**公共模板字段（父 XML 标签属性可覆盖）**

- `UiDialog`：`dialogTitle`、`message`、`confirmLabel`、`cancelLabel`（Java 侧有默认值）。
- `UiPopover`：`popoverTitle`、`popoverBody`。

**`@Bind` 方法**：`UiDialog` — `confirm`、`cancel`、`closeDialog`；`UiPopover` — `closePopover`（默认 `close()` 嵌入子树）。

**嵌入示例**（父屏 `assets/mcbot/gui/my_screen.xml`，标签须已在 `UiKit.registerComponents` 登记）：

```xml
<UiDialog pos="80 60" size="360 200"
          dialogTitle="Delete save?"
          message="This cannot be undone."
          confirmLabel="Delete"
          cancelLabel="Keep"/>
<UiPopover pos="400 40" size="280 140"
           popoverTitle="Tip"
           popoverBody="Hold sneak to fine-tune placement."/>
```

改字段后对该 **子** host 调 `refreshTemplates()`（见 [ui-host.md](ui-host.md)）。

**`aniruf/…/ui`、`agent/…/ui`**

- 放 **与本产品强绑定** 的装配屏：例如 Agent  shell、伙伴面板，XML 内 `<CommonXxxScreen/>` + `<UiSlotGrid/>`。
- 此处允许引用 `mcbot.common.ui`、`mcbot.ui`；仍 **不要** 引用其它玩法 A 的 ui 包。

---

## 4. 注册到哪里（客户端一次性登记）

BlockUI 只认识 **已注册** 的标签名（= `UiHost` 类简单名）。

### 4.1 每模块注册入口

每个带 `@Ui` 组件的模块提供一个 **纯 Java** 登记类，例如：

```java
public final class UiKit {
    private UiKit() {}
    public static void registerComponents(UiClientPort port) {
        port.registerComponent(UiSlotGrid.class);
        port.registerComponent(UiLabeledRow.class);
    }
}
```

```java
public final class CommonUi {
    private CommonUi() {}
    public static void registerComponents(UiClientPort port) {
        port.registerComponent(CommonBackpackScreen.class);
    }
}
```

规则：

- **只注册本模块声明的 `UiHost` 类**（含本模块 XML 会被父级引用的子组件）。
- **不要**在一个模块里 `registerComponent` 别的模块的类。

### 4.2 启动时合并（platform forge / neoforge）

在 `ForgeUiClient.ensureInitialized()`（NeoForge 对称）中，按**固定顺序**调用各模块 `registerComponents`，例如：

```text
1. UiKit.registerComponents(port)           // mod/ui
2. CommonUi.registerComponents(port)      // common/ui
3. AnirufUi.registerComponents(port)        // aniruf（若有）
4. AgentUi.registerComponents(port)         // mod/agent（若有）
5. UiDemo.registerComponents(port)          // 仅 dev：platform/ui demo，可选或后置
```

当前代码仅第 5 步（`UiDemo.registerComponents()`）；引入 `ui`、`common/ui` 后把 1–4 插在 demo 之前。

### 4.3 与 `/ui` 命令（规划）

- 顶层屏在 **`CommonUi` 或装配层** 用 `UiCommandRegistration` 登记名称（如 `mcbot_ui_backpack` → `Ui.show(CommonBackpackScreen.class)`）。
- **Dev demo** 命令继续由 `UiDemoCommands` 注册，不与产品命令混在一个类里。

---

## 5. 打开与组合（用法摘要）

```java
// 顶级：只在 common / aniruf / agent 或命令回调里
Ui.show(mcbot.common.ui.backpack.CommonBackpackScreen.class);

// 父 XML 内嵌基础块（Java 无需 import 子类）
// assets/mcbot/gui/common_backpack_screen.xml
//   <UiSlotGrid pos="…" …/>
//   <AnirufStatusChip pos="…" …/>   ← 仅 aniruf 模块注册的标签
```

动态改 public 模板字段后，对**该 host** 调 `refreshTemplates()`；改嵌入子组件字段后对**子 host** 调（见 [ui-host.md](ui-host.md) 嵌入节）。

---

## 6. 与现有 demo 的关系（过渡）

| 现状 | 目标 |
| --- | --- |
| `mcbot.platform.ui.demo.*` + XML 在 `:platform:ui` | Demo 留在 platform；**产品组件迁出** |
| `UiDemo.registerComponents()` 注册全部 | 拆成各模块 `*Ui.registerComponents` + 引导类合并 |
| `:ui` 已存在 | `common` 的 `ui` B 依赖 `:ui`（待接） |

迁移时：**先**建新模块与注册链，**再**移动类与 XML，**最后**改 XML 标签包名与父引用；保证 forge `runClient` 资源仍含 `assets/mcbot/gui/*.xml`。

---

## 7. 快速检查清单（新增一个组件）

1. 类放在正确模块：`ui`（基础）/ `common/ui`（顶级）/ `aniruf|agent/ui`（装配）。
2. 同模块 `assets/mcbot/gui/<snake>.xml`；`@Ui` 与文件名一致。
3. 在本模块 `*Ui.registerComponents` 里 `registerComponent`。
4. 确认 `ForgeUiClient.ensureInitialized` 已调用该登记类。
5. 若为顶级屏：登记命令或 `Ui.show` 入口；**不要**在无关玩法模块 `import` 该类。