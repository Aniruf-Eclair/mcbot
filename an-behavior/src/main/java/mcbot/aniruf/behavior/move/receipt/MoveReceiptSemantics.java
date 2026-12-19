package mcbot.aniruf.behavior.move.receipt;

import mcbot.mcp.catalog.enums.ToolCapability;

/** Authoritative movement receipt consistency rules emitted by {@code an-behavior}. */
public final class MoveReceiptSemantics {
    private static final double MAX_MAGNITUDE = 100_000_000;

    private MoveReceiptSemantics() {}

    public static boolean valid(ToolCapability capability, MoveReceiptView facts) {
        String outcome = facts.getOutcome();
        String stage = facts.getStage();
        String reason = facts.getStopReason();
        boolean walk = MoveReceiptWire.isWalk(capability);
        if (!MoveReceiptWire.isMovement(capability) || outcome == null || !MoveReceiptVocabulary.OUTCOMES.contains(outcome)
                || stage == null || !MoveReceiptVocabulary.STAGES.contains(stage)) return false;
        if ("ARRIVED".equals(outcome) || "APPROACHED".equals(outcome) || "COMPLETED".equals(outcome)) {
            if (!facts.isSuccess() || !"EXECUTION".equals(stage)) return false;
            if (walk ? !"COMPLETED".equals(outcome) : !"ARRIVED".equals(outcome) && !"APPROACHED".equals(outcome)) {
                return false;
            }
        } else if (facts.isSuccess()) return false;
        if (reason != null && (facts.isSuccess()
                || !MoveReceiptVocabulary.STOP_REASONS.contains(reason)
                || "ARRIVED".equals(reason) || "COMPLETED".equals(reason))) return false;
        var actual = facts.getActualDisplacement();
        var remaining = facts.getRemainingDistance();
        if (remaining != null) {
            if (walk || !"PARTIAL".equals(outcome) || !facts.isStarted()
                    || "REQUEST".equals(stage) || "START".equals(stage)) return false;
            if (reason == null || "PARTIAL".equals(reason) || "APPROACHED".equals(reason)
                    || actual == null || actual <= 0 || !bounded(remaining) || remaining <= 0) return false;
        } else if ("COMPLETED".equals(outcome) || "PARTIAL".equals(outcome)) {
            if (!"EXECUTION".equals(stage) || !facts.isStarted()) return false;
        }
        if (facts.getHorizontalContact() != null && (!facts.getHorizontalContact() || !facts.isStarted())) return false;
        var requested = facts.getRequestedDistance();
        var progress = facts.getForwardProgress();
        if (facts.isSuccess() && walk && (actual != null && actual == 0 || progress != null && progress <= 0)) return false;
        return (actual == null || bounded(actual) && actual >= 0)
                && (requested == null || bounded(requested) && requested > 0)
                && (progress == null || bounded(progress));
    }

    public static MoveReceiptIssue issue(String outcome) {
        if (outcome == null) return MoveReceiptIssue.WALK_FAILED;
        return switch (outcome) {
            case "ARRIVED", "APPROACHED", "COMPLETED" -> null;
            case "UNBOUND" -> MoveReceiptIssue.UNBOUND;
            case "BINDING_CHANGED" -> MoveReceiptIssue.BINDING_CHANGED;
            case "CLOSED", "CANCELLED", "INTERRUPTED" -> MoveReceiptIssue.INTERRUPTED;
            default -> MoveReceiptIssue.WALK_FAILED;
        };
    }

    private static boolean bounded(double value) {
        return Double.isFinite(value) && Math.abs(value) <= MAX_MAGNITUDE;
    }

    public interface MoveReceiptView {
        boolean isSuccess();

        String getOutcome();

        String getStage();

        boolean isStarted();

        Double getActualDisplacement();

        Double getRequestedDistance();

        Double getForwardProgress();

        String getStopReason();

        Boolean getHorizontalContact();

        Double getRemainingDistance();
    }
}