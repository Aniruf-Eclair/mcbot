# MCBot 共享契约

本仓库为 **根目录 Gradle Minecraft mod**（Forge 等模块见 [settings.gradle](settings.gradle)）。

- **协作与派工**：[AGENTS.md](AGENTS.md)
- **模块与玩法文档**：[docs/README.md](docs/README.md)
- **构建与开发客户端**：[README.md](README.md)

历史上曾存在独立的 Web / 桌面控制栈与跨目录「共享契约」；该栈已移除，**不再**以本文件描述进程间 API 或目录所有权。现行边界以 Gradle 模块依赖、`platform/api` 契约与各 `docs/*.md` 为准。