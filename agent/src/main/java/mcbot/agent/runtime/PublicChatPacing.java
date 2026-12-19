package mcbot.agent.runtime;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import mcbot.agent.constant.QueryLimits;

/** Pace public reply lines on the query worker; delivery runs on the game thread. */
final class PublicChatPacing {
    private PublicChatPacing() {}

    /**
     * Sends non-empty lines split on {@code \n}. The first line is scheduled immediately; each later line
     * waits {@link QueryLimits#PUBLIC_LINE_GAP_MILLIS} on the current thread, then schedules one line on
     * {@code serverThread}. Returns the text of lines that were scheduled before stop or interrupt.
     */
    static String deliver(
            String text,
            Consumer<String> channel,
            Executor serverThread,
            BooleanSupplier cancelled) throws InterruptedException {
        if (text == null || text.isEmpty()) return "";
        List<String> lines = new ArrayList<>();
        for (String line : text.split("\n")) {
            if (!line.isEmpty()) lines.add(line);
        }
        if (lines.isEmpty()) return "";

        StringBuilder delivered = new StringBuilder();
        boolean first = true;
        for (String line : lines) {
            if (cancelled.getAsBoolean()) break;
            if (!first) {
                try {
                    Thread.sleep(QueryLimits.PUBLIC_LINE_GAP_MILLIS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                }
                if (cancelled.getAsBoolean()) break;
            }
            first = false;
            String scheduled = line;
            serverThread.execute(() -> {
                if (cancelled.getAsBoolean()) return;
                channel.accept(scheduled);
            });
            if (!delivered.isEmpty()) delivered.append('\n');
            delivered.append(scheduled);
        }
        return delivered.toString();
    }
}
