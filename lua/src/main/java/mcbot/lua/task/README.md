# Lua program task queue

脚本队列在 **`mcbot.lua.task`**，调度委托 **`task`**（`TaskSchedulingPolicy.SERIAL`）。  
约定见 [task-scheduling.md](../../../../../../../docs/task-scheduling.md)（`docs/`）。

恢复 `LuaPrograms` / MCP 工具时：用 `LuaTaskQueues.serial(...)` 构造队列，快照走 `LuaTaskQueue.View` / `Snapshot`，不在 `program/` 再实现调度器。