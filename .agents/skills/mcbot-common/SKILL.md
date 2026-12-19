---
name: mcbot-common
description: >-
  改 common，或使用 JsonTable、AnirufParam、AnirufResult、结果附加时使用。
  JSON 文件表以 json-table.md 为准。resultappend 的 README 是讨论稿，落地前先核对源码。
---

# common

`common` 放跨模块基础载荷、几何、HTTP、工具索引和 JSON 文件表。`common/aniruf` 提供 `AnirufParam`、`AnirufResult`。它不是玩法 domain，A 根不要收纳各模块的业务。

改 JSON 表前 Read [json-table.md](../../../docs/json-table.md)。

- 行类型 `extends JsonTableRaw`，主键在基类 `id`。`delete*` 是物理删除，不自动把 `deleted_flag` 置真。
- `JsonTableService` 只作为 `:common` 里的可选辅助，玩法模块不要照这个目录再套一层 service。

[resultappend/README.md](../../../common/resultappend/README.md) 是讨论稿，文中类型和策略标为提案。实现前以源码为准，不要把提案类型当成已有 API。

`common/ui` 的分层归 [mcbot-ui](../mcbot-ui/SKILL.md)。entity / player / aniruf 术语归 [mcbot-aniruf](../mcbot-aniruf/SKILL.md)。
