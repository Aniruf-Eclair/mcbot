package mcbot.platform.api.entity.detail;

import java.util.List;
import java.util.Optional;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.inventory.domain.AnirufItemStackView;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.detail.domain.EntityEffectView;
import mcbot.platform.api.entity.detail.domain.EntityEquipmentView;
import mcbot.platform.api.entity.detail.domain.EntityGeometryView;

/**
 * On-demand, detached details for one entity, including a controlled body's entity reference.
 * Each call samples only the requested data on the server thread. An unresolved reference is an
 * error. An empty optional means that the requested detail does not apply to the resolved entity.
 */
public interface EntityDetailRead {
    /** Current pose, dimensions and exact world-space bounding box. */
    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    EntityGeometryView geometry(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) EntityRef entity);

    /** Living entities have a list, possibly empty, ordered by registered effect id. */
    @InfoMethod({MethodTag.ENTITY, MethodTag.EFFECT, MethodTag.OBSERVATION})
    Optional<List<EntityEffectView>> effects(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) EntityRef entity);

    /** Living entities have six equipment slots, even when all of them are empty. */
    @InfoMethod({MethodTag.ENTITY, MethodTag.EQUIPMENT, MethodTag.OBSERVATION})
    Optional<EntityEquipmentView> equipment(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) EntityRef entity);

    /** The nonempty stack carried by a dropped item. Empty for other entities or depleted stacks. */
    @InfoMethod({MethodTag.ENTITY, MethodTag.ITEM, MethodTag.OBSERVATION})
    Optional<AnirufItemStackView> droppedItem(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) EntityRef entity);
}
