package mcbot.forge.aniruf;

import java.util.function.Supplier;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.forge.exception.ForgeException;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public final class ForgeAnirufBoundPlayers {
    private ForgeAnirufBoundPlayers() {}

    public static void assertServerThread(Supplier<MinecraftServer> server) {
        MinecraftServer minecraftServer = server.get();
        if (minecraftServer == null || !minecraftServer.isSameThread()) {
            throw ForgeException.invalidState("Aniruf actions must run on the Minecraft server thread");
        }
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public static ServerPlayer requireBound(Supplier<MinecraftServer> server, AnirufSession session,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self) {
        assertServerThread(server);
        AnirufRef bound = session.bound().orElseThrow(() -> ForgeException.invalidState("No aniruf bound"));
        if (!bound.uuid().equals(self.uuid()) || !bound.dimensionKey().equals(self.dimensionKey())) {
            throw ForgeException.invalidState("AnirufRef does not match bound session body");
        }
        ServerPlayer player = ForgeEntityRefs.resolvePlayer(server.get(), self.entity())
                .orElseThrow(() -> ForgeException.invalidState("Aniruf body not online: " + self.uuid()));
        if (!ForgeEntityRefs.dimensionKey(player.level()).equals(self.dimensionKey())) {
            throw ForgeException.invalidState("Aniruf wrong dimension: " + self.dimensionKey());
        }
        return player;
    }
}