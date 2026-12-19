package mcbot.lua.task;

import mcbot.lua.task.domain.LuaProgramTaskSpec;
import mcbot.task.spec.TaskHandler;
import mcbot.task.spec.TaskSnapshot;

final class LuaProgramTaskHandler<C> implements TaskHandler<LuaProgramTaskSpec> {
    private final LuaTaskQueue<C> owner;

    LuaProgramTaskHandler(LuaTaskQueue<C> owner) {
        this.owner = owner;
    }

    @Override
    public Class<LuaProgramTaskSpec> specType() {
        return LuaProgramTaskSpec.class;
    }

    @Override
    public void interrupt(String session, TaskSnapshot task) {
        owner.onQueueInterrupt(task.id());
    }
}