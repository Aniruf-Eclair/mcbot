package mcbot.forge.plugin.aniruf;

import static mcbot.platform.api.aniruf.embodiment.constant.AnirufEmbodimentIdentity.EMBODIMENT_UUID;

import java.util.function.Consumer;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.forge.entity.ForgePlatformContext;
import mcbot.platform.api.aniruf.embodiment.AnirufEmbodimentListener;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Delivers native lifecycle events to the listener of the server that raised them. */
@Mod.EventBusSubscriber(modid = "mcbot", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ForgeAnirufEmbodimentLifecycle {
    private ForgeAnirufEmbodimentLifecycle() {}

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.EVENT})
    public static void onStartupReady(MinecraftServer server, ForgePlatformContext ctx) {
        if (!ctx.isActiveFor(server)) return;
        boolean viewerPresent = server.getPlayerList().getPlayers().stream()
                .anyMatch(player -> !EMBODIMENT_UUID.equals(player.getUUID()));
        ctx.anirufEmbodimentListener().onStartupReady(viewerPresent);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.EVENT})
    @SubscribeEvent
    public static void onHumanPlayerLogin(@InfoParam(ParamTag.EVIDENCE) PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer viewer)) return;
        if (EMBODIMENT_UUID.equals(viewer.getUUID())) return;
        afterEvent(viewer.server, listener -> listener.onViewerReady(ForgeEntityRefs.playerRef(viewer)));
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.EVENT})
    @SubscribeEvent
    public static void onCompanionDeath(@InfoParam(ParamTag.EVIDENCE) LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!EMBODIMENT_UUID.equals(player.getUUID())) return;
        afterEvent(player.server, AnirufEmbodimentListener::onCompanionDeath);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.EVENT})
    private static void afterEvent(MinecraftServer server, Consumer<AnirufEmbodimentListener> event) {
        ForgePlatformContext ctx = ForgePlatformContext.getOrNull();
        if (ctx == null) return;
        server.tell(new TickTask(server.getTickCount() + 1, () -> {
            if (ctx.isActiveFor(server)) event.accept(ctx.anirufEmbodimentListener());
        }));
    }
}
