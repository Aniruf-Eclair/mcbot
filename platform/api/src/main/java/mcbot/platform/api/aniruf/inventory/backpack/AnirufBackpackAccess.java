package mcbot.platform.api.aniruf.inventory.backpack;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.inventory.backpack.domain.AnirufReadBackpackResult;
import mcbot.platform.api.aniruf.inventory.backpack.domain.AnirufSelectHotbarParam;
import mcbot.platform.api.aniruf.inventory.backpack.domain.AnirufSelectHotbarResult;

/**
 * Server-side hotbar and main-inventory read/write for the bound {@link AnirufRef} body.
 *
 * <p>Maps to vanilla player inventory slots {@code 0–35} (hotbar + storage). This is <em>not</em> the client
 * keybind layer; callers run on the Minecraft server thread.
 */
public interface AnirufBackpackAccess {

    /** Main inventory + hotbar occupied slots, selected hotbar index, and total storage capacity. */
    @InfoMethod({MethodTag.INVENTORY, MethodTag.OBSERVATION})
    AnirufReadBackpackResult readBackpack(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self);

    /** Select hotbar slot {@code 0–8} (vanilla number keys semantics). */
    @InfoMethod({MethodTag.INVENTORY, MethodTag.INTENTION, MethodTag.OUTCOME})
    AnirufSelectHotbarResult selectHotbarSlot(
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.GOAL) AnirufSelectHotbarParam param);
}