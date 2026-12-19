package mcbot.aniruf.behavior.exception;

import mcbot.common.exception.McbotException;

public final class BehaviorException extends McbotException {
    public BehaviorException(String reason) {
        this(reason, null);
    }

    public BehaviorException(String reason, Throwable cause) {
        super("behavior.look." + reason, "look_at: " + reason, cause);
    }
}
