package mcbot.common.compat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Production-default argument normalization; extend {@link JsonArgumentNormalizer} for module-specific hooks. */
public final class DefaultJsonArgumentNormalizer extends JsonArgumentNormalizer {
  public static final DefaultJsonArgumentNormalizer INSTANCE = new DefaultJsonArgumentNormalizer();

  private static final Pattern DECIMAL = Pattern.compile("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?");
  private static final Pattern NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_-]*");

  private DefaultJsonArgumentNormalizer() {}

  static JsonElement normalizeTree(JsonArgumentNormalizer normalizer, JsonObject schema, JsonElement value, String path,
                                  Consumer<String> corrected) {
    if (value instanceof JsonObject object && schema.get("properties") instanceof JsonObject properties) {
      var named = normalizeFieldNames(normalizer, schema, properties, object, path, corrected);
      JsonObject updated = named == object ? null : named;
      for (var field : named.entrySet()) {
        if (!(properties.get(field.getKey()) instanceof JsonObject member)) continue;
        var at = path.isEmpty() ? field.getKey() : path + "." + field.getKey();
        var next = normalizeTree(normalizer, member, field.getValue(), at, corrected);
        if (next == field.getValue()) continue;
        if (updated == null) updated = object.deepCopy();
        updated.add(field.getKey(), next);
      }
      return updated == null ? value : updated;
    }
    if (value instanceof JsonArray array && schema.get("items") instanceof JsonObject items) {
      JsonArray updated = null;
      for (int index = 0; index < array.size(); index++) {
        var item = array.get(index);
        var next = normalizeTree(normalizer, items, item, path + "[" + (index + 1) + "]", corrected);
        if (next == item) continue;
        if (updated == null) updated = array.deepCopy();
        updated.set(index, next);
      }
      return updated == null ? value : updated;
    }
    if (!(schema.get("type") instanceof JsonPrimitive type)) return value;
    var converted = switch (type.getAsString()) {
      case "boolean" -> normalizer.coerceBoolean(value);
      case "integer", "number" -> normalizer.coerceNumber(value, type.getAsString().equals("integer"));
      case "string" -> normalizer.coerceString(value, schema.get("enum"));
      default -> value;
    };
    if (!value.equals(converted)) corrected.accept(path);
    return converted;
  }

  private record FieldMatch(String name, JsonElement value) {}

  private static JsonObject normalizeFieldNames(JsonArgumentNormalizer normalizer, JsonObject schema, JsonObject properties,
                                                JsonObject object, String path, Consumer<String> corrected) {
    var additional = schema.get("additionalProperties");
    if (additional instanceof JsonObject || new JsonPrimitive(true).equals(additional)) return object;
    var matches = new LinkedHashMap<String, FieldMatch>();
    var claimed = new HashSet<String>();
    var collisions = new HashSet<String>();
    for (var field : object.entrySet()) {
      String name = field.getKey();
      if (properties.has(name) || name.startsWith("_") || name.length() > 128 || !NAME.matcher(name).matches()) continue;
      var match = matchField(normalizer, name, field.getValue(), properties, object);
      if (match == null) continue;
      if (!claimed.add(match.name())) collisions.add(match.name());
      matches.put(name, match);
    }
    if (matches.isEmpty()) return object;
    var named = new JsonObject();
    for (var field : object.entrySet()) {
      var match = matches.get(field.getKey());
      if (match == null || collisions.contains(match.name())) {
        named.add(field.getKey(), field.getValue());
      } else {
        named.add(match.name(), match.value());
        var prefix = path.isEmpty() ? "" : path + ".";
        corrected.accept(prefix + field.getKey() + " → " + prefix + match.name());
      }
    }
    return named;
  }

  private static FieldMatch matchField(JsonArgumentNormalizer normalizer, String written, JsonElement value,
                                       JsonObject properties, JsonObject supplied) {
    var name = normalizer.nameMatcher()
        .match(written, properties.keySet(), java.util.function.Function.identity(), NameMatchKind.FIELD)
        .unique();
    if (name == null || supplied.has(name) || !(properties.get(name) instanceof JsonObject schema)) return null;
    var converted = compatibleValue(normalizer, schema, value);
    return converted == null ? null : new FieldMatch(name, converted);
  }

  private static JsonElement compatibleValue(JsonArgumentNormalizer normalizer, JsonObject schema, JsonElement value) {
    if (!(schema.get("type") instanceof JsonPrimitive type) || value.isJsonNull()) return null;
    JsonElement converted = switch (type.getAsString()) {
      case "boolean" -> normalizer.coerceBoolean(value);
      case "integer" -> normalizer.coerceNumber(value, true);
      case "number" -> normalizer.coerceNumber(value, false);
      case "string" -> value instanceof JsonPrimitive scalar && scalar.isString()
          ? normalizer.coerceString(value, schema.get("enum")) : null;
      case "object", "array" -> compatibleContainer(schema, value);
      default -> null;
    };
    if (converted == null || !ToolSchemaMatcher.hasType(converted, type.getAsString())) return null;
    if (ToolSchemaMatcher.rejectsSelector(schema, converted)) return null;
    return converted;
  }

  private static JsonElement compatibleContainer(JsonObject schema, JsonElement value) {
    try {
      return StructuredArguments.normalize(schema, value, IllegalArgumentException::new, field -> {});
    } catch (IllegalArgumentException invalid) {
      return null;
    }
  }

  static JsonElement defaultCoerceBoolean(JsonElement value, JsonNameMatcher matcher) {
    if (!(value instanceof JsonPrimitive primitive) || primitive.isBoolean()) return value;
    String input = primitive.getAsString().strip().toLowerCase(Locale.ROOT);
    switch (input) {
      case "false", "off", "no" -> { return new JsonPrimitive(false); }
      case "true", "on", "yes" -> { return new JsonPrimitive(true); }
      default -> {
        var number = parseDecimal(input);
        if (number != null && number.signum() == 0) return new JsonPrimitive(false);
        if (number != null && number.compareTo(BigDecimal.ONE) == 0) return new JsonPrimitive(true);
        var match = fuzzySpelling(input, List.of("true", "false"), matcher);
        return match == null ? value : new JsonPrimitive(match.equals("true"));
      }
    }
  }

  static JsonElement defaultCoerceNumber(JsonElement value, boolean whole) {
    if (!(value instanceof JsonPrimitive primitive) || !primitive.isString()) return value;
    var number = parseDecimal(primitive.getAsString().strip());
    if (number == null || !Double.isFinite(number.doubleValue())
        || number.signum() != 0 && number.doubleValue() == 0) return value;
    if (whole && number.stripTrailingZeros().scale() > 0) return value;
    return new JsonPrimitive(number);
  }

  static JsonElement defaultCoerceString(JsonElement value, JsonElement choices, JsonNameMatcher matcher) {
    if (!(value instanceof JsonPrimitive scalar) || !scalar.isString() || !(choices instanceof JsonArray options)) return value;
    String input = scalar.getAsString();
    var names = new ArrayList<String>();
    for (var option : options)
      if (option instanceof JsonPrimitive literal && literal.isString()) names.add(literal.getAsString());
    if (names.contains(input)) return value;
    var match = fuzzySpelling(input.strip(), names, matcher);
    return match == null ? value : new JsonPrimitive(match);
  }

  static BigDecimal parseDecimal(String value) {
    if (value.length() > 64 || !DECIMAL.matcher(value).matches()) return null;
    try { return new BigDecimal(value); }
    catch (NumberFormatException invalid) { return null; }
  }

  static String fuzzySpelling(String written, Collection<String> candidates, JsonNameMatcher matcher) {
    if (written.length() > 128) return null;
    String input = written.toLowerCase(Locale.ROOT);
    String exact = null;
    String match = null;
    for (var candidate : candidates) {
      String name = candidate.toLowerCase(Locale.ROOT);
      if (name.equals(input)) {
        if (exact != null) return null;
        exact = candidate;
        continue;
      }
      if (Math.max(input.length(), name.length()) < 4 || !NAME.matcher(input).matches()
          || !NAME.matcher(name).matches() || !matcher.oneEdit(input, name)) continue;
      if (match != null) match = "";
      else match = candidate;
    }
    if (exact != null) return exact;
    return "".equals(match) ? null : match;
  }
}