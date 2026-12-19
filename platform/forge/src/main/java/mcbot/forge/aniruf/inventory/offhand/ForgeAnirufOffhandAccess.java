package mcbot.forge.aniruf.inventory.offhand;

import java.util.function.Supplier;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.aniruf.ForgeAnirufBoundPlayers;
import mcbot.forge.aniruf.inventory.ForgeAnirufItemStacks;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.aniruf.inventory.offhand.AnirufOffhandAccess;
import mcbot.platform.api.aniruf.inventory.offhand.domain.AnirufReadOffhandResult;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;

public final class ForgeAnirufOffhandAccess implements AnirufOffhandAccess {
    private final Supplier<MinecraftServer> server;
    private final AnirufSession anirufSession;

    public ForgeAnirufOffhandAccess(Supplier<MinecraftServer> server, AnirufSession anirufSession) {
        this.server = server;
        this.anirufSession = anirufSession;
    }

    @InfoMethod({MethodTag.EQUIPMENT, MethodTag.OBSERVATION})
    @Override
    public AnirufReadOffhandResult readOffhand(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self) {
        ServerPlayer player = ForgeAnirufBoundPlayers.requireBound(server, anirufSession, self);
        AnirufReadOffhandResult result = new AnirufReadOffhandResult();
        result.setStack(ForgeAnirufItemStacks.toView(player.getItemInHand(InteractionHand.OFF_HAND)));
        return result;
    }
}