package mcbot.attention.algorithm.spatial;

import mcbot.attention.algorithm.spatial.domain.Approach;
import mcbot.common.spatial.Vec3d;

/** Compare two synchronized world-space samples at the same measurement point. */
public final class RelativeMotion {
    // Ignore small changes on the 0.1-block measurement grid.
    private static final double MIN_CLOSING = 0.2 + 1e-8; // allow subtraction error near world bounds
    private static final double SIMILAR_VELOCITY = 0.35;

    private RelativeMotion() {}

    public static Approach measure(Approach previous, Vec3d point, Vec3d oldOrigin, Vec3d origin, long elapsed) {
        if (previous == null || elapsed <= 0) return new Approach(point, Vec3d.ZERO, 0., 0., 0);
        var old = previous.getPoint();
        var velocity = point.subtract(old).scale(1.0 / elapsed);
        double before = old.distanceTo(oldOrigin);
        double after = point.distanceTo(origin);
        double closing = before - after;
        // Average the target's contribution in both possible orders of moving the two endpoints.
        double share = ((before - point.distanceTo(oldOrigin)) + (old.distanceTo(origin) - after)) * 0.5;
        int streak = 0;
        if (closing > MIN_CLOSING && share > MIN_CLOSING) {
            var prior = previous.getVelocity();
            boolean similar = velocity.distanceTo(prior) <= SIMILAR_VELOCITY * prior.length();
            streak = similar ? previous.getStreak() + 1 : 1;
        }
        return new Approach(point, velocity, closing, share, streak);
    }
}
