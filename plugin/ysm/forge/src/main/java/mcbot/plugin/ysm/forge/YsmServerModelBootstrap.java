package mcbot.plugin.ysm.forge;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Map;
import java.util.Optional;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.embodiment.constant.AnirufEmbodimentIdentity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;

/**
 * Orchestrates YSM {@code loadModels} rescan and companion Furina apply. Invoked only from
 * {@link mcbot.forge.ForgePlatformEvents} (not a separate {@code ServerStartedEvent} subscriber).
 */
public final class YsmServerModelBootstrap {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static volatile boolean serverModelsReady;
    private static volatile boolean loadRequested;
    private static volatile boolean warnedBindingNull;

    private YsmServerModelBootstrap() {}

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
    public static boolean isServerModelsReady() {
        return serverModelsReady;
    }

    /** Clears per-server JVM state when the integrated server stops (re-enter world without client restart). */
    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
    public static void resetForServerStopped() {
        loadRequested = false;
        serverModelsReady = false;
    }

    /**
     * Installs bundled Furina if needed, rescans server models via {@code loadModels}, then binds the
     * companion and applies Furina when the rescan succeeds (or binds immediately when YSM is absent).
     */
    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
    public static void orchestrateAnirufEmbodimentBinding(MinecraftServer server, Runnable bindCompanion) {
        if (!ModList.get().isLoaded(YsmInstalledYsm.MOD_ID)) {
            bindCompanion.run();
            return;
        }
        var binding = YsmInstalledYsm.BINDING;
        if (binding == null) {
            logBindingUnavailableOnce();
            bindCompanion.run();
            return;
        }
        try {
            YsmBundledModelInstall.installBundledCompanionModelIfNeeded();
        } catch (IOException error) {
            LOGGER.warn(
                    "Unable to install bundled YSM model {} on server start",
                    YsmAnirufEmbodimentDefaults.DEFAULT_COMPANION_MODEL_ID,
                    error);
        }
        requestLoadModelsThenBind(server, binding, bindCompanion);
    }

    /** Called when companion embodiment binds; apply only if {@code loadModels} already refreshed cache. */
    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.EVENT})
    public static void onAnirufEmbodimentBound(@InfoParam(ParamTag.SUBJECT) ServerPlayer companion) {
        if (serverModelsReady) {
            applyAnirufEmbodimentWithSync(companion);
        }
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.INTENTION})
    public static void applyAnirufEmbodimentWithSync(@InfoParam(ParamTag.SUBJECT) ServerPlayer companion) {
        YsmAnirufEmbodimentDefaults.applyToCompanion(companion);
        var binding = YsmInstalledYsm.BINDING;
        if (binding == null) return;
        try {
            binding.validatePlayerModel(companion);
            binding.syncModelToPlayer(companion.getUUID());
        } catch (ReflectiveOperationException | LinkageError error) {
            LOGGER.debug("YSM validate/sync after Furina apply skipped", error);
        }
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.INTENTION})
    private static void requestLoadModelsThenBind(
            MinecraftServer server,
                    @InfoParam(ParamTag.REFERENCE) YsmInstalledYsm.Binding binding, Runnable bindCompanion) {
        if (loadRequested) {
            if (serverModelsReady) {
                bindCompanion.run();
                ServerPlayer companion = server.getPlayerList().getPlayer(AnirufEmbodimentIdentity.EMBODIMENT_UUID);
                if (companion != null) {
                    applyAnirufEmbodimentWithSync(companion);
                }
            }
            return;
        }
        loadRequested = true;
        Runnable bindOnServerThread = () -> runOnServerThread(server, bindCompanion);
        try {
            boolean accepted = binding.rescanServerModels(
                    ignored -> runOnServerThread(
                            server, () -> afterModelsRescanned(server, binding, bindCompanion)),
                    bindOnServerThread);
            if (!accepted) {
                LOGGER.warn("YSM loadModels was not accepted (native loader busy or unavailable)");
                bindCompanion.run();
            }
        } catch (ReflectiveOperationException | LinkageError error) {
            LOGGER.warn("Unable to request YSM server model rescan", error);
            bindCompanion.run();
        }
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
    private static void runOnServerThread(MinecraftServer server, Runnable action) {
        if (server.isSameThread()) {
            action.run();
        } else {
            server.execute(action);
        }
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
    private static void afterModelsRescanned(
            MinecraftServer server,
                    @InfoParam(ParamTag.REFERENCE) YsmInstalledYsm.Binding binding, Runnable bindCompanion) {
        serverModelsReady = true;
        logRescanDefinitions(binding);
        bindCompanion.run();
        ServerPlayer companion = server.getPlayerList().getPlayer(AnirufEmbodimentIdentity.EMBODIMENT_UUID);
        if (companion != null) {
            applyAnirufEmbodimentWithSync(companion);
        }
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
    private static void logRescanDefinitions(@InfoParam(ParamTag.REFERENCE) YsmInstalledYsm.Binding binding) {
        try {
            Map<String, ?> definitions = binding.modelDefinitionKeys();
            String modelId = YsmAnirufEmbodimentDefaults.DEFAULT_COMPANION_MODEL_ID;
            boolean hasDefault = definitions.containsKey(modelId);
            LOGGER.info(
                    "YSM server models rescanned: {} definition(s), {} present={}",
                    definitions.size(),
                    modelId,
                    hasDefault);
            if (!hasDefault) {
                logMissingDefaultModelDefinition(binding);
            }
        } catch (ReflectiveOperationException | LinkageError error) {
            LOGGER.warn("Unable to read YSM model definitions after rescan", error);
        }
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
    private static void logBindingUnavailableOnce() {
        if (warnedBindingNull) return;
        warnedBindingNull = true;
        LOGGER.info(
                "YSM binding unavailable (wrong/missing yes_steve_model {}); companion bind proceeds without YSM",
                YsmInstalledYsm.VERSION);
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
    private static void logMissingDefaultModelDefinition(
            @InfoParam(ParamTag.REFERENCE) YsmInstalledYsm.Binding binding) {
        String modelId = YsmAnirufEmbodimentDefaults.DEFAULT_COMPANION_MODEL_ID;
        try {
            var definition = (Optional<?>) binding.getModelDefinition().invoke(null, modelId);
            LOGGER.info(
                    "YSM getModelDefinition({}) empty after rescan (present in map=false)",
                    modelId);
            var custom = YsmBundledModelInstall.customModelPath();
            if (Files.isRegularFile(custom)) {
                long bytes = Files.size(custom);
                LOGGER.info(
                        "YSM custom model file {} exists ({} bytes) but is not in getServerModelInfo — likely native parse failure",
                        custom,
                        bytes);
            }
            LOGGER.warn("YSM bundled model parse probe: {}", YsmBundledModelParseProbe.probeSummary());
        } catch (ReflectiveOperationException | LinkageError | IOException error) {
            LOGGER.warn("Unable to diagnose missing YSM model {} after rescan", modelId, error);
        }
    }
}