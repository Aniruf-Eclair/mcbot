package mcbot.lua.task;

import java.util.ArrayList;
import java.util.List;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Lightweight execution trace for queue snapshots (full hook wiring arrives with {@code LuaRuntime}). */
public final class LuaExecutionTrace {
    private volatile LuaTaskQueue.ExecutionProgress progress;
    private volatile List<LuaTaskQueue.ToolCorrection> corrections = List.of();

    @InfoMethod({MethodTag.TASK, MethodTag.OBSERVATION})
    public LuaTaskQueue.ExecutionProgress snapshot() {
        return progress;
    }

    @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
    public List<LuaTaskQueue.ToolCorrection> corrections() {
        return corrections;
    }

    @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
    public void corrected(@InfoParam(ParamTag.DIAGNOSTIC) LuaTaskQueue.ToolCorrection correction) {
        var updated = new ArrayList<>(corrections);
        updated.add(correction);
        corrections = List.copyOf(updated);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
    public LuaTaskQueue.ExecutionProgress terminalSnapshot() {
        var current = progress;
        if (current == null) return null;
        return new LuaTaskQueue.ExecutionProgress(
                current.source(),
                current.line(),
                current.luaFunction(),
                null,
                current.lastMethod(),
                current.completedCalls(),
                current.loops());
    }
}