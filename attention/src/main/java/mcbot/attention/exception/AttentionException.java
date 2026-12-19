package mcbot.attention.exception;

import mcbot.common.exception.McbotException;

public final class AttentionException extends McbotException {
    public AttentionException(String code, String message) {
        super("attention." + code, message);
    }

    public AttentionException(String code, String message, Throwable cause) {
        super("attention." + code, message, cause);
    }

    public static AttentionException invalidWordPath(String message) {
        return new AttentionException("word_graph.invalid_path", message);
    }
}
