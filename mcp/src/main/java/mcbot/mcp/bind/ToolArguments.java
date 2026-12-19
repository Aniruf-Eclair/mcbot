package mcbot.mcp.bind;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.math.BigDecimal;
import java.util.Map;
import mcbot.common.http.JsonArgumentValues;
import mcbot.common.compat.StructuredArguments;
import mcbot.mcp.exception.McpException;
import mcbot.mcp.wire.ModJson;

public final class ToolArguments {
    public static final JsonArgumentValues VALUES = new JsonArgumentValues(McpException::invalidArgument);

    private ToolArguments() {}

    public static Boolean flag(JsonObject args, String key) {
        return VALUES.flag(args, key);
    }

    public static int coordinate(JsonObject args, String key) {
        return wholeInt(args, key, -30_000_000, 30_000_000, "Expected whole block coordinates");
    }

    public static int wholeInt(JsonObject args, String key, double min, double max, String invalidWhole) {
        return VALUES.wholeInt(args, key, min, max, invalidWhole);
    }

    public static long wholeLong(JsonElement value, String key) {
        return VALUES.wholeLong(value, key);
    }

    public static BigDecimal decimal(Object value) {
        return JsonArgumentValues.decimal(value);
    }

    public static Map<String, Object> normalize(Map<String, ?> schema, Map<String, Object> arguments) {
        if (arguments == null || arguments.isEmpty()) return arguments;
        var raw = ModJson.toTree(arguments).getAsJsonObject();
        var normalized = StructuredArguments.normalize(ModJson.toTree(schema).getAsJsonObject(), raw, McpException::invalidArgument);
        return normalized == raw ? arguments : ModJson.toMap(normalized);
    }
}