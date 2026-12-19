package mcbot.attention.gaze.constant;

public final class IdleGazeLimits {
    public static final int EVIDENCE_PER_SOURCE = 8;
    public static final int MAX_CANDIDATES = 32;
    public static final int VISUAL_TICKS = 12;
    public static final int SOUND_TICKS = 20;
    public static final int MEMORY_TICKS = 160;
    public static final int GAZE_GUARD_TICKS = 20;
    public static final int HABITUATION_TICKS = 2400;
    public static final int GROUP_HABITUATION_TICKS = HABITUATION_TICKS;
    public static final int HABITUATION_SCORE_PENALTY = 20;
    public static final double HABITUATION_DISPLACEMENT_SQUARED = 16.0;
    public static final int MAX_HABITUATION_ENTRIES = 256;
    public static final int RENEW_TICKS = 12;
    public static final double AIM_TOLERANCE_DEGREES = 0.5;
    public static final double MIN_WORLD_SPEED_SQUARED = 0.0009;

    private IdleGazeLimits() {}
}
