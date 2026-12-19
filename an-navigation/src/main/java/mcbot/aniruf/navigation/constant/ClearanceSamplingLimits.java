package mcbot.aniruf.navigation.constant;

import static mcbot.aniruf.navigation.constant.NavigationLimits.JUMP_APEX;
import static mcbot.aniruf.navigation.constant.NavigationLimits.MAX_CELLS;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Sampling radius caps shared by terrain prefetch and live move relayout. */
public final class ClearanceSamplingLimits {
    /** Vertical reach around the body used when sizing prefetch rows. */
    public static final int MAX_ELEVATION = 3;

    private ClearanceSamplingLimits() {}

    /** Match {@code MoveTerrain.boundedRadius} without pulling behavior constants. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public static int boundedRadius(@InfoParam(ParamTag.RANGE) int requested,
            @InfoParam(ParamTag.POSITION) double feetY, @InfoParam(ParamTag.DISTANCE) double bodyHeight) {
        int rows = 2 * MAX_ELEVATION + 3 + (int) Math.ceil(feetY - Math.floor(feetY) + bodyHeight + JUMP_APEX);
        int maxSide = (int) Math.sqrt(MAX_CELLS / rows);
        return Math.min(requested, (maxSide - 3) / 2);
    }
}