package mcbot.plugin.ysm.forge;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;

/** Copies bundled companion YSM into {@code config/yes_steve_model/custom/} before the server loads models. */
@Mod.EventBusSubscriber(modid = YsmBridge.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class YsmBundledModelInstall {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String BUNDLED_RESOURCE =
            "/META-INF/mcbot/bundled/" + YsmAnirufEmbodimentDefaults.DEFAULT_COMPANION_MODEL_ID;

    private YsmBundledModelInstall() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onServerAboutToStart(ServerAboutToStartEvent event) {
        if (!ModList.get().isLoaded(YsmInstalledYsm.MOD_ID)) return;
        try {
            installBundledCompanionModelIfNeeded();
        } catch (IOException error) {
            LOGGER.warn(
                    "Unable to install bundled YSM model {}",
                    YsmAnirufEmbodimentDefaults.DEFAULT_COMPANION_MODEL_ID,
                    error);
        }
    }

    static void installBundledCompanionModelIfNeeded() throws IOException {
        try (InputStream in = YsmBundledModelInstall.class.getResourceAsStream(BUNDLED_RESOURCE)) {
            if (in == null) {
                LOGGER.warn("Bundled YSM model missing from mcbot jar: {}", BUNDLED_RESOURCE);
                return;
            }
            byte[] bundled = in.readAllBytes();
            Path target = customModelPath();
            Files.createDirectories(target.getParent());
            if (Files.exists(target)) {
                byte[] existing = Files.readAllBytes(target);
                if (Arrays.equals(bundled, existing)) return;
            }
            Files.write(target, bundled);
            LOGGER.info(
                    "Installed bundled YSM model {} to {}",
                    YsmAnirufEmbodimentDefaults.DEFAULT_COMPANION_MODEL_ID,
                    target);
        }
    }

    static Path customModelPath() {
        return FMLPaths.GAMEDIR.get()
                .resolve("config/yes_steve_model/custom/" + YsmAnirufEmbodimentDefaults.DEFAULT_COMPANION_MODEL_ID);
    }
}