package mcbot.aniruf.navigation.route.constant;

/** Continuous-path geometry shared by route simplification. */
public final class RouteGeometryLimits {
    /** Extra clearance beyond body half-width when insetting convex corners. */
    public static final double CORNER_MARGIN = 0.12;

    private RouteGeometryLimits() {}
}