package mcbot.platform.api.entity;

import java.util.Optional;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import lombok.Value;
import lombok.experimental.Accessors;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Detached entity state at a sampling point. */
@Value
@Accessors(fluent = true)
@AllArgsConstructor(access = AccessLevel.PUBLIC)
public class EntitySnapshot {
    @InfoParam(ParamTag.REFERENCE)
    @NonNull EntityRef ref;
    @InfoParam(ParamTag.STATUS)
    boolean alive;
    @InfoParam({ParamTag.POSITION, ParamTag.EVIDENCE})
    @NonNull EntityPlacement placement;
    @InfoParam(ParamTag.IDENTITY)
    @NonNull EntityIdentity identity;
    @InfoParam({ParamTag.VELOCITY, ParamTag.STATUS})
    @NonNull EntityKinematics kinematics;
    @InfoParam({ParamTag.ORIENTATION, ParamTag.EVIDENCE})
    @NonNull Optional<EntityView> view;
    @InfoParam({ParamTag.HEALTH, ParamTag.STATUS})
    @NonNull Optional<EntityVitals> vitals;
}