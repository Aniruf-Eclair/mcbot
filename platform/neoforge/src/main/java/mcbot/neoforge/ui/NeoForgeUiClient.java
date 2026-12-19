package mcbot.neoforge.ui;

import java.util.function.Consumer;
import mcbot.platform.ui.UiClientPort;
import mcbot.platform.ui.UiHost;
import mcbot.platform.ui.demo.UiDemo;
import mcbot.ui.UiKit;

public final class NeoForgeUiClient implements UiClientPort {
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
    public synchronized void registerComponent(Class<? extends UiHost> hostClass) {
        UiComponentRegistry.register(hostClass);
    }

    @Override
    public synchronized void ensureInitialized() {
        if (initialized) {
            return;
        }
        final var port = this;
        UiKit.registerComponents(port);
        UiDemo.registerComponents();
        initialized = true;
    }
}