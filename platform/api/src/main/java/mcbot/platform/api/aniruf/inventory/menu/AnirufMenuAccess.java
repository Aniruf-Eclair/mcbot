package mcbot.platform.api.aniruf.inventory.menu;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.enums.MethodTag;
import mcbot.platform.api.aniruf.AnirufRef;

/** Live, server-thread facts for a single viewer and the body they originally clicked. */
public interface AnirufMenuAccess {
    /** Stable instance for one binding. A respawn or rebind retires it even if the UUID is unchanged. */
    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    AnirufRef currentBinding();

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    boolean viewerPresent();

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    boolean companionPresent();

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    boolean withinReach();

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    boolean dedicated();

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    boolean administrator();

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    boolean localOwner();
}
