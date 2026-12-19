package mcbot.platform.api.world.raycast.domain;

import java.util.Optional;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.ToString;
import lombok.Value;
import lombok.experimental.Accessors;
import lombok.experimental.NonFinal;
import mcbot.common.basic.BasicResult;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.interact.domain.InteractBlockFace;

/** First hit along {@link RaycastParam}, or {@link RaycastHitKind#MISS}. */
@Value
@RequiredArgsConstructor
@Accessors(fluent = true)
@AllArgsConstructor(access = AccessLevel.PUBLIC)
public class RaycastResult implements BasicResult {
    @InfoParam(ParamTag.TYPE)
    @NonNull RaycastHitKind kind;
    /** Hit position when {@code kind != MISS}; origin otherwise. */
    @InfoParam(ParamTag.POSITION)
    @NonNull VecCoords hitPos;
    @InfoParam(ParamTag.DISTANCE)
    double distance;
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    @NonNull Optional<BlockRef> block;
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    @NonNull Optional<EntityRef> entity;
    // Keep the original constructor for existing consumers.
    @InfoParam(ParamTag.DIRECTION)
    @NonFinal Optional<InteractBlockFace> face = Optional.empty();
    /** Block state capability at the hit, or null for non-block hits and readers without this fact. */
    @InfoParam(ParamTag.STATUS)
    @ToString.Exclude
    @NonFinal transient Boolean hasBlockEntity;

    /** Compatibility for callers that supply a face without any block state metadata. */
    public RaycastResult(@InfoParam(ParamTag.TYPE) RaycastHitKind kind,
            @InfoParam(ParamTag.POSITION) VecCoords hitPos, @InfoParam(ParamTag.DISTANCE) double distance,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) Optional<BlockRef> block,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) Optional<EntityRef> entity,
            @InfoParam(ParamTag.DIRECTION) Optional<InteractBlockFace> face) {
        this(kind, hitPos, distance, block, entity, face, null);
    }
}
