package mcbot.agent.testsupport;

import java.util.Set;
import mcbot.agent.tool.domain.MovementFacts;
import mcbot.agent.tool.enums.PublicToolIssue;
import mcbot.agent.tool.port.ActionReceiptSemantics;
import mcbot.aniruf.behavior.move.receipt.MoveReceiptIssue;
import mcbot.aniruf.behavior.move.receipt.MoveReceiptLegacy;
import mcbot.aniruf.behavior.move.receipt.MoveReceiptSemantics;
import mcbot.aniruf.behavior.move.receipt.MoveReceiptWire;
import mcbot.mcp.catalog.enums.ToolCapability;

/** Test-only movement receipt semantics aligned with {@code an-behavior}. */
final class TestActionReceiptSemantics implements ActionReceiptSemantics {
    @Override
    public boolean validMovement(ToolCapability capability, MovementFacts facts) {
        return MoveReceiptSemantics.valid(capability, new MovementFactsView(facts));
    }

    @Override
    public PublicToolIssue movementIssue(MovementFacts facts) {
        return toPublicIssue(MoveReceiptSemantics.issue(facts.getOutcome()));
    }

    @Override
    public Set<String> movementOutcomes() {
        return MoveReceiptWire.OUTCOMES;
    }

    @Override
    public Set<String> movementStages() {
        return MoveReceiptWire.STAGES;
    }

    @Override
    public Set<String> movementStopReasons() {
        return MoveReceiptWire.STOP_REASONS;
    }

    @Override
    public boolean goalLandingClearanceFailure(MovementFacts facts) {
        return MoveReceiptLegacy.goalLandingClearanceFailure(facts.getStage(), facts.getStopReason());
    }

    private static PublicToolIssue toPublicIssue(MoveReceiptIssue issue) {
        if (issue == null) return null;
        return switch (issue) {
            case UNBOUND -> PublicToolIssue.UNBOUND;
            case BINDING_CHANGED -> PublicToolIssue.BINDING_CHANGED;
            case INTERRUPTED -> PublicToolIssue.INTERRUPTED;
            case WALK_FAILED -> PublicToolIssue.WALK_FAILED;
        };
    }

    private record MovementFactsView(MovementFacts facts) implements MoveReceiptSemantics.MoveReceiptView {
        @Override public boolean isSuccess() { return facts.isSuccess(); }
        @Override public String getOutcome() { return facts.getOutcome(); }
        @Override public String getStage() { return facts.getStage(); }
        @Override public boolean isStarted() { return facts.isStarted(); }
        @Override public Double getActualDisplacement() { return facts.getActualDisplacement(); }
        @Override public Double getRequestedDistance() { return facts.getRequestedDistance(); }
        @Override public Double getForwardProgress() { return facts.getForwardProgress(); }
        @Override public String getStopReason() {
            return MoveReceiptLegacy.normalizeStopReason(facts.getStopReason());
        }
        @Override public Boolean getHorizontalContact() { return facts.getHorizontalContact(); }
        @Override public Double getRemainingDistance() { return facts.getRemainingDistance(); }
    }
}