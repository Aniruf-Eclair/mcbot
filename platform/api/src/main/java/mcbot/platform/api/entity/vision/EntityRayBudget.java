package mcbot.platform.api.entity.vision;

import java.util.function.BooleanSupplier;
import lombok.Getter;
import lombok.NonNull;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** One server-thread vision read. Hitting the cap is harmless until a sample needs another ray. */
public final class EntityRayBudget {
    @InfoParam(ParamTag.CONSTRAINT)
    private final int limit;
    private final transient BooleanSupplier hasTime;
    @InfoParam(ParamTag.QUANTITY)
    @Getter private int used;
    @InfoParam(ParamTag.TRUNCATED)
    @Getter private boolean truncated;

    public EntityRayBudget(@InfoParam(ParamTag.CONSTRAINT) int limit) {
        this(limit, () -> true);
    }

    public EntityRayBudget(@InfoParam(ParamTag.CONSTRAINT) int limit, @NonNull BooleanSupplier hasTime) {
        this.limit = limit;
        this.hasTime = hasTime;
    }

    /** Check before enumerating candidates, even when a candidate may need no LOS ray. */
    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    public boolean hasTime() {
        if (!truncated && !hasTime.getAsBoolean()) truncated = true;
        return !truncated;
    }

    /** Optional evidence must not mark the primary scan incomplete. */
    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    public boolean trySpare() {
        if (truncated || used >= limit || !hasTime.getAsBoolean()) return false;
        used++;
        return true;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    public boolean tryAcquire() {
        if (used >= limit || !hasTime()) {
            truncated = true;
            return false;
        }
        used++;
        return true;
    }
}
