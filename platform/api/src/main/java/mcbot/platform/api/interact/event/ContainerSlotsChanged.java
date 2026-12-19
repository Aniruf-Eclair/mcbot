package mcbot.platform.api.interact.event;

import lombok.NonNull;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;

/**
 * Placeholder: container slot mutation for an actor (crafting, transfer, …).
 *
 * <p>Forge may not publish this until a stable server hook is wired; listeners may ignore it until then.
 */
public record ContainerSlotsChanged(
        @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) @NonNull EntityRef actor,
        @InfoParam(ParamTag.IDENTITY) int containerId,
        @InfoParam(ParamTag.IDENTITY) int slotIndex)
        implements InteractEvent {}