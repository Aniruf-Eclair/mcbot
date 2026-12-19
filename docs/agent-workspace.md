# Minecraft Agent 工作区

## 当前实现

[工程清单](../settings.gradle)中还没有独立的 `:workspace`。`agent` 的 `mcbot.agent.workspace` 按存档管理 `{存档根}/mcbot-workspace/`。`context/transcript.jsonl` 保存本存档的对话记录，`sandbox/` 供文件助手和命令使用。[模型配置](agent-catalog.md)按实例共享。

1. 服务端启动时，`ForgePlatformEvents` 安装 Storage 和平台上下文。`AgentServerBootstrap.install` 将实例配置目录与当前存档的工作区路径交给 `AgentHost.bind`，此时只绑定路径。
2. 首次收到 `PlayerJoined` 后，`AgentPublicChat` 通过串行队列调用 `AgentHost.activate`，打开 `WorkspaceRoot`。
3. 收到 `ServerStopping` 后，`AgentServerBootstrap` 注销监听并关闭公屏会话。已激活的 Host 随之关闭工作区，旧句柄不能继续读写或启动新命令，磁盘文件保留。

### Java 助手与公屏权限

- `root.files()` 可列目录、读写 UTF-8 文本、重命名和删除文件。路径相对 `sandbox/`，拒绝绝对路径和 `..`，逐段检查真实路径，拒绝经符号链接越界。`context/` 在文件助手的根目录之外。
- `root.commands().run(...)` 从 `sandbox/` 启动 shell，清空继承环境后设置系统命令搜索路径，将 `HOME` 和临时目录变量指向工作目录。执行限时 30 秒，标准输出与错误输出合计限 1 MiB。**命令不经过文件助手的逐路径检查，工作目录和环境设置不提供操作系统级隔离。**

当前公屏对话使用 `QueryLoop` 的 `publicChat` 模式，传给模型的工具列表为空，且拒绝工具调用。玩家不能通过公屏让模型使用上述 Java 助手编辑文件或执行命令。

### Lua 接入进度

文件助手能把 `.lua` 当普通文本读写。`LuaTaskQueue.submit` 接收源码字符串，执行逻辑由调用方提供的 `LuaProgramRunner` 决定，默认实现直接返回 `null`。当前没有从工作区读取脚本并交给 Lua 运行时的接线，也没有注册面向 Agent 的 Lua 文件读写或提交工具。详见[任务调度](task-scheduling.md)。

## 拟议方向（尚未实现）

独立的 `workspace` 在 `workspace/enum` 集中声明各模块选定的作用域（实例或存档）和相对路径。Java 包段按[目录约定](module-structure.md)使用 `enums`。同一根目录下检查规范化后的路径，拒绝重名或父子目录重叠。

目录归属与访问权限分开。Agent 可以像浏览本地项目一样，用普通文件工具或命令搜索其他模块向它开放的目录，按授权编辑文件。例如，Agent 编辑并保存一份 Lua 脚本，Lua 模块直接读取同一份文件。保存与提交执行分开，保存本身不触发运行。
