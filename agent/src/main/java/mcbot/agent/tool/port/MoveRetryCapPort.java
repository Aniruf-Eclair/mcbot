package mcbot.agent.tool.port;

/** Retry distance caps from capability movement receipts. */
public interface MoveRetryCapPort {
    Double walkRemainder(Double requestedDistance, Double forwardProgress, Double actualDisplacement);

    Double directedRemainder(Double requestedDistance, Double remainingDistance, Double forwardProgress,
            Double actualDisplacement);
}