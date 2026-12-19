package mcbot;

import mcbot.forge.devtest.AnirufDevWorldControlHarness;
import mcbot.log.bootstrap.McbotLogging;
import mcbot.plugin.ysm.forge.YsmBridge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;

/** Forge loader entry; {@link mcbot.forge.ForgePlatformEvents} wires platform/api on the server lifecycle. */
@Mod("mcbot")
public final class MCBot {
    public MCBot() {
        McbotLogging.install(McbotLogging.resolveLogDirectory(FMLPaths.GAMEDIR.get()));
        YsmBridge.onConstruct();
        AnirufDevWorldControlHarness.registerIfEnabled();
    }
}