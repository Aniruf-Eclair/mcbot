package mcbot.forge.console;

import mcbot.log.broadcast.PublicLogPorts;
import mcbot.log.broadcast.PublicLogSettings;
import mcbot.platform.storage.Storage;
import net.minecraft.server.MinecraftServer;

/** One configuration shared by this server's public log output and authorized editors. */
public final class ForgePublicLogRuntime {
    private ForgePublicLogRuntime() {}

    public static ForgePublicLogConfig start(MinecraftServer server) {
        var settings = ForgePublicLogConfig.open(Storage.world().serverConfigFile());
        PublicLogPorts.install(new ForgeConsoleHost(server, Runnable::run));
        return settings;
    }

    public static void stopQuietly() {
        PublicLogPorts.clear();
        PublicLogSettings.reset();
    }
}
