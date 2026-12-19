package mcbot.common.exception;

import java.util.Objects;

/** Base for module exceptions. Callers can branch on the stable, module-qualified code. */
public abstract class McbotException extends RuntimeException {
    private final String code;

    protected McbotException(String code, String message) {
        this(code, message, null);
    }

    protected McbotException(String code, String message, Throwable cause) {
        super(Objects.requireNonNull(message), cause);
        this.code = Objects.requireNonNull(code);
    }

    public final String getCode() { return code; }
}