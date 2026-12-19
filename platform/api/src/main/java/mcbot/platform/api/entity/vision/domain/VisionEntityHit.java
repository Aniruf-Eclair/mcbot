package mcbot.platform.api.entity.vision.domain;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import lombok.experimental.Accessors;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.LookOrientation;
import mcbot.platform.api.entity.EntityRef;

/** One entity inside the vision query cone / range, ordered by increasing distance. */
@Data
@Accessors(fluent = true)
@RequiredArgsConstructor
@AllArgsConstructor
public final class VisionEntityHit {
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    @NonNull private final EntityRef entity;
    @InfoParam(ParamTag.DISTANCE)
    private final double distance;
    @InfoParam(ParamTag.POSITION)
    @NonNull private final VecCoords hitPos;

    /** Currently targeting or specifically hostile to the observer. Null if unknown, never inferred from type or motion. */
    @InfoParam({ParamTag.THREAT, ParamTag.CURRENT})
    @Setter(AccessLevel.NONE)
    @ToString.Exclude
    private transient Boolean hostileToObserver;

    /** Own look direction sampled with the hit, when the platform can establish it. */
    @InfoParam({ParamTag.ORIENTATION, ParamTag.EVIDENCE})
    @Setter(AccessLevel.NONE)
    @ToString.Exclude
    private transient LookOrientation look;

    public VisionEntityHit(EntityRef entity, double distance, VecCoords hitPos, Boolean hostileToObserver) {
        this(entity, distance, hitPos, hostileToObserver, null);
    }
}
