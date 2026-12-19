package mcbot.platform.ui;

/** Holds the installed {@link UiClientPort} for the current loader client. */
public final class UiPlatforms {
    private static volatile UiClientPort port;

    private UiPlatforms() {}

    public static void install(UiClientPort clientPort) {
        port = clientPort;
    }

    public static void clear() {
        port = null;
    }

    public static UiClientPort require() {
        final UiClientPort active = port;
        if (active == null) {
            throw new UiException("Ui client is not installed (run on a modded client)");
        }
        return active;
    }
}