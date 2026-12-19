package mcbot.aniruf.behavior.move.receipt;

/** Retry distance caps from capability movement receipts (authoritative progress fields). */
public final class MoveRetryRemainder {
    private MoveRetryRemainder() {}

    public static Double walkRemainder(Double requestedDistance, Double forwardProgress, Double actualDisplacement) {
        if (requestedDistance == null) return null;
        Double progress = progressDistance(forwardProgress, actualDisplacement);
        if (progress == null) return null;
        return Math.max(0, requestedDistance - progress);
    }

    public static Double directedRemainder(Double requestedDistance, Double remainingDistance,
            Double forwardProgress, Double actualDisplacement) {
        if (requestedDistance == null) return null;
        if (remainingDistance != null) return Math.min(requestedDistance, remainingDistance);
        Double progress = progressDistance(forwardProgress, actualDisplacement);
        if (progress == null) return null;
        return Math.max(0, requestedDistance - progress);
    }

    private static Double progressDistance(Double forwardProgress, Double actualDisplacement) {
        if (forwardProgress != null && forwardProgress > 0) return forwardProgress;
        if (actualDisplacement != null && actualDisplacement > 0) return actualDisplacement;
        return null;
    }
}