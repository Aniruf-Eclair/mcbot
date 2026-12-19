package mcbot.forge.exception;

import mcbot.common.exception.McbotException;

public final class ForgeException extends McbotException {
    public static final String INVALID_ARGUMENT = "forge.invalid_argument";
    public static final String INVALID_STATE = "forge.invalid_state";
    public static final String UNCONFIRMED_PLACEMENT = "Requested block was not placed";
    private final boolean busy;

    private ForgeException(String code, String message, Throwable cause) {
        this(code, message, cause, false);
    }

    private ForgeException(String code, String message, Throwable cause, boolean busy) {
        super(code, message, cause);
        this.busy = busy;
    }

    public static ForgeException busy(String reason) {
        return new ForgeException(INVALID_STATE, reason, null, true);
    }

    public boolean isBusy() { return busy; }

    public static ForgeException invalidArgument(String message) {
        return invalidArgument(message, null);
    }

    public static ForgeException invalidArgument(String message, Throwable cause) {
        return new ForgeException(INVALID_ARGUMENT, message, cause);
    }

    public static ForgeException invalidState(String message) {
        return invalidState(message, null);
    }

    public static ForgeException invalidState(String message, Throwable cause) {
        return new ForgeException(INVALID_STATE, message, cause);
    }
}