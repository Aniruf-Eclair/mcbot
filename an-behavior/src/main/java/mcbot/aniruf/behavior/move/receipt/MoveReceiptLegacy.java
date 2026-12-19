package mcbot.aniruf.behavior.move.receipt;

/** Archived receipts and navigation obstructions that no longer belong on the public wire. */
public final class MoveReceiptLegacy {
    private MoveReceiptLegacy() {}

    public static String normalizeStopReason(String reason) {
        if ("COLLISION".equals(reason)) return "BLOCK_CLEARANCE";
        return reason;
    }

    public static boolean goalLandingClearanceFailure(String stage, String stopReason) {
        if (!"GOAL".equals(stage)) return false;
        String normalized = normalizeStopReason(stopReason);
        return "BLOCK_CLEARANCE".equals(normalized) || "ENTITY_CLEARANCE".equals(normalized);
    }
}