package mcbot.platform.api.world.terrain.constant;

/** Per server-thread query ceiling, equivalent to one chunk section. */
public final class TerrainLimits {
    public static final int MAX_CELLS = 16 * 16 * 16;

    private TerrainLimits() {}
}
