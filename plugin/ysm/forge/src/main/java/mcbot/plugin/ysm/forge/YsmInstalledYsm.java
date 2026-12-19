package mcbot.plugin.ysm.forge;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.fml.ModList;

/** Reflection binding to YSM 2.6.5 Forge APIs (OpenYSM or official), without a compile dependency on YSM. */
public final class YsmInstalledYsm {
    public static final String MOD_ID = "yes_steve_model";
    public static final String VERSION = "2.6.5-forge+mc1.20.1";
    private static final String YSM_PACKAGE = "com.elfmcys.yesstevemodel.";

    public static final Binding BINDING = load();

    private YsmInstalledYsm() {}

    public record Binding(
            Capability<?> capability,
            Method getModelId,
            Method isDisabled,
            Method setModelAndTexture,
            Method setMandatory,
            Method getModelDefinition,
            Method getLoadedModelData,
            Method getModelProperties,
            Method getModelInfo,
            Method getTextures,
            Method getDefaultTexture,
            Method loadModels,
            Method listServerModels,
            Method validatePlayerModel,
            Method syncModelToPlayer,
            Class<?> modelLoadResultType) {

        static Binding load() throws ReflectiveOperationException {
            Class<?> capType = ysmClass("capability.ModelInfoCapability");
            Class<?> definition = ysmClass("model.format.ServerModelData");
            var loadedData = definition.getMethod("getLoadedModelData");
            var modelProperties = loadedData.getReturnType().getMethod("getModelProperties");
            var properties = modelProperties.getReturnType();
            var modelInfo = definition.getMethod("getModelInfo");
            Class<?> manager = ysmClass("model.ServerModelManager");
            Class<?> loadResult = ysmClass("model.ModelLoadResult");
            return new Binding(
                    providerCapability(),
                    capType.getMethod("getModelId"),
                    capType.getMethod("isDisabled"),
                    capType.getMethod("setModelAndTexture", String.class, String.class),
                    capType.getMethod("setMandatory", boolean.class),
                    ysmClass("model.ServerModelManager").getMethod("getModelDefinition", String.class),
                    loadedData,
                    modelProperties,
                    modelInfo,
                    modelInfo.getReturnType().getMethod("getTextures"),
                    properties.getMethod("getDefaultTexture"),
                    manager.getMethod(
                            "loadModels",
                            Consumer.class,
                            Consumer.class),
                    resolveListServerModelsMethod(manager),
                    manager.getMethod("validatePlayerModel", ServerPlayer.class),
                    manager.getMethod("syncModelToPlayer", UUID.class),
                    loadResult);
        }

        /**
         * Rescans {@code custom/} and refreshes {@code ServerModelManager} cache (via {@code loadModels},
         * not {@code reloadPacks}). Success and failure callbacks run on YSM's worker thread, not the
         * Minecraft server thread — marshal game-thread work before calling {@code ensurePresent}.
         */
        @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
        @SuppressWarnings("unchecked")
        boolean rescanServerModels(Consumer<Object> onSuccess) throws ReflectiveOperationException {
            return rescanServerModels(onSuccess, null);
        }

        @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
        boolean rescanServerModels(Consumer<Object> onSuccess, Runnable onFailure)
                throws ReflectiveOperationException {
            Method isSuccess = modelLoadResultType.getMethod("isSuccess");
            Method errorMessage = modelLoadResultType.getMethod("getErrorMessage");
            Consumer<Object> success = result -> {
                try {
                    if ((boolean) isSuccess.invoke(result)) {
                        YsmModelLoadDiagnostics.logLoadResult(this, result);
                        onSuccess.accept(result);
                    } else {
                        Object message = errorMessage.invoke(result);
                        LogUtils.getLogger()
                                .warn(
                                        "YSM loadModels failed: {}",
                                        YsmModelLoadDiagnostics.componentText(message));
                        if (onFailure != null) onFailure.run();
                    }
                } catch (ReflectiveOperationException error) {
                    LogUtils.getLogger().warn("YSM loadModels success callback failed", error);
                    if (onFailure != null) onFailure.run();
                }
            };
            return (boolean) loadModels.invoke(null, success, (Consumer<Object>) ignored -> {});
        }

        @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
        @SuppressWarnings("unchecked")
        Map<String, ?> modelDefinitionKeys() throws ReflectiveOperationException {
            return (Map<String, ?>) listServerModels.invoke(null);
        }

        /** OpenYSM uses {@code getServerModelInfo}; some official builds use {@code getModelDefinitions}. */
        private static Method resolveListServerModelsMethod(Class<?> manager) throws NoSuchMethodException {
            try {
                return manager.getMethod("getServerModelInfo");
            } catch (NoSuchMethodException ignored) {
                return manager.getMethod("getModelDefinitions");
            }
        }

        @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
        void validatePlayerModel(
                @InfoParam(ParamTag.PARTICIPANT) ServerPlayer player) throws ReflectiveOperationException {
            validatePlayerModel.invoke(null, player);
        }

        @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
        void syncModelToPlayer(@InfoParam(ParamTag.IDENTITY) UUID playerId) throws ReflectiveOperationException {
            syncModelToPlayer.invoke(null, playerId);
        }

        @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
        Object stateOrNull(@InfoParam(ParamTag.PARTICIPANT) ServerPlayer player) throws ReflectiveOperationException {
            Object lazy = player.getCapability(capability);
            Method orElse = lazy.getClass().getMethod("orElse", Object.class);
            return orElse.invoke(lazy, new Object[] { null });
        }

        @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
        String modelId(@InfoParam(ParamTag.STATUS) Object state) throws ReflectiveOperationException {
            return state == null ? null : (String) getModelId.invoke(state);
        }

        @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
        boolean disabled(@InfoParam(ParamTag.STATUS) Object state) throws ReflectiveOperationException {
            return state != null && (boolean) isDisabled.invoke(state);
        }

        @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.INTENTION})
        void applyModel(
                @InfoParam(ParamTag.PARTICIPANT) ServerPlayer player,
                @InfoParam(ParamTag.IDENTITY) String modelId,
                @InfoParam(ParamTag.IDENTITY) String textureId) throws ReflectiveOperationException {
            Object state = stateOrNull(player);
            if (state == null) throw new IllegalStateException("YSM ModelInfo capability missing for " + player.getScoreboardName());
            setModelAndTexture.invoke(state, modelId, textureId);
            setMandatory.invoke(state, true);
        }

        @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
        String defaultTextureForModel(
                @InfoParam(ParamTag.IDENTITY) String modelId) throws ReflectiveOperationException {
            var definition = (Optional<?>) getModelDefinition.invoke(null, modelId);
            if (definition.isEmpty()) return null;
            Object data = definition.get();
            Object loaded = getLoadedModelData.invoke(data);
            Object properties = getModelProperties.invoke(loaded);
            String texture = (String) getDefaultTexture.invoke(properties);
            List<String> textures = modelTextureIds(data);
            if (texture != null && !texture.isBlank() && textures.contains(texture)) {
                return texture;
            }
            return textures.isEmpty() ? null : textures.get(0);
        }

        /** Returns {@code textureId} when listed on the model, else null. */
        @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
        String textureIdForModel(
                @InfoParam(ParamTag.IDENTITY) String modelId,
                @InfoParam(ParamTag.IDENTITY) String textureId) throws ReflectiveOperationException {
            if (textureId == null || textureId.isBlank()) return null;
            var definition = (Optional<?>) getModelDefinition.invoke(null, modelId);
            if (definition.isEmpty()) return null;
            List<String> textures = modelTextureIds(definition.get());
            return textures.contains(textureId) ? textureId : null;
        }

        @InfoMethod({MethodTag.PLAYER, MethodTag.CAPABILITY, MethodTag.STATE})
        private List<String> modelTextureIds(Object modelData) throws ReflectiveOperationException {
            Object info = getModelInfo.invoke(modelData);
            @SuppressWarnings("unchecked")
            List<String> textures = (List<String>) getTextures.invoke(info);
            return textures;
        }

        private static Capability<?> providerCapability() throws ReflectiveOperationException {
            for (String name : new String[] {
                    "forge.capability.ModelInfoCapabilityProvider",
                    "capability.ModelInfoCapabilityProvider"
            }) {
                try {
                    Class<?> provider = ysmClass(name);
                    @SuppressWarnings("unchecked")
                    Capability<?> cap = (Capability<?>) provider.getField("MODEL_INFO_CAP").get(null);
                    return cap;
                } catch (ClassNotFoundException ignored) {
                    // try next layout (OpenYSM vs obfuscated official)
                }
            }
            throw new ClassNotFoundException(YSM_PACKAGE + "forge.capability.ModelInfoCapabilityProvider");
        }

        private static Class<?> ysmClass(String name) throws ClassNotFoundException {
            return Class.forName(YSM_PACKAGE + name, false, Binding.class.getClassLoader());
        }
    }

    private static Binding load() {
        var installed = ModList.get().getModContainerById(MOD_ID).orElse(null);
        if (installed == null || !VERSION.equals(installed.getModInfo().getVersion().toString())) return null;
        try {
            var available = Class.forName(YSM_PACKAGE + "YesSteveModel", false, YsmInstalledYsm.class.getClassLoader())
                    .getMethod("isAvailable");
            if (!(boolean) available.invoke(null)) return null;
            return Binding.load();
        } catch (ReflectiveOperationException | LinkageError error) {
            LogUtils.getLogger().warn("Unable to bind YSM for mcbot", error);
            return null;
        }
    }
}