package mcbot.aniruf.perception.exception;

import mcbot.common.exception.McbotException;

public final class PerceptionException extends McbotException {
    public PerceptionException(String message) {
        super("perception.invalid_argument", message);
    }
}
