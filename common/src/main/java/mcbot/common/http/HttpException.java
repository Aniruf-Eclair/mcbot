package mcbot.common.http;

import mcbot.common.exception.McbotException;

/** A failure while opening a loopback HTTP listener. */
public final class HttpException extends McbotException {
    private HttpException(String code, String message, Throwable cause) {
        super(code, message, cause);
    }

    static HttpException bindFailed(int port, Throwable cause) {
        return new HttpException("http.bind_failed", "Cannot bind loopback HTTP listener to port " + port, cause);
    }

    static HttpException startFailed(int port, Throwable cause) {
        return new HttpException("http.start_failed", "Cannot start loopback HTTP listener for port " + port, cause);
    }
}
