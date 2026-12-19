package mcbot.aniruf.interact;

import java.util.function.BooleanSupplier;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.inventory.menu.AnirufMenuAccess;
import mcbot.platform.api.aniruf.embodiment.constant.AnirufEmbodimentIdentity;
import mcbot.platform.api.interact.domain.PlayerEntityUseParam;

/** Inbound player interaction. Outbound body actions stay in AnirufGazeThenUse. */
public final class AnirufMenuInteraction {
    private AnirufMenuInteraction() {}

    @InfoMethod({MethodTag.INTERACTION, MethodTag.ASSESSMENT})
    public static boolean canView(@InfoParam(ParamTag.REFERENCE) AnirufRef opening, AnirufMenuAccess access) {
        return opening != null && opening == access.currentBinding()
                && AnirufEmbodimentIdentity.EMBODIMENT_UUID.equals(opening.uuid())
                && access.viewerPresent() && access.companionPresent() && access.withinReach();
    }

    /** Any current viewer can select a vanilla hotbar slot, including an empty one. */
    @InfoMethod({MethodTag.INTERACTION, MethodTag.ASSESSMENT})
    public static boolean canSelectHotbar(
            @InfoParam(ParamTag.REFERENCE) AnirufRef opening, AnirufMenuAccess access, int index) {
        return index >= 0 && index < 9 && canView(opening, access);
    }

    /** Shift-click sends the viewer's storage to the companion. Unequipping either side returns to the viewer. */
    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    public static int quickMoveTarget(@InfoParam(ParamTag.SOURCE) int source, int viewerStart, int storageSize) {
        boolean viewerStorage = source >= viewerStart && source < viewerStart + storageSize;
        return viewerStorage ? 0 : viewerStart;
    }

    /** LAN guests must not inherit the single-player host's authority, even when cheats are enabled. */
    @InfoMethod({MethodTag.INTERACTION, MethodTag.ASSESSMENT})
    public static boolean canConfigure(AnirufMenuAccess access) {
        return access.dedicated() ? access.administrator() : access.localOwner();
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.EVENT})
    public static boolean onUse(@InfoParam(ParamTag.GOAL) PlayerEntityUseParam use, BooleanSupplier open) {
        if (!use.isMainHand() || use.isSpectator() || !use.isTargetAlive()
                || !AnirufEmbodimentIdentity.EMBODIMENT_UUID.equals(use.getTarget().uuid())
                || !use.getPlayer().dimensionKey().equals(use.getTarget().dimensionKey())) {
            return false;
        }
        // The client already sent the native specific-use packet. Do not request a second open.
        return use.isClientSide() || open.getAsBoolean();
    }
}
