package mcbot.platform.api.entity.vision;

import java.util.function.BooleanSupplier;
import lombok.Getter;
import lombok.NonNull;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/**
 * One server-thread read of part of a block field. Start at zero. Pass only the returned
 * opaque offset into a fresh slice with the same eye, angles and range. A grid slot can
 * coincide with the centre ray, so use getUsed() to account for actual casts.
 */
public final class BlockRaySlice {
    @InfoParam(ParamTag.PROGRESS)
    @Getter private int nextOffset;
    @InfoParam(ParamTag.CONSTRAINT)
    @Getter private final int limit;
    private final transient BooleanSupplier hasTime;
    @InfoParam(ParamTag.QUANTITY)
    @Getter private int used;
    @InfoParam(ParamTag.STATUS)
    @Getter private boolean supported;
    @InfoParam(ParamTag.STATUS)
    @Getter private boolean complete;

    public BlockRaySlice(@InfoParam(ParamTag.PROGRESS) int offset, @InfoParam(ParamTag.CONSTRAINT) int limit,
            @NonNull BooleanSupplier hasTime) {
        this.nextOffset = offset;
        this.limit = limit;
        this.hasTime = hasTime;
    }

    /** Called by the adapter immediately before a cast, including the centre ray. */
    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    public boolean tryAcquire() {
        if (used >= limit || !hasTime.getAsBoolean()) return false;
        used++;
        return true;
    }

    /** Called once by the adapter even when the slice ran out of time before its first cast. */
    @InfoMethod({MethodTag.VISION, MethodTag.PROGRESS})
    public void finish(@InfoParam(ParamTag.PROGRESS) int nextOffset, @InfoParam(ParamTag.STATUS) boolean complete) {
        this.nextOffset = nextOffset;
        this.complete = complete;
        this.supported = true;
    }
}
