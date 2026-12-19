package mcbot.agent.provider.enums;

import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.exception.AgentException;

/** Sanitized provider failure categories shared by metering and the caller. */
public enum ProviderFailure {
    INVALID_REQUEST,
    AUTHENTICATION,
    FORBIDDEN,
    INSUFFICIENT_BALANCE,
    PAYMENT_REQUIRED,
    RATE_LIMITED,
    TIMEOUT,
    SERVICE_ERROR,
    NETWORK,
    UNKNOWN;

    public static ProviderFailure classify(AgentProvider provider, Exception error) {
        if (!(error instanceof AgentException agent)) return UNKNOWN;
        if (AgentException.PROVIDER_NETWORK.equals(agent.getCode())) {
            return agent.getCause() instanceof HttpTimeoutException || agent.getCause() instanceof SocketTimeoutException
                    ? TIMEOUT : NETWORK;
        }
        Integer status = agent.getHttpStatus();
        if (status == null) return UNKNOWN;
        return switch (status) {
            case 400, 422 -> INVALID_REQUEST;
            case 401 -> AUTHENTICATION;
            case 402 -> provider == AgentProvider.DS ? INSUFFICIENT_BALANCE : PAYMENT_REQUIRED;
            case 403 -> FORBIDDEN;
            case 408, 504 -> TIMEOUT;
            case 429 -> RATE_LIMITED;
            default -> status >= 500 && status < 600 ? SERVICE_ERROR : UNKNOWN;
        };
    }
}
