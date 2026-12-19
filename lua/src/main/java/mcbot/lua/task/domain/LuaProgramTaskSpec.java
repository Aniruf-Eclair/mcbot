package mcbot.lua.task.domain;

import java.util.Set;

import lombok.Data;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.task.spec.TaskSpec;

/** One queued Lua program run backed by {@link mcbot.lua.task.LuaTaskQueue}. */
@Data
public class LuaProgramTaskSpec implements TaskSpec {
    @InfoParam(ParamTag.DETAIL)
    private final String source;

    @InfoMethod({MethodTag.TASK, MethodTag.STATE})
    @Override
    public Integer total() {
        return 1;
    }

    @InfoMethod({MethodTag.TASK, MethodTag.STATE})
    @Override
    public Set<String> resources() {
        return Set.of();
    }
}