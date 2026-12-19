package mcbot.common.compat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/** Decodes JSON containers supplied as strings at fields declared to accept those containers. */
public final class StructuredArguments {
    private static final String JSON_FENCE = "```json";
    private static final String END_FENCE = "```";
    private static final List<String> VARIANT_KEYS = List.of("anyOf", "oneOf", "allOf");

    private StructuredArguments() {}

    /** Native tool-call protocols can transport an argument object directly or as a string. */
    public static JsonObject decodeObject(JsonElement value, Function<String, ? extends RuntimeException> invalid) {
        if (value instanceof JsonObject object) return object;
        if (value instanceof JsonPrimitive text && text.isString()) {
            var decoded = parse(text.getAsString(), "object", "", invalid);
            if (decoded instanceof JsonObject object) return object;
        }
        throw invalid.apply(expectedContainer("object", ""));
    }

    public static JsonObject normalize(JsonObject schema, JsonObject arguments,
                                       Function<String, ? extends RuntimeException> invalid) {
        return normalize(schema, arguments, invalid, field -> {}).getAsJsonObject();
    }

    public static JsonElement normalize(JsonObject schema, JsonElement arguments,
                                        Function<String, ? extends RuntimeException> invalid, Consumer<String> corrected) {
        return normalize(List.of(schema), arguments, "", invalid, corrected);
    }

    private static JsonElement normalize(List<JsonObject> schemas, JsonElement original, String path,
                                         Function<String, ? extends RuntimeException> invalid, Consumer<String> corrected) {
        if (schemas.isEmpty()) return original;
        var value = original;
        if (value instanceof JsonPrimitive primitive && primitive.isString()) {
            boolean object = schemas.stream().anyMatch(schema -> allowsType(schema, "object"));
            boolean array = schemas.stream().anyMatch(schema -> allowsType(schema, "array"));
            if ((object || array) && schemas.stream().noneMatch(schema -> allowsType(schema, "string"))) {
                String type = object && array ? "object or array" : object ? "object" : "array";
                value = parse(primitive.getAsString(), type, path, invalid);
                if (!(object && value.isJsonObject() || array && value.isJsonArray()))
                    throw invalid.apply(expectedContainer(type, path));
                corrected.accept(path);
            }
        }
        if (value instanceof JsonObject object) {
            JsonObject updated = null;
            for (var field : object.entrySet()) {
                var name = field.getKey();
                var nested = path.isEmpty() ? name : path + "." + name;
                var next = normalize(children(schemas, name), field.getValue(), nested, invalid, corrected);
                if (next == field.getValue()) continue;
                if (updated == null) updated = object.deepCopy();
                updated.add(name, next);
            }
            return updated == null ? value : updated;
        }
        if (value instanceof JsonArray array) {
            var items = children(schemas, null);
            if (items.isEmpty()) return value;
            JsonArray updated = null;
            for (int index = 0; index < array.size(); index++) {
                var item = array.get(index);
                var next = normalize(items, item, path + "[" + (index + 1) + "]", invalid, corrected);
                if (next == item) continue;
                if (updated == null) updated = array.deepCopy();
                updated.set(index, next);
            }
            return updated == null ? value : updated;
        }
        return value;
    }

    private static JsonElement parse(String input, String type, String path,
                                     Function<String, ? extends RuntimeException> invalid) {
        try {
            String raw = input.strip();
            if (raw.startsWith("\"")) raw = ToolJson.read(raw, false).getAsString().strip();
            int prefix = JSON_FENCE.length();
            if (raw.length() > prefix + END_FENCE.length() && raw.regionMatches(true, 0, JSON_FENCE, 0, prefix)
                    && Character.isWhitespace(raw.charAt(prefix)) && raw.endsWith(END_FENCE)) {
                raw = raw.substring(prefix, raw.length() - END_FENCE.length()).strip();
            }
            return ToolJson.read(raw, true);
        } catch (IOException | IllegalStateException | NumberFormatException ignored) {
            // Report the parameter path without echoing the supplied value.
            throw invalid.apply(expectedContainer(type, path));
        }
    }

    private static String expectedContainer(String type, String path) {
        return "Expected valid JSON " + type + " in " + (path.isEmpty() ? "arguments" : path);
    }

    private static boolean allowsType(JsonObject schema, String kind) {
        var type = new JsonPrimitive(kind);
        if (type.equals(schema.get("type")) || schema.get("type") instanceof JsonArray types && types.contains(type)) return true;
        return variants(schema).stream().anyMatch(variant -> allowsType(variant, kind));
    }

    private static List<JsonObject> children(List<JsonObject> schemas, String field) {
        var children = new ArrayList<JsonObject>();
        for (var schema : schemas) collectChildren(schema, field, children);
        return children;
    }

    private static void collectChildren(JsonObject schema, String field, List<JsonObject> children) {
        JsonElement child;
        if (field == null) child = schema.get("items");
        else if (schema.get("properties") instanceof JsonObject properties && properties.has(field)) child = properties.get(field);
        else child = schema.get("additionalProperties");
        if (child instanceof JsonObject declared) children.add(declared);
        for (var variant : variants(schema)) collectChildren(variant, field, children);
    }

    private static List<JsonObject> variants(JsonObject schema) {
        var variants = new ArrayList<JsonObject>();
        for (var key : VARIANT_KEYS) {
            if (!(schema.get(key) instanceof JsonArray alternatives)) continue;
            for (var alternative : alternatives)
                if (alternative instanceof JsonObject variant) variants.add(variant);
        }
        return variants;
    }
}
