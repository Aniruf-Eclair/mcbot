package mcbot.aniruf.navigation.route.constant;

public final class RouteSelectionLimits {
    public static final double MIN_EXPLORATION_DISPLACEMENT = .5;
    /** Half-angle of a directed landing cone, in degrees. */
    public static final double DIRECTION_HALF_ANGLE = 45;
    /** How far a landing may sit behind the origin, in blocks. */
    public static final double MAX_REVERSE_DISTANCE = .75;
    /** Ordinary navigation cost allowed per block of landing radius. */
    public static final double MAX_SELECTION_COST_PER_BLOCK = 2;

    private RouteSelectionLimits() {}
}
