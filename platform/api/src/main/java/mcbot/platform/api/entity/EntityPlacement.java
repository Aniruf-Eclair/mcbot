package mcbot.platform.api.entity;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import lombok.Value;
import lombok.experimental.Accessors;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoFrame;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.ParamTag;

/**
 * World placement of an entity at the sampling tick.
 *
 * <p>{@link #position} is {@link VecCoords} (entity world space, 0.1 via {@link VecCoords#of}).
 * {@link #block} is the containing block cell from {@code blockPosition()} ({@link Coords}, integers only).
 */
@Value
@Accessors(fluent = true)
@AllArgsConstructor(access = AccessLevel.PUBLIC)
public class EntityPlacement {
    @InfoParam(value = {ParamTag.POSITION, ParamTag.ENTITY_ORIGIN}, frame = InfoFrame.WORLD, unit = InfoUnit.BLOCK)
    @NonNull VecCoords position;
    @InfoParam(value = {ParamTag.POSITION, ParamTag.BLOCK_CELL}, frame = InfoFrame.WORLD, unit = InfoUnit.BLOCK)
    @NonNull Coords block;
    @InfoParam(ParamTag.SAMPLE_TICK)
    long worldGameTime;
    @InfoParam(ParamTag.DURATION)
    int ageTicks;
}
