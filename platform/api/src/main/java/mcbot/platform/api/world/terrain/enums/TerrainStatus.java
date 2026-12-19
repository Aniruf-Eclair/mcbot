package mcbot.platform.api.world.terrain.enums;

/** Only LOADED permits conclusions about air, collision or support. */
public enum TerrainStatus {
    LOADED,
    UNLOADED,
    OUT_OF_BOUNDS,
    UNKNOWN_DIMENSION
}
