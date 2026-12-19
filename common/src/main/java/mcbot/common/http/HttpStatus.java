package mcbot.common.http;

public enum HttpStatus {
    OK(200),
    ACCEPTED(202),
    NO_CONTENT(204),
    FORBIDDEN(403),
    NOT_FOUND(404),
    METHOD_NOT_ALLOWED(405),
    CONTENT_TOO_LARGE(413);

    private final int code;

    HttpStatus(int code) { this.code = code; }

    public int code() { return code; }
}
