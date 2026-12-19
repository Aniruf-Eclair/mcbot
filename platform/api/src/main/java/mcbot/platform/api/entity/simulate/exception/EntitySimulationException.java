package mcbot.platform.api.entity.simulate.exception;

import mcbot.common.exception.McbotException;

/** Failure while running entity forward simulation on the platform. */
public class EntitySimulationException extends McbotException {
    public static final String CODE = "platform.entity_simulation";

    public EntitySimulationException(String message) {
        super(CODE, message);
    }

    public EntitySimulationException(String code, String message) {
        super(code, message);
    }

    public EntitySimulationException(String message, Throwable cause) {
        super(CODE, message, cause);
    }
}