package mcbot.platform.api.interact.event;

import lombok.NonNull;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;

/** Actor closed the active server-side menu / container. */
public record MenuClosed(
        @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) @NonNull EntityRef actor,
        @InfoParam(ParamTag.TYPE) @NonNull String menuTypeKey,
        @InfoParam(ParamTag.IDENTITY) int containerId)
        implements InteractEvent {}