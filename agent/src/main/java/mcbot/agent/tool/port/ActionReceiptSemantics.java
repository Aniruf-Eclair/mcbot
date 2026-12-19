package mcbot.agent.tool.port;

import java.util.Set;
import mcbot.agent.tool.domain.MovementFacts;
import mcbot.agent.tool.enums.PublicToolIssue;
import mcbot.mcp.catalog.enums.ToolCapability;

/** Movement receipt consistency delegated to capability modules via agent-integration. */
public interface ActionReceiptSemantics {
    boolean validMovement(ToolCapability capability, MovementFacts facts);

    PublicToolIssue movementIssue(MovementFacts facts);

    Set<String> movementOutcomes();

    Set<String> movementStages();

    Set<String> movementStopReasons();

    /** Whether a failed goal-stage stop reflects clearance at the requested landing. */
    boolean goalLandingClearanceFailure(MovementFacts facts);
}