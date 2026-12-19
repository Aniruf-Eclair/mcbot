package mcbot.common.exception;

/** Common-module errors (bean copy, shared helpers). */
public final class CommonException extends McbotException {
    public CommonException(String code, String message) {
        super(code, message);
    }

    public CommonException(String code, String message, Throwable cause) {
        super(code, message, cause);
    }
}