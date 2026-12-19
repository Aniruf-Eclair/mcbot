package mcbot.platform.ui;

/** Loader-specific sink for registering client-side demo / dev UI commands by name. */
@FunctionalInterface
public interface UiCommandRegistration {
    void register(String name, Runnable action);
}