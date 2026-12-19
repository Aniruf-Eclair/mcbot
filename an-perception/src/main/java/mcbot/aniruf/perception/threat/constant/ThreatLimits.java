package mcbot.aniruf.perception.threat.constant;

public final class ThreatLimits {
    private ThreatLimits() {}
    public static final int HISTORY_SIZE = 32;
    public static final int HISTORY_TICKS = 40;
    public static final int REACTION_TICKS = 8;
    public static final double RISE = .85;
    public static final double CURRENT_HALF_LIFE = 4.27;
    public static final double BASE_HALF_LIFE = 40;
    public static final double MAX_HALF_LIFE = 200;
    public static final int SUSTAINED_TICKS = 120;
    public static final int MAX_RELOCKS = 3;
    public static final int EXPIRY_HALF_LIVES = 8;
    public static final double TRANSITION_BLOCKS = 1.25;
}
