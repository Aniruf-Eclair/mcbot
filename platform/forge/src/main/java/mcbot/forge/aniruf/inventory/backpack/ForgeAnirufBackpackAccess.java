package mcbot.forge.aniruf.inventory.backpack;

import java.util.function.Supplier;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.aniruf.ForgeAnirufBoundPlayers;
import mcbot.forge.aniruf.inventory.ForgeAnirufItemStacks;
import mcbot.forge.exception.ForgeException;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.aniruf.inventory.backpack.AnirufBackpackAccess;
import mcbot.platform.api.aniruf.inventory.backpack.domain.AnirufReadBackpackResult;
import mcbot.platform.api.aniruf.inventory.backpack.domain.AnirufSelectHotbarParam;
import mcbot.platform.api.aniruf.inventory.backpack.domain.AnirufSelectHotbarResult;
import mcbot.platform.api.aniruf.inventory.domain.AnirufInventoryOccupiedSlotView;
import mcbot.platform.api.aniruf.inventory.domain.AnirufItemStackView;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

public final class ForgeAnirufBackpackAccess implements AnirufBackpackAccess {
  static final int BACKPACK_CAPACITY = 36;
  static final int HOTBAR_SIZE = 9;

    private final Supplier<MinecraftServer> server;
    private final AnirufSession anirufSession;

    public ForgeAnirufBackpackAccess(Supplier<MinecraftServer> server, AnirufSession anirufSession) {
        this.server = server;
        this.anirufSession = anirufSession;
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.OBSERVATION})
    @Override
    public AnirufReadBackpackResult readBackpack(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self) {
        ServerPlayer player = ForgeAnirufBoundPlayers.requireBound(server, anirufSession, self);
        Inventory inventory = player.getInventory();
        AnirufReadBackpackResult result = new AnirufReadBackpackResult();
        result.setCapacity(BACKPACK_CAPACITY);
        result.setSelectedHotbarIndex(inventory.selected);
        for (int slot = 0; slot < BACKPACK_CAPACITY; slot++) {
            ItemStack stack = inventory.getItem(slot);
            AnirufItemStackView view = ForgeAnirufItemStacks.toView(stack);
            if (view == null) {
                continue;
            }
            AnirufInventoryOccupiedSlotView occupied = new AnirufInventoryOccupiedSlotView();
            occupied.setSlotIndex(slot);
            occupied.setStack(view);
            result.getOccupiedSlots().add(occupied);
        }
        return result;
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.INTENTION, MethodTag.OUTCOME})
    @Override
    public AnirufSelectHotbarResult selectHotbarSlot(
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.GOAL) AnirufSelectHotbarParam param) {
        ServerPlayer player = ForgeAnirufBoundPlayers.requireBound(server, anirufSession, self);
        int index = param.getHotbarIndex();
        if (index < 0 || index >= HOTBAR_SIZE) {
            throw ForgeException.invalidState("Hotbar index must be 0–8, got " + index);
        }
        Inventory inventory = player.getInventory();
        AnirufSelectHotbarResult result = new AnirufSelectHotbarResult();
        result.setPreviousHotbarIndex(inventory.selected);
        inventory.selected = index;
        result.setSelectedHotbarIndex(index);
        result.setApplied(true);
        return result;
    }
}