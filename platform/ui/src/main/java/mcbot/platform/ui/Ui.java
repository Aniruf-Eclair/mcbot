package mcbot.platform.ui;

import java.util.function.Consumer;

/** Opens BlockUI screens backed by {@link UiHost} subclasses. */
public final class Ui {
    private Ui() {}

    public static <H extends UiHost> H show(Class<H> hostClass) {
        return show(hostClass, host -> {});
    }

    public static <H extends UiHost> H show(Class<H> hostClass, Consumer<H> setup) {
        return UiPlatforms.require().show(hostClass, setup);
    }
}