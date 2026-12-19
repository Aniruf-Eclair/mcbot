package mcbot.agent.testsupport;

import mcbot.agent.tool.port.MoveRetryCapPort;
import mcbot.aniruf.behavior.move.receipt.MoveRetryRemainder;

/** Test-only move retry caps from {@code an-behavior}. */
final class TestMoveRetryCapPort implements MoveRetryCapPort {
    @Override
    public Double walkRemainder(Double requestedDistance, Double forwardProgress, Double actualDisplacement) {
        return MoveRetryRemainder.walkRemainder(requestedDistance, forwardProgress, actualDisplacement);
    }

    @Override
    public Double directedRemainder(Double requestedDistance, Double remainingDistance, Double forwardProgress,
            Double actualDisplacement) {
        return MoveRetryRemainder.directedRemainder(requestedDistance, remainingDistance, forwardProgress,
                actualDisplacement);
    }
}