package mcbot.aniruf.hook.breath.constant;

/**
 * Low-air enter/reset thresholds per hook plan: {@code ENTER_AIR_SCALE * air <= maxAirSupply}
 * enters; {@code ENTER_AIR_SCALE * air >= RESET_MAX_SCALE * maxAirSupply} resets; between holds
 * latch.
 */
public final class LowAirThresholds {
    public static final long ENTER_AIR_SCALE = 5L;
    public static final long RESET_MAX_SCALE = 2L;

    private LowAirThresholds() {}
}