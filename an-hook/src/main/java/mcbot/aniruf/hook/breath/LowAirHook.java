package mcbot.aniruf.hook.breath;

import mcbot.aniruf.hook.breath.constant.LowAirHookIds;
import mcbot.aniruf.hook.breath.constant.LowAirThresholds;
import mcbot.aniruf.hook.breath.domain.LowAirParam;
import mcbot.aniruf.hook.runtime.AbstractHook;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Latches while air is low; {@link #detect} returns true only on a new entry edge. */
public class LowAirHook extends AbstractHook<LowAirParam> {
    @InfoParam(ParamTag.STATUS)
    private boolean latched;

    public LowAirHook() {
        super(LowAirHookIds.LOW_AIR, LowAirParam.class, 0);
    }

    @InfoMethod({MethodTag.SURVIVAL, MethodTag.VITAL, MethodTag.STATE})
    @Override
    protected boolean detect(@InfoParam(ParamTag.EVIDENCE) LowAirParam input) {
        if (input == null) {
            return false;
        }
        Integer airBox = input.getAirSupply();
        Integer maxBox = input.getMaxAirSupply();
        if (airBox == null || maxBox == null) {
            return false;
        }
        int air = airBox;
        int max = maxBox;
        if (max <= 0 || air > max) {
            return false;
        }
        long scaledAir = LowAirThresholds.ENTER_AIR_SCALE * (long) air;
        long maxLong = max;
        if (scaledAir >= LowAirThresholds.RESET_MAX_SCALE * maxLong) {
            latched = false;
            return false;
        }
        if (scaledAir <= maxLong) {
            if (!latched) {
                latched = true;
                return true;
            }
            return false;
        }
        return false;
    }

    @InfoMethod({MethodTag.SURVIVAL, MethodTag.VITAL, MethodTag.STATE})
    @Override
    protected void resetState() {
        latched = false;
    }
}