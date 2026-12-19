package mcbot.platform.api.interact.event;

import lombok.NonNull;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;

/** Actor opened a server-side menu / container screen. */
public record MenuOpened(
        @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) @NonNull EntityRef actor,
        @InfoParam(ParamTag.TYPE) @NonNull String menuTypeKey,
        @InfoParam(ParamTag.IDENTITY) int containerId)
        implements InteractEvent {}