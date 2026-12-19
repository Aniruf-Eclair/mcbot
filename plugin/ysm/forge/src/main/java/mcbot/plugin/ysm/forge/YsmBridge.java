package mcbot.plugin.ysm.forge;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;

/** YSM integration for main {@code mcbot} mod (optional {@code yes_steve_model} at runtime). */
public final class YsmBridge {
    /** Mod id for {@link net.minecraftforge.fml.common.Mod.EventBusSubscriber} on YSM classes. */
    public static final String MOD_ID = "mcbot";
    private static final Logger LOGGER = LogUtils.getLogger();

    private YsmBridge() {}

    public static void onConstruct() {
        if (ModList.get().isLoaded(YsmInstalledYsm.MOD_ID)) {
            LOGGER.info("MCBot YSM bridge loaded (yes_steve_model present)");
            try {
                // Bundled companion model must be on disk before YSM common-setup reloadPacks; early install is enough.
                YsmBundledModelInstall.installBundledCompanionModelIfNeeded();
            } catch (IOException error) {
                LOGGER.warn(
                        "Unable to install bundled YSM model {} during mod construct",
                        YsmAnirufEmbodimentDefaults.DEFAULT_COMPANION_MODEL_ID,
                        error);
            }
        } else {
            LOGGER.info("MCBot YSM bridge loaded (yes_steve_model absent — server/client hooks no-op)");
        }
    }
}