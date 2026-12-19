package mcbot.platform.api.entity.entitySet.constant;

import mcbot.platform.api.entity.entitySet.domain.EntitySetTrackingParam;
import mcbot.platform.api.entity.spatial.SpatialClustering;

/** R0 defaults for spatial clustering and damped entity-set tracking. */
public final class EntitySetTrackingDefaults {
    private EntitySetTrackingDefaults() {}

    /** Minimum cluster radius (singleton sets). */
    public static final double MIN_RADIUS_FLOOR = 0.1;

    /** Orphans needed before interval re-cluster may spawn a new track. */
    public static final int MIN_MEMBERS_NEW_CLUSTER = 3;

    public static final int MAX_POINTS_PER_GROUP = 6;
    public static final double MIN_GROUP_GAP = 3.0;
    public static final double MIN_GROUP_GAIN = 8.0;
    public static final double MIN_POINT_GAIN = 2.0;

    public static final double EPS_JOIN = 3.0;
    public static final double EPS_LEAVE = 5.0;
    public static final double DAMPING_ALPHA = 0.25;
    public static final double VELOCITY_MIN_FOR_DIRECTION = 0.05;
    public static final int RECLUSTER_INTERVAL_TICKS = 20;

    public static EntitySetTrackingParam trackingParam() {
        return new EntitySetTrackingParam(
                EPS_JOIN,
                EPS_LEAVE,
                DAMPING_ALPHA,
                VELOCITY_MIN_FOR_DIRECTION,
                RECLUSTER_INTERVAL_TICKS,
                MAX_POINTS_PER_GROUP,
                MIN_GROUP_GAP,
                MIN_GROUP_GAIN,
                MIN_POINT_GAIN);
    }

    public static SpatialClustering.AdaptiveLimits adaptiveLimits() {
        return new SpatialClustering.AdaptiveLimits(
                MAX_POINTS_PER_GROUP, MIN_GROUP_GAP, MIN_GROUP_GAIN, MIN_POINT_GAIN);
    }

    public static SpatialClustering.AdaptiveLimits adaptiveLimits(
            Integer maxPointsPerGroup, Double minGroupGap, Double minGroupGain, Double minPointGain) {
        return new SpatialClustering.AdaptiveLimits(
                maxPointsPerGroup != null ? maxPointsPerGroup : MAX_POINTS_PER_GROUP,
                minGroupGap != null ? minGroupGap : MIN_GROUP_GAP,
                minGroupGain != null ? minGroupGain : MIN_GROUP_GAIN,
                minPointGain != null ? minPointGain : MIN_POINT_GAIN);
    }
}