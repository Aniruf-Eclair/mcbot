package mcbot.common.compat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import mcbot.common.compat.enums.SchemaMatch;

import static mcbot.common.compat.enums.SchemaMatch.*;

/** Check normalized tool arguments before submitting work. Binding still belongs to the tool. */
final class ToolSchemaMatcher {
    private static final int MAX_DEPTH = 24;
    private static final List<String> VARIANTS = List.of("anyOf", "oneOf", "allOf");
    private static final Set<String> KNOWN = Set.of("type", "properties", "required", "additionalProperties",
            "enum", "const", "items", "minimum", "maximum", "exclusiveMinimum", "exclusiveMaximum",
            "minLength", "maxLength", "pattern", "minItems", "maxItems", "description", "title",
            "default", "examples", "$schema", "anyOf", "oneOf", "allOf");
    private static final Set<String> TYPES = Set.of("object", "array", "boolean", "string", "number", "integer", "null");

    private ToolSchemaMatcher() {}

    static boolean hasType(JsonElement value, String type) {
        return switch (type) {
            case "object" -> value.isJsonObject();
            case "array" -> value.isJsonArray();
            case "boolean" -> value instanceof JsonPrimitive p && p.isBoolean();
            case "string" -> value instanceof JsonPrimitive p && p.isString();
            case "number" -> value instanceof JsonPrimitive p && p.isNumber();
            case "integer" -> value instanceof JsonPrimitive p && p.isNumber()
                    && p.getAsBigDecimal().stripTrailingZeros().scale() <= 0;
            case "null" -> value.isJsonNull();
            default -> false;
        };
    }

    static boolean rejectsSelector(JsonElement rule, JsonElement value) {
        if (!(rule instanceof JsonObject schema)) return false;
        if (schema.has("const") && !sameLiteral(schema.get("const"), value)) return true;
        if (!(schema.get("enum") instanceof JsonArray options)) return false;
        for (var option : options) if (sameLiteral(option, value)) return false;
        return true;
    }

    private static boolean sameLiteral(JsonElement option, JsonElement value) {
        // Gson's numeric equality can round distinct long identifiers to the same double.
        if (option instanceof JsonPrimitive a && a.isNumber() && value instanceof JsonPrimitive b && b.isNumber())
            return a.getAsBigDecimal().compareTo(b.getAsBigDecimal()) == 0;
        return option.equals(value);
    }

    static boolean missingRequired(JsonObject schema, JsonObject value) {
        if (schema.get("required") instanceof JsonArray keys)
            for (var key : keys) if (!value.has(key.getAsString())) return true;
        return false;
    }

    static SchemaMatch match(JsonElement rule, JsonElement value) {
        try {
            return match(rule, value, 0);
        } catch (PatternSyntaxException | NumberFormatException | IllegalStateException | UnsupportedOperationException invalid) {
            return UNKNOWN;
        }
    }

    private static SchemaMatch match(JsonElement rule, JsonElement value, int depth) {
        if (depth > MAX_DEPTH) return UNKNOWN;
        if (rule instanceof JsonPrimitive flag && flag.isBoolean()) return flag.getAsBoolean() ? YES : NO;
        if (!(rule instanceof JsonObject schema) || !KNOWN.containsAll(schema.keySet())) return UNKNOWN;
        if (rejectsSelector(schema, value)) return NO;
        var result = YES;
        if (schema.has("type")) {
            var types = schema.get("type");
            var options = types instanceof JsonArray array ? array.asList() : List.of(types);
            if (options.stream().anyMatch(t -> !TYPES.contains(t.getAsString()))) return UNKNOWN;
            if (options.stream().noneMatch(t -> hasType(value, t.getAsString()))) return NO;
        }
        for (var key : VARIANTS) {
            if (!schema.has(key)) continue;
            if (!(schema.get(key) instanceof JsonArray branches) || branches.isEmpty()) return UNKNOWN;
            int accepted = 0;
            boolean unknown = false;
            for (var branch : branches) {
                var test = match(branch, value, depth + 1);
                if (test == NO && key.equals("allOf")) return NO;
                if (test == YES) accepted++;
                if (test == UNKNOWN) unknown = true;
            }
            if (key.equals("oneOf") && accepted > 1) return NO;
            if (key.equals("anyOf") && accepted > 0) continue;
            if (unknown) result = UNKNOWN;
            else if (accepted == 0) return NO;
        }
        if (value instanceof JsonObject object) {
            if (missingRequired(schema, object)) return NO;
            var fields = schema.getAsJsonObject("properties");
            for (var field : object.entrySet()) {
                var child = fields != null && fields.has(field.getKey())
                        ? fields.get(field.getKey()) : schema.get("additionalProperties");
                if (child == null) continue;
                var test = match(child, field.getValue(), depth + 1);
                if (test == NO) return NO;
                if (test == UNKNOWN) result = UNKNOWN;
            }
        } else if (value instanceof JsonArray array) {
            if (!within(schema, BigDecimal.valueOf(array.size()), "minItems", "maxItems")) return NO;
            if (schema.has("items")) for (var item : array) {
                var test = match(schema.get("items"), item, depth + 1);
                if (test == NO) return NO;
                if (test == UNKNOWN) result = UNKNOWN;
            }
        } else if (value instanceof JsonPrimitive p && p.isNumber()) {
            var number = p.getAsBigDecimal();
            if (!within(schema, number, "minimum", "maximum")
                    || schema.has("exclusiveMinimum") && number.compareTo(schema.get("exclusiveMinimum").getAsBigDecimal()) <= 0
                    || schema.has("exclusiveMaximum") && number.compareTo(schema.get("exclusiveMaximum").getAsBigDecimal()) >= 0)
                return NO;
        } else if (value instanceof JsonPrimitive p && p.isString()) {
            var text = p.getAsString();
            if (!within(schema, BigDecimal.valueOf(text.codePointCount(0, text.length())), "minLength", "maxLength")) return NO;
            if (schema.has("pattern") && !Pattern.compile(schema.get("pattern").getAsString()).matcher(text).find()) return NO;
        }
        return result;
    }

    private static boolean within(JsonObject schema, BigDecimal value, String min, String max) {
        return (!schema.has(min) || value.compareTo(schema.get(min).getAsBigDecimal()) >= 0)
                && (!schema.has(max) || value.compareTo(schema.get(max).getAsBigDecimal()) <= 0);
    }
}
