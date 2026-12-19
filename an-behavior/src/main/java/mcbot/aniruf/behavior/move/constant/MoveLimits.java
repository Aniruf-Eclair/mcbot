package mcbot.aniruf.behavior.move.constant;

import mcbot.aniruf.navigation.route.constant.RouteActionLimits;

public final class MoveLimits {
    /** EntityRead rounds to tenths of a block. */
    public static final double HEIGHT_TOLERANCE = 0.050001;
    public static final double MIN_WALK_DISTANCE = .1;
    public static final double MAX_WALK_DISTANCE = 4;
    public static final double MIN_DIRECTION_MOVE_DISTANCE = 4;
    public static final double DEFAULT_EXPLORE_RADIUS = 3;
    public static final double MAX_EXPLORE_RADIUS = 16;
    public static final double DEFAULT_REFERENCE_RADIUS = 2;
    public static final String SENDER_REFERENCE = "sender";
    public static final String REFERENCE_DESCRIPTION = "观察引用。仅公屏直接调用时可单独填 " + SENDER_REFERENCE
            + " 接近发言者，Lua 和外部 MCP 不可用。";
    public static final double SENDER_RADIUS = 1.5;
    public static final double SENDER_HEIGHT = 1;
    public static final double MAX_REFERENCE_RADIUS = 16;
    public static final double REFERENCE_TRAVEL_RADIUS = 12;
    public static final double MIN_SELECTION_RADIUS = 1;
    public static final double MIN_ENTITY_CLEARANCE = .75;
    public static final int MOVE_TIMEOUT_TICKS = 600;
    public static final double WALK_SWEEP_INCREMENT = .08;
    public static final double WALK_LOOKAHEAD = .24;
    public static final double WALK_COAST_TICKS = 3;
    public static final double MAX_WALK_SPEED = .24;
    public static final double WALK_MAX_LATERAL_OFFSET = .20;
    public static final double WALK_DISTANCE_TOLERANCE = .08;
    public static final double WALK_STOP_SPEED = .015;
    public static final double ARRIVAL_RADIUS = 0.15;
    public static final double MOVE_STOP_SPEED = .015;
    public static final double ARRIVAL_CREEP_MAGNITUDE = .1;
    public static final double CORNER_RADIUS = 0.10;
    public static final double CORNER_ENTRY_RADIUS = .38;
    /** Largest heading kink that may still carry into a drop. About 18 degrees. */
    public static final double DROP_CARRY_MIN_COS = 0.95;
    public static final double CORNER_EXIT_AIM = .48;
    public static final double MOVE_GROUND_LOOKAHEAD = .24;
    public static final double MOVE_COAST_TICKS = 3;
    /** Walking speed cap; sprint gait is not limited to this value. */
    public static final double MAX_MOVE_GROUND_SPEED = .24;
    public static final double PURSUIT_LOOKAHEAD_WALK = 0.85;
    public static final double PURSUIT_LOOKAHEAD_SPRINT = 1.35;
    public static final float JUMP_ALIGNMENT_DEGREES = 6f;
    public static final float SPRINT_MAX_YAW_ERROR_DEG = 12f;
    public static final double MAX_DEVIATION = 0.4;
    public static final float ALIGNMENT_DEGREES = 3;
    public static final float TURN_DEGREES = 45;
    public static final double BRAKE_DISTANCE = 0.8;
    public static final double PROGRESS_DISTANCE = 0.04;
    public static final int STALL_FRAMES = 40;

    public static final int MAX_REPLANS = 1;
    public static final int MAX_CONSECUTIVE_REPLANS = 2;
    public static final double REPLAN_PROGRESS_DISTANCE = 1;
    public static final int MAX_OBSTACLE_WAIT_FRAMES = 6;
    public static final int MAX_LOGGED_SEGMENTS = 16;
    public static final int MAX_FLIGHT_TICKS = 24;
    public static final int MAX_GAP = RouteActionLimits.MAX_GAP;
    public static final int MAX_BLOCKS = 64;
    public static final double SETTLED_SPEED = .075;
    public static final double BRIDGE_SPEED = .31;
    public static final double BRIDGE_EDGE = .56;
    public static final double BRIDGE_LIMIT = .75;
    public static final double LANDING_BUFFER = 1.25;
    public static final double MAX_LATERAL_OFFSET = .18;
    public static final double LANDING_TOLERANCE = .5;
    public static final double MAX_OVERRUN = 1.75;
    public static final int SHORT_JUMP_THRUST = 5;

    private MoveLimits() {}
}
