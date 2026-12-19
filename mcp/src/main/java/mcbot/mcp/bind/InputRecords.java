package mcbot.mcp.bind;

import com.google.gson.JsonObject;
import mcbot.common.http.ReflectiveTool;
/**
 * Narrow JSON → input binding for feature extensions.
 * Applies the tools' parameter convention to the shared MCP input binder.
 */
public final class InputRecords {
    public static final McpInputs INPUTS =
            new McpInputs(Void.class, "org.springframework.lang.Nullable", ToolArguments.VALUES);

    private InputRecords() {}

    public static <T> T bindParam(Class<T> type, JsonObject args) {
        return INPUTS.bindParam(type, args);
    }

    public static JsonObject paramSchema(Class<?> type) {
        return INPUTS.paramSchema(type);
    }

    /** @deprecated Prefer {@link #bindParam} for {@code *Param} beans. */
    @Deprecated
    public static <A extends Record> A bind(Class<A> type, JsonObject args) {
        return INPUTS.bindInputRecord(type, args);
    }

    public static <T> T bindBean(Class<T> type, JsonObject args) {
        return INPUTS.bindBean(type, args);
    }

    /** @deprecated Prefer {@link #paramSchema} for bindable beans. */
    @Deprecated
    public static JsonObject schema(Class<? extends Record> type) {
        return INPUTS.inputRecordSchema(type);
    }

    public static JsonObject beanSchema(Class<?> type) {
        return INPUTS.beanSchema(type);
    }

    public static String snakeCase(String camel) {
        return ReflectiveTool.snakeCase(camel);
    }
}