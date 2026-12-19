package mcbot.agent.integration.lua;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import mcbot.agent.protection.port.WorkDependencyRegister;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import mcbot.agent.runtime.enums.LuaOutcome;
import mcbot.agent.runtime.port.PublicChatLua;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.lua.runtime.RestrictedLuaRunner;
import mcbot.lua.task.LuaProgramRunner;
import mcbot.lua.task.LuaTaskQueue;
import mcbot.lua.task.LuaTaskQueues;

/** One world's public chat scripts. Only terminal status crosses back into the Agent. */
public final class QueuedPublicChatLua implements PublicChatLua {
    // Numeric receipts are queue-local. A recovered lease must never match a different world's queue.
    private final String prefix = "lua:" + UUID.randomUUID() + ":";
    private final Map<Long, Consumer<LuaOutcome>> pending = new ConcurrentHashMap<>();
    private final LuaTaskQueue<CompletableFuture<LuaOutcome>> queue;

    public QueuedPublicChatLua() {
        queue = LuaTaskQueues.serial(Map.of(), this::onTerminal);
    }

    /** Explicitly scoped to a trusted workspace caller. The public constructor remains host-free. */
    public static QueuedPublicChatLua withWorkspace(RestrictedLuaRunner<CompletableFuture<LuaOutcome>> runner) {
        return new QueuedPublicChatLua(runner);
    }

    QueuedPublicChatLua(LuaProgramRunner<CompletableFuture<LuaOutcome>> runner) {
        queue = LuaTaskQueues.serial(Map.of(), this::onTerminal, runner, null, null);
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.TASK, MethodTag.INTENTION})
    @Override
    public List<CompletableFuture<LuaOutcome>> submitAll(@InfoParam(ParamTag.DETAIL) List<String> sources) {
        return submitAll(sources, null, null);
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.TASK, MethodTag.INTENTION})
    @Override
    public List<CompletableFuture<LuaOutcome>> submitAll(@InfoParam(ParamTag.DETAIL) List<String> sources,
            WorkDependencyRegister work, @InfoParam(ParamTag.IDENTITY) String playerEventId) {
        var submissions = sources.stream()
                .map(source -> new LuaTaskQueue.Submission<>(source, new CompletableFuture<LuaOutcome>()))
                .toList();
        // The queue registers the entire batch under its lock before dispatching even the first worker.
        queue.submitAll(submissions, LuaTaskQueue.Priority.NORMAL,
                (future, receipt) -> {
                    String id = prefix + receipt.id();
                    boolean tracked = work != null && playerEventId != null && !playerEventId.isBlank();
                    if (tracked) work.registerWork(id, "task:" + id, Set.of(playerEventId), id);
                    pending.put(receipt.id(), outcome -> {
                        if (tracked) work.releaseWork(id);
                        future.complete(outcome);
                    });
                });
        return submissions.stream().map(LuaTaskQueue.Submission::context).toList();
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.TASK, MethodTag.OUTCOME})
    private void onTerminal(@InfoParam(ParamTag.RESULT) LuaTaskQueue.Snapshot snapshot) {
        var outcome = terminal(snapshot);
        if (outcome == null) return;
        var complete = pending.remove(snapshot.id());
        if (complete != null) complete.accept(outcome);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    @Override
    public boolean endedWork(@InfoParam(ParamTag.IDENTITY) String leaseId) {
        if (leaseId == null || !leaseId.startsWith(prefix)) return false;
        try {
            long id = Long.parseLong(leaseId.substring(prefix.length()));
            return leaseId.equals(prefix + id) && queue.status(id).map(QueuedPublicChatLua::terminal).isPresent();
        } catch (NumberFormatException malformed) {
            return false;
        }
    }

    private static LuaOutcome terminal(LuaTaskQueue.Snapshot snapshot) {
        return switch (snapshot.status()) {
            case "completed" -> LuaOutcome.SUCCESS;
            case "failed" -> LuaOutcome.FAILED;
            case "cancelled", "terminated" -> LuaOutcome.INTERRUPTED;
            default -> null;
        };
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.TASK, MethodTag.INTENTION})
    @Override
    public void cancelAll() {
        queue.cancelAll();
    }

    @Override
    public void close() {
        queue.close();
    }
}
