package mcbot.plugin.ysm.forge;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;

/** Reflective logging for OpenYSM {@code ModelLoadResult} after {@code loadModels}. */
final class YsmModelLoadDiagnostics {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String DEFAULT_MODEL_ID = YsmAnirufEmbodimentDefaults.DEFAULT_COMPANION_MODEL_ID;
    private static final String LEGACY_MODEL_ID = YsmAnirufEmbodimentDefaults.LEGACY_BUNDLED_COMPANION_MODEL_ID;

    private YsmModelLoadDiagnostics() {}

    static void logLoadResult(YsmInstalledYsm.Binding binding, Object result) {
        if (binding == null || result == null) return;
        try {
            Method fileErrors = binding.modelLoadResultType().getMethod("getFileErrors");
            Method definitions = binding.modelLoadResultType().getMethod("getModelDefinitions");
            @SuppressWarnings("unchecked")
            List<Object> errors = (List<Object>) fileErrors.invoke(result);
            if (!errors.isEmpty()) {
                String bundledErrors = errors.stream()
                        .map(YsmModelLoadDiagnostics::componentText)
                        .filter(t -> t.contains(DEFAULT_MODEL_ID) || t.contains(LEGACY_MODEL_ID))
                        .collect(Collectors.joining("; "));
                if (!bundledErrors.isEmpty()) {
                    LOGGER.warn("YSM loadModels file error(s) for bundled companion model: {}", bundledErrors);
                }
                LOGGER.debug(
                        "YSM loadModels reported {} file error(s) total",
                        errors.size());
            }

            @SuppressWarnings("unchecked")
            Map<String, ?> defs = (Map<String, ?>) definitions.invoke(result);
            List<String> bundledIds = defs.keySet().stream()
                    .filter(id -> DEFAULT_MODEL_ID.equals(id) || LEGACY_MODEL_ID.equals(id))
                    .sorted()
                    .toList();
            if (!bundledIds.isEmpty()) {
                LOGGER.info("YSM loadModels bundled companion definition keys: {}", bundledIds);
            }
            LOGGER.debug(
                    "YSM loadModels result: {} total definition(s), default companion present={}",
                    defs.size(),
                    defs.containsKey(DEFAULT_MODEL_ID));
        } catch (ReflectiveOperationException | LinkageError error) {
            LOGGER.debug("YSM loadModels result diagnostics skipped", error);
        }
    }

    static String componentText(Object component) {
        if (component == null) return "";
        try {
            Method getString = component.getClass().getMethod("getString");
            Object text = getString.invoke(component);
            if (text != null) return text.toString();
        } catch (ReflectiveOperationException ignored) {
            // fall through
        }
        return component.toString();
    }
}