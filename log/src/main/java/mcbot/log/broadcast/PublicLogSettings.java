package mcbot.log.broadcast;

import mcbot.log.broadcast.domain.PublicLogOptions;

/** Publish the current world's filters together, including when an editor applies them mid-session. */
public final class PublicLogSettings {
    private static volatile PublicLogOptions current = disabled();

    private PublicLogSettings() {}

    public static PublicLogOptions disabled() {
        return new PublicLogOptions(false, false, false, false);
    }

    public static PublicLogOptions snapshot() {
        return current;
    }

    public static synchronized void update(PublicLogOptions options) {
        current = options;
    }

    public static synchronized void update(boolean enabled, boolean toolCalls, boolean errorsOnly) {
        update(new PublicLogOptions(enabled, errorsOnly, toolCalls, current.isAgentErrors()));
    }

    public static void reset() {
        update(disabled());
    }

    public static boolean enabled() {
        return current.isEnabled();
    }

    public static boolean toolCalls() {
        return current.isToolCalls();
    }

    public static boolean errorsOnly() {
        return current.isErrorsOnly();
    }

    public static boolean shouldEmitToolCallLine(boolean failed) {
        var filters = current;
        return filters.isEnabled() && filters.isToolCalls() && (!filters.isErrorsOnly() || failed);
    }
}
