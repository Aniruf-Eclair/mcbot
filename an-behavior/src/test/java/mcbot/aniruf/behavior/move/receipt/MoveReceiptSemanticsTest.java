package mcbot.aniruf.behavior.move.receipt;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import mcbot.mcp.catalog.enums.ToolCapability;
import org.junit.Test;

public class MoveReceiptSemanticsTest {
    private static final class View implements MoveReceiptSemantics.MoveReceiptView {
        private final boolean success;
        private final String outcome;
        private final String stage;
        private final boolean started;
        private final Double actual;
        private final String stopReason;

        View(boolean success, String outcome, String stage, boolean started, Double actual, String stopReason) {
            this.success = success;
            this.outcome = outcome;
            this.stage = stage;
            this.started = started;
            this.actual = actual;
            this.stopReason = stopReason;
        }

        @Override
        public boolean isSuccess() {
            return success;
        }

        @Override
        public String getOutcome() {
            return outcome;
        }

        @Override
        public String getStage() {
            return stage;
        }

        @Override
        public boolean isStarted() {
            return started;
        }

        @Override
        public Double getActualDisplacement() {
            return actual;
        }

        @Override
        public Double getRequestedDistance() {
            return null;
        }

        @Override
        public Double getForwardProgress() {
            return null;
        }

        @Override
        public String getStopReason() {
            return MoveReceiptLegacy.normalizeStopReason(stopReason);
        }

        @Override
        public Boolean getHorizontalContact() {
            return null;
        }

        @Override
        public Double getRemainingDistance() {
            return null;
        }
    }

    @Test
    public void legacyCollisionStopReasonNormalizesForValidation() {
        assertFalse(MoveReceiptVocabulary.STOP_REASONS.contains("COLLISION"));
        assertTrue(
                MoveReceiptSemantics.valid(
                        ToolCapability.MOVE_TO,
                        new View(false, "UNREACHABLE", "GOAL", false, 0d, "COLLISION")));
        assertTrue(MoveReceiptLegacy.goalLandingClearanceFailure("GOAL", "COLLISION"));
    }
}