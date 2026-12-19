package mcbot.forge.plugin.server;

import java.util.UUID;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.forge.entity.ForgePlatformContext;
import mcbot.forge.server.ForgeServerEvents;
import mcbot.platform.api.aniruf.embodiment.constant.AnirufEmbodimentIdentity;
import mcbot.platform.api.entity.player.PlayerRef;
import mcbot.platform.api.server.event.PlayerJoined;
import mcbot.platform.api.server.event.PlayerLeft;
import mcbot.platform.api.server.event.PlayerPublicChat;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.ServerChatEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "mcbot", bus = Mod.EventBusSubscriber.Bus.FORGE)
final class ForgeServerLifecycleHooks {
    private ForgeServerLifecycleHooks() {}

    @InfoMethod({MethodTag.PLAYER, MethodTag.COMMUNICATION, MethodTag.EVENT})
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = false)
    static void onPublicChat(@InfoParam(ParamTag.EVIDENCE) ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        String text = event.getRawText();
        if (text.isBlank() || text.stripLeading().startsWith("/") || player instanceof FakePlayer) return;
        // Forge's submitted-chat decorator runs asynchronously. Resolve live player state on its own server.
        ForgePlatformContext ctx = ForgePlatformContext.getOrNull();
        if (ctx == null) return;
        var server = player.server;
        server.execute(() -> {
            if (event.isCanceled() || !server.isRunning() || ForgePlatformContext.getOrNull() != ctx
                    || server.getPlayerList().getPlayer(player.getUUID()) != player || !isHuman(ctx, player)) return;
            if (ctx.serverEvents() instanceof ForgeServerEvents events) {
                events.publish(new PlayerPublicChat(ForgeEntityRefs.playerRef(player), event.getUsername(), text));
            }
        });
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.EVENT})
    @SubscribeEvent
    static void onPlayerLoggedIn(@InfoParam(ParamTag.EVIDENCE) PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        publishPlayerLifecycle(player, true);
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.EVENT})
    @SubscribeEvent
    static void onPlayerLoggedOut(@InfoParam(ParamTag.EVIDENCE) PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        publishPlayerLifecycle(player, false);
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.EVENT})
    private static void publishPlayerLifecycle(@InfoParam(ParamTag.PARTICIPANT) ServerPlayer player,
            @InfoParam(ParamTag.CATEGORY) boolean joined) {
        ForgePlatformContext ctx = ForgePlatformContext.getOrNull();
        if (ctx == null) {
            return;
        }
        if (!(ctx.serverEvents() instanceof ForgeServerEvents forgeEvents)) {
            return;
        }
        if (!isHuman(ctx, player)) {
            return;
        }
        PlayerRef playerRef = ForgeEntityRefs.playerRef(player);
        if (joined) {
            forgeEvents.publish(new PlayerJoined(playerRef));
        } else {
            forgeEvents.publish(new PlayerLeft(playerRef));
        }
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.ASSESSMENT})
    private static boolean isHuman(ForgePlatformContext ctx, @InfoParam(ParamTag.PARTICIPANT) ServerPlayer player) {
        UUID id = player.getUUID();
        return !(player instanceof FakePlayer) && !AnirufEmbodimentIdentity.EMBODIMENT_UUID.equals(id)
                && ctx.anirufSession().bound().filter(body -> body.uuid().equals(id)).isEmpty();
    }
}
