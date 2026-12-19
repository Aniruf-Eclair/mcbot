package mcbot.agent.context.domain;

import lombok.AllArgsConstructor;
import lombok.Value;
import mcbot.common.spatial.LookOrientation;

/** Detached placement and optional look direction sampled when the player spoke. */
@Value
@AllArgsConstructor
public final class PublicChatPlayerPlacement {
    String dimension;
    double x;
    double y;
    double z;
    LookOrientation look;

    public PublicChatPlayerPlacement(String dimension, double x, double y, double z) {
        this(dimension, x, y, z, null);
    }

    public boolean complete() {
        return validDimension(dimension) && finite(x) && finite(y) && finite(z);
    }

    private static boolean finite(double value) {
        return Double.isFinite(value);
    }

    static boolean validDimension(String dimension) {
        return dimension != null && !dimension.isBlank() && dimension.length() <= 128
                && dimension.chars().noneMatch(ch -> ch == '"' || Character.isWhitespace(ch) || Character.isISOControl(ch));
    }
}