package mcbot.neoforge.ui;

import com.ldtteam.blockui.Loader;
import mcbot.platform.ui.UiPlatforms;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = "mcbot", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
final class UiClientSetup {
    private UiClientSetup() {}

    @SubscribeEvent
    static void onClientSetup(final FMLClientSetupEvent event) {
        UiPlatforms.install(new NeoForgeUiClient());
        event.enqueueWork(() -> {
            UiPlatforms.require().ensureInitialized();
            Loader.INSTANCE.ensurePrepared(Minecraft.getInstance().getResourceManager());
        });
    }

    @SubscribeEvent
    static void onRegisterReloadListeners(final RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(Loader.INSTANCE);
    }
}