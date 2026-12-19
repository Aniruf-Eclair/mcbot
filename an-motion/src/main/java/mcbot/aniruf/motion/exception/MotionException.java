package mcbot.aniruf.motion.exception;

import mcbot.common.exception.McbotException;

/** Errors raised by {@code mod/an-motion} actuation middleware. */
public final class MotionException extends McbotException {
    public static final String INVALID_ARGUMENT = "motion.invalid_argument";

    private MotionException(String code, String message, Throwable cause) {
        super(code, message, cause);
    }

    public static MotionException invalidArgument(String message) {
        return invalidArgument(message, null);
    }

    public static MotionException invalidArgument(String message, Throwable cause) {
        return new MotionException(INVALID_ARGUMENT, message, cause);
    }

    public static <T> T required(T value, String name) {
        if (value == null) {
            throw invalidArgument(name + " is required");
        }
        return value;
    }
}