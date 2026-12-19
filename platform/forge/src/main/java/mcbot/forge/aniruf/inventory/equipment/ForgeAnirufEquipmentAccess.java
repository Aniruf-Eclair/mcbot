package mcbot.forge.aniruf.inventory.equipment;

import java.util.function.Supplier;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.aniruf.ForgeAnirufBoundPlayers;
import mcbot.forge.aniruf.inventory.ForgeAnirufItemStacks;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.aniruf.inventory.equipment.AnirufEquipmentAccess;
import mcbot.platform.api.aniruf.inventory.equipment.domain.AnirufReadEquipmentResult;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;

public final class ForgeAnirufEquipmentAccess implements AnirufEquipmentAccess {
    private final Supplier<MinecraftServer> server;
    private final AnirufSession anirufSession;

    public ForgeAnirufEquipmentAccess(Supplier<MinecraftServer> server, AnirufSession anirufSession) {
        this.server = server;
        this.anirufSession = anirufSession;
    }

    @InfoMethod({MethodTag.EQUIPMENT, MethodTag.OBSERVATION})
    @Override
    public AnirufReadEquipmentResult readEquipment(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self) {
        ServerPlayer player = ForgeAnirufBoundPlayers.requireBound(server, anirufSession, self);
        AnirufReadEquipmentResult result = new AnirufReadEquipmentResult();
        result.setHead(ForgeAnirufItemStacks.toView(player.getItemBySlot(EquipmentSlot.HEAD)));
        result.setChest(ForgeAnirufItemStacks.toView(player.getItemBySlot(EquipmentSlot.CHEST)));
        result.setLegs(ForgeAnirufItemStacks.toView(player.getItemBySlot(EquipmentSlot.LEGS)));
        result.setFeet(ForgeAnirufItemStacks.toView(player.getItemBySlot(EquipmentSlot.FEET)));
        return result;
    }
}