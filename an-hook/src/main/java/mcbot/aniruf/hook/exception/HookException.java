package mcbot.aniruf.hook.exception;

import mcbot.common.exception.McbotException;

/** Errors raised by {@code mod/an-hook} runtime and detectors. */
public final class HookException extends McbotException {
    public static final String INVALID_ARGUMENT = "hook.invalid_argument";
    public static final String INVALID_STATE = "hook.invalid_state";

    private HookException(String code, String message, Throwable cause) {
        super(code, message, cause);
    }

    public static HookException invalidArgument(String message) {
        return invalidArgument(message, null);
    }

    public static HookException invalidArgument(String message, Throwable cause) {
        return new HookException(INVALID_ARGUMENT, message, cause);
    }

    public static HookException invalidState(String message) {
        return invalidState(message, null);
    }

    public static HookException invalidState(String message, Throwable cause) {
        return new HookException(INVALID_STATE, message, cause);
    }
}