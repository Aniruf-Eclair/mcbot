package mcbot.mcp.exception;

import mcbot.common.exception.McbotException;

public final class McpException extends McbotException {
    public static final String INVALID_ARGUMENT = "mcp.invalid_argument";
    public static final String INVALID_STATE = "mcp.invalid_state";
    public static final String TOOL_UNAVAILABLE = "mcp.tool_unavailable";

    private McpException(String code, String message, Throwable cause) {
        super(code, message, cause);
    }

    public static McpException toolUnavailable() {
        return new McpException(TOOL_UNAVAILABLE, "Tool unavailable to model", null);
    }

    public static McpException toolError(String code, String message) {
        return new McpException(code, message, null);
    }

    public static McpException invalidArgument(String message) {
        return invalidArgument(message, null);
    }

    public static McpException invalidArgument(String message, Throwable cause) {
        return new McpException(INVALID_ARGUMENT, message, cause);
    }

    public static McpException invalidState(String message) {
        return invalidState(message, null);
    }

    public static McpException invalidState(String message, Throwable cause) {
        return new McpException(INVALID_STATE, message, cause);
    }
}
