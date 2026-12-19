package mcbot.platform.api.world.entities.domain;

import java.util.Optional;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.NonNull;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.InfoFrame;
import mcbot.common.information.enums.InfoUnit;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;

/** One entity hit from {@link WorldEntitiesQueryResult}. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class WorldEntityRefEntry {
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    @NonNull EntityRef entity;
    /** World-space center of the entity's bounding box, empty when unavailable. */
    @InfoParam(value = {ParamTag.POSITION, ParamTag.BOUNDING_BOX_CENTER}, frame = InfoFrame.WORLD, unit = InfoUnit.BLOCK)
    Optional<VecCoords> position = Optional.empty();
}
