# mcbot

> 给 Minecraft 里的 AI 一副自己的手脚和身体。

模型是意识层，mod 是身体。

意识看场面、做取舍、决定这一下要干什么。身体把这个决定做成接近正常人的反应：看见、移动、动手、停住。

模型擅长临场判断，这件事交给意识。mod 把行为磨完整，让身体的反应靠近一个正常人。

所谓「真正的身体」其实有争议：它并不是说 mod 要替代模型变成另一个意识，也不是把 AI 塞进一个人形外壳。对我而言，它更倾向于一种可以**托管**的身体——大部分时候身体自己按规则和直觉运转，不必每一步都等模型发指令；而意识（模型）可以随时对这套托管施加影响：给意图、改目标、纠偏、打断和取舍。

这种关系有点像脉冲神经网络或自组织的自进化网络：低层由大量局部连接与反馈维持动态稳定，高层不必逐点计算，只需要在关键节点注入影响。mod 就是在做这套「低层」。

## 如何使用

需要 **Java 17** 与 **Minecraft Forge 1.20.1**。

**自己跑开发客户端**（仓库根目录）：

```bash
export JAVA_HOME="$(/usr/libexec/java_home -v 17)"
./gradlew runClient
```

**配置伙伴的模型**：实例配置在 `{gameDir}/mcbot-data/agent_catalog.json`（默认 `run/client/mcbot-data/agent_catalog.json`），填入模型供应商的槽位、地址、模型名与密钥。

**本机 MCP**：由存档 `serverconfig/mcbot-server.toml` 的 `consoleEnabled` / `mcpPort` 控制，默认 `http://127.0.0.1:38471/mcp`。

**进世界之后**：Forge 会在 `ServerStarted` 后自动为伙伴（`Aniruf`）执行 embodiment 并绑定；死亡也会自动 `respawn` 再绑定。可用 JVM 参数 `-Dmcbot.anirufEmbodiment=false` 跳过自动绑定。

当前已经能玩的是移动、观察、注意力、唤醒这些基础能力；更多玩法仍在建设中。

## 制作目的

让 AI 在我的世界里拥有自己的手脚和身体。AI 只负责意识层——看场面、做取舍、做决定；物质的身体由 mod 实现。

之所以做这个，是因为现在的 Agent 用 MC 不像人，而且消耗巨大。原因大部分在于：很多方案都是不断调用 Agent，让它自己去和世界沟通，每次取回来的信息效率非常低。网上也有不少项目，但大多是在已有控制架构上，给 Agent 和 MC 搭一座沟通的桥——桥也仅仅是桥，做不到让它真的拥有自己的身体，也做不到在同样的时间里把信息效率最大化、把控制做得足够精细。

模型本身还有两个大问题：延迟和静态化。大部分情况下，模型没法像人脑一样处理动态的画面，体现在模型上就是缺少动态输入、动态输出。这想法还扯得有点远。以目前的模型局限来说，我能做的就是给它定制一副更优的身体，让它能在我的世界里和我们一起玩；同时，也是为了未来真正能动态处理输入输出的模型做准备。换句话说，不是让模型事必躬亲地控制每一个动作，而是让身体托管日常，意识只在需要时影响身体。

## 现在做到哪了

这是项目的第二版。第一版开始时做了很多东西，拉了一坨；现在这一版重新整理了架构，但依然有很多架构性问题。目前实现的还只是移动、观察、注意力、唤醒等相关的基础方法，以及底层接口的包装（`platform`、`aniruf`、`an-motion`、`task`、`attention`、`agent`、`mcp`、`lua` 等模块）。注意力和唤醒还没有完全理清，还有很多东西没有落地。

更多模块与文档见 [docs/README.md](docs/README.md)。

## 为什么现在开源

说到底，这个项目也是我突发奇想去搞的。我的精力已经很难支撑下去了——人话就是正反馈不够，而且我也进入了 token 荒年，手写代码的能力基本退化（。

本人目前是个大二学生，有幸到处蹭 token，才把自己的想法一步步优化到现在这样。

所以只能先提前公布项目，希望广大网友能一起完善它。也顺便给自己一些别的时间去学习，把自己的代码能力找回来——至少自己是个小碳基模型，还能发挥一点作用。

开源是为了运用群众的智慧，让这副「身体」真正长出来。

另外，这个新仓库没有迁旧仓库的 git 历史。除了旧历史本身比较乱（就是屎）之外，也因为提示词里有时会突发奇想塞点好玩的，后面想想还是不要，于是又删了——那些东西留在历史里也没什么意义。旧历史仍旧留在原来的仓库里，新仓库从干净的状态开始。

## 快速开始

Forge 1.20.1 / Java 17。从仓库根目录：

```bash
export JAVA_HOME="$(/usr/libexec/java_home -v 17)"
./gradlew runClient
```

常用命令：

```sh
./gradlew projects
./gradlew :platform:forge:build
./gradlew :platform:forge:compileJava
```

开发存档与日志默认在 `run/client/`（本地目录，通常不提交）。Forge 本机 MCP 由存档 `serverconfig/mcbot-server.toml` 的 `consoleEnabled` / `mcpPort` 控制，默认 `http://127.0.0.1:38471/mcp`。

完整开发文档与模块说明见 [docs/README.md](docs/README.md)；协作约定见 [AGENTS.md](AGENTS.md)。

## 许可

> 目前先选非商用（CC BY-NC-SA 4.0）——主要是不太想看到有人拿这玩意儿搞钱；其实也就意思一下，这玩意儿大部分情况下也没啥用。但真愿意署名、非商业地拿去玩和改，欢迎得很。

- **作者 / 版权**：Aniruf-Eclair，Copyright (c) 2026 Aniruf-Eclair。
- **MCBot 自身代码**采用 [Creative Commons Attribution-NonCommercial-ShareAlike 4.0 International（CC BY-NC-SA 4.0）](LICENSE)：署名、非商业性使用、相同方式共享。再分发或修改 MCBot 代码须保留署名，不得用于商业目的，衍生作品须以相同许可共享。全文见根目录 [LICENSE](LICENSE)。
- **BlockUI** 作为独立的分发组件（独立 Forge mod jar）提供，保持 [GPL-3.0](third_party/blockui/src/main/resources/assets/blockui/legal/GPL-3.0.txt) 许可，不打包进 MCBot 的 jar；说明见 [third_party/README.md](third_party/README.md) 与 `third_party/blockui/src/main/resources/assets/blockui/legal/NOTICE`。
- 第三方依赖与 Forge MDK 模板（[Forge-MDK-LICENSE.txt](Forge-MDK-LICENSE.txt)）各自遵循其原有许可。

## 特别鸣谢

感谢这些模型的作者与模型本身：

- deepseek-flash
- qwen-3.8-flash
- GPT
- Grok（gork）
- Gemini

以及所有愿意一起完善这个项目的网友。
