package mcbot.lua.task;

import com.google.gson.JsonElement;

/** Executes one Lua program. A normal return, including nil, denotes successful execution. */
@FunctionalInterface
public interface LuaProgramRunner<C> {
    JsonElement run(String source, C context, LuaTaskQueue.Gate gate, LuaExecutionTrace trace) throws Exception;
}