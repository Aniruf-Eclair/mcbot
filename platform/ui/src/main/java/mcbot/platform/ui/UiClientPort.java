package mcbot.platform.ui;

import java.util.function.Consumer;

/** Loader-specific BlockUI client wiring (installed on the game client). */
public interface UiClientPort {
    <H extends UiHost> H show(Class<H> hostClass, Consumer<H> setup);

    void close(UiHost host);

    void refreshTemplates(UiHost host);

    void syncInputsFromFields(UiHost host);

    /** A hidden or disabled subtree must not retain keyboard focus. */
    default void setPaneState(UiHost host, String id, boolean visible, boolean enabled) {
        throw new UiException("This client cannot switch panes");
    }

    void registerComponent(Class<? extends UiHost> hostClass);

    void ensureInitialized();
}