package mcbot.common.compat;

import com.google.gson.JsonObject;
import mcbot.common.compat.enums.SchemaMatch;

/** A tool is fixed before normalization. Validate only that caller's projected schema. */
public final class ToolArgumentCorrection {
    private ToolArgumentCorrection() {}

    public static boolean accepts(JsonObject schema, JsonObject input) {
        var fields = schema.getAsJsonObject("properties");
        if (input.size() != 0 && (fields == null || !fields.keySet().containsAll(input.keySet()))) return false;
        return ToolSchemaMatcher.match(schema, input) == SchemaMatch.YES;
    }
}
