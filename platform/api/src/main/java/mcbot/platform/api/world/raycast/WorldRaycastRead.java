package mcbot.platform.api.world.raycast;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.world.raycast.domain.RaycastParam;
import mcbot.platform.api.world.raycast.domain.RaycastResult;

/**
 * Loader-neutral world ray intersection (blocks, entities, optional fluids).
 * Implemented in {@code platform/forge} via native clip APIs.
 */
public interface WorldRaycastRead {
    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    RaycastResult cast(@InfoParam(ParamTag.GOAL) RaycastParam param);
}