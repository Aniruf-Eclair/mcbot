package mcbot.forge.ui;

import com.ldtteam.blockui.Loader;
import java.util.function.Consumer;
import mcbot.platform.ui.UiClientPort;
import mcbot.platform.ui.UiHost;
import mcbot.platform.ui.demo.UiDemo;
import mcbot.ui.UiKit;

public final class ForgeUiClient implements UiClientPort {
    private boolean initialized;

    @Override
    public <H extends UiHost> H show(Class<H> hostClass, Consumer<H> setup) {
        ensureInitialized();
        return UiRuntime.show(hostClass, setup);
    }

    @Override
    public void close(UiHost host) {
        UiRuntime.close(host);
    }

    @Override
    public void refreshTemplates(UiHost host) {
        UiRuntime.refreshTemplates(host);
    }

    @Override
    public void syncInputsFromFields(UiHost host) {
        UiRuntime.syncInputsFromFields(host);
    }

    @Override
    public void setPaneState(UiHost host, String id, boolean visible, boolean enabled) {
        UiRuntime.setPaneState(host, id, visible, enabled);
    }

    @Override
    public synchronized void registerComponent(Class<? extends UiHost> hostClass) {
        UiComponentRegistry.register(hostClass);
    }

    @Override
    public synchronized void ensureInitialized() {
        if (initialized) {
            return;
        }
        Loader.INSTANCE.register("password", ForgePasswordInput::new);
        Loader.INSTANCE.register("slot", UiComponentEmbed::create);
        final var port = this;
        UiKit.registerComponents(port);
        UiDemo.registerComponents();
        initialized = true;
    }
}