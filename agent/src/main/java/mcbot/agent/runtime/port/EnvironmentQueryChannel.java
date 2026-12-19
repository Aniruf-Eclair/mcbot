package mcbot.agent.runtime.port;

import java.util.concurrent.CompletionStage;
import mcbot.agent.runtime.domain.QueryTrigger;
import mcbot.agent.runtime.enums.EnvironmentQueryOutcome;

/**
 * Generic consumption port for environmental triggers. The channel owns no wake policy; adapters decide
 * when to submit and interpret trigger freshness. All queries share the serial public query lane.
 */
public interface EnvironmentQueryChannel {
    /** Current lifecycle generation. Any silence/reset/close increments it and aborts older work. */
    long generation();

    /** True while an active or queued player/environment query occupies the serial lane. */
    boolean busy();

    /**
     * Atomically submit one trigger when the lane is idle. When idle the trigger is accepted and the returned
     * stage completes with REPLIED/ABORTED/FAILED for that query's settlement. When busy or rejected the
     * stage completes immediately with BUSY/REJECTED/EXPIRED and never interrupts or alters a running query.
     */
    CompletionStage<EnvironmentQueryOutcome> submit(QueryTrigger trigger);

    /** Register a listener notified after any query settles or the lifecycle generation invalidates/closes. */
    void onSettled(Runnable listener);
}
