package mcbot.aniruf.query.constant;

import java.time.Duration;

public final class QueryLimits {
    public static final int PENDING = 64;
    public static final int WORKERS = 2;
    public static final int WAITING = 8;
    public static final int UNITS_PER_TICK = 2048;
    public static final int UNITS_PER_REQUEST = 256;
    public static final int ENTITY_RAYS_PER_SCAN = 1024;
    public static final Duration TIMEOUT = Duration.ofSeconds(10);

    private QueryLimits() {}
}
