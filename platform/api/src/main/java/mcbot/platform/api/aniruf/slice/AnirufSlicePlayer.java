package mcbot.platform.api.aniruf.slice;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.driver.AnirufTickDriver;
import mcbot.platform.api.aniruf.driver.AnirufTickSink;

/** {@link AnirufTickDriver} that plays a frozen {@link AnirufSlicePlan} with 0-based local slice ticks. */
public final class AnirufSlicePlayer implements AnirufTickDriver {

    private final AnirufSlicePlan plan;
    private int sliceTick;

    AnirufSlicePlayer(AnirufSlicePlan plan) {
        this.plan = plan;
        this.sliceTick = 0;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    @Override
    public void tick(
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.TIMESTAMP) long worldTime, AnirufTickSink sink) {
        if (isFinished()) {
            return;
        }
        plan.contributeAt(sliceTick, self, sink);
        sliceTick++;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    @Override
    public boolean isFinished() {
        if (plan.maxEndExclusive() == 0) {
            return true;
        }
        return sliceTick >= plan.maxEndExclusive();
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    int sliceTickForTest() {
        return sliceTick;
    }
}