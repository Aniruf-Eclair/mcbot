package mcbot.common.domain;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Value;
import lombok.experimental.Accessors;

/**
 * World-space floating-point coordinates for entity sampling.
 *
 * <p>Forge and other platform adapters should construct instances via {@link #of(double, double, double)},
 * which rounds each component to one decimal place (0.1 grid). Use the Lombok-generated constructor
 * only when an exact value is required internally (e.g. algorithm inputs that must not be re-rounded).
 */
@Value
@Accessors(fluent = true)
@AllArgsConstructor(access = AccessLevel.PUBLIC)
public class VecCoords {
    double x;
    double y;
    double z;

    /** Entity/world sampling: each axis rounded to 0.1. */
    public static VecCoords of(double x, double y, double z) {
        return new VecCoords(roundTenth(x), roundTenth(y), roundTenth(z));
    }

    private static double roundTenth(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}