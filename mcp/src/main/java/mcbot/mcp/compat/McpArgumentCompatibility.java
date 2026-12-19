package mcbot.mcp.compat;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonArray;
import java.math.BigDecimal;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.regex.Pattern;
import mcbot.common.compat.DefaultJsonArgumentNormalizer;

/** MCP argument normalization; extends common defaults with agent wire precision. */
public final class McpArgumentCompatibility {
    private static final DefaultJsonArgumentNormalizer NORMALIZER = DefaultJsonArgumentNormalizer.INSTANCE;
    private static final Pattern NUMERIC_SUFFIX = Pattern.compile(
            "\n[ \\t]*<parameter name=\"([A-Za-z_][A-Za-z0-9_-]{0,127})\">[ \\t]*"
                    + "(-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?)(?:[ \\t]*</parameter>)?\\s*\\z");

    private McpArgumentCompatibility() {}

    public static JsonElement normalize(JsonObject schema, JsonElement arguments,
                                        Function<String, ? extends RuntimeException> invalid, Consumer<String> corrected) {
        var separated = separateNumericSuffix(schema, arguments);
        return NORMALIZER.normalize(schema, wrapParam(schema, separated, corrected), invalid, corrected);
    }

    /** Some providers join one numeric sibling to an encoded container. Match only exact published keys.
     * Leave both pieces as strings for the usual container parser, scalar checks and correction reporting. */
    private static JsonElement separateNumericSuffix(JsonObject schema, JsonElement value) {
        if (!(value instanceof JsonObject args) || !(schema.get("properties") instanceof JsonObject fields)) return value;
        for (var entry : args.entrySet()) {
            if (!(entry.getValue() instanceof JsonPrimitive text) || !text.isString()
                    || !declares(fields.get(entry.getKey()), "array", "object")) continue;
            String raw = text.getAsString();
            if (!raw.contains("<parameter ")) continue;
            var suffix = NUMERIC_SUFFIX.matcher(raw);
            if (!suffix.find() || !fields.keySet().containsAll(args.keySet())) return value;
            String name = suffix.group(1);
            if (args.has(name) || !declares(fields.get(name), "number", "integer")) return value;
            var separated = args.deepCopy();
            separated.addProperty(entry.getKey(), raw.substring(0, suffix.start()));
            separated.addProperty(name, suffix.group(2));
            return separated;
        }
        return value;
    }

    private static boolean declares(JsonElement rule, String first, String second) {
        return rule instanceof JsonObject field && field.get("type") instanceof JsonPrimitive type
                && (first.equals(type.getAsString()) || second.equals(type.getAsString()))
                && !field.has("oneOf") && !field.has("anyOf") && !field.has("allOf");
    }

    /** Recover only a missing sole param wrapper with exact child keys. Never mix flat and nested input. */
    private static JsonElement wrapParam(JsonObject schema, JsonElement value, Consumer<String> corrected) {
        if (!(value instanceof JsonObject args) || args.size() == 0 || args.has("param")) return value;
        var fields = schema.getAsJsonObject("properties");
        if (fields == null || fields.size() != 1 || !(fields.get("param") instanceof JsonObject param)
                || !new JsonPrimitive("object").equals(param.get("type"))
                || !(param.get("properties") instanceof JsonObject members)
                || !members.keySet().containsAll(args.keySet())) return value;
        var wrapped = new JsonObject();
        wrapped.add("param", args);
        corrected.accept("param");
        return wrapped;
    }

    public static JsonObject normalizeForAgent(JsonObject schema, JsonObject arguments) {
        var normalized = normalize(schema, arguments, IllegalArgumentException::new, field -> {});
        return preserveWirePrecision(arguments, normalized).getAsJsonObject();
    }

    /** Keeps decimals that JavaScript cannot round-trip available to the Mod's binders. */
    private static JsonElement preserveWirePrecision(JsonElement original, JsonElement normalized) {
        if (normalized == original) return original;
        if (original instanceof JsonPrimitive text && text.isString()
                && (normalized.isJsonObject() || normalized.isJsonArray())) return new JsonPrimitive(normalized.toString());
        if (normalized instanceof JsonObject object) {
            var previous = original instanceof JsonObject supplied ? supplied : new JsonObject();
            JsonObject updated = null;
            for (var field : object.entrySet()) {
                var value = preserveWirePrecision(previous.get(field.getKey()), field.getValue());
                if (value == field.getValue()) continue;
                if (updated == null) updated = object.deepCopy();
                updated.add(field.getKey(), value);
            }
            return updated == null ? object : updated;
        }
        if (normalized instanceof JsonArray array) {
            var previous = original instanceof JsonArray supplied ? supplied : new JsonArray();
            JsonArray updated = null;
            for (int index = 0; index < array.size(); index++) {
                var item = array.get(index);
                var value = preserveWirePrecision(index < previous.size() ? previous.get(index) : null, item);
                if (value == item) continue;
                if (updated == null) updated = array.deepCopy();
                updated.set(index, value);
            }
            return updated == null ? array : updated;
        }
        if (normalized instanceof JsonPrimitive number && number.isNumber()) {
            var decimal = number.getAsBigDecimal();
            double wire = decimal.doubleValue();
            if (!Double.isFinite(wire) || BigDecimal.valueOf(wire).compareTo(decimal) != 0)
                return new JsonPrimitive(number.getAsString());
        }
        return normalized;
    }
}
