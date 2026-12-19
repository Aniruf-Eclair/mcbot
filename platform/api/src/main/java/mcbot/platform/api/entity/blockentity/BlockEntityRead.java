package mcbot.platform.api.entity.blockentity;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Reads block entities in the world; call on the server thread. */
public interface BlockEntityRead {
    @InfoMethod({MethodTag.BLOCK, MethodTag.ENTITY, MethodTag.OBSERVATION})
    BlockEntitySnapshot read(@InfoParam(ParamTag.REFERENCE) BlockEntityRef ref);
}