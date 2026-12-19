package mcbot.aniruf.exception;

import mcbot.common.exception.McbotException;

/** Errors raised by {@code mod/aniruf} gameplay helpers (not platform ports). */
public final class AnirufException extends McbotException {
    public static final String INVALID_ARGUMENT = "aniruf.invalid_argument";
    public static final String INVALID_STATE = "aniruf.invalid_state";

    private AnirufException(String code, String message, Throwable cause) {
        super(code, message, cause);
    }

    public static AnirufException invalidArgument(String message) {
        return invalidArgument(message, null);
    }

    public static AnirufException invalidArgument(String message, Throwable cause) {
        return new AnirufException(INVALID_ARGUMENT, message, cause);
    }

    public static AnirufException invalidState(String message) {
        return invalidState(message, null);
    }

    public static AnirufException invalidState(String message, Throwable cause) {
        return new AnirufException(INVALID_STATE, message, cause);
    }

    public static <T> T required(T value, String name) {
        if (value == null) {
            throw invalidArgument(name + " is required");
        }
        return value;
    }
}