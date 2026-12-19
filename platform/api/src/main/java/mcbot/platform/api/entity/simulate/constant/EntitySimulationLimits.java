package mcbot.platform.api.entity.simulate.constant;

import mcbot.platform.api.entity.simulate.EntitySimulation;
import mcbot.platform.api.entity.simulate.domain.EntitySimulationParam;

/**
 * Bounds for {@link EntitySimulation#forward(EntitySimulationParam)}.
 *
 * <p>Forward simulation must run on the server thread, with {@link EntitySimulation#enabled()} true,
 * and completes in one call — it is not safe for very large {@code tickCount} values.
 */
public final class EntitySimulationLimits {
    /** Maximum ticks applied in a single forward call (inclusive). */
    public static final int MAX_TICKS = 200;

    private EntitySimulationLimits() {}
}