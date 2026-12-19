package mcbot.platform.api.interact.event;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.enums.MethodTag;
import mcbot.platform.api.entity.EntityRef;

/** Published interact lifecycle signal for one actor. */
public sealed interface InteractEvent permits MenuOpened, MenuClosed, ContainerSlotsChanged {

    @InfoMethod({MethodTag.INTERACTION, MethodTag.EVENT})
    EntityRef actor();
}