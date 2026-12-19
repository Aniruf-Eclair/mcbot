package mcbot.platform.api.aniruf.slice;

import java.util.ArrayList;
import java.util.List;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Mutable builder for {@link AnirufSlicePlan}; local ticks are 0-based. */
public final class AnirufSliceTimeline {

    @InfoParam(ParamTag.COLLECTION)
    private final List<AnirufSlicePlan.Entry> entries = new ArrayList<>();
    @InfoParam(ParamTag.CONSTRAINT)
    private int maxEndExclusive;

    /** Cell is active only at {@code localTick}. */
    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public AnirufSliceTimeline at(int localTick, @InfoParam(ParamTag.POSITION) AnirufSliceCell cell) {
        return forTicks(localTick, 1, cell);
    }

    /**
     * Cell is active for local ticks {@code [startLocalTick, startLocalTick + tickCount)}.
     *
     * @param tickCount must be {@code >= 1}
     */
    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public AnirufSliceTimeline forTicks(int startLocalTick,
            @InfoParam(ParamTag.QUANTITY) int tickCount,
            @InfoParam(ParamTag.POSITION) AnirufSliceCell cell) {
        if (tickCount < 1) {
            throw new IllegalArgumentException("tickCount must be >= 1");
        }
        if (startLocalTick < 0) {
            throw new IllegalArgumentException("startLocalTick must be >= 0");
        }
        int end = startLocalTick + tickCount;
        entries.add(new AnirufSlicePlan.Entry(startLocalTick, end, cell));
        if (end > maxEndExclusive) {
            maxEndExclusive = end;
        }
        return this;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public AnirufSlicePlan freeze() {
        return new AnirufSlicePlan(entries, maxEndExclusive);
    }
}