package mcbot.forge;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.aniruf.inventory.menu.ForgeControlServer;
import mcbot.forge.aniruf.embodiment.ForgeAnirufEmbodimentPhysicsTick;
import mcbot.forge.plugin.aniruf.ForgeAnirufEmbodimentLifecycle;
import mcbot.platform.plugin.PlatformPlugins;
import mcbot.forge.console.ForgeConsoleRuntime;
import mcbot.forge.console.ForgePublicLogRuntime;
import mcbot.forge.storage.ForgeStorageRoots;
import mcbot.platform.storage.Storage;
import mcbot.forge.entity.ForgePlatformContext;
import mcbot.forge.server.ForgeServerChatOutput;
import mcbot.forge.server.ForgeServerEvents;
import mcbot.agent.integration.lifecycle.AgentServerBootstrap;
import mcbot.plugin.ysm.forge.YsmServerModelBootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.LoggerFactory;

@Mod.EventBusSubscriber(modid = "mcbot", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ForgePlatformEvents {
    private static final AgentServerBootstrap AGENT = new AgentServerBootstrap();

    private ForgePlatformEvents() {}

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.EVENT})
    @SubscribeEvent
    static void onServerStarted(@InfoParam(ParamTag.EVIDENCE) ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        var previous = ForgePlatformContext.getOrNull();
        if (previous != null && previous.belongsTo(server)) return;
        AGENT.close();
        Storage.install(ForgeStorageRoots.forServer(server));
        ForgePlatformContext.install(server);
        ForgePlatformContext ctx = ForgePlatformContext.get();
        var events = ctx.serverEvents();
        var publicLogs = ForgePublicLogRuntime.start(server);
        var tools = ForgeConsoleRuntime.start(server);
        try {
            AGENT.installCurrent(events, server::execute, new ForgeServerChatOutput(server, ctx),
                    tools, ctx.anirufSession(), ctx.entities(), ctx.players(),
                    ctx.agentVision(), ctx.idleVision());
            var channel = AGENT.environmentChannel();
            if (channel != null) ctx.attachAgentWake(channel);
        } catch (RuntimeException error) {
            LoggerFactory.getLogger(ForgePlatformEvents.class).error(
                    "Agent unavailable for this world ({})", error.getClass().getSimpleName());
        }
        ForgeControlServer.start(server, Storage.instance().jsonTableDirectory(),
                () -> AGENT.resetContext(events), () -> AGENT.modelChanged(events), publicLogs);
        PlatformPlugins.fireServerStarted();
        if (events instanceof ForgeServerEvents forgeServerEvents) {
            forgeServerEvents.publishServerReadyOnce();
        }
        if (Boolean.parseBoolean(System.getProperty("mcbot.anirufEmbodiment", "true"))) {
            YsmServerModelBootstrap.orchestrateAnirufEmbodimentBinding(
                    server, () -> ForgeAnirufEmbodimentLifecycle.onStartupReady(server, ctx));
        }
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.EVENT})
    @SubscribeEvent
    static void onPlayerLoggedOut(@InfoParam(ParamTag.EVIDENCE) PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) ForgeControlServer.disconnect(player);
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.EVENT})
    @SubscribeEvent
    static void onServerStopping(@InfoParam(ParamTag.EVIDENCE) ServerStoppingEvent event) {
        publishStopping(event.getServer());
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.EVENT})
    private static boolean publishStopping(@InfoParam(ParamTag.SOURCE) MinecraftServer server) {
        ForgePlatformContext ctx = ForgePlatformContext.getOrNull();
        if (ctx == null || !ctx.belongsTo(server)) return false;
        ForgeControlServer.stop(server);
        try {
            if (ctx.serverEvents() instanceof ForgeServerEvents events) events.publishServerStoppingOnce();
        } finally {
            AGENT.close();
            ForgeConsoleRuntime.stopQuietly();
            ctx.stopAniruf();
        }
        return true;
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.EVENT})
    @SubscribeEvent
    static void onServerStopped(@InfoParam(ParamTag.EVIDENCE) ServerStoppedEvent event) {
        if (!publishStopping(event.getServer())) return;
        ForgePublicLogRuntime.stopQuietly();
        PlatformPlugins.fireServerStopped();
        PlatformPlugins.clear();
        YsmServerModelBootstrap.resetForServerStopped();
        ForgePlatformContext.shutdown();
        Storage.clear();
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.EVENT})
    @SubscribeEvent
    static void onServerTick(@InfoParam(ParamTag.EVIDENCE) TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        ForgePlatformContext ctx = ForgePlatformContext.getOrNull();
        if (ctx == null || !ctx.belongsTo(event.getServer())) return;
        ctx.behavior().beforeTick();
        ctx.anirufSession().tick();
        // Also tick while unbound so outstanding work observes a cleared session.
        ctx.anirufQueries().getQueue().tick(event.getServer().getTickCount());
        ForgeControlServer.tick(event.getServer());
        PlatformPlugins.fireServerTickEnd();
        ForgeAnirufEmbodimentPhysicsTick.onServerTickEnd(event.getServer());
        ctx.anirufViewChunks().tick(event.getServer(), ctx.anirufSession().bound().orElse(null));
        ctx.tickWake(event.getServer().getTickCount());
    }
}
