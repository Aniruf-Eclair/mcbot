package mcbot.log.broadcast;

import java.util.function.Consumer;
import mcbot.platform.console.ConsoleHost;

/** Submits public-log work on the dedicated server thread (console broadcast discipline). */
public final class PublicLogPorts {
    private static volatile Consumer<Runnable> onServerThread;

    private PublicLogPorts() {}

    public static void install(ConsoleHost host) {
        onServerThread = task -> host.submitOnServerThread(() -> {
            task.run();
            return null;
        });
    }

    public static void clear() {
        onServerThread = null;
    }

    public static void submit(Runnable task) {
        Consumer<Runnable> runner = onServerThread;
        if (runner == null) {
            return;
        }
        runner.accept(task);
    }
}