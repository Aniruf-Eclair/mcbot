package mcbot.lua.exception;

import mcbot.common.exception.McbotException;

public final class LuaException extends McbotException {
    public static final String INVALID_ARGUMENT = "lua.invalid_argument";
    public static final String INVALID_STATE = "lua.invalid_state";

    private LuaException(String code, String message, Throwable cause) {
        super(code, message, cause);
    }

    public static LuaException invalidArgument(String message) {
        return invalidArgument(message, null);
    }

    public static LuaException invalidArgument(String message, Throwable cause) {
        return new LuaException(INVALID_ARGUMENT, message, cause);
    }

    public static LuaException invalidState(String message) {
        return invalidState(message, null);
    }

    public static LuaException invalidState(String message, Throwable cause) {
        return new LuaException(INVALID_STATE, message, cause);
    }
}