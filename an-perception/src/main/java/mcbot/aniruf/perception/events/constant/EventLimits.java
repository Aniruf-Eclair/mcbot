package mcbot.aniruf.perception.events.constant;

/** Passive evidence has its own envelope, independent of user-selected survey radii. */
public final class EventLimits {
    public static final double HEARING_RADIUS = 32;
    public static final double WITNESS_RADIUS = 12;
    public static final double WITNESS_HALF_YAW = 60;
    public static final double WITNESS_HALF_PITCH = 45;
    public static final int SOUND_TICKS = 100;
    public static final int PASSIVE_SOUND_TICKS = 20;
    public static final int PASSIVE_SOUND_LIMIT = 8;
    public static final int STEP_INTERVAL = 16;
    public static final int EVENT_TICKS = 200;
    public static final int TERRAIN_TICKS = 1200;
    public static final int HISTORY_CAPACITY = 64;
    public static final int ROW_LIMIT = 6;

    private EventLimits() {}
}
