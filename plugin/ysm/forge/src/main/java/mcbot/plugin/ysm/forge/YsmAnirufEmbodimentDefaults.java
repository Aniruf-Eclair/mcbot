package mcbot.plugin.ysm.forge;

import com.mojang.logging.LogUtils;
import java.nio.file.Files;
import java.util.Locale;
import java.util.UUID;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.embodiment.constant.AnirufEmbodimentIdentity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

/**
 * Applies the bundled companion YSM model when YSM is present and no custom model is selected yet.
 */
@Mod.EventBusSubscriber(modid = YsmBridge.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class YsmAnirufEmbodimentDefaults {
    public static final String DEFAULT_COMPANION_MODEL_ID = "芙宁娜_v3.13中文配音.ysm";
    /** Previous bundled default; companions still using this id are upgraded to {@link #DEFAULT_COMPANION_MODEL_ID}. */
    static final String LEGACY_BUNDLED_COMPANION_MODEL_ID = "furina_v2.6.ysm";
    /** Fallback when {@code defaultTextureForModel} resolves to a projectile/arrow atlas id. */
    private static final String PROJECTILE_TEXTURE_FALLBACK = "texture.png";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_RETRY_TICKS = 20 * 30;
    private static UUID pendingCompanion;
    private static int retryTicks;
    private static boolean warnedBindingNull;

    private YsmAnirufEmbodimentDefaults() {}

    /** Applies bundled default when embodiment skips {@link PlayerEvent.PlayerLoggedInEvent} (embedded players). */
    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.INTENTION})
    public static void applyToCompanion(@InfoParam(ParamTag.SUBJECT) ServerPlayer companion) {
        if (companion == null || !AnirufEmbodimentIdentity.EMBODIMENT_UUID.equals(companion.getUUID())) return;
        scheduleApply(companion);
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.EVENT})
    @SubscribeEvent
    public static void onLogin(@InfoParam(ParamTag.EVIDENCE) PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!AnirufEmbodimentIdentity.EMBODIMENT_UUID.equals(player.getUUID())) return;
        scheduleApply(player);
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.EVENT})
    @SubscribeEvent
    public static void onRespawn(@InfoParam(ParamTag.EVIDENCE) PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!AnirufEmbodimentIdentity.EMBODIMENT_UUID.equals(player.getUUID())) return;
        scheduleApply(player);
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.EVENT})
    @SubscribeEvent
    public static void onServerTick(@InfoParam(ParamTag.EVIDENCE) TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || pendingCompanion == null) return;
        if (--retryTicks < 0) {
            var server = event.getServer();
            ServerPlayer companion = server.getPlayerList().getPlayer(pendingCompanion);
            if (companion != null) warnApplyExhausted(companion);
            pendingCompanion = null;
            return;
        }
        var server = event.getServer();
        ServerPlayer companion = server.getPlayerList().getPlayer(pendingCompanion);
        if (companion == null) return;
        if (tryApplyDefault(companion)) pendingCompanion = null;
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.INTENTION})
    private static void scheduleApply(@InfoParam(ParamTag.SUBJECT) ServerPlayer companion) {
        pendingCompanion = companion.getUUID();
        retryTicks = MAX_RETRY_TICKS;
        tryApplyDefault(companion);
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
    private static boolean tryApplyDefault(@InfoParam(ParamTag.SUBJECT) ServerPlayer companion) {
        var binding = YsmInstalledYsm.BINDING;
        if (binding == null) {
            if (!warnedBindingNull) {
                LOGGER.warn(
                        "YSM binding unavailable (wrong/missing yes_steve_model version); cannot apply default companion model");
                warnedBindingNull = true;
            }
            return true;
        }
        try {
            Object state = binding.stateOrNull(companion);
            if (state == null) return false;
            String current = binding.modelId(state);
            if (!binding.disabled(state)) {
                if (current != null
                        && !current.isBlank()
                        && !"default".equals(current)
                        && !DEFAULT_COMPANION_MODEL_ID.equals(current)
                        && !LEGACY_BUNDLED_COMPANION_MODEL_ID.equals(current)) {
                    return true;
                }
            }
            String texture = resolveDefaultTexture(binding);
            if (texture == null) return false;
            binding.applyModel(companion, DEFAULT_COMPANION_MODEL_ID, texture);
            LOGGER.info(
                    "Applied default YSM model {} (texture={}) to companion {}",
                    DEFAULT_COMPANION_MODEL_ID,
                    texture,
                    companion.getScoreboardName());
            return true;
        } catch (ReflectiveOperationException | LinkageError error) {
            LOGGER.warn("Unable to apply default companion YSM model", error);
            return true;
        }
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.OBSERVATION})
    private static String resolveDefaultTexture(
            @InfoParam(ParamTag.REFERENCE) YsmInstalledYsm.Binding binding) throws ReflectiveOperationException {
        String texture = binding.defaultTextureForModel(DEFAULT_COMPANION_MODEL_ID);
        if (texture == null) {
            return null;
        }
        if (!texture.isBlank() && !isProjectileSkin(texture)) {
            return texture;
        }
        String fallback = binding.textureIdForModel(DEFAULT_COMPANION_MODEL_ID, PROJECTILE_TEXTURE_FALLBACK);
        return fallback != null ? fallback : PROJECTILE_TEXTURE_FALLBACK;
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
    private static boolean isProjectileSkin(@InfoParam(ParamTag.IDENTITY) String textureId) {
        return textureId.toLowerCase(Locale.ROOT).contains("arrow");
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
    private static void warnApplyExhausted(@InfoParam(ParamTag.SUBJECT) ServerPlayer companion) {
        var binding = YsmInstalledYsm.BINDING;
        if (binding == null) {
            if (!warnedBindingNull) {
                LOGGER.warn(
                        "YSM binding unavailable (wrong/missing yes_steve_model version); cannot apply default companion model");
                warnedBindingNull = true;
            }
            return;
        }
        try {
            Object state = binding.stateOrNull(companion);
            if (state == null) {
                LOGGER.warn(
                        "Companion YSM capability not ready after {} ticks; default model {} not applied",
                        MAX_RETRY_TICKS, DEFAULT_COMPANION_MODEL_ID);
                return;
            }
            String texture = binding.defaultTextureForModel(DEFAULT_COMPANION_MODEL_ID);
            if (texture == null) {
                var modelFile = YsmBundledModelInstall.customModelPath();
                if (Files.exists(modelFile)) {
                    LOGGER.warn(
                            "YSM model {} file exists at {} but ServerModelManager has no definition (not in CACHE_NAME_INFO); default skin not applied",
                            DEFAULT_COMPANION_MODEL_ID, modelFile);
                } else {
                    LOGGER.warn(
                            "YSM model {} has no definition (missing file under {}); default skin not applied",
                            DEFAULT_COMPANION_MODEL_ID, modelFile.getParent());
                }
            }
        } catch (ReflectiveOperationException | LinkageError error) {
            LOGGER.warn("Unable to diagnose default companion YSM apply failure", error);
        }
    }
}