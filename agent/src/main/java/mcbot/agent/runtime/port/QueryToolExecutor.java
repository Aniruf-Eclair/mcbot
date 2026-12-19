package mcbot.agent.runtime.port;

import java.util.Map;
import java.util.List;
import java.util.UUID;
import mcbot.agent.memory.domain.ObservationSource;
import java.util.function.Predicate;
import mcbot.agent.provider.domain.ModelImage;
import mcbot.agent.runtime.domain.ToolExecutionResult;
import mcbot.agent.context.domain.StructuredObservationPack;
import mcbot.agent.runtime.ObservationDeliveryRollback;
import mcbot.agent.runtime.domain.ToolImage;
import mcbot.agent.tool.enums.PublicToolIssue;

/** Executes a single tool by name for the query loop (injected; agent does not call MCP). */
@FunctionalInterface
public interface QueryToolExecutor {
    String execute(String toolName, Map<String, Object> arguments);

    /** Whether the bound game channel can supply a frame with a direct visual observation. */
    default boolean offersImageEvidence() { return false; }

    /** Install optional evidence collection for this query only. */
    default QueryToolExecutor withImageInput() { return this; }

    /** Only the current public exchange supplies its authenticated participant. */
    default QueryToolExecutor withPublicPlayer(UUID player) {
        return this;
    }

    /** Detached, query-local identities. Never a current fact or an authorization token. */
    default List<ObservationSource> observationCues() { return List.of(); }

    /** Optional current evidence for the initial authorized public request. */
    default ModelImage initialImage(UUID speaker) { return null; }

    /**
     * Load the latest authorized passive observation for turn zero without screenshots or waits.
     * Agent-integration fills structured facts; agent attaches them to the outgoing request.
     */
    default void prepareAuthorizedPassiveObservation(UUID speaker) {}

    /** Merge server intent recheck rows that arrived during capture but before this send. */
    default void applyLateServerIntentBeforeSend() {}

    default void finishInitialImage(boolean sent) {}

    /** Structured facts for the in-flight authorized request; agent-integration fills this. */
    default StructuredObservationPack structuredObservationPack() { return null; }

    /** When true, image acquisition must not block or start new captures for this request. */
    default boolean structuredFirstDelivery() { return false; }

    /** Rollback level for structured delivery and images; default is full new delivery. */
    default ObservationDeliveryRollback observationDeliveryRollback() {
        return ObservationDeliveryRollback.NONE;
    }

    /** Non-blocking same-request reference image when already encoded and budget allows. */
    default ModelImage readyReferenceImage(int remainingTokenBudget) { return null; }

    /** Clears same-request observation / image association on cancel, rebind, or shutdown. */
    default void clearObservationAssociation() {}

    /** Consume only the exact, unabridged receipt returned by the last direct invocation. */
    default ToolImage takeImage(String receipt) { return null; }

    /** An adapter that resolves aliases can report the authorized target alongside the model receipt. */
    default ToolExecutionResult executePublic(
            String toolName,
            Map<String, Object> arguments) {
        return new ToolExecutionResult(toolName, execute(toolName, arguments), null);
    }

    /** Adapters resolving aliases must check the actual tool before dispatching it. */
    default ToolExecutionResult executePublic(
            String toolName,
            Map<String, Object> arguments, Predicate<String> admit) {
        return admit.test(toolName) ? executePublic(toolName, arguments)
                : new ToolExecutionResult(toolName, PublicToolIssue.UNAVAILABLE.getNotice(), PublicToolIssue.UNAVAILABLE);
    }

    /** Nested callers consume the original result order under the same admission checks. */
    default ToolExecutionResult executeNested(
            String toolName,
            Map<String, Object> arguments, Predicate<String> admit) {
        return executePublic(toolName, arguments, admit);
    }
}
