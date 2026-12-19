package mcbot.platform.api.entity;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import lombok.Value;
import lombok.experimental.Accessors;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoFrame;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.ParamTag;

/** Motion and medium flags sampled on the platform thread. */
@Value
@Accessors(fluent = true)
@AllArgsConstructor(access = AccessLevel.PUBLIC)
public class EntityKinematics {
    @InfoParam(value = {ParamTag.VELOCITY, ParamTag.CURRENT}, frame = InfoFrame.WORLD, unit = InfoUnit.BLOCK_PER_TICK)
    @NonNull VecCoords velocity;
    @InfoParam(ParamTag.STATUS)
    boolean onGround;
    @InfoParam(ParamTag.STATUS)
    boolean inWater;
    @InfoParam(ParamTag.STATUS)
    boolean inLava;
    /** The platform's latest horizontal collision flag, or null when unavailable. */
    @InfoParam(ParamTag.OBSTRUCTION)
    Boolean horizontalCollision;

    public EntityKinematics(
            @InfoParam(value = {ParamTag.VELOCITY, ParamTag.CURRENT}, frame = InfoFrame.WORLD,
                    unit = InfoUnit.BLOCK_PER_TICK) VecCoords velocity,
            @InfoParam(ParamTag.STATUS) boolean onGround,
            @InfoParam(ParamTag.STATUS) boolean inWater,
            @InfoParam(ParamTag.STATUS) boolean inLava) {
        this(velocity, onGround, inWater, inLava, null);
    }
}
