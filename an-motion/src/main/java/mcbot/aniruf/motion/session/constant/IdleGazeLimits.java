package mcbot.aniruf.motion.session.constant;

/** Server ticks and degrees for the companion's unoccupied gaze. */
public final class IdleGazeLimits {
    private IdleGazeLimits() {}

    public static final int QUIET_TICKS = 40;
    public static final int MIN_PAUSE = 60;
    public static final int MAX_PAUSE = 120;
    public static final int MIN_DWELL = 8;
    public static final int MAX_DWELL = 18;
    public static final int MIN_SUGGESTED_DWELL = 4;
    public static final int MAX_SUGGESTED_DWELL = 30;
    public static final int PLAYER_CHANCE_DENOMINATOR = 5;
    public static final float REST_SPAN = 4f;
    public static final float MIN_GLANCE_YAW = 10f;
    public static final float MAX_GLANCE_YAW = 36f;
    public static final float MAX_GLANCE_PITCH = 12f;
    public static final float TURN_TOLERANCE = 0.01f;
}
