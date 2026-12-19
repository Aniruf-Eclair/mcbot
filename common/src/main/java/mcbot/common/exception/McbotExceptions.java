package mcbot.common.exception;

import org.slf4j.Logger;

/**
 * Crash/dev logging for {@link McbotException} and raw failures.
 * Presentation channels still use {@code getMessage()} / {@code getCode()} only.
 */
public final class McbotExceptions {
    private McbotExceptions() {}

    /** Always writes the full cause chain. */
    public static void log(Logger log, String message, Throwable error) {
        log.error(message, error);
    }

    public static void log(System.Logger log, String message, Throwable error) {
        log.log(System.Logger.Level.ERROR, message, error);
    }
}