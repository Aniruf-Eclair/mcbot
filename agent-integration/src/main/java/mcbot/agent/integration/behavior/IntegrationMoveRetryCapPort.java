package mcbot.agent.integration.behavior;

import mcbot.agent.tool.port.MoveRetryCapPort;
import mcbot.aniruf.behavior.move.receipt.MoveRetryRemainder;

final class IntegrationMoveRetryCapPort implements MoveRetryCapPort {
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