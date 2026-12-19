package mcbot.lua.model;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.lua.runtime.LuaMethodBindings;
import mcbot.lua.runtime.RestrictedLuaRunner;
import mcbot.lua.task.LuaTaskQueue;
import mcbot.lua.task.LuaTaskQueues;

/** World-owned script queue. Cancellation of a pending answer interrupts its Lua worker and host call. */
public final class LuaModelQueue implements AutoCloseable {
    private final Map<Long, CompletableFuture<LuaTaskQueue.Snapshot>> pending = new ConcurrentHashMap<>();
    private final LuaTaskQueue<LuaMethodBindings> queue = LuaTaskQueues.serial(
            Map.of(), this::finish, RestrictedLuaRunner.withMethods(), null, null);

    @InfoMethod({MethodTag.TASK, MethodTag.INTENTION})
    public CompletableFuture<LuaTaskQueue.Snapshot> submit(
            @InfoParam(ParamTag.DETAIL) String source, LuaMethodBindings bindings) {
        var future = new CompletableFuture<LuaTaskQueue.Snapshot>();
        var program = new LuaTaskQueue.Submission<>(source, bindings);
        queue.submitAll(List.of(program), LuaTaskQueue.Priority.NORMAL, (context, snapshot) -> {
            pending.put(snapshot.id(), future);
            future.whenComplete((done, error) -> {
                if (error != null) queue.cancel(snapshot.id());
            });
        });
        return future;
    }

    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    private void finish(@InfoParam(ParamTag.RESULT) LuaTaskQueue.Snapshot snapshot) {
        var future = pending.remove(snapshot.id());
        if (future != null) future.complete(snapshot);
    }

    @Override public void close() {
        queue.close();
    }
}
