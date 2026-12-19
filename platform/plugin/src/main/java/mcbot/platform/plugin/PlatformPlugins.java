package mcbot.platform.plugin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Registry and ordered dispatch for {@link PlatformPlugin} instances. */
public final class PlatformPlugins {
    private static final List<PlatformPlugin> PLUGINS = new CopyOnWriteArrayList<>();

    private PlatformPlugins() {}

    public static void register(PlatformPlugin plugin) {
        if (plugin == null) {
            throw new IllegalArgumentException("plugin must not be null");
        }
        PLUGINS.add(plugin);
    }

    public static void clear() {
        PLUGINS.clear();
    }

    public static void fireServerStarted() {
        dispatch(PlatformPlugin::onServerStarted);
    }

    public static void fireServerStopped() {
        dispatch(PlatformPlugin::onServerStopped);
    }

    public static void fireServerTickEnd() {
        dispatch(PlatformPlugin::onServerTickEnd);
    }

    private static void dispatch(PluginCallback callback) {
        for (PlatformPlugin plugin : snapshot()) {
            callback.invoke(plugin);
        }
    }

    private static List<PlatformPlugin> snapshot() {
        return Collections.unmodifiableList(new ArrayList<>(PLUGINS));
    }

    @FunctionalInterface
    private interface PluginCallback {
        void invoke(PlatformPlugin plugin);
    }
}