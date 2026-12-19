package mcbot.agent.runtime.port;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import mcbot.agent.protection.port.WorkDependencyRegister;
import mcbot.agent.runtime.enums.LuaOutcome;
import mcbot.agent.task.CancellableWork;

/** One world's restricted scripts. No game objects, return values or error text cross this port. */
public interface PublicChatLua extends CancellableWork {
    /** Enqueue atomically and return one terminal future per source, in submission order. */
    List<CompletableFuture<LuaOutcome>> submitAll(List<String> sources);

    /** Only queues with an explicit task receipt can publish a dependency. */
    default List<CompletableFuture<LuaOutcome>> submitAll(List<String> sources,
            WorkDependencyRegister work, String playerEventId) {
        return submitAll(sources);
    }

    default boolean endedWork(String leaseId) { return false; }

    /** Cancel outstanding work without waiting for workers. The next session may reuse this port. */
    @Override void cancelAll();
}
