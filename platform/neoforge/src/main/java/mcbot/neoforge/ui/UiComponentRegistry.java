package mcbot.neoforge.ui;

import com.ldtteam.blockui.Loader;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import mcbot.platform.ui.UiException;
import mcbot.platform.ui.UiHost;
import mcbot.platform.ui.annotation.Ui;

final class UiComponentRegistry {
    private static final Map<String, Class<? extends UiHost>> BY_TAG = new LinkedHashMap<>();

    private UiComponentRegistry() {}

    static synchronized void register(final Class<? extends UiHost> hostClass) {
        final Ui ui = hostClass.getAnnotation(Ui.class);
        if (ui == null) {
            throw new UiException("Cannot register UI component without @Ui: " + hostClass.getName());
        }
        final String tag = hostClass.getSimpleName();
        if (BY_TAG.containsKey(tag)) {
            throw new UiException("Duplicate UI component tag: " + tag);
        }
        BY_TAG.put(tag, hostClass);
        Loader.INSTANCE.register(tag, UiComponentEmbed::create);
    }

    static Class<? extends UiHost> hostClass(final String tag) {
        return BY_TAG.get(tag);
    }

    static Set<String> tags() {
        return Collections.unmodifiableSet(BY_TAG.keySet());
    }
}