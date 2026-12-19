package mcbot.platform.api.entity;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/**
 * Reads any entity on the session/server thread of the active platform build.
 * Implemented in {@code platform/forge} (or neoforge/fabric); binds {@link EntityRef} to native types internally.
 */
public interface EntityRead {
    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    EntitySnapshot read(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) EntityRef entity);
}