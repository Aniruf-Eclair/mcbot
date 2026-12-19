package mcbot.agent.exception;

import java.io.IOException;
import lombok.Getter;
import mcbot.common.exception.McbotException;

/** Agent validation and model request errors. */
public final class AgentException extends McbotException {
    public static final String INVALID_ARGUMENT = "agent.invalid_argument";
    public static final String NO_PUBLIC_TOOLS = "agent.no_public_tools";
    public static final String PROVIDER_HTTP = "agent.provider_http";
    public static final String PROVIDER_NETWORK = "agent.provider_network";
    public static final String PROTECTED_CONTEXT_OVERFLOW = "agent.protected_context_overflow";

    @Getter private final Integer httpStatus;

    private AgentException(String code, String message, Throwable cause, Integer httpStatus) {
        super(code, message, cause);
        this.httpStatus = httpStatus;
    }

    public static AgentException invalidArgument(String message) {
        return invalidArgument(message, null);
    }

    public static AgentException noPublicTools() {
        return new AgentException(NO_PUBLIC_TOOLS, "No tools available in public chat", null, null);
    }

    public static AgentException invalidArgument(String message, Throwable cause) {
        return new AgentException(INVALID_ARGUMENT, message, cause, null);
    }

    public static AgentException providerHttp(int status) {
        return new AgentException(PROVIDER_HTTP, "Provider HTTP " + status, null, status);
    }

    public static AgentException providerNetwork(IOException cause) {
        return new AgentException(PROVIDER_NETWORK, "Provider connection failed", cause, null);
    }

    public static AgentException protectedContextOverflow() {
        return new AgentException(PROTECTED_CONTEXT_OVERFLOW, "Protected context exceeds model input budget", null, null);
    }
}
