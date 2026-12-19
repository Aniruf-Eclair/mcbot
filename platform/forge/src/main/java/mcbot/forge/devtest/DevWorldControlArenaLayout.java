package mcbot.forge.devtest;

import java.util.List;

/**
 * Fixed block-space layout for the dev-world control test arena. Built idempotently on each integrated-server
 * start via console commands when {@link AnirufDevWorldControlHarness#ENABLED}.
 */
public final class DevWorldControlArenaLayout {

    /** South-west corner of the runway floor (inclusive). */
    public static final int RUNWAY_MIN_X = 0;
    public static final int RUNWAY_MAX_X = 48;
    public static final int FLOOR_Y = 119;
    public static final int RUNWAY_MIN_Z = 4;
    public static final int RUNWAY_MAX_Z = 8;

    /** Clear volume above runway (inclusive), for spawn + locomotion headroom. */
    public static final int AIR_MIN_Y = 120;
    public static final int AIR_MAX_Y = 140;

    /** Aniruf embodiment stands on {@link #FLOOR_Y} at this column; faces +X ({@link #COMPANION_YAW}). */
    public static final int COMPANION_BLOCK_X = 8;
    public static final int COMPANION_BLOCK_Z = 6;
    public static final double COMPANION_X = COMPANION_BLOCK_X + 0.5;
    public static final double COMPANION_Y = FLOOR_Y + 1.0;
    public static final double COMPANION_Z = COMPANION_BLOCK_Z + 0.5;
    public static final float COMPANION_YAW = -90f;
    public static final float COMPANION_RETURN_YAW = 90f;

    /** World spawn / {@code setworldspawn} target (block feet position). */
    public static final int SPAWN_X = COMPANION_BLOCK_X;
    public static final int SPAWN_Y = (int) COMPANION_Y;
    public static final int SPAWN_Z = COMPANION_BLOCK_Z;

    private static final String DIM = "minecraft:overworld";

    private DevWorldControlArenaLayout() {}

  /**
     * Console commands (no leading {@code /}) applied in order; each run overwrites the same volumes.
     */
    public static List<String> consoleCommands() {
        String runway =
                String.format(
                        "fill %d %d %d %d %d %d minecraft:smooth_stone",
                        RUNWAY_MIN_X,
                        FLOOR_Y,
                        RUNWAY_MIN_Z,
                        RUNWAY_MAX_X,
                        FLOOR_Y,
                        RUNWAY_MAX_Z);
        String air =
                String.format(
                        "fill %d %d %d %d %d %d minecraft:air replace",
                        RUNWAY_MIN_X,
                        AIR_MIN_Y,
                        RUNWAY_MIN_Z,
                        RUNWAY_MAX_X,
                        AIR_MAX_Y,
                        RUNWAY_MAX_Z);
        String digPad =
                String.format(
                        "setblock %d %d %d minecraft:cobblestone",
                        COMPANION_BLOCK_X, FLOOR_Y, COMPANION_BLOCK_Z);
        String worldSpawn =
                String.format("setworldspawn %d %d %d", SPAWN_X, SPAWN_Y, SPAWN_Z);
        String tpCompanion =
                String.format(
                        "execute in %s run tp @a[name=Aniruf,limit=1] %.1f %.1f %.1f %.0f 0",
                        DIM, COMPANION_X, COMPANION_Y, COMPANION_Z, COMPANION_YAW);
        String tpHuman =
                String.format(
                        "execute in %s run tp @a[name=!Aniruf,limit=1] %.1f %.1f %.1f %.0f 0",
                        DIM, COMPANION_X - 2.0, COMPANION_Y, COMPANION_Z + 2.0, COMPANION_YAW);
        return List.of(runway, air, digPad, worldSpawn, tpHuman, tpCompanion);
    }
}
