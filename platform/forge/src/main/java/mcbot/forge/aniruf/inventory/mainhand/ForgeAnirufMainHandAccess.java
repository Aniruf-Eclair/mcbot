package mcbot.forge.aniruf.inventory.mainhand;

import java.util.function.Supplier;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.aniruf.ForgeAnirufBoundPlayers;
import mcbot.forge.aniruf.inventory.ForgeAnirufItemStacks;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.aniruf.inventory.mainhand.AnirufMainHandAccess;
import mcbot.platform.api.aniruf.inventory.mainhand.domain.AnirufReadMainHandResult;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;

public final class ForgeAnirufMainHandAccess implements AnirufMainHandAccess {
    private final Supplier<MinecraftServer> server;
    private final AnirufSession anirufSession;

    public ForgeAnirufMainHandAccess(Supplier<MinecraftServer> server, AnirufSession anirufSession) {
        this.server = server;
        this.anirufSession = anirufSession;
    }

    @InfoMethod({MethodTag.EQUIPMENT, MethodTag.OBSERVATION})
    @Override
    public AnirufReadMainHandResult readMainHand(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self) {
        ServerPlayer player = ForgeAnirufBoundPlayers.requireBound(server, anirufSession, self);
        Inventory inventory = player.getInventory();
        AnirufReadMainHandResult result = new AnirufReadMainHandResult();
        result.setHotbarSlotIndex(inventory.selected);
        result.setStack(ForgeAnirufItemStacks.toView(player.getItemInHand(InteractionHand.MAIN_HAND)));
        return result;
    }
}