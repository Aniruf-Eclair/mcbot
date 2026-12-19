package mcbot.agent.tool.domain;

import lombok.Data;
import mcbot.common.basic.BasicResult;

/** Bounded movement evidence suitable for public chat history. */
@Data
public final class MovementFacts implements BasicResult {
    private final boolean success;
    private final String outcome;
    private final String stage;
    private final boolean started;
    private final Double actualDisplacement;
    private final Double requestedDistance;
    private final Double forwardProgress;
    private final String stopReason;
    private final Boolean horizontalContact;
    private final Double remainingDistance;
}
